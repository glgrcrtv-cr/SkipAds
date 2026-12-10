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
import com.vindroid.skipads.filter.DnsLine;
import com.vindroid.skipads.filter.DnsRules;

class DnsList {
    static final String FILE = "dns_list.txt";
    private final DnsRules mRules = new DnsRules();

    static int importFrom(Context context, Uri uri) throws IOException {
        try (InputStream in = context.getContentResolver().openInputStream(uri);
             FileOutputStream out = context.openFileOutput(FILE, Context.MODE_PRIVATE)) {
            byte[] buf = new byte[16384];
            int n;
            while (in != null && (n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
        }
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
        return load(context).size();
    }

    static DnsList load(Context context) {
        DnsList list = new DnsList();
        File file = new File(context.getFilesDir(), FILE);
        if (!file.exists()) {
            return list;
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                DnsLine.apply(line, list.mRules);
            }
        } catch (IOException ignored) {
        }
        return list;
    }

    DnsRules rules() {
        return mRules;
    }

    int size() {
        return mRules.blocks() + mRules.rewrites();
    }
}
