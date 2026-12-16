package com.tibetsound.lab.domain.comparator

import com.tibetsound.lab.data.local.SingingBowlEntity
import com.tibetsound.lab.domain.scoring.QualityScorer
import com.tibetsound.lab.dsp.TuningReference
import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.*

@Serializable
enum class BodyPlacementZone(val label: String, val isOnBody: Boolean) {
    CROWN_ABOVE_HEAD("Corona / Sopra il Capo", false),
    EARS_BINAURAL_LEFT("Orecchio Sinistro (Binaurale Sx)", false),
    EARS_BINAURAL_RIGHT("Orecchio Destro (Binaurale Dx)", false),
    HEART_CHEST("Torace / Centro Cuore (Sul Corpo)", true),
    SOLAR_PLEXUS("Plesso Solare / Addome (Sul Corpo)", true),
    PELVIS_LOWER("Bacino / Zona Lombare (Sul Corpo)", true),
    FEET_GROUNDING("Pianta dei Piedi / Radicamento", false),
    SEMICIRCLE_LEFT("Semicerchio Armonico Sinistro", false),
    SEMICIRCLE_RIGHT("Semicerchio Armonico Destro", false)
}

@Serializable
data class SetCharacteristicLevels(
    val mentalDetoxLevel: Int = 2,
    val relaxationLevel: Int = 2,
    val hypnoticJourneyLevel: Int = 2,
    val somaticBodyLevel: Int = 2,
    val pureHarmonyLevel: Int = 2,
    val sustainEnvelopeLevel: Int = 2
) {
    fun clamped(): SetCharacteristicLevels = SetCharacteristicLevels(
        mentalDetoxLevel = mentalDetoxLevel.coerceIn(0, 3),
        relaxationLevel = relaxationLevel.coerceIn(0, 3),
        hypnoticJourneyLevel = hypnoticJourneyLevel.coerceIn(0, 3),
        somaticBodyLevel = somaticBodyLevel.coerceIn(0, 3),
        pureHarmonyLevel = pureHarmonyLevel.coerceIn(0, 3),
        sustainEnvelopeLevel = sustainEnvelopeLevel.coerceIn(0, 3)
    )

    fun summaryBadge(): String =
        "Detox $mentalDetoxLevel/3 • Relax $relaxationLevel/3 • Ipnotico $hypnoticJourneyLevel/3"

    fun extendedSummaryBadge(): String =
        "Detox $mentalDetoxLevel • Relax $relaxationLevel • Ipnotico $hypnoticJourneyLevel | Somatico $somaticBodyLevel • Armonia $pureHarmonyLevel • Sustain $sustainEnvelopeLevel"
}

enum class SessionContextMode(val label: String, val shortLabel: String, val hint: String) {
    PERSONAL_BODY_AND_SPACE(
        label = "Sessione Personale (Sul Corpo & Spazio)",
        shortLabel = "Personale (Corpo/Spazio)",
        hint = "Campane selezionate per appoggio diretto sul corpo (laddove indicato) e semicerchio/spazio sonoro ravvicinato."
    ),
    COLLECTIVE_FLOOR_RESONANCE(
        label = "Sessione Collettiva (Sul Pavimento)",
        shortLabel = "Collettiva (Pavimento)",
        hint = "Campane posizionate sul pavimento su cuscini o anelli isolanti in cerchio/perimetro per massimizzare la risonanza ambientale del gruppo."
    )
}

enum class HarmonicSetArchetype(
    val label: String,
    val shortLabel: String,
    val description: String,
    val defaultLevels: SetCharacteristicLevels,
    val suggestedDurationMin: Int = 45
) {
    TRIPLE_PHASE_PROGRESSIVE(
        label = "Protocollo Trifasico (Detox → Relax → Viaggio)",
        shortLabel = "Trifasico 3 Fasi",
        description = "Percorso progressivo completo: apertura cristallina (Detox), distensione centrale (Relax) e immersione grave/binaurale (Viaggio).",
        defaultLevels = SetCharacteristicLevels(2, 2, 2, 2, 2, 2),
        suggestedDurationMin = 45
    ),
    MENTAL_DETOX(
        label = "Detox Mentale & Chiarezza Cristallina",
        shortLabel = "Detox Mentale",
        description = "Frequenze medio-acute ad altissimo HNR, attacco nitido e intervalli puri per interrompere il rimuginio e schiarire la mente.",
        defaultLevels = SetCharacteristicLevels(3, 1, 0, 0, 3, 1),
        suggestedDurationMin = 25
    ),
    SOMATIC_RELAXATION(
        label = "Rilassamento Somatico Profondo",
        shortLabel = "Rilassamento",
        description = "Timbri caldi e vellutati, consonanza piena e lungo sustain T20 per rilassamento muscolare e calma parasimpatica.",
        defaultLevels = SetCharacteristicLevels(1, 3, 1, 2, 3, 3),
        suggestedDurationMin = 40
    ),
    HYPNOTIC_DREAM_JOURNEY(
        label = "Viaggio Ipnotico & Onirico Profondo",
        shortLabel = "Viaggio Ipnotico",
        description = "Sub-armonici profondi e battimenti lenti Theta/Delta per stati meditativi onirici e visualizzazione guidata.",
        defaultLevels = SetCharacteristicLevels(1, 2, 3, 2, 2, 3),
        suggestedDurationMin = 50
    ),
    BINAURAL_THETA_TRANCE(
        label = "Trance Binaurale & Onde Theta/Delta",
        shortLabel = "Binaurale Theta",
        description = "Massimizza le coppie con battimento lento (1.2–6.5 Hz) e Wha-Wha naturale per trascinamento cerebrale profondo.",
        defaultLevels = SetCharacteristicLevels(0, 2, 3, 2, 1, 3),
        suggestedDurationMin = 35
    ),
    SOMATIC_BODY_MASSAGE(
        label = "Massaggio Somatico & Applicazione sul Corpo",
        shortLabel = "Massaggio Corpo",
        description = "Campane gravi (F0 < 175 Hz) di massa elevata ad alta trasmissione tissutale per appoggio diretto su schiena, torace e plesso.",
        defaultLevels = SetCharacteristicLevels(0, 2, 3, 3, 2, 3),
        suggestedDurationMin = 40
    ),
    PURE_CONCERT_HARMONY(
        label = "Armonia Pura & Polifonia da Concerto",
        shortLabel = "Armonia Pura",
        description = "Seleziona solo intervalli naturali consonanti (quinte 3:2, quarte 4:3, ottave 2:1) senza attriti per tessiture polifoniche continue.",
        defaultLevels = SetCharacteristicLevels(2, 3, 0, 1, 3, 3),
        suggestedDurationMin = 50
    ),
    SEVEN_CENTERS_FULL_SCALE(
        label = "Scala Completa & 7 Centri Energetici",
        shortLabel = "7 Centri / Scala",
        description = "Copertura spettrale estesa dal grave all'acuto senza salti di registro per l'armonizzazione progressiva dell'intero asse corporeo.",
        defaultLevels = SetCharacteristicLevels(2, 2, 2, 2, 3, 2),
        suggestedDurationMin = 55
    ),
    SPATIAL_POLAR_CONTRAST(
        label = "Contrasto Spaziale (Grave + Cristallino)",
        shortLabel = "Contrasto Polare",
        description = "Polarizza le ancore gravi somatiche con campane cristalline acute creando un campo sonoro tridimensionale avvolgente.",
        defaultLevels = SetCharacteristicLevels(3, 0, 3, 3, 2, 2),
        suggestedDurationMin = 45
    ),
    ALPHA_AWAKENING_FOCUS(
        label = "Risveglio & Focus Vigile (Onde Alpha)",
        shortLabel = "Focus Alpha",
        description = "Battimento moderato (8–12 Hz) e alta penetrazione sonora per chiusura di sessione, energia mentale e presenza vigile.",
        defaultLevels = SetCharacteristicLevels(3, 1, 1, 1, 2, 1),
        suggestedDurationMin = 20
    ),
    REGENERATIVE_SOUND_BATH(
        label = "Bagno Sonoro Rigenerante (Detox + Relax)",
        shortLabel = "Detox + Relax",
        description = "Fonde campane luminose ad alta penetrazione con campane calde consonanti; ideale per sessioni di gruppo rigeneranti.",
        defaultLevels = SetCharacteristicLevels(3, 3, 0, 1, 3, 2),
        suggestedDurationMin = 45
    ),
    GROUP_FLOOR_SOUND_BATH(
        label = "Sessione di Gruppo sul Pavimento (Cerchio & Spazio)",
        shortLabel = "Gruppo Pavimento",
        description = "Set armonico e suggestivo per gruppi sdraiati o seduti: campane disposte sul pavimento a cerchio/perimetro con risonanza ambientale avvolgente.",
        defaultLevels = SetCharacteristicLevels(2, 3, 2, 1, 3, 3),
        suggestedDurationMin = 50
    ),
    CUSTOM(
        label = "Combinazione Personalizzata (6 Livelli)",
        shortLabel = "Personalizzato",
        description = "Regolazione manuale indipendente (0–3) dei sei parametri bioacustici e intervallari.",
        defaultLevels = SetCharacteristicLevels(2, 2, 2, 2, 2, 2),
        suggestedDurationMin = 45
    )
}

