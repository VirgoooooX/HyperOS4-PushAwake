package com.local.fcmtest;
import android.app.Activity;
import android.os.Bundle;
import android.widget.*;
import android.Manifest;
import android.content.pm.PackageManager;
import com.google.firebase.messaging.FirebaseMessaging;
import java.nio.file.Files;
public class MainActivity extends Activity {
    TextView status, history;
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout l=new LinearLayout(this); l.setOrientation(1); l.setPadding(36,48,36,24);
        TextView title=new TextView(this); title.setText("FCM Test"); title.setTextSize(28); l.addView(title);
        status=new TextView(this); status.setText("Registering..."); l.addView(status);
        Button refresh=new Button(this); refresh.setText("Refresh history"); l.addView(refresh);
        history=new TextView(this); history.setTextIsSelectable(true);
        ScrollView scroll=new ScrollView(this); scroll.addView(history); l.addView(scroll,new LinearLayout.LayoutParams(-1,0,1)); setContentView(l);
        refresh.setOnClickListener(v->updateHistory()); Receiver.channel(this);
        if(checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},1);
        FirebaseMessaging.getInstance().getToken().addOnCompleteListener(t->{
            if(t.isSuccessful()) { Receiver.saveToken(this,t.getResult()); status.setText("FCM registered"); }
            else status.setText("Registration failed: "+(t.getException()==null?"unknown":t.getException().getClass().getSimpleName()));
        });
        updateHistory();
    }
    @Override protected void onResume(){super.onResume();if(history!=null)updateHistory();}
    void updateHistory(){try{history.setText(Files.readString(getFileStreamPath("received.jsonl").toPath()));}catch(Exception e){history.setText("No test messages yet.");}}
}
