package io.github.virgooooox.pushawake;

import io.github.virgooooox.pushawake.scan.QueueTemplate;
import io.github.virgooooox.pushawake.scan.McsTemplate;
import java.util.*;

/** Private fixture replay. Force both samples through the non-preset path. */
public final class RoleFixtureTest {
    static void check(boolean value,String name) {
        if(!value)throw new AssertionError(name);
        System.out.println("PASS "+name);
    }
    public static void main(String[] args)throws Exception {
        boolean latest=args[0].equals("264934035");
        if(!latest && !args[0].equals("264832035"))throw new IllegalArgumentException("fixture version");
        String apk=args[1]; String[] splits=Arrays.copyOfRange(args,2,args.length);
        var id=GmsIdentity.snapshot(apk,splits);
        long version=Long.parseLong(args[0]);
        String queue=latest?"Lcssh;->o(Limsk;)Z":"Lcrnr;->o(Lijol;)Z";
        String send=latest?"Lcsue;->A(Lcsvc;Ljvjz;)Lgwsa;":"Lcrpo;->A(Lcrqm;Ljrxs;)Lguad;";
        var e=QueueTemplate.inspect(apk,splits,queue);
        var m=McsTemplate.inspect(apk,splits,send);
        check(e.roles()!=null && GmsMapping.ROLES.equals(e.roles().digest()),"role proof "+version);
        check(McsMapping.ROLES.equals(m.equivalent()),"MCS protocol "+version);
        String unknown="0".repeat(64);
        var alt=new QueueTemplate.Evidence(unknown,e.queue(),e.message(),e.fields(),e.methods(),e.callers(),
                e.ttlMask(),e.presenceRef(),e.ttlRef(),unknown,e.roles());
        var altMcs=new McsTemplate.Evidence(m.sendDigest(),unknown,m.send(),m.bridge(),m.finish(),m.copy(),m.mutable(),
                m.backing(),m.context(),m.last(),m.tag(),m.writer(),m.callback(),m.fields(),m.equivalent());
        var q=MappingVerifier.verify(version,id,alt);
        var s=McsMappingVerifier.verify(version,id,altMcs);
        check(q!=null && q.descriptor().equals(queue) && q.dispatchClass.equals(latest?"csnj":"crit")
            && q.dispatchMethod.equals(latest?"s":"r") && q.dispatchWake.equals(latest?"gsep":"gpnn")
            && q.dispatchExtras.equals(latest?"cslw":"crhg") && q.target.equals("d") && q.priority.equals("o")
            && q.ttl.equals("j") && q.presence.equals("b"),"package/priority/TTL and dispatch");
        check(s!=null && s.client().equals(latest?"csue":"crpo") && s.base().equals(latest?"jvih":"jrwb")
            && s.context().equals("l") && s.last().equals("z") && s.send().equals("A") && s.finish().equals("J")
            && s.fields().get(4).type().equals(q.messageClass) && s.fields().get(4).status().equals("l"),
            "MCS client, callback and data message");
        check(GmsMapping.decode(q.encode()).sameIdentity(version,id) && McsMapping.decode(s.encode()).equals(s),
            "cache identity");
        check(!q.sameIdentity(version+1,id) && !s.sameIdentity(version+1,id),"other version denied");
        check(q.shouldBypass(5,32768,60,true) && !q.shouldBypass(5,32768,0,true)
            && !q.shouldBypass(10,32768,60,true) && !q.shouldBypass(17,32768,60,true)
            && !q.shouldBypass(5,32768,60,false),"effective priority/TTL/authorization");
        check(MappingVerifier.verify(version,id,new QueueTemplate.Evidence(unknown,e.queue(),e.message(),
            e.fields(),e.methods(),2,65536,e.presenceRef(),e.ttlRef(),unknown,e.roles()))==null,"wrong mask");
        check(MappingVerifier.verify(version,id,new QueueTemplate.Evidence(unknown,e.queue(),e.message(),
            e.fields(),e.methods(),1,32768,e.presenceRef(),e.ttlRef(),unknown,e.roles()))==null,"missing caller");
        check(McsMappingVerifier.verify(version,id,new McsTemplate.Evidence(unknown,unknown,m.send(),m.bridge(),
            m.finish(),m.copy(),m.mutable(),m.backing(),m.context(),m.last(),m.tag(),m.writer(),m.callback(),
            m.fields(),m.equivalent()))==null,"unreviewed send");
        var actualQ=MappingVerifier.verify(version,id,e);
        var actualM=McsMappingVerifier.verify(version,id,m);
        if(latest) {
            check(q.encode().equals(GmsMapping.audited(version,id).encode())
                && s.equals(McsMapping.audited(version,id)),"both presets identical to role results");
            var wrong=new GmsIdentity.Snapshot(id.baseHash(),unknown,id.installStamp());
            check(GmsMapping.audited(version,wrong)==null && McsMapping.audited(version,wrong)==null,
                "wrong split rejected for both presets");
            check(MappingVerifier.verify(version+1,id,e).version==version+1
                && McsMappingVerifier.verify(version+1,id,m).version()==version+1
                && !PresetMappings.supportsVersion(version+1),"unlisted version still uses dynamic rules");
            check(actualQ.encode().equals(q.encode()) && actualM.equals(s),"automatic fallback without forced hashes");
        } else {
            check(actualQ.encode().equals(GmsMapping.audited(version,id).encode())
                && actualM.equals(McsMapping.audited(version,id)),"strict path retained");
            check(Arrays.equals(Arrays.copyOfRange(q.encode().split("[|]"),7,22),Arrays.copyOfRange(actualQ.encode().split("[|]"),7,22))
                && Arrays.equals(Arrays.copyOfRange(s.encode().split("[|]"),7,56),Arrays.copyOfRange(actualM.encode().split("[|]"),7,56)),
                "semantic fields identical to audited preset");
        }
    }
}
