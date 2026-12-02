package com.example.mediahub;

import java.security.MessageDigest;

/** When to remember a playback position and where to resume (Kodi-style resume points). No Android classes. */
final class ResumeLogic {
    private ResumeLogic() { }

    static final long MIN_SAVE_MS = 15000L;      // do not remember the first seconds
    static final long END_MARGIN_MS = 20000L;    // nor the last ones: the film is considered finished
    static final long REWIND_MS = 3000L;         // resume a little earlier, like Kodi and VLC

    static boolean shouldSave(long posMs, long lenMs) {
        return lenMs > 0 && posMs >= MIN_SAVE_MS && posMs < lenMs - END_MARGIN_MS;
    }

    static boolean isFinished(long posMs, long lenMs) {
        return lenMs > 0 && posMs >= lenMs - END_MARGIN_MS;
    }

    /** Position to seek to when the file is opened again; 0 = start from the beginning. */
    static long resumeTarget(long savedMs, long lenMs) {
        if (savedMs < MIN_SAVE_MS) return 0L;
        if (lenMs > 0 && savedMs >= lenMs - END_MARGIN_MS) return 0L;
        return Math.max(0L, savedMs - REWIND_MS);
    }

    /** Short stable key for a file or address (keeps the preferences file small). */
    static String key(String uri) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(uri.getBytes("UTF-8"));
            StringBuilder b = new StringBuilder("r");
            for (int i = 0; i < 8; i++) b.append(String.format("%02x", d[i] & 0xff));
            return b.toString();
        } catch (Exception e) {
            return "r" + Integer.toHexString(uri.hashCode());
        }
    }
}
