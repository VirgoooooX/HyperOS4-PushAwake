package com.local.fcmtest;
import android.app.*;
import android.content.Context;
import android.os.PowerManager;
import android.util.Log;
import com.google.firebase.messaging.*;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
public class Receiver extends FirebaseMessagingService {
    static void saveToken(Context c,String token) {
        try { Files.writeString(c.getFileStreamPath("token").toPath(),token,StandardCharsets.UTF_8); }
        catch(Exception e){Log.w("FCMTest","token_store_failed");}
    }
    @Override public void onNewToken(String token){saveToken(this,token);}
    static void channel(Context c){c.getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("test","FCM test",NotificationManager.IMPORTANCE_HIGH));}
    @Override public void onMessageReceived(RemoteMessage m) {
        long now=System.currentTimeMillis();
        String id=m.getData().get("test_id");
        if(id==null||!id.matches("[a-f0-9]{32}"))return;
        try {
            PowerManager pm=getSystemService(PowerManager.class);
            JSONObject j=new JSONObject();
            j.put("test_id",id);j.put("received_ms",now);j.put("fcm_sent_ms",m.getSentTime());
            j.put("original_priority",m.getOriginalPriority());j.put("effective_priority",m.getPriority());j.put("ttl",m.getTtl());
            j.put("deep_idle",pm.isDeviceIdleMode());j.put("interactive",pm.isInteractive());
            channel(this); NotificationManager nm=getSystemService(NotificationManager.class);
            j.put("notifications_enabled",nm.areNotificationsEnabled());
            if(nm.areNotificationsEnabled()){
                nm.notify(id,1,new Notification.Builder(this,"test").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("FCM Test").setContentText("Test "+id.substring(0,8)+" priority "+m.getPriority()).setAutoCancel(true).build());
                j.put("notification_submitted",true);
            }
            try(var out=openFileOutput("received.jsonl",MODE_APPEND)){out.write((j.toString()+"\n").getBytes(StandardCharsets.UTF_8));}
            Log.i("FCMTest","received test_id="+id+" priority="+m.getPriority()+" ttl="+m.getTtl());
        }catch(Exception e){Log.w("FCMTest","receive_record_failed "+e.getClass().getSimpleName());}
    }
}
