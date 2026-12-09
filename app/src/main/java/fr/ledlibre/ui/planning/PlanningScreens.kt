package fr.ledlibre.ui.planning

import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.heightIn
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.core.os.ConfigurationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import fr.ledlibre.R
import fr.ledlibre.ui.components.LabeledSlider
import fr.ledlibre.data.ManualLocation
import fr.ledlibre.effects.AppEffect
import fr.ledlibre.schedule.AlarmWake
import fr.ledlibre.schedule.AlarmWakeSettings
import fr.ledlibre.schedule.Executor
import fr.ledlibre.schedule.ScheduleAction
import fr.ledlibre.schedule.ScheduleRule
import fr.ledlibre.schedule.TargetRef
import fr.ledlibre.ui.LedViewModel
import fr.ledlibre.ui.components.Label
import fr.ledlibre.ui.components.Section
import fr.ledlibre.ui.components.SubPage
import fr.ledlibre.ui.components.TabPage
import fr.ledlibre.ui.components.labelRes
import fr.ledlibre.ui.settings.RadioGroup
import fr.ledlibre.ui.theme.LedTheme
import kotlinx.serialization.json.Json
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

@Composable
private fun locale(): Locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.getDefault()

/** Heure au format de la langue de l'app (24 h en français). */
@Composable
fun timeText(t: LocalTime): String = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale()).format(t)

@Composable
private fun daysText(mask: Int): String = when (mask) {
    0 -> stringResource(R.string.days_once)
    ScheduleRule.ALL_DAYS -> stringResource(R.string.days_every)
    ScheduleRule.WEEKDAYS -> stringResource(R.string.days_weekdays)
    0x60 -> stringResource(R.string.days_weekend)
    else -> {
        val l = locale()
        DayOfWeek.entries.filter { mask and (1 shl (it.value - 1)) != 0 }.joinToString(", ") { it.getDisplayName(TextStyle.SHORT, l) }
    }
}

@Composable
fun actionText(a: ScheduleAction, vm: PlanningViewModel): String {
    val scenes by vm.scenes.collectAsStateWithLifecycle()
    val effects by vm.effects.collectAsStateWithLifecycle()
    return when (a) {
        ScheduleAction.PowerOn -> stringResource(R.string.action_power_on)
        ScheduleAction.PowerOff -> stringResource(R.string.action_power_off)
        is ScheduleAction.Scene -> stringResource(R.string.action_scene, scenes.firstOrNull { it.id == a.id }?.name ?: "?")
        is ScheduleAction.Effect -> stringResource(R.string.action_effect, stringResource(a.effect.labelRes))
        is ScheduleAction.CustomEffect -> stringResource(R.string.action_effect, effects.firstOrNull { it.id == a.id }?.effect?.name ?: "?")
        is ScheduleAction.Wake -> stringResource(R.string.action_wake, a.minutes)
    }
}

@Composable
private fun ruleTimeText(r: ScheduleRule): String =
    if (r.atSunset) stringResource(R.string.at_sunset_offset, r.offsetMinutes) else timeText(LocalTime.of(r.hour, r.minute))

