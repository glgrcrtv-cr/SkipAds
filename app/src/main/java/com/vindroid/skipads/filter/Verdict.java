package com.vindroid.skipads.filter;

/** Decisión del motor DNS para una consulta. */
public final class Verdict {
    public enum Kind {PASS, NXDOMAIN, ANSWER, EMPTY, RCODE, RESOLVE_HOST}

    public static final Verdict PASS = new Verdict(Kind.PASS, null, null, 0);
    public static final Verdict NXDOMAIN = new Verdict(Kind.NXDOMAIN, null, null, 3);
    public static final Verdict EMPTY = new Verdict(Kind.EMPTY, null, null, 0);

    public final Kind kind;
    public final byte[] addr;
    public final String host;
    public final int rcode;

    Verdict(Kind kind, byte[] addr, String host, int rcode) {
        this.kind = kind;
        this.addr = addr;
        this.host = host;
        this.rcode = rcode;
    }
}
