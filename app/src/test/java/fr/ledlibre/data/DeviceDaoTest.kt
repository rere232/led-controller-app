package fr.ledlibre.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import fr.ledlibre.protocol.Calibration
import fr.ledlibre.protocol.ChannelOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** DAO Room sur un vrai SQLite (Robolectric), sans téléphone. */
@RunWith(RobolectricTestRunner::class)
class DeviceDaoTest {
    @get:Rule val tmp = TemporaryFolder()

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LedDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val dao = db.devices()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val repo by lazy {
        val store = PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("d.preferences_pb") }
        var t = 1_000L
        DeviceRepository(dao, SettingsRepository(store)) { t++ }
    }

    @After fun tearDown() {
        // D'abord arrêter les coroutines, puis fermer la base (évite un interblocage à la fermeture).
        runBlocking { scope.coroutineContext[kotlinx.coroutines.Job]!!.cancelAndJoin() }
        db.close()
    }

    @Test fun empty_database_has_no_last_device() = runBlocking {
        assertNull(dao.lastConnected())
    }

    @Test fun last_connected_is_most_recent() = runBlocking {
        dao.upsert(DeviceEntity("FF:FF:00:00:00:01", "BJ_LED", lastConnectedAt = 100))
        dao.upsert(DeviceEntity("FF:FF:00:00:00:02", "BJ_LED", lastConnectedAt = 300))
        dao.upsert(DeviceEntity("FF:FF:00:00:00:03", null, lastConnectedAt = 200))
        assertEquals("FF:FF:00:00:00:02", dao.lastConnected()?.address)
    }

    @Test fun legacy_v1_device_is_migrated_then_superseded() = runBlocking {
        // Le dernier appareil de la v1 arrive avec un horodatage 0 : toute nouvelle connexion passe devant.
        dao.insertIfAbsent(DeviceEntity("AA:AA:00:00:00:01", null, lastConnectedAt = 0))
        assertEquals("AA:AA:00:00:00:01", dao.lastConnected()?.address)
        repo.remember("FF:FF:00:00:00:09", "BJ_LED")
        assertEquals("FF:FF:00:00:00:09", dao.lastConnected()?.address)
    }

    @Test fun unknown_device_has_neutral_calibration() = runBlocking {
        assertEquals(Calibration(), repo.calibration("FF:FF:00:00:00:01").first())
    }

    @Test fun calibration_survives_reconnection() = runBlocking {
        val cal = Calibration(r = 1f, g = 0.8f, b = 0.6f, order = ChannelOrder.GRB, gamma = true)
        repo.setCalibration("FF:FF:00:00:00:01", cal)
        repo.remember("FF:FF:00:00:00:01", "BJ_LED")
        assertEquals(cal, repo.calibration("FF:FF:00:00:00:01").first())
        assertEquals("BJ_LED", dao.lastConnected()?.name)
    }

    @Test fun remember_keeps_known_name_when_scan_has_none() = runBlocking {
        repo.remember("FF:FF:00:00:00:01", "BJ_LED")
        repo.remember("FF:FF:00:00:00:01", null)
        assertEquals("BJ_LED", dao.lastConnected()?.name)
    }
}
