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

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.WeakHashMap;

public final class FirefoxMods {
    private static final String PREFS = "firefox_mods";
    private static final String SHAPE = "shape";
    private static final String GAP = "gap";
    private static final String STYLE = "style";
    private static final String TRANSPARENCY = "transparency";

    private static final String[] SHAPES = {"Pill", "Rounded", "Soft square", "Off (normal Firefox bar)"};
    private static final int[] CORNERS_DP = {40, 20, 10, 0};
    private static final String[] GAPS = {"Narrow", "Normal", "Wide"};
    private static final int[] SIDE_GAPS_DP = {8, 16, 32};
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

    private static void style(Activity activity, View root) {
        int id = activity.getResources().getIdentifier("navigation_bar", "id", activity.getPackageName());
        View bar = id == 0 ? null : root.findViewById(id);
        if (bar == null || !(bar.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) return;

        SharedPreferences prefs = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
        int shape = prefs.getInt(SHAPE, 0);
        int gap = prefs.getInt(GAP, 1);
        int look = prefs.getInt(STYLE, 1);
        int transparency = prefs.getInt(TRANSPARENCY, 0);
        boolean floating = CORNERS_DP[shape] > 0;

        String wanted = shape + "," + gap + "," + look + "," + transparency;
        if (wanted.equals(APPLIED.get(bar))) return;
        APPLIED.put(bar, wanted);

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
        bar.setAlpha(1f - transparency / 100f);
        bar.setForeground(floating ? overlay(activity, look, radius) : null);

        ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) bar.getLayoutParams();
        margins.leftMargin = margins.rightMargin = floating ? (int) (SIDE_GAPS_DP[gap] * density) : 0;
        margins.bottomMargin = floating ? (int) (8 * density) : 0;
        bar.setLayoutParams(margins);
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
            } else if (option.equals(SHAPE)) {
                chooseShape();
            } else if (option.equals(GAP)) {
                choose("Side gaps", GAPS, GAP, 1);
            } else if (option.equals(STYLE)) {
                choose("Bar style", STYLES, STYLE, 1);
            } else {
                slide();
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

        private void choose(String title, String[] names, String key, int fallback) {
            SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
            dialog(title)
                    .setSingleChoiceItems(names, prefs.getInt(key, fallback), (d, which) -> {
                        prefs.edit().putInt(key, which).apply();
                        d.dismiss();
                    })
                    .show();
        }

        /** Each shape is drawn as a small bar, so you see it before choosing. */
        private void chooseShape() {
            SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
            AlertDialog.Builder builder = dialog("Bar shape");
            float dp = getResources().getDisplayMetrics().density;
            int pad = (int) (24 * dp);
            LinearLayout list = new LinearLayout(builder.getContext());
            list.setOrientation(LinearLayout.VERTICAL);
            list.setPadding(pad, pad / 2, pad, pad / 2);
            final AlertDialog dialog = builder.setView(list).create();
            int selected = prefs.getInt(SHAPE, 0);
            for (int i = 0; i < SHAPES.length; i++) {
                final int which = i;
                TextView name = new TextView(builder.getContext());
                name.setText((i == selected ? "\u2713 " : "") + SHAPES[i]);
                name.setPadding(0, (int) (8 * dp), 0, (int) (4 * dp));

                TextView preview = new TextView(builder.getContext());
                preview.setText("\u2039      \u203A      +      \u25A2      \u22EE");
                preview.setTextColor(0xFFFFFFFF);
                preview.setTextSize(18);
                preview.setGravity(android.view.Gravity.CENTER);
                GradientDrawable shape = new GradientDrawable();
                shape.setColor(0xFF52525E);
                shape.setCornerRadius(CORNERS_DP[i] * dp);
                preview.setBackground(shape);

                View.OnClickListener pick = v -> {
                    prefs.edit().putInt(SHAPE, which).apply();
                    dialog.dismiss();
                };
                name.setOnClickListener(pick);
                preview.setOnClickListener(pick);
                list.addView(name);
                list.addView(preview, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, (int) (48 * dp)));
            }
            dialog.setOnDismissListener(d -> finish());
            dialog.show();
        }

        private void slide() {
            SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
            AlertDialog.Builder builder = dialog("Bar transparency");
            int pad = (int) (24 * getResources().getDisplayMetrics().density);
            LinearLayout layout = new LinearLayout(builder.getContext());
            layout.setOrientation(LinearLayout.VERTICAL);
            layout.setPadding(pad, pad / 2, pad, 0);
            TextView label = new TextView(builder.getContext());
            label.setText(prefs.getInt(TRANSPARENCY, 0) + "%");
            SeekBar seek = new SeekBar(builder.getContext());
            // Capped so that the buttons never become invisible.
            seek.setMax(60);
            seek.setProgress(prefs.getInt(TRANSPARENCY, 0));
            seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                    label.setText(value + "%");
                    prefs.edit().putInt(TRANSPARENCY, value).apply();
                }

                @Override
                public void onStartTrackingTouch(SeekBar bar) {}

                @Override
                public void onStopTrackingTouch(SeekBar bar) {}
            });
            layout.addView(label);
            layout.addView(seek);
            builder.setView(layout).setPositiveButton("Done", null).show();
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
