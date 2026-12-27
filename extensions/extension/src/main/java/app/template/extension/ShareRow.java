package app.template.extension;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The current page with share and copy buttons, while the address bar is being edited. */
final class ShareRow {
    private ShareRow() {}

    private static final String TAG = "fxmods_share_row";
    private static boolean wasEditing;

    static void update(Activity activity, View root) {
        View bar = FirefoxMods.find(activity, root, "composable_toolbar");
        boolean editing = false;
        if (bar != null && Weather.typing(root)) {
            for (View v = root.findFocus(); v != null && !editing;
                    v = v.getParent() instanceof View ? (View) v.getParent() : null) {
                editing = v == bar;
            }
        }
        if (editing == wasEditing) return;
        wasEditing = editing;
        ViewGroup content = activity.findViewById(android.R.id.content);
        if (content == null) return;
        View old = content.findViewWithTag(TAG);
        if (old != null) content.removeView(old);
        String[] page = editing ? page() : null;
        if (page != null) show(activity, content, bar, page[0], page[1]);
    }

    private static void show(Activity activity, ViewGroup content, View bar, String url,
            String title) {
        float dp = activity.getResources().getDisplayMetrics().density;
        boolean night = Reflect.night(activity);
        int text = night ? 0xFFE6E1E5 : 0xFF1D1B20;
        LinearLayout row = new LinearLayout(activity);
        row.setTag(TAG);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding((int) (16 * dp), (int) (8 * dp), (int) (4 * dp), (int) (8 * dp));
        row.setClickable(true);
        GradientDrawable back = new GradientDrawable();
        back.setColor(Reflect.system(activity, night ? "system_neutral1_800" : "system_neutral1_50",
                night ? 0xFF2F2F35 : 0xFFF7F6FB));
        back.setCornerRadius(20 * dp);
        row.setBackground(back);
        row.setElevation(8 * dp);

        LinearLayout words = new LinearLayout(activity);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(line(activity, title.isEmpty() ? url : title, 16, text));
        words.addView(line(activity, url, 13, Reflect.system(activity,
                night ? "system_accent1_200" : "system_accent1_600", 0xFF7B61FF)));
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));

        row.addView(button(activity, "Share", text, () -> {
            Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, url).putExtra(Intent.EXTRA_SUBJECT, title);
            activity.startActivity(Intent.createChooser(send, null));
        }));
        row.addView(button(activity, "Copy", text, () -> {
            ClipboardManager clipboard =
                    (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(ClipData.newPlainText(title, url));
            Toast.makeText(activity, "Link copied", Toast.LENGTH_SHORT).show();
        }));
        row.addView(button(activity, "\u2715", text, () -> content.removeView(row)));

        int[] at = new int[2], base = new int[2];
        bar.getLocationInWindow(at);
        content.getLocationInWindow(base);
        boolean top = at[1] < content.getHeight() / 2;
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-1, -2,
                top ? Gravity.TOP : Gravity.BOTTOM);
        params.leftMargin = params.rightMargin = (int) (8 * dp);
        if (top) params.topMargin = at[1] - base[1] + bar.getHeight() + (int) (6 * dp);
        else params.bottomMargin = content.getHeight() - (at[1] - base[1]) + (int) (6 * dp);
        content.addView(row, params);
    }

    private static TextView line(Context context, String value, int size, int color) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    private static View button(Context context, String label, int color, Runnable action) {
        float dp = context.getResources().getDisplayMetrics().density;
        TextView view = line(context, label, 14, color);
        view.setGravity(Gravity.CENTER);
        view.setMinWidth((int) (44 * dp));
        view.setMinHeight((int) (44 * dp));
        view.setPadding((int) (6 * dp), 0, (int) (6 * dp), 0);
        view.setOnClickListener(v -> action.run());
        return view;
    }

    /**
     * Address and title of the open tab, or null. Read from the printed form of Firefox's
     * browser state, whose names stay the same while its class names change every build.
     */
    private static String[] page() {
        try {
            Object app = Reflect.app();
            Object components = Reflect.call(app, "getComponents");
            Object state = store == null ? null : find(store, 4, new java.util.IdentityHashMap<>());
            if (state == null) state = find(components, 8, new java.util.IdentityHashMap<>());
            if (state == null) return null;
            String all = state.toString();
            Matcher selected = Pattern.compile("selectedTabId=([\\w-]+)").matcher(all);
            if (!selected.find()) return null;
            Matcher tab = Pattern.compile("\\(id=" + Pattern.quote(selected.group(1))
                    + ", content=ContentState\\(url=(.*?), private=\\w+, title=(.*?), \\w+=",
                    Pattern.DOTALL).matcher(all);
            if (!tab.find() || !tab.group(1).startsWith("http")) return null;
            return new String[] {tab.group(1), tab.group(2)};
        } catch (Exception e) {
            android.util.Log.w("FirefoxMods", "Could not read the open page", e);
            return null;
        }
    }

    private static Object store;

    /** Looks through Firefox's parts for the browser state. */
    private static Object find(Object from, int depth, java.util.IdentityHashMap<Object, Boolean> seen) {
        if (from == null || depth == 0 || seen.size() > 2000
                || seen.put(from, true) != null) return null;
        Class<?> own = from.getClass();
        if (own.getName().startsWith("java.") || own.getName().startsWith("android.")) return null;
        if (String.valueOf(from).startsWith("BrowserState(tabs=")) return from;
        for (String getter : new String[] {"getCore", "getStore", "getValue"}) {
            Object next = Reflect.call(from, getter);
            Object state = next == null ? null : find(next, depth - 1, seen);
            if (state != null) {
                if (getter.equals("getStore")) store = next;
                return state;
            }
        }
        for (Class<?> type = own; type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                try {
                    field.setAccessible(true);
                    Object state = find(field.get(from), depth - 1, seen);
                    if (state != null) return state;
                } catch (Exception ignored) {
                    // A part that cannot be read is skipped.
                }
            }
        }
        return null;
    }
}
