package com.vindroid.skipads;

import android.content.Intent;
import android.net.VpnService;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.util.Arrays;
import java.util.Collections;

import com.vindroid.skipads.filter.DnsAnswer;
import com.vindroid.skipads.filter.Verdict;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class DnsFilterService extends VpnService {
    static final String ACTION_STOP = "com.vindroid.skipads.DNS_STOP";
    static volatile boolean sRunning;
    static final AtomicInteger sBlocked = new AtomicInteger();

    private static final String TAG = "SkipAds.Dns";
    private static final String FAKE_DNS = "10.111.222.2";
    private static final int SYNTH_TTL = 60;
    private static final String[] UPSTREAM = {"1.1.1.1", "8.8.8.8"};

    private ParcelFileDescriptor mTun;
    private ExecutorService mPool;
    private volatile DnsList mList;
    private boolean mExperimental;
    static final AtomicInteger sUnattributed = new AtomicInteger();

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            shutdown();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!sRunning) {
            start();
        }
        return START_STICKY;
    }

    private void start() {
        mExperimental = Experimental.on(this);
        Builder builder = new Builder()
                .setSession("SkipAds DNS")
                .setMtu(1500)
                .addAddress("10.111.222.1", 24)
                .addDnsServer(FAKE_DNS)
                .addRoute(FAKE_DNS, 32);
        try {
            mTun = builder.establish();
        } catch (RuntimeException e) {
            Log.e(TAG, "establish", e);
        }
        if (mTun == null) {
            return;
        }
        sRunning = true;
        sBlocked.set(0);
        mPool = Executors.newFixedThreadPool(8);
        final ParcelFileDescriptor tun = mTun;
        new Thread(() -> {
            // la lista se parsea en este hilo, no en el principal
            DnsList list = DnsList.load(this);
            list.rules().setExperimental(mExperimental);
            mList = list;
            Log.i(TAG, "started, domains: " + list.size());
            loop(tun);
        }, "skipads-dns").start();
    }

    private void loop(ParcelFileDescriptor tun) {
        FileInputStream in = new FileInputStream(tun.getFileDescriptor());
        final FileOutputStream out = new FileOutputStream(tun.getFileDescriptor());
        byte[] buf = new byte[32767];
        try {
            int n;
            while ((n = in.read(buf)) >= 0) {
                if (n == 0) {
                    continue;
                }
                final byte[] packet = Arrays.copyOf(buf, n);
                mPool.execute(() -> handle(packet, out));
            }
        } catch (IOException | RuntimeException e) {
            Log.i(TAG, "loop ended: " + e.getMessage());
        }
    }

    private void handle(byte[] p, FileOutputStream out) {
        try {
            int n = p.length;
            if (n < 28 || ((p[0] >> 4) & 0xF) != 4) {
                return;
            }
            int ihl = (p[0] & 0xF) * 4;
            if (p[9] != 17 || n < ihl + 8) {
                return;
            }
            int dstPort = ((p[ihl + 2] & 0xFF) << 8) | (p[ihl + 3] & 0xFF);
            if (dstPort != 53) {
                return;
            }
            int udpLen = ((p[ihl + 4] & 0xFF) << 8) | (p[ihl + 5] & 0xFF);
            int off = ihl + 8;
            int len = Math.min(udpLen - 8, n - off);
            if (len < 12) {
                return;
            }
            byte[] query = Arrays.copyOfRange(p, off, off + len);
            int end = questionEnd(query);
            String name = end > 0 ? questionName(query) : null;
            byte[] reply;
            Verdict v = name == null ? Verdict.PASS
                    : mList.rules().decide(name, DnsAnswer.qtype(query, end),
                    mExperimental ? ownerApp(p, ihl) : null);
            switch (v.kind) {
                case NXDOMAIN:
                case RCODE:
                    reply = DnsAnswer.rcode(query, end, v.rcode);
                    break;
                case ANSWER:
                    reply = DnsAnswer.answer(query, end, DnsAnswer.qtype(query, end),
                            Collections.singletonList(v.addr), SYNTH_TTL);
                    break;
                case EMPTY:
                    reply = DnsAnswer.answer(query, end, DnsAnswer.qtype(query, end),
                            Collections.<byte[]>emptyList(), SYNTH_TTL);
                    break;
                case RESOLVE_HOST:
                    int qtype = DnsAnswer.qtype(query, end);
                    byte[] upstream = forward(DnsAnswer.queryFor(v.host, qtype));
                    reply = DnsAnswer.answer(query, end, qtype,
                            DnsAnswer.addresses(upstream, qtype), SYNTH_TTL);
                    break;
                default:
                    reply = forward(query);
                    break;
            }
            if (v.kind != Verdict.Kind.PASS) {
                sBlocked.incrementAndGet();
                Log.d(TAG, v.kind + ": " + name);
            }
            if (reply == null) {
                return;
            }
            byte[] packet = buildPacket(p, ihl, reply);
            synchronized (out) {
                out.write(packet);
            }
        } catch (IOException | RuntimeException e) {
            Log.d(TAG, "handle: " + e.getMessage());
        }
    }

    /** Paquete que hizo la consulta (experimental); null si no se puede atribuir. */
    private String ownerApp(byte[] p, int ihl) {
        try {
            android.net.ConnectivityManager cm = getSystemService(android.net.ConnectivityManager.class);
            java.net.InetSocketAddress local = new java.net.InetSocketAddress(
                    InetAddress.getByAddress(Arrays.copyOfRange(p, 12, 16)),
                    ((p[ihl] & 0xFF) << 8) | (p[ihl + 1] & 0xFF));
            java.net.InetSocketAddress remote = new java.net.InetSocketAddress(
                    InetAddress.getByAddress(Arrays.copyOfRange(p, 16, 20)), 53);
            int uid = cm.getConnectionOwnerUid(android.system.OsConstants.IPPROTO_UDP, local, remote);
            if (uid >= 0) {
                String[] pkgs = getPackageManager().getPackagesForUid(uid);
                if (pkgs != null && pkgs.length > 0) {
                    return pkgs[0];
                }
            }
        } catch (IOException | RuntimeException e) {
            Log.d(TAG, "owner: " + e.getMessage());
        }
        sUnattributed.incrementAndGet();
        return null;
    }

    private static int questionEnd(byte[] q) {
        int pos = 12;
        while (pos < q.length && q[pos] != 0) {
            if ((q[pos] & 0xC0) != 0) {
                return -1;
            }
            pos += (q[pos] & 0xFF) + 1;
        }
        pos += 5;
        return pos <= q.length ? pos : -1;
    }

    private static String questionName(byte[] q) {
        StringBuilder name = new StringBuilder();
        int pos = 12;
        while (q[pos] != 0) {
            int l = q[pos] & 0xFF;
            if (name.length() > 0) {
                name.append('.');
            }
            name.append(new String(q, pos + 1, l, java.nio.charset.StandardCharsets.ISO_8859_1));
            pos += l + 1;
        }
        return name.toString();
    }

    private byte[] forward(byte[] query) throws IOException {
        for (String server : UPSTREAM) {
            try (DatagramSocket socket = new DatagramSocket()) {
                protect(socket);
                socket.setSoTimeout(3000);
                socket.send(new DatagramPacket(query, query.length,
                        InetAddress.getByName(server), 53));
                byte[] buf = new byte[4096];
                DatagramPacket response = new DatagramPacket(buf, buf.length);
                socket.receive(response);
                return Arrays.copyOf(buf, response.getLength());
            } catch (SocketTimeoutException ignored) {
            }
        }
        return null;
    }

    private static byte[] buildPacket(byte[] p, int ihl, byte[] payload) {
        int total = 28 + payload.length;
        byte[] o = new byte[total];
        o[0] = 0x45;
        o[2] = (byte) (total >> 8);
        o[3] = (byte) total;
        o[6] = 0x40;
        o[8] = 64;
        o[9] = 17;
        System.arraycopy(p, 16, o, 12, 4);
        System.arraycopy(p, 12, o, 16, 4);
        int sum = 0;
        for (int i = 0; i < 20; i += 2) {
            sum += ((o[i] & 0xFF) << 8) | (o[i + 1] & 0xFF);
        }
        while ((sum >> 16) != 0) {
            sum = (sum & 0xFFFF) + (sum >> 16);
        }
        int check = ~sum & 0xFFFF;
        o[10] = (byte) (check >> 8);
        o[11] = (byte) check;
        o[20] = 0;
        o[21] = 53;
        o[22] = p[ihl];
        o[23] = p[ihl + 1];
        int udp = 8 + payload.length;
        o[24] = (byte) (udp >> 8);
        o[25] = (byte) udp;
        System.arraycopy(payload, 0, o, 28, payload.length);
        return o;
    }

    private void shutdown() {
        sRunning = false;
        if (mPool != null) {
            mPool.shutdownNow();
            mPool = null;
        }
        if (mTun != null) {
            try {
                mTun.close();
            } catch (IOException ignored) {
            }
            mTun = null;
        }
    }

    @Override
    public void onRevoke() {
        shutdown();
        super.onRevoke();
    }

    @Override
    public void onDestroy() {
        shutdown();
        super.onDestroy();
    }
}
