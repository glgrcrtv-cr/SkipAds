package com.vindroid.skipads.filter;

import static org.junit.Assert.*;

import java.util.regex.Pattern;

import org.junit.Test;

public class SelectorParserTest {
    private static Selector p(String s) {
        try {
            return SelectorParser.parse(s);
        } catch (SelectorException e) {
            throw new AssertionError(s + " -> " + e.getMessage());
        }
    }

    private static String reason(String s) {
        try {
            SelectorParser.parse(s);
            fail("debía rechazar: " + s);
            return null;
        } catch (SelectorException e) {
            return e.getMessage();
        }
    }

    @Test
    public void userExampleTranslatesHrefToLink() {
        Selector s = p("div[role=\" \"]:has(a[href*=\"/ /\"])");
        assertTrue(s.web);
        assertEquals(1, s.steps.size());
        Step st = s.steps.get(0);
        assertNull(st.type);
        assertTrue(st.attrs.isEmpty());
        assertEquals(1, st.has.size());
        Step inner = st.has.get(0).steps.get(0);
        assertTrue(inner.clickable);
        AttrCond c = inner.attrs.get(0);
        assertEquals(AttrCond.Field.LINK, c.field);
        assertEquals(AttrCond.Op.CONTAINS, c.op);
        assertEquals("/ /", c.value);
        assertTrue(s.hasCondition());
    }

    @Test
    public void blankRoleOnlyHasNoCondition() {
        assertFalse(p("div[role=\" \"]").hasCondition());
    }

    @Test
    public void nativeLinkIsNotWeb() {
        Selector s = p("node:has([link*=\"Patrocinado\"])");
        assertFalse(s.web);
        assertTrue(s.hasCondition());
    }

    @Test
    public void regexWithFlagAndAction() {
        Selector s = p("[text~=/^(Omitir|Skip)$/i]:click()");
        AttrCond c = s.steps.get(0).attrs.get(0);
        assertEquals(AttrCond.Op.REGEX, c.op);
        assertTrue((c.regex.flags() & Pattern.CASE_INSENSITIVE) != 0);
        assertTrue(c.regex.matcher("skip").find());
        assertEquals("click", s.action);
    }

    @Test
    public void nativeTypeAndStarts() {
        Step st = p("Button[desc^=\"Publicidad\"]").steps.get(0);
        assertEquals("Button", st.type);
        assertEquals(AttrCond.Field.DESC, st.attrs.get(0).field);
        assertEquals(AttrCond.Op.STARTS, st.attrs.get(0).op);
    }

    @Test
    public void classMeansIdOnWebAndClassNameOnNative() {
        assertEquals(AttrCond.Field.ID, p("div[class*=\"sponsored\"]").steps.get(0).attrs.get(0).field);
        assertEquals(AttrCond.Field.CLS, p("node[class*=\"Frame\"]").steps.get(0).attrs.get(0).field);
    }

    @Test
    public void childCombinator() {
        Selector s = p("FrameLayout > [text=\"Anuncio\"]");
        assertEquals(2, s.steps.size());
        assertEquals('>', s.steps.get(1).combinator);
        assertEquals(0, s.steps.get(0).combinator);
    }

    @Test
    public void descendantCombinator() {
        assertEquals(' ', p("FrameLayout [text=\"Anuncio\"]").steps.get(1).combinator);
    }

    @Test
    public void upward() {
        assertEquals(3, p("[text=\"Patrocinado\"]:upward(3)").upward);
        assertNotNull(p("[text=\"Patrocinado\"]:upward(FrameLayout)").upwardTo);
    }

    @Test
    public void hasTextAndNot() {
        Step st = p("node:has-text(/promo/i):not([id*=menu])").steps.get(0);
        assertEquals(1, st.hasText.size());
        assertEquals(AttrCond.Op.REGEX, st.hasText.get(0).op);
        assertEquals(1, st.not.size());
    }

    @Test
    public void rejections() {
        assertTrue(reason("a + b").contains("combinador no soportado"));
        assertTrue(reason("div:nth-child(2)").contains("pseudo no soportado: nth-child"));
        assertTrue(reason("div:has(a").contains("paréntesis sin cerrar"));
        assertTrue(reason("[text=\"x]").contains("comillas sin cerrar"));
        assertTrue(reason("[text~=/(/]").contains("regex inválida"));
        assertTrue(reason("[text=/ad/z]").contains("bandera regex no soportada"));
    }
}
