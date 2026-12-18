package io.github.virgooooox.pushawake.scan;

import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import java.util.*;
import java.util.function.Predicate;
import static com.android.tools.smali.dexlib2.Opcode.*;
import static io.github.virgooooox.pushawake.scan.QueueTemplate.descriptor;

/** Reviewed two-caller family. Never infer roles from global reference ordinals. */
final class QueueProof {
    private QueueProof() {}
    private static void require(boolean ok, String stage) {
        if (!ok) throw new IllegalStateException(stage);
    }
    private static String fd(FieldReference f) {
        return f.getDefiningClass()+"->"+f.getName()+":"+f.getType();
    }
    static final class Code {
        final List<Instruction> ins = new ArrayList<>();
        final List<Integer> pcs = new ArrayList<>();
        final Map<Integer,Integer> index = new HashMap<>();
        Code(Method m) {
            int pc=0;
            for (Instruction i : m.getImplementation().getInstructions()) {
                index.put(pc,ins.size()); pcs.add(pc); ins.add(i); pc+=i.getCodeUnits();
            }
        }
        Opcode op(int i) { return ins.get(i).getOpcode(); }
        int a(int i) { return ((OneRegisterInstruction)ins.get(i)).getRegisterA(); }
        int b(int i) { return ((TwoRegisterInstruction)ins.get(i)).getRegisterB(); }
        int dest(int i) {
            int pc=pcs.get(i)+((OffsetInstruction)ins.get(i)).getCodeOffset();
            return index.getOrDefault(pc,-1);
        }
        Reference ref(int i) {
            return ins.get(i) instanceof ReferenceInstruction r ? r.getReference() : null;
        }
        int unique(Predicate<Integer> match) {
            int found=-1;
            for(int i=0;i<ins.size();i++) if(match.test(i)) {
                require(found<0,"ambiguous role"); found=i;
            }
            require(found>=0,"missing role"); return found;
        }
        boolean string(int i,String s) {
            return ref(i) instanceof StringReference r && s.equals(r.getString());
        }
        int invoke(Method m) {
            return unique(i -> ref(i) instanceof MethodReference r && descriptor(r).equals(descriptor(m)));
        }
        boolean literal(int i,int value) {
            return (op(i)==CONST_4 || op(i)==CONST_16 || op(i)==CONST || op(i)==CONST_HIGH16)
                && ((NarrowLiteralInstruction)ins.get(i)).getNarrowLiteral()==value;
        }
        FieldReference field(int i,Opcode opcode,String owner,String type) {
            require(op(i)==opcode && ref(i) instanceof FieldReference,"field access");
            FieldReference f=(FieldReference)ref(i);
            require(owner.equals(f.getDefiningClass()) && type.equals(f.getType()),"field owner/type");
            return f;
        }
        FiveRegisterInstruction call(int i,Opcode opcode,int count) {
            require(op(i)==opcode && ins.get(i) instanceof FiveRegisterInstruction r
                && r.getRegisterCount()==count,"invoke shape");
            return (FiveRegisterInstruction)ins.get(i);
        }
        int queueCall(Method queue,Method dispatch) {
            int i=invoke(queue);
            var call=call(i,INVOKE_VIRTUAL,2);
            field(i-1,IGET_OBJECT,dispatch.getDefiningClass(),queue.getDefiningClass());
            require(a(i-1)==call.getRegisterC() && op(i+1)==MOVE_RESULT && op(i+2)==IF_EQZ
                && a(i+1)==a(i+2) && dest(i+2)>i+3,"queue return edge");
            return i;
        }
    }

    // Tie the three priority constants to the actual dispatch branches, not to a
    // nearby integer field. Trace IDs in the branch bodies can change independently.
    static FieldReference priority(Code d,String msg) {
        int start=d.unique(i -> d.string(i,"deliverFcmMessageUnknownPriority"))-7;
        FieldReference f=d.field(start,IGET,msg,"I");
        int[] values={5,10,17};
        String[] labels={"Normal","High","Reduced"};
        Set<Integer> regs=new HashSet<>(); regs.add(d.a(start));
        for(int k=0;k<3;k++) {
            int n=start+1+k, branch=n+3;
            String label="deliverFcmMessage"+labels[k]+"Priority";
            require(d.literal(n,values[k]) && regs.add(d.a(n)) && d.op(branch)==IF_EQ
                && d.a(branch)==d.a(start) && d.b(branch)==d.a(n)
                && d.dest(branch)==d.unique(i -> d.string(i,label)),"priority branch");
        }
        return f;
    }

