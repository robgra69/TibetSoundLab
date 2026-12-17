package com.tibetsound.lab.ui.screens

import com.tibetsound.lab.ui.components.LuxCard
import com.tibetsound.lab.ui.theme.TechnicalNumericStyle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tibetsound.lab.data.local.SingingBowlEntity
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

private val ObsidianCardBg = Color(0xFF111822)
private val ObsidianInnerBg = Color(0xFF17212E)
private val BronzeGold = Color(0xFFE8C166)
private val WarmAmber = Color(0xFFF3D58D)
private val TealCyan = Color(0xFF5CE1E6)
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
        shortLabel = "30 – 600 Hz",
        fullLabel = "30 – 600 Hz (Gravi / Hum)",
        minHz = 30.0,
        maxHz = 600.0,
        axisTicks = listOf("30 Hz", "65 Hz", "140 Hz", "290 Hz", "600 Hz")
    ),
    EXTENDED_40_2500(
        shortLabel = "30 – 2500 Hz",
        fullLabel = "30 – 2500 Hz (Esteso)",
        minHz = 30.0,
        maxHz = 2500.0,
        axisTicks = listOf("30 Hz", "90 Hz", "275 Hz", "830 Hz", "2.5 kHz")
    ),
    FULL_35_6500(
        shortLabel = "30 – 6500 Hz",
        fullLabel = "30 – 6500 Hz (Spettro Completo)",
        minHz = 30.0,
        maxHz = 6500.0,
        axisTicks = listOf("30 Hz", "140 Hz", "550 Hz", "2.5 kHz", "6.5 kHz")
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

        LuxCard(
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
                    Text("Livello di Accuratezza Valutazione", style = MaterialTheme.typography.labelMedium)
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

        var livePeakPowerScore by remember(isRecording, latestAnalysis) {
            mutableFloatStateOf(
                if (!isRecording && latestAnalysis != null) {
                    (QualityScorer.computeSoundPowerOutOfTen(latestAnalysis, strictness) * 10.0)
                        .toFloat()
                        .coerceIn(0f, 100f)
                } else {
                    0f
                }
            )
        }
        val currentLivePowerScore = if (isRecording) {
            val snrDb = (liveRmsDb - noiseFloorDb).coerceAtLeast(0.0)
            ((snrDb / 52.0) * 100.0).toFloat().coerceIn(0f, 100f)
        } else {
            livePeakPowerScore
        }
        LaunchedEffect(isRecording, currentLivePowerScore) {
            if (isRecording && currentLivePowerScore > livePeakPowerScore) {
                livePeakPowerScore = currentLivePowerScore
            }
        }
        PowerSpeedometerCard(
            currentPowerScore = currentLivePowerScore,
            peakPowerScore = livePeakPowerScore,
            isLive = isRecording,
            liveDbText = if (isRecording) {
                String.format(Locale.US, "%.1f dB RMS", liveRmsDb)
            } else {
                String.format(Locale.US, "Picco congelato: %.1f dB RMS", 30f + (livePeakPowerScore / 100f) * 70f)
            }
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
            border = BorderStroke(1.dp, if (isFrozen) BronzeGold.copy(alpha = 0.65f) else Color(0xFF1E2936)),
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
                        .background(Color(0xFF0A0F14))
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
            border = BorderStroke(1.dp, if (isFrozen) BronzeGold.copy(alpha = 0.55f) else Color(0xFF1E2936)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "2. FORMA ONDA STABILIZZATA",
                        color = LabelMuted,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = "Ampiezza: +1.0 / 0.0 / -1.0",
                        color = TealCyan,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        softWrap = false
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Finestra: " + oscilloscopeCycles + " cicli F0",
                            color = TealCyan.copy(alpha = 0.85f),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.weight(1f)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(1, 2, 4, 8).forEach { c ->
                                val selected = oscilloscopeCycles == c
                                Surface(
                                    onClick = { onCyclesChange(c) },
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (selected) WarmAmber else Color(0xFF1E2936)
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
                }

                val displayWaveform = remember(telemetry.stabilizedWaveform, oscilloscopeCycles) {
                    val wf = telemetry.stabilizedWaveform
                    if (wf.size <= 4) wf
                    else {
                        val frac = (oscilloscopeCycles.coerceIn(1, 8) / 8f)
                        val count = (wf.size * frac).toInt().coerceIn(4, wf.size)
                        wf.take(count)
                    }
                }
                OscilloscopeCanvas(
                    waveform = displayWaveform,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF0A0F14))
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
            border = BorderStroke(1.dp, if (isFrozen) BronzeGold.copy(alpha = 0.55f) else Color(0xFF1E2936)),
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
                        .background(Color(0xFF0A0F14))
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
            border = BorderStroke(1.dp, if (isFrozen) BronzeGold.copy(alpha = 0.55f) else Color(0xFF1E2936)),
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
                        .background(Color(0xFF0A0F14))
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
            border = BorderStroke(1.dp, if (isFrozen) BronzeGold.copy(alpha = 0.55f) else Color(0xFF1E2936)),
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
                        .background(Color(0xFF0A0F14))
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

private fun buildSpectrumComment(telemetry: LiveVisualTelemetry, ac: AcousticAnalysisResult?): String {
    val f0 = ac?.fundamentalHz ?: telemetry.f0Hz
    val f1 = ac?.secondaryHz ?: telemetry.f1Hz
    val f2 = ac?.tertiaryHz ?: telemetry.f2Hz
    val ratio1 = if (f0 > 0 && f1 > 0) String.format(Locale.US, "%.2f", f1 / f0) else "-"
    val noteInfo = ac?.let {
        if (it.preferredReference == TuningReference.HZ_432)
            " (" + it.noteName432 + ", " + String.format(Locale.US, "%+.1f", it.centsDeviation432) + "c @ 432 Hz)"
        else
            " (" + it.noteName440 + ", " + String.format(Locale.US, "%+.1f", it.centsDeviation440) + "c @ 440 Hz)"
    } ?: ""
    return buildString {
        append("La fondamentale (Hum) si attesta a " + String.format(Locale.US, "%.2f", f0) + " Hz" + noteInfo + ". ")
        if (f1 > 0) append("Il primo sovratono (Prime) emerge a " + String.format(Locale.US, "%.1f", f1) + " Hz (rapporto " + ratio1 + "x)")
        if (f2 > 0) append(" affiancato dal terzo modo a " + String.format(Locale.US, "%.1f", f2) + " Hz. ")
        ac?.let {
            append("Consonanza modale complessiva: " + it.modalConsonanceIndex.toInt() + "/100.")
        }
    }
}

private fun buildWaveformComment(cycles: Int, ac: AcousticAnalysisResult?): String {
    val hnr = ac?.harmonicToNoiseRatioDb
    val buzz = ac?.hasMetallicBuzzOrCrack ?: false
    return buildString {
        append("Visualizzazione agganciata su " + cycles + " cicli della fondamentale: ")
        if (buzz) {
            append("si osservano micro-increspature ad alta frequenza sovrapposte alla portante principale.")
        } else {
            append("il profilo sinusoidale risulta pulito, simmetrico e privo di distorsioni o fratture metalliche")
            if (hnr != null) append(" (rapporto segnale/rumore HNR = " + String.format(Locale.US, "%.1f", hnr) + " dB).")
        }
    }
}

private fun buildDecayComment(ac: AcousticAnalysisResult?): String {
    if (ac == null) return "La curva di Schroeder mostra la pendenza logaritmica di estinzione dell'energia acustica."
    return buildString {
        append("Decadimento lineare ISO T20 = " + String.format(Locale.US, "%.1f", ac.sustainT20Sec) + " s, ")
        append("estrapolazione RT60 = " + String.format(Locale.US, "%.1f", ac.sustainRt60Sec) + " s e Early Decay Time (EDT) = " + String.format(Locale.US, "%.1f", ac.schroederEdtSec) + " s. ")
        append(
            if (ac.selectiveSustainRatio >= 1.05)
                "Sustain selettivo eccellente (" + String.format(Locale.US, "%.2f", ac.selectiveSustainRatio) + "x): dopo il transiente iniziale sopravvive a lungo l'onda grave fondamentale."
            else
                "Sustain selettivo equilibrato (" + String.format(Locale.US, "%.2f", ac.selectiveSustainRatio) + "x) tra fondamentale e sovratoni."
        )
    }
}

private fun buildStabilityAndBeatComment(telemetry: LiveVisualTelemetry, ac: AcousticAnalysisResult?): String {
    val beatHz = ac?.beatFrequencyHz ?: telemetry.liveBeatHz
    val depth = ac?.beatModulationDepthPercent ?: 0.0
    val stab = ac?.fundamentalStabilityCents ?: 0.0
    return buildString {
        append("La frequenza base mantiene una precisione entro ±" + String.format(Locale.US, "%.1f", stab) + " cents. ")
        if (depth >= 8.0 && beatHz > 0.2) {
            append("Il battimento binaurale naturale (Wha-Wha) pulsa a " + String.format(Locale.US, "%.2f", beatHz) + " Hz con profondità del " + String.format(Locale.US, "%.0f", depth) + "%, ")
            append(
                if (beatHz <= 4.5) "ideale per indurre rallentamento cerebrale (onde Alpha/Theta) e rilassamento profondo."
                else "generando una modulazione vibrante e dinamica."
            )
        } else {
            append("Emissione estremamente ferma e lineare con battimento minimo (suono continuo puro).")
        }
    }
}

private fun buildSonogramComment(ac: AcousticAnalysisResult?): String {
    if (ac == null) return "Il sonogramma waterfall mostra la discesa verticale degli armonici nel tempo, allineati alle frequenze dello spettro."
    return buildString {
        append("La cascata tempo-frequenza (scorrimento verticale dall'alto verso il basso) evidenzia il bilanciamento spettrale: ")
        append(String.format(Locale.US, "%.0f", ac.bandBalance.subWarmthPercent) + "% sub-radicamento a sinistra, ")
        append(String.format(Locale.US, "%.0f", ac.bandBalance.bodyMidPercent) + "% corpo centrale e ")
        append(String.format(Locale.US, "%.0f", ac.bandBalance.shimmerHighPercent) + "% brillantezza acuta a destra. ")
        append("Le scie verticali più lunghe e luminose indicano i modi vibrazionali più longevi.")
    }
}

@Composable
private fun SpectrumWithPeaksCanvas(
    spectrumPoints: List<Float>,
    f0Hz: Double,
    f1Hz: Double,
    f2Hz: Double,
    minHz: Double,
    maxHz: Double,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val topMargin = 48.dp.toPx()
        val plotHeight = (h - topMargin).coerceAtLeast(24f)

        for (i in 1..3) {
            val y = topMargin + plotHeight * (i / 4f)
            drawLine(Color.White.copy(alpha = 0.08f), Offset(0f, y), Offset(w, y), 1f)
        }
        for (j in 1..3) {
            val gx = w * (j / 4f)
            drawLine(Color.White.copy(alpha = 0.06f), Offset(gx, topMargin), Offset(gx, h), 1f)
        }

        if (spectrumPoints.size < 2) return@Canvas

        val srcLogMin = ln(30.0)
        val srcLogMax = ln(6500.0)
        val viewLogMin = ln(minHz.coerceAtLeast(30.0))
        val viewLogMax = ln(maxHz.coerceAtMost(6500.0))
        val sampleCount = 280

        val strokePath = Path()
        val fillPath = Path()
        fillPath.moveTo(0f, h)

        for (i in 0 until sampleCount) {
            val t = i.toDouble() / (sampleCount - 1)
            val freq = exp(viewLogMin + (viewLogMax - viewLogMin) * t)
            val srcNorm = ((ln(freq) - srcLogMin) / (srcLogMax - srcLogMin)).coerceIn(0.0, 1.0)
            val exactIdx = srcNorm * (spectrumPoints.size - 1)
            val idx0 = exactIdx.toInt().coerceIn(0, spectrumPoints.size - 2)
            val frac = (exactIdx - idx0).toFloat()
            val amp = (spectrumPoints[idx0] * (1f - frac) + spectrumPoints[idx0 + 1] * frac).coerceIn(0f, 1f)

            val x = (t * w).toFloat()
            val y = h - (amp * plotHeight * 0.94f)
            if (i == 0) strokePath.moveTo(x, y) else strokePath.lineTo(x, y)
            fillPath.lineTo(x, y)
        }
        fillPath.lineTo(w, h)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(BronzeGold.copy(alpha = 0.44f), Color.Transparent),
                startY = topMargin,
                endY = h
            )
        )
        drawPath(
            path = strokePath,
            color = WarmAmber,
            style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        val markers = listOf(
            f0Hz to WarmAmber,
            f1Hz to TealCyan,
            f2Hz to SageGreen
        )
        for ((freq, col) in markers) {
            if (freq in minHz..maxHz) {
                val normX = ((ln(freq) - viewLogMin) / (viewLogMax - viewLogMin)).toFloat().coerceIn(0f, 1f)
                val x = normX * w
                drawLine(
                    color = col.copy(alpha = 0.80f),
                    start = Offset(x, topMargin),
                    end = Offset(x, h),
                    strokeWidth = 0.9.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f)
                )
            }
        }
    }
}

@Composable
private fun OscilloscopeCanvas(waveform: List<Float>, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val midY = h / 2f

        drawLine(Color.White.copy(alpha = 0.18f), Offset(0f, midY), Offset(w, midY), 1f)
        drawLine(Color.White.copy(alpha = 0.08f), Offset(w / 2f, 0f), Offset(w / 2f, h), 1f)
        drawLine(Color.White.copy(alpha = 0.06f), Offset(0f, h * 0.25f), Offset(w, h * 0.25f), 1f)
        drawLine(Color.White.copy(alpha = 0.06f), Offset(0f, h * 0.75f), Offset(w, h * 0.75f), 1f)

        if (waveform.size < 2) return@Canvas
        val path = Path()
        for (i in waveform.indices) {
            val x = w * i / (waveform.size - 1)
            val y = midY - (waveform[i].coerceIn(-1f, 1f) * (h * 0.42f))
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = TealCyan,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
private fun DecayAndSchroederCanvas(
    decayDb: List<Float>,
    schroederDb: List<Float>,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        val y5 = h * (5f / 70f)
        val y25 = h * (25f / 70f)
        drawLine(Color.White.copy(alpha = 0.14f), Offset(0f, y5), Offset(w, y5), 1f)
        drawLine(Color.White.copy(alpha = 0.14f), Offset(0f, y25), Offset(w, y25), 1f)

        if (decayDb.size >= 2) {
            val pathRaw = Path()
            for (i in decayDb.indices) {
                val x = w * i / (decayDb.size - 1)
                val norm = ((decayDb[i].coerceIn(-70f, 0f) + 70f) / 70f)
                val y = h - norm * h
                if (i == 0) pathRaw.moveTo(x, y) else pathRaw.lineTo(x, y)
            }
            drawPath(pathRaw, TealCyan.copy(alpha = 0.65f), style = Stroke(width = 1.5.dp.toPx()))
        }

        if (schroederDb.size >= 2) {
            val pathSch = Path()
            for (i in schroederDb.indices) {
                val x = w * i / (schroederDb.size - 1)
                val norm = ((schroederDb[i].coerceIn(-70f, 0f) + 70f) / 70f)
                val y = h - norm * h
                if (i == 0) pathSch.moveTo(x, y) else pathSch.lineTo(x, y)
            }
            drawPath(pathSch, WarmAmber, style = Stroke(width = 2.4.dp.toPx()))
        }
    }
}

@Composable
private fun StabilityAndBeatCanvas(
    pitchCents: List<Float>,
    beatEnvelope: List<Float>,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val midY = h / 2f

        drawLine(Color.White.copy(alpha = 0.18f), Offset(0f, midY), Offset(w, midY), 1f)
        drawLine(Color.White.copy(alpha = 0.07f), Offset(0f, h * 0.25f), Offset(w, h * 0.25f), 1f)
        drawLine(Color.White.copy(alpha = 0.07f), Offset(0f, h * 0.75f), Offset(w, h * 0.75f), 1f)

        if (beatEnvelope.size >= 2) {
            val beatPath = Path()
            for (i in beatEnvelope.indices) {
                val x = w * i / (beatEnvelope.size - 1)
                val y = h - (beatEnvelope[i].coerceIn(0f, 1f) * (h * 0.85f))
                if (i == 0) beatPath.moveTo(x, y) else beatPath.lineTo(x, y)
            }
            drawPath(
                path = beatPath,
                color = CoralBeat.copy(alpha = 0.85f),
                style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        if (pitchCents.size >= 2) {
            val maxAbsCents = max(15f, pitchCents.maxOf { abs(it) })
            val pitchPath = Path()
            for (i in pitchCents.indices) {
                val x = w * i / (pitchCents.size - 1)
                val norm = (pitchCents[i].coerceIn(-maxAbsCents, maxAbsCents) / maxAbsCents)
                val y = midY - norm * (h * 0.42f)
                if (i == 0) pitchPath.moveTo(x, y) else pitchPath.lineTo(x, y)
            }
            drawPath(
                path = pitchPath,
                color = SageGreen,
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

@Composable
private fun SonogramCanvas(
    frames: List<List<Float>>,
    f0Hz: Double = 0.0,
    f1Hz: Double = 0.0,
    f2Hz: Double = 0.0,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        for (i in 1..3) {
            val gy = h * i / 4f
            drawLine(Color.White.copy(alpha = 0.07f), Offset(0f, gy), Offset(w, gy), 1f)
        }

        if (frames.isNotEmpty()) {
            val timeRows = frames.size
            val freqCols = frames.first().size
            if (freqCols > 0) {
                val cellW = w / freqCols.toFloat()
                val cellH = h / timeRows.toFloat()

                for (t in 0 until timeRows) {
                    val frameData = frames[timeRows - 1 - t]
                    val y = t * cellH
                    for (f in 0 until frameData.size) {
                        val v = frameData[f].coerceIn(0f, 1f)
                        if (v > 0.08f) {
                            val color = when {
                                v > 0.78f -> Color(0xFFFFF59D)
                                v > 0.55f -> Color(0xFFFFB300)
                                v > 0.32f -> Color(0xFFD84315)
                                else -> Color(0xFF1E88E5).copy(alpha = v * 1.8f)
                            }
                            val x = f * cellW
                            drawRect(
                                color = color,
                                topLeft = Offset(x, y),
                                size = Size(cellW + 0.5f, cellH + 0.5f)
                            )
                        }
                    }
                }
            }
        }

        val logMin = ln(30.0)
        val logMax = ln(6500.0)
        val markers = listOf(
            f0Hz to WarmAmber,
            f1Hz to TealCyan,
            f2Hz to SageGreen
        )
        for ((freq, col) in markers) {
            if (freq in 30.0..6500.0) {
                val normX = ((ln(freq) - logMin) / (logMax - logMin)).toFloat().coerceIn(0f, 1f)
                val x = normX * w
                drawLine(col.copy(alpha = 0.45f), Offset(x, 0f), Offset(x, h), 1.dp.toPx())
            }
        }
    }
}

private data class CombinedCardPalette(
    val borderColor: Color,
    val badgeColor: Color,
    val badgeTextColor: Color,
    val titleAccentColor: Color
)

private fun combinedEvaluationPalette(score: Int): CombinedCardPalette = when {
    score >= 88 -> CombinedCardPalette(
        borderColor = BronzeGold,
        badgeColor = BronzeGold,
        badgeTextColor = Color(0xFF1A1405),
        titleAccentColor = WarmAmber
    )
    score >= 76 -> CombinedCardPalette(
        borderColor = SageGreen,
        badgeColor = SageGreen,
        badgeTextColor = Color(0xFF0B1F11),
        titleAccentColor = SageGreen
    )
    score >= 64 -> CombinedCardPalette(
        borderColor = TealCyan,
        badgeColor = TealCyan,
        badgeTextColor = Color(0xFF071D22),
        titleAccentColor = TealCyan
    )
    score >= 50 -> CombinedCardPalette(
        borderColor = WarmAmber,
        badgeColor = WarmAmber,
        badgeTextColor = Color(0xFF1F1604),
        titleAccentColor = WarmAmber
    )
    else -> CombinedCardPalette(
        borderColor = CoralBeat,
        badgeColor = CoralBeat,
        badgeTextColor = Color(0xFF230C06),
        titleAccentColor = CoralBeat
    )
}

@Composable
fun AcousticReportScreen(
    analysis: AcousticAnalysisResult,
    qualityReport: QualityReport,
    strictness: EvaluationStrictness,
    onStrictnessChange: (EvaluationStrictness) -> Unit,
    percussionResult: Pair<AcousticAnalysisResult, QualityReport>?,
    rimmingResult: Pair<AcousticAnalysisResult, QualityReport>?,
    combinedEvaluation: CombinedModeEvaluation?,
    oscilloscopeCycles: Int,
    onCyclesChange: (Int) -> Unit,
    onSelectModeReport: (ExcitationMode) -> Unit,
    selectedCertificateTemplate: CertificateTemplate = CertificateTemplate.TECHNICAL_CLASSIC,
    onCertificateTemplateChange: (CertificateTemplate) -> Unit = {},
    onExportPdfClick: () -> Unit,
    onArchiveBowlClick: () -> Unit = {},
    selectedBowl: SingingBowlEntity? = null,
    onRenameBowl: (SingingBowlEntity, String) -> Unit = { _, _ -> },
    onEditBowl: (SingingBowlEntity) -> Unit = {},
    activePlayingWavPath: String? = null,
    onTogglePlayWav: (String?) -> Unit = {}
) {
    var showRenameDialog by remember { mutableStateOf(false) }
    var editedBowlName by remember(selectedBowl?.id, selectedBowl?.name) {
        mutableStateOf(selectedBowl?.name ?: "")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        selectedBowl?.let { bowl ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ObsidianCardBg,
                border = BorderStroke(1.2.dp, BronzeGold.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "CAMPANA IN ARCHIVIO  •  " + bowl.catalogCode,
                            style = MaterialTheme.typography.labelSmall,
                            color = BronzeGold,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = bowl.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = bowl.bowlTypology.label + " (" + bowl.ageCategory.label + ")  •  Ø " +
                                String.format(Locale.US, "%.0f", bowl.diameterMm) + " mm",
                            style = MaterialTheme.typography.bodySmall,
                            color = LabelMuted
                        )
                    }
                    IconButton(
                        onClick = { onEditBowl(bowl) }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Modifica nome campana",
                            tint = WarmAmber
                        )
                    }
                }
            }
        }
        LuxCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Livello di Accuratezza Valutazione",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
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
        }

        FinalExecutiveSummaryCard(
            analysis = analysis,
            qualityReport = qualityReport,
            percussionResult = percussionResult,
            rimmingResult = rimmingResult,
            combinedEvaluation = combinedEvaluation
        )



        // Selettore modello certificato PDF + azioni rapide
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CertificateTemplate.entries.forEach { tpl ->
                    FilterChip(
                        selected = selectedCertificateTemplate == tpl,
                        onClick = { onCertificateTemplateChange(tpl) },
                        label = {
                            Text(
                                text = tpl.shortLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selectedCertificateTemplate == tpl) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        if (selectedBowl != null) {
                            onEditBowl(selectedBowl)
                        } else {
                            onArchiveBowlClick()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BronzeGold,
                        contentColor = Color(0xFF1A1405)
                    ),
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(
                        imageVector = if (selectedBowl != null) Icons.Default.Edit else Icons.Default.Archive,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (selectedBowl != null) "Modifica Scheda" else "Archivia",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                OutlinedButton(
                    onClick = onExportPdfClick,
                    modifier = Modifier.weight(1f).height(46.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Certificato PDF", fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                }
            }
        }

        val percWav = percussionResult?.first?.wavFilePath
            ?: selectedBowl?.percussionWavPath
            ?: analysis.takeIf { it.detectedExcitationMode == ExcitationMode.PERCUSSION }?.wavFilePath
        val rimWav = rimmingResult?.first?.wavFilePath
            ?: selectedBowl?.rimmingWavPath
            ?: analysis.takeIf { it.detectedExcitationMode == ExcitationMode.RIMMING }?.wavFilePath
        val hasPercWav = !percWav.isNullOrBlank() && java.io.File(percWav).exists()
        val hasRimWav = !rimWav.isNullOrBlank() && java.io.File(rimWav).exists()

        if (hasPercWav || hasRimWav) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ObsidianCardBg,
                border = BorderStroke(1.dp, BronzeGold.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "RIASCOLTO AUDIO A / B (WAV LOSSLESS)",
                        style = MaterialTheme.typography.labelSmall,
                        color = BronzeGold,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (hasPercWav) {
                            val isPlayingA = activePlayingWavPath == percWav
                            OutlinedButton(
                                onClick = { onTogglePlayWav(percWav) },
                                border = BorderStroke(1.dp, if (isPlayingA) WarmAmber else BronzeGold.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = if (isPlayingA) BronzeGold.copy(alpha = 0.22f) else Color.Transparent,
                                    contentColor = WarmAmber
                                ),
                                modifier = Modifier.weight(1f).height(40.dp),
                                shape = RoundedCornerShape(9.dp)
                            ) {
                                Icon(
                                    imageVector = if (isPlayingA) Icons.Default.Stop else Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (isPlayingA) "Stop (A)" else "Ascolta A",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        if (hasRimWav) {
                            val isPlayingB = activePlayingWavPath == rimWav
                            OutlinedButton(
                                onClick = { onTogglePlayWav(rimWav) },
                                border = BorderStroke(1.dp, if (isPlayingB) TealCyan else TealCyan.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = if (isPlayingB) TealCyan.copy(alpha = 0.20f) else Color.Transparent,
                                    contentColor = TealCyan
                                ),
                                modifier = Modifier.weight(1f).height(40.dp),
                                shape = RoundedCornerShape(9.dp)
                            ) {
                                Icon(
                                    imageVector = if (isPlayingB) Icons.Default.Stop else Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (isPlayingB) "Stop (B)" else "Ascolta B",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }

        combinedEvaluation?.let { comb ->
            val palette = combinedEvaluationPalette(comb.combinedScore)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ObsidianCardBg,
                border = BorderStroke(1.5.dp, palette.borderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Surface(shape = RoundedCornerShape(12.dp), color = palette.badgeColor) {
                            Text(
                                text = comb.combinedScore.toString() + "/100",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = palette.badgeTextColor,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "VALUTAZIONE COMBINATA (A+B)",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.titleAccentColor,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = comb.overallTier,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Percussione: " + comb.percussionScore + "/100  •  Sfregamento: " + comb.rimmingScore + "/100",
                                style = MaterialTheme.typography.bodySmall,
                                color = LabelMuted
                            )
                        }
                    }
                    Text(
                        text = comb.combinedTechnicalVerdict,
                        style = MaterialTheme.typography.bodyMedium,
                        color = LabelBright
                    )
                    comb.mergedAspects.forEach { asp ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = ObsidianInnerBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = asp.aspectName,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = asp.score.toString() + "/100",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.titleAccentColor
                                    )
                                }
                                Text(
                                    text = asp.technicalComment,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = LabelMuted
                                )
                            }
                        }
                    }
                }
            }
        }

        if (percussionResult != null && rimmingResult != null) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = analysis.detectedExcitationMode == ExcitationMode.PERCUSSION,
                    onClick = { onSelectModeReport(ExcitationMode.PERCUSSION) },
                    label = { Text("A) Percussione (" + percussionResult.second.totalScore + "/100)") },
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = analysis.detectedExcitationMode == ExcitationMode.RIMMING,
                    onClick = { onSelectModeReport(ExcitationMode.RIMMING) },
                    label = { Text("B) Sfregamento (" + rimmingResult.second.totalScore + "/100)") },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (qualityReport.aspectEvaluations.isNotEmpty()) {
            LuxCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Valutazione Diversificata per Singolo Parametro", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    HorizontalDivider()
                    qualityReport.aspectEvaluations.forEach { aspect ->
                        AspectScoreItem(aspect)
                    }
                }
            }
        }

        BioacousticEvaluationCard(
            analysis = analysis,
            qualityReport = qualityReport,
            combinedEvaluation = combinedEvaluation,
            selectedBowl = selectedBowl
        )

        val reportPeakDb = remember(analysis) {
            analysis.optimalSnapshot.decayCurveDb.maxOrNull()?.let { relDb ->
                (74.0 + (relDb + 12.0)).coerceIn(30.0, 100.0)
            } ?: (42.0 + (analysis.harmonicToNoiseRatioDb * 1.15)).coerceIn(30.0, 100.0)
        }
        val reportPeakScore = remember(analysis, qualityReport) {
            (QualityScorer.computeSoundPowerOutOfTen(analysis, qualityReport.strictnessLevel) * 10.0)
                .toFloat()
                .coerceIn(0f, 100f)
        }
        PowerSpeedometerCard(
            currentPowerScore = reportPeakScore,
            peakPowerScore = reportPeakScore,
            isLive = false,
            liveDbText = "HNR: ${String.format(Locale.US, "%.1f", analysis.harmonicToNoiseRatioDb)} dB  •  ${String.format(Locale.US, "%.1f", reportPeakDb)} dB RMS"
        )

        val is432Closer = abs(analysis.centsDeviation432) <= abs(analysis.centsDeviation440)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TuningComparisonCard(
                title = "Diapason 432 Hz",
                note = analysis.noteName432,
                cents = analysis.centsDeviation432,
                isCloser = is432Closer,
                isSelected = analysis.preferredReference == TuningReference.HZ_432,
                modifier = Modifier.weight(1f)
            )
            TuningComparisonCard(
                title = "Standard 440 Hz",
                note = analysis.noteName440,
                cents = analysis.centsDeviation440,
                isCloser = !is432Closer,
                isSelected = analysis.preferredReference == TuningReference.HZ_440,
                modifier = Modifier.weight(1f)
            )
        }

        LuxCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Misure Strumentali Analitiche", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                HorizontalDivider()
                MetricRow("Frequenza Base (Hum F0)", String.format(Locale.US, "%.2f", analysis.fundamentalHz) + " Hz")
                if (analysis.secondaryHz > 0.0) {
                    val f1f0Ratio = if (analysis.fundamentalHz > 0.0) analysis.secondaryHz / analysis.fundamentalHz else 0.0
                    MetricRow("Frequenza Secondaria (Prime F1)", String.format(Locale.US, "%.2f", analysis.secondaryHz) + " Hz")
                    if (f1f0Ratio > 0.0) {
                        MetricRow("Rapporto Modale (F1 / F0)", String.format(Locale.US, "%.2f", f1f0Ratio) + "x")
                    }
                }
                if (analysis.tertiaryHz > 0.0) {
                    MetricRow("Terza Frequenza (Tierce F2)", String.format(Locale.US, "%.2f", analysis.tertiaryHz) + " Hz")
                }
                MetricRow("Stabilità Intonativa", "±" + String.format(Locale.US, "%.1f", analysis.fundamentalStabilityCents) + " cents")
                MetricRow("Indice Profondità Sonora", analysis.soundDepthIndex.toInt().toString() + "/100")
                MetricRow("Consonanza Modale", analysis.modalConsonanceIndex.toInt().toString() + "/100")
                MetricRow("Durata ISO T20 / RT60", String.format(Locale.US, "%.1f", analysis.sustainT20Sec) + " s / " + String.format(Locale.US, "%.1f", analysis.sustainRt60Sec) + " s")
                MetricRow("Schroeder EDT / Sustain Selettivo", String.format(Locale.US, "%.1f", analysis.schroederEdtSec) + " s / " + String.format(Locale.US, "%.2f", analysis.selectiveSustainRatio) + "x")
                MetricRow("Battimento (Wha-Wha)", String.format(Locale.US, "%.2f", analysis.beatFrequencyHz) + " Hz (" + String.format(Locale.US, "%.0f", analysis.beatModulationDepthPercent) + "%)")
                MetricRow("Harmonic-to-Noise (HNR)", String.format(Locale.US, "%.1f", analysis.harmonicToNoiseRatioDb) + " dB")
            }
        }

        SpectralEnergyDistributionCard(bandBalance = analysis.bandBalance)

        if (analysis.partials.isNotEmpty()) {
            val use432 = abs(analysis.centsDeviation432) <= abs(analysis.centsDeviation440)
            ModalsBreakdownCard(
                partials = analysis.partials,
                modalConsonanceIndex = analysis.modalConsonanceIndex,
                use432Hz = use432
            )
        }

        Text("Istantanea Finale del Punto Ottimale", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        RealTimeChartsDashboard(
            telemetry = analysis.optimalSnapshot,
            isFrozen = true,
            analysisForComments = analysis,
            oscilloscopeCycles = oscilloscopeCycles,
            onCyclesChange = onCyclesChange
        )

        LuxCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Commento Tecnico Professionale", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(qualityReport.fullDiagnosisItalian, style = MaterialTheme.typography.bodyMedium)
            }
        }



        Spacer(Modifier.height(24.dp))
    }

    if (showRenameDialog && selectedBowl != null) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Modifica Nome Campana", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = editedBowlName,
                    onValueChange = { editedBowlName = it },
                    label = { Text("Denominazione / Nome Campana") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (editedBowlName.isNotBlank()) {
                            onRenameBowl(selectedBowl, editedBowlName.trim())
                            showRenameDialog = false
                        }
                    },
                    enabled = editedBowlName.isNotBlank()
                ) {
                    Text("Salva Nome")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Annulla")
                }
            }
        )
    }
}

