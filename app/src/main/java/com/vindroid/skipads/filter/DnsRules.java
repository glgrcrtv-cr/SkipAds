package com.vindroid.skipads.filter;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;

/** Reglas DNS: bloqueo, excepciones y reescrituras, con búsqueda por sufijo. */
public final class DnsRules {
    private final HashSet<String> mBlock = new HashSet<>();
    private final HashSet<String> mImportantBlock = new HashSet<>();
    private final HashSet<String> mAllow = new HashSet<>();
    private final HashMap<String, Rewrite> mRewrite = new HashMap<>();
    private final HashSet<String> mImportantRewrite = new HashSet<>();

    public void block(String d, boolean important) {
        mBlock.add(d);
        if (important) {
            mImportantBlock.add(d);
        }
    }

    public void allow(String d) {
        mAllow.add(d);
    }

    public void rewrite(String d, Rewrite r, boolean important) {
        mRewrite.put(d, r);
        if (important) {
            mImportantRewrite.add(d);
        }
    }

    /**
     * @param qtype 1 = A, 28 = AAAA, otro = cualquier tipo
     * @param app   paquete que hizo la consulta, o null si se desconoce
     */
    public Verdict decide(String name, int qtype, String app) {
        String n = name.toLowerCase(Locale.ROOT);
        while (n.endsWith(".")) {
            n = n.substring(0, n.length() - 1);
        }
        boolean block = false;
        boolean importantBlock = false;
        boolean allow = false;
        Rewrite rewrite = null;
        Rewrite importantRewrite = null;
        while (true) {
            if (mImportantRewrite.contains(n) && importantRewrite == null) {
                importantRewrite = mRewrite.get(n);
            }
            if (mImportantBlock.contains(n)) {
                importantBlock = true;
            }
            if (mAllow.contains(n)) {
                allow = true;
            }
            if (rewrite == null) {
                rewrite = mRewrite.get(n);
            }
            if (mBlock.contains(n)) {
                block = true;
            }
            int dot = n.indexOf('.');
            if (dot < 0 || n.indexOf('.', dot + 1) < 0) {
                break;
            }
            n = n.substring(dot + 1);
        }
        if (importantRewrite != null) {
            return verdict(importantRewrite, qtype);
        }
        if (importantBlock) {
            return Verdict.NXDOMAIN;
        }
        if (allow) {
            return Verdict.PASS;
        }
        if (rewrite != null) {
            return verdict(rewrite, qtype);
        }
        return block ? Verdict.NXDOMAIN : Verdict.PASS;
    }

    private static Verdict verdict(Rewrite r, int qtype) {
        switch (r.kind) {
            case A:
                return qtype == 1 ? new Verdict(Verdict.Kind.ANSWER, r.addr, null, 0) : Verdict.EMPTY;
            case AAAA:
                return qtype == 28 ? new Verdict(Verdict.Kind.ANSWER, r.addr, null, 0) : Verdict.EMPTY;
            case HOST:
                return new Verdict(Verdict.Kind.RESOLVE_HOST, null, r.host, 0);
            default:
                return new Verdict(Verdict.Kind.RCODE, null, null, r.rcode);
        }
    }

    public int blocks() {
        return mBlock.size();
    }

    public int allows() {
        return mAllow.size();
    }

    public int rewrites() {
        return mRewrite.size();
    }
}
