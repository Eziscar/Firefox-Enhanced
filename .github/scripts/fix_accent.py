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

# Give backgrounds, menus and the address bar the accent hue instead of gray.
path = pathlib.Path("extensions/accent/src/main/java/app/fxaccent/FxPalette.java")
text = path.read_text()
swap("if (seed >= 0 || style != null) {",
     """int tint = application.getSharedPreferences("firefox_mods", 0).getInt("tint", 2);
            if (seed >= 0 || style != null || tint > 0) {""")
swap('Log.i(TAG, String.format("Palette %06X %s", seed, style));',
     """tint(lightColors, seed, tint);
                tint(darkColors, seed, tint);
                Log.i(TAG, String.format("Palette %06X %s", seed, style));""")
swap("    /** Whether the colors depend on the system palette",
     """    /** Recolors the gray surfaces with the hue of the seed, keeping each tone so text stays readable. */
    private static void tint(int[] colors, int seed, int level) {
        if (level <= 0 || level > 3) return;
        double hue = Hct.fromInt(seed | 0xFF000000).getHue();
        double chroma = new double[] {0, 14, 28, 44}[level];
        for (int i = 0; i < colors.length; i++) {
            String name = Palette.NAMES[i];
            if (colors[i] == 0 || name == null || name.equals("surface_disabled")) continue;
            if (name.startsWith("neutral") || name.startsWith("surface") || name.startsWith("background")) {
                colors[i] = Hct.from(hue, chroma, Hct.fromInt(colors[i]).getTone()).toInt();
            }
        }
    }

    /** Whether the colors depend on the system palette""")
path.write_text(text)
print("Surfaces tinted")