@Composable
fun BioacousticEvaluationCard(
    analysis: AcousticAnalysisResult,
    qualityReport: QualityReport,
    combinedEvaluation: CombinedModeEvaluation?,
    selectedBowl: SingingBowlEntity?
) {
    val bio = remember(analysis, qualityReport, selectedBowl) {
        val existing = qualityReport.bioacousticProfile
        val isPlaceholder = existing.timbreWarmthScore < 0 ||
            existing.somaticVibrationScore < 0 ||
            existing.soundPenetrationScore < 0
        if (!isPlaceholder) {
            existing
        } else {
            QualityScorer.computeBioacousticProfile(
                acoustic = analysis,
                diameterMm = selectedBowl?.diameterMm ?: 210.0,
                weightGrams = selectedBowl?.weightGrams ?: 1100.0,
                totalScore = combinedEvaluation?.combinedScore ?: qualityReport.totalScore,
                tier = combinedEvaluation?.overallTier ?: qualityReport.qualityTier
            )
        }
    }

    val globalScore = combinedEvaluation?.combinedScore ?: qualityReport.totalScore
    val tierShort = when {
        globalScore >= 88 -> "LIVELLO MASTER"
        globalScore >= 76 -> "PROFESSIONALE"
        globalScore >= 64 -> "TERAPEUTICO"
        globalScore >= 50 -> "STANDARD"
        else -> "BASE"
    }
    val activeNote = AudioAnalyzerEngine.formatFrequencyAsNote(
        freqHz = analysis.fundamentalHz,
        tuning = analysis.preferredReference,
        includeCents = false
    )
    val warmBandPct = (analysis.bandBalance.subWarmthPercent + analysis.bandBalance.bodyMidPercent)
        .coerceIn(0.0, 100.0)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF0B1118),
        border = BorderStroke(1.5.dp, BronzeGold.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "VALUTAZIONE BIOACUSTICA & TIMBRICA",
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )

            // Riquadro intestazione esemplare + punteggio globale
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ObsidianCardBg,
                border = BorderStroke(1.dp, BronzeGold.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = if (selectedBowl != null) {
                                "${selectedBowl.name} (${selectedBowl.ageCategory.label}) • Ø ${String.format(Locale.US, "%.1f", selectedBowl.diameterMm / 10.0)} cm • ${String.format(Locale.US, "%.0f", selectedBowl.weightGrams)}g"
                            } else {
                                "Campana in Analisi (${analysis.detectedExcitationMode.label})"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "F0: ${String.format(Locale.US, "%.1f", analysis.fundamentalHz)} Hz ($activeNote)",
                            style = MaterialTheme.typography.bodySmall,
                            color = LabelMuted
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BronzeGold.copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, BronzeGold)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "$globalScore / 100",
                                style = MaterialTheme.typography.titleMedium,
                                color = WarmAmber,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = tierShort,
                                style = MaterialTheme.typography.labelSmall,
                                color = WarmAmber,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Qualità Certificata",
                                style = MaterialTheme.typography.labelSmall,
                                color = LabelBright
                            )
                        }
                    }
                }
            }

            // 1. TEMPERATURA TIMBRICA: CALDO VS. FREDDO
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ObsidianCardBg,
                border = BorderStroke(1.dp, Color(0xFF283542)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "1. TEMPERATURA TIMBRICA\nFREDDO VS. CALDO",
                        style = MaterialTheme.typography.labelLarge,
                        color = WarmAmber,
                        fontWeight = FontWeight.Bold
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = BronzeGold.copy(alpha = 0.22f),
                            border = BorderStroke(1.dp, BronzeGold)
                        ) {
                            Text(
                                text = "${bio.timbreWarmthScore}/100 • ${bio.warmthCategory.uppercase(Locale.ITALY)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = WarmAmber,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Barra gradiente termica con cursore
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                    ) {
                        val barH = 11.dp.toPx()
                        val barTop = (size.height - barH) / 2f
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xFF3A86BC),
                                    Color(0xFF66B2A8),
                                    Color(0xFFD8D4B6),
                                    Color(0xFFE5A93B),
                                    Color(0xFFD98618)
                                )
                            ),
                            topLeft = Offset(0f, barTop),
                            size = Size(size.width, barH),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(barH / 2f, barH / 2f)
                        )
                        val norm = (bio.timbreWarmthScore.coerceIn(0, 100) / 100f)
                        val cx = (norm * size.width).coerceIn(9.dp.toPx(), size.width - 9.dp.toPx())
                        val cy = size.height / 2f
                        drawCircle(
                            color = WarmAmber.copy(alpha = 0.35f),
                            radius = 10.dp.toPx(),
                            center = Offset(cx, cy)
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 6.5.dp.toPx(),
                            center = Offset(cx, cy)
                        )
                        drawCircle(
                            color = Color(0xFFD98618),
                            radius = 3.5.dp.toPx(),
                            center = Offset(cx, cy)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Freddo metallico", style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, color = TealCyan, maxLines = 1, softWrap = false)
                        Text("-", style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, color = LabelMuted)
                        Text("Equilibrato", style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, color = LabelMuted, maxLines = 1, softWrap = false)
                        Text("-", style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, color = LabelMuted)
                        Text("Caldo vellutato", style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, color = WarmAmber, maxLines = 1, softWrap = false)
                    }

                    // 4 indicatori chiave (2x2 griglia compatta)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ThermalMiniStatChip(
                            label = "Corpo Grave (35-800 Hz)",
                            value = "${String.format(Locale.US, "%.1f", warmBandPct)}%",
                            tint = WarmAmber,
                            modifier = Modifier.weight(1f)
                        )
                        ThermalMiniStatChip(
                            label = "Consonanza Modale",
                            value = "${analysis.modalConsonanceIndex.toInt()}/100",
                            tint = WarmAmber,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ThermalMiniStatChip(
                            label = "Sustain Selettivo",
                            value = "${String.format(Locale.US, "%.2f", analysis.selectiveSustainRatio)}x",
                            tint = WarmAmber,
                            modifier = Modifier.weight(1f)
                        )
                        ThermalMiniStatChip(
                            label = "Centroide Spettrale",
                            value = "${String.format(Locale.US, "%.0f", analysis.spectralCentroidHz)} Hz",
                            tint = TealCyan,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ObsidianInnerBg,
                        border = BorderStroke(1.dp, BronzeGold.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = bio.warmthDescription,
                            style = MaterialTheme.typography.bodySmall,
                            color = LabelBright,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }

            // 2. VIBRAZIONE SOMATICA & 3. PENETRAZIONE DEL SUONO
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Card 2: Vibrazione Somatica
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ObsidianCardBg,
                    border = BorderStroke(1.dp, BronzeGold.copy(alpha = 0.45f)),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "2. VIBRAZIONE SOMATICA",
                            style = MaterialTheme.typography.labelMedium,
                            color = WarmAmber,
                            fontWeight = FontWeight.Bold
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Trasmissione Fisica al Corpo",
                                style = MaterialTheme.typography.labelSmall,
                                color = LabelMuted
                            )
                            Spacer(Modifier.height(6.dp))
                            Box(
                                modifier = Modifier.size(86.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val cx = size.width / 2f
                                    val cy = size.height / 2f
                                    val activeRings = when {
                                        bio.somaticVibrationScore >= 82 -> 3
                                        bio.somaticVibrationScore >= 60 -> 2
                                        else -> 1
                                    }
                                    for (ring in 1..3) {
                                        val r = size.minDimension * (0.33f + ring * 0.055f)
                                        drawArc(
                                            color = if (ring <= activeRings) WarmAmber.copy(alpha = 0.7f - ring * 0.14f) else Color.White.copy(alpha = 0.10f),
                                            startAngle = -52f,
                                            sweepAngle = 104f,
                                            useCenter = false,
                                            topLeft = Offset(cx - r, cy - r),
                                            size = Size(r * 2f, r * 2f),
                                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                                        )
                                        drawArc(
                                            color = if (ring <= activeRings) WarmAmber.copy(alpha = 0.7f - ring * 0.14f) else Color.White.copy(alpha = 0.10f),
                                            startAngle = 128f,
                                            sweepAngle = 104f,
                                            useCenter = false,
                                            topLeft = Offset(cx - r, cy - r),
                                            size = Size(r * 2f, r * 2f),
                                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                                        )
                                    }
                                    val innerR = size.minDimension * 0.30f
                                    drawCircle(
                                        color = Color(0xFF282212),
                                        radius = innerR,
                                        center = Offset(cx, cy)
                                    )
                                    drawCircle(
                                        color = BronzeGold,
                                        radius = innerR,
                                        center = Offset(cx, cy),
                                        style = Stroke(width = 1.6.dp.toPx())
                                    )
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "${bio.somaticVibrationScore}",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = WarmAmber,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        text = bio.vibrationTier.uppercase(Locale.ITALY),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        BioCheckBullet("Hum: ${String.format(Locale.US, "%.1f", analysis.fundamentalHz)} Hz", SageGreen)
                        BioCheckBullet(
                            "Wha-Wha: ${String.format(Locale.US, "%.1f", analysis.beatFrequencyHz)} Hz (${String.format(Locale.US, "%.0f", analysis.beatModulationDepthPercent)}%)",
                            SageGreen
                        )
                        BioCheckBullet(
                            "Massa: ${selectedBowl?.let { String.format(Locale.US, "%.2f kg", it.weightGrams / 1000.0) } ?: "Standard"}",
                            SageGreen
                        )
                        BioCheckBullet("Tissutale: ${bio.tissueResonanceScore}/100", SageGreen)

                        Text(
                            text = bio.vibrationDescription,
                            style = MaterialTheme.typography.bodySmall,
                            color = LabelBright
                        )
                    }
                }

                // Card 3: Penetrazione del Suono
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ObsidianCardBg,
                    border = BorderStroke(1.dp, TealCyan.copy(alpha = 0.45f)),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "3. PENETRAZIONE SUONO",
                            style = MaterialTheme.typography.labelMedium,
                            color = WarmAmber,
                            fontWeight = FontWeight.Bold
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Proiezione & Conduzione",
                                style = MaterialTheme.typography.labelSmall,
                                color = LabelMuted
                            )
                            Spacer(Modifier.height(6.dp))
                            Box(
                                modifier = Modifier.size(86.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val cx = size.width * 0.42f
                                    val cy = size.height / 2f
                                    val activeWaves = when {
                                        bio.soundPenetrationScore >= 82 -> 3
                                        bio.soundPenetrationScore >= 60 -> 2
                                        else -> 1
                                    }
                                    val innerR = size.minDimension * 0.30f
                                    drawCircle(
                                        color = Color(0xFF102830),
                                        radius = innerR,
                                        center = Offset(cx, cy)
                                    )
                                    drawCircle(
                                        color = TealCyan,
                                        radius = innerR,
                                        center = Offset(cx, cy),
                                        style = Stroke(width = 1.6.dp.toPx())
                                    )
                                    for (w in 1..3) {
                                        val r = innerR + w * 6.dp.toPx()
                                        drawArc(
                                            color = if (w <= activeWaves) TealCyan.copy(alpha = 0.85f - w * 0.18f) else Color.White.copy(alpha = 0.10f),
                                            startAngle = -44f,
                                            sweepAngle = 88f,
                                            useCenter = false,
                                            topLeft = Offset(cx - r, cy - r),
                                            size = Size(r * 2f, r * 2f),
                                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                                        )
                                    }
                                }
                                Column(
                                    modifier = Modifier.padding(end = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "${bio.soundPenetrationScore}",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = TealCyan,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        text = bio.penetrationTier.uppercase(Locale.ITALY),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        BioCheckBullet("Focalizz.: ${bio.modalFocusScore}/100", TealCyan)
                        BioCheckBullet("HNR: ${String.format(Locale.US, "%.1f", analysis.harmonicToNoiseRatioDb)} dB", TealCyan)
                        BioCheckBullet("Sustain T20: ${String.format(Locale.US, "%.1f", analysis.sustainT20Sec)} s", TealCyan)
                        BioCheckBullet("Conduzione: ${bio.boneConductionScore}/100", TealCyan)

                        Text(
                            text = bio.penetrationDescription,
                            style = MaterialTheme.typography.bodySmall,
                            color = LabelBright
                        )
                    }
                }
            }

            // SINTESI TERAPEUTICA & BIOACUSTICA
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ObsidianCardBg,
                border = BorderStroke(1.dp, BronzeGold.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "SINTESI TERAPEUTICA & BIOACUSTICA",
                        style = MaterialTheme.typography.labelLarge,
                        color = WarmAmber,
                        fontWeight = FontWeight.Bold
                    )
                    if (bio.therapeuticTags.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            bio.therapeuticTags.take(2).forEach { tag ->
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = BronzeGold.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, BronzeGold.copy(alpha = 0.45f)),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = tag,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = WarmAmber,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                        if (bio.therapeuticTags.size > 2) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                bio.therapeuticTags.drop(2).take(2).forEach { tag ->
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = BronzeGold.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, BronzeGold.copy(alpha = 0.45f)),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            text = tag,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = WarmAmber,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Text(
                        text = bio.recommendedUse,
                        style = MaterialTheme.typography.bodySmall,
                        color = LabelBright
                    )
                }
            }
        }
    }
}

