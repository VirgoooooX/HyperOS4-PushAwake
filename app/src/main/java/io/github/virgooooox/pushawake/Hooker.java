// SPDX-License-Identifier: GPL-3.0-only
// Derived from XakumX/FCM-Fix-for-HyperOS4 (8950401), originally adapted from
// Howard20181/HyperOS_FCM_Live. Modified for PushAwake, December 2026.

package io.github.virgooooox.pushawake;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.os.PowerExemptionManager;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * HyperOS 4 (Android 17) 谷歌推送修复模块 —— 基于 Redmi K90 Ultra (OS 4.0.x) 的
 * miui-services.jar / PowerKeeper.apk 反编译结果精确适配,无 GUI。
 *
 * <p>修复链路:
 * <ul>
 *   <li><b>GMS 长连接</b>:关闭 {@code mGmsLimitEnabled} + 强制 {@code updateGmsNetStatus}
 *       为不限制 → 阻止"移出 Aurogon 白名单 + QuickFreeze"限制链;</li>
 *   <li><b>QuickFreeze 豁免</b>:三时机(constructor / updateCloudAllowList /
 *       getNoRestrictApps)把 GMS 补进 {@code mAllowList} 与 {@code mNoRestrictAppSet},
 *       并调用 {@code TransfermLocalAllowList} 同步 native;</li>
 *   <li><b>待机断网豁免</b>:拦截 {@code AppStandbyController.updateRuleForUidLocked}
 *       与 {@code DeviceIdlePolicyHelper.r} 对 GMS 的下发,避免熄屏待机时 GMS 被
 *       标记 inactive 而断网(表现为 err:3 连接被拒、断开数小时);</li>
 *   <li><b>广播投递</b>:{@code isAllowBroadcast}/{@code deferBroadcastForMiui} 放行
 *       c2dm 与 4 个重连广播;{@code checkImmobulusModeRestrict} 让 FCM 广播在
 *       LaunchMode 下也解冻目标应用;</li>
 *   <li><b>黑白名单</b>:{@code ListAppsManager} static 黑名单移除 GMS、白名单放行,
 *       {@code AwareResourceControl} 断网黑名单移除 GMS,{@code ProcessPolicy} 白名单补 GMS;</li>
 *   <li><b>唤醒目标</b>:{@code checkApplicationAutoStart} / {@code isAllowStartService}
 *       放行 GMS 广播与 FCM 服务启动,AMS 广播为目标应用加临时电量豁免（不强制启动已停止应用）。</li>
 * </ul>
 *
 * <p>所有方法查找带"候选名 + 参数弹性匹配 + 逐块 try/catch"回退(见 {@link Utils}),
 * 每个 hook 成败分别输出 {@code [OK]}/{@code [FAIL]} 日志便于 OTA 后排查。
 */
@SuppressLint("PrivateApi")
public class Hooker extends XposedModule {
    private static final String TAG = "PushAwake";
    private volatile android.content.SharedPreferences policyPrefs;
    private android.content.SharedPreferences policyPrefs() {
        try {
            if (policyPrefs == null) policyPrefs = getRemotePreferences(Policy.PREFS);
            return policyPrefs;
        } catch (Throwable t) { return null; }
    }
    private boolean wakeAllowed(Object pkg) {
        return pkg instanceof String name && Policy.wake(policyPrefs(), name);
    }
    private boolean immediateAllowed(Object pkg) {
        return pkg instanceof String name && Policy.immediate(policyPrefs(), name);
    }
    private static String intentTarget(Intent it) {
        if (it.getComponent() != null) return it.getComponent().getPackageName();
        return it.getPackage();
    }
    private boolean monitorEnabled() { return BuildConfig.DEBUG && Policy.monitor(policyPrefs()); }
    private void event(String stage, String pkg, int priority, String result) {
        if (pkg != null && monitorEnabled()) {
            // Metadata only. No message body, token, or notification content.
            log(Log.INFO, TAG, "[HFCM] stage=" + stage + " pkg=" + pkg
                    + " priority=" + priority + " result=" + result);
        }
    }
    private void trace(String message) {
        log(Log.INFO, TAG, "[FCM_DIAG] " + message);
    }
    private static final List<String> CN_DEFER_BROADCAST = Arrays.asList(
            "com.google.android.intent.action.GCM_RECONNECT",
            "com.google.android.gcm.DISCONNECTED",
            "com.google.android.gcm.CONNECTED",
            "com.google.android.gms.gcm.HEARTBEAT_ALARM");
    private static final String ACTION_REMOTE_INTENT = "com.google.android.c2dm.intent.RECEIVE";
    private static final String ACTION_MESSAGING_EVENT = "com.google.firebase.MESSAGING_EVENT";
    private static final String GMS_PACKAGE_NAME = "com.google.android.gms";
    private static final String GMS_PERSISTENT_PROCESS_NAME = "com.google.android.gms.persistent";

    /** 热重载用:本次安装的 hook id 集合。 */
    private final Set<String> hookedIds = new HashSet<>();

    private record PackageClassLoader(String packageName, ClassLoader classLoader) {
    }

    private PackageClassLoader param;
    private long installedGmsVersion = -1;
    private String installedGmsBase;
    private String[] installedGmsSplits;

    // ---------------- 工具 ----------------

    /**
     * 安装 hook 并登记唯一 id(热重载时同 id 会被原子替换,避免重复挂载)。
     * id 由 方法名 / 类简名+参数个数 派生,天然唯一。
     */
    private XposedInterface.HookBuilder hb(Executable exec) {
        var builder = hook(exec);
        if (getApiVersion() >= 102) {
            String id = exec instanceof Method m
                    ? m.toGenericString()
                    : "ctor-" + exec.getDeclaringClass().getSimpleName() + "-" + exec.getParameterCount();
            builder.setId(id);
            hookedIds.add(id);
        }
        return builder;
    }

    private final java.util.concurrent.ConcurrentHashMap<String,String> reportedHealth=new java.util.concurrent.ConcurrentHashMap<>();
    private void health(String check,String state,String detail){
        String safe=detail.replaceAll("[^A-Za-z0-9_.:=/-]","_");
        if(safe.length()>180)safe=safe.substring(0,180);
        String signature=state+":"+safe;
        if(signature.equals(reportedHealth.put(check,signature)))return;
        try{log(Log.INFO,TAG,"[PUSHAWAKE_STATUS] build="+BuildConfig.VERSION_CODE+" check="+check+" state="+state+" detail="+safe);}catch(Throwable ignored){}
    }
    private String healthCheck(String what){
        if(what.startsWith("GreezeManagerService.updateGmsNetStatus"))return "gms_network";
        if(what.startsWith("GreezeManagerService.isAllowBroadcast"))return "broadcast_allow";
        if(what.startsWith("GreezeManagerService.checkImmobulusModeRestrict"))return "immobulus";
        if(what.endsWith(".checkApplicationAutoStart")||what.equals("checkApplicationAutoStart"))return "autostart";
        if(what.startsWith("ActivityManagerService.broadcastIntent")||what.startsWith("AMS broadcast"))return "ams";
        if(what.startsWith("AppStandbyController.updateRuleForUidLocked"))return "standby_rule";
        if(what.startsWith("DeviceIdlePolicyHelper."))return "standby_network";
        if(what.startsWith("GlobalFeatureConfigureHelper.getDozeWhiteListApps"))return "doze_whitelist";
        return null;
    }
    private void hookOk(String what) {
        log(Log.INFO, TAG, "[OK] hooked " + what);
        String check=healthCheck(what);
        if(check!=null)health(check,"mounted","hook_installed");
    }

    private void hookFail(String what, Throwable t) {
        // Keep diagnostics to exception type; do not expose arbitrary exception messages.
        log(Log.ERROR, TAG, "[FAIL] " + what + " -> " + t.getClass().getSimpleName());
        String check=healthCheck(what);
        if(check!=null)health(check,"failed",t.getClass().getSimpleName());
    }

    private static boolean hasStringArg(List<Object> args, String value) {
        for (Object a : args) {
            if (value.equals(a)) return true;
        }
        return false;
    }

    private static boolean hasAnyDeferAction(List<Object> args) {
        for (Object a : args) {
            if (a instanceof String s && CN_DEFER_BROADCAST.contains(s)) return true;
        }
        return false;
    }

    /** 判断 action 是否为 FCM 推送/重连相关(c2dm、MESSAGING_EVENT 或 4 个重连广播)。 */
    private static boolean isFcmAction(String action) {
        return ACTION_REMOTE_INTENT.equals(action)
                || ACTION_MESSAGING_EVENT.equals(action)
                || CN_DEFER_BROADCAST.contains(action);
    }

    /**
     * 判断对象是否为 GMS 发出的 c2dm 广播记录(BroadcastRecord)。
     * 传入预解析字段以避开热路径上的反射查找(字段为 null 时回退按名字反射)。
     */
    private boolean isGmsC2dmRecord(Object obj, Field intentField, Field callerField) {
        if (obj == null) return false;
        Object intent;
        Object caller;
        if (intentField != null) {
            try {
                intent = intentField.get(obj);
            } catch (Throwable t) {
                return false;
            }
            caller = fieldValue(callerField, obj, "callerPackage", "callerPkg", "callingPackage");
        } else {
            intent = Utils.getFieldOrNull(obj, "intent");
            caller = Utils.getFieldOrNull(obj, "callerPackage", "callerPkg", "callingPackage");
        }
        if (!(intent instanceof Intent it) || !ACTION_REMOTE_INTENT.equals(it.getAction())) return false;
        return (GMS_PACKAGE_NAME.equals(caller) || GMS_PERSISTENT_PROCESS_NAME.equals(caller)) && wakeAllowed(intentTarget(it));
    }

