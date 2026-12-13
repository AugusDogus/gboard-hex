package local.gboardhex.updater;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.IOException;

public final class SettingsActivity extends Activity implements SharedPreferences.OnSharedPreferenceChangeListener {
    static boolean visible;
    private TextView title, summary, status, version, first, second, permission;
    private View steps;
    private Button check, toggle;
    private boolean busy;

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.updates);
        ScrollView scroll = findViewById(R.id.scroll);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            int margin = Math.max(0, (v.getWidth() - bars.left - bars.right - dp(520)) / 2);
            v.setPadding(bars.left + margin, bars.top, bars.right + margin, bars.bottom);
            return WindowInsets.CONSUMED;
        });
        title = findViewById(R.id.title);
        version = findViewById(R.id.version);
        summary = findViewById(R.id.summary);
        status = findViewById(R.id.status);
        steps = findViewById(R.id.steps);
        first = findViewById(R.id.first);
        second = findViewById(R.id.second);
        permission = findViewById(R.id.permission);
        check = findViewById(R.id.check);
        toggle = findViewById(R.id.toggle);
        check.setOnClickListener(v -> {
            if (!getPackageManager().canRequestPackageInstalls()) {
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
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
        toggle.setOnClickListener(v -> {
            if (UpdateJob.scheduled(this)) UpdateJob.pause(this);
            else UpdateJob.enable(this);
            refresh();
        });
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        UpdateJob.ensureScheduled(this);
        UpdateJob.state(this).registerOnSharedPreferenceChangeListener(this);
        refresh();
    }

    @Override protected void onPause() {
        visible = false;
        UpdateJob.state(this).unregisterOnSharedPreferenceChangeListener(this);
        super.onPause();
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences prefs, String key) { refresh(); }

    private void step(TextView label, boolean current) {
        label.setBackgroundTintList(current ? ColorStateList.valueOf(getColor(R.color.accent)) : null);
        label.setTextColor(getColor(current ? R.color.ink : R.color.detail));
    }

    private void refresh() {
        boolean installed = true;
        String problem = "";
        try {
            String name = Installer.installed(this).versionName;
            version.setText("v" + name.replaceFirst("^([0-9]+[.][0-9]+[.][0-9]+).*", "$1"));
            version.setContentDescription("Installed version " + name);
        } catch (IOException e) {
            version.setText("");
            installed = false;
            problem = e.getMessage();
        }
        boolean allowed = getPackageManager().canRequestPackageInstalls();
        boolean owner = Installer.ownsUpdates(this);
        boolean ready = allowed && owner && installed;
        boolean scheduled = UpdateJob.scheduled(this);
        title.setText(!installed ? "Keyboard unavailable" : !ready ? "Automatic updates"
                : scheduled ? "Updates are on" : "Updates are paused");
        summary.setText(!installed ? problem : !ready
                ? "Keep your keyboard up to date while your phone is idle. Setup takes two steps."
                : scheduled ? "Your phone checks for verified keyboard updates about every six hours on Wi-Fi or mobile data."
                : "You can still check for keyboard updates whenever you like.");
        steps.setVisibility(installed && !ready ? View.VISIBLE : View.GONE);
        first.setText(allowed ? "✓" : "1");
        step(first, !allowed);
        step(second, allowed);
        permission.setText(allowed ? "Permission granted" : "Turn on “Allow from this source”.");
        check.setEnabled(!busy && installed);
        check.setAlpha(check.isEnabled() ? 1f : 0.55f);
        check.setText(busy ? "Checking…" : !allowed ? "Open settings" : owner ? "Check now" : "Finish setup");
        toggle.setVisibility(ready ? View.VISIBLE : View.GONE);
        toggle.setText(scheduled ? "Pause automatic updates" : "Enable automatic updates");
        String message = UpdateJob.state(this).getString("status", "");
        status.setText(message);
        status.setVisibility(message.isEmpty() ? View.GONE : View.VISIBLE);
    }
}
