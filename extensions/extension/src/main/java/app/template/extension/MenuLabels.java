package app.template.extension;

import android.app.Application;
import android.content.Context;

/** Leaves the names off the menu's icon rows when the user asks for that. */
public final class MenuLabels {
    private MenuLabels() {}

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
