package io.github.virgooooox.pushawake;
import android.app.job.*;
import android.content.*;
import android.util.Log;

final class AdaptationJobs {
    static final int PERIODIC=73001, ONCE=73002, UPDATE=73004;
    static final String UPDATE_ACTION="io.github.virgooooox.pushawake.GMS_UPDATED";
    static void schedulePeriodic(Context c){
        try{
            JobScheduler s=c.getSystemService(JobScheduler.class);
            if(s==null||s.getPendingJob(PERIODIC)!=null)return;
            var j=new JobInfo.Builder(PERIODIC,new ComponentName(c,AdaptationJobService.class))
                .setPeriodic(6*60*60*1000L,60*60*1000L).setPersisted(true).setRequiresBatteryNotLow(true).build();
            Log.i("PushAwakeAuto","periodic scheduled="+(s.schedule(j)==JobScheduler.RESULT_SUCCESS));
        }catch(Throwable t){Log.w("PushAwakeAuto","periodic schedule unavailable: "+t.getClass().getSimpleName());}
    }
    static void scheduleOnce(Context c){
        try{
            JobScheduler s=c.getSystemService(JobScheduler.class);if(s==null||s.getPendingJob(ONCE)!=null)return;
            var j=new JobInfo.Builder(ONCE,new ComponentName(c,AdaptationJobService.class))
                .setMinimumLatency(5000L).setBackoffCriteria(15*60*1000L,JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                .setRequiresBatteryNotLow(true).build();
            Log.i("PushAwakeAuto","update scheduled="+(s.schedule(j)==JobScheduler.RESULT_SUCCESS));
        }catch(Throwable t){Log.w("PushAwakeAuto","update schedule unavailable: "+t.getClass().getSimpleName());}
    }
    static void scheduleUpdate(Context c){
        try{
            JobScheduler s=c.getSystemService(JobScheduler.class);if(s==null||s.getPendingJob(UPDATE)!=null)return;
            ComponentName component=new ComponentName(c,AdaptationJobService.class);
            if(android.os.Build.VERSION.SDK_INT>=31){
                try{if(s.schedule(new JobInfo.Builder(UPDATE,component).setExpedited(true).build())==JobScheduler.RESULT_SUCCESS){
                    Log.i("PushAwakeAuto","GMS update expedited job scheduled");return;
                }}catch(Throwable ignored){}
            }
            var j=new JobInfo.Builder(UPDATE,component).setMinimumLatency(0)
                .setRequiresBatteryNotLow(true).setBackoffCriteria(15*60*1000L,JobInfo.BACKOFF_POLICY_EXPONENTIAL).build();
            Log.i("PushAwakeAuto","GMS update fallback scheduled="+(s.schedule(j)==JobScheduler.RESULT_SUCCESS));
        }catch(Throwable t){Log.w("PushAwakeAuto","GMS update schedule unavailable: "+t.getClass().getSimpleName());}
    }
}
