import argparse, json, subprocess, time, uuid, datetime, ctypes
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
a.add_argument("--ttl",type=int,default=3600)
a.add_argument("--hours",type=int,choices=[2,3],default=3)
a.add_argument("--minutes",type=int,choices=[60,90,120],default=None)
a.add_argument("--experiment",action="store_true")

args=a.parse_args()
assert 0<=args.ttl<=2419200
def adb(*cmd): return subprocess.check_output(["adb","-s",args.device,"shell",*cmd],text=True,timeout=15).strip()
token=adb("run-as","com.local.fcmtest","cat","files/token")
assert token and len(token)>40 and not any(c.isspace() for c in token),"Registration token unavailable"
cred=service_account.Credentials.from_service_account_file(str(conf/"service-account.json"),scopes=["https://www.googleapis.com/auth/firebase.messaging"])
cred.refresh(Request())
url=f"https://fcm.googleapis.com/v1/projects/{cred.project_id}/messages:send"

# One ADB read at startup; all later messages go directly to FCM.
# Normal at 10,20,...,180 min. High at 15,45,...,165 min.
# Stagger to avoid high-priority wakeups coinciding with normal tests.
duration=args.minutes if args.minutes is not None else args.hours*60
plan=sorted([(m,"normal") for m in range(10,duration+1,10)]+[(m,"high") for m in range(15,duration+1,30)])
run_id=datetime.datetime.now().strftime("%Y%m%d-%H%M%S")
log=root/"local-research/fcm/runs"/("fcm-natural-"+run_id+".jsonl")
def record(obj):
    with log.open("a",encoding="utf8") as f:f.write(json.dumps(obj)+"\n")
    print(json.dumps(obj),flush=True)
start=time.monotonic()
wall=int(time.time()*1000)
record({"stage":"start","run_id":run_id,"start_ms":wall,"planned_count":len(plan),"duration_hours":duration/60,"duration_minutes":duration,"ttl":args.ttl,"policy":"wake-immediate-mcs-cloud" if args.experiment else "wake-immediate","adb_after_start":False})
# Prevent computer idle sleep for this process only; do not keep display on.
ctypes.windll.kernel32.SetThreadExecutionState(0x80000001)
try:
    for minute,priority in plan:
        delay=start+minute*60-time.monotonic()
        if delay>0:time.sleep(delay)
        test_id=uuid.uuid4().hex
        result={"stage":"send","run_id":run_id,"test_id":test_id,"planned_minute":minute,"request_ms":int(time.time()*1000),"priority":priority,"ttl":args.ttl}
        try:
            if not cred.valid:cred.refresh(Request())
            data={"message":{"token":token,"data":{"test_id":test_id,"sent_ms":str(result["request_ms"])},"android":{"priority":priority.upper(),"ttl":f"{args.ttl}s"}}}
            r=requests.post(url,json=data,headers={"Authorization":"Bearer "+cred.token},timeout=20)
            result["http_status"]=r.status_code
            if not r.ok:
                try:result["error_status"]=r.json().get("error",{}).get("status","unknown")
                except ValueError:pass
        except Exception as e:result["error_type"]=type(e).__name__
        result["response_ms"]=int(time.time()*1000)
        record(result)
        if result.get("http_status") in (401,403,404):break
finally:
    ctypes.windll.kernel32.SetThreadExecutionState(0x80000000)
    record({"stage":"end","run_id":run_id,"end_ms":int(time.time()*1000)})
