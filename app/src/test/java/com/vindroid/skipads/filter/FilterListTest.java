package com.vindroid.skipads.filter;

import static org.junit.Assert.*;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.util.List;

import org.junit.Test;

public class FilterListTest {
    static FilterList fl(String... lines) {
        try {
            return FilterList.parse(new BufferedReader(new StringReader(String.join("\n", lines))));
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static String firstReason(FilterList f) {
        return f.rejected().get(0)[1];
    }

    @Test
    public void userExampleGoesToInstagram() {
        FilterList f = fl("||instagram.com##div:has(a[href*=\"x\"])");
        List<CosmeticRule> r = f.forPackage("com.instagram.android");
        assertEquals(1, r.size());
        assertEquals("hide", r.get(0).action);
        assertEquals(1, f.stats().cosmeticWeb);
    }

    @Test
    public void actionModifierAndShortForm() {
        assertEquals("swipe", fl("com.facebook.katana##[text=\"Publicidad\"]$action=swipe")
                .forPackage("com.facebook.katana").get(0).action);
        assertEquals("click", fl("com.facebook.katana##[text=\"Publicidad\"]:click()")
                .forPackage("com.facebook.katana").get(0).action);
        assertEquals("back", fl("com.facebook.katana##[text=\"Publicidad\"]:click()$action=back")
                .forPackage("com.facebook.katana").get(0).action);
    }

    @Test
    public void globalAndNegation() {
        FilterList f = fl("*##[text=\"Anuncio\"]", "*,~com.whatsapp##[text=\"Promo\"]");
        List<CosmeticRule> w = f.forPackage("com.whatsapp");
        assertEquals(1, w.size());
        assertEquals("*##[text=\"Anuncio\"]", w.get(0).raw);
        assertEquals(2, f.forPackage("com.otra").size());
    }

    @Test
    public void multipleDomains() {
        FilterList f = fl("x.com,instagram.com##[text=\"Ad\"]");
        assertEquals(1, f.forPackage("com.twitter.android").size());
        assertEquals(1, f.forPackage("com.instagram.android").size());
    }

    @Test
    public void exceptionRemovesRule() {
        assertTrue(fl("com.x.app##[text=\"A\"]", "com.x.app#@#[text=\"A\"]").forPackage("com.x.app").isEmpty());
    }

    @Test
    public void unknownDomainRejected() {
        assertEquals("dominio sin app conocida", firstReason(fl("desconocido.org##[text=\"A\"]")));
    }

    @Test
    public void selectorWithoutConditionsRejected() {
        assertEquals("selector sin condiciones", firstReason(fl("##div[role=\" \"]")));
    }

    @Test
    public void unsupportedKinds() {
        assertEquals("scriptlet no soportado", firstReason(fl("example.com#%#//scriptlet('x')")));
        assertEquals("scriptlet no soportado", firstReason(fl("example.com##+js(x)")));
        assertEquals("filtrado HTML no soportado", firstReason(fl("example.com$$script")));
    }

    @Test
    public void colors() {
        assertEquals("#112233", fl("com.x.app##[text=\"A\"]$color=#112233").forPackage("com.x.app").get(0).color);
        assertEquals("auto", fl("com.x.app##[text=\"A\"]$color=auto").forPackage("com.x.app").get(0).color);
        assertEquals(1, fl("com.x.app##[text=\"A\"]$color=rojo").stats().rejected);
    }

    @Test
    public void mixedListStats() {
        FilterList f = fl("! comentario", "[Adblock Plus 2.0]", "||ads.com^", "com.x.app##[text=\"A\"]");
        assertEquals(2, f.stats().comments);
        assertEquals(1, f.stats().dnsBlock);
        assertEquals(1, f.stats().cosmetic);
        assertEquals(Verdict.Kind.NXDOMAIN, f.dns().decide("ads.com", 1, null).kind);
    }

    @Test
    public void packagesListed() {
        FilterList f = fl("com.x.app##[text=\"A\"]", "*##[text=\"B\"]");
        assertTrue(f.packages().contains("com.x.app"));
        assertFalse(f.packages().contains("*"));
    }

    @Test
    public void rejectedCappedAt200() {
        String[] lines = new String[300];
        for (int i = 0; i < 300; i++) {
            lines[i] = "||bad" + i + ".com/path^";
        }
        FilterList f = fl(lines);
        assertEquals(200, f.rejected().size());
        assertEquals(300, f.stats().rejected);
    }

    @Test
    public void malformedSelectorDoesNotStopImport() {
        FilterList f = fl("com.x.app##div:has(a", "||ok.com^");
        assertEquals(1, f.stats().rejected);
        assertEquals(1, f.stats().dnsBlock);
    }

    @Test
    public void summaryMentionsWeb() {
        String s = fl("||instagram.com##div:has(a[href*=\"x\"])").stats().summary();
        assertTrue(s, s.contains("1 web: puede no tener efecto en la app"));
    }

    @Test
    public void badfilterCancelsRule() {
        FilterList f = fl("||x.com^", "||x.com^$badfilter");
        assertEquals(Verdict.Kind.PASS, f.dns().decide("x.com", 1, null).kind);
        assertEquals(0, f.stats().rejected);
    }

    @Test
    public void exceptionCancelsExtendedSyntax() {
        assertTrue(fl("com.x.app#?#[text=\"A\"]", "com.x.app#@#[text=\"A\"]").forPackage("com.x.app").isEmpty());
    }

    @Test
    public void genericExceptionCancelsEverywhere() {
        assertTrue(fl("facebook.com##[text=\"A\"]", "#@#[text=\"A\"]").forPackage("com.facebook.katana").isEmpty());
    }
}
