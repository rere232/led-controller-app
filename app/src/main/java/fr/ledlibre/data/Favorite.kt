package fr.ledlibre.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Couleur favorite : teinte et saturation entre 0 et 1 (la luminosité reste celle du slider), nom optionnel. */
@Serializable
data class Favorite(val hue: Float, val sat: Float, val name: String? = null)

/**
 * Stockage des favoris. Depuis le lot 2 : JSON (pour le nom). Le format de la v1 ("h,s;h,s;...")
 * reste lisible pour la migration. Pur Kotlin.
 */
object FavoritesCodec {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(Favorite.serializer())

    fun encodeJson(favorites: List<Favorite>): String = json.encodeToString(serializer, favorites)

    /** null si le texte est illisible. */
    fun decodeJson(raw: String): List<Favorite>? = runCatching { json.decodeFromString(serializer, raw) }.getOrNull()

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
