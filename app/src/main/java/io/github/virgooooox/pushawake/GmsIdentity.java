package io.github.virgooooox.pushawake;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.ZipFile;
final class GmsIdentity {
    record Snapshot(String baseHash,String codeFingerprint,String installStamp){}
    static String hex(byte[] b){StringBuilder s=new StringBuilder(b.length*2);for(byte x:b){s.append(Character.forDigit((x>>>4)&15,16)).append(Character.forDigit(x&15,16));}return s.toString();}
    static String textHash(String s){
        try{return hex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));}
        catch(Exception e){throw new IllegalStateException(e);}
    }
    static String sha256(String path)throws Exception{
        MessageDigest d=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new BufferedInputStream(new FileInputStream(path),128*1024)){
            byte[] b=new byte[128*1024];int n;while((n=in.read(b))!=-1)d.update(b,0,n);
        }
        return hex(d.digest());
    }
    private static List<String> paths(String base,String[] splits){
        if(base==null||base.isEmpty())throw new IllegalArgumentException("no base");
        List<String> p=new ArrayList<>();p.add(base);
        if(splits!=null){String[] x=splits.clone();Arrays.sort(x);p.addAll(Arrays.asList(x));}return p;
    }
    private static void add(MessageDigest d,String s){byte[] b=s.getBytes(StandardCharsets.UTF_8);d.update((byte)(b.length>>>24));d.update((byte)(b.length>>>16));d.update((byte)(b.length>>>8));d.update((byte)b.length);d.update(b);}
    static String stamp(String base,String[] splits)throws Exception{
        MessageDigest d=MessageDigest.getInstance("SHA-256");
        for(String p:paths(base,splits)){File f=new File(p);if(!f.isFile())throw new IOException("APK missing");add(d,p);add(d,Long.toString(f.length()));add(d,Long.toString(f.lastModified()));}
        return hex(d.digest());
    }
    static Snapshot snapshot(String base,String[] splits)throws Exception{
        String before=stamp(base,splits);String hash=sha256(base);
        MessageDigest code=MessageDigest.getInstance("SHA-256");
        add(code,"base");add(code,hash);
        for(String p:paths(base,splits))if(!p.equals(base)){
            boolean hasDex;try(ZipFile zip=new ZipFile(p)){hasDex=zip.stream().anyMatch(e->e.getName().matches("classes(?:[0-9]+)?\\.dex"));}
            if(hasDex){add(code,new File(p).getName());add(code,sha256(p));}
        }
        if(!before.equals(stamp(base,splits)))throw new IOException("APK identity changed");
        return new Snapshot(hash,hex(code.digest()),before);
    }
}