    /** 优先用预解析字段取值,失败再按候选名反射取值。 */
    private static Object fieldValue(Field field, Object obj, String... fallbackNames) {
        if (field != null) {
            try {
                return field.get(obj);
            } catch (Throwable ignored) {
            }
        }
        return Utils.getFieldOrNull(obj, fallbackNames);
    }

    private boolean isFcmIntent(Object arg) {
        if (!(arg instanceof Intent intent)) return false;
        String action = intent.getAction();
        return (ACTION_REMOTE_INTENT.equals(action) || ACTION_MESSAGING_EVENT.equals(action)) && wakeAllowed(intentTarget(intent));
    }

    private boolean hasFcmIntentArg(List<Object> args) {
        for (Object a : args) {
            if (isFcmIntent(a)) return true;
        }
        return false;
    }

    private boolean hasGmsC2dmRecordArg(List<Object> args, Field intentField, Field callerField) {
        for (Object a : args) {
            if (isGmsC2dmRecord(a, intentField, callerField)) return true;
        }
        return false;
    }

    /** 把所有 Boolean 参数强制置 false,返回是否有 Boolean 参数。 */
    private static boolean forceBooleanArgsFalse(Object[] args) {
        boolean has = false;
        for (int i = 0; i < args.length; i++) {
            if (args[i] instanceof Boolean) {
                args[i] = Boolean.FALSE;
                has = true;
            }
        }
        return has;
    }

    // ---------------- 生命周期 ----------------

    @Override
    public void onSystemServerStarting(@NonNull SystemServerStartingParam param) {
        var classLoader = param.getClassLoader();
        this.param = new PackageClassLoader("system", classLoader);
        log(Log.INFO, TAG, "[LOAD] PushAwake loading in system_server, api=" + getApiVersion());
        try {
            hookSystemServer(classLoader);
        } catch (Throwable tr) {
            hookFail("SystemServer", tr);
        }
    }

    private void hookSystemServer(ClassLoader classLoader) {
        try { hookNightFreeze(classLoader); }
        catch(Throwable t){ hookFail("NightFreeze",t); health("night_freeze","failed","signature_or_install"); }
        try {
            hookGreezeManagerService(classLoader);
        } catch (Throwable t) {
            hookFail("GreezeManagerService", t);
        }
        try {
            hookAurogonImmobulusMode(classLoader);
        } catch (Throwable t) {
            hookFail("AurogonImmobulusMode", t);
        }
        try {
            hookDomesticPolicyManager(classLoader);
        } catch (Throwable t) {
            hookFail("DomesticPolicyManager", t);
        }
        try {
            hookListAppsManager(classLoader);
        } catch (Throwable t) {
            hookFail("ListAppsManager", t);
        }
        try {
            hookAutoStartChecks(classLoader);
        } catch (Throwable t) {
            hookFail("AutoStartChecks", t);
        }
        try {
            hookProcessPolicy(classLoader);
        } catch (Throwable t) {
            hookFail("ProcessPolicy", t);
        }
        try {
            hookAwareResourceControl(classLoader);
        } catch (Throwable t) {
            hookFail("AwareResourceControl", t);
        }
        try {
            hookActivityManagerService(classLoader);
        } catch (Throwable t) {
            hookFail("ActivityManagerService", t);
        }
    }

    // Boot-scoped policy: the native alarm is created at boot, so do not change
    // its semantics halfway through a running system_server.
    private volatile boolean nightHooksReady;
    private NightFreezePolicy bootNightPolicy;
    private synchronized NightFreezePolicy nightPolicy(){
        if(!nightHooksReady)return NightFreezePolicy.NATIVE;
        if(bootNightPolicy==null){
            try{
                var p=policyPrefs();
                bootNightPolicy=p==null?NightFreezePolicy.NATIVE:
                    NightFreezePolicy.parse(p.getString(NightFreezePolicy.KEY,"system"));
                health("night_freeze","ready",p==null?"native_prefs_unavailable":bootNightPolicy.encode());
            }catch(Throwable t){
                bootNightPolicy=NightFreezePolicy.NATIVE;
                health("night_freeze","ready","native_prefs_invalid");
            }
        }
        return bootNightPolicy;
    }
    private void hookNightFreeze(ClassLoader loader) throws Throwable {
        // Only the ROM whose native implementation was audited.
        if(!"OS4.0.4.0.XPBCNXM".equals(Build.VERSION.INCREMENTAL)){
            health("night_freeze","unavailable","unreviewed_rom");return;
        }
        Class<?> a=Class.forName("com.miui.server.greeze.AurogonImmobulusMode",false,loader);
        Class<?> e=Class.forName("com.miui.server.greeze.power.EventReceiver",false,loader);
        Class<?> x=Class.forName("com.miui.server.greeze.power.ActionExecute",false,loader);
        Method predicate=a.getDeclaredMethod("isNightDeepIdleStationary");
        Method deep=a.getDeclaredMethod("isDeviceInDeepIdle");
        Field service=a.getDeclaredField("mGreezeService");
        Method strategy=service.getType().getDeclaredMethod("getPowerStrategyMode");
        Method screen=strategy.getReturnType().getDeclaredMethod("getScreenOnOff");
        Method next=e.getDeclaredMethod("nextNightTriggerMillis");
        Method execute=x.getDeclaredMethod("dealNightFreeze");
        if(predicate.getReturnType()!=boolean.class||deep.getReturnType()!=boolean.class||
           screen.getReturnType()!=boolean.class||next.getReturnType()!=long.class||
           execute.getReturnType()!=void.class)throw new NoSuchMethodException("night signatures");
        for(Method m:new Method[]{predicate,deep,strategy,screen,next,execute}){
            if(java.lang.reflect.Modifier.isStatic(m.getModifiers()))throw new NoSuchMethodException("night static");
            m.setAccessible(true);
        }
        service.setAccessible(true);
        hb(predicate).intercept(chain->{
            NightFreezePolicy p=nightPolicy();
            if(p.mode()==NightFreezePolicy.SYSTEM)return chain.proceed();
            if(!p.now())return false;
            try{
                Object self=chain.getThisObject();
                return Boolean.TRUE.equals(deep.invoke(self))&&
                    Boolean.FALSE.equals(screen.invoke(strategy.invoke(service.get(self))));
            }catch(Throwable t){return chain.proceed();}
        });
        hb(next).intercept(chain->{
            NightFreezePolicy p=nightPolicy();
            if(p.mode()!=NightFreezePolicy.CUSTOM)return chain.proceed();
            return p.nextStart(java.util.Calendar.getInstance());
        });
        hb(execute).intercept(chain->{
            NightFreezePolicy p=nightPolicy();
            if(p.mode()!=NightFreezePolicy.SYSTEM&&!p.now())return null;
            return chain.proceed();
        });
        for(Method m:new Method[]{predicate,next,execute})deoptimize(m);
        nightHooksReady=true;
        health("night_freeze","mounted","boot_scoped");
    }

    @Override
    public void onPackageReady(@NonNull PackageReadyParam param) {
        if (!param.isFirstPackage()) return;
        var packageName = param.getPackageName();
        var classLoader = param.getClassLoader();
        if (GMS_PACKAGE_NAME.equals(packageName)) {
            Object version = Utils.getFieldOrNull(param.getApplicationInfo(), "longVersionCode", "versionCode");
            if (version instanceof Number n) installedGmsVersion = n.longValue();
            installedGmsBase = param.getApplicationInfo().sourceDir;
            installedGmsSplits = param.getApplicationInfo().splitSourceDirs;
        }
        this.param = new PackageClassLoader(packageName, classLoader);
        try {
            hookPackage(packageName, classLoader);
        } catch (Throwable tr) {
            hookFail("package " + packageName, tr);
        }
    }

