package com.vindroid.skipads;

import android.view.accessibility.AccessibilityNodeInfo;

class LabelFinder {
    static AccessibilityNodeInfo find(AccessibilityNodeInfo root, CustomRule rule,
                                      String defaultMode) {
        android.graphics.Rect screen = new android.graphics.Rect();
        root.getBoundsInScreen(screen);
        if (rule.isCosmetic()) {
            java.util.List<com.vindroid.skipads.filter.NodeView> hits = findCosmetic(root, rule, screen, false);
            return hits.isEmpty() ? null : ((AccessibilityNodeView) hits.get(0)).info();
        }
        if (screen.width() <= 0 || screen.height() <= 0 || rule.getKeyword().isEmpty()) {
            return null;
        }
        String mode = rule.text("match", defaultMode);
        AccessibilityNodeInfo hit = null;
        if (!mode.equals("regex") && !rule.text("field", "any").equals("id")) {
            for (AccessibilityNodeInfo node
                    : root.findAccessibilityNodeInfosByText(rule.getKeyword())) {
                if (node.isVisibleToUser()
                        && NodeMatcher.matches(node, rule, screen, defaultMode)) {
                    hit = node;
                    break;
                }
            }
        } else {
            hit = walk(root, rule, screen, defaultMode, new int[]{0});
        }
        if (hit == null) {
            return null;
        }
        String unless = rule.text("unless", "");
        if (!unless.isEmpty()) {
            for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(unless)) {
                if (node.isVisibleToUser()
                        && (NodeMatcher.test(node.getText(), unless, "contains")
                        || NodeMatcher.test(node.getContentDescription(), unless, "contains"))) {
                    return null;
                }
            }
        }
        return hit;
    }

    /** Nodos objetivo de una regla cosmética (atajo por id cuando el selector es solo [id=…]). */
    static java.util.List<com.vindroid.skipads.filter.NodeView> findCosmetic(
            AccessibilityNodeInfo root, CustomRule rule, android.graphics.Rect screen, boolean areaGuard) {
        com.vindroid.skipads.filter.Selector sel = rule.cosmetic().selector;
        int[] scr = {screen.left, screen.top, screen.right, screen.bottom};
        String id = onlyId(sel);
        if (id != null) {
            String full = id.contains(":id/") ? id : root.getPackageName() + ":id/" + id;
            java.util.List<com.vindroid.skipads.filter.NodeView> out = new java.util.ArrayList<>();
            for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByViewId(full)) {
                if (n.isVisibleToUser()) {
                    out.add(new AccessibilityNodeView(n));
                }
            }
            return out;
        }
        return com.vindroid.skipads.filter.SelectorMatcher.find(
                new AccessibilityNodeView(root), sel, scr, areaGuard);
    }

    private static String onlyId(com.vindroid.skipads.filter.Selector sel) {
        if (sel.steps.size() != 1 || sel.upward != 0 || sel.upwardTo != null) {
            return null;
        }
        com.vindroid.skipads.filter.Step st = sel.steps.get(0);
        if (st.type != null || st.clickable || st.attrs.size() != 1 || !st.has.isEmpty()
                || !st.not.isEmpty() || !st.hasText.isEmpty()) {
            return null;
        }
        com.vindroid.skipads.filter.AttrCond c = st.attrs.get(0);
        return c.field == com.vindroid.skipads.filter.AttrCond.Field.ID
                && c.op == com.vindroid.skipads.filter.AttrCond.Op.EQ ? c.value : null;
    }

    private static AccessibilityNodeInfo walk(AccessibilityNodeInfo node, CustomRule rule,
                                              android.graphics.Rect screen, String mode,
                                              int[] count) {
        if (node == null || count[0]++ > 4000) {
            return null;
        }
        if (node.isVisibleToUser() && NodeMatcher.matches(node, rule, screen, mode)) {
            return node;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = walk(node.getChild(i), rule, screen, mode, count);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    static boolean isVisible(AccessibilityNodeInfo root, String keyword) {
        for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(keyword)) {
            if (node.isVisibleToUser()
                    && (matches(node.getText(), keyword)
                    || matches(node.getContentDescription(), keyword))) {
                return true;
            }
        }
        return false;
    }

    static String hidden(AccessibilityNodeInfo root, String keyword) {
        for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(keyword)) {
            if (!node.isVisibleToUser()
                    && (matches(node.getText(), keyword)
                    || matches(node.getContentDescription(), keyword))) {
                android.graphics.Rect r = new android.graphics.Rect();
                node.getBoundsInScreen(r);
                return r.toShortString();
            }
        }
        return null;
    }

    private static boolean matches(CharSequence value, String keyword) {
        return value != null && value.toString().trim().equalsIgnoreCase(keyword);
    }
}
