package fr.ledlibre

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.graphics.Color
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import androidx.compose.runtime.DisposableEffect
import fr.ledlibre.ui.theme.isDark
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.ledlibre.ui.theme.LedTheme
import fr.ledlibre.ui.navigation.LedApp
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import fr.ledlibre.ui.LedViewModel
import fr.ledlibre.ui.onboarding.OnboardingScreen

@OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
class MainActivity : AppCompatActivity() {
    private val vm: LedViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as LedLibreApp).container
        handleQuickIntent(intent)

        // Le splash reste affiché jusqu'à la lecture des réglages d'apparence : pas de flash de thème.
        val appearanceFlow = container.appearance.settings
            .stateIn(lifecycleScope, SharingStarted.Eagerly, null)
        // Présentation au premier lancement : lue avant de retirer le splash, elle aussi.
        val onboardingFlow = container.onboarding.needed
            .stateIn(lifecycleScope, SharingStarted.Eagerly, null)
        splash.setKeepOnScreenCondition { appearanceFlow.value == null || onboardingFlow.value == null }

        setContent {
            val appearance by appearanceFlow.collectAsStateWithLifecycle()
            val led by container.controller.state.collectAsStateWithLifecycle()
            val onboarding by onboardingFlow.collectAsStateWithLifecycle()
            val a = appearance ?: return@setContent
            // « Connecter mon ruban » choisi dans la présentation : ouvrir Appareils et lancer un scan.
            var connectNow by rememberSaveable { mutableStateOf(false) }
            val dark = a.isDark()
            DisposableEffect(dark) {
                // Barres système transparentes, icônes claires ou sombres selon le thème choisi.
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            LedTheme(a, ledColor = led.previewArgb()) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    when (onboarding) {
                        null -> Unit
                        true -> OnboardingScreen { connect ->
                            connectNow = connect
                            lifecycleScope.launch { container.onboarding.finish() }
                        }
                        false -> PermissionGate(onGranted = { vm.autoConnect() }) {
                            LedApp(
                                vm,
                                calculateWindowSizeClass(this@MainActivity).widthSizeClass,
                                openDevicesAndScan = connectNow,
                                onDevicesOpened = { connectNow = false },
                                onReplayIntro = { lifecycleScope.launch { container.onboarding.replay() } }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleQuickIntent(intent)
    }

    /** Raccourci d'app : applique la scène demandée (l'écran s'ouvre aussi). */
    private fun handleQuickIntent(intent: android.content.Intent?) {
        if (intent?.action != fr.ledlibre.quick.QuickCommands.ACTION_APPLY_SCENE) return
        val id = intent.getLongExtra(fr.ledlibre.quick.QuickCommands.EXTRA_SCENE_ID, 0L)
        if (id != 0L) {
            fr.ledlibre.quick.QuickCommands.applyScene(this, id)
            androidx.core.content.pm.ShortcutManagerCompat.reportShortcutUsed(this, "scene_$id")
        }
        // Une seule fois, même après une rotation.
        intent.action = null
    }
}

private fun blePermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    else
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

@Composable
private fun PermissionGate(onGranted: () -> Unit, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val perms = remember { blePermissions() }
    var granted by remember {
        mutableStateOf(perms.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED })
    }
    // Refusée et « ne plus demander » : Android n'affiche plus la fenêtre, il faut passer par les réglages.
    var blocked by remember { mutableStateOf(false) }
    val activity = ctx as? android.app.Activity
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        granted = res.values.all { it }
        blocked = !granted && activity != null &&
            perms.none { androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(activity, it) }
    }
    // Retour depuis les réglages d'Android : on relit l'état.
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        granted = perms.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
    }

    if (granted) {
        LaunchedEffect(Unit) { onGranted() }
        content()
    } else {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
            Text(
                stringResource(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) R.string.permission_rationale_nearby
                    else R.string.permission_rationale_location
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (blocked) {
                Text(stringResource(R.string.permission_blocked), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = {
                    runCatching {
                        ctx.startActivity(
                            android.content.Intent(
                                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                android.net.Uri.fromParts("package", ctx.packageName, null),
                            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }) { Text(stringResource(R.string.permission_open_settings)) }
            } else {
                Button(onClick = { launcher.launch(perms) }) { Text(stringResource(R.string.permission_grant)) }
            }
        }
    }
}