    static void ttl(Code c,int start,int gap,String msg,String presence,String ttl) {
        int branch=start+3+gap;
        require(fd(c.field(start,IGET,msg,"I")).equals(presence)
            && c.literal(start+1,32768) && c.op(start+2)==AND_INT_2ADDR
            && c.a(start)==c.a(start+2) && c.a(start+1)==c.b(start+2)
            && c.a(start)!=c.a(start+1) && c.op(branch)==IF_EQZ && c.a(branch)==c.a(start)
            && fd(c.field(branch+1,IGET,msg,"I")).equals(ttl) && c.b(branch+1)==c.b(start)
            && c.op(branch+2)==IF_NEZ && c.a(branch+1)==c.a(branch+2)
            && c.dest(branch)==c.dest(branch+2) && c.dest(branch)>branch+3,"TTL guard");
    }

    static QueueTemplate.Roles inspect(Method queue,List<Method> callers,Collection<Method> helpers,
             Method layout,Map<String,FieldReference> fields,String presence,String ttl) throws Exception {
        require(callers.size()==2 && helpers.size()==3,"helper family");
        String msg=layout.getDefiningClass();
        Method gate=null, resolver=null, dispatch=null;
        for(Method m:helpers) {
            if(m.getParameterTypes().size()==4) dispatch=m;
            else if(m.getReturnType().equals("Z")) gate=m;
            else resolver=m;
        }
        require(gate!=null && resolver!=null && dispatch!=null,"helper roles");
        Code q=new Code(queue), r=new Code(resolver), d=new Code(dispatch);
        Code first=new Code(callers.get(0)), second=new Code(callers.get(1));
        int g=q.invoke(gate);
        int param=queue.getImplementation().getRegisterCount()-1;
        require(g==4 && param>1 && q.op(0)==MOVE_OBJECT_FROM16 && q.b(0)==param-1
            && q.op(1)==MOVE_OBJECT_FROM16 && q.b(1)==param && q.op(2)==MONITOR_ENTER && q.a(2)==param-1
            && q.string(3,"DIRECT_BOOT_DOZE_QUEUE_IGNORED")
            && q.call(g,INVOKE_DIRECT,2).getRegisterC()==q.a(0)
            && q.call(g,INVOKE_DIRECT,2).getRegisterD()==q.a(3)
            && q.op(g+1)==MOVE_RESULT && q.literal(g+2,0) && q.op(g+3)==IF_EQZ
            && q.a(g+3)==q.a(g+1),"queue entry");
        int bypass=q.dest(g+3);
        require(q.op(bypass)==MONITOR_EXIT && q.a(bypass)==param-1 && q.op(bypass+1)==RETURN
            && q.a(bypass+1)==q.a(g+2) && q.unique(i->q.op(i)==RETURN)==bypass+1,"queue false");
        require(q.op(bypass-1).name().startsWith("GOTO") && q.dest(bypass-1)==bypass+1
            && q.op(bypass-2)==MOVE && q.a(bypass-2)==q.a(g+2) && q.b(bypass-2)==q.a(g+9)
            && q.op(bypass-3)==MONITOR_EXIT && q.a(bypass-3)==param-1,"queue true");
        int start=g+4;
        ttl(q,start,3,msg,presence,ttl);
        require(q.b(start)==q.a(1) && q.literal(start+3,0) && q.literal(start+4,268435456)
            && q.literal(start+5,1) && q.op(q.dest(start+6))==NEW_INSTANCE
            && Set.of(q.a(0),q.a(1),q.a(g+1),q.a(g+2),q.a(start+3),q.a(start+4),q.a(start+5)).size()==7
            && q.a(start)==q.a(g+1) && q.a(start+1)==q.a(start+3) && q.a(start+7)==q.a(start),"queue TTL path");
        int guard=d.unique(i->d.literal(i,32768) && i>0 && d.op(i-1)==IGET)-1;
        ttl(d,guard,0,msg,presence,ttl);
        FieldReference priority=priority(d,msg);
        int normal=d.unique(i->d.string(i,"deliverFcmMessageUnknownPriority"))-7;
        require(d.dest(guard+3)==normal && d.b(normal)==d.b(guard),"dispatch message");
        int get=start+13;
        require(fd(q.field(get,IGET,msg,"I")).equals(fd(priority)) && q.b(get)==q.a(1),"queue priority");
        FieldReference target=r.field(0,IGET_OBJECT,msg,"Ljava/lang/String;");
        int resolve=start+12;
        require(q.op(resolve)==IGET_OBJECT && q.call(resolve-2,INVOKE_STATIC,1).getRegisterC()==q.a(1)
            && q.ref(resolve-2) instanceof MethodReference mr && descriptor(mr).equals(descriptor(resolver))
            && q.op(resolve-1)==MOVE_RESULT_OBJECT,"target resolver");
        require(q.ins.stream().anyMatch(i->i.getOpcode()==IGET_OBJECT && i instanceof ReferenceInstruction ri
            && ri.getReference().equals(target)),"queue target");

        int call=first.queueCall(queue,dispatch), other=second.queueCall(queue,dispatch);
        int send=first.invoke(dispatch);
        var v=first.call(send,INVOKE_VIRTUAL,5);
        int message=first.call(call,INVOKE_VIRTUAL,2).getRegisterD();
        require(first.dest(call+2)==send-1 && first.literal(send-1,1)
            && first.a(send-1)==v.getRegisterE() && v.getRegisterD()==message
            && first.b(call-1)==v.getRegisterC() && first.op(send+1)==MOVE_RESULT_OBJECT
            && first.unique(i->first.string(i,"USAGE_QUOTA_PRIORITY_REDUCED_AND_WRITTEN_TO_DOZE_QUEUE"))>call,
            "dispatch edge");
        int reduce=first.unique(i->first.op(i)==IPUT && priority.equals(first.ref(i)));
        require(reduce<call && first.literal(reduce-1,17) && first.a(reduce-1)==first.a(reduce)
            && fd(first.field(reduce-2,IPUT,msg,"I")).equals(presence) && first.b(reduce-2)==first.b(reduce)
            && fd(first.field(reduce-5,IGET,msg,"I")).equals(presence) && first.b(reduce-5)==first.b(reduce)
            && first.a(reduce-5)==first.a(reduce-3) && first.a(reduce-3)==first.a(reduce-2)
            && first.b(reduce-3)==first.a(reduce-4) && first.literal(reduce-4,134217728) && first.op(reduce-3)==OR_INT_2ADDR
            && first.op(reduce+2)==MOVE_RESULT_OBJECT && first.a(reduce+2)==message
            && first.op(reduce+3)==CHECK_CAST && first.a(reduce+3)==message
            && first.ref(reduce+3) instanceof TypeReference tr && msg.equals(tr.getType()),"quota priority");
        require(first.ref(call-1).equals(second.ref(other-1))
            && second.call(other,INVOKE_VIRTUAL,2).getRegisterD()==callers.get(1).getImplementation().getRegisterCount()-6
            && second.dest(other+2)==other+7 && second.op(other+3)==SGET_OBJECT
            && second.op(other+4)==INVOKE_STATIC && second.op(other+5)==MOVE_RESULT_OBJECT
            && second.op(other+6).name().startsWith("GOTO") && second.dest(other+6)>other+7
            && second.op(other+7)==IF_NEZ,"second caller");
        String receiverArgs=dispatch.getDefiningClass()+"Landroid/content/Intent;"+msg+"JJ"+dispatch.getParameterTypes().get(2);
        require(d.ins.stream().anyMatch(i->i instanceof ReferenceInstruction ri
            && ri.getReference() instanceof MethodReference m && m.getName().equals("<init>")
            && m.getDefiningClass().equals("Lcom/google/android/gms/gcm/DataMessageManager$BroadcastDoneReceiver;")
            && String.join("",m.getParameterTypes()).equals(receiverArgs)),"broadcast role");

        // Bind field identities into the entire protobuf layout, resolver and gate.
        // A changed schema, alias or changed helper implementation fails closed.
        QueueTemplate.Canon c=new QueueTemplate.Canon(true);
        c.put("queue-roles-v1");
        List<String> roles=List.of(presence,ttl,fd(priority),fd(target));
        for(String role:roles) {
            Field f=(Field)fields.values().stream().filter(x->fd(x).equals(role)).findFirst().orElseThrow();
            c.put(c.field(f)); c.put(f.getAccessFlags());
        }
        for(Method m:List.of(queue,callers.get(0),callers.get(1),dispatch)) {
            c.put(c.method(m)); c.put(m.getAccessFlags());
        }
        c.methodBody(layout,fields); c.methodBody(resolver,Map.of()); c.methodBody(gate,Map.of());
        // Preserve every read/write of the message in all four methods, in
        // order, even when unrelated logging or feature flags move around.
        for (Code code:List.of(q,first,second,d)) {
            c.put("message-access");
            for (int i=0;i<code.ins.size();i++) {
                if (code.ref(i) instanceof FieldReference f && msg.equals(f.getDefiningClass())) {
                    c.put(code.op(i).name()); c.put(c.field(f));
                }
            }
        }
        return new QueueTemplate.Roles(c.digest(),roles,descriptor(dispatch));
    }
}
