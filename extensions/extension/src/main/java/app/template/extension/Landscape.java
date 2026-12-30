package app.template.extension;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.SystemClock;
import android.view.*;
import android.widget.FrameLayout;

import java.util.WeakHashMap;

/**
 * Landscape navigation on phones. Firefox's own bar is kept off screen; this view draws slices
 * of it in new places and forwards touches to it, so every button behaves as usual.
 */
public final class Landscape extends View {
    private static final WeakHashMap<Activity, Landscape> VIEWS = new WeakHashMap<>();

    public static boolean sideways(Context c) {
        Configuration now = c.getResources().getConfiguration();
        return now.orientation == Configuration.ORIENTATION_LANDSCAPE
                && now.smallestScreenWidthDp < 600;
    }

    /** Called by the patch: makes Firefox fill its navigation bar in landscape too. */
    public static boolean force(Context c) {
        return sideways(c) && c.getSharedPreferences("firefox_mods", 0).getInt("shape", 0) != 3;
    }

    private final Activity activity;
    private final float dp;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private View bar;
    private Bitmap picture, raw;
    /** Where each of Firefox's buttons sits in its bar. */
    private int[] centers = new int[0];
    private int middle, surface;
    private int type, source = -1;
    private float grow = 1, downTop;
    private long drawn;
    private final RectF[] pills = {new RectF(), new RectF()};
    private RectF[] cells = new RectF[0];
    private final RectF address = new RectF();
    private boolean toAddress;

    private Landscape(Activity activity) {
        super(activity);
        this.activity = activity;
        dp = activity.getResources().getDisplayMetrics().density;
    }

    static void hide(Activity activity) {
        Landscape view = VIEWS.get(activity);
        if (view == null) return;
        view.setVisibility(GONE);
        view.release();
    }

    /** Puts the borrowed bar back and forgets its picture. */
    private void release() {
        if (bar != null) bar.setTranslationX(0);
        bar = null;
        picture = raw = null;
        centers = new int[0];
        drawn = 0;
    }

    /** Returns true while this view stands in for Firefox's bar. */
    static boolean update(Activity activity, View root, View bar, SharedPreferences prefs, boolean on) {
        Landscape view = VIEWS.get(activity);
        if (!on) {
            if (view != null && view.getVisibility() == VISIBLE) {
                view.setVisibility(GONE);
                view.release();
                bar.setTranslationX(0);
                // Back to portrait: the bar grows into place.
                bar.setScaleX(1.25f);
                bar.animate().scaleX(1).setDuration(420).setInterpolator(Motion.EASE);
            }
            return false;
        }
        if (view == null) {
            view = new Landscape(activity);
            view.setVisibility(GONE);
            FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(-1,
                    (int) (64 * view.dp), Gravity.BOTTOM);
            ((ViewGroup) root).addView(view, at);
            VIEWS.put(activity, view);
        }
        view.place(root, bar, prefs);
        return true;
    }

    private void place(View root, View bar, SharedPreferences prefs) {
        if (this.bar != bar) release();
        this.bar = bar;
        int wanted = prefs.getInt("landscape", 2);
        boolean appearing = getVisibility() != VISIBLE || wanted != type;
        type = wanted;
        WindowInsets insets = root.getRootWindowInsets();
        int left = insets == null ? 0 : insets.getStableInsetLeft();
        int right = insets == null ? 0 : insets.getStableInsetRight();
        int bottom = insets == null ? 0 : insets.getStableInsetBottom();
        FrameLayout.LayoutParams at = (FrameLayout.LayoutParams) getLayoutParams();
        int gap = type == 2 ? 0 : (int) (prefs.getInt("bottom_gap", 8) * dp);
        if (at.leftMargin != left || at.rightMargin != right || at.bottomMargin != bottom + gap) {
            at.leftMargin = left;
            at.rightMargin = right;
            at.bottomMargin = bottom + gap;
            setLayoutParams(at);
        }
        setVisibility(bar.getVisibility() == VISIBLE ? VISIBLE : GONE);
        // Off screen for the user's finger, still alive for the touches sent to it.
        bar.setTranslationX(root.getWidth() * 2);
        setAlpha(bar.getAlpha());
        setTranslationY((1 - bar.getAlpha()) * getHeight());
        if (appearing) animateIn();
        long now = SystemClock.uptimeMillis();
        if (now - drawn > 150 && bar.getWidth() > 0 && bar.getHeight() > 0) {
            drawn = now;
            Bitmap next = snapshot();
            if (next != null && (raw == null || !next.sameAs(raw))) {
                raw = next;
                read(next);
                invalidate();
            }
        }
    }

