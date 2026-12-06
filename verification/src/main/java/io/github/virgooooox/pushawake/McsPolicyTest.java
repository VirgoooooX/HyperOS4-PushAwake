package io.github.virgooooox.pushawake;
public final class McsPolicyTest {
    public static void main(String[] args) {
        if(McsPolicy.enabled(false,false)||McsPolicy.enabled(false,true)||McsPolicy.enabled(true,false)||!McsPolicy.enabled(true,true))
            throw new AssertionError("opt-in/verified");
        for(long v:new long[]{0,1,7,8,9,16,24,Long.MAX_VALUE,Long.MIN_VALUE}) {
            long r=McsPolicy.withoutDoze(v);
            if((r&8L)!=0||(r&~8L)!=(v&~8L))throw new AssertionError("mask");
        }
        System.out.println("McsPolicyTest PASS");
    }
}
