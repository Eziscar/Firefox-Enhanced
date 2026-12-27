package app.template.extension;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** A "Custom" section inside Firefox's wallpaper page, holding the two newest own photos. */
public final class Wallpapers {
    private Wallpapers() {}

    /** Called while the page's scrolling column is being built, before its first group. */
    public static void section(Object composer) {
        Compose.view(composer, context -> {
            View section = new Section(context);
            section.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return section;
        });
    }

    private static File photo(Context context, int slot) {
        return new File(new File(context.getFilesDir(), "fxmods_wallpapers"), slot + ".png");
    }

    /** The new photo becomes the first; the first becomes the second; the old second goes. */
    static String add(Context context, Uri uri) {
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, options);
            }
            options.inSampleSize = 1;
            while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 3000) {
                options.inSampleSize *= 2;
            }
            options.inJustDecodeBounds = false;
            Bitmap bitmap;
            try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                bitmap = BitmapFactory.decodeStream(in, null, options);
            }
            if (bitmap == null) return "Could not read that picture.";
            File first = photo(context, 1);
            first.getParentFile().mkdirs();
            if (first.exists()) {
                Files.move(first.toPath(), photo(context, 2).toPath(),
                        StandardCopyOption.REPLACE_EXISTING);
            }
            try (OutputStream out = new FileOutputStream(first)) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            return "Added. Tap it to use it.";
        } catch (Exception e) {
            return "Could not add the picture: " + e.getMessage();
        }
    }

    /** Stores the photo as a wallpaper of its own, which Firefox loads when it starts. */
    private static void use(Context context, int slot) {
        try {
            File source = photo(context, slot);
            String name = "fxmods_custom_" + source.lastModified();
            File folder = new File(new File(context.getFilesDir(), "wallpapers"), name);
            folder.mkdirs();
            for (String file : new String[] {"portrait.png", "landscape.png", "thumbnail.png"}) {
                Files.copy(source.toPath(), new File(folder, file).toPath(),
                        StandardCopyOption.REPLACE_EXISTING);
            }
            SharedPreferences prefs =
                    context.getSharedPreferences("fenix_preferences", Context.MODE_PRIVATE);
            prefs.edit().putString("pref_key_current_wallpaper", name)
                    .remove("pref_key_current_wallpaper_text_color")
                    .remove("pref_key_current_wallpaper_card_color_light")
                    .remove("pref_key_current_wallpaper_card_color_dark")
                    .commit();
            new AlertDialog.Builder(context, Reflect.night(context)
                    ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                    : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
                    .setTitle("Wallpaper set")
                    .setMessage("Restart Firefox to show it.")
                    .setNegativeButton("Later", null)
                    .setPositiveButton("Restart", (d, w) -> {
                        Intent start = context.getPackageManager()
                                .getLaunchIntentForPackage(context.getPackageName());
                        context.startActivity(Intent.makeRestartActivityTask(start.getComponent()));
                        Runtime.getRuntime().exit(0);
                    })
                    .show();
        } catch (Exception e) {
            android.widget.Toast.makeText(context, "Could not set the wallpaper.",
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Drawn with the measurements of Firefox's own wallpaper tiles: 80dp wide, 1.1 times as wide
     * as tall, 8dp corners, a small shadow and a 4dp ring around the one in use.
     */
    private static final class Section extends LinearLayout {
        private final float dp;
        private final boolean large;

        Section(Context context) {
            super(context);
            dp = context.getResources().getDisplayMetrics().density;
            large = context.getResources().getConfiguration().screenWidthDp >= 600;
            setOrientation(VERTICAL);
            setPadding(0, 0, 0, px(large ? 40 : 32));
            setClipChildren(false);
            setClipToPadding(false);
            render();
        }

        private int px(float value) {
            return Math.round(value * dp);
        }

        @Override
        public void onWindowFocusChanged(boolean focused) {
            super.onWindowFocusChanged(focused);
            // Coming back from the photo picker.
            if (focused) render();
        }

        private void render() {
            removeAllViews();
            Context context = getContext();
            int accent = accent(context);
            TextView title = new TextView(context);
            title.setText("Custom");
            title.setTextSize(16);
            title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            title.setTextColor(Reflect.themed(context, android.R.attr.textColorPrimary, 0xFF888888));
            title.setPadding(0, 0, 0, px(large ? 16 : 12));
            addView(title);

            LinearLayout row = new LinearLayout(context);
            row.setClipChildren(false);
            row.setClipToPadding(false);
            TextView plus = new TextView(context);
            plus.setText("+");
            plus.setTextSize(28);
            plus.setGravity(Gravity.CENTER);
            plus.setTextColor(accent);
            plus.setContentDescription("Add a photo");
            GradientDrawable back = new GradientDrawable();
            back.setColor(Reflect.system(context, Reflect.night(context)
                    ? "system_neutral1_800" : "system_neutral1_100",
                    Reflect.night(context) ? 0xFF2B2930 : 0xFFECE6F0));
            back.setCornerRadius(8 * dp);
            plus.setBackground(back);
            plus.setOnClickListener(v -> context.startActivity(new Intent()
                    .setClassName(context, FirefoxMods.OptionActivity.class.getName())
                    .setAction("custom_wallpaper")));
            tile(row, plus);

            String current = context.getSharedPreferences("fenix_preferences", Context.MODE_PRIVATE)
                    .getString("pref_key_current_wallpaper", "");
            for (int slot = 1; slot <= 2; slot++) {
                File file = photo(context, slot);
                if (!file.exists()) continue;
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = 4;
                ImageView image = new ImageView(context);
                image.setImageBitmap(BitmapFactory.decodeFile(file.getPath(), options));
                image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                image.setContentDescription("Your photo " + slot);
                image.setClipToOutline(true);
                image.setOutlineProvider(new ViewOutlineProvider() {
                    @Override
                    public void getOutline(View view, Outline shape) {
                        shape.setRoundRect(0, 0, view.getWidth(), view.getHeight(), 8 * dp);
                    }
                });
                if (current.equals("fxmods_custom_" + file.lastModified())) {
                    GradientDrawable mark = new GradientDrawable();
                    mark.setCornerRadius(8 * dp);
                    mark.setStroke(px(4), accent);
                    image.setForeground(mark);
                }
                int chosen = slot;
                image.setOnClickListener(v -> {
                    use(context, chosen);
                    render();
                });
                tile(row, image);
            }
            addView(row);
        }

        private void tile(LinearLayout row, View view) {
            view.setElevation(3 * dp);
            LayoutParams size = new LayoutParams(px(80), px(80 / 1.1f));
            size.setMarginEnd(px(large ? 16 : 12));
            row.addView(view, size);
        }

        private static int accent(Context context) {
            int attr = context.getResources()
                    .getIdentifier("colorPrimary", "attr", context.getPackageName());
            int fallback = Reflect.themed(context, android.R.attr.colorAccent, 0xFF7B61FF);
            return attr == 0 ? fallback : Reflect.themed(context, attr, fallback);
        }
    }
}
