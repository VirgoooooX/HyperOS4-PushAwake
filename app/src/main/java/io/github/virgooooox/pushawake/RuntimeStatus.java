package io.github.virgooooox.pushawake;
import java.util.*;
import java.util.regex.*;
final class RuntimeStatus {
    static final Set<String> NETWORK=Set.of("gms_network","standby_rule","standby_network");
    static final Set<String> WAKE=Set.of("broadcast_allow","immobulus","autostart","ams");
    private static final Pattern PREFIX=Pattern.compile("^\\[\\s+(\\d{4}-\\d{2}-\\d{2}T[^ ]+)\\s+\\d+:\\s*(\\d+):\\s*\\d+\\s+[A-Z]/LSPosedFramework\\s*\\]\\s+\\(([^)]+)\\)\\[io\\.github\\.virgooooox\\.pushawake,[^\\]]+\\]\\s+\\[PUSHAWAKE_STATUS\\] build=(\\d+) check=([a-z_]+) state=(mounted|failed|ready|unavailable) detail=([A-Za-z0-9_.:=/-]{1,180})$");
    record Signal(String state,String detail){}
    final Map<String,Signal> signals;
    final String connection;
    RuntimeStatus(Map<String,Signal> signals,String connection){this.signals=Map.copyOf(signals);this.connection=connection;}
    static RuntimeStatus parse(List<String> lines,int build){
        Map<String,Set<Integer>> active=new HashMap<>();Map<String,Signal> sig=new HashMap<>();String conn="unknown";
        for(String line:lines){
            if(line.startsWith("PIDS ")){
                String[] a=line.trim().split(" +");if(a.length<2)continue;Set<Integer> ids=new HashSet<>();
                for(int i=2;i<a.length;i++)try{ids.add(Integer.parseInt(a[i]));}catch(NumberFormatException ignored){}
                active.put(a[1],ids);continue;
            }
            if(line.equals("CONNECTION true")){conn="true";continue;}
            if(line.equals("CONNECTION false")){conn="false";continue;}
            Matcher m=PREFIX.matcher(line);if(!m.matches())continue;
            try{
                if(Integer.parseInt(m.group(4))!=build)continue;
                String proc=m.group(3),check=m.group(5);
                String expected=proc.equals("system")?"system_server":proc;
                if(!active.getOrDefault(expected,Set.of()).contains(Integer.parseInt(m.group(2))))continue;
                if(check.equals("queue")||check.equals("mcs_status")||check.equals("mcs_cloud")||check.equals("mcs_diag")){if(!proc.equals("com.google.android.gms"))continue;}
                else if(check.equals("standby_rule")||check.equals("standby_network")){if(!proc.equals("com.miui.powerkeeper"))continue;}
                else if(check.equals("night_freeze")||check.equals("aurogon_sync")||WAKE.contains(check)||check.equals("gms_network")){if(!proc.equals("system"))continue;}
                else continue;
                sig.put(check,new Signal(m.group(6),m.group(7)));
            }catch(NumberFormatException ignored){}
        }
        return new RuntimeStatus(sig,conn);
    }
    int confirmed(Set<String> checks){int n=0;for(String k:checks){Signal s=signals.get(k);if(s!=null&&s.state.equals("mounted"))n++;}return n;}
    boolean failed(Set<String> checks){for(String k:checks){Signal s=signals.get(k);if(s!=null&&s.state.equals("failed"))return true;}return false;}
}
