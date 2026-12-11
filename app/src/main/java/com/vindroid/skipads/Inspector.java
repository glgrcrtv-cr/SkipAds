package com.vindroid.skipads;

import android.content.ContentValues;
import android.graphics.Rect;
import android.net.Uri;
import android.provider.MediaStore;
import android.view.accessibility.AccessibilityNodeInfo;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Guarda el árbol de accesibilidad de la pantalla actual para escribir selectores. */
final class Inspector {
    private static final int MAX_DEPTH = 40;
    private static final int MAX_NODES = 2000;

    private Inspector() {
    }

    /** Devuelve el nombre del archivo creado en Descargas, o un mensaje de error. */
    static String dump(android.accessibilityservice.AccessibilityService s) {
        AccessibilityNodeInfo root = s.getRootInActiveWindow();
        if (root == null) {
            return "Error: no hay ventana activa";
        }
        int[] budget = {MAX_NODES};
        JSONObject tree;
        try {
            tree = node(root, 0, budget);
            tree.put("package", String.valueOf(root.getPackageName()));
        } catch (JSONException e) {
            return "Error: " + e.getMessage();
        }
        String name = "skipads-arbol-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT)
                .format(new Date()) + ".json";
        ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME, name);
        values.put(MediaStore.Downloads.MIME_TYPE, "application/json");
        Uri uri = s.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) {
            return "Error: no se pudo crear el archivo";
        }
        try (OutputStream out = s.getContentResolver().openOutputStream(uri)) {
            if (out == null) {
                return "Error: no se pudo escribir";
            }
            out.write(tree.toString(1).getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
        return "Guardado en Descargas: " + name;
    }

    private static JSONObject node(AccessibilityNodeInfo n, int depth, int[] budget) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("cls", String.valueOf(n.getClassName()));
        if (n.getViewIdResourceName() != null) {
            o.put("id", n.getViewIdResourceName());
        }
        if (n.getText() != null) {
            o.put("text", n.getText().toString());
        }
        if (n.getContentDescription() != null) {
            o.put("desc", n.getContentDescription().toString());
        }
        JSONArray extras = new JSONArray();
        for (String e : new AccessibilityNodeView(n).extras()) {
            extras.put(e);
        }
        if (extras.length() > 0) {
            o.put("extras", extras);
        }
        o.put("clickable", n.isClickable());
        o.put("visible", n.isVisibleToUser());
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        o.put("bounds", r.toShortString());
        if (depth < MAX_DEPTH && n.getChildCount() > 0) {
            JSONArray children = new JSONArray();
            for (int i = 0; i < n.getChildCount() && budget[0] > 0; i++) {
                budget[0]--;
                AccessibilityNodeInfo c = n.getChild(i);
                if (c != null) {
                    children.put(node(c, depth + 1, budget));
                }
            }
            o.put("children", children);
        }
        return o;
    }
}
