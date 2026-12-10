package com.vindroid.skipads.filter;

/** Recuento de una importación de lista. */
public final class ImportStats {
    public int dnsBlock;
    public int dnsAllow;
    public int dnsRewrite;
    public int cosmetic;
    public int cosmeticWeb;
    public int rejected;
    public int comments;

    public String summary() {
        return "DNS: " + dnsBlock + " bloqueos, " + dnsAllow + " excepciones, " + dnsRewrite
                + " reescrituras · Cosméticas: " + cosmetic + " (" + cosmeticWeb
                + " web: puede no tener efecto en la app) · Rechazadas: " + rejected;
    }
}
