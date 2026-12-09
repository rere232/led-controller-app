package fr.ledlibre

import android.app.Application
import android.os.Build
import fr.ledlibre.crash.CrashLog
import java.io.File
import java.time.Instant

class LedLibreApp : Application() {
    val container by lazy { AppContainer(this) }

    /** Plantages enregistrés sur le téléphone, lisibles et partageables depuis le Diagnostic. */
    val crashLog by lazy { CrashLog(File(filesDir, "crashes")) }

    override fun onCreate() {
        super.onCreate()
        // Branché avant tout le reste, pour attraper aussi les plantages du démarrage.
        crashLog.install(::crashHeader)
    }

    /** Version de l'app et du téléphone : de quoi comprendre un rapport, sans rien d'identifiant. */
    private fun crashHeader(): String {
        val info = runCatching { packageManager.getPackageInfo(packageName, 0) }.getOrNull()

        @Suppress("DEPRECATION")
        val code = info?.let { if (Build.VERSION.SDK_INT >= 28) it.longVersionCode else it.versionCode.toLong() }
        return listOf(
            "LED Libre ${info?.versionName} ($code)",
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "Device: ${Build.MANUFACTURER} ${Build.MODEL}",
            "Time: ${Instant.now()}"
        ).joinToString("\n")
    }
}
