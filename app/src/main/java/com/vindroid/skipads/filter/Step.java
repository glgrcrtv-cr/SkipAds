package com.vindroid.skipads.filter;

import java.util.ArrayList;
import java.util.List;

/** Un selector compuesto (tipo + atributos + pseudoclases) dentro de una cadena. */
public final class Step {
    /** null = cualquier nodo; si no, fragmento de className. */
    public String type;
    public boolean clickable;
    public final List<AttrCond> attrs = new ArrayList<>();
    public final List<Selector> has = new ArrayList<>();
    public final List<Selector> not = new ArrayList<>();
    /** Field.LINK sobre el subárbol. */
    public final List<AttrCond> hasText = new ArrayList<>();
    /** ' ' o '>' respecto al paso anterior; 0 en el primero. */
    public char combinator;

    boolean hasCondition() {
        if (!hasText.isEmpty()) {
            return true;
        }
        for (AttrCond c : attrs) {
            if (c.isCondition()) {
                return true;
            }
        }
        for (Selector s : has) {
            if (s.hasCondition()) {
                return true;
            }
        }
        return false;
    }
}
