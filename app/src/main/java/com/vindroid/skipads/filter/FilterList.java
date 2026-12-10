package com.vindroid.skipads.filter;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Lista de filtros mixta: reparte cada línea entre el motor DNS y el cosmético. */
public final class FilterList {
    static final int MAX_REJECTED = 200;
    private static final String GLOBAL = "*";
    private static final Set<String> ACTIONS = new HashSet<>(Arrays.asList(
            "hide", "swipe", "scroll", "click", "back", "mute", "fade"));

    private final DnsRules mDns = new DnsRules();
    private final Map<String, List<CosmeticRule>> mCosmetic = new LinkedHashMap<>();
    private final ImportStats mStats = new ImportStats();
    private final List<String[]> mRejected = new ArrayList<>();
    private final Set<String> mExceptions = new HashSet<>();

    private FilterList() {
    }

    public static FilterList parse(BufferedReader r) throws IOException {
        FilterList f = new FilterList();
        String line;
        while ((line = r.readLine()) != null) {
            f.line(line);
        }
        f.finish();
        return f;
    }

    private void line(String raw) {
        String line = raw;
        if (!line.isEmpty() && line.charAt(0) == '﻿') {
            line = line.substring(1);
        }
        line = line.trim();
        if (line.isEmpty()) {
            return;
        }
        if (line.startsWith("!") || line.startsWith("[")
                || (line.startsWith("#") && !line.startsWith("##") && !line.startsWith("#@#")
                && !line.startsWith("#?#") && !line.startsWith("#$#") && !line.startsWith("#%#"))) {
            mStats.comments++;
            return;
        }
        int sep = -1;
        String sepText = null;
        for (String s : new String[]{"#@#", "#?#", "#$#", "#%#", "##"}) {
            int i = line.indexOf(s);
            if (i >= 0 && (sep < 0 || i < sep)) {
                sep = i;
                sepText = s;
            }
        }
        if (sep < 0) {
            if (line.contains("$$")) {
                reject(line, "filtrado HTML no soportado");
                return;
            }
            Outcome o = DnsLine.apply(line, mDns);
            if (!o.ok() && o.mine()) {
                reject(line, o.reason());
            }
            return;
        }
        String body = line.substring(sep + sepText.length());
        if (sepText.equals("#%#") || body.startsWith("+js(")) {
            reject(line, "scriptlet no soportado");
            return;
        }
        if (sepText.equals("#$#")) {
            reject(line, "inyección CSS no soportada");
            return;
        }
        cosmetic(line, line.substring(0, sep), body, sepText.equals("#@#"));
    }

