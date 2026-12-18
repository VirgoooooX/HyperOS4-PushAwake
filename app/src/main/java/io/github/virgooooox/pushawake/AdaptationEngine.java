package io.github.virgooooox.pushawake;
import android.content.Context;
import android.content.SharedPreferences;
import io.github.libxposed.service.XposedService;

/** One shared scanner for foreground and scheduled checks. No native code in Hooker. */
final class AdaptationEngine {
    record Result(String title,String detail,String source,boolean good,boolean cached,boolean test,boolean newMapping,boolean retry,long version,
                  boolean mcsGood,String mcsSource,String mcsDetail,boolean mcsRetry){
        Result(String title,String detail,String source,boolean good,boolean cached,boolean test,boolean newMapping,boolean retry,long version){
            this(title,detail,source,good,cached,test,newMapping,retry,version,false,"unchecked","",false);
        }
    }
    private record McsResult(boolean good,String source,String detail,boolean changed,boolean retry){}

    private AdaptationEngine(){}
    static synchronized Result check(Context ctx,XposedService service,boolean manual) {
        Result queue=checkQueue(ctx,service,manual);
        McsResult mcs=checkMcs(ctx,service,manual,queue.version());
        return new Result(queue.title(),queue.detail(),queue.source(),queue.good(),queue.cached(),queue.test(),
            queue.newMapping()||mcs.changed(),queue.retry()||mcs.retry(),queue.version(),mcs.good(),mcs.source(),mcs.detail(),mcs.retry());
    }
    private static McsResult checkMcs(Context ctx,XposedService service,boolean manual,long queueVersion){
        boolean good=false;String source="unavailable";
        try {
            var pm=ctx.getPackageManager();long version=pm.getPackageInfo("com.google.android.gms",0).getLongVersionCode();
            if(queueVersion>0&&queueVersion!=version)throw new IllegalStateException("GMS changed");
            var ai=pm.getApplicationInfo("com.google.android.gms",0);
            var prefs=service.getRemotePreferences(MappingStore.PREFS);
            var id=GmsIdentity.snapshot(ai.sourceDir,ai.splitSourceDirs);
            var fixed=McsMapping.audited(version,id);var cached=MappingStore.loadMcs(prefs,version);
            boolean valid=cached!=null&&cached.sameIdentity(version,id);
            boolean test=BuildConfig.DEBUG&&prefs.getBoolean(MappingStore.TEST_DYNAMIC,false);
            good=fixed!=null||valid;
            source=test&&valid?"template-cache(test)":fixed!=null?"static":valid?"template-cache":"unavailable";
            if(!manual&&good)return new McsResult(true,source,valid && fixed==null && McsMapping.ROLES.equals(cached.template())?"协议字段与回调已校验 · 缓存指纹匹配":source+" / identity verified",false,false);
            String attempt=GmsIdentity.textHash(version+"|"+id.codeFingerprint()+"|"+McsMapping.RULE+"|"+BuildConfig.VERSION_CODE);
            var local=ctx.getSharedPreferences("adaptation_state",Context.MODE_PRIVATE);
            if(!manual&&!good&&attempt.equals(local.getString("mcs_rejected","")))
                return new McsResult(false,"unavailable","structure not approved; native fallback",false,false);
            var found=io.github.virgooooox.pushawake.scan.DexKitScanner.scanMcs(ai.sourceDir,ai.splitSourceDirs);
            McsMapping map=null;String detail="candidates="+found.candidates().size();
            if(found.candidates().size()==1){
                try{
                    var e=io.github.virgooooox.pushawake.scan.McsTemplate.inspect(ai.sourceDir,ai.splitSourceDirs,found.candidates().get(0));
                    detail+=" / template="+e.digest().substring(0,12);
                    map=McsMappingVerifier.verify(version,id,e);
                    if(map!=null && McsMapping.ROLES.equals(map.template()))detail+=" / 协议字段与回调已校验";
                    if(map==null)detail+=" / 协议结构未通过校验";
                }catch(io.github.virgooooox.pushawake.scan.McsTemplate.UnreviewedSend e){detail+=" / send template="+e.digest.substring(0,12)+" / not reviewed";}
                catch(IllegalStateException|IllegalArgumentException e){detail+=" / structural rejection";}
            }
            var after=pm.getApplicationInfo("com.google.android.gms",0);
            if(version!=pm.getPackageInfo("com.google.android.gms",0).getLongVersionCode()
                    ||!id.equals(GmsIdentity.snapshot(after.sourceDir,after.splitSourceDirs)))throw new IllegalStateException("GMS changed");
            if(map==null){
                if(!good)local.edit().putString("mcs_rejected",attempt).apply();
                return new McsResult(good,source,detail+(good?" / retained verified mapping":" / native fallback"),false,false);
            }
            boolean changed=!valid||!cached.encode().equals(map.encode());
            if(changed&&!MappingStore.saveMcs(prefs,map))return new McsResult(good,source,"cache write failed",false,true);
            local.edit().remove("mcs_rejected").apply();
            source=test?"template-cache(test)":fixed!=null?"static":"template-cache";
            return new McsResult(true,source,detail+" / verified; "+source,changed&&fixed==null,false);
        }catch(Throwable t){return new McsResult(good,source,t.getClass().getSimpleName()+" / check failed",false,true);}
    }
    private static Result checkQueue(Context ctx,XposedService service,boolean manual) {
        long version=-1;boolean good=false,cached=false,test=false;String source="未适配";
        try {
            var pm=ctx.getPackageManager();var p=pm.getPackageInfo("com.google.android.gms",0);
            var ai=pm.getApplicationInfo("com.google.android.gms",0);version=p.getLongVersionCode();
            var prefs=service.getRemotePreferences(MappingStore.PREFS);
            var id=GmsIdentity.snapshot(ai.sourceDir,ai.splitSourceDirs);
            var audited=GmsMapping.audited(version,id);var stored=MappingStore.load(prefs,version);
            cached=stored!=null&&stored.sameIdentity(version,id);
            test=BuildConfig.DEBUG&&prefs.getBoolean(MappingStore.TEST_DYNAMIC,false);
            good=audited!=null||cached;
            source=test&&cached?"动态缓存（测试）":audited!=null?"静态审计表":cached?"动态缓存":"未适配";
            if(!manual&&good)return new Result("映射已校验",cached && audited==null && GmsMapping.ROLES.equals(stored.template)?"字段与派发分支已校验 · 缓存指纹匹配":"代码指纹匹配；运行状态请以实际检测为准。",source,true,cached,test,false,false,version);
            // Do not repeatedly rescan an already rejected unchanged installation.
            String attempt=GmsIdentity.textHash(version+"|"+id.codeFingerprint()+"|"+GmsMapping.RULE+"|"+BuildConfig.VERSION_CODE);
            SharedPreferences local=ctx.getSharedPreferences("adaptation_state",Context.MODE_PRIVATE);
            if(!manual&&!good&&attempt.equals(local.getString("rejected","")))
                return new Result("结构未适配","该代码版本已拒绝。保留原生投递，等待规则更新。",source,false,false,test,false,false,version);
            var found=io.github.virgooooox.pushawake.scan.DexKitScanner.scan(ai.sourceDir,ai.splitSourceDirs);
            String detail="代码 APK "+found.scannedApks()+" 个 · 候选 "+found.candidates().size();
            GmsMapping mapping=null;
            if(found.candidates().size()==1){
                String candidate=found.candidates().get(0);detail+="\n"+candidate;
                try{
                    var evidence=io.github.virgooooox.pushawake.scan.QueueTemplate.inspect(ai.sourceDir,ai.splitSourceDirs,candidate);
                    detail+="\n模板 "+evidence.digest().substring(0,12);
                    mapping=MappingVerifier.verify(version,id,evidence);
                    if(mapping!=null && GmsMapping.ROLES.equals(mapping.template))detail+="\n字段与派发分支已校验";
                    if(mapping==null)detail+="\n完整模板与关键字段校验均未通过";
                }catch(IllegalStateException|IllegalArgumentException e){detail+="\n结构校验拒绝："+e.getClass().getSimpleName();}
            }
            var after=pm.getApplicationInfo("com.google.android.gms",0);
            if(version!=pm.getPackageInfo("com.google.android.gms",0).getLongVersionCode()||!id.equals(GmsIdentity.snapshot(after.sourceDir,after.splitSourceDirs)))
                throw new IllegalStateException("GMS changed");
            if(mapping==null){
                if(!good)local.edit().putString("rejected",attempt).apply();
                return new Result(found.candidates().size()!=1?"候选不唯一":"结构未适配",detail+"\n"+(good?"保留已有有效映射":"原生投递回退"),source,good,cached,test,false,false,version);
            }
            boolean changed=!cached||!stored.encode().equals(mapping.encode());
            if(changed&&!MappingStore.save(prefs,mapping))
                return new Result("缓存写入失败",detail,source,good,cached,test,false,true,version);
            local.edit().remove("rejected").apply();
            return new Result("映射已校验",detail+"\n映射已保存；实际挂载等待 GMS 确认。",test?"动态缓存（测试）":audited!=null?"静态审计表":"动态缓存",true,true,test,changed&&audited==null,false,version);
        }catch(Throwable t){
            return new Result("适配检查失败",t.getClass().getSimpleName()+" · 未覆盖有效缓存",source,good,cached,test,false,true,version);
        }
    }
}