@Serializable
data class SetExecutionPhaseStep(
    val phaseTitle: String,
    val timeRange: String,
    val bowlsInvolved: String,
    val excitationMode: String,
    val executionInstructions: String,
    val acousticGoal: String
)

@Serializable
data class BowlSetRoleInfo(
    val bowlCode: String,
    val bowlName: String,
    val frequencyHz: Double,
    val noteName: String,
    val roleTitle: String,
    val bodyOrSpacePlacement: String,
    val malletRecommendation: String,
    val placementZone: BodyPlacementZone = BodyPlacementZone.SEMICIRCLE_LEFT
)

@Serializable
data class PartialInteraction(
    val partialAIndex: Int,
    val partialAFreqHz: Double,
    val partialBIndex: Int,
    val partialBFreqHz: Double,
    val diffHz: Double,
    val interactionType: String
)

@Serializable
data class PairCompatibilityResult(
    val bowlAId: Long = 0,
    val bowlBId: Long = 0,
    val bowlAName: String,
    val bowlBName: String,
    val freqAHz: Double,
    val freqBHz: Double,
    val intervalSemitones: Double,
    val intervalDescription: String,
    val directBeatHz: Double?,
    val consonanceScore: Int,
    val therapeuticRecommendation: String,
    val justIntonationMatch: String? = null,
    val crossPartialInteractions: List<PartialInteraction> = emptyList(),
    val spectralOverlapIndex: Double = 0.0
)

@Serializable
data class CompatibilityMatrixReport(
    val bowlIds: List<Long>,
    val bowlCodes: List<String>,
    val bowlNames: List<String>,
    val frequenciesHz: List<Double>,
    val matrixScores: List<List<Int>>,
    val pairDetails: List<PairCompatibilityResult>,
    val averageConsonanceScore: Double
)

@Serializable
data class HarmonicSetDesignResult(
    val targetCount: Int,
    val tuningPreference: String,
    val selectedBowls: List<SingingBowlEntity>,
    val overallSetHarmonyScore: Int,
    val averagePairConsonance: Double,
    val frequencySpanHz: Pair<Double, Double>,
    val recommendedSequence: List<String>,
    val setSummaryItalian: String,
    val matrix: CompatibilityMatrixReport,
    val setCharacterName: String = "",
    val compatibilityVerdictLabel: String = "",
    val appliedLevels: SetCharacteristicLevels = SetCharacteristicLevels(),
    val setArchetypeLabel: String = "",
    val sessionMode: SessionContextMode = SessionContextMode.PERSONAL_BODY_AND_SPACE,
    val functionAndEffectsItalian: String = "",
    val therapeuticBenefitsItalian: String = "",
    val playingTechniqueGuideItalian: String = "",
    val executionTimelineSteps: List<SetExecutionPhaseStep> = emptyList(),
    val bowlRolesAndPlacement: List<BowlSetRoleInfo> = emptyList()
)

object HarmonicComparator {

    private val JUST_RATIOS = listOf(
        1.0 to "Unisono puro (1:1)",
        9.0 / 8.0 to "Tono intero pitagorico (9:8)",
        6.0 / 5.0 to "Terza minore giusta (6:5)",
        5.0 / 4.0 to "Terza maggiore giusta (5:4)",
        4.0 / 3.0 to "Quarta giusta pura (4:3)",
        3.0 / 2.0 to "Quinta giusta pura (3:2)",
        8.0 / 5.0 to "Sesta minore giusta (8:5)",
        5.0 / 3.0 to "Sesta maggiore giusta (5:3)",
        2.0 / 1.0 to "Ottava pura (2:1)",
        5.0 / 2.0 to "Decima maggiore pura (5:2)",
        3.0 / 1.0 to "Dodicesima / Quinta composta (3:1)"
    )

    private data class BowlAffinities(
        val detox: Double,
        val relaxation: Double,
        val hypnotic: Double,
        val somaticBody: Double,
        val pureHarmony: Double,
        val sustainEnvelope: Double
    )

    private fun deriveCompatibilityVerdict(overallScore: Int): String = when {
        overallScore >= 85 -> "Compatibilità Eccellente • Livello Master"
        overallScore >= 74 -> "Ottima Compatibilità • Equilibrio Terapeutico"
        overallScore >= 62 -> "Buona Compatibilità • Profilo Versatile"
        else -> "Compatibilità Moderata • Uso Sequenziale"
    }

    private fun deriveSetCharacterName(
        sortedBowls: List<SingingBowlEntity>,
        overallScore: Int,
        minF: Double,
        maxF: Double,
        matrix: CompatibilityMatrixReport,
        levels: SetCharacteristicLevels? = null,
        archetype: HarmonicSetArchetype? = null
    ): String {
        val count = sortedBowls.size
        val hasBinauralBeat = matrix.pairDetails.any { (it.directBeatHz ?: 99.0) in 0.8..7.5 }
        val avgF = if (matrix.frequenciesHz.isNotEmpty()) matrix.frequenciesHz.average() else 220.0
        val spanRatio = if (minF > 1.0) maxF / minF else 1.0

        if (archetype != null && archetype != HarmonicSetArchetype.CUSTOM) {
            return "${archetype.shortLabel} • ${archetype.label.substringBefore('(').trim()} ($count Campane)"
        }

        if (levels != null) {
            val d = levels.mentalDetoxLevel
            val r = levels.relaxationLevel
            val h = levels.hypnoticJourneyLevel
            val s = levels.somaticBodyLevel
            val p = levels.pureHarmonyLevel
            return when {
                s >= 3 && h >= 3 -> "Set Massaggio Somatico & Immersione Profonda ($count Campane)"
                h >= 3 && count == 2 && hasBinauralBeat -> "Duo Ipnotico Binaurale • Viaggio Onde Theta/Delta"
                h >= 3 && r >= 2 -> "Set Viaggio Ipnotico & Onirico Profondo ($count Campane)"
                d >= 3 && p >= 3 && h == 0 -> "Set Detox Mentale & Armonia Cristallina"
                d >= 3 && r >= 3 && h == 0 -> "Bagno Sonoro Rigenerante • Chiarezza & Calore"
                p >= 3 && r >= 3 -> "Set Polifonico Consonante • Armonia Giusta"
                r >= 3 && d <= 1 && h <= 1 -> "Set Rilassamento Somatico & Distensione Profonda"
                d >= 2 && r >= 2 && h >= 2 -> "Protocollo Trifasico • Detox, Rilassamento & Viaggio"
                d > r && d > h -> "Set Purificazione Mentale & Focus Armonico"
                r > d && r > h -> "Set Distensione Somatica & Equilibrio"
                h > d && h > r -> "Set Esplorazione Onirica & Risonanza Profonda"
                else -> "Set Armonico Bilanciato • Profilo Su Misura"
            }
        }

        return when {
            count == 2 && hasBinauralBeat && overallScore >= 72 -> "Duo Binaurale Onirico (Onde Alpha / Theta)"
            count == 2 && overallScore >= 80 -> "Duo Armonico Consonante"
            count == 3 && hasBinauralBeat && overallScore >= 74 -> "Triade Binaurale di Rilassamento Profondo"
            count >= 7 && overallScore >= 80 -> "Set Completo dei 7 Centri • Bagno Sonoro Master"
            count >= 7 -> "Orchestra Armonica Immersiva ($count Campane)"
            avgF < 175.0 && overallScore >= 75 -> "Set Somatico Profondo • Radicamento e Terra"
            avgF > 360.0 && overallScore >= 75 -> "Set Armonico Cristallino • Chiarezza e Luce"
            spanRatio >= 2.8 && overallScore >= 82 -> "Set Master da Concerto • Ampio Spettro"
            overallScore >= 85 -> "Set Armonico Master • Risonanza Pura"
            overallScore >= 74 -> "Set Terapeutico Equilibrato • Sound Healing"
            overallScore >= 62 -> "Set Meditativo Progressivo • Contrasti Timbrici"
            else -> "Set Timbrico Sequenziale • Esplorazione Sonora"
        }
    }

