package com.vindroid.skipads.filter;

import java.util.List;

/**
 * Vista mínima de un nodo de accesibilidad (permite probar sin Android).
 * Las implementaciones deben dar equals/hashCode estables para el mismo nodo,
 * porque parent()/child() pueden devolver objetos nuevos.
 */
public interface NodeView {
    String cls();

    String text();

    String desc();

    String id();

    /** hint, tooltip, stateDescription y strings de getExtras(). */
    List<String> extras();

    boolean clickable();

    boolean scrollable();

    boolean visible();

    int childCount();

    NodeView child(int i);

    NodeView parent();

    /** {izquierda, arriba, derecha, abajo} en pantalla. */
    int[] bounds();
}
