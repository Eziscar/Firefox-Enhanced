package app.template.extension;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/** The app's movement: toolbars sliding away and back, and pages opening. */
public final class Motion {
    private Motion() {}

    /** Material's "emphasized" curve: quick to start, long soft landing. */
    static final Interpolator EASE = new PathInterpolator(0.2f, 0f, 0f, 1f);
    private static final long PAGE_MS = 350;

    private static final WeakHashMap<View,
            WeakReference<ViewTreeObserver.OnPreDrawListener>> WATCHING = new WeakHashMap<>();

    /** Called from HomeActivity.onCreate. */
    public static void install(Activity activity) {
        Cards.remember(activity);
        new Handler(Looper.getMainLooper()).post(() -> {
            View root = activity.getWindow().getDecorView();
            ViewTreeObserver observer = root.getViewTreeObserver();
            WeakReference<ViewTreeObserver.OnPreDrawListener> old = WATCHING.get(root);
            if (old != null && old.get() != null) observer.removeOnPreDrawListener(old.get());
            ViewTreeObserver.OnPreDrawListener watch = new ViewTreeObserver.OnPreDrawListener() {
                private boolean onHome, started;
                private long edited;
                private int load;

                @Override
                public boolean onPreDraw() {
                    if (activity.isDestroyed()) return true;
                    View web = FirefoxMods.find(activity, root, "swipeRefresh");
                    View home = FirefoxMods.find(activity, root, "homepageView");
                    boolean homeNow = home != null && home.isShown();
                    boolean browsing = !homeNow && web != null && web.isShown();
                    long now = SystemClock.uptimeMillis();
                    if (ShareRow.editing(activity, root)) edited = now;
                    // Opened from the homepage, or a new address was just entered.
                    boolean entered = LoadingBar.load != load && now - edited < 1500;
                    if (browsing && started && (onHome || entered)) rise(web);
                    if (browsing || homeNow) {
                        onHome = homeNow;
                        started = true;
                    }
                    load = LoadingBar.load;
                    return true;
                }
            };
            observer.addOnPreDrawListener(watch);
            WATCHING.put(root, new WeakReference<>(watch));
        });
    }

    /** Only moved, never faded or scaled: the web page is drawn on its own surface. */
    private static void rise(View web) {
        float dp = web.getResources().getDisplayMetrics().density;
        web.animate().cancel();
        web.setTranslationY(56 * dp);
        web.animate().translationY(0).setDuration(PAGE_MS).setInterpolator(EASE).start();
    }

    /** A settings page sliding and fading in. */
    static void enter(View view) {
        float dp = view.getResources().getDisplayMetrics().density;
        view.setAlpha(0);
        view.setTranslationX(48 * dp);
        view.animate().alpha(1).translationX(0).setDuration(PAGE_MS)
                .setInterpolator(EASE).start();
    }

    /** Firefox's own animator for hiding and showing both bars: 150 ms is abrupt. */
    public static void bars(ValueAnimator animator) {
        animator.setInterpolator(EASE);
        animator.setDuration(320);
    }
}
