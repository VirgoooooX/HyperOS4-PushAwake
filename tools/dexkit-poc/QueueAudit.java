// Independent offline bytecode audit using JADX's bundled dexlib2.
import java.io.File;
import java.util.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
public class QueueAudit {
  static String desc(MethodReference m){return m.getDefiningClass()+"->"+m.getName()+"("+String.join("",m.getParameterTypes())+")"+m.getReturnType();}
  static boolean anchor(Method m) {
    if(m.getImplementation()==null||!m.getReturnType().equals("Z")||m.getParameters().size()!=1)return false;
    for(Instruction i:m.getImplementation().getInstructions())if(i instanceof ReferenceInstruction ri && ri.getReference() instanceof StringReference sr && sr.getString().equals("DIRECT_BOOT_DOZE_QUEUE_IGNORED"))return true;
    return false;
  }
  public static void main(String[] a)throws Exception{
    var c=DexFileFactory.loadDexContainer(new File(a[0]),Opcodes.getDefault());
    List<String> targets=new ArrayList<>();
    for(String e:c.getDexEntryNames()){var d=c.getEntry(e).getDexFile();for(ClassDef cl:d.getClasses())for(Method m:cl.getMethods())if(anchor(m)){
       String t=desc(m);targets.add(t);System.out.println("CANDIDATE "+e+" "+t);
       int count=0;for(Instruction i:m.getImplementation().getInstructions()){
         if(count++>=36)break;
         System.out.println("  "+i.getOpcode()+" "+(i instanceof ReferenceInstruction ri?ri.getReference():"")+(i instanceof NarrowLiteralInstruction ni?" #"+ni.getNarrowLiteral():""));
       }
    }}
    System.out.println("COUNT "+targets.size());
    for(String e:c.getDexEntryNames()){var d=c.getEntry(e).getDexFile();for(ClassDef cl:d.getClasses())for(Method m:cl.getMethods()){
      if(m.getImplementation()==null)continue;
      for(Instruction i:m.getImplementation().getInstructions())if(i instanceof ReferenceInstruction ri&&ri.getReference() instanceof MethodReference mr&&targets.contains(desc(mr))){System.out.println("CALLER "+e+" "+desc(m));break;}
    }}
  }
}
