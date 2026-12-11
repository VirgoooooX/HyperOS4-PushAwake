package io.github.virgooooox.pushawake;
import io.github.virgooooox.pushawake.scan.McsTemplate;
import java.util.*;
public final class McsMappingTest {
    private static int passed;
    private static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);passed++;System.out.println("PASS "+name);}
    static String edited(String raw,int role,String value){
        String[] a=raw.split("\\|",-1);a[role]=value;
        String body=String.join("|",Arrays.copyOf(a,a.length-1));return body+"|"+GmsIdentity.textHash(body);
    }
    public static void main(String[] args)throws Exception{
        var id=new GmsIdentity.Snapshot(GmsMapping.AUDITED.baseSha256,GmsMapping.AUDITED.codeFingerprint,"1".repeat(64));
        var fixed=McsMapping.audited(GmsMapping.AUDITED.version,id);
        check(fixed!=null&&fixed.validDynamic(),"static identity");
        String raw=fixed.encode();
        check(fixed.equals(McsMapping.decode(raw)),"MCS cache round trip");
        check(McsMapping.decode(raw+"x")==null,"corrupt cache rejected");
        check(McsMapping.decode(edited(raw,6,"0".repeat(64)))==null,"unknown template rejected");
        check(McsMapping.decode(edited(raw,29,"8"))==null,"changed presence mask rejected");
        check(McsMapping.decode(edited(raw,30,"1"))==null,"changed tag rejected");
        check(McsMapping.decode(edited(raw,27,"d"))==null,"presence/status alias rejected");
        check(McsMapping.decode(edited(raw,20,"L"))==null,"finish/bridge alias rejected");
        check(!fixed.sameIdentity(fixed.version()+1,id),"version mismatch");
        check(!fixed.sameIdentity(fixed.version(),new GmsIdentity.Snapshot(id.baseHash(),id.codeFingerprint(),"2".repeat(64))),"stamp mismatch");
        check(McsMapping.audited(fixed.version(),new GmsIdentity.Snapshot("0".repeat(64),id.codeFingerprint(),id.installStamp()))==null,"unknown base refused");
        if(args.length>=2){
            String[] splits=Arrays.copyOfRange(args,2,args.length);
            verify(args[0],splits,264531035L,"Lcqem;->A(Lcqfj;Ljpeb;)Lgrnh;",McsMapping.CURRENT,"cqem","jpck","J","z");
            verify(args[1],null,263032035L,"Lcgza;->f(Lcgzv;Livgs;)Lfzpt;",McsMapping.OLDER,"cgza","ivfb","J","B");
        }
        System.out.println("McsMappingTest "+passed+" checks passed");
    }
    static void verify(String apk,String[] splits,long version,String candidate,String template,String client,String base,String finish,String last)throws Exception{
        var id=GmsIdentity.snapshot(apk,splits);
        var e=McsTemplate.inspect(apk,splits,candidate);
        var m=McsMappingVerifier.verify(version,id,e);
        check(m!=null&&m.template().equals(template)&&m.client().equals(client)&&m.base().equals(base)&&m.finish().equals(finish)&&m.last().equals(last),"verified DEX fixture "+version);
        check(m.equals(McsMapping.decode(m.encode()))&&m.sameIdentity(version,id),"fixture cache "+version);
        check(m.equals(McsMapping.audited(version,id)),"static/dynamic layout equality "+version);
        check(McsMapping.audited(version,new GmsIdentity.Snapshot(id.baseHash(),"0".repeat(64),id.installStamp()))==null,"MCS preset rejects wrong code fingerprint");
        var invalid=new McsTemplate.Evidence("0".repeat(64),e.digest(),e.send(),e.bridge(),e.finish(),e.copy(),e.mutable(),e.backing(),e.context(),e.last(),e.tag(),e.writer(),e.callback(),e.fields());
        check(McsMappingVerifier.verify(version,id,invalid)==null,"send digest mismatch "+version);
        System.out.println("MCS verified template "+m.template());
    }
}
