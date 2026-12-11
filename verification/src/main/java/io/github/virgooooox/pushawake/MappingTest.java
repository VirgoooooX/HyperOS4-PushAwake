package io.github.virgooooox.pushawake;
import io.github.virgooooox.pushawake.scan.QueueTemplate;
import java.util.*;
public class MappingTest {
    static void check(boolean b,String label){if(!b)throw new AssertionError(label);System.out.println("PASS "+label);}
    static void test(String apk,String[] splits,long version,String candidate,String queue,String msg,String expectedDispatch)throws Exception{
        var id=GmsIdentity.snapshot(apk,splits);
        var e=QueueTemplate.inspect(apk,splits,candidate);
        GmsMapping m=MappingVerifier.verify(version,id,e);
        check(m!=null,"template "+version);
        var preset=GmsMapping.audited(version,id);
        check(preset!=null&&preset.encode().equals(m.encode()),"preset matches verified fixture "+version);
        check(GmsMapping.audited(version,new GmsIdentity.Snapshot(id.baseHash(),"0".repeat(64),id.installStamp()))==null,"preset rejects wrong code fingerprint");
        var normalized=MappingVerifier.verify(version,id,new QueueTemplate.Evidence("0".repeat(64),e.queue(),e.message(),e.fields(),e.methods(),e.callers(),e.ttlMask(),e.presenceRef(),e.ttlRef(),e.normalizedDigest()));
        check(normalized!=null&&normalized.template.equals(e.normalizedDigest())&&normalized.descriptor().equals(m.descriptor()),"equivalent encoding profile");
        check(MappingVerifier.verify(version,id,new QueueTemplate.Evidence("0".repeat(64),e.queue(),e.message(),e.fields(),e.methods(),e.callers(),65536,e.presenceRef(),e.ttlRef(),e.normalizedDigest()))==null,"equivalent profile still rejects changed TTL mask");
        check(m.queueClass.equals(queue)&&m.messageClass.equals(msg)&&m.queueMethod.equals("o")
                &&m.target.equals("d")&&m.priority.equals("o")&&m.ttl.equals("j")&&m.presence.equals("b")
                &&m.dispatchClass.equals(expectedDispatch),"field/dispatch roles "+version);
        check(m.sameIdentity(version,id),"exact fingerprint "+version);
        check(!m.sameIdentity(version+1,id),"different version rejected");
        check(!m.sameIdentity(version,new GmsIdentity.Snapshot(id.baseHash(),"0".repeat(64),id.installStamp())),"different fingerprint rejected");
        check(!m.sameIdentity(version,new GmsIdentity.Snapshot(id.baseHash(),id.codeFingerprint(),"0".repeat(64))),"different installation rejected");
        check(m.shouldBypass(5,32768,30,true)&&m.shouldBypass(5,0,0,true),"normal eligible");
        check(!m.shouldBypass(10,32768,30,true)&&!m.shouldBypass(17,32768,30,true)&&!m.shouldBypass(-1,32768,30,true),"high/reduced/unknown pass through");
        check(!m.shouldBypass(5,32768,0,true)&&!m.shouldBypass(5,32768,-1,true)&&!m.shouldBypass(5,32768,30,false),"TTL/authorization guards");
        String raw=m.encode();GmsMapping roundtrip=GmsMapping.decode(raw);
        check(roundtrip!=null&&roundtrip.encode().equals(raw),"cache roundtrip");
        check(GmsMapping.decode(raw.substring(0,raw.length()-1))==null,"truncated cache");
        check(GmsMapping.decode("99"+raw.substring(1))==null,"schema mismatch");
        check(GmsMapping.decode(raw.replace("|32768|","|65536|"))==null,"changed mask/checksum");
        check(GmsMapping.decode(raw.replace("|d|o|j|b|","|e|o|j|b|"))==null,"changed field/checksum");
        check(MappingVerifier.verify(version,id,new QueueTemplate.Evidence("0".repeat(64),e.queue(),e.message(),e.fields(),e.methods(),e.callers(),e.ttlMask(),e.presenceRef(),e.ttlRef()))==null,"unapproved template");
        check(MappingVerifier.verify(version,id,new QueueTemplate.Evidence(e.digest(),e.queue(),e.message(),e.fields(),e.methods(),e.callers()+1,e.ttlMask(),e.presenceRef(),e.ttlRef()))==null,"wrong caller count");
        check(MappingVerifier.verify(version,id,new QueueTemplate.Evidence(e.digest(),e.queue(),e.message(),e.fields(),e.methods(),e.callers(),65536,e.presenceRef(),e.ttlRef()))==null,"wrong extracted TTL mask");
        System.out.println("MAPPING "+m.descriptor()+" fields="+m.target+","+m.priority+","+m.ttl+","+m.presence+" mask="+m.ttlMask+" normal="+m.normal+" dispatch="+m.dispatchClass+"."+m.dispatchMethod);
    }
    public static void main(String[] args)throws Exception{
        String[] splits=Arrays.copyOfRange(args,2,args.length);
        test(args[0],splits,264531035L,"Lcqcp;->o(Ligea;)Z","cqcp","igea","cpxu");
        test(args[1],null,263032035L,"Lcgxi;->o(Lhmru;)Z","cgxi","hmru","cgtb");
        var snapshot=GmsIdentity.snapshot(args[0],splits);
        check(GmsMapping.audited(264531035L,snapshot)!=null,"static audited identity");
        check(GmsMapping.audited(264531035L,new GmsIdentity.Snapshot(snapshot.baseHash(),"0".repeat(64),snapshot.installStamp()))==null,"static wrong split fingerprint rejected");
    }
}
