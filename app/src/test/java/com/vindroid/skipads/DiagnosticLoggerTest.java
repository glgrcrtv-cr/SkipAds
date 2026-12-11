package com.vindroid.skipads;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DiagnosticLoggerTest {
    @Test
    public void acceptsOnlyPackageIdentifiers() {
        assertTrue(DiagnosticLogger.validPackage("com.facebook.katana"));
        assertFalse(DiagnosticLogger.validPackage("com.facebook.katana;other"));
        assertFalse(DiagnosticLogger.validPackage(""));
    }

    @Test
    public void capturesOnlyRecognizedAdLabels() {
        assertEquals("Sponsored", DiagnosticLogger.adLabel("Sponsored by Example Company"));
        assertEquals("Patrocinado", DiagnosticLogger.adLabel("Patrocinado · hace 2 h"));
        assertEquals("Más información", DiagnosticLogger.adLabel("Más información"));
    }

    @Test
    public void dropsUnrelatedAndPersonalText() {
        assertNull(DiagnosticLogger.adLabel("Mensaje privado de Ana"));
        assertNull(DiagnosticLogger.adLabel("Hola, ¿cómo estás?"));
    }
}
