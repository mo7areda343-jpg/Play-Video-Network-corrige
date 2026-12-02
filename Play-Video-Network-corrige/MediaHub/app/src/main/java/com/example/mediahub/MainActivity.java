package com.example.mediahub;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** File browser over every readable storage volume (internal, SD, USB) across Android versions. */
public class MainActivity extends Activity {

    static final Set<String> VIDEO = set("mp4", "mkv", "avi", "mov", "wmv", "flv", "webm", "ts",
            "m2ts", "mts", "mpg", "mpeg", "3gp", "3g2", "m4v", "vob", "rm", "rmvb", "ogv", "ogg",
            "divx", "xvid", "asf", "f4v", "dat", "ifo", "iso", "wtv", "dvr-ms");
    static final Set<String> AUDIO = set("mp3", "flac", "wav", "ogg", "m4a", "aac", "wma", "opus", "mka", "amr", "3ga", "ac3", "dts");
    static final Set<String> LISTS = set("m3u", "m3u8", "pls");
    static final Set<String> IMAGE = set("jpg", "jpeg", "png", "gif", "bmp", "webp", "heic", "heif", "tif", "tiff", "ico");

    static Set<String> set(String... a) { return new HashSet<String>(Arrays.asList(a)); }

    static String ext(File f) {
        String n = f.getName().toLowerCase(Locale.US);
        int i = n.lastIndexOf('.');
        return i < 0 ? "" : n.substring(i + 1);
    }

    static String size(long b) {
        if (b < 1024) return b + " B";
        double v = b / 1024.0;
        if (v < 1024) return String.format(Locale.US, "%.0f KB", v);
        v /= 1024;
        if (v < 1024) return String.format(Locale.US, "%.1f MB", v);
        return String.format(Locale.US, "%.2f GB", v / 1024);
    }

    private final List<File> items = new ArrayList<File>();
    private List<File> roots = new ArrayList<File>();
    private File current;               // null = list of storage roots
    private ArrayAdapter<File> adapter;
    private TextView pathView;
    private ListView listView;
    private int loadToken = 0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        CrashLog.showPrevious(this);
        pathView = (TextView) findViewById(R.id.path);
        final ListView list = (ListView) findViewById(R.id.list);
        listView = list;

