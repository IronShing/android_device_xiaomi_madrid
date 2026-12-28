/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.madrid.micontrol;

import android.content.Context;
import android.content.SharedPreferences;

/** The switches of the settings screen. */
final class Prefs {
    static final String REAR_CLOCK = "rear_clock";
    static final String REAR_CAMERA = "rear_camera";
    static final String REAR_CAMERA_MIRROR = "rear_camera_mirror";
    static final String REAR_NOTIFICATIONS = "rear_notifications";
    static final String REAR_NOTIFICATION_TEXT = "rear_notification_text";
    static final String REAR_MEDIA = "rear_media";
    static final String REAR_DOUBLE_TAP = "rear_double_tap";
    static final String REAR_COVER_OFF = "rear_cover_off";
    static final String REAR_WAKE_WITH_FRONT = "rear_wake_with_front";
    static final String REAR_CAMERA_BUTTONS = "rear_camera_buttons";

    private Prefs() {}

    static SharedPreferences of(Context context) {
        return context.getApplicationContext().getSharedPreferences("micontrol", Context.MODE_PRIVATE);
    }

    static boolean get(Context context, String key) {
        return of(context).getBoolean(key, defaultOf(key));
    }

    /**
     * Everything on, except showing what a notification says (the back faces other people) and
     * lighting the back with the front (the owner, 2026-12-27: off until a double tap or a photo).
     */
    static boolean defaultOf(String key) {
        return !REAR_NOTIFICATION_TEXT.equals(key) && !REAR_WAKE_WITH_FRONT.equals(key);
    }
}
