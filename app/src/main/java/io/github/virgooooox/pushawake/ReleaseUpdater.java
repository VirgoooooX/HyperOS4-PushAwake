package io.github.virgooooox.pushawake;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

/** Management-process only. No network or installation in hook processes. */
final class ReleaseUpdater {
    static final String REPO="https://github.com/VirgoooooX/HyperOS4-PushAwake";
    private static final String API="https://api.github.com/repos/VirgoooooX/HyperOS4-PushAwake/releases/latest";
    private static final long MAX_APK=32L*1024*1024;
    static final String CERT="96274a8b47cc56d8734855ff433ac7478147e9ed11360a63111004100f447947";
    static final int NOTICE=73103;
    record Release(String version,String notes,String url,String digest,long size){}
    static android.content.SharedPreferences prefs(Context c){return c.getSharedPreferences("release_update",Context.MODE_PRIVATE);}
    static boolean autoCheck(Context c){return prefs(c).getBoolean("check",true);}
    static boolean autoInstall(Context c){return autoCheck(c)&&prefs(c).getBoolean("install",false);}
    private static HttpsURLConnection connect(String url)throws IOException{
        for(int i=0;i<6;i++){
            URL u=new URL(url);String h=u.getHost().toLowerCase(Locale.ROOT);
            if(!"https".equals(u.getProtocol())||u.getUserInfo()!=null||!(h.equals("api.github.com")||h.equals("github.com")||h.equals("release-assets.githubusercontent.com")||h.equals("objects.githubusercontent.com")))throw new IOException("unexpected host");
            HttpsURLConnection c=(HttpsURLConnection)u.openConnection();
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent","PushAwake/"+BuildConfig.VERSION_NAME);
            int code=c.getResponseCode();
            if(code>=300&&code<400){String next=c.getHeaderField("Location");c.disconnect();if(next==null)throw new IOException("redirect");url=new URL(u,next).toString();continue;}
            if(code!=200){c.disconnect();throw new IOException("HTTP "+code);}
            return c;
        }
        throw new IOException("redirect limit");
    }
    private static byte[] get(String url,int limit)throws IOException{
        HttpsURLConnection c=connect(url);
        try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(out.size()+n>limit)throw new IOException("response too large");out.write(buf,0,n);}return out.toByteArray();
        }finally{c.disconnect();}
    }
    static Release check()throws Exception{
        JSONObject j=new JSONObject(new String(get(API,1024*1024),java.nio.charset.StandardCharsets.UTF_8));
        if(j.getBoolean("draft")||j.getBoolean("prerelease"))throw new IOException("not a stable release");
        String tag=j.getString("tag_name");
        if(!tag.startsWith("v"))throw new IOException("invalid tag");
        String v=tag.substring(1);
        if(ReleaseVersion.compare(v,BuildConfig.VERSION_NAME)<=0)return null;
        String name="PushAwake-"+v+".apk",url=REPO+"/releases/download/"+tag+"/"+name;
        JSONArray assets=j.getJSONArray("assets");
        for(int i=0;i<assets.length();i++){
            JSONObject a=assets.getJSONObject(i);
            if(!name.equals(a.getString("name")))continue;
            long size=a.getLong("size");String digest=a.optString("digest","");
            if(size<=0||size>MAX_APK||!url.equals(a.getString("browser_download_url"))||!digest.matches("sha256:[a-fA-F0-9]{64}"))throw new IOException("invalid release asset");
            return new Release(v,j.optString("body",""),url,digest.substring(7).toLowerCase(Locale.ROOT),size);
        }
        throw new IOException("APK not found");
    }
    static synchronized File download(Context c,Release r)throws Exception{
        File f=new File(c.getCacheDir(),"release-update.apk");
        if(f.exists()&&!f.delete())throw new IOException("cache");
        HttpsURLConnection connection=connect(r.url());
        try{
            MessageDigest sha=MessageDigest.getInstance("SHA-256");
            long total=0;
            try(InputStream in=connection.getInputStream();OutputStream out=new FileOutputStream(f)){
                byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1){total+=n;if(total>r.size()||total>MAX_APK)throw new IOException("APK too large");sha.update(b,0,n);out.write(b,0,n);}
            }
            if(total!=r.size()||!hex(sha.digest()).equals(r.digest()))throw new IOException("SHA-256 mismatch");
            verify(c,f,r);
            return f;
        }catch(Exception e){f.delete();throw e;}finally{connection.disconnect();}
    }
    private static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte x:b)s.append(String.format(Locale.ROOT,"%02x",x&255));return s.toString();}
    private static String signer(PackageInfo p)throws Exception{
        if(p==null||p.signingInfo==null||p.signingInfo.hasMultipleSigners())throw new IOException("signer");
        Signature[] s=p.signingInfo.getApkContentsSigners();
        if(s.length!=1)throw new IOException("signer");
        return hex(MessageDigest.getInstance("SHA-256").digest(s[0].toByteArray()));
    }
    static void verify(Context c,File f,Release r)throws Exception{
        PackageManager pm=c.getPackageManager();
        PackageInfo apk=pm.getPackageArchiveInfo(f.getAbsolutePath(),PackageManager.GET_SIGNING_CERTIFICATES);
        PackageInfo installed=pm.getPackageInfo(c.getPackageName(),PackageManager.GET_SIGNING_CERTIFICATES);
        if(apk==null||!c.getPackageName().equals(apk.packageName)||!r.version().equals(apk.versionName)||apk.getLongVersionCode()<=installed.getLongVersionCode()||!CERT.equals(signer(apk))||!CERT.equals(signer(installed)))throw new IOException("APK identity, version or signer mismatch");
    }
    static synchronized void installRoot(Context c,Release r,boolean automatic)throws Exception{
        if(automatic&&(!autoInstall(c)||Thread.currentThread().isInterrupted()))return;
        File f=download(c,r);
        try{
            if(automatic&&(!autoInstall(c)||Thread.currentThread().isInterrupted()))return;
            // Fixed command, verified private APK streamed over stdin. Package manager revalidates signature.
            Process p=new ProcessBuilder("su","-c","pm install -r -S "+f.length()+" -").redirectErrorStream(true).start();
            Thread writer=new Thread(()->{try(InputStream in=new FileInputStream(f);OutputStream out=p.getOutputStream()){in.transferTo(out);}catch(IOException ignored){}},"update-apk-stream");
            writer.start();
            try{if(!p.waitFor(90,TimeUnit.SECONDS)){p.destroyForcibly();throw new IOException("Root installation timed out");}}catch(InterruptedException e){p.destroyForcibly();Thread.currentThread().interrupt();throw e;}
            writer.join(1000);
            String out=new String(p.getInputStream().readNBytes(4096),java.nio.charset.StandardCharsets.UTF_8);
            if(p.exitValue()!=0||!out.contains("Success"))throw new IOException("Root installation failed");
        }finally{f.delete();}
    }
    static void notice(Context c,Release r){
        NotificationManager nm=c.getSystemService(NotificationManager.class);if(nm==null||!nm.areNotificationsEnabled())return;
        if(r==null){nm.cancel(NOTICE);return;}
        if(r.version().equals(prefs(c).getString("notified","")))return;
        if(android.os.Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return;
        nm.createNotificationChannel(new NotificationChannel("release_update","PushAwake 更新",NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent pi=PendingIntent.getActivity(c,73103,new Intent(c,MainActivity.class).putExtra("about",true),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        nm.notify(NOTICE,new Notification.Builder(c,"release_update").setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle("PushAwake v"+r.version()+" 可用").setContentText("打开应用查看更新；安装后可能需要重启手机。").setContentIntent(pi).setAutoCancel(true).build());
        prefs(c).edit().putString("notified",r.version()).apply();
    }
}