        adapter = new ArrayAdapter<File>(this, R.layout.item_file, items) {
            @Override
            public View getView(int pos, View convert, ViewGroup parent) {
                try {
                    return rowView(pos, convert, parent);
                } catch (Throwable t) {          // one bad row must never take the whole app down
                    CrashLog.report(MainActivity.this, t);
                    return convert != null ? convert : getLayoutInflater().inflate(R.layout.item_file, parent, false);
                }
            }

            private View rowView(int pos, View convert, ViewGroup parent) {
                View v = convert != null ? convert
                        : getLayoutInflater().inflate(R.layout.item_file, parent, false);
                File f = getItem(pos);
                ImageView icon = (ImageView) v.findViewById(R.id.icon);
                TextView name = (TextView) v.findViewById(R.id.name);
                TextView meta = (TextView) v.findViewById(R.id.meta);

                if (current == null) {
                    icon.setImageResource(android.R.drawable.ic_menu_save);
                    name.setText(rootLabel(f));
                    meta.setText(f.getAbsolutePath());
                    return v;
                }
                if (f.getName().equals("..")) {
                    icon.setImageResource(android.R.drawable.ic_menu_revert);
                    name.setText("..");
                    meta.setText("Parent directory");
                    return v;
                }
                if (f.isDirectory()) {
                    icon.setImageResource(android.R.drawable.ic_menu_compass);
                    name.setText(f.getName());
                    meta.setText("Folder");
                return v;
            }
                String e = ext(f);
                int ic = VIDEO.contains(e) || LISTS.contains(e) ? android.R.drawable.ic_media_play
                        : AUDIO.contains(e) ? android.R.drawable.ic_lock_silent_mode_off
                        : IMAGE.contains(e) ? android.R.drawable.ic_menu_gallery
                        : android.R.drawable.ic_menu_agenda;
                icon.setImageResource(ic);
                name.setText(f.getName());
                meta.setText((e.isEmpty() ? "FILE" : e.toUpperCase(Locale.US)) + "  •  " + size(f.length()));
                return v;
            }
        };
        list.setAdapter(adapter);

        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int pos, long id) {
                try {
                    File f = items.get(pos);
                    if (current == null) { open(f); return; }
                    if (f.getName().equals("..")) { up(); return; }
                    if (f.isDirectory()) open(f); else launch(f);
                } catch (Throwable t) {
                    CrashLog.report(MainActivity.this, t);
                    Toast.makeText(MainActivity.this, String.valueOf(t), Toast.LENGTH_LONG).show();
                }
            }
        });

        findViewById(R.id.btn_url).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { askUrl(); }
        });
        findViewById(R.id.btn_settings).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(MainActivity.this, SettingsActivity.class)); }
        });
        findViewById(R.id.btn_refresh).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { refresh(); }
        });

        ensureStoragePermissionsThenLoad();
        UpdateHelper.maybeAutoCheck(this);
    }

    private void ensureStoragePermissionsThenLoad() {
        if (Build.VERSION.SDK_INT >= 23) {
            List<String> needed = new ArrayList<String>();
            if (Build.VERSION.SDK_INT >= 33) {
                if (checkSelfPermission(android.Manifest.permission.READ_MEDIA_VIDEO) != PackageManager.PERMISSION_GRANTED) {
                    needed.add(android.Manifest.permission.READ_MEDIA_VIDEO);
                }
                if (checkSelfPermission(android.Manifest.permission.READ_MEDIA_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    needed.add(android.Manifest.permission.READ_MEDIA_AUDIO);
                }
                if (checkSelfPermission(android.Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED) {
                    needed.add(android.Manifest.permission.READ_MEDIA_IMAGES);
                }
            } else {
                if (checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                    needed.add(android.Manifest.permission.READ_EXTERNAL_STORAGE);
                }
            }
            if (!needed.isEmpty()) {
                requestPermissions(needed.toArray(new String[0]), 101);
                return;
            }
        }
        refresh();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 101) {
            refresh();
        }
    }

    private void refresh() {
        roots = findRoots();
        if (current == null) showRoots(); else open(current);
    }

    private List<File> findRoots() {
        Map<String, File> found = new LinkedHashMap<String, File>();
        addIfReadable(found, Environment.getExternalStorageDirectory());
        String sec = System.getenv("SECONDARY_STORAGE");
        if (sec != null) for (String p : sec.split(":")) addIfReadable(found, new File(p));
        String emu = System.getenv("EMULATED_STORAGE_TARGET");
        if (emu != null) addIfReadable(found, new File(emu));
        if (Build.VERSION.SDK_INT >= 19) {
            for (File d : getExternalFilesDirs(null)) {
                File r = ascendToVolumeRoot(d);
                if (r != null) addIfReadable(found, r);
            }
        }
        for (String base : new String[]{"/storage", "/mnt", "/mnt/media_rw", "/usb_storage", "/udisk"}) {
            File dir = new File(base);
            File[] list = dir.listFiles();
            if (list == null) continue;
            for (File f : list) {
                if (f.isDirectory() && !isSystemMount(f.getName())) {
                    addIfReadable(found, f);
                }
            }
        }
        File emu0 = new File("/storage/emulated/0");
        addIfReadable(found, emu0);
        for (String p : VolumeScanner.fromStorageManager(this)) addIfReadable(found, new File(p));
        for (String p : VolumeScanner.fromProcMounts()) addIfReadable(found, new File(p));
        return withNestedUsbVolumes(found);
    }

    /** Amlogic/Rockchip boxes mount sticks at /mnt/usb/sda1: show sda1 itself instead of its parent "usb". */
    private static List<File> withNestedUsbVolumes(Map<String, File> found) {
        final List<File> out = new ArrayList<File>() {
            private final java.util.Set<String> seen = new java.util.HashSet<String>();
            @Override public boolean add(File f) { return seen.add(f.getPath()) && super.add(f); }
        };
        for (File r : found.values()) {
            String n = r.getName().toLowerCase(Locale.US);
            boolean usbParent = n.equals("usb") || n.equals("usb_storage") || n.equals("udisk") || n.equals("usbotg");
            File[] kids = usbParent ? r.listFiles() : null;
            int added = 0;
            if (kids != null) {
                for (File k : kids) {
                    if (k.isDirectory() && k.canRead() && !k.getName().startsWith(".")) { out.add(canon(k)); added++; }
                }
            }
            if (added == 0) out.add(r);
        }
        return out;
    }

    private static boolean isSystemMount(String n) {
        return n.equals("emulated") || n.equals("self") || n.equals("asec") || n.equals("obb")
                || n.equals("secure") || n.equals("shell") || n.equals("runtime") || n.equals("knox-emulated");
    }

    private static void addIfReadable(Map<String, File> map, File f) {
        if (f == null || !f.isDirectory() || !f.canRead()) return;
        File c = canon(f);
        if (!map.containsKey(c.getPath())) map.put(c.getPath(), c);
    }

    private static File canon(File f) {
        try { return f.getCanonicalFile(); } catch (IOException e) { return f; }
    }

    private static File ascendToVolumeRoot(File d) {
        if (d == null) return null;
        File cur = d;
        while (cur.getParentFile() != null) {
            File p = cur.getParentFile();
            if (p.getName().equals("storage") || p.getName().equals("mnt") || p.getName().equals("media_rw")) return cur;
            if (p.getPath().equals("/")) break;
            cur = p;
        }
        return null;
    }

    private String rootLabel(File f) {
        File primary = canon(Environment.getExternalStorageDirectory());
        if (f.equals(primary)) return "Internal Storage";
        return "USB / SD — " + f.getName();
    }

    private void showRoots() {
        loadToken++;
        current = null;
        pathView.setText("Storage (" + roots.size() + " volumes)");
        items.clear();
        items.addAll(roots);
        adapter.notifyDataSetChanged();
    }

    private static final class Listing {
        final List<File> dirs = new ArrayList<File>();
        final List<File> files = new ArrayList<File>();
    }

    /** Lists the folder on a background thread: a USB stick can take seconds, which froze the screen. */
    private void open(final File dir) {
        final int token = ++loadToken;
        pathView.setText(dir.getAbsolutePath() + "  ...");
        new AsyncTask<Void, Void, Listing>() {
            private String error;

            @Override
            protected Listing doInBackground(Void... v) {
                try {
                    File[] list = dir.listFiles();
                    if (list == null) { error = "no access"; return null; }
                    Listing r = new Listing();
                    for (File f : list) {
                        if (f.getName().startsWith(".")) continue;
                        if (f.isDirectory()) r.dirs.add(f); else r.files.add(f);
                    }
                    Comparator<File> byName = new Comparator<File>() {
                        @Override public int compare(File x, File y) {
                            return x.getName().compareToIgnoreCase(y.getName());
                        }
                    };
                    Collections.sort(r.dirs, byName);
                    Collections.sort(r.files, byName);
                    return r;
                } catch (Throwable t) {
                    error = String.valueOf(t);
                    CrashLog.report(MainActivity.this, t);
                    return null;
                }
            }

            @Override
            protected void onPostExecute(Listing r) {
                if (token != loadToken || isFinishing()) return;     // the user already went elsewhere
                if (r == null) {
                    Toast.makeText(MainActivity.this, getString(R.string.folder_error, String.valueOf(error)), Toast.LENGTH_LONG).show();
                    pathView.setText(current == null ? "Storage" : current.getAbsolutePath());
                    return;
                }
                current = dir;
                pathView.setText(dir.getAbsolutePath());
                items.clear();
                items.add(new File(dir, ".."));
                items.addAll(r.dirs);
                items.addAll(r.files);
                adapter.notifyDataSetChanged();
                listView.setSelection(0);
            }
        }.execute();
    }

    private void up() {
        if (current == null) return;
        for (File r : roots) {
            if (r.equals(current)) { showRoots(); return; }
        }
        File p = current.getParentFile();
        if (p != null && p.canRead()) open(p); else showRoots();
    }

    private void launch(File f) {
        String e = ext(f);
        if (IMAGE.contains(e)) {
            startActivity(new Intent(this, ImageActivity.class).putExtra("path", f.getAbsolutePath()));
        } else if (VIDEO.contains(e) || AUDIO.contains(e) || LISTS.contains(e)) {
            startActivity(new Intent(this, PlayerActivity.class).putExtra("uri", Uri.fromFile(f).toString()));
        } else {
            askUnknown(f);
        }
    }

    /** Unknown extension: libVLC can still probe the content, so offer to play it, or hand it to another app. */
    private void askUnknown(final File f) {
        final Uri uri = Uri.fromFile(f);
        new AlertDialog.Builder(this)
                .setTitle(R.string.unknown_title)
                .setItems(new CharSequence[]{getString(R.string.unknown_play), getString(R.string.unknown_other)},
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int which) {
                                if (which == 0) {
                                    startActivity(new Intent(MainActivity.this, PlayerActivity.class).putExtra("uri", uri.toString()));
                                    return;
                                }
                                Intent view = new Intent(Intent.ACTION_VIEW);
                                view.setDataAndType(uri, "*/*");
                                try {
                                    startActivity(Intent.createChooser(view, f.getName()));
                                } catch (ActivityNotFoundException ex) {
                                    Toast.makeText(MainActivity.this, "No app can open this file", Toast.LENGTH_SHORT).show();
                                }
                            }
                        })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void askUrl() {
        final EditText input = new EditText(this);
        input.setHint(R.string.url_hint);
        input.setSingleLine(true);
        new AlertDialog.Builder(this)
                .setTitle(R.string.network_stream)
                .setView(input)
                .setPositiveButton(R.string.ok, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String u = input.getText().toString().trim();
                        if (!u.isEmpty()) {
                            if (!u.contains("://")) u = "http://" + u;
                            if (LinkKind.classify(u) == LinkKind.IMAGE) {
                                startActivity(new Intent(MainActivity.this, ImageActivity.class).putExtra("url", u));
                            } else {
                                startActivity(new Intent(MainActivity.this, PlayerActivity.class).putExtra("uri", u));
                            }
                        }
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** MENU on the remote opens the settings (as in Kodi and RetroArch). */
    @Override
    public boolean onKeyUp(int code, KeyEvent ev) {
        if (code == KeyEvent.KEYCODE_MENU) {
            startActivity(new Intent(this, SettingsActivity.class));
            return true;
        }
        return super.onKeyUp(code, ev);
    }

    @Override
    public void onBackPressed() {
        if (current != null) up(); else super.onBackPressed();
    }
}
