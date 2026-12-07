package fr.ledlibre.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** DAO Room sur un vrai SQLite (Robolectric), sans téléphone. */
@RunWith(RobolectricTestRunner::class)
class DeviceDaoTest {

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LedDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val dao = db.devices()

    @After fun tearDown() = db.close()

    @Test fun empty_database_has_no_last_device() = runBlocking {
        assertNull(dao.lastConnected())
    }

    @Test fun last_connected_is_most_recent() = runBlocking {
        dao.upsert(DeviceEntity("FF:FF:00:00:00:01", "BJ_LED", lastConnectedAt = 100))
        dao.upsert(DeviceEntity("FF:FF:00:00:00:02", "BJ_LED", lastConnectedAt = 300))
        dao.upsert(DeviceEntity("FF:FF:00:00:00:03", null, lastConnectedAt = 200))
        assertEquals("FF:FF:00:00:00:02", dao.lastConnected()?.address)
    }

    @Test fun upsert_replaces_same_address() = runBlocking {
        dao.upsert(DeviceEntity("FF:FF:00:00:00:01", null, lastConnectedAt = 100))
        dao.upsert(DeviceEntity("FF:FF:00:00:00:01", "BJ_LED", lastConnectedAt = 500))
        assertEquals(DeviceEntity("FF:FF:00:00:00:01", "BJ_LED", 500), dao.lastConnected())
    }

    @Test fun legacy_v1_device_is_migrated_then_superseded() = runBlocking {
        // Le dernier appareil de la v1 arrive avec un horodatage 0 : toute nouvelle connexion passe devant.
        dao.upsert(DeviceEntity("AA:AA:00:00:00:01", null, lastConnectedAt = 0))
        assertEquals("AA:AA:00:00:00:01", dao.lastConnected()?.address)
        dao.upsert(DeviceEntity("FF:FF:00:00:00:09", "BJ_LED", lastConnectedAt = 1))
        assertEquals("FF:FF:00:00:00:09", dao.lastConnected()?.address)
    }
}
