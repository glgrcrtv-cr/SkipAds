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
}
