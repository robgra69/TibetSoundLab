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
        description = "Scala didattica e da studio, più indulgente su durate medie e transiente iniziale.",
        sustainTargetMultiplier = 0.75,
        scorePenaltyOffset = 0.0
    ),
    PROFESSIONAL(
        label = "2. Professionale",
        shortLabel = "Pro",
        description = "Taratura bilanciata su tenuta nell'intervallo, Q-factor, EDT e durata effettiva.",
        sustainTargetMultiplier = 1.00,
        scorePenaltyOffset = 8.0
    ),
    MASTER(
        label = "3. Rigorosa",
        shortLabel = "Rigorosa",
        description = "Taratura concertistica severa: richiede lunga tenuta reale, EDT lineare e sustain selettivo.",
        sustainTargetMultiplier = 1.25,
        scorePenaltyOffset = 13.5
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
     * Curva a tratti selettiva calibrata sulle durate reali delle campane tibetane:
     * 0s -> 10 | 15s -> 32 | 30s -> 48 | 60s -> 66 | 120s -> 82 | 180s -> 92 | >=300s -> 98..100
     */
    private fun computeDurationCurveScore(effectiveSec: Double): Double {
        return when {
            effectiveSec <= 0.0 -> 10.0
            effectiveSec < 15.0 -> 10.0 + (effectiveSec / 15.0) * 22.0
            effectiveSec < 30.0 -> 32.0 + ((effectiveSec - 15.0) / 15.0) * 16.0
            effectiveSec < 60.0 -> 48.0 + ((effectiveSec - 30.0) / 30.0) * 18.0
            effectiveSec < 120.0 -> 66.0 + ((effectiveSec - 60.0) / 60.0) * 16.0
            effectiveSec < 180.0 -> 82.0 + ((effectiveSec - 120.0) / 60.0) * 10.0
            else -> (92.0 + ((effectiveSec - 180.0) / 120.0) * 8.0).coerceAtMost(100.0)
        }
    }

    /**
     * Affidabilità della misurazione in base alla durata effettiva della sessione analizzata.
     */
    private fun computeSessionReliability(sessionSec: Double): Double {
        return when {
            sessionSec <= 5.0 -> 0.65
            sessionSec < 15.0 -> 0.65 + ((sessionSec - 5.0) / 10.0) * 0.12
            sessionSec < 30.0 -> 0.77 + ((sessionSec - 15.0) / 15.0) * 0.09
            sessionSec < 60.0 -> 0.86 + ((sessionSec - 30.0) / 30.0) * 0.07
            sessionSec < 120.0 -> 0.93 + ((sessionSec - 60.0) / 60.0) * 0.05
            else -> 1.00
        }
    }

    /**
     * Valutazione multi-fattore della Purezza Timbrica e Integrità Acustica:
     * 1. Controllo integrità strutturale (assenza buzz/cricche metalliche)
     * 2. Pulizia di emissione HNR (tarata diversamente tra Percussione e Sfregamento)
     * 3. Nitidezza/focalizzazione spettrale (inverso di spectralFlatness: picchi stagliati vs nebbia)
     * 4. Coerenza timbrica della lega (controllo inarmonicità e asprezze acute > 800 Hz)
     */
    private fun evaluateTimbralPurity(
        acoustic: AcousticAnalysisResult,
        strictness: EvaluationStrictness
    ): Pair<Int, String> {
        val isRimming = acoustic.detectedExcitationMode == ExcitationMode.RIMMING
        val hnr = acoustic.harmonicToNoiseRatioDb
        val flatness = acoustic.spectralFlatness.coerceIn(0.0, 1.0)
        val inharm = acoustic.inharmonicityIndex.coerceAtLeast(0.0)
        val highShimmer = acoustic.bandBalance.shimmerHighPercent.coerceIn(0.0, 100.0)

        // 1. Focalizzazione spettrale (0..100%): bassa flatness = picchi puri e ben separati dal fondo
        val spectralFocusPct = ((1.0 - (flatness / 0.18).coerceIn(0.0, 1.0)) * 100.0).coerceIn(5.0, 99.0)

        // 2. Punteggio HNR differenziato per tecnica di eccitazione
        val hnrTargetDb = if (isRimming) {
            when (strictness) {
                EvaluationStrictness.STANDARD -> 27.0
                EvaluationStrictness.PROFESSIONAL -> 31.0
                EvaluationStrictness.MASTER -> 35.0
            }
        } else {
            when (strictness) {
                EvaluationStrictness.STANDARD -> 32.0
                EvaluationStrictness.PROFESSIONAL -> 37.0
                EvaluationStrictness.MASTER -> 41.0
            }
        }
        val hnrComponent = ((hnr / hnrTargetDb) * 100.0).coerceIn(15.0, 100.0)

        // 3. Coerenza interna della lega (penalizza inarmonicità spigolosa oltre 45 cents)
        val inharmAllowance = when (strictness) {
            EvaluationStrictness.STANDARD -> 95.0
            EvaluationStrictness.PROFESSIONAL -> 75.0
            EvaluationStrictness.MASTER -> 58.0
        }
        val alloyCoherenceComponent = (100.0 - ((inharm / inharmAllowance) * 45.0)).coerceIn(25.0, 100.0)

        // 4. Controllo asprezza/stridore sulle alte frequenze (> 800 Hz)
        val shimmerThreshold = if (isRimming) 55.0 else 44.0
        val harshnessPenalty = if (highShimmer > shimmerThreshold) {
            ((highShimmer - shimmerThreshold) * 0.75).coerceAtMost(22.0)
        } else {
            0.0
        }

        if (acoustic.hasMetallicBuzzOrCrack) {
            val buzzCap = when (strictness) {
                EvaluationStrictness.STANDARD -> 45
                EvaluationStrictness.PROFESSIONAL -> 35
                EvaluationStrictness.MASTER -> 25
            }
            val comment = "Anomalia timbrica rilevata (buzz metallico o risonanza parassita: HNR ${fmt1(hnr)} dB, " +
                "focalizzazione ${fmt0(spectralFocusPct)}%). Verifica l'appoggio della campana e la fluidità del battente."
            return buzzCap to comment
        }

        val rawPurity = (hnrComponent * 0.44) +
            (spectralFocusPct * 0.34) +
            (alloyCoherenceComponent * 0.22) -
            harshnessPenalty -
            (strictness.scorePenaltyOffset * 0.35)

        val purityScore = rawPurity.roundToInt().coerceIn(20, 98)

        val cleanlinessLabel = when {
            purityScore >= 84 -> "Emissione cristallina e vellutata"
            purityScore >= 70 -> "Timbro pulito e ben focalizzato"
            purityScore >= 55 -> "Purezza discreta con lieve alone di fondo"
            else -> "Emissione sporcata da fruscio di contatto o dispersione spettrale"
        }

        val practicalAdvice = when {
            isRimming && hnr < 22.0 -> "Riduci la pressione sul bordo per diminuire il fruscio del batacchio."
            harshnessPenalty >= 8.0 -> "Forte presenza acuta (${fmt0(highShimmer)}%): usa un battente più morbido per arrotondare il timbro."
            spectralFocusPct >= 82.0 && inharm < 45.0 -> "Lega acusticamente molto omogenea con picchi modali netti."
            else -> "Profilo ${acoustic.acousticMorphologyProfile}."
        }

        val comment = "$cleanlinessLabel • Focalizzazione modale: ${fmt0(spectralFocusPct)}% • " +
            "HNR: ${fmt1(hnr)} dB • Coerenza lega: ${fmt0(alloyCoherenceComponent)}/100. $practicalAdvice"

        return purityScore to comment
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
        val modeFactor = if (isRimming) 0.72 else 1.0

        val measuredT20 = maxOf(acoustic.sustainT20Sec, 0.5)
        val estimatedTotalSec = maxOf(acoustic.sustainRt60Sec, measuredT20 * 2.65)
        val effectiveSessionSec = (sessionDurationSec ?: maxOf(measuredT20, acoustic.schroederEdtSec, 30.0))
            .coerceAtLeast(1.0)

        val decayRateDbPerSec = 20.0 / measuredT20
        val intervalDropDb = (decayRateDbPerSec * effectiveSessionSec).coerceIn(0.2, 60.0)
        val intervalReductionPct = ((intervalDropDb / 60.0) * 100.0).coerceIn(0.5, 100.0)
        val intervalRetentionPct = (100.0 - intervalReductionPct).coerceIn(0.0, 99.5)

        val retentionDynamicWindowDb = when (strictness) {
            EvaluationStrictness.STANDARD -> 48.0
            EvaluationStrictness.PROFESSIONAL -> 36.0
            EvaluationStrictness.MASTER -> 26.0
        }
        val retentionScore = (100.0 - ((intervalDropDb / retentionDynamicWindowDb) * 100.0))
            .coerceIn(10.0, 98.0)

        val blendedDurationSec = (estimatedTotalSec * 0.62) + (effectiveSessionSec * 0.38)
        val normalizedDurationSec = blendedDurationSec / (strictness.sustainTargetMultiplier * modeFactor)
        val durationCurveScore = computeDurationCurveScore(normalizedDurationSec)

        val f0 = maxOf(acoustic.fundamentalHz, 40.0)
        val qFactor = 27.3 * f0 * (measuredT20 / 20.0)
        val qScore = when {
            qFactor >= 28000.0 -> 94.0 + minOf(6.0, (qFactor - 28000.0) / 8000.0)
            qFactor >= 17000.0 -> 76.0 + ((qFactor - 17000.0) / 11000.0) * 18.0
            qFactor >= 9500.0 -> 54.0 + ((qFactor - 9500.0) / 7500.0) * 22.0
            qFactor >= 4500.0 -> 30.0 + ((qFactor - 4500.0) / 5000.0) * 24.0
            else -> (qFactor / 4500.0) * 30.0
        }

        val reliability = computeSessionReliability(effectiveSessionSec)
        val reliabilityAdj = (reliability - 0.88) * 18.0

        val edtRatio = if (measuredT20 > 0.5) (acoustic.schroederEdtSec / measuredT20) else 0.75
        val edtAdj = when (strictness) {
            EvaluationStrictness.STANDARD -> if (edtRatio < 0.50) -3.0 else 1.5
            EvaluationStrictness.PROFESSIONAL -> when {
                edtRatio >= 0.82 -> 2.5
                edtRatio >= 0.68 -> 0.0
                edtRatio >= 0.52 -> -4.5
                else -> -8.0
            }
            EvaluationStrictness.MASTER -> when {
                edtRatio >= 0.88 -> 3.0
                edtRatio >= 0.75 -> -1.0
                edtRatio >= 0.60 -> -6.5
                else -> -11.0
            }
        }

        val selRatio = acoustic.selectiveSustainRatio
        val selectiveAdj = when (strictness) {
            EvaluationStrictness.STANDARD -> ((selRatio - 1.0) * 6.0).coerceIn(-3.0, 5.0)
            EvaluationStrictness.PROFESSIONAL -> when {
                selRatio >= 1.15 -> 3.0
                selRatio >= 1.02 -> 0.5
                selRatio >= 0.92 -> -3.5
                else -> -6.5
            }
            EvaluationStrictness.MASTER -> when {
                selRatio >= 1.22 -> 4.0
                selRatio >= 1.08 -> 0.5
                selRatio >= 0.96 -> -5.5
                else -> -9.5
            }
        }

        val blendedSustain = (durationCurveScore * 0.58) +
            (retentionScore * 0.24) +
            (qScore * 0.18) +
            reliabilityAdj +
            edtAdj +
            selectiveAdj -
            (strictness.scorePenaltyOffset * 0.65)
        val sustainScore = blendedSustain.roundToInt().coerceIn(15, 100)

        val stab = acoustic.fundamentalStabilityCents
        val stabTolerance = when (strictness) {
            EvaluationStrictness.STANDARD -> 1.35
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
            (if (acoustic.secondaryHz > 0.0) 6.0 else -10.0) - (strictness.scorePenaltyOffset * 0.35)
        val modalRichnessScore = rawModal.roundToInt().coerceIn(15, 100)

        val beatScore = when {
            acoustic.beatModulationDepthPercent in 14.0..65.0 && acoustic.beatFrequencyHz in 0.4..4.5 -> 92
            acoustic.beatModulationDepthPercent >= 8.0 && acoustic.beatFrequencyHz in 0.2..6.5 -> 78
            acoustic.beatModulationDepthPercent < 8.0 -> 64
            else -> 58
        }

        val (purityScore, purityComment) = evaluateTimbralPurity(acoustic, strictness)

        val sustainWeight = when (strictness) {
            EvaluationStrictness.STANDARD -> 0.32
            EvaluationStrictness.PROFESSIONAL -> 0.37
            EvaluationStrictness.MASTER -> 0.42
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
                purityScore * 0.14 +
                beatScore * 0.08
            ).roundToInt().coerceIn(20, 100)

        val craftRaw = 52 + alloy.artisanalBonus + craftsmanship.artisanalBonus +
            (if (rimThicknessMm >= 3.0) 6 else 2)
        val craftsmanshipSubScore = craftRaw.coerceIn(35, 100)

        val totalScore = (acousticSubScore * 0.82 + craftsmanshipSubScore * 0.18)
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
            normalizedDurationSec >= 55.0 -> "Tenuta lunga e ben sostenuta."
            normalizedDurationSec >= 30.0 -> "Tenuta equilibrata per l'intervallo analizzato."
            else -> "Decadimento relativamente rapido rispetto alla taratura ${strictness.shortLabel}."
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
                aspectName = "Purezza Timbrica e Integrità Acustica",
                score = purityScore,
                technicalComment = purityComment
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
