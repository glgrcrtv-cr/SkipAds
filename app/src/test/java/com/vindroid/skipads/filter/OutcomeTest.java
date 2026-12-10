package com.vindroid.skipads.filter;

import static org.junit.Assert.*;

import org.junit.Test;

public class OutcomeTest {
    @Test
    public void rejectKeepsReason() {
        Outcome r = Outcome.reject("ruta no soportada");
        assertEquals("ruta no soportada", r.reason());
        assertFalse(r.ok());
        assertTrue(r.mine());
        assertTrue(Outcome.OK.ok());
        assertFalse(Outcome.NOT_MINE.mine());
    }
}
