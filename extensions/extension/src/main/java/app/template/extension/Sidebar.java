package app.template.extension;

import android.animation.ValueAnimator;
import android.annotation.TargetApi;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import android.window.*;

import org.json.JSONArray;

import java.io.File;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A favorites and bookmarks drawer, pulled in from the upper left edge. */
public final class Sidebar {
    private static final String PREFS = "fxmods_sidebar";
    /** How far in from the edge (past Android's own gesture strip) a swipe may start. */
    private static final int EDGE_DP = 48;
    private static final ExecutorService DISK = Executors.newSingleThreadExecutor();
    private static final ExecutorService NET = Executors.newFixedThreadPool(3);
    private static final Map<String, Bitmap> ICONS = new HashMap<>();
    private static final WeakHashMap<Activity, Sidebar> BARS = new WeakHashMap<>();

    private static final class Item {
        String id, parent, title, url;
        boolean folder;
        long added;
        Item(String title, String url) { this.title = title; this.url = url; }
    }

    private final Activity activity;
    private final ViewGroup root;
    private final float dp;
    private final Handler main = new Handler(Looper.getMainLooper());
    private List<Item> bookmarks = new ArrayList<>();
    private FrameLayout host;
    private View scrim, flare;
    private LinearLayout panel, list;
    private EditText search;
    private ValueAnimator running;
    private Object backWhileOpen;
    private float progress;
    private int width;
    private boolean open, allFolders, home;
    private int travel;
    private String page;
    private String folder;
    private int surface, primary, header, rowColor, text, onTonal;

    private Sidebar(Activity activity) {
        this.activity = activity;
        root = (ViewGroup) activity.getWindow().getDecorView();
        dp = activity.getResources().getDisplayMetrics().density;
    }

    /** Called from HomeActivity.onCreate. */
    public static void install(Activity activity) {
        new Handler(Looper.getMainLooper()).post(() -> {
            if (activity.isDestroyed() || BARS.containsKey(activity)) return;
            // Only marks the activity as done; the listeners below keep the sidebar alive.
            Sidebar bar = new Sidebar(activity);
            BARS.put(activity, null);
            bar.touches();
            if (Build.VERSION.SDK_INT >= 29) bar.exclude();
            if (Build.VERSION.SDK_INT >= 34) Back.register(bar);
        });
    }

    /** Only on the homepage and on websites, not in settings or while typing an address. */
    private boolean allowed() {
        for (String name : new String[] {"composable_toolbar", "swipeRefresh", "homepageView"}) {
            View view = FirefoxMods.find(activity, root, name);
            if (view != null && view.isShown()) return !ShareRow.editing(activity, root);
        }
        return false;
    }

    // ---- Gestures ----

    private boolean onToolbar(float x, float y) {
        View bar = FirefoxMods.find(activity, root, "composable_toolbar");
        if (bar == null || !bar.isShown()) return false;
        int[] at = new int[2];
        bar.getLocationInWindow(at);
        return x >= at[0] && x < at[0] + bar.getWidth() && y >= at[1] && y < at[1] + bar.getHeight();
    }

    private int edgeInset() {
        WindowInsets insets = root.getRootWindowInsets();
        return Build.VERSION.SDK_INT >= 29 && insets != null ? insets.getSystemGestureInsets().left : 0;
    }

    /** The strip of the left edge taken from Android's back gesture: just above the middle. */
    private Rect band() {
        int half = root.getHeight() / 2;
        return new Rect(0, Math.max(0, half - (int) (200 * dp)),
                edgeInset() + (int) (EDGE_DP * dp), half);
    }

    /** Android lets an app take at most 200 dp of an edge. */
    @TargetApi(29)
    private void exclude() {
        final Rect[] last = new Rect[1];
        root.getViewTreeObserver().addOnPreDrawListener(() -> {
            Rect wanted = allowed() ? band() : new Rect();
            if (!wanted.equals(last[0])) {
                last[0] = wanted;
                root.setSystemGestureExclusionRects(Collections.singletonList(wanted));
            }
            return true;
        });
        root.invalidate();
    }

