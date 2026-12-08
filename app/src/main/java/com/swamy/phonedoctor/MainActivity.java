package com.swamy.phonedoctor;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.usage.NetworkStats;
import android.app.usage.NetworkStatsManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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

    static final int S_HOME = 0, S_RES = 1, S_FILES = 2, S_APPS = 3, S_WA = 5, S_TRASH = 6, S_SET = 7, S_SCAN = 9;

    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    static final long DAY = 86400000L;

    LinearLayout root;
    final Handler ui = new Handler(Looper.getMainLooper());
    int screen = S_HOME;

    ArrayList<Scanner.Cat> cats = null;
    Scanner.Cat openCat = null;
    TextView sumTv = null;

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

    // ====================== హోమ్ ======================

    void showHome() {
        LinearLayout c = col();
        c.setPadding(0, dp(6), 0, dp(24));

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
        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        pb.setProgress(usedPct);
        h.addView(pb, new LinearLayout.LayoutParams(MATCH, dp(14)));
        h.addView(tv("స్టోరేజ్: " + Util.size(total - free) + " వాడారు • " + Util.size(free)
                + " ఖాళీ (" + freePct + "%)", 13, false, C_GREY));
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
        sumTv.setText("ఎంచుకున్నవి: " + sel.size() + " ఫైళ్లు • " + Util.size(s));
    }

    void showResults() {
        if (cats == null) {
            startScan();
            return;
        }
        LinearLayout c = col();
        c.setPadding(0, dp(6), 0, dp(20));
        sumTv = tv("", 16, true, C_DARK);
        sumTv.setPadding(dp(14), dp(8), dp(14), dp(2));
        c.addView(sumTv);
        TextView hint = tv("ఏవి తీయాలో టిక్ చేయండి. 'చూడు ›' నొక్కి ఫైళ్లను ఒక్కొక్కటిగా చూడవచ్చు. "
                + "టిక్ లేని వాటిని ముట్టుకోం.", 12, false, C_GREY);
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
        setScreen(S_RES, "స్కాన్ ఫలితాలు", sv(c), bottom);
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
            r.setPadding(dp(10), dp(8), dp(10), dp(8));
            final CheckBox cb = new CheckBox(MainActivity.this);
            cb.setChecked(it.sel);
            cb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    it.sel = cb.isChecked();
                }
            });
            LinearLayout t = col();
            t.addView(tv((it.isDir ? "📁 " : "") + it.f.getName(), 14, true, C_DARK));
            t.addView(tv(Util.size(it.size) + " • " + Util.daysAgo(it.mtime) + "\n" + relPath(it.f),
                    11, false, C_GREY));
            r.addView(cb);
            r.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1f));
            r.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    cb.setChecked(!cb.isChecked());
                    it.sel = cb.isChecked();
                }
            });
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
        setScreen(S_FILES, cat.title, lv, bottom);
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
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("శుభ్రం చేస్తున్నాను…")
                .setMessage("దయచేసి వేచి ఉండండి")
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
                        String m = r.done + " ఫైళ్లు పూర్తయ్యాయి "
                                + (permanent ? "(" + Util.size(r.bytes) + " స్థలం ఖాళీ అయింది)"
                                : "(బుట్టలో " + Util.size(r.bytes) + ")");
                        if (r.failed > 0) m += "\n" + r.failed + " ఫైళ్లు తీయలేకపోయాం";
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle("పూర్తయింది ✔")
                                .setMessage(m)
                                .setPositiveButton("సరే", null)
                                .show();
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
            r.setPadding(dp(10), dp(8), dp(10), dp(8));
            final CheckBox cb = new CheckBox(MainActivity.this);
            cb.setChecked(e.sel);
            cb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    e.sel = cb.isChecked();
                }
            });
            String name = new File(e.orig).getName();
            long daysLeft = 7 - (System.currentTimeMillis() - e.when) / DAY;
            if (daysLeft < 0) daysLeft = 0;
            LinearLayout t = col();
            t.addView(tv(name, 14, true, C_DARK));
            t.addView(tv(Util.size(e.size) + " • " + daysLeft + " రోజులు మిగిలాయి\n" + e.orig, 11, false, C_GREY));
            r.addView(cb);
            r.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1f));
            r.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    cb.setChecked(!cb.isChecked());
                    e.sel = cb.isChecked();
                }
            });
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
        TextView hdr = tv(list.isEmpty() ? "చెత్త బుట్ట ఖాళీగా ఉంది."
                : "మొత్తం " + list.size() + " ఫైళ్లు • " + Util.size(total)
                + "\n7 రోజులు దాటినవి దానంతట అవే పూర్తిగా తొలగిపోతాయి.", 13, false, C_GREY);
        hdr.setPadding(dp(14), dp(10), dp(14), dp(10));
        lv.addHeaderView(hdr, null, false);
        lv.setAdapter(new TrashAdapter(list));
        LinearLayout bottom = bottomBar();
        bottom.addView(btn("↩ తిరిగి తెచ్చుకో", C_GREEN, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                trashAct(list, true);
            }
        }), lp(0, WRAP, 1f, 4));
        bottom.addView(btn("శాశ్వతంగా తొలగించు", C_RED, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                trashAct(list, false);
            }
        }), lp(0, WRAP, 1f, 4));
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
                                toast(n + (restore ? " ఫైళ్లు తిరిగి వచ్చాయి" : " ఫైళ్లు తొలగించాం"));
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
                + "ఫోన్ డాక్టర్ — వెర్షన్ 1.0", 12, false, C_GREY));
        c.addView(k5);

        setScreen(S_SET, "సెట్టింగ్స్", sv(c), null);
    }
}
