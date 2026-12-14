package com.tibetsound.lab.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tibetsound.lab.domain.scoring.AspectEvaluation
import com.tibetsound.lab.domain.scoring.CombinedModeEvaluation
import com.tibetsound.lab.domain.scoring.EvaluationStrictness
import com.tibetsound.lab.domain.scoring.QualityReport
import com.tibetsound.lab.domain.scoring.QualityScorer
import com.tibetsound.lab.dsp.*
import com.tibetsound.lab.export.CertificateTemplate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max

private val ObsidianCardBg = Color(0xFF141B22)
private val ObsidianInnerBg = Color(0xFF1B252F)
private val BronzeGold = Color(0xFFD4AF37)
private val WarmAmber = Color(0xFFFFD54F)
private val TealCyan = Color(0xFF4DD0E1)
private val SageGreen = Color(0xFF81C784)
private val CoralBeat = Color(0xFFFF8A65)
private val LabelMuted = Color(0xFFB0BEC5)
private val LabelBright = Color(0xFFECEFF1)

private enum class SpectrumFrequencyRange(
    val shortLabel: String,
    val fullLabel: String,
    val minHz: Double,
    val maxHz: Double,
    val axisTicks: List<String>
) {
    STANDARD_40_1200(
        shortLabel = "40 – 1200 Hz",
        fullLabel = "40 – 1200 Hz (Standard)",
        minHz = 40.0,
        maxHz = 1200.0,
        axisTicks = listOf("40 Hz", "95 Hz", "220 Hz", "510 Hz", "1200 Hz")
    ),
    DEEP_35_600(
        shortLabel = "35 – 600 Hz",
        fullLabel = "35 – 600 Hz (Gravi / Hum)",
        minHz = 35.0,
        maxHz = 600.0,
        axisTicks = listOf("35 Hz", "72 Hz", "145 Hz", "295 Hz", "600 Hz")
    ),
    EXTENDED_40_2500(
        shortLabel = "40 – 2500 Hz",
        fullLabel = "40 – 2500 Hz (Esteso)",
        minHz = 40.0,
        maxHz = 2500.0,
        axisTicks = listOf("40 Hz", "110 Hz", "315 Hz", "890 Hz", "2.5 kHz")
    ),
    FULL_35_6500(
        shortLabel = "35 – 6500 Hz",
        fullLabel = "35 – 6500 Hz (Spettro Completo)",
        minHz = 35.0,
        maxHz = 6500.0,
        axisTicks = listOf("35 Hz", "150 Hz", "600 Hz", "2.5 kHz", "6.5 kHz")
    )
}