    // Experimental per-message Doze queue opt-out for the verified GMS 26.45.31 layout.
    private void hookGmsQueueDiagnostics(ClassLoader loader, GmsMapping mapping) throws Throwable {
        if (mapping == null || mapping.version != installedGmsVersion) return;
        Class<?> msg = Class.forName(mapping.messageClass, false, loader);
        Class<?> queue = Class.forName(mapping.queueClass, false, loader);
        Field target = msg.getDeclaredField(mapping.target);
        Field priority = msg.getDeclaredField(mapping.priority);
        Field presence = msg.getDeclaredField(mapping.presence);
        Field ttl = msg.getDeclaredField(mapping.ttl);
        if (target.getType()!=String.class || priority.getType()!=int.class
                || presence.getType()!=int.class || ttl.getType()!=int.class
                || java.lang.reflect.Modifier.isStatic(target.getModifiers())
                || java.lang.reflect.Modifier.isStatic(priority.getModifiers())
                || java.lang.reflect.Modifier.isStatic(presence.getModifiers())
                || java.lang.reflect.Modifier.isStatic(ttl.getModifiers()))
            throw new NoSuchFieldException("Unexpected GMS message layout");
        target.setAccessible(true); priority.setAccessible(true);
        presence.setAccessible(true); ttl.setAccessible(true);
        Method enqueue = queue.getDeclaredMethod(mapping.queueMethod, msg);
        if (enqueue.getReturnType()!=boolean.class || java.lang.reflect.Modifier.isStatic(enqueue.getModifiers()))
            throw new NoSuchMethodException("Unexpected GMS queue signature");
        hb(enqueue).intercept(chain -> {
            String pkg=null; int prio=-1; boolean bypass=false;
            try {
                Object message=chain.getArg(0);
                pkg=(String)target.get(message); prio=priority.getInt(message);
                bypass=mapping.shouldBypass(prio,presence.getInt(message),ttl.getInt(message),immediateAllowed(pkg));
            } catch (Throwable error) {
                try { trace("GMS queue check failed: "+error.getClass().getSimpleName()); } catch(Throwable ignored) {}
            }
            if (bypass) {
                try { event("queue",pkg,prio,"bypass"); } catch(Throwable ignored) {}
                return false;
            }
            Object result=chain.proceed();
            try { event("queue",pkg,prio,Boolean.TRUE.equals(result)?"queued":"not_queued"); } catch(Throwable ignored) {}
            return result;
        });
        deoptimize(enqueue);
        hookOk("GMS "+mapping.descriptor()+" configurable queue opt-out");
        if(!monitorEnabled() || mapping.dispatchClass==null) return;
        try {
            Class<?> manager=Class.forName(mapping.dispatchClass,false,loader);
            Class<?> wake=Class.forName(mapping.dispatchWake,false,loader);
            Class<?> extras=Class.forName(mapping.dispatchExtras,false,loader);
            Method send=manager.getDeclaredMethod(mapping.dispatchMethod,msg,boolean.class,wake,extras);
            hb(send).intercept(chain -> {
                if(monitorEnabled())try{
                    Object message=chain.getArg(0);
                    event("dispatch",(String)target.get(message),priority.getInt(message),"attempt");
                } catch(Throwable ignored){}
                return chain.proceed();
            });
            deoptimize(send);
            hookOk("GMS "+mapping.dispatchClass+"."+mapping.dispatchMethod+" metadata monitor");
            health("dispatch","mounted","hook_installed");
        } catch(Throwable t){hookFail("GMS dispatch monitor",t);health("dispatch","failed",t.getClass().getSimpleName());}
    }

    // Local diagnostic build. Only audited GMS code; never alter control messages or Doze.
    private boolean mcsAttachAttempted;
    private static final class McsObservation {
        Object builder;
    }
    private final ThreadLocal<McsObservation> mcsObservation = new ThreadLocal<>();
    private void mcsEvent(String stage, String result) {
        try {
            log(Log.INFO, TAG, "[MCS_DIAG] pkg=" + GMS_PACKAGE_NAME
                    + " stage=" + stage + " result=" + result);
        } catch (Throwable ignored) {}
    }
    private void hookMcsDiagnostics(ClassLoader loader) {
        if (mcsAttachAttempted) return;
        mcsAttachAttempted = true;
        try {
            Class<?> observer=Class.forName("cqbm",false,loader);
            Class<?> client=Class.forName("cqem",false,loader);
            Class<?> helper=Class.forName("cpxu",false,loader);
            Class<?> builder=Class.forName("igdx",false,loader);
            Class<?> message=Class.forName("jpeb",false,loader);
            Class<?> future=Class.forName("grnh",false,loader);
            Method state=observer.getDeclaredMethod("a",int.class);
            Method gate=client.getDeclaredMethod("w");
            Method construct=helper.getDeclaredMethod("f",builder,String.class,String.class);
            Method send=client.getDeclaredMethod("g",message);
            Field z=client.getDeclaredField("z");
            if(state.getReturnType()!=void.class||gate.getReturnType()!=boolean.class
                    ||construct.getReturnType()!=void.class||send.getReturnType()!=future
                    ||z.getType()!=Long.class||!message.isAssignableFrom(builder)
                    ||java.lang.reflect.Modifier.isStatic(state.getModifiers())
                    ||java.lang.reflect.Modifier.isStatic(gate.getModifiers())
                    ||!java.lang.reflect.Modifier.isStatic(construct.getModifiers())
                    ||java.lang.reflect.Modifier.isStatic(send.getModifiers())
                    ||java.lang.reflect.Modifier.isStatic(z.getModifiers()))
                throw new IllegalStateException("MCS signature mismatch");
            z.setAccessible(true);
            // Sub-hooks stay inert unless the outer audited observer is executing.
            hb(gate).intercept(chain -> {
                Object result=chain.proceed();
                if(mcsObservation.get()!=null)try {
                    Long v=(Long)z.get(chain.getThisObject());
                    String bucket=v==null?"null":v>0?"positive":v==0?"zero":"negative";
                    mcsEvent("gate", (Boolean.TRUE.equals(result)?"true":"false")+"_z_"+bucket);
                }catch(Throwable ignored){}
                return result;
            });
            hb(construct).intercept(chain -> {
                Object result=chain.proceed();
                McsObservation o=mcsObservation.get();
                if(o!=null && "DozeNotification".equals(chain.getArg(1))
                        && "false".equals(chain.getArg(2))) {
                    o.builder=chain.getArg(0);
                    mcsEvent("control_construct","doze_false");
                }
                return result;
            });
            hb(send).intercept(chain -> {
                McsObservation o=mcsObservation.get();
                boolean match=o!=null && o.builder!=null && o.builder==chain.getArg(0);
                if(match)mcsEvent("control_submit","doze_false");
                Object result=chain.proceed();
                if(match)mcsEvent("control_return","returned_not_wire_confirmation");
                return result;
            });
            for(Method m:new Method[]{gate,construct,send,state})deoptimize(m);
            hb(state).intercept(chain -> {
                Object arg=chain.getArg(0);
                if(!(arg instanceof Integer i)||(i!=4&&i!=5))return chain.proceed();
                McsObservation previous=mcsObservation.get();
                mcsObservation.set(new McsObservation());
                mcsEvent("doze_event","event_"+i);
                try { return chain.proceed(); }
                finally {
                    if(previous==null)mcsObservation.remove();else mcsObservation.set(previous);
                }
            });
            health("mcs_diag","mounted","audited_observer_only");
        }catch(Throwable t){
            health("mcs_diag","failed",t.getClass().getSimpleName());
        }
    }


