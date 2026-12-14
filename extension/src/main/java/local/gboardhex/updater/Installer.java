package local.gboardhex.updater;

import android.app.ActivityManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

final class Installer {
    static final String PACKAGE = "com.google.android.inputmethod.latin.hexengine";
    private static final String CERT = "46c171233e95e62bf403076e09766707b8b14a573fce7f8d66b61de0fce10ddb";
    private static final PackageManager.PackageInfoFlags SIGNING =
            PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES);

    private Installer() {}

    static PackageInfo installed(Context context) throws IOException {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), SIGNING);
            verifySigner(info);
            return info;
        } catch (PackageManager.NameNotFoundException e) {
            throw new UpdateError("Could not verify this keyboard. Reopen settings and try again.", e);
        }
    }

    private static void verifySigner(PackageInfo info) throws IOException {
        if (info == null || !PACKAGE.equals(info.packageName) || info.signingInfo == null) {
            throw new UpdateError("The APK is not a signed Gboard Hex keyboard.");
        }
        Signature[] signers = info.signingInfo.getApkContentsSigners();
        if (signers.length != 1 || !CERT.equals(hex(sha256().digest(signers[0].toByteArray())))) {
            throw new UpdateError("Only official Gboard Hex builds can use this update feed.");
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder();
        for (byte b : bytes) result.append(Integer.toHexString(256 + (b & 255)).substring(1));
        return result.toString();
    }

    static String digest(File apk) throws IOException {
        MessageDigest hash = sha256();
        try (InputStream input = new FileInputStream(apk)) {
            byte[] buffer = new byte[65536];
            for (int n; (n = input.read(buffer)) != -1;) hash.update(buffer, 0, n);
        }
        return hex(hash.digest());
    }

    // Android can keep a dead TextServicesManager binding after package replacement until
    // every editor disconnects. Since Android O this API still lists our own services.
    @SuppressWarnings("deprecation")
    static void checkSpellSessions(Context context) throws UpdateError {
        for (ActivityManager.RunningServiceInfo info :
                context.getSystemService(ActivityManager.class).getRunningServices(Integer.MAX_VALUE)) {
            if (info.clientCount > 0 && PACKAGE.equals(info.service.getPackageName())
                    && "com.android.inputmethod.latin.spellcheck.AndroidSpellCheckerService"
                            .equals(info.service.getClassName())) {
                throw new UpdateError("Spell checking is in use. The keyboard will retry at the next scheduled check.");
            }
        }
    }

    static void submit(Context context, File apk, Release release, boolean manual, String previousPath) throws IOException {
        if (!digest(apk).equals(release.sha)) throw new UpdateError("Download checksum mismatch. Update refused.");
        PackageManager pm = context.getPackageManager();
        PackageInfo info = pm.getPackageArchiveInfo(apk.getPath(), SIGNING);
        verifySigner(info);
        PackageInfo current = installed(context);
        if (!previousPath.equals(current.applicationInfo.sourceDir)) {
            throw new UpdateError("The keyboard changed during the download. Check again.");
        }
        if (info.getLongVersionCode() != release.code || !release.version.equals(info.versionName)
                || current.getLongVersionCode() > release.code) {
            throw new UpdateError("Version mismatch or downgrade. Update refused.");
        }
        PackageInstaller installer = pm.getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(context.getPackageName());
        params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = installer.createSession(params);
        boolean committed = false;
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (OutputStream out = session.openWrite("base.apk", 0, apk.length());
                 InputStream in = new FileInputStream(apk)) {
                in.transferTo(out);
                session.fsync(out);
            }
            Intent callback = new Intent(context, InstallResult.class)
                    .putExtra("manual", manual);
            PendingIntent result = PendingIntent.getBroadcast(context, id, callback,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            if (Thread.currentThread().isInterrupted() || (!manual && (!UpdateJob.enabled(context)
                    || context.getSystemService(android.os.PowerManager.class).isInteractive()))) {
                throw new UpdateError("Update deferred until the phone is idle.");
            }
            if (!manual) checkSpellSessions(context);
            session.commit(result.getIntentSender());
            committed = true;
        } finally {
            if (!committed) installer.abandonSession(id);
        }
    }
}
