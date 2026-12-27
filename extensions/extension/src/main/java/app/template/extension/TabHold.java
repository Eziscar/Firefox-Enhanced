package app.template.extension;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.Collections;

/** Makes holding the tabs button open a new tab instead of a popup menu. */
public final class TabHold {
    private TabHold() {}

    private static Object noItems;

    /** Turns Firefox's "tabs button was held" event into its own "new tab" event. */
    public static Object event(Object held, boolean isPrivate) {
        try {
            String name = held.getClass().getName().replace("TabCounterLongClicked",
                    isPrivate ? "AddNewPrivateTab" : "AddNewTab");
            for (Field field : held.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                field.setAccessible(true);
                return Class.forName(name, true, held.getClass().getClassLoader())
                        .getDeclaredConstructors()[0].newInstance(field.get(held));
            }
        } catch (Exception e) {
            android.util.Log.w("FirefoxMods", "Could not set up holding the tabs button", e);
        }
        return held;
    }

    /** A popup menu with nothing in it. */
    public static synchronized Object menu(Object menu) {
        if (noItems == null) {
            noItems = Proxy.newProxyInstance(menu.getClass().getClassLoader(),
                    menu.getClass().getInterfaces(), (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "equals": return proxy == args[0];
                            case "hashCode": return 1;
                            case "toString": return "NoMenu";
                            default: return Collections.emptyList();
                        }
                    });
        }
        return noItems;
    }

    private static WeakReference<Activity> screen;

    public static void activity(Activity activity) {
        screen = new WeakReference<>(activity);
    }

    /** A short message at the bottom, in the phone's Material You colors. */
    private static void announce(Object interaction) throws IllegalAccessException {
        Activity activity = screen == null ? null : screen.get();
        if (activity == null) return;
        boolean isPrivate = false;
        for (Field field : interaction.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) continue;
            field.setAccessible(true);
            isPrivate |= String.valueOf(field.get(interaction) == null ? ""
                    : field.get(interaction).getClass().getName()).contains("AddNewPrivateTab");
        }
        boolean night = Reflect.night(activity);
        float dp = activity.getResources().getDisplayMetrics().density;
        TextView message = new TextView(activity);
        message.setText(isPrivate ? "New private tab opened" : "New tab opened");
        message.setTextSize(14);
        message.setTextColor(Reflect.system(activity,
                night ? "system_neutral1_900" : "system_neutral1_50", night ? 0xFF1C1B1F : 0xFFF4EFF4));
        GradientDrawable back = new GradientDrawable();
        back.setColor(Reflect.system(activity,
                night ? "system_neutral1_100" : "system_neutral1_800", night ? 0xFFE6E1E5 : 0xFF313033));
        back.setCornerRadius(12 * dp);
        message.setBackground(back);
        message.setPadding((int) (16 * dp), (int) (14 * dp), (int) (16 * dp), (int) (14 * dp));
        FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        place.setMargins((int) (16 * dp), 0, (int) (16 * dp), (int) (112 * dp));
        ViewGroup content = activity.findViewById(android.R.id.content);
        content.addView(message, place);
        message.setAlpha(0);
        message.animate().alpha(1).setDuration(150);
        message.postDelayed(() -> content.removeView(message), 2200);
    }

    /** Opens the popup as Firefox would, unless it would be the empty one. */
    public static void open(Object state, Object value, Object interaction) {
        try {
            for (Field field : interaction.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                field.setAccessible(true);
                Object held = field.get(interaction);
                if (held != null && held == noItems) {
                    announce(interaction);
                    return;
                }
            }
            Method set = state.getClass().getMethod("setValue", Object.class);
            set.setAccessible(true);
            set.invoke(state, value);
        } catch (Exception e) {
            android.util.Log.w("FirefoxMods", "Could not open the button's menu", e);
        }
    }
}
