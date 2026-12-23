package com.temzit.remote;

import android.content.Context;
import android.net.wifi.WifiManager;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** Local-network scan (private ranges only): SSDP replies + port probes on the phone's own /24. */
class Discovery {
    static class Dev {
        String ip, name = "", hint = "", proto = "", maker = "", model = "", dtype = "", svc = "";
        int score = 0; boolean tv = false, excluded = false;
        String label() {
            String n = name.length() > 0 ? name : (maker.length() + model.length() > 0 ? (maker + " " + model).trim() : (hint.length() > 0 ? hint : "جهاز بدون اسم"));
            return n + "\n" + ip + (hint.length() > 0 && name.length() > 0 ? "  -  " + hint : "") + (proto.length() > 0 ? "  [" + proto + "]" : "");
        }
    }
    interface Cb { void done(List<Dev> list); }

    static final int[] PORTS = {8001, 8002, 8008, 8009, 3000, 3001, 8060, 6466, 5555, 9197, 80, 443, 7676, 55000};

    static Map<String, String> ssdpLocs = new ConcurrentHashMap<>();
    static Map<String, String> mdnsInfo = new ConcurrentHashMap<>();

    static void run(final Context ctx, final Cb cb, final android.os.Handler ui) {
        new Thread(() -> {
            final Map<String, Dev> res = new ConcurrentHashMap<>();
            WifiManager.MulticastLock lock = null;
            try {
                WifiManager wm = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                if (wm != null) { lock = wm.createMulticastLock("irremote"); lock.setReferenceCounted(false); lock.acquire(); }
            } catch (Exception e) {}
            final String self = selfIp();
            final Map<String, String> ssdpInfo = new ConcurrentHashMap<>();
            final Map<String, String> locs = new ConcurrentHashMap<>();
            ssdpLocs = locs;
            try { ssdp(ssdpInfo); } catch (Exception e) {}
            try { mdns(mdnsInfo); } catch (Exception e) {}
            String base = self == null ? null : self.substring(0, self.lastIndexOf('.') + 1);
            ExecutorService ex = Executors.newFixedThreadPool(96);
            List<Future<?>> fs = new ArrayList<>();
            Set<String> ips = new TreeSet<>(ssdpInfo.keySet());
            ips.addAll(mdnsInfo.keySet());
            if (base != null) for (int i = 1; i < 255; i++) ips.add(base + i);
            for (final String ip : ips) {
                if (ip.equals(self) || !SamsungWs.isPrivate(ip)) continue;
                fs.add(ex.submit(() -> probe(ip, ssdpInfo.containsKey(ip) || mdnsInfo.containsKey(ip) ? ssdpInfo.getOrDefault(ip, "") : null, res)));
            }
            for (Future<?> f : fs) { try { f.get(25, TimeUnit.SECONDS); } catch (Exception e) {} }
            ex.shutdownNow();
            if (lock != null) { try { lock.release(); } catch (Exception e) {} }
            final List<Dev> out = new ArrayList<>(res.values());
            Collections.sort(out, (a, b) -> {
                int x = b.score - a.score;
                return x != 0 ? x : a.ip.compareTo(b.ip);
            });
            ui.post(() -> cb.done(out));
        }).start();
    }

    /** Probe a single address (used by the manual IP box too). Returns null if nothing answered. */
    static Dev probeOne(String ip) {
        Map<String, Dev> m = new HashMap<>();
        probe(ip, null, m);
        return m.get(ip);
    }

    static void ssdp(Map<String, String> info) throws Exception {
        String[] sts = {"ssdp:all", "urn:samsung.com:device:RemoteControlReceiver:1", "urn:dial-multiscreen-org:service:dial:1", "roku:ecp"};
        DatagramSocket s = new DatagramSocket();
        try {
            s.setSoTimeout(500);
            InetAddress g = InetAddress.getByName("239.255.255.250");
            for (int r = 0; r < 2; r++) for (String st : sts) {
                String m = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 1\r\nST: " + st + "\r\n\r\n";
                byte[] b = m.getBytes("UTF-8");
                s.send(new DatagramPacket(b, b.length, g, 1900));
            }
            long end = System.currentTimeMillis() + 2500;
            byte[] buf = new byte[2048];
            while (System.currentTimeMillis() < end) {
                try {
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    s.receive(p);
                    String ip = p.getAddress().getHostAddress();
                    if (!SamsungWs.isPrivate(ip)) continue;
                    String t = new String(p.getData(), 0, p.getLength(), "UTF-8");
                    String server = header(t, "SERVER");
                    if (server == null) server = header(t, "ST");
                    String loc = header(t, "LOCATION");
                    if (loc != null && !ssdpLocs.containsKey(ip)) ssdpLocs.put(ip, loc);
                    String old = info.get(ip);
                    info.put(ip, server != null ? server : (old != null ? old : ""));
                } catch (SocketTimeoutException e) {}
            }
        } finally { try { s.close(); } catch (Exception e) {} }
    }

