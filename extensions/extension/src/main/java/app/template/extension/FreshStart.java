package app.template.extension;

import android.app.Application;
import android.content.Context;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.Scanner;

/** Forgets the saved tabs before Firefox restores them. */
public final class FreshStart {
    public static void clear(Application app) {
        String name = app.getPackageName();
        // Firefox has helper processes; only the main one may do this.
        try (InputStream in = new FileInputStream("/proc/self/cmdline")) {
            String process = new Scanner(in, "UTF-8").useDelimiter("\0").next();
            if (!name.equals(process.trim())) return;
        } catch (Exception e) {
            return;
        }
        if (!on(app, "fenix_preferences") && !on(app, name + "_preferences")) return;
        String session = "mozilla_components_session_storage_gecko.json";
        for (String suffix : new String[] {"", ".bak", ".new"}) {
            new File(app.getFilesDir(), session + suffix).delete();
        }
    }

    private static boolean on(Context context, String file) {
        return context.getSharedPreferences(file, Context.MODE_PRIVATE)
                .getBoolean("fxmods_fresh_start", false);
    }
}