    private fun computeBowlLevelAffinities(bowl: SingingBowlEntity): BowlAffinities {
        val ac = bowl.percussionAnalysis ?: bowl.rimmingAnalysis
        val f0 = ac?.fundamentalHz ?: 220.0
        val hnr = ac?.harmonicToNoiseRatioDb ?: 18.0
        val stab = ac?.fundamentalStabilityCents ?: 4.0
        val consonance = ac?.modalConsonanceIndex ?: 70.0
        val sustainT20 = ac?.sustainT20Sec ?: 12.0
        val edt = ac?.schroederEdtSec ?: 8.0
        val depthIdx = ac?.soundDepthIndex ?: 55.0
        val beatHz = ac?.beatFrequencyHz ?: 0.0
        val beatDepth = ac?.beatModulationDepthPercent ?: 0.0
        val purity = bowl.qualityReport.timbralPurityScore.toDouble()
        val modalRichness = bowl.qualityReport.modalRichnessScore.toDouble()

        val bio = if (ac != null && (
                bowl.qualityReport.bioacousticProfile.timbreWarmthScore < 0 ||
                bowl.qualityReport.bioacousticProfile.somaticVibrationScore < 0 ||
                bowl.qualityReport.bioacousticProfile.soundPenetrationScore < 0
            )
        ) {
            QualityScorer.computeBioacousticProfile(
                acoustic = ac,
                diameterMm = bowl.diameterMm,
                weightGrams = bowl.weightGrams,
                totalScore = bowl.totalQualityScore,
                tier = bowl.qualityReport.qualityTier
            )
        } else {
            bowl.qualityReport.bioacousticProfile
        }

        val freqDetoxScore = when {
            f0 >= 380.0 -> 95.0
            f0 >= 280.0 -> 78.0 + ((f0 - 280.0) / 100.0) * 17.0
            f0 >= 210.0 -> 52.0 + ((f0 - 210.0) / 70.0) * 26.0
            else -> 28.0
        }
        val clarityScore = ((hnr.coerceIn(5.0, 42.0) / 42.0) * 45.0 +
            (purity / 100.0) * 35.0 +
            (max(0.0, 20.0 - stab * 2.5))).coerceIn(0.0, 100.0)
        val penetrationBonus = bio.soundPenetrationScore.coerceIn(0, 100) * 0.25
        val detoxAffinity = (freqDetoxScore * 0.45 + clarityScore * 0.35 + penetrationBonus * 0.80).coerceIn(0.0, 100.0)

        val freqRelaxScore = when {
            f0 in 150.0..295.0 -> 92.0
            f0 in 115.0..150.0 -> 78.0
            f0 in 295.0..380.0 -> 72.0
            else -> 48.0
        }
        val warmth = bio.timbreWarmthScore.coerceIn(0, 100).toDouble()
        val sustainScore = ((sustainT20.coerceIn(3.0, 35.0) / 35.0) * 100.0)
        val relaxationAffinity = (
            warmth * 0.35 +
            freqRelaxScore * 0.25 +
            consonance * 0.22 +
            sustainScore * 0.18
        ).coerceIn(0.0, 100.0)

        val freqHypnoScore = when {
            f0 <= 165.0 -> 96.0
            f0 <= 215.0 -> 80.0 + ((215.0 - f0) / 50.0) * 16.0
            f0 <= 290.0 -> 55.0 + ((290.0 - f0) / 75.0) * 25.0
            else -> 32.0
        }
        val selfBeatScore = if (beatDepth >= 7.0 && beatHz in 0.7..8.0) {
            (65.0 + min(35.0, beatDepth * 0.9)).coerceIn(0.0, 100.0)
        } else if (beatDepth >= 4.0) {
            50.0
        } else {
            30.0
        }
        val somatic = bio.somaticVibrationScore.coerceIn(0, 100).toDouble()
        val hypnoticAffinity = (
            somatic * 0.35 +
            freqHypnoScore * 0.30 +
            depthIdx * 0.15 +
            selfBeatScore * 0.20
        ).coerceIn(0.0, 100.0)

        val massScore = ((bowl.weightGrams.coerceIn(400.0, 3200.0) - 400.0) / 2800.0 * 100.0)
        val lowFreqBodyScore = when {
            f0 <= 145.0 -> 98.0
            f0 <= 185.0 -> 82.0 + ((185.0 - f0) / 40.0) * 16.0
            f0 <= 240.0 -> 55.0 + ((240.0 - f0) / 55.0) * 27.0
            else -> 25.0
        }
        val somaticBodyAffinity = (
            somatic * 0.40 +
            lowFreqBodyScore * 0.35 +
            massScore * 0.25
        ).coerceIn(0.0, 100.0)

        val stabScore = max(0.0, 100.0 - stab * 8.0)
        val pureHarmonyAffinity = (
            consonance * 0.45 +
            modalRichness * 0.30 +
            stabScore * 0.25
        ).coerceIn(0.0, 100.0)

        val edtScore = ((edt.coerceIn(2.0, 24.0) / 24.0) * 100.0)
        val sustainEnvelopeAffinity = (
            sustainScore * 0.45 +
            edtScore * 0.30 +
            warmth * 0.25
        ).coerceIn(0.0, 100.0)

        return BowlAffinities(
            detox = detoxAffinity,
            relaxation = relaxationAffinity,
            hypnotic = hypnoticAffinity,
            somaticBody = somaticBodyAffinity,
            pureHarmony = pureHarmonyAffinity,
            sustainEnvelope = sustainEnvelopeAffinity
        )
    }

    private fun selectCandidatePoolForDesign(
        availableBowls: List<SingingBowlEntity>,
        pinnedBowlIds: Set<Long>,
        scoreFn: (SingingBowlEntity) -> Double
    ): List<SingingBowlEntity> {
        if (availableBowls.size <= 68) return availableBowls

        val selectedMap = LinkedHashMap<Long, SingingBowlEntity>()
        availableBowls.filter { it.id in pinnedBowlIds }.forEach { selectedMap[it.id] = it }

        availableBowls.sortedByDescending { scoreFn(it) }
            .take(32)
            .forEach { selectedMap[it.id] = it }

        val bands = listOf(
            availableBowls.filter { ((it.percussionAnalysis ?: it.rimmingAnalysis)?.fundamentalHz ?: 220.0) < 175.0 },
            availableBowls.filter { ((it.percussionAnalysis ?: it.rimmingAnalysis)?.fundamentalHz ?: 220.0) in 175.0..260.0 },
            availableBowls.filter { ((it.percussionAnalysis ?: it.rimmingAnalysis)?.fundamentalHz ?: 220.0) in 260.0..380.0 },
            availableBowls.filter { ((it.percussionAnalysis ?: it.rimmingAnalysis)?.fundamentalHz ?: 220.0) > 380.0 }
        )
        for (band in bands) {
            band.sortedByDescending { scoreFn(it) }
                .take(8)
                .forEach { if (selectedMap.size < 68) selectedMap[it.id] = it }
        }

        val byFreq = availableBowls.sortedBy { (it.percussionAnalysis ?: it.rimmingAnalysis)?.fundamentalHz ?: 220.0 }
        val currentSnapshot = selectedMap.values.toList()
        for (anchor in currentSnapshot.take(16)) {
            if (selectedMap.size >= 68) break
            val fA = (anchor.percussionAnalysis ?: anchor.rimmingAnalysis)?.fundamentalHz ?: continue
            val partner = byFreq.firstOrNull { cand ->
                cand.id !in selectedMap &&
                    abs(((cand.percussionAnalysis ?: cand.rimmingAnalysis)?.fundamentalHz ?: 0.0) - fA) in 1.2..6.5
            }
            if (partner != null) selectedMap[partner.id] = partner
        }

        return selectedMap.values.toList()
    }

