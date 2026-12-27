package app.template.extension;

import android.app.Application;
import android.content.Context;
import android.graphics.*;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;

/**
 * Draws shortcut icons. A copy of each icon is saved, and shown at once on the next start.
 * The logo is drawn alone, with any plain tile behind it taken away. Only artwork that has no
 * plain background to remove (gradients, photos) is cut to a circle.
 */
public final class Shortcuts {
    private Shortcuts() {}

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final HashMap<String, Icon> MEMORY = new HashMap<>();
    private static final HashSet<String> REFRESHED = new HashSet<>();
    private static final long WEEK = 7L * 24 * 60 * 60 * 1000;
    private static final int LARGEST = 192;

    /** What one place in the grid keeps between redraws. */
    private static final class Slot {
        String url;
        float size;
        IconView view;
    }

    /** The composer's "remembered value" methods. The patch replaces the empty texts. */
    private static String composerRead() {
        return "";
    }

    private static String composerWrite() {
        return "";
    }

    /** Takes the place of Firefox's own icon drawing. */
    public static void icon(String url, float size, Object composer) {
        Slot slot = slot(composer);
        slot.url = url;
        slot.size = size;
        if (slot.view != null) slot.view.show(url, size);
        Compose.view(composer, context -> {
            slot.view = new IconView(context);
            slot.view.show(slot.url, slot.size);
            return slot.view;
        });
    }

    /** Compose's "remember", so that a place reused for another site gets the new icon. */
    private static Slot slot(Object composer) {
        try {
            Method read = composer.getClass().getMethod(composerRead());
            read.setAccessible(true);
            Object kept = read.invoke(composer);
            if (kept instanceof Slot) return (Slot) kept;
            Slot slot = new Slot();
            Method write = composer.getClass().getMethod(composerWrite(), Object.class);
            write.setAccessible(true);
            write.invoke(composer, slot);
            return slot;
        } catch (Exception e) {
            android.util.Log.w("FirefoxMods", "Could not keep a shortcut icon", e);
            return new Slot();
        }
    }

    private static final class Icon {
        Bitmap bitmap;
        /** Artwork that fills its square and has no plain background to take away. */
        boolean filled;
        /** A plain one-color logo that is very light or very dark. */
        boolean pale, deep;
    }

    private static final class IconView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private String url = "";
        private float size;
        private Icon icon;

        IconView(Context context) {
            super(context);
        }

        void show(String address, float dp) {
            if (size != dp) {
                size = dp;
                requestLayout();
            }
            if (address == null || address.equals(url)) return;
            url = address;
            icon = saved(getContext(), address);
            invalidate();
            File file = file(getContext(), address);
            boolean old = System.currentTimeMillis() - file.lastModified() > WEEK;
            if (icon == null || (old && REFRESHED.add(address))) load(this, address);
        }

