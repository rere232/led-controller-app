package fr.ledlibre.data

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * v1 (lot 0) : appareils.
 * v2 (lot 2) : calibration des appareils, scènes. Migration automatique (colonnes avec valeur par défaut).
 * v3 (lot 3) : effets maison. Migration automatique (nouvelle table).
 * v4 (lot 4) : surnom et icône des appareils, groupes, horaires. Migration automatique.
 * v5 : pilote choisi par appareil (colonne nullable). Migration automatique.
 */
@Database(
    entities = [
        DeviceEntity::class, SceneEntity::class, EffectEntity::class,
        GroupEntity::class, GroupMemberEntity::class, ScheduleEntity::class,
    ],
    version = 5,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
    ],
)
abstract class LedDatabase : RoomDatabase() {
    abstract fun devices(): DeviceDao
    abstract fun scenes(): SceneDao
    abstract fun effects(): EffectDao
    abstract fun groups(): GroupDao
    abstract fun schedules(): ScheduleDao
}
