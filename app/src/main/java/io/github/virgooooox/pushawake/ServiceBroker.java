package io.github.virgooooox.pushawake;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.CopyOnWriteArrayList;
import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

/** Single process-wide listener: the library supports one listener only. */
final class ServiceBroker {
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static final CopyOnWriteArrayList<XposedServiceHelper.OnServiceListener> listeners=new CopyOnWriteArrayList<>();
    private static volatile XposedService service;
    private static boolean registered;
    private ServiceBroker(){}
    static synchronized void start(){
        if(registered)return;registered=true;
        XposedServiceHelper.registerListener(new XposedServiceHelper.OnServiceListener(){
            public void onServiceBind(XposedService s){
                service=s;MAIN.post(()->{if(service==s)for(var l:listeners)l.onServiceBind(s);});
            }
            public void onServiceDied(XposedService s){
                if(service==s)service=null;MAIN.post(()->{for(var l:listeners)l.onServiceDied(s);});
            }
        });
    }
    static void add(XposedServiceHelper.OnServiceListener l){
        listeners.addIfAbsent(l);start();var s=service;if(s!=null)MAIN.post(()->{if(service==s&&listeners.contains(l))l.onServiceBind(s);});
    }
    static void remove(XposedServiceHelper.OnServiceListener l){listeners.remove(l);}
    static XposedService get(){return service;}
}
