package app.template.extension;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import android.content.Context;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.WeakHashMap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.ColorFilter;
import android.graphics.drawable.Drawable;

public final class FirefoxMods {
    private static final String PREFS = "firefox_mods";
    private static final String SHAPE = "shape";
    private static final String GAP = "bottom_gap";
    private static final String STYLE = "style";
    private static final String TRANSPARENCY = "transparency";
    private static final String WIDTH = "width";
    private static final String HEIGHT = "height";
    private static final String CORNERS = "corners";
    private static final String CORNER_STYLE = "corner_style";
    private static final String TINT = "tint";

    private static final String[] SHAPES = {"Pill", "Rounded", "Soft square", "Off (normal Firefox bar)"};
    private static final int[] CORNERS_DP = {40, 20, 10, 0};
    private static final String[] STYLES = {"Solid", "Tinted (wallpaper color)", "Glass look"};

    /** The settings each bar was last drawn with. */
    private static final WeakHashMap<View, String> APPLIED = new WeakHashMap<>();

    /** Called from HomeActivity.onCreate. */
    public static void install(final Activity activity) {
        // Post so that Firefox finishes setting up its window first.
        new Handler(Looper.getMainLooper()).post(() -> {
            // Firefox only shows this switch in Nightly, so turn the feature on here.
            activity.getSharedPreferences("fenix_preferences", Activity.MODE_PRIVATE)
                    .edit()
                    .putBoolean("pref_key_enable_menu_customization_screen", true)
                    .apply();

            View root = activity.getWindow().getDecorView();
            root.getViewTreeObserver().addOnPreDrawListener(() -> {
                style(activity, root);
                return true;
            });
        });
    }

    private static final WeakHashMap<View, Integer> HEIGHTS = new WeakHashMap<>();
    private static final WeakHashMap<View, Wedges> WEDGES = new WeakHashMap<>();

    private static View find(Activity activity, View root, String name) {
        int id = activity.getResources().getIdentifier(name, "id", activity.getPackageName());
        return id == 0 ? null : root.findViewById(id);
    }

    private static void style(Activity activity, View root) {
        SharedPreferences prefs = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
        corners(activity, root, prefs);

        View bar = find(activity, root, "navigation_bar");
        if (bar == null || !(bar.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) return;
        if (bar.getWidth() == 0 || bar.getHeight() == 0 || !(bar.getParent() instanceof View)) return;
        if (!HEIGHTS.containsKey(bar)) HEIGHTS.put(bar, bar.getHeight());

        // Fade out with Firefox's scroll animation, so no edge or gap strip stays on screen.
        bar.setAlpha((1f - prefs.getInt(TRANSPARENCY, 0) / 100f) * (1f - hidden(bar)));

        int shape = prefs.getInt(SHAPE, 0);
        int width = prefs.getInt(WIDTH, 92);
        int extra = prefs.getInt(HEIGHT, 0);
        int gap = prefs.getInt(GAP, 8);
        int look = prefs.getInt(STYLE, 1);
        int transparency = prefs.getInt(TRANSPARENCY, 0);
        int parent = ((View) bar.getParent()).getWidth();

        String wanted = shape + "," + width + "," + extra + "," + gap + "," + look + ","
                + transparency + "," + parent;
        if (wanted.equals(APPLIED.get(bar))) return;
        APPLIED.put(bar, wanted);

        boolean floating = CORNERS_DP[shape] > 0;
        float density = activity.getResources().getDisplayMetrics().density;
        final float radius = CORNERS_DP[shape] * density;
        bar.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        bar.setClipToOutline(floating);
        bar.setElevation(floating ? 6 * density : 0);
        bar.setForeground(floating ? overlay(activity, look, radius) : null);

        ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) bar.getLayoutParams();
        margins.leftMargin = margins.rightMargin = floating ? parent * (100 - width) / 200 : 0;
        margins.bottomMargin = floating ? (int) (gap * density) : 0;
        int change = (int) (extra * density);
        margins.height = change == 0 ? ViewGroup.LayoutParams.WRAP_CONTENT : HEIGHTS.get(bar) + change;
        // Keep the buttons in the middle of the taller or shorter bar.
        if (bar instanceof ViewGroup && ((ViewGroup) bar).getChildCount() > 0) {
            ((ViewGroup) bar).getChildAt(0).setTranslationY(change / 2f);
        }
        bar.setLayoutParams(margins);
    }

