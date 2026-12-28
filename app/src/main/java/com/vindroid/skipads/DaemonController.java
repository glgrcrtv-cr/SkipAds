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

    public static void startScan(Context context, int seconds) throws Exception {
        ensureRulesFile(context);
        runShell(DaemonCommands.scanArgs(context.getApplicationInfo().nativeLibraryDir, seconds));
    }

    /** Pid and log tail of the daemon, read through Shizuku. */
    public static String status() throws Exception {
        return runShell(DaemonCommands.statusArgs()).trim();
    }

    public static void stop() throws Exception {
        runShell(DaemonCommands.stopArgs());
    }

    /** SHA-256 of the preset shipped before the four-app update. */
    private static final String LEGACY_PRESET_SHA256 = "6f6e39ecd77fe597419b40d032e17098f81c5eeb9d91be9ce171002ac7277ba7";

    /**
     * Creates /sdcard/app_rules.json from the bundled preset when missing, and
     * refreshes it when it is still an unedited copy (legacy preset, or the
     * preset this app wrote last time). User edits are never overwritten.
     */
    public static void ensureRulesFile(Context context) throws IOException {
        File target = new File(DaemonCommands.RULES_PATH);
        byte[] bundled = readAll(context.getAssets().open("app_rules.json"));
        android.content.SharedPreferences sp =
                context.getSharedPreferences("daemon", Context.MODE_PRIVATE);
        if (target.exists()) {
            String current = sha256(readAll(new java.io.FileInputStream(target)));
            String lastWritten = sp.getString("preset_sha", LEGACY_PRESET_SHA256);
            if (!current.equals(lastWritten) && !current.equals(LEGACY_PRESET_SHA256)) {
                return;
            }
        }
        try (OutputStream out = new java.io.FileOutputStream(target)) {
            out.write(bundled);
        }
        sp.edit().putString("preset_sha", sha256(bundled)).apply();
    }

    private static byte[] readAll(InputStream in) throws IOException {
        try (InputStream is = in; java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) {
                bos.write(buf, 0, n);
            }
            return bos.toByteArray();
        }
    }

    private static String sha256(byte[] data) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder sb = new StringBuilder();
            for (byte b : d) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Shizuku.newProcess is not public in every api version; call it reflectively. */
    private static String runShell(String[] args) throws Exception {
        Method m = Shizuku.class.getDeclaredMethod(
                "newProcess", String[].class, String[].class, String.class);
        m.setAccessible(true);
        Object process = m.invoke(null, args, null, null);
        if (!(process instanceof Process)) {
            return "";
        }
        Process p = (Process) process;
        String out = new String(readAll(p.getInputStream()));
        p.waitFor();
        return out;
    }
}
