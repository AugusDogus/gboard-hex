package local.gboardhex.updater;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

public final class InstallResult extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
            UpdateJob.reconcile(context);
            if (UpdateJob.optedIn(context)) UpdateJob.report(context, "Keyboard updated.");
            return;
        }
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirmation = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class);
            UpdateJob.report(context, "Android needs confirmation. Tap Check for updates to retry.");
            if (confirmation != null && intent.getBooleanExtra("manual", false) && SettingsActivity.visible) {
                context.startActivity(confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } else {
                int id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1);
                if (id >= 0) context.getPackageManager().getPackageInstaller().abandonSession(id);
            }
        } else if (status == PackageInstaller.STATUS_SUCCESS) {
            UpdateJob.reconcile(context);
            UpdateJob.report(context, "Keyboard updated.");
        } else {
            UpdateJob.report(context, "Android didn’t install the update (status " + status + "). Tap Check for updates to retry.");
        }
    }
}
