package com.tibetsound.lab.dsp

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

@Serializable
enum class ExcitationMode {
    PERCUSSION,
    RIMMING
}

@Serializable
enum class TuningReference {
    HZ_440,
    HZ_432
}

@Serializable
data class HarmonicPartial(
    val index: Int,
    val frequencyHz: Double,
    val ratioToFundamental: Double,
    val relativeDb: Double,
    val noteName440: String,
    val centsDeviation440: Double,
    val noteName432: String,
    val centsDeviation432: Double,
    val decayRt60Sec: Double? = null
)

@Serializable
data class AcousticAnalysisResult(
    val fundamentalHz: Double,
    val noteName440: String,
    val centsDeviation440: Double,
    val noteName432: String,
    val centsDeviation432: Double,
    val closerReference: TuningReference,
    val partials: List<HarmonicPartial>,
    val spectralCentroidHz: Double,
    val harmonicToNoiseRatioDb: Double,
    val spectralFlatness: Double,
    val sustainT20Sec: Double,
    val sustainT30Sec: Double,
    val sustainRt60Sec: Double,
    val beatFrequencyHz: Double,
    val beatModulationDepthPercent: Double,
    val beatClassification: String,
    val hasMetallicBuzzOrCrack: Boolean,
    val buzzDiagnosticNote: String,
    val detectedExcitationMode: ExcitationMode,
    val attackRiseTimeSec: Double,
    val crestFactor: Double,
    val noiseFloorDb: Double,
    val peakLevelDb: Double,
    val spectrumDisplayPoints: List<Float>,
    val wavFilePath: String
)

