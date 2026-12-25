package app.template.patches.firefox

import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction3rc
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val BUILDER = "Landroid/app/Notification\$Builder;"

private fun buildsNotification(instruction: Instruction): Boolean {
    val method = (instruction as? ReferenceInstruction)?.reference as? MethodReference ?: return false
    return method.definingClass == BUILDER && method.name == "build"
}

@Suppress("unused")
val liveAlertsPatch = patch(
    name = "Live alerts",
    description = "Shows downloads, private tabs and camera or microphone use as Android Live Updates " +
        "(OnePlus Live Alerts). Needs Android 16 or newer.",
    default = true,
) {
    compatibleWith(
        Compatibility(
            name = "Firefox",
            packageName = "org.mozilla.firefox",
            apkFileType = ApkFileType.APK,
            appIconColor = 0xFF7139,
            targets = listOf(
                AppTarget(version = "162.0.3", isExperimental = true),
                AppTarget(version = "161.0.1", isExperimental = true),
            ),
        ),
    )

    extendWith("extensions/extension.mpe")

    execute {
        document("AndroidManifest.xml").use { manifest ->
            val permission = manifest.createElement("uses-permission")
            permission.setAttribute("android:name", "android.permission.POST_PROMOTED_NOTIFICATIONS")
            manifest.documentElement.appendChild(permission)
        }

        // Every notification Firefox builds goes through our code first.
        val found = mutableListOf<String>()
        classDefForEach { classDef ->
            // Skip the added code: it must keep calling the real method.
            if (classDef.type.startsWith("Lapp/")) return@classDefForEach
            if (classDef.methods.any { m -> m.implementation?.instructions?.any(::buildsNotification) == true }) {
                found += classDef.type
            }
        }
        if (found.isEmpty()) throw PatchException("No notification builder found.")

        val wanted = found.toSet()
        val classes = mutableListOf<com.android.tools.smali.dexlib2.iface.ClassDef>()
        classDefForEach { if (it.type in wanted) classes += it }
        classes.forEach { classDef ->
            mutableClassDefBy(classDef).methods.forEach { method ->
                val instructions = method.implementation?.instructions?.toList() ?: return@forEach
                instructions.forEachIndexed { index, instruction ->
                    if (!buildsNotification(instruction)) return@forEachIndexed
                    val call = when (instruction) {
                        is Instruction35c -> "invoke-static { v${instruction.registerC} }"
                        is Instruction3rc ->
                            "invoke-static/range { v${instruction.startRegister} .. v${instruction.startRegister} }"
                        else -> throw PatchException("Unexpected call in ${classDef.type}")
                    }
                    method.replaceInstruction(
                        index,
                        "$call, Lapp/template/extension/LiveAlerts;->" +
                            "build($BUILDER)Landroid/app/Notification;",
                    )
                }
            }
        }
    }
}
