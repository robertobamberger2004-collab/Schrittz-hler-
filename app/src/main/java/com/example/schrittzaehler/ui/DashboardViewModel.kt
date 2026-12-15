package com.example.schrittzaehler.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.schrittzaehler.StepApp
import com.example.schrittzaehler.core.DashboardModel
import com.example.schrittzaehler.core.DashboardUiState
import com.example.schrittzaehler.core.UserSettings
import com.example.schrittzaehler.data.SettingsStore
import com.example.schrittzaehler.data.StepRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

class DashboardViewModel(
    repository: StepRepository,
    private val settingsStore: SettingsStore,
) : ViewModel() {

    /** null = Daten werden noch geladen. */
    val uiState: StateFlow<DashboardUiState?> =
        combine(repository.observeSnapshot(), settingsStore.state) { snapshot, settings ->
            DashboardModel.build(snapshot.today, snapshot.byDate, settings)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun saveSettings(settings: UserSettings) = settingsStore.update(settings)

    companion object {
        fun factory(app: StepApp) = viewModelFactory {
            initializer { DashboardViewModel(app.repository, app.settings) }
        }
    }
}