    /** How far Firefox has scrolled a toolbar away: 0 is fully shown, 1 is gone. */
    private static float hidden(View bar) {
        float moved = 0;
        for (View v = bar; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) {
            moved += v.getTranslationY();
        }
        return bar.getHeight() == 0 ? 0 : Math.min(1f, Math.abs(moved) / bar.getHeight());
    }

    /** A color of the accent palette, so our drawings match Firefox's menus. */
    private static int themed(Context context, int id, int fallback) {
        if (Build.VERSION.SDK_INT < 31) return fallback;
        try {
            if (!(Boolean) Class.forName("app.fxaccent.FxColors").getMethod("enabled").invoke(null)) {
                return fallback;
            }
            int color = (Integer) Class.forName("app.fxaccent.FxPalette")
                    .getMethod("color", int.class).invoke(null, id);
            return color != 0 ? color : context.getColor(id);
        } catch (Exception e) {
            return fallback;
        }
    }

    /** The toolbar background: surface container on Android 16+, neutral tone before. */
    private static int surface(Context context) {
        boolean night = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        int id = Build.VERSION.SDK_INT >= 36 ? (night ? 0x0106009b : 0x01060070)
                : (night ? 0x01060028 : 0x0106001f);
        return themed(context, id, night ? 0xFF1D1B1F : 0xFFFCFBFF);
    }

    private static final WeakHashMap<View, int[]> PADDINGS = new WeakHashMap<>();

