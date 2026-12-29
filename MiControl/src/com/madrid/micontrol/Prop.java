/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.madrid.micontrol;

import android.os.SystemProperties;
import android.util.Log;

/** System properties, never throwing: a denied write is logged and the setting stays as it was. */
final class Prop {

    static boolean getBool(String key, boolean def) {
        try { return SystemProperties.getBoolean(key, def); }
        catch (Throwable t) { return def; }
    }

    static String get(String key, String def) {
        try { return SystemProperties.get(key, def); }
        catch (Throwable t) { return def; }
    }

    static void set(String key, String val) {
        try { SystemProperties.set(key, val); }
        catch (Throwable t) { Log.e(MiApp.TAG, "Prop.set " + key + "=" + val + " failed", t); }
    }

    private Prop() {}
}