    fun comparePair(bowlA: SingingBowlEntity, bowlB: SingingBowlEntity): PairCompatibilityResult {
        val aA = bowlA.percussionAnalysis ?: bowlA.rimmingAnalysis
        val aB = bowlB.percussionAnalysis ?: bowlB.rimmingAnalysis

        val fA = aA?.fundamentalHz ?: 220.0
        val fB = aB?.fundamentalHz ?: 220.0
        val fLow = min(fA, fB)
        val fHigh = max(fA, fB)
        val freqRatio = fHigh / fLow

        val semitones = 12.0 * log2(freqRatio)
        val roundedSemi = semitones.roundToInt()
        val centsOffset = (semitones - roundedSemi) * 100.0
        val diffHz = fHigh - fLow

        val bestJust = JUST_RATIOS
            .map { (r, label) -> label to (1200.0 * log2(freqRatio / r)) }
            .minByOrNull { abs(it.second) }
        val justMatchString = if (bestJust != null && abs(bestJust.second) <= 14.0) {
            "${bestJust.first} (${String.format("%+.1f", bestJust.second)} cents)"
        } else null

        val intervalName = when (roundedSemi % 12) {
            0 -> if (roundedSemi == 0) "Unisono" else "Ottava (${roundedSemi / 12}x)"
            1 -> "Seconda minore (Dissonanza stretta)"
            2 -> "Seconda maggiore"
            3 -> "Terza minore"
            4 -> "Terza maggiore"
            5 -> "Quarta giusta"
            6 -> "Tritono (Quarta eccedente)"
            7 -> "Quinta giusta"
            8 -> "Sesta minore"
            9 -> "Sesta maggiore"
            10 -> "Settima minore"
            11 -> "Settima maggiore"
            else -> "Intervallo composto"
        }

        val directBeat = if (diffHz <= 15.0) diffHz else null

        val partialsA = aA?.partials ?: emptyList()
        val partialsB = aB?.partials ?: emptyList()
        var totalRoughness = 0.0
        var harmonicLockBonus = 0.0
        val interactions = mutableListOf<PartialInteraction>()

        for (p1 in partialsA) {
            val w1 = 10.0.pow(p1.relativeDb / 20.0)
            for (p2 in partialsB) {
                val w2 = 10.0.pow(p2.relativeDb / 20.0)
                val df = abs(p1.frequencyHz - p2.frequencyHz)
                val fMean = 0.5 * (p1.frequencyHz + p2.frequencyHz)
                val cbw = 24.7 * (4.37 * (fMean / 1000.0) + 1.0)
                val x = df / cbw

                if (df <= 1.2) {
                    harmonicLockBonus += w1 * w2 * 14.0
                    interactions.add(
                        PartialInteraction(
                            partialAIndex = p1.index,
                            partialAFreqHz = p1.frequencyHz,
                            partialBIndex = p2.index,
                            partialBFreqHz = p2.frequencyHz,
                            diffHz = df,
                            interactionType = "Fusione armonica"
                        )
                    )
                } else if (df in 1.2..6.5) {
                    harmonicLockBonus += w1 * w2 * 6.0
                    interactions.add(
                        PartialInteraction(
                            partialAIndex = p1.index,
                            partialAFreqHz = p1.frequencyHz,
                            partialBIndex = p2.index,
                            partialBFreqHz = p2.frequencyHz,
                            diffHz = df,
                            interactionType = "Battimento binaurale (${String.format("%.2f", df)} Hz)"
                        )
                    )
                } else if (x < 1.2 && df > 6.5) {
                    val pairRoughness = (x / 0.25) * exp(1.0 - (x / 0.25))
                    totalRoughness += w1 * w2 * pairRoughness
                    if (w1 * w2 * pairRoughness > 0.15) {
                        interactions.add(
                            PartialInteraction(
                                partialAIndex = p1.index,
                                partialAFreqHz = p1.frequencyHz,
                                partialBIndex = p2.index,
                                partialBFreqHz = p2.frequencyHz,
                                diffHz = df,
                                interactionType = "Attrito banda critica"
                            )
                        )
                    }
                }
            }
        }

        val intervalBonus = when (roundedSemi % 12) {
            0, 7 -> 24.0
            5, 4, 3, 9 -> 15.0
            else -> 0.0
        }
        val justBonus = if (justMatchString != null) 6.0 else 0.0
        val tuningPenalty = min(18.0, abs(centsOffset) * 0.30)
        val roughnessPenalty = min(45.0, totalRoughness * 26.0)

        val score = (72.0 + intervalBonus + justBonus + min(15.0, harmonicLockBonus) - tuningPenalty - roughnessPenalty)
            .toInt()
            .coerceIn(0, 100)

        val advice = when {
            directBeat != null && directBeat in 0.5..4.5 ->
                "Coppia binaurale eccellente: genera un battimento acustico naturale di ${String.format("%.2f", directBeat)} Hz ideale per rilassamento profondo."
            score >= 82 ->
                "Altissima consonanza armonica ($intervalName${justMatchString?.let { " - $it" } ?: ""}): le parziali si fondono creando un campo risonante avvolgente."
            score >= 62 ->
                "Buona compatibilità ($intervalName, scarto ${String.format("%+.0f", centsOffset)} cents): utilizzabile sia in sequenza che con tocco alternato."
            else ->
                "Forte attrito armonico ($intervalName): sconsigliato il suono simultaneo per trattamenti rilassanti; preferire l'uso in progressione."
        }

        return PairCompatibilityResult(
            bowlAId = bowlA.id,
            bowlBId = bowlB.id,
            bowlAName = bowlA.name,
            bowlBName = bowlB.name,
            freqAHz = fA,
            freqBHz = fB,
            intervalSemitones = semitones,
            intervalDescription = "$intervalName (${String.format("%+.1f", centsOffset)} cents)",
            directBeatHz = directBeat,
            consonanceScore = score,
            therapeuticRecommendation = advice,
            justIntonationMatch = justMatchString,
            crossPartialInteractions = interactions.take(8),
            spectralOverlapIndex = (min(15.0, harmonicLockBonus) / 15.0) * 100.0
        )
    }

    fun buildCompatibilityMatrix(bowls: List<SingingBowlEntity>): CompatibilityMatrixReport {
        val sorted = bowls.sortedBy { (it.percussionAnalysis ?: it.rimmingAnalysis)?.fundamentalHz ?: 220.0 }
        val n = sorted.size
        val matrix = Array(n) { IntArray(n) { 100 } }
        val pairs = mutableListOf<PairCompatibilityResult>()

        for (i in 0 until n) {
            for (j in (i + 1) until n) {
                val res = comparePair(sorted[i], sorted[j])
                matrix[i][j] = res.consonanceScore
                matrix[j][i] = res.consonanceScore
                pairs.add(res)
            }
        }

        val avgScore = if (pairs.isNotEmpty()) pairs.map { it.consonanceScore }.average() else 100.0

        return CompatibilityMatrixReport(
            bowlIds = sorted.map { it.id },
            bowlCodes = sorted.map { it.catalogCode },
            bowlNames = sorted.map { it.name },
            frequenciesHz = sorted.map { (it.percussionAnalysis ?: it.rimmingAnalysis)?.fundamentalHz ?: 220.0 },
            matrixScores = matrix.map { it.toList() },
            pairDetails = pairs,
            averageConsonanceScore = avgScore
        )
    }

