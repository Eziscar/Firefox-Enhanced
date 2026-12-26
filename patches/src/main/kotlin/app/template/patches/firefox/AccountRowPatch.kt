package app.template.patches.firefox

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.listDecodableFiles
import app.morphe.patcher.patch.patch
import org.w3c.dom.Element

private val FIREFOX_ACCOUNT = Compatibility(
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
val accountRowPatch = patch(
    name = "Larger account row",
    description = "Bigger profile picture and email text on the account row in Settings.",
    default = true,
) {
    compatibleWith(FIREFOX_ACCOUNT)

    execute {
        val layouts = listDecodableFiles("res/**").filter {
            it.startsWith("res/layout") && it.endsWith("/account_preference.xml")
        }
        if (layouts.isEmpty()) throw PatchException("Account row layout not found.")
        layouts.forEach { path ->
            document(path).use { xml ->
                val all = xml.getElementsByTagName("*")
                val views = (0 until all.length).map { all.item(it) as Element }
                fun view(id: String) = views.firstOrNull { it.getAttribute("android:id").endsWith(id) }
                    ?: throw PatchException("Account row view not found: $id")

                view("id/icon").apply {
                    setAttribute("android:layout_width", "40dp")
                    setAttribute("android:layout_height", "40dp")
                    // 8dp each side, so the text stays in line with the other rows.
                    setAttribute("android:layout_marginStart", "-8dp")
                }
                (view("id/email").parentNode as Element)
                    .setAttribute("android:layout_marginStart", "7dp")
                view("id/email").setAttribute("android:textSize", "16sp")
            }
        }
    }
}