    // Read-only MCS status observer for the exact audited GMS identity.
    private boolean mcsStatusAttachAttempted;
    private volatile boolean mcsCloudReady;
    private final ThreadLocal<Object> mcsOutboundBuilder = new ThreadLocal<>();
    private boolean mcsCloudEnabled() {
        try {
            android.content.SharedPreferences prefs=policyPrefs();
            return prefs!=null && McsPolicy.enabled(prefs.getBoolean(McsPolicy.ENABLED,false),mcsCloudReady);
        } catch(Throwable ignored){return false;}
    }
    private void hookMcsCloud(ClassLoader loader, Method send, Class<?> builder,
            Class<?> proto, McsStatusField[] fields, McsMapping map,String source) {
        try {
            Class<?> base=Class.forName(map.base(),false,loader);
            Class<?> message=Class.forName(map.message(),false,loader);
            Field backing=base.getDeclaredField(map.backing());
            Method finish=base.getDeclaredMethod(map.finish());
            Method bridge=base.getDeclaredMethod(map.bridge());
            Method copy=base.getDeclaredMethod(map.copy());
            Method mutable=message.getDeclaredMethod(map.mutable());
            if(!builder.isAssignableFrom(base)||!proto.isAssignableFrom(message)
                    ||backing.getType()!=message||finish.getReturnType()!=message
                    ||bridge.getReturnType()!=proto||copy.getReturnType()!=void.class
                    ||mutable.getReturnType()!=boolean.class
                    ||java.lang.reflect.Modifier.isStatic(backing.getModifiers())
                    ||java.lang.reflect.Modifier.isStatic(finish.getModifiers())
                    ||java.lang.reflect.Modifier.isStatic(bridge.getModifiers())
                    ||java.lang.reflect.Modifier.isStatic(copy.getModifiers())
                    ||java.lang.reflect.Modifier.isStatic(mutable.getModifiers()))
                throw new IllegalStateException("MCS cloud layout mismatch");
            backing.setAccessible(true);copy.setAccessible(true);mutable.setAccessible(true);
            // J() is the audited concrete implementation of the L() build bridge.
            // Operate only on the exact builder within the synchronous cqem.A call.
            // Never mutate a finalized protobuf or spoof Android PowerManager.
            hb(finish).intercept(chain -> {
                Object b=chain.getThisObject();
                if(b!=null && b==mcsOutboundBuilder.get() && mcsCloudEnabled()) {
                    try {
                        Object p=backing.get(b);
                        for(McsStatusField f:fields) {
                            if(p==null||p.getClass()!=f.type)continue;
                            if((f.bits.getInt(p)&f.mask)!=0 && (f.status.getLong(p)&8L)!=0) {
                                copy.invoke(b);
                                Object writable=backing.get(b);
                                if(writable==null||writable.getClass()!=f.type
                                        ||!Boolean.TRUE.equals(mutable.invoke(writable))
                                        ||(f.bits.getInt(writable)&f.mask)==0) {
                                    mcsEvent("cloud_"+f.label,"native_layout");
                                    break;
                                }
                                long old=f.status.getLong(writable);
                                if((old&8L)!=0) {
                                    f.status.setLong(writable,McsPolicy.withoutDoze(old));
                                    mcsEvent("cloud_"+f.label,"cleared_doze8");
                                }
                            }
                            break;
                        }
                    } catch(Throwable ignored) {
                        mcsEvent("cloud","native_on_error");
                    }
                }
                return chain.proceed();
            });
            deoptimize(finish);deoptimize(bridge);deoptimize(send);
            mcsCloudReady=true;
            health("mcs_cloud","mounted","source:"+source+"/template:"+map.template().substring(0,12)+"/persistent_opt_in");
        } catch(Throwable t) {
            mcsCloudReady=false;
            health("mcs_cloud","failed",t.getClass().getSimpleName());
        }
    }
    private static String mcsStatusBucket(Long status) {
        if(status==null)return "null";
        if(status==0)return "zero";
        if(status==8)return "doze8";
        return (status&8L)!=0?"doze8_other_bits":"other";
    }
    private static final class McsStatusField {
        final Class<?> type;
        final Field bits, status;
        final int mask, tag;
        final String label;
        McsStatusField(ClassLoader loader,McsMapping.StatusField role,Class<?> proto) throws Throwable {
            type=Class.forName(role.type(),false,loader);
            bits=type.getDeclaredField(role.presence());
            status=type.getDeclaredField(role.status());
            this.mask=role.mask();this.tag=role.tag();this.label=McsMapping.label(tag);
            if(!proto.isAssignableFrom(type)||bits.getType()!=int.class||status.getType()!=long.class
                    ||java.lang.reflect.Modifier.isStatic(bits.getModifiers())
                    ||java.lang.reflect.Modifier.isStatic(status.getModifiers()))
                throw new IllegalStateException("MCS status layout mismatch");
            bits.setAccessible(true);status.setAccessible(true);
        }
        String read(Object p) throws Throwable {
            return (bits.getInt(p)&mask)==0?"absent":mcsStatusBucket(status.getLong(p));
        }
    }
    private void hookMcsStatusDiagnostics(ClassLoader loader,McsMapping map,String source) {
        if(mcsStatusAttachAttempted)return;
        mcsStatusAttachAttempted=true;
        try {
            Class<?> client=Class.forName(map.client(),false,loader);
            Class<?> conn=Class.forName(map.connection(),false,loader);
            Class<?> builder=Class.forName(map.builder(),false,loader);
            Class<?> proto=Class.forName(map.proto(),false,loader);
            Class<?> future=Class.forName(map.future(),false,loader);
            Class<?> codec=Class.forName(map.codec(),false,loader);
            Method send=client.getDeclaredMethod(map.send(),conn,builder);
            Method tag=codec.getDeclaredMethod(map.tag(),proto);
            Field last=client.getDeclaredField(map.last());
            Field context=client.getDeclaredField(map.context());
            if(send.getReturnType()!=future||tag.getReturnType()!=byte.class
                    ||last.getType()!=Long.class||context.getType()!=Context.class
                    ||java.lang.reflect.Modifier.isStatic(send.getModifiers())
                    ||!java.lang.reflect.Modifier.isStatic(tag.getModifiers())
                    ||java.lang.reflect.Modifier.isStatic(last.getModifiers())
                    ||java.lang.reflect.Modifier.isStatic(context.getModifiers()))
                throw new IllegalStateException("MCS status signature mismatch");
            last.setAccessible(true);context.setAccessible(true);
            if(!map.validDynamic())throw new IllegalStateException("MCS mapping rejected");
            McsStatusField[] fields=new McsStatusField[map.fields().size()];
            for(int i=0;i<fields.length;i++)fields[i]=new McsStatusField(loader,map.fields().get(i),proto);
            // The immutable protocol object is inspected after the native tag resolver.
            // This resolver is also called by the send-success callback; distinguish callers
            // when ART retains the frame. Neither event alone confirms transmission.
            hb(tag).intercept(chain -> {
                Object result=chain.proceed();
                try {
                    Object p=chain.getArg(0);
                    if(p!=null && result instanceof Byte b)for(McsStatusField f:fields){
                        if(f.type==p.getClass() && b.byteValue()==f.tag){
                            String caller="unknown";
                            for(StackTraceElement frame:Thread.currentThread().getStackTrace()){
                                String c=frame.getClassName();
                                if(c.equals(map.writer())){caller="writer";break;}
                                if(c.equals(map.callback())){caller="callback";break;}
                            }
                            mcsEvent("status_"+f.label,caller+"_"+f.read(p));
                            break;
                        }
                    }
                }catch(Throwable ignored){}
                return result;
            });
            hb(send).intercept(chain -> {
                Object previous=mcsOutboundBuilder.get();
                mcsOutboundBuilder.remove();
                try {
                    try {
                        Object o=chain.getThisObject();
                        Context c=(Context)context.get(o);
                        android.os.PowerManager pm=c.getSystemService(android.os.PowerManager.class);
                        if(pm!=null){
                            boolean deep=pm.isDeviceIdleMode(), light=pm.isDeviceLightIdleMode();
                            String idle=deep?"deep":light?"light":"active";
                            mcsEvent("send_begin",idle+"_last_"+mcsStatusBucket((Long)last.get(o)));
                            if((deep||light)&&mcsCloudEnabled())
                                mcsOutboundBuilder.set(chain.getArg(1));
                        }
                    }catch(Throwable ignored){}
                    Object result=chain.proceed();
                    try{mcsEvent("send_return","last_"+mcsStatusBucket((Long)last.get(chain.getThisObject())));}
                    catch(Throwable ignored){}
                    return result;
                }finally{
                    if(previous==null)mcsOutboundBuilder.remove();else mcsOutboundBuilder.set(previous);
                }
            });
            deoptimize(tag);deoptimize(send);
            health("mcs_status","mounted","source:"+source+"/template:"+map.template().substring(0,12));
            hookMcsCloud(loader,send,builder,proto,fields,map,source);
        }catch(Throwable t){health("mcs_status","failed",t.getClass().getSimpleName());health("mcs_cloud","failed","status_layout");}
    }

    private android.content.SharedPreferences mappingPrefs;
    private android.content.SharedPreferences.OnSharedPreferenceChangeListener mappingListener;
    private boolean queueMounted, queueAttachAttempted;
    private final java.util.concurrent.atomic.AtomicBoolean mappingWorker=new java.util.concurrent.atomic.AtomicBoolean();
    private final java.util.concurrent.atomic.AtomicBoolean mappingDirty=new java.util.concurrent.atomic.AtomicBoolean();
    private void prepareGmsMapping(ClassLoader loader){
        try{
            mappingPrefs=getRemotePreferences(MappingStore.PREFS);
            mappingListener=(p,key)->{
                if(key==null||MappingStore.isMappingKey(key)){
                    mappingDirty.set(true);scheduleMappingAttach(loader);
                }
            };
            mappingPrefs.registerOnSharedPreferenceChangeListener(mappingListener);
        }catch(Throwable t){trace("GMS mapping listener unavailable: "+t.getClass().getSimpleName());}
        attachMapping(loader,false);
    }
    private void scheduleMappingAttach(ClassLoader loader){
        if(!mappingWorker.compareAndSet(false,true))return;
        new Thread(()->{
            try{
                do{mappingDirty.set(false);attachMapping(loader,true);}while(mappingDirty.get());
            }finally{
                mappingWorker.set(false);
                if(mappingDirty.get())scheduleMappingAttach(loader);
            }
        },"hfcm-mapping").start();
    }
    private void stopMappingListener(){
        if(mappingPrefs!=null&&mappingListener!=null)try{mappingPrefs.unregisterOnSharedPreferenceChangeListener(mappingListener);}catch(Throwable ignored){}
        mappingListener=null;
    }
    private synchronized void attachMapping(ClassLoader loader,boolean late){
        if(queueAttachAttempted&&mcsStatusAttachAttempted)return;
        GmsIdentity.Snapshot id;
        GmsMapping queueCache=null;McsMapping mcsCache=null;
        boolean testDynamic=false;
        try{
            if(installedGmsBase==null)throw new IllegalStateException("GMS APK identity unavailable");
            var prefs=mappingPrefs;
            queueCache=MappingStore.load(prefs,installedGmsVersion);
            mcsCache=MappingStore.loadMcs(prefs,installedGmsVersion);
            testDynamic=BuildConfig.DEBUG&&prefs!=null&&prefs.getBoolean(MappingStore.TEST_DYNAMIC,false);
            String stamp=GmsIdentity.stamp(installedGmsBase,installedGmsSplits);
            boolean qCandidate=queueCache!=null&&queueCache.version==installedGmsVersion&&queueCache.installStamp.equals(stamp);
            boolean mCandidate=mcsCache!=null&&mcsCache.version()==installedGmsVersion&&mcsCache.stamp().equals(stamp);
            if(!PresetMappings.supportsVersion(installedGmsVersion)&&!qCandidate&&!mCandidate){
                if(!queueAttachAttempted)health("queue","unavailable","version:"+installedGmsVersion);
                if(!mcsStatusAttachAttempted)health("mcs_cloud","unavailable","version:"+installedGmsVersion);
                return;
            }
            id=GmsIdentity.snapshot(installedGmsBase,installedGmsSplits);
        }catch(Throwable t){
            if(!queueAttachAttempted)health("queue","unavailable","identity_error");
            if(!mcsStatusAttachAttempted)health("mcs_cloud","unavailable","identity_error");
            return;
        }
        GmsMapping audited=GmsMapping.audited(installedGmsVersion,id);
        if(!mcsStatusAttachAttempted){
            McsMapping fixed=McsMapping.audited(installedGmsVersion,id);
            McsMapping dynamic=mcsCache!=null&&mcsCache.sameIdentity(installedGmsVersion,id)?mcsCache:null;
            McsMapping map=(testDynamic&&dynamic!=null)?dynamic:fixed!=null?fixed:dynamic;
            if(map==null)health("mcs_cloud","unavailable","version:"+installedGmsVersion);
            else{
                String source=map==dynamic?"template-cache":"static";
                if(audited!=null&&installedGmsVersion==GmsMapping.AUDITED.version&&GmsMapping.AUDITED.baseSha256.equals(id.baseHash())&&GmsMapping.AUDITED.codeFingerprint.equals(id.codeFingerprint()))hookMcsDiagnostics(loader); // legacy read-only exit observer, exact identity only
                hookMcsStatusDiagnostics(loader,map,source);
            }
        }
        if(!queueAttachAttempted){
            try{
                GmsMapping dynamic=queueCache!=null&&queueCache.sameIdentity(installedGmsVersion,id)?queueCache:null;
                GmsMapping mapping=testDynamic&&dynamic!=null?dynamic:audited!=null?audited:dynamic;
                if(mapping==null)health("queue","unavailable","version:"+installedGmsVersion);
                else{
                    String source=mapping==dynamic?"template-cache":"static";
                    queueAttachAttempted=true;
                    hookGmsQueueDiagnostics(loader,mapping);
                    queueMounted=true;
                    trace("GMS_MAPPING mounted version="+installedGmsVersion+" source="+source+" late="+late+" template="+mapping.template.substring(0,12));
                    health("queue","mounted","version:"+installedGmsVersion+"/source:"+source+"/template:"+mapping.template.substring(0,12)+"/late:"+late);
                }
            }catch(Throwable t){hookFail("GMS queue diagnostics",t);health("queue","failed",t.getClass().getSimpleName());}
        }
        if(queueAttachAttempted&&mcsStatusAttachAttempted)stopMappingListener();
    }

