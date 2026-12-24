package app.template.patches.firefox

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByStrings
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch

private const val MODS = "Lapp/template/extension/FirefoxMods;"

private val FIREFOX_ICONS = Compatibility(
    name = "Firefox",
    packageName = "org.mozilla.firefox",
    apkFileType = ApkFileType.APK,
    appIconColor = 0xFF7139,
    targets = listOf(
        AppTarget(version = "162.0.3", isExperimental = true),
        AppTarget(version = "161.0.1", isExperimental = true),
    ),
)

@Suppress("unused")
val shortcutIconsPatch = patch(
    name = "Load shortcut icons",
    description = "Loads the site's own icon for shortcuts that have none yet.",
    default = true,
) {
    compatibleWith(FIREFOX_ICONS)

    extendWith("extensions/extension.mpe")

    execute {
        // Class names change every build, so find them by the text they print.
        fun classWith(text: String) = classDefByStrings(text).map { it.type }.singleOrNull()
            ?: throw PatchException("Expected one class with \"$text\"")

        val request = classWith("IconRequest(url=")
        val resource = classWith("Resource(url=")

        // The function that downloads icons: (Context, IconRequest, List, List, size).
        val loaders = mutableListOf<String>()
        classDefForEach { classDef ->
            val found = classDef.methods.any { method ->
                val types = method.parameterTypes.map { it.toString() }
                types.size == 5 && types[0] == "Landroid/content/Context;" && types[1] == request &&
                    types[2] == "Ljava/util/List;" && types[3] == "Ljava/util/List;"
            }
            if (found) loaders += classDef.type
        }
        val loader = loaders.singleOrNull()
            ?: throw PatchException("Expected one icon loader, found $loaders")

        mutableClassDefBy(loader).methods.single { method ->
            val types = method.parameterTypes.map { it.toString() }
            types.size == 5 && types[1] == request
        }.addInstructions(
            0,
            """
                const-class v0, $resource
                invoke-static { p1, v0 }, $MODS->icons(Ljava/lang/Object;Ljava/lang/Class;)Ljava/lang/Object;
                move-result-object p1
                check-cast p1, $request
            """,
        )
    }
}
