package com.swamy.phonedoctor;

import android.content.Context;
import android.media.MediaScannerConnection;

import java.io.File;
import java.io.RandomAccessFile;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** ఫోన్ స్కాన్ & క్లీన్ చేసే ఇంజిన్. */
public class Scanner {

    public interface Progress {
        void on(String msg);
    }

    public static class Item {
        public File f;
        public long size;
        public long mtime;
        public boolean sel;
        public boolean isDir;
    }

    public static class Cat {
        public String id;
        public String title;
        public String tip;
        public boolean defaultOn;
        public ArrayList<Item> items = new ArrayList<>();

        Cat(String id, String title, String tip, boolean defaultOn) {
            this.id = id;
            this.title = title;
            this.tip = tip;
            this.defaultOn = defaultOn;
        }

        public long total() {
            long s = 0;
            for (Item i : items) s += i.size;
            return s;
        }
    }

    public static class Result {
        public int done;
        public int failed;
        public long bytes;
        public ArrayList<String> errors = new ArrayList<>();
    }

    private static final String[] PROTECTED_TOP = {
            "DCIM", "Download", "Pictures", "Movies", "Music", "Documents", "Alarms",
            "Notifications", "Podcasts", "Ringtones", "Recordings", "Android", "Audiobooks"};

    private static final HashSet<String> TEMP_EXT = new HashSet<>(Arrays.asList(
            "tmp", "temp", "log", "cache", "dmp", "chk"));

    private static final HashSet<String> PARTIAL_EXT = new HashSet<>(Arrays.asList(
            "crdownload", "part", "download", "partial"));

    private static final HashSet<String> DUP_TOPS = new HashSet<>(Arrays.asList(
            "DCIM", "Pictures", "Download", "Movies", "Documents", "Music"));

    private static final long DAY = 86400000L;

    private static class State {
        Cat temp, apk, empty, dupes, large, dl;
        Cat waImg, waVid, waDoc, waAud, waOth, waBak;
        ArrayList<Item> largeCand = new ArrayList<>();
        HashMap<Long, ArrayList<File>> sizeMap = new HashMap<>();
        int dupCandidates = 0;
        long ageMs;
        long largeBytes;
        long now;
        int counter = 0;
        Progress p;
    }

    private static Item mk(File f, long size, long mtime, boolean dir, boolean sel) {
        Item i = new Item();
        i.f = f;
        i.size = size;
        i.mtime = mtime;
        i.isDir = dir;
        i.sel = sel;
        return i;
    }

    private static String ext(String lowName) {
        int dot = lowName.lastIndexOf('.');
        if (dot < 0 || dot == lowName.length() - 1) return "";
        return lowName.substring(dot + 1);
    }

    private static boolean isProtectedTop(String name) {
        for (String p : PROTECTED_TOP) {
            if (p.equals(name)) return true;
        }
        return false;
    }

