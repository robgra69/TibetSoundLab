package com.tibetsound.lab.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tibetsound.lab.CombinedModeEvaluation
import com.tibetsound.lab.QualityReport
import com.tibetsound.lab.dsp.AcousticAnalysisResult
import com.tibetsound.lab.dsp.ExcitationMode
import com.tibetsound.lab.dsp.LiveVisualTelemetry
import com.tibetsound.lab.dsp.TuningReference
import java.util.Locale

@Composable
fun AnalyzerScreen(
    telemetry: LiveVisualTelemetry,
    liveRmsDb: Double,
    noiseFloorDb: Double,
    selectedMode: ExcitationMode,
    preferredTuning: TuningReference,
    testDurationSec: Int,
    oscilloscopeCycles: Int,
    keepScreenOn: Boolean,
    hasPercussionDone: Boolean,
    hasRimmingDone: Boolean,
    isCalibrating: Boolean,
    isRecording: Boolean,
    latestAnalysis: AcousticAnalysisResult?,
    onModeChange: (ExcitationMode) -> Unit,
    onTuningChange: (TuningReference) -> Unit,
    onDurationChange: (Int) -> Unit,
    onCyclesChange: (Int) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onCalibrateClick: () -> Unit,
    onRecordClick: () -> Unit,
    onStopEarlyClick: () -> Unit,
    onResetSessionClick: () -> Unit
) {
    val activeTelemetry = if (isRecording || latestAnalysis == null) telemetry else latestAnalysis.optimalSnapshot

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Laboratorio Acustico DSP",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            if (hasPercussionDone || hasRimmingDone) {
                TextButton(onClick = onResetSessionClick, enabled = !isRecording) {
                    Icon(Icons.Default.RestartAlt, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Azzera", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        // Selezione Modalità A (Percussione) / B (Sfregamento)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ExcitationMode.entries.forEach { mode ->
                val done = if (mode == ExcitationMode.PERCUSSION) hasPercussionDone else hasRimmingDone
                FilterChip(
                    selected = selectedMode == mode,
                    onClick = { if (!isRecording) onModeChange(mode) },
                    modifier = Modifier.weight(1f),
                    label = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(mode.label, fontWeight = FontWeight.SemiBold)
                            if (done) {
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.Default.CheckCircle, null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.tertiary)
                            }
                        }
                    }
                )
            }
        }

        // Controlli Diapason & Durata
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Diapason di Riferimento:", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TuningReference.entries.forEach { ref ->
                            FilterChip(
                                selected = preferredTuning == ref,
                                onClick = { onTuningChange(ref) },
                                label = { Text(ref.label) }
                            )
                        }
                    }
                }

                Text("Finestra di Acquisizione:", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val durations = listOf(10 to "10s", 15 to "15s", 30 to "30s", 45 to "45s", 0 to "Manuale")
                    items(durations.size) { idx ->
                        val (sec, lbl) = durations[idx]
                        FilterChip(
                            selected = testDurationSec == sec,
                            onClick = { if (!isRecording) onDurationChange(sec) },
                            label = { Text(lbl) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Rumore fondo: ${String.format(Locale.US, "%.1f", noiseFloorDb)} dBFS | Live: ${String.format(Locale.US, "%.1f", liveRmsDb)} dBFS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    OutlinedButton(
                        onClick = onCalibrateClick,
                        enabled = !isCalibrating && !isRecording,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(if (isCalibrating) "Calibrazione..." else "Calibra Ambiente", style = MaterialTheme.typography.labelSmall)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Mantieni schermo attivo", style = MaterialTheme.typography.labelSmall)
                    Switch(checked = keepScreenOn, onCheckedChange = onKeepScreenOnChange)
                }
            }
        }

        // Telemetria Frequenze Modali in Tempo Reale
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    FrequencyMetricBox("Hum (F0)", activeTelemetry.f0Hz, MaterialTheme.colorScheme.primary)
                    FrequencyMetricBox("Prime (F1)", activeTelemetry.f1Hz, MaterialTheme.colorScheme.secondary)
                    FrequencyMetricBox("Tierce (F2)", activeTelemetry.f2Hz, MaterialTheme.colorScheme.tertiary)
                }
                HorizontalDivider()
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = "Battimento Wha-Wha: ${String.format(Locale.US, "%.2f", activeTelemetry.liveBeatHz)} Hz",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (isRecording) {
                            if (testDurationSec > 0) "Tempo: ${String.format(Locale.US, "%.1f", activeTelemetry.elapsedSec)}s / ${testDurationSec}s"
                            else "Rec Manuale: ${String.format(Locale.US, "%.1f", activeTelemetry.elapsedSec)}s"
                        } else "Pronto",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isRecording) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Oscilloscopio Phase-Locked Stabilizzato
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Oscilloscopio Phase-Locked ($oscilloscopeCycles cicli)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(2, 3, 5, 8).forEach { c ->
                            FilterChip(
                                selected = oscilloscopeCycles == c,
                                onClick = { onCyclesChange(c) },
                                label = { Text("${c}x", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
                OscilloscopeCanvas(
                    waveform = activeTelemetry.stabilizedWaveform,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                )
            }
        }

        // Analizzatore Spettrale Logaritmico FFT
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Spettro Armonico Logaritmico (35 Hz – 6.5 kHz)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                SpectrumCanvas(
                    spectrum = activeTelemetry.spectrumPoints,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp)
                )
            }
        }

        // Sonogramma Tempo-Frequenza
        if (activeTelemetry.sonogramHistory.isNotEmpty()) {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Sonogramma Evoluzione Armonica", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    SonogramCanvas(
                        slices = activeTelemetry.sonogramHistory,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(100.dp)
                    )
                }
            }
        }

        // Pulsanti Azione Acquisizione
        if (isRecording) {
            Button(
                onClick = onStopEarlyClick,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Icon(Icons.Default.Stop, null)
                Spacer(Modifier.width(8.dp))
                Text("Interrompi e Calcola Spettro", fontWeight = FontWeight.Bold)
            }
        } else {
            Button(
                onClick = onRecordClick,
                enabled = !isCalibrating,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Icon(Icons.Default.FiberManualRecord, null)
                Spacer(Modifier.width(8.dp))
                Text("Avvia Acquisizione (${selectedMode.label})", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun AcousticReportScreen(
    analysis: AcousticAnalysisResult,
    qualityReport: QualityReport,
    percussionResult: Pair<AcousticAnalysisResult, QualityReport>?,
    rimmingResult: Pair<AcousticAnalysisResult, QualityReport>?,
    combinedEvaluation: CombinedModeEvaluation?,
    oscilloscopeCycles: Int,
    onCyclesChange: (Int) -> Unit,
    onSelectModeReport: (ExcitationMode) -> Unit,
    onExportPdfClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Report Acustico Completo", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(analysis.acousticMorphologyProfile, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            }
            OutlinedButton(onClick = onExportPdfClick) {
                Icon(Icons.Default.PictureAsPdf, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("PDF")
            }
        }

        // Selettore A / B se entrambi presenti
        if (percussionResult != null && rimmingResult != null) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = analysis.detectedExcitationMode == ExcitationMode.PERCUSSION,
                    onClick = { onSelectModeReport(ExcitationMode.PERCUSSION) },
                    modifier = Modifier.weight(1f),
                    label = { Text("A) Percussione (${percussionResult.second.totalScore}/100)") }
                )
                FilterChip(
                    selected = analysis.detectedExcitationMode == ExcitationMode.RIMMING,
                    onClick = { onSelectModeReport(ExcitationMode.RIMMING) },
                    modifier = Modifier.weight(1f),
                    label = { Text("B) Sfregamento (${rimmingResult.second.totalScore}/100)") }
                )
            }
        }

        // Scheda Valutazione Qualità Globale
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val scoreToShow = combinedEvaluation?.combinedTotalScore ?: qualityReport.totalScore
                val tierToShow = combinedEvaluation?.tierLabel ?: qualityReport.tierLabel
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(tierToShow, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Badge(containerColor = MaterialTheme.colorScheme.primary) {
                        Text("$scoreToShow / 100", modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp), fontWeight = FontWeight.Bold)
                    }
                }
                Text(combinedEvaluation?.synthesisJudgment ?: qualityReport.expertVerdict, style = MaterialTheme.typography.bodySmall)
                HorizontalDivider()
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Sustain: ${qualityReport.sustainScore}%", style = MaterialTheme.typography.labelSmall)
                    Text("Purezza: ${qualityReport.purityScore}%", style = MaterialTheme.typography.labelSmall)
                    Text("Consonanza: ${qualityReport.consonanceScore}%", style = MaterialTheme.typography.labelSmall)
                    Text("Battimento: ${qualityReport.beatScore}%", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        // Intonazione 432 Hz vs 440 Hz
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Intonazione & Deviazione in Cents", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("Fondamentale (Hum F0): ${String.format(Locale.US, "%.2f", analysis.fundamentalHz)} Hz (stabilità ±${String.format(Locale.US, "%.1f", analysis.fundamentalStabilityCents)} cents)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Diapason 432 Hz: ${analysis.noteName432} (${String.format(Locale.US, "%+.1f", analysis.centsDeviation432)}c)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    Text("Diapason 440 Hz: ${analysis.noteName440} (${String.format(Locale.US, "%+.1f", analysis.centsDeviation440)}c)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                }
                Text("Riferimento più vicino: ${analysis.closerReference.label}", style = MaterialTheme.typography.labelSmall)
            }
        }

        // Parametri Temporali & Dinamici
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Decadimento & Modulazione", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("Sustain RT60: ${String.format(Locale.US, "%.2f", analysis.sustainRt60Sec)} s  |  EDT: ${String.format(Locale.US, "%.2f", analysis.schroederEdtSec)} s", style = MaterialTheme.typography.bodySmall)
                Text("T20: ${String.format(Locale.US, "%.2f", analysis.sustainT20Sec)} s  |  T30: ${String.format(Locale.US, "%.2f", analysis.sustainT30Sec)} s", style = MaterialTheme.typography.bodySmall)
                Text("Battimento Wha-Wha: ${String.format(Locale.US, "%.2f", analysis.beatFrequencyHz)} Hz (profondità ${String.format(Locale.US, "%.0f", analysis.beatModulationDepthPercent)}%)", style = MaterialTheme.typography.bodySmall)
                Text("Rapporto Segnale/Rumore Armonico (HNR): ${String.format(Locale.US, "%.1f", analysis.harmonicToNoiseRatioDb)} dB", style = MaterialTheme.typography.bodySmall)
                Text("Bilanciamento Bande: Bassi ${String.format(Locale.US, "%.0f", analysis.bandBalance.subWarmthPercent)}% • Medi ${String.format(Locale.US, "%.0f", analysis.bandBalance.bodyMidPercent)}% • Acuti ${String.format(Locale.US, "%.0f", analysis.bandBalance.shimmerHighPercent)}%", style = MaterialTheme.typography.bodySmall)
            }
        }

        // Tabella Parziali Modali
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Scomposizione Parziali Modali (${analysis.partials.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                analysis.partials.forEach { p ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${p.index}. ${p.modalLabel}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            Text("Rapporto ${String.format(Locale.US, "%.2f", p.ratioToFundamental)}x • 432: ${p.noteName432} (${String.format(Locale.US, "%+.0f", p.centsDeviation432)}c)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${String.format(Locale.US, "%.2f", p.frequencyHz)} Hz", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text("${String.format(Locale.US, "%.1f", p.relativeDb)} dB", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    HorizontalDivider()
                }
            }
        }

        // Applicazioni Terapeutiche Consigliate
        if (qualityReport.recommendedApplications.isNotEmpty()) {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Utilizzo Consigliato in Sessione", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    qualityReport.recommendedApplications.forEach { app ->
                        Text("• $app", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun FrequencyMetricBox(label: String, freqHz: Double, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = if (freqHz > 0.0) "${String.format(Locale.US, "%.1f", freqHz)} Hz" else "--",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}

@Composable
private fun OscilloscopeCanvas(waveform: List<Float>, modifier: Modifier = Modifier) {
    val lineColor = MaterialTheme.colorScheme.secondary
    val gridColor = Color.White.copy(alpha = 0.10f)
    Canvas(
        modifier = modifier
            .background(Color(0xFF0A0F14), RoundedCornerShape(8.dp))
    ) {
        val w = size.width
        val h = size.height
        val midY = h / 2f
        drawLine(gridColor, Offset(0f, midY), Offset(w, midY), strokeWidth = 1f)
        if (waveform.size < 2) return@Canvas

        val path = Path()
        val stepX = w / (waveform.size - 1)
        waveform.forEachIndexed { idx, v ->
            val x = idx * stepX
            val y = midY - (v.coerceIn(-1f, 1f) * (h * 0.42f))
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color = lineColor, style = Stroke(width = 2.5f, cap = StrokeCap.Round))
    }
}

@Composable
private fun SpectrumCanvas(spectrum: List<Float>, modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    Canvas(
        modifier = modifier
            .background(Color(0xFF0A0F14), RoundedCornerShape(8.dp))
    ) {
        if (spectrum.isEmpty()) return@Canvas
        val w = size.width
        val h = size.height
        val barW = w / spectrum.size
        val brush = Brush.verticalGradient(listOf(primary, secondary.copy(alpha = 0.35f)))
        spectrum.forEachIndexed { idx, mag ->
            val barH = mag.coerceIn(0f, 1f) * (h * 0.90f)
            drawRect(
                brush = brush,
                topLeft = Offset(idx * barW, h - barH),
                size = Size(maxOf(1f, barW * 0.82f), barH)
            )
        }
    }
}

@Composable
private fun SonogramCanvas(slices: List<List<Float>>, modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    Canvas(
        modifier = modifier
            .background(Color(0xFF0A0F14), RoundedCornerShape(8.dp))
    ) {
        if (slices.isEmpty()) return@Canvas
        val cols = slices.size
        val bins = slices.first().size
        if (bins == 0) return@Canvas
        val cellW = size.width / cols
        val cellH = size.height / bins

        for (c in 0 until cols) {
            val colData = slices[c]
            for (b in 0 until minOf(bins, colData.size)) {
                val energy = colData[b].coerceIn(0f, 1f)
                if (energy > 0.08f) {
                    val color = if (energy > 0.65f) primary.copy(alpha = energy) else secondary.copy(alpha = energy * 0.85f)
                    val y = size.height - ((b + 1) * cellH)
                    drawRect(
                        color = color,
                        topLeft = Offset(c * cellW, y),
                        size = Size(cellW + 0.5f, cellH + 0.5f)
                    )
                }
            }
        }
    }
}
@Composable
fun ParametricGuideScreen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Guida Parametrica & Acustica",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("1. Modi Vibrazionali delle Campane Tibetane", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text("• Hum (F0): frequenza fondamentale grave, responsabile della risonanza somatica e del radicamento.", style = MaterialTheme.typography.bodySmall)
                Text("• Prime (F1): primo sovratono (tipicamente tra 2.5x e 3.1x di F0), definisce la voce cantabile allo sfregamento.", style = MaterialTheme.typography.bodySmall)
                Text("• Tierce / Quint (F2–F3): armonici superiori che conferiscono brillantezza e proiezione spaziale.", style = MaterialTheme.typography.bodySmall)
            }
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("2. Battimento (Wha-Wha) & Onde Cerebrali", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
                Text("• 0.5 – 4.0 Hz (Delta): rilassamento fisico profondo, rigenerazione e contatto sul corpo.", style = MaterialTheme.typography.bodySmall)
                Text("• 4.0 – 8.0 Hz (Theta): stato meditativo, visualizzazione onirica e calma mentale.", style = MaterialTheme.typography.bodySmall)
                Text("• 8.0 – 12.0 Hz (Alpha): distensione vigile e armonizzazione dell'ambiente.", style = MaterialTheme.typography.bodySmall)
            }
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("3. Sustain RT60 & Protocollo A + B", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.tertiary)
                Text("• Test A (Percussione): misura l'attacco, il decadimento naturale (RT60) e la stabilità del battimento.", style = MaterialTheme.typography.bodySmall)
                Text("• Test B (Sfregamento): misura la purezza armonica continua (HNR) e la risposta del bordo.", style = MaterialTheme.typography.bodySmall)
                Text("• Consigliato calibrare il rumore ambientale prima della sessione mantenendo il microfono a 20–30 cm dal bordo.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
