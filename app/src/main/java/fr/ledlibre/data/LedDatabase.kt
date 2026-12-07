package fr.ledlibre.data

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * v1 (lot 0) : appareils.
 * v2 (lot 2) : calibration des appareils, scènes. Migration automatique (colonnes avec valeur par défaut).
 */
@Database(
    entities = [DeviceEntity::class, SceneEntity::class],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class LedDatabase : RoomDatabase() {
    abstract fun devices(): DeviceDao
    abstract fun scenes(): SceneDao
}
