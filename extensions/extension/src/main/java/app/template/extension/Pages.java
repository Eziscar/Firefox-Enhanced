package app.template.extension;

import android.app.Activity;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

/** Full settings pages: navigation bar shape, and the sidebar. */
final class Pages {
    private final Activity a;
    private final float dp;
    private final boolean night;
    private final int text, soft, card, accent;
    private final float corner;
    private final LinearLayout list;

    private Pages(Activity a) {
        this.a = a;
        dp = a.getResources().getDisplayMetrics().density;
        night = Reflect.night(a);
        text = night ? 0xFFE6E1E5 : 0xFF1D1B20;
        soft = night ? 0xFFCAC4D0 : 0xFF49454F;
        card = Cards.color(a);
        accent = Reflect.system(a, night ? "system_accent1_200" : "system_accent1_600", 0xFF7B61FF);
        corner = a.getSharedPreferences("firefox_mods", 0).getInt("corners", 24) * dp;
        list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding((int) (16 * dp), (int) (16 * dp), (int) (16 * dp), (int) (32 * dp));
    }

    static void show(Activity a, String option) {
        Pages p = new Pages(a);
        if (option.equals("sidebar")) p.sidebar(); else p.shape();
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
        v.setPadding((int) (8 * dp), (int) (16 * dp), 0, (int) (8 * dp));
        list.addView(v);
    }

    private <T extends CompoundButton> T row(T button, String name, String detail) {
        android.text.SpannableString words = new android.text.SpannableString(name + "\n" + detail);
        words.setSpan(new android.text.style.RelativeSizeSpan(0.8f), name.length(), words.length(), 0);
        words.setSpan(new android.text.style.ForegroundColorSpan(soft), name.length(), words.length(), 0);
        button.setText(words);
        button.setTextSize(16);
        button.setTextColor(text);
        button.setButtonTintList(ColorStateList.valueOf(accent));
        button.setPadding((int) (16 * dp), (int) (12 * dp), (int) (16 * dp), (int) (12 * dp));
        GradientDrawable back = new GradientDrawable();
        back.setColor(card);
        back.setCornerRadius(corner);
        button.setBackground(back);
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-1, -2);
        at.bottomMargin = (int) (4 * dp);
        list.addView(button, at);
        return button;
    }

    private void choices(String key, int usual, int[] values, String[] names, String[] details) {
        SharedPreferences prefs = a.getSharedPreferences("firefox_mods", 0);
        RadioButton[] all = new RadioButton[values.length];
        for (int i = 0; i < values.length; i++) {
            final int value = values[i];
            all[i] = row(new RadioButton(a), names[i], details[i]);
            all[i].setChecked(prefs.getInt(key, usual) == value);
            all[i].setOnClickListener(v -> {
                prefs.edit().putInt(key, value).apply();
                for (int n = 0; n < all.length; n++) all[n].setChecked(values[n] == value);
            });
        }
    }

    private void shape() {
        title("Navigation shape", 28, text);
        title("Portrait", 14, accent);
        choices("shape", 0, new int[] {0, 2, 3}, new String[] {"Pill", "Soft square", "Default"},
                new String[] {"Fully rounded floating bar", "Gently rounded floating bar",
                        "Firefox's normal bar, in both orientations"});
        title("Landscape (with Pill or Soft square)", 14, accent);
        choices("landscape", 2, new int[] {0, 1, 2},
                new String[] {"Corner floating pill", "Dual corner pills", "Boxy bottom bar"},
                new String[] {"One pill at the bottom right", "Three buttons left, two right",
                        "Docked full width, with an address pill"});
    }

    private void toggle(String key, boolean usual, String name, String detail) {
        SharedPreferences prefs = a.getSharedPreferences("fxmods_sidebar", 0);
        Switch s = row(new Switch(a), name, detail);
        int[][] states = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(states, new int[] {accent, soft}));
        s.setTrackTintList(new ColorStateList(states, new int[] {accent & 0x66FFFFFF, soft & 0x44FFFFFF}));
        s.setChecked(prefs.getBoolean(key, usual));
        s.setOnCheckedChangeListener((v, on) -> prefs.edit().putBoolean(key, on).apply());
    }

    private void sidebar() {
        title("Sidebar", 28, text);
        toggle("enabled", true, "Sidebar", "Swipe in from the screen edge");
        toggle("right", false, "Open from the right", "Off opens from the left");
        toggle("messages", true, "Messages", "Short notes after you add or remove something");
        toggle("high", false, "Swipe higher up", "Open from nearer the top");
        toggle("tabs", true, "Open tabs", "List tabs below the bookmarks");
        toggle("favorites", true, "Quick Favorites", "Site icons at the top");
    }
}