    private void touches() {
        Window window = activity.getWindow();
        Window.Callback real = window.getCallback();
        final int slop = ViewConfiguration.get(activity).getScaledTouchSlop();
        final float[] start = new float[2];
        final boolean[] watching = new boolean[2]; // {watching, dragging}
        final VelocityTracker[] speed = new VelocityTracker[1];
        window.setCallback((Window.Callback) Proxy.newProxyInstance(Sidebar.class.getClassLoader(),
                new Class<?>[] {Window.Callback.class}, (proxy, method, args) -> {
            if (method.getName().equals("dispatchKeyEvent") && open) {
                KeyEvent key = (KeyEvent) args[0];
                if (key.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (key.getAction() == KeyEvent.ACTION_UP) settle(false);
                    return true;
                }
            }
            if (method.getName().equals("dispatchTouchEvent")) {
                MotionEvent e = (MotionEvent) args[0];
                int action = e.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    watching[1] = false;
                    int inset = edgeInset();
                    // Outside the band, Android keeps its own strip for the back gesture.
                    Rect band = band();
                    float from = e.getRawY() >= band.top && e.getRawY() < band.bottom ? 0 : inset;
                    watching[0] = !open && e.getRawY() < root.getHeight() / 2f
                            && e.getRawX() >= from && e.getRawX() <= inset + EDGE_DP * dp
                            && !onToolbar(e.getRawX(), e.getRawY()) && allowed();
                    start[0] = e.getRawX();
                    start[1] = e.getRawY();
                    if (watching[0]) speed[0] = VelocityTracker.obtain();
                }
                if (watching[0] || watching[1]) {
                    speed[0].addMovement(e);
                    float dx = e.getRawX() - start[0], dy = e.getRawY() - start[1];
                    boolean end = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL;
                    if (watching[0] && action == MotionEvent.ACTION_MOVE) {
                        if (dx > slop && dx > 1.5f * Math.abs(dy)) {
                            watching[0] = false;
                            // The page must not also scroll or click.
                            MotionEvent cancel = MotionEvent.obtain(e);
                            cancel.setAction(MotionEvent.ACTION_CANCEL);
                            real.dispatchTouchEvent(cancel);
                            cancel.recycle();
                            watching[1] = prepare();
                        } else if (Math.abs(dy) > slop || dx < -slop) {
                            watching[0] = false;
                        }
                    }
                    boolean dragging = watching[1];
                    if (dragging) show(dx / width);
                    if (end) {
                        if (dragging) {
                            speed[0].computeCurrentVelocity(1000);
                            float v = speed[0].getXVelocity();
                            settle(action == MotionEvent.ACTION_UP
                                    && (v > 500 * dp || (progress > 0.4f && v > -500 * dp)));
                        }
                        watching[0] = watching[1] = false;
                    }
                    if (!watching[0] && !watching[1]) speed[0].recycle();
                    if (dragging) return true;
                }
            }
            try {
                return method.invoke(real, args);
            } catch (InvocationTargetException x) {
                throw x.getCause();
            }
        }));
    }

    /** Android 14+: the back swipe tells where it began, so the whole upper half works. */
    @TargetApi(34)
    private static final class Back implements OnBackAnimationCallback {
        private final Sidebar bar;
        private boolean pulling;

        private Back(Sidebar bar) { this.bar = bar; }

        static void register(Sidebar bar) {
            bar.activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_OVERLAY, new Back(bar));
        }

        @Override
        public void onBackStarted(BackEvent e) {
            pulling = !bar.open && e.getSwipeEdge() == BackEvent.EDGE_LEFT
                    && e.getTouchY() < bar.root.getHeight() / 2f
                    && !bar.onToolbar(e.getTouchX(), e.getTouchY()) && bar.allowed();
            if (pulling) pulling = bar.prepare();
        }

        @Override
        public void onBackProgressed(BackEvent e) {
            if (pulling) bar.show(e.getTouchX() / bar.width);
        }

        @Override
        public void onBackCancelled() {
            if (pulling) bar.settle(false);
            pulling = false;
        }

        @Override
        public void onBackInvoked() {
            if (pulling || bar.open) {
                bar.settle(pulling);
                pulling = false;
                return;
            }
            WindowInsets insets = bar.root.getRootWindowInsets();
            if (insets != null && insets.isVisible(WindowInsets.Type.ime())) {
                bar.keyboardAway();
            } else {
                bar.activity.onBackPressed(); // Firefox's own back, as before.
            }
        }
    }

    // ---- Movement ----

    private void show(float p) {
        if (running != null) running.cancel();
        progress = Math.max(0, Math.min(1, p));
        panel.setTranslationX((progress - 1) * travel);
        flare.setTranslationX((progress - 1) * travel);
        // The flare starts at the panel's edge, so fade it out as the panel leaves.
        flare.setAlpha(progress);
        scrim.setAlpha(progress);
    }

    private void settle(boolean toOpen) {
        if (host == null) return;
        if (running != null) running.cancel();
        open = toOpen;
        if (!toOpen) keyboardAway();
        if (Build.VERSION.SDK_INT == 33) {
            if (toOpen && backWhileOpen == null) {
                OnBackInvokedCallback callback = () -> settle(false);
                activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                        OnBackInvokedDispatcher.PRIORITY_OVERLAY, callback);
                backWhileOpen = callback;
            } else if (!toOpen && backWhileOpen != null) {
                activity.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(
                        (OnBackInvokedCallback) backWhileOpen);
                backWhileOpen = null;
            }
        }
        ValueAnimator a = ValueAnimator.ofFloat(progress, toOpen ? 1 : 0);
        a.setDuration((long) (180 + 200 * Math.abs((toOpen ? 1 : 0) - progress)));
        a.setInterpolator(Motion.EASE);
        a.addUpdateListener(v -> {
            progress = (float) v.getAnimatedValue();
            panel.setTranslationX((progress - 1) * travel);
            flare.setTranslationX((progress - 1) * travel);
            flare.setAlpha(progress);
            scrim.setAlpha(progress);
            if (progress == 0 && !open) host.setVisibility(View.GONE);
        });
        running = a;
        a.start();
    }

    private void keyboardAway() {
        ((InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(root.getWindowToken(), 0);
    }

    // ---- Building ----

    private int mix(int a, int b, float t) {
        return Color.rgb((int) (Color.red(a) * (1 - t) + Color.red(b) * t),
                (int) (Color.green(a) * (1 - t) + Color.green(b) * t),
                (int) (Color.blue(a) * (1 - t) + Color.blue(b) * t));
    }

    private int px(float value) { return (int) (value * dp); }

    private GradientDrawable round(int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius * dp);
        return d;
    }

    private Drawable press(Drawable back) {
        return new RippleDrawable(android.content.res.ColorStateList.valueOf(0x33888888), back,
                round(-1, 16));
    }

    /** Builds the drawer fresh, so it follows the current theme and corner settings. */
    private boolean prepare() {
        try {
            build();
            return true;
        } catch (RuntimeException e) {
            android.util.Log.e("FirefoxMods", "Could not build the sidebar", e);
            if (host != null) root.removeView(host);
            host = null;
            list = null;
            open = false;
            Toast.makeText(activity, "Sidebar error: " + e.getClass().getSimpleName(),
                    Toast.LENGTH_LONG).show();
            return false;
        }
    }

    private void build() {
        if (host != null) root.removeView(host);
        boolean night = Reflect.night(activity);
        surface = FirefoxMods.surfaceOf(activity);
        primary = FirefoxMods.themed(activity, night ? android.R.color.system_accent1_200
                : android.R.color.system_accent1_600, night ? 0xFFD0BCFF : 0xFF6750A4);
        header = FirefoxMods.themed(activity, night ? android.R.color.system_accent2_800
                : android.R.color.system_accent2_100, night ? 0xFF332D41 : 0xFFE8DEF8);
        onTonal = FirefoxMods.themed(activity, night ? android.R.color.system_accent1_100
                : android.R.color.system_accent1_900, night ? 0xFFEADDFF : 0xFF21005D);
        rowColor = mix(surface, primary, 0.08f);
        text = night ? 0xFFE6E1E5 : 0xFF1D1B20;

        SharedPreferences mods = activity.getSharedPreferences("firefox_mods", Context.MODE_PRIVATE);
        float r = mods.getInt("corners", 24) * dp;
        boolean curved = mods.getInt("corner_style", 1) == 1;

        // Sit between the status bar and the bars, flush with the address bar.
        WindowInsets insets = root.getRootWindowInsets();
        int top = insets == null ? 0 : insets.getStableInsetTop();
        int bottom = insets == null ? 0 : insets.getStableInsetBottom();
        View toolbar = FirefoxMods.find(activity, root, "composable_toolbar");
        if (toolbar != null) {
            int[] at = new int[2];
            toolbar.getLocationInWindow(at);
            if (at[1] < root.getHeight() / 2) top = at[1] + toolbar.getHeight();
            else bottom = root.getHeight() - at[1];
        }
        width = Math.min(px(360), (int) (root.getWidth() * 0.78f));
        View start = FirefoxMods.find(activity, root, "homepageView");
        home = start != null && start.isShown();
        int margin = home ? px(10) : 0;
        travel = width + margin;
        Bitmap behind = null;
        if (home) {
            curved = false;
            r = Math.max(r, 28 * dp);
            behind = blurred();
            header = header & 0x00FFFFFF | 0xB8000000;
            rowColor = rowColor & 0x00FFFFFF | 0xA8000000;
        }
        final float corner = r;
        final boolean inward = curved;

        host = new FrameLayout(activity) {
            private float x, y;

            @Override
            public boolean onInterceptTouchEvent(MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    x = e.getX();
                    y = e.getY();
                }
                return e.getActionMasked() == MotionEvent.ACTION_MOVE
                        && x - e.getX() > px(12) && x - e.getX() > 1.5f * Math.abs(y - e.getY());
            }

            @Override
            public boolean onTouchEvent(MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_MOVE && x - e.getX() > px(12)) {
                    show(1 - (x - e.getX()) / width);
                } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                    // A drag closes past a quarter; a tap outside the drawer closes at once.
                    settle(progress > 0.75f && (x - e.getX() > px(12) || x < width));
                } else if (e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    settle(true);
                }
                return true;
            }
        };
        host.setElevation(16 * dp);

        scrim = new View(activity);
        scrim.setBackgroundColor(0x66000000);
        host.addView(scrim, -1, -1);

        panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        if (home) panel.setBackground(new Frost(behind, surface, margin, top + margin,
                root.getWidth(), root.getHeight()));
        else panel.setBackgroundColor(surface);
        panel.setClickable(true);
        panel.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                // Extending past an edge leaves those corners square.
                o.setRoundRect(home ? 0 : (int) -corner, inward ? (int) -corner : 0,
                        v.getWidth(), v.getHeight(), corner);
            }
        });
        panel.setClipToOutline(true);
        FrameLayout.LayoutParams card = new FrameLayout.LayoutParams(width, -1);
        card.leftMargin = card.topMargin = card.bottomMargin = margin;
        host.addView(panel, card);

        // The same inward curve as under the address bar, where drawer and bar meet.
        flare = new View(activity) {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            protected void onDraw(Canvas canvas) {
                paint.setColor(surface);
                Path path = new Path();
                path.moveTo(0, 0);
                path.lineTo(corner, 0);
                path.arcTo(new RectF(0, 0, 2 * corner, 2 * corner), 270, -90);
                path.close();
                canvas.drawPath(path, paint);
            }
        };
        if (inward) {
            FrameLayout.LayoutParams at = new FrameLayout.LayoutParams((int) corner, (int) corner);
            at.leftMargin = width;
            host.addView(flare, at);
        }

        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(px(18), px(16), px(14), px(14));
        head.setBackground(round(header, 24));
        if (flag("title", true)) head.addView(label("Bookmarks & Favorites", 20, onTonal));
        LinearLayout tools = new LinearLayout(activity);
        tools.setPadding(0, px(14), 0, 0);
        search = new EditText(activity);
        search.setSingleLine(true);
        search.setTextSize(15);
        search.setTextColor(text);
        search.setHintTextColor(mix(header, text, 0.6f));
        search.setHint("Search");
        search.setPadding(px(16), 0, px(16), 0);
        GradientDrawable field = round(Color.TRANSPARENT, 22);
        field.setStroke(px(1), mix(header, text, 0.5f));
        search.setBackground(field);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) { render(); }
            public void afterTextChanged(Editable s) {}
        });
        tools.addView(search, new LinearLayout.LayoutParams(0, px(42), 1));
        tools.addView(tool("M3 6h6l2 2h10v11H3z", "All folders", () -> {
            page = null;
            allFolders = !allFolders;
            folder = null;
            render();
        }));
        tools.addView(tool("M12 8a4M12 2v3M12 19v3M2 12h3M19 12h3M5 5l2 2"
                + "M17 17l2 2M5 19l2-2M17 7l2-2", "Settings", () -> open("settings")));
        head.addView(tools);
        LinearLayout.LayoutParams headAt = new LinearLayout.LayoutParams(-1, -2);
        headAt.setMargins(px(12), px(12), px(12), 0);
        panel.addView(head, headAt);

        ScrollView scroll = new ScrollView(activity);
        list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(px(12), px(8), px(12), px(8));
        scroll.addView(list);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout foot = new LinearLayout(activity);
        foot.setPadding(px(12), px(8), px(12), px(8));
        foot.addView(button("Add current", true, 1.5f, this::addCurrent));
        foot.addView(button("View all", false, 1f, () -> link("urls_bookmarks")));
        foot.addView(button("\u2699 Edit", false, 0.9f, () -> open("settings")));
        panel.addView(foot);

        FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(-1, -1);
        place.topMargin = top;
        place.bottomMargin = bottom;
        root.addView(host, place);
        progress = 0;
        folder = null;
        page = null;
        allFolders = false;
        render();
        show(0);
        load();
    }

    private TextView label(String value, int size, int color) {
        TextView v = new TextView(activity);
        v.setText(value);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        return v;
    }

    private View button(String name, boolean filled, float weight, Runnable action) {
        TextView v = label(name, 14, onTonal);
        v.setGravity(Gravity.CENTER);
        GradientDrawable back = round(filled ? header : surface, 24);
        if (!filled) back.setStroke(px(1), mix(surface, text, 0.4f));
        v.setBackground(press(back));
        v.setOnClickListener(x -> action.run());
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(0, px(44), weight);
        at.setMargins(px(3), 0, px(3), 0);
        v.setLayoutParams(at);
        return v;
    }

    /** A 44 dp icon button. The icon is SVG-like path data on a 24 grid. */
    private View tool(String data, String name, Runnable action) {
        ImageView v = new ImageView(activity);
        v.setImageDrawable(icon(data));
        v.setScaleType(ImageView.ScaleType.CENTER);
        v.setContentDescription(name);
        v.setBackground(press(round(mix(header, primary, 0.15f), 14)));
        v.setOnClickListener(x -> action.run());
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(px(42), px(42));
        at.leftMargin = px(8);
        v.setLayoutParams(at);
        return v;
    }

    /** Understands the few path commands used here: M, h, v, l, H, V, z and a full circle. */
    private Drawable icon(String data) {
        Path path = new Path();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("([MLlHhVvaz])([^MLlHhVvaz]*)")
                .matcher(data);
        float x = 0, y = 0;
        while (m.find()) {
            float[] n = new float[2];
            java.util.regex.Matcher number = java.util.regex.Pattern
                    .compile("-?\\d*\\.?\\d+").matcher(m.group(2));
            for (int i = 0; i < n.length && number.find(); i++) {
                n[i] = Float.parseFloat(number.group());
            }
            switch (m.group(1)) {
                case "M": path.moveTo(x = n[0], y = n[1]); continue;
                case "L": x = n[0]; y = n[1]; break;
                case "l": x += n[0]; y += n[1]; break;
                case "H": x = n[0]; break;
                case "h": x += n[0]; break;
                case "V": y = n[0]; break;
                case "v": y += n[0]; break;
                case "a": path.addCircle(x, y + n[0], n[0], Path.Direction.CW); continue;
                default: path.close(); continue;
            }
            path.lineTo(x, y);
        }
        ShapeDrawable d = new ShapeDrawable(new android.graphics.drawable.shapes.PathShape(path, 24, 24));
        Paint p = d.getPaint();
        p.setAntiAlias(true);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(onTonal);
        d.setIntrinsicWidth(px(20));
        d.setIntrinsicHeight(px(20));
        return d;
    }

    /** A small copy of the screen; stretched back up it reads as a blur. Null if it can't be made. */
    private Bitmap blurred() {
        try {
            Bitmap small = Bitmap.createBitmap(Math.max(1, root.getWidth() / 20),
                    Math.max(1, root.getHeight() / 20), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(small);
            canvas.scale(1 / 20f, 1 / 20f);
            root.draw(canvas);
            return small;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static final class Frost extends Drawable {
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Bitmap behind;
        private final int tint;
        private final Rect at;

        Frost(Bitmap behind, int surface, int left, int top, int width, int height) {
            this.behind = behind;
            // Without a picture of the wallpaper, stay mostly solid so text is readable.
            tint = surface & 0x00FFFFFF | (behind == null ? 0xE0000000 : 0x99000000);
            at = new Rect(-left, -top, width - left, height - top);
        }

        @Override
        public void draw(Canvas canvas) {
            if (behind != null) canvas.drawBitmap(behind, null, at, paint);
            canvas.drawColor(tint);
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

    // ---- Contents ----

    private void render() {
        if (list == null) return;
        list.removeAllViews();
        String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        if ("settings".equals(page) && query.isEmpty()) {
            settings();
        } else if ("folders".equals(page) && query.isEmpty()) {
            chooseFolders();
        } else if (!query.isEmpty()) {
            int count = 0;
            for (Item i : all()) {
                if (!i.folder && !isHidden(i) && (i.title + " " + i.url).toLowerCase(Locale.ROOT).contains(query)) {
                    link(i);
                    if (++count == 60) break;
                }
            }
            if (count == 0) note("No bookmarks match");
        } else if ("starred".equals(folder)) {
            row("‹  Starred", null, () -> { folder = null; render(); });
            for (Item i : saved("star")) link(i);
            if (saved("star").isEmpty()) note("Tap Add current to keep a page here");
        } else if (folder != null) {
            String up = null, name = "Folder";
            for (Item i : bookmarks) {
                if (i.id.equals(folder)) { up = i.parent; name = i.title; }
            }
            final String parent = up == null || up.startsWith("root") ? null : up;
            row("‹  " + name, null, () -> { folder = parent; render(); });
            for (Item i : bookmarks) {
                if (folder.equals(i.parent) && !isHidden(i)) entry(i);
            }
        } else if (allFolders) {
            for (Item i : bookmarks) if (i.folder && !isHidden(i)) entry(i);
        } else {
            favorites();
            if (flag("starred", true)) {
                row("★  Starred", "›", () -> { folder = "starred"; render(); });
            }
            for (Item i : bookmarks) {
                if (i.folder && !isHidden(i)
                        && (builtIn(i.id) != null || builtIn(i.parent) != null)) entry(i);
            }
            if (flag("recent", false)) {
                List<Item> recent = new ArrayList<>();
                for (Item i : bookmarks) if (!i.folder && !isHidden(i)) recent.add(i);
                Collections.sort(recent, (a, b) -> Long.compare(b.added, a.added));
                for (Item i : recent.subList(0, Math.min(8, recent.size()))) link(i);
            }
        }
    }

    // ---- Customizing ----

    private boolean flag(String key, boolean usual) {
        return activity.getSharedPreferences(PREFS, 0).getBoolean(key, usual);
    }

    private Set<String> hidden() {
        return new HashSet<>(activity.getSharedPreferences(PREFS, 0)
                .getStringSet("hidden", Collections.<String>emptySet()));
    }

    private void hide(String id, boolean hide) {
        Set<String> ids = hidden();
        if (hide) ids.add(id); else ids.remove(id);
        activity.getSharedPreferences(PREFS, 0).edit().putStringSet("hidden", ids).apply();
        render();
    }

    private Item byId(String id) {
        for (Item i : bookmarks) if (i.id.equals(id)) return i;
        return null;
    }

    /** Hidden itself, or inside a hidden folder. */
    private boolean isHidden(Item item) {
        Set<String> ids = hidden();
        if (ids.isEmpty()) return false;
        Item i = item;
        for (int depth = 0; i != null && i.id != null && depth < 32; depth++) {
            if (ids.contains(i.id)) return true;
            i = byId(i.parent);
        }
        return false;
    }

    private void open(String next) {
        search.setText("");
        page = next;
        render();
    }

    private void toggle(String title, String key, boolean usual) {
        row(title, flag(key, usual) ? "On" : "Off", () -> {
            activity.getSharedPreferences(PREFS, 0).edit()
                    .putBoolean(key, !flag(key, usual)).apply();
            // The title sits outside the list, so build the drawer again.
            if (key.equals("title") && prepare()) {
                open("settings");
                show(1);
            } else {
                render();
            }
        });
    }

    private void settings() {
        row("‹  Done", null, () -> open(null));
        toggle("Small icons", "small", true);
        toggle("Icon names", "names", true);
        toggle("Sidebar title", "title", true);
        toggle("Starred", "starred", true);
        toggle("Recent bookmarks", "recent", false);
        row("Choose folders", "›", () -> open("folders"));
        row("Show everything hidden", null, () -> {
            activity.getSharedPreferences(PREFS, 0).edit().remove("hidden").apply();
            render();
        });
        row("Restore starting favorites", null, () -> {
            activity.getSharedPreferences(PREFS, 0).edit().remove("fav").apply();
            open(null);
        });
        row("Sync", "›", () -> link("turn_on_sync"));
        row("Firefox settings", "›", () -> link("settings"));
    }

    private void chooseFolders() {
        row("‹  Choose folders", null, () -> open("settings"));
        Set<String> ids = hidden();
        for (Item i : bookmarks) {
            if (!i.folder) continue;
            Item up = byId(i.parent);
            boolean shown = !ids.contains(i.id);
            row(up == null ? i.title : i.title + "  (in " + up.title + ")", shown ? "✓" : "",
                    () -> hide(i.id, shown));
        }
    }

    /** What holding an icon or a row offers. */
    private void menu(Item i) {
        boolean favorite = false, starred = false;
        for (Item f : saved("fav")) favorite |= f.url.equals(i.url);
        for (Item f : saved("star")) starred |= f.url.equals(i.url);
        List<String> names = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        if (i.url != null) {
            boolean in = favorite;
            names.add(in ? "Remove from favorites" : "Add to favorites");
            actions.add(() -> change("fav", i, !in));
        }
        if (starred) {
            names.add("Remove from Starred");
            actions.add(() -> change("star", i, false));
        }
        if (i.id != null) {
            names.add("Hide from sidebar");
            actions.add(() -> hide(i.id, true));
        }
        new android.app.AlertDialog.Builder(activity).setTitle(i.title)
                .setItems(names.toArray(new String[0]), (d, which) -> actions.get(which).run())
                .show();
    }

    private void addFavorite() {
        String[] now = ShareRow.page();
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(24), px(8), px(24), 0);
        EditText name = new EditText(activity), address = new EditText(activity);
        name.setHint("Name");
        name.setSingleLine(true);
        address.setHint("Address");
        address.setSingleLine(true);
        address.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        if (now != null) {
            address.setText(now[0]);
            name.setText(now[1]);
        }
        box.addView(name);
        box.addView(address);
        new android.app.AlertDialog.Builder(activity).setTitle("Add favorite").setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Add", (d, which) -> {
                    String url = address.getText().toString().trim();
                    if (url.isEmpty()) return;
                    if (!url.contains("://")) url = "https://" + url;
                    String title = name.getText().toString().trim();
                    if (title.isEmpty()) title = String.valueOf(Uri.parse(url).getHost());
                    change("fav", new Item(title, url), true);
                }).show();
    }

    private static String builtIn(String id) {
        if (id == null) return null;
        switch (id) {
            case "mobile______": return "Mobile Bookmarks";
            case "toolbar_____": return "Bookmarks Toolbar";
            case "menu________": return "Bookmarks Menu";
            case "unfiled_____": return "Other Bookmarks";
            default: return null;
        }
    }

    private List<Item> all() {
        List<Item> found = new ArrayList<>(saved("star"));
        found.addAll(bookmarks);
        return found;
    }

    private void note(String message) {
        TextView v = label(message, 13, mix(surface, text, 0.65f));
        v.setSingleLine(false);
        v.setPadding(px(12), px(14), px(12), px(14));
        list.addView(v);
    }

    private TextView row(String title, String end, Runnable action) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(14), 0, px(16), 0);
        row.setBackground(press(round(rowColor, 14)));
        TextView name = label(title, 15, text);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        if (end != null) row.addView(label(end, 20, text));
        row.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-1, px(48));
        at.topMargin = px(6);
        list.addView(row, at);
        return name;
    }

    private void entry(Item i) {
        if (!i.folder) link(i);
        else {
            TextView name = row(i.title, "›", () -> { folder = i.id; allFolders = false; render(); });
            ((View) name.getParent()).setOnLongClickListener(v -> {
                menu(i);
                return true;
            });
        }
    }

    private void link(Item i) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(12), 0, px(12), 0);
        row.setBackground(press(round(Color.TRANSPARENT, 14)));
        row.addView(tile(i.url, flag("small", true) ? 22 : 28, 7));
        TextView name = label(i.title, 15, text);
        name.setPadding(px(12), 0, 0, 0);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        row.setOnClickListener(v -> visit(i.url));
        row.setOnLongClickListener(v -> {
            menu(i);
            return true;
        });
        list.addView(row, new LinearLayout.LayoutParams(-1, px(flag("small", true) ? 42 : 48)));
    }

    private void favorites() {
        LinearLayout heading = new LinearLayout(activity);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = label("Quick Favorites", 14, text);
        title.setPadding(px(10), 0, 0, 0);
        heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView plus = label("+", 22, onTonal);
        plus.setGravity(Gravity.CENTER);
        plus.setContentDescription("Add favorite");
        plus.setBackground(press(round(header, 16)));
        plus.setOnClickListener(v -> addFavorite());
        heading.addView(plus, new LinearLayout.LayoutParams(px(32), px(32)));
        list.addView(heading);
        boolean small = flag("small", true), names = flag("names", true);
        int columns = small ? 5 : 4;
        List<Item> items = saved("fav");
        LinearLayout line = null;
        for (int n = 0; n < items.size(); n++) {
            if (n % columns == 0) list.addView(line = new LinearLayout(activity));
            Item i = items.get(n);
            LinearLayout cell = new LinearLayout(activity);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(0, px(6), 0, px(6));
            cell.setContentDescription(i.title);
            cell.addView(tile(i.url, small ? 40 : 52, small ? 12 : 16));
            if (names) {
                TextView name = label(i.title, 11, text);
                name.setGravity(Gravity.CENTER);
                name.setPadding(px(2), px(4), px(2), 0);
                cell.addView(name, -1, -2);
            }
            cell.setOnClickListener(v -> visit(i.url));
            cell.setOnLongClickListener(v -> {
                menu(i);
                return true;
            });
            line.addView(cell, new LinearLayout.LayoutParams((width - px(24)) / columns, -2));
        }
    }

    /** The site's icon on a tonal square, or its first letter until the icon arrives. */
    private View tile(String url, int size, int radius) {
        String host = Uri.parse(url).getHost();
        String key = host == null ? url : host;
        String shown = key.startsWith("www.") ? key.substring(4) : key;
        TextView letter = label(shown.isEmpty() ? "?" : shown.substring(0, 1).toUpperCase(),
                size / 3 + 4, onTonal);
        letter.setGravity(Gravity.CENTER);
        ImageView image = new ImageView(activity);
        image.setPadding(px(size / 5f), px(size / 5f), px(size / 5f), px(size / 5f));
        FrameLayout tile = new FrameLayout(activity);
        tile.setBackground(round(mix(surface, primary, 0.12f), radius));
        tile.addView(letter, -1, -1);
        tile.addView(image, -1, -1);
        tile.setLayoutParams(new LinearLayout.LayoutParams(px(size), px(size)));
        Bitmap cached = ICONS.get(key);
        if (cached != null) {
            image.setImageBitmap(cached);
            letter.setVisibility(View.INVISIBLE);
        } else if (host != null && !ICONS.containsKey(key)) {
            ICONS.put(key, null); // Ask each site once.
            NET.execute(() -> {
                Bitmap icon = fetch("https://" + key + "/apple-touch-icon.png");
                if (icon == null) icon = fetch("https://" + key + "/favicon.ico");
                Bitmap got = icon;
                main.post(() -> {
                    if (got == null) return;
                    ICONS.put(key, got);
                    image.setImageBitmap(got);
                    letter.setVisibility(View.INVISIBLE);
                });
            });
        }
        return tile;
    }

    private static Bitmap fetch(String address) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
            c.setConnectTimeout(4000);
            c.setReadTimeout(4000);
            try (InputStream in = c.getInputStream()) {
                Bitmap b = BitmapFactory.decodeStream(in);
                return b == null || b.getWidth() <= 192 ? b
                        : Bitmap.createScaledBitmap(b, 128, 128, true);
            } finally {
                c.disconnect();
            }
        } catch (Exception e) {
            return null;
        }
    }

    // ---- Actions ----

    private void visit(String url) {
        settle(false);
        activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .setPackage(activity.getPackageName()));
    }

    /** Opens one of Firefox's own screens. The scheme differs between release channels. */
    private void link(String screen) {
        settle(false);
        for (String scheme : new String[] {"firefox", "fenix-nightly", "firefox-beta", "fenix"}) {
            try {
                activity.startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse(scheme + "://" + screen)).setPackage(activity.getPackageName()));
                return;
            } catch (android.content.ActivityNotFoundException ignored) {
                // Try the next channel's scheme.
            }
        }
    }

    private void addCurrent() {
        String[] page = ShareRow.page();
        if (page == null) {
            Toast.makeText(activity, "Open a website first", Toast.LENGTH_SHORT).show();
            return;
        }
        change("star", new Item(page[1].isEmpty() ? page[0] : page[1], page[0]), true);
    }

    /** The sidebar's own lists, stored as [title, url] pairs. */
    private List<Item> saved(String key) {
        String start = "[]";
        if (key.equals("fav")) {
            start = "[[\"Wikipedia\",\"https://wikipedia.org\"],[\"GitHub\",\"https://github.com\"],"
                    + "[\"Reddit\",\"https://www.reddit.com\"],[\"YouTube\",\"https://youtube.com\"],"
                    + "[\"MDN Web Docs\",\"https://developer.mozilla.org\"],"
                    + "[\"StackOverflow\",\"https://stackoverflow.com\"],"
                    + "[\"NYTimes\",\"https://www.nytimes.com\"],"
                    + "[\"DuckDuckGo\",\"https://duckduckgo.com\"]]";
        }
        List<Item> items = new ArrayList<>();
        try {
            JSONArray all = new JSONArray(
                    activity.getSharedPreferences(PREFS, 0).getString(key, start));
            for (int i = 0; i < all.length(); i++) {
                items.add(new Item(all.getJSONArray(i).getString(0), all.getJSONArray(i).getString(1)));
            }
        } catch (org.json.JSONException e) {
            android.util.Log.w("FirefoxMods", "Could not read the sidebar's list", e);
        }
        return items;
    }

    private void change(String key, Item item, boolean add) {
        JSONArray out = new JSONArray();
        for (Item i : saved(key)) {
            if (!i.url.equals(item.url)) out.put(new JSONArray().put(i.title).put(i.url));
        }
        if (add) out.put(new JSONArray().put(item.title).put(item.url));
        activity.getSharedPreferences(PREFS, 0).edit().putString(key, out.toString()).apply();
        Toast.makeText(activity, (add ? "Added to " : "Removed from ")
                + (key.equals("fav") ? "favorites" : "Starred"), Toast.LENGTH_SHORT).show();
        render();
    }

    /**
     * Reads Firefox's bookmarks from a copy. The live database is never opened here: a second
     * SQLite in the same process can drop Firefox's file locks. "cp" runs in its own process.
     */
    private void load() {
        DISK.execute(() -> {
            File from = new File(activity.getFilesDir(), "places.sqlite");
            if (!from.exists()) return;
            File dir = new File(activity.getCacheDir(), "fxmods_sidebar");
            dir.mkdirs();
            File copy = new File(dir, "places.copy");
            List<Item> found = new ArrayList<>();
            try {
                for (String end : new String[] {"", "-wal", "-shm"}) {
                    new File(copy.getPath() + end).delete();
                }
                copy(from, copy);
                File wal = new File(from.getPath() + "-wal");
                if (wal.exists()) copy(wal, new File(copy.getPath() + "-wal"));
                try (SQLiteDatabase db = SQLiteDatabase.openDatabase(copy.getPath(), null,
                        SQLiteDatabase.OPEN_READWRITE
                                | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
                     Cursor c = db.rawQuery("SELECT b.guid, p.guid, b.type, b.title, h.url,"
                             + " b.dateAdded FROM moz_bookmarks b"
                             + " JOIN moz_bookmarks p ON p.id = b.parent"
                             + " LEFT JOIN moz_places h ON h.id = b.fk"
                             + " WHERE b.type IN (1, 2) ORDER BY b.parent, b.position", null)) {
                    while (c.moveToNext()) {
                        Item i = new Item(c.getString(3), c.getString(4));
                        i.id = c.getString(0);
                        i.parent = c.getString(1);
                        i.folder = c.getInt(2) == 2;
                        i.added = c.getLong(5);
                        if (builtIn(i.id) != null) i.title = builtIn(i.id);
                        if (i.title == null || i.title.isEmpty()) i.title = i.folder ? "Folder" : i.url;
                        if (i.folder || i.url != null) found.add(i);
                    }
                }
                // Leave out empty desktop folders.
                Set<String> used = new HashSet<>();
                for (Item i : found) used.add(i.parent);
                for (Iterator<Item> it = found.iterator(); it.hasNext(); ) {
                    Item i = it.next();
                    if (builtIn(i.id) != null && !i.id.startsWith("mobile") && !used.contains(i.id)) {
                        it.remove();
                    }
                }
            } catch (Exception e) {
                android.util.Log.w("FirefoxMods", "Could not read bookmarks", e);
                return;
            }
            main.post(() -> whenStill(found));
        });
    }

    /** Never rebuilds the list in the middle of a slide, which would drop frames. */
    private void whenStill(List<Item> found) {
        if (running != null && running.isRunning() || progress > 0 && progress < 1) {
            main.postDelayed(() -> whenStill(found), 50);
            return;
        }
        bookmarks = found;
        render();
    }

    private static void copy(File from, File to) throws Exception {
        if (new ProcessBuilder("/system/bin/cp", from.getPath(), to.getPath()).start().waitFor() != 0) {
            throw new java.io.IOException("cp failed");
        }
    }
}
