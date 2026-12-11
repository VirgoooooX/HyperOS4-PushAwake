package io.github.virgooooox.pushawake;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.text.DateFormat;
import java.util.Date;
import java.util.concurrent.*;

final class AboutPage {
    private final MainActivity act;
    private final UiKit ui;
    private final LinearLayout page, body;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final TextView status, check, install;
    private final UiKit.PillSwitch autoCheck, autoInstall;
    private ReleaseUpdater.Release available;
    private boolean busy, closed;
    AboutPage(MainActivity a,UiKit u,FrameLayout parent){
        act=a;ui=u;
        page=ui.column();parent.addView(page,new FrameLayout.LayoutParams(-1,-1));
        TextView heading=ui.boldText("关于",23,ui.ink);
        heading.setPadding(ui.dp(20),ui.dp(14),ui.dp(20),ui.dp(10));page.addView(heading);
        ScrollView scroll=new ScrollView(a);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);
        page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        body=ui.column();body.setPadding(ui.dp(16),ui.dp(4),ui.dp(16),ui.dp(16));scroll.addView(body);
        LinearLayout intro=ui.card(body),row=ui.row();
        ImageView icon=new ImageView(a);icon.setImageResource(R.drawable.ic_app);row.addView(icon,new LinearLayout.LayoutParams(ui.dp(52),ui.dp(52)));
        ui.gap(row,12);LinearLayout labels=ui.column();row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
        labels.addView(ui.boldText("PushAwake",21,ui.ink));ui.space(labels,4);
        labels.addView(ui.text("HyperOS 4 · v"+BuildConfig.VERSION_NAME,13,ui.muted,false));intro.addView(row);ui.space(intro,12);
        intro.addView(ui.text("减少系统冻结与 FCM 消息延迟，让应用及时收到推送通知。需要 Root 和 LSPosed，不提供网络代理，请确保设备能连接 Google 服务。",14,ui.inkSecondary,false));
        LinearLayout compatibility=ui.card(body);
        compatibility.addView(ui.boldText("GMS 兼容版本",17,ui.ink));ui.space(compatibility,8);
        compatibility.addView(ui.text(GmsCompatibility.SUMMARY,13,ui.inkSecondary,false));
        LinearLayout updates=ui.card(body);updates.addView(ui.boldText("应用更新",17,ui.ink));ui.space(updates,10);
        status=ui.text("",13,ui.muted,false);updates.addView(status);ui.space(updates,10);
        check=ui.tonalButton("检查更新",()->check(true));updates.addView(check);
        ui.space(updates,8);install=ui.primaryButton("下载并安装",()->confirmInstall());updates.addView(install);install.setVisibility(View.GONE);
        ui.dividerLine(updates,12);
        autoCheck=toggle(updates,"自动检查更新","约每 24 小时检查正式版",ReleaseUpdater.autoCheck(a));
        ui.dividerLine(updates,10);
        autoInstall=toggle(updates,"自动下载并安装","Root 覆盖安装，不自动重启",ReleaseUpdater.autoInstall(a));
        autoInstall.setEnabled(autoCheck.isChecked());
        autoCheck.setOnCheckedChangeListener((v,on)->{
            ReleaseUpdater.prefs(a).edit().putBoolean("check",on).apply();
            if(!on){ReleaseUpdater.prefs(a).edit().putBoolean("install",false).apply();autoInstall.setChecked(false,true);}
            autoInstall.setEnabled(on);ReleaseUpdateJob.schedule(a);if(on)check(false);
        });
        autoInstall.setOnCheckedChangeListener((v,on)->{
            if(!on){ReleaseUpdater.prefs(a).edit().putBoolean("install",false).apply();return;}
            v.setChecked(false,false);
            new AlertDialog.Builder(a).setTitle("启用自动安装？")
                .setMessage("仅安装 GitHub 正式版且签名匹配的 APK，保留配置。更新后可能需要手动重启手机。")
                .setNegativeButton("取消",null).setPositiveButton("启用",(d,w)->{
                    ReleaseUpdater.prefs(a).edit().putBoolean("install",true).apply();v.setChecked(true,true);check(false);
                }).show();
        });
        LinearLayout links=ui.card(body);links.addView(ui.boldText("开源项目",17,ui.ink));ui.space(links,8);
        link(links,"GitHub · VirgoooooX/HyperOS4-PushAwake",ReleaseUpdater.REPO);
        link(links,"版本更新记录",ReleaseUpdater.REPO+"/releases");
        link(links,"问题反馈",ReleaseUpdater.REPO+"/issues");
        ui.space(links,8);links.addView(ui.text("GPL-3.0 开源许可",12,ui.muted,false));
        idleStatus();
    }
    private UiKit.PillSwitch toggle(LinearLayout parent,String title,String subtitle,boolean on){
        LinearLayout r=ui.row(),labels=ui.column();r.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
        labels.addView(ui.text(title,14,ui.ink,true));ui.space(labels,4);labels.addView(ui.text(subtitle,12,ui.muted,false));
        ui.gap(r,12);UiKit.PillSwitch s=ui.new PillSwitch(act);s.setContentDescription(title);s.setChecked(on,false);r.addView(s);parent.addView(r);return s;
    }
    private void link(LinearLayout parent,String title,String url){
        TextView t=ui.ghostAction(title+" ↗",ui.accent,()->open(url));t.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);parent.addView(t);
    }
    private void open(String url){
        try{act.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(Exception e){Toast.makeText(act,"无法打开浏览器",Toast.LENGTH_SHORT).show();}
    }
    void show(boolean on){page.setVisibility(on?View.VISIBLE:View.GONE);}
    void startup(){ReleaseUpdateJob.schedule(act);if(ReleaseUpdater.autoCheck(act)&&System.currentTimeMillis()-ReleaseUpdater.prefs(act).getLong("last",0)>=ReleaseUpdateJob.DAY)check(false);}
    void close(){closed=true;worker.shutdown();}
    private void idleStatus(){
        long last=ReleaseUpdater.prefs(act).getLong("last",0);
        status.setText(last==0?"当前版本 v"+BuildConfig.VERSION_NAME+" · 尚未检查":"上次检查："+DateFormat.getDateTimeInstance().format(new Date(last)));
    }
    private void enabled(boolean on){busy=!on;check.setEnabled(on);install.setEnabled(on);}
    private void onUi(Runnable r){act.runOnUiThread(()->{if(!closed)r.run();});}
    private void check(boolean manual){
        if(busy||closed)return;
        enabled(false);status.setText("正在检查 GitHub…");
        worker.execute(()->{
            try{
                var r=ReleaseUpdater.check();
                ReleaseUpdater.prefs(act).edit().putLong("last",System.currentTimeMillis()).apply();
                ReleaseUpdater.notice(act,r);
                onUi(()->{
                    available=r;enabled(true);install.setVisibility(r==null?View.GONE:View.VISIBLE);
                    status.setText(r==null?"当前已是最新正式版 v"+BuildConfig.VERSION_NAME:"发现新版 v"+r.version()+"\n"+r.notes());
                });
                if(!manual&&r!=null&&ReleaseUpdater.autoInstall(act)){
                    onUi(()->{enabled(false);status.setText("正在自动下载并安装 v"+r.version()+"…");});
                    ReleaseUpdater.installRoot(act,r,true);
                    onUi(()->{enabled(true);status.setText("更新完成，可能需要重启手机。");});
                }
            }catch(Exception e){onUi(()->{enabled(true);status.setText("检查或更新失败，请确认 GitHub 网络与 Root 权限后重试。");});}
        });
    }
    private void confirmInstall(){
        if(busy||available==null)return;
        var r=available;
        new AlertDialog.Builder(act).setTitle("更新至 v"+r.version()+"？")
            .setMessage("下载并验证正式 APK 后通过 Root 覆盖安装，保留现有配置。安装后请按需重启手机。")
            .setNegativeButton("取消",null).setPositiveButton("安装",(d,w)->{
                enabled(false);status.setText("正在下载、校验并安装…");
                worker.execute(()->{
                    try{ReleaseUpdater.installRoot(act,r,false);onUi(()->{enabled(true);status.setText("安装完成，请按需重启手机。");});}
                    catch(Exception e){onUi(()->{enabled(true);status.setText("安装失败："+e.getClass().getSimpleName());new AlertDialog.Builder(act).setTitle("无法完成应用内安装").setMessage("可前往 GitHub 正式 Release 手动下载安装。").setNegativeButton("取消",null).setPositiveButton("打开 Release",(x,y)->open(ReleaseUpdater.REPO+"/releases/tag/v"+r.version())).show();});}
                });
            }).show();
    }
}
