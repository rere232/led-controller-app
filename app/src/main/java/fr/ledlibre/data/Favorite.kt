package fr.ledlibre.data

/** Couleur favorite : teinte et saturation entre 0 et 1 (la luminosité reste celle du slider). */
data class Favorite(val hue: Float, val sat: Float)

/** Format de stockage des favoris, identique à la v1 : "h,s;h,s;...". Pur Kotlin. */
object FavoritesCodec {
    val DEFAULTS = listOf(
        Favorite(0f, 1f), Favorite(0.08f, 1f), Favorite(0.33f, 1f),
        Favorite(0.6f, 1f), Favorite(0.8f, 1f), Favorite(0f, 0f),
    )

    fun encode(favorites: List<Favorite>): String = favorites.joinToString(";") { "${it.hue},${it.sat}" }

    /** Ignore les entrées illisibles ; renvoie les favoris par défaut si rien n'est lisible. */
    fun decode(raw: String?): List<Favorite> {
        val parsed = raw.orEmpty().split(";").mapNotNull { e ->
            val p = e.split(",")
            if (p.size != 2) return@mapNotNull null
            val h = p[0].toFloatOrNull() ?: return@mapNotNull null
            val s = p[1].toFloatOrNull() ?: return@mapNotNull null
            Favorite(h, s)
        }
        return parsed.ifEmpty { DEFAULTS }
    }
}
