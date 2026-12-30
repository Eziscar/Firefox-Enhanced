package app.template.extension;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;

/** A live, scaled drawing of the browser's home page with the current settings applied. */
final class Mock extends View implements SharedPreferences.OnSharedPreferenceChangeListener {
    static final int PORTRAIT = 0, LANDSCAPE = 1, SIDEBAR = 2;
    private final int kind;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final SharedPreferences mods, side, firefox;
    private float u;
    private Canvas c;

    Mock(Context context, int kind) {
        super(context);
        this.kind = kind;
        mods = context.getSharedPreferences("firefox_mods", 0);
        side = context.getSharedPreferences("fxmods_sidebar", 0);
        firefox = context.getSharedPreferences("fenix_preferences", 0);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        for (SharedPreferences p : new SharedPreferences[] {mods, side, firefox}) {
            p.registerOnSharedPreferenceChangeListener(this);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        for (SharedPreferences p : new SharedPreferences[] {mods, side, firefox}) {
            p.unregisterOnSharedPreferenceChangeListener(this);
        }
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
        invalidate();
    }

    private void box(float l, float t, float r, float b, float radius, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        c.drawRoundRect(l * u, t * u, r * u, b * u, radius * u, radius * u, paint);
    }

    private void word(String text, float x, float y, float size, int color, Paint.Align align) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setTextSize(size * u);
        paint.setTextAlign(align);
        c.drawText(text, x * u, y * u, paint);
    }

    /** Firefox's buttons as line drawings: 0 back, 1 forward, 2 home, 3 tabs, 4 menu. */
    private void button(int which, float x, float y, int color) {
        paint.setColor(color);
        paint.setStrokeWidth(2 * u);
        paint.setStyle(Paint.Style.STROKE);
        Path p = new Path();
        if (which < 2) {
            float d = which == 0 ? -1 : 1;
            p.moveTo((x - 8 * d) * u, y * u);
            p.lineTo((x + 8 * d) * u, y * u);
            p.moveTo((x + d) * u, (y - 7) * u);
            p.lineTo((x + 8 * d) * u, y * u);
            p.lineTo((x + d) * u, (y + 7) * u);
        } else if (which == 2) {
            p.moveTo((x - 8) * u, (y - 1) * u);
            p.lineTo(x * u, (y - 8) * u);
            p.lineTo((x + 8) * u, (y - 1) * u);
            p.lineTo((x + 8) * u, (y + 8) * u);
            p.lineTo((x - 8) * u, (y + 8) * u);
            p.close();
        } else if (which == 3) {
            p.addRoundRect((x - 8) * u, (y - 8) * u, (x + 8) * u, (y + 8) * u, 3 * u, 3 * u,
                    Path.Direction.CW);
            word("1", x, y + 4, 11, color, Paint.Align.CENTER);
            paint.setStyle(Paint.Style.STROKE);
        } else {
            paint.setStyle(Paint.Style.FILL);
            for (int i = -1; i < 2; i++) c.drawCircle(x * u, (y + 6 * i) * u, 2 * u, paint);
            return;
        }
        c.drawPath(p, paint);
    }

    @Override
    protected void onMeasure(int width, int height) {
        setMeasuredDimension(MeasureSpec.getSize(width), MeasureSpec.getSize(height));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        c = canvas;
        boolean wide = kind == LANDSCAPE;
        float w = wide ? 720 : 360, h = wide ? 340 : 640;
        u = Math.min(getWidth() / w, getHeight() / h);
        if (u <= 0) return;
        c.save();
        c.translate((getWidth() - w * u) / 2, (getHeight() - h * u) / 2);
        Path screen = new Path();
        screen.addRoundRect(0, 0, w * u, h * u, 24 * u, 24 * u, Path.Direction.CW);
        c.clipPath(screen);
        Context x = getContext();
        boolean night = Reflect.night(x);
        int text = night ? 0xFFE6E1E5 : 0xFF1D1B20;
        int page = Reflect.system(x, night ? "system_accent2_900" : "system_accent2_50",
                night ? 0xFF1C1B22 : 0xFFF9F9FB);
        int surface = FirefoxMods.surfaceOf(x);
        int field = Reflect.system(x, night ? "system_accent2_800" : "system_accent2_100",
                night ? 0xFF2B2A33 : 0xFFF0F0F4);
        int accent = Reflect.system(x, night ? "system_accent1_200" : "system_accent1_600",
                0xFF7B61FF);
        box(0, 0, w, h, 0, page);

        // Address bar, its corners and the loading bar.
        float top = 56;
        float corner = mods.getInt("corners", 24);
        int design = mods.getInt("corner_style", 1);
        box(0, 0, w, top, 0, surface);
        box(16, 8, w - (wide && mods.getInt("shape", 0) == 3 ? 150 : 16), 48, corner, field);
        word("Search or enter address", 48, 33, 14, text, Paint.Align.LEFT);
        if (design == 1) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(surface);
            FirefoxMods.Wedges.draw(c, paint, 0, top * u, w * u, corner * u, true);
        }
        int progress = mods.getInt("progress", 0);
        float thick = mods.getInt("progress_width", progress == 0 ? 30 : 20) / 10f;
        float edge = design == 1 ? corner * u : 0;
        if (progress == 0) LoadingBar.line(c, edge, top * u, w * u - 2 * edge, 0, false, accent, -thick, thick, 60);
        if (progress == 1) LoadingBar.line(c, 0, top * u, w * u, edge, true, accent, 0, thick, 60);
        RectF box = new RectF(16 * u, 8 * u, (w - 16) * u, 48 * u);
        if (progress == 2) LoadingBar.around(c, box, accent, thick, 60);
        if (progress == 3) LoadingBar.inside(c, box, accent, thick, 60);

