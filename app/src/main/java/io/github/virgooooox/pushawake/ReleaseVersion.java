package io.github.virgooooox.pushawake;

/** Numeric stable release ordering; reject suffixes and malformed versions. */
final class ReleaseVersion {
    static int compare(String a,String b){
        if(!a.matches("[0-9]{1,8}\\.[0-9]{1,8}\\.[0-9]{1,8}")||!b.matches("[0-9]{1,8}\\.[0-9]{1,8}\\.[0-9]{1,8}"))throw new IllegalArgumentException("version");
        String[] x=a.split("\\."),y=b.split("\\.");
        for(int i=0;i<3;i++){int n=Integer.compare(Integer.parseInt(x[i]),Integer.parseInt(y[i]));if(n!=0)return n;}
        return 0;
    }
}
