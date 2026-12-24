package app.template.patches.firefox

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch

private val NIGHTLY = Compatibility(
    name = "Firefox Nightly",
    packageName = "org.mozilla.fenix",
    apkFileType = ApkFileType.APK,
    appIconColor = 0xFF7139,
    targets = listOf(AppTarget(version = null, isExperimental = true)),
)

private object Brand

private fun brandFile(path: String): ByteArray =
    Brand::class.java.classLoader!!.getResourceAsStream("firefoxbrand/$path")?.use { it.readBytes() }
        ?: throw PatchException("Missing branding file: $path")

@Suppress("unused")
val brandingPatch = patch(
    name = "Regular Firefox name and icon",
    description = "Makes Nightly look like regular Firefox.",
    default = true,
) {
    compatibleWith(NIGHTLY)

    execute {
        val res = get("res")
        val folders = res.listFiles()!!.filter { it.isDirectory }

        // Name, in every language.
        folders.filter { it.name.startsWith("values") }.forEach { folder ->
            folder.listFiles()!!.filter { it.name.contains("string") }.forEach { file ->
                val text = file.readText()
                if ("Firefox Nightly" in text) file.writeText(text.replace("Firefox Nightly", "Firefox"))
            }
        }

        // Icon background.
        val colors = res.resolve("values/colors.xml")
        colors.writeText(
            colors.readText().replace(
                Regex("(<color name=\"ic_launcher_background\">)[^<]*(</color>)"),
                "$1#15141A$2",
            ),
        )

        // Icons and home screen logo.
        var replaced = 0
        String(brandFile("files.txt")).lines().filter { it.isNotBlank() }.forEach { path ->
            val folder = path.substringBefore('/')
            val name = path.substringAfter('/')
            if (folder == "color") {
                res.resolve("color").mkdirs()
                res.resolve(path).writeBytes(brandFile(path))
                return@forEach
            }
            // The decoded app may add a version ending to folder names, such as -v4.
            folders.filter { it.name == folder || it.name.startsWith("$folder-v") }.forEach { target ->
                val old = target.resolve(name)
                if (old.exists()) {
                    old.writeBytes(brandFile(path))
                    replaced++
                }
            }
        }
        if (replaced == 0) throw PatchException("No Nightly icons found to replace.")
    }
}
