package com.example.mediahub;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Finds drives in three independent ways, because TV boxes mount USB sticks in different places:
 * the system's own volume list, /proc/mounts, and (in MainActivity) the usual folders.
 */
final class VolumeScanner {
    private VolumeScanner() { }

    /** StorageManager.getVolumeList() is hidden but present on Android 4.x; read it by reflection. */
    static List<String> fromStorageManager(Context c) {
        List<String> out = new ArrayList<String>();
        try {
            Object sm = c.getSystemService(Context.STORAGE_SERVICE);
            Object[] vols = (Object[]) sm.getClass().getMethod("getVolumeList").invoke(sm);
            if (vols == null) return out;
            Method getState = null;
            try { getState = sm.getClass().getMethod("getVolumeState", String.class); } catch (Throwable ignored) { }
            for (Object v : vols) {
                String path = (String) v.getClass().getMethod("getPath").invoke(v);
                if (path == null) continue;
                String state = null;
                if (getState != null) {
                    try { state = (String) getState.invoke(sm, path); } catch (Throwable ignored) { }
                }
                if (state == null || "mounted".equals(state)) out.add(path);
            }
        } catch (Throwable ignored) {
            // hidden API missing or blocked: the other two methods still work
        }
        return out;
    }

    static List<String> fromProcMounts() {
        try {
            FileInputStream in = new FileInputStream(new File("/proc/mounts"));
            try {
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                return MountParser.parse(new String(out.toByteArray(), "UTF-8"));
            } finally {
                in.close();
            }
        } catch (IOException e) {
            return new ArrayList<String>();
        }
    }
}
