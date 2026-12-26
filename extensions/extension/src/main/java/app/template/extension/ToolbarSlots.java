package app.template.extension;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Bundle;

/** The user's choice of button for each place in the toolbar and navigation bar. */
public final class ToolbarSlots {
    private ToolbarSlots() {}

    private static final String PREFS = "toolbar_slots";
    /** Names of Firefox's ToolbarAction values; "" keeps Firefox's own button. */
    private static final String[] ACTIONS =
            {"", "Back", "Forward", "Homepage", "NewTab", "Share", "TabCounter"};
    private static final String[] NAMES =
            {"Default", "Back", "Forward", "Homepage", "New tab", "Share", "Tabs"};
    private static final String[] SLOTS =
            {"nav_0", "nav_1", "nav_2", "nav_3", "bar_0", "bar_1"};
    private static final String[] TITLES = {
            "Navigation bar: 1st button", "Navigation bar: 2nd button",
            "Navigation bar: 3rd button", "Navigation bar: 4th button",
            "Toolbar: shortcut button", "Toolbar: tabs button"};

    /** Firefox builds the navigation bar left to right and ends with the menu. */
    private static int position;

    public static Enum<?> nav(Enum<?> action) {
        if (action.name().equals("Menu")) {
            position = 0;
            return action;
        }
        int slot = position++;
        return slot < 4 ? chosen("nav_" + slot, action) : action;
    }

    public static Enum<?> bar(Enum<?> action, boolean shortcut) {
        if (shortcut) return chosen("bar_0", action);
        return action.name().equals("TabCounter") ? chosen("bar_1", action) : action;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Enum<?> chosen(String slot, Enum<?> usual) {
        try {
            Application app = (Application) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
            String name = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(slot, "");
            return name.isEmpty() ? usual : Enum.valueOf((Class) usual.getDeclaringClass(), name);
        } catch (Exception e) {
            return usual;
        }
    }

    public static final class SettingsActivity extends Activity {
        @Override
        protected void onCreate(Bundle state) {
            super.onCreate(state);
            list();
        }

        private AlertDialog.Builder builder(String title) {
            boolean night = (getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
            return new AlertDialog.Builder(this, night
                    ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                    : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle(title);
        }

        private int index(String slot) {
            String value = getSharedPreferences(PREFS, MODE_PRIVATE).getString(slot, "");
            for (int i = 0; i < ACTIONS.length; i++) if (ACTIONS[i].equals(value)) return i;
            return 0;
        }

        private void list() {
            String[] rows = new String[SLOTS.length];
            for (int i = 0; i < rows.length; i++) rows[i] = TITLES[i] + "\n" + NAMES[index(SLOTS[i])];
            builder("Toolbar buttons")
                    .setItems(rows, (d, which) -> pick(which))
                    .setPositiveButton("Done", (d, w) -> finish())
                    .setOnCancelListener(d -> finish())
                    .show();
        }

        private void pick(int slot) {
            SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
            builder(TITLES[slot])
                    .setSingleChoiceItems(NAMES, index(SLOTS[slot]), (d, which) -> {
                        prefs.edit().putString(SLOTS[slot], ACTIONS[which]).apply();
                        d.dismiss();
                        list();
                    })
                    .setOnCancelListener(d -> list())
                    .show();
        }
    }
}
