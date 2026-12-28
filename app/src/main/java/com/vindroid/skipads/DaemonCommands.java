package com.vindroid.skipads;

/** Builds the shell commands for the embedded daemon. Pure Java, no Android APIs. */
public final class DaemonCommands {
    public static final String BINARY_NAME = "libskipads_daemon.so";
    public static final String RULES_PATH = "/sdcard/app_rules.json";

    private DaemonCommands() {
    }

    /** Detached start: sh runs the daemon in the background and returns at once. */
    public static String[] startArgs(String nativeLibDir) {
        String cmd = "S=; command -v setsid >/dev/null 2>&1 && S=setsid; $S nohup "
                + nativeLibDir + "/" + BINARY_NAME + " " + RULES_PATH
                + " >/dev/null 2>&1 </dev/null &";
        return new String[]{"sh", "-c", cmd};
    }

    /** Observation-only scan; writes /sdcard/Download/skipads_scan.jsonl. */
    public static String[] scanArgs(String nativeLibDir, int seconds) {
        String cmd = "S=; command -v setsid >/dev/null 2>&1 && S=setsid; $S nohup "
                + nativeLibDir + "/" + BINARY_NAME + " --scan " + seconds + " " + RULES_PATH
                + " >/dev/null 2>&1 </dev/null &";
        return new String[]{"sh", "-c", cmd};
    }

    public static String[] stopArgs() {
        return new String[]{"sh", "-c", "pkill -f '[l]ibskipads_daemon'"};
    }

    /** Running pid (if any) and the last log lines. The [l] keeps pgrep from matching itself. */
    public static String[] statusArgs() {
        return new String[]{"sh", "-c",
                "echo pid=$(pgrep -f '[l]ibskipads_daemon' | head -n1); "
                        + "tail -n 6 /data/local/tmp/skipads.log 2>&1"};
    }
}
