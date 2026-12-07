package fr.ledlibre.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.glance.Image
import fr.ledlibre.LedLibreApp
import fr.ledlibre.R
import fr.ledlibre.data.Favorite
import fr.ledlibre.data.Scene
import fr.ledlibre.protocol.ColorMath
import fr.ledlibre.quick.QuickCommands

/*
 * Widgets d'écran d'accueil (Glance). Chaque tap passe par QuickCommands, comme la tuile :
 * même contrôleur, même cible par défaut (Réglages > Intégrations).
 */

private fun container(ctx: Context) = (ctx.applicationContext as LedLibreApp).container

private val SCENE_ID = ActionParameters.Key<Long>("scene_id")
private val FAV_INDEX = ActionParameters.Key<Int>("fav_index")
private val BRI_DELTA = ActionParameters.Key<Float>("bri_delta")

class TogglePowerAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        QuickCommands.togglePower(context)
    }
}

class ApplySceneAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        parameters[SCENE_ID]?.let { QuickCommands.applyScene(context, it) }
    }
}

class ApplyFavoriteAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val i = parameters[FAV_INDEX] ?: return
        QuickCommands.run(context) { c ->
            c.state.value.favorites.getOrNull(i)?.let {
                c.power(true)
                c.applyFavorite(it)
            }
        }
    }
}

class BrightnessAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val d = parameters[BRI_DELTA] ?: return
        QuickCommands.run(context) { c -> c.setBri((c.state.value.bri + d).coerceIn(0.05f, 1f)) }
    }
}

private fun Favorite.color(): Color = ColorMath.hsvToRgb(hue, sat, 1f).let { Color(it.r, it.g, it.b) }

private fun Scene.color(): Color? {
    val look = state.look as? fr.ledlibre.data.Look.Color ?: return null
    return ColorMath.hsvToRgb(look.hue, look.sat, 1f).let { Color(it.r, it.g, it.b) }
}

/** Fond commun : couleurs du thème du téléphone (Material You quand il existe). */
@Composable
private fun WidgetFrame(content: @Composable () -> Unit) {
    GlanceTheme {
        Box(
            GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(16.dp).padding(8.dp),
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}

/** 1×1 : ON/OFF. */
class PowerWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val s = container(context).controller.state.value
        val on = s.power == true
        val label = context.getString(if (on) R.string.widget_turn_off else R.string.widget_turn_on)
        provideContent {
            WidgetFrame {
                Box(
                    GlanceModifier
                        .size(48.dp)
                        .cornerRadius(24.dp)
                        .background(if (on) GlanceTheme.colors.primary else GlanceTheme.colors.surfaceVariant)
                        .clickable(actionRunCallback<TogglePowerAction>())
                        .semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(ImageProvider(R.drawable.ic_notification), contentDescription = null, modifier = GlanceModifier.size(28.dp))
                }
            }
        }
    }
}

