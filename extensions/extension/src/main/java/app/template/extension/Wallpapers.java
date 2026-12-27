package app.template.extension;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** A "Custom" section above Firefox's wallpapers, holding the two newest own photos. */
public final class Wallpapers {
    private Wallpapers() {}

    public static View wrap(View page) {
        Context context = page.getContext();
        LinearLayout all = new LinearLayout(context);
        all.setOrientation(LinearLayout.VERTICAL);
        all.setBackgroundColor(Reflect.themed(context, android.R.attr.colorBackground, 0));
        all.addView(new Section(context));
        all.addView(page, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return all;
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

    private static final class Section extends LinearLayout {
        private final float dp;

        Section(Context context) {
            super(context);
            dp = context.getResources().getDisplayMetrics().density;
            setOrientation(VERTICAL);
            setPadding(px(16), px(12), px(16), px(8));
            render();
        }

        private int px(int value) {
            return (int) (value * dp);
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
            TextView title = new TextView(context);
            title.setText("Custom");
            title.setTextSize(16);
            title.setTextColor(Reflect.themed(context, android.R.attr.textColorPrimary, 0xFF888888));
            title.setPadding(0, 0, 0, px(8));
            addView(title);

            LinearLayout row = new LinearLayout(context);
            TextView plus = new TextView(context);
            plus.setText("+");
            plus.setTextSize(32);
            plus.setGravity(Gravity.CENTER);
            plus.setTextColor(Reflect.themed(context, android.R.attr.colorAccent, 0xFF7B61FF));
            plus.setContentDescription("Add a photo");
            GradientDrawable outline = new GradientDrawable();
            outline.setColor(0x14888888);
            outline.setCornerRadius(px(8));
            outline.setStroke(px(1), 0x66888888);
            plus.setBackground(outline);
            plus.setOnClickListener(v -> context.startActivity(new Intent()
                    .setClassName(context, FirefoxMods.OptionActivity.class.getName())
                    .setAction("custom_wallpaper")));
            tile(row, plus);

            String current = context.getSharedPreferences("fenix_preferences", Context.MODE_PRIVATE)
                    .getString("pref_key_current_wallpaper", "");
            for (int slot = 1; slot <= 2; slot++) {
                File file = photo(context, slot);
                if (!file.exists()) {
                    tile(row, new View(context));
                    continue;
                }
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
                    mark.setCornerRadius(px(8));
                    mark.setStroke(px(3), Reflect.themed(context, android.R.attr.colorAccent, 0xFF7B61FF));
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

        /** Three equal columns, shaped like Firefox's wallpaper previews. */
        private void tile(LinearLayout row, View view) {
            FrameLayout cell = new FrameLayout(getContext());
            cell.setPadding(px(4), 0, px(4), 0);
            int width = (getResources().getDisplayMetrics().widthPixels - px(32)) / 3 - px(8);
            cell.addView(view, new FrameLayout.LayoutParams(width, width * 11 / 9));
            row.addView(cell, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        }
    }
}