    /**
     * మొత్తం స్కాన్. heavy=false అయితే డూప్లికేట్లు, పెద్ద ఫైళ్లు వదిలేస్తుంది (వారం రిమైండర్ కోసం).
     */
    public static ArrayList<Cat> scan(Context ctx, boolean heavy, Progress p) {
        int days = Util.prefs(ctx).getInt("days", 60);
        boolean sent = Util.prefs(ctx).getBoolean("sent", false);
        State st = new State();
        int largeMb = Util.prefs(ctx).getInt("large_mb", 100);
        st.largeBytes = largeMb * 1024L * 1024L;
        st.p = p;
        st.now = System.currentTimeMillis();
        st.ageMs = days * DAY;

        st.temp = new Cat("temp", "తాత్కాలిక & లాగ్ ఫైళ్లు",
                "ఇవి తీసేసినా ఏ నష్టమూ ఉండదు (tmp, log, థంబ్‌నెయిల్స్, సగం డౌన్లోడ్లు).", true);
        st.empty = new Cat("empty", "ఖాళీ ఫోల్డర్లు",
                "లోపల ఏమీ లేని ఫోల్డర్లు.", true);
        st.apk = new Cat("apk", "APK ఫైళ్లు (ఇన్‌స్టాలర్లు)",
                "ఇన్‌స్టాల్ అయిపోయినవే తీయండి. మీకు కావాల్సిన APK లను ఎంచుకోకండి.", false);
        st.dupes = new Cat("dupes", "డూప్లికేట్ ఫైళ్లు",
                "ఒకే రకమైన ఫైళ్లలో పాతదాన్ని ఉంచి, మిగతావి చూపిస్తాం.", false);
        st.large = new Cat("large", largeMb + " MB కంటే పెద్ద ఫైళ్లు",
                "ఒక్కొక్కటి చూసి మాత్రమే ఎంచుకోండి.", false);
        st.dl = new Cat("dl", "పాత డౌన్లోడ్స్ (" + days + " రోజులకు పైగా)",
                "Download ఫోల్డర్‌లో పాతవి. చూసి ఎంచుకోండి.", false);
        st.waImg = new Cat("waimg", "వాట్సాప్ ఫోటోలు (" + days + " రోజులకు పైబడినవి)",
                "తీసేస్తే చాట్‌లో ఆ ఫోటో మళ్లీ తెరవలేరు. ముఖ్యమైనవి ముందే గ్యాలరీ/డ్రైవ్‌లో భద్రపరచుకోండి.", false);
        st.waVid = new Cat("wavid", "వాట్సాప్ వీడియోలు (" + days + " రోజులకు పైబడినవి)",
                "సాధారణంగా ఎక్కువ స్థలం తీసుకునేవి ఇవే.", false);
        st.waDoc = new Cat("wadoc", "వాట్సాప్ డాక్యుమెంట్లు (" + days + " రోజులకు పైబడినవి)",
                "PDF, Word వంటివి. అవసరమైనవి ఉంచుకోండి.", false);
        st.waAud = new Cat("waaud", "వాట్సాప్ ఆడియో & వాయిస్ నోట్స్ (" + days + " రోజులకు పైబడినవి)",
                "పాత వాయిస్ సందేశాలు.", false);
        st.waOth = new Cat("waoth", "వాట్సాప్ స్టేటస్, GIF, స్టిక్కర్లు",
                "స్టేటస్ కాపీలు 3 రోజులు దాటినవి; GIF/స్టిక్కర్లు పాతవి.", false);
        st.waBak = new Cat("wabak", "పాత వాట్సాప్ బ్యాకప్‌లు (తాజాది ఉంచుతాం)",
                "ముందు వాట్సాప్‌లో గూగుల్ డ్రైవ్ బ్యాకప్ ఉందో చూసుకోండి. తాజా బ్యాకప్ తీయం.", false);

        File root = Util.storageRoot();
        if (p != null) p.on("ఫైళ్లు వెతుకుతున్నాను…");
        walk(root, 0, st, false, "");

        if (p != null) p.on("వాట్సాప్ ఫోల్డర్లు చూస్తున్నాను…");
        scanWhatsApp(st, sent);

        if (heavy) {
            if (p != null) p.on("పెద్ద ఫైళ్లు, డూప్లికేట్లు చూస్తున్నాను…");
            Collections.sort(st.largeCand, new Comparator<Item>() {
                @Override
                public int compare(Item a, Item b) {
                    return Long.compare(b.size, a.size);
                }
            });
            for (int i = 0; i < st.largeCand.size() && i < 100; i++) {
                st.large.items.add(st.largeCand.get(i));
            }
            findDuplicates(st);
        }

        ArrayList<Cat> out = new ArrayList<>();
        Cat[] order = {st.temp, st.empty, st.apk, st.dupes, st.large, st.dl,
                st.waImg, st.waVid, st.waDoc, st.waAud, st.waOth, st.waBak};
        for (Cat c : order) {
            if (c.items.isEmpty()) continue;
            for (Item i : c.items) i.sel = c.defaultOn;
            Collections.sort(c.items, new Comparator<Item>() {
                @Override
                public int compare(Item a, Item b) {
                    return Long.compare(b.size, a.size);
                }
            });
            out.add(c);
        }
        return out;
    }

    /** మొత్తం చెత్త అంచనా (వారం రిమైండర్ కోసం) */
    public static long quickTotal(Context ctx) {
        ArrayList<Cat> cats = scan(ctx, false, null);
        HashSet<String> seen = new HashSet<>();
        long total = 0;
        for (Cat c : cats) {
            for (Item i : c.items) {
                if (seen.add(i.f.getAbsolutePath())) total += i.size;
            }
        }
        return total;
    }

    // ---------- నడక ----------

