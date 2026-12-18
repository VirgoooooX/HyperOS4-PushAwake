package io.github.virgooooox.pushawake;
import io.github.virgooooox.pushawake.scan.McsTemplate;
import java.util.*;
final class McsMappingVerifier {
    private static String javaType(String d){
        if(!d.startsWith("L")||!d.endsWith(";"))throw new IllegalArgumentException("type");
        String n=d.substring(1,d.length()-1).replace('/','.');
        if(!GmsMapping.name(n))throw new IllegalArgumentException("name");return n;
    }
    private static String owner(String d){return d.substring(0,d.indexOf("->"));}
    private static String member(String d){int end=d.indexOf('(');if(end<0)end=d.indexOf(':');return d.substring(d.indexOf("->")+2,end);}
    private static String ret(String d){return d.substring(d.indexOf(')')+1);}
    private static String args(String d){return d.substring(d.indexOf('(')+1,d.indexOf(')'));}
    private static String field(String d,String owner,String type){if(!owner(d).equals(owner)||!d.endsWith(":"+type))throw new IllegalArgumentException("field");return member(d);}
    static McsMapping verify(long version,GmsIdentity.Snapshot id,McsTemplate.Evidence e){
        try{
            boolean reviewed=McsMapping.CURRENT.equals(e.digest())&&"6bc95f16f911e0f00a800bbcf69a39c2deefcf9fe60e032f60395a2a269e1262".equals(e.sendDigest())
                ||McsMapping.OLDER.equals(e.digest())&&"b2bbca69d3663646ff14c03e268859213bc142daa5b96c2aaa94f8e55aa67233".equals(e.sendDigest())
                ||McsMapping.DEC_2026.equals(e.digest())&&"432ee1a922ca1a9b81d9f7dbb414a1aca7afb73fe8d90f0ff8cbc14cb1f3db67".equals(e.sendDigest());
            String template=e.digest();
            if(!reviewed) {
                if(!McsMapping.ROLES.equals(e.equivalent()) ||
                    !"432ee1a922ca1a9b81d9f7dbb414a1aca7afb73fe8d90f0ff8cbc14cb1f3db67".equals(e.sendDigest()))return null;
                template=e.equivalent();
            }
            if(e.fields().size()!=6)return null;
            String client=owner(e.send()),base=owner(e.bridge()),message=ret(e.finish()),proto=ret(e.bridge());
            String args=args(e.send());int sep=args.indexOf(';');if(sep<1) return null;
            String connection=args.substring(0,sep+1),builder=args.substring(sep+1);
            if(!owner(e.finish()).equals(base)||!owner(e.copy()).equals(base)||!owner(e.mutable()).equals(message)
                    ||!args(e.bridge()).isEmpty()||!args(e.finish()).isEmpty()||!args(e.copy()).isEmpty()||!args(e.mutable()).isEmpty()
                    ||!ret(e.copy()).equals("V")||!ret(e.mutable()).equals("Z")||!args(e.tag()).equals(proto)||!ret(e.tag()).equals("B"))return null;
            var f=new ArrayList<McsMapping.StatusField>();
            for(var x:e.fields())f.add(new McsMapping.StatusField(javaType(x.type()),field(x.presence(),x.type(),"I"),field(x.status(),x.type(),"J"),x.mask(),x.tag()));
            var m=new McsMapping(version,id.baseHash(),id.codeFingerprint(),id.installStamp(),template,
                javaType(client),javaType(connection),javaType(builder),javaType(proto),javaType(ret(e.send())),javaType(owner(e.tag())),
                member(e.send()),member(e.tag()),field(e.last(),client,"Ljava/lang/Long;"),field(e.context(),client,"Landroid/content/Context;"),
                javaType(base),javaType(message),field(e.backing(),base,message),member(e.finish()),member(e.bridge()),member(e.copy()),member(e.mutable()),javaType(e.writer()),javaType(e.callback()),f);
            return m.validDynamic()?m:null;
        }catch(Throwable t){return null;}
    }
}
