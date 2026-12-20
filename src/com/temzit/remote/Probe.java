package com.temzit.remote;

import java.util.*;

/** Candidate list for the StarSat auto probe. Every candidate is a Power frame. */
class Probe {
    static final int NEC = 0, NEC2 = 1, RC5 = 2, RC6 = 3, RC6A = 4, SIRC = 5, SAM = 6, JVC = 7, SHARP = 8;
    // MODE 0 = StarSat receiver, MODE 1 = Haier TV (same sweep, different known-set phase)
    static int MODE = 0;
    static class C {
        int phase, proto, a, b, c, d; String label;
        C(int phase, int proto, int a, int b, int c, int d, String label) { this.phase = phase; this.proto = proto; this.a = a; this.b = b; this.c = c; this.d = d; this.label = label; }
    }
    static String[] PHASE = new String[10];
    static final List<C> L = new ArrayList<>();
    static int[] START = new int[PHASE.length + 1];

    static synchronized void setMode(int m) {
        if (m == MODE && !L.isEmpty()) return;
        MODE = m;
        L.clear();
        init();
    }

    static String hx(int v) { String s = Integer.toHexString(v & 0xFF).toUpperCase(); return s.length() < 2 ? "0" + s : s; }
    static int rev(int b) { return Integer.reverse(b & 0xFF) >>> 24; }
    static String necLabel(int a0, int a1, int c, int d, String p) { return p + " " + hx(a0) + " " + hx(a1) + " " + hx(c) + " " + hx(d); }

