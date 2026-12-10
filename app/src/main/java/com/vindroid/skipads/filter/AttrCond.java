package com.vindroid.skipads.filter;

import java.util.regex.Pattern;

/** Condición sobre un atributo de nodo de accesibilidad. */
public final class AttrCond {
    public enum Field {TEXT, DESC, ID, CLS, LINK, CLICKABLE, SCROLLABLE}

    public enum Op {EQ, CONTAINS, STARTS, ENDS, REGEX, PRESENT}

    public final Field field;
    public final Op op;
    public final String value;
    public final Pattern regex;

    public AttrCond(Field field, Op op, String value, Pattern regex) {
        this.field = field;
        this.op = op;
        this.value = value;
        this.regex = regex;
    }

    boolean isCondition() {
        return field == Field.TEXT || field == Field.DESC || field == Field.ID || field == Field.LINK;
    }
}
