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
    val scorePenaltyOffset: Double,
    val recommendedDurationSec: Int,
    val minReliableSessionSec: Double
) {
    STANDARD(
        label = "1. Normale",
        shortLabel = "Normale",
        description = "Livello base (15–30 s): compensa rilevazioni brevi o ambienti non ottimali.",
        sustainTargetMultiplier = 0.72,
        scorePenaltyOffset = 0.0,
        recommendedDurationSec = 20,
        minReliableSessionSec = 15.0
    ),
    PROFESSIONAL(
        label = "2. Professionale",
        shortLabel = "Pro",
        description = "Standard certificato (30–45 s): parametri calibrati su campane professionali.",
        sustainTargetMultiplier = 1.00,
        scorePenaltyOffset = 4.0,
        recommendedDurationSec = 35,
        minReliableSessionSec = 30.0
    ),
    MASTER(
        label = "3. Rigorosa",
        shortLabel = "Rigorosa",
        description = "Livello estremo (60 s o Manuale fino al silenzio): nessuna tolleranza, analisi completa.",
        sustainTargetMultiplier = 1.30,
        scorePenaltyOffset = 7.5,
        recommendedDurationSec = 60,
        minReliableSessionSec = 55.0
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
data class FiveAxisProfile(
    val stability: Double,   // 0..10
    val sustain: Double,     // 0..10
    val harmonics: Double,   // 0..10
    val depth: Double,       // 0..10
    val power: Double        // 0..10
)

@Serializable
data class BioacousticProfile(
    val timbreWarmthScore: Int = -1,
    val warmthCategory: String = "Equilibrato",
    val somaticVibrationScore: Int = -1,
    val vibrationTier: String = "Moderata",
    val tissueResonanceScore: Int = -1,
    val soundPenetrationScore: Int = -1,
    val penetrationTier: String = "Moderata",
    val modalFocusScore: Int = 60,
    val boneConductionScore: Int = 55,
    val warmthDescription: String = "Equilibrio timbrico bilanciato tra fondamentale e sovratoni armonici.",
    val vibrationDescription: String = "Trasmissione vibrazionale regolare e percepibile al contatto.",
    val penetrationDescription: String = "Buona definizione spettrale e proiezione acustica nello spazio.",
    val technicalVerdictShort: String = "Strumento acusticamente equilibrato con buona risposta modale.",
    val diagnosticSummary: String = "Decadimento regolare e emissione armonica coerente lungo la coda sonora.",
    val mainCharacteristic: String = "Bilanciamento tra corpo medio-grave e chiarezza dei parziali.",
    val recommendedUse: String = "Meditazione, pratica personale e sessioni di armonizzazione sonora.",
    val therapeuticTags: List<String> = listOf("Armonizzazione", "Meditazione", "Sound Healing")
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
    val fullDiagnosisItalian: String,
    val timbralPurityScore: Int = 75,
    val bioacousticProfile: BioacousticProfile = BioacousticProfile()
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

    /** Segnala nel testo del verdetto le condizioni di misura che rendono i valori solo indicativi. */
    private fun reliabilityNote(acoustic: AcousticAnalysisResult): String? {
        val w = acoustic.analysisWarnings
        val reasons = buildList {
            if (w.any { it.startsWith("Segnale saturato") }) add("segnale saturato")
            if (w.any { it.startsWith("Dinamica insufficiente") }) add("rumore di fondo elevato")
            if (w.any { it.startsWith("Registrazione interrotta") }) add("registrazione più breve del decadimento")
        }
        return if (reasons.isEmpty()) null else "Misura indicativa: " + reasons.joinToString(", ") + "."
    }

    private fun computeDurationCurveScore(normalizedRt60Sec: Double): Double {
        return when {
            normalizedRt60Sec <= 0.0 -> 10.0
            normalizedRt60Sec < 10.0 -> 10.0 + (normalizedRt60Sec / 10.0) * 14.0
            normalizedRt60Sec < 20.0 -> 24.0 + ((normalizedRt60Sec - 10.0) / 10.0) * 22.0
            normalizedRt60Sec < 30.0 -> 46.0 + ((normalizedRt60Sec - 20.0) / 10.0) * 18.0
            normalizedRt60Sec < 45.0 -> 64.0 + ((normalizedRt60Sec - 30.0) / 15.0) * 16.0
            normalizedRt60Sec < 65.0 -> 80.0 + ((normalizedRt60Sec - 45.0) / 20.0) * 12.0
            normalizedRt60Sec < 95.0 -> 92.0 + ((normalizedRt60Sec - 65.0) / 30.0) * 6.5
            else -> (98.5 + ((normalizedRt60Sec - 95.0) / 45.0) * 1.5).coerceAtMost(100.0)
        }
    }

    private fun computeDecayRateScore(decayRateDbPerSec: Double, strictness: EvaluationStrictness): Double {
        val targetSlowRate = when (strictness) {
            EvaluationStrictness.STANDARD -> 1.15
            EvaluationStrictness.PROFESSIONAL -> 0.85
            EvaluationStrictness.MASTER -> 0.62
        }
        val ratio = (decayRateDbPerSec / targetSlowRate).coerceAtLeast(0.3)
        return when {
            ratio <= 0.75 -> 98.0
            ratio <= 1.00 -> 90.0 + ((1.00 - ratio) / 0.25) * 8.0
            ratio <= 1.50 -> 74.0 + ((1.50 - ratio) / 0.50) * 16.0
            ratio <= 2.30 -> 50.0 + ((2.30 - ratio) / 0.80) * 24.0
            ratio <= 3.50 -> 28.0 + ((3.50 - ratio) / 1.20) * 22.0
            else -> (28.0 - (ratio - 3.50) * 8.0).coerceAtLeast(12.0)
        }
    }

    private fun computeSessionReliability(sessionSec: Double, strictness: EvaluationStrictness): Double {
        val minReq = strictness.minReliableSessionSec
        val ratio = (sessionSec / minReq).coerceIn(0.25, 1.15)
        return when {
            ratio >= 1.0 -> 1.00
            ratio >= 0.75 -> 0.90 + ((ratio - 0.75) / 0.25) * 0.10
            ratio >= 0.50 -> 0.80 + ((ratio - 0.50) / 0.25) * 0.10
            else -> 0.70 + ((ratio - 0.25) / 0.25) * 0.10
        }
    }

    fun computeSoundPowerScore(
        acoustic: AcousticAnalysisResult,
        strictness: EvaluationStrictness = EvaluationStrictness.PROFESSIONAL
    ): Int {
        val isRimming = acoustic.detectedExcitationMode == ExcitationMode.RIMMING
        val hnr = acoustic.harmonicToNoiseRatioDb
        val flatness = acoustic.spectralFlatness.coerceIn(0.0, 1.0)
        val t20 = maxOf(acoustic.sustainT20Sec, 0.5)

        val hnrFloor = if (isRimming) 10.0 else 12.0
        val hnrCeil = when (strictness) {
            EvaluationStrictness.STANDARD -> if (isRimming) 23.0 else 26.0
            EvaluationStrictness.PROFESSIONAL -> if (isRimming) 27.0 else 31.0
            EvaluationStrictness.MASTER -> if (isRimming) 31.0 else 35.0
        }
        val hnrNorm = ((hnr - hnrFloor) / (hnrCeil - hnrFloor)).coerceIn(0.0, 1.0) * 100.0
        val focusScore = ((1.0 - (flatness / 0.20).coerceIn(0.0, 1.0)) * 100.0).coerceIn(15.0, 100.0)

        val t20Target = when (strictness) {
            EvaluationStrictness.STANDARD -> 14.0
            EvaluationStrictness.PROFESSIONAL -> 20.0
            EvaluationStrictness.MASTER -> 28.0
        }
        val energyBodyScore = ((t20 / t20Target).coerceIn(0.15, 1.15) / 1.15 * 100.0).coerceIn(15.0, 100.0)

        val rawPower = (hnrNorm * 0.48) + (focusScore * 0.24) + (energyBodyScore * 0.28)
        return rawPower.roundToInt().coerceIn(18, 99)
    }

    fun computeSoundPowerOutOfTen(
        acoustic: AcousticAnalysisResult,
        strictness: EvaluationStrictness = EvaluationStrictness.PROFESSIONAL
    ): Double = (computeSoundPowerScore(acoustic, strictness) / 10.0).coerceIn(0.0, 10.0)

    fun computeFiveAxisProfile(
        acoustic: AcousticAnalysisResult,
        report: QualityReport
    ): FiveAxisProfile {
        val stab = (report.pitchStabilityScore / 10.0).coerceIn(0.0, 10.0)
        val sust = (report.sustainBalanceScore / 10.0).coerceIn(0.0, 10.0)
        val arm = (((report.modalRichnessScore * 0.55) + (acoustic.modalConsonanceIndex * 0.45)) / 10.0).coerceIn(0.0, 10.0)
        val depth = (acoustic.soundDepthIndex / 10.0).coerceIn(0.0, 10.0)
        val power = computeSoundPowerOutOfTen(acoustic, report.strictnessLevel)
        return FiveAxisProfile(stab, sust, arm, depth, power)
    }

    fun computeBioacousticProfile(
        acoustic: AcousticAnalysisResult,
        diameterMm: Double = 210.0,
        weightGrams: Double = 1100.0,
        totalScore: Int = 75,
        tier: String = "Qualità Professionale Superiore"
    ): BioacousticProfile {
        val f0 = maxOf(acoustic.fundamentalHz, 35.0)
        val subPct = acoustic.bandBalance.subWarmthPercent.coerceIn(0.0, 100.0)
        val bodyPct = acoustic.bandBalance.bodyMidPercent.coerceIn(0.0, 100.0)
        val shimmerPct = acoustic.bandBalance.shimmerHighPercent.coerceIn(0.0, 100.0)

        // 1. CALORE TIMBRICO (0 = Freddo/Metallico, 100 = Caldo/Vellutato)
        val warmBandEnergy = (subPct + bodyPct * 0.72).coerceIn(0.0, 100.0)
        val consonanceFactor = acoustic.modalConsonanceIndex.coerceIn(0.0, 100.0)
        val selSustainFactor = (((acoustic.selectiveSustainRatio - 0.75) / 0.65) * 100.0).coerceIn(10.0, 100.0)
        val centroidFactor = (100.0 - ((acoustic.spectralCentroidHz - 140.0) / 9.5)).coerceIn(8.0, 100.0)

        var warmthRaw = (warmBandEnergy * 0.38) +
            (consonanceFactor * 0.26) +
            (selSustainFactor * 0.20) +
            (centroidFactor * 0.16)

        if (acoustic.hasMetallicBuzzOrCrack) warmthRaw -= 16.0
        if (shimmerPct > 45.0) warmthRaw -= ((shimmerPct - 45.0) * 0.45).coerceAtMost(14.0)

        val warmthScore = warmthRaw.roundToInt().coerceIn(8, 99)
        val warmthCat = when {
            warmthScore < 38 -> "Freddo • Metallico"
            warmthScore in 38..64 -> "Equilibrato • Armonico"
            warmthScore in 65..78 -> "Caldo • Avvolgente"
            else -> "Caldo • Vellutato"
        }

        // 2. VIBRAZIONE SOMATICA (trasmissione fisica al corpo: fascia Pacini/Meissner 40–250 Hz + massa/inerzia)
        val freqSomaticFactor = when {
            f0 <= 110.0 -> 96.0
            f0 <= 165.0 -> 96.0 - ((f0 - 110.0) / 55.0) * 14.0
            f0 <= 250.0 -> 82.0 - ((f0 - 165.0) / 85.0) * 24.0
            f0 <= 400.0 -> 58.0 - ((f0 - 250.0) / 150.0) * 26.0
            else -> (32.0 - ((f0 - 400.0) / 250.0) * 14.0).coerceAtLeast(14.0)
        }
        val subEnergyFactor = ((subPct / 52.0) * 100.0).coerceIn(12.0, 100.0)
        val beatPulseFactor = if (acoustic.beatModulationDepthPercent >= 6.0 && acoustic.beatFrequencyHz in 0.3..6.5) {
            (55.0 + (acoustic.beatModulationDepthPercent * 0.35) + (acoustic.beatPhaseCoherence * 15.0))
                .coerceIn(45.0, 99.0)
        } else {
            48.0
        }
        val massInertiaFactor = (((weightGrams / 2200.0) * 65.0) + ((diameterMm / 300.0) * 35.0))
            .coerceIn(25.0, 100.0)

        val somaticRaw = (freqSomaticFactor * 0.38) +
            (subEnergyFactor * 0.30) +
            (beatPulseFactor * 0.18) +
            (massInertiaFactor * 0.14)
        val somaticScore = somaticRaw.roundToInt().coerceIn(15, 99)
        val tissueResonance = ((freqSomaticFactor * 0.55) + (subEnergyFactor * 0.45)).roundToInt().coerceIn(18, 99)
        val vibTier = when {
            somaticScore >= 85 -> "Intensa"
            somaticScore >= 70 -> "Elevata"
            somaticScore >= 52 -> "Moderata"
            else -> "Lieve"
        }

        // 3. PENETRAZIONE DEL SUONO (proiezione spaziale + conduzione ossea a bassa impedenza)
        val flatness = acoustic.spectralFlatness.coerceIn(0.0, 1.0)
        val modalFocus = ((1.0 - (flatness / 0.18).coerceIn(0.0, 1.0)) * 100.0).roundToInt().coerceIn(15, 99)
        val hnrFactor = (((acoustic.harmonicToNoiseRatioDb - 8.0) / 24.0) * 100.0).coerceIn(15.0, 100.0)
        val persistenceFactor = ((maxOf(acoustic.sustainT20Sec, 0.5) / 22.0) * 100.0).coerceIn(15.0, 100.0)
        val boneConduction = ((acoustic.soundDepthIndex * 0.62) + (hnrFactor * 0.38)).roundToInt().coerceIn(18, 99)

        val penetrationRaw = (hnrFactor * 0.38) +
            (modalFocus * 0.28) +
            (persistenceFactor * 0.22) +
            (boneConduction * 0.12)
        val penetrationScore = penetrationRaw.roundToInt().coerceIn(18, 99)
        val penTier = when {
            penetrationScore >= 85 -> "Profonda"
            penetrationScore >= 70 -> "Elevata"
            penetrationScore >= 52 -> "Moderata"
            else -> "Circoscritta"
        }

        val warmthDesc = when {
            warmthScore >= 78 && !acoustic.hasMetallicBuzzOrCrack ->
                "Timbro caldo e vellutato: risonanza morbida e avvolgente, priva di asprezze metalliche. Gli armonici acuti sfumano lasciando vibrare il cuore profondo."
            warmthScore >= 60 ->
                "Timbro armonioso e ben bilanciato, con fusione naturale tra il calore della fondamentale e la luminosità dei sovratoni."
            warmthScore >= 40 ->
                "Timbro chiaro ed equilibrato, con presenza definita sia nel registro fondamentale sia negli armonici superiori."
            else ->
                "Timbro brillante e cristallino con forte proiezione degli armonici acuti e attacco metallico netto."
        }

        val vibDesc = when {
            somaticScore >= 80 ->
                "Forte emissione fisica palpabile, ideale per contatto diretto sul corpo, massaggio sonoro e radicamento profondo."
            somaticScore >= 62 ->
                "Buona trasmissione vibrazionale percepibile sul palmo e nei trattamenti ravvicinati su fasce e articolazioni."
            else ->
                "Vibrazione delicata e leggera, più orientata all'ascolto spaziale e alla stimolazione sottile."
        }

        val penDesc = when {
            penetrationScore >= 80 ->
                "Suono ad alta direzionalità e persistenza: penetra in profondità nello spazio e nei tessuti con ottima conduzione."
            penetrationScore >= 62 ->
                "Proiezione stabile e ben focalizzata nell'ambiente, capace di mantenere chiarezza lungo tutta la coda sonora."
            else ->
                "Proiezione raccolta e intima, indicata per ambienti silenziosi e ascolto ravvicinato."
        }

        val tags = buildList {
            if (somaticScore >= 75) add("Radicamento Corporeo")
            if (somaticScore >= 70) add("Trattamento Fasciale")
            if (acoustic.beatFrequencyHz in 0.5..4.5 && acoustic.beatModulationDepthPercent >= 10.0) {
                add("Stati Theta & Rilassamento")
            }
            if (warmthScore >= 70) add("Timbro Storico / Caldo")
            if (penetrationScore >= 75) add("Bagno Sonoro & Spazio")
            add("Sound Healing")
        }.distinct().take(4)

        val verdictShort = buildString {
            append("Esemplare di caratura $tier ($totalScore/100). ")
            append(
                when {
                    acoustic.hasMetallicBuzzOrCrack ->
                        "Rilevata una componente metallica o parassita nella misura: verificare appoggio e battente prima di un giudizio definitivo."
                    warmthScore >= 72 ->
                        "Strumento dal timbro caldo e consonante, senza risonanze parassite rilevate nella misura."
                    else ->
                        "Strumento dalla risposta modale ben definita e intonazione controllata."
                }
            )
            reliabilityNote(acoustic)?.let { append(" ").append(it) }
        }

        val edtToRt60 = acoustic.schroederEdtSec / maxOf(acoustic.sustainRt60Sec, 1.0)
        val decayWord = when {
            edtToRt60 >= 0.45 -> "Decadimento regolare"
            else -> "Decadimento con fase iniziale rapida"
        }
        val tailEmission = when {
            acoustic.beatModulationDepthPercent >= 8.0 && acoustic.beatPhaseCoherence >= 0.5 ->
                "produce un battimento naturale Wha-Wha a ${fmt2(acoustic.beatFrequencyHz)} Hz, coerente lungo il sustain misurato."
            acoustic.beatModulationDepthPercent >= 8.0 ->
                "produce un battimento Wha-Wha a ${fmt2(acoustic.beatFrequencyHz)} Hz con coerenza di fase variabile."
            acoustic.fundamentalStabilityCents <= 3.0 ->
                "mantiene un'emissione lineare e centrata entro ±${fmt1(acoustic.fundamentalStabilityCents)} cents."
            else ->
                "mostra un'oscillazione di intonazione di ±${fmt1(acoustic.fundamentalStabilityCents)} cents."
        }
        val diagSummary = "$decayWord con Schroeder EDT di ${fmt1(acoustic.schroederEdtSec)} s e persistenza RT60 di " +
            "${fmt1(acoustic.sustainRt60Sec)} s. La fondamentale Hum (${fmt1(acoustic.fundamentalHz)} Hz) $tailEmission"

        val mainChar = "Timbro ${warmthCat.lowercase(Locale.ITALY)} ($warmthScore/100) abbinato a una Vibrazione Somatica " +
            "${vibTier.lowercase(Locale.ITALY)} ($somaticScore/100) e Penetrazione Sonora ${penTier.lowercase(Locale.ITALY)} ($penetrationScore/100)."

        val recUse = when {
            somaticScore >= 78 && warmthScore >= 72 ->
                "Ideale per Sound Healing professionale, massaggio sonoro corporeo (addome, colonna e fasce), terapia vibroacustica profonda e meditazione."
            penetrationScore >= 78 ->
                "Indicata per bagni sonori di gruppo, armonizzazione di ambienti, apertura/chiusura di sessioni meditative e concerti."
            else ->
                "Consigliata per meditazione individuale, mindfulness, riequilibrio energetico e pratica quotidiana."
        }

        return BioacousticProfile(
            timbreWarmthScore = warmthScore,
            warmthCategory = warmthCat,
            somaticVibrationScore = somaticScore,
            vibrationTier = vibTier,
            tissueResonanceScore = tissueResonance,
            soundPenetrationScore = penetrationScore,
            penetrationTier = penTier,
            modalFocusScore = modalFocus,
            boneConductionScore = boneConduction,
            warmthDescription = warmthDesc,
            vibrationDescription = vibDesc,
            penetrationDescription = penDesc,
            technicalVerdictShort = verdictShort,
            diagnosticSummary = diagSummary,
            mainCharacteristic = mainChar,
            recommendedUse = recUse,
            therapeuticTags = tags
        )
    }

    private fun evaluateTimbralPurity(
        acoustic: AcousticAnalysisResult,
        strictness: EvaluationStrictness
    ): Pair<Int, String> {
        val isRimming = acoustic.detectedExcitationMode == ExcitationMode.RIMMING
        val hnr = acoustic.harmonicToNoiseRatioDb
        val flatness = acoustic.spectralFlatness.coerceIn(0.0, 1.0)
        val inharm = acoustic.inharmonicityIndex.coerceAtLeast(0.0)
        val highShimmer = acoustic.bandBalance.shimmerHighPercent.coerceIn(0.0, 100.0)

        val spectralFocusPct = ((1.0 - (flatness / 0.18).coerceIn(0.0, 1.0)) * 100.0).coerceIn(10.0, 99.0)

        val hnrTargetDb = if (isRimming) {
            when (strictness) {
                EvaluationStrictness.STANDARD -> 20.0
                EvaluationStrictness.PROFESSIONAL -> 25.0
                EvaluationStrictness.MASTER -> 30.0
            }
        } else {
            when (strictness) {
                EvaluationStrictness.STANDARD -> 24.0
                EvaluationStrictness.PROFESSIONAL -> 29.0
                EvaluationStrictness.MASTER -> 34.0
            }
        }
        val hnrComponent = (((hnr - 8.0) / (hnrTargetDb - 8.0)) * 100.0).coerceIn(15.0, 100.0)

        val inharmAllowance = when (strictness) {
            EvaluationStrictness.STANDARD -> 105.0
            EvaluationStrictness.PROFESSIONAL -> 80.0
            EvaluationStrictness.MASTER -> 60.0
        }
        val alloyCoherenceComponent = (100.0 - ((inharm / inharmAllowance) * 48.0)).coerceIn(20.0, 100.0)

        val shimmerThreshold = if (isRimming) 58.0 else 46.0
        val harshnessPenalty = if (highShimmer > shimmerThreshold) {
            ((highShimmer - shimmerThreshold) * 0.65).coerceAtMost(20.0)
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
            (spectralFocusPct * 0.32) +
            (alloyCoherenceComponent * 0.24) -
            harshnessPenalty

        val purityScore = rawPurity.roundToInt().coerceIn(20, 99)

        val cleanlinessLabel = when {
            purityScore >= 85 -> "Pregio: emissione cristallina, pura e vellutata"
            purityScore >= 72 -> "Timbro pulito e ben focalizzato"
            purityScore >= 56 -> "Purezza discreta con lieve alone di fondo"
            else -> "Emissione sporcata da fruscio di contatto o dispersione spettrale"
        }

        val projectionLabel = when {
            hnr >= 26.0 -> "proiezione potente"
            hnr >= 19.0 -> "buona proiezione nello spazio"
            else -> "emissione intima / raccolta"
        }

        val practicalAdvice = when {
            isRimming && hnr < 18.0 -> "Riduci la pressione sul bordo per diminuire il fruscio del batacchio."
            harshnessPenalty >= 8.0 -> "Forte presenza acuta (${fmt0(highShimmer)}%): usa un battente più morbido per arrotondare il timbro."
            spectralFocusPct >= 82.0 && inharm < 45.0 -> "Lega acusticamente molto omogenea con picchi modali netti."
            else -> "Profilo ${acoustic.acousticMorphologyProfile}."
        }

        val comment = "$cleanlinessLabel ($projectionLabel) • Focalizzazione modale: ${fmt0(spectralFocusPct)}% • " +
            "HNR: ${fmt1(hnr)} dB • Coerenza modale lega: ${fmt0(alloyCoherenceComponent)}/100 " +
            "(scarto medio ${fmt0(inharm)}c dai modi ideali). $practicalAdvice"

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
        val modeFactor = if (isRimming) 0.78 else 1.0

        // Normalizzazione organologica leggera in base a diametro/massa (1.0 sullo standard 210mm / 1100g)
        val diamNorm = (diameterMm / 210.0).coerceIn(0.65, 1.45)
        val massNorm = (weightGrams / 1100.0).coerceIn(0.55, 1.80)
        val sizeSustainFactor = ((diamNorm * 0.65) + (massNorm * 0.35)).coerceIn(0.75, 1.30)

        val measuredT20 = maxOf(acoustic.sustainT20Sec, 0.5)
        val estimatedTotalSec = maxOf(acoustic.sustainRt60Sec, measuredT20 * 3.0)
        val effectiveSessionSec = (sessionDurationSec ?: maxOf(acoustic.durationSec, measuredT20, 20.0))
            .coerceAtLeast(1.0)

        // 1. DURATA / SUSTAIN
        val decayRateDbPerSec = 20.0 / measuredT20
        val normalizedDurationSec = estimatedTotalSec / (strictness.sustainTargetMultiplier * modeFactor * sizeSustainFactor)
        val durationCurveScore = computeDurationCurveScore(normalizedDurationSec)
        val decayRateScore = computeDecayRateScore((decayRateDbPerSec / modeFactor) * sizeSustainFactor, strictness)

        val f0 = maxOf(acoustic.fundamentalHz, 40.0)
        val qFactor = 27.3 * f0 * (measuredT20 / 20.0)
        val qScore = when {
            qFactor >= 24000.0 -> 94.0 + minOf(6.0, (qFactor - 24000.0) / 8000.0)
            qFactor >= 14000.0 -> 76.0 + ((qFactor - 14000.0) / 10000.0) * 18.0
            qFactor >= 7500.0 -> 54.0 + ((qFactor - 7500.0) / 6500.0) * 22.0
            qFactor >= 3500.0 -> 30.0 + ((qFactor - 3500.0) / 4000.0) * 24.0
            else -> (qFactor / 3500.0) * 30.0
        }

        val reliability = computeSessionReliability(effectiveSessionSec, strictness)
        val reliabilityPenalty = if (reliability < 1.0) -((1.0 - reliability) * 18.0) else 0.0

        val edtRatio = (acoustic.schroederEdtSec / maxOf(estimatedTotalSec, 1.0)).coerceIn(0.15, 1.50)
        val edtAdj = when (strictness) {
            EvaluationStrictness.STANDARD -> if (edtRatio < 0.45) -2.5 else 1.5
            EvaluationStrictness.PROFESSIONAL -> when {
                edtRatio >= 0.80 -> 2.5
                edtRatio >= 0.62 -> 0.0
                edtRatio >= 0.45 -> -3.5
                else -> -6.5
            }
            EvaluationStrictness.MASTER -> when {
                edtRatio >= 0.85 -> 3.0
                edtRatio >= 0.70 -> 0.0
                edtRatio >= 0.55 -> -5.0
                else -> -9.0
            }
        }

        val selRatio = acoustic.selectiveSustainRatio
        val selectiveAdj = when (strictness) {
            EvaluationStrictness.STANDARD -> ((selRatio - 1.0) * 5.0).coerceIn(-2.0, 4.0)
            EvaluationStrictness.PROFESSIONAL -> when {
                selRatio >= 1.12 -> 3.0
                selRatio >= 0.98 -> 0.5
                selRatio >= 0.88 -> -2.5
                else -> -5.0
            }
            EvaluationStrictness.MASTER -> when {
                selRatio >= 1.18 -> 3.5
                selRatio >= 1.05 -> 0.5
                selRatio >= 0.92 -> -4.5
                else -> -8.0
            }
        }

        val blendedSustain = (durationCurveScore * 0.52) +
            (decayRateScore * 0.30) +
            (qScore * 0.18) +
            reliabilityPenalty +
            edtAdj +
            selectiveAdj
        val sustainScore = blendedSustain.roundToInt().coerceIn(15, 100)

        // 2. STABILITÀ INTONATIVA
        val stab = acoustic.fundamentalStabilityCents.coerceAtLeast(0.0)
        val stabTarget = when (strictness) {
            EvaluationStrictness.STANDARD -> 3.5
            EvaluationStrictness.PROFESSIONAL -> 2.0
            EvaluationStrictness.MASTER -> 1.0
        }
        val stabRatio = stab / stabTarget
        val pitchStabilityScore = when {
            stabRatio <= 0.5 -> 98
            stabRatio <= 1.0 -> (95.0 + (1.0 - stabRatio) * 6.0).roundToInt()
            stabRatio <= 2.0 -> (82.0 + (2.0 - stabRatio) * 13.0).roundToInt()
            stabRatio <= 3.5 -> (64.0 + ((3.5 - stabRatio) / 1.5) * 18.0).roundToInt()
            stabRatio <= 6.0 -> (42.0 + ((6.0 - stabRatio) / 2.5) * 22.0).roundToInt()
            else -> (42.0 - (stabRatio - 6.0) * 4.0).roundToInt().coerceAtLeast(22)
        }.coerceIn(22, 99)

        // 3. ARMONICI (RICCHEZZA MODALE E CALORE DEL SUONO)
        val partialCountScore = when (acoustic.partials.size) {
            0, 1 -> 25.0
            2 -> 60.0
            3 -> 78.0
            4 -> 88.0
            5 -> 94.0
            else -> 98.0
        }
        val inharmPenalty = when (strictness) {
            EvaluationStrictness.STANDARD -> (acoustic.inharmonicityIndex * 0.10).coerceAtMost(12.0)
            EvaluationStrictness.PROFESSIONAL -> (acoustic.inharmonicityIndex * 0.15).coerceAtMost(18.0)
            EvaluationStrictness.MASTER -> (acoustic.inharmonicityIndex * 0.22).coerceAtMost(24.0)
        }
        val rawModal = (acoustic.modalConsonanceIndex * 0.58) +
            (partialCountScore * 0.42) +
            (if (acoustic.secondaryHz > 0.0) 4.0 else -14.0) -
            inharmPenalty
        val modalRichnessScore = rawModal.roundToInt().coerceIn(15, 99)

        // 4. BATTIMENTO NATURALE (WHA-WHA)
        val beatHz = acoustic.beatFrequencyHz
        val beatDepth = acoustic.beatModulationDepthPercent
        val beatScore = when {
            beatDepth < 6.0 -> 68
            beatHz in 0.5..4.5 && beatDepth in 12.0..60.0 -> {
                val depthOpt = 1.0 - (abs(beatDepth - 32.0) / 40.0).coerceIn(0.0, 0.5)
                (84.0 + depthOpt * 14.0).roundToInt()
            }
            beatHz in 0.25..6.5 && beatDepth >= 6.0 -> 76
            beatHz > 6.5 -> (68.0 - (beatHz - 6.5) * 3.0).roundToInt().coerceIn(45, 68)
            else -> 64
        }.coerceIn(45, 98)

        // 5. PUREZZA TIMBRICA, PROFONDITÀ E POTENZA
        val (purityScore, purityComment) = evaluateTimbralPurity(acoustic, strictness)
        val powerScore = computeSoundPowerScore(acoustic, strictness)
        // Normalizzazione organologica della profondità in base a diametro/massa della campana
        val sizeDepthOffset = when {
            diameterMm <= 145.0 || weightGrams <= 550.0 -> 8.0
            diameterMm <= 175.0 || weightGrams <= 800.0 -> 4.0
            diameterMm >= 260.0 || weightGrams >= 1800.0 -> -3.0
            else -> 0.0
        }
        val depthScore = (acoustic.soundDepthIndex + sizeDepthOffset).roundToInt().coerceIn(20, 99)

        // 6. PUNTEGGIO ACUSTICO GLOBALE (90% acustica reale, 10% manifattura)
        val sustainWeight = when (strictness) {
            EvaluationStrictness.STANDARD -> 0.30
            EvaluationStrictness.PROFESSIONAL -> 0.34
            EvaluationStrictness.MASTER -> 0.38
        }
        val modalWeight = when (strictness) {
            EvaluationStrictness.STANDARD -> 0.22
            EvaluationStrictness.PROFESSIONAL -> 0.20
            EvaluationStrictness.MASTER -> 0.18
        }
        val powerWeight = 0.12
        val purityWeight = 0.14
        val stabWeight = 0.14
        val beatWeight = (1.0 - sustainWeight - modalWeight - powerWeight - purityWeight - stabWeight).coerceAtLeast(0.04)

        val acousticSubScore = (
            sustainScore * sustainWeight +
                modalRichnessScore * modalWeight +
                pitchStabilityScore * stabWeight +
                purityScore * purityWeight +
                powerScore * powerWeight +
                beatScore * beatWeight
            ).roundToInt().coerceIn(20, 100)

        val aspectBonus = if (heightMm > 0.0 && diameterMm > 0.0 && (heightMm / diameterMm) in 0.35..0.60) 1 else 0
        val craftRaw = 47 + alloy.artisanalBonus + craftsmanship.artisanalBonus +
            (if (rimThicknessMm >= 3.0) 6 else 2) + aspectBonus
        val craftsmanshipSubScore = craftRaw.coerceIn(35, 100)

        val totalScore = (acousticSubScore * 0.90 + craftsmanshipSubScore * 0.10)
            .roundToInt()
            .coerceIn(20, 100)

        val tier = when {
            totalScore >= 88 -> "Strumento Master / Da Concerto"
            totalScore >= 76 -> "Qualità Professionale Superiore"
            totalScore >= 64 -> "Buona Qualità Terapeutica"
            totalScore >= 50 -> "Qualità Media / Standard"
            else -> "Livello Base / Didattico"
        }

        val bioacoustic = computeBioacousticProfile(
            acoustic = acoustic,
            diameterMm = diameterMm,
            weightGrams = weightGrams,
            totalScore = totalScore,
            tier = tier
        )

        val ratioF1 = if (acoustic.secondaryHz > 0.0) {
            " (rapporto F1/F0 = ${fmt2(acoustic.secondaryHz / maxOf(acoustic.fundamentalHz, 1.0))}x)"
        } else {
            ""
        }

        val highlights = mutableListOf<String>()
        if (modalRichnessScore >= 78 && depthScore >= 68) {
            highlights.add("straordinario calore armonico e ricchezza timbrica tipica delle migliori campane antiche")
        } else if (modalRichnessScore >= 78) {
            highlights.add("ricca architettura armonica con parziali luminosi e consonanti")
        } else if (depthScore >= 75) {
            highlights.add("profondità somatica avvolgente con forte radicamento nelle basse frequenze")
        }
        if (sustainScore >= 80) highlights.add("tenuta sonora prolungata e decadimento vellutato")
        if (pitchStabilityScore >= 85) highlights.add("intonazione estremamente ferma e centrata")
        if (powerScore >= 78) highlights.add("proiezione acustica autorevole e ben definita")
        if (beatScore >= 84) highlights.add("battimento naturale Wha-Wha ipnotico in fascia Alpha/Theta")

        val sustainVerdictDetail = when {
            estimatedTotalSec >= 90.0 -> "Pregio: durata straordinaria oltre 90 s (${fmt0(estimatedTotalSec)} s) con tenuta da concerto."
            normalizedDurationSec >= 55.0 -> "Pregio: tenuta molto lunga e decadimento lento (${fmt2(decayRateDbPerSec)} dB/s)."
            normalizedDurationSec >= 35.0 -> "Buona tenuta e decadimento regolare per la taratura ${strictness.shortLabel}."
            normalizedDurationSec >= 22.0 -> "Tenuta media, adatta a sessioni dinamiche."
            else -> "Decadimento rapido rispetto alla taratura ${strictness.shortLabel}."
        }

        val harmonicWarmthComment = when {
            modalRichnessScore >= 82 && depthScore >= 68 ->
                "Pregio distintivo: ricchezza armonica e calore avvolgente da campana antica di pregio; ${acoustic.partials.size} modi ben fusi (consonanza ${acoustic.modalConsonanceIndex.toInt()}/100)$ratioF1."
            modalRichnessScore >= 72 ->
                "Bella trama armonica con ${acoustic.partials.size} modi risonanti e consonanza ${acoustic.modalConsonanceIndex.toInt()}/100$ratioF1."
            else ->
                "Rilevati ${acoustic.partials.size} modi risonanti con consonanza ${acoustic.modalConsonanceIndex.toInt()}/100$ratioF1."
        }

        val depthComment = when {
            depthScore >= 78 ->
                "Pregio: risonanza profonda e somatica (${depthScore}/100, sub <180 Hz: ${fmt0(acoustic.bandBalance.subWarmthPercent)}%), percepibile fisicamente sul corpo e ideale per il radicamento."
            depthScore >= 55 ->
                "Corpo medio-grave equilibrato (${depthScore}/100, sub <180 Hz: ${fmt0(acoustic.bandBalance.subWarmthPercent)}%), ottimo compromesso tra calore e definizione."
            else ->
                "Registro brillante e focalizzato (${depthScore}/100), coerente con campane di taglia medio-piccola ad alta chiarezza."
        }

        val stabilityComment = if (pitchStabilityScore >= 85) {
            "Pregio: intonazione molto ferma entro ±${fmt1(stab)} cents durante la vibrazione misurata."
        } else {
            if (stab <= 3.0) "Oscillazione media contenuta entro ±${fmt1(stab)} cents durante il decadimento."
            else "Oscillazione intonativa sensibile: ±${fmt1(stab)} cents durante il decadimento."
        }

        val powerComment = if (powerScore >= 78) {
            "Pregio: proiezione piena e autorevole (${fmt1(powerScore / 10.0)}/10) • HNR = ${fmt1(acoustic.harmonicToNoiseRatioDb)} dB • Sostegno T20 = ${fmt1(measuredT20)} s."
        } else {
            "Proiezione acustica ${fmt1(powerScore / 10.0)}/10 • HNR = ${fmt1(acoustic.harmonicToNoiseRatioDb)} dB • Sostegno T20 = ${fmt1(measuredT20)} s."
        }

        val beatComment = if (beatDepth >= 8.0) {
            if (beatScore >= 84) "Pregio: modulazione naturale Wha-Wha morbida a ${fmt2(beatHz)} Hz (profondità ${fmt0(beatDepth)}%), ideale per rilassamento profondo."
            else "Modulazione a ${fmt2(beatHz)} Hz con profondità ${fmt0(beatDepth)}%."
        } else {
            "Emissione continua lineare con battimento minimo."
        }

        val aspects = listOf(
            AspectEvaluation(
                aspectName = "1. Stabilità Intonativa",
                score = pitchStabilityScore,
                technicalComment = stabilityComment
            ),
            AspectEvaluation(
                aspectName = "2. Durata / Sustain (${strictness.shortLabel})",
                score = sustainScore,
                technicalComment = "Sessione: ${fmt0(effectiveSessionSec)} s (affidabilità ${fmt0(reliability * 100)}%) • " +
                    "Decadimento: ${fmt2(decayRateDbPerSec)} dB/s • T20 = ${fmt1(measuredT20)} s • " +
                    "RT60 = ${fmt0(estimatedTotalSec)} s • Q = ${fmt0(qFactor)} • EDT/RT60 = ${fmt2(edtRatio)} • " +
                    "Selettivo = ${fmt2(selRatio)}x. $sustainVerdictDetail"
            ),
            AspectEvaluation(
                aspectName = "3. Armonici & Calore del Suono",
                score = modalRichnessScore,
                technicalComment = harmonicWarmthComment
            ),
            AspectEvaluation(
                aspectName = "4. Profondità & Radicamento",
                score = depthScore,
                technicalComment = depthComment
            ),
            AspectEvaluation(
                aspectName = "5. Potenza e Proiezione Sonora",
                score = powerScore,
                technicalComment = powerComment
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
            if (highlights.isNotEmpty()) {
                append("Pregi rilevati: ${highlights.joinToString("; ")}. ")
            }
            append("La fondamentale (Hum) si attesta a ${fmt2(acoustic.fundamentalHz)} Hz ")
            if (acoustic.secondaryHz > 0.0) {
                append("con sovratono principale (Prime) a ${fmt2(acoustic.secondaryHz)} Hz ")
                append("(rapporto ${fmt2(acoustic.secondaryHz / maxOf(acoustic.fundamentalHz, 1.0))}x). ")
            }
            append("Calore Timbrico ${bioacoustic.timbreWarmthScore}/100 (${bioacoustic.warmthCategory}), ")
            append("Vibrazione Somatica ${bioacoustic.somaticVibrationScore}/100 (${bioacoustic.vibrationTier}), ")
            append("Penetrazione Sonora ${bioacoustic.soundPenetrationScore}/100 (${bioacoustic.penetrationTier}). ")
            append("Su una sessione di ${fmt0(effectiveSessionSec)} s (decadimento ${fmt2(decayRateDbPerSec)} dB/s, ")
            append("T20 = ${fmt1(measuredT20)} s, RT60 = ${fmt0(estimatedTotalSec)} s), ")
            append("il Fattore Q misura ${fmt0(qFactor)} e l'HNR ${fmt1(acoustic.harmonicToNoiseRatioDb)} dB.")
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
            fullDiagnosisItalian = diagnosis,
            timbralPurityScore = purityScore,
            bioacousticProfile = bioacoustic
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
