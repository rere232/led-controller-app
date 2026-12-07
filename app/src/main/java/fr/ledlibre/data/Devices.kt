package fr.ledlibre.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert

/** Contrôleur déjà connecté au moins une fois. */
@Entity(tableName = "devices")
data class DeviceEntity(
    @PrimaryKey val address: String,
    val name: String?,
    val lastConnectedAt: Long,
)

@Dao
interface DeviceDao {
    @Upsert
    suspend fun upsert(device: DeviceEntity)

    @Query("SELECT * FROM devices ORDER BY lastConnectedAt DESC LIMIT 1")
    suspend fun lastConnected(): DeviceEntity?
}

@Database(entities = [DeviceEntity::class], version = 1, exportSchema = true)
abstract class LedDatabase : RoomDatabase() {
    abstract fun devices(): DeviceDao
}

class DeviceRepository(
    private val dao: DeviceDao,
    private val settings: SettingsRepository,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** Adresse du dernier contrôleur utilisé (reprend celui de la v1 au premier lancement). */
    suspend fun lastAddress(): String? {
        settings.takeLegacyLastDevice()?.let { dao.upsert(DeviceEntity(it, null, lastConnectedAt = 0L)) }
        return dao.lastConnected()?.address
    }

    suspend fun remember(address: String, name: String?) {
        dao.upsert(DeviceEntity(address, name, clock()))
    }
}
