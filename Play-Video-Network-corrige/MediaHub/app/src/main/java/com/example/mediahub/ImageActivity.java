package com.example.mediahub;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import android.os.Handler;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Image viewer for a 32-bit API 18 box: local folders, web addresses and content:// links,
 * 16-bit decoding with automatic retry on low memory, EXIF rotation, and a slideshow (OK key).
 */
public class ImageActivity extends Activity {

    private static final long MAX_DOWNLOAD = 25L * 1024 * 1024;

    private final List<String> sources = new ArrayList<String>();   // local paths or http(s):// / content:// addresses
    private int index;
    private ImageView view;
    private TextView caption;
    private Bitmap bitmap;
    private boolean slideshow;
    private int loadToken;
    private final Handler h = new Handler();

    private final Runnable nextSlide = new Runnable() {
        @Override public void run() {
            if (!slideshow || sources.size() < 2) return;
            go((index + 1) % sources.size());
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_image);
        view = (ImageView) findViewById(R.id.image);
        caption = (TextView) findViewById(R.id.caption);

        String url = getIntent().getStringExtra("url");
        String path = getIntent().getStringExtra("path");
        Uri data = getIntent().getData();
        if (url == null && path == null && data != null) {
            String sch = data.getScheme();
            if ("file".equals(sch)) path = data.getPath();
            else if ("http".equals(sch) || "https".equals(sch) || "content".equals(sch)) url = data.toString();
        }

        if (url != null) {
            sources.add(url);
        } else if (path != null) {
            File start = new File(path);
            File[] fs = start.getParentFile() == null ? null : start.getParentFile().listFiles();
            List<File> images = new ArrayList<File>();
            if (fs != null) {
                for (File f : fs) if (MainActivity.IMAGE.contains(MainActivity.ext(f))) images.add(f);
            }
            if (images.isEmpty()) images.add(start);
            Collections.sort(images, new Comparator<File>() {
                @Override public int compare(File a, File c) { return a.getName().compareToIgnoreCase(c.getName()); }
            });
            for (File f : images) sources.add(f.getAbsolutePath());
            index = Math.max(0, sources.indexOf(start.getAbsolutePath()));
        } else {
            finish();
            return;
        }
        go(index);
    }

    private void go(int newIndex) {
        index = newIndex;
        h.removeCallbacks(nextSlide);
        final int token = ++loadToken;
        final String src = sources.get(index);
        caption.setText(label(src) + "  ...");

        new AsyncTask<Void, Void, Bitmap>() {
            private String error;

            @Override
            protected Bitmap doInBackground(Void... v) {
                try {
                    File f = fetch(src);
                    Bitmap bm = decode(f);
                    if (bm == null) error = "unsupported or damaged image";
                    return bm;
                } catch (Throwable t) {
                    error = String.valueOf(t.getMessage() != null ? t.getMessage() : t);
                    CrashLog.report(ImageActivity.this, t);
                    return null;
                }
            }

            @Override
            protected void onPostExecute(Bitmap bm) {
                if (token != loadToken || isFinishing()) { if (bm != null) bm.recycle(); return; }
                if (bm == null) {
                    caption.setText(label(src) + "  (!)");
                    Toast.makeText(ImageActivity.this, getString(R.string.image_failed, error), Toast.LENGTH_LONG).show();
                } else {
                    view.setImageBitmap(bm);
                    if (bitmap != null) bitmap.recycle();
                    bitmap = bm;
                    caption.setText(label(src));
                }
                if (slideshow && sources.size() > 1) h.postDelayed(nextSlide, Prefs.slideMs(ImageActivity.this));
            }
        }.execute();
    }

    private String label(String src) {
        String name = src.substring(src.lastIndexOf('/') + 1);
        return (index + 1) + "/" + sources.size() + "  " + name + (slideshow ? "   >>" : "");
    }

    /** Local path as is; web / content addresses are copied to the cache first (max 25 MB). */
    private File fetch(String src) throws IOException {
        if (!src.contains("://")) return new File(src);
        File dir = getExternalCacheDir();
        if (dir == null) dir = getCacheDir();
        File out = new File(dir, "image-cache.tmp");
        InputStream in;
        HttpURLConnection c = null;
        if (src.startsWith("content://")) {
            in = getContentResolver().openInputStream(Uri.parse(src));
            if (in == null) throw new IOException("Cannot open " + src);
        } else {
            Net.ensureTrust(this);
            c = Net.open(src, "image/*");
            in = c.getInputStream();
        }
        FileOutputStream os = new FileOutputStream(out);
        try {
            byte[] buf = new byte[16384];
            long total = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_DOWNLOAD) throw new IOException("Image larger than 25 MB");
                os.write(buf, 0, n);
            }
        } finally {
            try { os.close(); } catch (IOException ignored) { }
            in.close();
            if (c != null) c.disconnect();
        }
        return out;
    }

    /** Down-sampled, 16-bit, and retried with a smaller size if memory runs out. */
    private Bitmap decode(File f) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int max = ImageMath.maxSideFor(dm.widthPixels, dm.heightPixels);
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        int sample = ImageMath.sampleSize(bounds.outWidth, bounds.outHeight, max);
        for (int attempt = 0; attempt < 4; attempt++) {
            try {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = sample;
                o.inPreferredConfig = Bitmap.Config.RGB_565;       // half the memory of 32-bit
                Bitmap bm = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
                return bm == null ? null : rotateIfNeeded(bm, f);
            } catch (OutOfMemoryError e) {
                sample *= 2;
            }
        }
        return null;
    }

    private Bitmap rotateIfNeeded(Bitmap bm, File f) {
        try {
            int deg = ImageMath.exifDegrees(new ExifInterface(f.getAbsolutePath()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1));
            if (deg == 0) return bm;
            Matrix m = new Matrix();
            m.postRotate(deg);
            Bitmap r = Bitmap.createBitmap(bm, 0, 0, bm.getWidth(), bm.getHeight(), m, true);
            if (r != bm) bm.recycle();
            return r;
        } catch (IOException e) {
            return bm;
        } catch (OutOfMemoryError e) {
            return bm;
        }
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent ev) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (index < sources.size() - 1) go(index + 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_UP:
                if (index > 0) go(index - 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                slideshow = !slideshow && sources.size() > 1;
                h.removeCallbacks(nextSlide);
                caption.setText(label(sources.get(index)));
                if (slideshow) h.postDelayed(nextSlide, Prefs.slideMs(this));
                return true;
            default:
                return super.onKeyDown(code, ev);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        loadToken++;
        h.removeCallbacksAndMessages(null);
        if (bitmap != null) { view.setImageBitmap(null); bitmap.recycle(); bitmap = null; }
    }
}