    private void hookPackage(String packageName, ClassLoader classLoader) {
        if (GMS_PACKAGE_NAME.equals(packageName)) {
            prepareGmsMapping(classLoader);
        }
        if ("com.miui.powerkeeper".equals(packageName)) {
            try {
                hookStandbyNetworkExemption(classLoader);
            } catch (Throwable e) {
                hookFail("StandbyNetworkExemption", e);
            }
            try {
                hookGlobalFeatureConfigureHelper(classLoader);
            } catch (Throwable e) {
                hookFail("GlobalFeatureConfigureHelper", e);
            }
        }
    }

    // ---------------- 热重载 ----------------

    @Override
    public boolean onHotReloading(@NonNull HotReloadingParam param) {
        param.setSavedInstanceState(this.param);
        return true;
    }

    @Override
    public void onHotReloaded(@NonNull HotReloadedParam param) {
        hookedIds.clear();
        var isSystemServer = param.isSystemServer();
        if (param.getSavedInstanceState() instanceof PackageClassLoader(
                String packageName, ClassLoader classLoader
        )) {
            try {
                if (isSystemServer) {
                    hookSystemServer(classLoader);
                } else {
                    hookPackage(packageName, classLoader);
                }
            } catch (Throwable tr) {
                hookFail("Hot reload", tr);
            }
        }
        // 旧句柄中未被本次安装登记的 hook 才取消(同 id 的已被原子替换)
        param.getOldHookHandles().forEach(h -> {
            if (!hookedIds.contains(h.getId())) {
                h.unhook();
            }
        });
    }

    // ---------------- system_server:GreezeManagerService ----------------

    private void hookGreezeManagerService(ClassLoader classLoader) {
        var GreezeManagerServiceClass = Utils.findClass(classLoader,
                "com.miui.server.greeze.GreezeManagerService");
        if (GreezeManagerServiceClass == null) {
            hookFail("GreezeManagerService class", new ClassNotFoundException("class not found"));
            return;
        }

        // 0) 构造器完成后关闭 GMS 限制总开关(字段 mGmsLimitEnabled 仍在,HyperOS 4 确认)
        for (Constructor<?> ctor : GreezeManagerServiceClass.getDeclaredConstructors()) {
            hb(ctor)
                    .intercept(chain -> {
                        try {
                            return chain.proceed();
                        } finally {
                            try {
                                Field f = Utils.findField(GreezeManagerServiceClass,
                                        "mGmsLimitEnabled", "mGmsLimitEnable", "mGmsLimit");
                                if (f != null) {
                                    f.setBoolean(chain.getThisObject(), false);
                                    hookOk("GreezeManagerService.mGmsLimitEnabled=false");
                                }
                            } catch (Throwable e) {
                                hookFail("GreezeManagerService.mGmsLimitEnabled", e);
                            }
                        }
                    });
            deoptimize(ctor);
        }

        // 1) isAllowBroadcast:5 参签名确认存在(弹性回退)
        final Method isAllowBroadcast = Utils.findMethodLoose(GreezeManagerServiceClass, 5, "isAllowBroadcast");
        if (isAllowBroadcast != null) {
            hb(isAllowBroadcast)
                    .intercept(chain -> {
                        List<Object> args = chain.getArgs();
                        // 热路径:签名确认 5 参 (callerUid, callerPkgName, calleeUid, calleePkgName, action)
                        if (args.size() >= 5 && chain.getArg(4) instanceof String action) {
                            if (ACTION_REMOTE_INTENT.equals(action)) {
                                if (GMS_PACKAGE_NAME.equals(chain.getArg(1)) && wakeAllowed(chain.getArg(3))) {
                                    return true;
                                }
                                Object callee = chain.getArg(3);
                                if (GMS_PACKAGE_NAME.equals(callee) || GMS_PERSISTENT_PROCESS_NAME.equals(callee)) {
                                    return true;
                                }
                            } else if (CN_DEFER_BROADCAST.contains(action)) {
                                Object callee = chain.getArg(3);
                                if (GMS_PACKAGE_NAME.equals(callee) || GMS_PERSISTENT_PROCESS_NAME.equals(callee)) {
                                    return true;
                                }
                            }
                            return chain.proceed();
                        }
                        // 弹性回退:签名变化时按参数内容判断
                        return chain.proceed();
                    });
            deoptimize(isAllowBroadcast);
            hookOk("GreezeManagerService." + isAllowBroadcast.getName());
        } else {
            hookFail("GreezeManagerService.isAllowBroadcast", new NoSuchMethodException("isAllowBroadcast"));
        }

        // 2) deferBroadcastForMiui(String):重连广播不延迟(签名确认存在)
        final Method deferBroadcastForMiui = Utils.findMethodLoose(GreezeManagerServiceClass, 1, "deferBroadcastForMiui");
        if (deferBroadcastForMiui != null) {
            hb(deferBroadcastForMiui)
                    .intercept(chain -> {
                        if (hasAnyDeferAction(chain.getArgs())) {
                            return false;
                        }
                        return chain.proceed();
                    });
            deoptimize(deferBroadcastForMiui);
            hookOk("GreezeManagerService." + deferBroadcastForMiui.getName());
        } else {
            hookFail("GreezeManagerService.deferBroadcastForMiui", new NoSuchMethodException("deferBroadcastForMiui"));
        }

        // 3) updateGmsNetStatus(boolean):HyperOS 4 的 GMS 限制入口,强制不限制
        final Method updateGmsNetStatus = Utils.findMethodLoose(GreezeManagerServiceClass, 1, "updateGmsNetStatus");
        if (updateGmsNetStatus != null) {
            hb(updateGmsNetStatus)
                    .intercept(chain -> {
                        var args = chain.getArgs().toArray();
                        forceBooleanArgsFalse(args);
                        return chain.proceed(args);
                    });
            deoptimize(updateGmsNetStatus);
            hookOk("GreezeManagerService." + updateGmsNetStatus.getName());
        } else {
            hookFail("GreezeManagerService.updateGmsNetStatus", new NoSuchMethodException("updateGmsNetStatus"));
        }

        // 4) checkImmobulusModeRestrict(String,String):LaunchMode 下目标包不在
        //    mImmobulusModeWhiteList 时广播不解冻(默认仅含 com.xiaomi.metoknlp),
        //    导致冻结中的目标应用对 FCM 广播无响应 → FCM 广播一律允许解冻
        final Method checkImmobulusModeRestrict = Utils.findMethodLoose(GreezeManagerServiceClass, 2, "checkImmobulusModeRestrict");
        if (checkImmobulusModeRestrict != null) {
            hb(checkImmobulusModeRestrict)
                    .intercept(chain -> {
                        List<Object> args = chain.getArgs();
                        // 热路径:签名确认 (String targetPkgName, String action)
                        if (args.size() == 2 && chain.getArg(1) instanceof String action
                                && isFcmAction(action)) {
                            Object pkg = chain.getArg(0);
                            if (GMS_PACKAGE_NAME.equals(pkg) || GMS_PERSISTENT_PROCESS_NAME.equals(pkg)
                                    || wakeAllowed(pkg)) return false;
                        }
                        return chain.proceed();
                    });
            deoptimize(checkImmobulusModeRestrict);
            hookOk("GreezeManagerService." + checkImmobulusModeRestrict.getName());
        } else {
            hookFail("GreezeManagerService.checkImmobulusModeRestrict",
                    new NoSuchMethodException("checkImmobulusModeRestrict"));
        }
    }

