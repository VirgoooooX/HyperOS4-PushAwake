package io.github.virgooooox.pushawake;
import android.app.job.*;
import android.content.*;

public final class ReleaseUpdateJob extends JobService {
    static final int ID=73101;
    static final long DAY=24*60*60*1000L;
    static void schedule(Context c){
        JobScheduler s=c.getSystemService(JobScheduler.class);
        if(s==null)return;
        if(!ReleaseUpdater.autoCheck(c)){s.cancel(ID);return;}
        if(s.getPendingJob(ID)!=null)return;
        s.schedule(new JobInfo.Builder(ID,new ComponentName(c,ReleaseUpdateJob.class))
            .setPeriodic(DAY,60*60*1000L).setPersisted(true)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setRequiresBatteryNotLow(true).build());
    }
    private volatile Thread running;
    @Override public boolean onStartJob(JobParameters p){
        if(!ReleaseUpdater.autoCheck(this))return false;
        Thread t=new Thread(()->{
            try{
                var r=ReleaseUpdater.check();
                if(Thread.currentThread().isInterrupted()||!ReleaseUpdater.autoCheck(this))return;
                ReleaseUpdater.prefs(this).edit().putLong("last",System.currentTimeMillis()).apply();
                ReleaseUpdater.notice(this,r);
                if(r!=null&&ReleaseUpdater.autoInstall(this))ReleaseUpdater.installRoot(this,r,true);
            }catch(Exception ignored){}
            finally{if(running==Thread.currentThread()){running=null;jobFinished(p,false);}}
        },"release-check");
        running=t;t.start();return true;
    }
    @Override public boolean onStopJob(JobParameters p){
        Thread t=running;running=null;if(t!=null)t.interrupt();return false;
    }
}
