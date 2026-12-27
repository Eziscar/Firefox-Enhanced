package app.template.extension;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.Switch;

/** Leaves the names off the menu's icon rows when the user asks for that. */
public final class MenuLabels {
    private MenuLabels() {}

    /** Adds the switch under the list on the "Customize menu" screen. */
    public static View withSwitch(View page) {
        Context context = page.getContext();
        float dp = context.getResources().getDisplayMetrics().density;
        LinearLayout all = new LinearLayout(context);
        all.setOrientation(LinearLayout.VERTICAL);
        all.setBackgroundColor(Reflect.themed(context, android.R.attr.colorBackground, 0));
        all.addView(page, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        SharedPreferences prefs =
                context.getSharedPreferences("fenix_preferences", Context.MODE_PRIVATE);
        Switch toggle = new Switch(context);
        toggle.setShowText(false);
        toggle.setText("Remove menu labels");
        toggle.setTextSize(16);
        toggle.setTextColor(Reflect.themed(context, android.R.attr.textColorPrimary, 0xFF888888));
        toggle.setChecked(prefs.getBoolean("hide_menu_labels", false));
        toggle.setPadding((int) (16 * dp), (int) (16 * dp), (int) (16 * dp), (int) (20 * dp));
        toggle.setOnCheckedChangeListener(
                (v, on) -> prefs.edit().putBoolean("hide_menu_labels", on).apply());
        all.addView(toggle);
        return all;
    }

    /** Firefox draws a grid button as an icon alone when its title is null. */
    public static Object title(Object title) {
        try {
            Application app = (Application) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
            for (String name : new String[] {"fenix_preferences",
                    app.getPackageName() + "_preferences"}) {
                if (app.getSharedPreferences(name, Context.MODE_PRIVATE)
                        .getBoolean("hide_menu_labels", false)) return null;
            }
        } catch (Exception ignored) {
            // Keep the name.
        }
        return title;
    }
}
