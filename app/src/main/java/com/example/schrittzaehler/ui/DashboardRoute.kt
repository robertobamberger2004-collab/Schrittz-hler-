package com.example.schrittzaehler.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.schrittzaehler.R
import com.example.schrittzaehler.StepApp
import com.example.schrittzaehler.tracking.TrackingController
import com.example.schrittzaehler.ui.theme.StepColors

/** Verbindet UI, ViewModel, Berechtigungen und den Start des Hintergrunddienstes. */
@Composable
fun DashboardRoute() {
    val context = LocalContext.current
    val app = context.applicationContext as StepApp
    val viewModel: DashboardViewModel = viewModel(factory = DashboardViewModel.factory(app))

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val hintDismissed by app.settings.batteryHintDismissed.collectAsStateWithLifecycle()

    // Wird bei jedem Resume und nach jeder Berechtigungsantwort erhöht, damit Status neu berechnet wird.
    var refreshTick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        refreshTick++
        onPauseOrDispose { }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { refreshTick++ }

    val status = remember(refreshTick) {
        when {
            !TrackingController.hasStepSensor(context) -> TrackingStatus.NoSensor
            !TrackingController.hasActivityPermission(context) -> TrackingStatus.NeedsPermission
            else -> TrackingStatus.Active
        }
    }
    val batteryOptimized = remember(refreshTick) {
        val pm = context.getSystemService(PowerManager::class.java)
        pm != null && !pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    // Service (erneut) starten, sobald alles vorhanden ist; startForegroundService ist idempotent.
    LaunchedEffect(status, refreshTick) {
        if (status == TrackingStatus.Active) TrackingController.startService(context)
    }

    val current = state
    if (current == null) {
        Box(Modifier.fillMaxSize().background(StepColors.Background), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.loading),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    DashboardScreen(
        state = current,
        settings = settings,
        status = status,
        showBatteryHint = batteryOptimized && !hintDismissed,
        onRequestPermission = {
            val permissions = buildList {
                add(Manifest.permission.ACTIVITY_RECOGNITION)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
            }
            permissionLauncher.launch(permissions.toTypedArray())
        },
        onOpenAppSettings = {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        },
        onOpenBatterySettings = { openBatterySettings(context) },
        onDismissBatteryHint = { app.settings.dismissBatteryHint() },
        onSaveSettings = viewModel::saveSettings,
    )
}

private fun openBatterySettings(context: Context) {
    val primary = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    // Nicht jeder Hersteller liefert den primären Bildschirm aus.
    runCatching { context.startActivity(primary) }
        .onFailure { runCatching { context.startActivity(fallback) } }
}