    /** ఈ ఫోల్డర్ ఖాళీగా ఉంటే true */
    private static boolean walk(File dir, int depth, State st, boolean inThumbs, String top) {
        File[] list = dir.listFiles();
        if (list == null) return false;
        st.counter++;
        if (st.p != null && st.counter % 300 == 0) {
            st.p.on("స్కాన్ అవుతోంది: " + dir.getName());
        }
        int remaining = 0;
        for (File c : list) {
            String name = c.getName();
            if (c.isDirectory()) {
                if (depth == 0) {
                    if (name.equals("Android") || name.equals(".PhoneDoctorTrash")
                            || name.equals("WhatsApp") || name.equals("WhatsApp Business")) {
                        remaining++;
                        continue;
                    }
                }
                if (depth > 14) {
                    remaining++;
                    continue;
                }
                boolean thumbs = inThumbs || name.equalsIgnoreCase(".thumbnails");
                String newTop = depth == 0 ? name : top;
                boolean empty = walk(c, depth + 1, st, thumbs, newTop);
                if (empty && !(depth == 0 && isProtectedTop(name))) {
                    st.empty.items.add(mk(c, 0, c.lastModified(), true, true));
                } else {
                    remaining++;
                }
            } else {
                remaining++;
                if (name.equals(".nomedia")) continue;
                long len = c.length();
                long mt = c.lastModified();
                String low = name.toLowerCase(Locale.ROOT);
                String ex = ext(low);
                if (inThumbs || TEMP_EXT.contains(ex) || low.endsWith("~") || low.startsWith(".thumbdata")
                        || (PARTIAL_EXT.contains(ex) && st.now - mt > 2 * DAY)) {
                    st.temp.items.add(mk(c, len, mt, false, true));
                } else if (ex.equals("apk")) {
                    st.apk.items.add(mk(c, len, mt, false, false));
                } else {
                    if (top.equals("Download") && st.now - mt > st.ageMs) {
                        st.dl.items.add(mk(c, len, mt, false, false));
                    }
                    if (len > st.largeBytes) {
                        st.largeCand.add(mk(c, len, mt, false, false));
                    }
                    if (len >= 51200 && DUP_TOPS.contains(top) && st.dupCandidates < 30000) {
                        ArrayList<File> g = st.sizeMap.get(len);
                        if (g == null) {
                            g = new ArrayList<>();
                            st.sizeMap.put(len, g);
                        }
                        g.add(c);
                        st.dupCandidates++;
                    }
                }
            }
        }
        return remaining == 0;
    }

    // ---------- డూప్లికేట్లు ----------

    private static void findDuplicates(State st) {
        for (Map.Entry<Long, ArrayList<File>> en : st.sizeMap.entrySet()) {
            ArrayList<File> g = en.getValue();
            if (g.size() < 2) continue;
            LinkedHashMap<String, ArrayList<File>> byKey = new LinkedHashMap<>();
            for (File f : g) {
                String k = quickKey(f);
                if (k == null) continue;
                ArrayList<File> l = byKey.get(k);
                if (l == null) {
                    l = new ArrayList<>();
                    byKey.put(k, l);
                }
                l.add(f);
            }
            for (ArrayList<File> same : byKey.values()) {
                if (same.size() < 2) continue;
                Collections.sort(same, new Comparator<File>() {
                    @Override
                    public int compare(File a, File b) {
                        return Long.compare(a.lastModified(), b.lastModified());
                    }
                });
                for (int i = 1; i < same.size(); i++) {
                    File f = same.get(i);
                    st.dupes.items.add(mk(f, f.length(), f.lastModified(), false, false));
                }
            }
        }
    }

    private static String quickKey(File f) {
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            long len = r.length();
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] buf = new byte[131072];
            int n = r.read(buf);
            if (n > 0) md.update(buf, 0, n);
            if (len > 393216) {
                r.seek(len / 2);
                n = r.read(buf);
                if (n > 0) md.update(buf, 0, n);
                r.seek(len - 131072);
                n = r.read(buf);
                if (n > 0) md.update(buf, 0, n);
            }
            byte[] d = md.digest();
            StringBuilder sb = new StringBuilder();
            sb.append(len).append(':');
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    // ---------- వాట్సాప్ ----------

