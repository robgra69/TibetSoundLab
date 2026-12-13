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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tibetsound.lab.domain.scoring.AspectEvaluation
import com.tibetsound.lab.domain.scoring.CombinedModeEvaluation
import com.tibetsound.lab.domain.scoring.EvaluationStrictness
import com.tibetsound.lab.domain.scoring.QualityReport
import com.tibetsound.lab.dsp.*
import kotlin.math.ln

private val ObsidianCardBg = Color(0xFF141B22)
private val ObsidianInnerBg = Color(0xFF1B252F)
private val BronzeGold = Color(0xFFD4AF37)
private val WarmAmber = Color(0xFFFFD54F)
private val TealCyan = Color(0xFF4DD0E1)
private val SageGreen = Color(0xFF81C784)

@Composable
fun AnalyzerScreen(
    telemetry: LiveVisualTelemetry,
    liveRmsDb: Double,
    noiseFloorDb: Double,
    selectedMode: ExcitationMode,
    preferredTuning: TuningReference,
    strictness: EvaluationStrictness,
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
    onStrictnessChange: (EvaluationStrictness) -> Unit,
    onDurationChange: (Int) -> Unit,
    onCyclesChange: (Int) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onCalibrateClick: () -> Unit,
    onRecordClick: () -> Unit,
    onStopEarlyClick: () -> Unit,
    onResetSessionClick: () -> Unit,
    manualDurationEnabled: Boolean = false,
    autoStopOnMinThreshold: Boolean = false,
    minSilenceThresholdDb: Double = -58.0,
    minSilenceHoldSec: Double = 4.0,
    onManualDurationChange: (Boolean) -> Unit = {},
    onAutoStopMinThresholdChange: (Boolean) -> Unit = {},
    onMinThresholdConfigChange: (Double, Double) -> Unit = { _, _ -> }
) {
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
                        color = Color(0xFFB0BEC5)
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
                        Text("Diapason Riferimento", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = preferredTuning == TuningReference.HZ_432,
                                onClick = { if (!isRecording) onTuningChange(TuningReference.HZ_432) },
                                label = { Text("432 Hz") }
                            )
                            FilterChip(
                                selected = preferredTuning == TuningReference.HZ_440,
                                onClick = { if (!isRecording) onTuningChange(TuningReference.HZ_440) },
                                label = { Text("440 Hz") }
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1.35f)) {
                        Text(
                            text = if (manualDurationEnabled) "Durata Rilevazione (Manuale)" else "Durata Rilevazione",
                            style = MaterialTheme.typography.labelMedium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(15, 30, 45, 60).forEach { sec ->
                                FilterChip(
                                    selected = !manualDurationEnabled && testDurationSec == sec,
                                    enabled = !isRecording && !manualDurationEnabled,
                                    onClick = { onDurationChange(sec) },
                                    label = { Text(sec.toString() + "s", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                }

                // Flag Durata Manuale + Auto-stop opzionale su soglia minima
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
                                        text = "Ferma dopo " + String.format("%.0f", minSilenceHoldSec) + "s sotto " +
                                            String.format("%.0f", minSilenceThresholdDb) + " dB",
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
                                                    text = String.format("%.0f", th) + " dB",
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
                                        fontWeight = if (strictness == level) FontWeight.Bold else FontWeight.Normal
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
                        text = "Soglia Rumore: " + String.format("%.1f", noiseFloorDb) + " dB  •  Live: " + String.format("%.1f", liveRmsDb) + " dB",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (hasPercussionDone || hasRimmingDone) {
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
                        text = "Durata Manuale • Trascorso: " + String.format("%.0f", telemetry.elapsedSec) + "s" +
                            if (autoStopOnMinThreshold) " • Auto-stop < " + String.format("%.0f", minSilenceThresholdDb) + " dB" else "",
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
                            "Ferma Rilevazione Manuale (" + String.format("%.0f", telemetry.elapsedSec) + "s)"
                        } else {
                            "Spegni Microfono e Fissa Risultati (-" + String.format("%.0f", telemetry.remainingSec) + "s)"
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
                        "Avvia Rilevazione " + selectedMode.label + " (Manuale)"
                    } else {
                        "Avvia Rilevazione " + selectedMode.label + " (" + testDurationSec + "s)"
                    },
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }

        RealTimeChartsDashboard(
            telemetry = telemetry,
            isFrozen = !isRecording && telemetry.f0Hz > 0.0,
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
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // GRAFICO 1: Spettro Frequenze
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ObsidianCardBg,
            border = BorderStroke(1.dp, if (isFrozen) BronzeGold.copy(alpha = 0.5f) else Color(0xFF263238)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = "1. SPETTRO FREQUENZE (35 Hz – 6.5 kHz)",
                        color = Color(0xFFB0BEC5),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (isFrozen) {
                        Text(
                            text = "PUNTO OTTIMALE FISSATO",
                            color = WarmAmber,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Base F0: " + if (telemetry.f0Hz > 0) String.format("%.2f Hz", telemetry.f0Hz) else "--",
                        color = WarmAmber,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "2ª F1: " + if (telemetry.f1Hz > 0) String.format("%.1f Hz", telemetry.f1Hz) else "--",
                        color = TealCyan,
                        style = MaterialTheme.typography.labelMedium
                    )
                    Text(
                        text = "3ª F2: " + if (telemetry.f2Hz > 0) String.format("%.1f Hz", telemetry.f2Hz) else "--",
                        color = SageGreen,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                SpectrumWithPeaksCanvas(
                    spectrumPoints = telemetry.spectrumPoints,
                    f0Hz = telemetry.f0Hz,
                    f1Hz = telemetry.f1Hz,
                    f2Hz = telemetry.f2Hz,
                    modifier = Modifier.fillMaxWidth().height(155.dp)
                )
                if (isFrozen) {
                    ChartDiagnosticCommentBox(buildSpectrumComment(telemetry, analysisForComments))
                }
            }
        }

        // GRAFICO 2: Oscillogramma
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ObsidianCardBg,
            border = BorderStroke(1.dp, if (isFrozen) BronzeGold.copy(alpha = 0.5f) else Color(0xFF263238)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "2. FORMA D'ONDA STABILIZZATA",
                        color = Color(0xFFB0BEC5),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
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
                    modifier = Modifier.fillMaxWidth().height(125.dp)
                )
                if (isFrozen) {
                    ChartDiagnosticCommentBox(buildWaveformComment(oscilloscopeCycles, analysisForComments))
                }
            }
        }

        // GRAFICO 3: Decadimento & Schroeder
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ObsidianCardBg,
            border = BorderStroke(1.dp, if (isFrozen) BronzeGold.copy(alpha = 0.5f) else Color(0xFF263238)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = "3. DECADIMENTO & CURVA DI SCHROEDER (ISO T20)",
                        color = Color(0xFFB0BEC5),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Oro: Schroeder | Ciano: dB",
                        color = Color(0xFF80CBC4),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                DecayAndSchroederCanvas(
                    decayDb = telemetry.decayCurveDb,
                    schroederDb = telemetry.schroederCurveDb,
                    modifier = Modifier.fillMaxWidth().height(125.dp)
                )
                if (isFrozen) {
                    ChartDiagnosticCommentBox(buildDecayComment(analysisForComments))
                }
            }
        }

        // GRAFICO 4: Stabilità & Battimento
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ObsidianCardBg,
            border = BorderStroke(1.dp, if (isFrozen) BronzeGold.copy(alpha = 0.5f) else Color(0xFF263238)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = "4. STABILITÀ INTONATIVA & BATTIMENTO (WHA-WHA)",
                        color = Color(0xFFB0BEC5),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (telemetry.liveBeatHz > 0.0) {
                        Text(
                            text = "Wha-Wha: " + String.format("%.2f Hz", telemetry.liveBeatHz),
                            color = Color(0xFFFFAB91),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                StabilityAndBeatCanvas(
                    pitchCents = telemetry.pitchStabilityCentsSeries,
                    beatEnvelope = telemetry.beatEnvelopeSeries,
                    modifier = Modifier.fillMaxWidth().height(125.dp)
                )
                if (isFrozen) {
                    ChartDiagnosticCommentBox(buildStabilityAndBeatComment(telemetry, analysisForComments))
                }
            }
        }

        // GRAFICO 5: Sonogramma Spettrale Verticale (Waterfall)
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ObsidianCardBg,
            border = BorderStroke(1.dp, if (isFrozen) BronzeGold.copy(alpha = 0.5f) else Color(0xFF263238)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "5. SONOGRAMMA WATERFALL (SCORRIMENTO ↓)",
                        color = Color(0xFFB0BEC5),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "X: 35Hz–6.5kHz | Y: Tempo ↓",
                        color = Color(0xFF80CBC4),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                SonogramCanvas(
                    frames = telemetry.sonogramHistory,
                    f0Hz = telemetry.f0Hz,
                    f1Hz = telemetry.f1Hz,
                    f2Hz = telemetry.f2Hz,
                    modifier = Modifier.fillMaxWidth().height(155.dp)
                )
                if (isFrozen) {
                    ChartDiagnosticCommentBox(buildSonogramComment(analysisForComments))
                }
            }
        }
    }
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
                color = Color(0xFFECEFF1),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

private fun buildSpectrumComment(telemetry: LiveVisualTelemetry, ac: AcousticAnalysisResult?): String {
    val f0 = ac?.fundamentalHz ?: telemetry.f0Hz
    val f1 = ac?.secondaryHz ?: telemetry.f1Hz
    val f2 = ac?.tertiaryHz ?: telemetry.f2Hz
    val ratio1 = if (f0 > 0 && f1 > 0) String.format("%.2f", f1 / f0) else "-"
    val noteInfo = ac?.let {
        if (it.preferredReference == TuningReference.HZ_432)
            " (" + it.noteName432 + ", " + String.format("%+.1f", it.centsDeviation432) + "c @ 432 Hz)"
        else
            " (" + it.noteName440 + ", " + String.format("%+.1f", it.centsDeviation440) + "c @ 440 Hz)"
    } ?: ""
    return buildString {
        append("La fondamentale (Hum) si attesta a " + String.format("%.2f", f0) + " Hz" + noteInfo + ". ")
        if (f1 > 0) append("Il primo sovratono (Prime) emerge a " + String.format("%.1f", f1) + " Hz (rapporto " + ratio1 + "x)")
        if (f2 > 0) append(" affiancato dal terzo modo a " + String.format("%.1f", f2) + " Hz. ")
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
            if (hnr != null) append(" (rapporto segnale/rumore HNR = " + String.format("%.1f", hnr) + " dB).")
        }
    }
}

private fun buildDecayComment(ac: AcousticAnalysisResult?): String {
    if (ac == null) return "La curva di Schroeder mostra la pendenza logaritmica di estinzione dell'energia acustica."
    return buildString {
        append("Decadimento lineare ISO T20 = " + String.format("%.1f", ac.sustainT20Sec) + " s, ")
        append("estrapolazione RT60 = " + String.format("%.1f", ac.sustainRt60Sec) + " s e Early Decay Time (EDT) = " + String.format("%.1f", ac.schroederEdtSec) + " s. ")
        append(
            if (ac.selectiveSustainRatio >= 1.05)
                "Sustain selettivo eccellente (" + String.format("%.2f", ac.selectiveSustainRatio) + "x): dopo il transiente iniziale sopravvive a lungo l'onda grave fondamentale."
            else
                "Sustain selettivo equilibrato (" + String.format("%.2f", ac.selectiveSustainRatio) + "x) tra fondamentale e sovratoni."
        )
    }
}

private fun buildStabilityAndBeatComment(telemetry: LiveVisualTelemetry, ac: AcousticAnalysisResult?): String {
    val beatHz = ac?.beatFrequencyHz ?: telemetry.liveBeatHz
    val depth = ac?.beatModulationDepthPercent ?: 0.0
    val stab = ac?.fundamentalStabilityCents ?: 0.0
    return buildString {
        append("La frequenza base mantiene una precisione entro ±" + String.format("%.1f", stab) + " cents. ")
        if (depth >= 8.0 && beatHz > 0.2) {
            append("Il battimento binaurale naturale (Wha-Wha) pulsa a " + String.format("%.2f", beatHz) + " Hz con profondità del " + String.format("%.0f", depth) + "%, ")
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
        append(String.format("%.0f", ac.bandBalance.subWarmthPercent) + "% sub-radicamento a sinistra, ")
        append(String.format("%.0f", ac.bandBalance.bodyMidPercent) + "% corpo centrale e ")
        append(String.format("%.0f", ac.bandBalance.shimmerHighPercent) + "% brillantezza acuta a destra. ")
        append("Le scie verticali più lunghe e luminose indicano i modi vibrazionali più longevi.")
    }
}

@Composable
private fun SpectrumWithPeaksCanvas(
    spectrumPoints: List<Float>,
    f0Hz: Double,
    f1Hz: Double,
    f2Hz: Double,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (spectrumPoints.size < 2) return@Canvas
        val w = size.width
        val h = size.height

        for (i in 1..3) {
            val y = h * i / 4f
            drawLine(Color.White.copy(alpha = 0.08f), Offset(0f, y), Offset(w, y), 1f)
        }

        val strokePath = Path()
        val fillPath = Path()
        fillPath.moveTo(0f, h)
        for (i in spectrumPoints.indices) {
            val x = w * i / (spectrumPoints.size - 1)
            val y = h - (spectrumPoints[i].coerceIn(0f, 1f) * (h * 0.86f))
            if (i == 0) strokePath.moveTo(x, y) else strokePath.lineTo(x, y)
            fillPath.lineTo(x, y)
        }
        fillPath.lineTo(w, h)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(listOf(BronzeGold.copy(alpha = 0.42f), Color.Transparent))
        )
        drawPath(strokePath, WarmAmber, style = Stroke(width = 2.dp.toPx()))

        val logMin = ln(35.0)
        val logMax = ln(6500.0)
        val markers = listOf(
            f0Hz to WarmAmber,
            f1Hz to TealCyan,
            f2Hz to SageGreen
        )
        for ((freq, col) in markers) {
            if (freq in 35.0..6500.0) {
                val normX = ((ln(freq) - logMin) / (logMax - logMin)).toFloat().coerceIn(0f, 1f)
                val x = normX * w
                drawLine(col.copy(alpha = 0.85f), Offset(x, 0f), Offset(x, h), 1.5.dp.toPx())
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

        drawLine(Color.White.copy(alpha = 0.16f), Offset(0f, midY), Offset(w, midY), 1f)
        drawLine(Color.White.copy(alpha = 0.08f), Offset(w / 2f, 0f), Offset(w / 2f, h), 1f)

        if (waveform.size < 2) return@Canvas
        val path = Path()
        for (i in waveform.indices) {
            val x = w * i / (waveform.size - 1)
            val y = midY - (waveform[i].coerceIn(-1f, 1f) * (h * 0.42f))
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, TealCyan, style = Stroke(width = 2.dp.toPx()))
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
        drawLine(Color.White.copy(alpha = 0.12f), Offset(0f, y5), Offset(w, y5), 1f)
        drawLine(Color.White.copy(alpha = 0.12f), Offset(0f, y25), Offset(w, y25), 1f)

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

        drawLine(Color.White.copy(alpha = 0.15f), Offset(0f, midY), Offset(w, midY), 1f)

        if (beatEnvelope.size >= 2) {
            val beatPath = Path()
            for (i in beatEnvelope.indices) {
                val x = w * i / (beatEnvelope.size - 1)
                val y = h - (beatEnvelope[i].coerceIn(0f, 1f) * (h * 0.85f))
                if (i == 0) beatPath.moveTo(x, y) else beatPath.lineTo(x, y)
            }
            drawPath(beatPath, Color(0xFFFF8A65).copy(alpha = 0.85f), style = Stroke(width = 1.8.dp.toPx()))
        }

        if (pitchCents.size >= 2) {
            val pitchPath = Path()
            for (i in pitchCents.indices) {
                val x = w * i / (pitchCents.size - 1)
                val norm = (pitchCents[i].coerceIn(-25f, 25f) / 25f)
                val y = midY - norm * (h * 0.42f)
                if (i == 0) pitchPath.moveTo(x, y) else pitchPath.lineTo(x, y)
            }
            drawPath(pitchPath, SageGreen, style = Stroke(width = 2.dp.toPx()))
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

        val logMin = ln(35.0)
        val logMax = ln(6500.0)
        val markers = listOf(
            f0Hz to WarmAmber,
            f1Hz to TealCyan,
            f2Hz to SageGreen
        )
        for ((freq, col) in markers) {
            if (freq in 35.0..6500.0) {
                val normX = ((ln(freq) - logMin) / (logMax - logMin)).toFloat().coerceIn(0f, 1f)
                val x = normX * w
                drawLine(col.copy(alpha = 0.45f), Offset(x, 0f), Offset(x, h), 1.dp.toPx())
            }
        }
    }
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
    onExportPdfClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Livello Taratura Sustain & Valutazione",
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
                                    fontWeight = if (strictness == level) FontWeight.Bold else FontWeight.Normal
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

        combinedEvaluation?.let { comb ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.tertiary) {
                            Text(
                                text = comb.combinedScore.toString() + "/100",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiary,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical =
