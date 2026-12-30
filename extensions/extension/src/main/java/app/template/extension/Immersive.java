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
    private static int orientation;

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
        for (String name : new String[] {"composable_toolbar", "navigation_bar", "swipeRefresh"}) {
            View v = FirefoxMods.find(a, root, name);
            if (v == null) continue;
            boolean page = name.equals("swipeRefresh");
            ViewGroup.LayoutParams p = v.getLayoutParams();
            if (on) {
                ViewGroup.MarginLayoutParams m = p instanceof ViewGroup.MarginLayoutParams
                        ? (ViewGroup.MarginLayoutParams) p : null;
                if (!HIDDEN.containsKey(v)) HIDDEN.put(v, new int[] {v.getVisibility(),
                        m == null ? 0 : m.topMargin, m == null ? 0 : m.bottomMargin});
                if (!page && v.getVisibility() != View.GONE) v.setVisibility(View.GONE);
                if (page && m != null && (m.topMargin != 0 || m.bottomMargin != 0)) {
                    m.topMargin = m.bottomMargin = 0;
                    v.setLayoutParams(m);
                }
                if (page) v.setTranslationY(0);
            } else {
                int[] was = HIDDEN.remove(v);
                if (was == null) continue;
                v.setVisibility(was[0]);
                if (page && p instanceof ViewGroup.MarginLayoutParams) {
                    ((ViewGroup.MarginLayoutParams) p).topMargin = was[1];
                    ((ViewGroup.MarginLayoutParams) p).bottomMargin = was[2];
                    v.setLayoutParams(p);
                }
            }
        }
        if (on) Landscape.hide(a);
        return on;
    }
}
