package fr.ledlibre.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import fr.ledlibre.protocol.Calibration
import fr.ledlibre.protocol.ChannelOrder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Contrôleur déjà connecté au moins une fois, avec sa calibration. */
@Entity(tableName = "devices")
data class DeviceEntity(
    @PrimaryKey val address: String,
    val name: String?,
    val lastConnectedAt: Long,
    @ColumnInfo(defaultValue = "1.0") val calR: Float = 1f,
    @ColumnInfo(defaultValue = "1.0") val calG: Float = 1f,
    @ColumnInfo(defaultValue = "1.0") val calB: Float = 1f,
    @ColumnInfo(defaultValue = "RGB") val channelOrder: String = ChannelOrder.RGB.name,
    @ColumnInfo(defaultValue = "0") val gamma: Boolean = false,
    /** Surnom donné par l'utilisateur (lot 4). */
    val nickname: String? = null,
    @ColumnInfo(defaultValue = "STAR") val icon: String = SceneIcon.STAR.name,
    /** Pilote choisi à la main (lot « pilotes ») ; null = détection automatique par le nom. */
    val driver: String? = null,
) {
    /** Nom affiché : surnom, sinon nom annoncé, sinon l'adresse. */
    val displayName: String get() = nickname?.takeIf { it.isNotBlank() } ?: name ?: address

    val iconKey: SceneIcon get() = SceneIcon.entries.firstOrNull { it.name == icon } ?: SceneIcon.STAR

    fun calibration() = Calibration(
        r = calR, g = calG, b = calB,
        order = ChannelOrder.entries.firstOrNull { it.name == channelOrder } ?: ChannelOrder.RGB,
        gamma = gamma,
    )
}

@Dao
interface DeviceDao {
    @Upsert
    suspend fun upsert(device: DeviceEntity)

    /** N'écrase pas un appareil existant (ni sa calibration). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(device: DeviceEntity)

    /** Met à jour le nom et l'heure de connexion sans toucher à la calibration. Renvoie le nombre de lignes. */
    @Query("UPDATE devices SET name = COALESCE(:name, name), lastConnectedAt = :time WHERE address = :address")
    suspend fun markSeen(address: String, name: String?, time: Long): Int

    @Query("SELECT * FROM devices ORDER BY lastConnectedAt DESC LIMIT 1")
    suspend fun lastConnected(): DeviceEntity?

    @Query("SELECT * FROM devices WHERE address = :address")
    fun observe(address: String): Flow<DeviceEntity?>

    @Query("SELECT * FROM devices ORDER BY lastConnectedAt DESC")
    fun observeAll(): Flow<List<DeviceEntity>>

    @Query("UPDATE devices SET nickname = :nickname, icon = :icon WHERE address = :address")
    suspend fun setLabel(address: String, nickname: String?, icon: String)

    @Query("DELETE FROM devices WHERE address = :address")
    suspend fun delete(address: String)

    @Query("UPDATE devices SET driver = :driver WHERE address = :address")
    suspend fun setDriver(address: String, driver: String?)

    @Query(
        "UPDATE devices SET calR = :r, calG = :g, calB = :b, channelOrder = :order, gamma = :gamma " +
            "WHERE address = :address"
    )
    suspend fun setCalibration(address: String, r: Float, g: Float, b: Float, order: String, gamma: Boolean)
}

class DeviceRepository(
    private val dao: DeviceDao,
    private val settings: SettingsRepository,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** Adresse du dernier contrôleur utilisé (reprend celui de la v1 au premier lancement). */
    suspend fun lastAddress(): String? {
        settings.takeLegacyLastDevice()?.let { dao.insertIfAbsent(DeviceEntity(it, null, lastConnectedAt = 0L)) }
        return dao.lastConnected()?.address
    }

    suspend fun remember(address: String, name: String?) {
        if (dao.markSeen(address, name, clock()) == 0) dao.insertIfAbsent(DeviceEntity(address, name, clock()))
    }

    /** Calibration du ruban, neutre s'il est inconnu. */
    fun calibration(address: String): Flow<Calibration> =
        dao.observe(address).map { it?.calibration() ?: Calibration() }

    /** Appareils mémorisés, le plus récent d'abord. */
    val all: Flow<List<DeviceEntity>> get() = dao.observeAll()

    suspend fun setLabel(address: String, nickname: String?, icon: SceneIcon) {
        dao.insertIfAbsent(DeviceEntity(address, null, clock()))
        dao.setLabel(address, nickname?.trim()?.ifEmpty { null }, icon.name)
    }

    /** Pilote choisi à la main pour ce ruban (null = automatique). */
    suspend fun setDriver(address: String, driverId: String?) {
        dao.insertIfAbsent(DeviceEntity(address, null, clock()))
        dao.setDriver(address, driverId)
    }

    /** Oublier : l'appareil disparaît de la liste (il réapparaîtra au prochain scan). */
    suspend fun forget(address: String) = dao.delete(address)

    suspend fun setCalibration(address: String, c: Calibration) {
        dao.insertIfAbsent(DeviceEntity(address, null, clock()))
        dao.setCalibration(address, c.r, c.g, c.b, c.order.name, c.gamma)
    }
}
