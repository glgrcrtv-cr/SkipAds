package com.vindroid.skipads;

import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.view.accessibility.AccessibilityNodeInfo;

import com.vindroid.skipads.filter.NodeView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Adaptador de AccessibilityNodeInfo al NodeView del motor cosmético. */
final class AccessibilityNodeView implements NodeView {
    private final AccessibilityNodeInfo mNode;

    AccessibilityNodeView(AccessibilityNodeInfo node) {
        mNode = node;
    }

    AccessibilityNodeInfo info() {
        return mNode;
    }

    private static String str(CharSequence c) {
        return c == null ? null : c.toString();
    }

    @Override
    public String cls() {
        return str(mNode.getClassName());
    }

    @Override
    public String text() {
        return str(mNode.getText());
    }

    @Override
    public String desc() {
        return str(mNode.getContentDescription());
    }

    @Override
    public String id() {
        return mNode.getViewIdResourceName();
    }

    @Override
    public List<String> extras() {
        List<String> out = new ArrayList<>(4);
        add(out, mNode.getHintText());
        add(out, mNode.getTooltipText());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            add(out, mNode.getStateDescription());
        }
        Bundle extras = mNode.getExtras();
        if (extras != null && !extras.isEmpty()) {
            for (String key : extras.keySet()) {
                Object v = extras.get(key);
                if (v instanceof CharSequence) {
                    add(out, (CharSequence) v);
                }
            }
        }
        return out.isEmpty() ? Collections.<String>emptyList() : out;
    }

    private static void add(List<String> out, CharSequence c) {
        if (c != null && c.length() > 0) {
            out.add(c.toString());
        }
    }

    @Override
    public boolean clickable() {
        return mNode.isClickable();
    }

    @Override
    public boolean scrollable() {
        return mNode.isScrollable();
    }

    @Override
    public boolean visible() {
        return mNode.isVisibleToUser();
    }

    @Override
    public int childCount() {
        return mNode.getChildCount();
    }

    @Override
    public NodeView child(int i) {
        AccessibilityNodeInfo c = mNode.getChild(i);
        return c == null ? null : new AccessibilityNodeView(c);
    }

    @Override
    public NodeView parent() {
        AccessibilityNodeInfo p = mNode.getParent();
        return p == null ? null : new AccessibilityNodeView(p);
    }

    @Override
    public int[] bounds() {
        Rect r = new Rect();
        mNode.getBoundsInScreen(r);
        return new int[]{r.left, r.top, r.right, r.bottom};
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof AccessibilityNodeView && mNode.equals(((AccessibilityNodeView) o).mNode);
    }

    @Override
    public int hashCode() {
        return mNode.hashCode();
    }
}
