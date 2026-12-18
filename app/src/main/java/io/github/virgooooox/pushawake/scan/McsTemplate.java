package io.github.virgooooox.pushawake.scan;

import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import java.io.*;
import java.util.*;
import java.util.zip.ZipFile;

/** Management-worker only. Candidate discovery does not authorize a hook. */
public final class McsTemplate {
    private McsTemplate(){}
    static final String ANCHOR="Sending enter doze bit.";
    static final class Index {
        final List<MultiDexContainer<? extends DexFile>> containers=new ArrayList<>();
        // Retain only entries containing a requested class. Reuse their backing DEX
        // bytes across the client/builder/proto/codec lookups, rather than inflating
        // the same multi-megabyte entry separately for every role.
        final Map<MultiDexContainer<? extends DexFile>,Map<String,DexFile>> retained=new IdentityHashMap<>();
        Index(String base,String[] splits)throws Exception {
            List<String> paths=new ArrayList<>();paths.add(base);
            if(splits!=null){String[] sorted=splits.clone();Arrays.sort(sorted);paths.addAll(Arrays.asList(sorted));}
            for(String path:paths)try(ZipFile z=new ZipFile(path)){
                if(z.stream().anyMatch(e->e.getName().matches("classes(?:[0-9]+)?\\.dex")))
                    containers.add(DexFileFactory.loadDexContainer(new File(path),Opcodes.getDefault()));
            }
        }
        Map<String,ClassDef> classes(Set<String> names)throws Exception {
            Map<String,ClassDef> out=new HashMap<>();
            for(var c:containers)for(String e:c.getDexEntryNames()){
                var cache=retained.computeIfAbsent(c,key->new HashMap<>());
                DexFile dex=cache.get(e);if(dex==null)dex=c.getEntry(e).getDexFile();
                boolean hit=false;
                for(ClassDef cl:dex.getClasses())if(names.contains(cl.getType())){
                    if(out.put(cl.getType(),cl)!=null)throw new IllegalStateException("duplicate class");hit=true;
                }
                if(hit)cache.put(e,dex);
            }
            if(!out.keySet().equals(names))throw new IllegalStateException("missing class");
            return out;
        }
        List<String> candidates()throws Exception {
            List<String> out=new ArrayList<>();
            for(var c:containers)for(String e:c.getDexEntryNames())for(ClassDef cl:c.getEntry(e).getDexFile().getClasses())for(Method m:cl.getMethods())
                if(m.getParameterTypes().size()==2&&m.getReturnType().startsWith("L")&&anchor(m))out.add(QueueTemplate.descriptor(m));
            return out;
        }
    }
    static boolean anchor(Method m){
        if(m.getImplementation()==null)return false;
        for(Instruction i:m.getImplementation().getInstructions())if(i instanceof ReferenceInstruction r&&r.getReference() instanceof StringReference s&&s.getString().equals(ANCHOR))return true;
        return false;
    }
    static String owner(String d){return d.substring(0,d.indexOf("->"));}
    static Method method(ClassDef cl,String descriptor){
        Method found=null;
        for(Method m:cl.getMethods())if(QueueTemplate.descriptor(m).equals(descriptor)){
            if(found!=null)throw new IllegalStateException("duplicate method");
            found=m;
        }
        if(found==null||found.getImplementation()==null)throw new IllegalStateException("missing method");
        return found;
    }
    public record FieldRole(String type,String presence,String status,int mask,int tag) {}
    public record Evidence(String sendDigest,String digest,String send,String bridge,String finish,String copy,
                           String mutable,String backing,String context,String last,String tag,String writer,String callback,
                           List<FieldRole> fields,String equivalent) {
        public Evidence(String sendDigest,String digest,String send,String bridge,String finish,String copy,
                        String mutable,String backing,String context,String last,String tag,String writer,String callback,
                        List<FieldRole> fields) {
            this(sendDigest,digest,send,bridge,finish,copy,mutable,backing,context,last,tag,writer,callback,fields,"");
        }
    }
    // Optional diagnostic flag lookup in writer/callback. Both field references
    // must come from the already verified send method. Its scratch register must
    // be overwritten immediately, and no instruction may consume the return value.
    static int diagnosticProbe(Method method, List<String> fields, boolean writer) {
        List<Instruction> code=new ArrayList<>();
        method.getImplementation().getInstructions().forEach(code::add);
        int pc=0, found=-1;
        for(int i=0;i+3<code.size();pc+=code.get(i++).getCodeUnits()) {
            Instruction a=code.get(i), b=code.get(i+1), call=code.get(i+2), next=code.get(i+3);
            if(a.getOpcode()!=Opcode.SGET_OBJECT || b.getOpcode()!=Opcode.IGET_OBJECT
                || call.getOpcode()!=Opcode.INVOKE_STATIC || !(call instanceof FiveRegisterInstruction invoke)
                || invoke.getRegisterCount()!=0 || !(a instanceof OneRegisterInstruction load)
                || !(b instanceof TwoRegisterInstruction get) || !(next instanceof TwoRegisterInstruction overwrite)
                || load.getRegisterA()!=get.getRegisterB() || load.getRegisterA()!=get.getRegisterA()
                || overwrite.getRegisterA()!=load.getRegisterA() || overwrite.getRegisterB()==load.getRegisterA()
                || (writer ? i!=1 || next.getOpcode()!=Opcode.IGET_OBJECT
                           : next.getOpcode()!=Opcode.INSTANCE_OF || i<2 || code.get(i-1).getOpcode()!=Opcode.IGET
                             || code.get(i-2).getOpcode()!=Opcode.IGET))continue;
            FieldReference singleton=(FieldReference)((ReferenceInstruction)a).getReference();
            FieldReference flags=(FieldReference)((ReferenceInstruction)b).getReference();
            MethodReference flag=(MethodReference)((ReferenceInstruction)call).getReference();
            if(!fields.get(33).equals(fd(singleton)) || !fields.get(34).equals(fd(flags))
                    || !signature(flag,flags.getType(),"Z"))continue;
            if(found!=-1) return -1;
            found=pc;
        }
        return found;
    }
    private record Profile(int context,int bridge,int writer,int callback,int[] builders) {}
    private static Profile profile(String digest){
        if(digest.equals("6bc95f16f911e0f00a800bbcf69a39c2deefcf9fe60e032f60395a2a269e1262"))
            return new Profile(32,21,27,28,new int[]{13,17,24,10,5,15});
        if(digest.equals("b2bbca69d3663646ff14c03e268859213bc142daa5b96c2aaa94f8e55aa67233"))
            return new Profile(31,20,24,25,new int[]{13,17,21,10,5,15});
        if(digest.equals("432ee1a922ca1a9b81d9f7dbb414a1aca7afb73fe8d90f0ff8cbc14cb1f3db67"))
            return new Profile(32,20,27,28,new int[]{13,17,24,10,5,15});
        throw new UnreviewedSend(digest);
    }
    public static final class UnreviewedSend extends IllegalStateException {
        public final String digest;
        UnreviewedSend(String digest){super("unreviewed MCS send template");this.digest=digest;}
    }
    // Recover each protobuf type from its own builder constructor, then prove the
    // presence bit and status field from the actual write sequence, not field ordinals.
    private static String builderProto(Method ctor){
        Set<String> types=new HashSet<>();
        for(Instruction in:ctor.getImplementation().getInstructions())
            if(in.getOpcode().name().equals("SGET_OBJECT")&&in instanceof ReferenceInstruction r&&r.getReference() instanceof FieldReference f&&f.getDefiningClass().equals(f.getType()))types.add(f.getType());
        if(types.size()!=1)throw new IllegalStateException("builder default proto ambiguous");
        return types.iterator().next();
    }
    private static FieldReference refField(Instruction in,String opcode,String owner,String type){
        if(!in.getOpcode().name().equals(opcode)||!(in instanceof ReferenceInstruction r)||!(r.getReference() instanceof FieldReference f)||!f.getDefiningClass().equals(owner)||!f.getType().equals(type))return null;
        return f;
    }
    private static FieldRole statusRole(Method send,String type,int mask,int tag){
        var code=new ArrayList<Instruction>();send.getImplementation().getInstructions().forEach(code::add);
        FieldRole role=null;
        for(int j=4;j<code.size();j++){
            var wide=code.get(j);var status=refField(wide,"IPUT_WIDE",type,"J");if(status==null)continue;
            var put=code.get(j-1);var presence=refField(put,"IPUT",type,"I");
            var or=code.get(j-2);if(presence==null||!(wide instanceof TwoRegisterInstruction w)||!(put instanceof TwoRegisterInstruction p)||w.getRegisterB()!=p.getRegisterB())throw new IllegalStateException("status write object mismatch");
            int k=j-3;boolean literal=or.getOpcode().name().equals("OR_INT_LIT8")||or.getOpcode().name().equals("OR_INT_LIT16");
            if(!(or instanceof TwoRegisterInstruction o)||o.getRegisterA()!=p.getRegisterA())throw new IllegalStateException("status mask register");
            int expectedRead;
            if(literal&&or instanceof NarrowLiteralInstruction lit&&lit.getNarrowLiteral()==mask)expectedRead=o.getRegisterB();
            else if(or.getOpcode().name().equals("OR_INT_2ADDR")&&code.get(k) instanceof NarrowLiteralInstruction lit&&code.get(k) instanceof OneRegisterInstruction r&&code.get(k).getOpcode().name().startsWith("CONST")&&lit.getNarrowLiteral()==mask&&r.getRegisterA()==o.getRegisterB()){k--;expectedRead=o.getRegisterA();}
            else throw new IllegalStateException("status mask pattern");
            var get=code.get(k);var previous=refField(get,"IGET",type,"I");
            if(previous==null||!fd(previous).equals(fd(presence))||!(get instanceof TwoRegisterInstruction g)||g.getRegisterA()!=expectedRead||g.getRegisterB()!=p.getRegisterB())throw new IllegalStateException("presence read/write mismatch");
            var candidate=new FieldRole(type,fd(presence),fd(status),mask,tag);
            if(role!=null&&!role.equals(candidate))throw new IllegalStateException("ambiguous status role");role=candidate;
        }
        if(role==null)throw new IllegalStateException("status role missing");return role;
    }
    private static String fd(FieldReference f){return f.getDefiningClass()+"->"+f.getName()+":"+f.getType();}
    private static List<MethodReference> refs(Method m){
        List<MethodReference> out=new ArrayList<>();
        for(Instruction in:m.getImplementation().getInstructions())if(in instanceof ReferenceInstruction r&&r.getReference() instanceof MethodReference mr)out.add(mr);
        return out;
    }
    private static MethodReference oneRef(Method m,java.util.function.Predicate<MethodReference> p){
        Map<String,MethodReference> found=new HashMap<>();
        for(MethodReference r:refs(m))if(p.test(r))found.put(QueueTemplate.descriptor(r),r);
        if(found.size()!=1)throw new IllegalStateException("ambiguous method role");
        return found.values().iterator().next();
    }
    private static Method unique(ClassDef c,java.util.function.Predicate<Method> p){
        Method found=null;for(Method m:c.getMethods())if(m.getImplementation()!=null&&p.test(m)){
            if(found!=null)throw new IllegalStateException("ambiguous definition");found=m;
        }
        if(found==null)throw new IllegalStateException("definition missing");return found;
    }
    private static Field field(ClassDef c,String desc,String type){
        Field found=null;for(Field f:c.getInstanceFields())if(fd(f).equals(desc)&&f.getType().equals(type)){
            if(found!=null)throw new IllegalStateException("ambiguous field");found=f;
        }
        if(found==null)throw new IllegalStateException("field missing");return found;
    }
    private static boolean signature(MethodReference m,String owner,String ret,String... args){
        return m.getDefiningClass().equals(owner)&&m.getReturnType().equals(ret)
               &&String.join("",m.getParameterTypes()).equals(String.join("",args))&&m.getParameterTypes().size()==args.length;
    }
    private static Map<String,FieldReference> protoNames(ClassDef cl){
        Map<String,FieldReference> out=new HashMap<>();
        for(Field f:cl.getInstanceFields())if(out.put(f.getName(),f)!=null)throw new IllegalStateException("duplicate proto field");
        return out;
    }
    private static Method protoLayout(ClassDef c){
        return unique(c,m->signature(m,c.getType(),"Ljava/lang/Object;","I","Ljava/lang/Object;"));
    }
    public static Evidence inspect(String base,String[] splits,String candidate)throws Exception{
        return inspect(new Index(base,splits),candidate);
    }
    private static Evidence inspect(Index i,String candidate)throws Exception{
        ClassDef client=i.classes(Set.of(owner(candidate))).get(owner(candidate));
        Method send=method(client,candidate);
        if(!anchor(send)||send.getParameterTypes().size()!=2||!send.getReturnType().startsWith("L"))
            throw new IllegalStateException("send anchors missing");
        QueueTemplate.Canon c=new QueueTemplate.Canon(true);c.methodBody(send,Map.of());
        String sendDigest=c.digest();Profile p=profile(sendDigest);
        var t=List.copyOf(c.types.keySet());var f=List.copyOf(c.fields.keySet());var m=List.copyOf(c.methods.keySet());
        String baseType=t.get(11),msgBase=t.get(6),builder=t.get(2),future=t.get(3);
        String interfaceBridge=m.get(p.bridge());
        String proto=interfaceBridge.substring(interfaceBridge.indexOf(')')+1);
        String bridgeName=interfaceBridge.substring(interfaceBridge.indexOf("->")+2,interfaceBridge.indexOf('('));
        String bridgeDesc=baseType+"->"+bridgeName+"()"+proto;
        String copyDesc=m.get(12);
        Set<String> wanted=new HashSet<>(List.of(baseType,msgBase,t.get(p.writer()),t.get(p.callback()),t.get(0)));
        for(int n:p.builders())wanted.add(t.get(n));
        Map<String,ClassDef> cls=i.classes(wanted);
        Set<String> protoTypes=new HashSet<>();
        for(int n:p.builders()){
            ClassDef bc=cls.get(t.get(n));
            if(!bc.getSuperclass().equals(baseType))throw new IllegalStateException("builder hierarchy mismatch");
            if(!protoTypes.add(builderProto(unique(bc,x->x.getName().equals("<init>")&&x.getParameterTypes().isEmpty()))))throw new IllegalStateException("duplicate builder proto");
        }
        cls.putAll(i.classes(protoTypes));
        ClassDef baseClass=cls.get(baseType),msgClass=cls.get(msgBase);
        Method bridge=method(baseClass,bridgeDesc),copy=method(baseClass,copyDesc);
        Method finish=method(baseClass,QueueTemplate.descriptor(oneRef(bridge,r->signature(r,baseType,msgBase))));
        Method finalize=method(baseClass,QueueTemplate.descriptor(oneRef(finish,r->signature(r,baseType,msgBase))));
        Method mutable=method(msgClass,QueueTemplate.descriptor(oneRef(copy,r->signature(r,msgBase,"Z"))));
        Method cow=method(baseClass,QueueTemplate.descriptor(oneRef(copy,r->signature(r,baseType,"V"))));
        Method alloc=method(baseClass,QueueTemplate.descriptor(oneRef(cow,r->signature(r,baseType,msgBase))));
        Method seal=method(msgClass,QueueTemplate.descriptor(oneRef(finalize,r->signature(r,msgBase,"V"))));
        Method allocation=method(msgClass,QueueTemplate.descriptor(oneRef(alloc,r->signature(r,msgBase,msgBase))));
        String backing=null;
        for(Instruction ins:finalize.getImplementation().getInstructions())
            if(ins instanceof ReferenceInstruction ri&&ri.getReference() instanceof FieldReference fr&&fr.getDefiningClass().equals(baseType)&&fr.getType().equals(msgBase)){
                String d=fd(fr);if(backing!=null&&!backing.equals(d))throw new IllegalStateException("ambiguous backing");backing=d;
            }
        field(baseClass,backing,msgBase);field(client,f.get(p.context()),"Landroid/content/Context;");
        ClassDef wc=cls.get(t.get(p.writer())),cc=cls.get(t.get(p.callback()));
        Method writer=unique(wc,n->signature(n,wc.getType(),"Ljava/lang/Object;")&&n.getName().equals("call"));
        Method callback=unique(cc,n->signature(n,cc.getType(),"Ljava/lang/Object;",future));
        MethodReference tagRef=oneRef(writer,r->r.getReturnType().equals("B")&&r.getParameterTypes().size()==1&&r.getParameterTypes().get(0).toString().equals(proto));
        String tagDesc=QueueTemplate.descriptor(tagRef);
        if(refs(callback).stream().noneMatch(r->QueueTemplate.descriptor(r).equals(tagDesc)))throw new IllegalStateException("callback tag role");
        Method tag=method(i.classes(Set.of(tagRef.getDefiningClass())).get(tagRef.getDefiningClass()),tagDesc);
        String last=null;
        for(Instruction ins:callback.getImplementation().getInstructions())
            if(ins.getOpcode().name().equals("IPUT_OBJECT")&&ins instanceof ReferenceInstruction ri&&ri.getReference() instanceof FieldReference fr&&fr.getDefiningClass().equals(client.getType())&&fr.getType().equals("Ljava/lang/Long;")){
                String d=fd(fr);if(last!=null&&!last.equals(d))throw new IllegalStateException("ambiguous last state");last=d;
            }
        field(client,last,"Ljava/lang/Long;");
        int[] tags={0,1,2,7,8,20},masks={4,4,8192,2048,262144,4};
        List<FieldRole> roles=new ArrayList<>();
        QueueTemplate.Canon bundle=new QueueTemplate.Canon(true);
        String strict="",equivalent="";
        for(int pass=0;pass<2;pass++){
            boolean flexible=pass==1;
            if(flexible && !sendDigest.equals("432ee1a922ca1a9b81d9f7dbb414a1aca7afb73fe8d90f0ff8cbc14cb1f3db67"))break;
            if(flexible)bundle=new QueueTemplate.Canon(true);

            bundle.put(flexible?"mcs-roles-v1":"mcs-template-v1");bundle.methodBody(send,Map.of());
            for(Method n:List.of(bridge,finish,finalize,copy,mutable,cow,alloc,seal,allocation,writer,callback,tag)) {
                int skip=flexible && (n==writer || n==callback) ? diagnosticProbe(n,f,n==writer) : -1;
                bundle.methodBody(n,Map.of(),skip);
            }
            bundle.put(bundle.field(field(baseClass,backing,msgBase)));
            bundle.put(bundle.field(field(client,last,"Ljava/lang/Long;")));
            bundle.put(bundle.field(field(client,f.get(p.context()),"Landroid/content/Context;")));
            for(int k=0;k<tags.length;k++){
                ClassDef bc=cls.get(t.get(p.builders()[k]));
                Method ctor=unique(bc,n->n.getName().equals("<init>")&&n.getParameterTypes().isEmpty());
                String type=builderProto(ctor);
                FieldRole extracted=statusRole(send,type,masks[k],tags[k]);
                String status=extracted.status(),presence=extracted.presence();
                ClassDef pc=cls.get(type);
                if(!pc.getSuperclass().equals(msgBase)||!bc.getSuperclass().equals(baseType)||!owner(presence).equals(type))
                    throw new IllegalStateException("proto hierarchy mismatch");
                Field pf=field(pc,presence,"I"),sf=field(pc,status,"J");
                bundle.put("status-role");bundle.put(tags[k]);bundle.put(masks[k]);
                bundle.put(bundle.field(pf));bundle.put(pf.getAccessFlags());bundle.put(bundle.field(sf));bundle.put(sf.getAccessFlags());
                bundle.put(bundle.type(bc.getType()));bundle.put(bundle.type(bc.getSuperclass()));
                bundle.put(bundle.type(pc.getType()));bundle.put(bundle.type(pc.getSuperclass()));
                bundle.methodBody(ctor,Map.of());
                bundle.methodBody(protoLayout(pc),protoNames(pc));
                if(!flexible)roles.add(new FieldRole(type,presence,status,masks[k],tags[k]));
            }
            if(flexible)equivalent=bundle.digest();else strict=bundle.digest();
        }
        return new Evidence(sendDigest,strict,candidate,bridgeDesc,QueueTemplate.descriptor(finish),copyDesc,
                QueueTemplate.descriptor(mutable),backing,f.get(p.context()),last,tagDesc,wc.getType(),cc.getType(),List.copyOf(roles),equivalent);
    }
    public static void audit(String apk,String candidate)throws Exception {
        Index i=new Index(apk,null);
        var cs=candidate==null?i.candidates():List.of(candidate);
        System.out.println("CANDIDATES "+cs);
        for(String d:cs){
            var e=inspect(i,d);System.out.println(e);
            Method send=method(i.classes(Set.of(owner(d))).get(owner(d)),d);
            List<Instruction> ins=new ArrayList<>();send.getImplementation().getInstructions().forEach(ins::add);
            for(int j=0;j<ins.size();j++){
                Instruction a=ins.get(j);
                if(a.getOpcode().name().equals("IPUT_WIDE")&&a instanceof ReferenceInstruction ri&&ri.getReference() instanceof FieldReference fr&&e.fields().stream().anyMatch(x->x.status().equals(fd(fr)))){
                    System.out.println("STATUS WRITE "+fd(fr));
                    for(int k=Math.max(0,j-5);k<=j;k++){
                        Instruction n=ins.get(k);System.out.println("  "+n.getOpcode()+
                            (n instanceof WideLiteralInstruction l?" literal="+l.getWideLiteral():"")+
                            (n instanceof ReferenceInstruction r?" "+r.getReference():""));
                    }
                }
            }
        }
    }
}
