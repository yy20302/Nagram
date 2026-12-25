package org.telegram.messenger;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.Map;

/**
 * Liquid Glass fork diagnostics: ANR watchdog.
 *
 * A background thread posts a heartbeat runnable to the main Looper every
 * second. If the main thread does not run it for more than ~5 seconds, the
 * main thread is considered blocked and its stack trace (plus other thread
 * stacks) is written to Download/Nagram-liquidglass-anr.log via
 * {@link CrashLog#writeDiagnostic}. Only stack traces, time, app version and
 * device model are recorded — never account or message content.
 *
 * Monitoring runs for the first {@link #MONITOR_MS} after process start,
 * which covers the splash-screen hang this fork is debugging. One report is
 * written per blocking episode, capped at {@link #MAX_REPORTS}.
 */
public final class AnrWatchdog {

    private static final String FILE_NAME = "Nagram-liquidglass-anr.log";
    private static final long HEARTBEAT_MS = 1000;
    private static final long BLOCK_THRESHOLD_MS = 5000;
    private static final long MONITOR_MS = 5 * 60 * 1000;
    private static final int MAX_REPORTS = 5;
    private static boolean started;

    private AnrWatchdog() {
    }

    public static synchronized void start(Context context) {
        if (started) {
            return;
        }
        started = true;
        final Context appContext = context.getApplicationContext() != null
                ? context.getApplicationContext() : context;
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        final long[] lastBeat = {SystemClock.uptimeMillis()};
        Thread watchdog = new Thread(() -> {
            long startAt = SystemClock.uptimeMillis();
            int reports = 0;
            boolean reportedThisEpisode = false;
            while (SystemClock.uptimeMillis() - startAt < MONITOR_MS) {
                mainHandler.post(() -> lastBeat[0] = SystemClock.uptimeMillis());
                try {
                    Thread.sleep(HEARTBEAT_MS);
                } catch (InterruptedException e) {
                    return;
                }
                long blockedFor = SystemClock.uptimeMillis() - lastBeat[0];
                if (blockedFor > BLOCK_THRESHOLD_MS) {
                    if (!reportedThisEpisode && reports < MAX_REPORTS) {
                        reportedThisEpisode = true;
                        reports++;
                        try {
                            CrashLog.writeDiagnostic(appContext, FILE_NAME,
                                    buildReport(appContext, blockedFor));
                        } catch (Throwable ignore) {
                        }
                    }
                } else {
                    reportedThisEpisode = false;
                }
            }
        }, "liquidglass-anr-watchdog");
        watchdog.setDaemon(true);
        watchdog.start();
    }

    private static String buildReport(Context context, long blockedForMs) {
        StringBuilder sb = new StringBuilder();
        sb.append(CrashLog.header(context, "Nagram Liquid Glass ANR (main thread blocked)"));
        sb.append("blockedForMs: ").append(blockedForMs).append("\n\n");
        Thread mainThread = Looper.getMainLooper().getThread();
        sb.append("--- main thread: ").append(mainThread.getName())
                .append(" (").append(mainThread.getState()).append(") ---\n");
        for (StackTraceElement element : mainThread.getStackTrace()) {
            sb.append("    at ").append(element).append("\n");
        }
        sb.append("\n--- other threads ---\n");
        for (Map.Entry<Thread, StackTraceElement[]> entry
                : Thread.getAllStackTraces().entrySet()) {
            Thread thread = entry.getKey();
            if (thread == mainThread || thread == Thread.currentThread()) {
                continue;
            }
            sb.append(thread.getName()).append(" (").append(thread.getState()).append(")\n");
            for (StackTraceElement element : entry.getValue()) {
                sb.append("    at ").append(element).append("\n");
            }
            sb.append("\n");
        }
        return sb.toString();
    }
}
