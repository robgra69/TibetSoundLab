package com.tibetsound.lab.domain.comparator

import com.tibetsound.lab.data.local.SingingBowlEntity
import com.tibetsound.lab.dsp.TuningReference
import kotlinx.serialization.Serializable
import kotlin.math.*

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
    val compatibilityVerdictLabel: String = ""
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
        matrix: CompatibilityMatrixReport
    ): String {
        val count = sortedBowls.size
        val hasBinauralBeat = matrix.pairDetails.any { (it.directBeatHz ?: 99.0) in 0.8..7.5 }
        val avgF = if (matrix.frequenciesHz.isNotEmpty()) matrix.frequenciesHz.average() else 220.0
        val spanRatio = if (minF > 1.0) maxF / minF else 1.0

        return when {
            count == 2 && hasBinauralBeat && overallScore >= 72 ->
                "Duo Binaurale Onirico (Onde Alpha / Theta)"
            count == 2 && overallScore >= 80 ->
                "Duo Armonico Consonante"
            count == 3 && hasBinauralBeat && overallScore >= 74 ->
                "Triade Binaurale di Rilassamento Profondo"
            count >= 7 && overallScore >= 80 ->
                "Set Completo dei 7 Centri • Bagno Sonoro Master"
            count >= 7 ->
                "Orchestra Armonica Immersiva ($count Campane)"
            avgF < 175.0 && overallScore >= 75 ->
                "Set Somatico Profondo • Radicamento e Terra"
            avgF > 360.0 && overallScore >= 75 ->
                "Set Armonico Cristallino • Chiarezza e Luce"
            spanRatio >= 2.8 && overallScore >= 82 ->
                "Set Master da Concerto • Ampio Spettro"
            overallScore >= 85 ->
                "Set Armonico Master • Risonanza Pura"
            overallScore >= 74 ->
                "Set Terapeutico Equilibrato • Sound Healing"
            overallScore >= 62 ->
                "Set Meditativo Progressivo • Contrasti Timbrici"
            else ->
                "Set Timbrico Sequenziale • Esplorazione Sonora"
        }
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

    /**
     * Costruisce la matrice di compatibilità N x N per tutte le campane passate.
     */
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

    /**
     * Progetta un set armonico ottimale da 3 a 14 campane massimizzando la consonanza globale,
     * la coerenza di diapason (432 Hz / 440 Hz / Misto) e la distribuzione di registro.
     */
    fun designHarmonicSet(
        availableBowls: List<SingingBowlEntity>,
        desiredCount: Int,
        preferredTuning: TuningReference? = null
    ): HarmonicSetDesignResult? {
        val targetN = desiredCount.coerceIn(3, 14)
        if (availableBowls.size < 3) return null
        val actualN = min(targetN, availableBowls.size)

        // Pre-calcola le compatibilità a coppie
        val pairMap = mutableMapOf<Pair<Long, Long>, PairCompatibilityResult>()
        for (i in availableBowls.indices) {
            for (j in (i + 1) until availableBowls.size) {
                val a = availableBowls[i]
                val b = availableBowls[j]
                val res = comparePair(a, b)
                pairMap[a.id to b.id] = res
                pairMap[b.id to a.id] = res
            }
        }

        fun bowlIntrinsicFitness(b: SingingBowlEntity): Double {
            val ac = b.percussionAnalysis ?: b.rimmingAnalysis
            val baseQuality = b.totalQualityScore * 0.35
            val tuningFit = when (preferredTuning) {
                TuningReference.HZ_432 -> max(0.0, 25.0 - abs(ac?.centsDeviation432 ?: 25.0) * 0.8)
                TuningReference.HZ_440 -> max(0.0, 25.0 - abs(ac?.centsDeviation440 ?: 25.0) * 0.8)
                null -> 12.0
            }
            return baseQuality + tuningFit
        }

        // Ricerca multi-start greedy + swap refinement per trovare il sottoinsieme di dimensione actualN con punteggio massimo
        var bestSet = emptyList<SingingBowlEntity>()
        var bestObjective = Double.NEGATIVE_INFINITY

        val orderedSeeds = availableBowls.sortedByDescending { bowlIntrinsicFitness(it) }.take(min(10, availableBowls.size))

        for (seed in orderedSeeds) {
            val current = mutableListOf(seed)
            val remaining = availableBowls.filter { it.id != seed.id }.toMutableList()

            while (current.size < actualN && remaining.isNotEmpty()) {
                var bestCand: SingingBowlEntity? = null
                var bestCandScore = Double.NEGATIVE_INFINITY

                for (cand in remaining) {
                    val fCand = (cand.percussionAnalysis ?: cand.rimmingAnalysis)?.fundamentalHz ?: 220.0
                    val avgPair = current.map { existing ->
                        pairMap[existing.id to cand.id]?.consonanceScore?.toDouble() ?: 70.0
                    }.average()

                    // Penalizza frequenze troppo vicine non binaurali (< 12 Hz ma > 4.5 Hz) o duplicati identici
                    val minFreqDist = current.minOf { existing ->
                        val fEx = (existing.percussionAnalysis ?: existing.rimmingAnalysis)?.fundamentalHz ?: 220.0
                        abs(fEx - fCand)
                    }
                    val spacingBonus = when {
                        minFreqDist < 0.8 -> -25.0 // stesso identico tono
                        minFreqDist in 1.0..4.5 -> 8.0 // coppia binaurale intenzionale
                        minFreqDist > 18.0 -> 6.0 // buona separazione di registro
                        else -> -6.0
                    }

                    val candObjective = avgPair * 1.15 + bowlIntrinsicFitness(cand) * 0.5 + spacingBonus
                    if (candObjective > bestCandScore) {
                        bestCandScore = candObjective
                        bestCand = cand
                    }
                }

                if (bestCand != null) {
                    current.add(bestCand)
                    remaining.remove(bestCand)
                } else break
            }

            fun evaluateSubsetObjective(subset: List<SingingBowlEntity>): Double {
                if (subset.size < 2) return bowlIntrinsicFitness(subset.first())
                var pairSum = 0.0
                var pairCnt = 0
                var spacingScore = 0.0
                for (i in subset.indices) {
                    val fA = (subset[i].percussionAnalysis ?: subset[i].rimmingAnalysis)?.fundamentalHz ?: 220.0
                    for (j in (i + 1) until subset.size) {
                        val fB = (subset[j].percussionAnalysis ?: subset[j].rimmingAnalysis)?.fundamentalHz ?: 220.0
                        pairSum += pairMap[subset[i].id to subset[j].id]?.consonanceScore?.toDouble() ?: 70.0
                        pairCnt++
                        val diff = abs(fA - fB)
                        spacingScore += when {
                            diff < 0.8 -> -18.0
                            diff in 1.0..4.5 -> 5.5
                            diff > 18.0 -> 3.0
                            else -> -3.0
                        }
                    }
                }
                val avgCons = if (pairCnt > 0) pairSum / pairCnt else 70.0
                val avgSpacing = if (pairCnt > 0) spacingScore / pairCnt else 0.0
                val intrinsicAvg = subset.map { bowlIntrinsicFitness(it) }.average()
                return avgCons * 0.72 + intrinsicAvg * 0.28 + avgSpacing
            }

            // Raffinamento 2-opt: scambia localmente coppie (campana nel set <-> campana esclusa) finché migliora l'armonia globale
            if (remaining.isNotEmpty() && current.size >= 3) {
                var improved = true
                var passes = 0
                while (improved && passes < 6) {
                    improved = false
                    passes++
                    var baseObj = evaluateSubsetObjective(current)
                    var bestSwapIdx = -1
                    var bestRemIdx = -1
                    for (selIdx in current.indices) {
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

            // Calcola punteggio globale dell'intero set candidato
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

        val overallScore = (finalMatrix.averageConsonanceScore * 0.75 +
            bestSet.map { it.totalQualityScore }.average() * 0.25).toInt().coerceIn(0, 100)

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

        val summary = buildString {
            append("Set armonico ottimizzato da ${bestSet.size} campane ($tuningLabel) ")
            append("con escursione frequenziale da ${String.format("%.1f", minF)} Hz a ${String.format("%.1f", maxF)} Hz. ")
            append("Consonanza media inter-campana: ${String.format("%.1f", finalMatrix.averageConsonanceScore)}/100. ")
            append("Ideale per bagni sonori progressivi e tessiture polifoniche prolungate.")
        }

        val verdictLbl = deriveCompatibilityVerdict(overallScore)
        val charName = deriveSetCharacterName(bestSet, overallScore, minF, maxF, finalMatrix)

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
            compatibilityVerdictLabel = verdictLbl
        )
    }

    /**
     * Valuta un set personalizzato scelto manualmente dall'utente (da 2 fino a 9 campane),
     * calcolando il grado di compatibilità complessivo e suggerendo l'utilizzo ottimale.
     */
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

        val compatLabel = when {
            overallScore >= 85 -> "Compatibilità Eccellente (Set Armonico da Concerto / Master)"
            overallScore >= 74 -> "Ottima Compatibilità (Set Terapeutico Equilibrato)"
            overallScore >= 62 -> "Buona Compatibilità (Set Versatile con Contrasti Timbrici)"
            else -> "Compatibilità Moderata (Consigliato uso sequenziale, non simultaneo)"
        }

        val optimalUsage = when {
            sorted.size >= 7 && overallScore >= 75 ->
                "Utilizzo ottimale: Bagno sonoro immersivo completo, armonizzazione dei 7 centri energetici e sessioni di gruppo."
            sorted.size in 4..6 && overallScore >= 75 ->
                "Utilizzo ottimale: Trattamento individuale completo (radicamento, cuore e rilassamento profondo) e meditazione guidata."
            sorted.size in 2..3 && matrix.pairDetails.any { (it.directBeatHz ?: 99.0) in 0.8..6.0 } ->
                "Utilizzo ottimale: Induzione binaurale (onde Alpha/Theta), rilassamento rapido e lavoro mirato sul sistema nervoso."
            overallScore >= 68 ->
                "Utilizzo ottimale: Pratiche meditative, transizioni sonore progressive e sessioni di riequilibrio."
            else ->
                "Utilizzo ottimale: Suonare le campane in sequenza alternata (una alla volta) per valorizzarne i timbri distinti."
        }

        val sequence = sorted.mapIndexed { idx, b ->
            val f = (b.percussionAnalysis ?: b.rimmingAnalysis)?.fundamentalHz ?: 0.0
            "${idx + 1}. ${b.catalogCode} (${b.name}) — ${String.format("%.1f", f)} Hz"
        }

        val summary = "$compatLabel — Punteggio set: $overallScore/100 " +
            "(consonanza media coppie: ${String.format("%.1f", matrix.averageConsonanceScore)}/100, " +
            "estensione ${String.format("%.1f", minF)}–${String.format("%.1f", maxF)} Hz). $optimalUsage"

        val verdictLbl = deriveCompatibilityVerdict(overallScore)
        val charName = deriveSetCharacterName(sorted, overallScore, minF, maxF, matrix)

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
            compatibilityVerdictLabel = verdictLbl
        )
    }
}
