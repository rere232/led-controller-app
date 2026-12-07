package fr.ledlibre.data

import org.junit.Assert.assertEquals
import org.junit.Test

class FavoritesCodecTest {

    @Test fun reads_v1_format() = assertEquals(
        listOf(Favorite(0.5f, 1f), Favorite(0.25f, 0f)),
        FavoritesCodec.decode("0.5,1.0;0.25,0.0"),
    )

    @Test fun round_trip() {
        val favs = listOf(Favorite(0.08f, 1f), Favorite(0.6f, 0.3f))
        assertEquals(favs, FavoritesCodec.decode(FavoritesCodec.encode(favs)))
    }

    @Test fun skips_garbage_entries() =
        assertEquals(listOf(Favorite(0.1f, 0.2f)), FavoritesCodec.decode("x,y;0.1,0.2;1;;3,4,5"))

    @Test fun json_round_trip_keeps_names() {
        val favs = listOf(Favorite(0.1f, 1f, "Salon"), Favorite(0.5f, 0.2f))
        assertEquals(favs, FavoritesCodec.decodeJson(FavoritesCodec.encodeJson(favs)))
    }

    @Test fun broken_json_is_rejected() = assertEquals(null, FavoritesCodec.decodeJson("[{"))

    @Test fun empty_or_missing_gives_defaults() {
        assertEquals(FavoritesCodec.DEFAULTS, FavoritesCodec.decode(null))
        assertEquals(FavoritesCodec.DEFAULTS, FavoritesCodec.decode(""))
    }
}
