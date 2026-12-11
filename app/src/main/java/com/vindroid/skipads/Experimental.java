package com.vindroid.skipads;

import android.content.Context;

/** Interruptor de opciones experimentales. */
final class Experimental {
    static final String PREFS = "settings";
    static final String KEY = "experimental";
    static final String ACTION_INSPECT = "com.vindroid.skipads.INSPECT";

    private Experimental() {
    }

    static boolean on(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false);
    }

    static void set(Context c, boolean on) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply();
    }
}
