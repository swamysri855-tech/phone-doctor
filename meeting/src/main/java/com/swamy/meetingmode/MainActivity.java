package com.swamy.meetingmode;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.HashSet;
import java.util.Set;

public class MainActivity extends Activity {
    static final int REQ_VPN = 5, REQ_NOTIF = 6;
    static final int C_GREEN = 0xFF2E7D32, C_RED = 0xFFC62828, C_DARK = 0xFF37474F, C_BG = 0xFFF1F4F1,
            C_GREY = 0xFF607D8B, C_AMBER = 0xFFEF6C00;
    static final String SITE = "https://ayurvahini.com";

    // పేరు, ప్యాకేజీ
    static final String[][] APPS = {
            {"వాట్సాప్", "com.whatsapp"},
            {"వాట్సాప్ బిజినెస్", "com.whatsapp.w4b"},
            {"టెలిగ్రామ్", "org.telegram.messenger"},
            {"మెసెంజర్", "com.facebook.orca"},
            {"ఇన్‌స్టాగ్రామ్", "com.instagram.android"},
            {"ఫేస్‌బుక్", "com.facebook.katana"}};

    // డిఫాల్ట్ కోడ్‌లు (యాప్‌లోనే మార్చుకోవచ్చు). {n}=ఫార్వర్డ్ నెంబర్, {p}=బార్రింగ్ పాస్‌వర్డ్
    static final String[][] CODES = {
            {"c_fwd_on", "ఫార్వర్డ్ ఆన్", "**21*{n}#"},
            {"c_fwd_off", "ఫార్వర్డ్ రద్దు", "##21#"},
            {"c_fwd_st", "ఫార్వర్డ్ స్థితి", "*#21#"},
            {"c_bar_on", "ఇన్‌కమింగ్ బ్లాక్ ఆన్", "*35*{p}#"},
            {"c_bar_off", "ఇన్‌కమింగ్ బ్లాక్ రద్దు", "#35*{p}#"},
            {"c_bar_st", "బ్లాకింగ్ స్థితి", "*#35#"}};

