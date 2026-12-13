package local.gboardhex.updater;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

public final class InstallResult extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirmation = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class);
            UpdateJob.report(context, "Android needs confirmation. Open this app and tap Check now if the prompt closed.");
            if (confirmation != null && intent.getBooleanExtra("manual", false) && SettingsActivity.visible) {
                context.startActivity(confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } else {
                int id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1);
                if (id >= 0) context.getPackageManager().getPackageInstaller().abandonSession(id);
            }
        } else if (status == PackageInstaller.STATUS_SUCCESS && Installer.ownsUpdates(context)) {
            UpdateJob.report(context, "Installation complete.");
            if (intent.getBooleanExtra("setup", false)) UpdateJob.schedule(context);
        } else if (status == PackageInstaller.STATUS_SUCCESS) {
            UpdateJob.report(context, "Keyboard installed. Android still lists another installer. Retry setup.");
        } else {
            UpdateJob.report(context, "Android did not complete the update (status " + status + "). Tap Check now to retry.");
        }
    }
}
