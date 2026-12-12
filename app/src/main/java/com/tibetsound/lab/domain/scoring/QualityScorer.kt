package com.tibetsound.lab.domain.scoring

import com.tibetsound.lab.dsp.AcousticAnalysisResult
import com.tibetsound.lab.dsp.TuningReference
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
data class AspectEvaluation(
    val aspectName: String,
    val score: Int, // 0..100
    val technicalComment: String
)

@Serializable
data class QualityReport(
    val totalScore: Int,
    val acousticSubScore: Int,
    val craftsmanshipSubScore: Int,
    val qualityTier: String,
    val strengths: List<String>,
    val criticalities: List<String>,
    val fullDiagnosisItalian: String,
    val sustainBalanceScore: Int = 0,
    val modalRichnessScore: Int = 0,
    val pitchStabilityScore: Int = 0,
    val aspectEvaluations: List<AspectEvaluation> = emptyList()
)

@Serializable
data class CombinedModeEvaluation(
    val percussionScore: Int,
    val rimmingScore: Int,
    val combinedScore: Int,
    val overallTier: String,
    val percussionSummary: String,
    val rimmingSummary: String,
    val combinedTechnicalVerdict: String,
    val mergedAspects: List<AspectEvaluation>
)

object QualityScorer {

    fun evaluate(
        acoustic: AcousticAnalysisResult,
        diameterMm: Double,
        weightGrams: Double,
        craftsmanship: CraftsmanshipType,
        alloy: AlloyType,
        heightMm: Double = 0.0,
        rimThicknessMm: Double = 0.0
    ): QualityReport {
        val strengths = mutableListOf<String>()
        val criticalities = mutableListOf<String>()

        // 1. Intonazione e Frequenze Base / Secondaria (Diapason 432 Hz vs 440 Hz)
        val activeCents = if (acoustic.preferredReference == TuningReference.HZ_432) {
            acoustic.centsDeviation432
        } else {
            acoustic.centsDeviation440
        }
        val activeNote = if (acoustic.preferredReference == TuningReference.HZ_432) {
            acoustic.noteName432
        } else {
            acoustic.noteName440
        }
        val tuningScore = (100.0 - abs(activeCents) * 1.6).toInt().coerceIn(20, 100)
        val tuningComment = buildString {
            append("Fondamentale (Hum) a ${String.format("%.2f", acoustic.fundamentalHz)} Hz ")
            append("(${activeNote}, scarto ${String.format("%+.1f", activeCents)} cents su diapason ${acoustic.preferredReference.label}). ")
            if (acoustic.secondaryHz > 0.0) {
                append("Frequenza secondaria (Prime) a ${String.format("%.2f", acoustic.secondaryHz)} Hz ")
                append("(rapporto ${String.format("%.2f", acoustic.secondaryHz / acoustic.fundamentalHz)}x).")
            }
        }

        // 2. Stabilità e Profondità del Suono
        val stabilityScore = when {
            acoustic.fundamentalStabilityCents <= 2.0 -> 96
            acoustic.fundamentalStabilityCents <= 4.5 -> 84
            acoustic.fundamentalStabilityCents <= 8.0 -> 68
            else -> 48
        }
        val depthScore = acoustic.soundDepthIndex.toInt().coerceIn(0, 100)
        val stabilityAndDepthScore = ((stabilityScore * 0.50) + (depthScore * 0.50)).toInt().coerceIn(0, 100)
        val stabilityDepthComment = buildString {
            append("Deriva intonativa contenuta entro ±${String.format("%.1f", acoustic.fundamentalStabilityCents)} cents. ")
            append("Indice di profondità sonora: $depthScore/100 (energia sub-grave ${String.format("%.0f", acoustic.bandBalance.subWarmthPercent)}%, ")
            append("corpo ${String.format("%.0f", acoustic.bandBalance.bodyMidPercent)}%).")
        }

        // 3. Armonici, Consonanza Modale e Wha-Wha
        val modalConsScore = acoustic.modalConsonanceIndex.toInt().coerceIn(0, 100)
        val beatBonus = when {
            acoustic.beatModulationDepthPercent < 8.0 -> 82
            acoustic.beatFrequencyHz in 0.4..4.2 -> 95
            acoustic.beatFrequencyHz in 4.2..8.5 -> 78
            else -> 45
        }
        val harmonicConsonanceScore = ((modalConsScore * 0.65) + (beatBonus * 0.35)).toInt().coerceIn(0, 100)
        val harmonicComment = buildString {
            append("Rilevate ${acoustic.partials.size} parziali modali con consonanza interna di $modalConsScore/100 ")
            append("(inarmonicità media ${String.format("%.1f", acoustic.inharmonicityIndex)} cents). ")
            append("Modulazione Wha-Wha: ${String.format("%.2f", acoustic.beatFrequencyHz)} Hz ")
            append("(profondità ${String.format("%.0f", acoustic.beatModulationDepthPercent)}%).")
        }

        // 4. Durata del Suono (Schroeder EDT / ISO T20) e Sustain Selettivo
        val safeDiameter = if (diameterMm > 40.0) diameterMm else 200.0
        val expectedRt60 = (0.145 * safeDiameter).coerceIn(10.0, 65.0)
        val sustainRatio = (acoustic.sustainRt60Sec / expectedRt60).coerceIn(0.0, 1.25)
        val selectiveBonus = (min(acoustic.selectiveSustainRatio, 1.5) / 1.5) * 20.0
        val durationScore = (min(1.0, sustainRatio) * 80.0 + selectiveBonus).toInt().coerceIn(0, 100)
        val durationComment = buildString {
            append("Decay ISO T20 = ${String.format("%.1f", acoustic.sustainT20Sec)} s, ")
            append("RT60 = ${String.format("%.1f", acoustic.sustainRt60Sec)} s ")
            append("(Schroeder EDT = ${String.format("%.1f", acoustic.schroederEdtSec)} s). ")
            append(
                if (acoustic.selectiveSustainRatio >= 1.05)
                    "Sustain selettivo eccellente (${String.format("%.2f", acoustic.selectiveSustainRatio)}x): la fondamentale sopravvive più a lungo dei sovratoni."
                else
                    "Sustain selettivo bilanciato (${String.format("%.2f", acoustic.selectiveSustainRatio)}x)."
            )
        }

        val aspects = listOf(
            AspectEvaluation("Frequenza Base / Secondaria (${acoustic.preferredReference.label})", tuningScore, tuningComment),
            AspectEvaluation("Stabilità Intonativa & Profondità", stabilityAndDepthScore, stabilityDepthComment),
            AspectEvaluation("Consonanza Modale & Battimenti (Wha-Wha)", harmonicConsonanceScore, harmonicComment),
            AspectEvaluation("Durata (ISO T20 / Schroeder) & Sustain Selettivo", durationScore, durationComment)
        )

        if (durationScore >= 82) strengths.add("Ottima persistenza sonora (RT60 ${String.format("%.1f", acoustic.sustainRt60Sec)} s) e sustain selettivo della fondamentale.")
        else if (durationScore < 55) criticalities.add("Decadimento rapido rispetto al diametro della campana.")

        if (harmonicConsonanceScore >= 80) strengths.add("Elevata consonanza modale ($modalConsScore/100) e battimenti binaurali armoniosi.")
        if (stabilityScore >= 85) strengths.add("Notevole stabilità di frequenza (±${String.format("%.1f", acoustic.fundamentalStabilityCents)} cents).")

        val purityPenalty = if (acoustic.hasMetallicBuzzOrCrack) {
            criticalities.add(acoustic.buzzDiagnosticNote)
            16.0
        } else {
            strengths.add("Assenza di spurie metalliche o battimenti aspri.")
            0.0
        }

        val acousticScore = (
            tuningScore * 0.22 +
            stabilityAndDepthScore * 0.26 +
            harmonicConsonanceScore * 0.26 +
            durationScore * 0.26 -
            purityPenalty
        ).coerceIn(0.0, 100.0)

        val expectedWeight = 0.024 * safeDiameter * safeDiameter
        val weightRatio = if (weightGrams > 0 && expectedWeight > 0) weightGrams / expectedWeight else 1.0
        var structuralPts = when {
            weightRatio in 0.70..1.45 -> 16.0
            weightRatio in 0.50..1.75 -> 11.0
            else -> 6.0
        }
        if (heightMm > 20.0 && (heightMm / safeDiameter) in 0.36..0.62) structuralPts += 2.0
        if (rimThicknessMm in 1.8..8.5) structuralPts += 2.0

        val craftScore = (craftsmanship.basePoints + alloy.basePoints + structuralPts).coerceIn(0.0, 100.0)
        val finalScore = (0.78 * acousticScore + 0.22 * craftScore).toInt().coerceIn(0, 100)

        val tier = when (finalScore) {
            in 90..100 -> "Eccellenza Strumentale / Da Concerto"
            in 78..89 -> "Professionale Sound Healing"
            in 64..77 -> "Buona / Uso Meditativo Avanzato"
            in 50..63 -> "Discreta / Uso Base"
            else -> "Critica / Con Difetti Acustici"
        }

        val diagnosis = buildString {
            append("Valutazione ${acoustic.detectedExcitationMode.label}: $finalScore/100 ($tier). ")
            append("Base F0 = ${String.format("%.2f", acoustic.fundamentalHz)} Hz (${activeNote}, ${String.format("%+.1f", activeCents)}c @ ${acoustic.preferredReference.label}). ")
            if (strengths.isNotEmpty()) append("Punti di forza: ${strengths.joinToString(" ")} ")
            if (criticalities.isNotEmpty()) append("Criticità: ${criticalities.joinToString(" ")}")
        }.trim()

        return QualityReport(
            totalScore = finalScore,
            acousticSubScore = acousticScore.toInt(),
            craftsmanshipSubScore = craftScore.toInt(),
            qualityTier = tier,
            strengths = strengths,
            criticalities = criticalities,
            fullDiagnosisItalian = diagnosis,
            sustainBalanceScore = durationScore,
            modalRichnessScore = harmonicConsonanceScore,
            pitchStabilityScore = stabilityScore,
            aspectEvaluations = aspects
        )
    }

