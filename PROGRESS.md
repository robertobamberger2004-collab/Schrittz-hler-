# Projektfortschritt – Schrittzähler (Kotlin, Jetpack Compose)

Stand: 2026-12-15

## 1. Kurzfassung

| Bereich | Status | Nachweis |
|---|---|---|
| Kernlogik (Schritt-Delta, Neustart, Tageswechsel, Statistik) | **fertig, getestet** | 33 JUnit-Tests ausgeführt, alle grün; Mutationsprüfung bestanden |
| Room-Datenschicht, Service, Worker, BootReceiver, Compose-UI | **kompiliert** | GitHub-Actions-Build vom 2026-12-15 erfolgreich (Lauf 49450394717), 30 Unit-Tests grün |
| Gradle-Build / APK | **erfolgreich (Debug-APK)** | Build läuft in GitHub Actions (`.github/workflows/build.yml`); lokal in der Sandbox gesperrt |
| Test auf echtem Gerät | **offen** | Checkliste in Abschnitt 5 |

Die App baut. Ob sie auf dem Gerät zuverlässig zählt, zeigt erst der Geräte-Durchlauf (Abschnitt 5).

## 2. Meilensteine

| # | Meilenstein | Ergebnis |
|---|---|---|
| M0 | Toolchain prüfen | JDK 21 und Gradle 8.14.3 vorhanden. Kein Android SDK; dl.google.com, Google-Maven, Maven Central, plugins.gradle.org und services.gradle.org gesperrt. |
| M1 | Projektgerüst | Gradle Kotlin DSL, Version Catalog, Wrapper 8.11.1, Manifest, Ressourcen (Dark Theme, adaptives Icon, Benachrichtigungs-Icon) |
| M2 | Kernlogik ohne Android-Abhängigkeit | `StepAccumulator`, `StepRecorder`, `DashboardModel`; 30 Unit-Tests |
| M3 | Persistenz | Room: `daily_steps` (ein Tag je Zeile) und `tracker_state` (eine Zeile); Zugriff über das `StepStore`-Interface |
| M4 | Hintergrunderfassung | Foreground-Service (Typ `health`), `BootReceiver`, `StepSyncWorker` alle 15 Min |
| M5 | Dashboard | Tagesring mit Verlauf, Kennzahlen, 7-Tage-Säulendiagramm, Serie/Ø/Bestwert, Einstellungsdialog, Berechtigungs- und Akku-Hinweise |
| M6 | Offline-Prüfungen | XML wohlgeformt, alle `R.string`/`R.drawable`-Referenzen vorhanden, keine Kotlin-Syntaxfehler |

## 3. Design-Entscheidungen (mit Begründung)

1. **Differenzen statt Live-Zählung.** `TYPE_STEP_COUNTER` zählt in der Hardware seit dem Boot weiter, auch wenn die App beendet ist. Gespeichert wird nur die Differenz zum zuletzt verarbeiteten Stand. Wird der Service beendet, holt der nächste Messwert die Schritte nach.
2. **Neustart-Erkennung über `Settings.Global.BOOT_COUNT`.** Die erste Version prüfte „Zähler kleiner als vorher". Das schlägt fehl, wenn nach dem Neustart bereits mehr Schritte gelaufen wurden als vor dem Neustart gespeichert waren (Testfall `differentBootIdCountsWholeCounterEvenIfHigherThanBefore`).
3. **Zeitstempel gegen vertauschte Reihenfolge.** Service und Worker können denselben Zähler lesen. Ohne Zeitstempel würde ein verspäteter, kleinerer Wert als Neustart gelten und den ganzen Zählerstand erneut addieren. Ältere Messwerte im selben Boot werden als `STALE` ignoriert.
4. **Ein Channel mit einem Konsumenten im Service.** Mehrere `launch`-Aufrufe auf `Dispatchers.Default` können die Reihenfolge von Sensor-Events vertauschen.
5. **Kein SQLite-Upsert.** Android 10 (minSdk 29) liefert SQLite 3.22; `ON CONFLICT … DO UPDATE` gibt es erst ab 3.24. Stattdessen `INSERT OR IGNORE` plus `UPDATE … SET steps = steps + :delta` in einer Transaktion.
6. **Batching-Latenz 10 s** (`MAX_REPORT_LATENCY_US`). Spart Akku; die Anzeige kann bis zu ~10 s hinterherhinken.
7. **`allowBackup=false`.** Ein wiederhergestellter Tracker-Zustand eines anderen Geräts hätte eine falsche Basis.

## 4. Was wirklich geprüft wurde

**Ausgeführt und bestanden**
- `StepAccumulatorTest` (11): Basislinie, Delta, gleicher Wert, Neustart über Boot-ID (auch bei höherem Zähler), Folge-Delta nach Neustart, verspäteter Messwert, Sensor-Reset, unbekannte Boot-ID (klein/groß), negativer Rohwert.
- `StepRecorderTest` (6): Summierung je Tag, Tageswechsel um Mitternacht, Neustart-Verlauf, Duplikate/verspätete Werte, keine unnötigen Schreibzugriffe.
- `DashboardModelTest` (13): Distanz, Kalorien, Serie (inkl. laufender Tag, Lücke, Obergrenze), Ø 7 Tage (ohne heute, erst ab erstem Datensatz), Wochenbalken mit Nullfüllung, Bestwert, Leerzustand, Einstellungsgrenzen.
- **Mutationsprüfung:** Zwei absichtlich eingebaute Fehler (falsche Delta-Berechnung; Boot-ID-Prüfung entfernt) ließen 6 bzw. 3 Tests scheitern.
- Ausführung offline mit dem in Gradle mitgelieferten Kotlin-Compiler 2.0.21, JUnit 4.13.2 und Coroutines 1.6.4.

