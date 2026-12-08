package com.swamy.phonedoctor;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** చెత్త బుట్ట: తీసిన ఫైళ్లు 7 రోజులు ఇక్కడ ఉంటాయి, తిరిగి తెచ్చుకోవచ్చు. */
public class Trash {
    static final long KEEP_MS = 7L * 24 * 3600 * 1000;
    private static int counter = 0;

    public static class Entry {
        public String stored;
        public String orig;
        public long when;
        public long size;
        public boolean sel;
    }

    static File dir() {
        File d = new File(Util.storageRoot(), ".PhoneDoctorTrash");
        if (!d.exists()) {
            d.mkdirs();
            try {
                new File(d, ".nomedia").createNewFile();
            } catch (Exception ignored) {
            }
        }
        return d;
    }

    private static File indexFile() {
        return new File(dir(), "index.tsv");
    }

    static synchronized ArrayList<Entry> load() {
        ArrayList<Entry> list = new ArrayList<>();
        File idx = indexFile();
        if (!idx.exists()) return list;
        try (BufferedReader br = new BufferedReader(new FileReader(idx))) {
            String line;
            while ((line = br.readLine()) != null) {
                String[] p = line.split("\t");
                if (p.length < 3) continue;
                Entry e = new Entry();
                e.stored = p[0];
                e.orig = p[1];
                try {
                    e.when = Long.parseLong(p[2]);
                } catch (Exception ex) {
                    e.when = System.currentTimeMillis();
                }
                File sf = new File(dir(), e.stored);
                if (!sf.exists()) continue;
                e.size = sf.length();
                list.add(e);
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    static synchronized void save(List<Entry> list) {
        try (FileWriter fw = new FileWriter(indexFile(), false)) {
            for (Entry e : list) {
                fw.write(e.stored + "\t" + e.orig + "\t" + e.when + "\n");
            }
        } catch (Exception ignored) {
        }
    }

    /** చివరి మూవ్ విఫలమైతే కారణం ఇక్కడ ఉంటుంది */
    static String lastErr = "";

    static boolean moveFile(File src, File dst) {
        lastErr = "";
        if (src.renameTo(dst)) return true;
        try {
            java.nio.file.Files.move(src.toPath(), dst.toPath());
            return true;
        } catch (Exception e) {
            lastErr = Util.reason(e, src);
            try {
                if (dst.exists() && src.exists()) dst.delete();
            } catch (Exception ignored) {
            }
        }
        return false;
    }

    /**
     * ఫైళ్లను బుట్టకు పంపుతుంది. విజయవంతంగా వెళ్లిన (లేదా ఇప్పటికే లేని) అసలు ఫైళ్ల జాబితా ఇస్తుంది.
     * errors లో "పేరు — కారణం" వస్తుంది, bytesOut[0] లో నిజంగా తరలిన సైజ్.
     */
    static synchronized ArrayList<File> moveAll(List<File> files, List<String> errors, long[] bytesOut) {
        ArrayList<File> moved = new ArrayList<>();
        ArrayList<Entry> list = load();
        long now = System.currentTimeMillis();
        File d = dir();
        long bytes = 0;
        for (File f : files) {
            if (!f.exists()) {
                moved.add(f);
                continue;
            }
            if (!f.isFile()) continue;
            counter++;
            String stored = now + "_" + counter + "_" + f.getName().replace('\t', ' ');
            File target = new File(d, stored);
            long sz = f.length();
            if (moveFile(f, target)) {
                Entry e = new Entry();
                e.stored = stored;
                e.orig = f.getAbsolutePath();
                e.when = now;
                e.size = sz;
                list.add(e);
                moved.add(f);
                bytes += sz;
            } else if (errors != null) {
                errors.add(f.getName() + " — " + lastErr);
            }
        }
        save(list);
        if (bytesOut != null && bytesOut.length > 0) bytesOut[0] = bytes;
        return moved;
    }

    static long totalSize() {
        long s = 0;
        try {
            for (Entry e : load()) s += e.size;
        } catch (Exception ignored) {
        }
        return s;
    }

    static synchronized int restore(List<Entry> sel) {
        ArrayList<Entry> all = load();
        int ok = 0;
        for (Entry s : sel) {
            File from = new File(dir(), s.stored);
            File to = new File(s.orig);
            if (to.exists()) {
                to = new File(to.getParentFile(), "తిరిగి_" + System.currentTimeMillis() + "_" + to.getName());
            }
            File parent = to.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            if (moveFile(from, to)) {
                ok++;
                removeByStored(all, s.stored);
            }
        }
        save(all);
        return ok;
    }

    static synchronized int deleteForever(List<Entry> sel) {
        ArrayList<Entry> all = load();
        int ok = 0;
        for (Entry s : sel) {
            File f = new File(dir(), s.stored);
            if (!f.exists() || f.delete()) {
                ok++;
                removeByStored(all, s.stored);
            }
        }
        save(all);
        return ok;
    }

    static synchronized void purgeOld() {
        ArrayList<Entry> all = load();
        long now = System.currentTimeMillis();
        ArrayList<Entry> keep = new ArrayList<>();
        for (Entry e : all) {
            if (now - e.when > KEEP_MS) {
                new File(dir(), e.stored).delete();
            } else {
                keep.add(e);
            }
        }
        if (keep.size() != all.size()) save(keep);
    }

    private static void removeByStored(List<Entry> list, String stored) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).stored.equals(stored)) {
                list.remove(i);
                return;
            }
        }
    }
}
