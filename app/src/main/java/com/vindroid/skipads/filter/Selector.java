package com.vindroid.skipads.filter;

import java.util.List;

/** Selector compilado sobre el árbol de accesibilidad. */
public final class Selector {
    public final List<Step> steps;
    public final int upward;
    public final Selector upwardTo;
    public final boolean web;
    /** Acción de la forma corta :click(), :hide()…, o null. */
    public final String action;

    Selector(List<Step> steps, int upward, Selector upwardTo, boolean web, String action) {
        this.steps = steps;
        this.upward = upward;
        this.upwardTo = upwardTo;
        this.web = web;
        this.action = action;
    }

    /** True si conserva al menos una condición de texto, desc, id o enlace. */
    public boolean hasCondition() {
        for (Step s : steps) {
            if (s.hasCondition()) {
                return true;
            }
        }
        return false;
    }
}
