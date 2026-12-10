package com.vindroid.skipads.filter;

import static org.junit.Assert.*;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public class DnsAnswerTest {
    // Consulta A para t.com: id 0x1234, RD=1
    private static final byte[] Q = {0x12, 0x34, 0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 0,
            1, 't', 3, 'c', 'o', 'm', 0, 0, 1, 0, 1};
    private static final int END = Q.length;

    private static int u16(byte[] b, int i) {
        return ((b[i] & 0xFF) << 8) | (b[i + 1] & 0xFF);
    }

    @Test
    public void qtypeReadsQuestion() {
        assertEquals(1, DnsAnswer.qtype(Q, END));
    }

    @Test
    public void answerBuildsARecord() {
        byte[] r = DnsAnswer.answer(Q, END, 1, Collections.singletonList(new byte[]{1, 2, 3, 4}), 60);
        assertEquals(0x1234, u16(r, 0));
        assertEquals(0x8180, u16(r, 2));
        assertEquals(1, u16(r, 6));
        int p = END;
        assertEquals(0xC00C, u16(r, p));
        assertEquals(1, u16(r, p + 2));
        assertEquals(1, u16(r, p + 4));
        assertEquals(60, u16(r, p + 8));
        assertEquals(4, u16(r, p + 10));
        assertArrayEquals(new byte[]{1, 2, 3, 4}, Arrays.copyOfRange(r, p + 12, p + 16));
        assertEquals(p + 16, r.length);
    }

    @Test
    public void rcodeKeepsNxdomainLayout() {
        byte[] r = DnsAnswer.rcode(Q, END, 3);
        assertEquals((byte) 0x83, r[3]);
        assertEquals(0, u16(r, 6));
        assertEquals(END, r.length);
    }

    @Test
    public void emptyAnswerIsNoerror() {
        byte[] r = DnsAnswer.answer(Q, END, 1, Collections.<byte[]>emptyList(), 60);
        assertEquals(0x8180, u16(r, 2));
        assertEquals(0, u16(r, 6));
    }

    @Test
    public void addressesSkipCname() throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(new byte[]{0x12, 0x34, (byte) 0x81, (byte) 0x80, 0, 1, 0, 3, 0, 0, 0, 0});
        o.write(Arrays.copyOfRange(Q, 12, END));
        // CNAME t.com -> x.t.com (x + puntero a t.com)
        o.write(new byte[]{(byte) 0xC0, 12, 0, 5, 0, 1, 0, 0, 0, 60, 0, 4, 1, 'x', (byte) 0xC0, 12});
        int xName = END;
        o.write(new byte[]{(byte) 0xC0, (byte) (xName + 12), 0, 1, 0, 1, 0, 0, 0, 60, 0, 4, 9, 9, 9, 1});
        o.write(new byte[]{(byte) 0xC0, (byte) (xName + 12), 0, 1, 0, 1, 0, 0, 0, 60, 0, 4, 9, 9, 9, 2});
        List<byte[]> a = DnsAnswer.addresses(o.toByteArray(), 1);
        assertEquals(2, a.size());
        assertArrayEquals(new byte[]{9, 9, 9, 2}, a.get(1));
    }

    @Test
    public void queryForBuildsQuestion() {
        byte[] q = DnsAnswer.queryFor("t.com", 1);
        assertArrayEquals(Arrays.copyOfRange(Q, 12, END), Arrays.copyOfRange(q, 12, q.length));
        assertEquals(1, u16(q, 4));
    }
}
