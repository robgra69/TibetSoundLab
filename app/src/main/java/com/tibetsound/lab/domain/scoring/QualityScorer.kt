package com.tibetsound.lab.domain.scoring

import com.tibetsound.lab.dsp.AcousticAnalysisResult
import com.tibetsound.lab.dsp.ExcitationMode
import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

@Serializable
enum class EvaluationStrictness(
    val label: String,
    val shortLabel: String,
    val description: String,
    val sustainTargetMultiplier: Double,
    val scorePenaltyOffset: Double
) {
    STANDARD(
        label = "1. Normale",
        shortLabel = "Normale",
        description = "Scala leggermente attenuata (~18% più permissiva) per uso didattico e studio.",
        sustainTargetMultiplier = 0.82,
        scorePenaltyOffset = 0.0
    ),
    PROFESSIONAL(
        label = "2. Professionale (Oculata)",
        shortLabel = "Professionale",
        description = "Curva calibrata sui tempi reali T20 (-20 dB: 15s=25, 30s=50, 50s=75, 90s=90), Q-factor ed EDT.",
        sustainTargetMultiplier = 1.00,
        scorePenaltyOffset = 6.0
    ),
    MASTER(
        label = "3. Rigorosa (Severa)",
        shortLabel = "Rigorosa",
        description = "Taratura severa (+18% sui tempi richiesti) con controllo stretto su EDT e tenuta armonica.",
        sustainTargetMultiplier = 1.18,
        scorePenaltyOffset = 14.0
    )
}

@Serializable
enum class AlloyType(val label: String, val artisanalBonus: Int) {
    SEVEN_METALS_BRONZE("Bronzo 7 Metalli Tradizionale (Panchaloha)", 18),
    FIVE_METALS_BRONZE("Bronzo 5 Metalli", 14),
    BELL_METAL_HIGH_TIN("Bronzo Campana Alto Stagno (Kansa ~78/22)", 16),
    BRASS_CAST("Ottone Fuso", 6),
    QUARTZ_CRYSTAL("Quarzo / Cristallo", 10),
    OTHER("Altra Lega", 8)
}

@Serializable
enum class CraftsmanshipType(val label: String, val artisanalBonus: Int) {
    HAND_HAMMERED("Martellata a Mano (Antica / Tradizionale)", 20),
    HAND_FINISHED("Fusa e Rifinita a Mano", 14),
    MACHINE_SPUN("Tornita / Stampata a Macchina", 7),
    CAST_INDUSTRIAL("Fusa Industriale", 5)
}

@Serializable
data class AspectEvaluation(
    val aspectName: String,
    val score: Int,
    val technicalComment: String
)

@Serializable
data class QualityReport(
    val strictnessLevel: EvaluationStrictness = EvaluationStrictness.PROFESSIONAL,
    val totalScore: Int,
    val acousticSubScore: Int,
    val craftsmanshipSubScore: Int,
    val sustainBalanceScore: Int,
    val modalRichnessScore: Int,
    val pitchStabilityScore: Int,
    val qualityTier: String,
    val aspectEvaluations: List<AspectEvaluation>,
    val fullDiagnosisItalian: String
)

@Serializable
data class CombinedModeEvaluation(
    val combinedScore: Int,
    val percussionScore: Int,
    val rimmingScore: Int,
    val overallTier: String,
    val mergedAspects: List<AspectEvaluation>,
    val combinedTechnicalVerdict: String
)

object QualityScorer {

