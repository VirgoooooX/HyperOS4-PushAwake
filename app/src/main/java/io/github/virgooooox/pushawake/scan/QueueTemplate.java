package io.github.virgooooox.pushawake.scan;

import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.instruction.formats.ArrayPayload;
import com.android.tools.smali.dexlib2.iface.reference.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.ZipFile;

/**
 * Conservative structural comparison of audited DEX code. Normalize obfuscated
 * symbols and a small set of equivalent instruction encodings; preserve semantic operands, control flow and
 * public names. A changed structure is NOT automatically authorized.
 * Only used by the management App / offline audit, never by Hooker.
 */
public final class QueueTemplate {
    public record Roles(String digest,List<String> fields,String dispatch) {}
    public record Evidence(String digest, String queue, String message, List<String> fields,
                           List<String> methods, int callers, int ttlMask, String presenceRef, String ttlRef,String normalizedDigest,Roles roles) {
        public Evidence(String digest,String queue,String message,List<String> fields,List<String> methods,int callers,int ttlMask,String presenceRef,String ttlRef,String normalizedDigest){
            this(digest,queue,message,fields,methods,callers,ttlMask,presenceRef,ttlRef,normalizedDigest,null);
        }
        public Evidence(String digest,String queue,String message,List<String> fields,List<String> methods,int callers,int ttlMask,String presenceRef,String ttlRef){
            this(digest,queue,message,fields,methods,callers,ttlMask,presenceRef,ttlRef,"");
        }
    }
    public static String descriptor(MethodReference m){
        return m.getDefiningClass()+"->"+m.getName()+"("+String.join("",m.getParameterTypes())+")"+m.getReturnType();
    }
    private static boolean hasDex(String path)throws IOException{
        try(ZipFile z=new ZipFile(path)){return z.stream().anyMatch(e->e.getName().matches("classes(?:[0-9]+)?\\.dex"));}
    }
    private static boolean usesString(Method m,String s){
        if(m.getImplementation()==null)return false;
        for(Instruction i:m.getImplementation().getInstructions())
            if(i instanceof ReferenceInstruction r&&r.getReference() instanceof StringReference sr&&sr.getString().equals(s))return true;
        return false;
    }
    private static boolean usesMethod(Method m,String d){
        if(m.getImplementation()==null)return false;
        for(Instruction i:m.getImplementation().getInstructions())
            if(i instanceof ReferenceInstruction r&&r.getReference() instanceof MethodReference mr&&descriptor(mr).equals(d))return true;
        return false;
    }
    private static List<String> paths(String base,String[] splits){
        List<String> p=new ArrayList<>();p.add(base);if(splits!=null){String[] s=splits.clone();Arrays.sort(s);p.addAll(Arrays.asList(s));}return p;
    }
    private static List<MethodReference> invoked(Method m){
        List<MethodReference> r=new ArrayList<>();
        for(Instruction i:m.getImplementation().getInstructions())if(i instanceof ReferenceInstruction ri&&ri.getReference() instanceof MethodReference mr)r.add(mr);
        return r;
    }
    private record TtlGuard(int mask,String presence,String ttl){}
    private static String fieldDesc(FieldReference f){return f.getDefiningClass()+"->"+f.getName()+":"+f.getType();}
    private static TtlGuard ttlGuard(Method m,String message){
        List<Instruction> code=new ArrayList<>();for(Instruction i:m.getImplementation().getInstructions())code.add(i);
        int anchor=-1;for(int i=0;i<code.size();i++)if(code.get(i) instanceof ReferenceInstruction ri
            &&ri.getReference() instanceof StringReference sr&&sr.getString().equals("DIRECT_BOOT_DOZE_QUEUE_IGNORED")){anchor=i;break;}
        if(anchor<0)throw new IllegalStateException("TTL anchor missing");
        for(int i=anchor+1;i+2<Math.min(code.size(),anchor+18);i++){
            Instruction a=code.get(i),b=code.get(i+1),c=code.get(i+2);
            if(!a.getOpcode().name().equals("IGET")||!(a instanceof ReferenceInstruction ri)||!(ri.getReference() instanceof FieldReference f)
                ||!f.getDefiningClass().equals(message)||!f.getType().equals("I")||!(a instanceof TwoRegisterInstruction ar)
                ||!(b instanceof NarrowLiteralInstruction lit)||!(b instanceof OneRegisterInstruction br)
                ||!b.getOpcode().name().startsWith("CONST")||!c.getOpcode().name().equals("AND_INT_2ADDR")
                ||!(c instanceof TwoRegisterInstruction cr)||ar.getRegisterA()!=cr.getRegisterA()||br.getRegisterA()!=cr.getRegisterB())continue;
            int mask=lit.getNarrowLiteral();if(mask<=0||Integer.bitCount(mask)!=1)continue;
            for(int j=i+3;j+1<Math.min(code.size(),i+12);j++){
                Instruction x=code.get(j),y=code.get(j+1);
                if(x.getOpcode().name().equals("IGET")&&x instanceof ReferenceInstruction xr&&xr.getReference() instanceof FieldReference tf
                    &&tf.getDefiningClass().equals(message)&&tf.getType().equals("I")&&!fieldDesc(tf).equals(fieldDesc(f))
                    &&x instanceof TwoRegisterInstruction xx&&y.getOpcode().name().equals("IF_NEZ")&&y instanceof OneRegisterInstruction yy
                    &&xx.getRegisterA()==yy.getRegisterA())return new TtlGuard(mask,fieldDesc(f),fieldDesc(tf));
            }
        }
        throw new IllegalStateException("TTL guard instruction pattern missing");
    }
    public static Evidence inspect(String base,String[] splits,String candidate)throws Exception{
        int p=candidate.indexOf("->"), q=candidate.indexOf('('), r=candidate.indexOf(')');
        if(p<1||q<p||r<q||!candidate.endsWith(")Z"))throw new IllegalArgumentException("queue descriptor");
        String queueType=candidate.substring(0,p), msgType=candidate.substring(q+1,r);
        if(!msgType.startsWith("L")||!msgType.endsWith(";")||msgType.indexOf(';')!=msgType.length()-1)throw new IllegalArgumentException("message descriptor");
        List<String> files=paths(base,splits);
        Method queue=null; ClassDef message=null;
        List<Method> callers=new ArrayList<>();
        for(String f:files){
            if(!hasDex(f))continue;
            var c=DexFileFactory.loadDexContainer(new File(f),Opcodes.getDefault());
            for(String e:c.getDexEntryNames()){
                var d=c.getEntry(e).getDexFile();
                for(ClassDef cl:d.getClasses()){
                    if(cl.getType().equals(msgType)){
                        if(message!=null)throw new IllegalStateException("duplicate message class");message=cl;
                    }
                    for(Method m:cl.getMethods()){
                        if(cl.getType().equals(queueType)&&descriptor(m).equals(candidate)){
                            if(queue!=null)throw new IllegalStateException("duplicate queue method");queue=m;
                        }
                        if(usesMethod(m,candidate))callers.add(m);
                    }
                }
            }
        }
        if(queue==null||message==null||queue.getImplementation()==null||callers.isEmpty()||callers.size()>2
          ||!usesString(queue,"DIRECT_BOOT_DOZE_QUEUE_IGNORED")||!usesString(queue,"do_not_collapse")||!usesString(queue,"deleted_messages"))
            throw new IllegalStateException("queue/caller anchors missing");
        callers.sort(Comparator.comparing((Method m)->!usesString(m,"USAGE_QUOTA_PRIORITY_REDUCED_AND_WRITTEN_TO_DOZE_QUEUE"))
                .thenComparingInt(m->m.getParameterTypes().size()));
        if(!usesString(callers.get(0),"USAGE_QUOTA_PRIORITY_REDUCED_AND_WRITTEN_TO_DOZE_QUEUE"))
            throw new IllegalStateException("quota/priority caller missing");
        // Identify the package/user resolver and queue gate by the actual references.
        Set<String> wanted=new LinkedHashSet<>();
        for(MethodReference m:invoked(queue)){
            if(m.getParameterTypes().size()==1 && m.getParameterTypes().get(0).toString().equals(msgType)
                    && m.getReturnType().startsWith("L") && !m.getReturnType().equals(msgType))wanted.add(descriptor(m));
            if(m.getDefiningClass().equals(queueType)&&m.getParameterTypes().size()==1
                    &&m.getParameterTypes().get(0).toString().equals("Ljava/lang/String;")&&m.getReturnType().equals("Z"))
                wanted.add(descriptor(m));
        }
        // Include native dispatch method called by the priority decision path.
        for(MethodReference m:invoked(callers.get(0))){
            if(m.getParameterTypes().size()==4&&m.getParameterTypes().get(0).toString().equals(msgType)
                    &&m.getParameterTypes().get(1).toString().equals("Z")&&m.getReturnType().startsWith("L"))
                wanted.add(descriptor(m));
        }
        Map<String,Method> helpers=new LinkedHashMap<>();
        Set<String> helperClasses=new HashSet<>();for(String d:wanted)helperClasses.add(d.substring(0,d.indexOf("->")));
        for(String f:files){
            if(!hasDex(f))continue;
            var c=DexFileFactory.loadDexContainer(new File(f),Opcodes.getDefault());
            for(String e:c.getDexEntryNames()){
                var d=c.getEntry(e).getDexFile();
                for(ClassDef cl:d.getClasses())if(helperClasses.contains(cl.getType()))for(Method m:cl.getMethods())
                    if(wanted.contains(descriptor(m))&&helpers.put(descriptor(m),m)!=null)throw new IllegalStateException("duplicate helper");
            }
        }
        if(!helpers.keySet().equals(wanted))throw new IllegalStateException("helper code missing");
        List<Method> proto=new ArrayList<>();
        for(Method m:message.getMethods())if(m.getImplementation()!=null&&m.getReturnType().equals("Ljava/lang/Object;")
                &&m.getParameterTypes().size()==2&&m.getParameterTypes().get(0).toString().equals("I")
                &&m.getParameterTypes().get(1).toString().equals("Ljava/lang/Object;"))proto.add(m);
        if(proto.size()!=1)throw new IllegalStateException("unexpected proto layout method");
        Map<String,FieldReference> protoNames=new HashMap<>();
        for(Field f:message.getInstanceFields())if(protoNames.put(f.getName(),f)!=null)throw new IllegalStateException("duplicate proto field");
        Canon canon=new Canon(false);
        List<Method> bodies=new ArrayList<>();bodies.add(queue);bodies.addAll(callers);
        for(String d:wanted)bodies.add(helpers.get(d));
        for(Method m:bodies)canon.methodBody(m,Map.of());
        canon.methodBody(proto.get(0),protoNames);
        String normalized="";
        try{
            Canon equivalent=new Canon(true);
            for(Method m:bodies)equivalent.methodBody(m,Map.of());
            equivalent.methodBody(proto.get(0),protoNames);
            if(!List.copyOf(canon.fields.keySet()).equals(List.copyOf(equivalent.fields.keySet()))
                ||!List.copyOf(canon.methods.keySet()).equals(List.copyOf(equivalent.methods.keySet())))
                throw new IllegalStateException("normalized role mismatch");
            normalized=equivalent.digest();
        }catch(IllegalStateException ignored){/* strict template remains valid */}
        var ttl=ttlGuard(queue,msgType);
        Roles roles=null;
        if(callers.size()==2)try {
            roles=QueueProof.inspect(queue,callers,helpers.values(),proto.get(0),protoNames,ttl.presence(),ttl.ttl());
        } catch(IllegalStateException | IllegalArgumentException | IndexOutOfBoundsException | ClassCastException | NoSuchElementException ignored) {
            // The independent whole-method proof remains available.
        }
        return new Evidence(canon.digest(),candidate,msgType,List.copyOf(canon.fields.keySet()),List.copyOf(canon.methods.keySet()),callers.size(),ttl.mask(),ttl.presence(),ttl.ttl(),normalized,roles);
    }
    // Test-only helper uses the same canonicalizer, not a second rule implementation.
    static String normalizedMethod(Method m)throws Exception{Canon c=new Canon(true);c.methodBody(m,Map.of());return c.digest();}
    static final class Canon {
        final Map<String,Integer> types=new LinkedHashMap<>(),fields=new LinkedHashMap<>(),methods=new LinkedHashMap<>();
        final MessageDigest hash;
        final boolean normalized;
        Canon(boolean normalized)throws Exception{this.normalized=normalized;hash=MessageDigest.getInstance("SHA-256");if(normalized)put("encoding-equivalence-v1");}
        void put(Object o){
            byte[] b=String.valueOf(o).getBytes(StandardCharsets.UTF_8);
            hash.update((byte)(b.length>>>24));hash.update((byte)(b.length>>>16));hash.update((byte)(b.length>>>8));hash.update((byte)b.length);hash.update(b);
        }
        String digest(){StringBuilder s=new StringBuilder(64);for(byte b:hash.digest()){s.append(Character.forDigit((b>>>4)&15,16)).append(Character.forDigit(b&15,16));}return s.toString();}
        boolean obf(String t){return t!=null&&t.startsWith("L")&&t.endsWith(";")&&!t.contains("/");}
        String type(String t){
            if(t==null)return "null";if(t.startsWith("["))return "["+type(t.substring(1));
            return obf(t)?"L#"+types.computeIfAbsent(t,k->types.size())+";":t;
        }
        String field(FieldReference f){
            String owner=f.getDefiningClass();String key=owner+"->"+f.getName()+":"+f.getType();
            int n=fields.computeIfAbsent(key,k->fields.size());
            return type(owner)+"->"+(obf(owner)?"#f"+n:f.getName())+":"+type(f.getType());
        }
        String method(MethodReference m){
            String owner=m.getDefiningClass(),key=descriptor(m);
            int n=methods.computeIfAbsent(key,k->methods.size());StringBuilder sb=new StringBuilder(type(owner)).append("->");
            sb.append(obf(owner)&&!m.getName().startsWith("<")?"#m"+n:m.getName()).append("(");
            for(CharSequence p:m.getParameterTypes())sb.append(type(p.toString()));
            return sb.append(")").append(type(m.getReturnType())).toString();
        }
        void ref(Reference r,Map<String,FieldReference> protoNames){
            if(r instanceof FieldReference f)put(field(f));
            else if(r instanceof MethodReference m)put(method(m));
            else if(r instanceof TypeReference t)put(type(t.getType()));
            else if(r instanceof StringReference s){
                FieldReference f=protoNames.get(s.getString());
                put(f==null?"str:"+s.getString():"proto-field:"+field(f));
            }else if(r instanceof MethodProtoReference m){
                put("proto");for(CharSequence p:m.getParameterTypes())put(type(p.toString()));put(type(m.getReturnType()));
            }else throw new IllegalStateException("unsupported reference "+r.getClass().getSimpleName());
        }
        private int index(Map<Integer,Integer> addresses,int address){
            Integer i=addresses.get(address);if(i==null)throw new IllegalStateException("invalid instruction target");return i;
        }
        void methodBody(Method m,Map<String,FieldReference> protoNames){
            methodBody(m,protoNames,-1);
        }
        // Only the MCS verifier may identify a reviewed three-instruction probe.
        // Interior offsets are not valid branch, switch, try or handler targets.
        void methodBody(Method m,Map<String,FieldReference> protoNames,int skip){
            if(skip>=0 && !normalized)throw new IllegalArgumentException("strict encoding");
            if(m==null||m.getImplementation()==null)throw new IllegalStateException("method body missing");
            put("method");put(method(m));put(m.getAccessFlags());var body=m.getImplementation();put(body.getRegisterCount());
            Map<Integer,Integer> addresses=new HashMap<>(),switchBases=new HashMap<>();
            int address=0,ordinal=0;
            if(normalized){
                for(Instruction i:body.getInstructions()){
                    if(skip>=0 && address>=skip && address<skip+7){
                        if(address==skip)addresses.put(address,ordinal);
                        address+=i.getCodeUnits(); continue;
                    }
                    addresses.put(address,ordinal++);
                    String op=i.getOpcode().name();
                    if((op.equals("PACKED_SWITCH")||op.equals("SPARSE_SWITCH"))&&i instanceof OffsetInstruction o){
                        if(switchBases.put(address+o.getCodeOffset(),address)!=null)throw new IllegalStateException("ambiguous switch payload");
                    }
                    address+=i.getCodeUnits();
                }
                addresses.put(address,ordinal);address=0;
            }
            for(Instruction i:body.getInstructions()){
                String op=i.getOpcode().name();
                if(skip>=0 && address>=skip && address<skip+7){address+=i.getCodeUnits();continue;}
                boolean encoding=normalized&&(op.equals("CONST_STRING")||op.equals("CONST_STRING_JUMBO")||op.equals("GOTO")||op.equals("GOTO_16")||op.equals("GOTO_32"));
                if(encoding)put(op.startsWith("CONST_STRING")?"CONST_STRING":"GOTO");else put(op);
                put(encoding?0:i.getCodeUnits());
                if(i instanceof FiveRegisterInstruction a){
                    put(a.getRegisterCount());
                    int[] regs={a.getRegisterC(),a.getRegisterD(),a.getRegisterE(),a.getRegisterF(),a.getRegisterG()};
                    for(int r=0;r<5;r++)if(!normalized||r<a.getRegisterCount())put(regs[r]);
                }
                else if(i instanceof RegisterRangeInstruction a){put(a.getRegisterCount());put(a.getStartRegister());}
                else if(i instanceof ThreeRegisterInstruction a){put(a.getRegisterA());put(a.getRegisterB());put(a.getRegisterC());}
                else if(i instanceof TwoRegisterInstruction a){put(a.getRegisterA());put(a.getRegisterB());}
                else if(i instanceof OneRegisterInstruction a)put(a.getRegisterA());
                if(i instanceof WideLiteralInstruction a)put(a.getWideLiteral());
                if(i instanceof OffsetInstruction a)put(normalized?index(addresses,address+a.getCodeOffset()):a.getCodeOffset());
                if(i instanceof ReferenceInstruction a)ref(a.getReference(),protoNames);
                if(i instanceof DualReferenceInstruction a)ref(a.getReference2(),protoNames);
                if(i instanceof SwitchPayload a)for(var x:a.getSwitchElements()){
                    put(x.getKey());
                    if(normalized){Integer base=switchBases.get(address);if(base==null)throw new IllegalStateException("unreferenced switch");put(index(addresses,base+x.getOffset()));}
                    else put(x.getOffset());
                }
                if(i instanceof ArrayPayload a){put(a.getElementWidth());for(Number n:a.getArrayElements())put(n);}
                if(i instanceof FieldOffsetInstruction||i instanceof InlineIndexInstruction||i instanceof VtableIndexInstruction||i instanceof VerificationErrorInstruction)
                    throw new IllegalStateException("unsupported optimized instruction");
                address+=i.getCodeUnits();
            }
            put("tries");
            for(var t:body.getTryBlocks()){
                if(normalized){put(index(addresses,t.getStartCodeAddress()));put(index(addresses,t.getStartCodeAddress()+t.getCodeUnitCount()));}
                else{put(t.getStartCodeAddress());put(t.getCodeUnitCount());}
                for(var h:t.getExceptionHandlers()){put(type(h.getExceptionType()));put(normalized?index(addresses,h.getHandlerCodeAddress()):h.getHandlerCodeAddress());}
            }
        }
    }
}