    // ---------------- system_server:AurogonImmobulusMode ----------------

    private void hookAurogonImmobulusMode(ClassLoader classLoader) {
        var AurogonImmobulusModeClass = Utils.findClass(classLoader,
                "com.miui.server.greeze.AurogonImmobulusMode");
        if (AurogonImmobulusModeClass == null) {
            hookFail("AurogonImmobulusMode class", new ClassNotFoundException("class not found"));
            return;
        }

        // 把 GMS 加回 Aurogon 白名单(mAllowList)并同步 native 层;
        // 同时加入 mNoRestrictAppSet(QuickFreeze 执行时的唯一豁免集合)
        final Method transferLocalAllowList = Utils.findMethodLoose(AurogonImmobulusModeClass, 1, "TransfermLocalAllowList");
        // 预解析字段,回调内不再反射查找
        final Field mAllowListField = Utils.findField(AurogonImmobulusModeClass, "mAllowList");
        final Field mNoRestrictAppSetField = Utils.findField(AurogonImmobulusModeClass, "mNoRestrictAppSet");

        XposedInterface.Hooker ensureGmsAllowed = chain -> {
            try {
                Object result = chain.proceed();
                addGmsToAurogonExemption(chain.getThisObject(), mAllowListField, mNoRestrictAppSetField, transferLocalAllowList);
                return result;
            } catch (Throwable t) {
                throw t;
            }
        };

        // 构造器完成后与云端白名单更新后都补加 GMS
        for (Constructor<?> ctor : AurogonImmobulusModeClass.getDeclaredConstructors()) {
            hb(ctor)
                    .intercept(ensureGmsAllowed);
            deoptimize(ctor);
        }
        Method updateCloudMethod = Utils.findMethodByName(AurogonImmobulusModeClass, "updateCloudAllowList");
        if (updateCloudMethod != null) {
            hb(updateCloudMethod)
                    .intercept(ensureGmsAllowed);
            deoptimize(updateCloudMethod);
            hookOk("AurogonImmobulusMode.updateCloudAllowList");
        }
        // Settings(MILLET_NO_RESTRICT_APP)变化时会清空重建 mNoRestrictAppSet,补加钩子
        Method getNoRestrictMethod = Utils.findMethodByName(AurogonImmobulusModeClass, "getNoRestrictApps");
        if (getNoRestrictMethod != null) {
            hb(getNoRestrictMethod)
                    .intercept(chain -> {
                        try {
                            Object result = chain.proceed();
                            addGmsToAurogonExemption(chain.getThisObject(), mAllowListField, mNoRestrictAppSetField, transferLocalAllowList);
                            return result;
                        } catch (Throwable t) {
                            throw t;
                        }
                    });
            deoptimize(getNoRestrictMethod);
            hookOk("AurogonImmobulusMode.getNoRestrictApps");
        }
        // removeAurogonAllowList 的唯一调用源(lambda$updateGmsNetStatus$3)已被
        // updateGmsNetStatus 强制 false 封堵,不再需要拦截(已移除)。
    }

    /** 把 GMS 补加进 Aurogon 白名单(mAllowList)与 QuickFreeze 豁免集合(mNoRestrictAppSet)。 */
    private void addGmsToAurogonExemption(Object target, Field mAllowListField, Field mNoRestrictAppSetField,
                                          Method transferLocalAllowList) {
        try {
            if (mAllowListField != null && mAllowListField.get(target) instanceof List<?> allowList
                    && (allowList.isEmpty() || allowList.get(0) instanceof String)) {
                boolean added = false;
                if (!allowList.contains(GMS_PACKAGE_NAME)) {
                    ((List<String>) allowList).add(GMS_PACKAGE_NAME);
                    added = true;
                    hookOk("AurogonImmobulusMode.mAllowList + GMS");
                }
                // 无论是否新添加都尝试同步 native(启动早期可能因 PM 未初始化失败,
                // 后续 updateCloudAllowList/getNoRestrictApps 时机重试即可自愈)
                if (transferLocalAllowList != null) {
                    getInvoker(transferLocalAllowList).invoke(target, allowList);
                    health("aurogon_sync","ready","native_sync_completed");
                    if (added) {
                        hookOk("AurogonImmobulusMode.TransfermLocalAllowList synced");
                    }
                }
            }
        } catch (Throwable e) {
            Throwable cause=e instanceof java.lang.reflect.InvocationTargetException && e.getCause()!=null ? e.getCause():e;
            hookFail("AurogonImmobulusMode.mAllowList", cause);
            health("aurogon_sync","failed",cause.getClass().getSimpleName());
        }
        try {
            if (mNoRestrictAppSetField != null && mNoRestrictAppSetField.get(target) instanceof Set<?> noRestrict
                    && (noRestrict.isEmpty() || noRestrict.iterator().next() instanceof String)) {
                if (!noRestrict.contains(GMS_PACKAGE_NAME)) {
                    ((Set<String>) noRestrict).add(GMS_PACKAGE_NAME);
                    hookOk("AurogonImmobulusMode.mNoRestrictAppSet + GMS");
                }
            }
        } catch (Throwable e) {
            hookFail("AurogonImmobulusMode.mNoRestrictAppSet", e);
        }
    }

    // ---------------- system_server:DomesticPolicyManager ----------------

    private void hookDomesticPolicyManager(ClassLoader classLoader) {
        var DomesticPolicyManagerClass = Utils.findClass(classLoader,
                "com.miui.server.greeze.DomesticPolicyManager");
        if (DomesticPolicyManagerClass == null) {
            hookFail("DomesticPolicyManager class", new ClassNotFoundException("class not found"));
            return;
        }
        final Method deferBroadcast = Utils.findMethodLoose(DomesticPolicyManagerClass, 1, "deferBroadcast");
        if (deferBroadcast != null) {
            hb(deferBroadcast)
                    .intercept(chain -> {
                        Object arg = chain.getArg(0);
                        if (arg instanceof String action && CN_DEFER_BROADCAST.contains(action)) return false;
                        if (isGmsC2dmRecord(arg, null, null)) return false;
                        return chain.proceed();
                    });
            deoptimize(deferBroadcast);
            hookOk("DomesticPolicyManager." + deferBroadcast.getName());
        } else {
            hookFail("DomesticPolicyManager.deferBroadcast", new NoSuchMethodException("deferBroadcast"));
        }
    }

    // ---------------- system_server:ListAppsManager ----------------

    private void hookListAppsManager(ClassLoader classLoader) {
        var ListAppsManagerClass = Utils.findClass(classLoader,
                "com.miui.server.greeze.power.ListAppsManager");
        if (ListAppsManagerClass == null) {
            hookFail("ListAppsManager class", new ClassNotFoundException("class not found"));
            return;
        }
        // HyperOS 4:字段全部 static(SYSTEM_BLACK_LIST / USE_DATA_WHITE_LIST)
        final Field systemBlackListField = Utils.findField(ListAppsManagerClass, "SYSTEM_BLACK_LIST", "mSystemBlackList");
        final Field useDataWhiteListField = Utils.findField(ListAppsManagerClass,
                "USE_DATA_WHITE_LIST", "mUseDataWhiteList");
        for (Constructor<?> ctor : ListAppsManagerClass.getDeclaredConstructors()) {
            hb(ctor)
                    .intercept(chain -> {
                        try {
                            return chain.proceed();
                        } finally {
                            try {
                                if (systemBlackListField != null
                                        && systemBlackListField.get(null) instanceof List<?> blackList
                                        && blackList.stream().allMatch(x -> x instanceof String)) {
                                    ((List<String>) blackList).remove(GMS_PACKAGE_NAME);
                                    hookOk("ListAppsManager.SYSTEM_BLACK_LIST - GMS");
                                }
                            } catch (Throwable e) {
                                hookFail("ListAppsManager.SYSTEM_BLACK_LIST", e);
                            }
                            try {
                                if (useDataWhiteListField != null
                                        && useDataWhiteListField.get(null) instanceof Set<?> whiteSet
                                        && whiteSet.stream().allMatch(x -> x instanceof String)) {
                                    ((Set<String>) whiteSet).add(GMS_PACKAGE_NAME);
                                    hookOk("ListAppsManager.USE_DATA_WHITE_LIST + GMS");
                                }
                            } catch (Throwable e) {
                                hookFail("ListAppsManager.USE_DATA_WHITE_LIST", e);
                            }
                        }
                    });
            deoptimize(ctor);
        }
        hookOk("ListAppsManager constructors x" + ListAppsManagerClass.getDeclaredConstructors().length);
        // isInWhiteList(String):对 GMS 直接放行(签名确认存在)
        final Method isInWhiteList = Utils.findMethodLoose(ListAppsManagerClass, 1, "isInWhiteList");
        if (isInWhiteList != null) {
            hb(isInWhiteList)
                    .intercept(chain -> {
                        if (GMS_PACKAGE_NAME.equals(chain.getArg(0))) {
                            return true;
                        }
                        return chain.proceed();
                    });
            deoptimize(isInWhiteList);
            hookOk("ListAppsManager." + isInWhiteList.getName());
        }
    }

