"""Finds Firefox's color classes by name too, because Nightly's source file names do not match."""
import pathlib

path = next(pathlib.Path("patches/src/main/kotlin/app/fxaccent").rglob("AccentColorPatch.kt"))
text = path.read_text()

def swap(old, new):
    global text
    assert text.count(old) == 1, old
    text = text.replace(old, new)

swap("classDefForEach { if (it.sourceFile in COLOR_SOURCE_FILES) classes += it }",
     """classDefForEach {
        if (it.sourceFile in COLOR_SOURCE_FILES || it.type.startsWith("Lmozilla/components/ui/colors/")) classes += it
    }""")
start = text.index("    val novaClass = classes.firstOrNull")
end = text.index("    // The helpers are added to NovaColors", start)
text = text[:start] + """    val withPurple = classes.filter { c -> c.methods.any { findColorLiterals(it, remapper).isNotEmpty() } }
    val novaClass = withPurple.firstOrNull { it.type == "Lmozilla/components/ui/colors/NovaColors;" }
        ?: withPurple.firstOrNull { it.sourceFile == NOVA_COLORS_SOURCE_FILE }
        ?: withPurple.maxByOrNull { c -> c.methods.sumOf { findColorLiterals(it, remapper).size } }
        ?: throw PatchException(
            "No purple colors found. Color classes seen: " + classes.joinToString { "${it.type} ${it.sourceFile}" },
        )

""" + text[end:]
path.write_text(text)
print("Accent patch adjusted")
