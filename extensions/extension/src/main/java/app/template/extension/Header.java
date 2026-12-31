package app.template.extension;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Field;

/** The home page's logo and name, when the person has changed either. */
public final class Header {
    private Header() {}

    static String name(SharedPreferences prefs) {
        String own = prefs.getString("header_name", "").trim();
        return own.isEmpty() ? "Firefox" : own;
    }

    /** The gap under the header; moving it moves the middle search bar and shortcuts. */
    public static float bottom() {
        try {
            int shift = Reflect.app().getSharedPreferences("firefox_mods", 0).getInt("search_offset", 0);
            return Math.max(0, 40 + shift);
        } catch (Exception e) {
            return 40;
        }
    }

    /** Firefox's own lettering, a picture named by the theme. */
    private static View wordmark(Context context, int color) {
        int attr = context.getResources()
                .getIdentifier("fenixWordmarkText", "attr", context.getPackageName());
        android.util.TypedValue found = new android.util.TypedValue();
        if (attr == 0 || !context.getTheme().resolveAttribute(attr, found, true)
                || found.resourceId == 0) {
            return null;
        }
        ImageView picture = new ImageView(context);
        picture.setImageDrawable(context.getDrawable(found.resourceId));
        picture.setAdjustViewBounds(true);
        return picture;
    }

    /** Called where Firefox draws its wordmark. False leaves Firefox's own in place. */
    public static boolean draw(Object color, Object modifier, Object composer) {
        try {
            Application app = Reflect.app();
            SharedPreferences prefs = app.getSharedPreferences("firefox_mods", 0);
            if (prefs.getBoolean("header_logo", true)
                    && prefs.getString("header_name", "").trim().isEmpty()) {
                return false;
            }
            int text = packed(color, Reflect.night(app) ? 0xFFFBFBFE : 0xFF15141A);
            Compose.view(composer, context -> view(context, prefs, text));
            return true;
        } catch (Exception e) {
            android.util.Log.w("FirefoxMods", "Could not draw the header", e);
            return false;
        }
    }

    /** Compose keeps a color as a long with the usual ARGB number in its upper half. */
    private static int packed(Object color, int usual) throws IllegalAccessException {
        if (color == null) return usual;
        for (Field field : color.getClass().getDeclaredFields()) {
            if (field.getType() != long.class
                    || java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
            field.setAccessible(true);
            int argb = (int) (field.getLong(color) >>> 32);
            return argb >>> 24 == 0 ? usual : argb;
        }
        return usual;
    }

    private static View view(Context context, SharedPreferences prefs, int color) {
        float dp = context.getResources().getDisplayMetrics().density;
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER);
        if (prefs.getBoolean("header_logo", true)) {
            Drawable logo = context.getApplicationInfo().loadIcon(context.getPackageManager());
            ImageView icon = new ImageView(context);
            icon.setImageDrawable(logo);
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams((int) (40 * dp), (int) (40 * dp));
            at.rightMargin = (int) (8 * dp);
            row.addView(icon, at);
        }
        if (prefs.getString("header_name", "").trim().isEmpty()) {
            View picture = wordmark(context, color);
            if (picture != null) {
                row.addView(picture, new LinearLayout.LayoutParams(-2, (int) (28 * dp)));
                return row;
            }
        }
        TextView name = new TextView(context);
        name.setText(name(prefs));
        name.setTextSize(36);
        name.setTypeface(Font.wordmark(context));
        name.setTextColor(color);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setMaxWidth((int) (240 * dp));
        row.addView(name);
        return row;
    }
}
