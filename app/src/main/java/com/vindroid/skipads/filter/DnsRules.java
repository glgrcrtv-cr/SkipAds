package com.vindroid.skipads.filter;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;

/** Reglas DNS: bloqueo, excepciones y reescrituras, con búsqueda por sufijo. */
public final class DnsRules {
    private final HashSet<String> mBlock = new HashSet<>();
    private final HashSet<String> mImportantBlock = new HashSet<>();
    private final HashSet<String> mAllow = new HashSet<>();
    private final HashSet<String> mImportantAllow = new HashSet<>();
    private final java.util.ArrayList<String[]> mBad = new java.util.ArrayList<>();
    private final HashMap<String, Rewrite> mRewrite = new HashMap<>();
    private final HashSet<String> mImportantRewrite = new HashSet<>();
    private final HashMap<String, HashSet<String>> mAppBlock = new HashMap<>();
    private final java.util.ArrayList<java.util.regex.Pattern> mRegex = new java.util.ArrayList<>();
    private volatile boolean mExperimental;
    static final int MAX_REGEX = 200;

    /** Activa reglas experimentales ($app y /regex/). */
    public void setExperimental(boolean on) {
        mExperimental = on;
    }

    /** Bloqueo solo para la app indicada (experimental). */
    public void blockForApp(String d, String app) {
        HashSet<String> apps = mAppBlock.get(d);
        if (apps == null) {
            apps = new HashSet<>();
            mAppBlock.put(d, apps);
        }
        apps.add(app);
    }

    /** Regex de dominio (experimental); false si se superó el límite. */
    public boolean addRegex(java.util.regex.Pattern p) {
        if (mRegex.size() >= MAX_REGEX) {
            return false;
        }
        mRegex.add(p);
        return true;
    }

    public void block(String d, boolean important) {
        mBlock.add(d);
        if (important) {
            mImportantBlock.add(d);
        }
    }

    public void allow(String d) {
        mAllow.add(d);
    }

    /** Excepción $important: gana sobre bloqueos y reescrituras important. */
    public void allowImportant(String d) {
        mAllow.add(d);
        mImportantAllow.add(d);
    }

    /** $badfilter: anula la regla equivalente ("block", "allow" o "rewrite") al terminar la carga. */
    public void badfilter(String kind, String d) {
        mBad.add(new String[]{kind, d});
    }

    /** Aplica los $badfilter registrados. */
    public void applyBadfilters() {
        for (String[] b : mBad) {
            switch (b[0]) {
                case "block":
                    mBlock.remove(b[1]);
                    mImportantBlock.remove(b[1]);
                    break;
                case "allow":
                    mAllow.remove(b[1]);
                    mImportantAllow.remove(b[1]);
                    break;
                default:
                    mRewrite.remove(b[1]);
                    mImportantRewrite.remove(b[1]);
                    break;
            }
        }
        mBad.clear();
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
        boolean importantAllow = false;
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
                if (mImportantAllow.contains(n)) {
                    importantAllow = true;
                }
            }
            if (rewrite == null) {
                rewrite = mRewrite.get(n);
            }
            if (mBlock.contains(n)) {
                block = true;
            }
            if (mExperimental && app != null) {
                HashSet<String> apps = mAppBlock.get(n);
                if (apps != null && apps.contains(app)) {
                    block = true;
                }
            }
            int dot = n.indexOf('.');
            if (dot < 0 || n.indexOf('.', dot + 1) < 0) {
                break;
            }
            n = n.substring(dot + 1);
        }
        if (importantAllow) {
            return Verdict.PASS;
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
        if (!block && mExperimental) {
            String full = name.toLowerCase(Locale.ROOT);
            for (java.util.regex.Pattern p : mRegex) {
                if (p.matcher(full).find()) {
                    block = true;
                    break;
                }
            }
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
                // solo A/AAAA: otros tipos copiarían rdata con punteros de compresión ajenos
                return qtype == 1 || qtype == 28
                        ? new Verdict(Verdict.Kind.RESOLVE_HOST, null, r.host, 0) : Verdict.EMPTY;
            default:
                return new Verdict(Verdict.Kind.RCODE, null, null, r.rcode);
        }
    }

    public int blocks() {
        return mBlock.size() + mAppBlock.size() + mRegex.size();
    }

    public int allows() {
        return mAllow.size();
    }

    public int rewrites() {
        return mRewrite.size();
    }
}
