package fr.ledlibre.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navDeepLink
import androidx.navigation.toRoute
import fr.ledlibre.R
import fr.ledlibre.ui.LedViewModel
import fr.ledlibre.ui.color.AdvancedColorScreen
import fr.ledlibre.ui.devices.DeviceDetailScreen
import fr.ledlibre.ui.devices.DevicesScreen
import fr.ledlibre.ui.diagnostic.DiagnosticScreen
import fr.ledlibre.ui.effects.EffectEditorScreen
import fr.ledlibre.ui.effects.EffectsScreen
import fr.ledlibre.ui.effects.MusicTab
import fr.ledlibre.ui.home.HomeScreen
import fr.ledlibre.ui.screens.PlaceholderPage
import fr.ledlibre.ui.planning.PlanningScreen
import fr.ledlibre.ui.planning.ScheduleEditorScreen
import fr.ledlibre.ui.scenes.SceneEditorScreen
import fr.ledlibre.ui.scenes.ScenesScreen
import fr.ledlibre.ui.settings.AboutScreen
import fr.ledlibre.ui.settings.AppearanceScreen
import fr.ledlibre.ui.settings.BackupScreen
import fr.ledlibre.ui.settings.BehaviorScreen
import fr.ledlibre.ui.settings.IntegrationsScreen
import fr.ledlibre.ui.settings.LanguageScreen
import fr.ledlibre.ui.settings.SettingsScreen
import fr.ledlibre.ui.theme.LedTheme
import kotlin.reflect.KClass

/** Les 4 onglets de la barre du bas (ou du rail en paysage et sur tablette). */
enum class Tab(val graph: Any, val graphClass: KClass<*>, val labelRes: Int, val icon: ImageVector) {
    HOME(HomeGraph, HomeGraph::class, R.string.tab_home, Icons.Default.Home),
    EFFECTS(EffectsGraph, EffectsGraph::class, R.string.tab_effects, Icons.Default.PlayArrow),
    SCENES(ScenesGraph, ScenesGraph::class, R.string.tab_scenes, Icons.Default.Star),
    PLANNING(PlanningGraph, PlanningGraph::class, R.string.tab_planning, Icons.Default.DateRange),
}

/** Change d'onglet en sauvegardant la pile de l'onglet quitté, et en restaurant celle de l'onglet ouvert. */
fun NavController.navigateToTab(tab: Tab) = navigate(tab.graph) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

private const val ENTER_MS = 220
private const val EXIT_MS = 150

/**
 * [openDevicesAndScan] : venu de « Connecter mon ruban » (présentation) : ouvre Appareils et lance
 * un scan, une fois les permissions accordées ; [onDevicesOpened] est alors appelé.
 */
