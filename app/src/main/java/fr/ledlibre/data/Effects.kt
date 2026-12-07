package fr.ledlibre.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import fr.ledlibre.effects.EffectStep
import fr.ledlibre.effects.StepEffect
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Effet maison créé dans l'éditeur. Les étapes sont stockées en JSON. */
@Entity(tableName = "effects")
data class EffectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val loop: Boolean,
    val stepsJson: String,
)

/** Effet maison avec son identifiant local. */
data class SavedEffect(val id: Long, val effect: StepEffect)

@Dao
interface EffectDao {
    @Query("SELECT * FROM effects ORDER BY name COLLATE NOCASE, id")
    fun observeAll(): Flow<List<EffectEntity>>

    @Query("SELECT * FROM effects ORDER BY name COLLATE NOCASE, id")
    suspend fun all(): List<EffectEntity>

    @Query("SELECT * FROM effects WHERE id = :id")
    suspend fun get(id: Long): EffectEntity?

    @Upsert
    suspend fun upsert(e: EffectEntity): Long

    @Query("DELETE FROM effects WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM effects")
    suspend fun deleteAll()

    @Transaction
    suspend fun replaceAll(list: List<EffectEntity>) {
        deleteAll()
        list.forEach { upsert(it) }
    }
}

class EffectRepository(private val dao: EffectDao) {
    val effects: Flow<List<SavedEffect>> = dao.observeAll().map { l -> l.mapNotNull(::toSaved) }

    suspend fun all(): List<SavedEffect> = dao.all().mapNotNull(::toSaved)

    suspend fun get(id: Long): SavedEffect? = dao.get(id)?.let(::toSaved)

    /** Crée (id = 0) ou met à jour ; renvoie l'identifiant. */
    suspend fun save(id: Long, e: StepEffect): Long {
        val newId = dao.upsert(EffectEntity(id, e.name, e.loop, json.encodeToString(stepsSerializer, e.steps)))
        return if (id != 0L) id else newId
    }

    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun replaceAll(list: List<StepEffect>) =
        dao.replaceAll(list.map { EffectEntity(0, it.name, it.loop, json.encodeToString(stepsSerializer, it.steps)) })

    private fun toSaved(e: EffectEntity): SavedEffect? {
        val steps = runCatching { json.decodeFromString(stepsSerializer, e.stepsJson) }.getOrNull() ?: return null
        return SavedEffect(e.id, StepEffect(e.name, steps, e.loop))
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        val stepsSerializer = ListSerializer(EffectStep.serializer())
    }
}

/** Partage d'un effet seul (fichier `.json`), comme les scènes. */
@Serializable
data class SharedEffect(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val effect: StepEffect,
) {
    companion object {
        const val FORMAT = "ledlibre-effect"
        const val VERSION = 1
    }
}

object EffectCodec {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** Limites de bon sens : un fichier abîmé ne doit pas créer un effet injouable. */
    const val MAX_STEPS = 100
    const val MAX_STEP_MS = 60 * 60_000L

    fun encode(e: StepEffect): String = json.encodeToString(SharedEffect.serializer(), SharedEffect(effect = e))

    /** null si ce n'est pas un effet LED Libre lisible. */
    fun decode(text: String): StepEffect? {
        val shared = runCatching { json.decodeFromString(SharedEffect.serializer(), text) }.getOrNull() ?: return null
        if (shared.format != SharedEffect.FORMAT || shared.version > SharedEffect.VERSION) return null
        return sanitize(shared.effect)
    }

    fun sanitize(e: StepEffect): StepEffect? {
        if (e.steps.isEmpty()) return null
        return e.copy(
            name = e.name.take(40),
            steps = e.steps.take(MAX_STEPS).map {
                it.copy(
                    color = fr.ledlibre.protocol.Rgb(it.color.r.coerceIn(0, 255), it.color.g.coerceIn(0, 255), it.color.b.coerceIn(0, 255)),
                    transitionMs = it.transitionMs.coerceIn(0, MAX_STEP_MS),
                    holdMs = it.holdMs.coerceIn(0, MAX_STEP_MS),
                )
            },
        )
    }
}
