package com.vindroid.skipads.filter;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Construcción y lectura de mensajes DNS (wire format). */
public final class DnsAnswer {
    private DnsAnswer() {
    }

    /** Tipo de la primera pregunta; {@code end} es el fin de la sección de preguntas. */
    public static int qtype(byte[] q, int end) {
        return ((q[end - 4] & 0xFF) << 8) | (q[end - 3] & 0xFF);
    }

    public static byte[] rcode(byte[] q, int end, int rcode) {
        byte[] r = header(q, end);
        r[3] = (byte) (0x80 | (rcode & 0x0F));
        return r;
    }

    public static byte[] answer(byte[] q, int end, int qtype, List<byte[]> addrs, int ttl) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] h = header(q, end);
        h[3] = (byte) 0x80;
        h[6] = (byte) (addrs.size() >> 8);
        h[7] = (byte) addrs.size();
        o.write(h, 0, h.length);
        for (byte[] a : addrs) {
            o.write(0xC0);
            o.write(0x0C);
            o.write(qtype >> 8);
            o.write(qtype);
            o.write(0);
            o.write(1);
            o.write(ttl >>> 24);
            o.write(ttl >>> 16);
            o.write(ttl >>> 8);
            o.write(ttl);
            o.write(a.length >> 8);
            o.write(a.length);
            o.write(a, 0, a.length);
        }
        return o.toByteArray();
    }

    private static byte[] header(byte[] q, int end) {
        byte[] r = Arrays.copyOf(q, end);
        r[2] = (byte) (0x80 | (q[2] & 0x79));
        for (int i = 6; i < 12; i++) {
            r[i] = 0;
        }
        r[4] = 0;
        r[5] = 1;
        return r;
    }

    /** Consulta recursiva nueva para {@code name} con el tipo dado. */
    public static byte[] queryFor(String name, int qtype) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        int id = ThreadLocalRandom.current().nextInt(0x10000);
        o.write(id >> 8);
        o.write(id);
        o.write(0x01);
        o.write(0x00);
        o.write(0);
        o.write(1);
        for (int i = 0; i < 6; i++) {
            o.write(0);
        }
        for (String label : name.split("\\.")) {
            byte[] b = label.getBytes(StandardCharsets.US_ASCII);
            o.write(b.length);
            o.write(b, 0, b.length);
        }
        o.write(0);
        o.write(qtype >> 8);
        o.write(qtype);
        o.write(0);
        o.write(1);
        return o.toByteArray();
    }

    /** Direcciones A (qtype 1) o AAAA (28) de la sección de respuestas. */
    public static List<byte[]> addresses(byte[] r, int qtype) {
        List<byte[]> out = new ArrayList<>();
        if (r == null || r.length < 12) {
            return out;
        }
        int qd = u16(r, 4);
        int an = u16(r, 6);
        int p = 12;
        for (int i = 0; i < qd && p >= 0; i++) {
            p = skipName(r, p);
            p = p < 0 ? -1 : p + 4;
        }
        for (int i = 0; i < an && p >= 0 && p < r.length; i++) {
            p = skipName(r, p);
            if (p < 0 || p + 10 > r.length) {
                break;
            }
            int type = u16(r, p);
            int len = u16(r, p + 8);
            p += 10;
            if (p + len > r.length) {
                break;
            }
            if (type == qtype) {
                out.add(Arrays.copyOfRange(r, p, p + len));
            }
            p += len;
        }
        return out;
    }

    private static int skipName(byte[] r, int p) {
        while (p < r.length) {
            int l = r[p] & 0xFF;
            if (l == 0) {
                return p + 1;
            }
            if ((l & 0xC0) == 0xC0) {
                return p + 2;
            }
            p += l + 1;
        }
        return -1;
    }

    private static int u16(byte[] b, int i) {
        return ((b[i] & 0xFF) << 8) | (b[i + 1] & 0xFF);
    }
}
