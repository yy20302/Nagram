package org.telegram.messenger;

import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Liquid Glass fork diagnostics: writes uncaught-exception stack traces to a
 * user-findable file so crash reports can be sent back for debugging.
 * Only the stack trace, time, app version and device model are recorded —
 * never account or message content.
 *
 * Primary location: Download/Nagram-liquidglass-crash.log (via MediaStore on
 * Android 10+, direct file before that). Fallback: the app external files dir
 * (Android/data/<package>/files/Nagram-liquidglass-crash.log).
 */
public final class CrashLog {

    private static final String FILE_NAME = "Nagram-liquidglass-crash.log";
    private static boolean installed;

    private CrashLog() {
    }

    public static synchronized void install(Context context) {
        if (installed) {
            return;
        }
        installed = true;
        final Context appContext = context.getApplicationContext() != null
                ? context.getApplicationContext() : context;
        final Thread.UncaughtExceptionHandler previous =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                write(appContext, thread, error);
            } catch (Throwable ignore) {
            }
            if (previous != null) {
                previous.uncaughtException(thread, error);
            } else {
                // Preserve the platform behaviour: the process must die.
                android.os.Process.killProcess(android.os.Process.myPid());
                System.exit(10);
            }
        });
    }

    private static void write(Context context, Thread thread, Throwable error) {
        StringWriter sw = new StringWriter();
        error.printStackTrace(new PrintWriter(sw));
        String version = "unknown";
        try {
            PackageInfo info = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            version = info.versionName + " (" + info.versionCode + ")";
        } catch (Throwable ignore) {
        }
        String text = "==== Nagram Liquid Glass crash ====\n"
                + "time: " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()) + "\n"
                + "app: " + context.getPackageName() + " " + version + "\n"
                + "device: " + Build.MANUFACTURER + " " + Build.MODEL
                + ", Android " + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")\n"
                + "thread: " + thread.getName() + "\n"
                + sw + "\n";
        writeDiagnostic(context, FILE_NAME, text);
    }

    /** Shared by CrashLog and AnrWatchdog: Download first, external files fallback. */
    public static void writeDiagnostic(Context context, String fileName, String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (!writeToDownloads(context, fileName, bytes)) {
            writeToExternalFiles(context, fileName, bytes);
        }
    }

    public static String header(Context context, String title) {
        String version = "unknown";
        try {
            PackageInfo info = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            version = info.versionName + " (" + info.versionCode + ")";
        } catch (Throwable ignore) {
        }
        return "==== " + title + " ====\n"
                + "time: " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()) + "\n"
                + "app: " + context.getPackageName() + " " + version + "\n"
                + "device: " + Build.MANUFACTURER + " " + Build.MODEL
                + ", Android " + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")\n";
    }

    private static boolean writeToDownloads(Context context, String fileName, byte[] bytes) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
                values.put(MediaStore.Downloads.MIME_TYPE, "text/plain");
                values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                Uri uri = context.getContentResolver()
                        .insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri == null) {
                    return false;
                }
                try (OutputStream out = context.getContentResolver().openOutputStream(uri, "wa")) {
                    if (out == null) {
                        return false;
                    }
                    out.write(bytes);
                }
                return true;
            }
            File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (dir == null) {
                return false;
            }
            try (FileOutputStream out = new FileOutputStream(new File(dir, fileName), true)) {
                out.write(bytes);
            }
            return true;
        } catch (Throwable ignore) {
            return false;
        }
    }

    private static void writeToExternalFiles(Context context, String fileName, byte[] bytes) {
        try {
            File dir = context.getExternalFilesDir(null);
            if (dir == null) {
                dir = context.getFilesDir();
            }
            try (FileOutputStream out = new FileOutputStream(new File(dir, fileName), true)) {
                out.write(bytes);
            }
        } catch (Throwable ignore) {
        }
    }
}