class AudioAnalyzerEngine(
    private val sampleRate: Int = 44100
) {
    private val _liveSpectrum = MutableStateFlow<List<Float>>(List(128) { 0f })
    val liveSpectrum: StateFlow<List<Float>> = _liveSpectrum

    private val _liveRmsDb = MutableStateFlow(-90.0)
    val liveRmsDb: StateFlow<Double> = _liveRmsDb

    private var calibratedNoiseFloorDb: Double = -68.0

    companion object {
        private val NOTE_NAMES = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
        private const val FFT_SIZE = 16384
    }

    @SuppressLint("MissingPermission")
    suspend fun calibrateNoiseFloor(durationMs: Long = 2000L): Double = withContext(Dispatchers.IO) {
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.UNPROCESSED,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            max(minBuf, 4096)
        )

        val frameSamples = sampleRate / 20
        val buffer = ShortArray(frameSamples)
        val frameDbs = mutableListOf<Double>()

        try {
            recorder.startRecording()
            val startTime = System.currentTimeMillis()
            while (isActive && (System.currentTimeMillis() - startTime) < durationMs) {
                val read = recorder.read(buffer, 0, frameSamples)
                if (read > 0) {
                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val norm = buffer[i] / 32768.0
                        sumSq += norm * norm
                    }
                    val rms = sqrt(max(sumSq / read, 1e-15))
                    val db = 20.0 * log10(rms)
                    frameDbs.add(db)
                    _liveRmsDb.value = db
                }
            }
        } finally {
            recorder.stop()
            recorder.release()
        }

        if (frameDbs.isNotEmpty()) {
            val sorted = frameDbs.sorted()
            val p95Index = ((sorted.size - 1) * 0.95).toInt()
            calibratedNoiseFloorDb = sorted[p95Index]
        }
        calibratedNoiseFloorDb
    }

    @SuppressLint("MissingPermission")
    suspend fun recordAndAnalyze(
        outputWavFile: File,
        maxDurationSec: Int = 14
    ): AcousticAnalysisResult = withContext(Dispatchers.IO) {
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.UNPROCESSED,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            max(minBuf, 8192)
        )

        val maxSamples = sampleRate * maxDurationSec
        val recordedShorts = ShortArray(maxSamples)
        var totalSamplesRead = 0
        val readChunk = 2048
        val chunkBuffer = ShortArray(readChunk)

        val liveFftSize = 2048
        val liveRing = FloatArray(liveFftSize)
        var ringPos = 0

        try {
            recorder.startRecording()
            while (isActive && totalSamplesRead < maxSamples) {
                val toRead = min(readChunk, maxSamples - totalSamplesRead)
                val read = recorder.read(chunkBuffer, 0, toRead)
                if (read > 0) {
                    System.arraycopy(chunkBuffer, 0, recordedShorts, totalSamplesRead, read)
                    totalSamplesRead += read

                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val f = chunkBuffer[i] / 32768f
                        sumSq += f * f
                        liveRing[ringPos] = f
                        ringPos = (ringPos + 1) % liveFftSize
                    }
                    val rms = sqrt(max(sumSq / read, 1e-15))
                    _liveRmsDb.value = 20.0 * log10(rms)
                    _liveSpectrum.value = computeQuickDisplaySpectrum(liveRing, ringPos)
                }
            }
        } finally {
            recorder.stop()
            recorder.release()
        }

        val actualShorts = recordedShorts.copyOf(totalSamplesRead)
        writeWavFile(outputWavFile, actualShorts, sampleRate)

        val floatSignal = FloatArray(actualShorts.size) { actualShorts[it] / 32768f }
        analyzeSignal(floatSignal, outputWavFile.absolutePath)
    }

    fun analyzeSignal(signal: FloatArray, wavFilePath: String): AcousticAnalysisResult {
        var peakAbs = 0f
        var peakSampleIdx = 0
        var totalSumSq = 0.0
        for (i in signal.indices) {
            val v = abs(signal[i])
            if (v > peakAbs) {
                peakAbs = v
                peakSampleIdx = i
            }
            totalSumSq += signal[i] * signal[i]
        }
        val peakLevelDb = 20.0 * log10(max(peakAbs.toDouble(), 1e-12))
        val overallRms = sqrt(max(totalSumSq / max(1, signal.size), 1e-15))
        val crestFactor = if (overallRms > 0) peakAbs / overallRms else 1.0

        val thresh10 = peakAbs * 0.10f
        val thresh90 = peakAbs * 0.90f
        var idx10 = 0
        var idx90 = peakSampleIdx
        for (i in 0..peakSampleIdx) {
            if (abs(signal[i]) >= thresh10) {
                idx10 = i
                break
            }
        }
        for (i in idx10..peakSampleIdx) {
            if (abs(signal[i]) >= thresh90) {
                idx90 = i
                break
            }
        }
        val attackRiseTimeSec = max(0.001, (idx90 - idx10).toDouble() / sampleRate)

        val midPoint = signal.size / 2
        var firstHalfEnergy = 0.0
        var secondHalfEnergy = 0.0
        for (i in 0 until midPoint) firstHalfEnergy += signal[i] * signal[i]
        for (i in midPoint until signal.size) secondHalfEnergy += signal[i] * signal[i]
        val sustainedRatio = secondHalfEnergy / max(firstHalfEnergy, 1e-12)

        val excitationMode = if (attackRiseTimeSec >= 0.22 || (sustainedRatio > 0.75 && crestFactor < 4.2)) {
            ExcitationMode.RIMMING
        } else {
            ExcitationMode.PERCUSSION
        }

        val analysisStart = if (excitationMode == ExcitationMode.PERCUSSION) {
            min(max(0, peakSampleIdx + (sampleRate * 0.04).toInt()), max(0, signal.size - FFT_SIZE))
        } else {
            max(0, (signal.size / 2) - (FFT_SIZE / 2))
        }

        val windowed = DoubleArray(FFT_SIZE) { idx ->
            val sIdx = analysisStart + idx
            if (sIdx < signal.size) signal[sIdx].toDouble() else 0.0
        }
        val blackmanWindowed = FftMath.applyBlackmanHarrisWindow(windowed)
        val imag = DoubleArray(FFT_SIZE)
        FftMath.fft(blackmanWindowed, imag)

        val halfN = FFT_SIZE / 2
        val magDb = DoubleArray(halfN)
        val magLin = DoubleArray(halfN)
        var weightedFreqSum = 0.0
        var magSum = 0.0
        var logMagSum = 0.0
        var totalSpectralPower = 0.0

        for (k in 1 until halfN) {
            val re = blackmanWindowed[k]
            val im = imag[k]
            val mag = hypot(re, im) / halfN
            val power = mag * mag
            magLin[k] = mag
            magDb[k] = 20.0 * log10(max(mag, 1e-15))

            val freq = k.toDouble() * sampleRate / FFT_SIZE
            if (freq in 55.0..12000.0) {
                weightedFreqSum += freq * mag
                magSum += mag
                logMagSum += ln(max(power, 1e-24))
                totalSpectralPower += power
            }
        }

        val spectralCentroidHz = if (magSum > 0) weightedFreqSum / magSum else 0.0
        val validBins = ((12000.0 - 55.0) * FFT_SIZE / sampleRate).toInt().coerceAtLeast(1)
        val geometricMean = exp(logMagSum / validBins)
        val arithmeticMean = totalSpectralPower / validBins
        val spectralFlatness = if (arithmeticMean > 0) (geometricMean / arithmeticMean).coerceIn(0.0, 1.0) else 0.0

        val rawPeaks = FftMath.findSpectralPeaks(magDb, magLin, sampleRate, FFT_SIZE)
        val maxPeakDb = rawPeaks.maxOfOrNull { it.magnitudeDb } ?: -60.0
        val significantLowPeaks = rawPeaks.filter { it.magnitudeDb >= maxPeakDb - 24.0 }.sortedBy { it.frequencyHz }
        val fundamentalPeak = significantLowPeaks.firstOrNull()
            ?: rawPeaks.firstOrNull()
            ?: SpectralPeak(10, 220.0, -60.0, 0.001)

        val f0 = fundamentalPeak.frequencyHz
        val (note440, cents440) = frequencyToNoteAndCents(f0, 440.0)
        val (note432, cents432) = frequencyToNoteAndCents(f0, 432.0)
        val closerRef = if (abs(cents432) < abs(cents440)) TuningReference.HZ_432 else TuningReference.HZ_440

        val (t20, t30, rt60) = computeDecayTimes(signal, peakSampleIdx, peakLevelDb)

        val orderedPartialsRaw = rawPeaks
            .filter { it.frequencyHz >= f0 * 0.95 }
            .sortedBy { it.frequencyHz }
            .take(8)

        var harmonicPowerSum = 0.0
        val partials = orderedPartialsRaw.mapIndexed { idx, p ->
            harmonicPowerSum += p.linearAmplitude * p.linearAmplitude
            val (n440, c440) = frequencyToNoteAndCents(p.frequencyHz, 440.0)
            val (n432, c432) = frequencyToNoteAndCents(p.frequencyHz, 432.0)
            val partialRt60 = if (idx < 3) {
                computePartialRt60(signal, peakSampleIdx, p.frequencyHz)
            } else null

            HarmonicPartial(
                index = idx + 1,
                frequencyHz = p.frequencyHz,
                ratioToFundamental = p.frequencyHz / f0,
                relativeDb = p.magnitudeDb - fundamentalPeak.magnitudeDb,
                noteName440 = n440,
                centsDeviation440 = c440,
                noteName432 = n432,
                centsDeviation432 = c432,
                decayRt60Sec = partialRt60
            )
        }

        val noisePower = max(totalSpectralPower - harmonicPowerSum, 1e-18)
        val hnrDb = 10.0 * log10(max(harmonicPowerSum, 1e-18) / noisePower)

        val (beatHz, beatDepthPct, beatLabel) = analyzeBeats(signal, peakSampleIdx)

        val highFreqPeaks = rawPeaks.filter { it.frequencyHz > 4500.0 && it.magnitudeDb > maxPeakDb - 18.0 }
        val hasBuzz = highFreqPeaks.size >= 3 || spectralFlatness > 0.28 || beatHz > 16.0
        val buzzNote = when {
            highFreqPeaks.size >= 3 -> "Rilevate spurie metalliche acute (>4.5 kHz): possibile micro-tensione o difetto di battitura."
            beatHz > 16.0 -> "Modulazione rapida (>16 Hz): battimento aspro/vibrato eccessivo."
            spectralFlatness > 0.28 -> "Elevata componente rumorosa nello spettro: timbro poco focalizzato."
            else -> "Timbro pulito e focalizzato: assenza di ronzii spurii o fratture strutturali."
        }

        val displayPoints = buildLogDisplaySpectrum(magDb, sampleRate, FFT_SIZE, 128)

        return AcousticAnalysisResult(
            fundamentalHz = f0,
            noteName440 = note440,
            centsDeviation440 = cents440,
            noteName432 = note432,
            centsDeviation432 = cents432,
            closerReference = closerRef,
            partials = partials,
            spectralCentroidHz = spectralCentroidHz,
            harmonicToNoiseRatioDb = hnrDb,
            spectralFlatness = spectralFlatness,
            sustainT20Sec = t20,
            sustainT30Sec = t30,
            sustainRt60Sec = rt60,
            beatFrequencyHz = beatHz,
            beatModulationDepthPercent = beatDepthPct,
            beatClassification = beatLabel,
            hasMetallicBuzzOrCrack = hasBuzz,
            buzzDiagnosticNote = buzzNote,
            detectedExcitationMode = excitationMode,
            attackRiseTimeSec = attackRiseTimeSec,
            crestFactor = crestFactor,
            noiseFloorDb = calibratedNoiseFloorDb,
            peakLevelDb = peakLevelDb,
            spectrumDisplayPoints = displayPoints,
            wavFilePath = wavFilePath
        )
    }

    private fun frequencyToNoteAndCents(freqHz: Double, a4Ref: Double): Pair<String, Double> {
        if (freqHz <= 0.0) return "N/D" to 0.0
        val midiExact = 69.0 + 12.0 * log2(freqHz / a4Ref)
        val midiRounded = midiExact.roundToInt()
        val cents = (midiExact - midiRounded) * 100.0
        val noteIndex = ((midiRounded % 12) + 12) % 12
        val octave = (midiRounded / 12) - 1
        return "${NOTE_NAMES[noteIndex]}$octave" to cents
    }

    private fun computeDecayTimes(
        signal: FloatArray,
        peakIdx: Int,
        peakDb: Double
    ): Triple<Double, Double, Double> {
        val frameSize = sampleRate / 20
        val times = mutableListOf<Double>()
        val levels = mutableListOf<Double>()

        val stopThresholdDb = calibratedNoiseFloorDb + 6.0
        var pos = peakIdx
        while (pos + frameSize < signal.size) {
            var sumSq = 0.0
            for (i in pos until (pos + frameSize)) {
                sumSq += signal[i] * signal[i]
            }
            val db = 10.0 * log10(max(sumSq / frameSize, 1e-15))
            if (db <= stopThresholdDb && times.size > 4) break

            times.add((pos - peakIdx).toDouble() / sampleRate)
            levels.add(db)
            pos += frameSize
        }

        if (times.size < 4) return Triple(1.0, 1.5, 3.0)

        val upperBound = peakDb - 3.0
        val lowerBound = max(stopThresholdDb, peakDb - 28.0)
        val fitIndices = levels.indices.filter { levels[it] in lowerBound..upperBound }
        val activeIndices = if (fitIndices.size >= 3) fitIndices else levels.indices.toList()

        val meanT = activeIndices.map { times[it] }.average()
        val meanL = activeIndices.map { levels[it] }.average()
        var num = 0.0
        var den = 0.0
        for (idx in activeIndices) {
            val dt = times[idx] - meanT
            val dl = levels[idx] - meanL
            num += dt * dl
            den += dt * dt
        }

        val slopeDbPerSec = if (den > 1e-9) num / den else -10.0
        val absSlope = max(abs(slopeDbPerSec), 0.3)

        val t20 = 20.0 / absSlope
        val t30 = 30.0 / absSlope
        val rt60 = 60.0 / absSlope
        return Triple(t20, t30, rt60)
    }

    private fun computePartialRt60(signal: FloatArray, peakIdx: Int, targetFreqHz: Double): Double {
        val frameSize = sampleRate / 10
        val times = mutableListOf<Double>()
        val levels = mutableListOf<Double>()
        val frameBuf = FloatArray(frameSize)

        var pos = peakIdx
        while (pos + frameSize < signal.size) {
            System.arraycopy(signal, pos, frameBuf, 0, frameSize)
            val db = FftMath.goertzelPowerDb(frameBuf, targetFreqHz, sampleRate)
            times.add((pos - peakIdx).toDouble() / sampleRate)
            levels.add(db)
            pos += frameSize
        }
        if (times.size < 4) return 2.0

        val startDb = levels.first()
        val valid = levels.indices.filter { levels[it] >= startDb - 30.0 }
        if (valid.size < 3) return 2.0

        val meanT = valid.map { times[it] }.average()
        val meanL = valid.map { levels[it] }.average()
        var num = 0.0
        var den = 0.0
        for (i in valid) {
            num += (times[i] - meanT) * (levels[i] - meanL)
            den += (times[i] - meanT) * (times[i] - meanT)
        }
        val slope = if (den > 1e-9) abs(num / den).coerceAtLeast(0.25) else 5.0
        return 60.0 / slope
    }

    private fun analyzeBeats(signal: FloatArray, peakIdx: Int): Triple<Double, Double, String> {
        val start = min(peakIdx + (sampleRate * 0.1).toInt(), signal.size)
        val segmentLength = min(signal.size - start, sampleRate * 10)
        if (segmentLength < sampleRate) return Triple(0.0, 0.0, "Segnale troppo breve per analisi battimenti")

        val segment = signal.copyOfRange(start, start + segmentLength)
        val envelope = FftMath.computeHilbertEnvelope(segment)

        val envSampleRate = 100.0
        val decimFactor = (sampleRate / envSampleRate).toInt()
        val envPoints = envelope.size / decimFactor
        if (envPoints < 64) return Triple(0.0, 0.0, "Battimenti non rilevabili")

        val decimated = DoubleArray(envPoints) { i ->
            var sum = 0.0
            val base = i * decimFactor
            for (j in 0 until decimFactor) sum += envelope[base + j]
            sum / decimFactor
        }

        val meanEnv = decimated.average()
        val sortedEnv = decimated.sorted()
        val p5 = sortedEnv[(sortedEnv.size * 0.05).toInt()]
        val p95 = sortedEnv[(sortedEnv.size * 0.95).toInt()]
        val modDepthPct = if ((p95 + p5) > 1e-9) ((p95 - p5) / (p95 + p5) * 100.0).coerceIn(0.0, 100.0) else 0.0

        val envFftSize = 1024
        val envReal = DoubleArray(envFftSize) { i ->
            if (i < decimated.size) (decimated[i] - meanEnv) else 0.0
        }
        val envImag = DoubleArray(envFftSize)
        FftMath.fft(envReal, envImag)

        val minBin = max(1, (0.25 * envFftSize / envSampleRate).toInt())
        val maxBin = min(envFftSize / 2 - 1, (15.0 * envFftSize / envSampleRate).toInt())

        var bestBin = minBin
        var bestMag = 0.0
        for (k in minBin..maxBin) {
            val mag = hypot(envReal[k], envImag[k])
            if (mag > bestMag) {
                bestMag = mag
                bestBin = k
            }
        }

        val beatHz = bestBin * envSampleRate / envFftSize
        val label = when {
            modDepthPct < 8.0 -> "Suono quasi stazionario (battimenti minimi)"
            beatHz in 0.4..3.5 -> "Battimento lento e meditativo (${String.format("%.2f", beatHz)} Hz)"
            beatHz in 3.5..7.5 -> "Battimento moderato e avvolgente (${String.format("%.2f", beatHz)} Hz)"
            else -> "Battimento rapido (${String.format("%.2f", beatHz)} Hz)"
        }
        return Triple(beatHz, modDepthPct, label)
    }

    private fun computeQuickDisplaySpectrum(ring: FloatArray, ringPos: Int): List<Float> {
        val n = ring.size
        val real = DoubleArray(n) { i -> ring[(ringPos + i) % n].toDouble() }
        val windowed = FftMath.applyBlackmanHarrisWindow(real)
        val imag = DoubleArray(n)
        FftMath.fft(windowed, imag)

        val magDb = DoubleArray(n / 2) { k ->
            val mag = hypot(windowed[k], imag[k]) / n
            20.0 * log10(max(mag, 1e-12))
        }
        return buildLogDisplaySpectrum(magDb, sampleRate, n, 128)
    }

    private fun buildLogDisplaySpectrum(
        magDb: DoubleArray,
        sampleRate: Int,
        fftSize: Int,
        points: Int
    ): List<Float> {
        val fMin = 60.0
        val fMax = 6000.0
        val logMin = ln(fMin)
        val logMax = ln(fMax)
        val out = MutableList(points) { 0f }

        for (i in 0 until points) {
            val f1 = exp(logMin + (logMax - logMin) * i / points)
            val f2 = exp(logMin + (logMax - logMin) * (i + 1) / points)
            val b1 = max(1, (f1 * fftSize / sampleRate).toInt())
            val b2 = min(magDb.size - 1, max(b1, (f2 * fftSize / sampleRate).toInt()))

            var peak = -90.0
            for (b in b1..b2) {
                if (magDb[b] > peak) peak = magDb[b]
            }
            out[i] = ((peak + 85.0) / 75.0).toFloat().coerceIn(0f, 1f)
        }
        return out
    }

    private fun writeWavFile(file: File, samples: ShortArray, sampleRate: Int) {
        val byteData = ByteArray(samples.size * 2)
        ByteBuffer.wrap(byteData).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(samples)

        FileOutputStream(file).use { out ->
            val totalDataLen = byteData.size + 36
            val byteRate = sampleRate * 2
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray())
                putInt(totalDataLen)
                put("WAVE".toByteArray())
                put("fmt ".toByteArray())
                putInt(16)
                putShort(1)
                putShort(1)
                putInt(sampleRate)
                putInt(byteRate)
                putShort(2)
                putShort(16)
                put("data".toByteArray())
                putInt(byteData.size)
            }
            out.write(header.array())
            out.write(byteData)
        }
    }
}