@Composable
private fun ThermalMiniStatChip(
    label: String,
    value: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = ObsidianInnerBg,
        border = BorderStroke(1.dp, Color(0xFF283542)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = LabelMuted,
                maxLines = 1
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                color = tint,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun BioCheckBullet(text: String, checkTint: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = "✓",
            style = MaterialTheme.typography.labelSmall,
            color = checkTint,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = LabelBright,
            maxLines = 1
        )
    }
}

@Composable
fun FinalExecutiveSummaryCard(
    analysis: AcousticAnalysisResult,
    qualityReport: QualityReport,
    percussionResult: Pair<AcousticAnalysisResult, QualityReport>?,
    rimmingResult: Pair<AcousticAnalysisResult, QualityReport>?,
    combinedEvaluation: CombinedModeEvaluation?
) {
    val globalScore = combinedEvaluation?.combinedScore ?: qualityReport.totalScore
    val tierLabel = combinedEvaluation?.overallTier ?: qualityReport.qualityTier
    val percScore = percussionResult?.second?.totalScore
    val rimScore = rimmingResult?.second?.totalScore

    val baseNote = AudioAnalyzerEngine.formatFrequencyAsNote(
        freqHz = analysis.fundamentalHz,
        tuning = analysis.preferredReference,
        includeCents = true
    )
    val secNote = if (analysis.secondaryHz > 0.0) {
        AudioAnalyzerEngine.formatFrequencyAsNote(
            freqHz = analysis.secondaryHz,
            tuning = analysis.preferredReference,
            includeCents = true
        )
    } else {
        null
    }

    val scoreStabilita = (qualityReport.pitchStabilityScore / 10.0).coerceIn(0.0, 10.0)
    val scoreDurata = (qualityReport.sustainBalanceScore / 10.0).coerceIn(0.0, 10.0)
    val scoreArmonici = (((qualityReport.modalRichnessScore * 0.55) + (analysis.modalConsonanceIndex * 0.45)) / 10.0)
        .coerceIn(0.0, 10.0)
    val scoreProfondita = (analysis.soundDepthIndex / 10.0).coerceIn(0.0, 10.0)
    val scorePotenza = QualityScorer.computeSoundPowerOutOfTen(
        acoustic = analysis,
        strictness = qualityReport.strictnessLevel
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianCardBg,
        border = BorderStroke(1.5.dp, BronzeGold),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SCHEDA SINTETICA RISULTATI (" + qualityReport.strictnessLevel.shortLabel.uppercase() + ")",
                        style = MaterialTheme.typography.labelSmall,
                        color = BronzeGold,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = tierLabel,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Riferimento: " + analysis.preferredReference.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = LabelMuted
                    )
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BronzeGold
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = globalScore.toString() + "/100",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF1A1405)
                        )
                        Text(
                            text = "GLOBALE",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1A1405)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ObsidianInnerBg,
                    border = BorderStroke(1.dp, Color(0xFF2C3A47)),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "PERCUSSIONE (A)",
                            style = MaterialTheme.typography.labelSmall,
                            color = LabelMuted,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (percScore != null) percScore.toString() + " / 100" else "Non rilevata",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (percScore != null) WarmAmber else Color.Gray,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ObsidianInnerBg,
                    border = BorderStroke(1.dp, Color(0xFF2C3A47)),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "SFREGAMENTO (B)",
                            style = MaterialTheme.typography.labelSmall,
                            color = LabelMuted,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (rimScore != null) rimScore.toString() + " / 100" else "Non rilevato",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (rimScore != null) TealCyan else Color.Gray,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ObsidianInnerBg,
                    border = BorderStroke(1.dp, BronzeGold.copy(alpha = 0.35f)),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "FREQUENZA BASE (F0)",
                            style = MaterialTheme.typography.labelSmall,
                            color = WarmAmber,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = String.format(Locale.US, "%.2f", analysis.fundamentalHz) + " Hz",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Nota: " + baseNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFCFD8DC)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ObsidianInnerBg,
                    border = BorderStroke(1.dp, TealCyan.copy(alpha = 0.35f)),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "ARMONICO (F1)",
                            style = MaterialTheme.typography.labelSmall,
                            color = TealCyan,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (analysis.secondaryHz > 0.0) {
                                String.format(Locale.US, "%.2f", analysis.secondaryHz) + " Hz"
                            } else {
                                "--"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (secNote != null) "Nota: " + secNote else "Sovratono Prime",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFCFD8DC)
                        )
                    }
                }
            }

            HorizontalDivider(color = BronzeGold.copy(alpha = 0.25f))

            Text(
                text = "VALUTAZIONE CARATTERISTICHE PRINCIPALI (0 – 10)",
                style = MaterialTheme.typography.labelSmall,
                color = BronzeGold,
                fontWeight = FontWeight.Bold
            )

            SummaryTenScaleRow("Stabilità", scoreStabilita, SageGreen)
            SummaryTenScaleRow("Durata / Sustain", scoreDurata, WarmAmber)
            SummaryTenScaleRow("Armonici", scoreArmonici, TealCyan)
            SummaryTenScaleRow("Profondità", scoreProfondita, Color(0xFF90CAF9))
            SummaryTenScaleRow("Potenza del suono", scorePotenza, CoralBeat)
        }
    }
}

