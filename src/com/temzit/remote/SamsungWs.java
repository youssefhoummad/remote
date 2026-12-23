package com.temzit.remote;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import java.io.*;
import java.net.InetSocketAddress;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.concurrent.*;
import javax.net.ssl.*;

/** Minimal local-network WebSocket client for Samsung Tizen TVs (port 8002). */
class SamsungWs {
    final String ip;
    private final SharedPreferences prefs;
    /** Pairing token is per TV: two TVs on the same network must not share one. */
    private final String tokKey;
    private SSLSocket sock;
    private OutputStream out;
    private volatile boolean ready = false, closed = false;
    private final ExecutorService ex = Executors.newSingleThreadExecutor();
    private final SecureRandom rnd = new SecureRandom();

    SamsungWs(Context c, String ip) {
        this.ip = ip;
        this.tokKey = "samtok_" + ip;
        prefs = c.getSharedPreferences("p", 0);
    }

    static boolean isPrivate(String ip) {
        String[] p = ip.split("\\.");
        if (p.length != 4) return false;
        int[] v = new int[4];
        try { for (int i = 0; i < 4; i++) { v[i] = Integer.parseInt(p[i]); if (v[i] < 0 || v[i] > 255) return false; } }
        catch (Exception e) { return false; }
        return v[0] == 10 || (v[0] == 172 && v[1] >= 16 && v[1] <= 31) || (v[0] == 192 && v[1] == 168);
    }

    /** Returns true if the key was queued over WiFi; false means the caller should use IR. */
    boolean sendKey(final String key) {
        if (closed) return false;
        if (!ready) {
            // connect in background; this press falls back to IR
            ex.execute(this::connect);
            return false;
        }
        ex.execute(() -> {
            try {
                String json = "{\"method\":\"ms.remote.control\",\"params\":{\"Cmd\":\"Click\",\"DataOfCmd\":\"" + key
                    + "\",\"Option\":\"false\",\"TypeOfRemote\":\"SendRemoteKey\"}}";
                writeFrame(json);
            } catch (Exception e) { ready = false; }
        });
        return true;
    }

    void close() {
        closed = true;
        try { if (sock != null) sock.close(); } catch (Exception e) {}
        ex.shutdownNow();
    }

    private synchronized void connect() {
        if (ready || closed) return;
        try {
            TrustManager[] tm = {new X509TrustManager() {
                public void checkClientTrusted(X509Certificate[] c, String a) {}
                public void checkServerTrusted(X509Certificate[] c, String a) {}
                public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
            }};
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(null, tm, new SecureRandom());
            java.net.Socket raw = new java.net.Socket();
            raw.connect(new InetSocketAddress(ip, 8002), 3000);
            sock = (SSLSocket) ctx.getSocketFactory().createSocket(raw, ip, 8002, true);
            sock.setSoTimeout(0);
            sock.startHandshake();
            out = sock.getOutputStream();
            String name = Base64.encodeToString("IRRemote".getBytes("UTF-8"), Base64.NO_WRAP);
            String token = prefs.getString(tokKey, prefs.getString("sam_token", ""));
            String path = "/api/v2/channels/samsung.remote.control?name=" + name + (token.length() > 0 ? "&token=" + token : "");
            byte[] kb = new byte[16]; rnd.nextBytes(kb);
            String req = "GET " + path + " HTTP/1.1\r\nHost: " + ip + ":8002\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                + "Sec-WebSocket-Key: " + Base64.encodeToString(kb, Base64.NO_WRAP) + "\r\nSec-WebSocket-Version: 13\r\n\r\n";
            out.write(req.getBytes("UTF-8")); out.flush();
            final InputStream in = sock.getInputStream();
            // read HTTP response headers
            StringBuilder sb = new StringBuilder();
            int last4 = 0, b;
            while ((b = in.read()) != -1) {
                sb.append((char) b);
                if (sb.length() >= 4 && sb.substring(sb.length() - 4).equals("\r\n\r\n")) break;
            }
            if (!sb.toString().contains(" 101")) throw new IOException("handshake");
            Thread t = new Thread(() -> readLoop(in));
            t.setDaemon(true);
            t.start();
        } catch (Exception e) {
            ready = false;
            try { if (sock != null) sock.close(); } catch (Exception x) {}
        }
    }

    private void readLoop(InputStream in) {
        try {
            while (true) {
                int b0 = in.read(); if (b0 < 0) break;
                int b1 = in.read(); if (b1 < 0) break;
                int op = b0 & 0x0F;
                long len = b1 & 0x7F;
                if (len == 126) len = (in.read() << 8) | in.read();
                else if (len == 127) { len = 0; for (int i = 0; i < 8; i++) len = (len << 8) | in.read(); }
                byte[] data = new byte[(int) len];
                int off = 0;
                while (off < len) { int r = in.read(data, off, (int) len - off); if (r < 0) throw new EOFException(); off += r; }
                if (op == 8) break;
                if (op == 9) { try { writeFrameOp(0xA, data); } catch (Exception e) { break; } }   // ping -> pong, or the TV drops us
                if (op == 1) {
                    String m = new String(data, "UTF-8");
                    if (m.contains("ms.channel.connect")) {
                        int i = m.indexOf("\"token\"");
                        if (i >= 0) {
                            int q1 = m.indexOf('"', m.indexOf(':', i) + 1);
                            int q2 = m.indexOf('"', q1 + 1);
                            if (q1 > 0 && q2 > q1) prefs.edit().putString(tokKey, m.substring(q1 + 1, q2)).apply();
                        }
                        ready = true;
                    } else if (m.contains("ms.channel.timeOut") || m.contains("ms.error")) {
                        break;
                    }
                }
            }
        } catch (Exception e) { }
        ready = false;
        try { sock.close(); } catch (Exception e) {}
    }

    private synchronized void writeFrame(String text) throws IOException {
        writeFrameOp(0x1, text.getBytes("UTF-8"));
    }

    private synchronized void writeFrameOp(int opcode, byte[] p) throws IOException {
        if (out == null) throw new IOException("closed");
        ByteArrayOutputStream f = new ByteArrayOutputStream();
        f.write(0x80 | (opcode & 0x0F));
        if (p.length < 126) f.write(0x80 | p.length);
        else { f.write(0x80 | 126); f.write(p.length >> 8); f.write(p.length & 0xFF); }
        byte[] mask = new byte[4]; rnd.nextBytes(mask);
        f.write(mask);
        for (int i = 0; i < p.length; i++) f.write(p[i] ^ mask[i % 4]);
        out.write(f.toByteArray()); out.flush();
    }
}
