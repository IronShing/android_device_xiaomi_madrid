/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.madrid.micontrol;

import android.app.Activity;
import android.os.Bundle;
import android.util.TypedValue;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** The switches and the log buttons. Every change takes effect at once. */
public class SettingsActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 20,
                getResources().getDisplayMetrics()));
        list.setPadding(pad, pad, pad, pad);

        header(list, "Rear screen");
        toggle(list, Prefs.REAR_CLOCK, "Clock",
                "Time, date and battery, when the rear screen is on.");
        toggle(list, Prefs.REAR_WAKE_WITH_FRONT, "Turn on with the main screen",
                "Off: the rear screen stays off until a double tap or a photo.");
        toggle(list, Prefs.REAR_CAMERA, "Camera preview",
                "While taking a photo with a back camera, the rear screen shows the viewfinder to the people being photographed. Not for video.");
        toggle(list, Prefs.REAR_CAMERA_MIRROR, "Mirror the preview",
                "Flipped left to right, like a mirror.");
        toggle(list, Prefs.REAR_DOUBLE_TAP, "Double tap to wake and sleep",
                "Double tap the rear screen to turn it on, and again on the clock to turn it off.");
        toggle(list, Prefs.REAR_COVER_OFF, "Cover to turn off",
                "Cover the rear screen for two seconds and it turns off.");
        toggle(list, Prefs.REAR_CAMERA_BUTTONS, "Camera and video buttons",
                "Open the camera or the video camera from the rear screen. On the preview, tap to take the picture.");
        toggle(list, Prefs.REAR_NOTIFICATIONS, "Messages when face down",
                "When the phone lies face down with the rear screen uncovered, a new message lights the rear screen for a few seconds: the app and who it is from. Never while you use the main screen, and never in a pocket or bag. What your lock screen hides stays hidden.");
        Switch full = toggle(list, Prefs.REAR_NOTIFICATION_TEXT, "Show the full message",
                "Off: only the app and the sender. On: the text too.");
        full.setOnCheckedChangeListener((button, on) -> {
            if (on && !Prefs.get(this, Prefs.REAR_NOTIFICATION_TEXT)) {
                new android.app.AlertDialog.Builder(this)
                        .setTitle("Show the full message?")
                        .setMessage("The rear screen faces other people. Anyone near the phone can read your messages there, one-time codes included.")
                        .setPositiveButton("Show", (d, w) -> set(Prefs.REAR_NOTIFICATION_TEXT, true))
                        .setNegativeButton("Cancel", (d, w) -> button.setChecked(false))
                        .setOnCancelListener(d -> button.setChecked(false))
                        .show();
            } else if (!on) {
                set(Prefs.REAR_NOTIFICATION_TEXT, false);
            }
        });
        toggle(list, Prefs.REAR_MEDIA, "Media controls",
                "What is playing, with previous, play/pause and next.");

        header(list, "Logs");
        Switch menu = new Switch(this);
        menu.setText("Capture log in the power menu");
        menu.setTextSize(16);
        menu.setChecked(LogCapture.enabled(this));
        menu.setOnCheckedChangeListener((button, on) -> android.provider.Settings.Secure.putInt(
                getContentResolver(), LogCapture.SETTING_ENABLED, on ? 1 : 0));
        list.addView(menu);
        note(list, "Hold the power button and choose Capture log right after something goes "
                + "wrong. The log is saved in Download/MiControl-logs and stays on the phone "
                + "unless you share it. Logs can contain phone numbers, Wi-Fi names, account "
                + "names and app data: read one before you post it in public.");
        button(list, "Capture log now", () -> {
            LogCapture.captureAsync(this, null);
            android.widget.Toast.makeText(this, "Capturing the log", android.widget.Toast.LENGTH_SHORT).show();
        });
        button(list, "Clear logs", () -> {
            LogCapture.clearAll(this);
            android.widget.Toast.makeText(this, "Logs cleared", android.widget.Toast.LENGTH_SHORT).show();
        });

        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        setContentView(scroll);
    }

    private void header(LinearLayout list, String title) {
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(20);
        t.setPadding(0, 0, 0, 24);
        list.addView(t);
    }

    private void note(LinearLayout list, String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(13);
        t.setAlpha(0.7f);
        t.setPadding(0, 0, 0, 24);
        list.addView(t);
    }

    private void button(LinearLayout list, String title, Runnable action) {
        android.widget.Button b = new android.widget.Button(this);
        b.setText(title);
        b.setAllCaps(false);
        b.setOnClickListener(v -> action.run());
        list.addView(b);
    }

    private void set(String key, boolean on) {
        Prefs.of(this).edit().putBoolean(key, on).apply();
        RearScreen.settingsChanged();
    }

    private Switch toggle(LinearLayout list, String key, String title, String summary) {
        Switch s = new Switch(this);
        s.setText(title);
        s.setTextSize(16);
        s.setChecked(Prefs.get(this, key));
        s.setOnCheckedChangeListener((button, on) -> {
            Prefs.of(this).edit().putBoolean(key, on).apply();
            RearScreen.settingsChanged();
        });
        list.addView(s);
        TextView t = new TextView(this);
        t.setText(summary);
        t.setTextSize(13);
        t.setAlpha(0.7f);
        t.setPadding(0, 0, 0, 36);
        list.addView(t);
        return s;
    }
}
