package com.tibetsound.lab.domain.comparator

import com.tibetsound.lab.data.local.SingingBowlEntity
import kotlin.math.*

data class PairCompatibilityResult(
    val bowlAName: String,
    val bowlBName: String,
    val freqAHz: Double,
    val freqBHz: Double,
    val intervalSemitones: Double,
    val intervalDescription: String,
    val directBeatHz: Double?,
    val consonanceScore: Int,
    val therapeuticRecommendation: String
)

object HarmonicComparator {

    fun comparePair(bowlA: SingingBowlEntity, bowlB: SingingBowlEntity): PairCompatibilityResult {
        val aA = bowlA.percussionAnalysis ?: bowlA.rimmingAnalysis
        val aB = bowlB.percussionAnalysis ?: bowlB.rimmingAnalysis

        val fA = aA?.fundamentalHz ?: 220.0
        val fB = aB?.fundamentalHz ?: 220.0
        val fLow = min(fA, fB)
        val fHigh = max(fA, fB)

        val semitones = 12.0 * log2(fHigh / fLow)
        val roundedSemi = semitones.roundToInt()
        val centsOffset = (semitones - roundedSemi) * 100.0
        val diffHz = fHigh - fLow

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

        for (p1 in partialsA) {
            val w1 = 10.0.pow(p1.relativeDb / 20.0)
            for (p2 in partialsB) {
                val w2 = 10.0.pow(p2.relativeDb / 20.0)
                val df = abs(p1.frequencyHz - p2.frequencyHz)
                val fMean = 0.5 * (p1.frequencyHz + p2.frequencyHz)
                val cbw = 24.7 * (4.37 * (fMean / 1000.0) + 1.0)
                val x = df / cbw
                val pairRoughness = if (x < 1.2 && df > 3.5) {
                    (x / 0.25) * exp(1.0 - (x / 0.25))
                } else 0.0
                totalRoughness += w1 * w2 * pairRoughness
            }
        }

        val intervalBonus = when (roundedSemi % 12) {
            0, 7 -> 25.0
            5, 4, 3, 9 -> 15.0
            else -> 0.0
        }
        val tuningPenalty = min(20.0, abs(centsOffset) * 0.35)
        val roughnessPenalty = min(45.0, totalRoughness * 28.0)

        val score = (75.0 + intervalBonus - tuningPenalty - roughnessPenalty).toInt().coerceIn(0, 100)

        val advice = when {
            directBeat != null && directBeat in 0.5..4.5 ->
                "Coppia binaurale eccellente: genera un battimento acustico naturale di ${String.format("%.2f", directBeat)} Hz ideale per rilassamento profondo."
            score >= 80 ->
                "Altissima consonanza armonica ($intervalName): le parziali si fondono senza rugosità spettrale."
            score >= 60 ->
                "Buona compatibilità ($intervalName, scarto ${String.format("%+.0f", centsOffset)} cents): utilizzabile in sequenza o con tocco alternato."
            else ->
                "Forte attrito armonico ($intervalName): sconsigliato il suono simultaneo per trattamenti rilassanti."
        }

        return PairCompatibilityResult(
            bowlAName = bowlA.name,
            bowlBName = bowlB.name,
            freqAHz = fA,
            freqBHz = fB,
            intervalSemitones = semitones,
            intervalDescription = "$intervalName (${String.format("%+.1f", centsOffset)} cents)",
            directBeatHz = directBeat,
            consonanceScore = score,
            therapeuticRecommendation = advice
        )
    }
}
