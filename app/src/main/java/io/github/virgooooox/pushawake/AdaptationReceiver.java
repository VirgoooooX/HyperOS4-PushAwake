package io.github.virgooooox.pushawake;
import android.content.*;

/** Receivers schedule bounded jobs; never perform APK scanning inside a broadcast. */
public final class AdaptationReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i){
        String a=i.getAction();
        if(!Intent.ACTION_BOOT_COMPLETED.equals(a)&&!Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)&&!AdaptationJobs.UPDATE_ACTION.equals(a))return;
        AdaptationJobs.schedulePeriodic(c);
        ReleaseUpdateJob.schedule(c);
        if(AdaptationJobs.UPDATE_ACTION.equals(a))AdaptationJobs.scheduleUpdate(c);
        else AdaptationJobs.scheduleOnce(c);
    }
}
