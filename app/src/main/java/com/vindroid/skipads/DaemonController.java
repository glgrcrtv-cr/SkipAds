package com.vindroid.skipads;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;

import rikka.shizuku.Shizuku;

/** Starts and stops the embedded Rust daemon through Shizuku (shell, uid 2000). */
public final class DaemonController {

    private DaemonController() {
    }

    /** Shizuku throws IllegalStateException when its binder is not received yet. */
    public static boolean isShizukuReady() {
        try {
            return Shizuku.pingBinder()
                    && Shizuku.checkSelfPermission() == android.content.pm.PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Human-readable Shizuku state for the status line. */
    public static String diagnose() {
        String ping;
        String perm;
        try {
            ping = String.valueOf(Shizuku.pingBinder());
        } catch (Throwable t) {
            ping = "error: " + t;
        }
        try {
            perm = String.valueOf(Shizuku.checkSelfPermission());
        } catch (Throwable t) {
            perm = "error: " + t;
        }
        return "pingBinder=" + ping + ", checkSelfPermission=" + perm
                + " (0=granted), version=" + safeVersion();
    }

    private static String safeVersion() {
        try {
            return String.valueOf(Shizuku.getVersion());
        } catch (Throwable t) {
            return "error: " + t;
        }
    }

    public static void requestShizukuPermission(int requestCode) {
        try {
            Shizuku.requestPermission(requestCode);
        } catch (Throwable t) {
            android.util.Log.e("SkipAds.Daemon", "[requestShizukuPermission]", t);
        }
    }

    /** Copies the bundled preset to /sdcard if missing, then starts the daemon. */
    public static void start(Context context) throws Exception {
        ensureRulesFile(context);
        String nativeDir = context.getApplicationInfo().nativeLibraryDir;
        runShell(DaemonCommands.startArgs(nativeDir));
    }

    public static void stop() throws Exception {
        runShell(DaemonCommands.stopArgs());
    }

    /** Creates /sdcard/app_rules.json from the bundled preset when missing. */
    public static void ensureRulesFile(Context context) throws IOException {
        File target = new File(DaemonCommands.RULES_PATH);
        if (target.exists()) {
            return;
        }
        try (InputStream in = context.getAssets().open("app_rules.json");
             OutputStream out = new java.io.FileOutputStream(target)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
        }
    }

    /** Shizuku.newProcess is not public in every api version; call it reflectively. */
    private static void runShell(String[] args) throws Exception {
        Method m = Shizuku.class.getDeclaredMethod(
                "newProcess", String[].class, String[].class, String.class);
        m.setAccessible(true);
        Object process = m.invoke(null, args, null, null);
        if (process instanceof Process) {
            ((Process) process).waitFor();
        }
    }
}