    SharedPreferences sp;
    LinearLayout root;
    ScrollView svView;
    EditText etFwd, etPw;
    boolean showCodes = false;
    final java.util.HashMap<String, EditText> codeEts = new java.util.HashMap<>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = MeetVpnService.prefs(this);
        if (!sp.contains("apps")) {
            Set<String> d = new HashSet<>();
            d.add("com.whatsapp");
            d.add("com.whatsapp.w4b");
            sp.edit().putStringSet("apps", d).apply();
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
        }
        build();
    }

    @Override
    protected void onResume() {
        super.onResume();
        build();
    }

    int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    TextView tv(String s, int sp, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.WHITE);
        g.setCornerRadius(dp(14));
        c.setBackground(g);
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(10), dp(6), dp(10), dp(6));
        c.setLayoutParams(lp);
        return c;
    }

    Button btn(String s, int color, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(14);
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(10));
        b.setBackground(g);
        b.setOnClickListener(l);
        return b;
    }

    LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        return r;
    }

    LinearLayout.LayoutParams w1() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        p.setMargins(dp(3), dp(4), dp(3), dp(4));
        return p;
    }

    EditText et(String hint, String val, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(val);
        e.setInputType(type);
        e.setSingleLine(true);
        return e;
    }

    boolean isOn() {
        return sp.getBoolean("on", false);
    }

    void build() {
        saveFields();
        final int oldY = svView == null ? 0 : svView.getScrollY();
        ScrollView sv = new ScrollView(this);
        svView = sv;
        sv.setBackgroundColor(C_BG);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, dp(8), 0, dp(24));
        sv.addView(root);
        setContentView(sv);
        sv.post(new Runnable() {
            @Override
            public void run() {
                svView.scrollTo(0, oldY);
            }
        });

        // ----- శీర్షిక -----
        LinearLayout hd = row();
        hd.setGravity(Gravity.CENTER_VERTICAL);
        hd.setPadding(dp(14), dp(8), dp(14), dp(4));
        ImageView lg = new ImageView(this);
        lg.setImageResource(R.drawable.logo);
        hd.addView(lg, new LinearLayout.LayoutParams(dp(54), dp(54)));
        LinearLayout tt = new LinearLayout(this);
        tt.setOrientation(LinearLayout.VERTICAL);
        tt.setPadding(dp(10), 0, 0, 0);
        tt.addView(tv("మీటింగ్ మోడ్", 22, true, C_DARK));
        tt.addView(tv("ఆయుర్వాహిని తయారీ", 12, false, C_GREY));
        hd.addView(tt);
        root.addView(hd);

        // ----- ప్రధాన స్థితి -----
        LinearLayout st = card();
        boolean on = isOn();
        st.addView(tv(on ? "🔕 మీటింగ్ మోడ్: ఆన్" : "🔔 మీటింగ్ మోడ్: ఆఫ్", 20, true, on ? C_RED : C_GREEN));
        if (on) {
            long mins = (System.currentTimeMillis() - sp.getLong("since", System.currentTimeMillis())) / 60000;
            st.addView(tv("వాట్సాప్ ఇంటర్నెట్ ఆపి ఉంది • " + mins + " నిమిషాలుగా", 14, false, C_DARK));
        } else {
            st.addView(tv("ఆన్ చేస్తే ఎంచుకున్న యాప్‌ల (వాట్సాప్ మొ.) ఇంటర్నెట్ Wi-Fi అయినా, డేటా అయినా పూర్తిగా ఆగుతుంది. "
                    + "ఫోన్ మిగతా పనులన్నీ సాధారణంగా పనిచేస్తాయి.", 13, false, C_GREY));
        }
        if (sp.getBoolean("calls_on", false)) {
            st.addView(tv("📞 కాల్స్ ఆపినట్టు గుర్తు ఉంది (మీటింగ్ అయ్యాక రద్దు చేయడం మరచిపోకండి!)", 13, true, C_AMBER));
        }
        st.addView(btn(on ? "⏹ మీటింగ్ మోడ్ ఆపు" : "▶ మీటింగ్ మోడ్ ఆన్ చేయి", on ? C_RED : C_GREEN,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (isOn()) stopMode();
                        else startMode();
                    }
                }));
        root.addView(st);

        // ----- 1. యాప్‌లు -----
        LinearLayout k1 = card();
        k1.addView(tv("1) ఏ యాప్‌ల ఇంటర్నెట్ ఆపాలి?", 16, true, C_DARK));
        k1.addView(tv("టిక్ ఉన్న యాప్‌లకు మాత్రమే నెట్ ఆగుతుంది. వాళ్ల మెసేజ్‌లు మీటింగ్ అయ్యాక వస్తాయి. "
                + "ఆన్‌లైన్ చూపదు, 'last seen' మీటింగ్ మొదలైన సమయం దగ్గరే ఆగుతుంది.", 12, false, C_GREY));
        Set<String> sel = new HashSet<>(sp.getStringSet("apps", new HashSet<String>()));
        boolean any = false;
        for (final String[] a : APPS) {
            if (!installed(a[1])) continue;
            any = true;
            CheckBox cb = new CheckBox(this);
            cb.setText(a[0]);
            cb.setTextSize(15);
            cb.setChecked(sel.contains(a[1]));
            cb.setEnabled(!isOn());
            cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(CompoundButton v, boolean ch) {
                    Set<String> s = new HashSet<>(sp.getStringSet("apps", new HashSet<String>()));
                    if (ch) s.add(a[1]);
                    else s.remove(a[1]);
                    sp.edit().putStringSet("apps", s).apply();
                }
            });
            k1.addView(cb);
        }
        if (!any) k1.addView(tv("ఈ ఫోన్‌లో వాట్సాప్ మొదలైనవి కనిపించలేదు", 13, true, C_RED));
        root.addView(k1);

        // ----- 2. సమయం -----
        LinearLayout k2 = card();
        k2.addView(tv("2) ఎంతసేపటి తర్వాత ఆటోమేటిక్‌గా ఆపాలి?", 16, true, C_DARK));
        k2.addView(tv("ప్రతి అరగంటకు 'మీటింగ్ మోడ్ ఇంకా ఆన్‌లో ఉంది' అని గుర్తు చేస్తుంది.", 12, false, C_GREY));
        LinearLayout tr = row();
        final int[] mins = {0, 30, 60, 120};
        String[] names = {"ఆటో లేదు", "30 ని.", "1 గం.", "2 గం."};
        int cur = sp.getInt("auto_min", 0);
        for (int i = 0; i < mins.length; i++) {
            final int m = mins[i];
            tr.addView(btn(names[i], m == cur ? C_GREEN : 0xFF90A4AE, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    sp.edit().putInt("auto_min", m).apply();
                    build();
                }
            }), w1());
        }
        k2.addView(tr);
        root.addView(k2);

        // ----- 3. కాల్స్ -----
        LinearLayout k3 = card();
        k3.addView(tv("3) కాల్స్ 'అందుబాటులో లేరు' అనేలా చేయడం", 16, true, C_DARK));
        k3.addView(tv("కాల్స్ ఆపడం మీ ఫోన్ చేయలేదు, ఎయిర్‌టెల్ నెట్‌వర్క్ చేస్తుంది. కింద బటన్ నొక్కితే డయలర్ లో కోడ్ వచ్చేస్తుంది, "
                + "మీరు కాల్ బటన్ నొక్కండి (రెండు సిమ్‌లుంటే ఏ సిమ్ అని అడుగుతుంది; నార్మల్ సిమ్ ఎంచుకోండి). "
                + "ముందు ఒక్కసారి వేరే ఫోన్ నుంచి కాల్ చేసి ఏమొస్తుందో పరీక్షించండి.", 12, false, C_GREY));

        k3.addView(tv("\nపద్ధతి A: కాల్ ఫార్వర్డింగ్", 14, true, C_DARK));
        k3.addView(tv("ఆఫ్‌లో ఉన్న లేదా నెట్‌వర్క్ లేని నెంబర్ ఇక్కడ రాయండి (ఉదా: మీ రెండో సిమ్ ఫ్లైట్ మోడ్‌లో ఉంటే). "
                + "ఆ నెంబర్ అందుబాటులో లేకపోతే కాల్ చేసినవారికి 'అందుబాటులో లేదు' వస్తుంది.", 12, false, C_GREY));
        etFwd = et("ఫార్వర్డ్ నెంబర్", sp.getString("fwd_num", ""), InputType.TYPE_CLASS_PHONE);
        k3.addView(etFwd);
        LinearLayout r1 = row();
        r1.addView(btn("ఆన్", C_GREEN, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                callCode("c_fwd_on", true);
            }
        }), w1());
        r1.addView(btn("రద్దు", C_RED, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                callCode("c_fwd_off", false);
            }
        }), w1());
        r1.addView(btn("స్థితి", C_DARK, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                callCode("c_fwd_st", null);
            }
        }), w1());
        k3.addView(r1);

        k3.addView(tv("\nపద్ధతి B: ఇన్‌కమింగ్ కాల్స్ బ్లాక్ (కాల్ బారింగ్)", 14, true, C_DARK));
        k3.addView(tv("సిమ్ కంపెనీ పాస్‌వర్డ్ ఇక్కడ రాయండి (సాధారణంగా 0000 లేదా 1234). బిజినెస్ సిమ్‌లో ఇది పనిచేయకపోవచ్చు.",
                12, false, C_GREY));
        etPw = et("బారింగ్ పాస్‌వర్డ్", sp.getString("bar_pw", "0000"), InputType.TYPE_CLASS_NUMBER);
        k3.addView(etPw);
        LinearLayout r2 = row();
        r2.addView(btn("ఆన్", C_GREEN, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                callCode("c_bar_on", true);
            }
        }), w1());
        r2.addView(btn("రద్దు", C_RED, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                callCode("c_bar_off", false);
            }
        }), w1());
        r2.addView(btn("స్థితి", C_DARK, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                callCode("c_bar_st", null);
            }
        }), w1());
        k3.addView(r2);

        k3.addView(tv("\nపద్ధతి C: సిమ్ ఆఫ్ లేదా ఫ్లైట్ మోడ్ (నిజంగా 'స్విచ్ ఆఫ్')", 14, true, C_DARK));
        k3.addView(tv("ఫోన్ సెట్టింగ్స్‌లో ఒక సిమ్‌ను ఆఫ్ చేస్తే ఆ నెంబర్‌కు కాల్ చేసినవారికి నిజమైన 'స్విచ్ ఆఫ్' వస్తుంది. "
                + "ఫ్లైట్ మోడ్ అయితే రెండు సిమ్‌లూ ఆఫ్ అవుతాయి.", 12, false, C_GREY));
        LinearLayout r3 = row();
        r3.addView(btn("📶 సిమ్ సెట్టింగ్స్", C_DARK, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSettings(Settings.ACTION_WIRELESS_SETTINGS);
            }
        }), w1());
        r3.addView(btn("✈ ఫ్లైట్ మోడ్", C_DARK, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSettings(Settings.ACTION_AIRPLANE_MODE_SETTINGS);
            }
        }), w1());
        k3.addView(r3);

        k3.addView(btn(sp.getBoolean("calls_on", false) ? "📞 కాల్స్ ఆపినట్టు గుర్తు ఉంది: తీసివేయి" : "కాల్స్ ఆపానని గుర్తు పెట్టు (సిమ్ ఆఫ్ చేస్తే)",
                0xFF78909C, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        saveFields();
                        sp.edit().putBoolean("calls_on", !sp.getBoolean("calls_on", false)).apply();
                        build();
                    }
                }));
        root.addView(k3);

        // ----- 4. కోడ్‌లు మార్చుకోవడం -----
        LinearLayout k4 = card();
        k4.addView(btn(showCodes ? "▲ కోడ్‌లు దాచు" : "⚙ కోడ్‌లు చూడు / మార్చు", 0xFF78909C, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveFields();
                showCodes = !showCodes;
                build();
            }
        }));
        if (showCodes) {
            k4.addView(tv("ఎయిర్‌టెల్ కోడ్ వేరే అయితే ఇక్కడ మార్చుకోండి. {n} = ఫార్వర్డ్ నెంబర్, {p} = పాస్‌వర్డ్.", 12, false, C_GREY));
            codeEts.clear();
            for (String[] c : CODES) {
                k4.addView(tv(c[1], 12, true, C_DARK));
                EditText e = et(c[2], sp.getString(c[0], c[2]), InputType.TYPE_CLASS_TEXT);
                codeEts.put(c[0], e);
                k4.addView(e);
            }
            k4.addView(btn("అన్నీ డిఫాల్ట్‌కు మార్చు", C_AMBER, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    SharedPreferences.Editor ed = sp.edit();
                    for (String[] c : CODES) ed.remove(c[0]);
                    ed.apply();
                    codeEts.clear();
                    build();
                }
            }));
        }
        root.addView(k4);

        // ----- జాగ్రత్తలు -----
        LinearLayout k5 = card();
        k5.addView(tv("⚠ గుర్తుంచుకోండి", 15, true, C_DARK));
        k5.addView(tv("• ఫోన్‌లో ఒకేసారి ఒక VPN మాత్రమే పనిచేస్తుంది. ఫోన్ డాక్టర్‌లోని 'మొబైల్ డేటా రక్షణ' లేదా వేరే VPN ఆన్‌లో ఉంటే, "
                + "మీటింగ్ మోడ్ ఆన్ చేసినప్పుడు అది ఆగిపోతుంది.\n"
                + "• మీటింగ్ అయ్యాక కాల్స్ రద్దు చేయడం మరచిపోకండి (పద్ధతి A/B ఆన్ చేస్తే).\n"
                + "• వాట్సాప్ కాల్స్ కూడా ఆగుతాయి. సాధారణ ఫోన్ కాల్స్ గురించి 3వ భాగం చూడండి.\n"
                + "• ఈ యాప్‌కు ఇంటర్నెట్ అనుమతి లేదు. ఏ డేటా బయటకు వెళ్లదు.", 12, false, C_DARK));
        root.addView(k5);

        TextView f = tv("సింహాచలం లక్ష్మణస్వామి • ఆయుర్వాహిని • ayurvahini.com", 11, false, C_GREY);
        f.setGravity(Gravity.CENTER);
        f.setPadding(0, dp(10), 0, dp(10));
        f.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(SITE)));
                } catch (Exception ignored) {
                }
            }
        });
        root.addView(f);
    }

    boolean installed(String pkg) {
        try {
            getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    void saveFields() {
        if (sp == null) return;
        SharedPreferences.Editor ed = sp.edit();
        if (etFwd != null) ed.putString("fwd_num", etFwd.getText().toString().trim());
        if (etPw != null) ed.putString("bar_pw", etPw.getText().toString().trim());
        for (java.util.Map.Entry<String, EditText> e : codeEts.entrySet()) {
            ed.putString(e.getKey(), e.getValue().getText().toString().trim());
        }
        ed.apply();
    }

    void callCode(String key, Boolean setFlag) {
        saveFields();
        String def = "";
        for (String[] c : CODES) if (c[0].equals(key)) def = c[2];
        String code = sp.getString(key, def);
        String num = sp.getString("fwd_num", "").replaceAll("[^0-9+]", "");
        String pw = sp.getString("bar_pw", "");
        if (code.contains("{n}")) {
            if (num.length() < 6) {
                toast("ముందు ఫార్వర్డ్ నెంబర్ రాయండి");
                return;
            }
            code = code.replace("{n}", num);
        }
        if (code.contains("{p}")) {
            if (pw.isEmpty()) {
                toast("ముందు పాస్‌వర్డ్ రాయండి");
                return;
            }
            code = code.replace("{p}", pw);
        }
        if (setFlag != null) sp.edit().putBoolean("calls_on", setFlag).apply();
        try {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(code))));
            toast("డయలర్‌లో కాల్ బటన్ నొక్కండి. తర్వాత నెట్‌వర్క్ ఇచ్చే సందేశం చూడండి");
        } catch (Exception e) {
            toast("డయలర్ తెరవలేకపోయాను");
        }
    }

    void openSettings(String action) {
        try {
            startActivity(new Intent(action));
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            } catch (Exception ignored) {
            }
        }
    }

    void startMode() {
        saveFields();
        Set<String> apps = sp.getStringSet("apps", new HashSet<String>());
        boolean ok = false;
        for (String p : apps) if (installed(p)) ok = true;
        if (!ok) {
            toast("కనీసం ఒక యాప్ ఎంచుకోండి");
            return;
        }
        new AlertDialog.Builder(this).setTitle("మీటింగ్ మోడ్ ఆన్ చేయాలా?")
                .setMessage("ఎంచుకున్న యాప్‌ల ఇంటర్నెట్ ఆగుతుంది. వేరే VPN ఆన్‌లో ఉంటే అది ఆగిపోతుంది.\n\n"
                        + "కాల్స్ కూడా ఆపాలంటే 3వ భాగంలోని బటన్లు వాడండి.")
                .setPositiveButton("ఆన్ చేయి", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        Intent i = VpnService.prepare(MainActivity.this);
                        if (i != null) startActivityForResult(i, REQ_VPN);
                        else launch();
                    }
                }).setNegativeButton("వద్దు", null).show();
    }

    void launch() {
        sp.edit().putBoolean("on", true).putLong("since", System.currentTimeMillis()).apply();
        startService(new Intent(this, MeetVpnService.class).setAction(MeetVpnService.A_START));
        build();
        // సేవ ప్రారంభం కాకపోతే స్థితిని సరిచేయడానికి కొంచెం ఆగి మళ్లీ చూపిస్తాం
        root.postDelayed(new Runnable() {
            @Override
            public void run() {
                build();
            }
        }, 1200);
    }

    void stopMode() {
        startService(new Intent(this, MeetVpnService.class).setAction(MeetVpnService.A_STOP));
        sp.edit().putBoolean("on", false).apply();
        build();
        if (sp.getBoolean("calls_on", false)) {
            toast("కాల్స్ ఇంకా ఆపి ఉన్నాయి. 3వ భాగంలో 'రద్దు' నొక్కండి");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_VPN) {
            if (res == RESULT_OK) launch();
            else toast("VPN అనుమతి ఇవ్వలేదు, మీటింగ్ మోడ్ ఆన్ కాలేదు");
        }
    }

    void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
