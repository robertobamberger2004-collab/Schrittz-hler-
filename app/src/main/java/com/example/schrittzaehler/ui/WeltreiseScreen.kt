package com.example.schrittzaehler.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.schrittzaehler.data.JourneyStatus
import com.example.schrittzaehler.ui.theme.StepColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DATE_FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy")

private fun km(m: Double): String {
    val k = m / 1000.0
    return if (k >= 100) String.format(Locale.GERMANY, "%,.0f km", k)
    else String.format(Locale.GERMANY, "%.1f km", k)
}

@Composable
fun WeltreiseScreen(vm: TripViewModel, modifier: Modifier = Modifier) {
    val ui by vm.ui.collectAsStateWithLifecycleCompat()
    var showStats by remember { mutableStateOf(false) }

    Box(modifier.fillMaxSize()) {
        TripMap(
            data = ui.map,
            flyTo = ui.flyTo,
            flyToken = ui.flyToken,
            initialCamera = vm.lastCamera,
            onCamera = { vm.lastCamera = it },
            onTap = vm::pickPoint,
            modifier = Modifier.fillMaxSize(),
        )

        if (!ui.summary.active) {
            SearchBar(ui, vm, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp))
        }

        Text(
            "© OpenStreetMap-Mitwirkende · OpenFreeMap",
            color = Color.White.copy(alpha = 0.75f),
            fontSize = 10.sp,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 2.dp),
        )

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 18.dp),
        ) {
            if (!ui.summary.loaded) {
                Panel { Text("Lade …", color = StepColors.TextSecondary) }
            } else if (ui.summary.active) {
                ActivePanel(ui, vm, showStats) { showStats = !showStats }
            } else {
                PlanPanel(ui, vm, showStats) { showStats = !showStats }
            }
        }
    }
}

@Composable
private fun Panel(content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = StepColors.Surface.copy(alpha = 0.96f)),
    ) { Column(Modifier.padding(16.dp)) { content() } }
}

