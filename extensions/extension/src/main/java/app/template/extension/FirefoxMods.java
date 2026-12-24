package app.template.extension;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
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
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

public final class FirefoxMods {
    // Pill design. Change these numbers and rebuild to customize.
    private static final int SIDE_GAP_DP = 16;
    private static final int BOTTOM_GAP_DP = 8;
    private static final int CORNER_DP = 30;
    private static final int TINT_ALPHA = 0x22;

    private static final String PREFS = "firefox_mods";
    private static final String NAV = "nav_transparency";
    private static final String SEARCH = "search_transparency";

    /** Called from HomeActivity.onCreate. */
    public static void install(final Activity activity) {
        // Post so that Firefox finishes setting up its window first.
        new Handler(Looper.getMainLooper()).post(() -> {
            View root = activity.getWindow().getDecorView();
            root.getViewTreeObserver().addOnPreDrawListener(() -> {
                makePill(activity, root);
                fade(activity, root, "navigation_bar", NAV);
                fade(activity, root, "composable_toolbar", SEARCH);
                return true;
            });
        });
    }

    private static void fade(Activity activity, View root, String viewName, String key) {
        int id = activity.getResources().getIdentifier(viewName, "id", activity.getPackageName());
        View view = id == 0 ? null : root.findViewById(id);
        if (view == null) return;
        int percent = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).getInt(key, 0);
        float alpha = 1f - percent / 100f;
        if (view.getAlpha() != alpha) view.setAlpha(alpha);
    }

    private static void makePill(Activity activity, View root) {
        int id = activity.getResources().getIdentifier("navigation_bar", "id", activity.getPackageName());
        if (id == 0) return;
        View bar = root.findViewById(id);
        if (bar == null || bar.getClipToOutline()) return;

        ViewGroup.LayoutParams params = bar.getLayoutParams();
        if (!(params instanceof ViewGroup.MarginLayoutParams)) return;

        final float density = activity.getResources().getDisplayMetrics().density;
        final float radius = CORNER_DP * density;

        bar.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        bar.setClipToOutline(true);
        bar.setElevation(6 * density);

        // A light tint so the pill stands out. Uses the Material You color on Android 12+.
        if (Build.VERSION.SDK_INT >= 31) {
            int color = activity.getColor(android.R.color.system_accent1_300);
            GradientDrawable tint = new GradientDrawable();
            tint.setCornerRadius(radius);
            tint.setColor((color & 0x00FFFFFF) | (TINT_ALPHA << 24));
            bar.setForeground(tint);
        }

        ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
        margins.leftMargin = margins.rightMargin = (int) (SIDE_GAP_DP * density);
        margins.bottomMargin = (int) (BOTTOM_GAP_DP * density);
        bar.setLayoutParams(margins);
    }

    /** Opened from Firefox: Settings > Customize > Patch options. */
    public static final class SettingsActivity extends Activity {
        private static final int PICK = 1;

        @Override
        protected void onCreate(Bundle state) {
            super.onCreate(state);
            setTitle("Patch options");

            int pad = (int) (24 * getResources().getDisplayMetrics().density);
            LinearLayout layout = new LinearLayout(this);
            layout.setOrientation(LinearLayout.VERTICAL);
            layout.setPadding(pad, pad, pad, pad);
            layout.setFitsSystemWindows(true);

            Button wallpaper = new Button(this);
            wallpaper.setText("Choose wallpaper");
            wallpaper.setOnClickListener(view -> {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("image/*");
                startActivityForResult(intent, PICK);
            });
            layout.addView(wallpaper);

            addSlider(layout, "Navigation bar transparency", NAV);
            addSlider(layout, "Address bar transparency", SEARCH);

            ScrollView scroll = new ScrollView(this);
            scroll.addView(layout);
            setContentView(scroll);
        }

        private void addSlider(LinearLayout layout, String title, String key) {
            SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
            TextView label = new TextView(this);
            label.setPadding(0, 48, 0, 8);
            label.setText(title + ": " + prefs.getInt(key, 0) + "%");
            SeekBar bar = new SeekBar(this);
            // Capped so that the buttons never become invisible.
            bar.setMax(60);
            bar.setProgress(prefs.getInt(key, 0));
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int value, boolean fromUser) {
                    label.setText(title + ": " + value + "%");
                    prefs.edit().putInt(key, value).apply();
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {}

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {}
            });
            layout.addView(label);
            layout.addView(bar);
        }

        @Override
        protected void onActivityResult(int request, int result, Intent data) {
            super.onActivityResult(request, result, data);
            if (request != PICK || result != RESULT_OK || data == null || data.getData() == null) {
                return;
            }
            final Uri uri = data.getData();
            new Thread(() -> {
                final String message = save(uri);
                runOnUiThread(() -> {
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                });
            }).start();
        }

        private String save(Uri uri) {
            try {
                File[] folders = new File(getFilesDir(), "wallpapers").listFiles(File::isDirectory);
                if (folders == null || folders.length == 0) {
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

                for (File folder : folders) {
                    for (String name : new String[] {"portrait.png", "landscape.png"}) {
                        try (OutputStream out = new FileOutputStream(new File(folder, name))) {
                            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
                        }
                    }
                }
                return "Saved. Force stop Firefox and open it again.";
            } catch (Exception e) {
                return "Failed: " + e.getMessage();
            }
        }
    }
}
