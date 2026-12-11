package com.vindroid.skipads;

import android.accessibilityservice.AccessibilityService;
import android.graphics.PixelFormat;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.List;

/** Recuadros opacos sobre los nodos de anuncio (acción hide). */
final class HideOverlay {
    static final int MAX = 6;
    static final int DEFAULT_COLOR = 0xFF000000;

    private final AccessibilityService mService;
    private final WindowManager mWindows;
    private final List<View> mViews = new ArrayList<>();
    private String mPackage = "";

    HideOverlay(AccessibilityService service) {
        mService = service;
        mWindows = service.getSystemService(WindowManager.class);
    }

    boolean isShowing() {
        return !mViews.isEmpty();
    }

    String packageName() {
        return mPackage;
    }

    /** Muestra un recuadro por límite (máx. 6); reutiliza las vistas por posición para no parpadear. */
    void update(String pkg, List<int[]> bounds, List<Integer> colors) {
        if (!pkg.equals(mPackage)) {
            clear();
            mPackage = pkg;
        }
        // compactar: los límites vacíos no ocupan posición (evita recuadros viejos pegados)
        List<WindowManager.LayoutParams> lps = new ArrayList<>();
        List<Integer> cols = new ArrayList<>();
        for (int i = 0; i < bounds.size() && lps.size() < MAX; i++) {
            WindowManager.LayoutParams lp = params(bounds.get(i));
            if (lp != null) {
                lps.add(lp);
                cols.add(i < colors.size() && colors.get(i) != null ? colors.get(i) : DEFAULT_COLOR);
            }
        }
        int n = lps.size();
        for (int i = 0; i < n; i++) {
            WindowManager.LayoutParams lp = lps.get(i);
            int color = cols.get(i);
            if (i < mViews.size()) {
                View v = mViews.get(i);
                v.setBackgroundColor(color);
                try {
                    mWindows.updateViewLayout(v, lp);
                } catch (RuntimeException ignored) {
                }
            } else {
                View v = new View(mService);
                v.setBackgroundColor(color);
                try {
                    mWindows.addView(v, lp);
                    mViews.add(v);
                } catch (RuntimeException ignored) {
                }
            }
        }
        while (mViews.size() > n) {
            remove(mViews.remove(mViews.size() - 1));
        }
    }

    void clear() {
        for (View v : mViews) {
            remove(v);
        }
        mViews.clear();
    }

    private void remove(View v) {
        try {
            mWindows.removeView(v);
        } catch (RuntimeException ignored) {
        }
    }

    private static WindowManager.LayoutParams params(int[] b) {
        int w = b[2] - b[0];
        int h = b[3] - b[1];
        if (w <= 0 || h <= 0) {
            return null;
        }
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(w, h,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.x = b[0];
        lp.y = b[1];
        return lp;
    }

    static int parseColor(String c) {
        if (c != null && c.length() == 7 && c.charAt(0) == '#') {
            try {
                return 0xFF000000 | Integer.parseInt(c.substring(1), 16);
            } catch (NumberFormatException ignored) {
            }
        }
        return DEFAULT_COLOR;
    }
}