/** 4×1 : scènes épinglées (4 au plus ; à défaut, les premières). */
class ScenesWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val all = container(context).scenes.all()
        val scenes = (all.filter { it.pinned } + all.filter { !it.pinned }).take(4)
        val empty = context.getString(R.string.widget_no_scenes)
        provideContent {
            WidgetFrame {
                if (scenes.isEmpty()) {
                    Text(empty, style = TextStyle(color = GlanceTheme.colors.onSurface, textAlign = TextAlign.Center))
                } else {
                    Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        scenes.forEachIndexed { i, sc ->
                            if (i > 0) Spacer(GlanceModifier.width(6.dp))
                            Box(
                                GlanceModifier
                                    .defaultWeight()
                                    .height(48.dp)
                                    .cornerRadius(12.dp)
                                    .background(sc.color()?.let { ColorProvider(it) } ?: GlanceTheme.colors.secondaryContainer)
                                    .clickable(actionRunCallback<ApplySceneAction>(actionParametersOf(SCENE_ID to sc.id))),
                                contentAlignment = Alignment.Center,
                            ) {
                                // Texte lisible sur la couleur de la scène : noir sur clair, blanc sur sombre.
                                val bg = sc.color()
                                val textColor = when {
                                    bg == null -> GlanceTheme.colors.onSecondaryContainer
                                    bg.luminance() > 0.4f -> ColorProvider(Color.Black)
                                    else -> ColorProvider(Color.White)
                                }
                                Text(
                                    sc.name,
                                    maxLines = 1,
                                    style = TextStyle(
                                        color = textColor,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        textAlign = TextAlign.Center,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 4×2 : 8 couleurs favorites, luminosité −/+ et ON/OFF. */
class ColorsWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val favorites = container(context).controller.state.value.favorites.take(8)
        val less = context.getString(R.string.widget_brightness_down)
        val more = context.getString(R.string.widget_brightness_up)
        val power = context.getString(R.string.notif_power)
        val minus = context.getString(R.string.widget_minus_symbol)
        val plus = context.getString(R.string.widget_plus_symbol)
        provideContent {
            WidgetFrame {
                Column(GlanceModifier.fillMaxSize()) {
                    favorites.chunked(4).forEachIndexed { row, chunk ->
                        Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                            chunk.forEachIndexed { col, f ->
                                val index = row * 4 + col
                                Box(
                                    GlanceModifier
                                        .defaultWeight()
                                        .height(36.dp)
                                        .padding(3.dp)
                                        .clickable(actionRunCallback<ApplyFavoriteAction>(actionParametersOf(FAV_INDEX to index))),
                                ) {
                                    Box(GlanceModifier.fillMaxSize().cornerRadius(18.dp).background(ColorProvider(f.color()))) {}
                                }
                            }
                        }
                    }
                    Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                        WidgetButton(less, minus, actionParametersOf(BRI_DELTA to -0.1f))
                        Spacer(GlanceModifier.width(6.dp))
                        Box(
                            GlanceModifier.defaultWeight().height(36.dp).cornerRadius(18.dp)
                                .background(GlanceTheme.colors.primary)
                                .clickable(actionRunCallback<TogglePowerAction>()),
                            contentAlignment = Alignment.Center,
                        ) { Text(power, style = TextStyle(color = GlanceTheme.colors.onPrimary, fontWeight = FontWeight.Medium)) }
                        Spacer(GlanceModifier.width(6.dp))
                        WidgetButton(more, plus, actionParametersOf(BRI_DELTA to 0.1f))
                    }
                }
            }
        }
    }

    @Composable
    private fun androidx.glance.layout.RowScope.WidgetButton(description: String, symbol: String, params: ActionParameters) {
        Box(
            GlanceModifier.defaultWeight().height(36.dp).cornerRadius(18.dp)
                .background(GlanceTheme.colors.secondaryContainer)
                .clickable(actionRunCallback<BrightnessAction>(params))
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) { Text(symbol, style = TextStyle(color = GlanceTheme.colors.onSecondaryContainer, fontSize = 20.sp)) }
    }
}

class PowerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PowerWidget()
}

class ScenesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ScenesWidget()
}

class ColorsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ColorsWidget()
}

/**
 * Rafraîchit les widgets après un changement (ON/OFF, favoris, scènes).
 * Rien à faire (ni Glance ni WorkManager à réveiller) si aucun widget n'est posé.
 */
suspend fun updateAllWidgets(ctx: Context) {
    val manager = android.appwidget.AppWidgetManager.getInstance(ctx) ?: return
    val placed = listOf(PowerWidgetReceiver::class.java, ScenesWidgetReceiver::class.java, ColorsWidgetReceiver::class.java)
        .any { manager.getAppWidgetIds(android.content.ComponentName(ctx, it)).isNotEmpty() }
    if (!placed) return
    runCatching {
        PowerWidget().updateAll(ctx)
        ScenesWidget().updateAll(ctx)
        ColorsWidget().updateAll(ctx)
    }
}
