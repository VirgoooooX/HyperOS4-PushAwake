# Project rules

- PushAwake is an independently maintained HyperOS 4 / Android 17 project. Preserve applicable copyright notices, attribution and GPL-3.0.
- Keep GMS connection protection, per-app HyperOS wake policy, and per-app GMS immediate policy separate.
- Immediate must be a subset of wake; fail back to original methods when config/version/target/signature is unknown.
- Never change payload, priority or TTL for the current queue-bypass approach. Respect explicit force-stop. Do not disable Doze permanently or permanently whitelist target apps.
- Only log package, numeric priority, stage, result and timestamp. Do not log payloads, tokens, account identifiers or raw GMS records.
- Do not retain retired module APKs or rollback source snapshots. Never activate overlapping modules together.
- Build and verify APK, then validate on real USB-connected phone; distinguish forced-idle tests from natural idle. Restore battery simulation after testing.

## Version adaptation
- DexKit and DEX instruction verification belong to the management App worker only. Hooker reads fingerprint-bound verified mapping records; do not load scanner/native libraries in GMS or system_server.
- A unique anchor candidate is not enough. Require reviewed structural template/field roles/TTL mask and matching code identity; unknown structures fail back to native GMS delivery. Maintain distinct static vs verified dynamic cache sources.
- Preserve per-message effective priority/TTL guards, do not classify apps permanently by observed priority. No global Doze spoof.
- Do not automatically restart/force-stop GMS or reboot the phone; ask for normal reload as needed. Keep debug dynamic override opt-in and restore static-first after tests. Separate on-device scanning, hook mount, notification delivery, and natural standby evidence.

## Repository layout
- Production code: app/. Hidden API compile-only stubs: hiddenapi/. Maintained checks: gradlew.bat verifyLogic.
- FCM tools: tools/fcm-test/. Credentials and experiment data stay local.
- Do not reintroduce retired WorkSource or legacy observation code or tests. Historical reports and evidence belong together in local-research/; keep required attribution and research evidence. Keep docs/ limited to current maintained project documentation.
- Never move or delete active experiment data. All research belongs in local-research/; new FCM runs go in local-research/fcm/runs/. Root build/ contains generated reports only. Gradle clean must never erase research.
- Push only to origin (VirgoooooX/HyperOS4-PushAwake).
- Release: push a version tag only with explicit maintainer approval; manual workflow defaults to publish=false. Preserve license and attribution. See docs/RELEASING.md.
