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
enum class ExcitationMode(val label: String) {
    PERCUSSION("A) Percussione"),
    RIMMING("B) Sfregamento")
}

@Serializable
enum class TuningReference(val hz: Double, val label: String) {
    HZ_432(432.0, "432 Hz"),
    HZ_440(440.0, "440 Hz")
}

@Serializable
data class SpectralBandBalance(
    val subWarmthPercent: Double = 0.0,   // 35 - 180 Hz (Profondità / Radicamento)
    val bodyMidPercent: Double = 0.0,     // 180 - 800 Hz (Corpo)
    val shimmerHighPercent: Double = 0.0  // > 800 Hz (Armonici acuti)
)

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
    val decayRt60Sec: Double? = null,
    val modalLabel: String = "Parziale",
    val beatFrequencyHz: Double? = null,
    val beatDepthPercent: Double? = null,
    val harmonicDeviationCents: Double = 0.0
)

@Serializable
data class LiveVisualTelemetry(
    val spectrumPoints: List<Float> = List(128) { 0f },
    val stabilizedWaveform: List<Float> = List(256) { 0f },
    val decayCurveDb: List<Float> = emptyList(),
    val schroederCurveDb: List<Float> = emptyList(),
    val pitchStabilityCentsSeries: List<Float> = emptyList(),
    val beatEnvelopeSeries: List<Float> = emptyList(),
    val sonogramHistory: List<List<Float>> = emptyList(),
    val f0Hz: Double = 0.0,
    val f1Hz: Double = 0.0,
    val f2Hz: Double = 0.0,
    val liveBeatHz: Double = 0.0,
    val elapsedSec: Float = 0f,
    val remainingSec: Float = 30f
)

@Serializable
data class AcousticAnalysisResult(
    val fundamentalHz: Double,
    val secondaryHz: Double = 0.0,
    val tertiaryHz: Double = 0.0,
    val noteName440: String,
    val centsDeviation440: Double,
    val noteName432: String,
    val centsDeviation432: Double,
    val closerReference: TuningReference,
    val preferredReference: TuningReference = TuningReference.HZ_432,
    val partials: List<HarmonicPartial>,
    val spectralCentroidHz: Double,
    val harmonicToNoiseRatioDb: Double,
    val spectralFlatness: Double,
    val sustainT20Sec: Double,
    val sustainT30Sec: Double,
    val sustainRt60Sec: Double,
    val schroederEdtSec: Double = 0.0,
    val selectiveSustainRatio: Double = 1.0,
    val modalConsonanceIndex: Double = 0.0,
    val soundDepthIndex: Double = 0.0,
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
    val optimalSnapshot: LiveVisualTelemetry = LiveVisualTelemetry(),
    val wavFilePath: String,
    val inharmonicityIndex: Double = 0.0,
    val bandBalance: SpectralBandBalance = SpectralBandBalance(),
    val spectralBloomRatio: Double = 1.0,
    val fundamentalStabilityCents: Double = 0.0,
    val acousticMorphologyProfile: String = "Standard"
)