        // Home page: logo, name and shortcuts.
        Drawable logo = x.getApplicationInfo().loadIcon(x.getPackageManager());
        float middle = w / 2, y = wide ? 80 : 110;
        logo.setBounds((int) ((middle - 80) * u), (int) (y * u), (int) ((middle - 36) * u),
                (int) ((y + 44) * u));
        logo.draw(c);
        word("Firefox", middle - 26, y + 33, 30, text, Paint.Align.LEFT);
        if (firefox.getBoolean("pref_key_show_top_sites", true)) {
            String[] names = {"Wikipedia", "YouTube", "GitHub", "Reddit", "Mozilla", "News", "Maps", "Mail"};
            int columns = wide ? 8 : 4;
            float cell = (wide ? 560 : 328) / (float) columns;
            float start = middle - cell * columns / 2;
            for (int i = 0; i < 8; i++) {
                float cx = start + cell * (i % columns + 0.5f);
                float cy = y + (wide ? 100 : 130) + i / columns * 92;
                if (mods.getBoolean("shortcut_back", true)) box(cx - 28, cy - 28, cx + 28, cy + 28, 28, field);
                box(cx - 16, cy - 16, cx + 16, cy + 16, 8, accent);
                word(names[i].substring(0, 1), cx, cy + 6, 16, page, Paint.Align.CENTER);
                if (mods.getBoolean("shortcut_labels", true)) {
                    word(names[i], cx, cy + 46, 12, text, Paint.Align.CENTER);
                }
            }
        }

        // Navigation.
        int shape = mods.getInt("shape", 0);
        int type = mods.getInt("landscape", 2);
        float gap = mods.getInt("bottom_gap", 8);
        float round = shape == 2 ? 14 : 26;
        if (wide && shape == 3) {
            int[] icons = {0, 1, 3, 4};
            for (int i = 0; i < 4; i++) button(icons[i], w - 120 + i * 32, 28, text);
        } else if (wide && type == 2) {
            box(0, h - 56, w, h, 0, surface);
            for (int i = 0; i < 5; i++) button(i, 36 + i * (w - 72) / 4, h - 28, text);
        } else if (wide) {
            float t = h - gap - 52;
            if (type == 0) {
                box(w - 280, t, w - 12, h - gap, round, field);
                for (int i = 0; i < 5; i++) button(i, w - 244 + i * 49, t + 26, text);
            } else {
                box(12, t, 166, h - gap, round, field);
                box(w - 126, t, w - 12, h - gap, round, field);
                for (int i = 0; i < 3; i++) button(i, 40 + i * 49, t + 26, text);
                for (int i = 3; i < 5; i++) button(i, w - 98 + (i - 3) * 56, t + 26, text);
            }
        } else {
            boolean floating = shape != 3;
            float inset = floating ? w * (100 - mods.getInt("width", 92)) / 200 : 0;
            float tall = 52 + mods.getInt("height", 0);
            float bottom = h - (floating ? gap : 0);
            float r = floating ? Math.min(round, tall / 2) : 0;
            box(inset, bottom - tall, w - inset, bottom, r, surface);
            int look = mods.getInt("style", 0);
            if (floating && look == 1) box(inset, bottom - tall, w - inset, bottom, r, accent & 0x33FFFFFF);
            if (floating && look == 2) {
                SearchWidget.frame(c, x, new RectF(inset * u, (bottom - tall) * u,
                        (w - inset) * u, bottom * u), r * u);
            }
            float from = inset + 32, step = (w - 2 * from) / 4;
            for (int i = 0; i < 5; i++) button(i, from + i * step, bottom - tall / 2, text);
        }

        if (kind == SIDEBAR && side.getBoolean("enabled", true)) sidebar(w, h, corner, surface, field, text, accent);
        c.restore();
    }

    private void sidebar(float w, float h, float corner, int surface, int field, int text, int accent) {
        boolean right = side.getBoolean("right", false);
        box(0, 0, w, h, 0, 0x66000000);
        float l = right ? w - 260 : 0;
        box(l, 0, l + 260, h, corner, surface);
        word("Bookmarks", l + 20, 50, 24, text, Paint.Align.LEFT);
        float y = 74;
        if (side.getBoolean("favorites", true)) {
            for (int i = 0; i < 4; i++) {
                float x = l + 20 + i * 58;
                if (side.getBoolean("icon_back", false)) box(x, y, x + 46, y + 46, corner / 2, field);
                box(x + 9, y + 9, x + 37, y + 37, 8, accent);
            }
            y += 66;
        }
        String[] rows = {"Reading list", "Recipes", "Work", "Travel", "Music"};
        for (String row : rows) {
            box(l + 12, y, l + 248, y + 50, Math.min(corner, 25), field);
            word(row, l + 28, y + 31, 15, text, Paint.Align.LEFT);
            y += 54;
        }
        box(l + 16, h - 68, l + 130, h - 20, corner, accent);
        word("+ Add", l + 73, h - 38, 15, surface, Paint.Align.CENTER);
    }
}
