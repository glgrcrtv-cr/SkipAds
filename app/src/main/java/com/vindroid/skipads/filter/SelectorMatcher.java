package com.vindroid.skipads.filter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Busca en el árbol los nodos objetivo de un selector. */
public final class SelectorMatcher {
    static final int MAX_DEPTH = 40;
    static final int MAX_NODES = 2000;
    static final int HAS_DEPTH = 12;
    static final int CLICK_LEVELS = 8;
    static final int MAX_AREA_PERCENT = 60;

    private int mBudget = MAX_NODES;

    private SelectorMatcher() {
    }

    public static List<NodeView> find(NodeView root, Selector s, int[] screen, boolean areaGuard) {
        SelectorMatcher m = new SelectorMatcher();
        List<NodeView> hits = new ArrayList<>();
        if (root != null) {
            m.walk(root, s, 0, hits);
        }
        // solo el más interno: se descartan los que son ancestros de otro acierto
        List<NodeView> inner = new ArrayList<>();
        for (NodeView n : hits) {
            boolean ancestorOfOther = false;
            for (NodeView o : hits) {
                if (!o.equals(n) && isAncestor(n, o)) {
                    ancestorOfOther = true;
                    break;
                }
            }
            if (!ancestorOfOther) {
                inner.add(n);
            }
        }
        List<NodeView> out = new ArrayList<>();
        Map<NodeView, Boolean> seen = new HashMap<>();
        long screenArea = (long) (screen[2] - screen[0]) * (screen[3] - screen[1]);
        for (NodeView n : inner) {
            NodeView t = m.retarget(n, s);
            if (t == null || seen.containsKey(t)) {
                continue;
            }
            if (areaGuard && screenArea > 0) {
                int[] b = t.bounds();
                long area = (long) Math.max(0, b[2] - b[0]) * Math.max(0, b[3] - b[1]);
                if (area * 100 > screenArea * MAX_AREA_PERCENT) {
                    continue;
                }
            }
            seen.put(t, Boolean.TRUE);
            out.add(t);
        }
        return out;
    }

    /** El propio nodo o el primer ancestro clicable (máx. 8 niveles); null si no hay. */
    public static NodeView clickTarget(NodeView n) {
        NodeView c = n;
        for (int i = 0; i <= CLICK_LEVELS && c != null; i++) {
            if (c.clickable()) {
                return c;
            }
            c = c.parent();
        }
        return null;
    }

    private void walk(NodeView n, Selector s, int depth, List<NodeView> hits) {
        if (n.visible() && matches(n, s)) {
            hits.add(n);
        }
        if (depth >= MAX_DEPTH) {
            return;
        }
        int count = n.childCount();
        for (int i = 0; i < count && mBudget > 0; i++) {
            mBudget--;
            NodeView c = n.child(i);
            if (c != null) {
                walk(c, s, depth + 1, hits);
            }
        }
    }

    private NodeView retarget(NodeView n, Selector s) {
        if (s.upward > 0) {
            NodeView t = n;
            for (int i = 0; i < s.upward && t != null; i++) {
                t = t.parent();
            }
            return t;
        }
        if (s.upwardTo != null) {
            NodeView t = n.parent();
            for (int i = 0; i < MAX_DEPTH && t != null; i++) {
                if (matches(t, s.upwardTo)) {
                    return t;
                }
                t = t.parent();
            }
            return null;
        }
        return n;
    }

    /** ¿El nodo cumple el selector (último paso + cadena hacia arriba)? */
    private boolean matches(NodeView n, Selector s) {
        return chain(n, s, s.steps.size() - 1);
    }

    private boolean chain(NodeView n, Selector s, int idx) {
        Step st = s.steps.get(idx);
        if (!step(n, st)) {
            return false;
        }
        if (idx == 0) {
            return true;
        }
        NodeView p = n.parent();
        if (st.combinator == '>') {
            return p != null && chain(p, s, idx - 1);
        }
        for (int i = 0; i < MAX_DEPTH && p != null; i++) {
            if (chain(p, s, idx - 1)) {
                return true;
            }
            p = p.parent();
        }
        return false;
    }