class AudioAnalyzerEngine(
    private val sampleRate: Int = 44100
) {
    private val _liveTelemetry = MutableStateFlow(LiveVisualTelemetry())
    val liveTelemetry: StateFlow<LiveVisualTelemetry> = _liveTelemetry

    private val _liveSpectrum = MutableStateFlow<List<Float>>(List(128) { 0f })
    val liveSpectrum: StateFlow<List<Float>> = _liveSpectrum

    private val _liveRmsDb = MutableStateFlow(-90.0)
    val liveRmsDb: StateFlow<Double> = _liveRmsDb

    private var calibratedNoiseFloorDb: Double = -68.0
    private var waveformDisplayCycles: Int = 3

    companion object {
        private val NOTE_NAMES = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
        private const val FFT_SIZE = 65536
        private val TYPICAL_BOWL_RATIOS = doubleArrayOf(1.0, 2.75, 5.40, 8.90, 13.30)
    }

    fun setOscilloscopeCycles(cycles: Int) {
        waveformDisplayCycles = cycles.coerceIn(1, 12)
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
        durationSec: Int = 30,
        requestedMode: ExcitationMode = ExcitationMode.PERCUSSION,
        preferredTuning: TuningReference = TuningReference.HZ_432
    ): AcousticAnalysisResult = withContext(Dispatchers.IO) {
        val safeDuration = durationSec.coerceIn(5, 120)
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

        val maxSamples = sampleRate * safeDuration
        val recordedShorts = ShortArray(maxSamples)
        var totalSamplesRead = 0
        val readChunk = 2048
        val chunkBuffer = ShortArray(readChunk)

        val liveFftSize = 8192
        val liveRing = FloatArray(liveFftSize)
        var ringPos = 0

        val decayHistory = mutableListOf<Float>()
        val pitchDriftHistory = mutableListOf<Float>()
        val beatEnvHistory = mutableListOf<Float>()
        val sonogramFrames = ArrayDeque<List<Float>>(80)

        var referenceLiveF0 = 0.0
        var bestFrameEnergy = -120.0
        var optimalTelemetrySnapshot = LiveVisualTelemetry()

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
                    val rmsDb = 20.0 * log10(rms)
                    _liveRmsDb.value = rmsDb

                    val elapsed = totalSamplesRead.toFloat() / sampleRate
                    val remaining = max(0f, safeDuration - elapsed)

                    // Calcolo spettro live a 8192 punti (risoluzione ~5.3 Hz + interpolazione sub-bin)
                    val (specPoints, topPeaks) = computeLiveSpectrumAndPeaks(liveRing, ringPos)
                    _liveSpectrum.value = specPoints

                    val f0Live = topPeaks.getOrNull(0)?.frequencyHz ?: 0.0
                    val f1Live = topPeaks.getOrNull(1)?.frequencyHz ?: 0.0
                    val f2Live = topPeaks.getOrNull(2)?.frequencyHz ?: 0.0

                    if (f0Live > 35.0) {
                        if (referenceLiveF0 == 0.0 && rmsDb > calibratedNoiseFloorDb + 12.0) {
                            referenceLiveF0 = f0Live
                        }
                        if (referenceLiveF0 > 0.0) {
                            val driftCents = (1200.0 * log2(f0Live / referenceLiveF0)).toFloat().coerceIn(-35f, 35f)
                            pitchDriftHistory.add(driftCents)
                        }
                    }

                    decayHistory.add(rmsDb.toFloat())
                    beatEnvHistory.add(rms.toFloat())
                    if (sonogramFrames.size >= 72) sonogramFrames.removeFirst()
                    sonogramFrames.addLast(specPoints)

                    val stabilizedWave = extractStabilizedWaveform(
                        ring = liveRing,
                        ringPos = ringPos,
                        f0Hz = if (f0Live > 35.0) f0Live else 220.0,
                        cycles = waveformDisplayCycles
                    )

                    val schroederLive = computeSchroederCurve(decayHistory)
                    val snapshot = LiveVisualTelemetry(
                        spectrumPoints = specPoints,
                        stabilizedWaveform = stabilizedWave,
                        decayCurveDb = decayHistory.takeLast(160),
                        schroederCurveDb = schroederLive.takeLast(160),
                        pitchStabilityCentsSeries = pitchDriftHistory.takeLast(120),
                        beatEnvelopeSeries = beatEnvHistory.takeLast(140),
                        sonogramHistory = sonogramFrames.toList(),
                        f0Hz = f0Live,
                        f1Hz = f1Live,
                        f2Hz = f2Live,
                        elapsedSec = elapsed,
                        remainingSec = remaining
                    )
                    _liveTelemetry.value = snapshot

                    // Cattura il "punto ottimale" (massima purezza dopo il transiente d'attacco)
                    if (elapsed > 0.35f && rmsDb > bestFrameEnergy && f0Live > 35.0) {
                        bestFrameEnergy = rmsDb
                        optimalTelemetrySnapshot = snapshot
                    }
                }
            }
        } finally {
            // Spegnimento immediato microfono a fine timer
            try {
                recorder.stop()
            } catch (_: Exception) {
            }
            recorder.release()
        }

        val actualShorts = recordedShorts.copyOf(totalSamplesRead)
        writeWavFile(outputWavFile, actualShorts, sampleRate)

        val floatSignal = FloatArray(actualShorts.size) { actualShorts[it] / 32768f }
        analyzeSignal(
            signal = floatSignal,
            wavFilePath = outputWavFile.absolutePath,
            forcedMode = requestedMode,
            preferredTuning = preferredTuning,
            capturedOptimalSnapshot = optimalTelemetrySnapshot
        )
    }

    fun analyzeSignal(
        signal: FloatArray,
        wavFilePath: String,
        forcedMode: ExcitationMode? = null,
        preferredTuning: TuningReference = TuningReference.HZ_432,
        capturedOptimalSnapshot: LiveVisualTelemetry? = null
    ): AcousticAnalysisResult {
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

        val excitationMode = forcedMode ?: if (attackRiseTimeSec >= 0.22 || (sustainedRatio > 0.75 && crestFactor < 4.2)) {
            ExcitationMode.RIMMING
        } else {
            ExcitationMode.PERCUSSION
        }

        // Finestra ad altissima risoluzione (65536 punti)
        val primaryStart = if (excitationMode == ExcitationMode.PERCUSSION) {
            min(max(0, peakSampleIdx + (sampleRate * 0.05).toInt()), max(0, signal.size - FFT_SIZE))
        } else {
            max(0, (signal.size / 2) - (FFT_SIZE / 2))
        }
        val (magDb, magLin) = computeHighResSpectrum(signal, primaryStart, FFT_SIZE)

        val tailStart = min(
            max(primaryStart, peakSampleIdx + (sampleRate * 2.0).toInt()),
            max(0, signal.size - FFT_SIZE)
        )
        val (tailMagDb, tailMagLin) = if (tailStart > primaryStart + sampleRate / 2) {
            computeHighResSpectrum(signal, tailStart, FFT_SIZE)
        } else {
            magDb to magLin
        }

        val halfN = FFT_SIZE / 2
        var weightedFreqSum = 0.0
        var magSum = 0.0
        var logMagSum = 0.0
        var totalSpectralPower = 0.0

        var subPower = 0.0
        var midPower = 0.0
        var highPower = 0.0

        for (k in 1 until halfN) {
            val mag = magLin[k]
            val power = mag * mag
            val freq = k.toDouble() * sampleRate / FFT_SIZE
            if (freq in 35.0..12000.0) {
                weightedFreqSum += freq * mag
                magSum += mag
                logMagSum += ln(max(power, 1e-24))
                totalSpectralPower += power

                when {
                    freq < 180.0 -> subPower += power
                    freq < 800.0 -> midPower += power
                    else -> highPower += power
                }
            }
        }

        val spectralCentroidHz = if (magSum > 0) weightedFreqSum / magSum else 0.0
        val tailCentroidHz = computeCentroid(tailMagLin, FFT_SIZE)
        val bloomRatio = if (spectralCentroidHz > 1.0) (tailCentroidHz / spectralCentroidHz).coerceIn(0.2, 2.5) else 1.0

        val validBins = ((12000.0 - 35.0) * FFT_SIZE / sampleRate).toInt().coerceAtLeast(1)
        val geometricMean = exp(logMagSum / validBins)
        val arithmeticMean = totalSpectralPower / validBins
        val spectralFlatness = if (arithmeticMean > 0) (geometricMean / arithmeticMean).coerceIn(0.0, 1.0) else 0.0

        val bandSum = max(subPower + midPower + highPower, 1e-24)
        val bandBalance = SpectralBandBalance(
            subWarmthPercent = (subPower / bandSum) * 100.0,
            bodyMidPercent = (midPower / bandSum) * 100.0,
            shimmerHighPercent = (highPower / bandSum) * 100.0
        )

        val rawPeaks = FftMath.findSpectralPeaks(magDb, magLin, sampleRate, FFT_SIZE, minFreqHz = 35.0)
        val tailPeaks = FftMath.findSpectralPeaks(tailMagDb, tailMagLin, sampleRate, FFT_SIZE, minFreqHz = 35.0)

        val fundamentalPeak = detectTrueFundamental(rawPeaks, tailPeaks)
        val f0 = fundamentalPeak.frequencyHz

        val (note440, cents440) = frequencyToNoteAndCents(f0, 440.0)
        val (note432, cents432) = frequencyToNoteAndCents(f0, 432.0)
        val closerRef = if (abs(cents432) < abs(cents440)) TuningReference.HZ_432 else TuningReference.HZ_440

        val (t20, t30, rt60, schroederEdt, decayTrace, schroederTrace) = computeProfessionalDecayAndSchroeder(
            signal = signal,
            peakIdx = peakSampleIdx,
            peakDb = peakLevelDb
        )

        val candidatePeaks = mutableListOf<SpectralPeak>()
        candidatePeaks.add(fundamentalPeak)
        for (p in rawPeaks) {
            if (p.frequencyHz > f0 * 1.15 && candidatePeaks.none { abs(it.frequencyHz - p.frequencyHz) < max(6.0, p.frequencyHz * 0.015) }) {
                candidatePeaks.add(p)
            }
        }
        val orderedPartialsRaw = candidatePeaks
            .sortedBy { it.frequencyHz }
            .take(12)

        val f1Secondary = orderedPartialsRaw.getOrNull(1)?.frequencyHz ?: 0.0
        val f2Tertiary = orderedPartialsRaw.getOrNull(2)?.frequencyHz ?: 0.0

        var harmonicPowerSum = 0.0
        var inharmonicityAcc = 0.0
        var inharmonicityWeightSum = 0.0

        val partials = orderedPartialsRaw.mapIndexed { idx, p ->
            harmonicPowerSum += p.linearAmplitude * p.linearAmplitude
            val ratio = p.frequencyHz / f0
            val (n440, c440) = frequencyToNoteAndCents(p.frequencyHz, 440.0)
            val (n432, c432) = frequencyToNoteAndCents(p.frequencyHz, 432.0)
            val partialRt60 = computePartialRt60(signal, peakSampleIdx, p.frequencyHz)

            val (pBeatHz, pBeatDepth) = if (idx < 4 && p.magnitudeDb > peakLevelDb - 42.0) {
                analyzePartialBeat(signal, peakSampleIdx, p.frequencyHz)
            } else {
                null to null
            }

            val nearestHarmonicInt = max(1, ratio.roundToInt())
            val idealHarmonicFreq = f0 * nearestHarmonicInt
            val harmDevCents = 1200.0 * log2(p.frequencyHz / idealHarmonicFreq)

            if (idx > 0) {
                val weight = max(0.05, 10.0.pow((p.magnitudeDb - fundamentalPeak.magnitudeDb) / 20.0))
                inharmonicityAcc += abs(harmDevCents) * weight
                inharmonicityWeightSum += weight
            }

            HarmonicPartial(
                index = idx + 1,
                frequencyHz = p.frequencyHz,
                ratioToFundamental = ratio,
                relativeDb = p.magnitudeDb - fundamentalPeak.magnitudeDb,
                noteName440 = n440,
                centsDeviation440 = c440,
                noteName432 = n432,
                centsDeviation432 = c432,
                decayRt60Sec = partialRt60,
                modalLabel = classifyBellModalPartial(idx, ratio),
                beatFrequencyHz = pBeatHz,
                beatDepthPercent = pBeatDepth,
                harmonicDeviationCents = harmDevCents
            )
        }

        val inharmonicityIndex = if (inharmonicityWeightSum > 0) inharmonicityAcc / inharmonicityWeightSum else 0.0
        val noisePower = max(totalSpectralPower - harmonicPowerSum, 1e-18)
        val hnrDb = 10.0 * log10(max(harmonicPowerSum, 1e-18) / noisePower)

        // Sustain selettivo: rapporto tra durata della fondamentale (Hum) e media dei sovratoni superiori
        val humRt60 = partials.firstOrNull()?.decayRt60Sec ?: rt60
        val upperPartialsRt60 = partials.drop(1).mapNotNull { it.decayRt60Sec }
        val selectiveSustainRatio = if (upperPartialsRt60.isNotEmpty() && upperPartialsRt60.average() > 0.1) {
            (humRt60 / upperPartialsRt60.average()).coerceIn(0.2, 3.0)
        } else 1.0

        // Indice di consonanza modale (0-100) basato sull'aderenza ai rapporti modali armoniosi
        val modalConsonanceIndex = computeModalConsonanceIndex(partials)

        // Indice di profondità sonora (0-100) basato su energia sub/bassa, fondamentale grave e tenuta dell'Hum
        val lowFreqGravity = ((380.0 - f0.coerceIn(40.0, 380.0)) / 340.0) * 45.0
        val subEnergyPts = (bandBalance.subWarmthPercent.coerceIn(0.0, 70.0) / 70.0) * 35.0
        val humSustainPts = (min(selectiveSustainRatio, 1.5) / 1.5) * 20.0
        val soundDepthIndex = (lowFreqGravity + subEnergyPts + humSustainPts).coerceIn(0.0, 100.0)

        val (globalBeatHz, globalBeatDepth, _) = analyzeBeats(signal, peakSampleIdx)
        val primaryModalBeat = partials.firstOrNull { (it.beatDepthPercent ?: 0.0) >= 12.0 && (it.beatFrequencyHz ?: 0.0) in 0.25..15.0 }
        val beatHz = primaryModalBeat?.beatFrequencyHz ?: globalBeatHz
        val beatDepthPct = primaryModalBeat?.beatDepthPercent ?: globalBeatDepth
        val beatLabel = formatBeatLabel(beatHz, beatDepthPct)

        val (stabilityCents, pitchSeries) = computePitchStabilitySeries(signal, peakSampleIdx, f0)

        val highFreqPeaks = rawPeaks.filter { it.frequencyHz > 4500.0 && it.magnitudeDb > (rawPeaks.firstOrNull()?.magnitudeDb ?: -40.0) - 18.0 }
        val hasBuzz = highFreqPeaks.size >= 3 || spectralFlatness > 0.28 || beatHz > 16.0
        val buzzNote = when {
            highFreqPeaks.size >= 3 -> "Rilevate spurie metalliche acute (>4.5 kHz): possibile micro-tensione o difetto di battitura."
            beatHz > 16.0 -> "Modulazione rapida (>16 Hz): battimento aspro/vibrato eccessivo."
            spectralFlatness > 0.28 -> "Elevata componente rumorosa nello spettro: timbro poco focalizzato."
            else -> "Timbro pulito e focalizzato: assenza di ronzii spurii o fratture strutturali."
        }

        val morphologyProfile = inferMorphologyProfile(f0, partials, bandBalance)
        val displayPoints = buildLogDisplaySpectrum(magDb, sampleRate, FFT_SIZE, 128)

        // Costruisce/aggiorna lo snapshot finale ottimale per la visualizzazione statica a fine test
        val optimalWave = extractStabilizedWaveform(
            ring = signal.copyOfRange(
                primaryStart,
                min(signal.size, primaryStart + 8192)
            ),
            ringPos = 0,
            f0Hz = f0,
            cycles = waveformDisplayCycles
        )
        val beatEnvFinal = extractBeatEnvelopeSubsampled(signal, peakSampleIdx, f0)

        val finalOptimalSnapshot = (capturedOptimalSnapshot ?: LiveVisualTelemetry()).copy(
            spectrumPoints = displayPoints,
            stabilizedWaveform = optimalWave,
            decayCurveDb = decayTrace,
            schroederCurveDb = schroederTrace,
            pitchStabilityCentsSeries = pitchSeries,
            beatEnvelopeSeries = beatEnvFinal,
            f0Hz = f0,
            f1Hz = f1Secondary,
            f2Hz = f2Tertiary,
            liveBeatHz = beatHz,
            remainingSec = 0f
        )

        return AcousticAnalysisResult(
            fundamentalHz = f0,
            secondaryHz = f1Secondary,
            tertiaryHz = f2Tertiary,
            noteName440 = note440,
            centsDeviation440 = cents440,
            noteName432 = note432,
            centsDeviation432 = cents432,
            closerReference = closerRef,
            preferredReference = preferredTuning,
            partials = partials,
            spectralCentroidHz = spectralCentroidHz,
            harmonicToNoiseRatioDb = hnrDb,
            spectralFlatness = spectralFlatness,
            sustainT20Sec = t20,
            sustainT30Sec = t30,
            sustainRt60Sec = rt60,
            schroederEdtSec = schroederEdt,
            selectiveSustainRatio = selectiveSustainRatio,
            modalConsonanceIndex = modalConsonanceIndex,
            soundDepthIndex = soundDepthIndex,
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
            optimalSnapshot = finalOptimalSnapshot,
            wavFilePath = wavFilePath,
            inharmonicityIndex = inharmonicityIndex,
            bandBalance = bandBalance,
            spectralBloomRatio = bloomRatio,
            fundamentalStabilityCents = stabilityCents,
            acousticMorphologyProfile = morphologyProfile
        )
    }

    private fun computeModalConsonanceIndex(partials: List<HarmonicPartial>): Double {
        if (partials.size < 2) return 55.0
        // Rapporti musicalmente consonanti per campane tibetane (ottave, quinte, terze e modi canonici 2.75 / 5.4)
        val consonantTargets = doubleArrayOf(2.0, 2.75, 3.0, 4.0, 5.0, 5.4, 6.0, 8.0, 8.9)
        var weightedScore = 0.0
        var totalWeight = 0.0
        for (p in partials.drop(1)) {
            val w = max(0.1, 10.0.pow(p.relativeDb / 20.0))
            val minRelErr = consonantTargets.minOf { target -> abs(p.ratioToFundamental - target) / target }
            val partialScore = (1.0 - (minRelErr / 0.14).coerceIn(0.0, 1.0)) * 100.0
            weightedScore += partialScore * w
            totalWeight += w
        }
        return if (totalWeight > 0) (weightedScore / totalWeight).coerceIn(0.0, 100.0) else 70.0
    }

    private fun computeLiveSpectrumAndPeaks(ring: FloatArray, ringPos: Int): Pair<List<Float>, List<SpectralPeak>> {
        val n = ring.size
        val real = DoubleArray(n) { i -> ring[(ringPos + i) % n].toDouble() }
        val windowed = FftMath.applyBlackmanHarrisWindow(real)
        val imag = DoubleArray(n)
        FftMath.fft(windowed, imag)

        val halfN = n / 2
        val magDb = DoubleArray(halfN)
        val magLin = DoubleArray(halfN)
        for (k in 1 until halfN) {
            val mag = hypot(windowed[k], imag[k]) / halfN
            magLin[k] = mag
            magDb[k] = 20.0 * log10(max(mag, 1e-12))
        }
        val display = buildLogDisplaySpectrum(magDb, sampleRate, n, 128)
        val peaks = FftMath.findSpectralPeaks(
            magnitudesDb = magDb,
            linearMagnitudes = magLin,
            sampleRate = sampleRate,
            fftSize = n,
            minFreqHz = 35.0,
            maxFreqHz = 6500.0,
            prominenceDb = 11.0
        ).sortedBy { it.frequencyHz }.take(3)
        return display to peaks
    }

    /**
     * Stabilizza l'oscillogramma agganciando il trigger sul passaggio per lo zero ascendente
     * e adattando la finestra temporale al numero di cicli richiesti dell'onda fondamentale.
     */
    fun extractStabilizedWaveform(
        ring: FloatArray,
        ringPos: Int,
        f0Hz: Double,
        cycles: Int = 3
    ): List<Float> {
        val n = ring.size
        if (n < 64) return List(256) { 0f }
        val linear = FloatArray(n) { i -> ring[(ringPos + i) % n] }

        val safeF0 = f0Hz.coerceIn(35.0, 2000.0)
        val samplesPerCycle = (sampleRate / safeF0).toInt().coerceAtLeast(16)
        val targetSamples = (samplesPerCycle * cycles.coerceIn(1, 12)).coerceAtMost(n - samplesPerCycle)

        // Ricerca del passaggio per lo zero ascendente vicino al centro del buffer per stabilizzare la fase
        val searchStart = max(1, (n / 2) - samplesPerCycle)
        val searchEnd = min(n - targetSamples - 1, (n / 2) + samplesPerCycle)
        var triggerIdx = searchStart
        var bestSlope = -1f
        for (i in searchStart..searchEnd) {
            if (linear[i - 1] <= 0f && linear[i] > 0f) {
                val slope = linear[i] - linear[i - 1]
                if (slope > bestSlope) {
                    bestSlope = slope
                    triggerIdx = i
                }
            }
        }

        val outPoints = 256
        var maxAmp = 0.001f
        for (i in triggerIdx until min(n, triggerIdx + targetSamples)) {
            val a = abs(linear[i])
            if (a > maxAmp) maxAmp = a
        }

        return List(outPoints) { idx ->
            val pos = triggerIdx + (idx.toDouble() / (outPoints - 1)) * targetSamples
            val i0 = pos.toInt().coerceIn(0, n - 2)
            val frac = (pos - i0).toFloat()
            val sample = linear[i0] * (1f - frac) + linear[i0 + 1] * frac
            (sample / maxAmp).coerceIn(-1f, 1f)
        }
    }

    private fun computeSchroederCurve(rmsDbSeries: List<Float>): List<Float> {
        if (rmsDbSeries.isEmpty()) return emptyList()
        val linearEnergy = rmsDbSeries.map { db -> 10.0.pow(db / 10.0) }
        val totalEnergy = max(linearEnergy.sum(), 1e-18)
        val out = MutableList(rmsDbSeries.size) { 0f }
        var backwardAcc = 0.0
        for (i in rmsDbSeries.indices.reversed()) {
            backwardAcc += linearEnergy[i]
            val edcDb = 10.0 * log10(max(backwardAcc / totalEnergy, 1e-9))
            out[i] = edcDb.toFloat().coerceIn(-70f, 0f)
        }
        return out
    }

    private data class DecayMetricsBundle(
        val t20: Double,
        val t30: Double,
        val rt60: Double,
        val schroederEdt: Double,
        val rawDecayCurve: List<Float>,
        val schroederCurve: List<Float>
    )

    private fun computeProfessionalDecayAndSchroeder(
        signal: FloatArray,
        peakIdx: Int,
        peakDb: Double
    ): DecayMetricsBundle {
        val frameSize = sampleRate / 20
        val times = mutableListOf<Double>()
        val levels = mutableListOf<Double>()

        val stopThresholdDb = calibratedNoiseFloorDb + 5.0
        var pos = peakIdx
        while (pos + frameSize < signal.size) {
            var sumSq = 0.0
            for (i in pos until (pos + frameSize)) {
                sumSq += signal[i] * signal[i]
            }
            val db = 10.0 * log10(max(sumSq / frameSize, 1e-15))
            if (db <= stopThresholdDb && times.size > 6) break

            times.add((pos - peakIdx).toDouble() / sampleRate)
            levels.add(db)
            pos += frameSize
        }

        if (times.size < 4) {
            return DecayMetricsBundle(1.0, 1.5, 3.0, 1.0, emptyList(), emptyList())
        }

        // Integrazione retrograda di Schroeder sull'energia lineare
        val linEnergies = levels.map { 10.0.pow(it / 10.0) }
        val totalE = max(linEnergies.sum(), 1e-18)
        val schroederDb = DoubleArray(levels.size)
        var acc = 0.0
        for (i in levels.indices.reversed()) {
            acc += linEnergies[i]
            schroederDb[i] = 10.0 * log10(max(acc / totalE, 1e-9))
        }

        // EDT (Early Decay Time: 0 dB -> -10 dB su curva di Schroeder)
        val edtSlope = linearRegressionSlope(times, schroederDb.toList(), -10.0, -0.5)
        val schroederEdt = 60.0 / max(abs(edtSlope), 0.3)

        // ISO 3382 T20 (-5 dB -> -25 dB su curva di Schroeder) e T30 (-5 dB -> -35 dB)
        val t20Slope = linearRegressionSlope(times, schroederDb.toList(), -25.0, -5.0)
        val t30Slope = linearRegressionSlope(times, schroederDb.toList(), -35.0, -5.0)

        val t20 = 20.0 / max(abs(t20Slope), 0.3)
        val t30 = 30.0 / max(abs(t30Slope), 0.3)
        val rt60 = 60.0 / max(abs(t20Slope), 0.3)

        val normDecay = levels.map { (it - peakDb).toFloat().coerceIn(-70f, 0f) }
        val normSchroeder = schroederDb.map { it.toFloat().coerceIn(-70f, 0f) }

        return DecayMetricsBundle(t20, t30, rt60, schroederEdt, normDecay, normSchroeder)
    }

    private fun linearRegressionSlope(
        times: List<Double>,
        values: List<Double>,
        lowerDb: Double,
        upperDb: Double
    ): Double {
        val indices = values.indices.filter { values[it] in lowerDb..upperDb }
        val active = if (indices.size >= 3) indices else values.indices.toList()
        if (active.size < 2) return -10.0

        val meanT = active.map { times[it] }.average()
        val meanV = active.map { values[it] }.average()
        var num = 0.0
        var den = 0.0
        for (idx in active) {
            val dt = times[idx] - meanT
            val dv = values[idx] - meanV
            num += dt * dv
            den += dt * dt
        }
        return if (den > 1e-9) num / den else -10.0
    }

    private fun extractBeatEnvelopeSubsampled(signal: FloatArray, peakIdx: Int, f0: Double): List<Float> {
        val start = min(peakIdx + (sampleRate * 0.08).toInt(), signal.size)
        val len = min(signal.size - start, sampleRate * 6)
        if (len < sampleRate) return emptyList()

        val seg = signal.copyOfRange(start, start + len)
        val bw = (f0 * 0.08).coerceIn(14.0, 36.0)
        val env = FftMath.computeBandpassHilbertEnvelope(seg, sampleRate, f0, bw)
        val outPoints = 140
        val step = max(1, env.size / outPoints)
        val maxVal = env.maxOrNull()?.coerceAtLeast(1e-6) ?: 1.0
        return List(min(outPoints, env.size / step)) { i ->
            (env[i * step] / maxVal).toFloat().coerceIn(0f, 1f)
        }
    }

    private fun computeHighResSpectrum(signal: FloatArray, startIdx: Int, fftSize: Int): Pair<DoubleArray, DoubleArray> {
        val windowed = DoubleArray(fftSize) { idx ->
            val sIdx = startIdx + idx
            if (sIdx < signal.size) signal[sIdx].toDouble() else 0.0
        }
        val blackmanWindowed = FftMath.applyBlackmanHarrisWindow(windowed)
        val imag = DoubleArray(fftSize)
        FftMath.fft(blackmanWindowed, imag)

        val halfN = fftSize / 2
        val magDb = DoubleArray(halfN)
        val magLin = DoubleArray(halfN)
        val windowGainComp = 1.0 / 0.35875

        for (k in 1 until halfN) {
            val mag = (hypot(blackmanWindowed[k], imag[k]) / halfN) * windowGainComp
            magLin[k] = mag
            magDb[k] = 20.0 * log10(max(mag, 1e-15))
        }
        return magDb to magLin
    }

    private fun computeCentroid(magLin: DoubleArray, fftSize: Int): Double {
        var weighted = 0.0
        var sum = 0.0
        for (k in 1 until magLin.size) {
            val f = k.toDouble() * sampleRate / fftSize
            if (f in 35.0..12000.0) {
                weighted += f * magLin[k]
                sum += magLin[k]
            }
        }
        return if (sum > 0) weighted / sum else 0.0
    }

    private fun detectTrueFundamental(
        primaryPeaks: List<SpectralPeak>,
        tailPeaks: List<SpectralPeak>
    ): SpectralPeak {
        if (primaryPeaks.isEmpty()) return SpectralPeak(10, 220.0, -60.0, 0.001)

        val maxPrimaryDb = primaryPeaks.maxOf { it.magnitudeDb }
        val maxTailDb = tailPeaks.maxOfOrNull { it.magnitudeDb } ?: maxPrimaryDb

        val candidates = mutableListOf<SpectralPeak>()
        for (p in primaryPeaks) {
            if (p.magnitudeDb >= maxPrimaryDb - 34.0 && p.frequencyHz <= 1400.0) {
                candidates.add(p)
            }
        }
        for (tp in tailPeaks) {
            if (tp.magnitudeDb >= maxTailDb - 26.0 && tp.frequencyHz <= 1200.0) {
                val existing = candidates.minByOrNull { abs(it.frequencyHz - tp.frequencyHz) }
                if (existing == null || abs(existing.frequencyHz - tp.frequencyHz) > 3.0) {
                    candidates.add(tp)
                }
            }
        }

        if (candidates.isEmpty()) return primaryPeaks.minByOrNull { it.frequencyHz } ?: primaryPeaks.first()

        var bestCandidate = candidates.first()
        var bestScore = Double.NEGATIVE_INFINITY

        for (cand in candidates) {
            val f = cand.frequencyHz
            var score = (cand.magnitudeDb - maxPrimaryDb) * 0.8 + cand.prominenceDb * 0.4

            val tailMatch = tailPeaks.minByOrNull { abs(it.frequencyHz - f) }
            if (tailMatch != null && abs(tailMatch.frequencyHz - f) < max(2.5, f * 0.015)) {
                val tailRel = tailMatch.magnitudeDb - maxTailDb
                if (tailRel > -15.0) score += 18.0 + tailRel * 0.5
            }

            var modalSupport = 0.0
            for (ratioTarget in TYPICAL_BOWL_RATIOS) {
                if (ratioTarget == 1.0) continue
                val expectedF = f * ratioTarget
                val match = primaryPeaks.minByOrNull { abs(it.frequencyHz - expectedF) }
                if (match != null && abs(match.frequencyHz - expectedF) / expectedF < 0.08) {
                    modalSupport += 7.5
                }
            }
            val subCandidates = candidates.filter { it.frequencyHz < f * 0.65 }
            for (sub in subCandidates) {
                val r = f / sub.frequencyHz
                if (abs(r - 2.0) < 0.08 || abs(r - 2.75) < 0.25 || abs(r - 3.0) < 0.12) {
                    score -= 22.0
                }
            }

            score += modalSupport
            if (score > bestScore) {
                bestScore = score
                bestCandidate = cand
            }
        }

        val exactPrimary = primaryPeaks.minByOrNull { abs(it.frequencyHz - bestCandidate.frequencyHz) }
        return if (exactPrimary != null && abs(exactPrimary.frequencyHz - bestCandidate.frequencyHz) < 2.5) {
            exactPrimary
        } else {
            bestCandidate
        }
    }

    private fun classifyBellModalPartial(index: Int, ratio: Double): String {
        if (index == 0 || ratio < 1.15) return "Hum (Base)"
        return when {
            ratio in 1.85..2.15 -> "Ottava / 2° Arm."
            ratio in 2.40..3.15 -> "Prime (Secondaria)"
            ratio in 3.80..4.35 -> "Doppio Ottava"
            ratio in 4.80..5.95 -> "Tierce (Terza)"
            ratio in 6.50..7.80 -> "Quint (4° Modo)"
            ratio in 8.10..9.80 -> "Nominal (5° Modo)"
            else -> "Superquint P${index + 1}"
        }
    }

    private fun inferMorphologyProfile(
        f0: Double,
        partials: List<HarmonicPartial>,
        balance: SpectralBandBalance
    ): String {
        val secondRatio = partials.getOrNull(1)?.ratioToFundamental ?: 2.75
        return when {
            f0 < 110.0 && balance.subWarmthPercent > 45.0 ->
                "Campana Grave / Standing Bell (Profonda risonanza somatica)"
            secondRatio in 2.55..2.95 && partials.size >= 5 ->
                "Profilo Classico Jambati / Thadobati (Serie modale equilibrata)"
            secondRatio > 3.05 || balance.shimmerHighPercent > 45.0 ->
                "Profilo Acuto / Manipuri o Lingam (Forte proiezione di sovratoni)"
            else ->
                "Profilo Armonico Misto (${partials.size} modi attivi)"
        }
    }

    private fun analyzePartialBeat(
        signal: FloatArray,
        peakIdx: Int,
        partialFreqHz: Double
    ): Pair<Double?, Double?> {
        val start = min(peakIdx + (sampleRate * 0.08).toInt(), signal.size)
        val segmentLength = min(signal.size - start, sampleRate * 8)
        if (segmentLength < sampleRate * 2) return null to null

        val segment = signal.copyOfRange(start, start + segmentLength)
        val bw = (partialFreqHz * 0.08).coerceIn(14.0, 36.0)
        val envelope = FftMath.computeBandpassHilbertEnvelope(segment, sampleRate, partialFreqHz, bw)
        return extractBeatFromEnvelope(envelope)
    }

    private fun analyzeBeats(signal: FloatArray, peakIdx: Int): Triple<Double, Double, String> {
        val start = min(peakIdx + (sampleRate * 0.1).toInt(), signal.size)
        val segmentLength = min(signal.size - start, sampleRate * 10)
        if (segmentLength < sampleRate) return Triple(0.0, 0.0, "Segnale troppo breve per analisi battimenti")

        val segment = signal.copyOfRange(start, start + segmentLength)
        val envelope = FftMath.computeHilbertEnvelope(segment)
        val (beatHz, modDepthPct) = extractBeatFromEnvelope(envelope)
        if (beatHz == null || modDepthPct == null) {
            return Triple(0.0, 0.0, "Battimenti non rilevabili")
        }
        return Triple(beatHz, modDepthPct, formatBeatLabel(beatHz, modDepthPct))
    }

    private fun extractBeatFromEnvelope(envelope: DoubleArray): Pair<Double?, Double?> {
        val envSampleRate = 100.0
        val decimFactor = (sampleRate / envSampleRate).toInt()
        val envPoints = envelope.size / decimFactor
        if (envPoints < 64) return null to null

        val decimated = DoubleArray(envPoints) { i ->
            var sum = 0.0
            val base = i * decimFactor
            for (j in 0 until decimFactor) sum += envelope[base + j]
            sum / decimFactor
        }

        val halfWin = 75
        val detrended = DoubleArray(envPoints) { i ->
            val from = max(0, i - halfWin)
            val to = min(envPoints - 1, i + halfWin)
            var localSum = 0.0
            for (j in from..to) localSum += decimated[j]
            val localMean = localSum / (to - from + 1)
            decimated[i] - localMean
        }

        val sortedEnv = decimated.sorted()
        val p10 = sortedEnv[(sortedEnv.size * 0.10).toInt()]
        val p90 = sortedEnv[(sortedEnv.size * 0.90).toInt()]
        val modDepthPct = if ((p90 + p10) > 1e-9) {
            ((p90 - p10) / (p90 + p10) * 100.0).coerceIn(0.0, 100.0)
        } else 0.0

        val envFftSize = 2048
        val envReal = DoubleArray(envFftSize) { i ->
            if (i < detrended.size) detrended[i] else 0.0
        }
        val envImag = DoubleArray(envFftSize)
        FftMath.fft(envReal, envImag)

        val mags = DoubleArray(envFftSize / 2) { k -> hypot(envReal[k], envImag[k]) }
        val minBin = max(1, (0.25 * envFftSize / envSampleRate).toInt())
        val maxBin = min(mags.size - 2, (15.0 * envFftSize / envSampleRate).toInt())

        var bestBin = minBin
        var bestMag = 0.0
        for (k in minBin..maxBin) {
            if (mags[k] > bestMag) {
                bestMag = mags[k]
                bestBin = k
            }
        }

        val beatHz = FftMath.interpolatePeakFrequency(mags, bestBin, envSampleRate, envFftSize)
        return beatHz to modDepthPct
    }

    private fun formatBeatLabel(beatHz: Double, modDepthPct: Double): String {
        return when {
            modDepthPct < 8.0 -> "Suono quasi stazionario (Wha-Wha minimo)"
            beatHz in 0.3..3.5 -> "Wha-Wha lento e meditativo (${String.format("%.2f", beatHz)} Hz)"
            beatHz in 3.5..7.5 -> "Wha-Wha moderato e avvolgente (${String.format("%.2f", beatHz)} Hz)"
            else -> "Battimento rapido (${String.format("%.2f", beatHz)} Hz)"
        }
    }

    private fun computePitchStabilitySeries(signal: FloatArray, peakIdx: Int, f0: Double): Pair<Double, List<Float>> {
        val windowSamples = 16384
        val stepSamples = sampleRate / 4
        val measuredFreqs = mutableListOf<Double>()

        var pos = peakIdx + (sampleRate * 0.15).toInt()
        while (pos + windowSamples < signal.size && measuredFreqs.size < 40) {
            val (magDb, magLin) = computeHighResSpectrum(signal, pos, windowSamples)
            val peaks = FftMath.findSpectralPeaks(
                magDb, magLin, sampleRate, windowSamples,
                minFreqHz = max(35.0, f0 * 0.85),
                maxFreqHz = f0 * 1.15,
                prominenceDb = 8.0
            )
            val match = peaks.minByOrNull { abs(it.frequencyHz - f0) }
            if (match != null && abs(match.frequencyHz - f0) / f0 < 0.03) {
                measuredFreqs.add(match.frequencyHz)
            }
            pos += stepSamples
        }

        if (measuredFreqs.size < 2) return 0.5 to listOf(0f, 0f)
        val meanF = measuredFreqs.average()
        val seriesCents = measuredFreqs.map { f -> (1200.0 * log2(f / meanF)).toFloat().coerceIn(-30f, 30f) }
        val stdDev = sqrt(seriesCents.map { it.toDouble() * it.toDouble() }.average())
        return stdDev to seriesCents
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

    private fun buildLogDisplaySpectrum(
        magDb: DoubleArray,
        sampleRate: Int,
        fftSize: Int,
        points: Int
    ): List<Float> {
        val fMin = 35.0
        val fMax = 6500.0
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
