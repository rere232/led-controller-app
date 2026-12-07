package fr.ledlibre.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import fr.ledlibre.effects.AppEffect
import fr.ledlibre.protocol.EffectFamily
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ---------- Modèle (pur Kotlin, sérialisable pour l'export JSON) ----------

/** Ce que le ruban affiche : une couleur, un effet du contrôleur, ou un effet calculé par l'app. */
@Serializable
sealed interface Look {
    @Serializable @SerialName("color")
    data class Color(val hue: Float, val sat: Float) : Look

    @Serializable @SerialName("hardware")
    data class Hardware(val family: EffectFamily, val id: Int) : Look

    @Serializable @SerialName("app")
    data class App(val effect: AppEffect) : Look
}

/** État complet d'un ruban. */
@Serializable
data class SceneState(
    val power: Boolean = true,
    val look: Look = Look.Color(0f, 1f),
    val bri: Float = 1f,
    val speed: Int = 5,
)

/** Icônes proposées pour une scène (clés stables, mappées sur des icônes Material dans l'UI). */
@Serializable
enum class SceneIcon { STAR, HOME, FAVORITE, PLAY, PERSON, FACE, THUMB_UP, NOTIFICATIONS }

@Serializable
data class Scene(
    val id: Long = 0,
    val name: String,
    val icon: SceneIcon = SceneIcon.STAR,
    val pinned: Boolean = false,
    val state: SceneState,
)

// ---------- Stockage Room ----------

@Entity(tableName = "scenes")
data class SceneEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val icon: String,
    val pinned: Boolean,
    @ColumnInfo(defaultValue = "0") val position: Int = 0,
    @ColumnInfo(defaultValue = "0") val useCount: Int = 0,
    val power: Boolean,
    /** "color", "hardware" ou "app". */
    val kind: String,
    val hue: Float,
    val sat: Float,
    val bri: Float,
    val speed: Int,
    val effectFamily: String?,
    val effectId: Int?,
    val appEffect: String?,
) {
    fun toScene(): Scene {
        val look = when (kind) {
            KIND_HARDWARE -> Look.Hardware(
                EffectFamily.entries.firstOrNull { it.name == effectFamily } ?: EffectFamily.A,
                effectId ?: 0,
            )
            KIND_APP -> Look.App(AppEffect.entries.firstOrNull { it.name == appEffect } ?: AppEffect.RAINBOW)
            else -> Look.Color(hue, sat)
        }
        return Scene(
            id = id,
            name = name,
            icon = SceneIcon.entries.firstOrNull { it.name == icon } ?: SceneIcon.STAR,
            pinned = pinned,
            state = SceneState(power, look, bri, speed),
        )
    }

    companion object {
        const val KIND_COLOR = "color"
        const val KIND_HARDWARE = "hardware"
        const val KIND_APP = "app"

        fun from(s: Scene, position: Int = 0, useCount: Int = 0): SceneEntity {
            val look = s.state.look
            return SceneEntity(
                id = s.id,
                name = s.name,
                icon = s.icon.name,
                pinned = s.pinned,
                position = position,
                useCount = useCount,
                power = s.state.power,
                kind = when (look) {
                    is Look.Color -> KIND_COLOR
                    is Look.Hardware -> KIND_HARDWARE
                    is Look.App -> KIND_APP
                },
                hue = (look as? Look.Color)?.hue ?: 0f,
                sat = (look as? Look.Color)?.sat ?: 0f,
                bri = s.state.bri,
                speed = s.state.speed,
                effectFamily = (look as? Look.Hardware)?.family?.name,
                effectId = (look as? Look.Hardware)?.id,
                appEffect = (look as? Look.App)?.effect?.name,
            )
        }
    }
}

@Dao
interface SceneDao {
    @Query("SELECT * FROM scenes ORDER BY position, id")
    fun observeAll(): Flow<List<SceneEntity>>

    @Query("SELECT * FROM scenes ORDER BY position, id")
    suspend fun all(): List<SceneEntity>

    @Query("SELECT * FROM scenes WHERE id = :id")
    suspend fun get(id: Long): SceneEntity?

    @Upsert
    suspend fun upsert(scene: SceneEntity): Long

    @Insert
    suspend fun insertAll(scenes: List<SceneEntity>)

    @Query("DELETE FROM scenes WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM scenes")
    suspend fun deleteAll()

    @Query("UPDATE scenes SET useCount = useCount + 1 WHERE id = :id")
    suspend fun markUsed(id: Long)

    @Transaction
    suspend fun replaceAll(scenes: List<SceneEntity>) {
        deleteAll()
        insertAll(scenes)
    }
}

class SceneRepository(private val dao: SceneDao) {
    val scenes: Flow<List<Scene>> = dao.observeAll().map { list -> list.map { it.toScene() } }

    suspend fun all(): List<Scene> = dao.all().map { it.toScene() }

    suspend fun get(id: Long): Scene? = dao.get(id)?.toScene()

    /** Crée (id = 0) ou met à jour une scène, en gardant sa position et son compteur d'usage. */
    suspend fun save(scene: Scene): Long {
        val old = if (scene.id != 0L) dao.get(scene.id) else null
        val position = old?.position ?: dao.all().size
        val id = dao.upsert(SceneEntity.from(scene, position, old?.useCount ?: 0))
        return if (scene.id != 0L) scene.id else id
    }

    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun markUsed(id: Long) = dao.markUsed(id)

    /** Scènes les plus utilisées d'abord (raccourcis d'app). */
    val mostUsed: Flow<List<Scene>> = dao.observeAll().map { l -> l.filter { it.useCount > 0 }.sortedByDescending { it.useCount }.map { it.toScene() } }

    /** Import : remplace toutes les scènes (nouveaux identifiants). */
    suspend fun replaceAll(scenes: List<Scene>) =
        dao.replaceAll(scenes.mapIndexed { i, s -> SceneEntity.from(s.copy(id = 0), position = i) })
}