    fun buildTherapeuticProtocolDetails(
        sortedBowls: List<SingingBowlEntity>,
        matrix: CompatibilityMatrixReport,
        levels: SetCharacteristicLevels,
        archetype: HarmonicSetArchetype?,
        sessionDurationMin: Int = archetype?.suggestedDurationMin ?: 45,
        sessionMode: SessionContextMode = SessionContextMode.PERSONAL_BODY_AND_SPACE
    ): ProtocolTextsBundle {
        val freqs = matrix.frequenciesHz
        val minF = freqs.minOrNull() ?: 120.0
        val maxF = freqs.maxOrNull() ?: 440.0
        val binauralPairs = matrix.pairDetails.filter { (it.directBeatHz ?: 99.0) in 0.8..12.0 }
        val purePairsCount = matrix.pairDetails.count { it.justIntonationMatch != null || it.consonanceScore >= 82 }

        val archName = archetype?.takeIf { it != HarmonicSetArchetype.CUSTOM }?.label
            ?: "Set Armonico Combinato (${levels.extendedSummaryBadge()})"

        val functionAndEffects = buildString {
            if (sessionMode == SessionContextMode.COLLECTIVE_FLOOR_RESONANCE) {
                append("[Sessione Collettiva — Risonanza da Pavimento] ")
            } else {
                append("[Sessione Personale — Corpo & Spazio Sonoro] ")
            }
            append("Il set \"$archName\" opera su un'estensione frequenziale compresa tra ${String.format(Locale.US, "%.1f", minF)} Hz e ${String.format(Locale.US, "%.1f", maxF)} Hz ")
            append("con un indice di consonanza inter-campana di ${String.format(Locale.US, "%.1f", matrix.averageConsonanceScore)}/100. ")
            if (binauralPairs.isNotEmpty()) {
                val p = binauralPairs.first()
                val beatVal = p.directBeatHz ?: 3.5
                val waveBand = when {
                    beatVal < 4.0 -> "Delta (0.5–4 Hz, rigenerazione profonda e sospensione del senso del tempo)"
                    beatVal <= 7.5 -> "Theta (4–7.5 Hz, stato onirico, creatività intuitiva e rilascio emotivo)"
                    else -> "Alpha (8–12 Hz, calma vigile e presenza mentale)"
                }
                append("L'interazione tra ${p.bowlAName} e ${p.bowlBName} genera un battimento acustico naturale di ${String.format(Locale.US, "%.2f", beatVal)} Hz che favorisce la sincronizzazione cerebrale in banda $waveBand. ")
            }
            if (levels.somaticBodyLevel >= 2 || minF < 175.0) {
                append("Le componenti gravi ad alta massa meccanica trasmettono micro-vibrazioni meccaniche ai tessuti e ai liquidi corporei, stimolando il nervo vago e la risposta parasimpatica. ")
            }
            if (levels.mentalDetoxLevel >= 2) {
                append("I sovratoni cristallini puri ad elevato rapporto armonico/rumore (HNR) interrompono i circuiti del rimuginio cognitivo, creando uno spazio mentale limpido e silenzioso. ")
            }
            if (archetype == HarmonicSetArchetype.GROUP_FLOOR_SOUND_BATH) {
                append("Progettato per sessioni di gruppo sul pavimento: la disposizione perimetrale/circolare crea un campo acustico uniforme e suggestivo per tutti i partecipanti.")
            }
        }

        val therapeuticBenefits = buildString {
            val items = mutableListOf<String>()
            if (levels.mentalDetoxLevel >= 2) {
                items.add("• Detox Mentale & Chiarezza: riduzione immediata del sovraccarico cognitivo, miglioramento della concentrazione e silenzio interiore.")
            }
            if (levels.relaxationLevel >= 2) {
                items.add("• Rilassamento Somatico: scioglimento delle tensioni miofasciali profonde, rallentamento della frequenza cardiaca e regolarizzazione del respiro.")
            }
            if (levels.hypnoticJourneyLevel >= 2) {
                items.add("• Viaggio Ipnotico & Meditativo: facilitazione degli stati di coscienza non ordinari (onde Theta/Delta), visualizzazione guidata e riequilibrio emotivo.")
            }
            if (levels.somaticBodyLevel >= 2) {
                items.add("• Trattamento Corporeo Diretto: trasmissione vibratoria profonda su plesso solare, torace, colonna vertebrale e articolazioni.")
            }
            if (purePairsCount >= 1 || levels.pureHarmonyLevel >= 2) {
                items.add("• Risonanza Armonica Avvolgente: fusione delle parziali naturali (quinte, quarte e ottave giuste) ideale per bagni sonori di gruppo e armonizzazione ambientale.")
            }
            if (items.isEmpty()) {
                items.add("• Riequilibrio Psico-Acustico Generale: armonizzazione progressiva attraverso timbri complementari.")
            }
            append(items.joinToString("\n"))
        }

        val playingGuide = buildString {
            if (sessionMode == SessionContextMode.COLLECTIVE_FLOOR_RESONANCE) {
                append("0. Assetto Collettivo sul Pavimento: appoggiare ogni campana su anello o cuscino morbido a pavimento a 50–80 cm dall'area dei partecipanti, distanziando le campane tra loro di almeno 35–50 cm per evitare interferenze meccaniche sul piano d'appoggio e favorire la libera propagazione ondulatoria nella stanza.\n")
            } else {
                append("0. Assetto Personale (Corpo & Spazio): disporre la persona in posizione supina o seduta comoda; collocare sul corpo solo le campane con indicazione di appoggio diretto (verificando stabilità e comfort) e disporre le altre intorno nello spazio sonoro.\n")
            }
            append("1. Scelta dei Battenti (Mallets): utilizzare un battente grande in feltro morbido per le campane gravi (< 190 Hz) in modo da estrarre la fondamentale F0 calda senza spigoli metallici; impiegare feltro medio o legno rivestito per le campane intermedie e acute per far emergere la brillantezza di F1/F2.\n")
            append("2. Modalità A (Percussione) vs Modalità B (Sfregamento): iniziare ogni fase con tocchi percussivi spaziati lasciando decadere almeno il 60% del tempo T20 prima del colpo successivo. Introdurre lo sfregamento continuo (Modalità B) con rotazione lenta e pressione costante sul bordo esterno per creare un tappeto armonico continuo e modulare il Wha-Wha.\n")
            append("3. Gestione delle Coppie Binaurali e Accordi: quando due campane distano meno di 7 Hz, percuoterle a distanza di 1,5 secondi l'una dall'altra per innescare la pulsazione binaurale; evitare invece di percuotere simultaneamente campane con intervalli dissonanti stretti, preferendo l'alternanza temporale.")
            if (archetype == HarmonicSetArchetype.GROUP_FLOOR_SOUND_BATH) {
                append("\n4. Disposizione sul Pavimento per Gruppo: appoggiare ogni campana su apposito cuscino/anello isolante sul pavimento (legno, tappeto o stuoia) a 40–70 cm dai partecipanti disposti a cerchio o righe parallele, lasciando libera la circolazione dell'operatore.")
            }
        }

        // Assegna zone corporee e spaziali univoche e bilanciate per lo schema grafico
        val primaryBinaural = binauralPairs.firstOrNull()
        val usedZones = mutableSetOf<BodyPlacementZone>()
        var semicircleSideToggle = false

        val bowlRoles = sortedBowls.mapIndexed { idx, b ->
            val ac = b.percussionAnalysis ?: b.rimmingAnalysis
            val f0 = ac?.fundamentalHz ?: 220.0
            val note = ac?.let {
                if (it.preferredReference == TuningReference.HZ_432) it.noteName432 else it.noteName440
            } ?: "--"

            val zone: BodyPlacementZone = when {
                primaryBinaural != null && b.id == primaryBinaural.bowlAId && BodyPlacementZone.EARS_BINAURAL_LEFT !in usedZones ->
                    BodyPlacementZone.EARS_BINAURAL_LEFT
                primaryBinaural != null && b.id == primaryBinaural.bowlBId && BodyPlacementZone.EARS_BINAURAL_RIGHT !in usedZones ->
                    BodyPlacementZone.EARS_BINAURAL_RIGHT
                f0 < 165.0 && BodyPlacementZone.SOLAR_PLEXUS !in usedZones ->
                    BodyPlacementZone.SOLAR_PLEXUS
                f0 < 195.0 && BodyPlacementZone.PELVIS_LOWER !in usedZones ->
                    BodyPlacementZone.PELVIS_LOWER
                f0 in 195.0..265.0 && BodyPlacementZone.HEART_CHEST !in usedZones ->
                    BodyPlacementZone.HEART_CHEST
                f0 > 350.0 && BodyPlacementZone.CROWN_ABOVE_HEAD !in usedZones ->
                    BodyPlacementZone.CROWN_ABOVE_HEAD
                idx == 0 && BodyPlacementZone.FEET_GROUNDING !in usedZones ->
                    BodyPlacementZone.FEET_GROUNDING
                idx == sortedBowls.lastIndex && BodyPlacementZone.CROWN_ABOVE_HEAD !in usedZones ->
                    BodyPlacementZone.CROWN_ABOVE_HEAD
                else -> {
                    semicircleSideToggle = !semicircleSideToggle
                    if (semicircleSideToggle) BodyPlacementZone.SEMICIRCLE_LEFT else BodyPlacementZone.SEMICIRCLE_RIGHT
                }
            }
            usedZones.add(zone)

            val role = when (zone) {
                BodyPlacementZone.EARS_BINAURAL_LEFT -> "Coppia Binaurale Sx • Induzione Theta/Alpha"
                BodyPlacementZone.EARS_BINAURAL_RIGHT -> "Coppia Binaurale Dx • Induzione Theta/Alpha"
                BodyPlacementZone.SOLAR_PLEXUS -> "Ancora Somatica Sul Corpo • Plesso Solare"
                BodyPlacementZone.PELVIS_LOWER -> "Radicamento Somatico • Bacino / Lombare"
                BodyPlacementZone.HEART_CHEST -> "Risonanza Centrale Sul Corpo • Torace / Cuore"
                BodyPlacementZone.CROWN_ABOVE_HEAD -> "Apertura Cristallina & Detox • Corona"
                BodyPlacementZone.FEET_GROUNDING -> "Radicamento Terra • Base dei Piedi"
                BodyPlacementZone.SEMICIRCLE_LEFT -> "Ponte Armonico Laterale Sx (Polifonia)"
                BodyPlacementZone.SEMICIRCLE_RIGHT -> "Ponte Armonico Laterale Dx (Polifonia)"
            }

            val placement = when (zone) {
                BodyPlacementZone.EARS_BINAURAL_LEFT -> "A sinistra del capo (25–35 cm dall'orecchio Sx) per effetto stereo binaurale"
                BodyPlacementZone.EARS_BINAURAL_RIGHT -> "A destra del capo (25–35 cm dall'orecchio Dx) per effetto stereo binaurale"
                BodyPlacementZone.SOLAR_PLEXUS -> "Appoggio diretto sul corpo: plesso solare / addome centrale"
                BodyPlacementZone.PELVIS_LOWER -> "Appoggio diretto sul corpo: basso ventre / zona lombare"
                BodyPlacementZone.HEART_CHEST -> "Appoggio diretto sul corpo: centro del petto / sterno"
                BodyPlacementZone.CROWN_ABOVE_HEAD -> "Oltre la sommità del capo (30–40 cm dalla corona) per diffusione"
                BodyPlacementZone.FEET_GROUNDING -> "Ai piedi della persona (20–30 cm dalle piante) per radicamento"
                BodyPlacementZone.SEMICIRCLE_LEFT -> "Semicerchio armonico esterno sinistro (altezza spalle/fianco)"
                BodyPlacementZone.SEMICIRCLE_RIGHT -> "Semicerchio armonico esterno destro (altezza spalle/fianco)"
            }

            val mallet = when {
                f0 < 180.0 -> "Battente grande in feltro morbido (estrazione F0 profonda)"
                f0 <= 330.0 -> "Battente medio in feltro + batacchio legno/pelle per sfregamento B"
                else -> "Battente piccolo/medio compatto per attacco nitido e armonici"
            }

            val finalRole = if (sessionMode == SessionContextMode.COLLECTIVE_FLOOR_RESONANCE) {
                "$role • Postazione Pavimento #${idx + 1}"
            } else {
                role
            }
            val finalPlacement = if (sessionMode == SessionContextMode.COLLECTIVE_FLOOR_RESONANCE) {
                "Sul pavimento (cuscino/anello isolante, perimetro gruppo #${idx + 1} • rif.: $placement)"
            } else {
                placement
            }
            BowlSetRoleInfo(
                bowlCode = b.catalogCode,
                bowlName = b.name,
                frequencyHz = f0,
                noteName = note,
                roleTitle = finalRole,
                bodyOrSpacePlacement = finalPlacement,
                malletRecommendation = mallet,
                placementZone = zone
            )
        }

        val totalMin = sessionDurationMin.coerceIn(15, 120)
        val t1End = (totalMin * 0.18).roundToInt().coerceAtLeast(3)
        val t2End = (totalMin * 0.48).roundToInt().coerceAtLeast(t1End + 4)
        val t3End = (totalMin * 0.85).roundToInt().coerceAtLeast(t2End + 5)

        val highBowls = sortedBowls.takeLast(min(2, sortedBowls.size))
        val midBowls = if (sortedBowls.size >= 3) {
            sortedBowls.subList(1, sortedBowls.size - 1)
        } else {
            sortedBowls
        }
        val lowBowls = sortedBowls.take(min(2, sortedBowls.size))

        fun formatList(list: List<SingingBowlEntity>): String =
            list.joinToString(", ") { b ->
                val f = (b.percussionAnalysis ?: b.rimmingAnalysis)?.fundamentalHz ?: 0.0
                "${b.catalogCode} (${String.format(Locale.US, "%.0f", f)} Hz)"
            }

        val steps = listOf(
            SetExecutionPhaseStep(
                phaseTitle = "FASE 1 • Apertura & Detox Mentale",
                timeRange = "00:00 – ${String.format(Locale.US, "%02d:00", t1End)} (${t1End} min)",
                bowlsInvolved = formatList(highBowls.reversed()),
                excitationMode = "Modalità A (Percussione nitida)",
                executionInstructions = "Tocchi singoli spaziati ogni 12–15 secondi partendo dalla frequenza più acuta a scendere. Lasciare estinguere l'onda prima del colpo successivo.",
                acousticGoal = "Interrompere il flusso dei pensieri, schiarire il campo percettivo e centrare l'attenzione."
            ),
            SetExecutionPhaseStep(
                phaseTitle = "FASE 2 • Espansione Armonica & Rilassamento",
                timeRange = "${String.format(Locale.US, "%02d:00", t1End)} – ${String.format(Locale.US, "%02d:00", t2End)} (${t2End - t1End} min)",
                bowlsInvolved = formatList(midBowls),
                excitationMode = "Misto A + B (Percussione morbida + Sfregamento)",
                executionInstructions = "Alternare accordi consonanti (quinte/ottave) con sfregamento continuo lento sul bordo per sovrapporre gli armonici F1/F2 a dinamica dolce (mp).",
                acousticGoal = "Distensione muscolare progressiva, rallentamento respiratorio e apertura del respiro toracico."
            ),
            SetExecutionPhaseStep(
                phaseTitle = "FASE 3 • Immersione Profonda & Viaggio Ipnotico",
                timeRange = "${String.format(Locale.US, "%02d:00", t2End)} – ${String.format(Locale.US, "%02d:00", t3End)} (${t3End - t2End} min)",
                bowlsInvolved = formatList(lowBowls) + if (binauralPairs.isNotEmpty()) " + Coppia Binaurale" else "",
                excitationMode = "Modalità A grave + B continuo (Layering)",
                executionInstructions = "Percussione morbida sulle campane gravi (ogni 18–20 sec) combinata con l'attivazione sfasata di 1,5s della coppia binaurale per sostenere il battimento Theta/Delta.",
                acousticGoal = "Risonanza somatica tissutale profonda, stato onirico rigenerativo e sospensione del tempo."
            ),
            SetExecutionPhaseStep(
                phaseTitle = "FASE 4 • Silenzio Integrativo & Rientro",
                timeRange = "${String.format(Locale.US, "%02d:00", t3End)} – ${String.format(Locale.US, "%02d:00", totalMin)} (${totalMin - t3End} min)",
                bowlsInvolved = "Silenzio + Chiusura ${highBowls.lastOrNull()?.catalogCode ?: sortedBowls.last().catalogCode}",
                excitationMode = "Silenzio assoluto + 1 tocco cristallino finale",
                executionInstructions = "Mantenere 3–4 minuti di silenzio completo dopo l'ultima coda RT60; concludere con un singolo tocco leggero sulla campana più luminosa per favorire il rientro.",
                acousticGoal = "Integrazione neuro-acustica dei benefici e risveglio vigile ed equilibrato."
            )
        )

        return ProtocolTextsBundle(
            functionAndEffects = functionAndEffects,
            therapeuticBenefits = therapeuticBenefits,
            playingGuide = playingGuide,
            executionSteps = steps,
            bowlRoles = bowlRoles
        )
    }

