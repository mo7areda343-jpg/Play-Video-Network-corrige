package com.example.mediahub;

/** Memory-safe image sizing (API 18 boxes have little heap). No Android classes. */
final class ImageMath {
    private ImageMath() { }

    /**
     * Largest power-of-two down-sampling that still leaves the longest side at or above maxSide:
     * the picture keeps screen quality, and memory stays low (a 4000x3000 photo -> 2000x1500).
     */
    static int sampleSize(int w, int h, int maxSide) {
        if (w <= 0 || h <= 0 || maxSide <= 0) return 1;
        int longest = Math.max(w, h);
        int s = 1;
        while (longest / (s * 2) >= maxSide) s *= 2;
        return s;
    }

    /** EXIF orientation tag -> degrees to rotate. */
    static int exifDegrees(int orientation) {
        switch (orientation) {
            case 6: return 90;
            case 3: return 180;
            case 8: return 270;
            default: return 0;
        }
    }

    /** Longest side worth decoding for this screen: never above 2048, never below 800. */
    static int maxSideFor(int screenW, int screenH) {
        int m = Math.max(screenW, screenH);
        return Math.max(800, Math.min(2048, m));
    }
}
