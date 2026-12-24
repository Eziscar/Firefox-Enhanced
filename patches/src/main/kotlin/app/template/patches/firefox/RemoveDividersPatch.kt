package app.template.patches.firefox

import app.morphe.patcher.extensions.InstructionExtensions.instructionsOrNull
import app.morphe.patcher.extensions.InstructionExtensions.removeInstruction
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByStrings
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

// Test tag that Firefox puts on the toolbar divider (TopDividerColumn.kt).
private const val DIVIDER_TAG = "bottom_chrome_divider"

private val FIREFOX = Compatibility(
    name = "Firefox",
    packageName = "org.mozilla.firefox",
    apkFileType = ApkFileType.APK,
    appIconColor = 0xFF7139,
    targets = listOf(
        AppTarget(version = "162.0.3", isExperimental = true),
        AppTarget(version = "161.0.1", isExperimental = true),
    ),
)

private fun Instruction.string() =
    ((this as? ReferenceInstruction)?.reference as? StringReference)?.string

private fun Instruction.staticCall(): MethodReference? {
    if (opcode != Opcode.INVOKE_STATIC && opcode != Opcode.INVOKE_STATIC_RANGE) return null
    return (this as? ReferenceInstruction)?.reference as? MethodReference
}

private fun MethodReference.key() =
    "$definingClass->$name(${parameterTypes.joinToString("")})$returnType"

// A Compose divider returns nothing and takes a Modifier, a Color (long) and a Composer.
private fun MethodReference.looksLikeDivider(): Boolean {
    val types = parameterTypes.map { it.toString() }
    return returnType == "V" && "J" in types && "I" in types && types.any { it.startsWith("L") }
}

@Suppress("unused")
val removeDividersPatch = patch(
    name = "Remove divider lines",
    description = "Removes the gray line on the toolbars. Also removes other Compose divider lines.",
    default = true,
) {
    compatibleWith(FIREFOX)

    execute {
        // 1. Find the divider function through the one call that is easy to identify.
        val dividers = mutableSetOf<String>()
        classDefByStrings(DIVIDER_TAG).forEach { classDef ->
            classDef.methods.forEach methods@{ method ->
                val code = method.implementation?.instructions?.toList() ?: return@methods
                val tagIndex = code.indexOfFirst { it.string() == DIVIDER_TAG }
                if (tagIndex < 0) return@methods
                code.drop(tagIndex + 1)
                    .mapNotNull { it.staticCall() }
                    .firstOrNull { it.looksLikeDivider() }
                    ?.let { dividers += it.key() }
            }
        }
        if (dividers.size != 1) {
            throw PatchException("Expected one divider function, found ${dividers.size}: $dividers")
        }

        // 2. Find every class that calls it.
        val callers = mutableListOf<String>()
        classDefForEach { classDef ->
            val calls = classDef.methods.any { method ->
                method.implementation?.instructions?.any { it.staticCall()?.key() in dividers } == true
            }
            if (calls) callers += classDef.type
        }

        // 3. Delete the calls.
        callers.forEach { type ->
            val classDef = mutableClassDefBy(type)
            classDef.methods.forEach methods@{ method ->
                val code = method.instructionsOrNull ?: return@methods
                for (index in code.indices.reversed()) {
                    if (code[index].staticCall()?.key() in dividers) method.removeInstruction(index)
                }
            }
        }
    }
}
