package com.vindroid.skipads.filter;

import static org.junit.Assert.*;

import org.junit.Test;

public class DnsRulesTest {
    @Test
    public void bigListLoadsFast() {
        long t0 = System.currentTimeMillis();
        DnsRules d = new DnsRules();
        for (int i = 0; i < 100000; i++) {
            DnsLine.apply("||d" + i + ".com^", d);
        }
        for (int i = 0; i < 1000; i++) {
            DnsLine.apply("@@||ok" + i + ".d" + i + ".com^", d);
        }
        long ms = System.currentTimeMillis() - t0;
        assertEquals(100000, d.blocks());
        assertTrue("tardó " + ms + " ms", ms < 2000);
    }

    @Test
    public void appRuleOnlyForThatApp() {
        DnsRules d = new DnsRules();
        assertTrue(DnsLine.apply("||t.com^$app=com.instagram.android", d).ok());
        d.setExperimental(true);
        assertEquals(Verdict.Kind.NXDOMAIN, d.decide("t.com", 1, "com.instagram.android").kind);
        assertEquals(Verdict.Kind.PASS, d.decide("t.com", 1, "com.other").kind);
        assertEquals(Verdict.Kind.PASS, d.decide("t.com", 1, null).kind);
        d.setExperimental(false);
        assertEquals(Verdict.Kind.PASS, d.decide("t.com", 1, "com.instagram.android").kind);
    }

    @Test
    public void regexRuleExperimentalOnly() {
        DnsRules d = new DnsRules();
        assertTrue(DnsLine.apply("/^ads\\d+\\./", d).ok());
        assertEquals(Verdict.Kind.PASS, d.decide("ads12.x.com", 1, null).kind);
        d.setExperimental(true);
        assertEquals(Verdict.Kind.NXDOMAIN, d.decide("ads12.x.com", 1, null).kind);
        assertEquals(Verdict.Kind.PASS, d.decide("news.x.com", 1, null).kind);
    }

    @Test
    public void regexLimit200() {
        DnsRules d = new DnsRules();
        for (int i = 0; i < 200; i++) {
            assertTrue(DnsLine.apply("/^r" + i + "\\./", d).ok());
        }
        assertEquals("límite de 200 regex", DnsLine.apply("/^r200\\./", d).reason());
    }

    @Test
    public void importantExceptionBeatsImportantBlock() {
        DnsRules d = new DnsRules();
        DnsLine.apply("||x.com^$important", d);
        DnsLine.apply("@@||x.com^$important", d);
        assertEquals(Verdict.Kind.PASS, d.decide("x.com", 1, null).kind);
    }

    @Test
    public void hostRewriteOnlyForAddressQueries() {
        DnsRules d = new DnsRules();
        DnsLine.apply("||t.com^$dnsrewrite=NOERROR;CNAME;safe.tld", d);
        assertEquals(Verdict.Kind.EMPTY, d.decide("t.com", 65, null).kind);
        assertEquals(Verdict.Kind.RESOLVE_HOST, d.decide("t.com", 28, null).kind);
    }
}