        @Override
        protected void onMeasure(int width, int height) {
            int px = Math.round(size * getResources().getDisplayMetrics().density);
            setMeasuredDimension(resolveSize(px, width), resolveSize(px, height));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (icon == null) return;
            float side = Math.min(getWidth(), getHeight());
            float x = getWidth() / 2f, y = getHeight() / 2f;
            Bitmap bitmap = icon.bitmap;
            // A circle for full artwork; more room around a bare logo.
            float wanted = side * (icon.filled ? 0.75f : 0.64f);
            float scale = icon.filled
                    ? wanted / Math.min(bitmap.getWidth(), bitmap.getHeight())
                    : wanted / Math.max(bitmap.getWidth(), bitmap.getHeight());
            Matrix place = new Matrix();
            place.setScale(scale, scale);
            place.postTranslate(x - bitmap.getWidth() * scale / 2,
                    y - bitmap.getHeight() * scale / 2);
            if (icon.filled) {
                BitmapShader shader =
                        new BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                shader.setLocalMatrix(place);
                paint.setColorFilter(null);
                paint.setShader(shader);
                canvas.drawCircle(x, y, wanted / 2, paint);
            } else {
                boolean night = Reflect.night(getContext());
                // White on a light page, or black on a dark one, would be invisible.
                boolean tint = night ? icon.deep : icon.pale;
                paint.setShader(null);
                paint.setColorFilter(tint ? new PorterDuffColorFilter(
                        night ? 0xFFE6E1E5 : 0xFF1D1B20, PorterDuff.Mode.SRC_IN) : null);
                canvas.drawBitmap(bitmap, place, paint);
            }
        }
    }

    private static File file(Context context, String url) {
        return new File(new File(context.getFilesDir(), "fxmods_icons"),
                Integer.toHexString(url.hashCode()) + "_" + url.length() + ".png");
    }

    /** The saved copy. Read right away: the files are tiny, and waiting would show a gap. */
    private static Icon saved(Context context, String url) {
        Icon icon = MEMORY.get(url);
        if (icon != null) return icon;
        File file = file(context, url);
        if (!file.exists()) return null;
        Bitmap bitmap = BitmapFactory.decodeFile(file.getPath());
        if (bitmap == null) return null;
        icon = prepare(bitmap);
        MEMORY.put(url, icon);
        return icon;
    }

    /**
     * Asks Firefox's own icon loader. Its class names change every build, so members are found
     * by their types: one method starts a full load, another reads what is already in memory.
     */
    private static void load(IconView view, String url) {
        try {
            Application app = Reflect.app();
            Object loader = app.getClass().getMethod("provideFaviconLoader").invoke(app);
            Method fromMemory = null, start = null, sizes = null;
            for (Method method : loader.getClass().getDeclaredMethods()) {
                if (method.getParameterTypes().length != 2) continue;
                if (bitmapField(method.getReturnType()) != null) fromMemory = method;
            }
            Class<?> request = fromMemory.getParameterTypes()[0];
            Class<?> dimensions = fromMemory.getParameterTypes()[1];
            for (Method method : loader.getClass().getDeclaredMethods()) {
                Class<?>[] types = method.getParameterTypes();
                if (types.length == 1 && types[0] == request
                        && method.getReturnType() == dimensions) sizes = method;
                if (types.length == 2 && types[0] == request && types[1] == dimensions
                        && method.getReturnType() != fromMemory.getReturnType()) start = method;
            }
            Object asked = null;
            for (Constructor<?> create : request.getDeclaredConstructors()) {
                Class<?>[] types = create.getParameterTypes();
                if (types.length == 6 && types[0] == String.class && types[5] == int.class) {
                    create.setAccessible(true);
                    // The last number leaves size, resources, color and privacy at their defaults.
                    asked = create.newInstance(url, null, null, null, false, 30);
                }
            }
            fromMemory.setAccessible(true);
            sizes.setAccessible(true);
            start.setAccessible(true);
            Object wanted = sizes.invoke(loader, asked);
            start.invoke(loader, asked, wanted);
            await(view, url, loader, fromMemory, asked, wanted, 0);
        } catch (Exception e) {
            android.util.Log.w("FirefoxMods", "Could not load a shortcut icon", e);
            fallback(view, url);
        }
    }

    private static void await(IconView view, String url, Object loader, Method fromMemory,
            Object request, Object size, int tries) {
        MAIN.postDelayed(() -> {
            try {
                Object result = fromMemory.invoke(loader, request, size);
                Bitmap bitmap = result == null ? null
                        : (Bitmap) bitmapField(result.getClass()).get(result);
                if (bitmap != null) {
                    arrived(view, url, bitmap);
                } else if (tries < 60) {
                    await(view, url, loader, fromMemory, request, size, tries + 1);
                } else {
                    fallback(view, url);
                }
            } catch (Exception e) {
                android.util.Log.w("FirefoxMods", "Could not read a shortcut icon", e);
                fallback(view, url);
            }
        }, tries < 10 ? 50 : 250);
    }

    private static Field bitmapField(Class<?> type) {
        for (Field field : type.getDeclaredFields()) {
            if (field.getType() == Bitmap.class) {
                field.setAccessible(true);
                return field;
            }
        }
        return null;
    }

    private static void arrived(IconView view, String url, Bitmap original) {
        Bitmap copy = shrink(original);
        File file = file(view.getContext(), url);
        Bitmap before = file.exists() ? BitmapFactory.decodeFile(file.getPath()) : null;
        boolean same = before != null && before.sameAs(copy);
        new Thread(() -> {
            if (same) {
                file.setLastModified(System.currentTimeMillis());
                return;
            }
            file.getParentFile().mkdirs();
            try (OutputStream out = new FileOutputStream(file)) {
                copy.compress(Bitmap.CompressFormat.PNG, 100, out);
            } catch (Exception e) {
                android.util.Log.w("FirefoxMods", "Could not save a shortcut icon", e);
            }
        }).start();
        if (same && view.icon != null) return;
        Icon icon = prepare(copy);
        MEMORY.put(url, icon);
        if (url.equals(view.url)) {
            view.icon = icon;
            view.invalidate();
        }
    }

    /** With no icon to be had, the first letter of the site. Not saved, so it is tried again. */
    private static void fallback(IconView view, String url) {
        if (view.icon != null || !url.equals(view.url)) return;
        String host = android.net.Uri.parse(url).getHost();
        if (host == null) host = url;
        if (host.startsWith("www.")) host = host.substring(4);
        Bitmap bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Reflect.system(view.getContext(), Reflect.night(view.getContext())
                ? "system_accent1_200" : "system_accent1_600", 0xFF7B61FF));
        paint.setTextSize(80);
        paint.setFakeBoldText(true);
        paint.setTextAlign(Paint.Align.CENTER);
        String letter = host.isEmpty() ? "?" : host.substring(0, 1).toUpperCase();
        canvas.drawText(letter, 48, 76, paint);
        Icon icon = new Icon();
        icon.bitmap = bitmap;
        view.icon = icon;
        view.invalidate();
    }

    /** An ordinary bitmap whose pixels can be read, no larger than needed. */
    private static Bitmap shrink(Bitmap bitmap) {
        Bitmap copy = bitmap.copy(Bitmap.Config.ARGB_8888, false);
        int longest = Math.max(copy.getWidth(), copy.getHeight());
        if (longest <= LARGEST) return copy;
        return Bitmap.createScaledBitmap(copy,
                Math.max(1, copy.getWidth() * LARGEST / longest),
                Math.max(1, copy.getHeight() * LARGEST / longest), true);
    }

    private static Icon prepare(Bitmap source) {
        int w = source.getWidth(), h = source.getHeight();
        int[] pixels = new int[w * h];
        source.getPixels(pixels, 0, w, 0, 0, w, h);
        int[] box = bounds(pixels, w, h);
        // A plain tile behind a logo, of any color, is taken away.
        int tile = box == null ? 0 : tile(pixels, w, box);
        boolean bare = false;
        if (tile != 0) {
            int[] cleared = pixels.clone();
            clear(cleared, w, h, tile);
            int[] logo = bounds(cleared, w, h);
            // Keep the tile if almost nothing would be left.
            if (logo != null && count(cleared) > w * h / 50) {
                pixels = cleared;
                box = logo;
                bare = true;
            }
        }
        Icon icon = new Icon();
        if (box == null) {
            icon.bitmap = source;
            return icon;
        }
        // A white logo from a colored tile takes the tile's color, so it keeps its identity.
        boolean recolored = bare && spread(tile) > 60 && whitish(pixels);
        if (recolored) {
            for (int i = 0; i < pixels.length; i++) {
                pixels[i] = (pixels[i] & 0xFF000000) | (tile & 0x00FFFFFF);
            }
        }
        int bw = box[2] - box[0] + 1, bh = box[3] - box[1] + 1;
        float shape = bw / (float) bh;
        // Squares and circles fill most of their box and are as wide as tall.
        icon.filled = !bare && shape > 0.9f && shape < 1.11f && covered(pixels, w, box) >= 0.72f;
        int[] cut = new int[bw * bh];
        for (int y = 0; y < bh; y++) {
            System.arraycopy(pixels, (box[1] + y) * w + box[0], cut, y * bw, bw);
        }
        icon.bitmap = Bitmap.createBitmap(cut, bw, bh, Bitmap.Config.ARGB_8888);
        if (icon.filled) return icon;
        long light = 0, color = 0;
        int seen = 0;
        for (int p : cut) {
            if (Color.alpha(p) < 128) continue;
            int r = Color.red(p), g = Color.green(p), b = Color.blue(p);
            light += (r * 299 + g * 587 + b * 114) / 1000;
            color += Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
            seen++;
        }
        // Only one-color logos are tinted; colorful ones keep their colors.
        if (seen > 0 && color / seen < 30) {
            icon.pale = light / seen > 200;
            icon.deep = light / seen < 60;
        }
        // A very dark brand color would vanish on a dark page.
        if (recolored && seen > 0 && light / seen < 60) icon.deep = true;
        return icon;
    }

    /** Left, top, right and bottom of what can be seen, or null. */
    private static int[] bounds(int[] pixels, int w, int h) {
        int left = w, top = h, right = -1, bottom = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (Color.alpha(pixels[y * w + x]) <= 32) continue;
                left = Math.min(left, x);
                right = Math.max(right, x);
                top = Math.min(top, y);
                bottom = Math.max(bottom, y);
            }
        }
        return right < 0 ? null : new int[] {left, top, right, bottom};
    }

    private static int count(int[] pixels) {
        int seen = 0;
        for (int p : pixels) if (Color.alpha(p) > 32) seen++;
        return seen;
    }

    private static float covered(int[] pixels, int w, int[] box) {
        int seen = 0;
        for (int y = box[1]; y <= box[3]; y++) {
            for (int x = box[0]; x <= box[2]; x++) {
                if (Color.alpha(pixels[y * w + x]) > 200) seen++;
            }
        }
        return seen / (float) ((box[2] - box[0] + 1) * (box[3] - box[1] + 1));
    }

    /** How far apart two colors are, by their most different channel. */
    private static int distance(int a, int b) {
        return Math.max(Math.abs(Color.red(a) - Color.red(b)),
                Math.max(Math.abs(Color.green(a) - Color.green(b)),
                        Math.abs(Color.blue(a) - Color.blue(b))));
    }

    /** How colorful a color is: 0 for white, gray and black. */
    private static int spread(int p) {
        int r = Color.red(p), g = Color.green(p), b = Color.blue(p);
        return Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
    }

    /** True if nearly all that can be seen is white. */
    private static boolean whitish(int[] pixels) {
        int seen = 0, white = 0;
        for (int p : pixels) {
            if (Color.alpha(p) < 128) continue;
            seen++;
            if (distance(p, Color.WHITE) < 60) white++;
        }
        return seen > 0 && white > seen * 0.85f;
    }

    /**
     * The color of the plain tile (square, rounded or circle) behind a logo, or 0: most of the
     * box is solid, and the middle of all four sides has the same color.
     */
    private static int tile(int[] pixels, int w, int[] box) {
        if (covered(pixels, w, box) < 0.70f) return 0;
        int x = (box[0] + box[2]) / 2, y = (box[1] + box[3]) / 2;
        int in = Math.max(1, Math.min(box[2] - box[0], box[3] - box[1]) / 20);
        int[] sides = {pixels[(box[1] + in) * w + x], pixels[(box[3] - in) * w + x],
                pixels[y * w + box[0] + in], pixels[y * w + box[2] - in]};
        for (int side : sides) {
            if (Color.alpha(side) <= 200 || distance(side, sides[0]) > 24) return 0;
        }
        return sides[0];
    }

    /** Clears the tile and empty pixels connected to the border; the same color inside stays. */
    private static void clear(int[] pixels, int w, int h, int tile) {
        int[] queue = new int[w * h];
        boolean[] seen = new boolean[w * h];
        boolean[] gone = new boolean[w * h];
        int end = 0;
        for (int i = 0; i < w * h; i++) {
            if (i % w == 0 || i % w == w - 1 || i < w || i >= w * (h - 1)) {
                seen[i] = true;
                queue[end++] = i;
            }
        }
        for (int at = 0; at < end; at++) {
            int i = queue[at], p = pixels[i];
            if (Color.alpha(p) > 32 && distance(p, tile) > 40) continue;
            pixels[i] = 0;
            gone[i] = true;
            int[] near = {i % w == 0 ? -1 : i - 1, i % w == w - 1 ? -1 : i + 1, i - w, i + w};
            for (int n : near) {
                if (n < 0 || n >= w * h || seen[n]) continue;
                seen[n] = true;
                queue[end++] = n;
            }
        }
        // Fade the pixels that blend into the tile, or they would leave a rim of its color.
        for (int i = 0; i < w * h; i++) {
            if (gone[i]) continue;
            boolean edge = (i % w > 0 && gone[i - 1]) || (i % w < w - 1 && gone[i + 1])
                    || (i >= w && gone[i - w]) || (i < w * (h - 1) && gone[i + w]);
            int away = distance(pixels[i], tile);
            if (!edge || away >= 128) continue;
            int alpha = Color.alpha(pixels[i]) * away / 128;
            pixels[i] = (pixels[i] & 0x00FFFFFF) | (alpha << 24);
        }
    }
}
