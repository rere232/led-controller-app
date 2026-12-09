package fr.ledlibre.protocol

/** Famille de couleur, pour l'annoncer avec des mots (TalkBack). */
enum class HueName { RED, ORANGE, YELLOW, GREEN, CYAN, BLUE, PURPLE, MAGENTA, PINK, WHITE, GRAY, BLACK }

/** Nuance qui accompagne le nom : « rouge vif », « bleu foncé », « vert pâle ». */
enum class ToneName { NONE, VIVID, DARK, PALE, LIGHT }

data class ColorName(val hue: HueName, val tone: ToneName)

/**
 * Nom lisible d'une couleur (« rouge vif » plutôt que « #FF0000 »), pour les pastilles annoncées
 * par TalkBack. Pur Kotlin, testé ; les mots viennent des ressources de chaque langue.
 */
object ColorNames {
    fun of(c: Rgb): ColorName {
        val hsv = ColorInput.rgbToHsv(c)
        val deg = hsv.h * 360f
        val s = hsv.s
        val v = hsv.v
        if (v < 0.12f) return ColorName(HueName.BLACK, ToneName.NONE)
        if (s < 0.12f) {
            return when {
                v > 0.9f -> ColorName(HueName.WHITE, ToneName.NONE)
                v < 0.4f -> ColorName(HueName.GRAY, ToneName.DARK)
                v > 0.7f -> ColorName(HueName.GRAY, ToneName.LIGHT)
                else -> ColorName(HueName.GRAY, ToneName.NONE)
            }
        }
        val hue = when {
            deg < 15f || deg >= 345f -> HueName.RED
            deg < 45f -> HueName.ORANGE
            deg < 70f -> HueName.YELLOW
            deg < 160f -> HueName.GREEN
            deg < 200f -> HueName.CYAN
            deg < 255f -> HueName.BLUE
            deg < 290f -> HueName.PURPLE
            // Magenta peu saturé et clair : on parle de rose.
            s < 0.6f && v > 0.7f -> HueName.PINK
            else -> HueName.MAGENTA
        }
        val tone = when {
            v < 0.45f -> ToneName.DARK
            s < 0.45f -> ToneName.PALE
            s > 0.85f && v > 0.85f -> ToneName.VIVID
            else -> ToneName.NONE
        }
        return ColorName(hue, tone)
    }
}
