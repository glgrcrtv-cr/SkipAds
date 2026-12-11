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

    private int mWalkBudget = MAX_NODES;
    /** Presupuesto de :has / :has-text, aparte del recorrido, por selector. */
    private int mHasBudget;
    private final Map<Selector, Map<NodeView, Boolean>> mHasMemo = new HashMap<>();

    private SelectorMatcher() {
    }

    public static List<NodeView> find(NodeView root, Selector s, int[] screen, boolean areaGuard) {
        return findAll(root, java.util.Collections.singletonList(s), screen, areaGuard).get(0);
    }

    /** Un solo recorrido del árbol para todos los selectores; resultado en el mismo orden. */
    public static List<List<NodeView>> findAll(NodeView root, List<Selector> sels, int[] screen,
                                               boolean areaGuard) {
        SelectorMatcher m = new SelectorMatcher();
        List<List<NodeView>> hits = new ArrayList<>(sels.size());
        for (int i = 0; i < sels.size(); i++) {
            hits.add(new ArrayList<NodeView>());
        }
        if (root != null && !sels.isEmpty()) {
            m.walk(root, sels, 0, hits);
        }
        List<List<NodeView>> out = new ArrayList<>(sels.size());
        for (int i = 0; i < sels.size(); i++) {
            Selector s = sels.get(i);
            List<NodeView> res = new ArrayList<>();
            Map<NodeView, Boolean> seen = new HashMap<>();
            for (NodeView n : hits.get(i)) {
                NodeView t = m.retarget(n, s);
                if (t == null || seen.containsKey(t)) {
                    continue;
                }
                if (areaGuard && !passesArea(t.bounds(), screen)) {
                    continue;
                }
                seen.put(t, Boolean.TRUE);
                res.add(t);
            }
            out.add(res);
        }
        return out;
    }

    /** Límites no vacíos y que no superen el 60 % de la pantalla. */
    public static boolean passesArea(int[] b, int[] screen) {
        long w = b[2] - b[0];
        long h = b[3] - b[1];
        if (w <= 0 || h <= 0) {
            return false;
        }
        long screenArea = (long) (screen[2] - screen[0]) * (screen[3] - screen[1]);
        return screenArea <= 0 || w * h * 100 <= screenArea * MAX_AREA_PERCENT;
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

    /**
     * Recorrido en postorden: un nodo solo cuenta si ningún descendiente acertó el mismo
     * selector (se queda el más interno sin subir por los padres).
     */
    private boolean[] walk(NodeView n, List<Selector> sels, int depth, List<List<NodeView>> hits) {
        int k = sels.size();
        boolean[] below = new boolean[k];
        if (depth < MAX_DEPTH) {
            int count = n.childCount();
            for (int i = 0; i < count && mWalkBudget > 0; i++) {
                mWalkBudget--;
                NodeView c = n.child(i);
                if (c != null) {
                    boolean[] sub = walk(c, sels, depth + 1, hits);
                    for (int j = 0; j < k; j++) {
                        below[j] |= sub[j];
                    }
                }
            }
        }
        if (n.visible()) {
            for (int j = 0; j < k; j++) {
                if (!below[j]) {
                    mHasBudget = MAX_NODES;
                    if (matches(n, sels.get(j))) {
                        hits.get(j).add(n);
                        below[j] = true;
                    }
                }
            }
        }
        return below;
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

    /** ¿Algún descendiente (máx. 12 niveles) cumple s? Memoizado por nodo. */
    private boolean hasDescendant(NodeView n, Selector s, int depth) {
        Map<NodeView, Boolean> memo = mHasMemo.get(s);
        if (memo == null) {
            memo = new HashMap<>();
            mHasMemo.put(s, memo);
        }
        Boolean known = memo.get(n);
        if (known != null) {
            return known;
        }
        boolean found = false;
        if (depth < HAS_DEPTH) {
            int count = n.childCount();
            for (int i = 0; i < count && mHasBudget > 0 && !found; i++) {
                mHasBudget--;
                NodeView c = n.child(i);
                if (c != null && (matches(c, s) || hasDescendant(c, s, depth + 1))) {
                    found = true;
                }
            }
        }
        memo.put(n, found);
        return found;
    }

    private boolean subtreeHasText(NodeView n, AttrCond c, int depth) {
        if (attr(n, c)) {
            return true;
        }
        if (depth >= HAS_DEPTH) {
            return false;
        }
        int count = n.childCount();
        for (int i = 0; i < count && mHasBudget > 0; i++) {
            mHasBudget--;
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
}
