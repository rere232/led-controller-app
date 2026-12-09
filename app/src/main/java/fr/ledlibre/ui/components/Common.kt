package fr.ledlibre.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import fr.ledlibre.R
import fr.ledlibre.ui.theme.LedTheme
import fr.ledlibre.ui.theme.SliderThumb
import fr.ledlibre.ui.theme.SliderThumbOutline

/** Page secondaire : barre de titre avec retour, contenu défilant. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubPage(
    title: String,
    onBack: () -> Unit,
    scroll: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding -> PageColumn(padding, scroll, content) }
}

/** Colonne de contenu standard d'une page, avec les espacements du thème (densité). */
@Composable
fun PageColumn(padding: PaddingValues, scroll: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val spacing = LedTheme.spacing
    Column(
        Modifier
            .fillMaxSize()
            .padding(padding)
            .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .padding(spacing.screen),
        verticalArrangement = Arrangement.spacedBy(spacing.section),
        content = content,
    )
}

/** Page dont le contenu arrive dans un lot suivant : elle s'ouvre, mais n'affiche qu'un message. */
@Composable
fun ComingSoon(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
        Text(
            stringResource(R.string.coming_soon),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun Section(title: String, content: @Composable () -> Unit) {
    val spacing = LedTheme.spacing
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(spacing.section), verticalArrangement = Arrangement.spacedBy(spacing.item)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Pastille de la couleur actuelle. */
@Composable
fun ColorDot(color: Color, size: Int = 40, modifier: Modifier = Modifier, label: String? = null) {
    // Annoncée par TalkBack : le libellé donné (nom d'un favori…), sinon le nom de la couleur.
    val description = label ?: colorDescription(color)
    Box(
        modifier
            .semantics { contentDescription = description }
            .size(size.dp)
            .clip(CircleShape)
            .background(color)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
    )
}

/**
 * Slider avec fond en dégradé (0..1). Expose une sémantique de progression : TalkBack
 * et le clavier peuvent le régler. Suit le sens de lecture (RTL).
 */
@Composable
fun GradientSlider(value: Float, onChange: (Float) -> Unit, colors: List<Color>, label: String) {
    val cb by rememberUpdatedState(onChange)
    val current by rememberUpdatedState(value)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Zone tactile de 48 dp (accessibilité) ; la barre dessinée reste fine, centrée.
    Box(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            // Clavier et contrôleurs : flèches gauche/droite (inversées en RTL), pas de 2 %.
            .focusable()
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                val step = when (e.key) {
                    Key.DirectionRight -> if (rtl) -KEY_STEP else KEY_STEP
                    Key.DirectionLeft -> if (rtl) KEY_STEP else -KEY_STEP
                    else -> return@onKeyEvent false
                }
                cb((current + step).coerceIn(0f, 1f))
                true
            }
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
                setProgress { v -> cb(v.coerceIn(0f, 1f)); true }
            }
            .pointerInput(rtl) {
                val r = BAR_HEIGHT.toPx() / 2f
                fun toValue(x: Float): Float {
                    val v = ((x - r) / (size.width - 2 * r)).coerceIn(0f, 1f)
                    return if (rtl) 1f - v else v
                }
                detectTapGestures { cb(toValue(it.x)) }
            }
            .pointerInput(rtl) {
                val r = BAR_HEIGHT.toPx() / 2f
                fun toValue(x: Float): Float {
                    val v = ((x - r) / (size.width - 2 * r)).coerceIn(0f, 1f)
                    return if (rtl) 1f - v else v
                }
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    cb(toValue(change.position.x))
                }
            }
            .drawBehind {
                val r = BAR_HEIGHT.toPx() / 2f
                val top = (size.height - 2 * r) / 2f
                val brushColors = if (rtl) colors.reversed() else colors
                drawRoundRect(
                    Brush.horizontalGradient(brushColors),
                    topLeft = Offset(0f, top),
                    size = androidx.compose.ui.geometry.Size(size.width, 2 * r),
                    cornerRadius = CornerRadius(r, r),
                )
                val pos = if (rtl) 1f - value else value
                val center = Offset(r + pos * (size.width - 2 * r), size.height / 2f)
                drawCircle(SliderThumb, radius = r * 0.78f, center = center)
                drawCircle(SliderThumbOutline, radius = r * 0.78f, center = center, style = Stroke(2.dp.toPx()))
            }
    )
}

private val BAR_HEIGHT = 34.dp
private const val KEY_STEP = 0.02f

/**
 * Curseur Material avec son libellé : affiché au-dessus et annoncé par TalkBack
 * (sans lui, TalkBack lit une valeur sans dire ce qu'elle règle).
 */
@Composable
fun LabeledSlider(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
) {
    Label(label)
    androidx.compose.material3.Slider(
        value = value,
        onValueChange = onValueChange,
        // 44 dp par défaut dans Material 3 : on garantit une cible de 48 dp.
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { contentDescription = label },
        enabled = enabled,
        valueRange = valueRange,
        steps = steps,
    )
}
