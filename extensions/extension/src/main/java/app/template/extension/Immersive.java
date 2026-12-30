package app.template.extension;

import android.app.Activity;
import android.os.Build;
import android.view.*;
import android.widget.Toast;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import java.util.*;

/** Full screen for sites that never ask for it themselves, such as many web games. */
public final class Immersive {
    static boolean on;
    private static final Map<View, int[]> HIDDEN = new WeakHashMap<>();
    private static Object back;
    private static int orientation, toolbars;
    private static final Map<View, String> SIZED = new WeakHashMap<>();

    private static View engine(View view) {
        for (Class<?> c = view.getClass(); c != null; c = c.getSuperclass()) {
            if (c.getName().equals("org.mozilla.geckoview.GeckoView")) return view;
        }
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View found = engine(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    /** The room the engine keeps free for toolbars. Web games size themselves by what is left. */
    private static void room(View engine, int height) {
        try {
            engine.getClass().getMethod("setDynamicToolbarMaxHeight", int.class)
                    .invoke(engine, height);
            engine.getClass().getMethod("setVerticalClipping", int.class).invoke(engine, 0);
        } catch (Exception e) {
            android.util.Log.w("FirefoxMods", "Could not resize the page", e);
        }
    }

    static String host() {
        String[] page = ShareRow.page();
        return page == null ? null : android.net.Uri.parse(page[0]).getHost();
    }

    private static Set<String> sites(Activity a) {
        return new HashSet<>(a.getSharedPreferences("fxmods_sidebar", 0)
                .getStringSet("full", Collections.<String>emptySet()));
    }

    static void set(Activity a, boolean full, boolean remember) {
        String host = host();
        if (remember && host != null) {
            Set<String> sites = sites(a);
            if (full) sites.add(host); else sites.remove(host);
            a.getSharedPreferences("fxmods_sidebar", 0).edit().putStringSet("full", sites).apply();
        }
        if (on == full) return;
        on = full;
        bars(a, full);
        if (Build.VERSION.SDK_INT >= 33) {
            if (full) {
                OnBackInvokedCallback callback = () -> set(a, false, true);
                a.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                        OnBackInvokedDispatcher.PRIORITY_OVERLAY, callback);
                back = callback;
            } else if (back != null) {
                a.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback((OnBackInvokedCallback) back);
                back = null;
            }
        }
        if (full && a.getSharedPreferences("fxmods_sidebar", 0).getBoolean("messages", true)) {
            Popups.makeText(a, "Swipe back to leave full screen", Toast.LENGTH_SHORT).show();
        }
        a.getWindow().getDecorView().requestLayout();
        a.getWindow().getDecorView().invalidate();
    }

    @SuppressWarnings("deprecation")
    private static void bars(Activity a, boolean hide) {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = a.getWindow().getInsetsController();
            if (c == null) return;
            if (hide) {
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                c.hide(WindowInsets.Type.systemBars());
            } else {
                c.show(WindowInsets.Type.systemBars());
            }
        } else {
            a.getWindow().getDecorView().setSystemUiVisibility(hide
                    ? View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION : 0);
        }
    }

    /** Runs before each frame. Returns true while full screen. */
    static boolean apply(Activity a, View root) {
        // A remembered site goes full screen again each time the phone is turned sideways.
        int now = a.getResources().getConfiguration().orientation;
        if (now != orientation) {
            orientation = now;
            String host = host();
            if (Landscape.sideways(a) && host != null && sites(a).contains(host)) set(a, true, false);
        }
        if (on) {
            int bars = 0;
            for (String name : new String[] {"composable_toolbar", "navigation_bar", "swipeRefresh"}) {
                for (View v : FirefoxMods.all(a, root, name)) {
                    boolean page = name.equals("swipeRefresh");
                    ViewGroup.MarginLayoutParams m =
                            v.getLayoutParams() instanceof ViewGroup.MarginLayoutParams
                            ? (ViewGroup.MarginLayoutParams) v.getLayoutParams() : null;
                    if (!HIDDEN.containsKey(v)) {
                        HIDDEN.put(v, new int[] {v.getVisibility(), m == null ? 0 : m.topMargin,
                                m == null ? 0 : m.bottomMargin, page ? 1 : 0});
                        if (!page && v.isShown()) bars += v.getHeight();
                    }
                    if (!page) {
                        if (v.getVisibility() != View.GONE) v.setVisibility(View.GONE);
                        continue;
                    }
                    if (m != null && (m.topMargin != 0 || m.bottomMargin != 0)) {
                        m.topMargin = m.bottomMargin = 0;
                        v.setLayoutParams(m);
                    }
                    v.setTranslationY(0);
                    View engine = engine(v);
                    if (engine == null) continue;
                    engine.setTranslationY(0);
                    String size = engine.getWidth() + "x" + engine.getHeight();
                    if (!size.equals(SIZED.put(engine, size))) room(engine, 0);
                }
            }
            if (bars > 0) toolbars = bars;
        } else if (!HIDDEN.isEmpty()) {
            for (Map.Entry<View, int[]> one : HIDDEN.entrySet()) {
                View v = one.getKey();
                int[] was = one.getValue();
                v.setVisibility(was[0]);
                if (was[3] == 1 && v.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
                    m.topMargin = was[1];
                    m.bottomMargin = was[2];
                    v.setLayoutParams(m);
                }
            }
            HIDDEN.clear();
            for (View engine : SIZED.keySet()) room(engine, toolbars);
            SIZED.clear();
        }
        if (on) Landscape.hide(a);
        return on;
    }
}
