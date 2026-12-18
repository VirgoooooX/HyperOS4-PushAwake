package io.github.virgooooox.pushawake.scan;

import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.immutable.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.*;
import java.util.*;
import static com.android.tools.smali.dexlib2.Opcode.*;

/** Mutate operands in real dexlib instruction objects, without proprietary APKs. */
public final class RoleGuardTest {
    static ImmutableMethod method(List<Instruction> code) {
        return new ImmutableMethod("Ldemo;","a",List.of(),"V",9,Set.of(),Set.of(),
            new ImmutableMethodImplementation(7,code,List.of(),List.of()));
    }
    static void reject(Runnable test,String label) {
        try { test.run(); }
        catch(IllegalStateException expected) { System.out.println("PASS "+label);return; }
        throw new AssertionError(label);
    }
    static ImmutableInstruction21c label(String role) {
        return new ImmutableInstruction21c(CONST_STRING,0,
            new ImmutableStringReference("deliverFcmMessage"+role+"Priority"));
    }
    static void priority(int high,int highTarget,int highRegister) {
        var code=List.<Instruction>of(
            new ImmutableInstruction22c(IGET,0,5,new ImmutableFieldReference("Lmsg;","p","I")),
            new ImmutableInstruction11n(CONST_4,1,5),new ImmutableInstruction21s(CONST_16,2,high),
            new ImmutableInstruction21s(CONST_16,3,17),new ImmutableInstruction22t(IF_EQ,0,1,12),
            new ImmutableInstruction22t(IF_EQ,0,highRegister,highTarget),new ImmutableInstruction22t(IF_EQ,0,3,4),
            label("Unknown"),label("Reduced"),label("High"),label("Normal"));
        QueueProof.priority(new QueueProof.Code(method(code)),"Lmsg;");
    }
    static void ttl(int mask,int distance) {
        var code=List.<Instruction>of(
            new ImmutableInstruction22c(IGET,0,1,new ImmutableFieldReference("Lmsg;","b","I")),
            new ImmutableInstruction31i(CONST,2,mask),new ImmutableInstruction12x(AND_INT_2ADDR,0,2),
            new ImmutableInstruction21t(IF_EQZ,0,7),
            new ImmutableInstruction22c(IGET,0,1,new ImmutableFieldReference("Lmsg;","t","I")),
            new ImmutableInstruction21t(IF_NEZ,0,distance),new ImmutableInstruction10x(NOP),
            new ImmutableInstruction10x(RETURN_VOID));
        QueueProof.ttl(new QueueProof.Code(method(code)),0,0,"Lmsg;","Lmsg;->b:I","Lmsg;->t:I");
    }
    static int probe(boolean callback,Instruction next,String owner) {
        var fields=new ArrayList<>(Collections.nCopies(33,""));
        fields.add("Lf;->s:Lf;"); fields.add("Lf;->g:Lg;");
        var code=new ArrayList<Instruction>();
        if(callback) {
            for(int i=0;i<2;i++)code.add(new ImmutableInstruction22c(IGET,i,3,new ImmutableFieldReference("Lc;","i","I")));
        } else code.add(new ImmutableInstruction21c(SGET,0,new ImmutableFieldReference("Lc;","i","I")));
        code.add(new ImmutableInstruction21c(SGET_OBJECT,2,new ImmutableFieldReference("Lf;","s","Lf;")));
        code.add(new ImmutableInstruction22c(IGET_OBJECT,2,2,new ImmutableFieldReference("Lf;","g","Lg;")));
        code.add(new ImmutableInstruction35c(INVOKE_STATIC,0,0,0,0,0,0,new ImmutableMethodReference(owner,"b",List.of(),"Z")));
        code.add(next);
        return McsTemplate.diagnosticProbe(method(code),fields,!callback);
    }
    public static void main(String[] args) {
        priority(10,8,2); ttl(32768,3);
        reject(()->priority(11,8,2),"changed high priority");
        reject(()->priority(10,6,2),"redirected priority branch");
        reject(()->priority(10,8,3),"wrong priority register");
        reject(()->ttl(65536,3),"changed TTL bit");
        reject(()->ttl(32768,2),"changed TTL branch");
        var overwrite=new ImmutableInstruction22c(INSTANCE_OF,2,4,new ImmutableTypeReference("Lp;"));
        if(probe(true,overwrite,"Lg;")!=4 || probe(true,overwrite,"Lother;")!=-1
            || probe(true,new ImmutableInstruction11x(MOVE_RESULT,2),"Lg;")!=-1
            || probe(true,new ImmutableInstruction22c(INSTANCE_OF,2,2,new ImmutableTypeReference("Lp;")),"Lg;")!=-1
            || probe(false,overwrite,"Lg;")!=-1)throw new AssertionError("probe classification");
        System.out.println("PASS MCS callback: only reviewed unused flag reads eligible");
    }
}
