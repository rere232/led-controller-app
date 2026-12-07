package fr.ledlibre.data

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * v1 (lot 0) : appareils.
 * v2 (lot 2) : calibration des appareils, scènes. Migration automatique (colonnes avec valeur par défaut).
 * v3 (lot 3) : effets maison. Migration automatique (nouvelle table).
 */
@Database(
    entities = [DeviceEntity::class, SceneEntity::class, EffectEntity::class],
    version = 3,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
)
abstract class LedDatabase : RoomDatabase() {
    abstract fun devices(): DeviceDao
    abstract fun scenes(): SceneDao
    abstract fun effects(): EffectDao
}
