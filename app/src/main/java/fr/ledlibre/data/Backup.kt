package fr.ledlibre.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Sauvegarde des favoris et des scènes, échangée en JSON via un fichier choisi par l'utilisateur.
 * Format versionné : un fichier d'une version future est refusé plutôt que mal lu.
 */
@Serializable
data class Backup(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val favorites: List<Favorite> = emptyList(),
    val scenes: List<BackupScene> = emptyList(),
    /** Effets maison (ajouté au lot 3 ; absent des fichiers plus anciens). */
    val effects: List<fr.ledlibre.effects.StepEffect> = emptyList(),
) {
    companion object {
        const val FORMAT = "ledlibre-backup"
        const val VERSION = 1
        const val MIME = "application/json"
        const val FILE_NAME = "ledlibre-sauvegarde.json"
    }
}

/** Scène exportée, sans identifiant local (il change d'un téléphone à l'autre). */
@Serializable
data class BackupScene(
    val name: String,
    val icon: SceneIcon = SceneIcon.STAR,
    val pinned: Boolean = false,
    val state: SceneState,
) {
    fun toScene() = Scene(name = name, icon = icon, pinned = pinned, state = state)

    companion object {
        fun from(s: Scene) = BackupScene(s.name, s.icon, s.pinned, s.state)
    }
}

object BackupCodec {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true // champs ajoutés par une version mineure plus récente
        encodeDefaults = true
        classDiscriminator = "type"
    }

    sealed interface Result {
        data class Ok(val backup: Backup) : Result
        data object NotABackup : Result
        data class TooNew(val version: Int) : Result
    }

    fun encode(b: Backup): String = json.encodeToString(Backup.serializer(), b)

    fun decode(text: String): Result {
        val b = runCatching { json.decodeFromString(Backup.serializer(), text) }.getOrNull()
            ?: return Result.NotABackup
        if (b.format != Backup.FORMAT) return Result.NotABackup
        if (b.version > Backup.VERSION) return Result.TooNew(b.version)
        return Result.Ok(b)
    }
}
