package com.example.mediahub;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Decides what an address typed by the user is: an image, a playlist, or media for the player. No Android classes. */
final class LinkKind {
    private LinkKind() { }

    static final int MEDIA = 0, PLAYLIST = 1, IMAGE = 2;

    private static final Set<String> IMG = new HashSet<String>(Arrays.asList("jpg", "jpeg", "png", "gif", "bmp", "webp"));

    static int classify(String url) {
        if (url == null) return MEDIA;
        if (M3uPlaylistParser.isM3uPathOrUrl(url)) return PLAYLIST;
        String u = url.trim().toLowerCase(Locale.US);
        int q = u.indexOf('?');
        if (q >= 0) u = u.substring(0, q);
        int h = u.indexOf('#');
        if (h >= 0) u = u.substring(0, h);
        int dot = u.lastIndexOf('.');
        int slash = u.lastIndexOf('/');
        if (dot > slash && IMG.contains(u.substring(dot + 1))) return IMAGE;
        return MEDIA;
    }
}
