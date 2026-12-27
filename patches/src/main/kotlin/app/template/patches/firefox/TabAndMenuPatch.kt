package app.template.patches.firefox

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructionsOrNull
import app.morphe.patcher.extensions.InstructionExtensions.removeInstruction
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction3rc
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val HOLD = "Lapp/template/extension/TabHold;"
private const val LABELS = "Lapp/template/extension/MenuLabels;"

private val NIGHTLY = Compatibility(
    name = "Firefox Nightly",
    packageName = "org.mozilla.fenix",
    apkFileType = ApkFileType.APK,
    appIconColor = 0xFF7139,
    targets = listOf(AppTarget(version = null, isExperimental = true)),
)

@Suppress("unused")
val holdTabsPatch = patch(
    name = "Hold tabs button for new tab",
    description = "Holding the tabs button opens a new tab. Tapping it still opens the tabs.",
    default = true,
) {
    compatibleWith(NIGHTLY)

    extendWith("extensions/extension.mpe")

    execute {
        mutableClassDefBy("Lorg/mozilla/fenix/HomeActivity;").methods.first { it.name == "onCreate" }
            .addInstructions(0, "invoke-static/range { p0 .. p0 }, $HOLD->activity(Landroid/app/Activity;)V")

        // The type that pairs a long press with its popup menu. Its name changes every build.
        var pair = ""

        listOf(
            "Lorg/mozilla/fenix/components/toolbar/BrowserToolbarMiddleware;" to "buildAction\$app",
            "Lorg/mozilla/fenix/home/toolbar/BrowserToolbarMiddleware;" to "buildHomeAction\$app",
        ).forEach { (type, name) ->
            val method = mutableClassDefBy(type).methods.firstOrNull { it.name == name }
                ?: throw PatchException("$name not found.")
            val code = method.instructionsOrNull?.toList() ?: throw PatchException("$name is empty.")
            val start = code.indexOfFirst {
                it.opcode == Opcode.NEW_INSTANCE &&
                    ((it as ReferenceInstruction).reference as TypeReference).type
                        .endsWith("TabCounterInteractions\$TabCounterLongClicked;")
            }
            if (start < 0) throw PatchException("Tabs button not found in $name.")
            // The button itself is built by the first range call after that.
            val end = (start until code.size).firstOrNull { code[it] is Instruction3rc }
                ?: throw PatchException("Tabs button call not found in $name.")
            val index = (start until end).lastOrNull {
                val call = code[it] as? Instruction35c
                val target = call?.reference as? MethodReference
                target != null && target.name == "<init>" && target.parameterTypes.size == 2
            } ?: throw PatchException("Long press setup not found in $name.")

            val call = code[index] as Instruction35c
            val target = call.reference as MethodReference
            pair = target.definingClass
            val event = call.registerD
            val menu = call.registerE
            // Arguments are: button, tab count, description, private browsing, ...
            val isPrivate = (code[end] as Instruction3rc).startRegister + 3
            method.addInstructions(
                index,
                """
                    invoke-static { v$event, v$isPrivate }, $HOLD->event(Ljava/lang/Object;Z)Ljava/lang/Object;
                    move-result-object v$event
                    check-cast v$event, ${target.parameterTypes[0]}
                    invoke-static { v$menu }, $HOLD->menu(Ljava/lang/Object;)Ljava/lang/Object;
                    move-result-object v$menu
                    check-cast v$menu, ${target.parameterTypes[1]}
                """,
            )
        }

        // Where a long press is handled, don't open the empty popup.
        val handlers = mutableListOf<String>()
        classDefForEach { classDef ->
            if (classDef.type != pair && classDef.methods.any { method ->
                    method.name == "invoke" && method.instructionsOrNull?.any {
                        it.opcode == Opcode.CHECK_CAST &&
                            ((it as ReferenceInstruction).reference as TypeReference).type == pair
                    } == true
                }
            ) {
                handlers.add(classDef.type)
            }
        }
        var hooks = 0
        handlers.forEach { type ->
            mutableClassDefBy(type).methods.filter { it.name == "invoke" }.forEach methods@{ method ->
                val code = method.instructionsOrNull?.toList() ?: return@methods
                val cast = code.indexOfFirst {
                    it.opcode == Opcode.CHECK_CAST &&
                        ((it as ReferenceInstruction).reference as TypeReference).type == pair
                }
                if (cast < 0) return@methods
                val index = (cast until code.size).firstOrNull {
                    ((code[it] as? ReferenceInstruction)?.reference as? MethodReference)?.name == "setValue"
                } ?: return@methods
                val call = code[index] as? Instruction35c ?: return@methods
                val interaction = (code[cast] as OneRegisterInstruction).registerA
                method.removeInstruction(index)
                method.addInstructions(
                    index,
                    "invoke-static { v${call.registerC}, v${call.registerD}, v$interaction }, " +
                        "$HOLD->open(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V",
                )
                hooks++
            }
        }
        if (hooks == 0) throw PatchException("Long press handler not found.")
    }
}

@Suppress("unused")
val menuLabelsPatch = patch(
    name = "Option to remove menu labels",
    description = "Adds a switch on the Customize menu screen that leaves only icons on the menu's icon rows.",
    default = true,
) {
    compatibleWith(NIGHTLY)

    extendWith("extensions/extension.mpe")

    execute {
        var grid = ""
        classDefForEach { classDef ->
            if (classDef.sourceFile == "MenuGridItem.kt") grid = classDef.type
        }
        if (grid.isEmpty()) throw PatchException("Menu icon button not found.")
        val draw = mutableClassDefBy(grid).methods.firstOrNull { it.parameterTypes.size >= 10 }
            ?: throw PatchException("Menu icon button drawing not found.")
        draw.addInstructions(
            0,
            """
                invoke-static/range { p0 .. p0 }, $LABELS->title(Ljava/lang/Object;)Ljava/lang/Object;
                move-result-object p0
                check-cast p0, ${draw.parameterTypes[0]}
            """,
        )

        // The switch sits under the list on the "Customize menu" screen.
        val editor = mutableClassDefBy("Lorg/mozilla/fenix/components/menu/compose/customize/CustomizeMenuFragment;")
            .methods.firstOrNull { it.name == "onCreateView" }
            ?: throw PatchException("Customize menu screen not found.")
        wrapView(editor, "$LABELS->withSwitch(Landroid/view/View;)Landroid/view/View;")
    }
}
