package com.example.mediahub;

import android.content.Context;
import android.content.SharedPreferences;

/** Reads and writes the user's playback settings (always validated). */
final class Prefs {
    private static final String FILE = "mediahub_prefs";
    private final SharedPreferences prefs;

    Prefs(Context c) {
        this.prefs = sp(c);
    }

    static SharedPreferences sp(Context c) {
        if (c == null) return null;
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    long getLong(String key, long def) {
        return prefs == null ? def : prefs.getLong(key, def);
    }

    String getString(String key, String def) {
        return prefs == null ? def : prefs.getString(key, def);
    }

    void putLong(String key, long val) {
        if (prefs != null) prefs.edit().putLong(key, val).apply();
    }

    void putString(String key, String val) {
        if (prefs == null) return;
        SharedPreferences.Editor ed = prefs.edit();
        if (val == null) ed.remove(key);
        else ed.putString(key, val);
        ed.apply();
    }

    private static long getLongSafe(Context c, String key, long def) {
        SharedPreferences p = sp(c);
        return p == null ? def : p.getLong(key, def);
    }

    private static String getStringSafe(Context c, String key, String def) {
        SharedPreferences p = sp(c);
        return p == null ? def : p.getString(key, def);
    }

    /** Milliseconds before the controls disappear; 0 = never. */
    static long hideDelayMs(Context c) {
        return SettingsModel.sanitize(SettingsModel.HIDE_VALUES,
                getLongSafe(c, SettingsModel.HIDE, SettingsModel.HIDE_DEF), SettingsModel.HIDE_DEF);
    }

    static long seekStepMs(Context c) {
        return SettingsModel.sanitize(SettingsModel.SEEK_VALUES,
                getLongSafe(c, SettingsModel.SEEK, SettingsModel.SEEK_DEF), SettingsModel.SEEK_DEF);
    }

    static int networkCachingMs(Context c) {
        return (int) SettingsModel.sanitize(SettingsModel.CACHE_VALUES,
                getLongSafe(c, SettingsModel.CACHE, SettingsModel.CACHE_DEF), SettingsModel.CACHE_DEF);
    }

    static boolean hwDecoding(Context c) {
        return SettingsModel.sanitize(SettingsModel.BOOL_VALUES,
                getLongSafe(c, SettingsModel.HW, SettingsModel.HW_DEF), SettingsModel.HW_DEF) == 1L;
    }

    static boolean autoNext(Context c) {
        return SettingsModel.sanitize(SettingsModel.BOOL_VALUES,
                getLongSafe(c, SettingsModel.NEXT, SettingsModel.NEXT_DEF), SettingsModel.NEXT_DEF) == 1L;
    }

    static boolean lenientTls(Context c) {
        return SettingsModel.sanitize(SettingsModel.BOOL_VALUES,
                getLongSafe(c, SettingsModel.LENIENT, SettingsModel.LENIENT_DEF), SettingsModel.LENIENT_DEF) == 1L;
    }

    static boolean autoUpdate(Context c) {
        return SettingsModel.sanitize(SettingsModel.BOOL_VALUES,
                getLongSafe(c, SettingsModel.UPDATE_AUTO, SettingsModel.UPDATE_AUTO_DEF), SettingsModel.UPDATE_AUTO_DEF) == 1L;
    }

    static String updateRepo(Context c) {
        String def = SettingsModel.isValidRepo(BuildConfig.DEFAULT_REPO)
                ? BuildConfig.DEFAULT_REPO : SettingsModel.DEFAULT_REPO;
        String r = getStringSafe(c, SettingsModel.UPDATE_REPO, def);
        return SettingsModel.isValidRepo(r) ? r : def;
    }

    static int voutMode(Context c) {
        return (int) SettingsModel.sanitize(SettingsModel.MODE3,
                getLongSafe(c, SettingsModel.VOUT, 0L), 0L);
    }

    static int aoutMode(Context c) {
        return (int) SettingsModel.sanitize(SettingsModel.MODE3,
                getLongSafe(c, SettingsModel.AOUT, 0L), 0L);
    }

    static String subtitleLang(Context c) {
        return SettingsModel.normalizeLang(getStringSafe(c, SettingsModel.SUBTITLE_LANG, null));
    }

    static String audioLang(Context c) {
        return SettingsModel.normalizeLang(getStringSafe(c, SettingsModel.AUDIO_LANG, null));
    }

    static void setHwDecoding(Context c, boolean on) {
        SharedPreferences p = sp(c);
        if (p != null) p.edit().putLong(SettingsModel.HW, on ? 1L : 0L).apply();
    }

    static void setSubtitleLang(Context c, String lang) {
        SharedPreferences p = sp(c);
        if (p != null) {
            String norm = SettingsModel.normalizeLang(lang);
            SharedPreferences.Editor ed = p.edit();
            if (norm == null) ed.remove(SettingsModel.SUBTITLE_LANG);
            else ed.putString(SettingsModel.SUBTITLE_LANG, norm);
            ed.apply();
        }
    }

    static void setAudioLang(Context c, String lang) {
        SharedPreferences p = sp(c);
        if (p != null) {
            String norm = SettingsModel.normalizeLang(lang);
            SharedPreferences.Editor ed = p.edit();
            if (norm == null) ed.remove(SettingsModel.AUDIO_LANG);
            else ed.putString(SettingsModel.AUDIO_LANG, norm);
            ed.apply();
        }
    }
}