    private void cosmetic(String line, String header, String body, boolean exception) {
        // modificadores $… tras el cierre del selector
        String mods = null;
        int dollar = body.lastIndexOf('$');
        if (dollar > Math.max(body.lastIndexOf(']'), body.lastIndexOf(')'))
                && body.substring(dollar + 1).matches("[a-z]+=.*")) {
            mods = body.substring(dollar + 1);
            body = body.substring(0, dollar);
        }
        String action = null;
        String color = null;
        String app = null;
        if (mods != null) {
            for (String m : mods.split(",")) {
                int eq = m.indexOf('=');
                String k = eq > 0 ? m.substring(0, eq).trim() : m.trim();
                String v = eq > 0 ? m.substring(eq + 1).trim() : "";
                switch (k) {
                    case "action":
                        if (!ACTIONS.contains(v)) {
                            reject(line, "acción desconocida: " + v);
                            return;
                        }
                        action = v;
                        break;
                    case "color":
                        if (!v.equals("auto") && !v.matches("#[0-9a-fA-F]{6}")) {
                            reject(line, "color inválido: " + v);
                            return;
                        }
                        color = v;
                        break;
                    case "app":
                        app = DomainMap.toPackage(v);
                        if (app == null) {
                            reject(line, "app inválida: " + v);
                            return;
                        }
                        break;
                    default:
                        reject(line, "modificador no soportado: " + k);
                        return;
                }
            }
        }
        // destinos
        List<String> targets = new ArrayList<>();
        Set<String> excluded = new HashSet<>();
        String h = header.trim();
        if (h.startsWith("||")) {
            h = h.substring(2);
        }
        if (!h.isEmpty()) {
            for (String part : h.split(",")) {
                String t = part.trim();
                if (t.isEmpty()) {
                    continue;
                }
                boolean neg = t.startsWith("~");
                if (neg) {
                    t = t.substring(1);
                }
                if (t.equals(GLOBAL)) {
                    targets.add(GLOBAL);
                    continue;
                }
                String pkg = DomainMap.toPackage(t);
                if (pkg == null) {
                    reject(line, "dominio sin app conocida");
                    return;
                }
                if (neg) {
                    excluded.add(pkg);
                } else {
                    targets.add(pkg);
                }
            }
        }
        if (targets.isEmpty()) {
            targets.add(app != null ? app : GLOBAL);
        }
        String selText = body.trim();
        if (exception) {
            for (String t : targets) {
                mExceptions.add(t + "##" + selText);
            }
            return;
        }
        Selector sel;
        try {
            sel = SelectorParser.parse(selText);
        } catch (SelectorException e) {
            reject(line, e.getMessage());
            return;
        }
        if (!sel.hasCondition()) {
            reject(line, "selector sin condiciones");
            return;
        }
        String finalAction = action != null ? action : sel.action != null ? sel.action : "hide";
        Set<String> ex = excluded.isEmpty() ? Collections.<String>emptySet() : excluded;
        for (String t : targets) {
            List<CosmeticRule> list = mCosmetic.get(t);
            if (list == null) {
                list = new ArrayList<>();
                mCosmetic.put(t, list);
            }
            list.add(new CosmeticRule(t, ex, sel, finalAction, color, app, line));
        }
    }

    private void reject(String line, String reason) {
        mStats.rejected++;
        if (mRejected.size() < MAX_REJECTED) {
            mRejected.add(new String[]{line, reason});
        }
    }

    private void finish() {
        Set<String> raws = new LinkedHashSet<>();
        Set<String> webRaws = new HashSet<>();
        for (Map.Entry<String, List<CosmeticRule>> e : mCosmetic.entrySet()) {
            List<CosmeticRule> kept = new ArrayList<>();
            for (CosmeticRule c : e.getValue()) {
                String key = e.getKey() + "##" + selectorText(c.raw);
                if (mExceptions.contains(key)) {
                    continue;
                }
                kept.add(c);
                raws.add(c.raw);
                if (c.selector.web) {
                    webRaws.add(c.raw);
                }
            }
            e.setValue(kept);
        }
        mStats.cosmetic = raws.size();
        mStats.cosmeticWeb = webRaws.size();
        mStats.dnsBlock = mDns.blocks();
        mStats.dnsAllow = mDns.allows();
        mStats.dnsRewrite = mDns.rewrites();
    }

    private static String selectorText(String raw) {
        int i = raw.indexOf("##");
        String body = raw.substring(i + 2);
        int dollar = body.lastIndexOf('$');
        if (dollar > Math.max(body.lastIndexOf(']'), body.lastIndexOf(')'))
                && body.substring(dollar + 1).matches("[a-z]+=.*")) {
            body = body.substring(0, dollar);
        }
        return body.trim();
    }

    public DnsRules dns() {
        return mDns;
    }

    public List<CosmeticRule> forPackage(String pkg) {
        List<CosmeticRule> out = new ArrayList<>();
        List<CosmeticRule> own = mCosmetic.get(pkg);
        if (own != null) {
            out.addAll(own);
        }
        List<CosmeticRule> global = mCosmetic.get(GLOBAL);
        if (global != null) {
            for (CosmeticRule c : global) {
                if (!c.excluded.contains(pkg)) {
                    out.add(c);
                }
            }
        }
        return out;
    }

    public Set<String> packages() {
        Set<String> out = new LinkedHashSet<>();
        for (Map.Entry<String, List<CosmeticRule>> e : mCosmetic.entrySet()) {
            if (!e.getKey().equals(GLOBAL) && !e.getValue().isEmpty()) {
                out.add(e.getKey());
            }
        }
        return out;
    }

    public ImportStats stats() {
        return mStats;
    }

    public List<String[]> rejected() {
        return mRejected;
    }
}