    private fun fmt1(v: Double): String = String.format(Locale.US, "%.1f", v)
    private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)
    private fun fmt0(v: Double): String = String.format(Locale.US, "%.0f", v)

    /**
     * Curva a tratti ancorata ai riferimenti T20 (-20 dB):
     * 0s -> 5 | 15s -> 25 | 30s -> 50 | 50s -> 75 | 90s -> 90 | >=125s -> 100
     */
    private fun computeAnchoredT20Score(effectiveT20Sec: Double): Double {
        return when {
            effectiveT20Sec <= 0.0 -> 5.0
            effectiveT20Sec < 15.0 -> 5.0 + (effectiveT20Sec / 15.0) * 20.0
            effectiveT20Sec < 30.0 -> 25.0 + ((effectiveT20Sec - 15.0) / 15.0) * 25.0
            effectiveT20Sec < 50.0 -> 50.0 + ((effectiveT20Sec - 30.0) / 20.0) * 25.0
            effectiveT20Sec < 90.0 -> 75.0 + ((effectiveT20Sec - 50.0) / 40.0) * 15.0
            effectiveT20Sec < 125.0 -> 90.0 + ((effectiveT20Sec - 90.0) / 35.0) * 10.0
            else -> 100.0
        }
    }

    fun evaluate(
        acoustic: AcousticAnalysisResult,
        diameterMm: Double = 210.0,
        weightGrams: Double = 1100.0,
        craftsmanship: CraftsmanshipType = CraftsmanshipType.HAND_HAMMERED,
        alloy: AlloyType = AlloyType.SEVEN_METALS_BRONZE,
        heightMm: Double = diameterMm * 0.45,
        rimThicknessMm: Double = 3.5,
        strictness: EvaluationStrictness = EvaluationStrictness.PROFESSIONAL
    ): QualityReport {
        val isRimming = acoustic.detectedExcitationMode == ExcitationMode.RIMMING

        // 1. Misura T20 (-20 dB) scalata in base al profilo di severità (1.00 = Professionale)
        // In sfregamento i tempi attesi sono naturalmente ~35% inferiori rispetto al colpo singolo
        val modeFactor = if (isRimming) 0.65 else 1.0
        val measuredT20 = acoustic.sustainT20Sec
        val normalizedT20 = measuredT20 / (strictness.sustainTargetMultiplier * modeFactor)
        val t20CurveScore = computeAnchoredT20Score(normalizedT20)

        // 2. Fattore di Qualità Intrinseco Q = 27.3 * f0 * (T20 / 20)
        // Normalizza l'efficienza vibratoria del metallo rispetto alla frequenza della campana
        val f0 = maxOf(acoustic.fundamentalHz, 40.0)
        val qFactor = 27.3 * f0 * (measuredT20 / 20.0)
        val qScore = when {
            qFactor >= 24000.0 -> 96.0 + minOf(4.0, (qFactor - 24000.0) / 4000.0)
            qFactor >= 14000.0 -> 75.0 + ((qFactor - 14000.0) / 10000.0) * 21.0
            qFactor >= 8000.0 -> 50.0 + ((qFactor - 8000.0) / 6000.0) * 25.0
            qFactor >= 3500.0 -> 25.0 + ((qFactor - 3500.0) / 4500.0) * 25.0
            else -> (qFactor / 3500.0) * 25.0
        }

        // 3. Linearità del decadimento iniziale (rapporto EDT / T20)
        // Se EDT è molto più breve di T20, la campana perde subito energia nei primi 10 dB
        val edtRatio = if (measuredT20 > 0.5) (acoustic.schroederEdtSec / measuredT20) else 0.5
        val edtAdj = when (strictness) {
            EvaluationStrictness.STANDARD -> if (edtRatio < 0.60) -4.0 else 1.5
            EvaluationStrictness.PROFESSIONAL -> when {
                edtRatio >= 0.85 -> 3.0
                edtRatio >= 0.70 -> 0.0
                edtRatio >= 0.55 -> -6.0
                else -> -12.0
            }
            EvaluationStrictness.MASTER -> when {
                edtRatio >= 0.90 -> 4.0
                edtRatio >= 0.78 -> 0.0
                edtRatio >= 0.65 -> -9.0
                else -> -16.0
            }
        }

        // 4. Persistenza armonica (sopravvivenza della fondamentale rispetto ai parziali superiori)
        val selRatio = acoustic.selectiveSustainRatio
        val selectiveAdj = when (strictness) {
            EvaluationStrictness.STANDARD -> ((selRatio - 1.0) * 8.0).coerceIn(-6.0, 6.0)
            EvaluationStrictness.PROFESSIONAL -> when {
                selRatio >= 1.15 -> 4.0
                selRatio >= 1.02 -> 1.0
                selRatio >= 0.92 -> -4.5
                else -> -9.0
            }
            EvaluationStrictness.MASTER -> when {
                selRatio >= 1.22 -> 5.0
                selRatio >= 1.08 -> 1.0
                selRatio >= 0.96 -> -7.5
                else -> -14.0
            }
        }

        // Fusione pesata: 82% curva T20 ancorata + 18% efficienza intrinseca Q + correttivi EDT e selettività
        val blendedSustain = (t20CurveScore * 0.82) + (qScore * 0.18) + edtAdj + selectiveAdj
        val sustainScore = blendedSustain.roundToInt().coerceIn(8, 100)

        val stab = acoustic.fundamentalStabilityCents
        val stabTolerance = when (strictness) {
            EvaluationStrictness.STANDARD -> 1.4
            EvaluationStrictness.PROFESSIONAL -> 1.0
            EvaluationStrictness.MASTER -> 0.68
        }
        val adjStab = stab / stabTolerance
        val pitchStabilityScore = when {
            adjStab <= 1.2 -> 96
            adjStab <= 2.5 -> 86
            adjStab <= 4.5 -> 74
            adjStab <= 7.5 -> 60
            adjStab <= 12.0 -> 45
            else -> 30
        }

        val partialCountBonus = (acoustic.partials.size * 3.5).coerceAtMost(22.0)
        val rawModal = (acoustic.modalConsonanceIndex * 0.72) + partialCountBonus +
            (if (acoustic.secondaryHz > 0.0) 6.0 else -10.0) - (strictness.scorePenaltyOffset * 0.55)
        val modalRichnessScore = rawModal.roundToInt().coerceIn(15, 100)

        val beatScore = when {
            acoustic.beatModulationDepthPercent in 14.0..65.0 && acoustic.beatFrequencyHz in 0.4..4.5 -> 92
            acoustic.beatModulationDepthPercent >= 8.0 && acoustic.beatFrequencyHz in 0.2..6.5 -> 78
            acoustic.beatModulationDepthPercent < 8.0 -> 64
            else -> 58
        }

        val purityScore = if (acoustic.hasMetallicBuzzOrCrack) {
            when (strictness) {
                EvaluationStrictness.STANDARD -> 46
                EvaluationStrictness.PROFESSIONAL -> 36
                EvaluationStrictness.MASTER -> 25
            }
        } else {
            ((acoustic.harmonicToNoiseRatioDb / 38.0) * 100.0 - (strictness.scorePenaltyOffset * 0.35))
                .roundToInt()
                .coerceIn(30, 98)
        }

        val sustainWeight = when (strictness) {
            EvaluationStrictness.STANDARD -> 0.32
            EvaluationStrictness.PROFESSIONAL -> 0.38
            EvaluationStrictness.MASTER -> 0.44
        }
        val modalWeight = when (strictness) {
            EvaluationStrictness.STANDARD -> 0.25
            EvaluationStrictness.PROFESSIONAL -> 0.22
            EvaluationStrictness.MASTER -> 0.20
        }

        val acousticSubScore = (
            sustainScore * sustainWeight +
                modalRichnessScore * modalWeight +
                pitchStabilityScore * 0.16 +
                purityScore * 0.12 +
                beatScore * 0.08
            ).roundToInt().coerceIn(12, 100)

        val craftRaw = 48 + alloy.artisanalBonus + craftsmanship.artisanalBonus +
            (if (rimThicknessMm >= 3.0) 6 else 2) - (strictness.scorePenaltyOffset * 0.35).roundToInt()
        val craftsmanshipSubScore = craftRaw.coerceIn(30, 100)

        val totalScore = (acousticSubScore * 0.80 + craftsmanshipSubScore * 0.20)
            .roundToInt()
            .coerceIn(12, 100)

        val tier = when {
            totalScore >= 88 -> "Strumento Master / Da Concerto"
            totalScore >= 76 -> "Qualità Professionale Superiore"
            totalScore >= 64 -> "Buona Qualità Terapeutica"
            totalScore >= 50 -> "Qualità Media / Standard"
            else -> "Livello Base / Didattico"
        }

        val ratioF1 = if (acoustic.secondaryHz > 0.0) {
            " (rapporto F1/F0 = ${fmt2(acoustic.secondaryHz / maxOf(acoustic.fundamentalHz, 1.0))}x)."
        } else {
            "."
        }

        val beatComment = if (acoustic.beatModulationDepthPercent >= 8.0) {
            "Modulazione a ${fmt2(acoustic.beatFrequencyHz)} Hz con profondità ${fmt0(acoustic.beatModulationDepthPercent)}%."
        } else {
            "Emissione continua lineare con battimento minimo."
        }

        val sustainVerdictDetail = when {
            normalizedT20 >= 90.0 && edtRatio >= 0.78 -> "Decadimento eccezionale (>90 s per -20 dB) e curva lineare."
            normalizedT20 >= 50.0 && edtRatio >= 0.75 -> "Tenuta lunga e ben sostenuta."
            normalizedT20 >= 30.0 && edtRatio < 0.65 -> "Buona coda finale ma calo iniziale marcato nei primi 10 dB (EDT/T20 = ${fmt2(edtRatio)})."
            normalizedT20 >= 30.0 -> "Tenuta nella media (sufficienza intorno a 30 s per -20 dB)."
            else -> "Decadimento rapido sotto i 30 s per -20 dB."
        }

        val aspects = listOf(
            AspectEvaluation(
                aspectName = "Tenuta Sonora T20 & Q-Factor (${strictness.shortLabel})",
                score = sustainScore,
                technicalComment = "T20 (-20 dB) = ${fmt1(measuredT20)} s (score curva: ${fmt0(t20CurveScore)}/100) • " +
                    "Fattore Q = ${fmt0(qFactor)} • EDT = ${fmt1(acoustic.schroederEdtSec)} s • " +
                    "Selettivo = ${fmt2(acoustic.selectiveSustainRatio)}x. $sustainVerdictDetail"
            ),
            AspectEvaluation(
                aspectName = "Struttura Modale e Armonici",
                score = modalRichnessScore,
                technicalComment = "Rilevati ${acoustic.partials.size} modi risonanti con consonanza ${acoustic.modalConsonanceIndex.toInt()}/100$ratioF1"
            ),
            AspectEvaluation(
                aspectName = "Stabilità Intonativa",
                score = pitchStabilityScore,
                technicalComment = "Oscillazione media contenuta entro ±${fmt1(stab)} cents durante il decadimento."
            ),
            AspectEvaluation(
                aspectName = "Battimento Naturale (Wha-Wha)",
                score = beatScore,
                technicalComment = beatComment
            ),
            AspectEvaluation(
                aspectName = "Purezza Timbrica e Lega",
                score = purityScore,
                technicalComment = "Rapporto segnale/rumore HNR = ${fmt1(acoustic.harmonicToNoiseRatioDb)} dB; profilo ${acoustic.acousticMorphologyProfile}."
            )
        )

        val diagnosis = buildString {
            append("Valutazione eseguita con taratura ${strictness.label}: punteggio complessivo $totalScore/100 ($tier). ")
            append("La fondamentale (Hum) si attesta a ${fmt2(acoustic.fundamentalHz)} Hz ")
            if (acoustic.secondaryHz > 0.0) {
                append("con sovratono principale (Prime) a ${fmt2(acoustic.secondaryHz)} Hz. ")
            }
            append("Il decadimento effettivo a -20 dB (T20) misura ${fmt1(measuredT20)} s ")
            append("(Fattore Q = ${fmt0(qFactor)}, EDT = ${fmt1(acoustic.schroederEdtSec)} s).")
        }

        return QualityReport(
            strictnessLevel = strictness,
            totalScore = totalScore,
            acousticSubScore = acousticSubScore,
            craftsmanshipSubScore = craftsmanshipSubScore,
            sustainBalanceScore = sustainScore,
            modalRichnessScore = modalRichnessScore,
            pitchStabilityScore = pitchStabilityScore,
            qualityTier = tier,
            aspectEvaluations = aspects,
            fullDiagnosisItalian = diagnosis
        )
    }

    fun evaluateCombinedModes(
        percussion: AcousticAnalysisResult,
        percussionReport: QualityReport,
        rimming: AcousticAnalysisResult,
        rimmingReport: QualityReport
    ): CombinedModeEvaluation {
        val freqDiffCents = if (percussion.fundamentalHz > 0 && rimming.fundamentalHz > 0) {
            abs(1200.0 * ln(percussion.fundamentalHz / rimming.fundamentalHz) / ln(2.0))
        } else 0.0

        val coherenceBonus = if (freqDiffCents <= 15.0) 2 else -3
        val combined = ((percussionReport.totalScore * 0.55) + (rimmingReport.totalScore * 0.45) + coherenceBonus)
            .roundToInt()
            .coerceIn(12, 100)

        val tier = when {
            combined >= 88 -> "Strumento Master / Da Concerto"
            combined >= 76 -> "Qualità Professionale Superiore"
            combined >= 64 -> "Buona Qualità Terapeutica"
            combined >= 50 -> "Qualità Media / Standard"
            else -> "Livello Base / Didattico"
        }

        val mergedAspects = listOf(
            AspectEvaluation(
                aspectName = "Coerenza Percussione ↔ Sfregamento",
                score = (100.0 - freqDiffCents * 2.5).roundToInt().coerceIn(40, 100),
                technicalComment = "Scarto fondamentale tra colpo e canto sul bordo: ${fmt1(freqDiffCents)} cents."
            ),
            AspectEvaluation(
                aspectName = "Sustain Combinato (${percussionReport.strictnessLevel.shortLabel})",
                score = ((percussionReport.sustainBalanceScore * 0.6 + rimmingReport.sustainBalanceScore * 0.4)).roundToInt(),
                technicalComment = "Percussione: ${percussionReport.sustainBalanceScore}/100 • Sfregamento: ${rimmingReport.sustainBalanceScore}/100."
            )
        )

        return CombinedModeEvaluation(
            combinedScore = combined,
            percussionScore = percussionReport.totalScore,
            rimmingScore = rimmingReport.totalScore,
            overallTier = tier,
            mergedAspects = mergedAspects,
            combinedTechnicalVerdict = "Valutazione combinata (${percussionReport.strictnessLevel.shortLabel}): " +
                "Percussione ${percussionReport.totalScore}/100 e Sfregamento ${rimmingReport.totalScore}/100 " +
                "con scarto intonativo di ${fmt1(freqDiffCents)} cents."
        )
    }
}
