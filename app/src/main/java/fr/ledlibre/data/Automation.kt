package fr.ledlibre.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import fr.ledlibre.schedule.AlarmWakeSettings
import fr.ledlibre.schedule.ScheduleRule
import fr.ledlibre.schedule.TargetRef
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val json = Json { ignoreUnknownKeys = true; classDiscriminator = "type" }

// ---------- Groupes ----------

@Entity(tableName = "groups")
data class GroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
)

@Entity(
    tableName = "group_members",
    primaryKeys = ["groupId", "address"],
    foreignKeys = [ForeignKey(GroupEntity::class, ["id"], ["groupId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("address")],
)
data class GroupMemberEntity(val groupId: Long, val address: String)

/** Groupe de rubans : une commande part vers chacun de ses membres connectés. */
data class LedGroup(val id: Long = 0, val name: String, val members: Set<String>)

@Dao
interface GroupDao {
    @Query("SELECT * FROM groups ORDER BY name COLLATE NOCASE, id")
    fun observeGroups(): Flow<List<GroupEntity>>

    @Query("SELECT * FROM group_members")
    fun observeMembers(): Flow<List<GroupMemberEntity>>

    @Query("SELECT address FROM group_members WHERE groupId = :id")
    suspend fun members(id: Long): List<String>

    @Query("SELECT * FROM groups WHERE id = :id")
    suspend fun get(id: Long): GroupEntity?

    @Upsert
    suspend fun upsert(g: GroupEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addMembers(m: List<GroupMemberEntity>)

    @Query("DELETE FROM group_members WHERE groupId = :id")
    suspend fun clearMembers(id: Long)

    @Query("DELETE FROM group_members WHERE address = :address")
    suspend fun removeDeviceEverywhere(address: String)

    @Query("DELETE FROM groups WHERE id = :id")
    suspend fun delete(id: Long)

    @Transaction
    suspend fun save(g: GroupEntity, members: Set<String>): Long {
        val id = if (g.id == 0L) upsert(g) else g.id.also { upsert(g) }
        clearMembers(id)
        addMembers(members.map { GroupMemberEntity(id, it) })
        return id
    }
}

class GroupRepository(private val dao: GroupDao) {
    val groups: Flow<List<LedGroup>> = combine(dao.observeGroups(), dao.observeMembers()) { groups, members ->
        val byGroup = members.groupBy({ it.groupId }, { it.address })
        groups.map { LedGroup(it.id, it.name, byGroup[it.id].orEmpty().toSet()) }
    }

    suspend fun get(id: Long): LedGroup? = dao.get(id)?.let { LedGroup(it.id, it.name, dao.members(id).toSet()) }

    suspend fun save(g: LedGroup): Long = dao.save(GroupEntity(g.id, g.name), g.members)

    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun removeDevice(address: String) = dao.removeDeviceEverywhere(address)
}

// ---------- Horaires ----------

@Entity(tableName = "schedules")
data class ScheduleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** La règle complète en JSON (évolue sans migration de colonnes). */
    val ruleJson: String,
)

@Dao
interface ScheduleDao {
    @Query("SELECT * FROM schedules ORDER BY id")
    fun observeAll(): Flow<List<ScheduleEntity>>

    @Query("SELECT * FROM schedules ORDER BY id")
    suspend fun all(): List<ScheduleEntity>

    @Query("SELECT * FROM schedules WHERE id = :id")
    suspend fun get(id: Long): ScheduleEntity?

    @Upsert
    suspend fun upsert(e: ScheduleEntity): Long

    @Query("DELETE FROM schedules WHERE id = :id")
    suspend fun delete(id: Long)
}

class ScheduleRepository(private val dao: ScheduleDao) {
    val rules: Flow<List<ScheduleRule>> = dao.observeAll().map { l -> l.mapNotNull(::decode) }

    suspend fun all(): List<ScheduleRule> = dao.all().mapNotNull(::decode)

    suspend fun get(id: Long): ScheduleRule? = dao.get(id)?.let(::decode)

    suspend fun save(rule: ScheduleRule): Long {
        val entity = ScheduleEntity(rule.id, "")
        val id = if (rule.id == 0L) dao.upsert(entity.copy(ruleJson = encode(rule))) else rule.id
        dao.upsert(ScheduleEntity(id, encode(rule.copy(id = id))))
        return id
    }

    suspend fun delete(id: Long) = dao.delete(id)

    private fun encode(r: ScheduleRule) = json.encodeToString(ScheduleRule.serializer(), r)

    private fun decode(e: ScheduleEntity): ScheduleRule? =
        runCatching { json.decodeFromString(ScheduleRule.serializer(), e.ruleJson).copy(id = e.id) }.getOrNull()
}

// ---------- Réglages d'automatisation ----------

/** Position saisie à la main (ville de la liste ou coordonnées) pour le coucher du soleil. */
data class ManualLocation(val label: String, val latitude: Double, val longitude: Double)

data class AutomationSettings(
    val location: ManualLocation? = null,
    /** Intents publics (Tasker…) : désactivés par défaut. */
    val allowExternalApps: Boolean = false,
    /** Cible de la tuile et des widgets. */
    val defaultTarget: TargetRef = TargetRef.Current,
    /** Cible choisie dans l'en-tête, rétablie au lancement. */
    val currentTarget: TargetRef = TargetRef.Current,
    /** Lever de soleil calé sur la prochaine alarme de l'app Horloge (cible : [defaultTarget]). */
    val alarmWake: AlarmWakeSettings = AlarmWakeSettings()
)

class AutomationRepository(private val store: DataStore<Preferences>) {
    val settings: Flow<AutomationSettings> = store.data.map(::read).distinctUntilChanged()

    suspend fun load(): AutomationSettings = settings.first()

    suspend fun update(transform: (AutomationSettings) -> AutomationSettings) {
        store.edit { write(it, transform(read(it))) }
    }

    private fun read(p: Preferences): AutomationSettings {
        val lat = p[LAT]
        val lon = p[LON]
        return AutomationSettings(
            location = if (lat != null && lon != null) ManualLocation(p[LOC_LABEL].orEmpty(), lat, lon) else null,
            allowExternalApps = p[ALLOW_EXTERNAL] ?: false,
            defaultTarget = p[DEFAULT_TARGET]?.let(::decodeTarget) ?: TargetRef.Current,
            currentTarget = p[CURRENT_TARGET]?.let(::decodeTarget) ?: TargetRef.Current,
            alarmWake = AlarmWakeSettings(
                enabled = p[ALARM_WAKE] ?: false,
                minutes = (p[ALARM_WAKE_MINUTES] ?: AlarmWakeSettings.DEFAULT_MINUTES)
                    .coerceIn(AlarmWakeSettings.MIN_MINUTES, AlarmWakeSettings.MAX_MINUTES)
            )
        )
    }

    private fun write(p: MutablePreferences, s: AutomationSettings) {
        val loc = s.location
        if (loc == null) {
            p.remove(LAT); p.remove(LON); p.remove(LOC_LABEL)
        } else {
            p[LAT] = loc.latitude; p[LON] = loc.longitude; p[LOC_LABEL] = loc.label
        }
        p[ALLOW_EXTERNAL] = s.allowExternalApps
        p[DEFAULT_TARGET] = json.encodeToString(TargetRef.serializer(), s.defaultTarget)
        p[CURRENT_TARGET] = json.encodeToString(TargetRef.serializer(), s.currentTarget)
        p[ALARM_WAKE] = s.alarmWake.enabled
        p[ALARM_WAKE_MINUTES] = s.alarmWake.minutes
    }

    private fun decodeTarget(s: String) = runCatching { json.decodeFromString(TargetRef.serializer(), s) }.getOrNull()

    private companion object {
        val LAT = doublePreferencesKey("location_lat")
        val LON = doublePreferencesKey("location_lon")
        val LOC_LABEL = stringPreferencesKey("location_label")
        val ALLOW_EXTERNAL = booleanPreferencesKey("allow_external_apps")
        val DEFAULT_TARGET = stringPreferencesKey("default_target")
        val CURRENT_TARGET = stringPreferencesKey("current_target")
        val ALARM_WAKE = booleanPreferencesKey("alarm_wake")
        val ALARM_WAKE_MINUTES = intPreferencesKey("alarm_wake_minutes")
    }
}
