package app.template.extension;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;

import java.util.ArrayList;
import java.util.List;

/** Swiping between tabs: the incoming page wears the same bars as the current one. */
public final class TabSwipe {
    private TabSwipe() {}

    /** Called from HomeActivity.onCreate. */
    public static void install(Activity activity) {
        new Handler(Looper.getMainLooper()).post(() -> {
            View root = activity.getWindow().getDecorView();
            final View[] preview = new View[1];
            final Cover[] cover = new Cover[1];
            root.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
                if (preview[0] == null || !preview[0].isAttachedToWindow()) preview[0] = find(root);
            });
            root.getViewTreeObserver().addOnPreDrawListener(() -> {
                View page = preview[0];
                if (page == null) return true;
                boolean shown = page.getVisibility() == View.VISIBLE && page.getWidth() > 0;
                if (shown && cover[0] == null) {
                    cover[0] = new Cover(activity, root, page);
                    page.setForeground(cover[0]);
                } else if (!shown && cover[0] != null) {
                    page.setForeground(null);
                    cover[0] = null;
                }
                return true;
            });
        });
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

        Cover(Activity activity, View root, View page) {
            SharedPreferences mods = activity.getSharedPreferences("firefox_mods", 0);
            float dp = activity.getResources().getDisplayMetrics().density;
            int surface = FirefoxMods.surfaceOf(activity);
            int[] base = resting(page);
            for (String name : new String[] {"navigation_bar", "composable_toolbar"}) {
                View bar = FirefoxMods.find(activity, root, name);
                if (bar == null || !bar.isShown() || bar.getWidth() == 0 || bar.getHeight() == 0) {
                    continue;
                }
                Bitmap picture;
                try {
                    picture = Bitmap.createBitmap(bar.getWidth(), bar.getHeight(),
                            Bitmap.Config.ARGB_8888);
                    bar.draw(new Canvas(picture));
                } catch (RuntimeException e) {
                    android.util.Log.w("FirefoxMods", "Could not copy a bar", e);
                    continue; // Leave Firefox's own.
                }
                int[] at = resting(bar);
                float x = at[0] - base[0], y = at[1] - base[1];
                boolean top = y < page.getHeight() / 2f;
                Outline outline = new Outline();
                if (bar.getClipToOutline() && bar.getOutlineProvider() != null) {
                    bar.getOutlineProvider().getOutline(bar, outline);
                }
                float round = Math.max(0, outline.getRadius());
                RectF box = null;
                int pill = 0;
                if (name.equals("composable_toolbar")) {
                    // The address belongs to the current tab, so show an empty pill.
                    box = SearchWidget.addressBox(bar, LoadingBar.load);
                    int px = Math.min(picture.getWidth() - 1, (int) (box.left + 6 * dp));
                    int py = Math.min(picture.getHeight() - 1, (int) box.centerY());
                    pill = picture.getPixel(Math.max(0, px), Math.max(0, py));
                    box.offset(x, y);
                }
                RectF place = new RectF(x, y, x + bar.getWidth(), y + bar.getHeight());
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
