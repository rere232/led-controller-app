package fr.ledlibre.ui.theme

import androidx.compose.ui.graphics.Color
import fr.ledlibre.data.PaletteChoice

/** Couleurs sources des palettes fixes ; chaque palette en dérive son thème clair et sombre. */
object PaletteSources {
    const val NEON = 0xFFE040FB.toInt()
    const val OCEAN = 0xFF0077B6.toInt()
    const val FOREST = 0xFF2E7D32.toInt()
    const val SUNSET = 0xFFF4511E.toInt()
    const val MONOCHROME = 0xFF808080.toInt()

    /** Couleur source d'une palette fixe, ou null pour Material You (couleurs du système). */
    fun of(palette: PaletteChoice, customAccent: Int): Int? = when (palette) {
        PaletteChoice.MATERIAL_YOU -> null
        PaletteChoice.NEON -> NEON
        PaletteChoice.OCEAN -> OCEAN
        PaletteChoice.FOREST -> FOREST
        PaletteChoice.SUNSET -> SUNSET
        PaletteChoice.MONOCHROME -> MONOCHROME
        PaletteChoice.CUSTOM -> customAccent
    }
}

/**
 * Curseur des sliders en dégradé : il est dessiné sur la couleur choisie (qui peut être
 * n'importe laquelle), donc blanc cerclé de sombre quel que soit le thème.
 */
val SliderThumb = Color.White
val SliderThumbOutline = Color.Black.copy(alpha = 0.45f)
