package app.template.patches.firefox

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourcePatch
import app.template.patches.shared.Constants.APP_FIREFOX
import app.template.patches.shared.Constants.APP_NIGHTLY
import org.w3c.dom.Element

private const val EXTENSION = "Lapp/template/extension/Shortcuts;"

private val shortcutsRowPatch = resourcePatch {
    execute {
        var packageName = ""
        document("AndroidManifest.xml").use { packageName = it.documentElement.getAttribute("package") }

        // Firefox's on/off switch becomes a row that opens the Shortcuts page.
        document("res/xml/home_preferences.xml").use { xml ->
            val all = xml.documentElement.getElementsByTagName("*")
            val built = (0 until all.length).map { all.item(it) as Element }
                .firstOrNull { it.getAttribute("android:key").endsWith("/pref_key_show_top_sites") }
                ?: throw PatchException("Shortcuts switch not found.")
            val row = xml.createElement("androidx.preference.Preference")
            row.setAttribute("android:key", "fxmods_shortcuts")
            row.setAttribute("android:title", "Shortcuts")
            row.setAttribute("android:summary", "Show, labels and icon background")
            val intent = xml.createElement("intent")
            intent.setAttribute("android:action", "shortcuts")
            intent.setAttribute("android:targetPackage", packageName)
            intent.setAttribute("android:targetClass", PICKER)
            row.appendChild(intent)
            built.parentNode.insertBefore(row, built)
            built.setAttribute("android:layout", "@layout/fxmods_hidden")
        }
    }
}

@Suppress("unused")
val shortcutsPagePatch = patch(
    name = "Shortcuts page",
    description = "Turn shortcuts, their names and their circles on or off.",
    default = true,
) {
    compatibleWith(APP_FIREFOX, APP_NIGHTLY)
    dependsOn(shortcutsRowPatch)
    extendWith("extensions/extension.mpe")

    execute {
        val methods = mutableClassDefBy("Lorg/mozilla/fenix/home/topsites/TopSitesKt;").methods
        fun method(name: String) = methods.firstOrNull { it.name.startsWith(name) }
            ?: throw PatchException("$name not found.")

        method("TopSiteItemText-").addInstructions(
            0,
            """
                invoke-static/range { p0 .. p0 }, $EXTENSION->label(Ljava/lang/String;)Ljava/lang/String;
                move-result-object p0
            """,
        )
        // Arguments: two sizes, a number, then the circle's color (two registers).
        method("TopSiteFaviconCard-").addInstructions(
            0,
            """
                invoke-static/range { p3 .. p4 }, $EXTENSION->card(J)J
                move-result-wide p3
            """,
        )
    }
}
