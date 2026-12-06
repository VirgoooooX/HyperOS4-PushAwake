import subprocess as sp, time, json, re, pathlib, sys, datetime, argparse
root=pathlib.Path(__file__).resolve().parents[2]
(root/"local-research/fcm/runs").mkdir(parents=True,exist_ok=True)
parser=argparse.ArgumentParser(description="Controlled USB Doze matrix; restores battery and force-idle state")
parser.add_argument("--device", required=True)
parser.add_argument("--group", required=True, choices=["wake-only","wake-immediate","native-app"])
parser.add_argument("--repeat", type=int, default=1, choices=range(1,6))
args=parser.parse_args()
py=pathlib.Path(sys.executable)
sent=root/'local-research/fcm/runs/sent.jsonl'
out=root/'local-research/fcm/runs'/('fcm-matrix-'+args.group+'-'+datetime.datetime.now().strftime('%Y%m%d-%H%M%S')+'.jsonl')
def adb(*a): return sp.check_output(['adb','-s',args.device,'shell',*a],text=True,timeout=12,stderr=sp.STDOUT).strip()
def state():
 s=adb('dumpsys','deviceidle')
 return dict(re.findall(r'(m(?:State|LightState|Charging|ScreenOn|ForceIdle))=(\w+)',s))
def emit(stage,**kw):
 v=dict(stage=stage,group=args.group,time=datetime.datetime.now().isoformat(timespec='milliseconds'),**kw)
 with out.open('a',encoding='utf8') as f:f.write(json.dumps(v)+'\n')
 print(json.dumps(v),flush=True)
def received():
 try: return {x['test_id']:x for x in map(json.loads,adb('run-as','com.local.fcmtest','cat','files/received.jsonl').splitlines())}
 except sp.CalledProcessError: return {}
def send(label,priority,expected):
 before=state()
 if before['mScreenOn']!='false' or before['mState']!=expected[0] or (expected[1] and before['mLightState']!=expected[1]):
  emit('invalid_state',label=label,state=before);return None
 v=sp.run([str(py),str(pathlib.Path(__file__).resolve().with_name('send.py')),'--device',args.device,'--priority',priority,'--ttl','600','--count','1'],capture_output=True,text=True,timeout=40)
 if v.returncode: emit('send_failed',label=label,code=v.returncode);return None
 d=json.loads(v.stdout.strip().splitlines()[-1]);emit('sent',label=label,before=before,**d)
 time.sleep(3)
 r=received().get(d['test_id']);emit('observe',label=label,id=d['test_id'],received=r,state=state())
 return d['test_id']
def check(label,ids):
 r=received()
 emit('checkpoint',label=label,state=state(),receipts={i:r.get(i) for i in ids if i})
def enter(kind):
 adb('dumpsys','deviceidle','force-idle',kind)
 time.sleep(.6)
 s=state();emit('enter_'+kind,state=s)
 return s

initial=state();emit('initial_v2',state=initial)
assert initial['mCharging']=='true' and initial['mForceIdle']=='false'
assert 'UPDATES STOPPED' not in adb('dumpsys','battery')
assert adb('dumpsys','deviceidle','enabled','deep')=='1' and adb('dumpsys','deviceidle','enabled','light')=='1'
def sleep_screen():
 for _ in range(5):
  adb('input','keyevent','223')
  time.sleep(.65)
  if state()['mScreenOn']=='false':return True
 return False
def restore():
 adb('dumpsys','deviceidle','unforce')
 adb('dumpsys','battery','reset')
try:
 for kind,priority in [('light','normal'),('light','high'),('deep','normal'),('deep','high')]*args.repeat:
  label=kind+'_'+priority
  ids=[]
  try:
   adb('dumpsys','battery','unplug','-f')
   time.sleep(1)
   if not sleep_screen():emit('screen_off_failed',label=label,state=state());continue
   s=enter(kind)
   if s['mScreenOn']!='false':
    sleep_screen();s=enter(kind)
   if kind=='light' and (s['mLightState']!='IDLE' or s['mState']=='IDLE'):emit('light_not_reached',state=s);continue
   expected=('IDLE',None) if kind=='deep' else (s['mState'],'IDLE')
   i=send(label,priority,expected);ids=[i]
   if not i:continue
   time.sleep(5)
   check(label+'_before_exit',ids)
   # Keep screen off for exit test where possible.
   sleep_screen()
   adb('dumpsys','deviceidle','unforce')
   if kind=='deep' and state()['mState']=='IDLE':
    adb('dumpsys','deviceidle','step','deep')
    time.sleep(3);check(label+'_maintenance',ids)
  finally:
   restore()
   time.sleep(2)
   check(label+'_after_restore',ids)
finally:
 restore()
 emit('final_v2',state=state())
