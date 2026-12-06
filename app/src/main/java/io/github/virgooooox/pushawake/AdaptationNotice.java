package io.github.virgooooox.pushawake;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;

final class AdaptationNotice {
    private static final String CHANNEL="adaptation_alert";private static final int ID=73003;
    static void update(Context ctx,AdaptationEngine.Result r){
        try{
            NotificationManager nm=ctx.getSystemService(NotificationManager.class);if(nm==null)return;
            boolean optedIn=false;
            try{var service=ServiceBroker.get();optedIn=service!=null&&service.getRemotePreferences(Policy.PREFS).getBoolean(McsPolicy.ENABLED,false);}catch(Throwable ignored){}
            boolean queueBad=!r.good(),mcsBad=optedIn&&!r.mcsGood();
            if(!queueBad&&!mcsBad){nm.cancel(ID);return;}
            if(r.retry()||r.version()<0)return;
            if(Build.VERSION.SDK_INT>=33&&ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return;
            if(!nm.areNotificationsEnabled())return;
            String key=r.version()+"|"+r.title()+"|"+GmsMapping.RULE+"|"+McsMapping.RULE+"|"+queueBad+"|"+mcsBad+"|"+BuildConfig.VERSION_CODE;
            var p=ctx.getSharedPreferences("adaptation_state",Context.MODE_PRIVATE);
            if(key.equals(p.getString("notified","")))return;
            nm.createNotificationChannel(new NotificationChannel(CHANNEL,"GMS 适配异常",NotificationManager.IMPORTANCE_DEFAULT));
            var intent=new Intent(ctx,MainActivity.class);var pi=PendingIntent.getActivity(ctx,0,intent,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            var n=new Notification.Builder(ctx,CHANNEL).setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle("GMS 版本暂未适配").setContentText(queueBad&&mcsBad?"Queue / MCS 均回退原生行为。":queueBad?"Queue 保留原生投递。":"MCS 保留原生上报。")
                .setContentIntent(pi).setAutoCancel(true).build();
            nm.notify(ID,n);p.edit().putString("notified",key).apply();
        }catch(Throwable ignored){}
    }
}
