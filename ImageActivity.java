package com.example.mediahub;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.AsyncTask;
import android.os.Bundle;
import android.view.KeyEvent;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Image viewer; LEFT/RIGHT (remote D-pad) moves between images in the same folder. */
public class ImageActivity extends Activity {

    private final List<File> images = new ArrayList<File>();
    private int index;
    private ImageView view;
    private TextView caption;
    private Bitmap bitmap;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_image);
        view = (ImageView) findViewById(R.id.image);
        caption = (TextView) findViewById(R.id.caption);

        String path = getIntent() != null ? getIntent().getStringExtra("path") : null;
        if (path == null && getIntent() != null && getIntent().getData() != null) {
            path = getIntent().getData().getPath();
        }
        if (path == null || path.trim().isEmpty()) {
            finish();
            return;
        }
        File start = new File(path);
        File parent = start.getParentFile();
        File[] fs = parent == null ? null : parent.listFiles();
        if (fs != null) {
            for (File f : fs) {
                if (f != null && f.isFile() && f.getName() != null && !f.getName().startsWith(".")
                        && MainActivity.IMAGE.contains(MainActivity.ext(f))) {
                    images.add(f);
                }
            }
        }
        if (images.isEmpty()) {
            images.add(start);
        }
        Collections.sort(images, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                String na = a != null && a.getName() != null ? a.getName() : "";
                String nb = b != null && b.getName() != null ? b.getName() : "";
                return na.compareToIgnoreCase(nb);
            }
        });
        index = Math.max(0, images.indexOf(start));
        if (index >= images.size()) index = 0;
        show();
    }

    private void show() {
        if (images.isEmpty() || index < 0 || index >= images.size()) return;
        final File f = images.get(index);
        if (f == null) return;
        final String baseCaption = (index + 1) + "/" + images.size() + "  " + f.getName();
        if (caption != null) caption.setText(baseCaption);
        new AsyncTask<Void, Void, Bitmap>() {
            @Override
            protected Bitmap doInBackground(Void... v) {
                return decode(f, 1920);
            }

            @Override
            protected void onPostExecute(Bitmap bm) {
                if (isFinishing()) {
                    if (bm != null && !bm.isRecycled()) bm.recycle();
                    return;
                }
                if (bm == null) {
                    if (caption != null) caption.setText(baseCaption + "  (cannot decode)");
                    return;
                }
                Bitmap old = bitmap;
                bitmap = bm;
                if (view != null) {
                    view.setImageBitmap(bm);
                }
                if (old != null && old != bm && !old.isRecycled()) {
                    old.recycle();
                }
            }
        }.execute();
    }

    /** Down-samples so large photos do not exhaust memory on the box. */
    static Bitmap decode(File f, int maxSide) {
        if (f == null || !f.exists() || maxSide <= 0) return null;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            int s = 1;
            while (o.outWidth / s > maxSide || o.outHeight / s > maxSide) s *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = Math.max(1, s);
            return BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent ev) {
        if (code == KeyEvent.KEYCODE_DPAD_RIGHT && index < images.size() - 1) {
            index++;
            show();
            return true;
        }
        if (code == KeyEvent.KEYCODE_DPAD_LEFT && index > 0) {
            index--;
            show();
            return true;
        }
        return super.onKeyDown(code, ev);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (view != null) {
            view.setImageDrawable(null);
        }
        if (bitmap != null && !bitmap.isRecycled()) {
            bitmap.recycle();
            bitmap = null;
        }
    }
}
```[cite: 8]

#### 2. `VolumeScanner.java`
```java
package com.example.mediahub;

import android.content.Context;

import java.io.ByteArrayOutputStream;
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
        if (c == null) return out;
        try {
            Object sm = c.getSystemService(Context.STORAGE_SERVICE);
            if (sm == null) return out;
            Object[] vols = (Object[]) sm.getClass().getMethod("getVolumeList").invoke(sm);
            if (vols == null) return out;
            Method getState = null;
            try {
                getState = sm.getClass().getMethod("getVolumeState", String.class);
            } catch (Throwable ignored) { }
            for (Object v : vols) {
                if (v == null) continue;
                String path = (String) v.getClass().getMethod("getPath").invoke(v);
                if (path == null || path.trim().isEmpty()) continue;
                String state = null;
                if (getState != null) {
                    try {
                        state = (String) getState.invoke(sm, path);
                    } catch (Throwable ignored) { }
                }
                if (state == null || "mounted".equals(state)) {
                    out.add(path);
                }
            }
        } catch (Throwable ignored) {
            // hidden API missing or blocked: the other two methods still work
        }
        return out;
    }

    static List<String> fromProcMounts() {
        FileInputStream in = null;
        ByteArrayOutputStream out = null;
        try {
            in = new FileInputStream(new File("/proc/mounts"));
            out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return MountParser.parse(new String(out.toByteArray(), "UTF-8"));
        } catch (IOException e) {
            return new ArrayList<String>();
        } finally {
            if (in != null) {
                try { in.close(); } catch (IOException ignored) { }
            }
            if (out != null) {
                try { out.close(); } catch (IOException ignored) { }
            }
        }
    }
}
```[cite: 9]

#### 3. `Prefs.java`
```java
package com.example.mediahub;

import android.content.Context;
import android.content.SharedPreferences;

