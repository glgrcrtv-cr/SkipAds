package com.vindroid.skipads;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DaemonCommandsTest {

    @Test
    public void start_usa_la_ruta_nativa_y_las_reglas() {
        String[] args = DaemonCommands.startArgs("/data/app/x/lib/arm64");
        assertArrayEquals(new String[]{"sh", "-c"}, new String[]{args[0], args[1]});
        assertTrue(args[2].contains("/data/app/x/lib/arm64/libskipads_daemon.so /sdcard/app_rules.json"));
        assertTrue(args[2].endsWith("&"));
        assertTrue(args[2].contains("nohup"));
    }

    @Test
    public void stop_mata_por_nombre_del_binario() {
        String[] args = DaemonCommands.stopArgs();
        assertTrue(args[2].equals("pkill -f '[l]ibskipads_daemon'"));
    }

    @Test
    public void scan_pasa_los_segundos_y_las_reglas() {
        String[] args = DaemonCommands.scanArgs("/lib", 300);
        assertTrue(args[2].contains("/lib/libskipads_daemon.so --scan 300 /sdcard/app_rules.json"));
    }
}
