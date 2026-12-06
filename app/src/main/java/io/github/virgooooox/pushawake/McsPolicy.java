package io.github.virgooooox.pushawake;

final class McsPolicy {
    static final String ENABLED = "mcs_cloud_immediate";
    static boolean enabled(boolean optedIn, boolean verified) {
        return optedIn && verified;
    }
    static long withoutDoze(long status) { return status & ~8L; }
}
