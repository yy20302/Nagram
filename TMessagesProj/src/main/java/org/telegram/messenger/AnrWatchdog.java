package org.telegram.messenger;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.util.Printer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Liquid Glass fork diagnostics: ANR watchdog.
 *
 * A background thread posts a heartbeat runnable to the main Looper every
 * second. If the main thread does not run it for more than ~5 seconds, the
 * main thread is considered blocked and a report is written to
 * Download/Nagram-liquidglass-anr.log via {@link CrashLog#writeDiagnostic}.
 * Only stack traces, startup breadcrumbs, time, app version and device model
 * are recorded — never account or message content.
 *
 * Note on the first field report: the main thread showed state NEW with an
 * empty stack. That is a known Android quirk — the main thread is attached
 * natively and never goes through Thread.start(), so its Java state stays
 * NEW, and getStackTrace() can return no frames when it is parked in native
 * code. To still pinpoint the hang, the report now includes the process
 * name/pid, three main-thread samples one second apart, a dump of the main
 * Looper message queue, and startup breadcrumbs recorded via
 * {@link #breadcrumb(String)} so the last completed startup step is visible
 * even when the stack is empty.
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
    private static final int SAMPLES = 3;
    private static boolean started;
    private static final long processStartUptime = SystemClock.uptimeMillis();
    private static final List<String> breadcrumbs = new CopyOnWriteArrayList<>();

    private AnrWatchdog() {
    }

    /** Records a startup milestone (in-memory only, included in ANR reports). */
    public static void breadcrumb(String step) {
        try {
            breadcrumbs.add("+" + (SystemClock.uptimeMillis() - processStartUptime)
                    + "ms [" + Thread.currentThread().getName() + "] " + step);
        } catch (Throwable ignore) {
        }
    }

    public static synchronized void start(Context context) {
        if (started) {
            return;
        }
        started = true;
        breadcrumb("AnrWatchdog.start");
        final Context appContext = context.getApplicationContext() != null
                ? context.getApplicationContext() : context;
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        final long[] lastBeat = {SystemClock.uptimeMillis()};
        final int[] beats = {0};
        Thread watchdog = new Thread(() -> {
            long startAt = SystemClock.uptimeMillis();
            int reports = 0;
            boolean reportedThisEpisode = false;
            while (SystemClock.uptimeMillis() - startAt < MONITOR_MS) {
                mainHandler.post(() -> {
                    lastBeat[0] = SystemClock.uptimeMillis();
                    beats[0]++;
                });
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
                                    buildReport(appContext, blockedFor, beats[0]));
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

    private static String processName() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                String name = Application.getProcessName();
                if (name != null) {
                    return name;
                }
            }
        } catch (Throwable ignore) {
        }
        return "unknown";
    }

    private static String buildReport(Context context, long blockedForMs, int beats)
            throws InterruptedException {
        StringBuilder sb = new StringBuilder();
        sb.append(CrashLog.header(context, "Nagram Liquid Glass ANR (main thread blocked)"));
        sb.append("process: ").append(processName())
                .append(" pid=").append(Process.myPid())
                .append(" uid=").append(Process.myUid()).append("\n");
        sb.append("blockedForMs: ").append(blockedForMs)
                .append(" heartbeatsReceived: ").append(beats).append("\n\n");

        sb.append("--- startup breadcrumbs ---\n");
        for (String crumb : new ArrayList<>(breadcrumbs)) {
            sb.append(crumb).append("\n");
        }
        sb.append("\n");

        Thread mainThread = Looper.getMainLooper().getThread();
        for (int sample = 1; sample <= SAMPLES; sample++) {
            if (sample > 1) {
                Thread.sleep(1000);
            }
            sb.append("--- main thread sample ").append(sample).append('/').append(SAMPLES)
                    .append(": name=").append(mainThread.getName())
                    .append(" id=").append(mainThread.getId())
                    .append(" state=").append(mainThread.getState())
                    .append(" alive=").append(mainThread.isAlive()).append(" ---\n");
            StackTraceElement[] stack = mainThread.getStackTrace();
            if (stack.length == 0) {
                sb.append("    (empty Java stack - main thread may be parked in native code)\n");
            }
            for (StackTraceElement element : stack) {
                sb.append("    at ").append(element).append("\n");
            }
            sb.append("\n");
        }

        sb.append("--- main Looper queue dump ---\n");
        try {
            StringBuilder dump = new StringBuilder();
            Printer printer = line -> dump.append(line).append("\n");
            Looper.getMainLooper().dump(printer, "");
            sb.append(dump);
        } catch (Throwable e) {
            sb.append("(dump failed: ").append(e).append(")\n");
        }
        sb.append("\n--- other threads ---\n");
        for (Map.Entry<Thread, StackTraceElement[]> entry
                : Thread.getAllStackTraces().entrySet()) {
            Thread thread = entry.getKey();
            if (thread == mainThread || thread == Thread.currentThread()) {
                continue;
            }
            sb.append(thread.getName()).append(" id=").append(thread.getId())
                    .append(" (").append(thread.getState()).append(")\n");
            for (StackTraceElement element : entry.getValue()) {
                sb.append("    at ").append(element).append("\n");
            }
            sb.append("\n");
        }
        return sb.toString();
    }
}
