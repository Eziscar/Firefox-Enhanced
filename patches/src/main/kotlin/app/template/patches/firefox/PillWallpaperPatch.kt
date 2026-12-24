package app.template.patches.firefox

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.patch

private const val MODS = "Lapp/template/extension/FirefoxMods;"
private const val PICKER = "app.template.extension.FirefoxMods\$SettingsActivity"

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
    name = "Pill navigation bar and custom wallpaper",
    description = "Floating navigation bar while browsing, with wallpaper and transparency options in Settings > Customize.",
    default = true,
) {
    compatibleWith(FIREFOX_UI)

    extendWith("extensions/extension.mpe")

    execute {
        HomeActivityOnCreate.method.addInstructions(
            0,
            "invoke-static/range { p0 .. p0 }, $MODS->install(Landroid/app/Activity;)V",
        )

        // Register the options screen.
        document("AndroidManifest.xml").use { manifest ->
            val activity = manifest.createElement("activity").apply {
                setAttribute("android:name", PICKER)
                setAttribute("android:label", "Patch options")
                setAttribute("android:exported", "false")
                setAttribute("android:theme", "@android:style/Theme.DeviceDefault.DayNight")
            }
            manifest.getElementsByTagName("application").item(0).appendChild(activity)
        }

        // Add an entry to Firefox's Customize settings that opens it.
        document("res/xml/customization_preferences.xml").use { xml ->
            val entry = xml.createElement("androidx.preference.Preference").apply {
                setAttribute("android:title", "Patch options")
                setAttribute("android:summary", "Wallpaper and transparency")
            }
            val intent = xml.createElement("intent").apply {
                setAttribute("android:targetPackage", "org.mozilla.firefox")
                setAttribute("android:targetClass", PICKER)
            }
            entry.appendChild(intent)
            xml.documentElement.appendChild(entry)
        }
    }
}