@Composable
fun AnalyzerScreen(
    telemetry: LiveVisualTelemetry,
    liveRmsDb: Double,
    noiseFloorDb: Double,
    selectedMode: ExcitationMode,
    preferredTuning: TuningReference,
    strictness: EvaluationStrictness,
    testDurationSec: Int,
    manualDurationEnabled: Boolean = false,
    autoStopOnMinThreshold: Boolean = false,
    minSilenceThresholdDb: Double = -58.0,
    minSilenceHoldSec: Double = 4.0,
    oscilloscopeCycles: Int,
    keepScreenOn: Boolean,
    hasPercussionDone: Boolean,
    hasRimmingDone: Boolean,
    isCalibrating: Boolean,
    isRecording: Boolean,
    latestAnalysis: AcousticAnalysisResult?,
    onModeChange: (ExcitationMode) -> Unit,
    onTuningChange: (TuningReference) -> Unit,
    onStrictnessChange: (EvaluationStrictness) -> Unit,
    onDurationChange: (Int) -> Unit,
    onManualDurationChange: (Boolean) -> Unit = {},
    onAutoStopMinThresholdChange: (Boolean) -> Unit = {},
    onMinThresholdConfigChange: (Double, Double) -> Unit = { _, _ -> },
    onCyclesChange: (Int) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onCalibrateClick: () -> Unit,
    onRecordClick: () -> Unit,
    onStopEarlyClick: () -> Unit,
    onResetSessionClick: () -> Unit,
    onOpenReportClick: () -> Unit = {},
    onArchiveBowlClick: () -> Unit = {}
) {
    val isFinalFrozen = !isRecording && (latestAnalysis != null || telemetry.f0Hz > 0.0)
    val effectiveTelemetry = if (!isRecording && latestAnalysis != null) {
        latestAnalysis.optimalSnapshot.copy(
            f0Hz = if (latestAnalysis.fundamentalHz > 0.0) latestAnalysis.fundamentalHz else latestAnalysis.optimalSnapshot.f0Hz,
            f1Hz = if (latestAnalysis.secondaryHz > 0.0) latestAnalysis.secondaryHz else latestAnalysis.optimalSnapshot.f1Hz,
            f2Hz = if (latestAnalysis.tertiaryHz > 0.0) latestAnalysis.tertiaryHz else latestAnalysis.optimalSnapshot.f2Hz,
            spectrumPoints = if (latestAnalysis.spectrumDisplayPoints.isNotEmpty()) latestAnalysis.spectrumDisplayPoints else latestAnalysis.optimalSnapshot.spectrumPoints
        )
    } else {
        telemetry
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ObsidianCardBg,
            border = BorderStroke(1.dp, BronzeGold.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "TIBETSOUND LAB",
                        style = MaterialTheme.typography.labelSmall,
                        color = BronzeGold,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Laboratorio Acustico",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Analisi Modale, Spettrale e Consonanza Armonica",
                        style = MaterialTheme.typography.bodySmall,
                        color = LabelMuted
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.BrightnessHigh,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = if (keepScreenOn) WarmAmber else Color.Gray
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Schermo ON", style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }
                    Switch(
                        checked = keepScreenOn,
                        onCheckedChange = onKeepScreenOnChange
                    )
                }
            }
        }

        ElevatedCard(
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "1. Tecnica di Attivazione",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedMode == ExcitationMode.PERCUSSION,
                        onClick = { if (!isRecording) onModeChange(ExcitationMode.PERCUSSION) },
                        label = {
                            Text(
                                text = if (hasPercussionDone) "A) Percussione ✓" else "A) Percussione",
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = selectedMode == ExcitationMode.RIMMING,
                        onClick = { if (!isRecording) onModeChange(ExcitationMode.RIMMING) },
                        label = {
                            Text(
                                text = if (hasRimmingDone) "B) Sfregamento ✓" else "B) Sfregamento",
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(0.85f)) {
                        Text("Diapason Hz", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = preferredTuning == TuningReference.HZ_432,
                                onClick = { if (!isRecording) onTuningChange(TuningReference.HZ_432) },
                                label = { Text("432") }
                            )
                            FilterChip(
                                selected = preferredTuning == TuningReference.HZ_440,
                                onClick = { if (!isRecording) onTuningChange(TuningReference.HZ_440) },
                                label = { Text("440") }
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1.35f)) {
                        Text(
                            text = if (manualDurationEnabled) "Durata Rilevazione (Man)" else "Durata Rilevazione (s)",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(15, 30, 45, 60).forEach { sec ->
                                FilterChip(
                                    selected = !manualDurationEnabled && testDurationSec == sec,
                                    enabled = !isRecording && !manualDurationEnabled,
                                    onClick = { onDurationChange(sec) },
                                    label = { Text(sec.toString() + "", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Durata Manuale (Avvio / Stop manuale)",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (manualDurationEnabled) {
                                        "Registra finché non premi Stop o scatta la soglia minima."
                                    } else {
                                        "Usa durata fissa (" + testDurationSec + "s) oppure attiva il flag per durata libera."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = manualDurationEnabled,
                                enabled = !isRecording,
                                onCheckedChange = onManualDurationChange
                            )
                        }

                        if (manualDurationEnabled) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Spegnimento automatico su soglia minima",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Ferma dopo " + String.format(Locale.US, "%.0f", minSilenceHoldSec) + "s sotto " +
                                            String.format(Locale.US, "%.0f", minSilenceThresholdDb) + " dB",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = autoStopOnMinThreshold,
                                    enabled = !isRecording,
                                    onCheckedChange = onAutoStopMinThresholdChange
                                )
                            }

                            if (autoStopOnMinThreshold) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Soglia:",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    listOf(-65.0, -58.0, -52.0).forEach { th ->
                                        FilterChip(
                                            selected = minSilenceThresholdDb == th,
                                            enabled = !isRecording,
                                            onClick = { onMinThresholdConfigChange(th, minSilenceHoldSec) },
                                            label = {
                                                Text(
                                                    text = String.format(Locale.US, "%.0f", th) + " dB",
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Severità Valutazione Sustain", style = MaterialTheme.typography.labelMedium)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        EvaluationStrictness.entries.forEach { level ->
                            FilterChip(
                                selected = strictness == level,
                                onClick = { onStrictnessChange(level) },
                                label = {
                                    Text(
                                        text = level.shortLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (strictness == level) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Text(
                        text = strictness.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Rumore: " + String.format(Locale.US, "%.1f", noiseFloorDb) + " dB  •  RMS: " + String.format(Locale.US, "%.1f", liveRmsDb) + " dB",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (hasPercussionDone || hasRimmingDone || latestAnalysis != null) {
                            TextButton(
                                onClick = onResetSessionClick,
                                enabled = !isRecording,
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Text("Azzera", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        OutlinedButton(
                            onClick = onCalibrateClick,
                            enabled = !isCalibrating && !isRecording,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isCalibrating) "Calibro..." else "Calibra", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        if (isRecording) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (manualDurationEnabled) {
                    LinearProgressIndicator(
                        color = BronzeGold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                    Text(
                        text = "Durata Manuale • Trascorso: " + String.format(Locale.US, "%.0f", telemetry.elapsedSec) + "s" +
                            if (autoStopOnMinThreshold) " • Auto-stop < " + String.format(Locale.US, "%.0f", minSilenceThresholdDb) + " dB" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val progress = (telemetry.elapsedSec / testDurationSec.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { progress },
                        color = BronzeGold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }
                Button(
                    onClick = onStopEarlyClick,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (manualDurationEnabled) {
                            "Ferma Rilevazione Manuale (" + String.format(Locale.US, "%.0f", telemetry.elapsedSec) + "s)"
                        } else {
                            "Ferma Test e Fissa Risultati (-" + String.format(Locale.US, "%.0f", telemetry.remainingSec) + "s)"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        } else {
            Button(
                onClick = onRecordClick,
                enabled = !isCalibrating,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Mic, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (manualDurationEnabled) {
                        "Avvia Test " + selectedMode.label + " (Manuale)"
                    } else {
                        "Avvia Test " + selectedMode.label + " (" + testDurationSec + "s)"
                    },
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }

        if (latestAnalysis != null && !isRecording) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenReportClick,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Summarize, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Report", maxLines = 1, softWrap = false)
                }
                Button(
                    onClick = onArchiveBowlClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BronzeGold,
                        contentColor = Color(0xFF1A1405)
                    ),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Archivia", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
        }

        RealTimeChartsDashboard(
            telemetry = effectiveTelemetry,
            isFrozen = isFinalFrozen,
            analysisForComments = if (!isRecording) latestAnalysis else null,
            oscilloscopeCycles = oscilloscopeCycles,
            onCyclesChange = onCyclesChange
        )
    }
}

@Composable
fun RealTimeChartsDashboard(
    telemetry: LiveVisualTelemetry,
    isFrozen: Boolean,
    analysisForComments: AcousticAnalysisResult? = null,
    oscilloscopeCycles: Int,
    onCyclesChange: (Int) -> Unit
) {
    var selectedRange by remember { mutableStateOf(SpectrumFrequencyRange.STANDARD_40_1200) }
    var rangeMenuExpanded by remember { mutableStateOf(false) }

    val displayF0 = if (isFrozen && analysisForComments != null && analysisForComments.fundamentalHz > 0.0) {
        analysisForComments.fundamentalHz
    } else {
        telemetry.f0Hz
    }
    val displayF1 = if (isFrozen && analysisForComments != null && analysisForComments.secondaryHz > 0.0) {
        analysisForComments.secondaryHz
    } else {
        telemetry.f1Hz
    }
    val displayF2 = if (isFrozen && analysisForComments != null && analysisForComments.tertiaryHz > 0.0) {
        analysisForComments.tertiaryHz
    } else {
        telemetry.f2Hz
    }
    val displaySpectrum = if (isFrozen && analysisForComments != null && analysisForComments.spectrumDisplayPoints.isNotEmpty()) {
        analysisForComments.spectrumDisplayPoints
    } else {
        telemetry.spectrumPoints
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // GRAFICO 1: Spettro Frequenze con box F0/F1/F2 interni e tendina intervallo
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ObsidianCardBg,
            border = BorderStroke(1.dp, if (isFrozen) BronzeGold.copy(alpha = 0.65f) else Color(0xFF263238)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "1. SPETTRO FREQUENZE",
                            color = LabelMuted,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isFrozen) "Valori definitivi rilevati" else "Rilevazione in tempo reale",
                            color = if (isFrozen) WarmAmber else TealCyan,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }

                    Box {
                        Surface(
                            onClick = { rangeMenuExpanded = true },
                            shape = RoundedCornerShape(8.dp),
                            color = ObsidianInnerBg,
                            border = BorderStroke(1.dp, BronzeGold.copy(alpha = 0.45f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = selectedRange.shortLabel,
                                    color = WarmAmber,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Icon(
                                    imageVector = Icons.Default.ArrowDropDown,
                                    contentDescription = "Seleziona intervallo frequenze",
                                    tint = WarmAmber,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = rangeMenuExpanded,
                            onDismissRequest = { rangeMenuExpanded = false }
                        ) {
                            SpectrumFrequencyRange.entries.forEach { rangeOption ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = rangeOption.fullLabel,
                                            fontWeight = if (rangeOption == selectedRange) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        selectedRange = rangeOption
                                        rangeMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0E141A))
                ) {
                    SpectrumWithPeaksCanvas(
                        spectrumPoints = displaySpectrum,
                        f0Hz = displayF0,
                        f1Hz = displayF1,
                        f2Hz = displayF2,
                        minHz = selectedRange.minHz,
                        maxHz = selectedRange.maxHz,
                        modifier = Modifier.fillMaxSize()
                    )

                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PeakValueBadge(
                            tag = "F0 Hum",
                            value = if (displayF0 > 0.0) String.format(Locale.US, "%.1f Hz", displayF0) else "--",
                            tint = WarmAmber,
                            modifier = Modifier.weight(1f)
                        )
                        PeakValueBadge(
                            tag = "F1 Prime",
                            value = if (displayF1 > 0.0) String.format(Locale.US, "%.1f Hz", displayF1) else "--",
                            tint = TealCyan,
                            modifier = Modifier.weight(1f)
                        )
                        PeakValueBadge(
                            tag = "F2 Tierce",
                            value = if (displayF2 > 0.0) String.format(Locale.US, "%.1f Hz", displayF2) else "--",
                            tint = SageGreen,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    selectedRange.axisTicks.forEach { tick ->
                        AxisLabelText(tick)
                    }
                }

                if (isFrozen) {
                    ChartDiagnosticCommentBox(buildSpectrumComment(telemetry, analysisForComments))
                }
            }
        }

        // GRAFICO 2: Oscillogramma
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ObsidianCardBg,
            border = BorderStroke(1.dp, if (isFrozen) BronzeGold.copy(alpha = 0.55f) else Color(0xFF263238)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "2. FORMA ONDA STABILIZZATA",
                            color = LabelMuted,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Ampiezza: +1.0 / 0.0 / -1.0  •  Finestra: " + oscilloscopeCycles + " cicli F0",
                            color = TealCyan,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(1, 2, 4, 8).forEach { c ->
                            val selected = oscilloscopeCycles == c
                            Surface(
                                onClick = { onCyclesChange(c) },
                                shape = RoundedCornerShape(6.dp),
                                color = if (selected) WarmAmber else Color(0xFF263238)
                            ) {
                                Text(
                                    text = c.toString() + "c",
                                    color = if (selected) Color.Black else Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }

                OscilloscopeCanvas(
                    waveform = telemetry.stabilizedWaveform,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF0E141A))
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    AxisLabelText("Inizio finestra")
                    AxisLabelText("Asse zero (0.0)")
                    AxisLabelText("Fine finestra (" + oscilloscopeCycles + " cicli)")
                }

                if (isFrozen) {
                    ChartDiagnosticCommentBox(buildWaveformComment(oscilloscopeCycles, analysisForComments))
                }
            }
        }

        // GRAFICO 3: Decadimento & Schroeder
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ObsidianCardBg,
            border = BorderStroke(1.dp, if (isFrozen) BronzeGold.copy(alpha = 0.55f) else Color(0xFF263238)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "3. DECADIMENTO & SCHROEDER",
                        color = LabelMuted,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Soglie: -5 dB / -25 dB",
                        color = LabelMuted,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LegendDotLabel(color = WarmAmber, text = "Schroeder (integrale)")
                    LegendDotLabel(color = TealCyan, text = "Inviluppo dB")
                }

                DecayAndSchroederCanvas(
                    decayDb = telemetry.decayCurveDb,
                    schroederDb = telemetry.schroederCurveDb,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(125.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF0E141A))
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    AxisLabelText("0 dB (Picco)")
                    AxisLabelText("-5 dB / -25 dB (T20)")
                    AxisLabelText("-70 dB (Fondo)")
                }

                if (isFrozen) {
                    ChartDiagnosticCommentBox(buildDecayComment(analysisForComments))
                }
            }
        }

        // GRAFICO 4: Stabilità & Battimento
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ObsidianCardBg,
            border = BorderStroke(1.dp, if (isFrozen) BronzeGold.copy(alpha = 0.55f) else Color(0xFF263238)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "4. STABILITÀ TONALE & WHA-WHA",
                        color = LabelMuted,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (telemetry.liveBeatHz > 0.0) {
                            "Battimento: " + String.format(Locale.US, "%.2f Hz", telemetry.liveBeatHz)
                        } else {
                            "Battimento: --"
                        },
                        color = CoralBeat,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LegendDotLabel(color = SageGreen, text = "Pitch (±15 cents)")
                    LegendDotLabel(color = CoralBeat, text = "Inviluppo Wha-Wha")
                }

                StabilityAndBeatCanvas(
                    pitchCents = telemetry.pitchStabilityCentsSeries,
                    beatEnvelope = telemetry.beatEnvelopeSeries,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF0E141A))
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    AxisLabelText("+15c / 0c / -15c")
                    AxisLabelText("Andamento temporale")
                    AxisLabelText("Modulazione 0–100%")
                }

                if (isFrozen) {
                    ChartDiagnosticCommentBox(buildStabilityAndBeatComment(telemetry, analysisForComments))
                }
            }
        }

        // GRAFICO 5: Sonogramma Spettrale Verticale (Waterfall)
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ObsidianCardBg,
            border = BorderStroke(1.dp, if (isFrozen) BronzeGold.copy(alpha = 0.55f) else Color(0xFF263238)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "5. SONOGRAMMA WATERFALL (TEMPO)",
                        color = LabelMuted,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Alto = Recente  Basso = Prec.",
                        color = TealCyan,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    LegendDotLabel(color = Color(0xFFFFF59D), text = "Energia alta")
                    LegendDotLabel(color = Color(0xFFD84315), text = "Media")
                    LegendDotLabel(color = Color(0xFF1E88E5), text = "Debole")
                }

                SonogramCanvas(
                    frames = telemetry.sonogramHistory,
                    f0Hz = displayF0,
                    f1Hz = displayF1,
                    f2Hz = displayF2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(155.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF0E141A))
                )

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    AxisLabelText("35 Hz")
                    AxisLabelText("150 Hz")
                    AxisLabelText("600 Hz")
                    AxisLabelText("2.5 kHz")
                    AxisLabelText("6.5 kHz")
                }

                if (isFrozen) {
                    ChartDiagnosticCommentBox(buildSonogramComment(analysisForComments))
                }
            }
        }
    }
}

@Composable
private fun PeakValueBadge(
    tag: String,
    value: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(7.dp),
        color = ObsidianCardBg.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            Text(
                text = tag,
                color = LabelMuted,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = value,
                color = tint,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun LegendDotLabel(color: Color, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(color)
        )
        Text(
            text = text,
            color = LabelBright,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

@Composable
private fun AxisLabelText(text: String) {
    Text(
        text = text,
        color = LabelMuted,
        style = MaterialTheme.typography.labelSmall
    )
}

@Composable
private fun ChartDiagnosticCommentBox(comment: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = ObsidianInnerBg,
        border = BorderStroke(1.dp, BronzeGold.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Default.Insights,
                contentDescription = null,
                tint = WarmAmber,
                modifier = Modifier.size(16.dp).padding(top = 2.dp)
            )
            Text(
                text = comment,
                color = LabelBright,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

private fun buildSpectrumComment(telemetry:
