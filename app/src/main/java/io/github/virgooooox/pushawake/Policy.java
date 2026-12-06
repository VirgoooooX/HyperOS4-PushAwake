package io.github.virgooooox.pushawake;

import android.content.SharedPreferences;
import java.util.Set;

final class Policy {
    static final String PREFS = "fcm_policy";
    static final String DEFAULT = "com.openai.chatgpt";
    static final String WAKE = "wake_packages", NOW = "immediate_packages", MONITOR = "monitor";
    static boolean wake(SharedPreferences p, String pkg) {
        if (pkg == null) return false;
        try { return p != null && p.getStringSet(WAKE, Set.of(DEFAULT)).contains(pkg); }
        catch (Throwable t) { return false; }
    }
    static boolean immediate(SharedPreferences p, String pkg) {
        // Never bypass the queue without a valid, readable configuration.
        try { return p != null && wake(p,pkg) && p.getStringSet(NOW, Set.of(DEFAULT)).contains(pkg); }
        catch (Throwable t) { return false; }
    }
    static boolean monitor(SharedPreferences p) {
        try { return p != null && p.getBoolean(MONITOR,false); }
        catch (Throwable t) { return false; }
    }
}
