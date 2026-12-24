package app.template.patches.firefox

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.patch
import org.w3c.dom.Document
import org.w3c.dom.Element

private const val MODS = "Lapp/template/extension/FirefoxMods;"
private const val PICKER = "app.template.extension.FirefoxMods\$OptionActivity"

private val FIREFOX_UI = Compatibility(
    name = "Firefox",
    packageName = "org.mozilla.firefox",
    apkFileType = ApkFileType.APK,
    appIconColor = 0xFF7139,
    targets = listOf(
        AppTarget(version = "162.0.3", isExperimental = true),
        AppTarget(version = "161.0.1", isExperimental = true),
    ),
)

private object HomeActivityOnCreate : Fingerprint(
    definingClass = "Lorg/mozilla/fenix/HomeActivity;",
    name = "onCreate",
    parameters = listOf("Landroid/os/Bundle;"),
)

@Suppress("unused")
val pillAndWallpaperPatch = patch(
    name = "Floating navigation bar and custom wallpaper",
    description = "Floating navigation bar while browsing, with options inside Customize and Homepage settings. Also enables menu customization.",
    default = true,
) {
    compatibleWith(FIREFOX_UI)

    extendWith("extensions/extension.mpe")

    execute {
        HomeActivityOnCreate.method.addInstructions(
            0,
            "invoke-static/range { p0 .. p0 }, $MODS->install(Landroid/app/Activity;)V",
        )

        // Register the screen that shows the option dialogs.
        document("AndroidManifest.xml").use { manifest ->
            val activity = manifest.createElement("activity").apply {
                setAttribute("android:name", PICKER)
                setAttribute("android:exported", "false")
                setAttribute("android:theme", "@android:style/Theme.Translucent.NoTitleBar")
            }
            manifest.getElementsByTagName("application").item(0).appendChild(activity)
        }

        // Bar options, in Settings > Customize.
        document("res/xml/customization_preferences.xml").use { xml ->
            val category = xml.createElement("androidx.preference.PreferenceCategory").apply {
                setAttribute("android:title", "Floating navigation bar")
                setAttribute("android:layout", "@layout/preference_cat_style")
                setAttribute("app:iconSpaceReserved", "false")
            }
            category.addRow(xml, "shape", "Shape", "Pill, rounded, soft square or off")
            category.addRow(xml, "width", "Width", "How wide the floating bar is")
            category.addRow(xml, "height", "Height", "Make the bar taller or shorter")
            category.addRow(xml, "bottom_gap", "Bottom gap", "Distance from the bottom of the screen")
            category.addRow(xml, "corners", "Address bar corner size", "Roundness of the address bar")
            category.addRow(xml, "corner_style", "Address bar design", "Rounded, curved, capsule or flat")
            category.addRow(xml, "tint", "Menu and bar color", "How strongly the accent colors menus and bars")
            category.addRow(xml, "style", "Style", "Solid, tinted or glass look")
            category.addRow(xml, "transparency", "Transparency", "Fade the bar while browsing")
            xml.documentElement.appendChild(category)
        }

        // Wallpaper, in Settings > Homepage.
        document("res/xml/home_preferences.xml").use { xml ->
            val root = xml.documentElement
            val row = root.addRow(
                xml,
                "wallpaper",
                "Your own wallpaper",
                "Choose a picture wallpaper first, then pick your image",
            )
            val remove = root.addRow(
                xml,
                "remove_wallpaper",
                "Remove your wallpaper",
                "Bring back Firefox's own pictures",
            )
            // Put them first, next to Firefox's wallpapers.
            root.insertBefore(row, root.firstChild)
            root.insertBefore(remove, row.nextSibling)
        }
    }
}

/** Adds a settings row that opens one of the option dialogs. */
private fun Element.addRow(xml: Document, option: String, title: String, summary: String): Element {
    val row = xml.createElement("androidx.preference.Preference")
    row.setAttribute("android:title", title)
    row.setAttribute("android:summary", summary)
    row.setAttribute("app:iconSpaceReserved", "false")
    val intent = xml.createElement("intent")
    intent.setAttribute("android:action", option)
    intent.setAttribute("android:targetPackage", "org.mozilla.firefox")
    intent.setAttribute("android:targetClass", PICKER)
    row.appendChild(intent)
    appendChild(row)
    return row
}
