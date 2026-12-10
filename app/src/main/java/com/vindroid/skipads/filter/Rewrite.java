package com.vindroid.skipads.filter;

import java.util.Locale;

/** Valor de $dnsrewrite (o de una línea hosts con IP real). */
public final class Rewrite {
    public enum Kind {A, AAAA, HOST, RCODE}

    public final Kind kind;
    public final byte[] addr;
    public final String host;
    public final int rcode;

    private Rewrite(Kind kind, byte[] addr, String host, int rcode) {
        this.kind = kind;
        this.addr = addr;
        this.host = host;
        this.rcode = rcode;
    }

    /** Devuelve null si el valor no es válido. */
    public static Rewrite parse(String value) {
        if (value == null) {
            return null;
        }
        String v = value.trim();
        String[] parts = v.split(";", -1);
        if (parts.length == 3) {
            if (!parts[0].equalsIgnoreCase("NOERROR")) {
                return null;
            }
            String type = parts[1].toUpperCase(Locale.ROOT);
            Rewrite r = parse(parts[2]);
            if (r == null) {
                return null;
            }
            if ((type.equals("A") && r.kind == Kind.A) || (type.equals("AAAA") && r.kind == Kind.AAAA)
                    || (type.equals("CNAME") && r.kind == Kind.HOST)) {
                return r;
            }
            return null;
        }
        if (parts.length != 1 || v.isEmpty()) {
            return null;
        }
        switch (v.toUpperCase(Locale.ROOT)) {
            case "NXDOMAIN":
                return new Rewrite(Kind.RCODE, null, null, 3);
            case "REFUSED":
                return new Rewrite(Kind.RCODE, null, null, 5);
            case "SERVFAIL":
                return new Rewrite(Kind.RCODE, null, null, 2);
            default:
                break;
        }
        byte[] v4 = ipv4(v);
        if (v4 != null) {
            return new Rewrite(Kind.A, v4, null, 0);
        }
        if (v.indexOf(':') >= 0) {
            byte[] v6 = ipv6(v);
            return v6 == null ? null : new Rewrite(Kind.AAAA, v6, null, 0);
        }
        String host = Domains.normalize(v);
        return host == null ? null : new Rewrite(Kind.HOST, null, host, 0);
    }

    static byte[] ipv4(String s) {
        String[] p = s.split("\\.", -1);
        if (p.length != 4) {
            return null;
        }
        byte[] out = new byte[4];
        for (int i = 0; i < 4; i++) {
            if (p[i].isEmpty() || p[i].length() > 3) {
                return null;
            }
            int n = 0;
            for (int j = 0; j < p[i].length(); j++) {
                char c = p[i].charAt(j);
                if (c < '0' || c > '9') {
                    return null;
                }
                n = n * 10 + (c - '0');
            }
            if (n > 255) {
                return null;
            }
            out[i] = (byte) n;
        }
        return out;
    }

    static byte[] ipv6(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = Character.toLowerCase(s.charAt(i));
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || c == ':' || c == '.')) {
                return null;
            }
        }
        try {
            byte[] b = java.net.InetAddress.getByName("[" + s + "]").getAddress();
            if (b.length == 16) {
                return b;
            }
            if (b.length == 4) { // forma ::ffff:a.b.c.d normalizada por Java
                byte[] m = new byte[16];
                m[10] = (byte) 0xFF;
                m[11] = (byte) 0xFF;
                System.arraycopy(b, 0, m, 12, 4);
                return m;
            }
            return null;
        } catch (java.net.UnknownHostException e) {
            return null;
        }
    }
}
