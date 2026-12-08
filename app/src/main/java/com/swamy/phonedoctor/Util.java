package com.swamy.phonedoctor;

import android.Manifest;
import android.app.AppOpsManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;

import java.io.File;
import java.util.Locale;

public class Util {
    static final String PREFS = "pd_prefs";

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static File storageRoot() {
        return Environment.getExternalStorageDirectory();
    }

    static String size(long b) {
        if (b < 1024) return b + " B";
        double kb = b / 1024.0;
        if (kb < 1024) return String.format(Locale.US, "%.0f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb);
        return String.format(Locale.US, "%.2f GB", mb / 1024.0);
    }

    static String daysAgo(long mtime) {
        long d = (System.currentTimeMillis() - mtime) / 86400000L;
        if (d <= 0) return "ఈరోజు";
        return d + " రోజుల క్రితం";
    }

    static boolean hasAllFiles(Context c) {
        if (Build.VERSION.SDK_INT >= 30) {
            return Environment.isExternalStorageManager();
        }
        return c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressWarnings("deprecation")
    static boolean hasUsageAccess(Context c) {
        try {
            AppOpsManager a = (AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
            int m = a.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                    android.os.Process.myUid(), c.getPackageName());
            return m == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return false;
        }
    }

    /** ఫైల్ తీయలేకపోవడానికి కారణం (తెలుగులో) */
    static String reason(Exception e, java.io.File f) {
        String m = (e.getClass().getSimpleName() + " " + e.getMessage()).toLowerCase(Locale.ROOT);
        String p = f == null ? "" : f.getAbsolutePath();
        if (p.contains("/Android/data/") || p.contains("/Android/obb/")) {
            return "వేరే యాప్ ప్రైవేట్ ఫోల్డర్ (ఫోన్ అనుమతించదు)";
        }
        if (m.contains("enospc") || m.contains("no space")) return "ఖాళీ స్థలం సరిపోలేదు";
        if (m.contains("erofs") || m.contains("read-only")) return "చదవడానికి మాత్రమే ఉన్న స్థలం";
        if (m.contains("ebusy") || m.contains("busy")) return "ఫైల్ వాడుకలో ఉంది";
        if (m.contains("eacces") || m.contains("permission") || m.contains("accessdenied") || m.contains("eperm")) {
            return "అనుమతి లేదు";
        }
        return "ఫోన్ ఒప్పుకోలేదు";
    }

    /** returns {total, free} in bytes */
    static long[] storage() {
        try {
            StatFs s = new StatFs(storageRoot().getPath());
            return new long[]{s.getTotalBytes(), s.getAvailableBytes()};
        } catch (Exception e) {
            return new long[]{1, 1};
        }
    }
}