@Composable
fun LedApp(
    vm: LedViewModel,
    widthSizeClass: WindowWidthSizeClass,
    openDevicesAndScan: Boolean = false,
    onDevicesOpened: () -> Unit = {},
    onReplayIntro: () -> Unit = {}
) {
    val nav = rememberNavController()
    LaunchedEffect(openDevicesAndScan) {
        if (openDevicesAndScan) {
            nav.navigate(Devices)
            vm.startScan()
            onDevicesOpened()
        }
    }
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    val currentTab = Tab.entries.firstOrNull { tab -> destination?.hierarchy?.any { it.hasRoute(tab.graphClass) } == true }
    // Barre du bas sur téléphone en portrait, rail en paysage et sur tablette.
    val useRail = widthSizeClass != WindowWidthSizeClass.Compact
    val showNav = currentTab != null

    Row(Modifier.fillMaxSize()) {
        if (useRail && showNav) {
            NavigationRail {
                Tab.entries.forEach { tab ->
                    NavigationRailItem(
                        selected = tab == currentTab,
                        onClick = { nav.navigateToTab(tab) },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(stringResource(tab.labelRes)) },
                    )
                }
            }
        }
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            bottomBar = {
                if (!useRail && showNav) {
                    NavigationBar {
                        Tab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = tab == currentTab,
                                onClick = { nav.navigateToTab(tab) },
                                icon = { Icon(tab.icon, contentDescription = null) },
                                label = { Text(stringResource(tab.labelRes)) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            LedNavHost(vm, nav, Modifier.padding(padding).consumeWindowInsets(padding), onReplayIntro)
        }
    }
}

@Composable
private fun LedNavHost(vm: LedViewModel, nav: NavHostController, modifier: Modifier, onReplayIntro: () -> Unit) {
    // Transitions courtes et sans direction (correctes en RTL), coupées par « Réduire les animations ».
    val reduce = LedTheme.reduceMotion
    val enter: EnterTransition = if (reduce) EnterTransition.None
    else fadeIn(tween(ENTER_MS)) + scaleIn(tween(ENTER_MS), initialScale = 0.97f)
    val exit: ExitTransition = if (reduce) ExitTransition.None
    else fadeOut(tween(EXIT_MS)) + scaleOut(tween(EXIT_MS), targetScale = 0.97f)

    val back: () -> Unit = { nav.popBackStack() }
    val devices: () -> Unit = { nav.navigate(Devices) }
    val settings: () -> Unit = { nav.navigate(Settings) }

    NavHost(
        navController = nav,
        startDestination = HomeGraph,
        modifier = modifier,
        enterTransition = { enter },
        exitTransition = { exit },
        popEnterTransition = { enter },
        popExitTransition = { exit },
    ) {
        navigation<HomeGraph>(startDestination = Home) {
            composable<Home> {
                HomeScreen(
                    vm, devices, settings,
                    onAdvancedColor = { nav.navigate(ColorAdvanced) },
                    onScenes = { nav.navigateToTab(Tab.SCENES) },
                )
            }
            composable<ColorAdvanced> { AdvancedColorScreen(vm, back) }
        }
        navigation<EffectsGraph>(startDestination = Effects) {
            composable<Effects>(deepLinks = listOf(navDeepLink<Effects>(basePath = DeepLinks.EFFECTS))) {
                EffectsScreen(
                    vm, devices, settings,
                    onCreateEffect = { nav.navigate(EffectEditor(0)) },
                    onEditEffect = { nav.navigate(EffectEditor(it)) },
                    music = { MusicTab(vm) },
                )
            }
            composable<EffectEditor> { EffectEditorScreen(it.toRoute<EffectEditor>().id, vm, back) }
        }
        navigation<ScenesGraph>(startDestination = Scenes) {
            composable<Scenes> {
                ScenesScreen(
                    vm, devices, settings,
                    onCreate = { nav.navigate(SceneEditor(0)) },
                    onEdit = { nav.navigate(SceneEditor(it)) },
                )
            }
            composable<SceneEditor>(deepLinks = listOf(navDeepLink<SceneEditor>(basePath = DeepLinks.SCENE_BASE))) {
                SceneEditorScreen(it.toRoute<SceneEditor>().id, vm, back)
            }
        }
        navigation<PlanningGraph>(startDestination = Planning) {
            composable<Planning> { PlanningScreen(vm, devices, settings, onEdit = { nav.navigate(ScheduleEditor(it)) }) }
            composable<ScheduleEditor> { ScheduleEditorScreen(it.toRoute<ScheduleEditor>().id, vm, back) }
        }

        composable<Devices> { DevicesScreen(vm, back, onDetail = { nav.navigate(DeviceDetail(it)) }) }
        composable<DeviceDetail> { DeviceDetailScreen(it.toRoute<DeviceDetail>().address, vm, back) }
        composable<Settings> {
            SettingsScreen(
                onBack = back,
                onAppearance = { nav.navigate(SettingsAppearance) },
                onLanguage = { nav.navigate(SettingsLanguage) },
                onBehavior = { nav.navigate(SettingsBehavior) },
                onIntegrations = { nav.navigate(SettingsIntegrations) },
                onBackup = { nav.navigate(SettingsBackup) },
                onDiagnostic = { nav.navigate(Diagnostic) },
                onAbout = { nav.navigate(About) },
                onReplayIntro = onReplayIntro
            )
        }
        composable<SettingsAppearance> { AppearanceScreen(back) }
        composable<SettingsLanguage> { LanguageScreen(back) }
        composable<SettingsBehavior> { BehaviorScreen(back) }
        composable<SettingsIntegrations> { IntegrationsScreen(vm, back) }
        composable<SettingsBackup> { BackupScreen(back) }
        composable<Diagnostic> { DiagnosticScreen(vm, back) }
        composable<About> { AboutScreen(back) }
    }
}
