package com.vindroid.skipads;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

class NodeMatcher {
    private static final Map<String, Pattern> sPatterns = new HashMap<>();

    static boolean matches(AccessibilityNodeInfo node, CustomRule rule, Rect screen,
                           String defaultMode) {
        String keyword = rule.getKeyword();
        String mode = rule.text("match", defaultMode);
        String field = rule.text("field", "any");
        boolean ok = false;
        if (field.equals("text") || field.equals("any")) {
            ok = test(node.getText(), keyword, mode);
        }
        if (!ok && (field.equals("desc") || field.equals("any"))) {
            ok = test(node.getContentDescription(), keyword, mode);
        }
        if (!ok && field.equals("id")) {
            ok = test(node.getViewIdResourceName(), keyword, mode);
        }
        if (!ok) {
            return false;
        }
        String cls = rule.text("node", "");
        if (!cls.isEmpty() && (node.getClassName() == null
                || !node.getClassName().toString().contains(cls))) {
            return false;
        }
        if (rule.flag("clickable") && !node.isClickable()) {
            return false;
        }
        String inside = rule.text("inside", "");
        if (!inside.isEmpty()) {
            String insideMode = rule.text("inside_match", "starts");
            boolean found = false;
            AccessibilityNodeInfo parent = node.getParent();
            for (int i = 0; i < 14 && parent != null && !found; i++) {
                found = test(parent.getContentDescription(), inside, insideMode)
                        || test(parent.getText(), inside, insideMode);
                parent = parent.getParent();
            }
            if (!found) {
                return false;
            }
        }
        Rect r = new Rect();
        node.getBoundsInScreen(r);
        int cx = (r.centerX() - screen.left) * 100 / screen.width();
        int cy = (r.centerY() - screen.top) * 100 / screen.height();
        return cx >= rule.param("x_min", 0) && cx <= rule.param("x_max", 100)
                && cy >= rule.param("y_min", 0) && cy <= rule.param("y_max", 100);
    }

    static boolean test(CharSequence value, String keyword, String mode) {
        if (value == null || keyword == null) {
            return false;
        }
        String v = value.toString().trim();
        String k = keyword;
        switch (mode) {
            case "regex":
                Pattern pattern = sPatterns.get(k);
                if (pattern == null) {
                    try {
                        pattern = Pattern.compile(k, Pattern.CASE_INSENSITIVE);
                    } catch (PatternSyntaxException e) {
                        return false;
                    }
                    sPatterns.put(k, pattern);
                }
                return pattern.matcher(v).find();
            case "contains":
                return v.toLowerCase(Locale.ROOT).contains(k.toLowerCase(Locale.ROOT));
            case "starts":
                return v.toLowerCase(Locale.ROOT).startsWith(k.toLowerCase(Locale.ROOT));
            case "ends":
                return v.toLowerCase(Locale.ROOT).endsWith(k.toLowerCase(Locale.ROOT));
            default:
                return v.equalsIgnoreCase(k);
        }
    }
}
