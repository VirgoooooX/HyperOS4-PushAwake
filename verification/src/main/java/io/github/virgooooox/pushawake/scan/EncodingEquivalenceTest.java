package io.github.virgooooox.pushawake.scan;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.immutable.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableStringReference;
import java.util.*;
public class EncodingEquivalenceTest {
    static ImmutableMethod method(boolean jumbo,boolean wideGoto,String literal,boolean changeTarget){
        var str=new ImmutableStringReference(literal);
        var code=new ArrayList<com.android.tools.smali.dexlib2.iface.instruction.Instruction>();
        code.add(jumbo?new ImmutableInstruction31c(Opcode.CONST_STRING_JUMBO,0,str):new ImmutableInstruction21c(Opcode.CONST_STRING,0,str));
        // Branch over NOP to RETURN_OBJECT; changing target must change fingerprint.
        int delta=(wideGoto?2:1)+(changeTarget?0:1);
        code.add(wideGoto?new ImmutableInstruction20t(Opcode.GOTO_16,delta):new ImmutableInstruction10t(Opcode.GOTO,delta));
        code.add(new ImmutableInstruction10x(Opcode.NOP));
        code.add(new ImmutableInstruction11x(Opcode.RETURN_OBJECT,0));
        return new ImmutableMethod("Lsample;","a",List.of(),"Ljava/lang/String;",9,Set.of(),Set.of(),new ImmutableMethodImplementation(1,code,List.of(),List.of()));
    }
    static void check(boolean x,String label){if(!x)throw new AssertionError(label);System.out.println("PASS "+label);}
    public static void main(String[] a)throws Exception{
        String baseline=QueueTemplate.normalizedMethod(method(false,false,"test",false));
        check(baseline.equals(QueueTemplate.normalizedMethod(method(true,false,"test",false))),"const-string jumbo equivalence");
        check(baseline.equals(QueueTemplate.normalizedMethod(method(false,true,"test",false))),"goto width equivalence");
        check(baseline.equals(QueueTemplate.normalizedMethod(method(true,true,"test",false))),"combined encoding equivalence");
        check(!baseline.equals(QueueTemplate.normalizedMethod(method(true,true,"changed",false))),"changed literal rejected");
        check(!baseline.equals(QueueTemplate.normalizedMethod(method(true,true,"test",true))),"changed branch target rejected");
    }
}
