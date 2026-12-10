package io.github.virgooooox.pushawake;

import android.app.Instrumentation;
import android.os.Bundle;
import android.os.SystemClock;
import io.github.virgooooox.pushawake.scan.DexKitScanner;
import io.github.virgooooox.pushawake.scan.QueueTemplate;
import io.github.virgooooox.pushawake.scan.McsTemplate;

/** Debug-only real APK scanner regression test; no GMS process or config mutations. */
public final class ScanInstrumentation extends Instrumentation {
    private Bundle args;
    private GmsMapping lastMapping;
    private McsMapping lastMcsMapping;
    @Override public void onCreate(Bundle arguments){super.onCreate(arguments);args=arguments;start();}
    private String verify(String apk,String[] splits,long version)throws Exception {
        long start=SystemClock.elapsedRealtime();
        var id=GmsIdentity.snapshot(apk,splits);
        long hashMs=SystemClock.elapsedRealtime()-start;
        var found=DexKitScanner.scan(apk,splits);
        long locateMs=SystemClock.elapsedRealtime()-start-hashMs;
        if(found.candidates().size()!=1)throw new AssertionError("candidate count "+found.candidates().size());
        var e=QueueTemplate.inspect(apk,splits,found.candidates().get(0));
        var map=MappingVerifier.verify(version,id,e);
        if(map==null)throw new AssertionError("template not approved: "+e.digest());
        if(GmsMapping.decode(map.encode())==null)throw new AssertionError("cache serialization");
        if(!map.shouldBypass(5,32768,30,true)||map.shouldBypass(10,32768,30,true))
            throw new AssertionError("per-message policy");
        lastMapping=map;
        return "version="+version+" candidate="+map.descriptor()+" apks="+found.scannedApks()
            +" callers="+e.callers()+" hashMs="+hashMs+" dexkitMs="+locateMs+" totalMs="+(SystemClock.elapsedRealtime()-start)
            +" codeFingerprint="+id.codeFingerprint()+" template="+e.digest()+" fields="+map.target+","+map.priority+","+map.ttl+","+map.presence;
    }
    private String verifyMcs(String apk,String[] splits,long version)throws Exception{
        long start=SystemClock.elapsedRealtime();
        var id=GmsIdentity.snapshot(apk,splits);
        var found=DexKitScanner.scanMcs(apk,splits);
        long locateMs=SystemClock.elapsedRealtime()-start;
        if(found.candidates().size()!=1)throw new AssertionError("MCS candidate count "+found.candidates().size());
        var e=McsTemplate.inspect(apk,splits,found.candidates().get(0));
        var map=McsMappingVerifier.verify(version,id,e);
        if(map==null)throw new AssertionError("MCS template not approved: "+e.digest());
        if(!map.equals(McsMapping.decode(map.encode())))throw new AssertionError("MCS cache serialization");
        var fixed=McsMapping.audited(version,id);
        if(fixed!=null&&!fixed.equals(map))throw new AssertionError("MCS static/dynamic discrepancy");
        if(!id.equals(GmsIdentity.snapshot(apk,splits)))throw new IllegalStateException("APK changed during scan");
        lastMcsMapping=map;
        return "version="+version+" candidate="+e.send()+" apks="+found.scannedApks()
            +" identityAndLocateMs="+locateMs+" totalMs="+(SystemClock.elapsedRealtime()-start)
            +" template="+e.digest()+" statusFields="+map.fields().size();
    }
    @Override public void onStart(){
        Bundle out=new Bundle();
        try{
            var pm=getTargetContext().getPackageManager();
            var p=pm.getPackageInfo("com.google.android.gms",0);
            var app=pm.getApplicationInfo("com.google.android.gms",0);
            // Do not race an automatic adaptation job during an instrumentation run.
            synchronized(AdaptationEngine.class){
                String result=verify(app.sourceDir,app.splitSourceDirs,p.getLongVersionCode());
                out.putString("current",result);
                out.putString("current_mcs",verifyMcs(app.sourceDir,app.splitSourceDirs,p.getLongVersionCode()));
            }
            if(args!=null&&"true".equals(args.getString("cache"))){
                GmsMapping toSave=lastMapping;
                McsMapping mcsToSave=lastMcsMapping;
                var latch=new java.util.concurrent.CountDownLatch(1);
                var ref=new java.util.concurrent.atomic.AtomicReference<io.github.libxposed.service.XposedService>();
                runOnMainSync(()->io.github.libxposed.service.XposedServiceHelper.registerListener(new io.github.libxposed.service.XposedServiceHelper.OnServiceListener(){
                    public void onServiceBind(io.github.libxposed.service.XposedService s){ref.set(s);latch.countDown();}
                    public void onServiceDied(io.github.libxposed.service.XposedService s){}
                }));
                if(!latch.await(10,java.util.concurrent.TimeUnit.SECONDS)||ref.get()==null)throw new IllegalStateException("LSPosed service not bound");
                var prefs=ref.get().getRemotePreferences(MappingStore.PREFS);
                if(!MappingStore.save(prefs,toSave)||MappingStore.load(prefs)==null||!MappingStore.load(prefs).encode().equals(toSave.encode()))
                    throw new IllegalStateException("remote cache readback failed");
                if(!MappingStore.saveMcs(prefs,mcsToSave)||!mcsToSave.equals(MappingStore.loadMcs(prefs)))
                    throw new IllegalStateException("MCS remote cache readback failed");
                if(!prefs.edit().putBoolean(MappingStore.TEST_DYNAMIC,"true".equals(args.getString("dynamic"))).commit())
                    throw new IllegalStateException("test source preference failed");
                out.putString("cache","queue and MCS mappings committed and read back; testDynamic="+prefs.getBoolean(MappingStore.TEST_DYNAMIC,false));
            }
            String old=args==null?null:args.getString("older");
            if(old!=null){out.putString("older",verify(old,null,263032035L));out.putString("older_mcs",verifyMcs(old,null,263032035L));}
            finish(android.app.Activity.RESULT_OK,out);
        }catch(Throwable t){
            out.putString("error",t.getClass().getName()+": "+String.valueOf(t.getMessage()));
            finish(android.app.Activity.RESULT_CANCELED,out);
        }
    }
}
