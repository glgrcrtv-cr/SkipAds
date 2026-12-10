package com.vindroid.skipads.filter;

import java.util.Set;

/** Regla cosmética lista para aplicar en una app. */
public final class CosmeticRule {
    /** Paquete destino, o "*" para todas las apps gestionadas. */
    public final String pkg;
    public final Set<String> excluded;
    public final Selector selector;
    /** hide por defecto. */
    public final String action;
    /** null, "#RRGGBB" o "auto". */
    public final String color;
    /** $app, o null. */
    public final String app;
    public final String raw;

    CosmeticRule(String pkg, Set<String> excluded, Selector selector, String action, String color,
                 String app, String raw) {
        this.pkg = pkg;
        this.excluded = excluded;
        this.selector = selector;
        this.action = action;
        this.color = color;
        this.app = app;
        this.raw = raw;
    }
}
