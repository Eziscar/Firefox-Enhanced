package app.template.extension;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Scanner;
import org.json.JSONArray;
import org.json.JSONObject;

/** A small weather pill on the home screen. Data from open-meteo.com, no key or location needed. */
final class Weather {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final String TAG = "fxmods_weather";
    private static long asked;

    private static SharedPreferences prefs(Activity a) {
        return a.getSharedPreferences("firefox_mods_weather", Activity.MODE_PRIVATE);
    }

    static void update(Activity activity, View root) {
        ViewGroup content = root.findViewById(android.R.id.content);
        if (content == null) return;
        int id = activity.getResources().getIdentifier("homepageView", "id", activity.getPackageName());
        View home = id == 0 ? null : root.findViewById(id);
        TextView pill = content.findViewWithTag(TAG);
        if (home == null || !home.isShown()) {
            if (pill != null && pill.getVisibility() != View.GONE) pill.setVisibility(View.GONE);
            return;
        }
        float dp = activity.getResources().getDisplayMetrics().density;
        if (pill == null) {
            pill = new TextView(activity);
            pill.setTag(TAG);
            pill.setTextColor(0xFFFFFFFF);
            pill.setTextSize(15);
            pill.setPadding((int) (14 * dp), (int) (8 * dp), (int) (14 * dp), (int) (8 * dp));
            GradientDrawable back = new GradientDrawable();
            back.setColor(0x99303038);
            back.setCornerRadius(40 * dp);
            pill.setBackground(back);
            pill.setOnClickListener(v -> activity.startActivity(new Intent("weather_city")
                    .setClassName(activity, FirefoxMods.OptionActivity.class.getName())));
            content.addView(pill, new FrameLayout.LayoutParams(-2, -2,
                    Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        }
        if (pill.getVisibility() != View.VISIBLE) pill.setVisibility(View.VISIBLE);

        // Sit under the status bar, or under the address bar when that is at the top.
        int[] base = new int[2], at = new int[2];
        content.getLocationInWindow(base);
        WindowInsets insets = root.getRootWindowInsets();
        int top = insets == null ? 0 : insets.getStableInsetTop();
        int toolbar = activity.getResources().getIdentifier("composable_toolbar", "id",
                activity.getPackageName());
        View bar = toolbar == 0 ? null : root.findViewById(toolbar);
        if (bar != null && bar.isShown()) {
            bar.getLocationInWindow(at);
            if (at[1] < root.getHeight() / 3) top = Math.max(top, at[1] + bar.getHeight());
        }
        float y = Math.max(0, top - base[1]) + 8 * dp;
        if (pill.getTranslationY() != y) pill.setTranslationY(y);

        SharedPreferences prefs = prefs(activity);
        String text = prefs.getString("text", "Weather…");
        if (!text.contentEquals(pill.getText())) pill.setText(text);
        long now = System.currentTimeMillis();
        boolean stale = now - prefs.getLong("time", 0) > 30 * 60 * 1000;
        if (stale && now - asked > 60 * 1000) {
            asked = now;
            fetch(activity);
        }
    }

    private static String get(String address) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(10000);
        try (InputStream in = c.getInputStream()) {
            return new Scanner(in, "UTF-8").useDelimiter("\\A").next();
        } finally {
            c.disconnect();
        }
    }

    private static void fetch(Activity activity) {
        SharedPreferences prefs = prefs(activity);
        String lat = prefs.getString("lat", "23.81"), lon = prefs.getString("lon", "90.41");
        new Thread(() -> {
            try {
                JSONObject now = new JSONObject(get("https://api.open-meteo.com/v1/forecast?latitude="
                        + lat + "&longitude=" + lon + "&current=temperature_2m,weather_code,is_day"))
                        .getJSONObject("current");
                int code = now.getInt("weather_code");
                String sky = code == 0 ? (now.getInt("is_day") == 1 ? "☀️" : "🌙")
                        : code <= 3 ? "⛅" : code <= 48 ? "🌫️" : code >= 95 ? "⛈️"
                        : code >= 71 && code <= 77 ? "❄️" : "🌧️";
                // Skip the answer if the city changed while we were asking.
                if (!lat.equals(prefs.getString("lat", "23.81"))
                        || !lon.equals(prefs.getString("lon", "90.41"))) return;
                prefs.edit().putString("text", sky + "  "
                                + Math.round(now.getDouble("temperature_2m")) + "°C")
                        .putLong("time", System.currentTimeMillis()).apply();
            } catch (Exception ignored) {
                // Offline: keep the last reading and try again in a minute.
            }
        }).start();
    }

    /** Type a city, then choose from the matches. */
    static void choose(Activity activity) {
        EditText input = new EditText(activity);
        input.setHint("City name, for example Dhaka");
        input.setSingleLine();
        final boolean[] searching = {false};
        AlertDialog dialog = new AlertDialog.Builder(activity,
                android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Weather city")
                .setView(input)
                .setPositiveButton("Search", (d, w) -> {
                    searching[0] = true;
                    search(activity, input.getText().toString().trim());
                })
                .setNegativeButton("Cancel", null)
                .create();
        dialog.setOnDismissListener(d -> {
            if (!searching[0]) activity.finish();
        });
        dialog.show();
    }

    private static void search(Activity activity, String name) {
        new Thread(() -> {
            JSONArray found = null;
            try {
                found = new JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=8&name="
                        + Uri.encode(name))).optJSONArray("results");
            } catch (Exception ignored) {
                // Reported below.
            }
            JSONArray results = found;
            MAIN.post(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (results == null || results.length() == 0) {
                    Toast.makeText(activity, "No city found. Check the name and your connection.",
                            Toast.LENGTH_LONG).show();
                    activity.finish();
                    return;
                }
                String[] names = new String[results.length()];
                for (int i = 0; i < names.length; i++) {
                    JSONObject r = results.optJSONObject(i);
                    names[i] = r.optString("name") + ", " + r.optString("admin1") + ", "
                            + r.optString("country");
                }
                new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Choose city")
                        .setItems(names, (d, which) -> {
                            JSONObject r = results.optJSONObject(which);
                            prefs(activity).edit().clear()
                                    .putString("lat", r.optString("latitude"))
                                    .putString("lon", r.optString("longitude")).apply();
                            asked = 0;
                        })
                        .setOnDismissListener(d -> activity.finish())
                        .show();
            });
        }).start();
    }
}
