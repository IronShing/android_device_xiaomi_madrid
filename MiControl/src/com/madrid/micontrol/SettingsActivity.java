/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.madrid.micontrol;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** The settings, in tabs. Every change takes effect at once. */
public class SettingsActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout rear = newPage();
        LinearLayout display = newPage();
        LinearLayout privacy = newPage();

        rearPage(rear);

        section(display, "Interface");
        animationRow(display);
        note(display, "\"Fast\" shortens every transition to three quarters of Android's "
                + "default, which makes the phone feel quicker. This is the same setting as "
                + "Developer options > animation scales: a value set there shows here, and "
                + "choosing one here replaces it.");
        section(display, "Home clock");
        homeClockRows(display);
        section(display, "External display");
        externalDisplayRows(display);

        section(privacy, "Privacy guard");
        privacySection(privacy);
        if (CameraOffline.installed(this)) {
            section(privacy, "Xiaomi camera");
            secureSwitch(privacy, "Keep the Xiaomi camera offline", CameraOffline.KEY, true);
            note(privacy, "Blocks all network access for Xiaomi's camera app and turns off its "
                    + "analytics, push, cloud-config and self-update parts. Photos, video and "
                    + "on-device processing are not affected; cloud filters and downloadable "
                    + "effects stop working.");
        }
        section(privacy, "Screenshots");
        screenshotSection(privacy);
        section(privacy, "VoIP call recording");
        voipRecorderSection(privacy);
        section(privacy, "SMS verification codes");
        otpSmsSection(privacy);

        setContentView(buildTabbedRoot(new String[] {"Rear screen", "Display", "Privacy"},
                new LinearLayout[] {rear, display, privacy}));

        maybeOpenPrivacyEditor(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        maybeOpenPrivacyEditor(intent);
    }

    /** A tap on a Privacy guard notification lands here: open that app's editor. */
    private void maybeOpenPrivacyEditor(Intent intent) {
        if (intent == null || !intent.getBooleanExtra(PrivacyGuard.EXTRA_OPEN_EDITOR, false)) return;
        final String pkg = intent.getStringExtra(PrivacyGuard.EXTRA_PKG);
        if (pkg == null) return;
        intent.removeExtra(PrivacyGuard.EXTRA_OPEN_EDITOR);   // once: not again on rotation
        getWindow().getDecorView().post(() -> showPrivacyAppEditor(pkg, () -> {}));
    }

    private LinearLayout newPage() {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        list.setPadding(pad, pad, pad, pad);
        return list;
    }

    /**
     * A row of tabs on top and one scrolling page per tab below it, one visible at a time.
     * Framework views only.
     */
    private View buildTabbedRoot(final String[] titles, final LinearLayout[] pages) {
        final int n = pages.length;
        final int accent = accentColor();
        final int dim = 0x99888888;

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        // Whatever of the system bars still overlaps the content becomes padding, so the tabs
        // are never under the status bar nor the last rows under the navigation bar.
        column.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars =
                    insets.getInsets(android.view.WindowInsets.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        final FrameLayout host = new FrameLayout(this);
        final ScrollView[] scrolls = new ScrollView[n];
        for (int i = 0; i < n; i++) {
            ScrollView scroll = new ScrollView(this);
            scroll.addView(pages[i]);
            scroll.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
            scrolls[i] = scroll;
            host.addView(scroll, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        }

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        final TextView[] labels = new TextView[n];
        final View[] underlines = new View[n];
        for (int i = 0; i < n; i++) {
            final int index = i;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setPadding(dp(2), dp(12), dp(2), 0);

            TextView t = new TextView(this);
            t.setText(titles[i]);
            t.setAllCaps(true);
            t.setMaxLines(1);
            t.setGravity(Gravity.CENTER);
            // Shrinks a label that does not fit its cell instead of cutting it. The view must
            // fill the cell for that: a label as wide as its text never shrinks.
            t.setAutoSizeTextTypeUniformWithConfiguration(8, 13, 1, TypedValue.COMPLEX_UNIT_SP);
            t.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            labels[i] = t;
            cell.addView(t);

            View underline = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(3));
            lp.topMargin = dp(10);
            underline.setLayoutParams(lp);
            underlines[i] = underline;
            cell.addView(underline);

            cell.setOnClickListener(v -> selectTab(index, scrolls, labels, underlines, accent, dim));
            tabs.addView(cell, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        selectTab(0, scrolls, labels, underlines, accent, dim);

        View divider = new View(this);
        divider.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1));
        divider.setBackgroundColor(0x22888888);

        column.addView(tabs, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        column.addView(divider);
        column.addView(host, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        return column;
    }

    private static void selectTab(int index, ScrollView[] scrolls, TextView[] labels,
            View[] underlines, int accent, int dim) {
        for (int k = 0; k < scrolls.length; k++) {
            boolean on = k == index;
            scrolls[k].setVisibility(on ? View.VISIBLE : View.GONE);
            labels[k].setTextColor(on ? accent : dim);
            labels[k].setTypeface(null, on ? android.graphics.Typeface.BOLD
                    : android.graphics.Typeface.NORMAL);
            underlines[k].setBackgroundColor(on ? accent : 0x00000000);
        }
    }

    /** The rear screen switches and the log buttons. */
    private void rearPage(LinearLayout list) {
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

    // ---------- shared by the Display and Privacy tabs ----------

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }

    /** A header with room above it, for every section after a page's first. */
    private void section(LinearLayout list, String title) {
        if (list.getChildCount() > 0) {
            list.addView(new View(this), new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(16)));
        }
        header(list, title);
    }

    /** The theme's own accent, so it reads in both light and dark. */
    private int accentColor() {
        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.colorAccent, tv, true) && tv.data != 0) {
            return tv.data;
        }
        return 0xFF8AB4F8;
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    /** A title on the left; the caller adds the control on the right. */
    private LinearLayout labelledRow(LinearLayout list, String title) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(8));
        TextView t = new TextView(this);
        t.setTextSize(16);
        t.setText(title);
        row.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        list.addView(row);
        return row;
    }

    private boolean secureOn(String key, boolean def) {
        return Settings.Secure.getInt(getContentResolver(), key, def ? 1 : 0) != 0;
    }

    private Switch secureSwitch(LinearLayout list, String title, final String key, boolean def) {
        LinearLayout row = labelledRow(list, title);
        Switch sw = new Switch(this);
        sw.setChecked(secureOn(key, def));
        sw.setOnCheckedChangeListener((v, on) ->
                Settings.Secure.putInt(getContentResolver(), key, on ? 1 : 0));
        row.addView(sw);
        return sw;
    }

    private abstract static class SimpleSel implements AdapterView.OnItemSelectedListener {
        public void onNothingSelected(AdapterView<?> p) {}
    }

    /** Searchable list of the apps with a launcher icon, minus {@code already} and this app. */
    private void showAppPicker(PackageManager pm, java.util.Set<String> already,
            java.util.function.Consumer<String> onPick) {
        final java.util.List<String> all = new java.util.ArrayList<>();
        final java.util.Map<String, String> byRow = new java.util.HashMap<>();
        for (String pkg : launchablePackages(pm)) {
            if (already.contains(pkg) || pkg.equals(getPackageName())) continue;
            final String row = PrivacyGuard.label(this, pkg) + "\n" + pkg;
            all.add(row);
            byRow.put(row, pkg);
        }
        java.util.Collections.sort(all, String.CASE_INSENSITIVE_ORDER);

        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), 0);
        final EditText search = new EditText(this);
        search.setHint("Search name or package");
        search.setSingleLine(true);
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        box.addView(search);
        final ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_list_item_1, new java.util.ArrayList<>(all));
        final ListView lv = new ListView(this);
        lv.setAdapter(adapter);
        box.addView(lv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(420)));
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            public void onTextChanged(CharSequence c, int a, int b, int d) {}
            public void afterTextChanged(android.text.Editable ed) {
                final String q = ed.toString().trim().toLowerCase(java.util.Locale.ROOT);
                adapter.clear();
                for (String row : all) {
                    if (q.isEmpty() || row.toLowerCase(java.util.Locale.ROOT).contains(q)) adapter.add(row);
                }
                adapter.notifyDataSetChanged();
            }
        });
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Add an app")
                .setView(box)
                .setNegativeButton(android.R.string.cancel, null)
                .show();
        lv.setOnItemClickListener((p, v, pos, id) -> {
            final String pkg = byRow.get(adapter.getItem(pos));
            dlg.dismiss();
            if (pkg != null) onPick.accept(pkg);
        });
    }

    private static java.util.List<String> launchablePackages(PackageManager pm) {
        final java.util.Set<String> out = new java.util.LinkedHashSet<>();
        final Intent probe = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (android.content.pm.ResolveInfo ri : pm.queryIntentActivities(probe, 0)) {
            if (ri.activityInfo != null) out.add(ri.activityInfo.packageName);
        }
        return new java.util.ArrayList<>(out);
    }

    // ---------- Display: animation speed ----------

    /**
     * One control for the three system animation scales (window, transition, animator). They
     * are set together because changing only one leaves the interface visibly inconsistent. A
     * smaller scale is faster; 0 turns animation off.
     */
    private void animationRow(LinearLayout list) {
        final float[] scales = {1.0f, 0.75f, 0.5f, 0.0f};
        final String[] names = {"Default", "Fast", "Faster", "Off (instant)"};

        LinearLayout row = labelledRow(list, "Animation speed");
        Spinner sp = new Spinner(this);
        sp.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names));

        float cur = 1.0f;
        try {
            cur = Settings.Global.getFloat(getContentResolver(),
                    Settings.Global.WINDOW_ANIMATION_SCALE, 1.0f);
        } catch (Exception ignored) { }
        int sel = 0;
        for (int i = 0; i < scales.length; i++) {
            if (Math.abs(scales[i] - cur) < 0.01f) { sel = i; break; }
        }
        // A scale set elsewhere that is none of these shows as Default. The callback a spinner
        // fires when it first appears must then not overwrite it: only a choice does.
        final boolean known = Math.abs(scales[sel] - cur) < 0.01f;
        final int shown = sel;
        sp.setSelection(sel);

        sp.setOnItemSelectedListener(new SimpleSel() {
            private boolean mChosen;
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                if (!known && !mChosen && pos == shown) return;
                mChosen = true;
                final float f = scales[pos];
                try {
                    Settings.Global.putFloat(getContentResolver(),
                            Settings.Global.WINDOW_ANIMATION_SCALE, f);
                    Settings.Global.putFloat(getContentResolver(),
                            Settings.Global.TRANSITION_ANIMATION_SCALE, f);
                    Settings.Global.putFloat(getContentResolver(),
                            Settings.Global.ANIMATOR_DURATION_SCALE, f);
                } catch (Exception e) {
                    android.util.Log.w(MiApp.TAG, "animation scale not written", e);
                }
            }
        });
        row.addView(sp);
    }

    // ---------- Display: home clock ----------

    /** Home zone picker and the status bar / lock screen switches; see HomeClockWidget. */
    private void homeClockRows(LinearLayout list) {
        LinearLayout zoneRow = labelledRow(list, "Home time zone");
        final Button zone = new Button(this);
        zone.setAllCaps(false);
        final Runnable label = () -> {
            java.util.TimeZone tz = HomeClockWidget.homeZone(this);
            zone.setText(tz == null ? "Off" : HomeClockWidget.cityName(tz));
        };
        label.run();
        zone.setOnClickListener(v -> {
            final java.util.List<String> ids = new java.util.ArrayList<>();
            for (String id : java.util.TimeZone.getAvailableIDs()) {
                // Region/City ids only (skips "EST", "Etc/GMT+3", "SystemV/..." and the like).
                if (id.indexOf('/') > 0 && !id.startsWith("Etc/") && !id.startsWith("SystemV/")) {
                    ids.add(id);
                }
            }
            ids.sort((a, b) -> HomeClockWidget.cityName(java.util.TimeZone.getTimeZone(a))
                    .compareToIgnoreCase(HomeClockWidget.cityName(java.util.TimeZone.getTimeZone(b))));
            final String[] names = new String[ids.size() + 1];
            names[0] = "Off";
            final long now = System.currentTimeMillis();
            for (int i = 0; i < ids.size(); i++) {
                java.util.TimeZone tz = java.util.TimeZone.getTimeZone(ids.get(i));
                int mins = tz.getOffset(now) / 60000;
                names[i + 1] = HomeClockWidget.cityName(tz) + String.format(java.util.Locale.ROOT,
                        "  (GMT%s%d:%02d)", mins < 0 ? "-" : "+", Math.abs(mins) / 60,
                        Math.abs(mins) % 60);
            }
            new AlertDialog.Builder(this)
                    .setTitle("Home time zone")
                    .setItems(names, (d, which) -> {
                        Settings.Secure.putString(getContentResolver(), HomeClockWidget.KEY_TZ,
                                which == 0 ? "" : ids.get(which - 1));
                        label.run();
                        HomeClockWidget.updateAll(this);
                    })
                    .show();
        });
        zoneRow.addView(zone);
        secureSwitch(list, "Show in status bar", HomeClockWidget.KEY_STATUS_BAR, true);
        secureSwitch(list, "Show on lock screen", HomeClockWidget.KEY_LOCK_SCREEN, true);
        note(list, "While you travel, shows the time at home under the clock: a small "
                + "\u2302 line in the status bar and on the lock screen, and in the Home clock "
                + "widget. Nothing appears while the phone's time zone matches home. Keep "
                + "Settings > Date & time > Set time zone automatically on.");
    }

    // ---------- Display: external display ----------

    private static final int[] DENSITY_LADDER = {120, 140, 160, 180, 200, 220, 240, 280, 320};

    private void externalDisplayRows(LinearLayout list) {
        LinearLayout row = labelledRow(list, "UI size (dpi at 1080p)");
        Spinner sp = new Spinner(this);
        fillDensity(sp);
        row.addView(sp);
        note(list, "For a monitor or glasses on USB-C. Text looks small or soft on a big monitor? "
                + "That is the UI size, not the signal: Android sizes an external screen by its "
                + "physical pixel density, which makes a 27\" 1080p monitor draw everything at "
                + "about 0.7x. The value here is for a 1080p screen and scales with resolution "
                + "(1440p x1.33, 4K x2), so one choice fits every monitor; it is applied a few "
                + "seconds after a screen connects. A display size set for one monitor in "
                + "Settings is left alone; picking a value here again puts this one back in "
                + "charge. Auto leaves the system's own size.");
    }

    private void fillDensity(Spinner sp) {
        final String cur = Prop.get(ExternalDisplay.PROP_DENSITY, "auto");
        int curV = 0;
        try { if (!"auto".equals(cur)) curV = Integer.parseInt(cur.trim()); } catch (NumberFormatException ignored) { }
        // A stored value that is not on the ladder stays a choice, so opening this page never
        // rewrites the setting.
        final java.util.TreeSet<Integer> set = new java.util.TreeSet<>();
        for (int v : DENSITY_LADDER) set.add(v);
        if (curV > 0) set.add(curV);
        final String[] labels = new String[set.size() + 1];
        final String[] values = new String[set.size() + 1];
        labels[0] = "Auto";
        values[0] = "auto";
        int i = 1;
        int sel = 0;
        for (int v : set) {
            values[i] = Integer.toString(v);
            labels[i] = Integer.toString(v);
            if (v == curV) sel = i;
            i++;
        }
        sp.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, labels));
        sp.setSelection(sel, false);
        sp.setOnItemSelectedListener(new SimpleSel() {
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                final String want = values[pos];
                // Also true for the callback a spinner fires when it first appears.
                if (want.equals(Prop.get(ExternalDisplay.PROP_DENSITY, "auto"))) return;
                Prop.set(ExternalDisplay.PROP_DENSITY, want);
                final int forced = ExternalDisplay.applyDensity(SettingsActivity.this, true);
                if (forced > 0) toast(forced + " dpi on the connected screen");
                else if ("auto".equals(want)) toast("Auto: the system's own size");
                else toast("Saved: applies when a screen is connected");
            }
        });
    }

    // ---------- Privacy: guard (per-app camera, microphone, location..., unseen by the app) ----------

    private Button mManageGuarded;

    private void privacySection(LinearLayout list) {
        LinearLayout row = labelledRow(list, "Privacy guard");
        final Switch master = new Switch(this);
        master.setChecked(PrivacyGuard.enabled());
        master.setOnCheckedChangeListener((v, on) -> PrivacyGuard.setEnabled(getApplicationContext(), on));
        row.addView(master);
        note(list, "Blocks camera, microphone, location, contacts, photos & videos, audio & music, "
                + "files or nearby devices for the apps below WITHOUT taking the permission away, so "
                + "the app never notices: it keeps thinking it has access, the mic records silence, "
                + "the camera is \"unavailable\", location never fixes, and contacts/media/files "
                + "come back empty. No green privacy dot for camera/mic.\n\n"
                + "Camera/mic attempts still notify with \"Allow for 10 min\" for the times you want "
                + "it (a video call, a bank's ID check); the others are blocked quietly. Rules "
                + "survive reboots and app updates; also on the Privacy guard Quick Settings tile.");

        LinearLayout autoRow = labelledRow(list, "Auto-guard newly installed apps");
        final Switch auto = new Switch(this);
        auto.setChecked(PrivacyGuard.autoEnabled());
        auto.setOnCheckedChangeListener((v, on) -> {
            PrivacyGuard.setAutoEnabled(getApplicationContext(), on);
            if (on && !PrivacyGuard.enabled()) master.setChecked(true);
        });
        autoRow.addView(auto);
        note(list, "When on, every app you install from now on is added here with everything "
                + "blocked, so a new app gets nothing until you tick what it may use below.");

        LinearLayout callRow = labelledRow(list, "Calls just work");
        final Switch calls = new Switch(this);
        calls.setChecked(PrivacyGuard.callAware());
        calls.setOnCheckedChangeListener((v, on) -> PrivacyGuard.setCallAware(getApplicationContext(), on));
        callRow.addView(calls);
        note(list, "A guarded app that is in a call (its call notification, phone-call service or "
                + "call-audio recorder is up) gets the mic without asking; on a video call the "
                + "camera too. Never location. Both are guarded again the moment the call ends. "
                + "A mic grab that isn't a call still asks. Per app: \u201cAsk even during calls\u201d "
                + "in its editor.");

        LinearLayout backoffRow = labelledRow(list, "Back off repeated alerts");
        final Switch backoff = new Switch(this);
        backoff.setChecked(PrivacyGuard.backoff());
        backoff.setOnCheckedChangeListener((v, on) -> PrivacyGuard.setBackoff(getApplicationContext(), on));
        backoffRow.addView(backoff);
        note(list, "An app you keep ignoring (one polling the mic and location in the "
                + "background, say) is alerted 5\u00d7 less often each time: 1 min, 5, 25, ~2 h, "
                + "then every 6 h. Answering an alert or opening the app resets it.");

        mManageGuarded = new Button(this);
        mManageGuarded.setAllCaps(false);
        mManageGuarded.setOnClickListener(v -> showGuardedAppsManager(master));
        list.addView(mManageGuarded);
        refreshManageButton();
    }

    private void refreshManageButton() {
        if (mManageGuarded == null) return;
        final int n = PrivacyGuard.rules(this).size();
        mManageGuarded.setText(n == 0 ? "Manage guarded apps\u2026"
                : "Manage guarded apps (" + n + ")\u2026");
    }

    /** The guarded apps as a searchable list; tap one to edit what is blocked for it. */
    private void showGuardedAppsManager(final Switch master) {
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), 0);

        final EditText search = new EditText(this);
        search.setHint("Search guarded apps");
        search.setSingleLine(true);
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        box.addView(search);

        final java.util.List<String> rows = new java.util.ArrayList<>();
        final java.util.Map<String, String> pkgByRow = new java.util.HashMap<>();
        final ArrayAdapter<String> adapter = new ArrayAdapter<String>(this,
                android.R.layout.simple_list_item_2, android.R.id.text1,
                new java.util.ArrayList<String>()) {
            @Override public View getView(int position, View convertView, android.view.ViewGroup parent) {
                final View v = super.getView(position, convertView, parent);
                final String pkg = pkgByRow.get(getItem(position));
                ((TextView) v.findViewById(android.R.id.text1)).setText(
                        PrivacyGuard.label(SettingsActivity.this, pkg)
                        + (PrivacyGuard.installed(SettingsActivity.this, pkg) ? "" : "  (not installed)"));
                ((TextView) v.findViewById(android.R.id.text2)).setText(blockedSummary(pkg));
                return v;
            }
        };
        final ListView lv = new ListView(this);
        lv.setAdapter(adapter);
        box.addView(lv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(420)));

        final TextView empty = new TextView(this);
        empty.setPadding(0, dp(12), 0, dp(12));
        empty.setTextColor(0xFF888888);
        box.addView(empty);

        final Runnable reload = () -> {
            rows.clear();
            pkgByRow.clear();
            final java.util.List<java.util.Map.Entry<String, Integer>> sorted =
                    new java.util.ArrayList<>(PrivacyGuard.rules(this).entrySet());
            java.util.Collections.sort(sorted, (a, b) -> String.CASE_INSENSITIVE_ORDER.compare(
                    PrivacyGuard.label(this, a.getKey()), PrivacyGuard.label(this, b.getKey())));
            for (java.util.Map.Entry<String, Integer> e : sorted) {
                String key = PrivacyGuard.label(this, e.getKey()) + "\n" + e.getKey();
                // "Always block" is otherwise invisible here, and "it never asks" then looks
                // like the guard not working.
                final int quiet = PrivacyGuard.mutedMask(this, e.getKey()) & e.getValue();
                if (quiet != 0) key += "\n\uD83D\uDD07 never asks: " + PrivacyGuard.permWords(quiet);
                rows.add(key);
                pkgByRow.put(key, e.getKey());
            }
            empty.setText(rows.isEmpty()
                    ? "No apps guarded yet. Use \u201cAdd app\u2026\u201d below." : "");
            applyPrivacyFilter(search, rows, adapter);
            refreshManageButton();
        };
        reload.run();

        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            public void onTextChanged(CharSequence c, int a, int b, int d) {}
            public void afterTextChanged(android.text.Editable ed) {
                applyPrivacyFilter(search, rows, adapter);
            }
        });

        lv.setOnItemClickListener((p, v, pos, id) -> {
            final String pkg = pkgByRow.get(adapter.getItem(pos));
            if (pkg != null) showPrivacyAppEditor(pkg, reload);
        });

        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Guarded apps")
                .setView(box)
                .setPositiveButton("Add app\u2026", null)   // handler set below, so the dialog stays open
                .setNegativeButton("Close", null)
                .show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v ->
                showAppPicker(getPackageManager(), PrivacyGuard.rules(this).keySet(), pkg -> {
                    PrivacyGuard.setMask(getApplicationContext(), pkg,
                            PrivacyGuard.requestedMask(getApplicationContext(), pkg));
                    if (master != null && !PrivacyGuard.enabled()) master.setChecked(true);
                    reload.run();
                    showPrivacyAppEditor(pkg, reload);
                }));
    }

    private void applyPrivacyFilter(EditText search, java.util.List<String> rows,
            ArrayAdapter<String> adapter) {
        final String q = search.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
        adapter.setNotifyOnChange(false);
        adapter.clear();
        for (String row : rows) {
            if (q.isEmpty() || row.toLowerCase(java.util.Locale.ROOT).contains(q)) adapter.add(row);
        }
        adapter.notifyDataSetChanged();
    }

    private String blockedSummary(String pkg) {
        final int mask = PrivacyGuard.maskOf(this, pkg);
        if (mask == 0) return "Nothing blocked";
        final String suffix = PrivacyGuard.anyAllowed(this, pkg) ? "  \u2014 some temporarily allowed" : "";
        if (mask == PrivacyGuard.ALL) return "Everything blocked" + suffix;
        final StringBuilder sb = new StringBuilder();
        for (int i = 0; i < PrivacyGuard.BITS.length; i++) {
            if ((mask & PrivacyGuard.BITS[i]) != 0) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(PrivacyGuard.BIT_NAMES[i]);
            }
        }
        return sb.toString() + suffix;
    }

    /** One app: what is blocked, what never asks, what is allowed for now, its screen rules. */
    private void showPrivacyAppEditor(final String pkg, final Runnable onChange) {
        final ScrollView sv = new ScrollView(this);
        final LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(dp(16), dp(8), dp(16), dp(8));
        sv.addView(block);

        final boolean installed = PrivacyGuard.installed(this, pkg);
        final TextView sub = new TextView(this);
        sub.setTextSize(12);
        sub.setTextColor(0xFF888888);
        sub.setText(pkg + (installed ? "" : "  (not installed)"));
        block.addView(sub);

        int shown = 0;
        for (int i = 0; i < PrivacyGuard.BITS.length; i++) {
            final int bit = PrivacyGuard.BITS[i];
            final String bname = PrivacyGuard.BIT_NAMES[i];
            // Only what the app asks for (an installed app); everything for a rule whose app is
            // not installed, and always anything already blocked.
            if (installed && (PrivacyGuard.maskOf(this, pkg) & bit) == 0
                    && !PrivacyGuard.appRequestsBit(this, pkg, bit)) {
                continue;
            }
            shown++;
            final CheckBox cb = new CheckBox(this);
            final boolean guarded = (PrivacyGuard.maskOf(this, pkg) & bit) != 0;
            final boolean quiet = guarded && PrivacyGuard.muted(this, pkg, bit);
            String text = quiet ? bname + "  \u2014 always block, never asks" : bname;
            // Android's own "Select photos" limit: the framework lets the photos the user chose
            // through the guard, so say so.
            if (guarded && bit == PrivacyGuard.MEDIA_VISUAL && PrivacyGuard.partialPhotoAccess(this, pkg)) {
                text += "  \u2014 Android \u201cselect photos\u201d is on: the chosen photos pass";
            }
            cb.setText(text);
            cb.setChecked(guarded);
            cb.setOnCheckedChangeListener((v, on) -> {
                final int cur = PrivacyGuard.maskOf(this, pkg);
                PrivacyGuard.setMask(getApplicationContext(), pkg, on ? (cur | bit) : (cur & ~bit));
                if (onChange != null) onChange.run();
            });
            // Long press on a blocked item: allow just it for a few minutes, or switch its own
            // "Always block" without touching the app's other permissions.
            cb.setOnLongClickListener(v -> {
                if ((PrivacyGuard.maskOf(this, pkg) & bit) == 0) return false;
                final long[] ch = PrivacyGuard.ALLOW_CHOICES_MS;
                final boolean m = PrivacyGuard.muted(this, pkg, bit);
                final String[] labels = new String[ch.length + 1];
                for (int k = 0; k < ch.length; k++) labels[k] = "Allow for " + (ch[k] / 60000) + " minutes";
                labels[ch.length] = m ? "Ask again (stop Always block)" : "Always block: never ask for it";
                new AlertDialog.Builder(this)
                        .setTitle(bname)
                        .setItems(labels, (d, which) -> {
                            if (which < ch.length) {
                                PrivacyGuard.allowFor(getApplicationContext(), pkg, bit, ch[which]);
                            } else {
                                PrivacyGuard.setMuted(getApplicationContext(), pkg, bit, !m);
                                cb.setText(!m ? bname + "  \u2014 always block, never asks" : bname);
                            }
                            if (onChange != null) onChange.run();
                        })
                        .show();
                return true;
            });
            block.addView(cb);
        }
        final TextView hint = new TextView(this);
        hint.setTextColor(0xFF888888);
        if (installed && shown == 0) {
            hint.setTextSize(12);
            hint.setText("This app requests none of the guardable permissions.");
        } else {
            hint.setTextSize(11);
            hint.setText("Long-press a blocked item to allow just it for 5 / 10 min.");
        }
        block.addView(hint);

        final CheckBox mute = new CheckBox(this);
        mute.setText("Always block everything: no \u201cblocked\u201d alerts for this app (long-press an item for just one)");
        mute.setChecked(PrivacyGuard.muted(this, pkg));
        mute.setOnCheckedChangeListener((v, on) ->
                PrivacyGuard.setMuted(getApplicationContext(), pkg, on));
        block.addView(mute);

        // Only meaningful when the microphone or camera is guarded for this app.
        if ((PrivacyGuard.maskOf(this, pkg) & (PrivacyGuard.MIC | PrivacyGuard.CAMERA)) != 0
                && PrivacyGuard.callAware()) {
            final CheckBox callAsk = new CheckBox(this);
            callAsk.setText("Ask even during calls (no automatic mic / camera)");
            callAsk.setChecked(PrivacyGuard.callAsk(this, pkg));
            callAsk.setOnCheckedChangeListener((v, on) ->
                    PrivacyGuard.setCallAsk(getApplicationContext(), pkg, on));
            block.addView(callAsk);
        }

        // Only meaningful when the microphone or location is guarded for this app.
        if ((PrivacyGuard.maskOf(this, pkg) & PrivacyGuard.AA_EXEMPT) != 0) {
            final CheckBox aa = new CheckBox(this);
            aa.setText("Allow mic & location while Android Auto is connected");
            aa.setChecked(PrivacyGuard.aaAllowed(this, pkg));
            aa.setOnCheckedChangeListener((v, on) ->
                    PrivacyGuard.setAaAllowed(getApplicationContext(), pkg, on));
            block.addView(aa);
        }

        // What is allowed for now.
        for (int i = 0; i < PrivacyGuard.BITS.length; i++) {
            final int bit = PrivacyGuard.BITS[i];
            final long until = PrivacyGuard.allowedUntil(this, pkg, bit);
            if (until == 0) continue;
            final TextView tmp = new TextView(this);
            tmp.setTextSize(12);
            tmp.setTextColor(accentColor());
            tmp.setText(PrivacyGuard.BIT_NAMES[i] + " allowed until "
                    + android.text.format.DateFormat.getTimeFormat(this)
                            .format(new java.util.Date(until)) + " \u2014 tap to guard now");
            tmp.setOnClickListener(v -> {
                PrivacyGuard.revokeAllow(getApplicationContext(), pkg, bit);
                tmp.setVisibility(View.GONE);
                if (onChange != null) onChange.run();
            });
            block.addView(tmp);
        }

        // Screen rules, learnt from the prompt shown over the app.
        for (Object[] r : PrivacyGuard.autoRules(this, pkg)) {
            final String cls = (String) r[0];
            final int bit = (Integer) r[1];
            final long ms = (Long) r[2];
            final String screen = PrivacyGuard.screenLabel(this, pkg, cls);
            final TextView rule = new TextView(this);
            rule.setTextSize(12);
            rule.setTextColor(accentColor());
            rule.setText(ms == PrivacyGuard.SCREEN_BLOCK
                    ? "Always block " + PrivacyGuard.permWord(bit) + " on the " + screen
                            + " screen, quietly \u2014 tap to forget"
                    : ms == PrivacyGuard.SCREEN_TOUCH
                    ? "Allow " + PrivacyGuard.permWord(bit) + " on the " + screen
                            + " screen only while touching it \u2014 tap to forget"
                    : "Always allow " + PrivacyGuard.permWord(bit) + " on the " + screen
                            + " screen for " + (ms / 60000) + " min \u2014 tap to forget");
            rule.setOnClickListener(v -> {
                PrivacyGuard.setAutoAllow(getApplicationContext(), pkg, cls, bit, 0);
                rule.setVisibility(View.GONE);
                if (onChange != null) onChange.run();
            });
            block.addView(rule);
        }

        new AlertDialog.Builder(this)
                .setTitle(PrivacyGuard.label(this, pkg))
                .setView(sv)
                .setPositiveButton("Done", (d, w) -> { if (onChange != null) onChange.run(); })
                .setNeutralButton("Remove", (d, w) -> {
                    PrivacyGuard.setMask(getApplicationContext(), pkg, 0);
                    if (onChange != null) onChange.run();
                })
                .show();
    }

    // ---------- Privacy: screenshots of apps that forbid them ----------

    private LinearLayout mScreenshotList;

    private void screenshotSection(LinearLayout list) {
        // Read by SystemUI when a screenshot is taken.
        secureSwitch(list, "Copy every screenshot to the clipboard", "rm_screenshot_autocopy", true);
        note(list, "The screenshot is saved as usual and also put on the clipboard the moment it "
                + "is taken, so it can be pasted right away (the keyboard offers it as a paste "
                + "chip). The preview's Copy chip still works with this off.");

        note(list, "Apps listed here cannot block screenshots or screen recording: the system "
                + "ignores their \u201csecure window\u201d flag. Only these apps \u2014 everything "
                + "else (banking, payments, work profile) stays protected. The app is not told; it "
                + "still believes the flag is set. Takes effect immediately, survives reboots.");
        mScreenshotList = new LinearLayout(this);
        mScreenshotList.setOrientation(LinearLayout.VERTICAL);
        list.addView(mScreenshotList);
        rebuildScreenshotList();

        button(list, "Add app\u2026", () -> showAppPicker(getPackageManager(),
                ScreenshotAllow.list(this), pkg -> {
                    ScreenshotAllow.add(getApplicationContext(), pkg);
                    rebuildScreenshotList();
                }));
    }

    private void rebuildScreenshotList() {
        final LinearLayout list = mScreenshotList;
        list.removeAllViews();
        final java.util.List<String> pkgs = new java.util.ArrayList<>(ScreenshotAllow.list(this));
        if (pkgs.isEmpty()) {
            note(list, "No apps yet.");
            return;
        }
        java.util.Collections.sort(pkgs, (a, b) -> String.CASE_INSENSITIVE_ORDER.compare(
                PrivacyGuard.label(this, a), PrivacyGuard.label(this, b)));
        for (String pkg : pkgs) {
            final LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(4), 0, dp(4));
            final TextView name = new TextView(this);
            name.setTextSize(15);
            name.setText(PrivacyGuard.label(this, pkg)
                    + (PrivacyGuard.installed(this, pkg) ? "" : "  (not installed)"));
            row.addView(name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            final Button remove = new Button(this, null, android.R.attr.borderlessButtonStyle);
            remove.setText("Remove");
            remove.setTextColor(accentColor());
            remove.setOnClickListener(v -> {
                ScreenshotAllow.remove(getApplicationContext(), pkg);
                rebuildScreenshotList();
            });
            row.addView(remove);
            list.addView(row);
        }
    }

    // ---------- Privacy: VoIP call recording ----------
    // The recorder is a separate app (it needs its own uid for the audio policy that captures
    // call audio). Its switches are Settings.Secure keys it observes; the switches, the consent
    // text and its runtime permissions are here, since it has no launcher icon to prompt from.

    private static final String VOIPREC_PKG = "com.madrid.voiprecorder";
    private static final String VOIPREC_ENABLED = "rm_voiprec_enabled";
    private static final String VOIPREC_MODE = "rm_voiprec_mode";     // 0 listed only, 1 ask, 2 all
    private static final String VOIPREC_ALLOW = "rm_voiprec_allow";   // comma-separated packages
    private static final String VOIPREC_DENY = "rm_voiprec_deny";

    private LinearLayout mVoipRecordList, mVoipIgnoreList;

    private void voipRecorderSection(LinearLayout list) {
        if (!PrivacyGuard.installed(this, VOIPREC_PKG)) {
            note(list, "The VoIP call recorder is not installed in this build.");
            return;
        }
        LinearLayout row = labelledRow(list, "Auto-record VoIP calls");
        final Switch master = new Switch(this);
        master.setChecked(secureOn(VOIPREC_ENABLED, false));
        master.setOnCheckedChangeListener((v, on) -> {
            if (!on) {
                Settings.Secure.putInt(getContentResolver(), VOIPREC_ENABLED, 0);
                return;
            }
            new AlertDialog.Builder(this)
                    .setTitle("Recording calls")
                    .setMessage("Records both sides of VoIP calls from WhatsApp (and, optionally, "
                            + "other calling apps) and saves them as WAV files in the "
                            + "CallRecordings folder.\n\nRecording a call may require the consent "
                            + "of everyone on the call. Laws differ by country and some places "
                            + "require all parties to agree. You are responsible for using this "
                            + "legally and for informing the other party. A notification is shown "
                            + "while a call is being recorded.\n\nOnly your mic (uplink) and the "
                            + "other party (downlink) are captured; nothing leaves the phone.\n\n"
                            + "If the other party cannot be heard during a call while this is on, "
                            + "turn it off: recording taps the call's audio path.")
                    .setPositiveButton("I understand", (d, w) -> {
                        grantVoipRecorderPerms();
                        Settings.Secure.putInt(getContentResolver(), VOIPREC_ENABLED, 1);
                        toast("Auto-recording enabled");
                    })
                    .setNegativeButton(android.R.string.cancel, (d, w) -> master.setChecked(false))
                    .setOnCancelListener(d -> master.setChecked(false))
                    .show();
        });
        row.addView(master);

        // Per app: a record list, an ignore list, and what to do with everything else.
        row = labelledRow(list, "Apps not on either list");
        final Spinner mode = new Spinner(this);
        mode.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[] {"Don't record", "Ask me on their first call", "Record"}));
        mode.setSelection(Math.max(0, Math.min(2,
                Settings.Secure.getInt(getContentResolver(), VOIPREC_MODE, 1))));
        mode.setOnItemSelectedListener(new SimpleSel() {
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                Settings.Secure.putInt(getContentResolver(), VOIPREC_MODE, pos);
            }
        });
        row.addView(mode);

        mVoipRecordList = new LinearLayout(this);
        mVoipRecordList.setOrientation(LinearLayout.VERTICAL);
        mVoipIgnoreList = new LinearLayout(this);
        mVoipIgnoreList.setOrientation(LinearLayout.VERTICAL);
        voipListTitle(list, "Always record");
        list.addView(mVoipRecordList);
        list.addView(voipAddButton("Add app to record\u2026", VOIPREC_ALLOW, true));
        voipListTitle(list, "Never record");
        list.addView(mVoipIgnoreList);
        list.addView(voipAddButton("Add app to ignore\u2026", VOIPREC_DENY, false));
        rebuildVoipLists();

        button(list, "Recordings\u2026", () -> {
            try {
                startActivity(new Intent().setClassName(VOIPREC_PKG,
                        VOIPREC_PKG + ".RecordingsActivity"));
            } catch (Exception e) {
                toast("Cannot open the recordings browser: " + e.getMessage());
            }
        });
        note(list, "Off until you turn it on. Nothing runs while idle: a call is detected from "
                + "the app opening the microphone in communication mode, recorded from the "
                + "system's audio mixer (both sides, no speakerphone needed) and saved to "
                + "/sdcard/CallRecordings as \u201cApp - Contact (date).wav\u201d; the contact "
                + "comes from the app's own call notification. With \u201cAsk me\u201d, the first "
                + "call from an app not on either list is not recorded; a notification offers "
                + "Always / This call / Never. Tap a recording to play it, long-press to delete; "
                + "the browser has a 15 s test recording. Calls over the mobile network (SIM) "
                + "are not recorded.");
    }

    private void voipListTitle(LinearLayout list, String title) {
        TextView t = new TextView(this);
        t.setTextSize(14);
        t.setText(title);
        t.setPadding(0, dp(8), 0, 0);
        list.addView(t);
    }

    private Button voipAddButton(String title, final String key, final boolean record) {
        Button b = new Button(this, null, android.R.attr.borderlessButtonStyle);
        b.setText(title);
        b.setTextColor(accentColor());
        b.setOnClickListener(v -> showAppPicker(getPackageManager(), voipList(key), pkg -> {
            voipDecide(pkg, record);
            rebuildVoipLists();
        }));
        return b;
    }

    /** Comma-separated Secure package list; the record list defaults to WhatsApp, as in the recorder. */
    private java.util.Set<String> voipList(String key) {
        String v = Settings.Secure.getString(getContentResolver(), key);
        if (v == null) v = VOIPREC_ALLOW.equals(key) ? "com.whatsapp,com.whatsapp.w4b" : "";
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        for (String p : v.split(",")) {
            p = p.trim();
            if (!p.isEmpty()) out.add(p);
        }
        return out;
    }

    private void voipStore(String key, java.util.Set<String> set) {
        Settings.Secure.putString(getContentResolver(), key, String.join(",", set));
    }

    /** Put pkg on the record list (record=true) or the ignore list, removing it from the other. */
    private void voipDecide(String pkg, boolean record) {
        java.util.Set<String> a = voipList(VOIPREC_ALLOW), d = voipList(VOIPREC_DENY);
        if (record) { a.add(pkg); d.remove(pkg); } else { d.add(pkg); a.remove(pkg); }
        voipStore(VOIPREC_ALLOW, a);
        voipStore(VOIPREC_DENY, d);
    }

    private void rebuildVoipLists() {
        rebuildVoipList(mVoipRecordList, VOIPREC_ALLOW, "No apps \u2014 nothing is recorded automatically.");
        rebuildVoipList(mVoipIgnoreList, VOIPREC_DENY, "No apps.");
    }

    private void rebuildVoipList(LinearLayout list, final String key, String emptyText) {
        if (list == null) return;
        list.removeAllViews();
        final java.util.List<String> pkgs = new java.util.ArrayList<>(voipList(key));
        if (pkgs.isEmpty()) {
            note(list, emptyText);
            return;
        }
        java.util.Collections.sort(pkgs, (a, b) -> String.CASE_INSENSITIVE_ORDER.compare(
                PrivacyGuard.label(this, a), PrivacyGuard.label(this, b)));
        for (String pkg : pkgs) {
            final LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(8), dp(2), 0, dp(2));
            final TextView name = new TextView(this);
            name.setTextSize(15);
            name.setText(PrivacyGuard.label(this, pkg)
                    + (PrivacyGuard.installed(this, pkg) ? "" : "  (not installed)"));
            row.addView(name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            final Button remove = new Button(this, null, android.R.attr.borderlessButtonStyle);
            remove.setText("Remove");
            remove.setTextColor(accentColor());
            remove.setOnClickListener(v -> {
                java.util.Set<String> set = voipList(key);
                set.remove(pkg);
                voipStore(key, set);
                rebuildVoipLists();
            });
            row.addView(remove);
            list.addView(row);
        }
    }

    /** The recorder's two runtime permissions: nobody else would ever prompt for them. */
    private void grantVoipRecorderPerms() {
        final PackageManager pm = getPackageManager();
        for (String perm : new String[] {android.Manifest.permission.RECORD_AUDIO,
                android.Manifest.permission.POST_NOTIFICATIONS}) {
            try {
                pm.grantRuntimePermission(VOIPREC_PKG, perm, android.os.Process.myUserHandle());
            } catch (Throwable t) {
                android.util.Log.w(MiApp.TAG, "grant " + perm + " to the recorder failed", t);
            }
        }
    }

    // ---------- Privacy: verification codes in SMS ----------

    private void otpSmsSection(LinearLayout list) {
        LinearLayout row = labelledRow(list, "Detect verification codes in SMS");
        final Switch master = new Switch(this);
        master.setChecked(secureOn(OtpSms.SETTING_ENABLED, true));
        row.addView(master);

        final LinearLayout autoRow = labelledRow(list,
                "Auto-copy the code to the clipboard (keyboard suggests it as the paste value)");
        final Switch auto = new Switch(this);
        auto.setChecked(secureOn(OtpSms.SETTING_AUTOCOPY, true));
        auto.setOnCheckedChangeListener((v, on) ->
                Settings.Secure.putInt(getContentResolver(), OtpSms.SETTING_AUTOCOPY, on ? 1 : 0));
        autoRow.addView(auto);

        final LinearLayout notifyRow = labelledRow(list, "Also show a Mi Control \"Copy code\" notification");
        final Switch notify = new Switch(this);
        notify.setChecked(secureOn(OtpSms.SETTING_NOTIFY, false));
        notify.setOnCheckedChangeListener((v, on) ->
                Settings.Secure.putInt(getContentResolver(), OtpSms.SETTING_NOTIFY, on ? 1 : 0));
        notifyRow.addView(notify);

        // The two below mean nothing with detection off: grey them out.
        final Runnable sync = () -> {
            boolean on = master.isChecked();
            auto.setEnabled(on);
            autoRow.setAlpha(on ? 1f : 0.4f);
            notify.setEnabled(on);
            notifyRow.setAlpha(on ? 1f : 0.4f);
        };
        sync.run();
        master.setOnCheckedChangeListener((v, on) -> {
            Settings.Secure.putInt(getContentResolver(), OtpSms.SETTING_ENABLED, on ? 1 : 0);
            sync.run();
        });

        note(list, "The Messages notification already offers a one-tap \"Copy code\" for texts "
                + "with a verification code, and the keyboard offers whatever was copied as a "
                + "paste chip. With detection on, Auto-copy puts the code on the clipboard the "
                + "moment it arrives so you just paste; the extra Mi Control notification is off by "
                + "default so you are not prompted twice. Codes are matched on the phone; nothing "
                + "is uploaded. Codes are copied rather than typed into the field for you.");
    }
}