/** Reads the user's playback settings (always validated, so a bad stored value can never break playback). */
final class Prefs {
    private static final String FILE = "mediahub_prefs";

    static SharedPreferences sp(Context c) {
        if (c == null) return null;
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    private static long getLongSafe(Context c, String key, long def) {
        SharedPreferences prefs = sp(c);
        return prefs == null ? def : prefs.getLong(key, def);
    }

    private static String getStringSafe(Context c, String key, String def) {
        SharedPreferences prefs = sp(c);
        return prefs == null ? def : prefs.getString(key, def);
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
        SharedPreferences prefs = sp(c);
        if (prefs != null) prefs.edit().putLong(SettingsModel.HW, on ? 1L : 0L).apply();
    }

    static void setSubtitleLang(Context c, String lang) {
        SharedPreferences prefs = sp(c);
        if (prefs != null) prefs.edit().putString(SettingsModel.SUBTITLE_LANG, SettingsModel.normalizeLang(lang)).apply();
    }

    static void setAudioLang(Context c, String lang) {
        SharedPreferences prefs = sp(c);
        if (prefs != null) prefs.edit().putString(SettingsModel.AUDIO_LANG, SettingsModel.normalizeLang(lang)).apply();
    }
}
```[cite: 7, 10]

#### 4. `SettingsActivity.java`
```java
package com.example.mediahub;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Arrays;
import java.util.Locale;

/** Settings screen: every row opens a short list of choices (works with the TV remote). */
public class SettingsActivity extends Activity {

    private static final int CHOICE = 0, TEXT = 1, ACTION = 2;

    private static final class Opt {
        final int type;
        final String key;
        final int titleRes, hintRes;
        final long[] values;
        final long def;
        final boolean bool;
        final String[] labels;      // named choices (index 0 is shown as "Auto")

        Opt(String key, int titleRes, int hintRes, long[] values, long def, String[] labels) {
            this.type = CHOICE;
            this.key = key;
            this.titleRes = titleRes;
            this.hintRes = hintRes;
            this.values = values;
            this.def = def;
            this.bool = false;
            this.labels = labels;
        }

        Opt(String key, int titleRes, int hintRes, long[] values, long def, boolean bool) {
            this.labels = null;
            this.type = CHOICE;
            this.key = key;
            this.titleRes = titleRes;
            this.hintRes = hintRes;
            this.values = values;
            this.def = def;
            this.bool = bool;
        }

        Opt(int type, String key, int titleRes, int hintRes) {
            this.type = type;
            this.key = key;
            this.titleRes = titleRes;
            this.hintRes = hintRes;
            this.values = null;
            this.def = 0L;
            this.bool = false;
            this.labels = null;
        }
    }

    private static final class Holder {
        final TextView title;
        final TextView value;
        final TextView hint;

        Holder(View v) {
            title = (TextView) v.findViewById(R.id.st_title);
            value = (TextView) v.findViewById(R.id.st_value);
            hint = (TextView) v.findViewById(R.id.st_hint);
        }
    }

    private final Opt[] opts = new Opt[]{
            new Opt(SettingsModel.HIDE, R.string.st_hide_title, R.string.st_hide_hint, SettingsModel.HIDE_VALUES, SettingsModel.HIDE_DEF, false),
            new Opt(SettingsModel.SEEK, R.string.st_seek_title, R.string.st_seek_hint, SettingsModel.SEEK_VALUES, SettingsModel.SEEK_DEF, false),
            new Opt(SettingsModel.NEXT, R.string.st_next_title, R.string.st_next_hint, SettingsModel.BOOL_VALUES, SettingsModel.NEXT_DEF, true),
            new Opt(SettingsModel.HW, R.string.st_hw_title, R.string.st_hw_hint, SettingsModel.BOOL_VALUES, SettingsModel.HW_DEF, true),
            new Opt(SettingsModel.LENIENT, R.string.st_tls_title, R.string.st_tls_hint, SettingsModel.BOOL_VALUES, SettingsModel.LENIENT_DEF, true),
            new Opt(SettingsModel.VOUT, R.string.st_vout_title, R.string.st_vout_hint, SettingsModel.MODE3, 0L, new String[]{"", "Android display", "OpenGL ES2"}),
            new Opt(SettingsModel.AOUT, R.string.st_aout_title, R.string.st_aout_hint, SettingsModel.MODE3, 0L, new String[]{"", "AudioTrack", "OpenSL ES"}),
            new Opt(SettingsModel.CACHE, R.string.st_cache_title, R.string.st_cache_hint, SettingsModel.CACHE_VALUES, SettingsModel.CACHE_DEF, false),
            new Opt(SettingsModel.UPDATE_AUTO, R.string.st_upd_auto_title, R.string.st_upd_auto_hint, SettingsModel.BOOL_VALUES, SettingsModel.UPDATE_AUTO_DEF, true),
            new Opt(TEXT, SettingsModel.UPDATE_REPO, R.string.st_repo_title, R.string.st_repo_hint),
            new Opt(ACTION, "check_now", R.string.st_check_title, R.string.st_check_hint),
    };

