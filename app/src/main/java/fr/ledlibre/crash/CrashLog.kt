package fr.ledlibre.crash

import java.io.File

/**
 * Journal des plantages, gardé sur le téléphone. Rien n'est envoyé : l'app n'a pas accès à Internet.
 * L'utilisateur peut lire un rapport et le partager lui-même (Diagnostic), s'il le souhaite.
 * Pur Kotlin (fichiers), testé sans téléphone.
 */
class CrashLog(private val dir: File, private val clock: () -> Long = System::currentTimeMillis) {

    /** Un rapport : son fichier, sa date, et la première ligne de l'erreur. */
    data class Report(val file: File, val timeMillis: Long, val summary: String)

    /** Enregistre [error] ; [header] décrit l'app et le téléphone. Ne lève jamais d'exception. */
    fun record(error: Throwable, header: String) {
        runCatching {
            dir.mkdirs()
            val text = "$header\n\n${error.stackTraceToString()}".take(MAX_CHARS)
            File(dir, "$PREFIX${clock()}$SUFFIX").writeText(text)
            prune()
        }
    }

    /** Rapports, du plus récent au plus ancien. */
    fun list(): List<Report> = files().map { f ->
        val time = f.name.removePrefix(PREFIX).removeSuffix(SUFFIX).toLongOrNull() ?: 0L
        // Première ligne après l'en-tête : « classe: message » de l'erreur.
        val summary = runCatching { f.readText().substringAfter("\n\n").lineSequence().firstOrNull() }.getOrNull().orEmpty()
        Report(f, time, summary)
    }

    fun read(r: Report): String = runCatching { r.file.readText() }.getOrDefault("")

    fun clear() {
        files().forEach { it.delete() }
    }

    /**
     * Gestionnaire d'erreurs non rattrapées : enregistre le rapport, puis laisse [previous] faire
     * comme d'habitude (fenêtre « L'app s'est arrêtée », fin du processus).
     */
    fun handler(header: () -> String, previous: Thread.UncaughtExceptionHandler?) = Thread.UncaughtExceptionHandler { thread, error ->
        record(error, "${header()}\nThread: ${thread.name}")
        previous?.uncaughtException(thread, error)
    }

    /** Branché au démarrage de l'app. */
    fun install(header: () -> String) {
        Thread.setDefaultUncaughtExceptionHandler(handler(header, Thread.getDefaultUncaughtExceptionHandler()))
    }

    private fun files(): List<File> = dir.listFiles { f -> f.name.startsWith(PREFIX) && f.name.endsWith(SUFFIX) }
        .orEmpty()
        .sortedByDescending { it.name.removePrefix(PREFIX).removeSuffix(SUFFIX).toLongOrNull() ?: 0L }

    private fun prune() {
        files().drop(MAX_REPORTS).forEach { it.delete() }
    }

    companion object {
        /** Les plus récents suffisent pour comprendre un problème. */
        const val MAX_REPORTS = 5

        /** Une pile d'appels tient largement dans 64 000 caractères. */
        const val MAX_CHARS = 64_000
        private const val PREFIX = "crash-"
        private const val SUFFIX = ".txt"
    }
}
