package io.github.virgooooox.pushawake;

import java.io.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Explicit user-initiated root read; never logs or returns message payloads. */
final class RuntimeStatusReader {
    private static final String SCRIPT =
        "for p in system_server com.miui.powerkeeper com.google.android.gms; do printf 'PIDS %s ' \"$p\"; pidof \"$p\"; printf '\\n'; done; "+
        "printf 'CONNECTION '; dumpsys activity service com.google.android.gms/.gcm.GcmService 2>/dev/null | "+
        "grep -m 1 'Is client connected:' | sed 's/.*Is client connected: *//'; printf '\\n'; "+
        "f=$(ls -t /data/adb/lspd/log/modules_*.log 2>/dev/null | head -n 1); "+
        "if [ -z \"$f\" ] || [ ! -r \"$f\" ]; then exit 4; fi; "+
        "grep -F '[io.github.virgooooox.pushawake,' \"$f\" | grep -F '[PUSHAWAKE_STATUS]' | tail -n 250; exit 0";
    static RuntimeStatus read(int version)throws Exception{
        Process p=new ProcessBuilder("su","-c",SCRIPT).redirectErrorStream(true).start();
        List<String> lines=Collections.synchronizedList(new ArrayList<>());
        Thread reader=new Thread(()->{
            try(BufferedReader r=new BufferedReader(new InputStreamReader(p.getInputStream(),java.nio.charset.StandardCharsets.UTF_8))){
                String l;while((l=r.readLine())!=null)if(l.length()<2048&&lines.size()<300)lines.add(l);
            }catch(IOException ignored){}
        },"pushawake-log-reader");reader.start();
        if(!p.waitFor(15,TimeUnit.SECONDS)){p.destroyForcibly();throw new IOException("root/log read timeout");}
        reader.join(1000);
        if(p.exitValue()!=0)throw new IOException("root or module logs unavailable");
        synchronized(lines){return RuntimeStatus.parse(new ArrayList<>(lines),version);}
    }
}
