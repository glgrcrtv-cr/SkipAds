package com.vindroid.skipads.filter;

import static org.junit.Assert.*;

import org.junit.Test;

public class DnsLineTest {
    private static DnsRules rules(String... lines) {
        DnsRules d = new DnsRules();
        for (String l : lines) {
            DnsLine.apply(l, d);
        }
        return d;
    }

    private static Verdict.Kind a(DnsRules d, String name) {
        return d.decide(name, 1, null).kind;
    }

    @Test
    public void blockFormats() {
        for (String l : new String[]{"||ads.com^", "0.0.0.0 ads.com", "ads.com"}) {
            assertEquals(l, Verdict.Kind.NXDOMAIN, a(rules(l), "x.ads.com"));
        }
    }

    @Test
    public void exceptionWinsOverBlock() {
        DnsRules d = rules("@@||ok.ads.com^", "||ads.com^");
        assertEquals(Verdict.Kind.PASS, a(d, "ok.ads.com"));
        assertEquals(Verdict.Kind.PASS, a(d, "a.ok.ads.com"));
        assertEquals(Verdict.Kind.NXDOMAIN, a(d, "b.ads.com"));
    }

    @Test
    public void importantWinsOverException() {
        assertEquals(Verdict.Kind.NXDOMAIN, a(rules("||ads.com^$important", "@@||ads.com^"), "ads.com"));
    }

    @Test
    public void rewriteA() {
        DnsRules d = rules("||t.com^$dnsrewrite=1.2.3.4");
        Verdict v = d.decide("t.com", 1, null);
        assertEquals(Verdict.Kind.ANSWER, v.kind);
        assertArrayEquals(new byte[]{1, 2, 3, 4}, v.addr);
        assertEquals(Verdict.Kind.EMPTY, d.decide("t.com", 28, null).kind);
    }

    @Test
    public void hostsWithRealIpIsRewrite() {
        Verdict v = rules("1.2.3.4 t.com").decide("t.com", 1, null);
        assertEquals(Verdict.Kind.ANSWER, v.kind);
        assertArrayEquals(new byte[]{1, 2, 3, 4}, v.addr);
    }

    @Test
    public void rewriteCname() {
        Verdict v = rules("||t.com^$dnsrewrite=NOERROR;CNAME;safe.tld").decide("t.com", 1, null);
        assertEquals(Verdict.Kind.RESOLVE_HOST, v.kind);
        assertEquals("safe.tld", v.host);
    }

    @Test
    public void rewriteRcode() {
        Verdict v = rules("||t.com^$dnsrewrite=REFUSED").decide("t.com", 1, null);
        assertEquals(Verdict.Kind.RCODE, v.kind);
        assertEquals(5, v.rcode);
    }

    @Test
    public void pathRuleRejectedNotDegraded() {
        DnsRules d = new DnsRules();
        Outcome o = DnsLine.apply("||facebook.com/ads^", d);
        assertFalse(o.ok());
        assertTrue(o.reason().contains("ruta"));
        assertEquals(Verdict.Kind.PASS, a(d, "facebook.com"));
    }

    @Test
    public void unknownModifierRejected() {
        Outcome o = DnsLine.apply("||x.com^$third-party", new DnsRules());
        assertEquals("modificador no soportado: third-party", o.reason());
    }

    @Test
    public void normalizesDomains() {
        assertEquals(Verdict.Kind.NXDOMAIN, a(rules("ADS.COM."), "ads.com"));
        assertEquals(Verdict.Kind.NXDOMAIN, a(rules("*.ads.com"), "x.ads.com"));
        assertFalse(DnsLine.apply("*ads*.com", new DnsRules()).ok());
    }

    @Test
    public void bomCrlfAndTrailingComment() {
        assertEquals(Verdict.Kind.NXDOMAIN, a(rules("﻿||bom.com^\r"), "bom.com"));
        assertEquals(Verdict.Kind.NXDOMAIN, a(rules("ads.com # nota"), "ads.com"));
    }

    @Test
    public void cosmeticIsNotMine() {
        assertFalse(DnsLine.apply("example.com##.ad", new DnsRules()).mine());
    }
}
