package io.github.virgooooox.pushawake;

import java.util.Objects;

/** Audited queue semantics and code identity; no scanner/native dependency. */
final class GmsMapping {
    static final int SCHEMA = 1, RULE = 2;
    static final String CURRENT_TEMPLATE="e8a86f7aa10be949dd140855d4c0adf08de53e8925b13237532056aa5f4272a6";
    static final String ROLES="4e322a12dafd3ef1eaa6d524b26be2b2ec7bde0a3f1d69cd1782647fbb430f49";
    record RuleProfile(int callers,int presenceRole,int ttlRole,int priorityRole,int targetRole,int dispatchRole,int ttlMask,int normal,int high,int reduced){}
    static RuleProfile profile(String t){
        // Local proof order: presence, TTL, priority, package and the unique dispatch.
        if(ROLES.equals(t))return new RuleProfile(2,0,1,2,3,0,32768,5,10,17);
        if(CURRENT_TEMPLATE.equals(t)||"cfddd1a6e5742a837a9bebbb018c61ec41a5dbf8f23ab5bfcf327cd5670d369a".equals(t))return new RuleProfile(2,0,1,4,18,77,32768,5,10,17);
        // Audited structural family from 26.48.32; not tied to a version number.
        if("2ab613f0e6acb49d9b4ce29b8f001ac2d59045ffe2c024f4588ffd0cc391e566".equals(t)||"010633b5fd65211d9df44d7465fe99bf97b1d27e69d3f4785ba79c2fd47af41d".equals(t))return new RuleProfile(2,0,1,4,21,79,32768,5,10,17);
        if(OLDER_TEMPLATE.equals(t)||"ecf4e4f4e197f5760c22c34aa609135f3f865457fd8daa45ee6a9cc84b634f78".equals(t))return new RuleProfile(1,0,1,4,18,76,32768,5,10,17);
        return null;
    }
    static final String OLDER_TEMPLATE="d30e8c729821bd6841057f2df3584ddb02ed52150f8df93456663be77a7efe06";
    final long version;
    final String baseSha256, codeFingerprint, installStamp, template, queueClass, queueMethod, messageClass, target, priority, ttl, presence;
    final int ttlMask, normal, high, reduced;
    final String dispatchClass, dispatchMethod, dispatchWake, dispatchExtras;
    GmsMapping(long version, String baseSha256, String codeFingerprint, String installStamp, String template,
               String queueClass, String queueMethod, String messageClass, String target, String priority, String ttl, String presence,
               int ttlMask, int normal, int high, int reduced,
               String dispatchClass, String dispatchMethod, String dispatchWake, String dispatchExtras) {
        this.version=version; this.baseSha256=baseSha256;this.codeFingerprint=codeFingerprint;this.installStamp=installStamp;this.template=template;
        this.queueClass=queueClass; this.queueMethod=queueMethod; this.messageClass=messageClass; this.target=target;
        this.priority=priority; this.ttl=ttl; this.presence=presence; this.ttlMask=ttlMask;
        this.normal=normal; this.high=high; this.reduced=reduced;
        this.dispatchClass=dispatchClass; this.dispatchMethod=dispatchMethod;
        this.dispatchWake=dispatchWake; this.dispatchExtras=dispatchExtras;
    }
    static final GmsMapping AUDITED = new GmsMapping(264531035L,
        "bd596149da4178510fdb00abf417747300e45e73b08433dadbd6e14b329ba6f2",
        "2547db080160699a5c13d0f595542bfa0f95c83045f110a1c8bed43f02cbae84","",CURRENT_TEMPLATE,
        "cqcp","o","igea","d","o","j","b",32768,5,10,17,"cpxu","r","gncr","cpwh");
    static GmsMapping audited(long version,GmsIdentity.Snapshot id){
        return PresetMappings.queue(version,id);
    }
    boolean shouldBypass(int prio,int bits,long ttlValue,boolean authorized){
        return authorized&&prio==normal&&((bits&ttlMask)==0||ttlValue>0);
    }
    String descriptor(){return "L"+queueClass.replace('.','/')+";->"+queueMethod+"(L"+messageClass.replace('.','/')+";)Z";}
    static boolean supportedTemplate(String t){return profile(t)!=null;}
    static boolean hex(String v){return v!=null&&v.matches("[0-9a-f]{64}");}
    static boolean name(String v){return v!=null&&v.length()<=200&&v.matches("[A-Za-z_$][A-Za-z0-9_$.]*");}
    boolean validDynamic(){
        RuleProfile rule=profile(template);
        return rule!=null&& version>0&&hex(baseSha256)&&hex(codeFingerprint)&&hex(installStamp)&&supportedTemplate(template)
            &&name(queueClass)&&name(queueMethod)&&name(messageClass)&&name(target)&&name(priority)&&name(ttl)&&name(presence)
            &&name(dispatchClass)&&name(dispatchMethod)&&name(dispatchWake)&&name(dispatchExtras)
            &&new java.util.HashSet<>(java.util.List.of(target,priority,ttl,presence)).size()==4
            &&ttlMask==rule.ttlMask()&&normal==rule.normal()&&high==rule.high()&&reduced==rule.reduced();
    }
    boolean sameIdentity(long v,GmsIdentity.Snapshot id){
        return version==v&&Objects.equals(baseSha256,id.baseHash())&&Objects.equals(codeFingerprint,id.codeFingerprint())
                &&Objects.equals(installStamp,id.installStamp());
    }
    String encode(){
        if(!validDynamic())throw new IllegalArgumentException("unverified mapping");
        String payload=String.join("|",String.valueOf(SCHEMA),String.valueOf(RULE),String.valueOf(version),baseSha256,
            codeFingerprint,installStamp,template,queueClass,queueMethod,messageClass,target,priority,ttl,presence,
            String.valueOf(ttlMask),String.valueOf(normal),String.valueOf(high),String.valueOf(reduced),
            dispatchClass,dispatchMethod,dispatchWake,dispatchExtras);
        return payload+"|"+GmsIdentity.textHash(payload);
    }
    static GmsMapping decode(String raw){
        try{
            if(raw==null||raw.length()>4096)return null;
            String[] a=raw.split("\\|",-1);
            if(a.length!=23||Integer.parseInt(a[0])!=SCHEMA||Integer.parseInt(a[1])!=RULE)return null;
            if(!GmsIdentity.textHash(raw.substring(0,raw.lastIndexOf('|'))).equals(a[22]))return null;
            GmsMapping m=new GmsMapping(Long.parseLong(a[2]),a[3],a[4],a[5],a[6],a[7],a[8],a[9],a[10],a[11],a[12],a[13],
                    Integer.parseInt(a[14]),Integer.parseInt(a[15]),Integer.parseInt(a[16]),Integer.parseInt(a[17]),a[18],a[19],a[20],a[21]);
            return m.validDynamic()?m:null;
        }catch(Throwable t){return null;}
    }
}
