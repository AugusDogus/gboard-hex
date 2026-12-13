package local.gboardhex.updater;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.os.PowerManager;
import java.io.File;
import java.io.IOException;
import java.text.DateFormat;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.json.JSONException;

public final class UpdateJob extends JobService {
    static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private static final int ID = 42;
    private Future<?> work;

    static SharedPreferences state(Context context) {
        return context.getSharedPreferences("updates", MODE_PRIVATE);
    }

    static void report(Context context, String message) {
        String when = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date());
        state(context).edit().putString("status", message + "\n" + when).apply();
    }

    static boolean scheduled(Context context) {
        return context.getSystemService(JobScheduler.class).getPendingJob(ID) != null;
    }

    // Installer callbacks and activity resume can arrive in either order. Only an explicit pause
    // should keep an approved installer from restoring a missing job.
    static boolean ensureScheduled(Context context) {
        if (state(context).getBoolean("paused", false) || scheduled(context)) return true;
        if (!context.getPackageManager().canRequestPackageInstalls() || !Installer.ownsUpdates(context)) return false;
        JobInfo job = new JobInfo.Builder(ID, new ComponentName(context, UpdateJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setRequiresDeviceIdle(true)
                .setRequiresBatteryNotLow(true)
                .setPersisted(true)
                .setPeriodic(TimeUnit.HOURS.toMillis(6))
                .build();
        if (context.getSystemService(JobScheduler.class).schedule(job) == JobScheduler.RESULT_SUCCESS) return true;
        report(context, "Could not schedule updates. Open this app and try again.");
        return false;
    }

    static void enable(Context context) {
        state(context).edit().putBoolean("paused", false).apply();
        if (ensureScheduled(context)) report(context, "Automatic updates enabled.");
    }

    static void pause(Context context) {
        state(context).edit().putBoolean("paused", true).apply();
        context.getSystemService(JobScheduler.class).cancel(ID);
        report(context, "Automatic updates paused.");
    }

    static void check(Context context, boolean manual) {
        try {
            if (!context.getPackageManager().getPackageInstaller().getMySessions().isEmpty()) {
                report(context, "An installation is already in progress.");
                return;
            }
            PackageInfo current = Installer.installed(context);
            GitHub github = new GitHub();
            List<Release> versions = github.releases();
            Release latest = Release.newest(versions);
            if (latest == null) throw new UpdateError("GitHub has no verified stable release.");
            File installed = new File(current.applicationInfo.sourceDir);
            String hash = Installer.digest(installed);
            boolean initial = !Installer.ownsUpdates(context);
            boolean update = latest.shouldInstall(versions, current.getLongVersionCode(), hash);
            if (!context.getPackageManager().canRequestPackageInstalls()) {
                report(context, "Allow installation from this app to finish setup.");
                return;
            }
            if (initial && !manual) {
                report(context, "Open Gboard Hex Updates to confirm the installer.");
                return;
            }
            if (!update && !initial) {
                report(context, "No newer stable build available.");
                return;
            }
            if (!update && !hash.equals(latest.sha)) {
                report(context, "This build differs from the stable release. Kept the installed keyboard.");
                return;
            }
            File apk = update ? File.createTempFile("keyboard", ".apk", context.getCacheDir()) : installed;
            try {
                if (update) {
                    report(context, "Downloading " + latest.version + "…");
                    github.download(latest, apk);
                }
                if (Thread.currentThread().isInterrupted() || (!manual &&
                        context.getSystemService(PowerManager.class).isInteractive())) {
                    report(context, "Update deferred until the phone is idle.");
                    return;
                }
                report(context, "Verifying and installing " + latest.version + "…");
                Installer.submit(context, apk, latest, manual, current.applicationInfo.sourceDir);
            } finally {
                if (update) apk.delete();
            }
        } catch (UpdateError e) {
            report(context, e.getMessage());
        } catch (IOException e) {
            report(context, "Could not finish the update. Check your connection and available storage, then retry.");
        } catch (JSONException | RuntimeException e) {
            report(context, "Could not process the release. Check GitHub and Android install permissions.");
        }
    }

    @Override public boolean onStartJob(JobParameters params) {
        work = WORK.submit(() -> {
            check(this, false);
            if (!Thread.currentThread().isInterrupted()) jobFinished(params, false);
        });
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        if (work != null) work.cancel(true);
        return true;
    }
}
