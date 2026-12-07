package fr.ledlibre.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import fr.ledlibre.effects.Curve
import fr.ledlibre.effects.EffectStep
import fr.ledlibre.effects.StepEffect
import fr.ledlibre.protocol.Rgb
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EffectsDataTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LedDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val repo = EffectRepository(db.effects())

    @After fun tearDown() = db.close()

    private val effect = StepEffect(
        "Arc doux",
        listOf(
            EffectStep(Rgb(255, 0, 0), 2_000, 500, Curve.EASE),
            EffectStep(Rgb(0, 255, 0), 1_000, 0, Curve.STEP),
        ),
        loop = false,
    )

    @Test fun save_get_update_delete() = runBlocking {
        val id = repo.save(0, effect)
        assertEquals(SavedEffect(id, effect), repo.get(id))
        repo.save(id, effect.copy(name = "Arc"))
        assertEquals("Arc", repo.get(id)?.effect?.name)
        assertEquals(1, repo.all().size)
        repo.delete(id)
        assertNull(repo.get(id))
    }

    @Test fun shared_effect_round_trip() =
        assertEquals(effect, EffectCodec.decode(EffectCodec.encode(effect)))

    @Test fun shared_effect_rejects_other_files() {
        assertNull(EffectCodec.decode("{}"))
        assertNull(EffectCodec.decode("pas du json"))
        assertNull(EffectCodec.decode(BackupCodec.encode(Backup())))
    }

    @Test fun shared_effect_is_sanitized() {
        val wild = effect.copy(steps = listOf(EffectStep(Rgb(999, -5, 10), transitionMs = Long.MAX_VALUE, holdMs = -3)))
        val clean = EffectCodec.decode(EffectCodec.encode(wild))!!
        assertEquals(Rgb(255, 0, 10), clean.steps[0].color)
        assertEquals(EffectCodec.MAX_STEP_MS, clean.steps[0].transitionMs)
        assertEquals(0L, clean.steps[0].holdMs)
    }

    @Test fun backup_carries_effects_and_old_files_still_load() {
        val b = Backup(effects = listOf(effect))
        assertEquals(BackupCodec.Result.Ok(b), BackupCodec.decode(BackupCodec.encode(b)))
        val lot2File = """{"format":"ledlibre-backup","version":1,"favorites":[],"scenes":[]}"""
        assertEquals(BackupCodec.Result.Ok(Backup()), BackupCodec.decode(lot2File))
    }
}
