package io.github.virgooooox.pushawake;
import java.util.*;
public class NightFreezePolicyTest {
    static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);System.out.println("PASS "+name);}
    static Calendar at(int h,int m){Calendar c=Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));c.clear();c.set(2026,Calendar.DECEMBER,6,h,m,0);return c;}
    public static void main(String[] args){
        var n=NightFreezePolicy.NATIVE;
        check(n.contains(1380)&&n.contains(479)&&!n.contains(480)&&!n.contains(1379),"native boundaries");
        var p=NightFreezePolicy.custom(60,360);
        check(!p.contains(59)&&p.contains(60)&&p.contains(359)&&!p.contains(360),"custom boundaries");
        var w=NightFreezePolicy.custom(1410,390);
        check(w.contains(1439)&&w.contains(0)&&w.contains(389)&&!w.contains(390)&&!w.contains(1409),"cross midnight");
        check(!NightFreezePolicy.DISABLED.contains(0)&&!NightFreezePolicy.DISABLED.contains(1380),"off");
        check(NightFreezePolicy.parse(null)==n&&NightFreezePolicy.parse("bad")==n&&NightFreezePolicy.parse("custom:-1:10")==n&&NightFreezePolicy.parse("custom:60:60")==n&&NightFreezePolicy.parse("custom:0:1440")==n,"invalid fallback");
        check(NightFreezePolicy.parse(p.encode()).equals(p)&&NightFreezePolicy.parse("off")==NightFreezePolicy.DISABLED,"round trip");
        check(p.nextStart(at(0,30))==at(1,0).getTimeInMillis(),"next alarm same day");
        Calendar tomorrow=at(1,0);tomorrow.add(Calendar.DAY_OF_YEAR,1);
        check(p.nextStart(at(1,0))==tomorrow.getTimeInMillis()&&p.nextStart(at(7,0))==tomorrow.getTimeInMillis(),"next alarm next day");
    }
}
