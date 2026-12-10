package com.vindroid.skipads.filter;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Traduce el dominio de una regla web al paquete Android equivalente. */
public final class DomainMap {
    private static final Map<String, String> TABLE = new HashMap<>();
    private static final String[] REVERSE_PREFIXES = {"com.", "org.", "net.", "io.", "app.", "dev.",
            "tv.", "me.", "co.", "de.", "jp.", "cn.", "in.", "br.", "ru.", "uk.", "us.", "es.", "fr.",
            "it.", "kr.", "info.", "edu.", "gov.", "ai.", "cr."};

    static {
        TABLE.put("facebook.com", "com.facebook.katana");
        TABLE.put("instagram.com", "com.instagram.android");
        TABLE.put("youtube.com", "com.google.android.youtube");
        TABLE.put("tiktok.com", "com.zhiliaoapp.musically");
        TABLE.put("x.com", "com.twitter.android");
        TABLE.put("twitter.com", "com.twitter.android");
        TABLE.put("threads.net", "com.instagram.barcelona");
    }

    private DomainMap() {
    }

    /** Paquete para un dominio o paquete; null si no se conoce. */
    public static String toPackage(String hostOrPkg) {
        String h = hostOrPkg.trim().toLowerCase(Locale.ROOT);
        if (h.startsWith("||")) {
            h = h.substring(2);
        }
        while (h.endsWith("^") || h.endsWith(".")) {
            h = h.substring(0, h.length() - 1);
        }
        for (String prefix : new String[]{"www.", "m.", "mobile."}) {
            if (h.startsWith(prefix) && TABLE.containsKey(h.substring(prefix.length()))) {
                h = h.substring(prefix.length());
            }
        }
        String mapped = TABLE.get(h);
        if (mapped != null) {
            return mapped;
        }
        for (String prefix : REVERSE_PREFIXES) {
            if (h.startsWith(prefix) && h.length() > prefix.length() && h.matches("[a-z0-9_.]+")) {
                return hostOrPkg.trim();
            }
        }
        return null;
    }
}