    /** Rounds the address bar, or curves the web page next to it like a screen's corners. */
    private static void corners(Activity activity, View root, SharedPreferences prefs) {
        Wedges wedges = WEDGES.get(root);
        if (wedges == null) {
            wedges = new Wedges();
            WEDGES.put(root, wedges);
            ((ViewGroup) root).getOverlay().add(wedges);
        }
        View bar = find(activity, root, "composable_toolbar");
        float radius = prefs.getInt(CORNERS, 24) * activity.getResources().getDisplayMetrics().density;
        int design = prefs.getInt(CORNER_STYLE, 1);
        boolean curved = design == 1;
        if (bar == null || !bar.isShown() || bar.getHeight() == 0) {
            wedges.update(0, 0, 0, 0, false, 0);
            return;
        }
        int[] place = new int[2];
        bar.getLocationInWindow(place);
        float away = hidden(bar);
        // A toolbar scrolled off the top can have a negative position.
        final boolean top = place[1] < root.getHeight() / 2;
        float dp = activity.getResources().getDisplayMetrics().density;
        int color = surface(activity);

        String wanted = radius + "," + design + "," + top + "," + color;
        if (!wanted.equals(APPLIED.get(bar))) {
            APPLIED.put(bar, wanted);
            if (!PADDINGS.containsKey(bar)) {
                PADDINGS.put(bar, new int[] {bar.getPaddingLeft(), bar.getPaddingTop(),
                        bar.getPaddingRight(), bar.getPaddingBottom()});
            }
            int[] old = PADDINGS.get(bar);
            final boolean capsule = design == 2;
            final float round = design == 0 || capsule ? radius : 0;
            final int side = capsule ? (int) (8 * dp) : 0;
            final int edge = capsule ? (int) (2 * dp) : 0;
            // Move the address box and buttons inwards, so the corners do not cut them.
            int inset = side + (int) (Math.min(round, 22 * dp) * 0.4f);
            int space = capsule ? (int) (3 * dp) : 0;
            bar.setPadding(old[0] + inset, old[1] + space, old[2] + inset, old[3] + space);
            if (round > 0) bar.setBackgroundColor(color);
            bar.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    // Never more than half the height, or the corners eat the content.
                    int r = (int) Math.min(round, view.getHeight() / 2f - edge);
                    int extend = capsule ? 0 : r;
                    outline.setRoundRect(side, top ? edge - extend : edge, view.getWidth() - side,
                            view.getHeight() - edge + (top ? 0 : extend), r);
                }
            });
            bar.setClipToOutline(round > 0);
        }
        wedges.update(place[0], top ? place[1] + bar.getHeight() : place[1], bar.getWidth(),
                curved ? radius * (1f - away) : 0, top, color);
    }

    /** Two small corner pieces drawn just past the address bar. */
    private static final class Wedges extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private String last = "";
        private float x, y, w, r;
        private boolean top;

        void update(float x, float y, float w, float r, boolean top, int color) {
            String next = x + "," + y + "," + w + "," + r + "," + top + "," + color;
            if (next.equals(last)) return;
            last = next;
            this.x = x;
            this.y = y;
            this.w = w;
            this.r = r;
            this.top = top;
            paint.setColor(color);
            setBounds(0, 0, 10000, 10000);
            invalidateSelf();
        }

        @Override
        public void draw(Canvas canvas) {
            if (r > 0) draw(canvas, paint, x, y, w, r, top);
        }

        static void draw(Canvas canvas, Paint paint, float x, float y, float w, float r, boolean top) {
            float a = top ? y : y - 2 * r;
            Path path = new Path();
            path.moveTo(x, y);
            path.lineTo(x + r, y);
            path.arcTo(new RectF(x, a, x + 2 * r, a + 2 * r), top ? 270 : 90, top ? -90 : 90);
            path.close();
            path.moveTo(x + w, y);
            path.lineTo(x + w - r, y);
            path.arcTo(new RectF(x + w - 2 * r, a, x + w, a + 2 * r), top ? 270 : 90, top ? 90 : -90);
            path.close();
            canvas.drawPath(path, paint);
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

    /** A small drawing of the browser that follows the current settings. */
    private static final class Preview extends View {
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Preview(Context context, SharedPreferences prefs) {
            super(context);
            this.prefs = prefs;
        }

        /** An approximation of the tint, for the preview only. */
        private static int tinted(int base, int accent, int level) {
            float part = new float[] {0f, 0.08f, 0.16f, 0.26f}[level];
            int out = 0xFF000000;
            for (int shift = 0; shift <= 16; shift += 8) {
                int from = (base >> shift) & 0xFF, to = (accent >> shift) & 0xFF;
                out |= (int) (from + (to - from) * part) << shift;
            }
            return out;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float dp = getResources().getDisplayMetrics().density;
            float w = getWidth(), h = getHeight();
            paint.setColor(0xFF6F8FB0);
            canvas.drawRect(0, 0, w, h, paint);

            // Address bar.
            float top = 40 * dp;
            float r = prefs.getInt(CORNERS, 24) * dp;
            int base = surface(getContext());
            int accent = Build.VERSION.SDK_INT >= 31
                    ? themed(getContext(), android.R.color.system_accent1_300, 0xFF8AB4F8) : 0xFF8AB4F8;
            int design = prefs.getInt(CORNER_STYLE, 1);
            r = Math.min(r, top / 2);
            paint.setColor(base);
            if (design == 1) {
                canvas.drawRect(0, 0, w, top, paint);
                Wedges.draw(canvas, paint, 0, top, w, r, true);
            } else if (design == 2) {
                canvas.drawRoundRect(new RectF(8 * dp, 3 * dp, w - 8 * dp, top), r, r, paint);
            } else if (design == 3) {
                canvas.drawRect(0, 0, w, top, paint);
            } else {
                canvas.drawRoundRect(new RectF(0, -r, w, top), r, r, paint);
            }
            paint.setColor((accent & 0x00FFFFFF) | 0x40000000);
            canvas.drawRoundRect(new RectF(24 * dp, 7 * dp, w - 24 * dp, top - 5 * dp),
                    14 * dp, 14 * dp, paint);

            // A sample of the three-dot menu in the chosen tint.
            paint.setColor(tinted(base, accent, prefs.getInt(TINT, 2)));
            canvas.drawRoundRect(new RectF(w * 0.45f, top + 10 * dp, w - 12 * dp, top + 70 * dp),
                    12 * dp, 12 * dp, paint);
            paint.setColor(accent);
            for (int i = 0; i < 3; i++) {
                float y = top + (24 + 16 * i) * dp;
                canvas.drawRoundRect(new RectF(w * 0.5f, y, w - 30 * dp, y + 5 * dp),
                        3 * dp, 3 * dp, paint);
            }

            // Navigation bar.
            int shape = prefs.getInt(SHAPE, 0);
            boolean floating = CORNERS_DP[shape] > 0;
            float side = floating ? w * (100 - prefs.getInt(WIDTH, 92)) / 200 : 0;
            float bottom = h - (floating ? prefs.getInt(GAP, 8) * dp : 0);
            float height = (48 + prefs.getInt(HEIGHT, 0)) * dp;
            float round = Math.min(CORNERS_DP[shape] * dp, height / 2);
            RectF bar = new RectF(side, bottom - height, w - side, bottom);
            paint.setColor(tinted(surface(getContext()), accent, prefs.getInt(TINT, 2)));
            paint.setAlpha(255 - prefs.getInt(TRANSPARENCY, 0) * 255 / 100);
            canvas.drawRoundRect(bar, round, round, paint);
            int look = prefs.getInt(STYLE, 1);
            if (floating && look > 0) {
                paint.setColor(look == 1 ? 0x228AB4F8 : 0x24FFFFFF);
                canvas.drawRoundRect(bar, round, round, paint);
            }
            paint.setColor(0xFFFFFFFF);
            paint.setTextSize(18 * dp);
            paint.setTextAlign(Paint.Align.CENTER);
            String[] icons = {"\u2039", "\u203A", "+", "\u25A2", "\u22EE"};
            for (int i = 0; i < icons.length; i++) {
                canvas.drawText(icons[i], bar.left + bar.width() * (i + 0.5f) / icons.length,
                        bar.centerY() + 6 * dp, paint);
            }
        }
    }

    /** A see-through layer drawn over the bar. */
    private static GradientDrawable overlay(Activity activity, int look, float radius) {
        if (look == 0) return null;
        GradientDrawable layer = new GradientDrawable();
        layer.setCornerRadius(radius);
        if (look == 2) {
            // A light reflection from the top. This is not a real blur.
            layer.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
            layer.setColors(new int[] {0x38FFFFFF, 0x0AFFFFFF, 0x1AFFFFFF});
        } else {
            int color = Build.VERSION.SDK_INT >= 31
                    ? activity.getColor(android.R.color.system_accent1_300)
                    : 0x808080;
            layer.setColor((color & 0x00FFFFFF) | 0x22000000);
        }
        return layer;
    }

    /** Shows one option as a dialog over Firefox's settings, or picks a wallpaper. */
    public static final class OptionActivity extends Activity {
        private static final int PICK = 1;

        @Override
        protected void onCreate(Bundle state) {
            super.onCreate(state);
            String option = getIntent().getAction();
            if (option == null) {
                finish();
            } else if (option.equals("wallpaper")) {
                if (state != null) return;
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("image/*");
                startActivityForResult(intent, PICK);
            } else if (option.equals("remove_wallpaper")) {
                restore();
                Toast.makeText(this, "Removed. Force stop Firefox, open it and pick a wallpaper again.",
                        Toast.LENGTH_LONG).show();
                finish();
            } else {
                edit(option);
            }
        }

        private AlertDialog.Builder dialog(String title) {
            int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            int theme = night == Configuration.UI_MODE_NIGHT_YES
                    ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                    : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
            return new AlertDialog.Builder(this, theme)
                    .setTitle(title)
                    .setOnDismissListener(d -> finish());
        }

        private void edit(String key) {
            SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
            String title;
            String[] names = null;
            int min = 0, max = 0, fallback = 0;
            if (key.equals(SHAPE)) {
                title = "Bar shape";
                names = SHAPES;
            } else if (key.equals(STYLE)) {
                title = "Bar style";
                names = STYLES;
                fallback = 1;
            } else if (key.equals(CORNER_STYLE)) {
                title = "Address bar design";
                names = new String[] {"Rounded edge", "Curved into the page", "Floating capsule", "Flat"};
                fallback = 1;
            } else if (key.equals(TINT)) {
                title = "Menu and bar color";
                names = new String[] {"Firefox gray", "Soft accent", "Strong accent", "Full accent"};
                fallback = 2;
            } else if (key.equals(WIDTH)) {
                title = "Bar width (%)";
                min = 60;
                max = 100;
                fallback = 92;
            } else if (key.equals(HEIGHT)) {
                title = "Bar height (change)";
                min = -8;
                max = 16;
            } else if (key.equals(GAP)) {
                title = "Bottom gap";
                max = 32;
                fallback = 8;
            } else if (key.equals(CORNERS)) {
                title = "Address bar corner size";
                max = 40;
                fallback = 24;
            } else {
                title = "Bar transparency (%)";
                max = 60;
            }

            AlertDialog.Builder builder = dialog(title);
            Context context = builder.getContext();
            float dp = getResources().getDisplayMetrics().density;
            LinearLayout layout = new LinearLayout(context);
            layout.setOrientation(LinearLayout.VERTICAL);
            int pad = (int) (20 * dp);
            layout.setPadding(pad, pad / 2, pad, 0);
            final Preview preview = new Preview(context, prefs);
            layout.addView(preview, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, (int) (180 * dp)));

            if (names != null) {
                RadioGroup group = new RadioGroup(context);
                for (int i = 0; i < names.length; i++) {
                    RadioButton button = new RadioButton(context);
                    button.setText(names[i]);
                    button.setId(i + 1);
                    group.addView(button);
                }
                group.check(prefs.getInt(key, fallback) + 1);
                group.setOnCheckedChangeListener((g, id) -> {
                    prefs.edit().putInt(key, id - 1).apply();
                    preview.invalidate();
                });
                layout.addView(group);
            } else {
                final int low = min;
                TextView label = new TextView(context);
                label.setText(String.valueOf(prefs.getInt(key, fallback)));
                SeekBar seek = new SeekBar(context);
                seek.setMax(max - low);
                seek.setProgress(prefs.getInt(key, fallback) - low);
                seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                        label.setText(String.valueOf(value + low));
                        prefs.edit().putInt(key, value + low).apply();
                        preview.invalidate();
                    }

                    @Override
                    public void onStartTrackingTouch(SeekBar bar) {}

                    @Override
                    public void onStopTrackingTouch(SeekBar bar) {}
                });
                layout.addView(label);
                layout.addView(seek);
            }
            ScrollView scroll = new ScrollView(context);
            scroll.addView(layout);
            if (key.equals(TINT)) {
                builder.setMessage("Tap Customize > Update colors afterwards to apply.");
            }
            builder.setView(scroll).setPositiveButton("Done", null).show();
        }

        @Override
        protected void onActivityResult(int request, int result, Intent data) {
            super.onActivityResult(request, result, data);
            if (request != PICK || result != RESULT_OK || data == null || data.getData() == null) {
                finish();
                return;
            }
            final Uri uri = data.getData();
            new Thread(() -> {
                final String message = save(uri);
                runOnUiThread(() -> {
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                    finish();
                });
            }).start();
        }

        /** Puts Firefox's own wallpaper pictures back. */
        private void restore() {
            SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
            File[] folders = new File(getFilesDir(), "wallpapers").listFiles(File::isDirectory);
            if (folders == null) return;
            // The old version overwrote every wallpaper without a backup. Delete those
            // once, so that Firefox downloads them again when they are selected.
            boolean repaired = prefs.getBoolean("repaired", false);
            for (File folder : folders) {
                for (String name : new String[] {"portrait.png", "landscape.png", "thumbnail.png"}) {
                    File file = new File(folder, name);
                    File backup = new File(folder, name + ".orig");
                    if (backup.exists()) {
                        file.delete();
                        backup.renameTo(file);
                    } else if (!repaired && !name.equals("thumbnail.png")) {
                        file.delete();
                    }
                }
            }
            prefs.edit().putBoolean("repaired", true).apply();
        }

        /** Puts the picture in the selected wallpaper's place only, keeping a backup. */
        private String save(Uri uri) {
            try {
                String current = getSharedPreferences("fenix_preferences", MODE_PRIVATE)
                        .getString("pref_key_current_wallpaper", "");
                File folder = new File(new File(getFilesDir(), "wallpapers"), current);
                if (current.isEmpty() || !folder.isDirectory()) {
                    return "First choose any picture wallpaper inside Firefox, then try again.";
                }

                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    BitmapFactory.decodeStream(in, null, options);
                }
                options.inSampleSize = 1;
                while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 3000) {
                    options.inSampleSize *= 2;
                }
                options.inJustDecodeBounds = false;

                Bitmap bitmap;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    bitmap = BitmapFactory.decodeStream(in, null, options);
                }
                if (bitmap == null) return "Could not read that picture.";

                restore();
                // A small copy, so the wallpaper grid shows a preview of your picture.
                float scale = Math.min(1f, 400f / Math.max(bitmap.getWidth(), bitmap.getHeight()));
                Bitmap thumbnail = Bitmap.createScaledBitmap(bitmap,
                        Math.max(1, Math.round(bitmap.getWidth() * scale)),
                        Math.max(1, Math.round(bitmap.getHeight() * scale)), true);

                write(folder, "portrait.png", bitmap);
                write(folder, "landscape.png", bitmap);
                write(folder, "thumbnail.png", thumbnail);
                return "Saved. Force stop Firefox and open it again.";
            } catch (Exception e) {
                return "Failed: " + e.getMessage();
            }
        }

        private void write(File folder, String name, Bitmap bitmap) throws java.io.IOException {
            File file = new File(folder, name);
            File backup = new File(folder, name + ".orig");
            if (file.exists() && !backup.exists()) file.renameTo(backup);
            try (OutputStream out = new FileOutputStream(file)) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
        }
    }
}
