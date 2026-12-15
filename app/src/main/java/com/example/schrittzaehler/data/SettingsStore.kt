package com.example.schrittzaehler.data

import android.content.Context
import com.example.schrittzaehler.core.UserSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Kleine Einstellungen in SharedPreferences, als StateFlow für Compose. */
class SettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(read())
    val state: StateFlow<UserSettings> = _state.asStateFlow()

    private val _batteryHintDismissed = MutableStateFlow(prefs.getBoolean(KEY_BATTERY_DISMISSED, false))
    val batteryHintDismissed: StateFlow<Boolean> = _batteryHintDismissed.asStateFlow()

    fun update(settings: UserSettings) {
        val s = settings.sanitized()
        prefs.edit()
            .putInt(KEY_GOAL, s.dailyGoal)
            .putInt(KEY_HEIGHT, s.heightCm)
            .putInt(KEY_WEIGHT, s.weightKg)
            .apply()
        _state.value = s
    }

    fun dismissBatteryHint() {
        prefs.edit().putBoolean(KEY_BATTERY_DISMISSED, true).apply()
        _batteryHintDismissed.value = true
    }

    private fun read(): UserSettings {
        val d = UserSettings()
        return UserSettings(
            dailyGoal = prefs.getInt(KEY_GOAL, d.dailyGoal),
            heightCm = prefs.getInt(KEY_HEIGHT, d.heightCm),
            weightKg = prefs.getInt(KEY_WEIGHT, d.weightKg),
        ).sanitized()
    }

    private companion object {
        const val KEY_GOAL = "daily_goal"
        const val KEY_HEIGHT = "height_cm"
        const val KEY_WEIGHT = "weight_kg"
        const val KEY_BATTERY_DISMISSED = "battery_hint_dismissed"
    }
}