    // ---------------- system_server:AwareResourceControl ----------------

    private void hookAwareResourceControl(ClassLoader classLoader) {
        var AwareResourceControlClass = Utils.findClass(classLoader,
                "com.miui.server.greeze.power.AwareResourceControl");
        if (AwareResourceControlClass == null) {
            hookFail("AwareResourceControl class", new ClassNotFoundException("class not found"));
            return;
        }
        // HyperOS 4:mNoNetworkBlackUids 仍在且初始包含 GMS
        final Field noNetworkField = Utils.findField(AwareResourceControlClass,
                "mNoNetworkBlackUids", "mNoNetworkBlackList");
        for (Constructor<?> ctor : AwareResourceControlClass.getDeclaredConstructors()) {
            hb(ctor)
                    .intercept(chain -> {
                        try {
                            return chain.proceed();
                        } finally {
                            try {
                                if (noNetworkField != null
                                        && noNetworkField.get(chain.getThisObject()) instanceof List<?> blackList
                                        && blackList.stream().allMatch(x -> x instanceof String)) {
                                    ((List<String>) blackList).remove(GMS_PACKAGE_NAME);
                                    hookOk("AwareResourceControl.mNoNetworkBlackUids - GMS");
                                }
                            } catch (Throwable e) {
                                hookFail("AwareResourceControl.mNoNetworkBlackUids", e);
                            }
                        }
                    });
            deoptimize(ctor);
        }
        hookOk("AwareResourceControl constructors x" + AwareResourceControlClass.getDeclaredConstructors().length);
    }

    // ---------------- system_server:自启动检查(多代回退链) ----------------

    private void hookAutoStartChecks(ClassLoader classLoader) {
        // 预解析 BroadcastRecord 字段,避免热路径每次反射查找
        var BroadcastRecordClass = Utils.findClass(classLoader, "com.android.server.am.BroadcastRecord");
        final Field brIntentField = BroadcastRecordClass == null ? null : Utils.findField(BroadcastRecordClass, "intent");
        final Field brCallerField = BroadcastRecordClass == null ? null
                : Utils.findField(BroadcastRecordClass, "callerPackage", "callerPkg", "callingPackage");

        String[] queueCandidates = {
                "com.android.server.am.BroadcastQueueModernStubImpl", // HyperOS 1.x~4.x(已确认存在)
                "com.android.server.am.BroadcastQueueImpl",           // MIUI 13
                "com.android.server.am.BroadcastQueueInjector",       // MIUI 12
                "com.android.server.am.BroadcastQueue",               // AOSP 17 新队列
                "com.android.server.am.BroadcastController",
        };
        Class<?> checkedClass = null;
        for (String name : queueCandidates) {
            Class<?> c = Utils.findClass(classLoader, name);
            if (c == null) continue;
            Method m = Utils.findMethodByName(c, "checkApplicationAutoStart");
            if (m == null) continue;
            checkedClass = c;
            hb(m)
                    .intercept(chain -> {
                        if (hasGmsC2dmRecordArg(chain.getArgs(), brIntentField, brCallerField)) {
                            return true;
                        }
                        return chain.proceed();
                    });
            deoptimize(m);
            hookOk(c.getName() + ".checkApplicationAutoStart");
            // 注意:不再 hook checkReceiverIfRestricted —— 直接返回 false 会跳过
            // isRestrictReceiver 内部的 thawUidAsync 解冻逻辑,导致冻结中的目标应用
            // 对广播无响应。改由 isAllowBroadcast + checkImmobulusModeRestrict 两个
            // hook 让系统内部完整走"允许广播 → 解冻目标 → 投递"路径。
            break;
        }
        if (checkedClass == null) {
            hookFail("checkApplicationAutoStart", new ClassNotFoundException("no candidate queue class found"));
        }

        var AutoStartClass = Utils.findClass(classLoader, "com.android.server.am.AutoStartManagerServiceStubImpl");
        if (AutoStartClass != null) {
            final Method m = Utils.findMethodLoose(AutoStartClass, 3, "isAllowStartService");
            if (m != null) {
                hb(m)
                        .intercept(chain -> {
                            List<Object> args = chain.getArgs();
                            // 热路径:签名确认 (Context, Intent, int[, int])
                            if (args.size() >= 2 && isFcmIntent(chain.getArg(1))) {
                                return true;
                            }
                            if (hasFcmIntentArg(args)) {
                                return true;
                            }
                            return chain.proceed();
                        });
                deoptimize(m);
                hookOk("AutoStartManagerServiceStubImpl." + m.getName());
            }
        }

        // SmartPowerService.shouldInterceptBroadcast 与
        // SmartPowerPolicyManager.shouldInterceptService 在 HyperOS 4 已不存在
        // (反编译确认),相关 hook 已移除。
    }

    private void hookProcessPolicy(ClassLoader classLoader) {
        var ProcessPolicyClass = Utils.findClass(classLoader, "com.android.server.am.ProcessPolicy");
        if (ProcessPolicyClass == null) {
            hookFail("ProcessPolicy class", new ClassNotFoundException("removed in Android 17 upstream"));
            return;
        }
        final Method getWhiteListMethod = Utils.findMethodLoose(ProcessPolicyClass, 1, "getWhiteList");
        if (getWhiteListMethod != null) {
            hb(getWhiteListMethod)
                    .intercept(chain -> {
                        var result = chain.proceed();
                        List<Object> args = chain.getArgs();
                        int flags = 0;
                        // 热路径:签名确认 (int flags)
                        if (!args.isEmpty() && chain.getArg(0) instanceof Integer i) {
                            flags = i;
                        } else {
                            for (Object a : args) {
                                if (a instanceof Integer i2) {
                                    flags = i2;
                                    break;
                                }
                            }
                        }
                        if ((flags & 1) != 0 && result instanceof List<?>) {
                            var whiteList = (List<String>) result;
                            if (!whiteList.contains(GMS_PACKAGE_NAME)) whiteList.add(GMS_PACKAGE_NAME);
                            if (!whiteList.contains(GMS_PERSISTENT_PROCESS_NAME)) whiteList.add(GMS_PERSISTENT_PROCESS_NAME);
                        }
                        return result;
                    });
            deoptimize(getWhiteListMethod);
            hookOk("ProcessPolicy." + getWhiteListMethod.getName());
        }
    }

    // ---------------- system_server:AMS 广播 ----------------

    private static PowerExemptionManager powerExemptionManager = null;

    @RequiresApi(Build.VERSION_CODES.S)
    private static PowerExemptionManager getPowerExemptionManager(Context context) {
        if (powerExemptionManager == null) {
            powerExemptionManager = new PowerExemptionManager(context);
        }
        return powerExemptionManager;
    }

