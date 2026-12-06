package io.github.virgooooox.pushawake;
import android.app.job.*;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.util.concurrent.*;
import io.github.libxposed.service.XposedService;

public final class AdaptationJobService extends JobService {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final ConcurrentHashMap<Integer,Object> running=new ConcurrentHashMap<>();
    @Override public boolean onStartJob(JobParameters p){
        Object token=new Object();if(running.putIfAbsent(p.getJobId(),token)!=null)return false;
        ServiceBroker.start();
        worker.execute(()->{
            boolean retry=true;
            try{
                XposedService s=ServiceBroker.get();
                for(int i=0;s==null&&i<40&&running.get(p.getJobId())==token;i++){Thread.sleep(300);s=ServiceBroker.get();}
                if(running.get(p.getJobId())!=token)return;
                if(s==null)Log.w("PushAwakeAuto","background LSPosed connection unavailable");
                else{
                    var result=AdaptationEngine.check(getApplicationContext(),s,false);
                    Log.i("PushAwakeAuto","background check version="+result.version()+" good="+result.good()+" retry="+result.retry()+" new="+result.newMapping()+" mcsGood="+result.mcsGood()+" mcsSource="+result.mcsSource());
                    if(running.get(p.getJobId())==token)AdaptationNotice.update(this,result);
                    retry=result.retry();
                }
            }catch(Throwable t){Log.w("PushAwakeAuto","background check failed: "+t.getClass().getSimpleName());}
            boolean reschedule=retry;
            new Handler(Looper.getMainLooper()).post(()->{if(running.remove(p.getJobId(),token))jobFinished(p,reschedule);});
        });
        return true;
    }
    @Override public boolean onStopJob(JobParameters p){running.remove(p.getJobId());return true;}
    @Override public void onDestroy(){running.clear();worker.shutdownNow();super.onDestroy();}
}