    data class ProtocolTextsBundle(
        val functionAndEffects: String,
        val therapeuticBenefits: String,
        val playingGuide: String,
        val executionSteps: List<SetExecutionPhaseStep>,
        val bowlRoles: List<BowlSetRoleInfo>
    )

    fun ensureProtocolPopulated(
        setDesign: HarmonicSetDesignResult,
        sessionDurationMin: Int = 45,
        sessionMode: SessionContextMode = setDesign.sessionMode
    ): HarmonicSetDesignResult {
        val sorted = setDesign.selectedBowls.sortedBy {
            (it.percussionAnalysis ?: it.rimmingAnalysis)?.fundamentalHz ?: Double.MAX_VALUE
        }
        if (sorted.isEmpty()) return setDesign
        val effectiveMode = if (
            sessionMode == SessionContextMode.PERSONAL_BODY_AND_SPACE &&
            setDesign.setArchetypeLabel.contains("Gruppo", ignoreCase = true)
        ) {
            SessionContextMode.COLLECTIVE_FLOOR_RESONANCE
        } else {
            sessionMode
        }
        val bundle = buildTherapeuticProtocolDetails(
            sortedBowls = sorted,
            matrix = setDesign.matrix,
            levels = setDesign.appliedLevels,
            archetype = HarmonicSetArchetype.entries.firstOrNull { it.label == setDesign.setArchetypeLabel },
            sessionDurationMin = sessionDurationMin,
            sessionMode = effectiveMode
        )
        return setDesign.copy(
            selectedBowls = sorted,
            sessionMode = effectiveMode,
            functionAndEffectsItalian = bundle.functionAndEffects,
            therapeuticBenefitsItalian = bundle.therapeuticBenefits,
            playingTechniqueGuideItalian = bundle.playingGuide,
            executionTimelineSteps = bundle.executionSteps,
            bowlRolesAndPlacement = bundle.bowlRoles
        )
    }

