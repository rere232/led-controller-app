package fr.ledlibre.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import fr.ledlibre.protocol.Calibration
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Une base créée par le lot 0 (v1) passe en v5 sans perdre les appareils. */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    private val dbName = "migration-test.db"

    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), LedDatabase::class.java)

    @Test fun v1_to_v5_keeps_devices_with_neutral_calibration() {
        helper.createDatabase(dbName, 1).apply {
            execSQL("INSERT INTO devices (address, name, lastConnectedAt) VALUES ('FF:FF:00:00:00:01', 'BJ_LED', 42)")
            close()
        }
        helper.runMigrationsAndValidate(dbName, 5, true).close()

        val db = Room.databaseBuilder(ApplicationProvider.getApplicationContext(), LedDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        runBlocking {
            val device = db.devices().lastConnected()!!
            assertEquals("BJ_LED", device.name)
            assertEquals(42L, device.lastConnectedAt)
            assertEquals(Calibration(), device.calibration())
            assertEquals(emptyList<SceneEntity>(), db.scenes().observeAll().first())
            assertEquals(emptyList<EffectEntity>(), db.effects().all())
            assertEquals(emptyList<ScheduleEntity>(), db.schedules().all())
            assertEquals("BJ_LED", device.displayName)
            assertEquals(null, device.driver)
        }
        db.close()
    }
}
