package io.github.virgooooox.pushawake;

import java.util.*;

/** Independently verified MCS mapping. No DEX or native scanner dependency. */
record McsMapping(long version,String baseHash,String fingerprint,String stamp,String template,
                  String client,String connection,String builder,String proto,String future,String codec,
                  String send,String tag,String last,String context,String base,String message,
                  String backing,String finish,String bridge,String copy,String mutable,String writer,String callback,
                  List<StatusField> fields) {
    static final int SCHEMA=1,RULE=2;
    static final String CURRENT="f7aed4b1f859fe22aad2e0641d700c623cf253af60af59087a27128c908ffab0";
    static final String OLDER="d55b82e2d3a21e28825801fcf7e98f1c8f95b35b33bae5dbc7cdb6da0c88043f";
    static final String DEC_2026="3c08371eb311eacb98cb2ea4069ecfa03b592bcc2031ee1268fb03f882c18a7a";
    record StatusField(String type,String presence,String status,int mask,int tag){}
    McsMapping {fields=List.copyOf(fields);}
    static boolean supported(String t){return CURRENT.equals(t)||OLDER.equals(t)||DEC_2026.equals(t);}
    private static final int[] TAGS={0,1,2,7,8,20},MASKS={4,4,8192,2048,262144,4};
    static String label(int tag){return switch(tag){case 0->"heartbeat_ping";case 1->"heartbeat_ack";case 2->"login";case 7->"iq";case 8->"data";case 20->"tag20";default->throw new IllegalArgumentException("tag");};}
    private List<String> names(){return List.of(client,connection,builder,proto,future,codec,send,tag,last,context,base,message,backing,finish,bridge,copy,mutable,writer,callback);}
    boolean validDynamic(){
        try{
            if(version<=0||!GmsMapping.hex(baseHash)||!GmsMapping.hex(fingerprint)||!GmsMapping.hex(stamp)||!supported(template)||!names().stream().allMatch(GmsMapping::name)
                    ||finish.equals(bridge)||copy.equals(finish)||copy.equals(bridge)||last.equals(context)||fields.size()!=6)return false;
            Set<String> types=new HashSet<>();
            for(int i=0;i<6;i++){StatusField f=fields.get(i);
                if(!GmsMapping.name(f.type)||!GmsMapping.name(f.presence)||!GmsMapping.name(f.status)||f.presence.equals(f.status)||!types.add(f.type)||f.tag!=TAGS[i]||f.mask!=MASKS[i])return false;
            }
            return true;
        }catch(Throwable t){return false;}
    }
    boolean sameIdentity(long v,GmsIdentity.Snapshot id){return version==v&&Objects.equals(baseHash,id.baseHash())&&Objects.equals(fingerprint,id.codeFingerprint())&&Objects.equals(stamp,id.installStamp());}
    String encode(){
        if(!validDynamic())throw new IllegalArgumentException("unverified MCS mapping");
        List<String> a=new ArrayList<>(List.of(""+SCHEMA,""+RULE,""+version,baseHash,fingerprint,stamp,template));a.addAll(names());
        for(StatusField f:fields)a.addAll(List.of(f.type,f.presence,f.status,""+f.mask,""+f.tag));
        String payload=String.join("|",a);return payload+"|"+GmsIdentity.textHash(payload);
    }
    static McsMapping decode(String raw){
        try{
            if(raw==null||raw.length()>8192)return null;
            String[] a=raw.split("\\|",-1);
            if(a.length!=57||Integer.parseInt(a[0])!=SCHEMA||Integer.parseInt(a[1])!=RULE||!GmsIdentity.textHash(raw.substring(0,raw.lastIndexOf('|'))).equals(a[56]))return null;
            List<StatusField> f=new ArrayList<>();
            for(int i=26;i<56;i+=5)f.add(new StatusField(a[i],a[i+1],a[i+2],Integer.parseInt(a[i+3]),Integer.parseInt(a[i+4])));
            var m=new McsMapping(Long.parseLong(a[2]),a[3],a[4],a[5],a[6],a[7],a[8],a[9],a[10],a[11],a[12],a[13],a[14],a[15],a[16],a[17],a[18],a[19],a[20],a[21],a[22],a[23],a[24],a[25],f);
            return m.validDynamic()?m:null;
        }catch(Throwable t){return null;}
    }
    static McsMapping audited(long version,GmsIdentity.Snapshot id){
        if(GmsMapping.audited(version,id)==null)return null;
        return new McsMapping(version,id.baseHash(),id.codeFingerprint(),id.installStamp(),CURRENT,
            "cqem","cqfj","jpeb","jpec","grnh","cqet","A","a","z","l","jpck","jpcq","b","J","L","O","ak","cqej","cqdz",
            List.of(new StatusField("igei","b","d",4,0),new StatusField("igef","b","d",4,1),
                new StatusField("igev","b","p",8192,2),new StatusField("igen","b","g",2048,7),
                new StatusField("igea","b","l",262144,8),new StatusField("igdw","b","d",4,20)));
    }
}