    static synchronized void init() {
        if (!L.isEmpty()) return;
        PHASE[0] = MODE == 1 ? "مجموعات Haier المعروفة (NEC)" : "مجموعات الأكواد المعروفة (NEC)";
        PHASE[1] = "NEC: جدول الأكواد والأوامر الشائعة";
        PHASE[2] = MODE == 1 ? "Haier NEC2 (تكرار الإطار كاملا)" : "NEC2 للمجموعات المعروفة (تكرار الإطار كاملا)";
        PHASE[3] = "RC5";
        PHASE[4] = "RC6 و RC6A";
        PHASE[5] = "Sony SIRC 12/15/20";
        PHASE[6] = "Samsung32";
        PHASE[7] = "JVC";
        PHASE[8] = "Sharp";
        PHASE[9] = "NEC: مسح كل العناوين 0 إلى 255";
        HashSet<String> seen = new HashSet<>();
        int[] cmds = {0x0A, 0xAF, 0xC7, 0x2F, 0xDC, 0x15, 0x08, 0x0B, 0x1C, 0x12, 0x1A, 0x4A, 0x45, 0x46};
        // phase 0: known sets
        if (MODE == 1) {
            // Haier TVs: NEC. Address 04 is the set confirmed on his TV; the rest are common Haier variants.
            int[] haddr = {0x04, 0x00, 0x08, 0x0C, 0x10, 0x20, 0x40, 0x80, 0x02, 0x01, 0x03, 0x34, 0x5C, 0x05};
            int[] hcmd = {0x08, 0x0C, 0x10, 0x02, 0x00, 0x0A, 0x12, 0x1C, 0x1A, 0x40};
            for (int a : haddr) for (int c : hcmd) {
                int b = (~a) & 0xFF;
                if (!seen.add(a + "," + b + "," + c)) continue;
                L.add(new C(0, NEC, a, b, c, -1, necLabel(a, b, c, (~c) & 0xFF, "Haier NEC")));
            }
        } else {
            for (int s = 0; s < StarSets.count(); s++) {
                int[] f = StarSets.frame(s, "POWER");
                if (f == null) continue;
                seen.add(f[0] + "," + f[1] + "," + f[2]);
                L.add(new C(0, NEC, f[0], f[1], f[2], s, "مجموعة " + (s + 1) + ": " + necLabel(f[0], f[1], f[2], f[3], "NEC")));
            }
        }
        START[0] = 0; START[1] = L.size();
        // phase 1: user code table x commands, ordered by likelihood (sum of ranks)
        int[][] uc = {{0x03, 0xFC}, {0x09, 0xBF}, {0x05, 0x05}, {0x02, 0x02}, {0x00, 0xFF}, {0x40, 0x40}, {0x80, 0xFF}, {0xFF, 0x00}, {0x5D, 0x20},
            {0x40, 0xBF}, {0x01, 0xFE}, {0x04, 0xBA}, {0x88, 0xFD}, {0x8E, 0x71}, {0x08, 0x07}};
        List<int[]> addrs = new ArrayList<>();
        HashSet<String> as = new HashSet<>();
        for (int[] u : uc) if (as.add(u[0] + "," + u[1])) addrs.add(u);
        for (int[] u : uc) { int[] r = {rev(u[0]), rev(u[1])}; if (as.add(r[0] + "," + r[1])) addrs.add(new int[]{r[0], r[1], 1}); }
        for (int a : new int[]{0x00, 0x01, 0x02, 0x04, 0x08, 0x10, 0x20, 0x40, 0x80}) if (as.add(a + "," + ((~a) & 0xFF))) addrs.add(new int[]{a, (~a) & 0xFF});
        List<int[]> cl = new ArrayList<>();
        for (int c : cmds) cl.add(new int[]{c, 0});
        for (int c : cmds) cl.add(new int[]{(~c) & 0xFF, 1});
        List<int[]> t = new ArrayList<>();
        for (int i = 0; i < addrs.size(); i++) for (int j = 0; j < cl.size(); j++) t.add(new int[]{i + j, i, j});
        Collections.sort(t, (x, y) -> x[0] != y[0] ? x[0] - y[0] : x[1] - y[1]);
        for (int[] e : t) {
            int[] a = addrs.get(e[1]); int c = cl.get(e[2])[0];
            if (!seen.add(a[0] + "," + a[1] + "," + c)) continue;
            L.add(new C(1, NEC, a[0], a[1], c, 0, necLabel(a[0], a[1], c, ~c, "NEC") + (a.length > 2 ? " (bits reversed)" : "") + (cl.get(e[2])[1] == 1 ? " (inverse cmd)" : "")));
        }
        START[2] = L.size();
        if (MODE == 1) {
            List<C> ph0 = new ArrayList<>();
            for (C c0 : L) if (c0.phase == 0) ph0.add(c0);
            for (C c0 : ph0) L.add(new C(2, NEC2, c0.a, c0.b, c0.c, -1, necLabel(c0.a, c0.b, c0.c, (~c0.c) & 0xFF, "Haier NEC2")));
        } else {
            for (int s = 0; s < StarSets.count(); s++) {
                int[] f = StarSets.frame(s, "POWER");
                if (f != null) L.add(new C(2, NEC2, f[0], f[1], f[2], s, "مجموعة " + (s + 1) + " NEC2: " + necLabel(f[0], f[1], f[2], f[3], "")));
            }
        }
        START[3] = L.size();
        for (int a = 0; a < 32; a++) L.add(new C(3, RC5, a, 12, 0, 0, "RC5 addr " + a + " cmd 12"));
        START[4] = L.size();
        for (int a = 0; a < 32; a++) L.add(new C(4, RC6, a, 12, 0, 0, "RC6 mode0 addr " + a + " cmd 12"));
        L.add(new C(4, RC6A, 0x800F040C, 0, 0, 0, "RC6A 32 bit 800F040C (MCE, guess)"));
        L.add(new C(4, RC6A, 0x800F0415, 0, 0, 0, "RC6A 32 bit 800F0415 (MCE, guess)"));
        START[5] = L.size();
        for (int a = 0; a < 32; a++) L.add(new C(5, SIRC, 12, a, 21, 0, "SIRC 12 bit addr " + a + " cmd 21"));
        for (int a = 0; a < 32; a++) L.add(new C(5, SIRC, 15, a, 21, 0, "SIRC 15 bit addr " + a + " cmd 21"));
        for (int a = 0; a < 32; a++) L.add(new C(5, SIRC, 20, a, 21, 0, "SIRC 20 bit addr " + a + " ext 0 cmd 21"));
        START[6] = L.size();
        HashSet<Integer> sa = new HashSet<>(); List<Integer> sl = new ArrayList<>(); sl.add(0x07); sa.add(0x07);
        for (int[] u : uc) if (sa.add(u[0])) sl.add(u[0]);
        List<Integer> sc = new ArrayList<>(); sc.add(0x02); for (int c : cmds) sc.add(c);
        for (int a : sl) for (int c : sc) L.add(new C(6, SAM, a, c, 0, 0, "Samsung32 addr " + hx(a) + " cmd " + hx(c)));
        START[7] = L.size();
        int[] jc = {0x17, 0x0A, 0xAF, 0x15, 0x12, 0x1C};
        for (int a = 0; a < 16; a++) for (int c : jc) L.add(new C(7, JVC, a, c, 0, 0, "JVC addr " + hx(a) + " cmd " + hx(c)));
        START[8] = L.size();
        int[] shc = {0x16, 0x0B, 0x0A};
        for (int a = 0; a < 32; a++) for (int c : shc) L.add(new C(8, SHARP, a, c, 0, 0, "Sharp addr " + a + " cmd " + hx(c)));
        START[9] = L.size();
        int[] fc = {0x0A, 0x12, 0x1C, 0x08, 0x15, 0xDC};
        for (int c : fc) for (int a = 0; a < 256; a++) if (seen.add(a + "," + ((~a) & 0xFF) + "," + c)) L.add(new C(9, NEC, a, (~a) & 0xFF, c, 0, necLabel(a, ~a, c, ~c, "NEC")));
        START[10] = L.size();
    }
    static int count() { init(); return L.size(); }
    static int phaseOf(int i) { return L.get(i).phase; }
    static int freq(C c) { return c.proto == RC5 || c.proto == RC6 || c.proto == RC6A ? 36000 : c.proto == SIRC ? 40000 : 38000; }