    private final java.util.concurrent.atomic.AtomicBoolean updateObserverRegistered=new java.util.concurrent.atomic.AtomicBoolean();
    private void registerUpdateObserver(Context context){
        if(!updateObserverRegistered.compareAndSet(false,true))return;
        try{
            android.content.IntentFilter filter=new android.content.IntentFilter(Intent.ACTION_PACKAGE_REPLACED);
            filter.addDataScheme("package");
            context.registerReceiver(new android.content.BroadcastReceiver(){
                @Override public void onReceive(Context c,Intent i){
                    if(!Intent.ACTION_PACKAGE_REPLACED.equals(i.getAction())||i.getData()==null||!GMS_PACKAGE_NAME.equals(i.getData().getSchemeSpecificPart()))return;
                    try{
                        Intent signal=new Intent("io.github.virgooooox.pushawake.GMS_UPDATED");
                        signal.setComponent(new android.content.ComponentName("io.github.virgooooox.pushawake","io.github.virgooooox.pushawake.AdaptationReceiver"));
                        // Short system exemption only for the module's own update event. No target-app whitelist.
                        try{if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.S)getPowerExemptionManager(c).addToTemporaryAllowList("io.github.virgooooox.pushawake",1,"PUSHAWAKE_ADAPTATION",30000);}catch(Throwable ignored){}
                        c.sendBroadcast(signal);
                        trace("GMS package replacement signaled");
                    }catch(Throwable t){hookFail("GMS update signal",t);}
                }
            },filter,Context.RECEIVER_EXPORTED);
            trace("GMS update observer registered");
        }catch(Throwable t){updateObserverRegistered.set(false);hookFail("GMS update observer",t);}
    }
    private void hookUpdateObserver(Class<?> ams,Field contextField){
        try{
            Method ready=Utils.findMethodWithMaxParams(ams,"systemReady");
            if(ready==null)throw new NoSuchMethodException("systemReady");
            hb(ready).intercept(chain->{
                Object result=chain.proceed();
                try{
                    if(contextField.get(chain.getThisObject()) instanceof Context c)
                        new android.os.Handler(android.os.Looper.getMainLooper()).post(()->registerUpdateObserver(c));
                }catch(Throwable t){hookFail("GMS update observer setup",t);}
                return result;
            });
            hookOk("AMS systemReady update observer");
        }catch(Throwable t){hookFail("GMS update observer setup",t);}
    }

    private void hookActivityManagerService(ClassLoader classLoader) throws NoSuchFieldException {
        var ActivityManagerServiceClass = Utils.findClass(classLoader,
                "com.android.server.am.ActivityManagerService");
        if (ActivityManagerServiceClass == null) {
            hookFail("ActivityManagerService class", new ClassNotFoundException("class not found"));
            return;
        }
        var mContextField = ActivityManagerServiceClass.getDeclaredField("mContext");
        mContextField.setAccessible(true);
        hookUpdateObserver(ActivityManagerServiceClass,mContextField);
        var IApplicationThreadClass = Utils.findClass(classLoader, "android.app.IApplicationThread");
        var ProcessRecordClass = Utils.findClass(classLoader, "com.android.server.am.ProcessRecord");
        if (ProcessRecordClass == null) {
            hookFail("ProcessRecord class", new ClassNotFoundException("class not found"));
            return;
        }
        var infoField = ProcessRecordClass.getDeclaredField("info");
        infoField.setAccessible(true);

        Method broadcastMethod = Utils.findMethodWithMaxParams(ActivityManagerServiceClass,
                "broadcastIntentWithFeature", "broadcastIntent");
        if (broadcastMethod == null) {
            hookFail("AMS broadcastIntentWithFeature/broadcastIntent",
                    new NoSuchMethodException("broadcastIntentWithFeature"));
            return;
        }
        int intentArgIndex = Utils.findIntentArgIndex(broadcastMethod);
        if (intentArgIndex < 0) {
            hookFail("AMS broadcast intent arg", new NoSuchMethodException("no Intent param"));
            return;
        }

        Method getRecordMethod = null;
        if (IApplicationThreadClass != null) {
            getRecordMethod = Utils.findMethodWithFirstParam(ActivityManagerServiceClass,
                    IApplicationThreadClass, "getRecordForAppLOSP", "getRecordForAppLocked");
        }
        if (getRecordMethod == null) {
            getRecordMethod = Utils.findMethodByName(ActivityManagerServiceClass,
                    "getRecordForAppLOSP", "getRecordForAppLocked");
        }
        final Method getRecord = getRecordMethod;

        hb(broadcastMethod)
                .intercept(chain -> {
                    if (chain.getArg(intentArgIndex) instanceof Intent intent) {
                        boolean traceTarget = ACTION_REMOTE_INTENT.equals(intent.getAction())
                                && monitorEnabled() && wakeAllowed(intentTarget(intent));
                        if (traceTarget) {
                            trace("ENTRY method=" + broadcastMethod.getName()
                                    + " binderUid=" + android.os.Binder.getCallingUid()
                                    + " package=" + intent.getPackage()
                                    + " component=" + intent.getComponent()
                                    + " flags=0x" + Integer.toHexString(intent.getFlags())
                                    + " getRecord=" + (getRecord != null));
                        }
                        if (ACTION_REMOTE_INTENT.equals(intent.getAction()) && getRecord != null) {
                            boolean fromGms = false;
                            try {
                                Object app = getInvoker(getRecord).invoke(chain.getThisObject(), chain.getArg(0));
                                if (app != null && infoField.get(app) instanceof ApplicationInfo info
                                        && GMS_PACKAGE_NAME.equals(info.packageName)) {
                                    fromGms = true;
                                }
                            } catch (Throwable ignored) {
                                if (traceTarget) trace("CALLER lookup exception=" + ignored.getClass().getSimpleName());
                            }
                            if (traceTarget) trace("CALLER fromGms=" + fromGms);
                            if (fromGms) event("ams", intentTarget(intent), -1, "broadcast");
                            if (fromGms && wakeAllowed(intentTarget(intent))) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                                        && intent.getPackage() instanceof String packageName
                                        && mContextField.get(chain.getThisObject()) instanceof Context mContext) {
                                    try {
                                        getPowerExemptionManager(mContext).addToTemporaryAllowList(
                                                packageName,
                                                102 /* PowerExemptionManager.REASON_PUSH_MESSAGING_OVER_QUOTA */,
                                                "GOOGLE_C2DM", 2000);
                                        if (traceTarget) trace("EXEMPT requested duration=2000 reason=102");
                                    } catch (Throwable e) {
                                        if (traceTarget) trace("EXEMPT exception=" + e.getClass().getSimpleName());
                                        hookFail("PowerExemptionManager", e);
                                    }
                                }

                            }
                        }
                    }
                    return chain.proceed();
                });
        deoptimize(broadcastMethod);
        hookOk("ActivityManagerService." + broadcastMethod.getName()
                + " (" + broadcastMethod.getParameterCount() + " params, intent@" + intentArgIndex + ")");
    }

    // ---------------- powerkeeper:待机断网豁免 ----------------

    /** GMS 的 uid(懒解析并缓存,供待机断网豁免判断使用)。 */
    private static volatile int sGmsUid = -1;

    private static int resolveGmsUid(Object holder) {
        if (sGmsUid > 0) return sGmsUid;
        Object ctx = Utils.getFieldOrNull(holder, "mContext", "f232c");
        if (ctx instanceof Context c) {
            try {
                sGmsUid = c.getPackageManager().getApplicationInfo(GMS_PACKAGE_NAME, 0).uid;
            } catch (Throwable ignored) {
            }
        }
        return sGmsUid;
    }

    /**
     * 待机断网豁免 —— 深夜深度待机时 FCM 长时间断连(err:3 连接被拒、断开数小时)的根因链:
     * <pre>
     * 熄屏待机 → AppStandbyController.updateRuleForUidLocked(uid, rule=1)
     *   → setUidState(uid, allow=false)
     *     → DeviceIdlePolicyHelper.r(uid, disallow=true)
     *       → DeviceIdleController.setAppInactive(pkg, true) → 应用被断网
     * </pre>
     * 让 GMS 在规则层与下发层都豁免,保证待机期间仍能维持推送连接。
     */
    private void hookStandbyNetworkExemption(ClassLoader classLoader) {
        // 1) 规则层:rule == 1 表示待机断网(setUidState(uid, rule != 1))
        var StandbyClass = Utils.findClass(classLoader,
                "com.miui.powerkeeper.controller.AppStandbyController");
        if (StandbyClass != null) {
            final Method updateRule = Utils.findMethodLoose(StandbyClass, 2, "updateRuleForUidLocked");
            if (updateRule != null) {
                hb(updateRule)
                        .intercept(chain -> {
                            int uid = chain.getArg(0) instanceof Integer i ? i : -1;
                            if (uid > 0 && uid == resolveGmsUid(chain.getThisObject())
                                    && chain.getArg(1) instanceof Integer rule && rule == 1) {
                                hookOk("StandbyRule: GMS 待机断网规则被豁免 (uid=" + uid + ")");
                                return chain.proceed(new Object[]{uid, 0});
                            }
                            return chain.proceed();
                        });
                deoptimize(updateRule);
                hookOk("AppStandbyController." + updateRule.getName());
            } else {
                hookFail("AppStandbyController.updateRuleForUidLocked",
                        new NoSuchMethodException("updateRuleForUidLocked"));
            }
        }

        // 2) 下发层:DeviceIdlePolicyHelper.r(uid, disallow)
        var HelperClass = Utils.findClass(classLoader, "com.miui.powerkeeper.DeviceIdlePolicyHelper");
        if (HelperClass != null) {
            final Method disallowMethod = Utils.findMethod(HelperClass, 2, "r");
            if (disallowMethod != null) {
                hb(disallowMethod)
                        .intercept(chain -> {
                            int uid = chain.getArg(0) instanceof Integer i ? i : -1;
                            if (uid > 0 && chain.getArg(1) instanceof Boolean disallow && disallow
                                    && uid == resolveGmsUid(chain.getThisObject())) {
                                hookOk("StandbyNet: GMS 断网下发被豁免 (uid=" + uid + ")");
                                return chain.proceed(new Object[]{uid, Boolean.FALSE});
                            }
                            return chain.proceed();
                        });
                deoptimize(disallowMethod);
                hookOk("DeviceIdlePolicyHelper." + disallowMethod.getName());
            }
        }
    }

    // ---------------- powerkeeper:GlobalFeatureConfigureHelper ----------------

    private void hookGlobalFeatureConfigureHelper(ClassLoader classLoader) {
        var GlobalFeatureConfigureHelperClass = Utils.findClass(classLoader,
                "com.miui.powerkeeper.provider.GlobalFeatureConfigureHelper");
        if (GlobalFeatureConfigureHelperClass == null) {
            hookFail("GlobalFeatureConfigureHelper class", new ClassNotFoundException("class not found"));
            return;
        }
        Method getDozeWhiteListAppsMethod = Utils.findMethodByName(GlobalFeatureConfigureHelperClass,
                "getDozeWhiteListApps");
        if (getDozeWhiteListAppsMethod != null) {
            hb(getDozeWhiteListAppsMethod)
                    .intercept(chain -> {
                        var result = chain.proceed();
                        if (result instanceof List<?>) {
                            var whiteList = (List<String>) result;
                            if (!whiteList.contains(GMS_PACKAGE_NAME)) {
                                whiteList.add(GMS_PACKAGE_NAME);
                            }
                        }
                        return result;
                    });
            deoptimize(getDozeWhiteListAppsMethod);
            hookOk("GlobalFeatureConfigureHelper." + getDozeWhiteListAppsMethod.getName());
        } else {
            hookFail("GlobalFeatureConfigureHelper.getDozeWhiteListApps",
                    new NoSuchMethodException("getDozeWhiteListApps"));
        }
    }
}
