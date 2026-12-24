package app.template.patches.firefox

import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByStrings
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.w3c.dom.Element

// Test tag on the address box (FullDisplayToolbar.kt).
private const val ADDRESS_BOX_TAG = "ADDRESSBAR_URL_BOX"

// Heights in dp, as the raw bits of a Float, and their smaller replacements.
private val SMALLER = mapOf(
    56f.toRawBits() to 44f.toRawBits(),
    48f.toRawBits() to 36f.toRawBits(),
)

private val FIREFOX_SLIM = Compatibility(
    name = "Firefox",
    packageName = "org.mozilla.firefox",
    apkFileType = ApkFileType.APK,
    appIconColor = 0xFF7139,
    targets = listOf(AppTarget(version = "162.0.3", isExperimental = true)),
)

@Suppress("unused")
val slimAddressBarPatch = patch(
    name = "Slim address bar",
    description = "Makes the address bar shorter while browsing.",
    default = true,
) {
    compatibleWith(FIREFOX_SLIM)

    execute {
        // The space Firefox keeps free above the page must shrink with the bar, or a gap appears.
        document("res/values/dimens.xml").use { xml ->
            val dimens = xml.getElementsByTagName("dimen")
            var resized = 0
            for (i in 0 until dimens.length) {
                val dimen = dimens.item(i) as Element
                if (dimen.getAttribute("name").startsWith("composable_browser_toolbar_height")) {
                    dimen.textContent = "52dp"
                    resized++
                }
            }
            if (resized == 0) throw PatchException("Toolbar height not found.")
        }

        var changed = 0
        classDefByStrings(ADDRESS_BOX_TAG).forEach { classDef ->
            mutableClassDefBy(classDef).methods.forEach methods@{ method ->
                val code = method.implementation?.instructions?.toList() ?: return@methods
                val hasTag = code.any {
                    ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == ADDRESS_BOX_TAG
                }
                if (!hasTag) return@methods

                code.forEachIndexed { index, instruction ->
                    if (instruction.opcode != Opcode.CONST_HIGH16) return@forEachIndexed
                    val smaller = SMALLER[(instruction as NarrowLiteralInstruction).narrowLiteral]
                        ?: return@forEachIndexed
                    val register = (instruction as OneRegisterInstruction).registerA
                    method.replaceInstruction(index, "const/high16 v$register, $smaller")
                    changed++
                }
            }
        }
        if (changed == 0) {
            throw PatchException("Address bar height not found. Turn this patch off and patch again.")
        }
    }
}
