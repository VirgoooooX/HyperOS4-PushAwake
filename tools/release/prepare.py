"""Verify source identity, APK metadata and signing, and package release files."""
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]
FINAL_ID = "io.github.virgooooox.pushawake"
TAG = os.environ["TAG"]
PUBLISH = os.environ.get("PUBLISH", "false") == "true"
SIGNED = PUBLISH or os.environ.get("SIGNED", "false") == "true"


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def source():
    text = (ROOT / "app/build.gradle").read_text(encoding="utf-8")
    def field(name):
        m = re.search(r"(?m)^\s*" + name + r"\s+['\"]([^'\"]+)['\"]", text)
        require(m, "Missing field: " + name)
        return m.group(1)
    version = field("versionName")
    app_id = field("applicationId")
    namespace = field("namespace")
    m = re.search(r"(?m)^\s*versionCode\s+(\d+)\b", text)
    require(m, "Missing versionCode")
    code = int(m.group(1))
    require(re.fullmatch(r"v\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?", TAG), "Invalid tag")
    require(TAG == "v" + version, "Tag and versionName differ")
    require(code > 0, "Invalid versionCode")
    if PUBLISH:
        require(app_id == FINAL_ID and namespace == FINAL_ID,
                "Publication blocked until final package and namespace migration")
    print(f"Source: {app_id} {version} ({code}); publish={PUBLISH}")
    return version, app_id, code


def package():
    version, app_id, code = source()
    revision = os.environ["REVISION"]
    actual = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    require(actual == revision, "Checked-out revision mismatch")
    sdk = Path(os.environ["ANDROID_HOME"]) / "build-tools" / "37.0.0"
    exe = ".exe" if os.name == "nt" else ""
    signer = sdk / ("apksigner.bat" if os.name == "nt" else "apksigner")
    candidates = list((ROOT / "app/build/outputs/apk/release").glob("*.apk"))
    require(len(candidates) == 1, "Expected exactly one release APK")
    apk = candidates[0]
    badging = subprocess.check_output([str(sdk / ("aapt2" + exe)), "dump", "badging", str(apk)], text=True, encoding="utf-8")
    m = re.search(r"package: name='([^']+)' versionCode='([^']+)' versionName='([^']+)'", badging)
    require(m and m.groups() == (app_id, str(code), version), "APK metadata differs from source")
    cert = subprocess.check_output([str(signer), "verify", "--verbose", "--print-certs", str(apk)], text=True, encoding="utf-8")
    digests = re.findall(r"(?im)^(?:Signer #\d+ |V[0-9.]+ Signer: )certificate SHA-256 digest: ([0-9a-fA-F]+)\s*$", cert)
    require(re.search(r"(?m)^Number of signers: 1\s*$", cert) and len(set(digests)) == 1, "Expected one verified signer")
    digest = digests[0].lower()
    if SIGNED:
        expected = os.environ.get("CERT_SHA256", "").replace(":", "").lower().strip()
        require(re.fullmatch(r"[0-9a-f]{64}", expected) and digest == expected,
                "APK certificate does not match configured release certificate")
    out = ROOT / "dist/release"
    out.mkdir(parents=True, exist_ok=True)
    name = f"PushAwake-{version}.apk" if PUBLISH else f"PushAwake-{version}-REHEARSAL.apk"
    shutil.copy2(apk, out / name)
    sha = hashlib.sha256((out / name).read_bytes()).hexdigest()
    (out / "SHA256SUMS.txt").write_text(f"{sha}  {name}\n", encoding="utf-8", newline="\n")
    info = dict(tag=TAG, revision=revision, applicationId=app_id, versionName=version,
                versionCode=code, signerSha256=digest, apkSha256=sha,
                publication=PUBLISH, prerelease=os.environ.get("PRERELEASE") == "true")
    (out / "build-info.json").write_text(json.dumps(info, indent=2) + "\n", encoding="utf-8")
    status = "Publication build" if PUBLISH else "REHEARSAL ONLY - not for distribution"
    release_notes = ROOT / "docs/releases" / f"{version}.md"
    summary = release_notes.read_text(encoding="utf-8").strip() if release_notes.is_file() else f"# PushAwake {TAG}"
    notes = (f"{summary}\n\n{status}\n\n"
             f"{os.environ.get('HIGHLIGHTS', '').strip()}\n\n"
             f"- Revision: {revision}\n- Application ID: {app_id}\n"
             f"- Version code: {code}\n- APK SHA-256: {sha}\n")
    (out / "RELEASE_NOTES.md").write_text(notes, encoding="utf-8")
    print(f"Verified {name}, SHA-256 {sha}")


if __name__ == "__main__":
    require(len(sys.argv) == 2 and sys.argv[1] in ("source", "package"), "Use source or package")
    (source if sys.argv[1] == "source" else package)()
