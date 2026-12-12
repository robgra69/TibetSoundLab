package com.tibetsound.lab.domain.scoring

import com.tibetsound.lab.dsp.AcousticAnalysisResult
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.min

@Serializable
enum class CraftsmanshipType(val label: String, val basePoints: Double) {
    HAND_HAMMERED("Martellata a mano tradizionale", 45.0),
    SEMI_HANDCRAFTED("Lavorazione artigianale mista", 30.0),
    LATHE_TURNED("Tornita a macchina", 18.0),
    CAST_INDUSTRIAL("Fusa / Stampata industriale", 12.0)
}

@Serializable
enum class AlloyType(val label: String, val basePoints: Double) {
    SEVEN_METALS_BRONZE("Bronzo tradizionale (7 metalli)", 35.0),
    KANSA_HIGH_TIN("Bronzo Kansa (alto tenore di stagno)", 35.0),
    STANDARD_BELL_BRONZE("Bronzo per campane standard", 26.0),
    QUARTZ_CRYSTAL("Cristallo di quarzo", 30.0),
    BRASS("Ottone commerciale", 14.0),
    OTHER("Altra lega / Non specificata", 20.0)
}

@Serializable
data class QualityReport(
    val totalScore: Int,
    val acousticSubScore: Int,
    val craftsmanshipSubScore: Int,
    val qualityTier: String,
    val strengths: List<String>,
    val criticalities: List<String>,
    val fullDiagnosisItalian: String
)

object QualityScorer {

    fun evaluate(
        acoustic: AcousticAnalysisResult,
        diameterMm: Double,
        weightGrams: Double,
        craftsmanship: CraftsmanshipType,
        alloy: AlloyType
    ): QualityReport {
        val strengths = mutableListOf<String>()
        val criticalities = mutableListOf<String>()

        val safeDiameter = if (diameterMm > 40.0) diameterMm else 180.0
        val expectedRt60 = (0.14 * safeDiameter).coerceIn(8.0, 55.0)
        val sustainRatio = (acoustic.sustainRt60Sec / expectedRt60).coerceIn(0.0, 1.15)
        val sustainPoints = (min(1.0, sustainRatio) * 35.0)

        if (sustainRatio >= 0.90) {
            strengths.add("Decadimento (RT60 = ${String.format("%.1f", acoustic.sustainRt60Sec)} s) eccellente in rapporto al diametro (${safeDiameter.toInt()} mm).")
        } else if (sustainRatio < 0.55) {
            criticalities.add("Sustain ridotto (${String.format("%.1f", acoustic.sustainRt60Sec)} s) rispetto alle dimensioni della campana.")
        }

        val partialCountScore = when (acoustic.partials.size) {
            in 4..8 -> 13.0
            3 -> 10.0
            2 -> 6.0
            else -> 3.0
        }
        val hnrScore = ((acoustic.harmonicToNoiseRatioDb - 5.0) / 25.0).coerceIn(0.0, 1.0) * 12.0
        val harmonicPoints = partialCountScore + hnrScore

        if (acoustic.partials.size >= 4 && acoustic.harmonicToNoiseRatioDb >= 18.0) {
            strengths.add("Spettro ricco con ${acoustic.partials.size} parziali nitide e ottimo rapporto segnale/rumore (${String.format("%.1f", acoustic.harmonicToNoiseRatioDb)} dB).")
        } else if (acoustic.partials.size <= 2) {
            criticalities.add("Spettro povero di sovratoni superiori: timbro monodimensionale.")
        }

        val purityBase = (1.0 - (acoustic.spectralFlatness / 0.35).coerceIn(0.0, 1.0)) * 25.0
        val purityPoints = if (acoustic.hasMetallicBuzzOrCrack) {
            criticalities.add(acoustic.buzzDiagnosticNote)
            (purityBase - 16.0).coerceAtLeast(0.0)
        } else {
            strengths.add("Timbro puro e privo di ronzii metallici spurii o vibrazioni parassite.")
            purityBase
        }

        val beatPoints = when {
            acoustic.beatModulationDepthPercent < 8.0 -> 13.5
            acoustic.beatFrequencyHz in 0.4..4.2 -> {
                strengths.add("Battimenti lenti e regolari (${String.format("%.2f", acoustic.beatFrequencyHz)} Hz), ideali per meditazione e Sound Healing.")
                15.0
            }
            acoustic.beatFrequencyHz in 4.2..8.5 -> 11.5
            else -> {
                criticalities.add("Battimento rapido (${String.format("%.2f", acoustic.beatFrequencyHz)} Hz) che può risultare affaticante all'ascolto prolungato.")
                5.0
            }
        }

        val acousticScore = (sustainPoints + harmonicPoints + purityPoints + beatPoints).coerceIn(0.0, 100.0)

        val craftPts = craftsmanship.basePoints
        val alloyPts = alloy.basePoints

        val expectedWeight = 0.024 * safeDiameter * safeDiameter
        val weightRatio = if (weightGrams > 0 && expectedWeight > 0) weightGrams / expectedWeight else 1.0
        val structuralPts = when {
            weightRatio in 0.70..1.45 -> 20.0
            weightRatio in 0.50..1.75 -> 14.0
            else -> 8.0
        }

        if (craftsmanship == CraftsmanshipType.HAND_HAMMERED) {
            strengths.add("Manifattura artigianale martellata a mano con alta complessità strutturale.")
        } else if (craftsmanship == CraftsmanshipType.CAST_INDUSTRIAL) {
            criticalities.add("Produzione industriale fusa/stampata: minore complessità armonica rispetto ai pezzi forgiati.")
        }

        val craftScore = (craftPts + alloyPts + structuralPts).coerceIn(0.0, 100.0)
        val finalScore = (0.70 * acousticScore + 0.30 * craftScore).toInt().coerceIn(0, 100)

        val tier = when (finalScore) {
            in 90..100 -> "Eccellenza / Collezionismo Museale"
            in 75..89 -> "Professionale Sound Healing"
            in 60..74 -> "Buona / Uso Personale Avanzato"
            in 45..59 -> "Discreta / Uso Base"
            else -> "Bassa Qualità o con Difetti Acustici"
        }

        val tuningNote = if (abs(acoustic.centsDeviation432) < abs(acoustic.centsDeviation440)) {
            "Intonazione naturalmente più prossima al riferimento 432 Hz (${acoustic.noteName432}, ${String.format("%+.1f", acoustic.centsDeviation432)} cents)."
        } else {
            "Intonazione naturalmente più prossima allo standard 440 Hz (${acoustic.noteName440}, ${String.format("%+.1f", acoustic.centsDeviation440)} cents)."
        }

        val diagnosis = buildString {
            append("Valutazione complessiva: $finalScore/100 ($tier). ")
            append("Fondamentale rilevata a ${String.format("%.2f", acoustic.fundamentalHz)} Hz. ")
            append("$tuningNote ")
            if (strengths.isNotEmpty()) {
                append("Punti di forza: ${strengths.joinToString(" ")} ")
            }
            if (criticalities.isNotEmpty()) {
                append("Aspetti critici: ${criticalities.joinToString(" ")}")
            }
        }.trim()

        return QualityReport(
            totalScore = finalScore,
            acousticSubScore = acousticScore.toInt(),
            craftsmanshipSubScore = craftScore.toInt(),
            qualityTier = tier,
            strengths = strengths,
            criticalities = criticalities,
            fullDiagnosisItalian = diagnosis
        )
    }
}
