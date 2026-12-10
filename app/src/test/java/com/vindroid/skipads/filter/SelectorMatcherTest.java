package com.vindroid.skipads.filter;

import static org.junit.Assert.*;

import java.util.Collections;
import java.util.List;

import org.junit.Before;
import org.junit.Test;

public class SelectorMatcherTest {
    private static final int[] SCREEN = {0, 0, 1080, 2400};
    private FakeNode root;
    private FakeNode list;
    private FakeNode card1;
    private FakeNode card2;
    private FakeNode label;
    private FakeNode button;

    private static Selector p(String s) {
        try {
            return SelectorParser.parse(s);
        } catch (SelectorException e) {
            throw new AssertionError(e.getMessage());
        }
    }

    @Before
    public void tree() {
        root = new FakeNode("android.widget.FrameLayout").at(0, 0, 1080, 2400);
        list = new FakeNode("androidx.recyclerview.widget.RecyclerView").at(0, 200, 1080, 2400);
        card1 = new FakeNode("android.widget.FrameLayout").at(0, 200, 1080, 900);
        card2 = new FakeNode("android.widget.FrameLayout").at(0, 900, 1080, 1600);
        card2.clickable = true;
        FakeNode t1 = new FakeNode("android.widget.TextView").at(0, 200, 500, 260);
        t1.text = "Hola";
        card1.add(t1);
        label = new FakeNode("android.widget.TextView").at(0, 900, 300, 950);
        label.text = "Patrocinado";
        button = new FakeNode("android.widget.Button").at(0, 1500, 400, 1600);
        button.desc = "Más información";
        button.clickable = true;
        card2.add(label).add(button);
        list.add(card1).add(card2);
        root.add(list);
    }

    @Test
    public void hasReturnsClosestAncestorOnly() {
        List<NodeView> r = SelectorMatcher.find(root, p("node:has([link*=\"Patrocinado\"])"), SCREEN, false);
        assertEquals(1, r.size());
        assertSame(card2, r.get(0));
    }

    @Test
    public void areaGuardDropsHugeTargets() {
        card2.at(0, 0, 1080, 1700); // ~70 %
        Selector s = p("node:has([link*=\"Patrocinado\"])");
        assertTrue(SelectorMatcher.find(root, s, SCREEN, true).isEmpty());
        assertEquals(1, SelectorMatcher.find(root, s, SCREEN, false).size());
    }

    @Test
    public void upwardByCount() {
        assertSame(card2, SelectorMatcher.find(root, p("[text=\"Patrocinado\"]:upward(1)"), SCREEN, false).get(0));
    }

    @Test
    public void upwardBySelector() {
        assertSame(card2, SelectorMatcher.find(root, p("[text=\"Patrocinado\"]:upward(FrameLayout)"), SCREEN, false).get(0));
    }

    @Test
    public void childCombinator() {
        assertSame(label, SelectorMatcher.find(root, p("FrameLayout > [text=\"Patrocinado\"]"), SCREEN, false).get(0));
        assertTrue(SelectorMatcher.find(root, p("RecyclerView > [text=\"Patrocinado\"]"), SCREEN, false).isEmpty());
    }

    @Test
    public void descendantCombinator() {
        assertSame(label, SelectorMatcher.find(root, p("RecyclerView [text=\"Patrocinado\"]"), SCREEN, false).get(0));
    }

    @Test
    public void linkSearchesExtras() {
        button.extras = Collections.singletonList("https://promo.example/x");
        assertSame(button, SelectorMatcher.find(root, p("[link*=\"promo\"]"), SCREEN, false).get(0));
    }

    @Test
    public void notExcludes() {
        List<NodeView> r = SelectorMatcher.find(root, p("TextView:not([text=\"Patrocinado\"])"), SCREEN, false);
        assertFalse(r.contains(label));
        assertEquals(1, r.size());
    }

    @Test
    public void hasTextOnSubtree() {
        assertSame(card2, SelectorMatcher.find(root, p("FrameLayout:has-text(/patrocinado/i)"), SCREEN, false).get(0));
    }

    @Test
    public void idEqualsShortName() {
        label.id = "com.instagram.android:id/sponsored_label";
        assertSame(label, SelectorMatcher.find(root, p("[id=\"sponsored_label\"]"), SCREEN, false).get(0));
    }

    @Test
    public void invisibleNotReturned() {
        label.visible = false;
        assertTrue(SelectorMatcher.find(root, p("[text=\"Patrocinado\"]"), SCREEN, false).isEmpty());
    }

    @Test
    public void clickTargetClimbs() {
        assertSame(card2, SelectorMatcher.clickTarget(label));
        FakeNode deep = new FakeNode("x");
        FakeNode top = deep;
        for (int i = 0; i < 10; i++) {
            FakeNode p = new FakeNode("x");
            p.add(top);
            top = p;
        }
        assertNull(SelectorMatcher.clickTarget(deep));
    }

    @Test
    public void visitBudget() {
        FakeNode big = new FakeNode("x").at(0, 0, 1080, 2400);
        for (int i = 0; i < 5000; i++) {
            big.add(new FakeNode("y"));
        }
        FakeNode.visits = 0;
        SelectorMatcher.find(big, p("[text=\"nunca\"]"), SCREEN, false);
        assertTrue("visitas " + FakeNode.visits, FakeNode.visits <= 2000);
    }
}