    private boolean step(NodeView n, Step st) {
        if (st.type != null && (n.cls() == null || !n.cls().contains(st.type))) {
            return false;
        }
        if (st.clickable && !n.clickable()) {
            return false;
        }
        for (AttrCond c : st.attrs) {
            if (!attr(n, c)) {
                return false;
            }
        }
        for (AttrCond c : st.hasText) {
            if (!subtreeHasText(n, c, 0)) {
                return false;
            }
        }
        for (Selector h : st.has) {
            if (!hasDescendant(n, h, 0)) {
                return false;
            }
        }
        for (Selector x : st.not) {
            if (matches(n, x)) {
                return false;
            }
        }
        return true;
    }

    private boolean hasDescendant(NodeView n, Selector s, int depth) {
        if (depth >= HAS_DEPTH) {
            return false;
        }
        int count = n.childCount();
        for (int i = 0; i < count && mBudget > 0; i++) {
            mBudget--;
            NodeView c = n.child(i);
            if (c == null) {
                continue;
            }
            if (matches(c, s) || hasDescendant(c, s, depth + 1)) {
                return true;
            }
        }
        return false;
    }

    private boolean subtreeHasText(NodeView n, AttrCond c, int depth) {
        if (attr(n, c)) {
            return true;
        }
        if (depth >= HAS_DEPTH) {
            return false;
        }
        int count = n.childCount();
        for (int i = 0; i < count && mBudget > 0; i++) {
            mBudget--;
            NodeView ch = n.child(i);
            if (ch != null && subtreeHasText(ch, c, depth + 1)) {
                return true;
            }
        }
        return false;
    }

    static boolean attr(NodeView n, AttrCond c) {
        switch (c.field) {
            case CLICKABLE:
                return n.clickable();
            case SCROLLABLE:
                return n.scrollable();
            case TEXT:
                return test(n.text(), c);
            case DESC:
                return test(n.desc(), c);
            case CLS:
                return test(n.cls(), c);
            case ID:
                return testId(n.id(), c);
            case LINK:
                if (test(n.text(), c) || test(n.desc(), c) || testId(n.id(), c)) {
                    return true;
                }
                List<String> extras = n.extras();
                if (extras != null) {
                    for (String e : extras) {
                        if (test(e, c)) {
                            return true;
                        }
                    }
                }
                return false;
            default:
                return false;
        }
    }

    private static boolean testId(String id, AttrCond c) {
        if (id == null) {
            return false;
        }
        if (c.op == AttrCond.Op.EQ) {
            int slash = id.lastIndexOf('/');
            return id.equalsIgnoreCase(c.value)
                    || (slash >= 0 && id.substring(slash + 1).equalsIgnoreCase(c.value));
        }
        return test(id, c);
    }

    private static boolean test(String value, AttrCond c) {
        if (value == null) {
            return false;
        }
        String v = value.trim();
        if (c.op == AttrCond.Op.REGEX) {
            return c.regex.matcher(v).find();
        }
        if (c.op == AttrCond.Op.PRESENT) {
            return !v.isEmpty();
        }
        String lv = v.toLowerCase(Locale.ROOT);
        String k = c.value.toLowerCase(Locale.ROOT);
        switch (c.op) {
            case CONTAINS:
                return lv.contains(k);
            case STARTS:
                return lv.startsWith(k);
            case ENDS:
                return lv.endsWith(k);
            default:
                return lv.equals(k);
        }
    }

    private static boolean isAncestor(NodeView a, NodeView b) {
        NodeView p = b.parent();
        for (int i = 0; i < MAX_DEPTH + 5 && p != null; i++) {
            if (p.equals(a)) {
                return true;
            }
            p = p.parent();
        }
        return false;
    }
}
