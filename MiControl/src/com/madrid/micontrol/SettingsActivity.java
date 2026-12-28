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

/** The switches. Every change takes effect at once. */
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
        toggle(list, Prefs.REAR_NOTIFICATIONS, "Notifications",
                "The newest notifications, by app name.");
        toggle(list, Prefs.REAR_NOTIFICATION_TEXT, "Show notification titles",
                "Off by default: the rear screen faces other people.");
        toggle(list, Prefs.REAR_MEDIA, "Media controls",
                "What is playing, with previous, play/pause and next.");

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

    private void toggle(LinearLayout list, String key, String title, String summary) {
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
    }
}