/** Planning : horaires (badge app / contrôleur), réveil, position pour le coucher du soleil. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlanningScreen(
    vm: LedViewModel,
    onDevices: () -> Unit,
    onSettings: () -> Unit,
    onEdit: (Long) -> Unit,
    planning: PlanningViewModel = viewModel(),
) {
    val rules by planning.rules.collectAsStateWithLifecycle()
    val next by planning.next.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var exact by remember { mutableStateOf(planning.canScheduleExact()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { exact = planning.canScheduleExact() }
    val spacing = LedTheme.spacing
    val dateFmt = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale())

    TabPage(stringResource(R.string.tab_planning), vm, onDevices, onSettings) {
        val automation by planning.automation.collectAsStateWithLifecycle()
        val needsExact = rules.any { it.enabled && it.executor == Executor.APP } || automation.alarmWake.enabled
        if (!exact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && needsExact) {
            Section(stringResource(R.string.exact_alarm_title)) {
                Text(stringResource(R.string.exact_alarm_text), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = {
                    runCatching {
                        ctx.startActivity(
                            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }) { Text(stringResource(R.string.exact_alarm_allow)) }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
            Button(onClick = { onEdit(0) }) { Text(stringResource(R.string.action_create_schedule)) }
            OutlinedButton(onClick = { onEdit(NEW_WAKE) }) { Text(stringResource(R.string.wake_create)) }
        }
        if (rules.isEmpty()) Text(stringResource(R.string.planning_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)

        rules.forEach { r ->
            Card(Modifier.fillMaxWidth().clickable { onEdit(r.id) }) {
                Row(Modifier.padding(spacing.item), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(ruleTimeText(r), style = MaterialTheme.typography.titleLarge)
                        Text(daysText(r.daysMask), style = MaterialTheme.typography.bodySmall)
                        Text(actionText(r.action, planning), style = MaterialTheme.typography.bodyMedium)
                        val badge = stringResource(if (r.executor == Executor.APP) R.string.executor_app_badge else R.string.executor_controller_badge)
                        val nextText = if (r.executor == Executor.APP) next[r.id]?.let {
                            stringResource(R.string.next_trigger, dateFmt.format(it))
                        } else null
                        Text(
                            if (nextText != null) stringResource(R.string.target_status, badge, nextText) else badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = r.enabled, onCheckedChange = { planning.setEnabled(r, it) })
                }
            }
        }

        AlarmWakeSection(planning)
        LocationSection(planning)
    }
}

/** Réveil calé sur la prochaine alarme de l'app Horloge : rien à régler d'autre que la durée. */
@Composable
private fun AlarmWakeSection(planning: PlanningViewModel) {
    val automation by planning.automation.collectAsStateWithLifecycle()
    val wake = automation.alarmWake
    // Relue à chaque retour sur l'écran (l'alarme a pu changer dans l'app Horloge) et à chaque réglage.
    var nextAlarm by remember { mutableStateOf(planning.nextAlarmMillis()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { nextAlarm = planning.nextAlarmMillis() }
    val timeFmt = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale())
    fun fmt(millis: Long) = timeFmt.format(java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()))

    Section(stringResource(R.string.alarm_wake_title)) {
        // Toute la ligne bascule : une seule cible, annoncée avec son libellé par TalkBack.
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .toggleable(wake.enabled, role = Role.Switch) { on -> planning.setAlarmWake { it.copy(enabled = on) } },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.alarm_wake_switch), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(checked = wake.enabled, onCheckedChange = null)
        }
        Text(
            stringResource(R.string.alarm_wake_text),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (wake.enabled) {
            LabeledSlider(
                label = stringResource(R.string.wake_duration, wake.minutes),
                value = wake.minutes.toFloat(),
                onValueChange = { v -> planning.setAlarmWake { it.copy(minutes = (v / 5).toInt() * 5) } },
                valueRange = AlarmWakeSettings.MIN_MINUTES.toFloat()..AlarmWakeSettings.MAX_MINUTES.toFloat(),
                steps = (AlarmWakeSettings.MAX_MINUTES - AlarmWakeSettings.MIN_MINUTES) / 5 - 1
            )
            val alarm = nextAlarm
            val start = AlarmWake.startAt(alarm, wake.minutes, System.currentTimeMillis())
            Text(
                when {
                    alarm == null -> stringResource(R.string.alarm_wake_no_alarm)
                    start == null -> stringResource(R.string.alarm_wake_too_close, fmt(alarm))
                    else -> stringResource(R.string.alarm_wake_next, fmt(alarm), fmt(start))
                },
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                stringResource(R.string.alarm_wake_target),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Position saisie à la main (ville ou coordonnées) pour les horaires « au coucher du soleil ». Jamais de GPS. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocationSection(planning: PlanningViewModel) {
    val automation by planning.automation.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf(false) }
    Section(stringResource(R.string.location_title)) {
        val loc = automation.location
        Text(
            if (loc == null) stringResource(R.string.location_none)
            else stringResource(R.string.location_current, loc.label, "%.4f".format(Locale.ROOT, loc.latitude), "%.4f".format(Locale.ROOT, loc.longitude)),
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(LedTheme.spacing.small)) {
            OutlinedButton(onClick = { editing = true }) { Text(stringResource(R.string.location_choose)) }
            if (loc != null) TextButton(onClick = { planning.setLocation(null) }) { Text(stringResource(R.string.location_clear)) }
        }
    }
    if (editing) {
        var lat by rememberSaveable { mutableStateOf("") }
        var lon by rememberSaveable { mutableStateOf("") }
        val latD = lat.replace(',', '.').toDoubleOrNull()?.takeIf { it in -90.0..90.0 }
        val lonD = lon.replace(',', '.').toDoubleOrNull()?.takeIf { it in -180.0..180.0 }
        val coordinatesLabel = stringResource(R.string.location_coordinates)
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(stringResource(R.string.location_choose)) },
            text = {
                Column {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(LedTheme.spacing.small)) {
                        CITIES.forEach { city ->
                            AssistChip(onClick = { planning.setLocation(city); editing = false }, label = { Text(city.label) })
                        }
                    }
                    Label(coordinatesLabel)
                    OutlinedTextField(
                        value = lat, onValueChange = { lat = it.take(12) },
                        label = { Text(stringResource(R.string.location_latitude)) },
                        isError = lat.isNotEmpty() && latD == null, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    OutlinedTextField(
                        value = lon, onValueChange = { lon = it.take(12) },
                        label = { Text(stringResource(R.string.location_longitude)) },
                        isError = lon.isNotEmpty() && lonD == null, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (latD != null && lonD != null) planning.setLocation(ManualLocation(coordinatesLabel, latD, lonD))
                        editing = false
                    },
                    enabled = latD != null && lonD != null,
                ) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

/** Identifiant spécial : nouvel horaire pré-rempli en réveil lumineux. */
const val NEW_WAKE = -1L

private val ruleJson = Json { ignoreUnknownKeys = true; classDiscriminator = "type" }
private val RuleSaver = Saver<ScheduleRule, String>(
    save = { ruleJson.encodeToString(ScheduleRule.serializer(), it) },
    restore = { ruleJson.decodeFromString(ScheduleRule.serializer(), it) },
)

/** Éditeur d'horaire : jours, heure, action, cible, exécution par l'app ou par le contrôleur. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ScheduleEditorScreen(id: Long, vm: LedViewModel, onBack: () -> Unit, planning: PlanningViewModel = viewModel()) {
    val initial = if (id == NEW_WAKE) {
        ScheduleRule(hour = 7, minute = 0, daysMask = ScheduleRule.WEEKDAYS, action = ScheduleAction.Wake(30))
    } else {
        ScheduleRule()
    }
    var rule by rememberSaveable(stateSaver = RuleSaver) { mutableStateOf(initial) }
    var loaded by rememberSaveable { mutableStateOf(id <= 0L) }
    var pickingTime by remember { mutableStateOf(false) }
    val scenes by planning.scenes.collectAsStateWithLifecycle()
    val effects by planning.effects.collectAsStateWithLifecycle()
    val known by vm.knownDevices.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val sent by planning.sent.collectAsStateWithLifecycle()
    val spacing = LedTheme.spacing
    val l = locale()

    LaunchedEffect(id) {
        if (!loaded) {
            planning.load(id)?.let { rule = it }
            loaded = true
        }
    }
    // Un horaire « contrôleur » n'accepte que ON/OFF à heure fixe, sur un ruban qui sait le faire.
    val drivers by vm.drivers.collectAsStateWithLifecycle()
    val controllerCapable = remember(rule.target, drivers) { vm.targetCapabilities(rule.target).controllerSchedules }
    LaunchedEffect(rule.controllerCompatible, controllerCapable) {
        if ((!rule.controllerCompatible || !controllerCapable) && rule.executor == Executor.CONTROLLER) {
            rule = rule.copy(executor = Executor.APP)
        }
    }

    SubPage(stringResource(if (id <= 0L) R.string.schedule_new else R.string.title_schedule_editor), onBack) {
        Section(stringResource(R.string.schedule_when)) {
            Row(
                Modifier.fillMaxWidth().toggleable(value = rule.atSunset, role = Role.Switch) { rule = rule.copy(atSunset = it) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.schedule_at_sunset), Modifier.weight(1f))
                Switch(checked = rule.atSunset, onCheckedChange = null)
            }
            if (rule.atSunset) {
                LabeledSlider(
                    label = stringResource(R.string.at_sunset_offset, rule.offsetMinutes),
                    value = rule.offsetMinutes.toFloat(),
                    onValueChange = { rule = rule.copy(offsetMinutes = (it / 5).toInt() * 5) },
                    valueRange = -120f..120f,
                    steps = 47,
                )
            } else {
                OutlinedButton(onClick = { pickingTime = true }) {
                    Text(timeText(LocalTime.of(rule.hour, rule.minute)), style = MaterialTheme.typography.headlineMedium)
                }
            }
            Label(stringResource(R.string.schedule_days))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
                DayOfWeek.entries.forEach { d ->
                    val bit = 1 shl (d.value - 1)
                    FilterChip(
                        selected = rule.daysMask and bit != 0,
                        onClick = { rule = rule.copy(daysMask = rule.daysMask xor bit) },
                        label = { Text(d.getDisplayName(TextStyle.SHORT, l)) },
                    )
                }
            }
            Text(daysText(rule.daysMask), style = MaterialTheme.typography.bodySmall)
        }

        Section(stringResource(R.string.schedule_action)) {
            val actions = buildList {
                add(ScheduleAction.PowerOn to stringResource(R.string.action_power_on))
                add(ScheduleAction.PowerOff to stringResource(R.string.action_power_off))
                val wake = rule.action as? ScheduleAction.Wake ?: ScheduleAction.Wake(30)
                add(wake to stringResource(R.string.action_wake, wake.minutes))
                scenes.forEach { add(ScheduleAction.Scene(it.id) to stringResource(R.string.action_scene, it.name)) }
                AppEffect.entries.filter { !it.playsOnce }.forEach {
                    add(ScheduleAction.Effect(it) to stringResource(R.string.action_effect, stringResource(it.labelRes)))
                }
                effects.forEach { add(ScheduleAction.CustomEffect(it.id) to stringResource(R.string.action_effect, it.effect.name)) }
            }
            RadioGroup(actions, rule.action) { rule = rule.copy(action = it) }
            (rule.action as? ScheduleAction.Wake)?.let { w ->
                LabeledSlider(
                    label = stringResource(R.string.wake_duration, w.minutes),
                    value = w.minutes.toFloat(),
                    onValueChange = { rule = rule.copy(action = ScheduleAction.Wake((it / 5).toInt() * 5)) },
                    valueRange = 5f..60f,
                    steps = 10,
                )
                Text(stringResource(R.string.wake_text), style = MaterialTheme.typography.bodySmall)
            }
        }

        Section(stringResource(R.string.schedule_target)) {
            val targets = buildList {
                add(TargetRef.Current as TargetRef to stringResource(R.string.target_current))
                known.forEach { add(TargetRef.Device(it.address) to it.displayName) }
                groups.forEach { add(TargetRef.Group(it.id) to stringResource(R.string.target_group, it.name)) }
            }
            RadioGroup(targets, rule.target) { rule = rule.copy(target = it) }
        }

        Section(stringResource(R.string.schedule_executor)) {
            RadioGroup(
                buildList {
                    add(Executor.APP to stringResource(R.string.executor_app))
                    if (rule.controllerCompatible && controllerCapable) {
                        add(Executor.CONTROLLER to stringResource(R.string.executor_controller))
                    }
                },
                rule.executor,
            ) { rule = rule.copy(executor = it) }
            Text(
                stringResource(if (rule.executor == Executor.APP) R.string.executor_app_text else R.string.executor_controller_text),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (rule.executor == Executor.CONTROLLER) {
                OutlinedButton(onClick = { planning.sendNow(rule) }) { Text(stringResource(R.string.executor_send_now)) }
                sent?.let {
                    Text(
                        stringResource(if (it) R.string.executor_sent else R.string.executor_not_sent),
                        color = if (it) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(spacing.item)) {
            Button(onClick = { planning.save(rule.copy(id = rule.id.coerceAtLeast(0)), onBack) }, enabled = loaded) {
                Text(stringResource(R.string.action_save))
            }
            if (id > 0L) OutlinedButton(onClick = { planning.delete(rule, onBack) }) { Text(stringResource(R.string.action_delete)) }
        }
    }

    if (pickingTime) {
        val state = rememberTimePickerState(rule.hour, rule.minute, is24Hour = android.text.format.DateFormat.is24HourFormat(LocalContext.current))
        AlertDialog(
            onDismissRequest = { pickingTime = false },
            text = { TimePicker(state) },
            confirmButton = {
                TextButton(onClick = {
                    rule = rule.copy(hour = state.hour, minute = state.minute)
                    pickingTime = false
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = { TextButton(onClick = { pickingTime = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}
