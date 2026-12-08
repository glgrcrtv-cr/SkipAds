package com.vindroid.skipads;

import android.view.accessibility.AccessibilityNodeInfo;

class LabelFinder {
    static AccessibilityNodeInfo find(AccessibilityNodeInfo root, CustomRule rule,
                                      String defaultMode) {
        android.graphics.Rect screen = new android.graphics.Rect();
        root.getBoundsInScreen(screen);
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
