package com.tibetsound.lab.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tibetsound.lab.domain.scoring.QualityReport
import com.tibetsound.lab.dsp.AcousticAnalysisResult
import com.tibetsound.lab.dsp.TuningReference

@Composable
fun AnalyzerScreen(
    liveSpectrum: List<Float>,
    liveRmsDb: Double,
    noiseFloorDb: Double,
    isCalibrating: Boolean,
    isRecording: Boolean,
    onCalibrateClick: () -> Unit,
    onRecordClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Laboratorio Acustico",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Soglia Rumore Ambientale", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = "Noise Floor: ${String.format("%.1f", noiseFloorDb)} dBFS | Live: ${String.format("%.1f", liveRmsDb)} dBFS",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onCalibrateClick,
                    enabled = !isCalibrating && !isRecording
                ) {
                    Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isCalibrating) "Calibrazione..." else "Calibra (2s)")
                }
            }
        }

        ElevatedCard(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF141E26))
                    .padding(12.dp)
            ) {
                LiveFftCanvas(spectrumPoints = liveSpectrum, modifier = Modifier.fillMaxSize())
                Text(
                    text = "SPETTRO FFT LOGARITMICO (60 Hz - 6 kHz)",
                    color = Color(0xFF90A4AE),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.TopStart)
                )
            }
        }

        Button(
            onClick = onRecordClick,
            enabled = !isCalibrating && !isRecording,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(
                imageVector = if (isRecording) Icons.Default.GraphicEq else Icons.Default.Mic,
                contentDescription = null
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = if (isRecording) "Acquisizione ed Analisi DSP in corso..." else "Registra e Analizza Campana (14s)",
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

@Composable
fun LiveFftCanvas(spectrumPoints: List<Float>, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        if (spectrumPoints.size < 2) return@Canvas
        val w = size.width
        val h = size.height

        for (i in 1..3) {
            val y = h * i / 4f
            drawLine(
                color = Color.White.copy(alpha = 0.08f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1f
            )
        }

        val strokePath = Path()
        val fillPath = Path()
        fillPath.moveTo(0f, h)

        for (i in spectrumPoints.indices) {
            val x = w * i / (spectrumPoints.size - 1)
            val y = h - (spectrumPoints[i].coerceIn(0f, 1f) * (h * 0.85f))
            if (i == 0) strokePath.moveTo(x, y) else strokePath.lineTo(x, y)
            fillPath.lineTo(x, y)
        }
        fillPath.lineTo(w, h)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFFD4AF37).copy(alpha = 0.45f), Color.Transparent)
            )
        )
        drawPath(
            path = strokePath,
            color = Color(0xFFFFD54F),
            style = Stroke(width = 2.5.dp.toPx())
        )
    }
}

@Composable
fun AcousticReportScreen(
    analysis: AcousticAnalysisResult,
    qualityReport: QualityReport,
    onExportPdfClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Text(
                        text = "${qualityReport.totalScore}/100",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
                Column {
                    Text(qualityReport.qualityTier, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Acustica: ${qualityReport.acousticSubScore}/100  •  Artigianato: ${qualityReport.craftsmanshipSubScore}/100",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TuningComparisonCard(
                title = "Standard 440 Hz",
                note = analysis.noteName440,
                cents = analysis.centsDeviation440,
                isCloser = analysis.closerReference == TuningReference.HZ_440,
                modifier = Modifier.weight(1f)
            )
            TuningComparisonCard(
                title = "Diapason 432 Hz",
                note = analysis.noteName432,
                cents = analysis.centsDeviation432,
                isCloser = analysis.closerReference == TuningReference.HZ_432,
                modifier = Modifier.weight(1f)
            )
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Metriche Spettrali e Temporali", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                HorizontalDivider()
                MetricRow("Frequenza Fondamentale", "${String.format("%.2f", analysis.fundamentalHz)} Hz")
                MetricRow("Sustain Stimato (RT60)", "${String.format("%.1f", analysis.sustainRt60Sec)} s")
                MetricRow("Battimenti Acustici", "${String.format("%.2f", analysis.beatFrequencyHz)} Hz (${String.format("%.0f", analysis.beatModulationDepthPercent)}%)")
                MetricRow("Tecnica Rilevata", analysis.detectedExcitationMode.name)
                MetricRow("Harmonic-to-Noise (HNR)", "${String.format("%.1f", analysis.harmonicToNoiseRatioDb)} dB")
            }
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Diagnosi Organologica e Acustica", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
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
                text = "${String.format("%+.1f", cents)} cents" + if (isCloser) " (Più affine)" else "",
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