    fun designHarmonicSet(
        availableBowls: List<SingingBowlEntity>,
        desiredCount: Int,
        preferredTuning: TuningReference? = null,
        levels: SetCharacteristicLevels = SetCharacteristicLevels(),
        archetype: HarmonicSetArchetype? = null,
        pinnedBowlIds: Set<Long> = emptySet(),
        excludedBowlIds: Set<Long> = emptySet()
    ): HarmonicSetDesignResult? {
        val effectiveExcluded = excludedBowlIds - pinnedBowlIds
        val eligibleBowls = if (effectiveExcluded.isEmpty()) {
            availableBowls
        } else {
            availableBowls.filter { it.id !in effectiveExcluded }
        }
        val targetN = desiredCount.coerceIn(2, 14)
        if (eligibleBowls.size < 2) return null
        val actualN = min(targetN, eligibleBowls.size)
        val normLevels = levels.clamped()
        val totalWeight = (
            normLevels.mentalDetoxLevel +
            normLevels.relaxationLevel +
            normLevels.hypnoticJourneyLevel +
            normLevels.somaticBodyLevel +
            normLevels.pureHarmonyLevel +
            normLevels.sustainEnvelopeLevel
        ).coerceAtLeast(1).toDouble()

        val wDetox = normLevels.mentalDetoxLevel / totalWeight
        val wRelax = normLevels.relaxationLevel / totalWeight
        val wHypno = normLevels.hypnoticJourneyLevel / totalWeight
        val wSomatic = normLevels.somaticBodyLevel / totalWeight
        val wPure = normLevels.pureHarmonyLevel / totalWeight
        val wSustain = normLevels.sustainEnvelopeLevel / totalWeight

        val fullAffinityMap = eligibleBowls.associate { it.id to computeBowlLevelAffinities(it) }

        fun bowlIntrinsicFitness(b: SingingBowlEntity): Double {
            val ac = b.percussionAnalysis ?: b.rimmingAnalysis
            val baseQuality = b.totalQualityScore * 0.24
            val tuningFit = when (preferredTuning) {
                TuningReference.HZ_432 -> max(0.0, 22.0 - abs(ac?.centsDeviation432 ?: 25.0) * 0.75)
                TuningReference.HZ_440 -> max(0.0, 22.0 - abs(ac?.centsDeviation440 ?: 25.0) * 0.75)
                null -> 11.0
            }
            val aff = fullAffinityMap[b.id] ?: BowlAffinities(60.0, 60.0, 60.0, 60.0, 60.0, 60.0)
            val levelAlignment = (
                aff.detox * wDetox +
                aff.relaxation * wRelax +
                aff.hypnotic * wHypno +
                aff.somaticBody * wSomatic +
                aff.pureHarmony * wPure +
                aff.sustainEnvelope * wSustain
            ) * 0.58
            return baseQuality + tuningFit + levelAlignment
        }

        val candidatePool = selectCandidatePoolForDesign(
            availableBowls = eligibleBowls,
            pinnedBowlIds = pinnedBowlIds,
            scoreFn = ::bowlIntrinsicFitness
        )

        val pairMap = mutableMapOf<Pair<Long, Long>, PairCompatibilityResult>()
        for (i in candidatePool.indices) {
            for (j in (i + 1) until candidatePool.size) {
                val a = candidatePool[i]
                val b = candidatePool[j]
                val res = comparePair(a, b)
                pairMap[a.id to b.id] = res
                pairMap[b.id to a.id] = res
            }
        }

        val validPinned = candidatePool.filter { it.id in pinnedBowlIds }.take(actualN)
        val validPinnedIds = validPinned.map { it.id }.toSet()

        fun evaluateSubsetObjective(subset: List<SingingBowlEntity>): Double {
            if (subset.size < 2) return bowlIntrinsicFitness(subset.first())
            var pairSum = 0.0
            var pairCnt = 0
            var spacingScore = 0.0
            var binauralPairsCount = 0
            var justMatchesCount = 0

            for (i in subset.indices) {
                val fA = (subset[i].percussionAnalysis ?: subset[i].rimmingAnalysis)?.fundamentalHz ?: 220.0
                for (j in (i + 1) until subset.size) {
                    val fB = (subset[j].percussionAnalysis ?: subset[j].rimmingAnalysis)?.fundamentalHz ?: 220.0
                    val pairRes = pairMap[subset[i].id to subset[j].id]
                    pairSum += pairRes?.consonanceScore?.toDouble() ?: 70.0
                    if (pairRes?.justIntonationMatch != null) justMatchesCount++
                    pairCnt++
                    val diff = abs(fA - fB)
                    if (diff in 1.0..6.5) binauralPairsCount++
                    spacingScore += when {
                        diff < 0.8 -> -22.0
                        diff in 1.0..6.5 -> when {
                            normLevels.hypnoticJourneyLevel >= 2 -> 14.0
                            normLevels.pureHarmonyLevel >= 3 && normLevels.hypnoticJourneyLevel == 0 -> -14.0
                            normLevels.hypnoticJourneyLevel == 0 -> -9.0
                            else -> 4.0
                        }
                        diff > 18.0 -> 3.5
                        else -> -3.5
                    }
                }
            }
            val avgCons = if (pairCnt > 0) pairSum / pairCnt else 70.0
            val avgSpacing = if (pairCnt > 0) spacingScore / pairCnt else 0.0
            val intrinsicAvg = subset.map { bowlIntrinsicFitness(it) }.average()

            val maxD = subset.maxOf { fullAffinityMap[it.id]?.detox ?: 50.0 }
            val maxR = subset.maxOf { fullAffinityMap[it.id]?.relaxation ?: 50.0 }
            val maxH = subset.maxOf { fullAffinityMap[it.id]?.hypnotic ?: 50.0 }
            val maxS = subset.maxOf { fullAffinityMap[it.id]?.somaticBody ?: 50.0 }
            val maxP = subset.maxOf { fullAffinityMap[it.id]?.pureHarmony ?: 50.0 }
            val maxSu = subset.maxOf { fullAffinityMap[it.id]?.sustainEnvelope ?: 50.0 }

            val avgD = subset.map { fullAffinityMap[it.id]?.detox ?: 50.0 }.average()
            val avgR = subset.map { fullAffinityMap[it.id]?.relaxation ?: 50.0 }.average()
            val avgH = subset.map { fullAffinityMap[it.id]?.hypnotic ?: 50.0 }.average()
            val avgS = subset.map { fullAffinityMap[it.id]?.somaticBody ?: 50.0 }.average()
            val avgP = subset.map { fullAffinityMap[it.id]?.pureHarmony ?: 50.0 }.average()
            val avgSu = subset.map { fullAffinityMap[it.id]?.sustainEnvelope ?: 50.0 }.average()

            val coverageBonus = (
                (normLevels.mentalDetoxLevel / 3.0) * (maxD * 0.55 + avgD * 0.45) +
                (normLevels.relaxationLevel / 3.0) * (maxR * 0.55 + avgR * 0.45) +
                (normLevels.hypnoticJourneyLevel / 3.0) * (maxH * 0.55 + avgH * 0.45) +
                (normLevels.somaticBodyLevel / 3.0) * (maxS * 0.55 + avgS * 0.45) +
                (normLevels.pureHarmonyLevel / 3.0) * (maxP * 0.55 + avgP * 0.45) +
                (normLevels.sustainEnvelopeLevel / 3.0) * (maxSu * 0.55 + avgSu * 0.45)
            ) * 0.14

            val freqs = subset.map { (it.percussionAnalysis ?: it.rimmingAnalysis)?.fundamentalHz ?: 220.0 }
            val spanRatio = if ((freqs.minOrNull() ?: 1.0) > 1.0) (freqs.maxOrNull() ?: 1.0) / (freqs.minOrNull() ?: 1.0) else 1.0

            val archetypeBonus = when (archetype) {
                HarmonicSetArchetype.SEVEN_CENTERS_FULL_SCALE -> if (spanRatio >= 2.2) 10.0 else 0.0
                HarmonicSetArchetype.SPATIAL_POLAR_CONTRAST -> if (spanRatio >= 2.4) 11.0 else 0.0
                HarmonicSetArchetype.PURE_CONCERT_HARMONY -> justMatchesCount * 3.5
                HarmonicSetArchetype.BINAURAL_THETA_TRANCE -> if (binauralPairsCount >= 1) 12.0 else -6.0
                HarmonicSetArchetype.SOMATIC_BODY_MASSAGE -> if ((freqs.minOrNull() ?: 220.0) < 170.0) 9.0 else 0.0
                else -> if (normLevels.hypnoticJourneyLevel >= 2 && binauralPairsCount >= 1) 7.5 else 0.0
            }

            val consWeight = if (normLevels.pureHarmonyLevel >= 3) 0.68 else 0.60
            return avgCons * consWeight + intrinsicAvg * (1.0 - consWeight) + avgSpacing + coverageBonus + archetypeBonus
        }

        var bestSet = emptyList<SingingBowlEntity>()
        var bestObjective = Double.NEGATIVE_INFINITY

        val unpinnedCandidates = candidatePool.filter { it.id !in validPinnedIds }
        val orderedSeeds = if (validPinned.isNotEmpty()) {
            listOf(validPinned.first())
        } else {
            unpinnedCandidates.sortedByDescending { bowlIntrinsicFitness(it) }.take(min(12, unpinnedCandidates.size))
        }

        for (seed in orderedSeeds) {
            val current = if (validPinned.isNotEmpty()) {
                validPinned.toMutableList()
            } else {
                mutableListOf(seed)
            }
            val currentIds = current.map { it.id }.toMutableSet()
            val remaining = candidatePool.filter { it.id !in currentIds }.toMutableList()

            while (current.size < actualN && remaining.isNotEmpty()) {
                var bestCand: SingingBowlEntity? = null
                var bestCandScore = Double.NEGATIVE_INFINITY

                for (cand in remaining) {
                    current.add(cand)
                    val candObj = evaluateSubsetObjective(current)
                    current.removeAt(current.lastIndex)
                    if (candObj > bestCandScore) {
                        bestCandScore = candObj
                        bestCand = cand
                    }
                }

                if (bestCand != null) {
                    current.add(bestCand)
                    remaining.remove(bestCand)
                } else break
            }

            if (remaining.isNotEmpty() && current.size >= 2) {
                var improved = true
                var passes = 0
                while (improved && passes < 6) {
                    improved = false
                    passes++
                    var baseObj = evaluateSubsetObjective(current)
                    var bestSwapIdx = -1
                    var bestRemIdx = -1
                    for (selIdx in current.indices) {
                        if (current[selIdx].id in validPinnedIds) continue
                        val originalBowl = current[selIdx]
                        for (remIdx in remaining.indices) {
                            val candBowl = remaining[remIdx]
                            current[selIdx] = candBowl
                            val candObj = evaluateSubsetObjective(current)
                            if (candObj > baseObj + 0.05) {
                                baseObj = candObj
                                bestSwapIdx = selIdx
                                bestRemIdx = remIdx
                            }
                        }
                        current[selIdx] = originalBowl
                    }
                    if (bestSwapIdx >= 0 && bestRemIdx >= 0) {
                        val swappedOut = current[bestSwapIdx]
                        val swappedIn = remaining[bestRemIdx]
                        current[bestSwapIdx] = swappedIn
                        remaining[bestRemIdx] = swappedOut
                        improved = true
                    }
                }
            }

            val objective = evaluateSubsetObjective(current)
            if (objective > bestObjective) {
                bestObjective = objective
                bestSet = current.sortedBy { (it.percussionAnalysis ?: it.rimmingAnalysis)?.fundamentalHz ?: 220.0 }
            }
        }

        val finalMatrix = buildCompatibilityMatrix(bestSet)
        val freqs = finalMatrix.frequenciesHz
        val minF = freqs.minOrNull() ?: 0.0
        val maxF = freqs.maxOrNull() ?: 0.0

        val overallScore = (finalMatrix.averageConsonanceScore * 0.72 +
            bestSet.map { it.totalQualityScore }.average() * 0.28).toInt().coerceIn(0, 100)

        val tuningLabel = when (preferredTuning) {
            TuningReference.HZ_432 -> "Diapason 432 Hz"
            TuningReference.HZ_440 -> "Standard 440 Hz"
            null -> "Accordo Misto / Organico"
        }

        val sequence = bestSet.mapIndexed { idx, b ->
            val ac = b.percussionAnalysis ?: b.rimmingAnalysis
            val note = if (preferredTuning == TuningReference.HZ_432) ac?.noteName432 else ac?.noteName440
            "${idx + 1}. ${b.name} (${String.format("%.1f", ac?.fundamentalHz ?: 0.0)} Hz • ${note ?: "-"})"
        }

        val archetypeTitle = archetype?.takeIf { it != HarmonicSetArchetype.CUSTOM }?.label
            ?: "Combinazione Su Misura (${normLevels.summaryBadge()})"

        val protocolBundle = buildTherapeuticProtocolDetails(
            sortedBowls = bestSet,
            matrix = finalMatrix,
            levels = normLevels,
            archetype = archetype,
            sessionDurationMin = archetype?.suggestedDurationMin ?: 45
        )

        val summary = buildString {
            append("$archetypeTitle [${normLevels.extendedSummaryBadge()}] — ")
            append("Estensione ${String.format("%.1f", minF)}–${String.format("%.1f", maxF)} Hz, ")
            append("consonanza media ${String.format("%.1f", finalMatrix.averageConsonanceScore)}/100.")
        }

        val verdictLbl = deriveCompatibilityVerdict(overallScore)
        val charName = deriveSetCharacterName(bestSet, overallScore, minF, maxF, finalMatrix, normLevels, archetype)

        return HarmonicSetDesignResult(
            targetCount = bestSet.size,
            tuningPreference = tuningLabel,
            selectedBowls = bestSet,
            overallSetHarmonyScore = overallScore,
            averagePairConsonance = finalMatrix.averageConsonanceScore,
            frequencySpanHz = minF to maxF,
            recommendedSequence = sequence,
            setSummaryItalian = summary,
            matrix = finalMatrix,
            setCharacterName = charName,
            compatibilityVerdictLabel = verdictLbl,
            appliedLevels = normLevels,
            setArchetypeLabel = archetypeTitle,
            functionAndEffectsItalian = protocolBundle.functionAndEffects,
            therapeuticBenefitsItalian = protocolBundle.therapeuticBenefits,
            playingTechniqueGuideItalian = protocolBundle.playingGuide,
            executionTimelineSteps = protocolBundle.executionSteps,
            bowlRolesAndPlacement = protocolBundle.bowlRoles
        )
    }

