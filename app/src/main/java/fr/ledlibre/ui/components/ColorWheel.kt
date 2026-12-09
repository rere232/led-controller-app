package fr.ledlibre.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.res.stringResource
import fr.ledlibre.R
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import fr.ledlibre.ui.theme.SliderThumb
import fr.ledlibre.ui.theme.SliderThumbOutline
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** Pas des actions TalkBack sur la roue. */
private const val A11Y_STEP = 0.05f

/** Pas du retour haptique : un léger « tic » tous les 15° de teinte. */
private const val HAPTIC_STEP = 1f / 24f

/**
 * Roue chromatique : la teinte suit l'angle (0° = à droite, sens horaire), la saturation le rayon.
 * La luminosité se règle à part (slider), comme sur l'écran principal.
 */
@Composable
fun ColorWheel(
    hue: Float,
    sat: Float,
    onChange: (hue: Float, sat: Float) -> Unit,
    label: String,
    stateLabel: String,
    modifier: Modifier = Modifier,
) {
    val cb by rememberUpdatedState(onChange)
    val haptics = LocalHapticFeedback.current
    val hueColors = remember { (0..6).map { Color.hsv((it * 60f) % 360f, 1f, 1f) } }
    val lastStep = remember { intArrayOf(-1) }
    val hueUp = stringResource(R.string.a11y_hue_up)
    val hueDown = stringResource(R.string.a11y_hue_down)
    val satUp = stringResource(R.string.a11y_sat_up)
    val satDown = stringResource(R.string.a11y_sat_down)

    Canvas(
        modifier
            .widthIn(max = 320.dp)
            .fillMaxWidth()
            .aspectRatio(1f)
            .semantics {
                contentDescription = label
                stateDescription = stateLabel
                // Sans geste précis possible avec TalkBack : on règle la teinte et la saturation par pas.
                customActions = listOf(
                    CustomAccessibilityAction(hueUp) { cb((hue + A11Y_STEP) % 1f, sat); true },
                    CustomAccessibilityAction(hueDown) { cb((hue - A11Y_STEP + 1f) % 1f, sat); true },
                    CustomAccessibilityAction(satUp) { cb(hue, (sat + A11Y_STEP).coerceAtMost(1f)); true },
                    CustomAccessibilityAction(satDown) { cb(hue, (sat - A11Y_STEP).coerceAtLeast(0f)); true },
                )
            }
            .pointerInput(Unit) {
                fun pick(p: Offset) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val r = min(size.width, size.height) / 2f
                    val d = p - c
                    val angle = (atan2(d.y, d.x) / (2 * PI).toFloat() + 1f) % 1f
                    val s = (hypot(d.x, d.y) / r).coerceIn(0f, 1f)
                    val step = (angle / HAPTIC_STEP).toInt()
                    if (step != lastStep[0]) {
                        if (lastStep[0] != -1) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        lastStep[0] = step
                    }
                    cb(angle, s)
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    lastStep[0] = -1
                    pick(down.position)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        if (change.positionChange() != Offset.Zero) {
                            pick(change.position)
                            change.consume()
                        }
                    }
                }
            }
    ) {
        val r = min(size.width, size.height) / 2f
        drawCircle(Brush.sweepGradient(hueColors, center), radius = r)
        drawCircle(Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), center, r), radius = r)
        val a = hue * 2f * PI.toFloat()
        val thumb = center + Offset(cos(a), sin(a)) * (sat * r)
        val tr = 14.dp.toPx()
        drawCircle(Color.hsv(hue * 360f % 360f, sat, 1f), radius = tr, center = thumb)
        drawCircle(SliderThumb, radius = tr, center = thumb, style = Stroke(3.dp.toPx()))
        drawCircle(SliderThumbOutline, radius = tr + 1.5f.dp.toPx(), center = thumb, style = Stroke(1.dp.toPx()))
    }
}
