package local.gboardhex.updater;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import java.io.IOException;

/** Internal settings page. The host APK assigns the layout resource ID at patch time. */
public final class SettingsActivity extends Activity implements SharedPreferences.OnSharedPreferenceChangeListener {
    static boolean visible;
    private TextView hint, status;
    private Switch automatic;
    private Button check;
    private boolean supported, busy;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        int layout = getResources().getIdentifier("hex_updates", "layout", getPackageName());
        ScrollView page = (ScrollView) getLayoutInflater().inflate(layout, null);
        setContentView(page);
        page.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            int maxWidth = Math.round(520 * getResources().getDisplayMetrics().density);
            int margin = Math.max(0, (getResources().getDisplayMetrics().widthPixels - bars.left - bars.right - maxWidth) / 2);
            v.setPadding(bars.left + margin, bars.top, bars.right + margin, bars.bottom);
            return WindowInsets.CONSUMED;
        });
        page.findViewWithTag("back").setOnClickListener(v -> finish());
        TextView version = page.findViewWithTag("version");
        hint = page.findViewWithTag("hint");
        status = page.findViewWithTag("status");
        automatic = page.findViewWithTag("automatic");
        check = page.findViewWithTag("check");
        if (Build.VERSION.SDK_INT < 34) {
            hint.setText("Built-in updates require Android 14 or newer.");
        } else {
            try {
                String name = Installer.installed(this).versionName;
                version.setText("Version " + name.replaceFirst("^([0-9]+[.][0-9]+[.][0-9]+).*", "$1"));
                version.setContentDescription("Installed version " + name);
                supported = true;
            } catch (IOException e) {
                hint.setText(e.getMessage());
            }
        }
        automatic.setOnClickListener(v -> {
            boolean enable = automatic.isChecked();
            UpdateJob.setAutomatic(this, enable);
            if (enable && !getPackageManager().canRequestPackageInstalls()) requestAccess();
            refresh();
        });
        check.setOnClickListener(v -> {
            if (!getPackageManager().canRequestPackageInstalls()) {
                requestAccess();
                return;
            }
            busy = true;
            refresh();
            UpdateJob.report(this, "Checking GitHub…");
            UpdateJob.WORK.execute(() -> {
                UpdateJob.check(getApplicationContext(), true);
                runOnUiThread(() -> { busy = false; refresh(); });
            });
        });
    }

    private void requestAccess() {
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
        } catch (ActivityNotFoundException e) {
            UpdateJob.report(this, "Open Android settings and allow Gboard Hex to install unknown apps.");
        }
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        if (supported) UpdateJob.reconcile(this);
        UpdateJob.state(this).registerOnSharedPreferenceChangeListener(this);
        refresh();
    }

    @Override protected void onPause() {
        visible = false;
        UpdateJob.state(this).unregisterOnSharedPreferenceChangeListener(this);
        super.onPause();
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences prefs, String key) { refresh(); }

    private void refresh() {
        automatic.setEnabled(supported);
        check.setEnabled(supported && !busy);
        check.setAlpha(check.isEnabled() ? 1f : 0.55f);
        if (!supported) return;
        boolean allowed = getPackageManager().canRequestPackageInstalls();
        boolean enabled = UpdateJob.enabled(this);
        automatic.setChecked(enabled);
        if (!allowed) {
            hint.setText("Turn on “Allow from this source” for this keyboard in Android settings.");
        } else if (enabled) {
            hint.setText("Checks about every six hours while idle. Updates can download over Wi-Fi or mobile data.");
        } else {
            hint.setText("Automatic checks are off. You can still check for updates manually.");
        }
        check.setText(!allowed ? "Allow installs" : busy ? "Checking…" : "Check for updates");
        status.setText(UpdateJob.state(this).getString("status", ""));
    }
}
