package app.template.extension;

import android.app.Application;
import android.widget.Toast;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.Collections;

/** Makes holding the tabs button open a new tab instead of a popup menu. */
public final class TabHold {
    private TabHold() {}

    private static Object noItems;
    /** Set between a hold on the tabs button and the popup Firefox would then open. */
    private static boolean skipPopup;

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

    /**
     * Called by every button as its held action runs. For the tabs button, which carries the
     * empty menu, says that a tab was opened.
     */
    public static void held(Object interaction) {
        skipPopup = false;
        try {
            boolean ours = false, isPrivate = false;
            for (Field field : interaction.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                field.setAccessible(true);
                Object value = field.get(interaction);
                if (value == null) continue;
                ours |= value == noItems;
                isPrivate |= value.getClass().getName().contains("AddNewPrivateTab");
            }
            Application app = Reflect.app();
            if (!ours || app == null) return;
            skipPopup = true;
            // A system message stays visible above the keyboard that a new tab opens.
            Toast.makeText(app, isPrivate ? "New private tab opened" : "New tab opened",
                    Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            android.util.Log.w("FirefoxMods", "Could not announce the new tab", e);
        }
    }

    /** Opens the popup as Firefox would, unless it would be the empty one. */
    public static void open(Object state, Object value) {
        if (skipPopup) {
            skipPopup = false;
            return;
        }
        try {
            Method set = state.getClass().getMethod("setValue", Object.class);
            set.setAccessible(true);
            set.invoke(state, value);
        } catch (Exception e) {
            android.util.Log.w("FirefoxMods", "Could not open the button's menu", e);
        }
    }
}
