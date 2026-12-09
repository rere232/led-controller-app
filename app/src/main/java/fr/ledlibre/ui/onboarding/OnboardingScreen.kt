package fr.ledlibre.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.ledlibre.R
import fr.ledlibre.ui.theme.LedTheme
import kotlinx.coroutines.launch

private const val PAGES = 3
private const val LAST = PAGES - 1

/**
 * Présentation au premier lancement : ce que fait l'app, comment elle marche, puis connexion du ruban.
 * Jamais bloquante : « Passer » sur chaque page, « Plus tard » sur la dernière.
 * [onFinish] : true = l'utilisateur veut connecter son ruban maintenant.
 */
@Composable
fun OnboardingScreen(onFinish: (connect: Boolean) -> Unit) {
    val pager = rememberPagerState { PAGES }
    val scope = rememberCoroutineScope()
    val reduceMotion = LedTheme.reduceMotion
    val spacing = LedTheme.spacing
    fun goTo(page: Int) {
        scope.launch { if (reduceMotion) pager.scrollToPage(page) else pager.animateScrollToPage(page) }
    }
    BackHandler(enabled = pager.currentPage > 0) { goTo(pager.currentPage - 1) }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().padding(spacing.screen),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Passer : toujours au même endroit, sauf sur la dernière page qui a son « Plus tard ».
        Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.CenterEnd) {
            if (pager.currentPage != LAST) {
                TextButton(onClick = { onFinish(false) }) { Text(stringResource(R.string.onboarding_skip)) }
            }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { page ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(spacing.section, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (page) {
                    0 -> WelcomePage()
                    1 -> HowItWorksPage()
                    else -> ConnectPage()
                }
            }
        }
        PageDots(pager.currentPage)
        Column(
            Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(top = spacing.section),
            verticalArrangement = Arrangement.spacedBy(spacing.small)
        ) {
            if (pager.currentPage == LAST) {
                Button(onClick = { onFinish(true) }, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.onboarding_connect_now))
                }
                TextButton(onClick = { onFinish(false) }, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.onboarding_later))
                }
            } else {
                Button(onClick = { goTo(pager.currentPage + 1) }, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.onboarding_next))
                }
            }
        }
    }
}

@Composable
private fun Title(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.semantics { heading() }
    )
}

@Composable
private fun Body(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

@Composable
private fun WelcomePage() {
    // Un ruban stylisé aux couleurs de l'arc-en-ciel : purement décoratif.
    val rainbow = listOf(Color.Red, Color(0xFFFF9800), Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta)
    Canvas(Modifier.fillMaxWidth(0.8f).height(28.dp)) {
        drawRoundRect(Brush.horizontalGradient(rainbow), cornerRadius = CornerRadius(size.height / 2))
    }
    Title(stringResource(R.string.onboarding_welcome_title))
    Body(stringResource(R.string.onboarding_welcome_text))
    Feature(Icons.Default.Lock, stringResource(R.string.onboarding_privacy_title), stringResource(R.string.onboarding_privacy_text))
}

@Composable
private fun HowItWorksPage() {
    Title(stringResource(R.string.onboarding_how_title))
    Body(stringResource(R.string.onboarding_how_text))
    Feature(Icons.Default.Home, stringResource(R.string.tab_home), stringResource(R.string.onboarding_how_home))
    Feature(Icons.Default.PlayArrow, stringResource(R.string.tab_effects), stringResource(R.string.onboarding_how_effects))
    Feature(Icons.Default.Star, stringResource(R.string.tab_scenes), stringResource(R.string.onboarding_how_scenes))
    Feature(Icons.Default.DateRange, stringResource(R.string.tab_planning), stringResource(R.string.onboarding_how_planning))
    Body(stringResource(R.string.onboarding_how_target))
}

@Composable
private fun ConnectPage() {
    Title(stringResource(R.string.onboarding_connect_title))
    listOf(
        R.string.onboarding_connect_step1,
        R.string.onboarding_connect_step2,
        R.string.onboarding_connect_step3
    ).forEachIndexed { i, res -> Step(i + 1, stringResource(res)) }
}

/** Une fonction de l'app : icône, nom, explication. */
@Composable
private fun Feature(icon: ImageVector, title: String, text: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(LedTheme.spacing.section)) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Étape numérotée de la connexion. */
@Composable
private fun Step(n: Int, text: String) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(LedTheme.spacing.section),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(32.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text("$n", color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.titleSmall)
        }
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

/** Indicateur de page, annoncé « Page 2 sur 3 » par TalkBack. */
@Composable
private fun PageDots(current: Int) {
    val label = stringResource(R.string.onboarding_page, current + 1, PAGES)
    Row(Modifier.semantics { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(PAGES) { i ->
            val color = if (i == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            Box(Modifier.size(if (i == current) 10.dp else 8.dp).background(color, CircleShape))
        }
    }
}
