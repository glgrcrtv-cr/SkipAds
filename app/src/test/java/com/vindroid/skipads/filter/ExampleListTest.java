package com.vindroid.skipads.filter;

import static org.junit.Assert.*;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import org.junit.Test;

public class ExampleListTest {
    @Test
    public void ejemploCargaSinRechazos() throws Exception {
        File f = new File("AppRules/filtros-ejemplo.txt");
        if (!f.exists()) {
            f = new File("../AppRules/filtros-ejemplo.txt"); // Gradle ejecuta desde app/
        }
        assertTrue("no existe " + f.getAbsolutePath(), f.exists());
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            FilterList list = FilterList.parse(r);
            String detail = list.rejected().isEmpty() ? "" : list.rejected().get(0)[0] + " -> " + list.rejected().get(0)[1];
            assertEquals(detail, 0, list.stats().rejected);
            assertTrue(list.stats().cosmetic >= 5);
            assertTrue(list.stats().dnsRewrite >= 1);
        }
    }
}
