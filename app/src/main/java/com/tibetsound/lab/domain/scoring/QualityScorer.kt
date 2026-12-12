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
        label = "1. Standard (Morbido)",
        shortLabel = "Standard",
        description = "Scala equilibrata adatta a campane moderne e uso didattico.",
        sustainTargetMultiplier = 0.75,
        scorePenaltyOffset = 0.0
    ),
    PROFESSIONAL(
        label = "2. Esigente (Professionale)",
        shortLabel = "Esigente",
        description = "Scala calibrata per selezione terapeutica e Sound Healing professionale.",
        sustainTargetMultiplier = 1.00,
        scorePenaltyOffset = 7.0
    ),
    MASTER(
        label = "3. Severo (Master)",
        shortLabel = "Severo",
        description = "Criteri rigorosi da collezione/concerto: richiede lunga risonanza reale e purezza modale.",
        sustainTargetMultiplier = 1.32,
        scorePenaltyOffset = 15.0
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

        val sizeFactor = (diameterMm / 210.0).coerceIn(0.55, 1.65)
        val baseExpectedSeconds = (if (isRimming) 14.0 else 18.5) * sizeFactor * strictness.sustainTargetMultiplier
        val measuredDuration = if (isRimming) {
            maxOf(acoustic.sustainT20Sec, acoustic.durationSec * 0.65)
        } else {
            (acoustic.sustainT20Sec * 0.70) + (acoustic.sustainRt60Sec * 0.30)
        }

        val durationRatio = measuredDuration / maxOf(baseExpectedSeconds, 4.0)
        val rawSustainScore = when {
            durationRatio >= 1.35 -> 94.0 + minOf(6.0, (durationRatio - 1.35) * 10.0)
            durationRatio >= 1.00 -> 78.0 + (durationRatio - 1.00) * 45.0
            durationRatio >= 0.70 -> 55.0 + ((durationRatio - 0.70) / 0.30) * 23.0
            durationRatio >= 0.40 -> 30.0 + ((durationRatio - 0.40) / 0.30) * 25.0
            else -> (durationRatio / 0.40) * 30.0
        }
        val selectiveAdj = ((acoustic.selectiveSustainRatio - 1.0) * 10.0).coerceIn(-8.0, 8.0)
        val sustainScore = (rawSustainScore + selectiveAdj - (strictness.scorePenaltyOffset * 0.35))
            .roundToInt()
            .coerceIn(10, 100)

        val stab = acoustic.fundamentalStabilityCents
        val stabTolerance = when (strictness) {
            EvaluationStrictness.STANDARD -> 1.4
            EvaluationStrictness.PROFESSIONAL -> 1.0
            EvaluationStrictness.MASTER -> 0.72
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
            (if (acoustic.secondaryHz > 0.0) 6.0 else -10.0) - (strictness.scorePenaltyOffset * 0.65)
        val modalRichnessScore = rawModal.roundToInt().coerceIn(15, 100)

        val beatScore = when {
            acoustic.beatModulationDepthPercent in 14.0..65.0 && acoustic.beatFrequencyHz in 0.4..4.5 -> 92
            acoustic.beatModulationDepthPercent >= 8.0 && acoustic.beatFrequencyHz in 0.2..6.5 -> 78
            acoustic.beatModulationDepthPercent < 8.0 -> 64
            else -> 58
        }

        val purityScore = if (acoustic.hasMetallicBuzzOrCrack) {
            42
        } else {
            ((acoustic.harmonicToNoiseRatioDb / 38.0) * 100.0 - (strictness.scorePenaltyOffset * 0.4))
                .roundToInt()
                .coerceIn(35, 98)
        }

        val acousticSubScore = (
            sustainScore * 0.30 +
                modalRichnessScore * 0.25 +
                pitchStabilityScore * 0.20 +
                purityScore * 0.15 +
                beatScore * 0.10
            ).roundToInt().coerceIn(15, 100)

        val craftRaw = 48 + alloy.artisanalBonus + craftsmanship.artisanalBonus +
            (if (rimThicknessMm >= 3.0) 6 else 2) - (strictness.scorePenaltyOffset * 0.4).roundToInt()
        val craftsmanshipSubScore = craftRaw.coerceIn(30, 100)

        val totalScore = (acousticSubScore * 0.78 + craftsmanshipSubScore * 0.22)
            .roundToInt()
            .coerceIn(15, 100)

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

        val aspects = listOf(
            AspectEvaluation(
                aspectName = "Durata e Sostenimento (${strictness.shortLabel})",
                score = sustainScore,
                technicalComment = "Decadimento utile misurato: ${fmt1(measuredDuration)} s " +
                    "(target ${strictness.shortLabel} per Ø ${diameterMm.toInt()} mm: ${fmt1(baseExpectedSeconds)} s). " +
                    "T20 = ${fmt1(acoustic.sustainT20Sec)} s, sustain selettivo = ${fmt2(acoustic.selectiveSustainRatio)}x."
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
            append("Valutazione eseguita con scala ${strictness.label}: punteggio complessivo $totalScore/100 ($tier). ")
            append("La fondamentale (Hum) si attesta a ${fmt2(acoustic.fundamentalHz)} Hz ")
            if (acoustic.secondaryHz > 0.0) {
                append("con sovratono principale (Prime) a ${fmt2(acoustic.secondaryHz)} Hz. ")
            }
            append("Il decadimento effettivo misura ${fmt1(measuredDuration)} s ")
            append("(T20 = ${fmt1(acoustic.sustainT20Sec)} s) rispetto a un riferimento atteso di ${fmt1(baseExpectedSeconds)} s per questa dimensione e severità.")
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
            .coerceIn(15, 100)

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
                aspectName = "Sustain Combinato (Impulso + Canto)",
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