    private static boolean differs(int a, int b) {
        return Math.abs(Color.alpha(a) - Color.alpha(b)) + Math.abs(Color.red(a) - Color.red(b))
                + Math.abs(Color.green(a) - Color.green(b))
                + Math.abs(Color.blue(a) - Color.blue(b)) > 40;
    }

    /** Finds the buttons, and clears the bar's square background from around them. */
    private void read(Bitmap source) {
        int w = source.getWidth(), h = source.getHeight();
        int[] pixels = new int[w * h];
        source.getPixels(pixels, 0, w, 0, 0, w, h);
        boolean[] used = new boolean[w];
        int top = h, low = 0;
        int back = pixels[h / 2 * w + 1];
        for (int y = 0; y < h; y++) {
            int ground = pixels[y * w + 1];
            for (int x = 0; x < w; x++) {
                if (!differs(pixels[y * w + x], ground)) {
                    pixels[y * w + x] = 0;
                } else if (y > h / 8 && y < h - h / 8) {
                    used[x] = true;
                    top = Math.min(top, y);
                    low = Math.max(low, y);
                }
            }
        }
        java.util.List<Integer> found = new java.util.ArrayList<>();
        int first = -1, last = -1, gap = (int) (20 * dp);
        for (int x = 0; x <= w; x++) {
            boolean here = x < w && used[x];
            if (first >= 0 && (x == w || here && x - last > gap)) {
                if (last - first > 4 * dp) found.add((first + last) / 2);
                first = -1;
            }
            if (here) {
                if (first < 0) first = x;
                last = x;
            }
        }
        if (found.isEmpty()) return;
        centers = new int[found.size()];
        cells = new RectF[centers.length];
        for (int i = 0; i < centers.length; i++) {
            centers[i] = found.get(i);
            cells[i] = new RectF();
        }
        middle = (top + low) / 2;
        surface = Color.alpha(back) > 200 ? back : FirefoxMods.surfaceOf(activity);
        picture = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888);
    }

    private Bitmap snapshot() {
        try {
            Bitmap b = Bitmap.createBitmap(bar.getWidth(), bar.getHeight(), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(b);
            ViewGroup group = (ViewGroup) bar;
            for (int i = 0; i < group.getChildCount(); i++) group.getChildAt(i).draw(canvas);
            return b;
        } catch (RuntimeException e) {
            android.util.Log.w("FirefoxMods", "Could not draw the landscape bar", e);
            return null;
        }
    }

    /** Runs at the display's own rate, asking for its fastest one while it lasts. */
    private void animateIn() {
        Window window = activity.getWindow();
        float fastest = 0;
        for (Display.Mode mode : activity.getWindowManager().getDefaultDisplay().getSupportedModes()) {
            fastest = Math.max(fastest, mode.getRefreshRate());
        }
        WindowManager.LayoutParams params = window.getAttributes();
        final float usual = params.preferredRefreshRate;
        params.preferredRefreshRate = fastest;
        params.rotationAnimation = WindowManager.LayoutParams.ROTATION_ANIMATION_CROSSFADE;
        window.setAttributes(params);
        ValueAnimator a = ValueAnimator.ofFloat(0, 1).setDuration(480);
        a.setInterpolator(Motion.EASE);
        a.addUpdateListener(v -> {
            grow = (float) v.getAnimatedValue();
            invalidate();
        });
        a.start();
        postDelayed(() -> {
            WindowManager.LayoutParams after = window.getAttributes();
            after.preferredRefreshRate = usual;
            window.setAttributes(after);
        }, 600);
    }

    private void layoutCells() {
        float w = getWidth(), h = getHeight(), pad = 10 * dp;
        float top = type == 2 ? h - 56 * dp : h - 52 * dp;
        int n = centers.length, half = (n + 1) / 2;
        pills[1].setEmpty();
        address.setEmpty();
        if (n == 0) {
            pills[0].setEmpty();
            return;
        }
        if (type == 2) {
            pills[0].set(0, top, w, h);
            float side = 60 * dp;
            int left = Math.min(2, n);
            for (int i = 0; i < left; i++) cell(i, i * side, side, top);
            for (int i = left; i < n; i++) cell(i, w - (n - i) * side, side, top);
            address.set(left * side + pad, top + 8 * dp, w - (n - left) * side - pad, h - 8 * dp);
            return;
        }
        float cell = Math.min(52 * dp, (w - 3 * pad) / n);
        if (type == 0) {
            pills[0].set(w - pad - n * cell, top, w - pad, h);
            for (int i = 0; i < n; i++) cell(i, pills[0].left + i * cell, cell, top);
        } else {
            pills[0].set(pad, top, pad + half * cell, h);
            pills[1].set(w - pad - (n - half) * cell, top, w - pad, h);
            for (int i = 0; i < half; i++) cell(i, pills[0].left + i * cell, cell, top);
            for (int i = half; i < n; i++) cell(i, pills[1].left + (i - half) * cell, cell, top);
        }
    }

    private void cell(int i, float left, float width, float top) {
        cells[i].set(left, top, left + width, getHeight());
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (picture == null) return;
        layoutCells();
        SharedPreferences prefs = activity.getSharedPreferences("firefox_mods", 0);
        float radius = type == 2 ? 0 : prefs.getInt("shape", 0) == 2 ? 12 * dp : 40 * dp;
        // Each shape starts as a centred portrait-like bar and morphs to its place.
        float startW = Math.min(getWidth(), getHeight() * 6.5f);
        float startL = (getWidth() - startW) / 2;
        for (int p = 0; p < 2; p++) {
            if (pills[p].isEmpty()) continue;
            RectF r = pills[p];
            paint.setColor(surface);
            canvas.drawRoundRect(mix(startL, r.left), r.top, mix(startL + startW, r.right), r.bottom,
                    radius, radius, paint);
        }
        paint.setAlpha((int) (255 * Math.max(0, grow)));
        for (int i = 0; i < centers.length; i++) {
            int crop = (int) Math.min(52 * dp, cells[i].width());
            int tall = (int) Math.min(picture.getHeight(), cells[i].height());
            int from = centers[i] - crop / 2, above = middle - tall / 2;
            float x = mix(startL + (i + 0.5f) * startW / centers.length, cells[i].centerX())
                    - crop / 2f;
            float y = cells[i].centerY() - tall / 2f;
            canvas.drawBitmap(picture, new Rect(from, above, from + crop, above + tall),
                    new RectF(x, y, x + crop, y + tall), paint);
        }
        if (!address.isEmpty()) {
            boolean night = Reflect.night(activity);
            float r = prefs.getInt("corners", 24) * dp;
            paint.setColor(Reflect.system(activity, night ? "system_accent2_800"
                    : "system_accent2_100", night ? 0xFF332D41 : 0xFFE8DEF8));
            canvas.drawRoundRect(address, r, r, paint);
            String[] page = ShareRow.page();
            String host = page == null ? null : android.net.Uri.parse(page[0]).getHost();
            paint.setColor(night ? 0xFFE6E1E5 : 0xFF1D1B20);
            paint.setTextSize(14 * dp);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(host == null ? "Search or enter address" : host, address.centerX(),
                    address.centerY() + 5 * dp, paint);
        }
        paint.setAlpha(255);
    }

    private float mix(float a, float b) {
        return a + (b - a) * grow;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            layoutCells();
            source = -1;
            toAddress = address.contains(e.getX(), e.getY());
            for (int i = 0; i < cells.length; i++) if (cells[i].contains(e.getX(), e.getY())) source = i;
            if (source >= 0) downTop = cells[source].centerY();
            if (source < 0 && !toAddress) {
                return pills[0].contains(e.getX(), e.getY()) || pills[1].contains(e.getX(), e.getY());
            }
        }
        if (toAddress) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) openAddress();
        } else if (source >= 0 && source < centers.length && bar != null) {
            MotionEvent sent = MotionEvent.obtain(e);
            sent.setLocation(centers[source] + e.getX() - cells[source].centerX(),
                    middle + e.getY() - downTop);
            bar.dispatchTouchEvent(sent);
            sent.recycle();
            drawn = 0;
        }
        return true;
    }

    private void openAddress() {
        View toolbar = FirefoxMods.find(activity, getRootView(), "composable_toolbar");
        if (toolbar == null) return;
        long now = SystemClock.uptimeMillis();
        for (int action : new int[] {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent tap = MotionEvent.obtain(now, now, action,
                    toolbar.getWidth() / 2f, toolbar.getHeight() / 2f, 0);
            toolbar.dispatchTouchEvent(tap);
            tap.recycle();
        }
    }
}
