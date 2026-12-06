package io.github.virgooooox.pushawake.scan;
import java.util.*;
import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodData;

/** Called only in the management app's worker. Unknown semantics remain unverified. */
public final class DexKitScanner {
    private DexKitScanner(){}
    public record Result(List<String> candidates, int scannedApks, int baseCallers) {}
    public static Result scan(String base, String[] splits) throws Exception {return scan(base,splits,false);}
    public static Result scanMcs(String base,String[] splits)throws Exception{return scan(base,splits,true);}
    private static Result scan(String base,String[] splits,boolean mcs)throws Exception {
        System.loadLibrary("dexkit");
        List<String> paths=new ArrayList<>(); paths.add(base);
        if(splits!=null)paths.addAll(Arrays.asList(splits));
        List<String> candidates=new ArrayList<>();
        int callers=0, scanned=0;
        for(String path:paths){
            // Resource-only splits contain no DEX. Do not load their native bridge.
            boolean hasDex;
            try(java.util.zip.ZipFile zip=new java.util.zip.ZipFile(path)){
                hasDex=zip.stream().anyMatch(e->e.getName().matches("classes(?:[0-9]+)?\\.dex"));
            }
            if(!hasDex)continue;
            try(DexKitBridge bridge=DexKitBridge.create(path)){
                if(bridge==null)throw new IllegalStateException("DexKit bridge unavailable");
                scanned++;
                var matcher=mcs?MethodMatcher.create().paramCount(2).usingStrings(McsTemplate.ANCHOR):
                    MethodMatcher.create().paramCount(1).returnType("boolean")
                    .usingStrings("DIRECT_BOOT_DOZE_QUEUE_IGNORED","do_not_collapse","deleted_messages");
                var matches=bridge.findMethod(FindMethod.create().matcher(matcher));
                for(MethodData m:matches){
                    candidates.add(m.getDescriptor());
                    if(path.equals(base))callers+=m.getCallers().size();
                }
            }
        }
        return new Result(List.copyOf(candidates),scanned,callers);
    }
}