@Composable
private fun SummaryTenScaleRow(label: String, scoreOutOfTen: Double, barColor: Color) {
    val clamped = scoreOutOfTen.coerceIn(0.0, 10.0)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = String.format(Locale.US, "%.1f", clamped) + " / 10",
                style = MaterialTheme.typography.labelLarge,
                color = barColor,
                fontWeight = FontWeight.Bold
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFF1E2936))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth((clamped / 10.0).toFloat())
                    .fillMaxHeight()
                    .background(barColor)
            )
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
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = ObsidianCardBg,
            border = BorderStroke(1.dp, BronzeGold.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "MANUALE DI INTERPRETAZIONE ACUSTICA",
                    style = MaterialTheme.typography.labelSmall,
                    color = BronzeGold,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Parametri, Metodo di Valutazione e Guida",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Progettato e realizzato da Roberto Grasso",
                    style = MaterialTheme.typography.titleSmall,
                    color = WarmAmber,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Protocollo strumentale per l'analisi spettrale, modale e organologica delle campane tibetane e la formazione del giudizio complessivo certificato.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFCFD8DC)
                )
            }
        }

        GuideSectionCard(
            title = "1. Metodo di Analisi Strumentale e Tecniche DSP",
            items = listOf(
                "Acquisizione Audio Non Compressa (44.1 kHz PCM)" to "Il segnale microfonico viene acquisito in formato lineare a 16-bit / 44.100 Hz (preferendo il percorso hardware UNPROCESSED per evitare filtri vocali automatici) e salvato in WAV lossless per consentire rianalisi ripetibili nel tempo.",
                "Analisi Spettrale FFT ad Alta Risoluzione" to "Durante il test viene eseguita una FFT da 16.384 campioni (15 aggiornamenti al secondo) con finestra di Hann; a fine rilevazione il motore elabora una FFT offline da 65.536 campioni (risoluzione ~0,67 Hz) con interpolazione parabolica logaritmica per determinare le frequenze con precisione sub-Hertz.",
                "Integrazione Energetica ISO 3382 (Curva di Schroeder)" to "Il decadimento viene calcolato integrando all'indietro l'energia acustica depurata dal rumore ambientale calibrato. La regressione lineare tra -5 dB e -25 dB determina il tempo T20 e l'estrapolazione RT60, mentre tra -0,5 dB e -10,5 dB si ricava l'Early Decay Time (EDT).",
                "Isolamento Armonico su Banda ±2 Bin (HNR)" to "Per misurare con precisione il rapporto Segnale/Rumore (HNR) senza penalizzare il naturale battimento binaurale (Wha-Wha), l'energia utile viene integrata su una finestra di ±2 bin attorno a ciascun picco modale rilevato."
            )
        )

        GuideSectionCard(
            title = "2. I Tre Livelli di Accuratezza della Valutazione",
            items = listOf(
                "1. Normale (Rilevazioni brevi: 15–30 s)" to "Livello operativo rapido con margini di tolleranza calibrati per compensare sessioni brevi o ambienti non acusticamente trattati (target stabilità ±3,5 cents, decadimento di riferimento 1,15 dB/s).",
                "2. Pro (Standard certificato: 30–45 s)" to "Taratura di riferimento allineata alla media delle campane professionali da suono e terapia (target stabilità ±2,0 cents, decadimento 0,85 dB/s, T20 di riferimento 20 s).",
                "3. Rigorosa (60 s o Manuale fino al silenzio)" to "Livello analitico estremo senza margini di tolleranza, pensato per ascoltare l'intera durata della vibrazione fino all'estinzione naturale (target stabilità ±1,0 cent, decadimento 0,62 dB/s, T20 di riferimento 28 s)."
            )
        )

        GuideSectionCard(
            title = "3. Le Cinque Sezioni Principali della Valutazione (Scala 0 – 10)",
            items = listOf(
                "1. Stabilità (Stabilità Intonativa)" to "Misura quanto la frequenza fondamentale (F0 / Hum) rimane ferma e centrata nel tempo, senza slittamenti di pitch durante il decadimento (in percussione) o durante il canto continuo (in sfregamento). Viene calcolata tramite una curva continua sullo scarto medio in cents: valori vicini a 10/10 indicano una lega estremamente omogenea e tensioni strutturali perfettamente bilanciate.",
                "2. Durata / Sustain" to "Valuta la capacità della campana di mantenere viva e udibile l'energia sonora nel tempo. Combina la durata complessiva estrapolata RT60 (52%), il tasso di decadimento reale in dB/s misurato su T20 (30%, così da non penalizzare mai le registrazioni lunghe da 60 s o manuali) e il Fattore di Merito Q = 27,3 · F0 · (T20/20) (18%), integrando la linearità iniziale (EDT/RT60) e il Sustain Selettivo.",
                "3. Armonici (Ricchezza Modale e Calore del Suono)" to "Valuta la complessità, la fusione e la gradevolezza musicale della struttura spettrale, combinando la ricchezza dei modi risonanti rilevati (55%) e l'Indice di Consonanza Modale (45%). Confronta i rapporti tra i parziali (F1/F0, F2/F0, ecc.) con gli intervalli armonici naturali della campana penalizzando le asprezze inarmoniche: insieme alla Profondità esprime il calore timbrico tipico delle campane antiche di pregio.",
                "4. Profondità (Radicamento e Peso Sonoro)" to "Misura la presenza di basse frequenze e la capacità di risonanza somatica dello strumento, cioè quanto il suono scende in basso e viene percepito fisicamente dal corpo. Integra la posizione grave della fondamentale F0 sotto i 420 Hz (55%) con la percentuale reale di energia concentrata nella fascia sub-grave 35–180 Hz (45%).",
                "5. Potenza del Suono (Proiezione e Sostegno Acustico)" to "Misura la capacità della campana di proiettare un suono pieno, pulito e autorevole nello spazio, calibrata sulle caratteristiche dei microfoni da smartphone in ambienti reali. Combina il rapporto armonico HNR su banda ±2 bin (48%), la focalizzazione dell'energia nei picchi rispetto al rumore diffuso (Spectral Flatness, 24%) e il sostegno energetico del corpo sonoro nel tempo (T20, 28%)."
            )
        )

        GuideSectionCard(
            title = "4. Formazione del Giudizio Complessivo (0 – 100)",
            items = listOf(
                "Sintesi Ponderata (90% Acustica + 10% Organologia)" to "Il Quality Index globale (0–100) deriva per il 90% dalle misure acustiche strumentali (Durata/Sustain 30–38%, Armonici 18–22%, Stabilità Intonativa 14%, Purezza Timbrica 14%, Potenza del Suono 12%, Battimento naturale Wha-Wha 4–8%) e per il 10% dalle caratteristiche organologiche e manifatturiere (lega, martellatura, spessore del bordo).",
                "Valutazione Combinata (Percussione + Sfregamento)" to "Quando vengono eseguite entrambe le tecniche di attivazione, il motore calcola un giudizio combinato pesando per il 55% la Percussione e per il 45% lo Sfregamento, applicando un correttivo di coerenza intonativa in base allo scarto in cents tra la fondamentale percossa e quella sfregata.",
                "Classi di Qualità Certificata" to "88–100: Strumento Master / Da Concerto • 76–87: Qualità Professionale Superiore • 64–75: Buona Qualità Terapeutica • 50–63: Qualità Media / Standard • < 50: Livello Base / Didattico."
            )
        )

        GuideSectionCard(
            title = "5. Tecniche di Attivazione: Percussione vs. Sfregamento",
            items = listOf(
                "A) Percussione (Colpo con battente)" to "Rivela la risposta impulsiva dello strumento: l'attacco, l'ampiezza dei sovratoni iniziali, la durata della coda (RT60) e la sopravvivenza dell'onda fondamentale grave (Hum). Ideale per il radicamento e la scansione energetica.",
                "B) Sfregamento (Rim / Canto continuo + Rilascio)" to "Eccita in modo sostenuto i modi vibrazionali del bordo per valutare stabilità intonativa e battimento Wha-Wha; se sollevi il batacchio prima dello stop, il motore rileva automaticamente l'istante di rilascio per misurare il decadimento libero T20."
            )
        )

        GuideSectionCard(
            title = "6. Intonazione e Diapason (432 Hz vs. 440 Hz)",
            items = listOf(
                "Diapason 432 Hz (Predefinito)" to "Riferimento naturale privilegiato nelle pratiche meditative e di Sound Healing per la sua morbidezza timbrica e risonanza somatica.",
                "Standard 440 Hz" to "Riferimento internazionale impiegato per l'abbinamento con strumenti acustici occidentali o orchestrali.",
                "Scostamento in Cents (±50c)" to "Un semitono equivale a 100 cents. Uno scarto entro ±10 cents indica un'intonazione molto centrata; scarti maggiori creano interessanti battimenti binaurali se abbinati ad altre campane."
            )
        )

        GuideSectionCard(
            title = "7. Struttura Modale, Purezza Timbrica e Battimento (Wha-Wha)",
            items = listOf(
                "Fondamentale (Hum F0), Prime (F1) e Tierce (F2)" to "F0 è la nota più grave responsabile del radicamento; F1 (tipicamente 2,6x–2,9x nelle campane antiche martellate a mano) e F2 (5,4x–8,9x) definiscono l'aura armonica e la luminosità dello strumento.",
                "Sustain Selettivo & Purezza Timbrica" to "Un Sustain Selettivo superiore a 1,0x indica che gli armonici acuti sfumano lasciando vibrare a lungo il cuore grave della campana. La Purezza Timbrica verifica l'assenza di fruscii, crepe o risonanze parassite.",
                "Wha-Wha Naturale (Battimento)" to "Nasce dalla leggera asimmetria fisica delle campane martellate a mano, che sdoppia una frequenza in due componenti vicine. Un battimento tra 0,5 Hz e 4,5 Hz favorisce il rilassamento (onde Alpha/Theta)."
            )
        )

        GuideSectionCard(
            title = "8. Profilo Bioacustico & Timbrico (Calore, Vibrazione, Penetrazione)",
            items = listOf(
                "Temperatura Timbrica: Caldo vs. Freddo (0 – 100)" to "Misura il carattere timbrico dello strumento integrando l'energia medio-grave (35–800 Hz, 38%), la consonanza modale (26%), il Sustain Selettivo (20%) e il centroide spettrale (16%). Valori oltre 75/100 identificano il timbro caldo e vellutato tipico delle campane antiche di pregio.",
                "Vibrazione Somatica (0 – 100)" to "Stima l'attitudine fisica della campana a trasmettere vibrazioni meccaniche palpabili ai tessuti corporei (recettori di Pacini e Meissner, 40–250 Hz), combinando la posizione grave di F0, l'energia sub-grave, la profondità del battimento Wha-Wha e l'inerzia di massa.",
                "Penetrazione del Suono (0 – 100)" to "Valuta la capacità di proiezione nello spazio e di conduzione ossea a bassa impedenza, integrando HNR, focalizzazione spettrale, persistenza T20 e profondità sonora.",
                "Certificato Bioacustico & Radar (PDF)" to "Oltre ai modelli Tecnico Classico e Pergamena Archivio, è disponibile il terzo modello stampabile Bioacustico & Radar con i tre riquadri dedicati a F0, F1 e Battimento Wha-Wha, profilo bioacustico completo, grafico radar a 5 assi, grafici FFT/Onda/Sustain e opzione foto."
            )
        )

        GuideSectionCard(
            title = "9. Tipologie Tradizionali ed Epoca",
            items = listOf(
                "Jambati & Ultabati" to "Campane di grandi dimensioni, profonde e ricche di basse frequenze, ideali per il lavoro sul corpo e sui centri inferiori.",
                "Thadobati & Rimuna" to "Campane equilibrate e versatili, ottime sia a percussione sia a sfregamento.",
                "Mani, Jhumka & Manipuri" to "Profili più svasati o spessi che privilegiano la chiarezza, la luce armonica e la proiezione nello spazio.",
                "Lingam & Naga" to "Campane rituali con cono centrale o piedistallo, dotate di risonanza estremamente focalizzata.",
                "Antica vs. Nuova" to "Le campane antiche mostrano generalmente una martellatura manuale irregolare, lega a 7 metalli patinata e battimenti complessi; le nuove offrono grande purezza e controllo."
            )
        )

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = ObsidianCardBg,
            border = BorderStroke(1.5.dp, BronzeGold),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Spa, contentDescription = null, tint = WarmAmber, modifier = Modifier.size(20.dp))
                    Text(
                        text = "DEDICA",
                        style = MaterialTheme.typography.labelLarge,
                        color = WarmAmber,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "Al Maestro Thonla Sonam",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Con profonda stima e gratitudine per il suo insegnamento, animato da profonda compassione e da una sincera attenzione verso il benessere dell'essere umano affinché il suono possa diventare non soltanto espressione di armonia, ma anche veicolo di consapevolezza, pace interiore e connessione profonda con sé stessi e con gli altri.",
                    style = MaterialTheme.typography.bodyMedium,
                    fontStyle = FontStyle.Italic,
                    color = LabelBright
                )
                HorizontalDivider(color = BronzeGold.copy(alpha = 0.3f))
                Text(
                    text = "Progettato e realizzato da Roberto Grasso",
                    style = MaterialTheme.typography.labelMedium,
                    color = BronzeGold,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun GuideSectionCard(title: String, items: List<Pair<String, String>>) {
    LuxCard(
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            HorizontalDivider()
            items.forEach { (term, desc) ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("• " + term, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun AspectScoreItem(aspect: AspectEvaluation) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(aspect.aspectName, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(aspect.score.toString() + "/100", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
        Text(aspect.technicalComment, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun SpectralEnergyDistributionCard(bandBalance: SpectralBandBalance) {
    LuxCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Bilanciamento Energetico e Profondità Spettrale", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            HorizontalDivider()
            EnergyBandBar("Profondità / Sub-Radicamento (35–180 Hz)", bandBalance.subWarmthPercent, Color(0xFF5C6BC0))
            EnergyBandBar("Corpo / Fondamentale Media (180–800 Hz)", bandBalance.bodyMidPercent, BronzeGold)
            EnergyBandBar("Brillantezza / Armonici Acuti (>800 Hz)", bandBalance.shimmerHighPercent, Color(0xFF26A69A))
        }
    }
}

@Composable
private fun EnergyBandBar(label: String, percent: Double, barColor: Color) {
    val clamped = percent.coerceIn(0.0, 100.0)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text(String.format(Locale.US, "%.1f", clamped) + "%", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth((clamped / 100.0).toFloat())
                    .fillMaxHeight()
                    .background(barColor)
            )
        }
    }
}

@Composable
private fun ModalsBreakdownCard(
    partials: List<HarmonicPartial>,
    modalConsonanceIndex: Double = 0.0,
    use432Hz: Boolean = true
) {
    val goldColor = Color(0xFFE8C166)
    val cyanColor = Color(0xFF5CE1E6)
    val sageColor = Color(0xFF81C784)
    val mutedGrid = Color(0xFF2A3642)
    val sortedPartials = partials.sortedBy { it.ratioToFundamental }
    val f0 = sortedPartials.firstOrNull { it.modalLabel.contains("F0", ignoreCase = true) || it.modalLabel.contains("Fondamentale", ignoreCase = true) }
        ?: sortedPartials.firstOrNull()
    val f1 = sortedPartials.firstOrNull { it.modalLabel.contains("F1", ignoreCase = true) || it.modalLabel.contains("Prime", ignoreCase = true) }
        ?: sortedPartials.firstOrNull { it.ratioToFundamental in 1.25..4.5 }
        ?: sortedPartials.getOrNull(1)

    LuxCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Analisi degli Armonici e Rapporti Modali",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Diagramma di Coerenza (Fn / F0) e Prospetto Sintetico",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    if (modalConsonanceIndex > 0.0) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            color = goldColor.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, goldColor.copy(alpha = 0.45f))
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "CONSONANZA",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 9.sp,
                                    color = goldColor
                                )
                                Text(
                                    text = String.format(Locale.US, "%.0f/100", modalConsonanceIndex),
                                    style = MaterialTheme.typography.labelLarge.merge(TechnicalNumericStyle),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            // Grafico: Diagramma di Coerenza dei Rapporti Modali (Fn / F0 vs dB)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(175.dp)
                    .background(Color(0xFF0D1217), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 10.dp)
            ) {
                val padLeft = 36f
                val padRight = 14f
                val padTop = 14f
                val padBottom = 24f
                val plotW = (size.width - padLeft - padRight).coerceAtLeast(10f)
                val plotH = (size.height - padTop - padBottom).coerceAtLeast(10f)
                val maxRatio = maxOf(5.5, (sortedPartials.maxOfOrNull { it.ratioToFundamental } ?: 5.0) + 0.45)
                val minRatio = 0.75
                val minDb = -40.0
                val maxDb = 0.0

                fun xForRatio(r: Double): Float {
                    return padLeft + (((r - minRatio) / (maxRatio - minRatio)).coerceIn(0.0, 1.0) * plotW).toFloat()
                }

                fun yForDb(db: Double): Float {
                    return padTop + (((maxDb - db) / (maxDb - minDb)).coerceIn(0.0, 1.0) * plotH).toFloat()
                }

                // Fasce target tradizionali (F0 ~1.0x, F1 ~2.60-2.90x, F2 ~4.0x, F3 ~5.0x)
                val targetBands = listOf(
                    Triple(0.92, 1.08, goldColor.copy(alpha = 0.14f)),
                    Triple(2.60, 2.90, cyanColor.copy(alpha = 0.14f)),
                    Triple(3.85, 4.15, goldColor.copy(alpha = 0.09f)),
                    Triple(4.85, 5.15, cyanColor.copy(alpha = 0.09f))
                )
                targetBands.forEach { (rStart, rEnd, color) ->
                    if (rStart < maxRatio) {
                        val x1 = xForRatio(rStart)
                        val x2 = xForRatio(minOf(rEnd, maxRatio))
                        drawRect(
                            color = color,
                            topLeft = Offset(x1, padTop),
                            size = Size((x2 - x1).coerceAtLeast(2f), plotH)
                        )
                    }
                }

                // Griglia orizzontale dB
                val dbSteps = listOf(0.0, -10.0, -20.0, -30.0, -40.0)
                val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.rgb(160, 178, 194)
                    textSize = 20f
                }
                dbSteps.forEach { db ->
                    val y = yForDb(db)
                    drawLine(
                        color = mutedGrid,
                        start = Offset(padLeft, y),
                        end = Offset(padLeft + plotW, y),
                        strokeWidth = 1f
                    )
                    drawContext.canvas.nativeCanvas.drawText(
                        String.format(Locale.US, "%.0f", db),
                        2f,
                        y + 6f,
                        labelPaint
                    )
                }

                // Assi e tacche rapporti
                val ratioTicks = listOf(1.0, 2.0, 2.75, 3.0, 4.0, 5.0, 6.0).filter { it <= maxRatio }
                ratioTicks.forEach { r ->
                    val x = xForRatio(r)
                    drawLine(
                        color = mutedGrid.copy(alpha = 0.6f),
                        start = Offset(x, padTop),
                        end = Offset(x, padTop + plotH),
                        strokeWidth = 0.8f
                    )
                    val txt = if (r == 2.75) "2.75x" else String.format(Locale.US, "%.0fx", r)
                    drawContext.canvas.nativeCanvas.drawText(
                        txt,
                        x - 16f,
                        padTop + plotH + 18f,
                        labelPaint
                    )
                }

                // Picchi risonanti dei parziali (curva stilizzata)
                val baseY = padTop + plotH
                sortedPartials.take(8).forEachIndexed { idx, p ->
                    val px = xForRatio(p.ratioToFundamental)
                    val py = yForDb(p.relativeDb.coerceIn(minDb, maxDb))
                    val strokeColor = when {
                        f0 != null && p.index == f0.index -> goldColor
                        f1 != null && p.index == f1.index -> cyanColor
                        idx == 2 -> sageColor
                        else -> goldColor.copy(alpha = 0.78f)
                    }
                    val halfW = (plotW * 0.045f).coerceIn(10f, 22f)
                    val peakPath = Path().apply {
                        moveTo(px - halfW, baseY)
                        quadraticTo(px - halfW * 0.25f, baseY - (baseY - py) * 0.22f, px, py)
                        quadraticTo(px + halfW * 0.25f, baseY - (baseY - py) * 0.22f, px + halfW, baseY)
                    }
                    drawPath(
                        path = peakPath,
                        color = strokeColor,
                        style = Stroke(width = 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    drawCircle(color = strokeColor, radius = 4.2f, center = Offset(px, py))
                    val tagPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.WHITE
                        textSize = 18f
                        isFakeBoldText = true
                    }
                    drawContext.canvas.nativeCanvas.drawText(
                        "P" + p.index,
                        px - 10f,
                        (py - 8f).coerceAtLeast(padTop + 10f),
                        tagPaint
                    )
                }
            }

            // Legenda compatta del grafico
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("● F0 Fondamentale", style = MaterialTheme.typography.labelSmall, color = goldColor)
                Text("● F1 Armonico Primario", style = MaterialTheme.typography.labelSmall, color = cyanColor)
            }

            // Prospetto sintetico degli armonici (tabella compatta)
            if (sortedPartials.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Prospetto Sintetico degli Armonici",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text("Modo", modifier = Modifier.weight(0.9f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Freq (Hz)", modifier = Modifier.weight(1.1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Rapp.", modifier = Modifier.weight(0.8f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(if (use432Hz) "Nota 432" else "Nota 440", modifier = Modifier.weight(1.0f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("dB", modifier = Modifier.weight(0.7f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    sortedPartials.take(6).forEach { p ->
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text("P" + p.index, modifier = Modifier.weight(0.9f), style = MaterialTheme.typography.bodySmall.merge(TechnicalNumericStyle))
                            Text(String.format(Locale.US, "%.1f", p.frequencyHz), modifier = Modifier.weight(1.1f), style = MaterialTheme.typography.bodySmall.merge(TechnicalNumericStyle))
                            Text(String.format(Locale.US, "%.2fx", p.ratioToFundamental), modifier = Modifier.weight(0.8f), style = MaterialTheme.typography.bodySmall.merge(TechnicalNumericStyle), color = if (f1 != null && p.index == f1.index) cyanColor else MaterialTheme.colorScheme.onSurface)
                            Text(if (use432Hz) p.noteName432 else p.noteName440, modifier = Modifier.weight(1.0f), style = MaterialTheme.typography.bodySmall)
                            Text(String.format(Locale.US, "%+.0f", p.relativeDb), modifier = Modifier.weight(0.7f), style = MaterialTheme.typography.bodySmall.merge(TechnicalNumericStyle))
                        }
                    }
                }
            }

            if (f0 != null && f1 != null) {
                val r1 = f1.ratioToFundamental
                val diagnosis = when {
                    r1 in 2.60..2.90 -> "Rapporto F1/F0 pari a " + String.format(Locale.US, "%.2fx", r1) + ", coerente con il range tipico delle campane antiche martellate (2.60x–2.90x)."
                    r1 in 2.40..3.10 -> "Rapporto F1/F0 pari a " + String.format(Locale.US, "%.2fx", r1) + ", con buona coerenza modale rispetto alla fondamentale."
                    else -> "Rapporto F1/F0 pari a " + String.format(Locale.US, "%.2fx", r1) + ", profilo modale marcato rispetto allo standard tradizionale."
                }
                Text(
                    text = diagnosis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = "Riferimenti indicativi: F1/F0 ~2.6x–2.9x (campane antiche martellate), scarto intonativo <= ±10 cents (centrato), Sustain Selettivo > 1.0x.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HorizontalDivider()
            partials.forEach { p ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "P" + p.index + " • " + p.modalLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = String.format(Locale.US, "%.2f", p.frequencyHz) + " Hz (" + String.format(Locale.US, "%.2f", p.ratioToFundamental) + "x)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "432: " + p.noteName432 + " (" + String.format(Locale.US, "%+.0f", p.centsDeviation432) + "c)  |  440: " + p.noteName440 + " (" + String.format(Locale.US, "%+.0f", p.centsDeviation440) + "c)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = String.format(Locale.US, "%+.1f", p.relativeDb) + " dB",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    val extras = buildList {
                        p.decayRt60Sec?.let { add("Sustain Selettivo RT60: " + String.format(Locale.US, "%.1f", it) + " s") }
                        if (p.beatFrequencyHz != null && p.beatDepthPercent != null && p.beatDepthPercent >= 6.0) {
                            add("Wha-Wha: " + String.format(Locale.US, "%.2f", p.beatFrequencyHz) + " Hz (" + String.format(Locale.US, "%.0f", p.beatDepthPercent) + "%)")
                        }
                    }
                    if (extras.isNotEmpty()) {
                        Text(
                            text = extras.joinToString("  •  "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TuningComparisonCard(
    title: String,
    note: String,
    cents: Double,
    isCloser: Boolean,
    isSelected: Boolean = false,
    modifier: Modifier = Modifier
) {
    val accentColor = if (isCloser) BronzeGold else TealCyan.copy(alpha = 0.7f)
    LuxCard(
        modifier = modifier,
        colors = CardDefaults.elevatedCardColors(
            containerColor = if (isCloser) Color(0xFF241D0E) else MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = if (isCloser) BronzeGold else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (isCloser) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = note,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = if (isCloser) Color.White else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = buildString {
                    append(String.format(Locale.US, "%+.1f", cents))
                    append(" cents")
                    if (isSelected) append(" • Attivo")
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (isCloser) WarmAmber else accentColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            softWrap = false
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.merge(TechnicalNumericStyle),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun PowerSpeedometerCard(
    currentPowerScore: Float,
    peakPowerScore: Float,
    isLive: Boolean,
    liveDbText: String,
    modifier: Modifier = Modifier
) {
    val cur = currentPowerScore.coerceIn(0f, 100f)
    val peak = max(cur, peakPowerScore.coerceIn(0f, 100f))
    val curDb = 30f + (cur / 100f) * 70f
    val peakDb = 30f + (peak / 100f) * 70f
    val zoneIdx = when {
        peakDb >= 75f -> 3
        peakDb >= 65f -> 2
        peakDb >= 50f -> 1
        else -> 0
    }
    val zoneLabel = when (zoneIdx) {
        3 -> "POTENZA ELEVATA"
        2 -> "BUONA PROIEZIONE"
        1 -> "POTENZA MEDIA"
        else -> "LIVELLO DELICATO"
    }
    val zoneColor = when (zoneIdx) {
        3 -> Color(0xFFEF5350)
        2 -> Color(0xFFE5A93B)
        1 -> Color(0xFF4DD0E1)
        else -> Color(0xFF66BB6A)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF141310),
        border = BorderStroke(1.2.dp, BronzeGold.copy(alpha = 0.55f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Riga intestazione: Titolo a sinistra + Box "PICCO MAX RAGGIUNTO" a destra (ZERO sovrapposizioni sull'arco!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Speed,
                        contentDescription = null,
                        tint = WarmAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "TACHIMETRO POTENZA ACUSTICA",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2
                    )
                }

                Spacer(Modifier.width(8.dp))

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF261D0E),
                    border = BorderStroke(1.1.dp, BronzeGold)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "PICCO MAX RAGGIUNTO",
                                fontSize = 6.8.sp,
                                lineHeight = 8.0.sp,
                                color = WarmAmber,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                            Text(
                                text = "IN POTENZA SONORA",
                                fontSize = 6.6.sp,
                                lineHeight = 8.0.sp,
                                color = Color(0xFFE0D2B4),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                            Text(
                                text = "★ ${String.format(Locale.US, "%.1f", peakDb)} dB RMS",
                                fontSize = 10.2.sp,
                                color = WarmAmber,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        if (!isLive) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "Picco congelato",
                                tint = Color(0xFFD8D2C5),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }

            // Quadrante tachimetro pulito (senza box sovrapposti!)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(172.dp)
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 4.dp)
                ) {
                    val strokeW = 10.dp.toPx()
                    val cx = size.width / 2f
                    val cy = size.height - 16.dp.toPx()
                    val radius = minOf(size.width * 0.43f, size.height * 0.84f)
                    val arcTopLeft = Offset(cx - radius, cy - radius)
                    val arcSize = Size(radius * 2f, radius * 2f)

                    // Glow morbido interno sotto l'arco
                    drawArc(
                        color = zoneColor.copy(alpha = 0.14f),
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = true,
                        topLeft = Offset(cx - radius * 0.96f, cy - radius * 0.96f),
                        size = Size(radius * 1.92f, radius * 1.92f)
                    )
                    // Semicerchio interno scuro per effetto quadrante
                    drawArc(
                        color = Color(0xFF1A1713),
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = true,
                        topLeft = Offset(cx - radius * 0.68f, cy - radius * 0.68f),
                        size = Size(radius * 1.36f, radius * 1.36f)
                    )

                    // Arco graduato principale con gradiente Verde -> Ciano -> Ambra -> Rosso
                    drawArc(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xFF66BB6A),
                                Color(0xFF4DD0E1),
                                Color(0xFFE5A93B),
                                Color(0xFFEF5350)
                            ),
                            startX = cx - radius,
                            endX = cx + radius
                        ),
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = strokeW * 0.62f, cap = StrokeCap.Round)
                    )

                    // Tacche radiali (ogni 2 dB, maggiori ogni 10 dB)
                    val labelPaint = android.graphics.Paint().apply {
                        isAntiAlias = true
                        color = android.graphics.Color.parseColor("#E6E0D4")
                        textSize = 10.5.dp.toPx()
                        textAlign = android.graphics.Paint.Align.CENTER
                    }
                    for (db in 30..100 step 2) {
                        val norm = (db - 30) / 70.0
                        val angRad = Math.toRadians(180.0 + norm * 180.0)
                        val isMajor = (db % 10 == 0)
                        val rOut = radius - strokeW * 0.42f
                        val rIn = rOut - (if (isMajor) 12.dp.toPx() else 6.5.dp.toPx())
                        val cosA = kotlin.math.cos(angRad).toFloat()
                        val sinA = kotlin.math.sin(angRad).toFloat()
                        val tickColor = when {
                            db >= 75 -> Color(0xFFEF5350)
                            db >= 65 -> Color(0xFFE5A93B)
                            db >= 50 -> Color(0xFF4DD0E1)
                            else -> Color(0xFF66BB6A)
                        }
                        drawLine(
                            color = tickColor.copy(alpha = if (isMajor) 0.95f else 0.55f),
                            start = Offset(cx + rIn * cosA, cy + rIn * sinA),
                            end = Offset(cx + rOut * cosA, cy + rOut * sinA),
                            strokeWidth = if (isMajor) 1.8.dp.toPx() else 0.9.dp.toPx()
                        )
                        if (isMajor) {
                            val rLbl = rIn - 16.dp.toPx()
                            val txt = if (db == 60 || db == 70) "$db" else "$db dB"
                            drawContext.canvas.nativeCanvas.drawText(
                                txt,
                                cx + rLbl * cosA,
                                cy + rLbl * sinA + 3.5.dp.toPx(),
                                labelPaint
                            )
                        }
                    }

                    // Tacca peak-hold luminosa sull'arco
                    val peakNorm = ((peakDb - 30f) / 70f).coerceIn(0f, 1f)
                    val peakRad = Math.toRadians(180.0 + peakNorm * 180.0)
                    val pCos = kotlin.math.cos(peakRad).toFloat()
                    val pSin = kotlin.math.sin(peakRad).toFloat()
                    drawLine(
                        color = WarmAmber,
                        start = Offset(cx + (radius - 16.dp.toPx()) * pCos, cy + (radius - 16.dp.toPx()) * pSin),
                        end = Offset(cx + (radius + 4.dp.toPx()) * pCos, cy + (radius + 4.dp.toPx()) * pSin),
                        strokeWidth = 2.8.dp.toPx(),
                        cap = StrokeCap.Round
                    )

                    // Lancetta rastremata con glow dorato
                    val needleNorm = if (isLive) ((curDb - 30f) / 70f).coerceIn(0f, 1f) else peakNorm
                    val nRad = Math.toRadians(180.0 + needleNorm * 180.0)
                    val nCos = kotlin.math.cos(nRad).toFloat()
                    val nSin = kotlin.math.sin(nRad).toFloat()
                    val nLen = radius - 14.dp.toPx()
                    val nx = cx + nLen * nCos
                    val ny = cy + nLen * nSin
                    val perpX = -nSin * 4.5.dp.toPx()
                    val perpY = nCos * 4.5.dp.toPx()

                    drawLine(
                        color = WarmAmber.copy(alpha = 0.28f),
                        start = Offset(cx, cy),
                        end = Offset(nx, ny),
                        strokeWidth = 9.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    val needlePath = Path().apply {
                        moveTo(cx + perpX, cy + perpY)
                        lineTo(nx, ny)
                        lineTo(cx - perpX, cy - perpY)
                        close()
                    }
                    drawPath(path = needlePath, color = Color(0xFFFFD98A))
                    drawPath(path = needlePath, color = Color.White.copy(alpha = 0.65f), style = Stroke(width = 0.8.dp.toPx()))

                    // Perno centrale metallico
                    drawCircle(color = Color(0xFF4A3D28), radius = 10.dp.toPx(), center = Offset(cx, cy))
                    drawCircle(color = Color(0xFFD4AF37), radius = 8.dp.toPx(), center = Offset(cx, cy))
                    drawCircle(color = Color(0xFF261E12), radius = 3.2.dp.toPx(), center = Offset(cx, cy))
                }
            }

            // Grande lettura centrale dB RMS
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = String.format(Locale.US, "%.1f", if (isLive) curDb else peakDb),
                    fontSize = 36.sp,
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(Modifier.width(5.dp))
                Column(modifier = Modifier.padding(bottom = 5.dp)) {
                    Text(
                        text = "dB",
                        fontSize = 13.sp,
                        color = WarmAmber,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 13.sp
                    )
                    Text(
                        text = "RMS",
                        fontSize = 9.sp,
                        color = Color(0xFFD4C4A0),
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 9.sp
                    )
                }
            }

            // Pill stato potenza
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color(0xFF282014),
                border = BorderStroke(0.9.dp, BronzeGold.copy(alpha = 0.7f))
            ) {
                Text(
                    text = if (isLive) "RILEVAZIONE LIVE IN CORSO" else "$zoneLabel — PICCO CONGELATO",
                    style = MaterialTheme.typography.labelSmall,
                    color = WarmAmber,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }

            Text(
                text = if (isLive) {
                    "Misurazione istantanea: ${String.format(Locale.US, "%.1f", curDb)} dB RMS • Picco: ${String.format(Locale.US, "%.1f", peakDb)} dB"
                } else {
                    "Picco massimo registrato durante la fase di test\n($liveDbText)"
                },
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFC8C2B4),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )

            // Barra a 4 segmenti (30-50 / 50-65 / 65-75 / 75-100 dB)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                val segs = listOf(
                    Triple("30-50 dB", "(Delicato)", Color(0xFF66BB6A)),
                    Triple("50-65 dB", "(Medio)", Color(0xFF4DD0E1)),
                    Triple("65-75 dB", "(Buona Proiezione)", Color(0xFFE5A93B)),
                    Triple("75-100 dB", "(ELEVATA)", Color(0xFFEF5350))
                )
                segs.forEachIndexed { idx, (rangeLbl, descLbl, col) ->
                    val isActive = idx == zoneIdx
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (isActive) col else col.copy(alpha = 0.25f))
                        )
                        Text(
                            text = rangeLbl,
                            fontSize = 8.4.sp,
                            color = if (isActive) col else Color(0xFFC8C2B4),
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            text = descLbl,
                            fontSize = 7.6.sp,
                            color = if (isActive) col else Color(0xFF9EA6AE),
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}
