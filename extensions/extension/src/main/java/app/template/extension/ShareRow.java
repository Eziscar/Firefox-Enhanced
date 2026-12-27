package app.template.extension;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The current page with share and copy buttons, while the address bar is being edited. */
public final class ShareRow {
    private ShareRow() {}

    private static final String TAG = "fxmods_share_row";
    private static boolean wasEditing;
    private static volatile Object state;

    /** Called by the patch each time Firefox makes a new browser state. */
    public static void state(Object made) {
        state = made;
    }

    static void update(Activity activity, View root) {
        View focus = Weather.typing(root) ? root.findFocus() : null;
        // Typing on a website or in an ordinary text field is not editing the address.
        boolean editing = focus != null && !(focus instanceof EditText) && !web(focus);
        View find = FirefoxMods.find(activity, root, "findInPageView");
        if (find != null && find.isShown()) editing = false;
        ViewGroup content = activity.findViewById(android.R.id.content);
        if (content == null) return;
        View row = content.findViewWithTag(TAG);
        if (editing && !wasEditing) {
            String[] page = page();
            if (page != null) row = show(activity, content, page[0], page[1]);
        } else if (!editing && row != null) {
            content.removeView(row);
            row = null;
        }
        wasEditing = editing;
        if (row != null) place(activity, root, content, row);
    }

    private static boolean web(View view) {
        for (Class<?> type = view.getClass(); type != null; type = type.getSuperclass()) {
            if (type.getName().equals("org.mozilla.geckoview.GeckoView")) return true;
        }
        return view.getParent() instanceof View && web((View) view.getParent());
    }

    /**
     * Suggestions start next to the address bar, so the card goes to the other end: just above
     * the keyboard, or under the status bar when the address bar is at the bottom.
     */
    private static void place(Activity activity, View root, ViewGroup content, View row) {
        float dp = activity.getResources().getDisplayMetrics().density;
        View bar = FirefoxMods.find(activity, root, "composable_toolbar");
        int[] at = new int[2], base = new int[2];
        content.getLocationInWindow(base);
        boolean top = true;
        if (bar != null && bar.isShown()) {
            bar.getLocationInWindow(at);
            top = at[1] < root.getHeight() / 2;
        }
        int keyboard, status = 0;
        WindowInsets insets = root.getRootWindowInsets();
        if (Build.VERSION.SDK_INT >= 30 && insets != null) {
            keyboard = insets.getInsets(WindowInsets.Type.ime()).bottom;
            status = insets.getInsets(WindowInsets.Type.statusBars()).top;
        } else {
            Rect seen = new Rect();
            root.getWindowVisibleDisplayFrame(seen);
            keyboard = Math.max(0, root.getHeight() - seen.bottom);
            status = seen.top;
        }
        int gap = (int) (8 * dp);
        int below = Math.max(0, base[1] + content.getHeight() - (root.getHeight() - keyboard));
        int bottom = top ? below + gap : 0;
        int above = top ? 0 : Math.max(0, status - base[1]) + gap;
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) row.getLayoutParams();
        int gravity = top ? Gravity.BOTTOM : Gravity.TOP;
        if (params.gravity == gravity && params.bottomMargin == bottom
                && params.topMargin == above) return;
        params.gravity = gravity;
        params.bottomMargin = bottom;
        params.topMargin = above;
        row.setLayoutParams(params);
    }

    private static View show(Activity activity, ViewGroup content, String url, String title) {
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

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        params.leftMargin = params.rightMargin = (int) (8 * dp);
        content.addView(row, params);
        return row;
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
            if (state == null) {
                android.util.Log.w("FirefoxMods", "No browser state seen yet");
                return null;
            }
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
}
