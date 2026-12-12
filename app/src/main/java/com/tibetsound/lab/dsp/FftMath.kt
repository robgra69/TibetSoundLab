package com.tibetsound.lab.dsp

import kotlin.math.*

data class SpectralPeak(
    val binIndex: Int,
    val frequencyHz: Double,
    val magnitudeDb: Double,
    val linearAmplitude: Double
)

object FftMath {

    fun fft(real: DoubleArray, imag: DoubleArray) {
        val n = real.size
        require(n > 0 && (n and (n - 1)) == 0) { "La dimensione FFT deve essere una potenza di 2" }

        var j = 0
        for (i in 0 until n) {
            if (i < j) {
                val tempR = real[i]; real[i] = real[j]; real[j] = tempR
                val tempI = imag[i]; imag[i] = imag[j]; imag[j] = tempI
            }
            var m = n shr 1
            while (m >= 1 && j >= m) {
                j -= m
                m = m shr 1
            }
            j += m
        }

        var step = 1
        while (step < n) {
            val halfStep = step
            step = step shl 1
            val theta = -PI / halfStep
            val wStepR = cos(theta)
            val wStepI = sin(theta)

            for (group in 0 until n step step) {
                var wR = 1.0
                var wI = 0.0
                for (pair in 0 until halfStep) {
                    val idx1 = group + pair
                    val idx2 = idx1 + halfStep

                    val tR = wR * real[idx2] - wI * imag[idx2]
                    val tI = wR * imag[idx2] + wI * real[idx2]

                    real[idx2] = real[idx1] - tR
                    imag[idx2] = imag[idx1] - tI
                    real[idx1] += tR
                    imag[idx1] += tI

                    val nextWR = wR * wStepR - wI * wStepI
                    wI = wR * wStepI + wI * wStepR
                    wR = nextWR
                }
            }
        }
    }

    fun ifft(real: DoubleArray, imag: DoubleArray) {
        val n = real.size
        for (i in 0 until n) imag[i] = -imag[i]
        fft(real, imag)
        for (i in 0 until n) {
            real[i] /= n.toDouble()
            imag[i] = -imag[i] / n.toDouble()
        }
    }

    fun applyBlackmanHarrisWindow(samples: DoubleArray): DoubleArray {
        val n = samples.size
        val out = DoubleArray(n)
        val a0 = 0.35875
        val a1 = 0.48829
        val a2 = 0.14128
        val a3 = 0.01168
        val factor = 2.0 * PI / (n - 1)
        for (i in 0 until n) {
            val w = a0 - a1 * cos(factor * i) + a2 * cos(2.0 * factor * i) - a3 * cos(3.0 * factor * i)
            out[i] = samples[i] * w
        }
        return out
    }

    fun computeHilbertEnvelope(signal: FloatArray): DoubleArray {
        var n = 1
        while (n < signal.size) n = n shl 1

        val real = DoubleArray(n) { if (it < signal.size) signal[it].toDouble() else 0.0 }
        val imag = DoubleArray(n)

        fft(real, imag)

        for (k in 1 until n / 2) {
            real[k] *= 2.0
            imag[k] *= 2.0
        }
        for (k in (n / 2 + 1) until n) {
            real[k] = 0.0
            imag[k] = 0.0
        }

        ifft(real, imag)

        return DoubleArray(signal.size) { i ->
            hypot(real[i], imag[i])
        }
    }

    fun findSpectralPeaks(
        magnitudesDb: DoubleArray,
        linearMagnitudes: DoubleArray,
        sampleRate: Int,
        fftSize: Int,
        minFreqHz: Double = 55.0,
        maxFreqHz: Double = 8000.0,
        prominenceDb: Double = 12.0
    ): List<SpectralPeak> {
        val peaks = mutableListOf<SpectralPeak>()
        val minBin = max(2, (minFreqHz * fftSize / sampleRate).toInt())
        val maxBin = min(magnitudesDb.size - 3, (maxFreqHz * fftSize / sampleRate).toInt())

        val globalMaxDb = magnitudesDb.slice(minBin..maxBin).maxOrNull() ?: return emptyList()
        val floorThreshold = globalMaxDb - 55.0

        for (k in minBin..maxBin) {
            val beta = magnitudesDb[k]
            if (beta < floorThreshold) continue

            val alpha = magnitudesDb[k - 1]
            val gamma = magnitudesDb[k + 1]

            if (beta > alpha && beta >= gamma) {
                val localLeft = magnitudesDb.slice(max(1, k - 8) until k).minOrNull() ?: alpha
                val localRight = magnitudesDb.slice((k + 1)..min(magnitudesDb.size - 1, k + 8)).minOrNull() ?: gamma
                val prominence = beta - max(localLeft, localRight)

                if (prominence >= prominenceDb) {
                    val denom = alpha - 2.0 * beta + gamma
                    val delta = if (abs(denom) > 1e-12) 0.5 * (alpha - gamma) / denom else 0.0
                    val exactBin = k + delta.coerceIn(-0.5, 0.5)
                    val exactFreq = exactBin * sampleRate.toDouble() / fftSize
                    val exactDb = beta - 0.25 * (alpha - gamma) * delta

                    peaks.add(
                        SpectralPeak(
                            binIndex = k,
                            frequencyHz = exactFreq,
                            magnitudeDb = exactDb,
                            linearAmplitude = linearMagnitudes[k]
                        )
                    )
                }
            }
        }
        return peaks.sortedByDescending { it.magnitudeDb }
    }

    fun goertzelPowerDb(frame: FloatArray, targetFreqHz: Double, sampleRate: Int): Double {
        val n = frame.size
        val k = (0.5 + (n * targetFreqHz) / sampleRate).toInt()
        val omega = (2.0 * PI * k) / n
        val coeff = 2.0 * cos(omega)
        var s0 = 0.0
        var s1 = 0.0
        var s2 = 0.0

        for (i in 0 until n) {
            s0 = frame[i].toDouble() + coeff * s1 - s2
            s2 = s1
            s1 = s0
        }
        val power = (s1 * s1 + s2 * s2 - s1 * s2 * coeff) / (n * n)
        return 10.0 * log10(max(power, 1e-15))
    }
}