    fun evaluateCustomSet(
        selectedBowls: List<SingingBowlEntity>,
        preferredTuning: TuningReference? = null
    ): HarmonicSetDesignResult? {
        val limited = selectedBowls.distinctBy { it.id }.take(9)
        if (limited.size < 2) return null

        val sorted = limited.sortedBy { (it.percussionAnalysis ?: it.rimmingAnalysis)?.fundamentalHz ?: 220.0 }
        val matrix = buildCompatibilityMatrix(sorted)
        val freqs = matrix.frequenciesHz
        val minF = freqs.minOrNull() ?: 100.0
        val maxF = freqs.maxOrNull() ?: 500.0
        val avgQuality = sorted.map { it.totalQualityScore }.average()
        val overallScore = (matrix.averageConsonanceScore * 0.72 + avgQuality * 0.28).roundToInt().coerceIn(25, 100)

        val affinities = sorted.map { computeBowlLevelAffinities(it) }
        val estimatedLevels = SetCharacteristicLevels(
            mentalDetoxLevel = ((affinities.map { it.detox }.average() / 100.0) * 3.0).roundToInt().coerceIn(0, 3),
            relaxationLevel = ((affinities.map { it.relaxation }.average() / 100.0) * 3.0).roundToInt().coerceIn(0, 3),
            hypnoticJourneyLevel = ((affinities.map { it.hypnotic }.average() / 100.0) * 3.0).roundToInt().coerceIn(0, 3),
            somaticBodyLevel = ((affinities.map { it.somaticBody }.average() / 100.0) * 3.0).roundToInt().coerceIn(0, 3),
            pureHarmonyLevel = ((affinities.map { it.pureHarmony }.average() / 100.0) * 3.0).roundToInt().coerceIn(0, 3),
            sustainEnvelopeLevel = ((affinities.map { it.sustainEnvelope }.average() / 100.0) * 3.0).roundToInt().coerceIn(0, 3)
        )

        val protocolBundle = buildTherapeuticProtocolDetails(
            sortedBowls = sorted,
            matrix = matrix,
            levels = estimatedLevels,
            archetype = null,
            sessionDurationMin = 45
        )

        val sequence = sorted.mapIndexed { idx, b ->
            val f = (b.percussionAnalysis ?: b.rimmingAnalysis)?.fundamentalHz ?: 0.0
            "${idx + 1}. ${b.catalogCode} (${b.name}) — ${String.format("%.1f", f)} Hz"
        }

        val verdictLbl = deriveCompatibilityVerdict(overallScore)
        val charName = deriveSetCharacterName(sorted, overallScore, minF, maxF, matrix)
        val summary = "$verdictLbl — Punteggio set: $overallScore/100 " +
            "(consonanza media coppie: ${String.format("%.1f", matrix.averageConsonanceScore)}/100, " +
            "estensione ${String.format("%.1f", minF)}–${String.format("%.1f", maxF)} Hz)."

        return HarmonicSetDesignResult(
            targetCount = sorted.size,
            tuningPreference = preferredTuning?.label ?: "Misto / Libero",
            selectedBowls = sorted,
            overallSetHarmonyScore = overallScore,
            averagePairConsonance = matrix.averageConsonanceScore,
            frequencySpanHz = minF to maxF,
            recommendedSequence = sequence,
            setSummaryItalian = summary,
            matrix = matrix,
            setCharacterName = charName,
            compatibilityVerdictLabel = verdictLbl,
            appliedLevels = estimatedLevels,
            setArchetypeLabel = "Set Manuale (${estimatedLevels.summaryBadge()})",
            functionAndEffectsItalian = protocolBundle.functionAndEffects,
            therapeuticBenefitsItalian = protocolBundle.therapeuticBenefits,
            playingTechniqueGuideItalian = protocolBundle.playingGuide,
            executionTimelineSteps = protocolBundle.executionSteps,
            bowlRolesAndPlacement = protocolBundle.bowlRoles
        )
    }
}
