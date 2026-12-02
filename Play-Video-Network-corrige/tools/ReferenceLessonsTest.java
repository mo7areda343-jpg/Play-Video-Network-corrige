package com.example.mediahub;
import java.io.*; import java.util.*;

/** Logic added after studying Kodi (resume points, slideshow), IPTV players (groups, user agents) and image viewers (memory). */
public class ReferenceLessonsTest {
    static int fail = 0;
    static void check(String n, boolean ok) { if (!ok) fail++; System.out.println((ok ? "PASS " : "FAIL ") + n); }
    static List<M3uPlaylistParser.ChannelItem> p(String t) throws IOException {
        return M3uPlaylistParser.parseStream(new ByteArrayInputStream(t.getBytes("UTF-8")), "http://h/p/list.m3u", "http://h/p/list.m3u");
    }
    public static void main(String[] a) throws Exception {
        // ---- resume points
        check("no resume point in the first 15 s", !ResumeLogic.shouldSave(10_000, 3_600_000));
        check("saved in the middle", ResumeLogic.shouldSave(600_000, 3_600_000));
        check("not saved in the last 20 s (finished)", !ResumeLogic.shouldSave(3_590_000, 3_600_000) && ResumeLogic.isFinished(3_590_000, 3_600_000));
        check("live stream (length 0) never saved", !ResumeLogic.shouldSave(600_000, 0) && !ResumeLogic.isFinished(600_000, 0));
        check("resume 3 s before the saved point", ResumeLogic.resumeTarget(600_000, 0) == 597_000);
        check("tiny saved value -> start over", ResumeLogic.resumeTarget(5_000, 0) == 0);
        check("saved point at the very end -> start over", ResumeLogic.resumeTarget(3_595_000, 3_600_000) == 0);
        check("key is short, stable and different per file", ResumeLogic.key("file:///mnt/usb/a.mkv").equals(ResumeLogic.key("file:///mnt/usb/a.mkv"))
                && !ResumeLogic.key("file:///mnt/usb/a.mkv").equals(ResumeLogic.key("file:///mnt/usb/b.mkv")) && ResumeLogic.key("x").length() == 17);

        // ---- image memory
        check("4000x3000 photo on a 1920 screen -> sample 2", ImageMath.sampleSize(4000, 3000, 1920) == 2);
        check("small image not down-sampled", ImageMath.sampleSize(800, 600, 1920) == 1);
        check("huge 12000x9000 -> sample 4 (3000x2250)", ImageMath.sampleSize(12000, 9000, 1920) == 4);
        check("a 3840x2160 picture on a 1920 screen -> exactly 1920x1080", ImageMath.sampleSize(3840, 2160, 1920) == 2);
        check("bad sizes are safe", ImageMath.sampleSize(0, 0, 1920) == 1 && ImageMath.sampleSize(100, 100, 0) == 1);
        check("EXIF 6/3/8 -> 90/180/270, others 0", ImageMath.exifDegrees(6) == 90 && ImageMath.exifDegrees(3) == 180 && ImageMath.exifDegrees(8) == 270 && ImageMath.exifDegrees(1) == 0);
        check("max side bounded 800..2048", ImageMath.maxSideFor(1280, 720) == 1280 && ImageMath.maxSideFor(3840, 2160) == 2048 && ImageMath.maxSideFor(320, 240) == 800);

        // ---- what a typed address is
        check("image address", LinkKind.classify("http://h/pic.JPG") == LinkKind.IMAGE && LinkKind.classify("https://h/a/b.png?x=1#y") == LinkKind.IMAGE);
        check("playlist address", LinkKind.classify("http://h/list.m3u8") == LinkKind.PLAYLIST && LinkKind.classify("http://h/get.php?type=m3u_plus") == LinkKind.PLAYLIST);
        check("video address", LinkKind.classify("http://h/movie.mp4") == LinkKind.MEDIA && LinkKind.classify("rtsp://cam/s") == LinkKind.MEDIA);
        check("dot in the host is not an extension", LinkKind.classify("http://example.png/stream") == LinkKind.MEDIA);

        // ---- IPTV tags
        String list = "#EXTM3U\n"
            + "#EXTINF:-1 tvg-id=\"x\" tvg-logo=\"http://l/1.png\" group-title=\"News, Live\",BBC One, HD\n"
            + "#EXTVLCOPT:http-user-agent=Mozilla/5.0 (X11) MediaHub\n"
            + "#EXTVLCOPT:http-referrer=http://site.example/\n"
            + "http://s/1.ts\n"
            + "#EXTINF:-1 group-title=\"Sports\",Match\nhttp://s/2.ts\n"
            + "#EXTGRP:Movies\n#EXTINF:-1,Film\nhttp://s/3.ts\n#EXTINF:-1,Film 2\nhttp://s/4.ts\n";
        List<M3uPlaylistParser.ChannelItem> l = p(list);
        check("4 entries", l.size() == 4);
        check("title with comma kept", l.get(0).title.equals("BBC One, HD"));
        check("group-title with a comma kept", "News, Live".equals(l.get(0).group));
        check("user agent read", "Mozilla/5.0 (X11) MediaHub".equals(l.get(0).userAgent));
        check("referrer read", "http://site.example/".equals(l.get(0).referrer));
        check("user agent applies to ITS entry only", l.get(1).userAgent == null && l.get(1).referrer == null);
        check("next entry has its own group", "Sports".equals(l.get(1).group));
        check("#EXTGRP applies to the entries after it", "Movies".equals(l.get(2).group) && "Movies".equals(l.get(3).group));
        check("entry without group has none", p("#EXTM3U\n#EXTINF:-1,A\nhttp://s/a\n").get(0).group == null);
        check("2-argument constructor still works", new M3uPlaylistParser.ChannelItem("t", "u").group == null);
        System.out.println(fail == 0 ? "REFERENCE LESSONS TESTS PASSED" : fail + " FAILED");
    }
}
