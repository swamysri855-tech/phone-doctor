package com.swamy.phonedoctor;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.usage.NetworkStats;
import android.app.usage.NetworkStatsManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    static final int C_GREEN = 0xFF1B7F3B;
    static final int C_DARK = 0xFF0F4D24;
    static final int C_BG = 0xFFF2F6F3;
    static final int C_RED = 0xFFC62828;
    static final int C_GREY = 0xFF5F6F65;
    static final int C_AMBER = 0xFFEF6C00;
    static final int C_LIGHT = 0xFF8DA597;

    static final int REQ_VPN = 77;
    static final int REQ_PERM = 11;
    static final int REQ_NOTIF = 12;
    static final int REQ_MOVE = 13;
    ArrayList<Scanner.Item> moveSel;

    static final int S_HOME = 0, S_RES = 1, S_FILES = 2, S_APPS = 3, S_WA = 5, S_TRASH = 6, S_SET = 7, S_SCAN = 9, S_ABOUT = 10;

    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    static final long DAY = 86400000L;

    LinearLayout root;
    final Handler ui = new Handler(Looper.getMainLooper());
    int screen = S_HOME;

    ArrayList<Scanner.Cat> cats = null;
    Scanner.Cat openCat = null;
    TextView sumTv = null;
    StorageBar sumBar = null;

    final ExecutorService pool = Executors.newFixedThreadPool(2);
    final LruCache<String, Bitmap> thumbCache = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override
        protected int sizeOf(String k, Bitmap b) {
            return b.getByteCount();
        }
    };
    static final Set<String> IMG = new HashSet<>(Arrays.asList("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif"));
    static final Set<String> VID = new HashSet<>(Arrays.asList("mp4", "mkv", "3gp", "mov", "avi", "webm", "m4v", "mpg", "mpeg", "flv", "ts"));
    static final Set<String> AUD = new HashSet<>(Arrays.asList("mp3", "m4a", "aac", "wav", "ogg", "opus", "amr", "flac", "wma"));

    ArrayList<AppRow> apps = null;
    boolean appsLoading = false;
    boolean appsDirty = false;
    int appTab = 0;
    FrameLayout appBody = null;

    static class AppRow {
        String pkg;
        String label;
        long mobile;
        long wifi;
        long fg;
        long last;
    }

    // ====================== జీవిత చక్రం ======================

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(C_DARK);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        setContentView(root);
        if (Build.VERSION.SDK_INT < 30
                && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{
                    android.Manifest.permission.READ_EXTERNAL_STORAGE,
                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_PERM);
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (Util.hasAllFiles(MainActivity.this)) Trash.purgeOld();
                } catch (Throwable ignored) {
                }
            }
        }).start();
        showHome();
        if (Util.prefs(this).getBoolean("low_alert", true)) {
            try {
                WeeklyJob.scheduleLow(this, true);
            } catch (Exception ignored) {
            }
        }
        if (!Util.prefs(this).getBoolean("welcomed", false)) showWelcome();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (screen == S_HOME) showHome();
        if (screen == S_APPS && appsDirty) {
            appsDirty = false;
            apps = null;
            showApps();
        }
    }

    @Override
    public void onBackPressed() {
        if (screen == S_FILES) showResults();
        else if (screen != S_HOME) showHome();
        else super.onBackPressed();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (screen == S_HOME) showHome();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_MOVE) {
            if (res == RESULT_OK && data != null && data.getData() != null) {
                doMove(data.getData());
            } else {
                toast("ఫోల్డర్ ఎంచుకోలేదు, ఏమీ మారలేదు");
            }
            return;
        }
        if (req == REQ_VPN) {
            if (res == RESULT_OK) startGuard();
            else toast("VPN అనుమతి ఇవ్వలేదు, రక్షణ ఆన్ కాలేదు");
            if (screen == S_APPS) showApps();
        }
    }

    // ====================== చిన్న సహాయకాలు ======================

    int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    TextView tv(String t, int sp, boolean bold, int color) {
        TextView x = new TextView(this);
        x.setText(t);
        x.setTextSize(sp);
        x.setTextColor(color);
        if (bold) x.setTypeface(Typeface.DEFAULT_BOLD);
        return x;
    }

    LinearLayout col() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    LinearLayout.LayoutParams lp(int w, int h, float wt, int marginDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h, wt);
        p.setMargins(dp(marginDp), dp(marginDp), dp(marginDp), dp(marginDp));
        return p;
    }

    /** తెల్ల కార్డు (LinearLayout లో చేర్చడానికి) */
    LinearLayout card() {
        LinearLayout l = col();
        l.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.WHITE);
        g.setCornerRadius(dp(12));
        l.setBackground(g);
        l.setLayoutParams(lp(MATCH, WRAP, 0, 6));
        return l;
    }

    Button btn(String t, int bg, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(15);
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(dp(10));
        b.setBackground(g);
        b.setPadding(dp(12), dp(8), dp(12), dp(8));
        b.setOnClickListener(l);
        return b;
    }

    Button sbtn(String t, int bg, View.OnClickListener l) {
        Button b = btn(t, bg, l);
        b.setTextSize(12);
        b.setPadding(dp(8), dp(4), dp(8), dp(4));
        b.setMinHeight(dp(36));
        b.setMinimumHeight(dp(36));
        return b;
    }

    Button bigBtn(String t, int bg, View.OnClickListener l) {
        Button b = btn(t, bg, l);
        b.setTextSize(17);
        b.setPadding(dp(16), dp(14), dp(16), dp(14));
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        return b;
    }

    ScrollView sv(View content) {
        ScrollView s = new ScrollView(this);
        s.addView(content, new ViewGroup.LayoutParams(MATCH, WRAP));
        return s;
    }

    void setScreen(int id, String title, View body, View bottom) {
        screen = id;
        root.removeAllViews();
        root.setBackgroundColor(C_BG);
        LinearLayout bar = row();
        bar.setBackgroundColor(C_GREEN);
        bar.setPadding(dp(14), dp(12), dp(14), dp(12));
        if (id != S_HOME) {
            TextView back = tv("←", 24, true, Color.WHITE);
            back.setPadding(0, 0, dp(16), 0);
            back.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    onBackPressed();
                }
            });
            bar.addView(back);
        }
        bar.addView(tv(title, 19, true, Color.WHITE), new LinearLayout.LayoutParams(0, WRAP, 1f));
        root.addView(bar, new LinearLayout.LayoutParams(MATCH, WRAP));
        root.addView(body, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        if (bottom != null) root.addView(bottom, new LinearLayout.LayoutParams(MATCH, WRAP));
        TextView foot = tv(Branding.FOOTER, 11, false, C_GREY);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(dp(8), dp(5), dp(8), dp(6));
        foot.setBackgroundColor(0xFFE4ECE6);
        foot.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openUrl(Branding.SITE);
            }
        });
        root.addView(foot, new LinearLayout.LayoutParams(MATCH, WRAP));
    }

    LinearLayout bottomBar() {
        LinearLayout b = row();
        b.setBackgroundColor(Color.WHITE);
        b.setPadding(dp(8), dp(8), dp(8), dp(8));
        return b;
    }

    String relPath(File f) {
        String p = f.getParent();
        String r = Util.storageRoot().getAbsolutePath();
        if (p == null) return "";
        if (p.startsWith(r)) p = p.substring(r.length());
        return p.isEmpty() ? "/" : p;
    }

    String dur(long ms) {
        long m = ms / 60000;
        if (m < 1) return "తెరవలేదు";
        if (m < 60) return m + " నిమిషాలు";
        return (m / 60) + " గంటలు";
    }

    void askAllFiles() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                } catch (Exception e2) {
                    toast("సెట్టింగ్స్ → యాప్‌లు → ఫోన్ డాక్టర్ → అనుమతులు లో 'అన్ని ఫైళ్లు' ఇవ్వండి");
                }
            }
        } else {
            requestPermissions(new String[]{
                    android.Manifest.permission.READ_EXTERNAL_STORAGE,
                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_PERM);
        }
    }

    void openAppInfo(String pkg) {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + pkg)));
        } catch (Exception e) {
            toast("సెట్టింగ్స్ తెరవలేకపోయాను");
        }
    }

    void openApp(String pkg) {
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) {
            toast("ఈ యాప్ ఫోన్‌లో లేదు");
            return;
        }
        startActivity(i);
    }

    boolean installed(String pkg) {
        try {
            getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // ====================== బ్రాండింగ్, షేర్, ఫైల్ ప్రివ్యూ ======================

    void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            toast("బ్రౌజర్ తెరవలేకపోయాను");
        }
    }

    void dial() {
        try {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Branding.PHONE)));
        } catch (Exception e) {
            toast("ఫోన్ యాప్ తెరవలేకపోయాను");
        }
    }

    void shareApk() {
        try {
            Uri u = ShareProvider.forApk();
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("application/vnd.android.package-archive");
            i.putExtra(Intent.EXTRA_STREAM, u);
            i.putExtra(Intent.EXTRA_TEXT, "ఫోన్ డాక్టర్ — ఆయుర్వాహిని తయారీ\nఅసలు యాప్, కొత్త వెర్షన్: " + Branding.SITE);
            i.setClipData(ClipData.newRawUri("apk", u));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "యాప్ షేర్ చేయండి"));
        } catch (Exception e) {
            toast("షేర్ చేయలేకపోయాను");
        }
    }

    void shareLink() {
        try {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, "ఫోన్ డాక్టర్ — ఫోన్ క్లీనింగ్ యాప్ (ఆయుర్వాహిని తయారీ)\nఅసలు యాప్ ఇక్కడ: " + Branding.SITE);
            startActivity(Intent.createChooser(i, "లింక్ షేర్ చేయండి"));
        } catch (Exception e) {
            toast("షేర్ చేయలేకపోయాను");
        }
    }

    void shareDialog() {
        new AlertDialog.Builder(this)
                .setTitle("ఈ యాప్‌ను షేర్ చేయండి")
                .setItems(new String[]{"📦 యాప్ ఫైల్ (APK) పంపు", "🔗 వెబ్‌సైట్ లింక్ మాత్రమే పంపు"},
                        new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface d, int which) {
                                if (which == 0) shareApk();
                                else shareLink();
                            }
                        })
                .setNegativeButton("వద్దు", null)
                .show();
    }

    void openFile(File f) {
        try {
            Uri u = ShareProvider.forFile(f);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(u, ShareProvider.mimeOf(f.getName()));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
        } catch (Exception e) {
            toast("ఈ ఫైల్ తెరవడానికి ఫోన్‌లో యాప్ లేదు");
        }
    }

    /** బుట్టలో ఉన్న ఫైల్ పేరు మారి ఉంటుంది కాబట్టి, అసలు పేరు పొడిగింపుతో తెరుస్తాం */
    void openStored(File stored, String origPath) {
        try {
            Uri u = ShareProvider.forFile(stored);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(u, ShareProvider.mimeOf(new File(origPath).getName()));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
        } catch (Exception e) {
            toast("ఈ ఫైల్ తెరవడానికి ఫోన్‌లో యాప్ లేదు");
        }
    }

    static String extOf(String name) {
        int d = name.lastIndexOf('.');
        return d < 0 ? "" : name.substring(d + 1).toLowerCase(Locale.ROOT);
    }

    String emojiFor(File f, boolean dir) {
        if (dir) return "📁";
        String e = extOf(f.getName());
        if (IMG.contains(e)) return "🖼";
        if (VID.contains(e)) return "🎬";
        if (AUD.contains(e)) return "🎵";
        if (e.equals("apk")) return "📦";
        if (e.equals("pdf")) return "📕";
        if (e.equals("zip") || e.equals("rar") || e.equals("7z")) return "🗜";
        if (e.equals("xls") || e.equals("xlsx") || e.equals("csv")) return "📊";
        return "📄";
    }

    Bitmap makeThumb(File f, boolean video) {
        try {
            if (!video) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(f.getAbsolutePath(), o);
                int sample = 1;
                int mx = Math.max(o.outWidth, o.outHeight);
                while (mx / (sample * 2) >= 160) sample *= 2;
                BitmapFactory.Options o2 = new BitmapFactory.Options();
                o2.inSampleSize = sample;
                return BitmapFactory.decodeFile(f.getAbsolutePath(), o2);
            }
            MediaMetadataRetriever m = new MediaMetadataRetriever();
            try {
                m.setDataSource(f.getAbsolutePath());
                Bitmap b = m.getFrameAtTime(-1);
                if (b == null) return null;
                int w = b.getWidth(), h = b.getHeight();
                float sc = 160f / Math.max(w, h);
                if (sc < 1f) {
                    b = Bitmap.createScaledBitmap(b, Math.max(1, (int) (w * sc)), Math.max(1, (int) (h * sc)), true);
                }
                return b;
            } finally {
                try {
                    m.release();
                } catch (Exception ignored) {
                }
            }
        } catch (Throwable t) {
            return null;
        }
    }

    /** ఫైల్ పక్కన చూపే చిన్న బొమ్మ: ఫోటో/వీడియోకు నిజమైన ప్రివ్యూ, మిగతావాటికి గుర్తు. */
    View thumbBox(final File f, boolean dir) {
        FrameLayout box = new FrameLayout(this);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFFE3ECE6);
        g.setCornerRadius(dp(8));
        box.setBackground(g);
        TextView em = tv(emojiFor(f, dir), 26, false, C_GREY);
        em.setGravity(Gravity.CENTER);
        box.addView(em, new FrameLayout.LayoutParams(MATCH, MATCH));
        String e = extOf(f.getName());
        final boolean isVid = VID.contains(e);
        final boolean isImg = IMG.contains(e);
        if (!dir && (isVid || isImg)) {
            final ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View v, Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(8));
                }
            });
            iv.setClipToOutline(true);
            box.addView(iv, new FrameLayout.LayoutParams(MATCH, MATCH));
            final String key = f.getAbsolutePath() + "|" + f.lastModified();
            Bitmap cached = thumbCache.get(key);
            if (cached != null) {
                iv.setImageBitmap(cached);
            } else {
                pool.execute(new Runnable() {
                    @Override
                    public void run() {
                        final Bitmap b = makeThumb(f, isVid);
                        if (b == null) return;
                        thumbCache.put(key, b);
                        ui.post(new Runnable() {
                            @Override
                            public void run() {
                                iv.setImageBitmap(b);
                            }
                        });
                    }
                });
            }
            if (isVid) {
                TextView pl = tv("▶", 20, true, Color.WHITE);
                pl.setGravity(Gravity.CENTER);
                pl.setShadowLayer(6, 0, 0, Color.BLACK);
                box.addView(pl, new FrameLayout.LayoutParams(MATCH, MATCH));
            }
        }
        return box;
    }

    /** ఫోన్ మెమరీ బార్: ఖాళీ %, 15% కనిష్ఠ గీత, ఎంచుకున్నవి తీస్తే ఎంత ఖాళీ అవుతుందో. */
    class StorageBar extends View {
        long total = 1, free = 0, sel = 0;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        StorageBar(Context c) {
            super(c);
        }

        void set(long total, long free, long sel) {
            this.total = Math.max(1, total);
            this.free = free;
            this.sel = sel;
            invalidate();
        }

        void setSel(long sel) {
            this.sel = sel;
            invalidate();
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension(MeasureSpec.getSize(w), dp(38));
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth();
            int top = dp(2);
            int bh = dp(16);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFDDE5DF);
            c.drawRoundRect(new RectF(0, top, w, top + bh), dp(8), dp(8), p);
            float used = Math.min(1f, (float) (total - free) / total);
            float selF = Math.min(used, (float) sel / total);
            boolean low = (1f - used) < 0.15f;
            p.setColor(low ? C_RED : C_GREEN);
            float keep = w * (used - selF);
            if (keep > 0) c.drawRoundRect(new RectF(0, top, Math.max(keep, dp(8)), top + bh), dp(8), dp(8), p);
            if (selF > 0) {
                p.setColor(C_AMBER);
                c.drawRect(new RectF(keep, top, w * used, top + bh), p);
            }
            float x = w * 0.85f;
            p.setColor(0xFF263238);
            p.setStrokeWidth(dp(2));
            c.drawLine(x, 0, x, top + bh + dp(3), p);
            p.setTextSize(dp(10));
            p.setColor(0xFF263238);
            String t = "15% ఖాళీ ఇక్కడ";
            c.drawText(t, x - p.measureText(t) - dp(3), top + bh + dp(14), p);
        }
    }

    LinearLayout storageBlock(boolean forResults) {
        long[] st = Util.storage();
        long total = Math.max(1, st[0]);
        long free = st[1];
        int freePct = (int) (free * 100 / total);
        LinearLayout b = col();
        LinearLayout top = row();
        top.addView(tv(freePct + "%", 32, true, freePct < 15 ? C_RED : C_GREEN));
        LinearLayout t = col();
        t.setPadding(dp(10), 0, 0, 0);
        t.addView(tv("ఫోన్ మెమరీ ఖాళీ", 14, true, C_DARK));
        t.addView(tv(Util.size(free) + " ఖాళీ • " + Util.size(total - free) + " వాడారు • మొత్తం " + Util.size(total),
                12, false, C_GREY));
        top.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1f));
        b.addView(top);
        StorageBar bar = new StorageBar(this);
        bar.set(total, free, 0);
        b.addView(bar, new LinearLayout.LayoutParams(MATCH, WRAP));
        long need = total * 15 / 100 - free;
        if (need > 0) {
            b.addView(tv("⚠ కనీసం 15% ఖాళీ ఉండాలి. ఇంకా " + Util.size(need) + " తీయాలి.", 12, true, C_RED));
        } else {
            b.addView(tv("✔ 15% కంటే ఎక్కువ ఖాళీ ఉంది", 12, true, C_GREEN));
        }
        if (forResults) sumBar = bar;
        return b;
    }

    Bitmap loadAsset(String name) {
        try (InputStream in = getAssets().open(name)) {
            return BitmapFactory.decodeStream(in);
        } catch (Exception e) {
            return null;
        }
    }

    @SuppressWarnings("deprecation")
    String signFp() {
        try {
            Signature[] sigs;
            PackageInfo pi;
            if (Build.VERSION.SDK_INT >= 28) {
                pi = getPackageManager().getPackageInfo(getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
                sigs = pi.signingInfo.getApkContentsSigners();
            } else {
                pi = getPackageManager().getPackageInfo(getPackageName(), PackageManager.GET_SIGNATURES);
                sigs = pi.signatures;
            }
            byte[] d = MessageDigest.getInstance("SHA-256").digest(sigs[0].toByteArray());
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < d.length; i++) {
                if (i > 0) sb.append(':');
                sb.append(String.format(Locale.US, "%02X", d[i]));
            }
            return sb.toString();
        } catch (Exception e) {
            return "తెలియదు";
        }
    }

    void showWelcome() {
        Util.prefs(this).edit().putBoolean("welcomed", true).apply();
        TextView t = tv("🌿 స్వాగతం!\n\nఈ యాప్ " + Branding.BRAND + " తయారీ — " + Branding.PERSON + ".\n\n"
                + "మీ ఫోన్‌లోని చెత్త ఫైళ్లు, వాట్సాప్ పాత ఫైళ్లు శుభ్రం చేయడానికి, మొబైల్ డేటా అదుపులో ఉంచడానికి ఉపయోగపడుతుంది.\n\n"
                + "ఈ యాప్‌కు ఇంటర్నెట్ అనుమతి లేదు. మీ ఫైళ్లు ఫోన్ దాటి ఎక్కడికీ వెళ్లవు.", 14, false, C_DARK);
        t.setPadding(dp(22), dp(16), dp(22), dp(6));
        new AlertDialog.Builder(this)
                .setView(t)
                .setCancelable(false)
                .setPositiveButton("ప్రారంభించు", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        if (Build.VERSION.SDK_INT >= 33
                                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                                != PackageManager.PERMISSION_GRANTED) {
                            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
                        }
                    }
                })
                .setNegativeButton("🌐 వెబ్‌సైట్", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        openUrl(Branding.SITE);
                    }
                })
                .show();
    }

    void showAbout() {
        LinearLayout c = col();
        c.setPadding(0, dp(6), 0, dp(24));

        LinearLayout k = card();
        k.setGravity(Gravity.CENTER_HORIZONTAL);
        Bitmap ph = loadAsset("photo.jpg");
        if (ph != null) {
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(ph);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View v, Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(18));
                }
            });
            iv.setClipToOutline(true);
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(dp(150), dp(198));
            pl.setMargins(0, dp(4), 0, dp(8));
            k.addView(iv, pl);
        }
        TextView nm = tv(Branding.PERSON, 21, true, C_DARK);
        nm.setGravity(Gravity.CENTER);
        k.addView(nm);
        TextView br = tv(Branding.BRAND + " • " + Branding.SITE_SHOW, 14, true, C_GREEN);
        br.setGravity(Gravity.CENTER);
        br.setPadding(0, dp(2), 0, dp(8));
        k.addView(br);
        TextView intro = tv(Branding.INTRO, 13, false, C_GREY);
        intro.setGravity(Gravity.CENTER);
        k.addView(intro);
        ImageView lg = new ImageView(this);
        lg.setImageResource(R.drawable.logo);
        LinearLayout.LayoutParams lgp = new LinearLayout.LayoutParams(dp(96), dp(96));
        lgp.setMargins(0, dp(12), 0, dp(2));
        k.addView(lg, lgp);
        c.addView(k);

        LinearLayout b = card();
        b.addView(btn("📞  ఫోన్ చేయండి  " + Branding.PHONE, C_GREEN, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dial();
            }
        }), lp(MATCH, WRAP, 0, 3));
        b.addView(btn("🌐  వెబ్‌సైట్ చూడండి  " + Branding.SITE_SHOW, C_GREEN, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openUrl(Branding.SITE);
            }
        }), lp(MATCH, WRAP, 0, 3));
        b.addView(btn("▶  యూట్యూబ్ ఛానల్ (@ayurvaahini)", C_RED, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openUrl(Branding.YOUTUBE);
            }
        }), lp(MATCH, WRAP, 0, 3));
        b.addView(btn("📤  ఈ యాప్‌ను షేర్ చేయి", C_DARK, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shareDialog();
            }
        }), lp(MATCH, WRAP, 0, 3));
        b.addView(btn("⬇  కొత్త వెర్షన్ (వెబ్‌సైట్‌లో)", C_LIGHT, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openUrl(Branding.SITE);
            }
        }), lp(MATCH, WRAP, 0, 3));
        c.addView(b);

        LinearLayout sec = card();
        sec.addView(tv("🔒 ఇది అసలు యాప్ అని ఎలా తెలుసుకోవాలి?", 14, true, C_DARK));
        sec.addView(tv("అసలు యాప్ " + Branding.SITE_SHOW + " నుంచి మాత్రమే తీసుకోండి. వేరే చోట నుంచి వచ్చిన కాపీలను నమ్మవద్దు.\n\n"
                + "ఈ యాప్ సంతకం గుర్తు (SHA-256):\n" + signFp() + "\n\n"
                + "ఈ గుర్తు వెబ్‌సైట్‌లో చెప్పిన గుర్తుతో సరిపోతేనే అసలైనది. ఈ యాప్‌కు ఇంటర్నెట్ అనుమతి లేదు.",
                12, false, C_GREY));
        sec.addView(tv("ఫోన్ డాక్టర్ — వెర్షన్ " + Branding.VERSION, 12, true, C_GREY));
        c.addView(sec);

        setScreen(S_ABOUT, "మా గురించి", sv(c), null);
    }

    // ====================== హోమ్ ======================

    void showHome() {
        LinearLayout c = col();
        c.setPadding(0, dp(6), 0, dp(24));

        LinearLayout brand = card();
        LinearLayout brRow = row();
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo);
        brRow.addView(logo, new LinearLayout.LayoutParams(dp(62), dp(62)));
        LinearLayout brTxt = col();
        brTxt.setPadding(dp(12), 0, 0, 0);
        brTxt.addView(tv(Branding.BRAND, 20, true, C_DARK));
        brTxt.addView(tv(Branding.PERSON, 13, false, C_GREY));
        brTxt.addView(tv(Branding.SITE_SHOW, 12, true, C_GREEN));
        brRow.addView(brTxt, new LinearLayout.LayoutParams(0, WRAP, 1f));
        brand.addView(brRow);
        LinearLayout brBtns = row();
        brBtns.addView(sbtn("🌿 వెబ్‌సైట్ చూడండి", C_GREEN, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openUrl(Branding.SITE);
            }
        }), lp(0, WRAP, 1f, 2));
        brBtns.addView(sbtn("ℹ మా గురించి", C_DARK, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAbout();
            }
        }), lp(0, WRAP, 1f, 2));
        brand.addView(brBtns);
        c.addView(brand);

        if (!Util.hasAllFiles(this)) {
            LinearLayout k = card();
            k.addView(tv("⚠ ముందుగా అనుమతి కావాలి", 16, true, C_RED));
            k.addView(tv("ఫైళ్లు స్కాన్ చేయడానికి, శుభ్రం చేయడానికి 'అన్ని ఫైళ్ల యాక్సెస్' అనుమతి ఇవ్వండి. "
                    + "ఈ యాప్‌కు ఇంటర్నెట్ అనుమతి అసలే లేదు — మీ ఫైళ్లు ఫోన్ దాటి వెళ్లవు.", 13, false, C_GREY));
            k.addView(btn("అనుమతి ఇవ్వండి", C_GREEN, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    askAllFiles();
                }
            }), lp(MATCH, WRAP, 0, 4));
            c.addView(k);
        }
        if (!Util.hasUsageAccess(this)) {
            LinearLayout k = card();
            k.addView(tv("ℹ యాప్‌ల వివరాలకు అనుమతి", 15, true, C_AMBER));
            k.addView(tv("ఏ యాప్ ఎంత డేటా వాడిందో, ఏవి వాడట్లేదో చూపడానికి 'వినియోగ యాక్సెస్' ఇవ్వండి "
                    + "(ఫోన్ డాక్టర్ ను ఆన్ చేయండి).", 13, false, C_GREY));
            k.addView(btn("వినియోగ యాక్సెస్ తెరువు", C_AMBER, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    appsDirty = true;
                    try {
                        startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
                    } catch (Exception e) {
                        toast("సెట్టింగ్స్ తెరవలేకపోయాను");
                    }
                }
            }), lp(MATCH, WRAP, 0, 4));
            c.addView(k);
        }

        // ఆరోగ్య కార్డు
        long[] st = Util.storage();
        long total = Math.max(1, st[0]);
        long free = st[1];
        int freePct = (int) (free * 100 / total);
        int usedPct = 100 - freePct;
        int score = freePct < 5 ? 25 : freePct < 10 ? 45 : freePct < 15 ? 60 : freePct < 20 ? 72 : freePct < 30 ? 85 : 95;
        ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        int ramFreePct = (int) (mi.availMem * 100 / Math.max(1, mi.totalMem));

        LinearLayout h = card();
        LinearLayout top = row();
        top.addView(tv(String.valueOf(score), 44, true, score >= 70 ? C_GREEN : (score >= 50 ? C_AMBER : C_RED)));
        LinearLayout txt = col();
        txt.setPadding(dp(14), 0, 0, 0);
        txt.addView(tv("ఫోన్ ఆరోగ్యం (100 లో)", 15, true, C_DARK));
        txt.addView(tv(score >= 85 ? "చాలా బాగుంది ✔" : (score >= 60 ? "పర్వాలేదు, శుభ్రం చేస్తే మంచిది"
                : "జాగ్రత్త — స్టోరేజ్ నిండిపోతోంది"), 13, false, C_GREY));
        top.addView(txt);
        h.addView(top);
        h.addView(storageBlock(false), new LinearLayout.LayoutParams(MATCH, WRAP));
        h.addView(tv("RAM: " + Util.size(mi.availMem) + " ఖాళీ / మొత్తం " + Util.size(mi.totalMem)
                + " (" + ramFreePct + "%)", 13, false, C_GREY));
        c.addView(h);

        // సలహాలు
        LinearLayout tips = card();
        tips.addView(tv("🩺 డాక్టర్ సలహాలు", 16, true, C_DARK));
        StringBuilder sb = new StringBuilder();
        if (freePct < 15) {
            sb.append("• స్టోరేజ్ 15% కంటే తక్కువ ఖాళీ ఉంది. ఫోన్ నెమ్మదించడానికి, కాల్/SMS స్క్రీన్ ఆలస్యంగా రావడానికి ")
                    .append("ఇదే ముఖ్య కారణం. క్రింద 'స్కాన్ & క్లీన్' చేయండి.\n");
        } else {
            sb.append("• స్టోరేజ్ బాగుంది ✔\n");
        }
        if (ramFreePct < 15) {
            sb.append("• RAM తక్కువగా ఉంది. వాడని యాప్‌లు తీసేయండి ('యాప్‌లు & డేటా' చూడండి), ఫోన్ ఒకసారి రీస్టార్ట్ చేయండి.\n");
        }
        sb.append("• వారానికి ఒకసారి ఫోన్ రీస్టార్ట్ చేస్తే మంచిది.\n");
        sb.append("• 'RAM బూస్టర్' యాప్‌లు నిజంగా పని చేయవు, వాడకండి.");
        tips.addView(tv(sb.toString(), 13, false, C_GREY));
        c.addView(tips);

        // కాల్ ఆలస్యం
        LinearLayout call = card();
        call.addView(tv("📞 కాల్ వచ్చినప్పుడు స్క్రీన్ ఆలస్యంగా వస్తోందా?", 15, true, C_DARK));
        call.addView(tv("1) 'బ్యాటరీ ఆప్టిమైజేషన్' జాబితాలో 'ఫోన్ / డయలర్' మరియు 'సందేశాలు' యాప్‌లను 'ఆప్టిమైజ్ చేయవద్దు' లో పెట్టండి.\n"
                + "2) స్క్రీన్ పైన కనిపించే (కాలర్ ID వంటి) యాప్‌లు ఎక్కువ ఉంటే తగ్గించండి.\n"
                + "3) స్టోరేజ్ కనీసం 15% ఖాళీగా ఉంచండి.", 13, false, C_GREY));
        call.addView(btn("బ్యాటరీ ఆప్టిమైజేషన్ తెరువు", C_GREEN, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                } catch (Exception e) {
                    toast("సెట్టింగ్స్ → బ్యాటరీ లో చూడండి");
                }
            }
        }), lp(MATCH, WRAP, 0, 4));
        c.addView(call);

        // ప్రధాన బటన్లు
        c.addView(bigBtn("🔍  స్కాన్ & క్లీన్ (పూర్తి శుభ్రత)", C_GREEN, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startScan();
            }
        }), lp(MATCH, WRAP, 0, 8));
        c.addView(bigBtn("💬  వాట్సాప్ సహాయం (ఆటో-డౌన్లోడ్, కాష్)", C_GREEN, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showWa();
            }
        }), lp(MATCH, WRAP, 0, 8));
        c.addView(bigBtn("📶  యాప్‌లు & మొబైల్ డేటా రక్షణ", C_GREEN, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showApps();
            }
        }), lp(MATCH, WRAP, 0, 8));
        String trashLabel = "🗑  చెత్త బుట్ట";
        if (Util.hasAllFiles(this)) {
            try {
                int n = Trash.load().size();
                if (n > 0) trashLabel += " (" + n + " ఫైళ్లు)";
            } catch (Exception ignored) {
            }
        }
        c.addView(bigBtn(trashLabel, C_LIGHT, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showTrash();
            }
        }), lp(MATCH, WRAP, 0, 8));
        c.addView(bigBtn("⚙  సెట్టింగ్స్", C_LIGHT, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSettings();
            }
        }), lp(MATCH, WRAP, 0, 8));
        c.addView(bigBtn("📤  ఈ యాప్‌ను షేర్ చేయి", C_DARK, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shareDialog();
            }
        }), lp(MATCH, WRAP, 0, 8));

        setScreen(S_HOME, "ఫోన్ డాక్టర్", sv(c), null);
    }

    // ====================== స్కాన్ ======================

    void startScan() {
        if (!Util.hasAllFiles(this)) {
            toast("ముందు 'అన్ని ఫైళ్ల యాక్సెస్' అనుమతి ఇవ్వండి");
            askAllFiles();
            return;
        }
        LinearLayout c = col();
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(dp(20), dp(60), dp(20), dp(20));
        c.addView(new ProgressBar(this));
        final TextView msg = tv("స్కాన్ మొదలైంది…", 15, false, C_GREY);
        msg.setGravity(Gravity.CENTER);
        msg.setPadding(0, dp(16), 0, dp(16));
        c.addView(msg);
        TextView note = tv("ఫైళ్లు ఎక్కువ ఉంటే 1–2 నిమిషాలు పట్టవచ్చు. ఇప్పుడు ఏదీ తీసేయడం లేదు, చూస్తున్నాం మాత్రమే.",
                12, false, C_GREY);
        note.setGravity(Gravity.CENTER);
        c.addView(note);
        setScreen(S_SCAN, "స్కాన్ అవుతోంది…", c, null);

        new Thread(new Runnable() {
            @Override
            public void run() {
                ArrayList<Scanner.Cat> res;
                try {
                    res = Scanner.scan(MainActivity.this, true, new Scanner.Progress() {
                        @Override
                        public void on(final String m) {
                            ui.post(new Runnable() {
                                @Override
                                public void run() {
                                    msg.setText(m);
                                }
                            });
                        }
                    });
                } catch (Throwable t) {
                    res = new ArrayList<>();
                }
                final ArrayList<Scanner.Cat> fres = res;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        cats = fres;
                        if (screen == S_SCAN) showResults();
                    }
                });
            }
        }).start();
    }

    boolean allSelected(Scanner.Cat cat) {
        if (cat.items.isEmpty()) return false;
        for (Scanner.Item i : cat.items) {
            if (!i.sel) return false;
        }
        return true;
    }

    void updateSummary() {
        if (sumTv == null || cats == null) return;
        ArrayList<Scanner.Item> sel = Scanner.uniqueSelected(cats);
        long s = 0;
        for (Scanner.Item i : sel) s += i.size;
        String proj = "";
        if (sumBar != null) {
            sumBar.setSel(s);
            int np = (int) (Math.min(sumBar.total, sumBar.free + s) * 100 / sumBar.total);
            proj = "\nశాశ్వతంగా తొలగిస్తే ఖాళీ → " + np + "%";
        }
        sumTv.setText("ఎంచుకున్నవి: " + sel.size() + " ఫైళ్లు • " + Util.size(s) + proj);
    }

    void showResults() {
        if (cats == null) {
            startScan();
            return;
        }
        LinearLayout c = col();
        c.setPadding(0, dp(6), 0, dp(20));
        LinearLayout sc = card();
        sc.addView(storageBlock(true));
        c.addView(sc);
        sumTv = tv("", 16, true, C_DARK);
        sumTv.setPadding(dp(14), dp(8), dp(14), dp(2));
        c.addView(sumTv);
        TextView hint = tv("ఏవి తీయాలో టిక్ చేయండి. 'చూడు ›' నొక్కి ఫైళ్లను ఒక్కొక్కటిగా చూడవచ్చు. "
                + "టిక్ లేని వాటిని ముట్టుకోం.\n💡 'బుట్టకు పంపు' చేస్తే మెమరీ ఖాళీ కాదు (7 రోజులు బుట్టలో ఉంటాయి). "
                + "వెంటనే మెమరీ ఖాళీ కావాలంటే 'శాశ్వతంగా తొలగించు' నొక్కండి.", 12, false, C_GREY);
        hint.setPadding(dp(14), 0, dp(14), dp(6));
        c.addView(hint);
        if (cats.isEmpty()) {
            TextView ok = tv("✔ చెత్త ఏమీ దొరకలేదు. మీ ఫోన్ శుభ్రంగా ఉంది!", 16, true, C_GREEN);
            ok.setPadding(dp(14), dp(20), dp(14), dp(20));
            c.addView(ok);
        }
        for (final Scanner.Cat cat : cats) {
            LinearLayout k = card();
            LinearLayout top = row();
            final CheckBox cb = new CheckBox(this);
            cb.setChecked(allSelected(cat));
            cb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean on = cb.isChecked();
                    for (Scanner.Item i : cat.items) i.sel = on;
                    updateSummary();
                }
            });
            top.addView(cb);
            top.addView(tv(cat.title + "\n" + cat.items.size() + " ఫైళ్లు • " + Util.size(cat.total()),
                    15, true, C_DARK), new LinearLayout.LayoutParams(0, WRAP, 1f));
            top.addView(sbtn("చూడు ›", C_GREEN, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openCat = cat;
                    showFiles();
                }
            }));
            k.addView(top);
            k.addView(tv(cat.tip, 12, false, C_GREY));
            c.addView(k);
        }
        LinearLayout bottom = bottomBar();
        bottom.addView(btn("🗑 బుట్టకు పంపు", C_GREEN, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmClean(false);
            }
        }), lp(0, WRAP, 1f, 4));
        bottom.addView(btn("శాశ్వతంగా తొలగించు", C_RED, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmClean(true);
            }
        }), lp(0, WRAP, 1f, 4));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(moveRow());
        box.addView(bottom);
        setScreen(S_RES, "స్కాన్ ఫలితాలు", sv(c), box);
        updateSummary();
    }

    // ---------- ఒక వర్గం ఫైళ్ల జాబితా ----------

    class FileAdapter extends BaseAdapter {
        final List<Scanner.Item> items;

        FileAdapter(List<Scanner.Item> items) {
            this.items = items;
        }

        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public Object getItem(int i) {
            return items.get(i);
        }

        @Override
        public long getItemId(int i) {
            return i;
        }

        @Override
        public View getView(int pos, View convert, ViewGroup parent) {
            final Scanner.Item it = items.get(pos);
            LinearLayout r = row();
            r.setBackgroundColor(Color.WHITE);
            r.setPadding(dp(8), dp(6), dp(8), dp(6));
            final CheckBox cb = new CheckBox(MainActivity.this);
            cb.setChecked(it.sel);
            cb.setFocusable(false);
            cb.setScaleX(1.25f);
            cb.setScaleY(1.25f);
            cb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    it.sel = cb.isChecked();
                }
            });
            View th = thumbBox(it.f, it.isDir);
            LinearLayout t = col();
            t.setPadding(dp(10), 0, dp(6), 0);
            TextView nm = tv(it.f.getName(), 14, true, C_DARK);
            nm.setMaxLines(2);
            t.addView(nm);
            t.addView(tv(Util.size(it.size) + " • " + Util.daysAgo(it.mtime), 12, false, C_GREY));
            TextView pth = tv("📂 " + relPath(it.f), 11, false, C_LIGHT);
            pth.setMaxLines(2);
            t.addView(pth);
            r.addView(cb);
            r.addView(th, new LinearLayout.LayoutParams(dp(64), dp(64)));
            r.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1f));
            if (!it.isDir) {
                View.OnClickListener open = new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openFile(it.f);
                    }
                };
                th.setOnClickListener(open);
                t.setOnClickListener(open);
                String e = extOf(it.f.getName());
                boolean media = VID.contains(e) || AUD.contains(e);
                r.addView(sbtn(media ? "▶ ప్లే" : "👁 చూడు", C_DARK, open));
            } else {
                r.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        cb.setChecked(!cb.isChecked());
                        it.sel = cb.isChecked();
                    }
                });
            }
            return r;
        }
    }

    void showFiles() {
        final Scanner.Cat cat = openCat;
        if (cat == null) {
            showResults();
            return;
        }
        ListView lv = new ListView(this);
        lv.setBackgroundColor(C_BG);
        final FileAdapter ad = new FileAdapter(cat.items);
        LinearLayout hd = col();
        LinearLayout hc = card();
        hc.addView(storageBlock(false));
        hd.addView(hc);
        TextView hh = tv("👆 బొమ్మ లేదా పేరు నొక్కితే ఫైల్ తెరుచుకుంటుంది (చూసి వెనక్కి రండి). "
                + "తీయాల్సినవాటిని ఎడమవైపు టిక్ పెట్టెతో ఎంచుకోండి.", 12, false, C_GREY);
        hh.setPadding(dp(14), dp(2), dp(14), dp(6));
        hd.addView(hh);
        lv.addHeaderView(hd, null, false);
        lv.setAdapter(ad);
        LinearLayout bottom = bottomBar();
        bottom.addView(btn("అన్నీ ఎంచుకో", C_GREEN, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                for (Scanner.Item i : cat.items) i.sel = true;
                ad.notifyDataSetChanged();
            }
        }), lp(0, WRAP, 1f, 3));
        bottom.addView(btn("ఏదీ వద్దు", C_LIGHT, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                for (Scanner.Item i : cat.items) i.sel = false;
                ad.notifyDataSetChanged();
            }
        }), lp(0, WRAP, 1f, 3));
        bottom.addView(btn("పూర్తి ›", C_DARK, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showResults();
            }
        }), lp(0, WRAP, 1f, 3));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(moveRow());
        box.addView(bottom);
        setScreen(S_FILES, cat.title, lv, box);
    }

    // ---------- పంపు (షేర్) / తరలించు ----------

    LinearLayout moveRow() {
        LinearLayout b = bottomBar();
        b.setPadding(dp(8), dp(8), dp(8), 0);
        b.addView(btn("📤 పంపు (Drive/షేర్)", C_DARK, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shareSelected();
            }
        }), lp(0, WRAP, 1f, 4));
        b.addView(btn("📁 తరలించు (పెన్‌డ్రైవ్)", C_DARK, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                moveSelected();
            }
        }), lp(0, WRAP, 1f, 4));
        return b;
    }

    ArrayList<Scanner.Item> pickedFiles() {
        ArrayList<Scanner.Item> out = new ArrayList<>();
        ArrayList<Scanner.Item> sel = Scanner.uniqueSelected(cats);
        int dirs = 0;
        for (Scanner.Item i : sel) {
            if (i.isDir || !i.f.isFile()) dirs++;
            else out.add(i);
        }
        if (out.isEmpty()) {
            toast("ముందు ఫైళ్లను టిక్ చేసి ఎంచుకోండి");
        } else if (dirs > 0) {
            toast(dirs + " ఫోల్డర్లు వదిలేశాను (ఫైళ్లు మాత్రమే పంపగలం/తరలించగలం)");
        }
        return out;
    }

    void shareSelected() {
        ArrayList<Scanner.Item> f = pickedFiles();
        if (f.isEmpty()) return;
        if (f.size() > 50) {
            toast("ఒకేసారి 50 ఫైళ్ల వరకే పంపగలం. కొన్ని తగ్గించండి");
            return;
        }
        ArrayList<android.net.Uri> uris = new ArrayList<>();
        for (Scanner.Item i : f) uris.add(ShareProvider.forFile(i.f));
        Intent it = new Intent(Intent.ACTION_SEND_MULTIPLE);
        it.setType("*/*");
        it.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(it, "ఎక్కడికి పంపాలి? (Drive, కంప్యూటర్...)"));
            toast("పంపడం పూర్తయి, అక్కడ కనిపించిన తర్వాతే ఇక్కడ తొలగించండి");
        } catch (Exception e) {
            toast("పంపలేకపోయాను");
        }
    }

    void moveSelected() {
        final ArrayList<Scanner.Item> f = pickedFiles();
        if (f.isEmpty()) return;
        long tot = 0;
        for (Scanner.Item i : f) tot += i.size;
        moveSel = f;
        new AlertDialog.Builder(this)
                .setTitle("📁 తరలించు")
                .setMessage(f.size() + " ఫైళ్లు • " + Util.size(tot) + "\n\n"
                        + "తర్వాత ఒక ఫోల్డర్ ఎంచుకోండి (పెన్‌డ్రైవ్, SD కార్డ్ లేదా ఫోన్‌లో ఇంకో చోటు). "
                        + "ఫైళ్లు అక్కడికి కాపీ అవుతాయి, సైజు సరిపోయిందని చూసిన తర్వాతే ఇక్కడ నుంచి తీసేస్తాం. "
                        + "కాపీ విఫలమైతే అసలు ఫైల్ అలాగే ఉంటుంది.")
                .setPositiveButton("ఫోల్డర్ ఎంచుకో", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        try {
                            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQ_MOVE);
                        } catch (Exception e) {
                            toast("ఫోల్డర్ ఎంచుకునే సౌకర్యం ఈ ఫోన్‌లో లేదు");
                        }
                    }
                })
                .setNegativeButton("వద్దు", null).show();
    }

    void doMove(final android.net.Uri tree) {
        final ArrayList<Scanner.Item> f = moveSel;
        if (f == null || f.isEmpty()) return;
        final android.app.ProgressDialog pd = new android.app.ProgressDialog(this);
        pd.setMessage("తరలిస్తున్నాను... ఆపకండి");
        pd.setCancelable(false);
        pd.show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                final ArrayList<String> errs = new ArrayList<>();
                final ArrayList<Scanner.Item> done = new ArrayList<>();
                long bytes = 0;
                android.content.ContentResolver cr = getContentResolver();
                android.net.Uri parent = android.provider.DocumentsContract.buildDocumentUriUsingTree(
                        tree, android.provider.DocumentsContract.getTreeDocumentId(tree));
                for (Scanner.Item it : f) {
                    android.net.Uri dst = null;
                    boolean copied = false;
                    try {
                        dst = android.provider.DocumentsContract.createDocument(cr, parent,
                                ShareProvider.mimeOf(it.f.getName()), it.f.getName());
                        if (dst == null) throw new java.io.IOException("ఫోల్డర్‌లో రాయలేకపోయాను");
                        java.io.InputStream in = new java.io.FileInputStream(it.f);
                        java.io.OutputStream out = cr.openOutputStream(dst);
                        if (out == null) {
                            in.close();
                            throw new java.io.IOException("రాయలేకపోయాను");
                        }
                        long n = 0;
                        byte[] buf = new byte[256 * 1024];
                        int r;
                        try {
                            while ((r = in.read(buf)) > 0) {
                                out.write(buf, 0, r);
                                n += r;
                            }
                            out.flush();
                        } finally {
                            try { in.close(); } catch (Exception ig) { }
                            try { out.close(); } catch (Exception ig) { }
                        }
                        long dsz = -1;
                        android.database.Cursor c = cr.query(dst, new String[]{
                                android.provider.DocumentsContract.Document.COLUMN_SIZE}, null, null, null);
                        if (c != null) {
                            if (c.moveToFirst() && !c.isNull(0)) dsz = c.getLong(0);
                            c.close();
                        }
                        if (n != it.f.length() || (dsz >= 0 && dsz != n)) {
                            throw new java.io.IOException("కాపీ సైజు సరిపోలేదు");
                        }
                        copied = true;
                        if (!it.f.delete() && it.f.exists()) {
                            throw new java.io.IOException("కాపీ అయింది కానీ అసలు ఫైల్ తీయలేకపోయాను (రెండు చోట్లా ఉంది)");
                        }
                        bytes += n;
                        done.add(it);
                    } catch (Exception e) {
                        errs.add(it.f.getName() + ": " + (e.getMessage() == null ? "విఫలం" : e.getMessage()));
                        if (!copied && dst != null) {
                            try { android.provider.DocumentsContract.deleteDocument(cr, dst); } catch (Exception ig) { }
                        }
                    }
                }
                final long mb = bytes;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        pd.dismiss();
                        for (Scanner.Cat c : cats) {
                            java.util.Iterator<Scanner.Item> iter = c.items.iterator();
                            while (iter.hasNext()) {
                                Scanner.Item x = iter.next();
                                for (Scanner.Item d : done) {
                                    if (d.f.getAbsolutePath().equals(x.f.getAbsolutePath())) {
                                        iter.remove();
                                        break;
                                    }
                                }
                            }
                        }
                        StringBuilder m = new StringBuilder();
                        m.append("✅ తరలించినవి: ").append(done.size()).append(" ఫైళ్లు\nఫోన్‌లో ఖాళీ అయింది: ").append(Util.size(mb));
                        if (!errs.isEmpty()) {
                            m.append("\n\n⚠ తరలించలేనివి:\n");
                            for (int i = 0; i < errs.size() && i < 5; i++) m.append("• ").append(errs.get(i)).append("\n");
                        }
                        new AlertDialog.Builder(MainActivity.this).setTitle("తరలింపు ఫలితం")
                                .setMessage(m.toString()).setPositiveButton("సరే", null).show();
                        if (screen == S_FILES) showFiles(); else showResults();
                    }
                });
            }
        }).start();
    }

    // ---------- క్లీన్ ----------

    void confirmClean(final boolean permanent) {
        final ArrayList<Scanner.Item> sel = Scanner.uniqueSelected(cats);
        if (sel.isEmpty()) {
            toast("ఏదీ ఎంచుకోలేదు. ముందు టిక్ చేయండి.");
            return;
        }
        long s = 0;
        boolean wa = false;
        for (Scanner.Item i : sel) {
            s += i.size;
            String p = i.f.getAbsolutePath();
            if (p.contains("WhatsApp") || p.contains("com.whatsapp")) wa = true;
        }
        StringBuilder m = new StringBuilder();
        m.append(sel.size()).append(" ఫైళ్లు (").append(Util.size(s)).append(")\n\n");
        if (permanent) {
            m.append("ఇవి శాశ్వతంగా తొలగిపోతాయి. తిరిగి తెచ్చుకోలేరు!");
        } else {
            m.append("ఇవి 'చెత్త బుట్ట'కు వెళ్తాయి. 7 రోజుల్లో తిరిగి తెచ్చుకోవచ్చు. "
                    + "స్థలం మాత్రం బుట్ట ఖాళీ అయ్యాకే ఖాళీ అవుతుంది.");
        }
        if (wa) {
            m.append("\n\n⚠ వాట్సాప్ ఫైళ్లు ఉన్నాయి: తీసేస్తే చాట్‌లో ఆ ఫోటో/వీడియో మళ్లీ తెరవలేరు.");
        }
        new AlertDialog.Builder(this)
                .setTitle(permanent ? "శాశ్వతంగా తొలగించాలా?" : "బుట్టకు పంపాలా?")
                .setMessage(m.toString())
                .setPositiveButton("సరే", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        runClean(sel, permanent);
                    }
                })
                .setNegativeButton("వద్దు", null)
                .show();
    }

    void runClean(final ArrayList<Scanner.Item> sel, final boolean permanent) {
        final long[] before = Util.storage();
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("శుభ్రం చేస్తున్నాను…")
                .setMessage("దయచేసి వేచి ఉండండి (పెద్ద ఫైళ్లకు కొంచెం సమయం పడుతుంది)")
                .setCancelable(false)
                .show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                final Scanner.Result r = Scanner.clean(MainActivity.this, sel, permanent);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        dlg.dismiss();
                        for (Scanner.Cat c : cats) {
                            ArrayList<Scanner.Item> keep = new ArrayList<>();
                            for (Scanner.Item i : c.items) {
                                if (i.f.exists()) keep.add(i);
                            }
                            c.items = keep;
                        }
                        ArrayList<Scanner.Cat> left = new ArrayList<>();
                        for (Scanner.Cat c : cats) {
                            if (!c.items.isEmpty()) left.add(c);
                        }
                        cats = left;
                        long[] after = Util.storage();
                        int bp = (int) (before[1] * 100 / Math.max(1, before[0]));
                        int ap = (int) (after[1] * 100 / Math.max(1, after[0]));
                        StringBuilder m = new StringBuilder();
                        m.append("✔ ").append(r.done).append(" ఫైళ్లు పూర్తయ్యాయి\n");
                        if (permanent) {
                            m.append("తొలగించిన పరిమాణం: ").append(Util.size(r.bytes)).append("\n");
                        } else {
                            m.append("బుట్టలోకి వెళ్లింది: ").append(Util.size(r.bytes)).append("\n")
                                    .append("⚠ బుట్టలో ఉన్నంతవరకు ఫోన్ మెమరీ ఖాళీ కాదు. నిజంగా ఖాళీ కావాలంటే "
                                            + "'చెత్త బుట్ట' తెరిచి 'శాశ్వతంగా తొలగించు' నొక్కండి.\n");
                        }
                        m.append("\nమెమరీ ఖాళీ: ").append(bp).append("% → ").append(ap).append("%\n(")
                                .append(Util.size(before[1])).append(" → ").append(Util.size(after[1])).append(")");
                        if (r.failed > 0) {
                            m.append("\n\n❌ ").append(r.failed).append(" ఫైళ్లు తీయలేకపోయాం:\n");
                            int n = 0;
                            for (String er : r.errors) {
                                if (n++ >= 6) break;
                                m.append("• ").append(er).append("\n");
                            }
                            if (r.errors.size() > 6) m.append("… ఇంకా ").append(r.errors.size() - 6).append(" ఉన్నాయి");
                        }
                        AlertDialog.Builder ab = new AlertDialog.Builder(MainActivity.this)
                                .setTitle(r.failed > 0 ? "పూర్తయింది (కొన్ని మిగిలాయి)" : "పూర్తయింది ✔")
                                .setMessage(m.toString())
                                .setPositiveButton("సరే", null);
                        if (!permanent && r.bytes > 0) {
                            ab.setNeutralButton("🗑 బుట్ట తెరువు", new android.content.DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(android.content.DialogInterface d, int w) {
                                    showTrash();
                                }
                            });
                        }
                        ab.show();
                        showResults();
                    }
                });
            }
        }).start();
    }

    // ====================== యాప్‌లు & డేటా ======================

    void loadApps(final Runnable done) {
        appsLoading = true;
        new Thread(new Runnable() {
            @Override
            public void run() {
                final ArrayList<AppRow> out = new ArrayList<>();
                try {
                    PackageManager pm = getPackageManager();
                    List<ApplicationInfo> infos = pm.getInstalledApplications(0);
                    long now = System.currentTimeMillis();
                    long start = now - 30L * DAY;
                    HashMap<Integer, AppRow> byUid = new HashMap<>();
                    for (ApplicationInfo ai : infos) {
                        boolean sys = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                        boolean upd = (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
                        if (sys && !upd) continue;
                        if (ai.packageName.equals(getPackageName())) continue;
                        AppRow r = new AppRow();
                        r.pkg = ai.packageName;
                        r.label = String.valueOf(pm.getApplicationLabel(ai));
                        out.add(r);
                        if (!byUid.containsKey(ai.uid)) byUid.put(ai.uid, r);
                    }
                    if (Util.hasUsageAccess(MainActivity.this)) {
                        try {
                            UsageStatsManager usm = (UsageStatsManager) getSystemService(Context.USAGE_STATS_SERVICE);
                            Map<String, UsageStats> m = usm.queryAndAggregateUsageStats(start, now);
                            for (AppRow r : out) {
                                UsageStats u = m.get(r.pkg);
                                if (u != null) {
                                    r.fg = u.getTotalTimeInForeground();
                                    r.last = u.getLastTimeUsed();
                                }
                            }
                        } catch (Exception ignored) {
                        }
                        try {
                            NetworkStatsManager nsm = (NetworkStatsManager) getSystemService(Context.NETWORK_STATS_SERVICE);
                            fillNet(nsm, ConnectivityManager.TYPE_MOBILE, start, now, byUid, true);
                            fillNet(nsm, ConnectivityManager.TYPE_WIFI, start, now, byUid, false);
                        } catch (Exception ignored) {
                        }
                    }
                } catch (Exception ignored) {
                }
                Collections.sort(out, new Comparator<AppRow>() {
                    @Override
                    public int compare(AppRow a, AppRow b) {
                        return a.label.compareToIgnoreCase(b.label);
                    }
                });
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        apps = out;
                        appsLoading = false;
                        done.run();
                    }
                });
            }
        }).start();
    }

    void fillNet(NetworkStatsManager nsm, int type, long start, long end,
                 HashMap<Integer, AppRow> byUid, boolean mobile) {
        NetworkStats ns = null;
        try {
            ns = nsm.querySummary(type, null, start, end);
            NetworkStats.Bucket b = new NetworkStats.Bucket();
            while (ns.hasNextBucket()) {
                ns.getNextBucket(b);
                AppRow r = byUid.get(b.getUid());
                if (r != null) {
                    long v = b.getRxBytes() + b.getTxBytes();
                    if (mobile) r.mobile += v;
                    else r.wifi += v;
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (ns != null) ns.close();
        }
    }

    Set<String> blockedSet() {
        return new HashSet<String>(Util.prefs(this).getStringSet("blocked", new HashSet<String>()));
    }

    void saveBlocked(Set<String> s) {
        Util.prefs(this).edit().putStringSet("blocked", new HashSet<String>(s)).apply();
        if (Util.prefs(this).getBoolean("guard_on", false)) {
            try {
                Intent i = new Intent(this, GuardVpnService.class);
                i.setAction(GuardVpnService.A_START);
                startService(i);
            } catch (Exception ignored) {
            }
        }
    }

    void setGuard(boolean on) {
        if (on) {
            if (blockedSet().isEmpty()) {
                toast("ముందు కనీసం ఒక యాప్‌ను టిక్ చేయండి");
                showApps();
                return;
            }
            Intent i = VpnService.prepare(this);
            if (i != null) {
                try {
                    startActivityForResult(i, REQ_VPN);
                } catch (Exception e) {
                    toast("VPN అనుమతి తెరవలేకపోయాను");
                }
            } else {
                startGuard();
            }
        } else {
            stopGuard();
        }
    }

    void startGuard() {
        Util.prefs(this).edit().putBoolean("guard_on", true).apply();
        try {
            Intent i = new Intent(this, GuardVpnService.class);
            i.setAction(GuardVpnService.A_START);
            startService(i);
            toast("మొబైల్ డేటా రక్షణ ఆన్ అయింది ✔");
        } catch (Exception e) {
            toast("రక్షణ ప్రారంభించలేకపోయాను");
        }
    }

    void stopGuard() {
        Util.prefs(this).edit().putBoolean("guard_on", false).apply();
        try {
            Intent i = new Intent(this, GuardVpnService.class);
            i.setAction(GuardVpnService.A_STOP);
            startService(i);
        } catch (Exception ignored) {
        }
        toast("మొబైల్ డేటా రక్షణ ఆఫ్ అయింది");
    }

    void showApps() {
        LinearLayout body = col();
        LinearLayout tabs = row();
        tabs.setPadding(dp(4), dp(4), dp(4), dp(4));
        String[] names = {"📊 డేటా", "💤 వాడనివి", "🛡 రక్షణ"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            Button b = sbtn(names[i], appTab == i ? C_GREEN : C_LIGHT, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    appTab = idx;
                    showApps();
                }
            });
            tabs.addView(b, lp(0, WRAP, 1f, 3));
        }
        body.addView(tabs);
        appBody = new FrameLayout(this);
        body.addView(appBody, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        setScreen(S_APPS, "యాప్‌లు & మొబైల్ డేటా", body, null);
        if (apps == null) {
            TextView t = tv("యాప్‌ల వివరాలు లోడ్ అవుతున్నాయి… (కొన్ని సెకన్లు)", 14, false, C_GREY);
            t.setPadding(dp(16), dp(24), dp(16), dp(16));
            appBody.addView(t);
            if (!appsLoading) {
                loadApps(new Runnable() {
                    @Override
                    public void run() {
                        fillAppTab();
                    }
                });
            }
        } else {
            fillAppTab();
        }
    }

    void fillAppTab() {
        if (screen != S_APPS || appBody == null || apps == null) return;
        appBody.removeAllViews();
        boolean usage = Util.hasUsageAccess(this);
        long now = System.currentTimeMillis();
        ArrayList<AppRow> list = new ArrayList<>();
        if (appTab == 0) {
            for (AppRow r : apps) {
                if (r.mobile + r.wifi > 0) list.add(r);
            }
            Collections.sort(list, new Comparator<AppRow>() {
                @Override
                public int compare(AppRow a, AppRow b) {
                    return Long.compare(b.mobile, a.mobile);
                }
            });
            while (list.size() > 60) list.remove(list.size() - 1);
        } else if (appTab == 1) {
            if (usage) {
                for (AppRow r : apps) {
                    if (r.fg < 60000 && (r.last == 0 || now - r.last > 30L * DAY)) list.add(r);
                }
            }
        } else {
            list.addAll(apps);
            Collections.sort(list, new Comparator<AppRow>() {
                @Override
                public int compare(AppRow a, AppRow b) {
                    return Long.compare(b.mobile, a.mobile);
                }
            });
        }

        ListView lv = new ListView(this);
        lv.setBackgroundColor(C_BG);
        LinearLayout hdr = col();
        hdr.setPadding(dp(12), dp(8), dp(12), dp(8));
        if (!usage) {
            hdr.addView(tv("⚠ డేటా, వినియోగ వివరాలు చూపడానికి 'వినియోగ యాక్సెస్' అనుమతి కావాలి.", 13, true, C_AMBER));
            hdr.addView(btn("అనుమతి తెరువు", C_AMBER, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    appsDirty = true;
                    try {
                        startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
                    } catch (Exception e) {
                        toast("సెట్టింగ్స్ తెరవలేకపోయాను");
                    }
                }
            }), lp(MATCH, WRAP, 0, 4));
        }
        if (appTab == 0) {
            hdr.addView(tv("గత 30 రోజుల్లో ఏ యాప్ ఎంత ఇంటర్నెట్ వాడిందో (ఎక్కువ వాడినవి పైన). "
                    + "'తెరవకుండానే ఎక్కువ డేటా' వాడేవి నేపథ్యంలో నడుస్తున్నాయని అర్థం. "
                    + "ఆపడానికి 'యాప్ సెట్టింగ్స్' లో 'ఫోర్స్ స్టాప్' నొక్కండి, లేదా 'మొబైల్‌లో ఆపు' ఎంచుకోండి.",
                    12, false, C_GREY));
        } else if (appTab == 1) {
            hdr.addView(tv("గత 30 రోజుల్లో ఒక్కసారి కూడా తెరవని యాప్‌లు. అవసరం లేనివాటిని తీసివేస్తే ఫోన్ తేలిక అవుతుంది. "
                    + "తీసివేసే ముందు ఫోన్ మిమ్మల్ని అడుగుతుంది.", 12, false, C_GREY));
            if (usage && list.isEmpty()) {
                hdr.addView(tv("✔ వాడని యాప్‌లు ఏవీ లేవు.", 14, true, C_GREEN));
            }
        } else {
            final CheckBox gcb = new CheckBox(this);
            gcb.setText("Wi-Fi లేనప్పుడు, టిక్ చేసిన యాప్‌లకు ఇంటర్నెట్ ఆపు");
            gcb.setTextSize(14);
            gcb.setChecked(Util.prefs(this).getBoolean("guard_on", false));
            gcb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    setGuard(gcb.isChecked());
                }
            });
            hdr.addView(gcb);
            hdr.addView(tv("Wi-Fi కనెక్ట్ అయితే అన్నీ సాధారణంగా పని చేస్తాయి. మొబైల్ డేటాలో మాత్రమే టిక్ చేసిన యాప్‌లు ఆగుతాయి. "
                    + "పైన కీ (🔑) గుర్తు కనిపిస్తుంది — అది ఈ రక్షణే.\n"
                    + "⚠ ఇది ఆన్‌లో ఉన్నప్పుడు వేరే VPN వాడలేరు. వాట్సాప్‌ను టిక్ చేస్తే మొబైల్ డేటాలో వాట్సాప్ సందేశాలు రావు.",
                    12, false, C_GREY));
            hdr.addView(btn("💡 సూచించు (డేటా ఎక్కువ వాడి, తక్కువ తెరిచేవి)", C_GREEN, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Set<String> s = blockedSet();
                    int n = 0;
                    for (AppRow r : apps) {
                        if (r.mobile > 50L * 1024 * 1024 && r.fg < 10 * 60000L) {
                            if (s.add(r.pkg)) n++;
                        }
                    }
                    saveBlocked(s);
                    toast(n + " యాప్‌లు ఎంచుకున్నాం. టిక్‌లు చూసి, అక్కర్లేనివి తీసేయండి.");
                    showApps();
                }
            }), lp(MATCH, WRAP, 0, 4));
        }
        lv.addHeaderView(hdr, null, false);
        lv.setAdapter(new AppAdapter(list, appTab));
        appBody.addView(lv, new FrameLayout.LayoutParams(MATCH, MATCH));
    }

    class AppAdapter extends BaseAdapter {
        final List<AppRow> list;
        final int mode;

        AppAdapter(List<AppRow> list, int mode) {
            this.list = list;
            this.mode = mode;
        }

        @Override
        public int getCount() {
            return list.size();
        }

        @Override
        public Object getItem(int i) {
            return list.get(i);
        }

        @Override
        public long getItemId(int i) {
            return i;
        }

        @Override
        public View getView(int pos, View convert, ViewGroup parent) {
            final AppRow r = list.get(pos);
            final Set<String> blocked = blockedSet();
            LinearLayout k = col();
            k.setBackgroundColor(Color.WHITE);
            k.setPadding(dp(12), dp(8), dp(12), dp(8));

            if (mode == 2) {
                LinearLayout line = row();
                final CheckBox cb = new CheckBox(MainActivity.this);
                cb.setChecked(blocked.contains(r.pkg));
                cb.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Set<String> s = blockedSet();
                        if (cb.isChecked()) s.add(r.pkg);
                        else s.remove(r.pkg);
                        saveBlocked(s);
                    }
                });
                LinearLayout t = col();
                t.addView(tv(r.label, 14, true, C_DARK));
                t.addView(tv("మొబైల్ డేటా: " + Util.size(r.mobile) + " • తెరిచింది: " + dur(r.fg), 11, false, C_GREY));
                line.addView(cb);
                line.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1f));
                k.addView(line);
                return k;
            }

            k.addView(tv(r.label, 15, true, C_DARK));
            if (mode == 0) {
                k.addView(tv("మొబైల్: " + Util.size(r.mobile) + " • వైఫై: " + Util.size(r.wifi)
                        + " • తెరిచింది: " + dur(r.fg), 12, false, C_GREY));
                if (r.mobile > 100L * 1024 * 1024 && r.fg < 5 * 60000L) {
                    k.addView(tv("⚠ తెరవకుండానే ఎక్కువ డేటా వాడుతోంది", 12, true, C_RED));
                }
            } else {
                k.addView(tv("చివరిసారి వాడింది: " + (r.last == 0 ? "30 రోజుల్లో ఒక్కసారీ లేదు" : Util.daysAgo(r.last)),
                        12, false, C_GREY));
            }
            LinearLayout btns = row();
            btns.addView(sbtn("⚙ యాప్ సెట్టింగ్స్", C_GREEN, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openAppInfo(r.pkg);
                }
            }), lp(0, WRAP, 1f, 2));
            if (mode == 0) {
                final boolean isBlocked = blocked.contains(r.pkg);
                btns.addView(sbtn(isBlocked ? "✔ మొబైల్‌లో ఆపివుంది" : "📵 మొబైల్‌లో ఆపు",
                        isBlocked ? C_AMBER : C_DARK, new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                Set<String> s = blockedSet();
                                if (isBlocked) s.remove(r.pkg);
                                else s.add(r.pkg);
                                saveBlocked(s);
                                if (!isBlocked && !Util.prefs(MainActivity.this).getBoolean("guard_on", false)) {
                                    toast("'🛡 రక్షణ' ట్యాబ్‌లో రక్షణ ఆన్ చేస్తేనే ఇది పని చేస్తుంది");
                                }
                                notifyDataSetChanged();
                            }
                        }), lp(0, WRAP, 1f, 2));
            } else {
                btns.addView(sbtn("🗑 తీసివేయి", C_RED, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        appsDirty = true;
                        try {
                            startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + r.pkg)));
                        } catch (Exception e) {
                            toast("తీసివేయలేకపోయాను");
                        }
                    }
                }), lp(0, WRAP, 1f, 2));
            }
            k.addView(btns);
            return k;
        }
    }

    // ====================== వాట్సాప్ సహాయం ======================

    LinearLayout stepCard(String title, String steps) {
        LinearLayout k = card();
        k.addView(tv(title, 15, true, C_DARK));
        k.addView(tv(steps, 13, false, C_GREY));
        return k;
    }

    void showWa() {
        LinearLayout c = col();
        c.setPadding(0, dp(6), 0, dp(24));

        LinearLayout k1 = stepCard("1) ఆటో-డౌన్లోడ్ ఆపడం (అత్యంత ముఖ్యం)",
                "వాట్సాప్ తెరవండి → పైన ⋮ → సెట్టింగ్స్ → స్టోరేజ్ మరియు డేటా →\n"
                        + "'మొబైల్ డేటా ఉపయోగిస్తున్నప్పుడు', 'Wi-Fi కనెక్ట్ అయినప్పుడు', 'రోమింగ్‌లో ఉన్నప్పుడు' — "
                        + "ఈ మూడింటిలోనూ అన్ని టిక్‌లు తీసేయండి.\n"
                        + "ఇకపై ఏదైనా కావాలంటే మీరు నొక్కితేనే డౌన్లోడ్ అవుతుంది. ఆఫీస్ ఫోన్‌లో కూడా ఇదే చేయండి.");
        if (installed("com.whatsapp")) {
            k1.addView(btn("వాట్సాప్ తెరువు", C_GREEN, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openApp("com.whatsapp");
                }
            }), lp(MATCH, WRAP, 0, 4));
        }
        if (installed("com.whatsapp.w4b")) {
            k1.addView(btn("వాట్సాప్ బిజినెస్ తెరువు", C_GREEN, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openApp("com.whatsapp.w4b");
                }
            }), lp(MATCH, WRAP, 0, 4));
        }
        c.addView(k1);

        c.addView(stepCard("2) గ్యాలరీలో కనపడకుండా చేయడం",
                "వాట్సాప్ → ⋮ → సెట్టింగ్స్ → చాట్‌లు → 'మీడియా విజిబిలిటీ' ఆఫ్ చేయండి.\n"
                        + "అప్పుడు వాట్సాప్ ఫోటోలు/వీడియోలు మీ గ్యాలరీలో కలవవు."));

        LinearLayout k3 = stepCard("3) వాట్సాప్ కాష్ (కోచ్) క్లియర్ చేయడం",
                "కాష్‌ను ఏ యాప్ బయటి నుంచి తీయలేదు (ఫోన్ నియమం). సెట్టింగ్స్‌లో 10 సెకన్లలో అవుతుంది:\n"
                        + "బటన్ నొక్కండి → 'స్టోరేజ్' → 'కాష్ క్లియర్ చేయండి'.\n"
                        + "⚠ 'డేటా క్లియర్' / 'స్టోరేజ్ క్లియర్' ఎప్పుడూ నొక్కవద్దు — చాట్‌లు పోతాయి!");
        k3.addView(btn("వాట్సాప్ యాప్ సెట్టింగ్స్ తెరువు", C_GREEN, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openAppInfo("com.whatsapp");
            }
        }), lp(MATCH, WRAP, 0, 4));
        if (installed("com.whatsapp.w4b")) {
            k3.addView(btn("వాట్సాప్ బిజినెస్ సెట్టింగ్స్ తెరువు", C_GREEN, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openAppInfo("com.whatsapp.w4b");
                }
            }), lp(MATCH, WRAP, 0, 4));
        }
        c.addView(k3);

        c.addView(stepCard("4) వాట్సాప్ ఫోటోలు, వీడియోలు, పాత బ్యాకప్‌లు",
                "ఈ యాప్‌లోని 'స్కాన్ & క్లీన్' వాట్సాప్ పాత ఫోటోలు, వీడియోలు, డాక్యుమెంట్లు, వాయిస్ నోట్స్, స్టేటస్ కాపీలు, "
                        + "పాత బ్యాకప్ ఫైళ్లను చూపిస్తుంది (తాజా బ్యాకప్ ఉంచుతుంది). మీరు టిక్ చేసినవి మాత్రమే తీస్తుంది.\n"
                        + "వాట్సాప్ లోపల కూడా: సెట్టింగ్స్ → స్టోరేజ్ మరియు డేటా → స్టోరేజ్ నిర్వహణ → 'పెద్ద ఫైళ్లు' చూసి తీయవచ్చు."));

        LinearLayout k5 = stepCard("5) ఇతర యాప్‌లలో ఆటో-డౌన్లోడ్ ఆపడం",
                "• టెలిగ్రామ్: సెట్టింగ్స్ → డేటా మరియు స్టోరేజ్ → ఆటో-డౌన్లోడ్ ఆఫ్\n"
                        + "• ఫేస్‌బుక్: సెట్టింగ్స్ → మీడియా → వీడియోలు ఆటోప్లే 'ఎప్పుడూ కాదు'\n"
                        + "• ఇన్‌స్టాగ్రామ్: సెట్టింగ్స్ → మీ యాప్ మరియు మీడియా → 'తక్కువ మొబైల్ డేటా వాడు' ఆన్\n"
                        + "• యూట్యూబ్: సెట్టింగ్స్ → 'మొబైల్ డేటాలో ఆటోప్లే' ఆఫ్");
        if (installed("org.telegram.messenger")) {
            k5.addView(sbtn("టెలిగ్రామ్ తెరువు", C_GREEN, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openApp("org.telegram.messenger");
                }
            }), lp(MATCH, WRAP, 0, 3));
        }
        if (installed("com.facebook.katana")) {
            k5.addView(sbtn("ఫేస్‌బుక్ తెరువు", C_GREEN, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openApp("com.facebook.katana");
                }
            }), lp(MATCH, WRAP, 0, 3));
        }
        if (installed("com.instagram.android")) {
            k5.addView(sbtn("ఇన్‌స్టాగ్రామ్ తెరువు", C_GREEN, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openApp("com.instagram.android");
                }
            }), lp(MATCH, WRAP, 0, 3));
        }
        c.addView(k5);

        c.addView(stepCard("6) బలమైన మార్గం",
                "'యాప్‌లు & మొబైల్ డేటా రక్షణ' లో వాట్సాప్‌ను టిక్ చేస్తే, Wi-Fi లేనప్పుడు వాట్సాప్‌కు అసలు నెట్ ఉండదు "
                        + "(అప్పుడు సందేశాలు కూడా రావు). ఆఫీస్ ఫోన్లకు, ఫోన్‌ను డేటా నుంచి కాపాడాలంటే ఉపయోగపడుతుంది."));

        setScreen(S_WA, "వాట్సాప్ సహాయం", sv(c), null);
    }

    // ====================== చెత్త బుట్ట ======================

    class TrashAdapter extends BaseAdapter {
        final List<Trash.Entry> list;

        TrashAdapter(List<Trash.Entry> list) {
            this.list = list;
        }

        @Override
        public int getCount() {
            return list.size();
        }

        @Override
        public Object getItem(int i) {
            return list.get(i);
        }

        @Override
        public long getItemId(int i) {
            return i;
        }

        @Override
        public View getView(int pos, View convert, ViewGroup parent) {
            final Trash.Entry e = list.get(pos);
            LinearLayout r = row();
            r.setBackgroundColor(Color.WHITE);
            r.setPadding(dp(8), dp(6), dp(8), dp(6));
            final CheckBox cb = new CheckBox(MainActivity.this);
            cb.setChecked(e.sel);
            cb.setFocusable(false);
            cb.setScaleX(1.25f);
            cb.setScaleY(1.25f);
            cb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    e.sel = cb.isChecked();
                }
            });
            String name = new File(e.orig).getName();
            long daysLeft = 7 - (System.currentTimeMillis() - e.when) / DAY;
            if (daysLeft < 0) daysLeft = 0;
            final File stored = new File(Trash.dir(), e.stored);
            View th = thumbBox(stored, false);
            LinearLayout t = col();
            t.setPadding(dp(10), 0, dp(6), 0);
            TextView nm = tv(name, 14, true, C_DARK);
            nm.setMaxLines(2);
            t.addView(nm);
            t.addView(tv(Util.size(e.size) + " • " + daysLeft + " రోజులు మిగిలాయి", 12, false, C_GREY));
            TextView pth = tv("📂 " + e.orig, 11, false, C_LIGHT);
            pth.setMaxLines(2);
            t.addView(pth);
            r.addView(cb);
            r.addView(th, new LinearLayout.LayoutParams(dp(64), dp(64)));
            r.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1f));
            View.OnClickListener open = new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openStored(stored, e.orig);
                }
            };
            th.setOnClickListener(open);
            t.setOnClickListener(open);
            r.addView(sbtn("👁 చూడు", C_DARK, open));
            return r;
        }
    }

    void showTrash() {
        if (!Util.hasAllFiles(this)) {
            toast("ముందు 'అన్ని ఫైళ్ల యాక్సెస్' అనుమతి ఇవ్వండి");
            askAllFiles();
            return;
        }
        final ArrayList<Trash.Entry> list = Trash.load();
        Collections.sort(list, new Comparator<Trash.Entry>() {
            @Override
            public int compare(Trash.Entry a, Trash.Entry b) {
                return Long.compare(b.when, a.when);
            }
        });
        long total = 0;
        for (Trash.Entry e : list) total += e.size;
        ListView lv = new ListView(this);
        lv.setBackgroundColor(C_BG);
        LinearLayout hd = col();
        LinearLayout hc = card();
        hc.addView(storageBlock(false));
        hd.addView(hc);
        TextView hdr = tv(list.isEmpty() ? "చెత్త బుట్ట ఖాళీగా ఉంది."
                : "బుట్టలో మొత్తం " + list.size() + " ఫైళ్లు • " + Util.size(total)
                + "\n⚠ ఇవి ఫోన్ మెమరీలో ఇంకా స్థలం తీసుకుంటున్నాయి. 'శాశ్వతంగా తొలగించు' నొక్కితే మెమరీ ఖాళీ అవుతుంది. "
                + "7 రోజులు దాటినవి దానంతట అవే తొలగిపోతాయి.", 13, false, C_GREY);
        hdr.setPadding(dp(14), dp(6), dp(14), dp(10));
        hd.addView(hdr);
        lv.addHeaderView(hd, null, false);
        lv.setAdapter(new TrashAdapter(list));
        LinearLayout bottom = bottomBar();
        bottom.addView(sbtn("↩ తిరిగి", C_GREEN, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                trashAct(list, true);
            }
        }), lp(0, WRAP, 1f, 3));
        bottom.addView(sbtn("తొలగించు", C_RED, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                trashAct(list, false);
            }
        }), lp(0, WRAP, 1f, 3));
        bottom.addView(sbtn("🔥 అన్నీ ఖాళీ", C_DARK, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                for (Trash.Entry e : list) e.sel = true;
                trashAct(list, false);
            }
        }), lp(0, WRAP, 1f, 3));
        setScreen(S_TRASH, "చెత్త బుట్ట", lv, bottom);
    }

    void trashAct(ArrayList<Trash.Entry> list, final boolean restore) {
        final ArrayList<Trash.Entry> sel = new ArrayList<>();
        for (Trash.Entry e : list) {
            if (e.sel) sel.add(e);
        }
        if (sel.isEmpty()) {
            toast("ఏదీ ఎంచుకోలేదు. ముందు టిక్ చేయండి.");
            return;
        }
        final Runnable act = new Runnable() {
            @Override
            public void run() {
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final int n = restore ? Trash.restore(sel) : Trash.deleteForever(sel);
                        ui.post(new Runnable() {
                            @Override
                            public void run() {
                                long[] st = Util.storage();
                                toast(n + (restore ? " ఫైళ్లు తిరిగి వచ్చాయి" : " ఫైళ్లు తొలగించాం")
                                        + " • మెమరీ ఖాళీ " + (st[1] * 100 / Math.max(1, st[0])) + "%");
                                showTrash();
                            }
                        });
                    }
                }).start();
            }
        };
        if (restore) {
            act.run();
        } else {
            new AlertDialog.Builder(this)
                    .setTitle("శాశ్వతంగా తొలగించాలా?")
                    .setMessage(sel.size() + " ఫైళ్లు పూర్తిగా పోతాయి. తిరిగి రావు.")
                    .setPositiveButton("సరే", new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface d, int w) {
                            act.run();
                        }
                    })
                    .setNegativeButton("వద్దు", null)
                    .show();
        }
    }

    // ====================== సెట్టింగ్స్ ======================

    void showSettings() {
        LinearLayout c = col();
        c.setPadding(0, dp(6), 0, dp(24));

        LinearLayout k1 = card();
        k1.addView(tv("పాత ఫైళ్ల కాల పరిమితి", 15, true, C_DARK));
        k1.addView(tv("వాట్సాప్, డౌన్లోడ్స్ లో ఇన్ని రోజులు దాటినవాటినే చూపిస్తాం.", 12, false, C_GREY));
        LinearLayout r = row();
        final int cur = Util.prefs(this).getInt("days", 60);
        int[] opts = {30, 60, 90};
        for (int i = 0; i < opts.length; i++) {
            final int d = opts[i];
            r.addView(btn(d + " రోజులు", cur == d ? C_GREEN : C_LIGHT, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Util.prefs(MainActivity.this).edit().putInt("days", d).apply();
                    cats = null;
                    showSettings();
                }
            }), lp(0, WRAP, 1f, 3));
        }
        k1.addView(r);
        c.addView(k1);

        LinearLayout k1b = card();
        k1b.addView(tv("పెద్ద ఫైళ్ల పరిమితి", 15, true, C_DARK));
        k1b.addView(tv("ఇంతకన్నా పెద్ద ఫైళ్లను (వీడియోలు మొదలైనవి) 'పెద్ద ఫైళ్లు' జాబితాలో చూపిస్తాం.", 12, false, C_GREY));
        LinearLayout rb = row();
        final int curMb = Util.prefs(this).getInt("large_mb", 100);
        int[] mbs = {50, 100, 200};
        for (int i = 0; i < mbs.length; i++) {
            final int mb = mbs[i];
            rb.addView(btn(mb + " MB", curMb == mb ? C_GREEN : C_LIGHT, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Util.prefs(MainActivity.this).edit().putInt("large_mb", mb).apply();
                    cats = null;
                    showSettings();
                }
            }), lp(0, WRAP, 1f, 3));
        }
        k1b.addView(rb);
        c.addView(k1b);

        LinearLayout k2 = card();
        final CheckBox sent = new CheckBox(this);
        sent.setText("వాట్సాప్ 'Sent' (నేను పంపినవి) ఫోల్డర్లు కూడా చేర్చు");
        sent.setTextSize(14);
        sent.setChecked(Util.prefs(this).getBoolean("sent", false));
        sent.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Util.prefs(MainActivity.this).edit().putBoolean("sent", sent.isChecked()).apply();
                cats = null;
            }
        });
        k2.addView(sent);
        c.addView(k2);

        LinearLayout k3 = card();
        final CheckBox weekly = new CheckBox(this);
        weekly.setText("వారానికి ఒకసారి గుర్తు చేయి (నోటిఫికేషన్)");
        weekly.setTextSize(14);
        weekly.setChecked(Util.prefs(this).getBoolean("weekly", false));
        weekly.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean on = weekly.isChecked();
                Util.prefs(MainActivity.this).edit().putBoolean("weekly", on).apply();
                if (on && Build.VERSION.SDK_INT >= 33
                        && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
                }
                try {
                    WeeklyJob.schedule(MainActivity.this, on);
                } catch (Exception e) {
                    toast("రిమైండర్ పెట్టలేకపోయాను");
                }
            }
        });
        k3.addView(weekly);
        k3.addView(tv("ఇది గుర్తు మాత్రమే చేస్తుంది. మీ 'సరే' లేకుండా ఏదీ తీసేయదు.", 12, false, C_GREY));
        c.addView(k3);

        LinearLayout k3b = card();
        final CheckBox low = new CheckBox(this);
        low.setText("మెమరీ 15% కంటే తక్కువ అయితే హెచ్చరిక ఇవ్వు");
        low.setTextSize(14);
        low.setChecked(Util.prefs(this).getBoolean("low_alert", true));
        low.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean on = low.isChecked();
                Util.prefs(MainActivity.this).edit().putBoolean("low_alert", on).apply();
                try {
                    WeeklyJob.scheduleLow(MainActivity.this, on);
                } catch (Exception e) {
                    toast("హెచ్చరిక పెట్టలేకపోయాను");
                }
            }
        });
        k3b.addView(low);
        k3b.addView(tv("ఫోన్‌లో ఖాళీ 15% కంటే తగ్గితే నోటిఫికేషన్ వస్తుంది (రోజుకు ఒకసారి).", 12, false, C_GREY));
        c.addView(k3b);

        LinearLayout k4 = card();
        k4.addView(tv("అనుమతులు", 15, true, C_DARK));
        k4.addView(btn("అన్ని ఫైళ్ల యాక్సెస్ " + (Util.hasAllFiles(this) ? "✔" : "(ఇవ్వాలి)"), C_GREEN,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        askAllFiles();
                    }
                }), lp(MATCH, WRAP, 0, 3));
        k4.addView(btn("వినియోగ యాక్సెస్ " + (Util.hasUsageAccess(this) ? "✔" : "(ఇవ్వాలి)"), C_GREEN,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        appsDirty = true;
                        try {
                            startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
                        } catch (Exception e) {
                            toast("సెట్టింగ్స్ తెరవలేకపోయాను");
                        }
                    }
                }), lp(MATCH, WRAP, 0, 3));
        c.addView(k4);

        LinearLayout k5 = card();
        k5.addView(tv("గోప్యత", 15, true, C_DARK));
        k5.addView(tv("ఈ యాప్‌కు ఇంటర్నెట్ అనుమతి లేదు. మీ ఫైళ్లు, యాప్ వివరాలు ఫోన్ దాటి ఎక్కడికీ వెళ్లవు. "
                + "'మొబైల్ డేటా రక్షణ' లో ఏ ట్రాఫిక్‌నూ చదవం, ఎక్కడికీ పంపం — ఆ యాప్‌లకు నెట్ ఆపడం మాత్రమే చేస్తుంది.\n\n"
                + "ఫోన్ డాక్టర్ — వెర్షన్ " + Branding.VERSION + "\n" + Branding.FOOTER, 12, false, C_GREY));
        k5.addView(btn("ℹ మా గురించి", C_GREEN, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAbout();
            }
        }), lp(MATCH, WRAP, 0, 4));
        c.addView(k5);

        setScreen(S_SET, "సెట్టింగ్స్", sv(c), null);
    }
}
