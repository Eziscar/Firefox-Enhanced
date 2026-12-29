package app.template.extension;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Swiping between tabs: the incoming page wears the same bars as the current one. */
public final class TabSwipe {
    private TabSwipe() {}

    /** When a swipe was last on screen, so other animations don't replay after it. */
    static long lastSeen;

    /** The bars as last seen on a website (false) and on the homepage (true). */
    private static final Map<Boolean, List<Shot>> SEEN = new HashMap<>();
    private static long shotAt;

    /** Called from HomeActivity.onCreate. */
    public static void install(Activity activity) {
        new Handler(Looper.getMainLooper()).post(() -> {
            View root = activity.getWindow().getDecorView();
            SEEN.clear();
            final View[] preview = new View[1];
            final Cover[] cover = new Cover[1];
            final Gap gap = new Gap(activity, root);
            root.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
                if (preview[0] == null || !preview[0].isAttachedToWindow()) preview[0] = find(root);
            });
            root.getViewTreeObserver().addOnPreDrawListener(() -> {
                View page = preview[0];
                boolean shown = page != null && page.getVisibility() == View.VISIBLE
                        && page.getWidth() > 0;
                if (shown) {
                    lastSeen = SystemClock.uptimeMillis();
                    int[] at = new int[2];
                    page.getLocationInWindow(at);
                    if (cover[0] == null && at[0] != 0) {
                        cover[0] = new Cover(activity, root, page, at[0] > 0 ? 1 : -1);
                        page.setForeground(cover[0]);
                        gap.surface(FirefoxMods.surfaceOf(activity));
                        root.getOverlay().add(gap);
                    }
                    if (cover[0] != null) gap.follow(at[0], page.getWidth());
                } else {
                    if (cover[0] != null) {
                        if (page != null) page.setForeground(null);
                        root.getOverlay().remove(gap);
                        cover[0] = null;
                    }
                    remember(activity, root);
                }
                return true;
            });
        });
    }

    private static boolean onHome(Activity activity, View root) {
        View home = FirefoxMods.find(activity, root, "homepageView");
        return home != null && home.isShown();
    }

    /** Keeps a picture of resting bars, at most every second and a half. */
    private static void remember(Activity activity, View root) {
        long now = SystemClock.uptimeMillis();
        if (now - shotAt < 1500 || now - lastSeen < 800) return;
        shotAt = now;
        root.postDelayed(() -> {
            if (activity.isDestroyed() || ShareRow.editing(activity, root)) return;
            boolean home = onHome(activity, root);
            View web = FirefoxMods.find(activity, root, "swipeRefresh");
            if (!home && (web == null || !web.isShown())) return;
            List<Shot> shots = shoot(activity, root, true);
            if (shots != null && !shots.isEmpty()) SEEN.put(home, shots);
        }, 300);
    }

    private static final class Shot {
        Bitmap picture;
        float x, y, round;
        RectF address;
        int pill;
    }

    /** Pictures of the bars on screen; null if they must be at rest and are moving. */
    private static List<Shot> shoot(Activity activity, View root, boolean atRest) {
        float dp = activity.getResources().getDisplayMetrics().density;
        List<Shot> shots = new ArrayList<>();
        for (String name : new String[] {"navigation_bar", "composable_toolbar"}) {
            View bar = FirefoxMods.find(activity, root, name);
            if (bar == null || !bar.isShown() || bar.getWidth() == 0 || bar.getHeight() == 0) {
                continue;
            }
            int[] at = resting(bar), live = new int[2];
            bar.getLocationInWindow(live);
            if (atRest && (live[0] != at[0] || bar.getTranslationY() != 0)) return null;
            Shot shot = new Shot();
            try {
                shot.picture = Bitmap.createBitmap(bar.getWidth(), bar.getHeight(),
                        Bitmap.Config.ARGB_8888);
                bar.draw(new Canvas(shot.picture));
            } catch (RuntimeException e) {
                android.util.Log.w("FirefoxMods", "Could not copy a bar", e);
                continue; // Leave Firefox's own.
            }
            shot.x = at[0];
            shot.y = at[1];
            Outline outline = new Outline();
            if (bar.getClipToOutline() && bar.getOutlineProvider() != null) {
                bar.getOutlineProvider().getOutline(bar, outline);
            }
            shot.round = Math.max(0, outline.getRadius());
            if (name.equals("composable_toolbar")) {
                // The address belongs to the current tab, so show an empty pill.
                shot.address = SearchWidget.addressBox(bar, LoadingBar.load);
                int px = (int) (shot.address.left + 6 * dp), py = (int) shot.address.centerY();
                shot.pill = shot.picture.getPixel(
                        Math.max(0, Math.min(shot.picture.getWidth() - 1, px)),
                        Math.max(0, Math.min(shot.picture.getHeight() - 1, py)));
            }
            shots.add(shot);
        }
        return shots;
    }

    /** Covers both edges of the gap between the pages, where hairlines showed. */
    private static final class Gap extends ColorDrawable {
        private final View root;
        private final int size, lap;

        Gap(Activity activity, View root) {
            this.root = root;
            float dp = activity.getResources().getDisplayMetrics().density;
            int id = activity.getResources().getIdentifier(
                    "browser_fragment_gesture_preview_offset", "dimen", activity.getPackageName());
            size = id == 0 ? (int) (14 * dp) : activity.getResources().getDimensionPixelSize(id);
            lap = Math.max(3, (int) (1.5f * dp));
        }

        void surface(int color) {
            setColor(color);
        }

        void follow(int x, int width) {
            WindowInsets insets = root.getRootWindowInsets();
            int top = insets == null ? 0 : insets.getStableInsetTop();
            int bottom = root.getHeight() - (insets == null ? 0 : insets.getStableInsetBottom());
            int left = x > 0 ? x - size : x + width;
            setBounds(left - lap, top, left + size + lap, bottom);
        }
    }

    private static View find(View view) {
        if (view.getClass().getName().equals("org.mozilla.fenix.browser.TabPreview")) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = find(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    /** Called by the patch with each animation that finishes a tab swipe. */
    public static void glide(ValueAnimator animator) {
        animator.setInterpolator(Motion.EASE);
        animator.setDuration(Math.max(320, animator.getDuration()));
    }

    /** Where a view rests in the window, leaving out any sliding. */
    private static int[] resting(View view) {
        int[] at = new int[2];
        view.getLocationInWindow(at);
        for (View v = view; v != null;
                v = v.getParent() instanceof View ? (View) v.getParent() : null) {
            at[0] -= Math.round(v.getTranslationX());
        }
        return at;
    }

    /** Pictures of the styled bars, drawn over the preview's plain ones. */
    private static final class Cover extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final List<Runnable> parts = new ArrayList<>();
        private Canvas canvas;

        Cover(Activity activity, View root, View page, int step) {
            SharedPreferences mods = activity.getSharedPreferences("firefox_mods", 0);
            float dp = activity.getResources().getDisplayMetrics().density;
            int surface = FirefoxMods.surfaceOf(activity);
            int[] base = resting(page);
            boolean here = onHome(activity, root);
            Tabs.Tab next = Tabs.neighbor(step);
            boolean there = next == null ? here : next.home();
            // The other kind of page has different bars: use the ones last seen there.
            List<Shot> shots = here == there ? null : SEEN.get(there);
            if (shots == null) shots = shoot(activity, root, false);
            for (Shot shot : shots) {
                Bitmap picture = shot.picture;
                float x = shot.x - base[0], y = shot.y - base[1];
                boolean top = y < page.getHeight() / 2f;
                float round = shot.round;
                RectF box = shot.address == null ? null : new RectF(shot.address);
                if (box != null) box.offset(x, y);
                int pill = shot.pill;
                RectF place = new RectF(x, y, x + picture.getWidth(), y + picture.getHeight());
                float curve = top && box != null && mods.getInt("corner_style", 1) == 1
                        ? mods.getInt("corners", 24) * dp : 0;
                RectF address = box;
                int color = pill;
                parts.add(() -> {
                    paint.setColor(surface);
                    if (top) {
                        canvas.drawRect(0, 0, page.getWidth(), place.bottom, paint);
                    } else if (address == null) {
                        canvas.drawRect(0, place.top, page.getWidth(), page.getHeight(), paint);
                    } else {
                        canvas.drawRect(place, paint);
                    }
                    canvas.save();
                    if (round > 0) {
                        Path clip = new Path();
                        clip.addRoundRect(place, round, round, Path.Direction.CW);
                        canvas.clipPath(clip);
                    }
                    canvas.drawBitmap(picture, place.left, place.top, paint);
                    canvas.restore();
                    if (address != null) {
                        paint.setColor(color);
                        canvas.drawRoundRect(address, address.height() / 2,
                                address.height() / 2, paint);
                    }
                    if (curve > 0) corners(place.bottom, page.getWidth(), curve, surface);
                });
            }
        }

        /** The inward curves under the address bar. */
        private void corners(float y, float width, float r, int color) {
            Path path = new Path();
            path.moveTo(0, y);
            path.lineTo(r, y);
            path.arcTo(new RectF(0, y, 2 * r, y + 2 * r), 270, -90);
            path.close();
            path.moveTo(width, y);
            path.lineTo(width - r, y);
            path.arcTo(new RectF(width - 2 * r, y, width, y + 2 * r), 270, 90);
            path.close();
            paint.setColor(color);
            canvas.drawPath(path, paint);
        }

        @Override
        public void draw(Canvas target) {
            canvas = target;
            for (Runnable part : parts) part.run();
        }

        @Override
        public void setAlpha(int alpha) {}

        @Override
        public void setColorFilter(ColorFilter filter) {}

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
