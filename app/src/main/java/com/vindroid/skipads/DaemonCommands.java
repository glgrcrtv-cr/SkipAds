package com.vindroid.skipads;

/** Builds the shell commands for the embedded daemon. Pure Java, no Android APIs. */
public final class DaemonCommands {
    public static final String BINARY_NAME = "libskipads_daemon.so";
    public static final String RULES_PATH = "/sdcard/app_rules.json";

    private DaemonCommands() {
    }

    /** Detached start: sh runs the daemon in the background and returns at once. */
    public static String[] startArgs(String nativeLibDir) {
        String cmd = "nohup " + nativeLibDir + "/" + BINARY_NAME + " " + RULES_PATH
                + " >/dev/null 2>&1 &";
        return new String[]{"sh", "-c", cmd};
    }

    public static String[] stopArgs() {
        return new String[]{"sh", "-c", "pkill -f " + BINARY_NAME};
    }
}
