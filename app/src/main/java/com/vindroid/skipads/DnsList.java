package com.vindroid.skipads;

import android.content.Context;
import android.net.Uri;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import com.vindroid.skipads.filter.FilterList;
import com.vindroid.skipads.filter.DnsRules;

class DnsList {
    static final String FILE = "dns_list.txt";
    private FilterList mList;

    static int importFrom(Context context, Uri uri) throws IOException {
        try (InputStream in = context.getContentResolver().openInputStream(uri);
             FileOutputStream out = context.openFileOutput(FILE, Context.MODE_PRIVATE)) {
            byte[] buf = new byte[16384];
            int n;
            while (in != null && (n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
        }
        invalidate();
        return load(context).size();
    }

    static int importFromUrl(Context context, String address) throws IOException {
        if (address == null || !address.startsWith("https://")) {
            throw new IOException("La direccion debe empezar con https://");
        }
        HttpURLConnection conn = (HttpURLConnection) new URL(address).openConnection();
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(20000);
        File tmp = new File(context.getFilesDir(), "dns_list.tmp");
        try {
            if (conn.getResponseCode() != 200) {
                throw new IOException("HTTP " + conn.getResponseCode());
            }
            long total = 0;
            try (InputStream in = conn.getInputStream();
                 FileOutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > 30L * 1024 * 1024) {
                        throw new IOException("Archivo demasiado grande");
                    }
                    out.write(buf, 0, n);
                }
            }
            File dest = new File(context.getFilesDir(), FILE);
            if (!tmp.renameTo(dest)) {
                throw new IOException("No se pudo guardar la lista");
            }
        } finally {
            conn.disconnect();
            tmp.delete();
        }
        invalidate();
        return load(context).size();
    }

    private static volatile FilterList sCurrent;
    private static FilterList sEmpty;
    private static boolean sLoading;
    private static int sGeneration;

    /**
     * Lista cargada (DNS + cosmética). Nunca parsea en el hilo que llama: si aún no está
     * lista, devuelve una lista vacía, la carga en segundo plano y avisa con ACTION_RULE_UPDATE.
     */
    static FilterList current(Context context) {
        FilterList c = sCurrent;
        if (c != null) {
            return c;
        }
        startLoad(context.getApplicationContext());
        return empty();
    }

    /** Carga bloqueante: solo desde hilos de fondo. */
    static FilterList currentBlocking(Context context) {
        FilterList c = sCurrent;
        if (c != null) {
            return c;
        }
        int gen;
        synchronized (DnsList.class) {
            gen = sGeneration;
        }
        FilterList f = read(context);
        synchronized (DnsList.class) {
            if (gen == sGeneration) {
                sCurrent = f;
            }
        }
        return f;
    }

    private static synchronized void startLoad(final Context app) {
        if (sLoading) {
            return;
        }
        sLoading = true;
        final int gen = sGeneration;
        new Thread(() -> {
            FilterList f = read(app);
            boolean stored;
            synchronized (DnsList.class) {
                sLoading = false;
                stored = gen == sGeneration && sCurrent == null;
                if (stored) {
                    sCurrent = f;
                }
            }
            if (stored) {
                app.sendBroadcast(new android.content.Intent(Constants.ACTION_RULE_UPDATE)
                        .setPackage(app.getPackageName()));
            }
        }, "skipads-filters").start();
    }

    private static synchronized FilterList empty() {
        if (sEmpty == null) {
            try {
                sEmpty = FilterList.parse(new BufferedReader(new java.io.StringReader("")));
            } catch (IOException impossible) {
                throw new IllegalStateException(impossible);
            }
        }
        return sEmpty;
    }

    private static synchronized void invalidate() {
        sCurrent = null;
        sGeneration++;
    }

    private static FilterList read(Context context) {
        File file = new File(context.getFilesDir(), FILE);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                file.exists() ? new FileInputStream(file) : new java.io.ByteArrayInputStream(new byte[0]),
                StandardCharsets.UTF_8))) {
            return FilterList.parse(reader);
        } catch (IOException e) {
            try {
                return FilterList.parse(new BufferedReader(new java.io.StringReader("")));
            } catch (IOException impossible) {
                throw new IllegalStateException(impossible);
            }
        }
    }

    static DnsList load(Context context) {
        DnsList list = new DnsList();
        list.mList = currentBlocking(context);
        return list;
    }

    DnsRules rules() {
        return mList.dns();
    }

    int size() {
        return mList.dns().blocks() + mList.dns().rewrites();
    }
}
