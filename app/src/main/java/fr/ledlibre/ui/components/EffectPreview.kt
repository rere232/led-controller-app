package fr.ledlibre.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.RectangleShape
import fr.ledlibre.effects.StepEffect
import fr.ledlibre.protocol.Rgb
import fr.ledlibre.ui.theme.LedTheme

fun Rgb.toColor() = Color(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))

/**
 * Aperçu animé d'un effet, calculé dans l'UI (rien n'est envoyé au ruban).
 * « Réduire les animations » : couleur fixe, donc ni animation ni stroboscope.
 */
@Composable
fun EffectPreview(effect: StepEffect, modifier: Modifier = Modifier, shape: Shape = RectangleShape) {
    val reduce = LedTheme.reduceMotion
    val looping = remember(effect) { effect.copy(loop = true) }
    var elapsed by remember { mutableLongStateOf(0L) }
    LaunchedEffect(effect, reduce) {
        elapsed = 0L
        if (reduce) return@LaunchedEffect
        val start = withFrameMillis { it }
        while (true) {
            val now = withFrameMillis { it }
            elapsed = now - start
        }
    }
    val color = if (reduce) {
        effect.steps.firstOrNull()?.color
    } else {
        looping.frameAt(elapsed)
    } ?: Rgb(0, 0, 0)
    Box(modifier.background(color.toColor(), shape))
}
