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
import java.util.HashSet;
import java.util.Locale;

class DnsList {
    static final String FILE = "dns_list.txt";
    private final HashSet<String> mDomains = new HashSet<>();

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
                String domain = parse(line);
                if (domain != null) {
                    list.mDomains.add(domain);
                }
            }
        } catch (IOException ignored) {
        }
        return list;
    }

    static String parse(String raw) {
        String line = raw.trim();
        if (line.isEmpty() || line.startsWith("#") || line.startsWith("!")
                || line.startsWith("@@") || line.contains("##")
                || line.contains("#@#") || line.contains("#?#")) {
            return null;
        }
        int hash = line.indexOf('#');
        if (hash > 0) {
            line = line.substring(0, hash).trim();
        }
        String domain;
        if (line.startsWith("||")) {
            domain = line.substring(2);
            for (int i = 0; i < domain.length(); i++) {
                char c = domain.charAt(i);
                if (c == '^' || c == '/' || c == '$' || c == '*' || c == '?') {
                    domain = domain.substring(0, i);
                    break;
                }
            }
        } else {
            String[] parts = line.split("\\s+");
            if (parts.length == 1) {
                domain = parts[0];
            } else if (parts.length == 2 && (parts[0].equals("0.0.0.0")
                    || parts[0].equals("127.0.0.1") || parts[0].equals("::"))) {
                domain = parts[1];
            } else {
                return null;
            }
        }
        domain = domain.toLowerCase(Locale.ROOT);
        while (domain.endsWith(".")) {
            domain = domain.substring(0, domain.length() - 1);
        }
        if (!domain.matches("[a-z0-9._-]+") || !domain.contains(".")
                || domain.equals("0.0.0.0") || domain.startsWith(".")) {
            return null;
        }
        return domain;
    }

    boolean blocks(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        while (true) {
            if (mDomains.contains(n)) {
                return true;
            }
            int dot = n.indexOf('.');
            if (dot < 0 || n.indexOf('.', dot + 1) < 0) {
                return false;
            }
            n = n.substring(dot + 1);
        }
    }

    int size() {
        return mDomains.size();
    }
}
