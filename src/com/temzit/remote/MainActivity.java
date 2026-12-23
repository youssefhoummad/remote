package com.temzit.remote;

import android.app.Activity;
import android.content.Context;
import android.graphics.*;
import android.hardware.ConsumerIrManager;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity {
    static final int NONE = 0, SAM = 1, HAI = 2, STR = 3;
    ConsumerIrManager ir;
    float d;
    Handler h = new Handler(Looper.getMainLooper());
    boolean inRemote = false;

    // key ids
    static final String POWER="power",SRC="src",MUTE="mute",UP="up",DOWN="down",LEFT="left",RIGHT="right",OK="ok",
        MENU="menu",EPG="epg",RED="red",GRN="grn",YEL="yel",BLU="blu",BACK="back",EXIT="exit",VUP="vup",VDN="vdn",CUP="cup",CDN="cdn";

    // Samsung32 (addr 0x07) commands
    int samCode(String k) {
        switch (k) {
            case POWER: return 0x02; case SRC: return 0x01; case MUTE: return 0x0F;
            case UP: return 0x60; case DOWN: return 0x61; case LEFT: return 0x65; case RIGHT: return 0x62; case OK: return 0x68;
            case MENU: return 0x1A; case BACK: return 0x58; case EXIT: return 0x2D; case HOME: return 0x79; case INFO: return 0x1F;
            case VUP: return 0x07; case VDN: return 0x0B; case CUP: return 0x12; case CDN: return 0x10;
        }
        int[] dg = {0x11,0x04,0x05,0x06,0x08,0x09,0x0A,0x0C,0x0D,0x0E};
        return dg[Integer.parseInt(k)];
    }
    // NEC (addr 0x04) commands for Haier
    int haiCode(String k) {
        switch (k) {
            case POWER: return 0x08; case SRC: return 0x0B; case MUTE: return 0x09;
            case UP: return 0x00; case DOWN: return 0x01; case RIGHT: return 0x02; case LEFT: return 0x03; case OK: return 0x44;
            case MENU: return 0x43; case BACK: return 0x1A; case EXIT: return 0x5B;
            case VUP: return 0x02; case VDN: return 0x03; case CUP: return 0x00; case CDN: return 0x01;
        }
        return 0x10 + Integer.parseInt(k);
    }

    static String wsKey(String k) {
        switch (k) {
            case POWER: return "KEY_POWER"; case SRC: return "KEY_SOURCE"; case MUTE: return "KEY_MUTE";
            case UP: return "KEY_UP"; case DOWN: return "KEY_DOWN"; case LEFT: return "KEY_LEFT"; case RIGHT: return "KEY_RIGHT"; case OK: return "KEY_ENTER";
            case MENU: return "KEY_MENU"; case BACK: return "KEY_RETURN"; case EXIT: return "KEY_EXIT"; case HOME: return "KEY_HOME"; case INFO: return "KEY_INFO";
            case VUP: return "KEY_VOLUP"; case VDN: return "KEY_VOLDOWN"; case CUP: return "KEY_CHUP"; case CDN: return "KEY_CHDOWN";
        }
        return "KEY_" + k;
    }

    SamsungWs ws;
    int kindOf(int id) {
        if (id < 10) return id;
        try { return Integer.parseInt(pref("kind_" + id)); } catch (Exception e) { return STR; }
    }
    int curSet = 0, lastPairDev = 0, probeSel = -1, probeIdx = 0; boolean probing = false, probeRun = false, probeFast = false; String probeName = ""; int probeDev = 0; Runnable probeLoop;
    boolean probeResumed = false; int probeSavedTotal = -1, probeLastSaved = -1;
    // when resuming, back up this many codes so whatever was mid-send is sent again
    static final int PROBE_BACK = 4;
    String nameOf(int id) { return id == SAM ? "تلفاز Samsung" : id == HAI ? "تلفاز Haier" : id == STR ? "مستقبل StarSat" : pref("name_" + id); }
    boolean pairing = false;

    String pref(String k) { return getSharedPreferences("p", 0).getString(k, ""); }

    /** Version name read from the installed package, so a label can never go stale. */
    String ver() {
        try {
            android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return pi.versionName == null ? "" : pi.versionName;
        } catch (Exception e) { return ""; }
    }
    /** The probe code saved for this device, or -1. */
    int probeSelOf(int dev) { try { return pref("pc_" + dev).length() > 0 ? Integer.parseInt(pref("pc_" + dev)) : -1; } catch (Exception e) { return -1; } }
    /** The StarSat code set saved for this device, or 0. */
    int setOf(int dev) { try { return pref("set_" + dev).length() > 0 ? Integer.parseInt(pref("set_" + dev)) : 0; } catch (Exception e) { return 0; } }

    // ---------- probe position, kept per device (pi_ = last index sent, pt_ = total at that time) ----------
    int probeSavedIdx(int dev) { try { return Integer.parseInt(pref("pi_" + dev)); } catch (Exception e) { return -1; } }
    int probeSavedTotal(int dev) { try { return Integer.parseInt(pref("pt_" + dev)); } catch (Exception e) { return -1; } }
    void probeSavePos(int dev) {
        getSharedPreferences("p", 0).edit().putString("pi_" + dev, "" + probeIdx).putString("pt_" + dev, "" + Probe.count()).apply();
    }
    void probeClearPos(int dev) { getSharedPreferences("p", 0).edit().remove("pi_" + dev).remove("pt_" + dev).apply(); }
    void probeHistoryAdd(int dev, int idx, String label) {
        String cur = pref("ps_" + dev);
        String entry = idx + "|" + label;
        if (cur.equals(entry) || cur.endsWith("\n" + entry) || cur.contains("\n" + entry + "\n")) return;
        String nv = cur.length() == 0 ? entry : cur + "\n" + entry;
        String[] lines = nv.split("\n");
        if (lines.length > 40) {   // keep the list bounded; oldest entries drop off
            StringBuilder sb = new StringBuilder();
            for (int i = lines.length - 40; i < lines.length; i++) { if (sb.length() > 0) sb.append('\n'); sb.append(lines[i]); }
            nv = sb.toString();
        }
        getSharedPreferences("p", 0).edit().putString("ps_" + dev, nv).apply();
    }
    int probeHistoryCount(int dev) { String c = pref("ps_" + dev); return c.length() == 0 ? 0 : c.split("\n").length; }
    String probeInUse(int dev) {
        String pc = pref("pc_" + dev);
        if (pc.length() > 0) {
            String l = pref("pl_" + dev);
            try { return "كود الفحص رقم " + (Integer.parseInt(pc) + 1) + (l.length() > 0 ? ": " + l : ""); } catch (Exception e) { return "كود فحص محفوظ"; }
        }
        String s = pref("set_" + dev);
        if (s.length() > 0) {
            try { int v = Integer.parseInt(s); return "مجموعة الأكواد رقم " + (v + 1) + (v >= 0 && v < StarSets.count() ? ": " + StarSets.NAME[v] : ""); } catch (Exception e) { return "مجموعة أكواد محفوظة"; }
        }
        return "لا شيء بعد";
    }

    static String rokuKey(String k) {
        switch (k) {
            case POWER: return "Power"; case UP: return "Up"; case DOWN: return "Down"; case LEFT: return "Left"; case RIGHT: return "Right";
            case OK: return "Select"; case BACK: return "Back"; case HOME: return "Home"; case INFO: return "Info";
            case VUP: return "VolumeUp"; case VDN: return "VolumeDown"; case MUTE: return "VolumeMute";
            case CUP: return "ChannelUp"; case CDN: return "ChannelDown";
        }
        return null;
    }

    void send(int dev, String key) {
        String ip = pref("ip_" + dev), pr = pref("pr_" + dev);
        if (ip.length() > 0 && SamsungWs.isPrivate(ip)) {
            if (pr.equals("samsung") && !key.equals(POWER)) {
                if (ws == null || !ws.ip.equals(ip)) { if (ws != null) ws.close(); ws = new SamsungWs(this, ip); }
                if (ws.sendKey(wsKey(key))) { status("WiFi Samsung: " + key); return; }
            } else if (pr.equals("roku")) {
                final String rk = rokuKey(key);
                if (rk != null) {
                    final String fip = ip;
                    new Thread(() -> {
                        java.net.Socket sk = new java.net.Socket();
                        try {
                            sk.connect(new java.net.InetSocketAddress(fip, 8060), 1500);
                            sk.setSoTimeout(1500);
                            sk.getOutputStream().write(("POST /keypress/" + rk + " HTTP/1.1\r\nHost: " + fip + ":8060\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
                            sk.getOutputStream().flush();
                            sk.getInputStream().read();
                        } catch (Exception e) {
                            h.post(() -> status("فشل WiFi Roku، جرب IR"));
                        } finally { try { sk.close(); } catch (Exception e) {} }
                    }).start();
                    status("WiFi Roku: " + rk);
                    return;
                }
            }
        }
        sendIr(kindOf(dev), key);
    }

    TextView statusTv;
    void status(String m) { if (statusTv != null) statusTv.setText(m); }

    int pickFreq() {
        int want = 38000;
        try {
            ConsumerIrManager.CarrierFrequencyRange[] r = ir.getCarrierFrequencies();
            if (r == null || r.length == 0) return want;
            int best = want; long bd = Long.MAX_VALUE;
            for (ConsumerIrManager.CarrierFrequencyRange x : r) {
                int f = want < x.getMinFrequency() ? x.getMinFrequency() : (want > x.getMaxFrequency() ? x.getMaxFrequency() : want);
                long dd = Math.abs((long) f - want);
                if (dd < bd) { bd = dd; best = f; }
            }
            return best;
        } catch (Exception e) { return want; }
    }

    void sendIr(int dev, String key) {
        if (ir == null) { status("لا توجد خدمة الأشعة تحت الحمراء في هذا الهاتف"); Toast.makeText(this, "لا توجد خدمة الأشعة تحت الحمراء في هذا الهاتف", Toast.LENGTH_LONG).show(); return; }
        if (!ir.hasIrEmitter()) {
            status("لم يتم العثور على مرسل الأشعة تحت الحمراء");
            Toast.makeText(this, "لم يتم العثور على مرسل الأشعة تحت الحمراء", Toast.LENGTH_LONG).show();
            return;
        }
        if ((dev == STR || dev == HAI) && probeSelOf(dev) >= 0 && POWER.equals(key)) {
            Probe.setMode(dev == HAI ? 1 : 0);
            int pSel = probeSelOf(dev);
            if (pSel < Probe.count() && transmitProbe(pSel)) status("v" + ver() + " · Power: " + Probe.L.get(pSel).label);
            return;
        }
        int[] p = new int[2 + 64 + 1 + 1];
        int n = 0;
        int a, c;
        int[] sfr = null;
        if (dev == SAM) { a = 0x07; c = samCode(key); p[n++] = 4500; p[n++] = 4500; }
        else if (dev == STR) {
            sfr = StarSets.frame(setOf(dev), key);
            if (probeSelOf(dev) >= 0) { status("الزر غير متوفر: تم حفظ كود الطاقة فقط من الفحص التلقائي"); return; }
            if (sfr == null) { status("هذا الزر غير متوفر في مجموعة الأكواد المختارة"); return; }
            a = sfr[0]; c = sfr[2]; p[n++] = 9000; p[n++] = 4500;
        }
        else { a = 0x04; c = haiCode(key); p[n++] = 9000; p[n++] = 4500; }
        int[] bytes = dev == STR ? sfr : (dev == SAM ? new int[]{a, a, c, (~c) & 0xFF} : new int[]{a, (~a) & 0xFF, c, (~c) & 0xFF});
        for (int b : bytes) for (int i = 0; i < 8; i++) {
            p[n++] = 560;
            p[n++] = ((b >> i) & 1) == 1 ? 1690 : 560;
        }
        p[n++] = 560;
        int v = variant();
        if (v != 1) p[n++] = 40000; // trailing gap keeps the pattern an even number of entries
        int f = pickFreq();
        int[] out = new int[n];
        System.arraycopy(p, 0, out, 0, n);
        if (v == 2) for (int i = 0; i < n; i++) out[i] = (int) Math.round(out[i] * (double) f / 1000000.0);
        try {
            try { ir.transmit(f, out); }
            catch (Exception first) {
                // fallback: retry once with the other pattern length
                int[] alt = (out.length % 2 == 0) ? Arrays.copyOf(out, out.length - 1) : Arrays.copyOf(out, out.length + 1);
                if (alt.length > out.length) alt[alt.length - 1] = v == 2 ? (int) Math.round(40000 * (double) f / 1000000.0) : 40000;
                ir.transmit(f, alt);
            }
            status("v" + ver() + " · IR تم الإرسال: " + key + " (" + f / 1000 + " kHz, وضع " + v + ")");
        } catch (Exception e) {
            String m = "فشل إرسال IR: " + e.getClass().getSimpleName() + (e.getMessage() != null ? " " + e.getMessage() : "");
            status(m);
            Toast.makeText(this, m, Toast.LENGTH_LONG).show();
        }
    }

    int dp(float v) { return Math.round(v * d); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        d = getResources().getDisplayMetrics().density;
        ir = (ConsumerIrManager) getSystemService(Context.CONSUMER_IR_SERVICE);
        Window w = getWindow();
        w.setStatusBarColor(0xFFF7F7F7);
        w.setNavigationBarColor(0xFFF7F7F7);
        w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        String old = pref("sam_ip");
        if (old.length() > 0 && pref("ip_1").length() == 0) getSharedPreferences("p", 0).edit().putString("ip_1", old).putString("pr_1", "samsung").remove("sam_ip").apply();
        showHome();
    }

    @Override public void onBackPressed() {
        if (probing) { stopProbe(); probing = false; if (kindOf(probeDev) == STR) showPair(probeName, probeDev, curSet); else showRemote(probeName, probeDev); return; }
        if (pairing) {
            pairing = false;
            if (pref("set_" + lastPairDev).length() > 0 && kindOf(lastPairDev) == STR) showRemote(nameOf(lastPairDev), lastPairDev); else showHome();
        } else if (inRemote) showHome(); else super.onBackPressed();
    }

    // ---------- Home ----------
    void showHome() {
        inRemote = false; pairing = false;
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFFF7F7F7);
        sv.setFillViewport(true);
        sv.setFitsSystemWindows(true);
        sv.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(12), dp(18), dp(18));
        sv.addView(root);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(8), dp(8), dp(8), 0);
        Key plus = new Key(this, "pluscircle", null, 0, 0xFF000000);
        plus.setOnClickListener(v -> { buzz(); showAdd(); });
        top.addView(plus, new LinearLayout.LayoutParams(dp(48), dp(48)));
        root.addView(top);

        TextView title = new TextView(this);
        title.setText("ريموت");
        title.setTextSize(34);
        title.setTextColor(0xFF000000);
        title.setGravity(Gravity.START);
        title.setPadding(dp(8), dp(32), dp(8), dp(24));
        root.addView(title);

        TextView sec = new TextView(this);
        sec.setText("ريموت IR");
        sec.setTextSize(14);
        sec.setTextColor(0xFF8A93B8);
        sec.setPadding(dp(8), 0, dp(8), dp(10));
        root.addView(sec);

        List<int[]> ids = new ArrayList<>();
        ids.add(new int[]{HAI}); ids.add(new int[]{STR});
        for (String s : pref("custom").split(",")) if (s.length() > 0) { try { ids.add(new int[]{Integer.parseInt(s)}); } catch (Exception e) {} }
        for (int i = 0; i < ids.size(); i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, i == 0 ? 0 : dp(12), 0, 0);
            int id1 = ids.get(i)[0];
            row.addView(card(nameOf(id1), id1), cardLp(true));
            if (i + 1 < ids.size()) { int id2 = ids.get(i + 1)[0]; row.addView(card(nameOf(id2), id2), cardLp(false)); }
            else row.addView(new View(this), cardLp(false));
            root.addView(row);
        }
        TextView ver = new TextView(this);
        ver.setText("الإصدار " + ver());
        ver.setTextSize(12); ver.setTextColor(0xFF9A9A9A); ver.setGravity(Gravity.CENTER);
        ver.setPadding(0, dp(24), 0, 0);
        root.addView(ver, new LinearLayout.LayoutParams(-1, -2));
        setContentView(sv);
    }

    LinearLayout.LayoutParams cardLp(boolean first) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(100) + dp(100), 1);
        lp.setMargins(first ? dp(6) : dp(6), 0, dp(6), 0);
        lp.height = dp(200);
        return lp;
    }

    View card(final String name, final int dev) {
        FrameLayout f = new FrameLayout(this);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(0xFFFFFFFF);
        g.setCornerRadius(dp(28));
        f.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x22000000), g, null));
        f.setClickable(true);
        f.setOnClickListener(v -> showRemote(name, dev));
        if (dev >= 10) f.setOnLongClickListener(v -> { removeDevice(dev); return true; });

        View tv = new Icon(this, 0);
        FrameLayout.LayoutParams l1 = new FrameLayout.LayoutParams(dp(54), dp(36), Gravity.TOP | Gravity.START);
        l1.setMargins(dp(20), dp(36), dp(20), 0);
        f.addView(tv, l1);
        View star = new Icon(this, 1);
        FrameLayout.LayoutParams l2 = new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.TOP | Gravity.END);
        l2.setMargins(dp(20), dp(36), dp(20), 0);
        f.addView(star, l2);

        TextView t = new TextView(this);
        t.setText(name);
        t.setTextSize(15);
        t.setTextColor(0xFF000000);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        FrameLayout.LayoutParams l3 = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        l3.setMargins(dp(20), 0, dp(20), dp(26));
        f.addView(t, l3);
        return f;
    }

    // simple drawn icons: 0 tv, 1 star
    class Icon extends View {
        int kind; Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Icon(Context c, int k) { super(c); kind = k; }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), hh = getHeight();
            if (kind == 0) {
                p.setColor(0xFFC3B4FF); p.setStyle(Paint.Style.FILL);
                c.drawRect(0, 0, w, hh * 0.86f, p);
                p.setColor(0xFF6B6680); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(1));
                c.drawRect(0, 0, w, hh * 0.86f, p);
                p.setStrokeWidth(dp(1.5f));
                c.drawLine(w * 0.1f, hh * 0.95f, w * 0.9f, hh * 0.95f, p);
            } else {
                Path s = new Path();
                for (int i = 0; i < 10; i++) {
                    double ang = -Math.PI / 2 + i * Math.PI / 5;
                    float r = (i % 2 == 0) ? w / 2 : w / 4.6f;
                    float x = w / 2 + (float) Math.cos(ang) * r, y = hh / 2 + 1 + (float) Math.sin(ang) * r;
                    if (i == 0) s.moveTo(x, y); else s.lineTo(x, y);
                }
                s.close();
                p.setStyle(Paint.Style.FILL); p.setColor(0xFFFFB020); p.setStrokeJoin(Paint.Join.ROUND);
                c.drawPath(s, p);
            }
        }
    }

    // ---------- Remote ----------
    static final String HOME="home", INFO="info", ALL="all";

    void showRemote(final String name, final int dev) {
        try {
            showRemote0(name, dev);
        } catch (Throwable e) {
            String msg = e.getClass().getSimpleName() + (e.getMessage() != null ? ": " + e.getMessage() : "");
            LinearLayout root = new LinearLayout(this);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setBackgroundColor(0xFFEEEEEE);
            root.setFitsSystemWindows(true);
            FrameLayout bar = new FrameLayout(this);
            bar.setPadding(dp(8), dp(8), dp(8), dp(8));
            Key back = new Key(this, "chevl", null, 0, 0xFF000000);
            back.setOnClickListener(v -> showHome());
            bar.addView(back, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.START | Gravity.CENTER_VERTICAL));
            TextView t = new TextView(this);
            t.setText(name); t.setTextSize(19); t.setTextColor(0xFF000000); t.setTypeface(Typeface.DEFAULT_BOLD);
            t.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            bar.addView(t, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            root.addView(bar);
            TextView err = new TextView(this);
            err.setText("تعذر بناء أزرار الريموت على هذا الهاتف.\n\nالسبب: " + msg + "\n\nهذه رسالة تشخيص، أرسلها كما هي.");
            err.setTextSize(14); err.setTextColor(0xFFB00020); err.setGravity(Gravity.CENTER);
            err.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            err.setPadding(dp(24), dp(32), dp(24), dp(16));
            root.addView(err, new LinearLayout.LayoutParams(-1, -2));
            setContentView(root);
        }
    }

    void showRemote0(final String name, final int dev) {
        final int kind = kindOf(dev);
        if (kind == STR && pref("set_" + dev).length() == 0) { showPair(name, dev, 0); return; }
        pairing = false;
        Probe.setMode(kind == HAI ? 1 : 0);
        if (kind == STR || kind == HAI) { try { curSet = Integer.parseInt(pref("set_" + dev)); } catch (Exception e) { curSet = 0; } try { probeSel = pref("pc_" + dev).length() > 0 ? Integer.parseInt(pref("pc_" + dev)) : -1; } catch (Exception e) { probeSel = -1; } if (probeSel >= Probe.count()) probeSel = -1; }
        inRemote = true;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFFEEEEEE);
        root.setFitsSystemWindows(true);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        getWindow().setStatusBarColor(0xFFEEEEEE);
        getWindow().setNavigationBarColor(0xFFEEEEEE);

        FrameLayout bar = new FrameLayout(this);
        bar.setPadding(dp(8), dp(8), dp(8), dp(8));
        Key back = new Key(this, "chevl", null, 0, 0xFF000000);
        back.setOnClickListener(v -> showHome());
        bar.addView(back, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.START | Gravity.CENTER_VERTICAL));
        Key dots = new Key(this, "dots3", null, 0, 0xFF000000);
        dots.setOnClickListener(v -> { buzz(); deviceMenu(v, name, dev, kind); });
        bar.addView(dots, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.END | Gravity.CENTER_VERTICAL));
        TextView t = new TextView(this);
        t.setText(name);
        t.setTextSize(19);
        t.setTextColor(0xFF000000);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bar.addView(t, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        root.addView(bar);
        if (kind == SAM && !autoTried && pref("ip_" + dev).length() == 0) {
            autoTried = true;
            discover(name, dev, true);
        }
        View line = new View(this); line.setBackgroundColor(0x11000000);
        root.addView(line, new LinearLayout.LayoutParams(-1, 1));
        statusTv = new TextView(this);
        statusTv.setTextSize(11); statusTv.setTextColor(0xFF777777); statusTv.setGravity(Gravity.CENTER);
        statusTv.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        statusTv.setPadding(dp(8), dp(4), dp(8), 0);
        String stTxt = "v" + ver() + " · " + (ir != null && ir.hasIrEmitter() ? "مرسل IR جاهز" : "لم يتم العثور على مرسل IR في هذا الهاتف");
        if (kind == STR) stTxt += " · " + (probeSel >= 0 ? "كود الفحص رقم " + (probeSel + 1) : "مجموعة الأكواد رقم " + (curSet + 1));
        if (kind == HAI) stTxt += " · " + (probeSel >= 0 ? "كود الفحص رقم " + (probeSel + 1) : "مجموعة Haier NEC (العنوان 04)");
        statusTv.setText(stTxt);
        root.addView(statusTv, new LinearLayout.LayoutParams(-1, -2));
        if (kind == STR) {
            LinearLayout btns = new LinearLayout(this);
            btns.setOrientation(LinearLayout.HORIZONTAL);
            btns.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            btns.setGravity(Gravity.CENTER);
            btns.setPadding(dp(16), dp(6), dp(16), dp(2));
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(0, dp(40), 1);
            pl.setMargins(dp(4), 0, dp(4), 0);
            TextView b1 = pill("مجموعة الأكواد " + (curSet + 1) + "/" + StarSets.count());
            b1.setOnClickListener(v -> showPair(name, dev, curSet));
            btns.addView(b1, pl);
            root.addView(btns, new LinearLayout.LayoutParams(-1, -2));
        }

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        body.setPadding(dp(24), dp(12), dp(24), dp(16));

        final int W = getResources().getDisplayMetrics().widthPixels;
        final int bs = dp(56);
        final int green = 0xFF2DB58A, ink = 0xFF222222, off = 0xFFC8C8C8;

        if (kind == HAI && probeSel >= 0) {
            TextView note = new TextView(this);
            note.setText("زر الطاقة يستخدم كود الفحص المحفوظ، وباقي الأزرار تستخدم مجموعة Haier القياسية (العنوان 04). إذا لم تعمل، افتح القائمة من النقاط الثلاث واختر فحصا تلقائيا.");
            note.setTextSize(11); note.setTextColor(0xFF777777); note.setGravity(Gravity.CENTER);
            note.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            note.setPadding(0, 0, 0, dp(8));
            body.addView(note, new LinearLayout.LayoutParams(-1, -2));
        }

        // row 1: power, source, menu
        LinearLayout r1 = trio();
        r1.addView(slot(circ(dev, POWER, "power", null, bs, 0xFFFFFFFF, green)));
        r1.addView(slot(circ(dev, SRC, kind == STR ? null : "source", kind == STR ? "TV/SAT" : null, bs, 0xFFFFFFFF, ink)));
        r1.addView(slot(circ(dev, MENU, "menu", null, bs, 0xFFFFFFFF, ink)));
        body.addView(r1);
        // row 2
        LinearLayout r2 = trio();
        if (kind == SAM) {
            r2.addView(slot(circ(dev, HOME, "home", null, bs, 0xFFFFFFFF, ink)));
            r2.addView(slot(circ(dev, INFO, "info", null, bs, 0xFFFFFFFF, ink)));
            r2.addView(slot(circ(dev, BACK, "back", null, bs, 0xFFFFFFFF, ink)));
        } else if (kind == HAI) {
            r2.addView(slot(circ(dev, EXIT, "close", null, bs, 0xFFFFFFFF, ink)));
            r2.addView(slot(circ(dev, BACK, "info", null, bs, 0xFFFFFFFF, ink)));
            r2.addView(slot(new View(this)));
        } else {
            r2.addView(slot(circ(dev, EPG, null, "EPG", bs, 0xFFFFFFFF, ink)));
            r2.addView(slot(new View(this)));
            r2.addView(slot(new View(this)));
        }
        body.addView(r2);

        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, 0, 1);
        body.addView(new View(this), sp);

        // d-pad
        int ds = Math.min(dp(300), W - dp(100));
        FrameLayout pad = new FrameLayout(this);
        pad.setBackground(circle(0xFFFFFFFF));
        int k = ds / 3;
        pad.addView(circ(dev, UP, "dot", null, k, 0, 0xFFC8C8C8, true), fl(k, k, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        pad.addView(circ(dev, DOWN, "dot", null, k, 0, 0xFFC8C8C8, true), fl(k, k, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        pad.addView(circ(dev, LEFT, "dot", null, k, 0, 0xFFC8C8C8, true), fl(k, k, Gravity.START | Gravity.CENTER_VERTICAL));
        pad.addView(circ(dev, RIGHT, "dot", null, k, 0, 0xFFC8C8C8, true), fl(k, k, Gravity.END | Gravity.CENTER_VERTICAL));
        int ok = (int) (k * 1.1f);
        pad.addView(circ(dev, OK, null, "OK", ok, 0xFFF7F7F7, ink), fl(ok, ok, Gravity.CENTER));
        body.addView(pad, new LinearLayout.LayoutParams(ds, ds));

        body.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1));

        // bottom: CH rocker / more+mute / VOL rocker
        FrameLayout bot = new FrameLayout(this);
        bot.addView(rocker(dev, CUP, CDN, "CH"), fl(dp(56), dp(190), Gravity.START | Gravity.TOP));
        bot.addView(rocker(dev, VUP, VDN, "VOL"), fl(dp(56), dp(190), Gravity.END | Gravity.TOP));
        Key more = circ(dev, ALL, "dots", null, bs, 0xFFFFFFFF, ink);
        more.setOnTouchListener(null);
        more.setOnClickListener(v -> { buzz(); showMore(dev); });
        FrameLayout.LayoutParams ml = fl(bs, bs, Gravity.START | Gravity.BOTTOM);
        bot.addView(more, ml);
        bot.addView(circ(dev, MUTE, "mute", null, bs, 0xFFFFFFFF, ink), fl(bs, bs, Gravity.END | Gravity.BOTTOM));
        body.addView(bot, new LinearLayout.LayoutParams(-1, dp(206)));

        if (body.getChildCount() < 3) {
            TextView er0 = new TextView(this);
            er0.setText("لم تُضف أزرار الريموت إلى هذه الصفحة. أبلغ عن هذه الحالة مع رقم الإصدار.");
            er0.setTextSize(13); er0.setTextColor(0xFFB00020); er0.setGravity(Gravity.CENTER);
            er0.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            er0.setPadding(dp(16), dp(16), dp(16), dp(16));
            body.addView(er0, new LinearLayout.LayoutParams(-1, -2));
        }

        if (kind == HAI) {
            ScrollView sc = new ScrollView(this);
            sc.setFillViewport(true);
            sc.addView(body);
            root.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1));
        } else {
            root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        }
        setContentView(root);
    }

    // ---------- three-dot menu ----------
    void deviceMenu(View anchor, final String name, final int dev, final int kind) {
        android.widget.PopupMenu pm = new android.widget.PopupMenu(this, anchor);
        pm.getMenu().add(0, 1, 0, "تشخيص IR");
        if (kind == HAI) pm.getMenu().add(0, 2, 1, "فحص تلقائي للأكواد");
        pm.setOnMenuItemClickListener(it -> {
            if (it.getItemId() == 1) { diag(dev); return true; }
            if (it.getItemId() == 2) { showProbe(name, dev, -1); return true; }
            return false;
        });
        pm.show();
    }

    LinearLayout trio() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setPadding(0, dp(6), 0, dp(6));
        return r;
    }
    View slot(View v) {
        FrameLayout f = new FrameLayout(this);
        if (v.getLayoutParams() == null) v.setLayoutParams(new FrameLayout.LayoutParams(dp(56), dp(56)));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(v.getLayoutParams().width, v.getLayoutParams().height, Gravity.CENTER);
        f.addView(v, lp);
        f.setLayoutParams(new LinearLayout.LayoutParams(0, dp(64), 1));
        return f;
    }

    Key circ(int dev, String id, String icon, String label, int size, int bg, int fg) { return circ(dev, id, icon, label, size, bg, fg, false); }
    Key circ(int dev, String id, String icon, String label, int size, int bg, int fg, boolean rep) {
        Key kv = new Key(this, icon, label, bg, fg);
        kv.setOnTouchListener(new RepeatTouch(dev, id, rep));
        kv.setLayoutParams(new FrameLayout.LayoutParams(size, size));
        return kv;
    }

    View rocker(int dev, String up, String dn, String label) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(0xFFFFFFFF);
        g.setCornerRadius(dp(30));
        col.setBackground(g);
        Key u = new Key(this, label.equals("CH") ? "arrowu" : "plus", null, 0, 0xFF222222);
        u.setOnTouchListener(new RepeatTouch(dev, up, true));
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(13);
        t.setTextColor(0xFF222222);
        t.setGravity(Gravity.CENTER);
        Key m = new Key(this, label.equals("CH") ? "arrowd" : "minus", null, 0, 0xFF222222);
        m.setOnTouchListener(new RepeatTouch(dev, dn, true));
        col.addView(u, new LinearLayout.LayoutParams(dp(56), dp(62)));
        col.addView(t);
        col.addView(m, new LinearLayout.LayoutParams(dp(56), dp(62)));
        col.setLayoutParams(new FrameLayout.LayoutParams(dp(56), dp(190)));
        return col;
    }

    void showMore(int dev) {
        int kind = kindOf(dev);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        body.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        body.setPadding(dp(12), dp(16), dp(12), dp(8));
        String[][] nums = {{"1","2","3"},{"4","5","6"},{"7","8","9"}};
        for (String[] rr : nums) {
            LinearLayout r = trio();
            for (String n : rr) r.addView(slot(circ(dev, n, null, n, dp(56), 0xFFEEEEEE, 0xFF222222)));
            body.addView(r);
        }
        LinearLayout r0 = trio();
        r0.addView(slot(new View(this)));
        r0.addView(slot(circ(dev, "0", null, "0", dp(56), 0xFFEEEEEE, 0xFF222222)));
        r0.addView(slot(new View(this)));
        body.addView(r0);
        if (kind == STR) {
            LinearLayout rc = trio();
            int[] cols = {0xFFE53935, 0xFF43A047, 0xFFFDD835, 0xFF1E88E5};
            String[] ids = {RED, GRN, YEL, BLU};
            for (int i = 0; i < 4; i++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1);
                lp.setMargins(dp(6), 0, dp(6), 0);
                Key c = new Key(this, null, null, cols[i], 0xFFFFFFFF);
                c.setOnTouchListener(new RepeatTouch(dev, ids[i], false));
                rc.addView(c, lp);
            }
            body.addView(rc);
        }
        new android.app.AlertDialog.Builder(this).setView(body).show();
    }

    boolean autoTried = false;

    /** Repeating senders that are currently holding a key down. */
    final java.util.Set<RepeatTouch> repeats = new java.util.HashSet<>();

    @Override protected void onPause() {
        super.onPause();
        // a held key or a running probe must not keep firing IR once the app is in the background
        for (RepeatTouch r : new ArrayList<>(repeats)) r.cancel();
        repeats.clear();
        stopProbe();
        probeRun = false;
    }

    @Override protected void onDestroy() {
        stopProbe();
        for (RepeatTouch r : new ArrayList<>(repeats)) r.cancel();
        repeats.clear();
        if (ws != null) { ws.close(); ws = null; }
        super.onDestroy();
    }

    void discover(final String name, final int dev, final boolean silent) {
        Discovery.run(this, list -> {
            List<Discovery.Dev> sams = new ArrayList<>();
            for (Discovery.Dev d : list) if (d.proto.equals("samsung")) sams.add(d);
            if (sams.size() == 1) attach(name, dev, sams.get(0));
        }, h);
    }

    void attach(String name, int dev, Discovery.Dev d) {
        getSharedPreferences("p", 0).edit().putString("ip_" + dev, d.ip).putString("pr_" + dev, d.proto).putString("samtok_" + d.ip, "").remove("sam_token").apply();
        if (ws != null) { ws.close(); ws = null; }
        Toast.makeText(this, "تم ربط " + d.ip + " بالتلفاز: التحكم عبر WiFi", Toast.LENGTH_LONG).show();
        if (inRemote) showRemote(name, dev);
    }

    // ---------- add a device from the home screen ----------
    void showAdd() {
        String[] items = {"بحث تلقائي عن تلفاز أو مستقبل في الشبكة", "إدخال عنوان IP يدويا", "إضافة جهاز يعمل بالأشعة تحت الحمراء فقط"};
        new android.app.AlertDialog.Builder(this).setTitle("إضافة جهاز").setItems(items, (dd, w) -> {
            if (w == 0) scanForAdd();
            else if (w == 1) manualAdd();
            else chooseKind(null);
        }).setNegativeButton("إلغاء", null).show();
    }

    void scanForAdd() {
        Toast.makeText(this, "جاري البحث عن التلفزيونات والمستقبلات، حوالي 15 ثانية...", Toast.LENGTH_LONG).show();
        Discovery.run(this, list -> showResults(list, false), h);
    }

    void manualAdd() {
        final EditText et = new EditText(this);
        et.setHint("192.168.1.x");
        et.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        et.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        new android.app.AlertDialog.Builder(this).setTitle("عنوان IP للجهاز").setView(et)
            .setPositiveButton("متابعة", (dd, w) -> {
                final String ip = et.getText().toString().trim();
                if (!SamsungWs.isPrivate(ip)) { Toast.makeText(this, "العنوان غير صالح، يجب أن يكون عنوانا محليا", Toast.LENGTH_LONG).show(); return; }
                Toast.makeText(this, "جاري فحص الجهاز...", Toast.LENGTH_SHORT).show();
                new Thread(() -> {
                    final Discovery.Dev dv = Discovery.probeOne(ip);
                    h.post(() -> {
                        Discovery.Dev x = dv;
                        if (x == null) { x = new Discovery.Dev(); x.ip = ip; Toast.makeText(this, "لا يوجد رد من هذا العنوان، تم حفظه فقط", Toast.LENGTH_LONG).show(); }
                        chooseKind(x);
                    });
                }).start();
            }).setNegativeButton("إلغاء", null).show();
    }

    void showResults(final List<Discovery.Dev> all, final boolean showAll) {
        final List<Discovery.Dev> list = new ArrayList<>();
        int hidden = 0;
        for (Discovery.Dev d : all) { if (showAll || d.tv) list.add(d); else hidden++; }
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this);
        if (list.isEmpty()) {
            b.setTitle("لم يتم التعرف على أي تلفاز أو مستقبل")
             .setMessage(all.isEmpty()
                ? "لا يوجد أي جهاز رد على الفحص. تأكد أن الهاتف والجهاز على نفس الشبكة (ليس شبكة الضيوف) وأن عزل الأجهزة في الراوتر مغلق، أو أدخل العنوان يدويا."
                : "وجدت " + all.size() + " جهازا على الشبكة لكن لا شيء منها يبدو تلفازا أو مستقبلا. يمكنك عرض الكل أو إدخال العنوان يدويا.");
            b.setPositiveButton("إدخال IP", (dd, w) -> manualAdd());
        } else {
            final String[] items = new String[list.size()];
            for (int i = 0; i < items.length; i++) items[i] = list.get(i).label();
            b.setTitle((showAll ? "كل الأجهزة (" : "التلفزيونات والمستقبلات (") + items.length + ")")
             .setItems(items, (dd, w) -> chooseKind(list.get(w)));
        }
        if (!showAll && hidden > 0) b.setNeutralButton("عرض الكل (" + all.size() + ")", (dd, w) -> showResults(all, true));
        b.setNegativeButton("إغلاق", null).show();
    }

    void chooseKind(final Discovery.Dev d) {
        final String[] kinds = {"تلفاز Samsung", "تلفاز Haier", "مستقبل StarSat"};
        final int[] ids = {SAM, HAI, STR};
        new android.app.AlertDialog.Builder(this).setTitle("نوع الجهاز (لاختيار أكواد IR)").setItems(kinds, (dd, w) -> {
            final int kind = ids[w];
            final EditText et = new EditText(this);
            String dn = d != null && d.name.length() > 0 ? d.name : kinds[w];
            et.setText(dn);
            new android.app.AlertDialog.Builder(this).setTitle("اسم الجهاز").setView(et)
                .setPositiveButton("إضافة", (d2, w2) -> createDevice(et.getText().toString().trim().length() > 0 ? et.getText().toString().trim() : kinds[w], kind, d))
                .setNegativeButton("إلغاء", null).show();
        }).setNegativeButton("إلغاء", null).show();
    }

    void createDevice(String name, int kind, Discovery.Dev d) {
        android.content.SharedPreferences sp = getSharedPreferences("p", 0);
        int id = sp.getInt("nextid", 10);
        String custom = sp.getString("custom", "");
        android.content.SharedPreferences.Editor ed = sp.edit();
        ed.putInt("nextid", id + 1).putString("custom", custom.length() == 0 ? "" + id : custom + "," + id)
          .putString("name_" + id, name).putString("kind_" + id, "" + kind);
        if (d != null) ed.putString("ip_" + id, d.ip).putString("pr_" + id, d.proto);
        ed.apply();
        showRemote(name, id);
    }

    void removeDevice(final int id) {
        new android.app.AlertDialog.Builder(this).setMessage("حذف هذا الجهاز؟")
            .setPositiveButton("حذف", (dd, w) -> {
                android.content.SharedPreferences sp = getSharedPreferences("p", 0);
                StringBuilder sb = new StringBuilder();
                for (String s : sp.getString("custom", "").split(",")) if (s.length() > 0 && !s.equals("" + id)) { if (sb.length() > 0) sb.append(","); sb.append(s); }
                android.content.SharedPreferences.Editor ed = sp.edit();
                ed.putString("custom", sb.toString());
                // every per-device value goes with the device, so nothing stale can come back
                for (String k : new String[]{"name_", "kind_", "ip_", "pr_", "set_", "pc_", "pl_", "pi_", "pt_", "ps_"})
                    ed.remove(k + id);
                ed.apply();
                if (ws != null) { ws.close(); ws = null; }
                showHome();
            }).setNegativeButton("إلغاء", null).show();
    }

    // ---------- code-set pairing (StarSat) ----------
    void showPair(final String name, final int dev, final int idx0) {
        inRemote = true; pairing = true; lastPairDev = dev;
        final int idx = ((idx0 % StarSets.count()) + StarSets.count()) % StarSets.count();
        curSet = idx;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFFF7F7F7);
        root.setFitsSystemWindows(true);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        getWindow().setStatusBarColor(0xFFF7F7F7);
        getWindow().setNavigationBarColor(0xFFF7F7F7);

        FrameLayout bar = new FrameLayout(this);
        bar.setPadding(dp(8), dp(8), dp(8), dp(8));
        Key back = new Key(this, "arrowl2", null, 0, 0xFF000000);
        back.setOnClickListener(v -> onBackPressed());
        bar.addView(back, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.START | Gravity.CENTER_VERTICAL));
        TextView t = new TextView(this);
        t.setText(name); t.setTextSize(18); t.setTextColor(0xFF000000);
        t.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bar.addView(t, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        root.addView(bar);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        body.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        body.setPadding(dp(24), dp(48), dp(24), dp(16));

        TextView ins = new TextView(this);
        ins.setText("قم بتوجيه جهاز الريموت إلى المستقبل وانقر على الزر.\nكن متأكدا من استجابة المستقبل.");
        ins.setTextSize(18); ins.setTextColor(0xFF000000); ins.setGravity(Gravity.CENTER);
        body.addView(ins, new LinearLayout.LayoutParams(-1, -2));

        TextView cnt = new TextView(this);
        cnt.setText("التحقق من الإعدادات المتاحة " + (idx + 1) + "/" + StarSets.count());
        cnt.setTextSize(14); cnt.setTextColor(0xFF1E88E5); cnt.setGravity(Gravity.CENTER);
        cnt.setPadding(0, dp(24), 0, 0);
        body.addView(cnt, new LinearLayout.LayoutParams(-1, -2));

        TextView nm = new TextView(this);
        nm.setText(StarSets.NAME[idx] + (StarSets.GUESS[idx] ? "  (تخمين)" : ""));
        nm.setTextSize(11); nm.setTextColor(0xFF8A8A8A); nm.setGravity(Gravity.CENTER);
        nm.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        nm.setPadding(0, dp(4), 0, 0);
        body.addView(nm, new LinearLayout.LayoutParams(-1, -2));

        int psv = probeSavedIdx(dev);
        int pStart = psv >= 0 ? Math.max(0, psv - PROBE_BACK) : -1;
        TextView auto = pill(pStart >= 0 && pStart < Probe.count() ? "فحص تلقائي (متابعة من " + (pStart + 1) + "/" + Probe.count() + ")" : "فحص تلقائي لكل الأكواد والبروتوكولات");
        auto.setOnClickListener(v -> { buzz(); showProbe(name, dev, -1); });
        LinearLayout.LayoutParams apl = new LinearLayout.LayoutParams(-1, dp(40));
        apl.setMargins(0, dp(14), 0, 0);
        body.addView(auto, apl);

        TextView jumpTo = pill("أدخل رقم كود الفحص مباشرة");
        jumpTo.setOnClickListener(v -> { buzz(); showProbe(name, dev, -1); probeJump(); });
        LinearLayout.LayoutParams jl = new LinearLayout.LayoutParams(-1, dp(40));
        jl.setMargins(0, dp(8), 0, 0);
        body.addView(jumpTo, jl);

        FrameLayout row = new FrameLayout(this);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        Key pw = new Key(this, "power", null, 0xFF10CC96, 0xFFFFFFFF);
        pw.setOnTouchListener(new RepeatTouch(dev, POWER, false));
        int big = dp(150);
        row.addView(pw, fl(big, big, Gravity.CENTER));
        Key prev = new Key(this, "chevl", null, 0xFFE0E0E0, 0xFF777777);
        prev.setOnClickListener(v -> { buzz(); showPair(name, dev, idx - 1); });
        row.addView(prev, fl(dp(52), dp(52), Gravity.START | Gravity.CENTER_VERTICAL));
        Key next = new Key(this, "chevr", null, 0xFFE0E0E0, 0xFF777777);
        next.setOnClickListener(v -> { buzz(); showPair(name, dev, idx + 1); });
        row.addView(next, fl(dp(52), dp(52), Gravity.END | Gravity.CENTER_VERTICAL));
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, dp(190));
        rl.setMargins(0, dp(36), 0, 0);
        body.addView(row, rl);

        TextView pl = new TextView(this);
        pl.setText("الطاقة"); pl.setTextSize(13); pl.setTextColor(0xFF777777); pl.setGravity(Gravity.CENTER);
        body.addView(pl, new LinearLayout.LayoutParams(-1, -2));

        statusTv = new TextView(this);
        statusTv.setTextSize(11); statusTv.setTextColor(0xFF777777); statusTv.setGravity(Gravity.CENTER);
        statusTv.setPadding(0, dp(12), 0, 0);
        statusTv.setText("v" + ver() + " · " + (ir != null && ir.hasIrEmitter() ? "مرسل IR جاهز" : "لم يتم العثور على مرسل IR في هذا الهاتف"));
        body.addView(statusTv, new LinearLayout.LayoutParams(-1, -2));

        body.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1));
        TextView ok = new TextView(this);
        ok.setText("نعم، استجاب المستقبل");
        ok.setTextSize(16); ok.setTextColor(0xFFFFFFFF); ok.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(0xFF10CC96); g.setCornerRadius(dp(28)); ok.setBackground(g);
        ok.setOnClickListener(v -> {
            getSharedPreferences("p", 0).edit().putString("set_" + dev, "" + idx).remove("pc_" + dev).apply();
            Toast.makeText(this, "تم حفظ مجموعة الأكواد " + (idx + 1), Toast.LENGTH_SHORT).show();
            showRemote(name, dev);
        });
        body.addView(ok, new LinearLayout.LayoutParams(-1, dp(52)));
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }

    // ---------- auto probe (StarSat) ----------
    boolean transmitProbe(int i) {
        if (ir == null || !ir.hasIrEmitter()) { status("لم يتم العثور على مرسل الأشعة تحت الحمراء"); return false; }
        Probe.C c = Probe.L.get(i);
        int[] pat = Probe.pattern(i);
        int want = Probe.freq(c), f = want;
        try {
            ConsumerIrManager.CarrierFrequencyRange[] r = ir.getCarrierFrequencies();
            if (r != null && r.length > 0) {
                long bd = Long.MAX_VALUE;
                for (ConsumerIrManager.CarrierFrequencyRange x : r) {
                    int ff = want < x.getMinFrequency() ? x.getMinFrequency() : (want > x.getMaxFrequency() ? x.getMaxFrequency() : want);
                    long dd = Math.abs((long) ff - want);
                    if (dd < bd) { bd = dd; f = ff; }
                }
            }
        } catch (Exception e) {}
        if (variant() == 2) for (int k = 0; k < pat.length; k++) pat[k] = (int) Math.round(pat[k] * (double) f / 1000000.0);
        try {
            try { ir.transmit(f, pat); }
            catch (Exception first) {
                int[] alt = (pat.length % 2 == 0) ? Arrays.copyOf(pat, pat.length - 1) : Arrays.copyOf(pat, pat.length + 1);
                if (alt.length > pat.length) alt[alt.length - 1] = 40000;
                ir.transmit(f, alt);
            }
            return true;
        } catch (Exception e) {
            status("فشل إرسال IR: " + e.getClass().getSimpleName() + (e.getMessage() != null ? " " + e.getMessage() : ""));
            return false;
        }
    }

    void stopProbe() { probeRun = false; if (probeLoop != null) h.removeCallbacks(probeLoop); }

    TextView probeCnt, probeLbl, probePhase, probePlay, probeResume, probeUsing;

    void probeShow() {
        int n = Probe.count();
        probeCnt.setText("الاختبار " + (probeIdx + 1) + "/" + n);
        probePhase.setText(Probe.PHASE[Probe.phaseOf(probeIdx)]);
        probeLbl.setText(Probe.L.get(probeIdx).label);
        probePlay.setText(probeRun ? "إيقاف مؤقت" : "تشغيل");
        int sv = probeSavedIdx(probeDev);
        if (probeResume != null) {
            String s;
            if (probeResumed) {
                int from = Math.max(0, (sv >= 0 ? sv : 0) - PROBE_BACK);
                s = "هذه الجلسة تابعت من الموضع المحفوظ ولم تبدأ من 1: تبدأ من الاختبار " + (from + 1) + "/" + n
                    + ". آخر اختبار أُرسل كان " + (probeLastSaved + 1) + "، فرجعت " + (probeLastSaved - from) + " أكواد قبلها للتأكيد.";
                if (probeSavedTotal > 0 && probeSavedTotal != n) s += " (العدد المحفوظ سابقا: " + probeSavedTotal + ")";
            } else if (sv >= 0) {
                s = "بدأت من جديد من الاختبار 1/" + n + ". الموضع المحفوظ السابق: " + (sv + 1);
            } else {
                s = "بدأت من جديد من الاختبار 1/" + n + ". لا يوجد موضع محفوظ لهذا الجهاز.";
            }
            probeResume.setText(s);
        }
        if (probeUsing != null) probeUsing.setText("الكود المستخدم الآن لهذا الجهاز: " + probeInUse(probeDev) + " · الأكواد المحفوظة: " + probeHistoryCount(probeDev));
    }

    void probeStep(int delta) {
        int n = Probe.count();
        probeIdx = ((probeIdx + delta) % n + n) % n;
        probeShow();
    }

    void probeSendNow() { if (transmitProbe(probeIdx)) probeSavePos(probeDev); }

    void probeStart() {
        stopProbe();
        probeRun = true;
        probeLoop = new Runnable() { public void run() {
            if (!probeRun || !probing) return;
            buzz();
            probeSendNow();
            probeShow();
            if (probeIdx >= Probe.count() - 1) { probeRun = false; probeShow(); Toast.makeText(MainActivity.this, "انتهت كل الاختبارات", Toast.LENGTH_LONG).show(); return; }
            probeIdx++;
            h.postDelayed(this, probeFast ? 500 : 1000);
        } };
        probeLoop.run();
        probeShow();
    }

    void probeJump() {
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        final android.widget.EditText et = new android.widget.EditText(this);
        et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        et.setHint("رقم من 1 إلى " + Probe.count());
        box.addView(et);
        final String[] items = new String[Probe.PHASE.length];
        for (int i = 0; i < items.length; i++) items[i] = (Probe.START[i] + 1) + " : " + Probe.PHASE[i] + " (" + (Probe.START[i + 1] - Probe.START[i]) + ")";
        new android.app.AlertDialog.Builder(this).setTitle("متابعة من رقم").setView(box)
            .setPositiveButton("انتقل", (d, w) -> {
                try { int v = Integer.parseInt(et.getText().toString().trim()); probeIdx = Math.max(0, Math.min(Probe.count() - 1, v - 1)); probeShow(); } catch (Exception e) {}
            })
            .setNeutralButton("المراحل", (d, w) -> new android.app.AlertDialog.Builder(this).setTitle("المراحل").setItems(items, (d2, which) -> { probeIdx = Probe.START[which]; probeShow(); }).show())
            .setNegativeButton("إلغاء", null).show();
    }

    void probeSave(final String name, final int dev) {
        final Probe.C c = Probe.L.get(probeIdx);
        final int idx = probeIdx;
        new android.app.AlertDialog.Builder(this).setTitle("حفظ الاختبار " + (idx + 1))
            .setMessage(c.label + "\n\nاضغط اختبار لإعادة إرسال هذا الكود للتأكد قبل الحفظ.")
            .setPositiveButton("حفظ", (d, w) -> {
                android.content.SharedPreferences.Editor ed = getSharedPreferences("p", 0).edit();
                if (Probe.MODE == 0 && (c.phase == 0 || c.phase == 2)) { ed.putString("set_" + dev, "" + c.d).remove("pc_" + dev).apply(); probeHistoryAdd(dev, idx, "مجموعة " + (c.d + 1)); }
                else {
                    if (pref("set_" + dev).length() == 0) ed.putString("set_" + dev, "0");
                    ed.putString("pc_" + dev, "" + idx).putString("pl_" + dev, c.label).apply();
                    probeHistoryAdd(dev, idx, c.label);
                }
                probing = false; pairing = false; probeRun = false;
                Toast.makeText(this, "تم الحفظ: " + c.label, Toast.LENGTH_LONG).show();
                showRemote(name, dev);
                status("تم حفظ: " + c.label);
            })
            .setNeutralButton("اختبار", (d, w) -> { probeSendNow(); probeSave(name, dev); })
            .setNegativeButton("إلغاء", null).show();
    }

    void showProbe(final String name, final int dev, int start) {
        probing = true; pairing = true; probeName = name; probeDev = dev; stopProbe();
        Probe.setMode(kindOf(dev) == HAI ? 1 : 0);
        int nAll = Probe.count();
        if (start < 0) {
            int sv = probeSavedIdx(dev);
            if (sv >= 0 && sv < nAll) { probeIdx = Math.max(0, sv - PROBE_BACK); probeResumed = true; probeLastSaved = sv; } else { probeIdx = 0; probeResumed = false; probeLastSaved = -1; }
            probeSavedTotal = probeSavedTotal(dev);
        } else {
            probeIdx = Math.max(0, Math.min(nAll - 1, start));
            probeResumed = false;
            probeLastSaved = probeSavedIdx(dev);
            probeSavedTotal = probeSavedTotal(dev);
        }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFFF7F7F7);
        root.setFitsSystemWindows(true);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        FrameLayout bar = new FrameLayout(this);
        bar.setPadding(dp(8), dp(8), dp(8), dp(8));
        Key back = new Key(this, "arrowl2", null, 0, 0xFF000000);
        back.setOnClickListener(v -> onBackPressed());
        bar.addView(back, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.START | Gravity.CENTER_VERTICAL));
        TextView t = new TextView(this);
        t.setText("فحص تلقائي · " + name); t.setTextSize(18); t.setTextColor(0xFF000000);
        t.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bar.addView(t, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        root.addView(bar);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        body.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        body.setPadding(dp(24), dp(16), dp(24), dp(16));

        TextView ins = new TextView(this);
        ins.setText("وجّه الهاتف إلى المستقبل وشغّل الفحص. عندما يستجيب المستقبل اضغط إيقاف مؤقت، ثم ارجع خطوة أو خطوتين بالسهم واضغط الزر الأخضر حتى تجد الكود الذي يشغّله، ثم اضغط حفظ.");
        ins.setTextSize(14); ins.setTextColor(0xFF000000); ins.setGravity(Gravity.CENTER);
        body.addView(ins, new LinearLayout.LayoutParams(-1, -2));

        probeResume = new TextView(this);
        probeResume.setTextSize(12); probeResume.setTextColor(0xFF1B5E20); probeResume.setGravity(Gravity.CENTER);
        probeResume.setPadding(0, dp(8), 0, 0);
        body.addView(probeResume, new LinearLayout.LayoutParams(-1, -2));
        probeUsing = new TextView(this);
        probeUsing.setTextSize(11); probeUsing.setTextColor(0xFF777777); probeUsing.setGravity(Gravity.CENTER);
        probeUsing.setPadding(0, dp(2), 0, 0);
        body.addView(probeUsing, new LinearLayout.LayoutParams(-1, -2));

        probeCnt = new TextView(this);
        probeCnt.setTextSize(18); probeCnt.setTextColor(0xFF1E88E5); probeCnt.setGravity(Gravity.CENTER);
        probeCnt.setPadding(0, dp(16), 0, 0);
        body.addView(probeCnt, new LinearLayout.LayoutParams(-1, -2));
        probePhase = new TextView(this);
        probePhase.setTextSize(13); probePhase.setTextColor(0xFF444444); probePhase.setGravity(Gravity.CENTER);
        probePhase.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        body.addView(probePhase, new LinearLayout.LayoutParams(-1, -2));
        probeLbl = new TextView(this);
        probeLbl.setTextSize(12); probeLbl.setTextColor(0xFF8A8A8A); probeLbl.setGravity(Gravity.CENTER);
        probeLbl.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        body.addView(probeLbl, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout row = new FrameLayout(this);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        Key pw = new Key(this, "power", null, 0xFF10CC96, 0xFFFFFFFF);
        pw.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { v.setPressed(true); buzz(); probeSendNow(); }
            else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) v.setPressed(false);
            return true;
        });
        int big = dp(130);
        row.addView(pw, fl(big, big, Gravity.CENTER));
        Key prev = new Key(this, "chevl", null, 0xFFE0E0E0, 0xFF777777);
        prev.setOnClickListener(v -> { buzz(); probeStep(-1); });
        row.addView(prev, fl(dp(52), dp(52), Gravity.START | Gravity.CENTER_VERTICAL));
        Key next = new Key(this, "chevr", null, 0xFFE0E0E0, 0xFF777777);
        next.setOnClickListener(v -> { buzz(); probeStep(1); });
        row.addView(next, fl(dp(52), dp(52), Gravity.END | Gravity.CENTER_VERTICAL));
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, dp(160));
        rl.setMargins(0, dp(16), 0, 0);
        body.addView(row, rl);

        LinearLayout ctl = new LinearLayout(this);
        ctl.setOrientation(LinearLayout.HORIZONTAL);
        ctl.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        probePlay = pill("تشغيل");
        probePlay.setOnClickListener(v -> { buzz(); if (probeRun) { stopProbe(); probeShow(); } else probeStart(); });
        TextView jump = pill("متابعة من رقم");
        jump.setOnClickListener(v -> { buzz(); stopProbe(); probeShow(); probeJump(); });
        final TextView speed = pill(probeFast ? "السرعة: 2 في الثانية" : "السرعة: 1 في الثانية");
        speed.setOnClickListener(v -> { buzz(); probeFast = !probeFast; speed.setText(probeFast ? "السرعة: 2 في الثانية" : "السرعة: 1 في الثانية"); });
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, dp(40), 1);
        cp.setMargins(dp(3), 0, dp(3), 0);
        ctl.addView(probePlay, cp); ctl.addView(jump, cp); ctl.addView(speed, cp);
        body.addView(ctl, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout ctl2 = new LinearLayout(this);
        ctl2.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView fresh = pill("بدء من جديد من الاختبار 1");
        fresh.setTextColor(0xFFB00020);
        fresh.setOnClickListener(v -> { buzz(); stopProbe(); probeShow();
            new android.app.AlertDialog.Builder(this).setTitle("بدء من جديد")
                .setMessage("سيُمسح الموضع المحفوظ لهذا الجهاز ويعود الفحص إلى الاختبار 1. الأكواد المحفوظة لا تُمسح.")
                .setPositiveButton("امسح وابدأ من 1", (d, w) -> { probeClearPos(dev); probeIdx = 0; probeResumed = false; probeSavedTotal = -1; probeLastSaved = -1; probeShow(); Toast.makeText(this, "تم مسح الموضع المحفوظ", Toast.LENGTH_SHORT).show(); })
                .setNegativeButton("إلغاء", null).show(); });
        LinearLayout.LayoutParams cp2 = new LinearLayout.LayoutParams(-1, dp(40));
        cp2.setMargins(0, dp(8), 0, 0);
        ctl2.addView(fresh, cp2);
        body.addView(ctl2, new LinearLayout.LayoutParams(-1, -2));

        statusTv = new TextView(this);
        statusTv.setTextSize(11); statusTv.setTextColor(0xFF777777); statusTv.setGravity(Gravity.CENTER);
        statusTv.setPadding(0, dp(10), 0, 0);
        statusTv.setText("v" + ver() + " · كل اختبار يرسل زر الطاقة فقط · الموضع محفوظ تلقائيا لكل جهاز");
        body.addView(statusTv, new LinearLayout.LayoutParams(-1, -2));

        body.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1));
        TextView ok = new TextView(this);
        ok.setText("استجاب، احفظ هذا الكود");
        ok.setTextSize(16); ok.setTextColor(0xFFFFFFFF); ok.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(0xFF10CC96); g.setCornerRadius(dp(28)); ok.setBackground(g);
        ok.setOnClickListener(v -> { buzz(); stopProbe(); probeShow(); probeSave(name, dev); });
        body.addView(ok, new LinearLayout.LayoutParams(-1, dp(52)));
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        probeShow();
    }

    TextView pill(String t) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextSize(14); v.setTextColor(0xFF4F378B); v.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(0xFFE8DEF8); g.setCornerRadius(dp(20)); v.setBackground(g);
        return v;
    }

    int variant() { return getSharedPreferences("p", 0).getInt("irv8", 0); }
    static final String[] VNAMES = {"عادي (ميكروثانية، عدد زوجي)", "عدد فردي (بدون فراغ أخير)", "وحدات دورات الموجة الحاملة"};

    void diag(final int dev) {
        StringBuilder sb = new StringBuilder();
        sb.append("الإصدار: ").append(ver()).append("\nالهاتف: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL).append("\nأندرويد: ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        sb.append("خدمة IR: ").append(ir == null ? "غير موجودة" : "موجودة").append("\n");
        sb.append("مرسل IR: ").append(ir != null && ir.hasIrEmitter() ? "موجود" : "غير موجود").append("\n");
        try {
            if (ir == null) sb.append("الترددات: لا توجد خدمة IR\n");
            else {
                ConsumerIrManager.CarrierFrequencyRange[] r = ir.getCarrierFrequencies();
                if (r == null || r.length == 0) sb.append("الترددات: لا شيء\n");
                else for (ConsumerIrManager.CarrierFrequencyRange x : r) sb.append("الترددات: ").append(x.getMinFrequency()).append(" - ").append(x.getMaxFrequency()).append(" Hz\n");
            }
        } catch (Exception e) { sb.append("الترددات: خطأ ").append(e.getClass().getSimpleName()).append("\n"); }
        sb.append("الوضع الحالي: ").append(VNAMES[variant()]).append("\n\nإذا لم يستجب الجهاز جرب وضعا آخر ثم اضغط اختبار (زر التشغيل).");
        new android.app.AlertDialog.Builder(this).setTitle("تشخيص IR").setMessage(sb.toString())
            .setPositiveButton("اختبار", (d, w) -> { sendIr(kindOf(dev), POWER); })
            .setNeutralButton("تغيير الوضع", (d, w) -> {
                int nv = (variant() + 1) % 3;
                getSharedPreferences("p", 0).edit().putInt("irv8", nv).apply();
                status("v" + ver() + " · وضع IR: " + VNAMES[nv]);
                Toast.makeText(this, "الوضع: " + VNAMES[nv], Toast.LENGTH_LONG).show();
            })
            .setNegativeButton("إغلاق", null).show();
    }

    void buzz() {
        boolean done = false;
        try {
            Vibrator vb;
            if (Build.VERSION.SDK_INT >= 31) {
                android.os.VibratorManager vm = (android.os.VibratorManager) getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                vb = vm == null ? null : vm.getDefaultVibrator();
            } else vb = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (vb != null && vb.hasVibrator()) {
                android.media.AudioAttributes aa = new android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
                vb.vibrate(VibrationEffect.createOneShot(40, 255), aa);
                done = true;
            }
        } catch (Throwable t) {}
        try {
            getWindow().getDecorView().performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY,
                android.view.HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING | android.view.HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
        } catch (Throwable t) {}
    }

    FrameLayout.LayoutParams fl(int w, int hh, int g) { return new FrameLayout.LayoutParams(w, hh, g); }
    android.graphics.drawable.GradientDrawable circle(int color) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }

    class RepeatTouch implements View.OnTouchListener {
        int dev; String id; boolean rep; Runnable loop;
        RepeatTouch(int dev, String id, boolean rep) { this.dev = dev; this.id = id; this.rep = rep; }
        /** Stop the repeating sender (screen change, app paused, key removed). */
        void cancel() { if (loop != null) { h.removeCallbacks(loop); loop = null; } repeats.remove(this); }
        @Override public boolean onTouch(final View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.setPressed(true);
                    buzz();
                    send(dev, id);
                    if (rep) {
                        cancel();
                        repeats.add(this);
                        loop = new Runnable() { public void run() { send(dev, id); h.postDelayed(this, 130); } };
                        h.postDelayed(loop, 450);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    cancel();
                    return true;
            }
            return true;
        }
    }

    class Key extends View {
        String icon, label; int bg, fg; Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Key(Context c, String icon, String label, int bg, int fg) { super(c); this.icon = icon; this.label = label; this.bg = bg; this.fg = fg; }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), hh = getHeight(), cx = w / 2, cy = hh / 2;
            boolean round = bg == 0 || (icon != null && icon.equals("power"));
            p.setStyle(Paint.Style.FILL);
            if (bg != 0) {
                p.setColor(bg);
                if (isPressed()) p.setAlpha(150);
                if (icon == null && label == null) c.drawRoundRect(0, 0, w, hh, hh / 2, hh / 2, p);
                else c.drawCircle(cx, cy, Math.min(w, hh) / 2, p);
            } else if (isPressed()) {
                p.setColor(0x22000000);
                c.drawCircle(cx, cy, Math.min(w, hh) / 2, p);
            }
            p.setColor(fg); p.setAlpha(255);
            boolean big = Math.min(w, hh) > dp(100);
            float s = big ? Math.min(w, hh) / 6f : dp(9);
            if (label != null) {
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(label.length() == 1 ? dp(22) : dp(15));
                if (label.length() > 1 && label.length() <= 5) p.setFakeBoldText(false);
                c.drawText(label, cx, cy - (p.descent() + p.ascent()) / 2, p);
            } else if (icon != null) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(big ? dp(5f) : dp(2.5f)); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
                switch (icon) {
                    case "pluscircle": c.drawCircle(cx, cy, s * 1.5f, p); c.drawLine(cx - s * 0.8f, cy, cx + s * 0.8f, cy, p); c.drawLine(cx, cy - s * 0.8f, cx, cy + s * 0.8f, p); break;
                    case "chevr": { Path q = new Path(); q.moveTo(cx - s * 0.4f, cy - s); q.lineTo(cx + s * 0.5f, cy); q.lineTo(cx - s * 0.4f, cy + s); c.drawPath(q, p); break; }
                    case "arrowl2": c.drawLine(cx - s * 1.2f, cy, cx + s * 1.2f, cy, p); c.drawLine(cx - s * 1.2f, cy, cx - s * 0.2f, cy - s * 0.9f, p); c.drawLine(cx - s * 1.2f, cy, cx - s * 0.2f, cy + s * 0.9f, p); break;
                    case "dot": p.setStyle(Paint.Style.FILL); c.drawCircle(cx, cy, dp(3), p); break;
                    case "dots": p.setStyle(Paint.Style.FILL); for (int i = -1; i <= 1; i++) c.drawCircle(cx + i * dp(8), cy, dp(2), p); break;
                    case "dots3": p.setStyle(Paint.Style.FILL); for (int i = -1; i <= 1; i++) c.drawCircle(cx, cy + i * dp(7), dp(2), p); break;
                    case "menu": for (int i = -1; i <= 1; i += 1) c.drawLine(cx - s, cy + i * dp(6), cx + s, cy + i * dp(6), p); break;
                    case "source": {
                        c.drawLine(cx - s * 0.2f, cy - s, cx + s, cy - s, p); c.drawLine(cx + s, cy - s, cx + s, cy + s, p); c.drawLine(cx + s, cy + s, cx - s * 0.2f, cy + s, p);
                        c.drawLine(cx - s, cy, cx + s * 0.4f, cy, p); c.drawLine(cx, cy - s * 0.45f, cx + s * 0.45f, cy, p); c.drawLine(cx, cy + s * 0.45f, cx + s * 0.45f, cy, p);
                        break; }
                    case "home": {
                        Path hp = new Path(); hp.moveTo(cx - s, cy); hp.lineTo(cx, cy - s); hp.lineTo(cx + s, cy); hp.lineTo(cx + s, cy + s); hp.lineTo(cx - s, cy + s); hp.close(); c.drawPath(hp, p); break; }
                    case "info": c.drawCircle(cx, cy, s, p); p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(dp(12)); p.setFakeBoldText(true); c.drawText("i", cx, cy + dp(4), p); p.setFakeBoldText(false); break;
                    case "back": {
                        Path bp = new Path(); bp.moveTo(cx - s * 0.2f, cy - s * 0.9f); bp.lineTo(cx - s, cy - s * 0.2f); bp.lineTo(cx - s * 0.2f, cy + s * 0.5f);
                        c.drawPath(bp, p); c.drawArc(cx - s, cy - s * 0.2f, cx + s, cy + s, 270, 180, false, p); c.drawLine(cx - s, cy - s * 0.2f, cx, cy - s * 0.2f, p); break; }
                    case "close": c.drawLine(cx - s * 0.8f, cy - s * 0.8f, cx + s * 0.8f, cy + s * 0.8f, p); c.drawLine(cx + s * 0.8f, cy - s * 0.8f, cx - s * 0.8f, cy + s * 0.8f, p); break;
                    case "chevl": { Path q = new Path(); q.moveTo(cx + s * 0.4f, cy - s); q.lineTo(cx - s * 0.5f, cy); q.lineTo(cx + s * 0.4f, cy + s); c.drawPath(q, p); break; }
                    case "power":
                        c.drawArc(cx - s, cy - s, cx + s, cy + s, -60, 300, false, p);
                        c.drawLine(cx, cy - s - dp(1), cx, cy - dp(1), p);
                        break;
                    case "plus": c.drawLine(cx - s, cy, cx + s, cy, p); c.drawLine(cx, cy - s, cx, cy + s, p); break;
                    case "minus": c.drawLine(cx - s, cy, cx + s, cy, p); break;
                    case "mute":
                        Path sp = new Path();
                        sp.moveTo(cx - s, cy - s / 2); sp.lineTo(cx - s / 3, cy - s / 2); sp.lineTo(cx + s / 3, cy - s); sp.lineTo(cx + s / 3, cy + s); sp.lineTo(cx - s / 3, cy + s / 2); sp.lineTo(cx - s, cy + s / 2); sp.close();
                        c.drawPath(sp, p);
                        c.drawLine(cx + s * 0.8f, cy - s / 2, cx + s * 1.5f, cy + s / 2, p);
                        c.drawLine(cx + s * 1.5f, cy - s / 2, cx + s * 0.8f, cy + s / 2, p);
                        break;
                    default:
                        Path a = new Path(); float t = s * 0.8f;
                        switch (icon) {
                            case "arrowu": a.moveTo(cx - t, cy + t / 2); a.lineTo(cx, cy - t / 2); a.lineTo(cx + t, cy + t / 2); break;
                            case "arrowd": a.moveTo(cx - t, cy - t / 2); a.lineTo(cx, cy + t / 2); a.lineTo(cx + t, cy - t / 2); break;
                            case "arrowl": a.moveTo(cx + t / 2, cy - t); a.lineTo(cx - t / 2, cy); a.lineTo(cx + t / 2, cy + t); break;
                            default: a.moveTo(cx - t / 2, cy - t); a.lineTo(cx + t / 2, cy); a.lineTo(cx - t / 2, cy + t); break;
                        }
                        c.drawPath(a, p);
                }
            }
        }
    }
}