    // ---- pattern builder: alternating mark/space durations, starts with a mark, even length ----
    static class B {
        int[] a = new int[400]; int n = 0; boolean lastMark = false; int total = 0;
        void lv(boolean mark, int us) {
            if (n == 0 && !mark) return;
            if (n > 0 && lastMark == mark) { a[n - 1] += us; }
            else { a[n++] = us; lastMark = mark; }
            total += us;
        }
        void mk(int us) { lv(true, us); } void sp(int us) { lv(false, us); }
        void padTo(int us) { if (total < us) sp(us - total); }
        int[] done() { if (lastMark) sp(40000); return Arrays.copyOf(a, n); }
    }
    static void necBit(B b, int bit) { b.mk(560); b.sp(bit == 1 ? 1690 : 560); }
    static void lsb(B b, int v, int bits, int m0, int s1, int s0) { for (int i = 0; i < bits; i++) { b.mk(m0); b.sp(((v >> i) & 1) == 1 ? s1 : s0); } }
    static void manch(B b, int bit, int t, boolean oneIsMarkFirst) {
        boolean first = (bit == 1) == oneIsMarkFirst;
        b.lv(first, t); b.lv(!first, t);
    }

    static int[] pattern(int i) {
        init();
        C c = L.get(i);
        B b = new B();
        switch (c.proto) {
            case NEC: case NEC2: {
                int[] f = {c.a, c.b, c.c, (~c.c) & 0xFF};
                b.mk(9000); b.sp(4500);
                for (int x : f) lsb(b, x, 8, 560, 1690, 560);
                b.mk(560);
                b.padTo(108000);
                if (c.proto == NEC) { b.mk(9000); b.sp(2250); b.mk(560); }
                else { b.mk(9000); b.sp(4500); for (int x : f) lsb(b, x, 8, 560, 1690, 560); b.mk(560); }
                break;
            }
            case RC5: {
                for (int rep = 0; rep < 2; rep++) {
                    int start = b.total;
                    int[] bits = new int[14]; bits[0] = 1; bits[1] = 1; bits[2] = 0;
                    for (int k = 0; k < 5; k++) bits[3 + k] = (c.a >> (4 - k)) & 1;
                    for (int k = 0; k < 6; k++) bits[8 + k] = (c.b >> (5 - k)) & 1;
                    for (int x : bits) manch(b, x, 889, false);
                    b.padTo(start + 114000);
                }
                break;
            }
            case RC6: case RC6A: {
                for (int rep = 0; rep < 2; rep++) {
                    int start = b.total;
                    b.mk(2664); b.sp(889);
                    manch(b, 1, 444, true);
                    int mode = c.proto == RC6 ? 0 : 6;
                    for (int k = 2; k >= 0; k--) manch(b, (mode >> k) & 1, 444, true);
                    manch(b, 0, 889, true);
                    if (c.proto == RC6) { for (int k = 7; k >= 0; k--) manch(b, (c.a >> k) & 1, 444, true); for (int k = 7; k >= 0; k--) manch(b, (c.b >> k) & 1, 444, true); }
                    else for (int k = 31; k >= 0; k--) manch(b, (c.a >>> k) & 1, 444, true);
                    b.padTo(start + 107000);
                }
                break;
            }
            case SIRC: {
                int bits = c.a;
                for (int rep = 0; rep < 3; rep++) {
                    int start = b.total;
                    b.mk(2400); b.sp(600);
                    int[] vals = bits == 12 ? new int[]{c.c, 7, c.b, 5} : bits == 15 ? new int[]{c.c, 7, c.b, 8} : new int[]{c.c, 7, c.b, 5, 0, 8};
                    for (int k = 0; k < vals.length; k += 2) for (int j = 0; j < vals[k + 1]; j++) { b.mk(((vals[k] >> j) & 1) == 1 ? 1200 : 600); b.sp(600); }
                    b.padTo(start + 45000);
                }
                break;
            }
            case SAM: {
                int[] f = {c.a, c.a, c.b, (~c.b) & 0xFF};
                for (int rep = 0; rep < 2; rep++) {
                    int start = b.total;
                    b.mk(4500); b.sp(4500);
                    for (int x : f) lsb(b, x, 8, 560, 1690, 560);
                    b.mk(560);
                    b.padTo(start + 108000);
                }
                break;
            }
            case JVC: {
                b.mk(8400); b.sp(4200);
                lsb(b, c.a, 8, 526, 1574, 526); lsb(b, c.b, 8, 526, 1574, 526); b.mk(526);
                b.padTo(60000);
                lsb(b, c.a, 8, 526, 1574, 526); lsb(b, c.b, 8, 526, 1574, 526); b.mk(526);
                break;
            }
            case SHARP: {
                for (int rep = 0; rep < 2; rep++) {
                    int start = b.total;
                    int cmd = rep == 0 ? c.b : (~c.b) & 0xFF;
                    lsb(b, c.a, 5, 320, 1680, 680); lsb(b, cmd, 8, 320, 1680, 680);
                    lsb(b, 1, 1, 320, 1680, 680); lsb(b, rep == 0 ? 0 : 1, 1, 320, 1680, 680);
                    b.mk(320);
                    b.padTo(start + 40000);
                }
                break;
            }
        }
        return b.done();
    }
}
