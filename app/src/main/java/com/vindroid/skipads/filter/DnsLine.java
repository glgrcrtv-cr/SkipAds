package com.vindroid.skipads.filter;

/** Interpreta una línea de lista como regla DNS. */
public final class DnsLine {
    private DnsLine() {
    }

    public static Outcome apply(String raw, DnsRules dns) {
        String line = raw;
        if (!line.isEmpty() && line.charAt(0) == '﻿') {
            line = line.substring(1);
        }
        line = line.trim();
        if (line.isEmpty() || line.startsWith("!") || line.startsWith("#") || line.startsWith("[")) {
            return Outcome.NOT_MINE;
        }
        if (line.contains("##") || line.contains("#@#") || line.contains("#?#")
                || line.contains("#$#") || line.contains("#%#") || line.contains("$$")) {
            return Outcome.NOT_MINE;
        }
        int comment = line.indexOf(" #");
        if (comment < 0) {
            comment = line.indexOf("\t#");
        }
        if (comment > 0) {
            line = line.substring(0, comment).trim();
        }
        if (line.startsWith("/") && line.length() > 2 && line.endsWith("/")) {
            java.util.regex.Pattern p;
            try {
                p = java.util.regex.Pattern.compile(line.substring(1, line.length() - 1),
                        java.util.regex.Pattern.CASE_INSENSITIVE);
            } catch (java.util.regex.PatternSyntaxException e) {
                return Outcome.reject("regex inválida");
            }
            return dns.addRegex(p) ? Outcome.OK : Outcome.reject("límite de 200 regex");
        }
        if (line.startsWith("/")) {
            return Outcome.reject("regex DNS no soportada");
        }
        boolean exception = line.startsWith("@@");
        if (exception) {
            line = line.substring(2);
        }
        if (line.startsWith("||")) {
            return adblock(line.substring(2), exception, dns);
        }
        if (line.startsWith("|")) {
            return Outcome.reject("ancla | no soportada");
        }
        if (exception) {
            return adblock(line, true, dns);
        }
        return hosts(line, dns);
    }

    private static Outcome adblock(String body, boolean exception, DnsRules dns) {
        String mods = null;
        int dollar = body.lastIndexOf('$');
        if (dollar >= 0) {
            mods = body.substring(dollar + 1);
            body = body.substring(0, dollar);
        }
        int caret = body.indexOf('^');
        String domainPart = caret >= 0 ? body.substring(0, caret) : body;
        String rest = caret >= 0 ? body.substring(caret + 1) : "";
        if (domainPart.indexOf('/') >= 0 || rest.indexOf('/') >= 0) {
            return Outcome.reject("regla con ruta no soportada (el DNS solo ve el dominio)");
        }
        if (!rest.isEmpty() && !rest.equals("|")) {
            return Outcome.reject("patrón no soportado");
        }
        if (domainPart.indexOf('*') >= 0 && !domainPart.startsWith("*.")) {
            return Outcome.reject("comodín no soportado");
        }
        String domain = Domains.normalize(domainPart);
        if (domain == null || domain.indexOf('*') >= 0) {
            return Outcome.reject("dominio inválido");
        }
        boolean important = false;
        Rewrite rewrite = null;
        String app = null;
        boolean bad = false;
        if (mods != null && !mods.isEmpty()) {
            for (String m : mods.split(",")) {
                String mod = m.trim();
                if (mod.equals("important")) {
                    important = true;
                } else if (mod.startsWith("dnsrewrite=")) {
                    rewrite = Rewrite.parse(mod.substring("dnsrewrite=".length()));
                    if (rewrite == null) {
                        return Outcome.reject("valor de dnsrewrite inválido");
                    }
                } else if (mod.equals("badfilter")) {
                    bad = true;
                } else if (mod.startsWith("app=")) {
                    app = DomainMap.toPackage(mod.substring(4));
                    if (app == null) {
                        return Outcome.reject("app inválida");
                    }
                } else {
                    int eq = mod.indexOf('=');
                    return Outcome.reject("modificador no soportado: " + (eq > 0 ? mod.substring(0, eq) : mod));
                }
            }
        }
        if (bad) {
            dns.badfilter(exception ? "allow" : rewrite != null ? "rewrite" : "block", domain);
            return Outcome.OK;
        }
        if (app != null) {
            if (exception || rewrite != null) {
                return Outcome.reject("$app solo admite bloqueo");
            }
            dns.blockForApp(domain, app);
            return Outcome.OK;
        }
        if (exception) {
            if (important) {
                dns.allowImportant(domain);
            } else {
                dns.allow(domain);
            }
        } else if (rewrite != null) {
            dns.rewrite(domain, rewrite, important);
        } else {
            dns.block(domain, important);
        }
        return Outcome.OK;
    }

    private static Outcome hosts(String line, DnsRules dns) {
        String[] parts = line.split("\\s+");
        if (parts.length == 1) {
            if (parts[0].indexOf('*') >= 0 && !parts[0].startsWith("*.")) {
                return Outcome.reject("comodín no soportado");
            }
            if (parts[0].indexOf('/') >= 0) {
                return Outcome.reject("regla con ruta no soportada (el DNS solo ve el dominio)");
            }
            String d = Domains.normalize(parts[0]);
            if (d == null) {
                return Outcome.reject("dominio inválido");
            }
            dns.block(d, false);
            return Outcome.OK;
        }
        String ip = parts[0];
        boolean sink = ip.equals("0.0.0.0") || ip.equals("127.0.0.1") || ip.equals("::") || ip.equals("::1");
        Rewrite rewrite = sink ? null : Rewrite.parse(ip);
        if (!sink && (rewrite == null || (rewrite.kind != Rewrite.Kind.A && rewrite.kind != Rewrite.Kind.AAAA))) {
            return Outcome.reject("línea hosts inválida");
        }
        int added = 0;
        for (int i = 1; i < parts.length; i++) {
            String d = Domains.normalize(parts[i]);
            if (d == null) {
                continue;
            }
            if (sink) {
                dns.block(d, false);
            } else {
                dns.rewrite(d, rewrite, false);
            }
            added++;
        }
        return added > 0 ? Outcome.OK : Outcome.reject("dominio inválido");
    }
}