    /**
     * Combina i risultati delle due modalità (Percussione + Sfregamento) in un giudizio unico 0-100.
     */
    fun evaluateCombinedModes(
        percussion: AcousticAnalysisResult,
        percussionReport: QualityReport,
        rimming: AcousticAnalysisResult,
        rimmingReport: QualityReport
    ): CombinedModeEvaluation {
        val pScore = percussionReport.totalScore
        val rScore = rimmingReport.totalScore

        // Verifica coerenza frequenziale tra colpo e sfregamento
        val freqShiftCents = abs(1200.0 * kotlin.math.log2(rimming.fundamentalHz / maxOf(1.0, percussion.fundamentalHz)))
        val coherenceBonus = if (freqShiftCents <= 12.0) 3.0 else 0.0

        val combined = (pScore * 0.52 + rScore * 0.48 + coherenceBonus).toInt().coerceIn(0, 100)
        val tier = when (combined) {
            in 90..100 -> "Eccellenza Completa (Percussione + Sfregamento)"
            in 78..89 -> "Strumento Professionale Polivalente"
            in 64..77 -> "Buona Risposta Duale"
            else -> "Risposta Sbilanciata tra Colpo e Sfregamento"
        }

        val mergedAspects = listOf(
            AspectEvaluation(
                aspectName = "Risposta Percussiva (Attacco & Sustain ISO T20)",
                score = pScore,
                technicalComment = "RT60 = ${String.format("%.1f", percussion.sustainRt60Sec)} s, Schroeder EDT = ${String.format("%.1f", percussion.schroederEdtSec)} s, Consonanza modale ${percussion.modalConsonanceIndex.toInt()}/100."
            ),
            AspectEvaluation(
                aspectName = "Risposta allo Sfregamento (Stabilità & Cantabilità)",
                score = rScore,
                technicalComment = "Stabilità intonativa ±${String.format("%.1f", rimming.fundamentalStabilityCents)} cents, Wha-Wha ${String.format("%.2f", rimming.beatFrequencyHz)} Hz, HNR ${String.format("%.1f", rimming.harmonicToNoiseRatioDb)} dB."
            ),
            AspectEvaluation(
                aspectName = "Coerenza Timbrica tra le Due Tecniche",
                score = (100 - (freqShiftCents * 1.5).toInt()).coerceIn(30, 100),
                technicalComment = if (freqShiftCents <= 15.0)
                    "La fondamentale resta perfettamente centrata in entrambe le tecniche (scarto ${String.format("%.1f", freqShiftCents)} cents)."
                else
                    "Lo sfregamento eccita maggiormente il registro superiore rispetto alla percussione (scarto ${String.format("%.0f", freqShiftCents)} cents)."
            )
        )

        val verdict = buildString {
            append("Giudizio Combinato: $combined/100 ($tier). ")
            append("In percussione lo strumento esprime una fondamentale a ${String.format("%.2f", percussion.fundamentalHz)} Hz con decadimento RT60 di ${String.format("%.1f", percussion.sustainRt60Sec)} s; ")
            append("nello sfregamento mantiene una stabilità di ±${String.format("%.1f", rimming.fundamentalStabilityCents)} cents ")
            append("con battimento Wha-Wha di ${String.format("%.2f", rimming.beatFrequencyHz)} Hz. ")
            append(
                if (abs(pScore - rScore) <= 10)
                    "Strumento estremamente equilibrato, adatto sia per colpi singoli di radicamento sia per canto continuo."
                else if (pScore > rScore)
                    "Rende al meglio nella percussione grazie alla lunga coda armonica."
                else
                    "Eccelle nello sfregamento continuo per ricchezza e fluidità di emissione."
            )
        }

        return CombinedModeEvaluation(
            percussionScore = pScore,
            rimmingScore = rScore,
            combinedScore = combined,
            overallTier = tier,
            percussionSummary = percussionReport.fullDiagnosisItalian,
            rimmingSummary = rimmingReport.fullDiagnosisItalian,
            combinedTechnicalVerdict = verdict,
            mergedAspects = mergedAspects
        )
    }
}
