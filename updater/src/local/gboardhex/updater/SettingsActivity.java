package local.gboardhex.updater;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.IOException;

public final class SettingsActivity extends Activity implements SharedPreferences.OnSharedPreferenceChangeListener {
    static boolean visible;
    private TextView summary, status, version;
    private Button check, toggle;
    private LinearLayout content;
    private boolean busy;

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private TextView text(String copy, int size) {
        TextView label = new TextView(this);
        label.setTextColor(0xffe3edeb);
        label.setLineSpacing(dp(3), 1);
        label.setText(copy);
        label.setTextSize(size);
        label.setPadding(0, dp(8), 0, dp(8));
        content.addView(label);
        return label;
    }

    private Button button(String copy, View.OnClickListener action) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setTextColor(0xff103837);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xffa8f2dd));
        b.setText(copy);
        b.setOnClickListener(action);
        content.addView(b);
        return b;
    }

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(56), dp(24), dp(40));
        scroll.addView(content);
        setContentView(scroll);
        content.setBackgroundColor(0xff10191b);
        text("Gboard Hex", 31).setTextColor(0xffa8f2dd);
        text("Keyboard updates", 19);
        version = text("", 15);
        summary = text("", 17);
        check = button("Check now", v -> {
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
        toggle = button("", v -> {
            if (UpdateJob.scheduled(this)) UpdateJob.pause(this);
            else UpdateJob.schedule(this);
            refresh();
        });
        toggle.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff254443));
        toggle.setTextColor(0xffa8f2dd);
        status = text("", 15);
        status.setTextColor(0xffb6cac8);
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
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
        try {
            version.setText("Installed  " + Installer.installed(this).versionName);
        } catch (IOException e) {
            version.setText(e.getMessage());
        }
        boolean allowed = getPackageManager().canRequestPackageInstalls();
        boolean owner = Installer.ownsUpdates(this);
        boolean scheduled = UpdateJob.scheduled(this);
        if (!allowed) summary.setText("Allow this app to install verified updates for your keyboard.");
        else if (!owner) summary.setText("Confirm the installation once so Android recognizes this app as the keyboard’s installer. Your data stays in place.");
        else summary.setText(scheduled ? "Automatic updates are on. Checks run about every six hours while idle, on Wi-Fi or mobile data." : "Automatic updates are paused.");
        check.setEnabled(!busy);
        check.setText(!allowed ? "Allow installs" : owner ? "Check now" : "Finish setup");
        toggle.setVisibility(owner && allowed ? View.VISIBLE : View.GONE);
        toggle.setText(scheduled ? "Pause automatic updates" : "Enable automatic updates");
        status.setText(UpdateJob.state(this).getString("status", ""));
    }
}
