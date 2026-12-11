package com.vindroid.skipads;

import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.os.SystemClock;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Local, bounded accessibility diagnostics with ad-label-only text capture. */
final class DiagnosticLogger {
    static final String FILE = "diagnostic-session.jsonl";
    static final String PREFS = "diagnostic";
    static final String KEY_ACTIVE = "active";
    static final String KEY_PACKAGE = "package";
    private static final String KEY_STARTED_WALL = "started_wall";
    private static final String KEY_SNAPSHOTS = "snapshots";

    private static final String TAG = "SkipAds.Diagnostic";
    private static final long MIN_INTERVAL_MS = 1200;
    private static final long MAX_DURATION_MS = 10 * 60 * 1000L;
    private static final long MAX_FILE_BYTES = 2L * 1024 * 1024;
    private static final int MAX_SNAPSHOTS = 300;
    private static final int MAX_DEPTH = 24;
    private static final int MAX_NODES = 500;
    private static final Pattern PACKAGE_NAME = Pattern.compile(
            "[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+");
    private static final Pattern AD_LABEL = Pattern.compile(
            "(?iu)\\b(?:publicidad|patrocinad[oa]s?|promocionad[oa]s?|anuncios?|"
                    + "sponsored|paid partnership|paid promotion|promoted|advertisement|advertising|"
                    + "skip ads?|saltar anuncio|omitir anuncio|más información|mas informacion|"
                    + "learn more|shop now|comprar ahora|ver tienda)\\b");

    private static long sLastSnapshotAt;
    private static int sSnapshots;
    private static long sStartedWall;
    private static boolean sInitialized;

    private DiagnosticLogger() {
    }

    static boolean validPackage(String packageName) {
        return packageName != null && PACKAGE_NAME.matcher(packageName.trim()).matches();
    }

    static synchronized boolean start(Context context, String packageName) throws IOException {
        String target = packageName == null ? "" : packageName.trim();
        if (!validPackage(target)) {
            return false;
        }
        try (FileOutputStream ignored = new FileOutputStream(logFile(context), false)) {
            // Opening without append truncates the previous session.
        }
        long startedWall = System.currentTimeMillis();
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_PACKAGE, target)
                .putBoolean(KEY_ACTIVE, true)
                .putLong(KEY_STARTED_WALL, startedWall)
                .putInt(KEY_SNAPSHOTS, 0)
                .apply();
        sStartedWall = startedWall;
        sLastSnapshotAt = 0;
        sSnapshots = 0;
        sInitialized = true;
        return true;
    }

    static synchronized void stop(Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_ACTIVE, false)
                .apply();
    }

    static boolean isActive(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_ACTIVE, false);
    }

    static String targetPackage(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_PACKAGE, "");
    }

    static File logFile(Context context) {
        return new File(context.getNoBackupFilesDir(), FILE);
    }

    static synchronized void record(Context context, AccessibilityEvent event,
                                    AccessibilityNodeInfo root) {
        if (!isActive(context) || root == null) {
            return;
        }
        String target = targetPackage(context);
        if (!target.contentEquals(String.valueOf(root.getPackageName()))) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (!sInitialized) {
            android.content.SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            sStartedWall = prefs.getLong(KEY_STARTED_WALL, System.currentTimeMillis());
            sSnapshots = prefs.getInt(KEY_SNAPSHOTS, 0);
            sInitialized = true;
        }
        File file = logFile(context);
        if (System.currentTimeMillis() - sStartedWall >= MAX_DURATION_MS
                || sSnapshots >= MAX_SNAPSHOTS
                || file.length() >= MAX_FILE_BYTES) {
            stopAutomatically(context);
            return;
        }
        if (now - sLastSnapshotAt < MIN_INTERVAL_MS) {
            return;
        }
        sLastSnapshotAt = now;
        try {
            int[] budget = {MAX_NODES};
            JSONObject row = new JSONObject();
            row.put("elapsed_ms", System.currentTimeMillis() - sStartedWall);
            row.put("package", target);
            row.put("event_type", event.getEventType());
            row.put("event_class", String.valueOf(event.getClassName()));
            row.put("root", node(root, 0, budget));
            byte[] data = (row.toString() + "\n").getBytes(StandardCharsets.UTF_8);
            if (file.length() + data.length > MAX_FILE_BYTES) {
                stopAutomatically(context);
                return;
            }
            try (FileOutputStream out = new FileOutputStream(file, true)) {
                out.write(data);
            }
            sSnapshots++;
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putInt(KEY_SNAPSHOTS, sSnapshots)
                    .apply();
        } catch (JSONException | IOException e) {
            Log.e(TAG, "Could not write the local diagnostic log", e);
            stopAutomatically(context);
        }
    }

    private static void stopAutomatically(Context context) {
        stop(context);
        context.sendBroadcast(new Intent(Constants.ACTION_RULE_UPDATE)
                .setPackage(context.getPackageName()));
    }

    private static JSONObject node(AccessibilityNodeInfo info, int depth, int[] budget)
            throws JSONException {
        JSONObject out = new JSONObject();
        out.put("class", String.valueOf(info.getClassName()));
        if (info.getViewIdResourceName() != null) {
            out.put("id", info.getViewIdResourceName());
        }
        out.put("clickable", info.isClickable());
        out.put("visible", info.isVisibleToUser());
        Rect bounds = new Rect();
        info.getBoundsInScreen(bounds);
        out.put("bounds", bounds.toShortString());

        String text = adLabel(info.getText());
        String description = adLabel(info.getContentDescription());
        if (text != null) {
            out.put("label", text);
        }
        if (description != null && !description.equals(text)) {
            out.put("description_label", description);
        }

        if (depth < MAX_DEPTH && info.isVisibleToUser() && budget[0] > 0) {
            JSONArray children = new JSONArray();
            for (int i = 0; i < info.getChildCount() && budget[0] > 0; i++) {
                AccessibilityNodeInfo child = info.getChild(i);
                if (child != null && child.isVisibleToUser()) {
                    budget[0]--;
                    children.put(node(child, depth + 1, budget));
                }
            }
            if (children.length() > 0) {
                out.put("children", children);
            }
        }
        return out;
    }

    static String adLabel(CharSequence value) {
        if (value == null) {
            return null;
        }
        Matcher matcher = AD_LABEL.matcher(value);
        return matcher.find() ? matcher.group() : null;
    }
}
