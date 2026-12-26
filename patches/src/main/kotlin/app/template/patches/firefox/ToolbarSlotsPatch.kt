package app.template.patches.firefox

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructionsOrNull
import app.morphe.patcher.extensions.InstructionExtensions.removeInstruction
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val SLOTS = "Lapp/template/extension/ToolbarSlots;"
private const val STILL = "Lapp/template/extension/SettingsStill;"
private const val MIDDLEWARE = "Lorg/mozilla/fenix/components/toolbar/BrowserToolbarMiddleware"
private const val ACTION = "$MIDDLEWARE\$ToolbarAction;"

private val NIGHTLY_ONLY = Compatibility(
    name = "Firefox Nightly",
    packageName = "org.mozilla.fenix",
    apkFileType = ApkFileType.APK,
    appIconColor = 0xFF7139,
    targets = listOf(AppTarget(version = null, isExperimental = true)),
)

private object ToolbarHomeOnCreate : Fingerprint(
    definingClass = "Lorg/mozilla/fenix/HomeActivity;",
    name = "onCreate",
    parameters = listOf("Landroid/os/Bundle;"),
)

@Suppress("unused")
val toolbarSlotsPatch = patch(
    name = "Change every toolbar button",
    description = "Choose each toolbar and navigation bar button except the menu, in Settings > " +
        "Customize. Also stops the animation when settings pages open.",
    default = true,
) {
    compatibleWith(NIGHTLY_ONLY)

    extendWith("extensions/extension.mpe")

    execute {
        ToolbarHomeOnCreate.method.addInstructions(
            0,
            "invoke-static/range { p0 .. p0 }, $STILL->install(Landroid/app/Activity;)V",
        )

        // Swap the button just before Firefox builds it.
        val middleware = mutableClassDefBy("$MIDDLEWARE;")
        listOf("buildNavigationActions", "buildEndBrowserActions").forEach { name ->
            val method = middleware.methods.firstOrNull { it.name == name }
                ?: throw PatchException("$name not found.")
            val code = method.instructionsOrNull?.toList() ?: throw PatchException("$name is empty.")
            val index = code.indexOfFirst {
                ((it as? ReferenceInstruction)?.reference as? MethodReference)?.name
                    ?.startsWith("buildAction") == true
            }
            val call = code.getOrNull(index) as? Instruction35c
                ?: throw PatchException("Button builder call not found in $name.")
            val action = call.registerD
            val swap = if (name == "buildNavigationActions") {
                "invoke-static { v$action }, $SLOTS->nav(Ljava/lang/Enum;)Ljava/lang/Enum;"
            } else {
                "invoke-static { v$action, v${call.registerF} }, $SLOTS->bar(Ljava/lang/Enum;Z)Ljava/lang/Enum;"
            }
            method.addInstructions(
                index,
                """
                    $swap
                    move-result-object v$action
                    check-cast v$action, $ACTION
                """,
            )
        }

        // Firefox only redraws these bars on navigation if its own shortcut is Back.
        // Always redraw, so that Back and Forward turn grey and active correctly.
        val observer = mutableClassDefBy("$MIDDLEWARE\$observePageNavigationStatus\$1\$2;")
        var removed = 0
        observer.methods.filter { it.name.startsWith("emit") }.forEach { method ->
            val code = method.instructionsOrNull?.toList() ?: return@forEach
            val checks = code.indices.filter {
                ((code[it] as? ReferenceInstruction)?.reference as? MethodReference)?.name == "fromValue"
            }.mapNotNull { from ->
                (from until code.size).firstOrNull { code[it].opcode == Opcode.IF_NE }
            }
            checks.distinct().sortedDescending().forEach {
                method.removeInstruction(it)
                removed++
            }
        }
        if (removed != 2) throw PatchException("Expected two Back shortcut checks, found $removed.")

        var appPackage = ""
        document("AndroidManifest.xml").use { manifest ->
            appPackage = manifest.documentElement.getAttribute("package")
            val activity = manifest.createElement("activity")
            activity.setAttribute("android:name", "app.template.extension.ToolbarSlots\$SettingsActivity")
            activity.setAttribute("android:exported", "false")
            activity.setAttribute("android:theme", "@android:style/Theme.Translucent.NoTitleBar")
            manifest.getElementsByTagName("application").item(0).appendChild(activity)
        }

        document("res/xml/customization_preferences.xml").use { xml ->
            val row = xml.createElement("androidx.preference.Preference")
            row.setAttribute("android:title", "Toolbar buttons")
            row.setAttribute("android:summary", "Choose every button except the menu")
            row.setAppAttribute("iconSpaceReserved", "false")
            val intent = xml.createElement("intent")
            intent.setAttribute("android:action", "toolbar_slots")
            intent.setAttribute("android:targetPackage", appPackage)
            intent.setAttribute("android:targetClass", "app.template.extension.ToolbarSlots\$SettingsActivity")
            row.appendChild(intent)
            xml.documentElement.appendChild(row)
        }
    }
}