**Nur statisch geprüft (kein Compile)**
- XML-Dateien wohlgeformt; Manifest-Referenzen auflösbar; alle `R.string.*` und `R.drawable.*` vorhanden; Format-Platzhalter positional.
- Kotlin-Syntax aller Android-Dateien fehlerfrei. Der Compiler meldet erwartbar Fehler, weil Android, Compose und Room als Bibliotheken fehlen; in `core/` gibt es keinen.

**Nicht geprüft**
- Dass Versionsnummern in `gradle/libs.versions.toml` aufgelöst werden und zueinander passen (AGP 8.7.3, Kotlin/KSP 2.0.21 / 2.0.21-1.0.28, Compose BOM 2024.12.01, Room 2.6.1, WorkManager 2.10.0).
- Dass Room/KSP, Compose und die AndroidX-Aufrufe (z. B. `ServiceCompat.startForeground`, `LifecycleResumeEffect`) fehlerfrei kompilieren.
- Verhalten auf Geräten: Sensor-Auslieferung im Hintergrund, Worker-Lesen unter Doze, Hersteller-Akkuoptimierung, Start nach Neustart.
- Optik der UI. Es gibt keine Screenshots.

## 5. Geräte-Testcheckliste (offen)

| # | Test | Erwartung |
|---|---|---|
| 1 | Erststart, Berechtigungen erteilen | Dialog erscheint; Dauer-Benachrichtigung „Schrittzähler aktiv" |
| 2 | 100 Schritte zählen und mitzählen | Anzeige steigt nach ≤ ~15 s um ca. 100 (Sensor-Toleranz ±10 %) |
| 3 | App aus der Übersicht wischen, 100 Schritte | Benachrichtigung bleibt; Wert stimmt beim Öffnen |
| 4 | App in den Einstellungen beenden („Stoppen"), Schritte gehen, App öffnen | Schritte aus der Zwischenzeit werden nachgetragen |
| 5 | Gerät neu starten, entsperren | Service startet; kein Sprung und kein Doppelzählen |
| 6 | Mitternacht überschreiten | Ring beginnt bei 0; Vortag erscheint im Diagramm |
| 7 | Berechtigung in den Einstellungen entziehen | Hinweiskarte erscheint, App stürzt nicht ab |
| 8 | Benachrichtigungen verweigern | Zählung läuft weiter |
| 9 | Tagesziel/Schrittlänge/Gewicht ändern | Ring, Distanz und Kalorien passen sich an |
| 10 | Gerät ohne Schrittzähler-Sensor (typisch Emulator) | Hinweiskarte „Kein Schrittzähler-Sensor" |

Nützlich: `adb logcat -s StepCounterService TrackingController` und `adb shell dumpsys sensorservice | grep -i step`.

## 6. Bekannte Einschränkungen und Risiken

- **Tageszuordnung:** Schritte gehören zu dem Tag, an dem der Messwert verarbeitet wird. Fallen Service und Worker über Mitternacht aus, landen die Schritte vor Mitternacht am Folgetag.
- **Verlust beim Herunterfahren:** Schritte zwischen dem letzten gespeicherten Messwert und dem Ausschalten fehlen.
- **Hersteller-Akkuoptimierung:** Manche Hersteller beenden Dienste trotz Foreground-Service. Der Worker und die Nachträge begrenzen den Schaden, ersetzen aber keine Ausnahme in den Akku-Einstellungen. Die App verlinkt dorthin.
- **Kalorien:** Aktive Kalorien = Strecke × Gewicht × 0,5 kcal/kg/km (ACSM-Gehgleichung, ohne Ruheumsatz). Schrittlänge = Körpergröße × 0,414. Gemessene Gesamtwerte inkl. Ruhe liegen bei ca. 0,75 kcal/kg/km; Einzelwerte weichen typisch um ±20 % ab. Gewicht/Größe-Änderungen rechnen auch vergangene Tage neu (es wird nur die Schrittzahl gespeichert).
- **Sensorwert als Float:** Ab ~16,7 Millionen Schritten seit Boot nicht mehr exakt. In der Praxis nicht erreichbar.
- **Verlauf:** Serie und Bestwert beziehen sich auf die letzten 90 Tage.
- **Nicht enthalten:** Compose-UI-Tests, Instrumented Tests, Datenexport/-löschung, englische Lokalisierung, Datenschutzerklärung. Für Google Play ist zusätzlich die Deklaration für Foreground-Services vom Typ „health" nötig.

## 7. Nächste Schritte

1. Sandbox-Netzwerk freigeben (dl.google.com, maven.google.com bzw. dl.google.com/dl/android/maven2, repo.maven.apache.org, services.gradle.org, plugins.gradle.org) oder lokal in Android Studio öffnen.
2. `./gradlew testDebugUnitTest assembleDebug`; Kompilierfehler und Versionskonflikte beheben.
3. Checkliste aus Abschnitt 5 auf einem Gerät durchgehen und die Ergebnisse hier eintragen.
4. Erst danach Zusatzfunktionen (Export, Widgets, englische Texte) angehen.
