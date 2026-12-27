package app.template.extension;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Stands in for Firefox's toolbar picture: each button can be tapped and changed. */
public final class ToolbarPreview extends LinearLayout {
    /** Names of Firefox's ToolbarAction values; "" keeps Firefox's own button. */
    private static final String[] ACTIONS =
            {"", "Back", "Forward", "Homepage", "NewTab", "Share", "TabCounter"};
    private static final String[] NAMES =
            {"Default", "Back", "Forward", "Homepage", "New tab", "Share", "Tabs"};
    private static final String[] PICTURES = {"", "mozac_ic_back_24", "mozac_ic_forward_24",
            "mozac_ic_home_24", "mozac_ic_plus_24", "mozac_ic_share_android_24", "mozac_ic_tab_24"};

    private View usual;
    private SharedPreferences.OnSharedPreferenceChangeListener listener;

    public ToolbarPreview(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        // Firefox puts the icon of its own shortcut choice into this view.
        usual = getChildCount() > 0 ? getChildAt(0) : null;
        removeAllViews();
        setOrientation(VERTICAL);
        render();
    }

    private SharedPreferences slots() {
        return getContext().getSharedPreferences(ToolbarSlots.PREFS, Context.MODE_PRIVATE);
    }

    private int px(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }

    private int color(int attr) {
        TypedValue value = new TypedValue();
        getContext().getTheme().resolveAttribute(attr, value, true);
        return value.resourceId != 0 ? getContext().getColor(value.resourceId) : value.data;
    }

    private void render() {
        if (usual != null && usual.getParent() != null) {
            ((FrameLayout) usual.getParent()).removeView(usual);
        }
        removeAllViews();
        Object type = getTag();
        LinearLayout bar = new LinearLayout(getContext());
        GradientDrawable back = new GradientDrawable();
        back.setColor(0x22888888);
        back.setCornerRadius(px(28));
        bar.setBackground(back);
        bar.setPadding(px(8), px(4), px(8), px(4));

        if ("expanded".equals(type)) {
            button(bar, "nav_0", "Shortcut", null, usual);
            button(bar, "nav_1", "Share", "mozac_ic_share_android_24", null);
            button(bar, "nav_2", "New tab", "mozac_ic_plus_24", null);
            button(bar, "nav_3", "Tabs", "mozac_ic_tab_24", null);
        } else {
            if ("simple".equals(type)) button(bar, "bar_0", "Shortcut", null, usual);
            button(bar, "bar_1", "Tabs", "mozac_ic_tab_24", null);
        }
        button(bar, null, "Menu", "mozac_ic_ellipsis_vertical_24", null);
        addView(bar, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        if ("expanded".equals(type)) {
            CheckBox floating = new CheckBox(getContext());
            floating.setText("Floating bar on homepage");
            floating.setTextColor(color(android.R.attr.textColorPrimary));
            floating.setChecked(slots().getBoolean("home_floating", false));
            floating.setPadding(px(8), px(12), px(8), px(4));
            floating.setOnCheckedChangeListener(
                    (v, on) -> slots().edit().putBoolean("home_floating", on).apply());
            addView(floating, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }
    }

    /** One button. A null slot is the menu, which stays as it is. */
    private void button(LinearLayout bar, String slot, String name, String picture, View own) {
        int chosen = 0;
        if (slot != null) {
            String value = slots().getString(slot, "");
            for (int i = 1; i < ACTIONS.length; i++) if (ACTIONS[i].equals(value)) chosen = i;
        }
        LinearLayout column = new LinearLayout(getContext());
        column.setOrientation(VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        column.setPadding(0, px(8), 0, px(6));
        int tint = color(android.R.attr.textColorPrimary);

        FrameLayout icon = new FrameLayout(getContext());
        // Firefox looks its icon up on every redraw and crashes if it is missing, so it
        // always stays in the layout and is only hidden.
        if (own instanceof ImageView) {
            ((ImageView) own).setImageTintList(ColorStateList.valueOf(tint));
            own.setVisibility(chosen == 0 ? View.VISIBLE : View.GONE);
            icon.addView(own, new FrameLayout.LayoutParams(px(24), px(24)));
        }
        if (chosen != 0 || !(own instanceof ImageView)) {
            String wanted = chosen == 0 ? picture : PICTURES[chosen];
            int id = wanted == null ? 0 : getResources()
                    .getIdentifier(wanted, "drawable", getContext().getPackageName());
            ImageView image = new ImageView(getContext());
            if (id != 0) image.setImageResource(id);
            image.setImageTintList(ColorStateList.valueOf(tint));
            icon.addView(image, new FrameLayout.LayoutParams(px(24), px(24)));
        }
        column.addView(icon, new LayoutParams(px(24), px(24)));

        TextView label = new TextView(getContext());
        label.setText(chosen == 0 ? name : NAMES[chosen]);
        label.setTextSize(11);
        label.setTextColor(tint);
        label.setGravity(Gravity.CENTER);
        column.addView(label);

        if (slot == null) {
            column.setAlpha(0.45f);
        } else {
            column.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33888888), null, null));
            column.setOnClickListener(v -> pick(slot));
        }
        bar.addView(column, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
    }

    private void pick(String slot) {
        boolean night = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        int current = 0;
        for (int i = 0; i < ACTIONS.length; i++) {
            if (ACTIONS[i].equals(slots().getString(slot, ""))) current = i;
        }
        new AlertDialog.Builder(getContext(), night
                ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
                .setTitle("Button")
                .setSingleChoiceItems(NAMES, current, (dialog, which) -> {
                    slots().edit().putString(slot, ACTIONS[which]).apply();
                    dialog.dismiss();
                    render();
                })
                .show();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        // Picking from Firefox's own list below takes over the first button again.
        listener = (prefs, key) -> {
            if (key == null || !key.endsWith("_shortcut")) return;
            slots().edit().remove(key.contains("expanded") ? "nav_0" : "bar_0").apply();
            post(this::render);
        };
        getContext().getSharedPreferences("fenix_preferences", Context.MODE_PRIVATE)
                .registerOnSharedPreferenceChangeListener(listener);
        post(this::render);
    }

    @Override
    protected void onDetachedFromWindow() {
        getContext().getSharedPreferences("fenix_preferences", Context.MODE_PRIVATE)
                .unregisterOnSharedPreferenceChangeListener(listener);
        super.onDetachedFromWindow();
    }
}
