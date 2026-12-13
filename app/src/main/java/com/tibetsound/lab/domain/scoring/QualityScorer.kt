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
        description = "Scala più permissiva per uso didattico, studio e campane a lunga tenuta.",
        sustainTargetMultiplier = 0.85,
        scorePenaltyOffset = 0.0
    ),
    PROFESSIONAL(
        label = "2. Professionale",
        shortLabel = "Pro",
        description = "Valuta tenuta nell'intervallo, riduzione in dB, durata effettiva di sessione, Q-factor ed EDT.",
        sustainTargetMultiplier = 1.00,
        scorePenaltyOffset = 2.0
    ),
    MASTER(
        label = "3. Rigorosa",
        shortLabel = "Rigorosa",
        description = "Taratura più esigente su durata effettiva, linearità EDT e tenuta armonica prolungata.",
        sustainTargetMultiplier = 1.10,
        scorePenaltyOffset = 4.5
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
     * Curva a tratti calibrata sulle durate reali delle campane tibetane:
     * 0s -> 15 | 15s -> 45 | 30s -> 65 | 60s -> 80 | 120s -> 92 | >=180s (3 min+) -> 98..100
     */
    private fun computeDurationCurveScore(effectiveSec: Double): Double {
        return when {
            effectiveSec <= 0.0 -> 15.0
            effectiveSec < 15.0 -> 15.0 + (effectiveSec / 15.0) * 30.0
            effectiveSec < 30.0 -> 45.0 + ((effectiveSec - 15.0) / 15.0) * 20.0
            effectiveSec < 60.0 -> 65.0 + ((effectiveSec - 30.0) / 30.0) * 15.0
            effectiveSec < 120.0 -> 80.0 + ((effectiveSec - 60.0) / 60.0) * 12.0
            effectiveSec < 180.0 -> 92.0 + ((effectiveSec - 120.0) / 60.0) * 6.0
            else -> (98.0 + ((effectiveSec - 180.0) / 120.0) * 2.0).coerceAtMost(100.0)
        }
    }

    /**
     * Affidabilità della misurazione in base alla durata effettiva della sessione analizzata:
     * sessioni più lunghe riducono l'incertezza di estrapolazione.
     */
    private fun computeSessionReliability(sessionSec: Double): Double {
        return when {
            sessionSec <= 5.0 -> 0.72
            sessionSec < 15.0 -> 0.72 + ((sessionSec - 5.0) / 10.0) * 0.10
            sessionSec < 30.0 -> 0.82 + ((sessionSec - 15.0) / 15.0) * 0.08
            sessionSec < 60.0 -> 0.90 + ((sessionSec - 30.0) / 30.0) * 0.06
            sessionSec < 120.0 -> 0.96 + ((sessionSec - 60.0) / 60.0) * 0.03
            else -> 1.00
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
        strictness: EvaluationStrictness = EvaluationStrictness.PROFESSIONAL,
        sessionDurationSec: Double? = null
    ): QualityReport {
        val isRimming = acoustic.detectedExcitationMode == ExcitationMode.RIMMING
        val modeFactor = if (isRimming) 0.70 else 1.0

        val measuredT20 = maxOf(acoustic.sustainT20Sec, 0.5)
        val estimatedTotalSec = maxOf(acoustic.sustainRt60Sec, measuredT20 * 3.0)
        val effectiveSessionSec = (sessionDurationSec ?: maxOf(measuredT20, acoustic.schroederEdtSec, 30.0))
            .coerceAtLeast(1.0)

        // Velocità media di decadimento (dB/s) e riduzione sonora stimata nell'intervallo analizzato
        val decayRateDbPerSec = 20.0 / measuredT20
        val intervalDropDb = (decayRateDbPerSec * effectiveSessionSec).coerceIn(0.2, 60.0)
        // Percentuale di riduzione rispetto a una finestra dinamica di riferimento di 60 dB
        val intervalReductionPct = ((intervalDropDb / 60.0) * 100.0).coerceIn(0.5, 100.0)
        // Quota di tenuta residua percentuale nell'intervallo osservato
        val intervalRetentionPct = (100.0 - intervalReductionPct).coerceIn(0.0, 99.5)

        // Durata di riferimento combinata: unisce durata totale stimata e durata effettiva della sessione
        val blendedDurationSec = (estimatedTotalSec * 0.65) + (effectiveSessionSec * 0.35)
        val normalizedDurationSec = blendedDurationSec / (strictness.sustainTargetMultiplier * modeFactor)
        val durationCurveScore = computeDurationCurveScore(normalizedDurationSec)

        // Tenuta nell'intervallo: bassa riduzione in dB nell'intervallo corrisponde a tenuta elevata
        val retentionScore = intervalRetentionPct.coerceIn(15.0, 100.0)

        // Fattore di Qualità Intrinseco Q = 27.3 * f0 * (T20 / 20)
        val f0 = maxOf(acoustic.fundamentalHz, 40.0)
        val qFactor = 27.3 * f0 * (measuredT20 / 20.0)
        val qScore = when {
            qFactor >= 20000.0 -> 95.0 + minOf(5.0, (qFactor - 20000.0) / 5000.0)
            qFactor >= 12000.0 -> 80.0 + ((qFactor - 12000.0) / 8000.0) * 15.0
            qFactor >= 6500.0 -> 60.0 + ((qFactor - 6500.0) / 5500.0) * 20.0
            qFactor >= 3000.0 -> 35.0 + ((qFactor - 3000.0) / 3500.0) * 25.0
            else -> (qFactor / 3000.0) * 35.0
        }

        // Affidabilità legata alla durata effettiva della sessione
        val reliability = computeSessionReliability(effectiveSessionSec)
        val reliabilityAdj = (reliability - 0.85) * 12.0

        // Linearità del decadimento iniziale (rapporto EDT / T20)
        val edtRatio = if (measuredT20 > 0.5) (acoustic.schroederEdtSec / measuredT20) else 0.75
        val edtAdj = when (strictness) {
            EvaluationStrictness.STANDARD -> if (edtRatio < 0.55) -2.5 else 1.5
            EvaluationStrictness.PROFESSIONAL -> when {
                edtRatio >= 0.80 -> 2.5
                edtRatio >= 0.65 -> 0.0
                edtRatio >= 0.50 -> -3.0
                else -> -6.0
            }
            EvaluationStrictness.MASTER -> when {
                edtRatio >= 0.85 -> 3.0
                edtRatio >= 0.72 -> 0.0
                edtRatio >= 0.58 -> -4.5
                else -> -8.0
            }
        }

        // Persistenza armonica della fondamentale rispetto ai parziali superiori
        val selRatio = acoustic.selectiveSustainRatio
        val selectiveAdj = when (strictness) {
            EvaluationStrictness.STANDARD -> ((selRatio - 1.0) * 6.0).coerceIn(-3.0, 5.0)
            EvaluationStrictness.PROFESSIONAL -> when {
                selRatio >= 1.12 -> 3.0
                selRatio >= 1.00 -> 1.0
                selRatio >= 0.90 -> -2.5
                else -> -4.5
            }
            EvaluationStrictness.MASTER -> when {
                selRatio >= 1.18 -> 4.0
                selRatio >= 1.05 -> 1.0
                selRatio >= 0.95 -> -4.0
                else -> -7.0
            }
        }

        val blendedSustain = (durationCurveScore * 0.55) +
            (retentionScore * 0.25) +
            (qScore * 0.20) +
            reliabilityAdj +
            edtAdj +
            selectiveAdj
        val sustainScore = blendedSustain.roundToInt().coerceIn(20, 100)

        val stab = acoustic.fundamentalStabilityCents
        val stabTolerance = when (strictness) {
            EvaluationStrictness.STANDARD -> 1.35
            EvaluationStrictness.PROFESSIONAL -> 1.0
            EvaluationStrictness.MASTER -> 0.75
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
            (if (acoustic.secondaryHz > 0.0) 6.0 else -10.0) - (strictness.scorePenaltyOffset * 0.45)
        val modalRichnessScore = rawModal.roundToInt().coerceIn(15, 100)

        val beatScore = when {
            acoustic.beatModulationDepthPercent in 14.0..65.0 && acoustic.beatFrequencyHz in 0.4..4.5 -> 92
            acoustic.beatModulationDepthPercent >= 8.0 && acoustic.beatFrequencyHz in 0.2..6.5 -> 78
            acoustic.beatModulationDepthPercent < 8.0 -> 64
            else -> 58
        }

        val purityScore = if (acoustic.hasMetallicBuzzOrCrack) {
            when (strictness) {
                EvaluationStrictness.STANDARD -> 48
                EvaluationStrictness.PROFESSIONAL -> 40
                EvaluationStrictness.MASTER -> 32
            }
        } else {
            ((acoustic.harmonicToNoiseRatioDb / 38.0) * 100.0 - (strictness.scorePenaltyOffset * 0.30))
                .roundToInt()
                .coerceIn(30, 98)
        }

        val sustainWeight = when (strictness) {
            EvaluationStrictness.STANDARD -> 0.32
            EvaluationStrictness.PROFESSIONAL -> 0.36
            EvaluationStrictness.MASTER -> 0.40
        }
        val modalWeight = when (strictness) {
            EvaluationStrictness.STANDARD -> 0.25
            EvaluationStrictness.PROFESSIONAL -> 0.23
            EvaluationStrictness.MASTER -> 0.22
        }

        val acousticSubScore = (
            sustainScore * sustainWeight +
                modalRichnessScore * modalWeight +
                pitchStabilityScore * 0.16 +
                purityScore * 0.13 +
                beatScore * 0.08
            ).roundToInt().coerceIn(20, 100)

        // Artigianalità valutata sulle caratteristiche fisiche dello strumento senza penalità di severità
        val craftRaw = 52 + alloy.artisanalBonus + craftsmanship.artisanalBonus +
            (if (rimThicknessMm >= 3.0) 6 else 2)
        val craftsmanshipSubScore = craftRaw.coerceIn(35, 100)

        val totalScore = (acousticSubScore * 0.80 + craftsmanshipSubScore * 0.20)
            .roundToInt()
            .coerceIn(20, 100)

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
            estimatedTotalSec >= 180.0 -> "Durata prolungata oltre 3 minuti (${fmt0(estimatedTotalSec)} s) con tenuta eccellente."
            normalizedDurationSec >= 90.0 && edtRatio >= 0.75 -> "Decadimento molto lento e curva lineare."
            normalizedDurationSec >= 50.0 -> "Tenuta lunga e ben sostenuta."
            normalizedDurationSec >= 25.0 -> "Tenuta equilibrata per l'intervallo analizzato."
            else -> "Decadimento relativamente rapido nell'intervallo osservato."
        }

        val aspects = listOf(
            AspectEvaluation(
                aspectName = "Durata, Riduzione & Tenuta (${strictness.shortLabel})",
                score = sustainScore,
                technicalComment = "Sessione effettiva: ${fmt0(effectiveSessionSec)} s (affidabilità ${fmt0(reliability * 100)}%) • " +
                    "Riduzione intervallo: ${fmt1(intervalReductionPct)}% (tenuta ${fmt0(intervalRetentionPct)}%, ${fmt2(decayRateDbPerSec)} dB/s) • " +
                    "T20 = ${fmt1(measuredT20)} s • Durata stimata = ${fmt0(estimatedTotalSec)} s • " +
                    "Q = ${fmt0(qFactor)} • Selettivo = ${fmt2(acoustic.selectiveSustainRatio)}x. $sustainVerdictDetail"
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
            append("Su una sessione effettiva di ${fmt0(effectiveSessionSec)} s (riduzione stimata nell'intervallo ${fmt1(intervalReductionPct)}%, ")
            append("T20 = ${fmt1(measuredT20)} s, durata estrapolata ~${fmt0(estimatedTotalSec)} s), ")
            append("il Fattore Q misura ${fmt0(qFactor)} e l'EDT ${fmt1(acoustic.schroederEdtSec)} s.")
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
            .coerceIn(20, 100)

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