@Composable
private fun SearchBar(ui: TripUi, vm: TripViewModel, modifier: Modifier) {
    Column(modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = ui.query,
            onValueChange = vm::onQuery,
            singleLine = true,
            placeholder = { Text(if (ui.mode == PickMode.START && !ui.startLocked) "Start suchen …" else "Ziel suchen …") },
            modifier = Modifier.fillMaxWidth().background(StepColors.Surface.copy(alpha = 0.96f), RoundedCornerShape(16.dp)),
            shape = RoundedCornerShape(16.dp),
            trailingIcon = {
                if (ui.query.isNotEmpty()) TextButton(onClick = vm::clearSearch) { Text("✕") }
            },
        )
        if (ui.searching) Text("Suche …", color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(6.dp))
        ui.searchError?.let { Text(it, color = StepColors.Warning, fontSize = 12.sp, modifier = Modifier.padding(6.dp)) }
        if (ui.results.isNotEmpty()) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = StepColors.Surface.copy(alpha = 0.98f)),
                modifier = Modifier.padding(top = 6.dp),
            ) {
                Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                    ui.results.forEachIndexed { i, r ->
                        if (i > 0) HorizontalDivider(color = StepColors.Outline)
                        Column(Modifier.fillMaxWidth().clickable { vm.chooseResult(r) }.padding(12.dp)) {
                            Text(r.title, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(r.subtitle, color = StepColors.TextSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanPanel(ui: TripUi, vm: TripViewModel, showStats: Boolean, toggleStats: () -> Unit) {
    Panel {
        val s = ui.summary
        if (s.hasAnyJourney) {
            Text("Weltreise", style = MaterialTheme.typography.titleMedium)
            Text(
                if (s.history.firstOrNull()?.status == JourneyStatus.ARRIVED) "Angekommen. Wähle dein nächstes Ziel."
                else "Wähle ein neues Ziel. Du startest an deiner aktuellen Position.",
                color = StepColors.TextSecondary, fontSize = 13.sp,
            )
            if (s.poolM > 1.0) Text("Guthaben aus überschüssigen Schritten: ${km(s.poolM)}", color = StepColors.Accent, fontSize = 13.sp)
        } else {
            Text("Weltreise starten", style = MaterialTheme.typography.titleMedium)
            Text(
                "Suche oben oder tippe auf die Karte. Die Route folgt echten Fußwegen; jeder Schritt ab jetzt bringt dich weiter.",
                color = StepColors.TextSecondary, fontSize = 13.sp,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = ui.mode == PickMode.START && !ui.startLocked,
                onClick = { vm.setMode(PickMode.START) },
                enabled = !ui.startLocked,
                label = { Text("Start", maxLines = 1) },
            )
            FilterChip(selected = ui.mode == PickMode.DEST || ui.startLocked, onClick = { vm.setMode(PickMode.DEST) }, label = { Text("Ziel") })
        }
        Spacer(Modifier.height(6.dp))
        Text("Start: ${ui.start?.name ?: "—"}${if (ui.startLocked) " (feste Position)" else ""}", maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("Ziel: ${ui.dest?.name ?: "—"}", maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(10.dp))

        when (val p = ui.preview) {
            Preview.None -> Unit
            Preview.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.height(20.dp).width(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp)); Text("Berechne Fußroute …")
            }
            is Preview.Failed -> Text(p.message, color = StepColors.Error, fontSize = 13.sp)
            is Preview.Ready -> {
                val r = p.route.path
                Text("Strecke: ${km(r.totalMeters)}", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                if (r.ferryMeters > 0) Text(
                    "davon Fähre/Überfahrt: ${km(r.ferryMeters)} (kostet keine Schritte, gestrichelt dargestellt)",
                    color = StepColors.TextSecondary, fontSize = 12.sp,
                )
                if (p.route.snapDistanceStartM > 150 || p.route.snapDistanceEndM > 150) Text(
                    "Hinweis: Start/Ziel wurden auf den nächsten begehbaren Weg gesetzt (bis ${"%.0f".format(maxOf(p.route.snapDistanceStartM, p.route.snapDistanceEndM))} m entfernt).",
                    color = StepColors.Warning, fontSize = 12.sp,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val ready = ui.start != null && ui.dest != null
            if (ui.preview is Preview.Ready) {
                Button(onClick = vm::startJourney, enabled = !ui.busy, modifier = Modifier.weight(1f)) { Text("Reise starten") }
            } else {
                Button(
                    onClick = vm::computeRoute,
                    enabled = ready && ui.preview !is Preview.Loading,
                    modifier = Modifier.weight(1f),
                ) { Text("Route berechnen") }
            }
            if (s.hasAnyJourney) OutlinedButton(onClick = toggleStats) { Text(if (showStats) "Zu" else "Statistik") }
        }
        if (showStats) { Spacer(Modifier.height(10.dp)); StatsBlock(ui) }
    }
}

@Composable
private fun ActivePanel(ui: TripUi, vm: TripViewModel, showStats: Boolean, toggleStats: () -> Unit) {
    val s = ui.summary
    Panel {
        Text("${s.startName} → ${s.destName}", style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(6.dp))
        val frac = if (s.totalM > 0) (s.progressM / s.totalM).toFloat().coerceIn(0f, 1f) else 0f
        LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth(), color = Color(0xFF22C55E), trackColor = StepColors.Muted)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Gelaufen ${km(s.progressM)}")
            Text("Noch ${km(s.remainingM)}")
        }
        Spacer(Modifier.height(6.dp))
        val place = listOfNotNull(s.street, s.city, s.country).joinToString(", ")
        Text(if (place.isBlank()) "Aktueller Ort: wird ermittelt …" else "Aktuell: $place", color = StepColors.TextSecondary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            when {
                s.eta != null -> "Ankunft voraussichtlich: ${s.eta.format(DATE_FMT)}" +
                    (s.avgKmPerDay?.let { " (Ø ${String.format(Locale.GERMANY, "%.1f", it)} km/Tag)" } ?: "")
                else -> "Ankunft: noch nicht schätzbar (zu wenig Aktivität)"
            },
            color = StepColors.TextSecondary, fontSize = 13.sp,
        )
        if (s.ferryM > 0) Text("Fähre/Überfahrt auf der Route: ${km(s.ferryM)} (ohne Schrittkosten)", color = StepColors.TextSecondary, fontSize = 12.sp)
        s.error?.let { Text(it, color = StepColors.Error, fontSize = 12.sp) }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = toggleStats, modifier = Modifier.weight(1f)) { Text(if (showStats) "Statistik zu" else "Statistik") }
            OutlinedButton(
                onClick = vm::cancelJourney,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = StepColors.Warning),
                modifier = Modifier.weight(1f),
            ) { Text("Ziel ändern") }
        }
        if (showStats) { Spacer(Modifier.height(10.dp)); StatsBlock(ui) }
    }
}

@Composable
private fun StatsBlock(ui: TripUi) {
    val s = ui.summary
    Column(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState())) {
        Text("Gesamte Reise: ${km(s.tripTotalM)}", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        Text("Länder: ${s.countries.size}${if (s.countries.isNotEmpty()) " – " + s.countries.joinToString(", ") else ""}", fontSize = 13.sp)
        Text("Städte/Orte: ${s.cityCount}", fontSize = 13.sp)
        Text(
            "Orte werden mit Internet benannt; ohne Netz erscheinen sie später.",
            color = StepColors.TextSecondary, fontSize = 11.sp,
        )
        Spacer(Modifier.height(8.dp))
        Text("Verlauf", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        s.history.forEach { h ->
            val state = when (h.status) {
                JourneyStatus.ARRIVED -> "angekommen"
                JourneyStatus.ACTIVE -> "unterwegs"
                else -> "beendet vor Ziel"
            }
            Text("${h.date.format(DATE_FMT)}: ${h.from} → ${h.to} · ${String.format(Locale.GERMANY, "%.1f", h.km)} km · $state", fontSize = 12.sp, color = StepColors.TextSecondary)
        }
    }
}
