package com.swamy.phonedoctor;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.Locale;

/**
 * ఫైళ్లను వేరే యాప్‌లకు (వీడియో ప్లేయర్, గ్యాలరీ, వాట్సాప్) చూపడానికి చిన్న ప్రొవైడర్.
 * బయటి యాప్‌లు నేరుగా తెరవలేవు; మనం ఇచ్చిన అనుమతి లింక్‌తో మాత్రమే చదవగలవు (exported=false).
 * రెండు రకాలే: ఈ యాప్ APK, మరియు ఫోన్ స్టోరేజ్‌లోని ఫైల్.
 */
public class ShareProvider extends ContentProvider {
    static final String AUTH = "com.swamy.phonedoctor.share";

    static Uri forApk() {
        return Uri.parse("content://" + AUTH + "/apk/PhoneDoctor.apk");
    }

    static Uri forFile(File f) {
        return Uri.parse("content://" + AUTH + "/f/" + Uri.encode(f.getName()))
                .buildUpon().appendQueryParameter("p", f.getAbsolutePath()).build();
    }

    static String mimeOf(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        int dot = n.lastIndexOf('.');
        if (dot >= 0) {
            String ext = n.substring(dot + 1);
            if (ext.equals("apk")) return "application/vnd.android.package-archive";
            String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if (m != null) return m;
        }
        return "application/octet-stream";
    }

    private File resolve(Uri uri) throws FileNotFoundException {
        String seg = uri.getPathSegments().isEmpty() ? "" : uri.getPathSegments().get(0);
        if ("apk".equals(seg)) {
            try {
                return new File(getContext().getApplicationInfo().sourceDir);
            } catch (Exception e) {
                throw new FileNotFoundException("apk");
            }
        }
        if ("f".equals(seg)) {
            String p = uri.getQueryParameter("p");
            if (p == null) throw new FileNotFoundException("no path");
            try {
                File f = new File(p).getCanonicalFile();
                String root = Util.storageRoot().getCanonicalPath();
                if (!f.getPath().startsWith(root + "/")) throw new FileNotFoundException("outside");
                if (!f.isFile()) throw new FileNotFoundException("not file");
                return f;
            } catch (FileNotFoundException e) {
                throw e;
            } catch (Exception e) {
                throw new FileNotFoundException("bad path");
            }
        }
        throw new FileNotFoundException("unknown");
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = resolve(uri);
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        try {
            File f = resolve(uri);
            String name = "apk".equals(uri.getPathSegments().get(0)) ? "PhoneDoctor.apk" : f.getName();
            MatrixCursor c = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
            c.addRow(new Object[]{name, f.length()});
            return c;
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public String getType(Uri uri) {
        String last = uri.getLastPathSegment();
        return last == null ? "application/octet-stream" : mimeOf(last);
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
