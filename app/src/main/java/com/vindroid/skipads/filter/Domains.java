package com.vindroid.skipads.filter;

import java.util.Locale;

/** Normalización de nombres de dominio. */
final class Domains {
    private Domains() {
    }

    /** Minúsculas, sin punto final ni "*." inicial; null si no es un dominio válido. */
    static String normalize(String raw) {
        String d = raw.trim().toLowerCase(Locale.ROOT);
        if (d.startsWith("*.")) {
            d = d.substring(2);
        }
        while (d.endsWith(".")) {
            d = d.substring(0, d.length() - 1);
        }
        if (d.isEmpty() || d.startsWith(".") || d.indexOf('.') < 0 || d.contains("..")) {
            return null;
        }
        for (int i = 0; i < d.length(); i++) {
            char c = d.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '.' || c == '-' || c == '_')) {
                return null;
            }
        }
        return d;
    }
}