    static String header(String t, String name) {
        for (String line : t.split("\r\n")) {
            int i = line.indexOf(':');
            if (i > 0 && line.substring(0, i).trim().equalsIgnoreCase(name)) return line.substring(i + 1).trim();
        }
        return null;
    }

    static String selfIp() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses()))
                    if (a instanceof Inet4Address && SamsungWs.isPrivate(a.getHostAddress())) return a.getHostAddress();
            }
        } catch (Exception e) {}
        return null;
    }

    // 1 = open, 0 = refused (host alive), -1 = no answer
    static int tcp(String ip, int port, int ms) {
        Socket s = new Socket();
        try { s.connect(new InetSocketAddress(ip, port), ms); return 1; }
        catch (ConnectException e) { return 0; }
        catch (Exception e) { return -1; }
        finally { try { s.close(); } catch (Exception e) {} }
    }

    static String httpGet(String ip, int port, String path) {
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(ip, port), 700);
            s.setSoTimeout(1500);
            OutputStream o = s.getOutputStream();
            o.write(("GET " + path + " HTTP/1.1\r\nHost: " + ip + ":" + port + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
            o.flush();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[2048]; int n;
            while ((n = s.getInputStream().read(b)) > 0 && bo.size() < 16384) bo.write(b, 0, n);
            return bo.toString("UTF-8");
        } catch (Exception e) { return null; }
        finally { try { s.close(); } catch (Exception e) {} }
    }

    static void probe(String ip, String ssdpServer, Map<String, Dev> res) {
        boolean alive = ssdpServer != null;
        List<Integer> open = new ArrayList<>();
        for (int p : PORTS) {
            int r = tcp(ip, p, alive ? 500 : 250);
            if (r >= 0) alive = true;
            if (r == 1) open.add(p);
        }
        if (!alive) { try { alive = InetAddress.getByName(ip).isReachable(300); } catch (Exception e) {} }
        if (!alive) return;
        Dev d = new Dev();
        d.ip = ip;
        List<String> hints = new ArrayList<>();
        if (open.contains(8001) || open.contains(8002)) {
            String t = httpGet(ip, 8001, "/api/v2/");
            if (t != null && (t.contains("\"device\"") || t.toLowerCase().contains("samsung"))) {
                d.proto = "samsung";
                String n = jsonVal(t, "name");
                if (n != null) d.name = n;
                hints.add("Samsung Tizen");
            }
        }
        if (open.contains(8060)) {
            String t = httpGet(ip, 8060, "/query/device-info");
            if (t != null && t.contains("<device-info>")) {
                d.proto = "roku";
                String n = tag(t, "friendly-device-name");
                if (n == null) n = tag(t, "user-device-name");
                if (n != null) d.name = n;
                String m = tag(t, "model-name");
                hints.add("Roku" + (m != null ? " " + m : ""));
            }
        }
        if (open.contains(8008)) {
            String t = httpGet(ip, 8008, "/setup/eureka_info?params=name");
            if (t != null) {
                String n = jsonVal(t, "name");
                if (n != null && d.name.length() == 0) d.name = n;
                hints.add("Google Cast / Android TV");
            }
        } else if (open.contains(8009)) hints.add("Google Cast");
        if (open.contains(3000) || open.contains(3001)) hints.add("LG webOS (محتمل)");
        if (open.contains(6466)) hints.add("Android TV Remote");
        if (open.contains(5555)) hints.add("ADB");
        if (open.contains(7676) || open.contains(9197)) hints.add("Samsung (محتمل)");
        if (open.contains(55000)) hints.add("Samsung قديم (محتمل)");
        if (ssdpServer != null && ssdpServer.length() > 0) hints.add(ssdpServer.length() > 48 ? ssdpServer.substring(0, 48) : ssdpServer);
        if (d.name.length() == 0) {
            try { String hn = InetAddress.getByName(ip).getCanonicalHostName(); if (hn != null && !hn.equals(ip)) d.name = hn; } catch (Exception e) {}
        }
        StringBuilder sb = new StringBuilder();
        for (String h : hints) { if (sb.length() > 0) sb.append(" / "); sb.append(h); }
        d.hint = sb.toString();
        // UPnP description (SSDP LOCATION)
        String loc = ssdpLocs.get(ip);
        if (loc != null) {
            try {
                URL u = new URL(loc);
                String x = httpGet(ip, u.getPort() > 0 ? u.getPort() : 80, u.getFile().length() > 0 ? u.getFile() : "/");
                if (x != null) {
                    String fn = tag(x, "friendlyName"); if (fn != null && d.name.length() == 0) d.name = fn;
                    String mf = tag(x, "manufacturer"); if (mf != null) d.maker = mf;
                    String md = tag(x, "modelName"); if (md != null) d.model = md;
                    String dt = tag(x, "deviceType"); if (dt != null) d.dtype = dt;
                }
            } catch (Exception e) {}
        }
        String mdn = mdnsInfo.get(ip);
        if (mdn != null) {
            d.svc = mdn;
            int bar = mdn.indexOf('|');
            if (bar > 0) { String nm = mdn.substring(0, bar); if (d.name.length() == 0 || d.name.equals("Samsung TV")) d.name = nm; }
        }
        if (d.name.length() == 0 && open.contains(80)) {
            String t = httpGet(ip, 80, "/");
            String ti = t == null ? null : tag(t.toLowerCase().contains("<title>") ? t : "", "title");
            if (ti != null && ti.length() < 60) d.name = ti;
        }
        classify(d, open);
        res.put(ip, d);
    }

    static final String TVWORDS = "samsung|lg electronics|webos|tizen|bravia|sony|haier|hisense|tcl|vizio|philips|panasonic|sharp|toshiba|roku|chromecast|android tv|google tv|androidtv|smart tv|television| tv|tv |starsat|star sat|receiver|set-top|settop|stb|dvb|mibox|mi box|fire tv|shield|xiaomi tv|mitv|skyworth|konka|changhong|tcl|nvidia|apple tv|airplay";
    static final String NOTWORDS = "iphone|ipad|macbook|laptop|desktop|windows|galaxy s|galaxy a|galaxy z|redmi|poco|pixel|oppo|vivo|realme|huawei p|honor|printer|scanner|router|gateway|modem|access point|extender|repeater|nas |synology|camera|cctv|speaker|soundbar|echo|alexa|nest hub|nest mini|home mini|playstation|xbox";

    static boolean matches(String text, String words) {
        text = text.toLowerCase();
        for (String w : words.split("\\|")) if (w.length() > 0 && text.contains(w)) return true;
        return false;
    }

    static void classify(Dev d, List<Integer> open) {
        String all = (d.name + " " + d.maker + " " + d.model + " " + d.dtype + " " + d.hint + " " + d.svc).toLowerCase();
        int sc = 0;
        if (d.proto.equals("samsung") || d.proto.equals("roku")) sc += 4;
        if (open.contains(8008) || open.contains(8009)) sc += 2;
        if (open.contains(3001) || (open.contains(3000) && all.contains("lg"))) sc += 3;
        if (open.contains(6466)) sc += 3;
        if (open.contains(7676) || open.contains(9197) || open.contains(55000)) sc += 2;
        if (all.contains("mediarenderer")) sc += 1;
        if (all.contains("_androidtvremote") || all.contains("_googlecast") || all.contains("_airplay")) sc += 2;
        if (matches(all, TVWORDS)) sc += 3;
        boolean bad = all.contains("internetgatewaydevice") || all.contains("wandevice") || all.contains("printer") || all.contains("scanner") || open.contains(9100) || open.contains(631)
            || (matches(all, NOTWORDS) && !d.proto.equals("samsung") && !d.proto.equals("roku") && !all.contains(" tv"));
        if (all.contains("microsoft")) bad = true;
        d.excluded = bad;
        d.score = bad ? -1 : sc;
        d.tv = !bad && sc >= 3;
    }

    /** Minimal mDNS: ask for TV-related services, read PTR (instance name) and TXT fn= (Cast friendly name). */
    static void mdns(Map<String, String> info) throws Exception {
        String[] svcs = {"_googlecast._tcp.local", "_androidtvremote2._tcp.local", "_airplay._tcp.local", "_samsungmsf._tcp.local", "_spotify-connect._tcp.local"};
        MulticastSocket s = new MulticastSocket(null);
        s.setReuseAddress(true);
        s.bind(new InetSocketAddress(0));
        s.setSoTimeout(400);
        InetAddress g = InetAddress.getByName("224.0.0.251");
        for (String sv : svcs) {
            ByteArrayOutputStream q = new ByteArrayOutputStream();
            q.write(new byte[]{0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0});
            for (String lab : sv.split("\\.")) { q.write(lab.length()); q.write(lab.getBytes("UTF-8")); }
            q.write(0); q.write(new byte[]{0, 12, 0, 1});
            byte[] b = q.toByteArray();
            s.send(new DatagramPacket(b, b.length, g, 5353));
        }
        long end = System.currentTimeMillis() + 2000;
        byte[] buf = new byte[4096];
        while (System.currentTimeMillis() < end) {
            try {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                s.receive(p);
                String ip = p.getAddress().getHostAddress();
                if (!SamsungWs.isPrivate(ip)) continue;
                String r = parseMdns(p.getData(), p.getLength());
                if (r != null) { String o = info.get(ip); info.put(ip, o == null ? r : (o.contains(r) ? o : o + ";" + r)); }
            } catch (SocketTimeoutException e) {}
        }
        s.close();
    }

    static String parseMdns(byte[] d, int len) {
        try {
            int qd = ((d[4] & 255) << 8) | (d[5] & 255), an = ((d[6] & 255) << 8) | (d[7] & 255), ns = ((d[8] & 255) << 8) | (d[9] & 255), ar = ((d[10] & 255) << 8) | (d[11] & 255);
            int[] pos = {12};
            for (int i = 0; i < qd; i++) { readName(d, pos); pos[0] += 4; }
            String inst = null, svc = null, fn = null;
            for (int i = 0; i < an + ns + ar; i++) {
                String nm = readName(d, pos);
                int type = ((d[pos[0]] & 255) << 8) | (d[pos[0] + 1] & 255);
                int rl = ((d[pos[0] + 8] & 255) << 8) | (d[pos[0] + 9] & 255);
                int rd = pos[0] + 10;
                if (type == 12) {
                    int[] q = {rd};
                    String t = readName(d, q);
                    int dot = t.indexOf("._");
                    if (dot > 0) { inst = t.substring(0, dot); svc = t.substring(dot + 1); }
                } else if (type == 16) {
                    int o = rd;
                    while (o < rd + rl) {
                        int l = d[o] & 255; o++;
                        String kv = new String(d, o, Math.min(l, rd + rl - o), "UTF-8");
                        if (kv.startsWith("fn=")) fn = kv.substring(3);
                        o += l;
                    }
                    if (svc == null && nm.contains("._")) { svc = nm.substring(nm.indexOf("._") + 1); }
                }
                pos[0] = rd + rl;
            }
            String name = fn != null ? fn : inst;
            if (name == null && svc == null) return null;
            return (name == null ? "" : name) + "|" + (svc == null ? "" : svc);
        } catch (Exception e) { return null; }
    }

    static String readName(byte[] d, int[] pos) {
        StringBuilder sb = new StringBuilder();
        int o = pos[0]; boolean jumped = false; int guard = 0;
        while (guard++ < 40) {
            int l = d[o] & 255;
            if (l == 0) { o++; break; }
            if ((l & 0xC0) == 0xC0) {
                int ptr = ((l & 0x3F) << 8) | (d[o + 1] & 255);
                if (!jumped) pos[0] = o + 2;
                jumped = true; o = ptr; continue;
            }
            o++;
            try { sb.append(new String(d, o, l, "UTF-8")).append('.'); } catch (Exception e) {}
            o += l;
        }
        if (!jumped) pos[0] = o;
        if (sb.length() > 0) sb.setLength(sb.length() - 1);
        return sb.toString();
    }

    static String tag(String t, String tag) {
        int i = t.indexOf("<" + tag + ">");
        if (i < 0) return null;
        int j = t.indexOf("</" + tag + ">", i);
        return j < 0 ? null : t.substring(i + tag.length() + 2, j).trim();
    }

    static String jsonVal(String t, String key) {
        int i = t.indexOf("\"" + key + "\"");
        if (i < 0) return null;
        int c = t.indexOf(':', i);
        if (c < 0) return null;
        int q1 = t.indexOf('"', c + 1);
        int q2 = t.indexOf('"', q1 + 1);
        if (q1 < 0 || q2 < 0) return null;
        return t.substring(q1 + 1, q2);
    }
}
