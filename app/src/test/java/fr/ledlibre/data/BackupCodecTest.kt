package fr.ledlibre.data

import fr.ledlibre.effects.AppEffect
import fr.ledlibre.protocol.EffectFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {

    private val backup = Backup(
        favorites = listOf(Favorite(0f, 1f, "Rouge"), Favorite(0.6f, 0.4f)),
        scenes = listOf(
            BackupScene("Lecture", SceneIcon.HOME, false, SceneState(true, Look.Color(0.08f, 0.6f), 0.7f, 3)),
            BackupScene("Fête", SceneIcon.PLAY, true, SceneState(true, Look.Hardware(EffectFamily.B, 7), 1f, 9)),
            BackupScene("Bougie", SceneIcon.FACE, false, SceneState(true, Look.App(AppEffect.CANDLE), 0.4f, 5)),
            BackupScene("Nuit", SceneIcon.FACE, false, SceneState(power = false)),
        ),
    )

    /** Critère du lot 2 : une scène exportée puis réimportée redonne le même état. */
    @Test fun export_then_import_gives_same_content() =
        assertEquals(BackupCodec.Result.Ok(backup), BackupCodec.decode(BackupCodec.encode(backup)))

    @Test fun file_is_readable_json() {
        val text = BackupCodec.encode(backup)
        assertTrue(text.contains("\"format\": \"ledlibre-backup\""))
        assertTrue(text.contains("\"type\": \"hardware\""))
        assertTrue(text.contains("\"name\": \"Fête\""))
    }

    @Test fun unknown_fields_are_ignored() {
        val text = BackupCodec.encode(backup).replaceFirst("{", "{\"futur\": 1,")
        assertEquals(BackupCodec.Result.Ok(backup), BackupCodec.decode(text))
    }

    @Test fun newer_version_is_refused() {
        val text = BackupCodec.encode(backup.copy(version = 99))
        assertEquals(BackupCodec.Result.TooNew(99), BackupCodec.decode(text))
    }

    @Test fun other_files_are_refused() {
        assertEquals(BackupCodec.Result.NotABackup, BackupCodec.decode("bonjour"))
        assertEquals(BackupCodec.Result.NotABackup, BackupCodec.decode("{\"format\": \"autre\"}"))
        assertEquals(BackupCodec.Result.NotABackup, BackupCodec.decode("[]"))
    }

    @Test fun scenes_convert_without_local_ids() {
        val s = Scene(id = 42, name = "Soir", icon = SceneIcon.THUMB_UP, pinned = true, state = SceneState())
        assertEquals(s.copy(id = 0), BackupScene.from(s).toScene())
    }
}
