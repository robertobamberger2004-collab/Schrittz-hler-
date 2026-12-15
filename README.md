# Schrittzähler

Native Android-App (Kotlin, Jetpack Compose, Material 3). Zählt Schritte im Hintergrund, speichert sie lokal und zeigt sie in einem Dark-Mode-Dashboard. Es gibt weder Konto noch Netzwerkzugriff.

**Status:** Code vollständig, Kernlogik getestet, App noch nicht gebaut. Details in [PROGRESS.md](PROGRESS.md).

## Bauen und testen

Voraussetzungen: Android Studio (aktuell) oder JDK 17+ mit Android SDK 35.

```bash
./gradlew testDebugUnitTest   # 33 JVM-Unit-Tests der Kernlogik
./gradlew assembleDebug       # app/build/outputs/apk/debug/
```

Mindestversion: Android 10 (API 29). Ziel: Android 15 (API 35).

## Architektur

```
core/       reine Kotlin-Logik ohne Android (getestet)
  StepAccumulator   Delta, Neustart (Boot-ID), Sensor-Reset, verspätete Werte
  StepRecorder      seriell + transaktional: Zustand laden -> rechnen -> speichern
  DashboardModel    Distanz, Kalorien, Serie, Ø 7 Tage, Wochenbalken
data/       Room (daily_steps, tracker_state), Repository, Einstellungen
tracking/   StepCounterService (Foreground, Typ health), BootReceiver, StepSyncWorker
ui/         MainActivity, DashboardRoute (Berechtigungen), DashboardScreen, Komponenten, Theme
```

Ablauf: Der Hardware-Zähler `TYPE_STEP_COUNTER` liefert Schritte seit dem Boot. Service und Worker reichen jeden Messwert an den `StepRecorder` weiter, der nur die Differenz zum letzten Stand auf den heutigen Tag addiert. Das Dashboard liest die Tageswerte als Flow aus Room.

## Berechtigungen

| Berechtigung | Zweck |
|---|---|
| `ACTIVITY_RECOGNITION` (Runtime) | Zugriff auf den Schrittzähler |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_HEALTH` | Dauerhafte Erfassung |
| `POST_NOTIFICATIONS` (Runtime, Android 13+) | Sichtbare Dauer-Benachrichtigung |
| `RECEIVE_BOOT_COMPLETED` | Erfassung nach Neustart wieder starten |

## Einstellbare Konstanten

- `StepCounterService.MAX_REPORT_LATENCY_US`: Batching des Sensors (10 s)
- `StepSyncWorker`: Intervall 15 Min (Minimum von WorkManager)
- `HISTORY_DAYS` in `DashboardModel.kt`: Verlauf für Serie/Bestwert (90)
- `NET_KCAL_PER_KG_PER_KM` (0,5) und `STEP_LENGTH_PER_HEIGHT` (0,414) in `DashboardModel.kt`: Kalorien- und Schrittlängen-Faktor
