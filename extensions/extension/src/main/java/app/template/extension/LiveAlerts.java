package app.template.extension;

import android.app.Notification;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;

/** Turns Firefox's ongoing notifications into Android Live Updates. */
public final class LiveAlerts {
    /** Called instead of Notification.Builder.build(). */
    public static Notification build(Notification.Builder builder) {
        Notification made = builder.build();
        if (Build.VERSION.SDK_INT < 36) return made;
        try {
            Bundle extras = made.extras;
            boolean ongoing = (made.flags & Notification.FLAG_ONGOING_EVENT) != 0;
            boolean summary = (made.flags & Notification.FLAG_GROUP_SUMMARY) != 0;
            // Android already shows music and video in its own player, and won't promote it.
            boolean media = String.valueOf(extras.getString(Notification.EXTRA_TEMPLATE)).contains("Media");
            if (!ongoing || summary || media) return made;

            CharSequence title = extras.getCharSequence(Notification.EXTRA_TITLE);
            if (title == null || title.length() == 0) {
                title = extras.getCharSequence(Notification.EXTRA_TEXT);
                if (title == null) return made;
                builder.setContentTitle(title);
            }

            String chip = null;
            int max = extras.getInt(Notification.EXTRA_PROGRESS_MAX);
            boolean unknown = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE);
            if (max > 0 || unknown) {
                // A download: show the progress bar and the percentage.
                Class<?> kind = Class.forName("android.app.Notification$ProgressStyle");
                Object style = kind.getConstructor().newInstance();
                if (unknown) {
                    kind.getMethod("setProgressIndeterminate", boolean.class).invoke(style, true);
                } else {
                    int percent = (int) (extras.getInt(Notification.EXTRA_PROGRESS) * 100L / max);
                    percent = Math.max(0, Math.min(100, percent));
                    kind.getMethod("setProgress", int.class).invoke(style, percent);
                    chip = percent + "%";
                }
                builder.setStyle((Notification.Style) style);
            } else if (made.visibility == Notification.VISIBILITY_SECRET) {
                chip = "Private";
            } else if (Notification.CATEGORY_CALL.equals(made.category)) {
                chip = "Live";
            }

            Bundle ask = new Bundle();
            ask.putBoolean("android.requestPromotedOngoing", true);
            builder.addExtras(ask);
            builder.setColorized(false);
            if (chip != null) {
                try {
                    Notification.Builder.class.getMethod("setShortCriticalText", String.class)
                            .invoke(builder, chip);
                } catch (NoSuchMethodException ignored) {
                    // The chip then shows only the icon.
                }
            }
            return builder.build();
        } catch (Exception e) {
            Log.w("FirefoxMods", "Could not make a live alert", e);
            return made;
        }
    }
}
