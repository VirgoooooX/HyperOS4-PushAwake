package io.github.virgooooox.pushawake;
public final class ReleaseVersionTest {
    public static void main(String[] args){
        test("1.10.0","1.9.9",1);
        test("1.1.0","1.1.0",0);
        test("1.0.1","1.1.0",-1);
        test("2.0.0","1.99.99",1);
        for(String bad:new String[]{"1.1","1.2.0-rc.1","v1.1.0","1.2.3/abc","100000000.0.0"}){
            try{ReleaseVersion.compare(bad,"1.1.0");throw new AssertionError("Accepted "+bad);}
            catch(IllegalArgumentException expected){}
        }
        System.out.println("ReleaseVersionTest PASS");
    }
    private static void test(String a,String b,int expected){
        if(Integer.signum(ReleaseVersion.compare(a,b))!=expected)throw new AssertionError(a+" vs "+b);
    }
}
