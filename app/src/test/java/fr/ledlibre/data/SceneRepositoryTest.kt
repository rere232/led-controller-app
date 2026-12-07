package fr.ledlibre.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import fr.ledlibre.effects.AppEffect
import fr.ledlibre.protocol.EffectFamily
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SceneRepositoryTest {

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LedDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val repo = SceneRepository(db.scenes())

    @After fun tearDown() = db.close()

    private val samples = listOf(
        Scene(name = "Lecture", icon = SceneIcon.HOME, state = SceneState(true, Look.Color(0.08f, 0.6f), 0.7f, 3)),
        Scene(name = "Fête", icon = SceneIcon.PLAY, pinned = true, state = SceneState(true, Look.Hardware(EffectFamily.B, 7), 1f, 9)),
        Scene(name = "Bougie", icon = SceneIcon.NIGHT, state = SceneState(true, Look.App(AppEffect.CANDLE), 0.4f, 5)),
        Scene(name = "Nuit", icon = SceneIcon.NIGHT, state = SceneState(power = false)),
    )

    @Test fun every_kind_of_scene_round_trips() = runBlocking {
        for (s in samples) {
            val id = repo.save(s)
            assertEquals(s.copy(id = id), repo.get(id))
        }
        assertEquals(samples.map { it.name }, repo.scenes.first().map { it.name })
    }

    @Test fun update_keeps_position() = runBlocking {
        val ids = samples.map { repo.save(it) }
        repo.save(repo.get(ids[0])!!.copy(name = "Lecture douce"))
        assertEquals(listOf("Lecture douce", "Fête", "Bougie", "Nuit"), repo.all().map { it.name })
    }

    @Test fun delete() = runBlocking {
        val id = repo.save(samples[0])
        repo.delete(id)
        assertNull(repo.get(id))
    }

    @Test fun replace_all_keeps_order_and_content() = runBlocking {
        repo.save(Scene(name = "Ancienne", state = SceneState()))
        repo.replaceAll(samples)
        assertEquals(samples, repo.all().map { it.copy(id = 0) })
    }
}
