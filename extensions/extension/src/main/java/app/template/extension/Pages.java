package app.template.extension;

import android.app.Activity;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.view.*;
import android.widget.*;

/** Full settings pages, laid out like Firefox's own: navigation shape and shortcuts. */
final class Pages {
    private final Activity a;
    private final float dp;
    private final boolean night;
    private final int text, soft, accent;
    private final LinearLayout list;

    private Pages(Activity a) {
        this.a = a;
        dp = a.getResources().getDisplayMetrics().density;
        night = Reflect.night(a);
        text = night ? 0xFFE6E1E5 : 0xFF1D1B20;
        soft = night ? 0xFFCAC4D0 : 0xFF49454F;
        accent = Reflect.system(a, night ? "system_accent1_200" : "system_accent1_600", 0xFF7B61FF);
        list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, (int) (8 * dp), 0, (int) (32 * dp));
    }

    static void show(Activity a, String option) {
        if (option.equals("sidebar")) {
            Sidebar.settingsPage(a);
            return;
        }
        Pages p = new Pages(a);
        if (option.equals("shortcuts")) p.shortcuts(); else p.shape();
        Dialog d = new Dialog(a, p.night ? android.R.style.Theme_DeviceDefault_NoActionBar
                : android.R.style.Theme_DeviceDefault_Light_NoActionBar);
        ScrollView scroll = new ScrollView(a);
        scroll.setFitsSystemWindows(true);
        scroll.setBackgroundColor(FirefoxMods.surfaceOf(a));
        scroll.addView(p.list);
        d.setContentView(scroll);
        d.setOnDismissListener(x -> a.finish());
        d.show();
        d.getWindow().setLayout(-1, -1);
    }

    private void title(String name, int size, int color) {
        TextView v = new TextView(a);
        v.setText(name);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setPadding((int) (16 * dp), (int) (16 * dp), 0, (int) (8 * dp));
        list.addView(v);
    }

    private void preview(int kind, int height) {
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-1, (int) (height * dp));
        at.setMargins((int) (16 * dp), (int) (8 * dp), (int) (16 * dp), (int) (8 * dp));
        list.addView(new Mock(a, kind), at);
    }

    private <T extends CompoundButton> T row(T button, String name, String detail) {
        android.text.SpannableString words = new android.text.SpannableString(name + "\n" + detail);
        words.setSpan(new android.text.style.AbsoluteSizeSpan(14, true), name.length(), words.length(), 0);
        words.setSpan(new android.text.style.ForegroundColorSpan(soft), name.length(), words.length(), 0);
        button.setText(words);
        button.setTextSize(16);
        button.setTextColor(text);
        button.setPadding((int) (16 * dp), (int) (12 * dp), (int) (16 * dp), (int) (12 * dp));
        list.addView(button, new LinearLayout.LayoutParams(-1, -2));
        return button;
    }

    private void choices(String key, int usual, int[] values, String[] names, String[] details) {
        SharedPreferences prefs = a.getSharedPreferences("firefox_mods", 0);
        RadioButton[] all = new RadioButton[values.length];
        for (int i = 0; i < values.length; i++) {
            final int value = values[i];
            all[i] = row(new RadioButton(a), names[i], details[i]);
            all[i].setButtonTintList(ColorStateList.valueOf(accent));
            all[i].setChecked(prefs.getInt(key, usual) == value);
            all[i].setOnClickListener(v -> {
                prefs.edit().putInt(key, value).apply();
                for (int n = 0; n < all.length; n++) all[n].setChecked(values[n] == value);
            });
        }
    }

    private void shape() {
        title("Navigation shape", 24, text);
        title("Portrait", 14, accent);
        preview(Mock.PORTRAIT, 340);
        choices("shape", 0, new int[] {0, 2, 3}, new String[] {"Pill", "Soft square", "Default"},
                new String[] {"Fully rounded floating bar", "Gently rounded floating bar",
                        "Firefox's normal bar, in both orientations"});
        title("Landscape", 14, accent);
        preview(Mock.LANDSCAPE, 180);
        choices("landscape", 2, new int[] {0, 1, 2},
                new String[] {"Corner floating pill", "Dual corner pills", "Docked bar"},
                new String[] {"One pill at the bottom right", "One pill in each bottom corner",
                        "Full width at the bottom"});
    }

    private void toggle(SharedPreferences prefs, String key, String name, String detail) {
        Switch s = row(new Switch(a), name, detail);
        int[][] states = {{android.R.attr.state_checked}, {}};
        s.setShowText(false);
        s.setThumbTintList(new ColorStateList(states, new int[] {accent, soft}));
        s.setTrackTintList(new ColorStateList(states, new int[] {accent & 0x66FFFFFF, soft & 0x44FFFFFF}));
        s.setChecked(prefs.getBoolean(key, true));
        s.setOnCheckedChangeListener((v, on) -> prefs.edit().putBoolean(key, on).apply());
    }

    private void shortcuts() {
        SharedPreferences mods = a.getSharedPreferences("firefox_mods", 0);
        title("Shortcuts", 24, text);
        preview(Mock.PORTRAIT, 380);
        toggle(a.getSharedPreferences("fenix_preferences", 0),
                "pref_key_show_top_sites", "Shortcuts", "Show site shortcuts on the home page");
        toggle(mods, "shortcut_labels", "Labels", "Show each site's name under its icon");
        toggle(mods, "shortcut_back", "Icon background", "A circle behind each icon");
    }
}
