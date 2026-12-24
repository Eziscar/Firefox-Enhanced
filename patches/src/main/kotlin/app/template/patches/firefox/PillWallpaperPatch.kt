package app.template.patches.firefox

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.patch

private const val MODS = "Lapp/template/extension/FirefoxMods;"
private const val PICKER = "app.template.extension.FirefoxMods\$WallpaperPicker"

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
    description = "Floating navigation bar while browsing, plus an app icon to set your own wallpaper.",
    default = true,
) {
    compatibleWith(FIREFOX_UI)

    extendWith("extensions/extension.mpe")

    execute {
        HomeActivityOnCreate.method.addInstructions(
            0,
            "invoke-static/range { p0 .. p0 }, $MODS->install(Landroid/app/Activity;)V",
        )

        // Add the wallpaper picker to the app, with its own launcher icon.
        document("AndroidManifest.xml").use { manifest ->
            val activity = manifest.createElement("activity").apply {
                setAttribute("android:name", PICKER)
                setAttribute("android:label", "Firefox wallpaper")
                setAttribute("android:exported", "true")
                setAttribute("android:taskAffinity", "")
                setAttribute("android:excludeFromRecents", "true")
            }
            val filter = manifest.createElement("intent-filter")
            filter.appendChild(
                manifest.createElement("action").apply {
                    setAttribute("android:name", "android.intent.action.MAIN")
                },
            )
            filter.appendChild(
                manifest.createElement("category").apply {
                    setAttribute("android:name", "android.intent.category.LAUNCHER")
                },
            )
            activity.appendChild(filter)
            manifest.getElementsByTagName("application").item(0).appendChild(activity)
        }
    }
}
