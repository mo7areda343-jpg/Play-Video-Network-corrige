package com.example.mediahub;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Map;

/** Remembers where each file stopped (up to 300 files; the oldest are forgotten first). */
final class ResumeStore {
    private ResumeStore() { }

    private static final String FILE = "mediahub_resume";
    private static final int MAX_ENTRIES = 300;

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences(FILE, Context.MODE_PRIVATE); }

    static long get(Context c, String uri) {
        String v = sp(c).getString(ResumeLogic.key(uri), null);
        if (v == null) return 0L;
        try {
            int bar = v.indexOf('|');
            return Long.parseLong(bar < 0 ? v : v.substring(0, bar));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    static void save(Context c, String uri, long posMs) {
        SharedPreferences p = sp(c);
        p.edit().putString(ResumeLogic.key(uri), posMs + "|" + System.currentTimeMillis()).apply();
        if (p.getAll().size() > MAX_ENTRIES) prune(p);
    }

    static void clear(Context c, String uri) {
        sp(c).edit().remove(ResumeLogic.key(uri)).apply();
    }

    private static void prune(SharedPreferences p) {
        String oldestKey = null;
        long oldest = Long.MAX_VALUE;
        for (Map.Entry<String, ?> e : p.getAll().entrySet()) {
            String v = String.valueOf(e.getValue());
            int bar = v.indexOf('|');
            long t = Long.MAX_VALUE;
            try { if (bar >= 0) t = Long.parseLong(v.substring(bar + 1)); } catch (NumberFormatException ignored) { }
            if (t < oldest) { oldest = t; oldestKey = e.getKey(); }
        }
        if (oldestKey != null) p.edit().remove(oldestKey).apply();
    }
}
