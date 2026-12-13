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
    onResetSessionClick: () -> Unit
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
                    text = "1. Tecnica di Eccitazione",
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
                    Column(modifier = Modifier.weight(1f)) {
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

                    Column(modifier = Modifier.weight(1.2f)) {
                        Text("Durata Rilevazione", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(15, 30, 45, 60).forEach { sec ->
                                FilterChip(
                                    selected = testDurationSec == sec,
                                    onClick = { if (!isRecording) onDurationChange(sec) },
                                    label = { Text(sec.toString() + "s", style = MaterialTheme.typography.labelSmall) }
                                )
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
                val progress = (telemetry.elapsedSec / testDurationSec.toFloat()).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { progress },
                    color = BronzeGold,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
                Button(
                    onClick = onStopEarlyClick,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Spegni Microfono e Fissa Risultati (-" + String.format("%.0f", telemetry.remainingSec) + "s)",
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
                    text = "Avvia Rilevazione " + selectedMode.label + " (" + testDurationSec + "s)",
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

        // Griglia temporale orizzontale (scorrimento dall'alto verso il basso)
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

                // frames.last() è l'istante più recente -> disegnato in alto (rowIdx = 0)
                // I frame precedenti scivolano progressivamente verso il basso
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

        // Indicatori verticali dei picchi F0, F1, F2 allineati al Grafico 1 (Spettro)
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
        // Selettore rapido del livello di severità del Sustain anche dentro il Report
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
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                        Column {
                            Text("VALUTAZIONE COMBINATA (A + B)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            Text(comb.overallTier, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = "Percussione: " + comb.percussionScore + "/100  •  Sfregamento: " + comb.rimmingScore + "/100",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    Text(comb.combinedTechnicalVerdict, style = MaterialTheme.typography.bodyMedium)
                    comb.mergedAspects.forEach { asp ->
                        AspectScoreItem(asp)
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
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Valutazione Diversificata per Singolo Parametro", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    HorizontalDivider()
                    qualityReport.aspectEvaluations.forEach { aspect ->
                        AspectScoreItem(aspect)
                    }
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TuningComparisonCard(
                title = "Diapason 432 Hz",
                note = analysis.noteName432,
                cents = analysis.centsDeviation432,
                isCloser = analysis.preferredReference == TuningReference.HZ_432,
                modifier = Modifier.weight(1f)
            )
            TuningComparisonCard(
                title = "Standard 440 Hz",
                note = analysis.noteName440,
                cents = analysis.centsDeviation440,
                isCloser = analysis.preferredReference == TuningReference.HZ_440,
                modifier = Modifier.weight(1f)
            )
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Misure Strumentali Analitiche", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                HorizontalDivider()
                MetricRow("Frequenza Base (Hum F0)", String.format("%.2f", analysis.fundamentalHz) + " Hz")
                if (analysis.secondaryHz > 0.0) {
                    MetricRow("Frequenza Secondaria (Prime F1)", String.format("%.2f", analysis.secondaryHz) + " Hz")
                }
                if (analysis.tertiaryHz > 0.0) {
                    MetricRow("Terza Frequenza (Tierce F2)", String.format("%.2f", analysis.tertiaryHz) + " Hz")
                }
                MetricRow("Stabilità Intonativa", "±" + String.format("%.1f", analysis.fundamentalStabilityCents) + " cents")
                MetricRow("Indice Profondità Sonora", analysis.soundDepthIndex.toInt().toString() + "/100")
                MetricRow("Consonanza Modale", analysis.modalConsonanceIndex.toInt().toString() + "/100")
                MetricRow("Durata ISO T20 / RT60", String.format("%.1f", analysis.sustainT20Sec) + " s / " + String.format("%.1f", analysis.sustainRt60Sec) + " s")
                MetricRow("Schroeder EDT / Sustain Selettivo", String.format("%.1f", analysis.schroederEdtSec) + " s / " + String.format("%.2f", analysis.selectiveSustainRatio) + "x")
                MetricRow("Battimento (Wha-Wha)", String.format("%.2f", analysis.beatFrequencyHz) + " Hz (" + String.format("%.0f", analysis.beatModulationDepthPercent) + "%)")
                MetricRow("Harmonic-to-Noise (HNR)", String.format("%.1f", analysis.harmonicToNoiseRatioDb) + " dB")
            }
        }

        SpectralEnergyDistributionCard(bandBalance = analysis.bandBalance)

        if (analysis.partials.isNotEmpty()) {
            ModalsBreakdownCard(partials = analysis.partials)
        }

        Text("Istantanea Finale del Punto Ottimale", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        RealTimeChartsDashboard(
            telemetry = analysis.optimalSnapshot,
            isFrozen = true,
            analysisForComments = analysis,
            oscilloscopeCycles = oscilloscopeCycles,
            onCyclesChange = onCyclesChange
        )

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Commento Tecnico Professionale", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(qualityReport.fullDiagnosisItalian, style = MaterialTheme.typography.bodyMedium)
            }
        }

        Button(
            onClick = onExportPdfClick,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.PictureAsPdf, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Genera Certificato Acustico PDF")
        }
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

    val baseNote = if (analysis.preferredReference == TuningReference.HZ_432) {
        analysis.noteName432
    } else {
        analysis.noteName440
    }
    val secPartial = analysis.partials.firstOrNull { it.index == 2 }
    val secNote = secPartial?.let {
        if (analysis.preferredReference == TuningReference.HZ_432) it.noteName432 else it.noteName440
    }

    val scoreStabilita = (qualityReport.pitchStabilityScore / 10.0).coerceIn(0.0, 10.0)
    val scoreDurata = (qualityReport.sustainBalanceScore / 10.0).coerceIn(0.0, 10.0)
    val scoreArmonici = (((qualityReport.modalRichnessScore * 0.55) + (analysis.modalConsonanceIndex * 0.45)) / 10.0)
        .coerceIn(0.0, 10.0)
    val scoreProfondita = (analysis.soundDepthIndex / 10.0).coerceIn(0.0, 10.0)
    val scorePotenza = (((analysis.harmonicToNoiseRatioDb.coerceIn(5.0, 42.0) / 42.0) * 6.5) +
        ((analysis.sustainRt60Sec.coerceIn(4.0, 45.0) / 45.0) * 3.5))
        .coerceIn(0.0, 10.0)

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
                        color = Color(0xFFB0BEC5)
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
                            color = Color(0xFFB0BEC5),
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
                            color = Color(0xFFB0BEC5),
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
                            text = String.format("%.2f", analysis.fundamentalHz) + " Hz",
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
                            text = "FREQUENZA SECONDARIA (F1)",
                            style = MaterialTheme.typography.labelSmall,
                            color = TealCyan,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (analysis.secondaryHz > 0.0) {
                                String.format("%.2f", analysis.secondaryHz) + " Hz"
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
            SummaryTenScaleRow("Potenza del suono", scorePotenza, Color(0xFFFFAB91))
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
                text = String.format("%.1f", clamped) + " / 10",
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
                .background(Color(0xFF263238))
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
                    text = "Parametri e Guida all'Utilizzo",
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
                    text = "Protocollo strumentale per l'analisi spettrale, modale e organologica delle campane tibetane.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFCFD8DC)
                )
            }
        }

        GuideSectionCard(
            title = "1. Tecniche di Eccitazione: Percussione vs. Sfregamento",
            items = listOf(
                "A) Percussione (Colpo con battente)" to "Rivela la risposta impulsiva dello strumento: l'attacco, l'ampiezza dei sovratoni iniziali, la durata della coda (RT60) e la sopravvivenza dell'onda fondamentale grave (Hum). Ideale per il radicamento e la scansione energetica.",
                "B) Sfregamento (Rim / Canto continuo)" to "Eccita in modo sostenuto i modi vibrazionali del bordo, mettendo in luce la stabilità intonativa, la cantabilità della lega e l'ampiezza del battimento naturale (Wha-Wha).",
                "Valutazione Combinata (0–100)" to "Sintetizza entrambe le tecniche verificando anche la coerenza di frequenza tra il suono percosso e quello sfregato."
            )
        )

        GuideSectionCard(
            title = "2. Intonazione e Diapason (432 Hz vs. 440 Hz)",
            items = listOf(
                "Diapason 432 Hz (Predefinito)" to "Riferimento naturale privilegiato nelle pratiche meditative e di Sound Healing per la sua morbidezza timbrica e risonanza somatica.",
                "Standard 440 Hz" to "Riferimento internazionale impiegato per l'abbinamento con strumenti acustici occidentali o orchestrali.",
                "Scostamento in Cents (±50c)" to "Un semitono equivale a 100 cents. Uno scarto entro ±10 cents indica un'intonazione molto centrata; scarti maggiori creano interessanti battimenti binaurali se abbinati ad altre campane."
            )
        )

        GuideSectionCard(
            title = "3. Struttura Modale e Armonici della Campana",
            items = listOf(
                "Frequenza Base (Hum - F0)" to "È la nota più grave e profonda della campana, percepita fisicamente dal corpo e responsabile della sensazione di radicamento.",
                "Frequenza Secondaria (Prime - F1)" to "Il primo grande sovratono (tipicamente intorno a 2.6x – 2.9x la fondamentale nelle campane antiche martellate a mano).",
                "Terza Frequenza (Tierce - F2) e Modi Superiori" to "Arricchiscono la brillantezza e l'aura armonica dello strumento (rapporti intorno a 5.4x e 8.9x).",
                "Consonanza Modale (0–100)" to "Misura quanto i rapporti tra i parziali della campana si avvicinano a intervalli musicalmente armoniosi e privi di asprezze."
            )
        )

        GuideSectionCard(
            title = "4. Durata del Suono, Schroeder EDT e Sustain Selettivo",
            items = listOf(
                "Curva di Schroeder & ISO T20" to "Metodo acustico normato (ISO 3382) che integra l'energia sonora all'indietro per misurare con precisione il tempo necessario affinché il suono decada di 20 dB (T20) o 60 dB (RT60).",
                "Sustain Selettivo" to "Indica il rapporto tra la durata della fondamentale grave (Hum) e quella dei sovratoni acuti. Un valore superiore a 1.0x significa che gli armonici brillanti sfumano lasciando vibrare a lungo il cuore profondo della campana."
            )
        )

        GuideSectionCard(
            title = "5. Stabilità, Profondità, Potenza e Battimento (Wha-Wha)",
            items = listOf(
                "Wha-Wha Naturale (Battimento)" to "Nasce dalla leggera asimmetria fisica delle campane martellate a mano, che sdoppia una frequenza in due componenti vicine. Un battimento tra 0.5 Hz e 4.0 Hz favorisce il rilassamento (onde Alpha/Theta).",
                "Stabilità Intonativa" to "Indica quanto la nota resta ferma nel tempo senza slittamenti durante il decadimento o lo sfregamento.",
                "Profondità & Potenza del Suono" to "Valutano rispettivamente il peso energetico nella fascia sub-grave (35–180 Hz) e la proiezione acustica pulita (rapporto segnale/rumore HNR e sostenimento dinamico)."
            )
        )

        GuideSectionCard(
            title = "6. Tipologie Tradizionali ed Epoca",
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
                    color = Color(0xFFECEFF1)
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
    ElevatedCard(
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
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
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
            Text(String.format("%.1f", clamped) + "%", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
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
private fun ModalsBreakdownCard(partials: List<HarmonicPartial>) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Analisi degli Armonici e Rapporti Modali", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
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
                            text = String.format("%.2f", p.frequencyHz) + " Hz (" + String.format("%.2f", p.ratioToFundamental) + "x)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "432: " + p.noteName432 + " (" + String.format("%+.0f", p.centsDeviation432) + "c)  |  440: " + p.noteName440 + " (" + String.format("%+.0f", p.centsDeviation440) + "c)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = String.format("%+.1f", p.relativeDb) + " dB",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    val extras = buildList {
                        p.decayRt60Sec?.let { add("Sustain Selettivo RT60: " + String.format("%.1f", it) + " s") }
                        if (p.beatFrequencyHz != null && p.beatDepthPercent != null && p.beatDepthPercent >= 6.0) {
                            add("Wha-Wha: " + String.format("%.2f", p.beatFrequencyHz) + " Hz (" + String.format("%.0f", p.beatDepthPercent) + "%)")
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
    modifier: Modifier = Modifier
) {
    ElevatedCard(
        modifier = modifier,
        colors = CardDefaults.elevatedCardColors(
            containerColor = if (isCloser) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium)
            Text(note, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                text = String.format("%+.1f", cents) + " cents" + if (isCloser) " (Selezionato)" else "",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}package com.tibetsound.lab.ui.screens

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
    onResetSessionClick: () -> Unit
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
                    text = "1. Tecnica di Eccitazione",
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
                    Column(modifier = Modifier.weight(1f)) {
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

                    Column(modifier = Modifier.weight(1.2f)) {
                        Text("Durata Rilevazione", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(15, 30, 45, 60).forEach { sec ->
                                FilterChip(
                                    selected = testDurationSec == sec,
                                    onClick = { if (!isRecording) onDurationChange(sec) },
                                    label = { Text(sec.toString() + "s", style = MaterialTheme.typography.labelSmall) }
                                )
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
                val progress = (telemetry.elapsedSec / testDurationSec.toFloat()).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { progress },
                    color = BronzeGold,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
                Button(
                    onClick = onStopEarlyClick,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Spegni Microfono e Fissa Risultati (-" + String.format("%.0f", telemetry.remainingSec) + "s)",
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
                    text = "Avvia Rilevazione " + selectedMode.label + " (" + testDurationSec + "s)",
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

        // Griglia temporale orizzontale (scorrimento dall'alto verso il basso)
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

                // frames.last() è l'istante più recente -> disegnato in alto (rowIdx = 0)
                // I frame precedenti scivolano progressivamente verso il basso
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

        // Indicatori verticali dei picchi F0, F1, F2 allineati al Grafico 1 (Spettro)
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
        // Selettore rapido del livello di severità del Sustain anche dentro il Report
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
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                        Column {
                            Text("VALUTAZIONE COMBINATA (A + B)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            Text(comb.overallTier, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = "Percussione: " + comb.percussionScore + "/100  •  Sfregamento: " + comb.rimmingScore + "/100",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    Text(comb.combinedTechnicalVerdict, style = MaterialTheme.typography.bodyMedium)
                    comb.mergedAspects.forEach { asp ->
                        AspectScoreItem(asp)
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
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Valutazione Diversificata per Singolo Parametro", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    HorizontalDivider()
                    qualityReport.aspectEvaluations.forEach { aspect ->
                        AspectScoreItem(aspect)
                    }
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TuningComparisonCard(
                title = "Diapason 432 Hz",
                note = analysis.noteName432,
                cents = analysis.centsDeviation432,
                isCloser = analysis.preferredReference == TuningReference.HZ_432,
                modifier = Modifier.weight(1f)
            )
            TuningComparisonCard(
                title = "Standard 440 Hz",
                note = analysis.noteName440,
                cents = analysis.centsDeviation440,
                isCloser = analysis.preferredReference == TuningReference.HZ_440,
                modifier = Modifier.weight(1f)
            )
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Misure Strumentali Analitiche", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                HorizontalDivider()
                MetricRow("Frequenza Base (Hum F0)", String.format("%.2f", analysis.fundamentalHz) + " Hz")
                if (analysis.secondaryHz > 0.0) {
                    MetricRow("Frequenza Secondaria (Prime F1)", String.format("%.2f", analysis.secondaryHz) + " Hz")
                }
                if (analysis.tertiaryHz > 0.0) {
                    MetricRow("Terza Frequenza (Tierce F2)", String.format("%.2f", analysis.tertiaryHz) + " Hz")
                }
                MetricRow("Stabilità Intonativa", "±" + String.format("%.1f", analysis.fundamentalStabilityCents) + " cents")
                MetricRow("Indice Profondità Sonora", analysis.soundDepthIndex.toInt().toString() + "/100")
                MetricRow("Consonanza Modale", analysis.modalConsonanceIndex.toInt().toString() + "/100")
                MetricRow("Durata ISO T20 / RT60", String.format("%.1f", analysis.sustainT20Sec) + " s / " + String.format("%.1f", analysis.sustainRt60Sec) + " s")
                MetricRow("Schroeder EDT / Sustain Selettivo", String.format("%.1f", analysis.schroederEdtSec) + " s / " + String.format("%.2f", analysis.selectiveSustainRatio) + "x")
                MetricRow("Battimento (Wha-Wha)", String.format("%.2f", analysis.beatFrequencyHz) + " Hz (" + String.format("%.0f", analysis.beatModulationDepthPercent) + "%)")
                MetricRow("Harmonic-to-Noise (HNR)", String.format("%.1f", analysis.harmonicToNoiseRatioDb) + " dB")
            }
        }

        SpectralEnergyDistributionCard(bandBalance = analysis.bandBalance)

        if (analysis.partials.isNotEmpty()) {
            ModalsBreakdownCard(partials = analysis.partials)
        }

        Text("Istantanea Finale del Punto Ottimale", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        RealTimeChartsDashboard(
            telemetry = analysis.optimalSnapshot,
            isFrozen = true,
            analysisForComments = analysis,
            oscilloscopeCycles = oscilloscopeCycles,
            onCyclesChange = onCyclesChange
        )

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Commento Tecnico Professionale", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(qualityReport.fullDiagnosisItalian, style = MaterialTheme.typography.bodyMedium)
            }
        }

        Button(
            onClick = onExportPdfClick,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.PictureAsPdf, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Genera Certificato Acustico PDF")
        }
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

    val baseNote = if (analysis.preferredReference == TuningReference.HZ_432) {
        analysis.noteName432
    } else {
        analysis.noteName440
    }
    val secPartial = analysis.partials.firstOrNull { it.index == 2 }
    val secNote = secPartial?.let {
        if (analysis.preferredReference == TuningReference.HZ_432) it.noteName432 else it.noteName440
    }

    val scoreStabilita = (qualityReport.pitchStabilityScore / 10.0).coerceIn(0.0, 10.0)
    val scoreDurata = (qualityReport.sustainBalanceScore / 10.0).coerceIn(0.0, 10.0)
    val scoreArmonici = (((qualityReport.modalRichnessScore * 0.55) + (analysis.modalConsonanceIndex * 0.45)) / 10.0)
        .coerceIn(0.0, 10.0)
    val scoreProfondita = (analysis.soundDepthIndex / 10.0).coerceIn(0.0, 10.0)
    val scorePotenza = (((analysis.harmonicToNoiseRatioDb.coerceIn(5.0, 42.0) / 42.0) * 6.5) +
        ((analysis.sustainRt60Sec.coerceIn(4.0, 45.0) / 45.0) * 3.5))
        .coerceIn(0.0, 10.0)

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
                        color = Color(0xFFB0BEC5)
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
                            color = Color(0xFFB0BEC5),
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
                            color = Color(0xFFB0BEC5),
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
                            text = String.format("%.2f", analysis.fundamentalHz) + " Hz",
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
                            text = "FREQUENZA SECONDARIA (F1)",
                            style = MaterialTheme.typography.labelSmall,
                            color = TealCyan,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (analysis.secondaryHz > 0.0) {
                                String.format("%.2f", analysis.secondaryHz) + " Hz"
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
            SummaryTenScaleRow("Potenza del suono", scorePotenza, Color(0xFFFFAB91))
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
                text = String.format("%.1f", clamped) + " / 10",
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
                .background(Color(0xFF263238))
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
                    text = "Parametri e Guida all'Utilizzo",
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
                    text = "Protocollo strumentale per l'analisi spettrale, modale e organologica delle campane tibetane.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFCFD8DC)
                )
            }
        }

        GuideSectionCard(
            title = "1. Tecniche di Eccitazione: Percussione vs. Sfregamento",
            items = listOf(
                "A) Percussione (Colpo con battente)" to "Rivela la risposta impulsiva dello strumento: l'attacco, l'ampiezza dei sovratoni iniziali, la durata della coda (RT60) e la sopravvivenza dell'onda fondamentale grave (Hum). Ideale per il radicamento e la scansione energetica.",
                "B) Sfregamento (Rim / Canto continuo)" to "Eccita in modo sostenuto i modi vibrazionali del bordo, mettendo in luce la stabilità intonativa, la cantabilità della lega e l'ampiezza del battimento naturale (Wha-Wha).",
                "Valutazione Combinata (0–100)" to "Sintetizza entrambe le tecniche verificando anche la coerenza di frequenza tra il suono percosso e quello sfregato."
            )
        )

        GuideSectionCard(
            title = "2. Intonazione e Diapason (432 Hz vs. 440 Hz)",
            items = listOf(
                "Diapason 432 Hz (Predefinito)" to "Riferimento naturale privilegiato nelle pratiche meditative e di Sound Healing per la sua morbidezza timbrica e risonanza somatica.",
                "Standard 440 Hz" to "Riferimento internazionale impiegato per l'abbinamento con strumenti acustici occidentali o orchestrali.",
                "Scostamento in Cents (±50c)" to "Un semitono equivale a 100 cents. Uno scarto entro ±10 cents indica un'intonazione molto centrata; scarti maggiori creano interessanti battimenti binaurali se abbinati ad altre campane."
            )
        )

        GuideSectionCard(
            title = "3. Struttura Modale e Armonici della Campana",
            items = listOf(
                "Frequenza Base (Hum - F0)" to "È la nota più grave e profonda della campana, percepita fisicamente dal corpo e responsabile della sensazione di radicamento.",
                "Frequenza Secondaria (Prime - F1)" to "Il primo grande sovratono (tipicamente intorno a 2.6x – 2.9x la fondamentale nelle campane antiche martellate a mano).",
                "Terza Frequenza (Tierce - F2) e Modi Superiori" to "Arricchiscono la brillantezza e l'aura armonica dello strumento (rapporti intorno a 5.4x e 8.9x).",
                "Consonanza Modale (0–100)" to "Misura quanto i rapporti tra i parziali della campana si avvicinano a intervalli musicalmente armoniosi e privi di asprezze."
            )
        )

        GuideSectionCard(
            title = "4. Durata del Suono, Schroeder EDT e Sustain Selettivo",
            items = listOf(
                "Curva di Schroeder & ISO T20" to "Metodo acustico normato (ISO 3382) che integra l'energia sonora all'indietro per misurare con precisione il tempo necessario affinché il suono decada di 20 dB (T20) o 60 dB (RT60).",
                "Sustain Selettivo" to "Indica il rapporto tra la durata della fondamentale grave (Hum) e quella dei sovratoni acuti. Un valore superiore a 1.0x significa che gli armonici brillanti sfumano lasciando vibrare a lungo il cuore profondo della campana."
            )
        )

        GuideSectionCard(
            title = "5. Stabilità, Profondità, Potenza e Battimento (Wha-Wha)",
            items = listOf(
                "Wha-Wha Naturale (Battimento)" to "Nasce dalla leggera asimmetria fisica delle campane martellate a mano, che sdoppia una frequenza in due componenti vicine. Un battimento tra 0.5 Hz e 4.0 Hz favorisce il rilassamento (onde Alpha/Theta).",
                "Stabilità Intonativa" to "Indica quanto la nota resta ferma nel tempo senza slittamenti durante il decadimento o lo sfregamento.",
                "Profondità & Potenza del Suono" to "Valutano rispettivamente il peso energetico nella fascia sub-grave (35–180 Hz) e la proiezione acustica pulita (rapporto segnale/rumore HNR e sostenimento dinamico)."
            )
        )

        GuideSectionCard(
            title = "6. Tipologie Tradizionali ed Epoca",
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
                    color = Color(0xFFECEFF1)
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
    ElevatedCard(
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
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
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
            Text(String.format("%.1f", clamped) + "%", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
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
private fun ModalsBreakdownCard(partials: List<HarmonicPartial>) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Analisi degli Armonici e Rapporti Modali", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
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
                            text = String.format("%.2f", p.frequencyHz) + " Hz (" + String.format("%.2f", p.ratioToFundamental) + "x)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "432: " + p.noteName432 + " (" + String.format("%+.0f", p.centsDeviation432) + "c)  |  440: " + p.noteName440 + " (" + String.format("%+.0f", p.centsDeviation440) + "c)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = String.format("%+.1f", p.relativeDb) + " dB",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    val extras = buildList {
                        p.decayRt60Sec?.let { add("Sustain Selettivo RT60: " + String.format("%.1f", it) + " s") }
                        if (p.beatFrequencyHz != null && p.beatDepthPercent != null && p.beatDepthPercent >= 6.0) {
                            add("Wha-Wha: " + String.format("%.2f", p.beatFrequencyHz) + " Hz (" + String.format("%.0f", p.beatDepthPercent) + "%)")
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
    modifier: Modifier = Modifier
) {
    ElevatedCard(
        modifier = modifier,
        colors = CardDefaults.elevatedCardColors(
            containerColor = if (isCloser) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium)
            Text(note, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                text = String.format("%+.1f", cents) + " cents" + if (isCloser) " (Selezionato)" else "",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun MetricRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}
