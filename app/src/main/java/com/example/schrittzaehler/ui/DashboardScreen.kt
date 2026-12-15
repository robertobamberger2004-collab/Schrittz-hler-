package com.example.schrittzaehler.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.schrittzaehler.R
import com.example.schrittzaehler.core.DashboardModel
import com.example.schrittzaehler.core.DashboardUiState
import com.example.schrittzaehler.core.UserSettings
import com.example.schrittzaehler.ui.components.NoticeCard
import com.example.schrittzaehler.ui.components.ProgressRing
import com.example.schrittzaehler.ui.components.SectionCard
import com.example.schrittzaehler.ui.components.StatTile
import com.example.schrittzaehler.ui.components.WeekBarChart
import com.example.schrittzaehler.ui.theme.StepColors
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

enum class TrackingStatus { Active, NeedsPermission, NoSensor }

@Composable
fun DashboardScreen(
    state: DashboardUiState,
    settings: UserSettings,
    status: TrackingStatus,
    showBatteryHint: Boolean,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onDismissBatteryHint: () -> Unit,
    onSaveSettings: (UserSettings) -> Unit,
) {
    val steps = remember { NumberFormat.getIntegerInstance() }
    val decimal = remember { NumberFormat.getNumberInstance().apply { minimumFractionDigits = 1; maximumFractionDigits = 1 } }
    var showSettings by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StepColors.Background)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Kopfzeile
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.today),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = state.today.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { showSettings = true }) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = stringResource(R.string.settings_open),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Status- und Hinweiskarten
        when (status) {
            TrackingStatus.NeedsPermission -> NoticeCard(
                title = stringResource(R.string.permission_title),
                body = stringResource(R.string.permission_body),
                primaryLabel = stringResource(R.string.permission_grant),
                onPrimary = onRequestPermission,
                secondaryLabel = stringResource(R.string.permission_app_settings),
                onSecondary = onOpenAppSettings,
            )
            TrackingStatus.NoSensor -> NoticeCard(
                title = stringResource(R.string.no_sensor_title),
                body = stringResource(R.string.no_sensor_body),
            )
            TrackingStatus.Active -> if (showBatteryHint) {
                NoticeCard(
                    title = stringResource(R.string.battery_title),
                    body = stringResource(R.string.battery_body),
                    primaryLabel = stringResource(R.string.battery_open),
                    onPrimary = onOpenBatterySettings,
                    secondaryLabel = stringResource(R.string.battery_dismiss),
                    onSecondary = onDismissBatteryHint,
                )
            }
        }

        // Tagesring
        val percent = (state.progress * 100).toInt()
        val ringDescription = stringResource(
            R.string.ring_description,
            steps.format(state.steps),
            steps.format(state.goal),
            percent,
        )
        SectionCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ProgressRing(
                    progress = state.progress,
                    description = ringDescription,
                    modifier = Modifier.fillMaxWidth(0.78f),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = steps.format(state.steps),
                            style = MaterialTheme.typography.displayLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Text(
                            text = stringResource(R.string.steps_of_goal, steps.format(state.goal)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (state.goalReached) {
                                stringResource(R.string.goal_reached)
                            } else {
                                stringResource(R.string.goal_percent, percent)
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = if (state.goalReached) StepColors.Accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Tageskennzahlen
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatTile(
                label = stringResource(R.string.tile_distance),
                value = stringResource(R.string.unit_km, decimal.format(state.distanceKm)),
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            StatTile(
                label = stringResource(R.string.tile_calories),
                value = stringResource(R.string.unit_kcal, steps.format(state.kcal)),
                hint = stringResource(R.string.kcal_hint, settings.weightKg),
                onClick = { showSettings = true },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            StatTile(
                label = stringResource(R.string.tile_remaining),
                value = steps.format((state.goal - state.steps).coerceAtLeast(0)),
                hint = stringResource(R.string.tile_remaining_hint),
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }

        // Wochenverlauf
        SectionCard {
            Column(Modifier.padding(20.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.section_week),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(R.string.chart_goal_label) + " " + steps.format(state.goal),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(16.dp))
                WeekBarChart(days = state.week, goal = state.goal)
            }
        }

        // Statistik
        Text(
            text = stringResource(R.string.section_stats),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatTile(
                label = stringResource(R.string.stat_streak),
                value = stringResource(R.string.stat_streak_value, state.streakDays),
                hint = stringResource(R.string.stat_streak_hint),
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            StatTile(
                label = stringResource(R.string.stat_average),
                value = steps.format(state.average7),
                hint = stringResource(R.string.stat_average_hint),
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            StatTile(
                label = stringResource(R.string.stat_best),
                value = steps.format(state.bestSteps),
                hint = stringResource(R.string.stat_best_hint),
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
        Spacer(Modifier.height(8.dp))
    }

    if (showSettings) {
        SettingsDialog(
            settings = settings,
            onDismiss = { showSettings = false },
            onSave = {
                onSaveSettings(it)
                showSettings = false
            },
        )
    }
}

@Composable
private fun SettingsDialog(
    settings: UserSettings,
    onDismiss: () -> Unit,
    onSave: (UserSettings) -> Unit,
) {
    var goal by remember { mutableStateOf(settings.dailyGoal.toString()) }
    var height by remember { mutableStateOf(settings.heightCm.toString()) }
    var weight by remember { mutableStateOf(settings.weightKg.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberField(stringResource(R.string.settings_goal), goal) { goal = it }
                NumberField(stringResource(R.string.settings_height), height) { height = it }
                NumberField(stringResource(R.string.settings_weight), weight) { weight = it }
                val strideCm = DashboardModel.strideCm(
                    (height.toIntOrNull() ?: settings.heightCm)
                        .coerceIn(UserSettings.MIN_HEIGHT_CM, UserSettings.MAX_HEIGHT_CM),
                ).toInt()
                Text(
                    text = stringResource(R.string.settings_hint, strideCm),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        UserSettings(
                            dailyGoal = goal.toIntOrNull() ?: settings.dailyGoal,
                            heightCm = height.toIntOrNull() ?: settings.heightCm,
                            weightKg = weight.toIntOrNull() ?: settings.weightKg,
                        ),
                    )
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun NumberField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter(Char::isDigit).take(6)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}
