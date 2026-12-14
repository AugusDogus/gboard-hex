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
    // Job IDs are shared with Gboard and its bundled libraries.
    private static final int ID = 0x484558;
    private Future<?> work;

    static SharedPreferences state(Context context) {
        return context.getSharedPreferences("gboard_hex_updates", MODE_PRIVATE);
    }

    static void report(Context context, String message) {
        String when = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date());
        state(context).edit().putString("status", message + "\n" + when).apply();
    }

    static boolean optedIn(Context context) {
        return state(context).getBoolean("automatic", false);
    }

    static boolean enabled(Context context) {
        return optedIn(context) && context.getPackageManager().canRequestPackageInstalls()
                && context.getSystemService(JobScheduler.class).getPendingJob(ID) != null;
    }

    static void reconcile(Context context) {
        if (android.os.Build.VERSION.SDK_INT < 34) return;
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (!optedIn(context) || !context.getPackageManager().canRequestPackageInstalls()) {
            if (scheduler.getPendingJob(ID) != null) scheduler.cancel(ID);
            return;
        }
        if (scheduler.getPendingJob(ID) != null) return;
        JobInfo job = new JobInfo.Builder(ID, new ComponentName(context, UpdateJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setRequiresDeviceIdle(true)
                .setRequiresBatteryNotLow(true)
                .setPersisted(true)
                .setPeriodic(TimeUnit.HOURS.toMillis(6))
                .build();
        if (scheduler.schedule(job) != JobScheduler.RESULT_SUCCESS)
            report(context, "Android couldn’t schedule updates. Try enabling them again.");
    }

    static void setAutomatic(Context context, boolean automatic) {
        state(context).edit().putBoolean("automatic", automatic).remove("status").apply();
        reconcile(context);
    }

    static void check(Context context, boolean manual) {
        try {
            if (!manual && !enabled(context)) {
                reconcile(context);
                return;
            }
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
            // An installed APK cannot change in place. Cache the digest by Android's install path
            // to avoid reading the entire keyboard every six hours.
            SharedPreferences prefs = state(context);
            String hash = installed.getPath().equals(prefs.getString("path", null)) ? prefs.getString("sha", null) : null;
            if (hash == null) {
                hash = Installer.digest(installed);
                prefs.edit().putString("path", installed.getPath()).putString("sha", hash).apply();
            }
            if (!latest.shouldInstall(versions, current.getLongVersionCode(), hash)) {
                report(context, hash.equals(latest.sha) ? "Your keyboard is up to date."
                        : "No verified upgrade for this build. Your keyboard is unchanged.");
                return;
            }
            if (!context.getPackageManager().canRequestPackageInstalls()) {
                report(context, "An update is available. Allow installs from Gboard Hex to continue.");
                return;
            }
            if (!manual) Installer.checkSpellSessions(context);
            File apk = new File(context.getCacheDir(), "gboard-hex-update.apk");
            try {
                report(context, "Downloading the keyboard update…");
                github.download(latest, apk);
                if (Thread.currentThread().isInterrupted() || (!manual &&
                        context.getSystemService(PowerManager.class).isInteractive())) {
                    report(context, "Update deferred until the phone is idle.");
                    return;
                }
                report(context, "Verifying and installing the update…");
                Installer.submit(context, apk, latest, manual, current.applicationInfo.sourceDir);
            } finally {
                apk.delete();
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
