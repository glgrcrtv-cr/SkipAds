package com.vindroid.skipads.filter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Nodo de prueba para el matcher. */
final class FakeNode implements NodeView {
    static int visits;
    static int parentCalls;

    String cls = "android.view.View";
    String text;
    String desc;
    String id;
    List<String> extras = Collections.emptyList();
    boolean clickable;
    boolean scrollable;
    boolean visible = true;
    int[] bounds = {0, 0, 100, 100};
    final List<FakeNode> children = new ArrayList<>();
    FakeNode parent;

    FakeNode(String cls) {
        this.cls = cls;
    }

    FakeNode add(FakeNode c) {
        c.parent = this;
        children.add(c);
        return this;
    }

    FakeNode at(int l, int t, int r, int b) {
        bounds = new int[]{l, t, r, b};
        return this;
    }

    public String cls() { return cls; }
    public String text() { return text; }
    public String desc() { return desc; }
    public String id() { return id; }
    public List<String> extras() { return extras; }
    public boolean clickable() { return clickable; }
    public boolean scrollable() { return scrollable; }
    public boolean visible() { return visible; }
    public int childCount() { return children.size(); }
    public NodeView child(int i) { visits++; return children.get(i); }
    public NodeView parent() { parentCalls++; return parent; }
    public int[] bounds() { return bounds; }
}
