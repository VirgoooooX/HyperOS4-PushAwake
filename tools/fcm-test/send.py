import argparse, json, subprocess, time, uuid
from pathlib import Path
import requests
from google.oauth2 import service_account
from google.auth.transport.requests import Request
root=Path(__file__).resolve().parents[2]
(root/"local-research/fcm/runs").mkdir(parents=True,exist_ok=True)
conf=root/"FCM-Test-Config"
a=argparse.ArgumentParser()
a.add_argument("--device",required=True)
a.add_argument("--priority",choices=["normal","high"],default="normal")
a.add_argument("--ttl",type=int,default=600)
a.add_argument("--count",type=int,default=1)
a.add_argument("--interval",type=float,default=10)
args=a.parse_args()
assert 0<=args.ttl<=2419200 and 1<=args.count<=20 and args.interval>=1
def adb(*cmd): return subprocess.check_output(["adb","-s",args.device,"shell",*cmd],text=True,timeout=15).strip()
token=adb("run-as","com.local.fcmtest","cat","files/token")
assert token and len(token)>40 and not any(c.isspace() for c in token),"Registration token unavailable"
cred=service_account.Credentials.from_service_account_file(str(conf/"service-account.json"),scopes=["https://www.googleapis.com/auth/firebase.messaging"])
cred.refresh(Request())
url=f"https://fcm.googleapis.com/v1/projects/{cred.project_id}/messages:send"
for n in range(args.count):
    test_id=uuid.uuid4().hex
    now=int(time.time()*1000)
    data={"message":{"token":token,"data":{"test_id":test_id,"sent_ms":str(now)},"android":{"priority":args.priority.upper(),"ttl":f"{args.ttl}s"}}}
    r=requests.post(url,json=data,headers={"Authorization":"Bearer "+cred.token},timeout=20)
    result={"test_id":test_id,"request_ms":now,"response_ms":int(time.time()*1000),"priority":args.priority,"ttl":args.ttl,"http_status":r.status_code}
    if not r.ok:
        try: result["error_status"]=r.json().get("error",{}).get("status","unknown")
        except ValueError: pass
    with (root/"local-research/fcm/runs/sent.jsonl").open("a",encoding="utf8") as f:f.write(json.dumps(result)+"\n")
    print(json.dumps(result),flush=True)
    if not r.ok:raise SystemExit(1)
    if n+1<args.count:time.sleep(args.interval)
