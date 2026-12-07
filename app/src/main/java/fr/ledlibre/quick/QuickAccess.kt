package fr.ledlibre.quick

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import fr.ledlibre.LedLibreApp
import fr.ledlibre.MainActivity
import fr.ledlibre.R
import fr.ledlibre.data.Scene
import fr.ledlibre.protocol.ColorInput
import fr.ledlibre.schedule.TargetRef
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Commandes venues d'ailleurs que l'écran (tuile, widgets, raccourcis, autres apps).
 * Toutes passent par le même [fr.ledlibre.service.LedController].
 */
object QuickCommands {
    const val ACTION_APPLY_SCENE = "fr.ledlibre.action.APPLY_SCENE_INTERNAL"
    const val EXTRA_SCENE_ID = "scene_id"

    // Intents publics (Tasker, Automate, MacroDroid…), refusés tant que l'option n'est pas activée.
    const val ACTION_SET_SCENE = "fr.ledlibre.action.SET_SCENE"
    const val ACTION_SET_COLOR = "fr.ledlibre.action.SET_COLOR"
    const val ACTION_POWER = "fr.ledlibre.action.POWER"
    const val EXTRA_SCENE_NAME = "scene_name"
    const val EXTRA_COLOR = "color"
    const val EXTRA_BRIGHTNESS = "brightness"
    const val EXTRA_ON = "on"

    private fun container(ctx: Context) = (ctx.applicationContext as LedLibreApp).container

    /** Exécute [block] sur la cible par défaut (connexion comprise), dans la portée de l'app. */
    fun run(ctx: Context, block: suspend (fr.ledlibre.service.LedController) -> Unit) {
        val c = container(ctx)
        c.appScope.launch {
            val target = c.automation.settings.first().defaultTarget
            c.controller.runInBackground(target.takeIf { it != TargetRef.Current }) { block(c.controller) }
        }
    }

    fun togglePower(ctx: Context) = run(ctx) { it.togglePower() }

    fun applyScene(ctx: Context, id: Long) = run(ctx) { it.applyScene(id) }
}

/** Tuile Paramètres rapides : tap = ON/OFF de la cible par défaut ; appui long = ouvre l'app. */
class LedTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        refresh()
    }

    override fun onClick() {
        super.onClick()
        val c = (applicationContext as LedLibreApp).container
        val nowOn = c.controller.state.value.power != true
        QuickCommands.togglePower(this)
        qsTile?.apply {
            state = if (nowOn) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            updateTile()
        }
    }

    private fun refresh() {
        val c = (applicationContext as LedLibreApp).container
        qsTile?.apply {
            state = if (c.controller.state.value.power == true) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = getString(R.string.tile_label)
            updateTile()
        }
    }
}

/**
 * Intents publics : `fr.ledlibre.action.SET_SCENE`, `SET_COLOR`, `POWER`.
 * Ignorés tant que « Autoriser les autres apps » est désactivé (par défaut).
 */
class ExternalCommandReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in setOf(QuickCommands.ACTION_SET_SCENE, QuickCommands.ACTION_SET_COLOR, QuickCommands.ACTION_POWER)) return
        val c = (context.applicationContext as LedLibreApp).container
        val pending = goAsync()
        c.appScope.launch {
            try {
                val allowed = withTimeoutOrNull(3_000) { c.automation.settings.first().allowExternalApps } ?: false
                if (!allowed) return@launch
                when (action) {
                    QuickCommands.ACTION_POWER -> {
                        val on = if (intent.hasExtra(QuickCommands.EXTRA_ON)) intent.getBooleanExtra(QuickCommands.EXTRA_ON, true) else null
                        QuickCommands.run(context) { if (on == null) it.togglePower() else it.power(on) }
                    }
                    QuickCommands.ACTION_SET_COLOR -> {
                        val rgb = intent.getStringExtra(QuickCommands.EXTRA_COLOR)?.let(ColorInput::parseHex) ?: return@launch
                        val bri = intent.getIntExtra(QuickCommands.EXTRA_BRIGHTNESS, -1)
                        QuickCommands.run(context) {
                            it.power(true)
                            it.setRgb(rgb)
                            if (bri in 0..100) it.setBri(bri / 100f)
                        }
                    }
                    QuickCommands.ACTION_SET_SCENE -> {
                        val id = intent.getLongExtra(QuickCommands.EXTRA_SCENE_ID, 0L)
                        val name = intent.getStringExtra(QuickCommands.EXTRA_SCENE_NAME)
                        val scene = c.scenes.all().firstOrNull { (id != 0L && it.id == id) || (name != null && it.name.equals(name, ignoreCase = true)) }
                            ?: return@launch
                        QuickCommands.run(context) { it.applyScene(scene) }
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}

/** Raccourcis d'app (appui long sur l'icône) : les 3 scènes les plus utilisées. */
object SceneShortcuts {
    const val MAX = 3

    fun update(ctx: Context, mostUsed: List<Scene>) {
        val shortcuts = mostUsed.take(MAX).map { s ->
            ShortcutInfoCompat.Builder(ctx, "scene_${s.id}")
                .setShortLabel(s.name)
                .setIcon(IconCompat.createWithResource(ctx, R.mipmap.ic_launcher))
                .setIntent(
                    Intent(ctx, MainActivity::class.java)
                        .setAction(QuickCommands.ACTION_APPLY_SCENE)
                        .putExtra(QuickCommands.EXTRA_SCENE_ID, s.id)
                )
                .build()
        }
        runCatching { ShortcutManagerCompat.setDynamicShortcuts(ctx, shortcuts) }
    }
}
