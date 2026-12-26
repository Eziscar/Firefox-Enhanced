package app.template.extension;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;

import java.lang.reflect.Method;

/** Stops settings rows from animating as their sizes are filled in. */
public final class SettingsStill {
    private SettingsStill() {}

    public static void install(Activity activity) {
        // Post: touching the window before Firefox has set it up can crash the activity.
        new Handler(Looper.getMainLooper()).post(() -> {
            View root = activity.getWindow().getDecorView();
            root.getViewTreeObserver().addOnGlobalLayoutListener(() -> still(root, false));
        });
    }

    private static void still(View view, boolean inSettings) {
        if (!(view instanceof ViewGroup)) return;
        for (Class<?> type = view.getClass(); inSettings && type != null; type = type.getSuperclass()) {
            if (!type.getName().equals("androidx.recyclerview.widget.RecyclerView")) continue;
            for (Method method : type.getMethods()) {
                if (!method.getName().equals("setItemAnimator")) continue;
                try {
                    method.invoke(view, new Object[] {null});
                } catch (Exception ignored) {
                    // The list then keeps its animation.
                }
            }
            return;
        }
        ViewGroup group = (ViewGroup) view;
        boolean settings = inSettings || group.getId() == android.R.id.list_container;
        for (int i = 0; i < group.getChildCount(); i++) still(group.getChildAt(i), settings);
    }
}
