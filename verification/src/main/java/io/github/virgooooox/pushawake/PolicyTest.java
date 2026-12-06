package io.github.virgooooox.pushawake;
import android.content.SharedPreferences;
import java.lang.reflect.Proxy;
import java.util.*;
public class PolicyTest {
    static SharedPreferences prefs(Map<String,Object> map) {
        return (SharedPreferences) Proxy.newProxyInstance(PolicyTest.class.getClassLoader(),
            new Class[]{SharedPreferences.class}, (proxy, method, args) -> {
                if (method.getName().equals("getStringSet") || method.getName().equals("getBoolean"))
                    return map.getOrDefault(args[0],args[1]);
                throw new UnsupportedOperationException(method.getName());
            });
    }
    static void check(boolean b,String name){if(!b)throw new AssertionError(name);System.out.println("PASS "+name);}
    public static void main(String[] args){
        String chat="com.openai.chatgpt", app="com.example.app";
        check(Policy.wake(prefs(Map.of()),chat),"default wake");
        check(Policy.immediate(prefs(Map.of()),chat),"default immediate");
        check(!Policy.wake(prefs(Map.of()),app),"unselected");
        check(!Policy.immediate(prefs(Map.of(Policy.WAKE,Set.of(),Policy.NOW,Set.of(chat))),chat),"immediate subset");
        check(Policy.wake(prefs(Map.of(Policy.WAKE,Set.of(app),Policy.NOW,Set.of())),app),"wake only");
        check(!Policy.immediate(prefs(Map.of(Policy.WAKE,Set.of(app),Policy.NOW,Set.of())),app),"wake only no bypass");
        check(Policy.immediate(prefs(Map.of(Policy.WAKE,Set.of(app),Policy.NOW,Set.of(app))),app),"both enabled");
        check(!Policy.wake(null,chat)&&!Policy.immediate(null,chat),"missing config falls back");
        check(!Policy.immediate(prefs(Map.of(Policy.WAKE,"bad")),chat),"invalid config falls back");
        check(!Policy.monitor(prefs(Map.of())), "diagnostics default off");
        check(!Policy.monitor(prefs(Map.of(Policy.MONITOR,false))), "diagnostics off");
        check(Policy.monitor(prefs(Map.of(Policy.MONITOR,true))), "explicit debug diagnostic opt-in");
        check(GmsVersion.supports(264531035L)&&!GmsVersion.supports(264531036L),"exact version");
    }
}