    private ArrayAdapter<Opt> adapter;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_settings);
        ListView list = (ListView) findViewById(R.id.list);
        adapter = new ArrayAdapter<Opt>(this, R.layout.item_setting, Arrays.asList(opts)) {
            @Override
            public View getView(int p, View v, ViewGroup g) {
                View row = v;
                Holder h;
                if (row == null) {
                    row = getLayoutInflater().inflate(R.layout.item_setting, g, false);
                    h = new Holder(row);
                    row.setTag(h);
                } else {
                    h = (Holder) row.getTag();
                }
                Opt o = getItem(p);
                if (o != null) {
                    if (h.title != null) h.title.setText(o.titleRes);
                    if (h.value != null) h.value.setText(valueText(o));
                    if (h.hint != null) h.hint.setText(o.hintRes);
                }
                return row;
            }
        };
        if (list != null) {
            list.setAdapter(adapter);
            list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
                @Override
                public void onItemClick(AdapterView<?> a, View v, int pos, long id) {
                    if (pos < 0 || pos >= opts.length) return;
                    Opt o = opts[pos];
                    if (o.type == CHOICE) choose(o);
                    else if (o.type == TEXT) editRepo();
                    else UpdateHelper.check(SettingsActivity.this, false);
                }
            });
        }
    }

    private String valueText(Opt o) {
        if (o.type == TEXT) return Prefs.updateRepo(this);
        if (o.type == ACTION) return getString(R.string.current_version, UpdateHelper.currentVersion(this));
        return label(o, current(o));
    }

    private long current(Opt o) {
        SharedPreferences prefs = Prefs.sp(this);
        long raw = prefs == null ? o.def : prefs.getLong(o.key, o.def);
        return o.values[SettingsModel.indexOf(o.values, raw, o.def)];
    }

    private String label(Opt o, long v) {
        if (o.labels != null) {
            int i = SettingsModel.indexOf(o.values, v, o.def);
            return i == 0 || i >= o.labels.length ? getString(R.string.auto) : o.labels[i];
        }
        if (o.bool) return getString(v == 1L ? R.string.on : R.string.off);
        if (v == 0L) return getString(R.string.never);
        double s = v / 1000.0;
        String n = (s == Math.floor(s)) ? String.valueOf((long) s) : String.format(Locale.US, "%.1f", s);
        return n + " " + getString(R.string.unit_s);
    }

    private void choose(final Opt o) {
        int checked = SettingsModel.indexOf(o.values, current(o), o.def);
        CharSequence[] labels = new CharSequence[o.values.length];
        for (int i = 0; i < labels.length; i++) labels[i] = label(o, o.values[i]);
        new AlertDialog.Builder(this)
                .setTitle(o.titleRes)
                .setSingleChoiceItems(labels, checked, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which >= 0 && which < o.values.length) {
                            SharedPreferences prefs = Prefs.sp(SettingsActivity.this);
                            if (prefs != null) prefs.edit().putLong(o.key, o.values[which]).apply();
                        }
                        d.dismiss();
                        adapter.notifyDataSetChanged();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void editRepo() {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(Prefs.updateRepo(this));
        input.selectAll();
        new AlertDialog.Builder(this)
                .setTitle(R.string.st_repo_title)
                .setView(input)
                .setPositiveButton(R.string.ok, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        String r = input.getText().toString().trim();
                        if (!SettingsModel.isValidRepo(r)) {
                            Toast.makeText(SettingsActivity.this, R.string.repo_invalid, Toast.LENGTH_LONG).show();
                            return;
                        }
                        SharedPreferences prefs = Prefs.sp(SettingsActivity.this);
                        if (prefs != null) prefs.edit().putString(SettingsModel.UPDATE_REPO, r).apply();
                        adapter.notifyDataSetChanged();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
```[cite: 12]

#### 5. `PlayerActivity.java`
إليك `PlayerActivity.java` بعد تأمين مراجع الواجهة والحدود ومزامنة تحديث الحالة والرسائل على خيط الواجهة (`runOnUiThread`) لـ `API 18` والريموت (`D-pad`):

```java
package com.example.mediahub;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.util.VLCVideoLayout;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * VLC-based player tuned for ARM Cortex-A9 + Mali-450 (Android 4.3, API 18).
 * Single-row bottom bar with:
 * - Video seek / jump to specific time
 * - Video speed control
 * - Jump to next time step / item
 * - Media & stream info dialog
 * - Playlist / display list picker (M3U channels or folder media list)
 */
public class PlayerActivity extends Activity {

    private LibVLC libVLC;
    private MediaPlayer player;
    private VLCVideoLayout layout;
    private View overlay;
    private TextView titleView, tNow, tTot, statusView;
    private SeekBar seek;
    private ImageButton btnPlay;
    private Button btnJump, btnSpeed, btnNextTime, btnInfo, btnChannels;
    private boolean dragging;
    private final Handler h = new Handler();

    private final List<M3uPlaylistParser.ChannelItem> playlist = new ArrayList<M3uPlaylistParser.ChannelItem>();
    private int currentChannelIndex = 0;
    private volatile boolean destroyed = false;

    private Uri currentPlayingUri;
    private String currentPlayingTitle;
    private boolean triedSoftwareFallback = false;
    private boolean usingHw = true;
    private String stateText = "";
    private int voutCount = 0;
    private long pendingSeekMs = 0;

    private final float[] speeds = new float[]{0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f};
    private int speedIndex = 2; // 1.0x default

    private final long[] nextTimeStepsMs = new long[]{30000L, 60000L, 300000L}; // +30s, +1m, +5m
    private int nextTimeStepIdx = 1; // +1m default

    private final MediaPlayer.ScaleType[] scaleTypes = new MediaPlayer.ScaleType[]{
            MediaPlayer.ScaleType.SURFACE_BEST_FIT,
            MediaPlayer.ScaleType.SURFACE_FILL,
            MediaPlayer.ScaleType.SURFACE_16_9,
            MediaPlayer.ScaleType.SURFACE_4_3
    };
    private int scaleIndex = 0;

    private final Runnable hide = new Runnable() {
        @Override
        public void run() {
            if (overlay != null) overlay.setVisibility(View.GONE);
        }
    };

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (destroyed) return;
            if (player != null) {
                long len = player.getLength();
                long t = player.getTime();
                if (seek != null) {
                    if (len > 0) {
                        seek.setMax((int) Math.min(Integer.MAX_VALUE, len / 1000));
                        if (!dragging) seek.setProgress((int) Math.min(Integer.MAX_VALUE, t / 1000));
                    } else {
                        seek.setMax(100);
                        seek.setProgress(0);
                    }
                }
                if (tNow != null) tNow.setText(fmt(t));
                if (tTot != null) tTot.setText(len > 0 ? fmt(len) : "LIVE");
                if (btnPlay != null) {
                    btnPlay.setImageResource(player.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play);
                }
            }
            h.postDelayed(this, 500);
        }
    };

    static String fmt(long ms) {
        if (ms < 0) ms = 0;
        long s = ms / 1000;
        return String.format(Locale.US, "%02d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60);
    }

    private void openWithOtherApp(Uri uri) {
        Toast.makeText(this, R.string.player_unavailable, Toast.LENGTH_LONG).show();
        if (uri != null) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(uri, "video/*");
                startActivity(Intent.createChooser(i, null));
            } catch (Throwable ignored) { }
        }
        finish();
    }

    private void updateStatus() {
        if (destroyed) return;
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (destroyed || statusView == null) return;
                statusView.setText(stateText + "  |  " + (usingHw ? "HW" : "SW") + "  |  vout=" + voutCount);
            }
        });
    }

    /** Sound but no picture after 4 s with hardware decoding: switch to software once, and remember it. */
    private final Runnable voutCheck = new Runnable() {
        @Override
        public void run() {
            if (destroyed || player == null || currentPlayingUri == null) return;
            if (usingHw && !triedSoftwareFallback && voutCount == 0 && player.isPlaying() && looksLikeVideo(currentPlayingUri)) {
                triedSoftwareFallback = true;
                pendingSeekMs = player.getTime();
                Prefs.setHwDecoding(PlayerActivity.this, false);
                Toast.makeText(PlayerActivity.this, R.string.hw_switched, Toast.LENGTH_LONG).show();
                playSingleUriInternal(currentPlayingUri, currentPlayingTitle, false);
            }
        }
    };

    private static boolean looksLikeVideo(Uri u) {
        if (u == null) return true;
        String p = u.getLastPathSegment();
        if (p == null) return true;
        int dot = p.lastIndexOf('.');
        if (dot < 0) return true;                                  // stream without extension: assume video
        String e = p.substring(dot + 1).toLowerCase(Locale.US);
        return MainActivity.VIDEO.contains(e) || !MainActivity.AUDIO.contains(e);
    }

    static String speedLabel(float r) {
        return String.format(Locale.US, "%.2fx", r);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_player);
        layout = (VLCVideoLayout) findViewById(R.id.video_layout);
        overlay = findViewById(R.id.overlay);
        titleView = (TextView) findViewById(R.id.title);
        statusView = (TextView) findViewById(R.id.status);
        tNow = (TextView) findViewById(R.id.t_now);
        tTot = (TextView) findViewById(R.id.t_tot);
        seek = (SeekBar) findViewById(R.id.seek);
        btnPlay = (ImageButton) findViewById(R.id.btn_play);
        btnJump = (Button) findViewById(R.id.btn_jump);
        btnSpeed = (Button) findViewById(R.id.btn_speed);
        btnNextTime = (Button) findViewById(R.id.btn_next_time);
        btnInfo = (Button) findViewById(R.id.btn_info);
        btnChannels = (Button) findViewById(R.id.btn_channels);

        Uri uri = getIntent() != null ? getIntent().getData() : null;
        if (uri == null && getIntent() != null && getIntent().getStringExtra("uri") != null) {
            uri = Uri.parse(getIntent().getStringExtra("uri"));
        }
        if (uri == null) {
            finish();
            return;
        }

        ArrayList<String> opts = new ArrayList<String>();
        opts.add("--network-caching=" + Prefs.networkCachingMs(this));
        opts.add("--file-caching=1500");
        opts.add("--live-caching=" + Prefs.networkCachingMs(this));
        opts.add("--http-reconnect");
        opts.add("--avcodec-fast");
        opts.add("--avcodec-skiploopfilter=2");
        opts.add("--drop-late-frames");
        opts.add("--skip-frames");
        opts.add("--sub-autodetect-file");
        int vo = Prefs.voutMode(this);
        if (vo == 1) opts.add("--vout=android_display,none");
        else if (vo == 2) opts.add("--vout=gles2,none");
        int ao = Prefs.aoutMode(this);
        if (ao == 1) opts.add("--aout=android_audiotrack");
        else if (ao == 2) opts.add("--aout=opensles");

        try {
            libVLC = new LibVLC(this, opts);
            player = new MediaPlayer(libVLC);
        } catch (Throwable t) {
            // e.g. UnsatisfiedLinkError on a CPU the bundled libVLC does not support: do not crash, hand the file to another app
            CrashLog.report(this, t);
            libVLC = null;
            player = null;
            openWithOtherApp(uri);
            return;
        }
        player.setEventListener(new MediaPlayer.EventListener() {
            @Override
            public void onEvent(MediaPlayer.Event e) {
                if (e == null || destroyed) return;
                switch (e.type) {
                    case MediaPlayer.Event.Opening:
                        stateText = "Opening";
                        break;
                    case MediaPlayer.Event.Buffering:
                        stateText = "Buffering " + (int) e.getBuffering() + "%";
                        break;
                    case MediaPlayer.Event.Playing:
                        stateText = "Playing";
                        h.post(new Runnable() {
                            @Override
                            public void run() {
                                if (destroyed || player == null) return;
                                if (pendingSeekMs > 0) {
                                    player.setTime(pendingSeekMs);
                                    pendingSeekMs = 0;
                                }
                                h.removeCallbacks(voutCheck);
                                h.postDelayed(voutCheck, 4000);
                            }
                        });
                        break;
                    case MediaPlayer.Event.Paused:
                        stateText = "Paused";
                        break;
                    case MediaPlayer.Event.Stopped:
                        stateText = "Stopped";
                        break;
                    case MediaPlayer.Event.Vout:
                        voutCount = e.getVoutCount();
                        break;
                    case MediaPlayer.Event.EncounteredError:
                        stateText = "Error";
                        h.post(new Runnable() {
                            @Override
                            public void run() {
                                if (destroyed) return;
                                if (!triedSoftwareFallback && currentPlayingUri != null) {
                                    triedSoftwareFallback = true;
                                    playSingleUriInternal(currentPlayingUri, currentPlayingTitle, false);
                                } else {
                                    Toast.makeText(PlayerActivity.this, "Cannot play this media", Toast.LENGTH_SHORT).show();
                                }
                            }
                        });
                        break;
                    case MediaPlayer.Event.EndReached:
                        h.post(new Runnable() {
                            @Override
                            public void run() {
                                if (destroyed) return;
                                if (Prefs.autoNext(PlayerActivity.this) && currentChannelIndex < playlist.size() - 1) {
                                    playChannel(currentChannelIndex + 1);
                                } else {
                                    finish();
                                }
                            }
                        });
                        break;
                    default:
                        return;
                }
                updateStatus();
            }
        });
        if (layout != null) {
            player.attachViews(layout, null, false, false);
        }

        View rootView = findViewById(R.id.root);
        if (rootView != null) {
            rootView.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (overlay != null && overlay.getVisibility() == View.VISIBLE) {
                        overlay.setVisibility(View.GONE);
                    } else {
                        showOverlay();
                    }
                }
            });
        }
        if (btnPlay != null) {
            btnPlay.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { togglePlay(); }
            });
        }
        if (btnJump != null) {
            btnJump.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { showJumpToTimeDialog(); }
            });
        }
        if (btnSpeed != null) {
            btnSpeed.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { cycleSpeed(); }
            });
        }
        if (btnNextTime != null) {
            btnNextTime.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { jumpToNextTimeStep(); }
            });
        }
        if (btnInfo != null) {
            btnInfo.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { showMediaInfoDialog(); }
            });
        }
        View btnSettings = findViewById(R.id.btn_settings);
        if (btnSettings != null) {
            btnSettings.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    startActivity(new Intent(PlayerActivity.this, SettingsActivity.class));
                }
            });
        }
        if (btnChannels != null) {
            btnChannels.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { showDisplayListDialog(); }
            });
        }

        if (seek != null) {
            seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                    if (fromUser && player != null && player.getLength() > 0) {
                        player.setTime(p * 1000L);
                    }
                }

                @Override
                public void onStartTrackingTouch(SeekBar s) { dragging = true; }

                @Override
                public void onStopTrackingTouch(SeekBar s) {
                    dragging = false;
                    showOverlay();
                }
            });
        }

        populateFolderFallbackListIfLocal(uri);
        startSource(uri);
        showOverlay();
        h.post(tick);
    }

    private void populateFolderFallbackListIfLocal(Uri uri) {
        if (uri == null || !"file".equalsIgnoreCase(uri.getScheme()) || uri.getPath() == null) return;
        File currentFile = new File(uri.getPath());
        if (M3uPlaylistParser.isM3uPathOrUrl(currentFile.getAbsolutePath())) return;
        File parent = currentFile.getParentFile();
        if (parent == null || !parent.isDirectory()) return;
        File[] files = parent.listFiles();
        if (files == null) return;

        List<File> mediaFiles = new ArrayList<File>();
        for (File f : files) {
            if (f != null && f.isFile() && f.getName() != null && !f.getName().startsWith(".")) {
                String e = MainActivity.ext(f);
                if (MainActivity.VIDEO.contains(e) || MainActivity.AUDIO.contains(e)) {
                    mediaFiles.add(f);
                }
            }
        }
        Collections.sort(mediaFiles, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                String na = a != null && a.getName() != null ? a.getName() : "";
                String nb = b != null && b.getName() != null ? b.getName() : "";
                return na.compareToIgnoreCase(nb);
            }
        });
        playlist.clear();
        currentChannelIndex = 0;
        for (int i = 0; i < mediaFiles.size(); i++) {
            File mf = mediaFiles.get(i);
            playlist.add(new M3uPlaylistParser.ChannelItem(mf.getName(), Uri.fromFile(mf).toString()));
            if (mf.getAbsolutePath().equals(currentFile.getAbsolutePath())) {
                currentChannelIndex = i;
            }
        }
    }

    private void startSource(final Uri uri) {
        if (uri == null) return;
        final String raw = "file".equalsIgnoreCase(uri.getScheme()) && uri.getPath() != null
                ? uri.getPath()
                : uri.toString();

        if (M3uPlaylistParser.isM3uPathOrUrl(raw)) {
            M3uPlaylistParser.setLenientTls(Prefs.lenientTls(this));
            if (titleView != null) titleView.setText(R.string.loading_playlist);
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        Net.ensureTrust(PlayerActivity.this);
                        final List<M3uPlaylistParser.ChannelItem> parsed = M3uPlaylistParser.load(raw);
                        if (destroyed) return;
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (destroyed) return;
                                if (parsed == null || parsed.isEmpty()) {
                                    playSingleUri(uri, null);
                                } else {
                                    playlist.clear();
                                    playlist.addAll(parsed);
                                    playChannel(0);
                                }
                            }
                        });
                    } catch (final Exception ex) {
                        if (destroyed) return;
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (destroyed) return;
                                if (ex instanceof javax.net.ssl.SSLException) {
                                    Toast.makeText(PlayerActivity.this, R.string.ssl_failed, Toast.LENGTH_LONG).show();
                                }
                                playSingleUri(uri, null);
                            }
                        });
                    }
                }
            }).start();
        } else {
            playSingleUri(uri, null);
        }
    }

    private void playChannel(int index) {
        if (index < 0 || index >= playlist.size() || player == null) return;
        currentChannelIndex = index;
        M3uPlaylistParser.ChannelItem item = playlist.get(index);
        if (item == null || item.url == null || item.url.trim().isEmpty()) return;
        String label = "(" + (index + 1) + "/" + playlist.size() + ") " + (item.title != null ? item.title : "");
        Uri targetUri = item.url.startsWith("/") ? Uri.fromFile(new File(item.url)) : Uri.parse(item.url);
        playSingleUri(targetUri, label);
        showOverlay();
    }

    private void playSingleUri(Uri uri, String customTitle) {
        triedSoftwareFallback = false;
        currentPlayingUri = uri;
        currentPlayingTitle = customTitle;
        playSingleUriInternal(uri, customTitle, Prefs.hwDecoding(this));
    }

    private void playSingleUriInternal(Uri uri, String customTitle, boolean useHwDecoder) {
        if (player == null || libVLC == null || uri == null) return;
        String t = customTitle;
        if (t == null || t.isEmpty()) {
            t = uri.getLastPathSegment();
            if (t == null) t = uri.getHost();
            t = (t == null ? uri.toString() : Uri.decode(t));
        }
        if (titleView != null) titleView.setText(t);

        usingHw = useHwDecoder;
        voutCount = 0;
        stateText = "Opening";
        updateStatus();
        player.stop();
        Media m = new Media(libVLC, uri);
        m.setHWDecoderEnabled(useHwDecoder, false);
        player.setMedia(m);
        m.release();
        player.setRate(speeds[speedIndex]);
        player.play();
    }

    private void jumpToNextTimeStep() {
        if (player == null) return;
        long len = player.getLength();
        long step = nextTimeStepsMs[nextTimeStepIdx];
        if (len > 0) {
            long target = Math.min(len - 1000, player.getTime() + step);
            player.setTime(Math.max(0, target));
            String stepLabel = (step == 30000L) ? "+30s" : (step == 60000L ? "+1m" : "+5m");
            Toast.makeText(this, getString(R.string.next_time) + " (" + stepLabel + ")", Toast.LENGTH_SHORT).show();
        } else if (playlist.size() > 1) {
            int nextIdx = (currentChannelIndex + 1) % playlist.size();
            playChannel(nextIdx);
        }
        showOverlay();
    }

    private void showJumpToTimeDialog() {
        if (player == null) return;
        final long len = player.getLength();
        if (len <= 0) {
            Toast.makeText(this, "Seek not available for live stream", Toast.LENGTH_SHORT).show();
            return;
        }
        h.removeCallbacks(hide);

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (14 * getResources().getDisplayMetrics().density);
        container.setPadding(pad, pad / 2, pad, pad / 2);

        TextView info = new TextView(this);
        info.setText("Current: " + fmt(player.getTime()) + "  /  Total: " + fmt(len));
        info.setPadding(0, 0, 0, pad / 2);
        container.addView(info);

        final EditText input = new EditText(this);
        input.setHint(R.string.jump_hint);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME);
        input.setText(fmt(player.getTime()));
        input.selectAll();
        container.addView(input);

        new AlertDialog.Builder(this)
                .setTitle(R.string.jump_to_time)
                .setView(container)
                .setPositiveButton(R.string.ok, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        long targetMs = parseTimeToMs(input.getText().toString().trim());
                        if (targetMs < 0) {
                            Toast.makeText(PlayerActivity.this, R.string.invalid_time, Toast.LENGTH_SHORT).show();
                        } else {
                            if (targetMs > len) targetMs = len - 1000;
                            if (targetMs < 0) targetMs = 0;
                            if (player != null) player.setTime(targetMs);
                        }
                        showOverlay();
                    }
                })
                .setNegativeButton(R.string.cancel, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        showOverlay();
                    }
                })
                .show();
    }

    static long parseTimeToMs(String text) {
        if (text == null || text.isEmpty()) return -1;
        try {
            String[] parts = text.split(":");
            long totalSec = 0;
            if (parts.length == 3) {
                long h = Long.parseLong(parts[0].trim());
                long m = Long.parseLong(parts[1].trim());
                long s = Long.parseLong(parts[2].trim());
                if (h < 0 || m < 0 || m >= 60 || s < 0 || s >= 60) return -1;
                totalSec = h * 3600 + m * 60 + s;
            } else if (parts.length == 2) {
                long m = Long.parseLong(parts[0].trim());
                long s = Long.parseLong(parts[1].trim());
                if (m < 0 || s < 0 || s >= 60) return -1;
                totalSec = m * 60 + s;
            } else if (parts.length == 1) {
                totalSec = Long.parseLong(parts[0].trim());
                if (totalSec < 0) return -1;
            } else {
                return -1;
            }
            return totalSec * 1000L;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void cycleSpeed() {
        if (player == null) return;
        speedIndex = (speedIndex + 1) % speeds.length;
        float r = speeds[speedIndex];
        player.setRate(r);
        if (btnSpeed != null) btnSpeed.setText(speedLabel(r));
        showOverlay();
    }

    private void showMediaInfoDialog() {
        if (player == null) return;
        h.removeCallbacks(hide);

        long len = player.getLength();
        long t = player.getTime();
        StringBuilder sb = new StringBuilder();
        sb.append("Title: ").append(titleView != null ? titleView.getText() : "").append("\n");
        sb.append("Time: ").append(fmt(t)).append(" / ").append(len > 0 ? fmt(len) : "LIVE").append("\n");
        sb.append("Speed: ").append(speedLabel(speeds[speedIndex])).append("\n");
        sb.append("Decoder: ").append(usingHw ? "Hardware (HW)" : "Software (SW)").append("\n");
        sb.append("List items: ").append(playlist.size()).append("\n");
        if (currentPlayingUri != null) {
            sb.append("URI: ").append(currentPlayingUri.toString());
        }

        new AlertDialog.Builder(this)
                .setTitle(R.string.info_label)
                .setMessage(sb.toString())
                .setNeutralButton(R.string.aspect, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        scaleIndex = (scaleIndex + 1) % scaleTypes.length;
                        if (player != null) player.setVideoScale(scaleTypes[scaleIndex]);
                        showOverlay();
                    }
                })
                .setPositiveButton(R.string.tracks, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        showTracksDialog();
                    }
                })
                .setNegativeButton(R.string.ok, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        showOverlay();
                    }
                })
                .show();
    }

    private void showTracksDialog() {
        if (player == null) return;
        final MediaPlayer.TrackDescription[] audioTracks = player.getAudioTracks();
        final MediaPlayer.TrackDescription[] spuTracks = player.getSpuTracks();

        final List<String> labels = new ArrayList<String>();
        final List<Integer> ids = new ArrayList<Integer>();
        final List<Boolean> isAudio = new ArrayList<Boolean>();

        if (audioTracks != null) {
            for (MediaPlayer.TrackDescription td : audioTracks) {
                if (td == null) continue;
                labels.add("Audio: " + td.name);
                ids.add(td.id);
                isAudio.add(true);
            }
        }
        if (spuTracks != null) {
            for (MediaPlayer.TrackDescription td : spuTracks) {
                if (td == null) continue;
                labels.add("Subtitle: " + td.name);
                ids.add(td.id);
                isAudio.add(false);
            }
        }

        if (labels.isEmpty()) {
            Toast.makeText(this, R.string.no_tracks, Toast.LENGTH_SHORT).show();
            return;
        }

        String[] items = labels.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle(R.string.tracks)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (player != null && which >= 0 && which < ids.size()) {
                            if (isAudio.get(which)) {
                                player.setAudioTrack(ids.get(which));
                            } else {
                                player.setSpuTrack(ids.get(which));
                            }
                        }
                        showOverlay();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showDisplayListDialog() {
        if (playlist.isEmpty()) {
            Toast.makeText(this, R.string.empty_playlist, Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[playlist.size()];
        for (int i = 0; i < playlist.size(); i++) {
            M3uPlaylistParser.ChannelItem item = playlist.get(i);
            String title = item != null && item.title != null ? item.title : "";
            names[i] = (i + 1) + ". " + title;
        }
        int checked = currentChannelIndex >= 0 && currentChannelIndex < names.length ? currentChannelIndex : 0;
        new AlertDialog.Builder(this)
                .setTitle(R.string.channels)
                .setSingleChoiceItems(names, checked, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        dialog.dismiss();
                        playChannel(which);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showOverlay() {
        if (overlay == null) return;
        overlay.setVisibility(View.VISIBLE);
        h.removeCallbacks(hide);
        long delay = Prefs.hideDelayMs(this);
        if (delay > 0) h.postDelayed(hide, delay);   // 0 = controls stay visible
    }

    private void togglePlay() {
        if (player == null) return;
        if (player.isPlaying()) player.pause();
        else player.play();
        showOverlay();
    }

    private boolean resumeOnStart = false;
    private boolean rightDown = false, leftDown = false;
    private boolean rightLongPressTriggered = false;
    private long lastRightAccelMs = 0L;

    private boolean leftLongPressTriggered = false;
    private long lastLeftAccelMs = 0L;

    private final Runnable rightLongPressRunnable = new Runnable() {
        @Override
        public void run() {
            rightLongPressTriggered = true;
            accelerateVideo();
        }
    };

    private final Runnable leftLongPressRunnable = new Runnable() {
        @Override
        public void run() {
            leftLongPressTriggered = true;
            accelerateVideo();
        }
    };

    private void accelerateVideo() {
        if (player == null) return;
        if (speedIndex < speeds.length - 1) {
            speedIndex++;
        } else {
            speedIndex = 2; // wrap back to 1.0x after max speed
        }
        float r = speeds[speedIndex];
        player.setRate(r);
        if (btnSpeed != null) btnSpeed.setText(speedLabel(r));
        Toast.makeText(this, "Speed: " + speedLabel(r), Toast.LENGTH_SHORT).show();
        showOverlay();
    }

    private void moveRightFiveSeconds() {
        if (player == null) return;
        long len = player.getLength();
        if (len > 0) {
            long target = Math.min(Math.max(0L, len - 1000L), player.getTime() + Prefs.seekStepMs(this));
            player.setTime(target);
            Toast.makeText(this, "+" + (Prefs.seekStepMs(this) / 1000) + "s (" + fmt(target) + ")", Toast.LENGTH_SHORT).show();
        }
        showOverlay();
    }

    private void rewindVideoBackward() {
        if (player == null) return;
        long len = player.getLength();
        if (len > 0) {
            long target = Math.max(0L, player.getTime() - Prefs.seekStepMs(this));
            player.setTime(target);
            Toast.makeText(this, "-" + (Prefs.seekStepMs(this) / 1000) + "s (" + fmt(target) + ")", Toast.LENGTH_SHORT).show();
        }
        showOverlay();
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent ev) {
        if (player == null) return super.onKeyDown(code, ev);
        boolean visible = overlay != null && overlay.getVisibility() == View.VISIBLE;
        boolean dpad = code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
                || code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN;
        if (dpad && visible) {
            showOverlay();                       // controls visible: let the D-pad move focus between buttons
            return super.onKeyDown(code, ev);
        }
        if (dpad && (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN)) {
            showOverlay();                       // controls hidden: UP/DOWN brings them back
            return true;
        }
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_SPACE:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                if (!visible) {
                    togglePlay();
                    return true;
                }
                return super.onKeyDown(code, ev);
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                if (ev != null && ev.getRepeatCount() == 0) {
                    rightDown = true;
                    rightLongPressTriggered = false;
                    h.removeCallbacks(rightLongPressRunnable);
                    h.postDelayed(rightLongPressRunnable, 550L);
                } else if (ev != null && ev.getRepeatCount() >= 2) {
                    long now = System.currentTimeMillis();
                    if (now - lastRightAccelMs > 650L) {
                        rightLongPressTriggered = true;
                        lastRightAccelMs = now;
                        accelerateVideo();
                    }
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                if (ev != null && ev.getRepeatCount() == 0) {
                    leftDown = true;
                    leftLongPressTriggered = false;
                    h.removeCallbacks(leftLongPressRunnable);
                    h.postDelayed(leftLongPressRunnable, 550L);
                } else if (ev != null && ev.getRepeatCount() >= 2) {
                    long now = System.currentTimeMillis();
                    if (now - lastLeftAccelMs > 650L) {
                        leftLongPressTriggered = true;
                        lastLeftAccelMs = now;
                        accelerateVideo();
                    }
                }
                return true;
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_INFO:
                showMediaInfoDialog();
                return true;
            case KeyEvent.KEYCODE_MEDIA_STOP:
                finish();
                return true;
            default:
                return super.onKeyDown(code, ev);
        }
    }

    @Override
    public boolean onKeyUp(int code, KeyEvent ev) {
        if ((code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) && rightDown) {
            rightDown = false;
            h.removeCallbacks(rightLongPressRunnable);
            if (!rightLongPressTriggered) {
                moveRightFiveSeconds();
            }
            rightLongPressTriggered = false;
            return true;
        }
        if ((code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_MEDIA_REWIND) && leftDown) {
            leftDown = false;
            h.removeCallbacks(leftLongPressRunnable);
            if (!leftLongPressTriggered) {
                rewindVideoBackward();
            }
            leftLongPressTriggered = false;
            return true;
        }
        return super.onKeyUp(code, ev);
    }

    @Override
    protected void onStop() {
        super.onStop();
        resumeOnStart = player != null && player.isPlaying();
        if (player != null) player.pause();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (resumeOnStart && player != null) player.play();   // e.g. back from the settings screen
        resumeOnStart = false;
        showOverlay();
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        super.onDestroy();
        h.removeCallbacksAndMessages(null);
        if (player != null) {
            player.stop();
            player.detachViews();
            player.release();
            player = null;
        }
        if (libVLC != null) {
            libVLC.release();
            libVLC = null;
        }
    }
}
```[cite: 11]
