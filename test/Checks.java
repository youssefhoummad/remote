package com.temzit.remote;

import java.util.*;

/** JVM checks for the pure logic: NEC frame building, code-set tables, probe candidate list. */
public class Checks {
    static int fails = 0, checks = 0;

    static void ok(boolean cond, String what) {
        checks++;
        if (!cond) { fails++; System.out.println("FAIL: " + what); }
    }

    /** Decode one NEC frame from a pattern: 9000/4500 header, 32 LSB-first bits, stop mark. */
    static int[] decodeNec(int[] p) {
        if (p.length < 3) return null;
        if (p[0] < 8000 || p[0] > 10000) return null;
        if (p[1] < 4000 || p[1] > 5000) return null;
        int idx = 2;
        int[] out = new int[4];
        for (int b = 0; b < 4; b++) {
            int v = 0;
            for (int bit = 0; bit < 8; bit++) {
                if (idx >= p.length) return null;
                int mark = p[idx++];
                if (mark < 400 || mark > 700) return null;
                int space = idx < p.length ? p[idx++] : 0;
                boolean one = space > 1000 && space < 2000;
                boolean zero = space > 400 && space < 700;
                if (!one && !zero) return null;
                if (one) v |= (1 << bit);
            }
            out[b] = v;
        }
        return out;
    }

    public static void main(String[] a) {
        // ---- StarSat code sets ----
        int sets = StarSets.count();
        ok(sets == StarSets.NAME.length && sets == StarSets.ADDR.length && sets == StarSets.TABLE.length && sets == StarSets.SRC.length && sets == StarSets.GUESS.length,
           "StarSets arrays have equal length");
        int keysChecked = 0;
        for (int s = 0; s < sets; s++) {
            for (String kv : StarSets.TABLE[s].split(";")) {
                int e = kv.indexOf('=');
                ok(e > 0, "table entry has '=' set " + s + " entry " + kv);
                if (e <= 0) continue;
                String key = kv.substring(0, e);
                int[] f = StarSets.frame(s, key);
                ok(f != null && f.length == 4, "frame present for set " + s + " key " + key);
                if (f == null) continue;
                ok((f[2] ^ 0xFF) == f[3], "command inverse correct set " + s + " key " + key);
                for (int b : f) ok(b >= 0 && b <= 255, "byte in range set " + s + " key " + key);
                keysChecked++;
            }
        }
        System.out.println("StarSat: " + sets + " sets, " + keysChecked + " key codes checked");
        ok(StarSets.frame(0, "NO_SUCH_KEY") == null, "unknown key returns null");
        ok(StarSets.frame(-5, "POWER") != null, "negative set index clamps");
        ok(StarSets.frame(999, "POWER") != null, "too-large set index clamps");

        // ---- probe candidates, both modes ----
        for (int mode = 0; mode <= 1; mode++) {
            Probe.setMode(mode);
            int n = Probe.count();
            System.out.println("Probe mode " + mode + ": " + n + " candidates");
            ok(n > 1000, "mode " + mode + " has a full candidate list");
            int necDecoded = 0, necMismatch = 0;
            for (int i = 0; i < n; i++) {
                int[] p = Probe.pattern(i);
                ok(p.length % 2 == 0, "pattern even length at " + i);
                boolean positive = true;
                for (int v : p) if (v <= 0) positive = false;
                ok(positive, "all durations positive at " + i);
                ok(p.length <= 200, "pattern not absurdly long at " + i);
                Probe.C c = Probe.L.get(i);
                if (c.proto == Probe.NEC || c.proto == Probe.NEC2) {
                    int[] d = decodeNec(p);
                    if (d == null) { necMismatch++; }
                    else {
                        necDecoded++;
                        if (d[0] != c.a || d[1] != c.b || d[2] != c.c || d[3] != ((~c.c) & 0xFF)) necMismatch++;
                    }
                }
            }
            ok(necMismatch == 0, "every NEC frame decodes back to its own bytes (mode " + mode + ", mismatches " + necMismatch + ")");
            System.out.println("  NEC frames decoded back: " + necDecoded + ", mismatches " + necMismatch);
            boolean starts = true;
            for (int i = 1; i < Probe.START.length; i++) if (Probe.START[i] < Probe.START[i - 1]) starts = false;
            ok(starts, "phase start offsets are monotonic");
            ok(Probe.START[Probe.PHASE.length] == n, "last phase offset equals the count");
            for (int i = 0; i < n; i++) ok(Probe.phaseOf(i) >= 0 && Probe.phaseOf(i) < Probe.PHASE.length, "phase in range at " + i);
        }
        // Haier mode must start with the code that is known to work on his TV
        Probe.setMode(1);
        Probe.C first = Probe.L.get(0);
        ok(first.a == 0x04 && first.b == 0xFB && first.c == 0x08, "Haier probe starts at NEC 04 FB 08");
        // StarSat mode keeps its documented order and size
        Probe.setMode(0);
        ok(Probe.count() == 2890, "StarSat candidate count stays 2890");
        Probe.setMode(1);
        ok(Probe.count() == 3085, "Haier candidate count stays 3085");

        System.out.println("checks: " + checks + ", failures: " + fails);
        if (fails > 0) System.exit(1);
    }
}
