package io.github.virgooooox.pushawake;

import java.util.Calendar;
import java.util.Locale;

/** Only the OEM nightDoze policy. Missing or invalid input follows native. */
record NightFreezePolicy(int mode, int start, int end) {
    static final String KEY="night_freeze_policy";
    static final int SYSTEM=0, CUSTOM=1, OFF=2;
    static final NightFreezePolicy NATIVE=new NightFreezePolicy(SYSTEM,1380,480);
    static final NightFreezePolicy DISABLED=new NightFreezePolicy(OFF,60,360);
    static NightFreezePolicy custom(int start,int end){
        if(start<0||start>=1440||end<0||end>=1440||start==end)return NATIVE;
        return new NightFreezePolicy(CUSTOM,start,end);
    }
    static NightFreezePolicy parse(String raw){
        if("off".equals(raw))return DISABLED;
        if(raw==null)return NATIVE;
        try{
            String[] a=raw.split(":",-1);
            if(a.length==3&&a[0].equals("custom"))return custom(Integer.parseInt(a[1]),Integer.parseInt(a[2]));
        }catch(RuntimeException ignored){}
        return NATIVE;
    }
    String encode(){return mode==OFF?"off":mode==CUSTOM?"custom:"+start+":"+end:"system";}
    boolean contains(int minute){
        if(mode==OFF)return false;
        return start<end?minute>=start&&minute<end:minute>=start||minute<end;
    }
    boolean now(){
        Calendar c=Calendar.getInstance();
        return contains(c.get(Calendar.HOUR_OF_DAY)*60+c.get(Calendar.MINUTE));
    }
    long nextStart(Calendar now){
        Calendar c=(Calendar)now.clone();
        c.set(Calendar.HOUR_OF_DAY,start/60);c.set(Calendar.MINUTE,start%60);
        c.set(Calendar.SECOND,0);c.set(Calendar.MILLISECOND,0);
        if(c.getTimeInMillis()<=now.getTimeInMillis())c.add(Calendar.DAY_OF_YEAR,1);
        return c.getTimeInMillis();
    }
    static String time(int minute){return String.format(Locale.ROOT,"%02d:%02d",minute/60,minute%60);}
}