    private static void scanWhatsApp(State st, boolean sent) {
        File root = Util.storageRoot();
        File[] roots = {
                new File(root, "Android/media/com.whatsapp/WhatsApp"),
                new File(root, "Android/media/com.whatsapp.w4b/WhatsApp Business"),
                new File(root, "WhatsApp"),
                new File(root, "WhatsApp Business")
        };
        for (File r : roots) {
            if (!r.isDirectory()) continue;
            File[] subs = new File(r, "Media").listFiles();
            if (subs != null) {
                for (File s : subs) {
                    if (!s.isDirectory()) continue;
                    String low = s.getName().toLowerCase(Locale.ROOT);
                    if (low.contains("profile") || low.contains("wallpaper")) continue;
                    Cat target;
                    long age = st.ageMs;
                    if (low.contains("image")) target = st.waImg;
                    else if (low.contains("video")) target = st.waVid;
                    else if (low.contains("document")) target = st.waDoc;
                    else if (low.contains("audio") || low.contains("voice")) target = st.waAud;
                    else if (low.contains("status")) {
                        target = st.waOth;
                        age = Math.min(st.ageMs, 3 * DAY);
                    } else target = st.waOth;
                    collectWa(s, 0, target, age, sent, st.now);
                }
            }
            File[] dbs = new File(r, "Databases").listFiles();
            if (dbs != null) {
                ArrayList<File> list = new ArrayList<>();
                for (File f : dbs) {
                    String n = f.getName().toLowerCase(Locale.ROOT);
                    if (f.isFile() && n.startsWith("msgstore-") && n.contains(".db")) list.add(f);
                }
                Collections.sort(list, new Comparator<File>() {
                    @Override
                    public int compare(File a, File b) {
                        return Long.compare(b.lastModified(), a.lastModified());
                    }
                });
                for (int i = 1; i < list.size(); i++) {
                    File f = list.get(i);
                    st.waBak.items.add(mk(f, f.length(), f.lastModified(), false, false));
                }
            }
        }
    }

    private static void collectWa(File dir, int depth, Cat target, long age, boolean sent, long now) {
        File[] list = dir.listFiles();
        if (list == null || depth > 6) return;
        for (File c : list) {
            if (c.isDirectory()) {
                if (c.getName().equalsIgnoreCase("Sent") && !sent) continue;
                collectWa(c, depth + 1, target, age, sent, now);
            } else {
                if (c.getName().equals(".nomedia")) continue;
                long mt = c.lastModified();
                if (now - mt > age) {
                    target.items.add(mk(c, c.length(), mt, false, false));
                }
            }
        }
    }

    // ---------- ఎంచుకున్నవి ----------

    /** అన్ని వర్గాల్లో ఎంచుకున్నవి (ఒకే ఫైల్ రెండు చోట్ల ఉంటే ఒక్కసారే) */
    public static ArrayList<Item> uniqueSelected(List<Cat> cats) {
        LinkedHashMap<String, Item> map = new LinkedHashMap<>();
        if (cats == null) return new ArrayList<>();
        for (Cat c : cats) {
            for (Item i : c.items) {
                if (i.sel) {
                    String key = i.f.getAbsolutePath();
                    if (!map.containsKey(key)) map.put(key, i);
                }
            }
        }
        return new ArrayList<>(map.values());
    }

    // ---------- క్లీన్ ----------

    public static Result clean(Context ctx, List<Item> sel, boolean permanent) {
        Result r = new Result();
        ArrayList<File> files = new ArrayList<>();
        ArrayList<Item> dirs = new ArrayList<>();
        for (Item i : sel) {
            if (i.isDir) dirs.add(i);
            else files.add(i.f);
        }
        ArrayList<String> touched = new ArrayList<>();
        if (permanent) {
            for (File f : files) {
                long sz = f.length();
                try {
                    java.nio.file.Files.deleteIfExists(f.toPath());
                    if (!f.exists()) {
                        r.done++;
                        r.bytes += sz;
                        touched.add(f.getAbsolutePath());
                    } else {
                        r.failed++;
                        r.errors.add(f.getName() + " — ఫైల్ ఇంకా ఉంది");
                    }
                } catch (Exception e) {
                    r.failed++;
                    r.errors.add(f.getName() + " — " + Util.reason(e, f));
                }
            }
        } else {
            long[] mb = new long[1];
            ArrayList<File> moved = Trash.moveAll(files, r.errors, mb);
            r.done += moved.size();
            r.failed += files.size() - moved.size();
            r.bytes = mb[0];
            for (File f : moved) touched.add(f.getAbsolutePath());
        }
        Collections.sort(dirs, new Comparator<Item>() {
            @Override
            public int compare(Item a, Item b) {
                return b.f.getAbsolutePath().length() - a.f.getAbsolutePath().length();
            }
        });
        for (Item d : dirs) {
            if (d.f.delete() || !d.f.exists()) r.done++;
            else {
                r.failed++;
                r.errors.add(d.f.getName() + " — ఫోల్డర్ ఖాళీ కాదు లేదా అనుమతి లేదు");
            }
        }
        try {
            int n = Math.min(touched.size(), 1500);
            if (n > 0) {
                String[] arr = touched.subList(0, n).toArray(new String[0]);
                MediaScannerConnection.scanFile(ctx, arr, null, null);
            }
        } catch (Exception ignored) {
        }
        return r;
    }
}
