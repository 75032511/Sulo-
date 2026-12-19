package com.nebula.suli;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import dalvik.system.DelegateLastClassLoader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

public final class ModuleProvider extends ContentProvider {
    private static Context host;
    private static ClassLoader showerLoader;

    @Override
    public boolean onCreate() {
        host = getContext();
        if (host != null && host.getApplicationContext() instanceof android.app.Application) {
            ((android.app.Application) host.getApplicationContext())
                .registerActivityLifecycleCallbacks(new WarmDryerUi());
        }
        return true;
    }

    static synchronized ClassLoader showerLoader() {
        if (showerLoader != null) return showerLoader;
        if (host == null || Build.VERSION.SDK_INT < 28) {
            throw new IllegalStateException("The shower module requires Android 9 or newer.");
        }
        try {
            long build = host.getPackageManager().getPackageInfo(host.getPackageName(), 0)
                .lastUpdateTime;
            File privateFolder = host.getCodeCacheDir();
            File installed = new File(privateFolder, "suli-shower-" + build + ".apk");
            if (!installed.isFile()) extractBundledModule(privateFolder, installed);
            String lib = host.getApplicationInfo().nativeLibraryDir;
            showerLoader = new DelegateLastClassLoader(
                installed.getAbsolutePath(), lib, host.getClassLoader());
            return showerLoader;
        } catch (IOException | android.content.pm.PackageManager.NameNotFoundException problem) {
            throw new IllegalStateException("The bundled shower module could not be opened.", problem);
        }
    }

    private static void extractBundledModule(File folder, File target) throws IOException {
        File partial = File.createTempFile("suli-shower-", ".new", folder);
        try {
            try (InputStream input = host.getAssets().open("suli-shower.apk");
                 FileOutputStream output = new FileOutputStream(partial)) {
                if (!partial.setReadOnly()) throw new IOException("Could not protect module code.");
                byte[] buffer = new byte[64 * 1024];
                for (int count; (count = input.read(buffer)) != -1; ) {
                    output.write(buffer, 0, count);
                }
                output.getFD().sync();
            }
            if (!partial.renameTo(target)) throw new IOException("Could not activate module code.");
        } finally {
            if (partial.exists()) partial.delete();
        }
    }

    @Override public Cursor query(Uri uri, String[] p, String s, String[] a, String sort) {
        throw new UnsupportedOperationException();
    }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) {
        throw new UnsupportedOperationException();
    }
}
