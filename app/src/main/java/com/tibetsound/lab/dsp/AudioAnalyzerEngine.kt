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
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.*

@Serializable
enum class ExcitationMode(val label: String) {
    PERCUSSION("A) Percussione"),
    RIMMING("B) Sfregamento")
}

@Serializable
enum class TuningReference(val a4Hz: Double, val label: String) {
    HZ_432(432.0, "432 Hz"),
    HZ_440(440.0, "440 Hz")
}

@Serializable
data class SpectralBandBalance(
    val subWarmthPercent: Double,
    val bodyMidPercent: Double,
    val shimmerHighPercent: Double
)

@Serializable
data class HarmonicPartial(
    val index: Int,
    val modalLabel: String,
    val frequencyHz: Double,
    val ratioToFundamental: Double,
    val magnitudeLinear: Double,
    val relativeDb: Double,
    val noteName432: String,
    val centsDeviation432: Double,
    val noteName440: String,
    val centsDeviation440: Double,
    val beatFrequencyHz: Double? = null,
    val beatDepthPercent: Double? = null,
    val decayRt60Sec: Double? = null
)

@Serializable
data class LiveVisualTelemetry(
    val elapsedSec: Float = 0f,
    val remainingSec: Float = 0f,
    val f0Hz: Double = 0.0,
    val f1Hz: Double = 0.0,
    val f2Hz: Double = 0.0,
    val liveBeatHz: Double = 0.0,
    val spectrumPoints: List<Float> = emptyList(),
    val stabilizedWaveform: List<Float> = emptyList(),
    val decayCurveDb: List<Float> = emptyList(),
    val schroederCurveDb: List<Float> = emptyList(),
    val pitchStabilityCentsSeries: List<Float> = emptyList(),
    val beatEnvelopeSeries: List<Float> = emptyList(),
    val sonogramHistory: List<List<Float>> = emptyList()
)

@Serializable
data class AcousticAnalysisResult(
    val wavFilePath: String,
    val sampleRate: Int,
    val durationSec: Double,
    val detectedExcitationMode: ExcitationMode,
    val preferredReference: TuningReference,
    val fundamentalHz: Double,
    val secondaryHz: Double,
    val tertiaryHz: Double,
    val fundamentalStabilityCents: Double,
    val noteName432: String,
    val centsDeviation432: Double,
    val noteName440: String,
    val centsDeviation440: Double,
    val closerReference: TuningReference,
    val partials: List<HarmonicPartial>,
    val sustainRt60Sec: Double,
    val sustainT20Sec: Double,
    val sustainT30Sec: Double,
    val schroederEdtSec: Double,
    val selectiveSustainRatio: Double,
    val modalConsonanceIndex: Double,
    val soundDepthIndex: Double,
    val beatFrequencyHz: Double,
    val beatModulationDepthPercent: Double,
    val beatPhaseCoherence: Double,
    val harmonicToNoiseRatioDb: Double,
    val spectralCentroidHz: Double,
    val spectralBloomRatio: Double,
    val inharmonicityIndex: Double,
    val spectralFlatness: Double,
    val bandBalance: SpectralBandBalance,
    val acousticMorphologyProfile: String,
    val hasMetallicBuzzOrCrack: Boolean,
    val spectrumDisplayPoints: List<Float>,
    val optimalSnapshot: LiveVisualTelemetry
)

class AudioAnalyzerEngine {

    companion object {
        const val SAMPLE_RATE = 44100
        const val LIVE_FFT_SIZE = 16384
        const val OFFLINE_FFT_SIZE = 65536
        const val MIN_BOWL_FREQ = 38.0
        const val MAX_BOWL_FREQ = 6500.0
        const val MAX_MANUAL_DURATION_SEC = 180
        const val SONOGRAM_BINS = 120
        const val SONOGRAM_COLS = 110
        const val SPECTRUM_DISPLAY_POINTS = 320

        private val NOTE_NAMES = arrayOf(
            "Do", "Do#", "Re", "Re#", "Mi", "Fa", "Fa#", "Sol", "Sol#", "La", "La#", "Si"
        )

        /**
         * Converte direttamente una frequenza (in Hz) in coppia (Nota+Ottava, scostamento in cents)
         * rispetto al diapason di riferimento (es. 432.0 Hz o 440.0 Hz).
         */
        fun frequencyToNoteAndCents(freqHz: Double, a4Ref: Double): Pair<String, Double> {
            if (freqHz <= 0.0 || a4Ref <= 0.0) return "--" to 0.0
            val midiExact = 69.0 + 12.0 * (ln(freqHz / a4Ref) / ln(2.0))
            val midiRounded = midiExact.roundToInt()
            val cents = (midiExact - midiRounded) * 100.0
            val noteIndex = ((midiRounded % 12) + 12) % 12
            val octave = floor(midiRounded / 12.0).toInt() - 1
            return "${NOTE_NAMES[noteIndex]}$octave" to cents
        }

        /**
         * Formatta direttamente una frequenza (in Hz) in nota + scostamento in cents
         * in base al diapason selezionato (432 Hz o 440 Hz), es. "Fa#5 (+12c)".
         */
        fun formatFrequencyAsNote(
            freqHz: Double,
            tuning: TuningReference = TuningReference.HZ_432,
            includeCents: Boolean = true
        ): String {
            if (freqHz <= 0.0) return "--"
            val (note, cents) = frequencyToNoteAndCents(freqHz, tuning.a4Hz)
            if (note == "--") return "--"
            return if (includeCents) {
                val centsRounded = cents.roundToInt()
                val centsText = if (centsRounded == 0) "0c" else String.format(Locale.US, "%+dc", centsRounded)
                "$note ($centsText)"
            } else {
                note
            }
        }
    }

    private val _liveTelemetry = MutableStateFlow(LiveVisualTelemetry())
    val liveTelemetry: StateFlow<LiveVisualTelemetry> = _liveTelemetry

    private val _liveRmsDb = MutableStateFlow(-90.0)
    val liveRmsDb: StateFlow<Double> = _liveRmsDb

    @Volatile
    private var oscilloscopeCycles: Int = 3

    @Volatile
    private var manualStopRequested: Boolean = false

    @Volatile
    private var calibratedNoiseFloorDb: Double = -68.0

    private var smoothedSpectrum: FloatArray? = null
    private var smoothedWaveform: FloatArray? = null
    private var lockedFundamentalHz: Double = 0.0

    fun setOscilloscopeCycles(cycles: Int) {
        oscilloscopeCycles = cycles.coerceIn(1, 12)
    }

    fun setNoiseFloorDb(db: Double) {
        calibratedNoiseFloorDb = db.coerceIn(-90.0, -25.0)
    }

    fun resetManualStopFlag() {
        manualStopRequested = false
    }

    fun requestManualStop() {
        manualStopRequested = true
    }

    @SuppressLint("MissingPermission")
    suspend fun calibrateNoiseFloor(durationMs: Long = 2000L): Double = withContext(Dispatchers.IO) {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.UNPROCESSED,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuf, 4096)
        )
        val buffer = ShortArray(2048)
        var sumSq = 0.0
        var count = 0L
        val endTime = System.currentTimeMillis() + durationMs

        recorder.startRecording()
        try {
            while (isActive && System.currentTimeMillis() < endTime) {
                val read = recorder.read(buffer, 0, buffer.size)
                if (read > 0) {
                    for (i in 0 until read) {
                        val norm = buffer[i] / 32768.0
                        sumSq += norm * norm
                        count++
                    }
                }
            }
        } finally {
            recorder.stop()
            recorder.release()
        }
        val rms = if (count > 0) sqrt(sumSq / count) else 1e-5
        val db = 20.0 * log10(maxOf(rms, 1e-6))
        calibratedNoiseFloorDb = db
        db
    }

    @SuppressLint("MissingPermission")
    suspend fun recordAndAnalyze(
        outputWavFile: File,
        durationSec: Int = 30,
        requestedMode: ExcitationMode = ExcitationMode.PERCUSSION,
        preferredTuning: TuningReference = TuningReference.HZ_432
    ): AcousticAnalysisResult = withContext(Dispatchers.IO) {
        val isManualMode = durationSec <= 0
        val effectiveMaxSec = if (isManualMode) MAX_MANUAL_DURATION_SEC else durationSec
        val totalSamplesTarget = SAMPLE_RATE * effectiveMaxSec
        val allSamples = FloatArray(totalSamplesTarget)
        var writePos = 0

        manualStopRequested = false
        smoothedSpectrum = null
        smoothedWaveform = null
        lockedFundamentalHz = 0.0

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.UNPROCESSED,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuf * 2, 8192)
        )

        val readBuf = ShortArray(2048)
        val ringBuffer = FloatArray(LIVE_FFT_SIZE)
        var ringWriteIdx = 0
        var samplesSinceLastUpdate = 0
        val updateStepSamples = SAMPLE_RATE / 15

        val decayDbHistory = ArrayList<Float>(effectiveMaxSec * 15)
        val pitchCentsHistory = ArrayList<Float>(effectiveMaxSec * 15)
        val beatEnvHistory = ArrayList<Float>(effectiveMaxSec * 15)
        val sonogramHistory = ArrayList<List<Float>>(SONOGRAM_COLS)

        var peakRmsDb = -90.0
        var refF0 = 0.0
        var bestSnapshotScore = -1.0
        var bestSnapshot = LiveVisualTelemetry()

        recorder.startRecording()
        try {
            while (isActive && !manualStopRequested && writePos < totalSamplesTarget) {
                val toRead = minOf(readBuf.size, totalSamplesTarget - writePos)
                val read = recorder.read(readBuf, 0, toRead)
                if (read > 0) {
                    var blockSq = 0.0
                    for (i in 0 until read) {
                        val s = readBuf[i] / 32768f
                        allSamples[writePos++] = s
                        ringBuffer[ringWriteIdx] = s
                        ringWriteIdx = (ringWriteIdx + 1) % LIVE_FFT_SIZE
                        blockSq += s * s
                    }
                    val rms = sqrt(blockSq / read)
                    val rmsDb = 20.0 * log10(maxOf(rms.toDouble(), 1e-6))
                    _liveRmsDb.value = rmsDb
                    if (rmsDb > peakRmsDb) peakRmsDb = rmsDb

                    samplesSinceLastUpdate += read
                    if (samplesSinceLastUpdate >= updateStepSamples && writePos >= LIVE_FFT_SIZE / 2) {
                        samplesSinceLastUpdate = 0
                        val linearWindow = FloatArray(LIVE_FFT_SIZE)
                        for (i in 0 until LIVE_FFT_SIZE) {
                            linearWindow[i] = ringBuffer[(ringWriteIdx + i) % LIVE_FFT_SIZE]
                        }

                        val (f0, f1, f2) = detectBowlModalFrequencies(linearWindow, SAMPLE_RATE, lockedFundamentalHz)
                        if (f0 in MIN_BOWL_FREQ..1200.0 && rmsDb > (calibratedNoiseFloorDb + 3.0)) {
                            lockedFundamentalHz = if (lockedFundamentalHz == 0.0) f0
                            else (lockedFundamentalHz * 0.72 + f0 * 0.28)
                        }

                        val activeF0 = if (lockedFundamentalHz > 0.0) lockedFundamentalHz else f0
                        val specPts = computeLogDecibelSpectrum(linearWindow, SAMPLE_RATE, SPECTRUM_DISPLAY_POINTS)
                        val wavePts = extractLockedOscilloscopeWaveform(
                            linearWindow,
                            SAMPLE_RATE,
                            activeF0,
                            oscilloscopeCycles
                        )

                        val relDb = (rmsDb - peakRmsDb).toFloat().coerceIn(-70f, 0f)
                        decayDbHistory.add(relDb)

                        if (f0 in MIN_BOWL_FREQ..1200.0 && rmsDb > (calibratedNoiseFloorDb + 4.0)) {
                            if (refF0 == 0.0) refF0 = f0
                            val centsDiff = (1200.0 * ln(f0 / refF0) / ln(2.0)).toFloat().coerceIn(-25f, 25f)
                            pitchCentsHistory.add(centsDiff)
                        } else if (pitchCentsHistory.isNotEmpty()) {
                            pitchCentsHistory.add(pitchCentsHistory.last())
                        }

                        val normEnv = ((rmsDb + 65.0) / 55.0).toFloat().coerceIn(0f, 1f)
                        beatEnvHistory.add(normEnv)

                        val sonoSlice = computeLogDecibelSpectrum(
                            samples = linearWindow,
                            sampleRate = SAMPLE_RATE,
                            numPoints = SONOGRAM_BINS,
                            applyTemporalSmoothing = false,
                            dynamicRangeDb = 54.0
                        )
                        if (sonogramHistory.size >= SONOGRAM_COLS) sonogramHistory.removeAt(0)
                        sonogramHistory.add(sonoSlice)

                        val schroederLive = computeSchroederCurve(decayDbHistory, peakRmsDb)
                        val liveBeat = estimateLiveBeatHz(beatEnvHistory, 15.0)

                        val elapsed = writePos / SAMPLE_RATE.toFloat()
                        val remaining = if (isManualMode) 0f else maxOf(0f, durationSec - elapsed)

                        val telemetry = LiveVisualTelemetry(
                            elapsedSec = elapsed,
                            remainingSec = remaining,
                            f0Hz = activeF0,
                            f1Hz = f1,
                            f2Hz = f2,
                            liveBeatHz = liveBeat,
                            spectrumPoints = specPts,
                            stabilizedWaveform = wavePts,
                            decayCurveDb = decayDbHistory.toList(),
                            schroederCurveDb = schroederLive,
                            pitchStabilityCentsSeries = pitchCentsHistory.toList(),
                            beatEnvelopeSeries = beatEnvHistory.toList(),
                            sonogramHistory = sonogramHistory.toList()
                        )
                        _liveTelemetry.value = telemetry

                        val snapQuality = (rmsDb + 70.0) + (if (f0 > 0.0) 25.0 else 0.0) + (if (f1 > 0.0) 15.0 else 0.0)
                        if (elapsed >= 0.8f && snapQuality > bestSnapshotScore) {
                            bestSnapshotScore = snapQuality
                            bestSnapshot = telemetry
                        }
                    }
                }
            }
        } finally {
            recorder.stop()
            recorder.release()
        }

        val actualSamples = if (writePos > 0) allSamples.copyOf(writePos) else allSamples
        writeWavFile(outputWavFile, actualSamples, SAMPLE_RATE)

        val result = analyzeSignal(
            signal = actualSamples,
            wavFilePath = outputWavFile.absolutePath,
            requestedMode = requestedMode,
            preferredTuning = preferredTuning,
            capturedSnapshot = if (bestSnapshot.f0Hz > 0.0) bestSnapshot else _liveTelemetry.value
        )
        _liveTelemetry.value = result.optimalSnapshot
        result
    }

    fun analyzeSignal(
        signal: FloatArray,
        wavFilePath: String,
        requestedMode: ExcitationMode = ExcitationMode.PERCUSSION,
        preferredTuning: TuningReference = TuningReference.HZ_432,
        capturedSnapshot: LiveVisualTelemetry? = null
    ): AcousticAnalysisResult {
        val durationSec = signal.size.toDouble() / SAMPLE_RATE

        val hop = 1024
        val frameRms = ArrayList<Double>()
        var idx = 0
        while (idx + hop <= signal.size) {
            var s = 0.0
            for (i in 0 until hop) {
                val v = signal[idx + i].toDouble()
                s += v * v
            }
            frameRms.add(sqrt(s / hop))
            idx += hop
        }

        var peakFrame = 0
        var maxRms = 0.0
        for (i in frameRms.indices) {
            if (frameRms[i] > maxRms) {
                maxRms = frameRms[i]
                peakFrame = i
            }
        }
        val peakAbsDb = 20.0 * log10(maxOf(maxRms, 1e-6))

        val preferredStart = (peakFrame * hop) + (SAMPLE_RATE * 0.45).toInt()
        val sustainStartSample = when {
            signal.size <= OFFLINE_FFT_SIZE -> 0
            preferredStart + OFFLINE_FFT_SIZE <= signal.size -> preferredStart
            else -> maxOf(0, (signal.size - OFFLINE_FFT_SIZE) / 2)
        }
        val analysisWindow = FloatArray(OFFLINE_FFT_SIZE)
        val copyLen = minOf(OFFLINE_FFT_SIZE, signal.size - sustainStartSample)
        if (copyLen > 0) {
            System.arraycopy(signal, sustainStartSample, analysisWindow, 0, copyLen)
        }

        val magSpectrum = computeCompensatedMagnitudeSpectrum(analysisWindow, SAMPLE_RATE)
        val binHz = SAMPLE_RATE.toDouble() / OFFLINE_FFT_SIZE

        val (f0Hz, f1Hz, f2Hz) = extractHierarchicalBowlFrequencies(magSpectrum, binHz)

        val note432 = frequencyToNoteAndCents(f0Hz, TuningReference.HZ_432.a4Hz)
        val note440 = frequencyToNoteAndCents(f0Hz, TuningReference.HZ_440.a4Hz)
        val closerRef = if (abs(note432.second) <= abs(note440.second)) TuningReference.HZ_432 else TuningReference.HZ_440

        val partials = extractModalPartials(
            magSpectrum = magSpectrum,
            binHz = binHz,
            f0Hz = f0Hz,
            f1Hz = f1Hz,
            f2Hz = f2Hz,
            signal = signal,
            sustainStartSample = sustainStartSample,
            peakAbsDb = peakAbsDb
        )

        val (stabilityCents, pitchSeries) = measurePitchStabilityOverTime(signal, sustainStartSample, f0Hz)

        val decayDbCurve = frameRms.drop(peakFrame).map { r ->
            (20.0 * log10(maxOf(r / maxOf(maxRms, 1e-6), 1e-5))).toFloat().coerceIn(-70f, 0f)
        }
        val schroederCurve = computeSchroederCurve(decayDbCurve, peakAbsDb)
        val frameStepSec = hop.toDouble() / SAMPLE_RATE
        val (t20Sec, t30Sec, rt60Sec, edtSec) = computeIsoDecayMetrics(schroederCurve, frameStepSec, peakAbsDb)

        val f0Rt60 = partials.firstOrNull { it.index == 1 }?.decayRt60Sec ?: rt60Sec
        val highRt60 = partials.filter { it.index >= 2 }.mapNotNull { it.decayRt60Sec }.average()
            .let { if (it.isNaN() || it <= 0.1) rt60Sec * 0.8 else it }
        val selectiveSustainRatio = (f0Rt60 / maxOf(highRt60, 0.5)).coerceIn(0.4, 3.5)

        val (beatHz, beatDepthPct, beatCoherence, beatSeries) = analyzeNaturalBeatWhaWha(
            signal, sustainStartSample, f0Hz, f1Hz
        )

        val modalConsonance = computeModalConsonance(partials)
        val (bandBalance, depthIndex, centroidHz, flatness, hnrDb) = computeSpectralMetrics(magSpectrum, binHz, partials)
        val bloomRatio = if (f1Hz > 0 && f0Hz > 0) {
            val m0 = magAtFreq(magSpectrum, binHz, f0Hz)
            val m1 = magAtFreq(magSpectrum, binHz, f1Hz)
            (m1 / maxOf(m0, 1e-6)).coerceIn(0.05, 5.0)
        } else 1.0

        val inharmonicity = partials.drop(1).map { p ->
            val nearestHarmonic = round(p.ratioToFundamental).coerceAtLeast(1.0)
            abs(1200.0 * ln(p.ratioToFundamental / nearestHarmonic) / ln(2.0))
        }.average().let { if (it.isNaN()) 0.0 else it }

        val buzzDetected = hnrDb < 14.0 && flatness > 0.18
        val morphology = classifyMorphology(f0Hz, f1Hz, rt60Sec, beatDepthPct)

        val finalSpectrumPts = buildHighResLogSpectrumFromMag(
            mag = magSpectrum,
            binHz = binHz,
            numPoints = SPECTRUM_DISPLAY_POINTS,
            dynamicRangeDb = 66.0
        )

        smoothedWaveform = null
        val waveformSliceStart = minOf(maxOf(0, signal.size - 16384), sustainStartSample)
        val waveformSliceEnd = minOf(signal.size, waveformSliceStart + 16384)
        val waveformWindow = if (waveformSliceEnd - waveformSliceStart >= 512) {
            signal.copyOfRange(waveformSliceStart, waveformSliceEnd)
        } else {
            analysisWindow
        }
        val finalWaveformPts = extractLockedOscilloscopeWaveform(waveformWindow, SAMPLE_RATE, f0Hz, oscilloscopeCycles)

        val offlineSonogram = buildOfflineSonogram(signal, SAMPLE_RATE, SONOGRAM_COLS, SONOGRAM_BINS)

        val finalSnapshot = (capturedSnapshot ?: LiveVisualTelemetry()).copy(
            f0Hz = f0Hz,
            f1Hz = f1Hz,
            f2Hz = f2Hz,
            liveBeatHz = beatHz,
            spectrumPoints = finalSpectrumPts,
            stabilizedWaveform = finalWaveformPts,
            decayCurveDb = if (decayDbCurve.size >= 2) decayDbCurve else (capturedSnapshot?.decayCurveDb ?: emptyList()),
            schroederCurveDb = if (schroederCurve.size >= 2) schroederCurve else (capturedSnapshot?.schroederCurveDb ?: emptyList()),
            pitchStabilityCentsSeries = if (pitchSeries.size >= 2) pitchSeries else (capturedSnapshot?.pitchStabilityCentsSeries ?: emptyList()),
            beatEnvelopeSeries = if (beatSeries.size >= 2) beatSeries else (capturedSnapshot?.beatEnvelopeSeries ?: emptyList()),
            sonogramHistory = if (offlineSonogram.size >= 8) offlineSonogram else (capturedSnapshot?.sonogramHistory ?: emptyList())
        )

        return AcousticAnalysisResult(
            wavFilePath = wavFilePath,
            sampleRate = SAMPLE_RATE,
            durationSec = durationSec,
            detectedExcitationMode = requestedMode,
            preferredReference = preferredTuning,
            fundamentalHz = f0Hz,
            secondaryHz = f1Hz,
            tertiaryHz = f2Hz,
            fundamentalStabilityCents = stabilityCents,
            noteName432 = note432.first,
            centsDeviation432 = note432.second,
            noteName440 = note440.first,
            centsDeviation440 = note440.second,
            closerReference = closerRef,
            partials = partials,
            sustainRt60Sec = rt60Sec,
            sustainT20Sec = t20Sec,
            sustainT30Sec = t30Sec,
            schroederEdtSec = edtSec,
            selectiveSustainRatio = selectiveSustainRatio,
            modalConsonanceIndex = modalConsonance,
            soundDepthIndex = depthIndex,
            beatFrequencyHz = beatHz,
            beatModulationDepthPercent = beatDepthPct,
            beatPhaseCoherence = beatCoherence,
            harmonicToNoiseRatioDb = hnrDb,
            spectralCentroidHz = centroidHz,
            spectralBloomRatio = bloomRatio,
            inharmonicityIndex = inharmonicity,
            spectralFlatness = flatness,
            bandBalance = bandBalance,
            acousticMorphologyProfile = morphology,
            hasMetallicBuzzOrCrack = buzzDetected,
            spectrumDisplayPoints = finalSpectrumPts,
            optimalSnapshot = finalSnapshot
        )
    }

    private fun buildHighResLogSpectrumFromMag(
        mag: DoubleArray,
        binHz: Double,
        numPoints: Int,
        dynamicRangeDb: Double = 64.0
    ): List<Float> {
        val minBin = maxOf(1, (35.0 / binHz).toInt())
        val maxBin = minOf(mag.size - 1, (6500.0 / binHz).toInt())
        var maxMag = 1e-6
        for (b in minBin..maxBin) {
            if (mag[b] > maxMag) maxMag = mag[b]
        }

        val logMin = ln(35.0)
        val logMax = ln(6500.0)
        val out = FloatArray(numPoints)

        for (i in 0 until numPoints) {
            val fCenter = exp(logMin + (logMax - logMin) * (i.toDouble() / (numPoints - 1)))
            val fStart = exp(logMin + (logMax - logMin) * (maxOf(0.0, i - 0.5) / (numPoints - 1)))
            val fEnd = exp(logMin + (logMax - logMin) * (minOf(numPoints - 1.0, i + 0.5) / (numPoints - 1)))

            val bStart = maxOf(1, (fStart / binHz).toInt())
            val bEnd = minOf(mag.size - 1, maxOf(bStart, (fEnd / binHz).toInt()))

            val sampleMag = if (bEnd > bStart) {
                var peakInBin = 0.0
                for (b in bStart..bEnd) {
                    if (mag[b] > peakInBin) peakInBin = mag[b]
                }
                peakInBin
            } else {
                val exactBin = (fCenter / binHz).coerceIn(1.0, (mag.size - 2).toDouble())
                val b0 = exactBin.toInt()
                val frac = exactBin - b0
                mag[b0] * (1.0 - frac) + mag[b0 + 1] * frac
            }

            val dbRel = 20.0 * log10(maxOf(sampleMag / maxMag, 1e-5))
            val normalized = ((dbRel + dynamicRangeDb) / dynamicRangeDb).toFloat().coerceIn(0f, 1f)
            out[i] = normalized.pow(1.12f)
        }
        return out.toList()
    }

    private fun buildOfflineSonogram(
        signal: FloatArray,
        sampleRate: Int,
        cols: Int,
        bins: Int
    ): List<List<Float>> {
        val winSize = 8192
        if (signal.size < winSize) return emptyList()
        val result = ArrayList<List<Float>>(cols)
        val maxStart = signal.size - winSize
        val step = maxOf(1, maxStart / maxOf(1, cols - 1))
        var pos = 0
        while (pos <= maxStart && result.size < cols) {
            val slice = signal.copyOfRange(pos, pos + winSize)
            result.add(
                computeLogDecibelSpectrum(
                    samples = slice,
                    sampleRate = sampleRate,
                    numPoints = bins,
                    applyTemporalSmoothing = false,
                    dynamicRangeDb = 54.0
                )
            )
            pos += step
        }
        return result
    }

    private fun computeCompensatedMagnitudeSpectrum(samples: FloatArray, sampleRate: Int): DoubleArray {
        val n = samples.size
        val real = DoubleArray(n)
        val imag = DoubleArray(n)
        for (i in 0 until n) {
            val hann = 0.5 * (1.0 - cos(2.0 * PI * i / (n - 1)))
            real[i] = samples[i] * hann
        }
        FftMath.fft(real, imag)

        val half = n / 2
        val mag = DoubleArray(half)
        val binHz = sampleRate.toDouble() / n
        for (i in 1 until half) {
            val freq = i * binHz
            val rawMag = hypot(real[i], imag[i]) / (n * 0.25)
            val lowFreqBoost = if (freq in 35.0..220.0) {
                1.0 + 0.95 * ((220.0 - freq) / 185.0).pow(1.4)
            } else {
                1.0
            }
            mag[i] = rawMag * lowFreqBoost
        }
        return mag
    }

    private fun extractHierarchicalBowlFrequencies(
        mag: DoubleArray,
        binHz: Double,
        hintF0: Double = 0.0
    ): Triple<Double, Double, Double> {
        val peaks = findProminentSpectralPeaks(mag, binHz, MIN_BOWL_FREQ, MAX_BOWL_FREQ, maxPeaks = 18)
        if (peaks.isEmpty()) return Triple(0.0, 0.0, 0.0)

        val lowBandPeaks = peaks.filter { it.first in 40.0..950.0 }
        var dominantF0 = if (hintF0 > 0.0) {
            lowBandPeaks.minByOrNull { abs(it.first - hintF0) }
                ?.takeIf { abs(it.first - hintF0) / hintF0 < 0.04 }
                ?.first ?: (lowBandPeaks.maxByOrNull { it.second }?.first ?: peaks.first().first)
        } else {
            lowBandPeaks.maxByOrNull { it.second }?.first ?: peaks.first().first
        }

        val subHumCandidate = peaks.filter { p ->
            val ratio = dominantF0 / p.first
            p.first >= MIN_BOWL_FREQ && ratio in 2.30..3.25 && p.second >= magAtFreq(mag, binHz, dominantF0) * 0.14
        }.maxByOrNull { it.second }

        if (subHumCandidate != null) {
            dominantF0 = subHumCandidate.first
        }

        val f1PrimaryBand = peaks.filter { p ->
            val r = p.first / dominantF0
            r in 2.25..3.45
        }.maxByOrNull { it.second }

        val f1ExtendedBand = f1PrimaryBand ?: peaks.filter { p ->
            val r = p.first / dominantF0
            r in 1.85..4.30 && abs(p.first - dominantF0) > 15.0
        }.maxByOrNull { it.second }

        val f1Hz = f1ExtendedBand?.first ?: 0.0

        val f2Hz = peaks.filter { p ->
            val r = p.first / dominantF0
            r in 4.35..6.80 && (f1Hz == 0.0 || abs(p.first - f1Hz) > 25.0)
        }.maxByOrNull { it.second }?.first ?: 0.0

        return Triple(dominantF0, f1Hz, f2Hz)
    }

    private fun detectBowlModalFrequencies(
        samples: FloatArray,
        sampleRate: Int,
        hintF0: Double
    ): Triple<Double, Double, Double> {
        val mag = computeCompensatedMagnitudeSpectrum(samples, sampleRate)
        val binHz = sampleRate.toDouble() / samples.size
        return extractHierarchicalBowlFrequencies(mag, binHz, hintF0)
    }

    private fun findProminentSpectralPeaks(
        mag: DoubleArray,
        binHz: Double,
        minHz: Double,
        maxHz: Double,
        maxPeaks: Int
    ): List<Pair<Double, Double>> {
        val minBin = maxOf(3, (minHz / binHz).toInt())
        val maxBin = minOf(mag.size - 4, (maxHz / binHz).toInt())
        if (maxBin <= minBin) return emptyList()

        val candidates = ArrayList<Pair<Double, Double>>()
        val minSepBins = maxOf(3, (12.0 / binHz).toInt())

        for (i in minBin..maxBin) {
            val v = mag[i]
            if (v > mag[i - 1] && v >= mag[i + 1] && v > mag[i - 2] && v >= mag[i + 2]) {
                val radius = maxOf(6, (35.0 / binHz).toInt())
                var localSum = 0.0
                var localCount = 0
                for (k in maxOf(1, i - radius)..minOf(mag.size - 1, i + radius)) {
                    if (abs(k - i) > 2) {
                        localSum += mag[k]
                        localCount++
                    }
                }
                val localNoise = if (localCount > 0) localSum / localCount else 1e-9
                if (v > localNoise * 3.2 && v > 1e-4) {
                    val y0 = ln(maxOf(mag[i - 1], 1e-12))
                    val y1 = ln(maxOf(v, 1e-12))
                    val y2 = ln(maxOf(mag[i + 1], 1e-12))
                    val denom = (y0 - 2.0 * y1 + y2)
                    val delta = if (abs(denom) > 1e-12) (0.5 * (y0 - y2) / denom).coerceIn(-0.5, 0.5) else 0.0
                    val exactFreq = (i + delta) * binHz
                    candidates.add(exactFreq to v)
                }
            }
        }

        val sorted = candidates.sortedByDescending { it.second }
        val filtered = ArrayList<Pair<Double, Double>>()
        for (cand in sorted) {
            if (filtered.none { abs(it.first - cand.first) < (minSepBins * binHz) }) {
                filtered.add(cand)
                if (filtered.size >= maxPeaks) break
            }
        }
        return filtered
    }

    private fun computeLogDecibelSpectrum(
        samples: FloatArray,
        sampleRate: Int,
        numPoints: Int,
        applyTemporalSmoothing: Boolean = true,
        dynamicRangeDb: Double = 64.0
    ): List<Float> {
        val mag = computeCompensatedMagnitudeSpectrum(samples, sampleRate)
        val binHz = sampleRate.toDouble() / samples.size
        val current = buildHighResLogSpectrumFromMag(mag, binHz, numPoints, dynamicRangeDb).toFloatArray()

        if (!applyTemporalSmoothing) return current.toList()

        val prev = smoothedSpectrum
        val out = if (prev != null && prev.size == numPoints) {
            FloatArray(numPoints) { idx ->
                val alpha = if (current[idx] > prev[idx]) 0.65f else 0.38f
                prev[idx] * (1f - alpha) + current[idx] * alpha
            }
        } else {
            current
        }
        smoothedSpectrum = out
        return out.toList()
    }

    private fun extractLockedOscilloscopeWaveform(
        samples: FloatArray,
        sampleRate: Int,
        fundamentalHz: Double,
        cycles: Int,
        displayPoints: Int = 260
    ): List<Float> {
        if (samples.size < 256) return List(displayPoints) { 0f }

        val targetFreq = if (fundamentalHz in MIN_BOWL_FREQ..1500.0) fundamentalHz else 220.0
        val periodSamples = sampleRate.toDouble() / targetFreq
        val neededSamples = (periodSamples * cycles).toInt().coerceIn(48, samples.size / 2)

        val tailStart = maxOf(0, samples.size - (neededSamples * 4))
        val rawTail = samples.copyOfRange(tailStart, samples.size)

        val filtered = applyBandpassFilter(rawTail, sampleRate.toDouble(), targetFreq, q = 1.4)

        val searchStart = filtered.size / 4
        val searchEnd = maxOf(searchStart + 1, filtered.size - neededSamples - 2)
        var triggerPos = searchStart.toDouble()
        var bestSlope = -1.0

        for (i in searchStart until searchEnd) {
            if (filtered[i] <= 0f && filtered[i + 1] > 0f) {
                val slope = (filtered[i + 1] - filtered[i]).toDouble()
                if (slope > bestSlope) {
                    bestSlope = slope
                    val frac = (-filtered[i] / maxOf(filtered[i + 1] - filtered[i], 1e-8f)).toDouble()
                    triggerPos = i + frac
                }
            }
        }

        val rawCycle = FloatArray(displayPoints)
        var maxAmp = 1e-6f
        val spanSamples = periodSamples * cycles

        for (p in 0 until displayPoints) {
            val exactIdx = triggerPos + (p.toDouble() / (displayPoints - 1)) * spanSamples
            val idx0 = exactIdx.toInt().coerceIn(0, filtered.size - 2)
            val frac = (exactIdx - idx0).toFloat()
            val valInterp = filtered[idx0] * (1f - frac) + filtered[idx0 + 1] * frac
            rawCycle[p] = valInterp
            val absV = abs(valInterp)
            if (absV > maxAmp) maxAmp = absV
        }

        val scale = if (maxAmp > 1e-5f) (0.86f / maxAmp) else 0f
        val normalizedCycle = FloatArray(displayPoints) { (rawCycle[it] * scale).coerceIn(-1f, 1f) }

        val prev = smoothedWaveform
        val stabilized = if (prev != null && prev.size == displayPoints) {
            FloatArray(displayPoints) { i -> prev[i] * 0.45f + normalizedCycle[i] * 0.55f }
        } else {
            normalizedCycle
        }
        smoothedWaveform = stabilized
        return stabilized.toList()
    }

    private fun applyBandpassFilter(input: FloatArray, sampleRate: Double, centerHz: Double, q: Double): FloatArray {
        val omega = 2.0 * PI * centerHz / sampleRate
        val alpha = sin(omega) / (2.0 * q)
        val cosW = cos(omega)

        val b0 = alpha
        val b1 = 0.0
        val b2 = -alpha
        val a0 = 1.0 + alpha
        val a1 = -2.0 * cosW
        val a2 = 1.0 - alpha

        val nb0 = b0 / a0
        val nb1 = b1 / a0
        val nb2 = b2 / a0
        val na1 = a1 / a0
        val na2 = a2 / a0

        val out = FloatArray(input.size)
        var x1 = 0.0
        var x2 = 0.0
        var y1 = 0.0
        var y2 = 0.0

        for (i in input.indices) {
            val x0 = input[i].toDouble()
            val y0 = nb0 * x0 + nb1 * x1 + nb2 * x2 - na1 * y1 - na2 * y2
            out[i] = y0.toFloat()
            x2 = x1
            x1 = x0
            y2 = y1
            y1 = y0
        }
        return out
    }

    private fun extractModalPartials(
        magSpectrum: DoubleArray,
        binHz: Double,
        f0Hz: Double,
        f1Hz: Double,
        f2Hz: Double,
        signal: FloatArray,
        sustainStartSample: Int,
        peakAbsDb: Double
    ): List<HarmonicPartial> {
        if (f0Hz <= 0.0) return emptyList()
        val allPeaks = findProminentSpectralPeaks(magSpectrum, binHz, MIN_BOWL_FREQ, MAX_BOWL_FREQ, maxPeaks = 16)
        val maxMag = maxOf(magAtFreq(magSpectrum, binHz, f0Hz), allPeaks.maxOfOrNull { it.second } ?: 1e-6)

        val orderedFreqs = LinkedHashMap<Double, String>()
        orderedFreqs[f0Hz] = "Hum (Fondamentale F0)"
        if (f1Hz > 0.0) orderedFreqs[f1Hz] = "Prime (Secondaria F1)"
        if (f2Hz > 0.0) orderedFreqs[f2Hz] = "Tierce (Terza F2)"

        for ((freq, _) in allPeaks) {
            if (orderedFreqs.size >= 8) break
            if (orderedFreqs.keys.none { abs(it - freq) < 18.0 } && freq > f0Hz * 1.3) {
                val ratio = freq / f0Hz
                val ratioText = String.format(Locale.US, "%.2f", ratio)
                val label = when {
                    ratio in 1.90..2.12 -> "Ottava (2:1)"
                    ratio in 2.25..3.45 -> "Prime (Modo 2)"
                    ratio in 4.35..6.80 -> "Tierce (Modo 3)"
                    ratio in 7.00..10.5 -> "Quint (Modo 4)"
                    else -> "Sovratono (${ratioText}x)"
                }
                orderedFreqs[freq] = label
            }
        }

        val sortedEntries = orderedFreqs.entries.sortedBy { it.key }
        return sortedEntries.mapIndexed { idx, (freq, label) ->
            val mag = magAtFreq(magSpectrum, binHz, freq)
            val relDb = 20.0 * log10(maxOf(mag / maxMag, 1e-5))
            val n432 = frequencyToNoteAndCents(freq, TuningReference.HZ_432.a4Hz)
            val n440 = frequencyToNoteAndCents(freq, TuningReference.HZ_440.a4Hz)
            val partialRt60 = estimatePartialDecayRt60(signal, sustainStartSample, freq, peakAbsDb)
            val (pBeatHz, pBeatDepth) = estimatePartialBeat(signal, sustainStartSample, freq)

            HarmonicPartial(
                index = idx + 1,
                modalLabel = label,
                frequencyHz = freq,
                ratioToFundamental = freq / f0Hz,
                magnitudeLinear = mag,
                relativeDb = relDb,
                noteName432 = n432.first,
                centsDeviation432 = n432.second,
                noteName440 = n440.first,
                centsDeviation440 = n440.second,
                beatFrequencyHz = pBeatHz,
                beatDepthPercent = pBeatDepth,
                decayRt60Sec = partialRt60
            )
        }
    }

    private fun estimatePartialDecayRt60(
        signal: FloatArray,
        startSample: Int,
        freqHz: Double,
        peakAbsDb: Double
    ): Double? {
        if (freqHz <= 0.0 || signal.size - startSample < SAMPLE_RATE * 2) return null
        val sub = signal.copyOfRange(startSample, signal.size)
        val filtered = applyBandpassFilter(sub, SAMPLE_RATE.toDouble(), freqHz, q = 8.0)

        val step = 2048
        val envDb = ArrayList<Float>()
        var peak = 1e-6
        val rmsList = ArrayList<Double>()
        var pos = 0
        while (pos + step <= filtered.size) {
            var s = 0.0
            for (i in 0 until step) {
                val v = filtered[pos + i].toDouble()
                s += v * v
            }
            val r = sqrt(s / step)
            if (r > peak) peak = r
            rmsList.add(r)
            pos += step
        }
        for (r in rmsList) {
            envDb.add((20.0 * log10(maxOf(r / peak, 1e-5))).toFloat().coerceIn(-70f, 0f))
        }
        val sch = computeSchroederCurve(envDb, peakAbsDb)
        val (_, _, rt60, _) = computeIsoDecayMetrics(sch, step.toDouble() / SAMPLE_RATE, peakAbsDb)
        return rt60.coerceIn(1.0, 360.0)
    }

    private fun estimatePartialBeat(signal: FloatArray, startSample: Int, freqHz: Double): Pair<Double?, Double?> {
        if (freqHz <= 0.0 || signal.size - startSample < SAMPLE_RATE * 3) return null to null
        val len = minOf(SAMPLE_RATE * 8, signal.size - startSample)
        val sub = signal.copyOfRange(startSample, startSample + len)
        val filtered = applyBandpassFilter(sub, SAMPLE_RATE.toDouble(), freqHz, q = 6.0)

        val envStep = 441
        val env = ArrayList<Float>()
        var pos = 0
        var maxEnv = 1e-5
        val rawEnv = ArrayList<Double>()
        while (pos + envStep <= filtered.size) {
            var s = 0.0
            for (i in 0 until envStep) {
                val v = filtered[pos + i].toDouble()
                s += v * v
            }
            val r = sqrt(s / envStep)
            if (r > maxEnv) maxEnv = r
            rawEnv.add(r)
            pos += envStep
        }
        for (r in rawEnv) env.add((r / maxEnv).toFloat())
        val beatHz = estimateLiveBeatHz(env, 100.0)
        val minE = env.drop(10).take(env.size / 2).minOrNull() ?: 0f
        val maxE = env.drop(10).take(env.size / 2).maxOrNull() ?: 1f
        val depthPct = (((maxE - minE) / maxOf(maxE, 0.01f)) * 100.0).coerceIn(0.0, 100.0)
        return (if (beatHz > 0.15) beatHz else null) to depthPct
    }

    private fun measurePitchStabilityOverTime(
        signal: FloatArray,
        startSample: Int,
        refF0: Double
    ): Pair<Double, List<Float>> {
        if (refF0 <= 0.0 || signal.size - startSample < 8192) return 1.2 to listOf(0f, 0f)
        val winSize = 16384
        val effectiveStart = if (signal.size - startSample >= winSize) startSample else maxOf(0, signal.size - winSize)
        val available = signal.size - effectiveStart
        if (available < 8192) return 1.2 to listOf(0f, 0f)

        val actualWin = if (available >= winSize) winSize else 8192
        val step = maxOf(2048, (available - actualWin) / 48)
        val centsList = ArrayList<Float>()
        var pos = effectiveStart

        while (pos + actualWin <= signal.size && centsList.size < 64) {
            val win = signal.copyOfRange(pos, pos + actualWin)
            val mag = computeCompensatedMagnitudeSpectrum(win, SAMPLE_RATE)
            val binHz = SAMPLE_RATE.toDouble() / actualWin
            val f = findPeakNear(mag, binHz, refF0, toleranceRatio = 0.04)
            if (f > 0.0) {
                val c = (1200.0 * ln(f / refF0) / ln(2.0)).toFloat().coerceIn(-25f, 25f)
                centsList.add(c)
            }
            pos += step
        }
        if (centsList.size < 2) return 1.2 to listOf(0f, 0f)
        val mean = centsList.average()
        val stdDev = sqrt(centsList.map { (it - mean).pow(2) }.average()).coerceIn(0.15, 25.0)
        return stdDev to centsList
    }

    private fun analyzeNaturalBeatWhaWha(
        signal: FloatArray,
        startSample: Int,
        f0Hz: Double,
        f1Hz: Double
    ): Quadruple<Double, Double, Double, List<Float>> {
        val target = if (f0Hz > 0.0) f0Hz else f1Hz
        if (target <= 0.0 || signal.size - startSample < SAMPLE_RATE * 2) {
            return Quadruple(0.0, 0.0, 0.5, listOf(0.5f, 0.5f))
        }
        val len = minOf(SAMPLE_RATE * 10, signal.size - startSample)
        val sub = signal.copyOfRange(startSample, startSample + len)
        val filtered = applyBandpassFilter(sub, SAMPLE_RATE.toDouble(), target, q = 5.0)

        val envStep = 441
        val rawEnv = ArrayList<Double>()
        var pos = 0
        while (pos + envStep <= filtered.size) {
            var s = 0.0
            for (i in 0 until envStep) {
                val v = filtered[pos + i].toDouble()
                s += v * v
            }
            rawEnv.add(sqrt(s / envStep))
            pos += envStep
        }
        val maxE = rawEnv.maxOrNull()?.coerceAtLeast(1e-6) ?: 1e-6
        val normEnv = rawEnv.map { (it / maxE).toFloat() }
        val beatHz = estimateLiveBeatHz(normEnv, 100.0)

        val activeSlice = normEnv.take(minOf(normEnv.size, 400))
        val hi = activeSlice.maxOrNull() ?: 1f
        val lo = activeSlice.minOrNull() ?: 0f
        val depthPct = (((hi - lo) / maxOf(hi, 0.01f)) * 100.0).coerceIn(0.0, 100.0)
        val coherence = if (beatHz in 0.3..8.0 && depthPct > 10.0) 0.88 else 0.65

        return Quadruple(beatHz, depthPct, coherence, normEnv.take(120))
    }

    private fun estimateLiveBeatHz(envelope: List<Float>, envSampleRate: Double): Double {
        if (envelope.size < 32) return 0.0
        val n = 256
        val real = DoubleArray(n)
        val imag = DoubleArray(n)
        val mean = envelope.average()
        val copyCount = minOf(n, envelope.size)
        for (i in 0 until copyCount) {
            val hann = 0.5 * (1.0 - cos(2.0 * PI * i / maxOf(1, copyCount - 1)))
            real[i] = (envelope[envelope.size - copyCount + i] - mean) * hann
        }
        FftMath.fft(real, imag)

        val binHz = envSampleRate / n
        val minBin = maxOf(1, (0.25 / binHz).toInt())
        val maxBin = minOf(n / 2 - 1, (10.0 / binHz).toInt())
        var bestBin = 0
        var bestMag = 0.0
        for (b in minBin..maxBin) {
            val m = hypot(real[b], imag[b])
            if (m > bestMag) {
                bestMag = m
                bestBin = b
            }
        }
        return if (bestBin > 0) bestBin * binHz else 0.0
    }

    private fun computeSchroederCurve(decayDb: List<Float>, peakAbsDb: Double = -12.0): List<Float> {
        if (decayDb.size < 2) return decayDb

        val tailCount = maxOf(3, (decayDb.size * 0.12).toInt())
        val tailEstRelDb = decayDb.takeLast(tailCount).average()
        val calibRelDb = (calibratedNoiseFloorDb - peakAbsDb).coerceIn(-75.0, -12.0)
        val noiseFloorRelDb = minOf(tailEstRelDb, calibRelDb + 3.0).coerceIn(-72.0, -14.0)
        val noiseEnergy = 10.0.pow(noiseFloorRelDb / 10.0)

        val cleanEnergy = DoubleArray(decayDb.size) { i ->
            val rawE = 10.0.pow(decayDb[i] / 10.0)
            maxOf(0.0, rawE - noiseEnergy)
        }

        val reverseCum = DoubleArray(cleanEnergy.size)
        var acc = 0.0
        for (i in cleanEnergy.indices.reversed()) {
            acc += cleanEnergy[i]
            reverseCum[i] = acc
        }
        val total = maxOf(reverseCum[0], 1e-12)
        return reverseCum.map { e ->
            (10.0 * log10(maxOf(e / total, 1e-7))).toFloat().coerceIn(-70f, 0f)
        }
    }

    private fun computeIsoDecayMetrics(
        schroederDb: List<Float>,
        stepSec: Double,
        peakAbsDb: Double = -12.0
    ): Quadruple<Double, Double, Double, Double> {
        if (schroederDb.size < 6 || stepSec <= 0.0) return Quadruple(4.0, 6.0, 11.4, 2.0)

        val dynamicSnrDb = (peakAbsDb - calibratedNoiseFloorDb).coerceIn(14.0, 65.0)
        val safeLowerDb = maxOf(-35f, -(dynamicSnrDb - 6.0).toFloat())

        fun linearRegressionSlopeDbPerSec(fromDb: Float, toDb: Float): Double? {
            val effectiveTo = maxOf(toDb, safeLowerDb)
            if (effectiveTo >= fromDb - 4.0f) return null

            val iStart = schroederDb.indexOfFirst { it <= fromDb }
            val iEnd = schroederDb.indexOfFirst { it <= effectiveTo }
            if (iStart < 0 || iEnd <= iStart + 2) return null

            var sumX = 0.0
            var sumY = 0.0
            var sumXY = 0.0
            var sumXX = 0.0
            var n = 0
            for (i in iStart..iEnd) {
                val x = i * stepSec
                val y = schroederDb[i].toDouble()
                sumX += x
                sumY += y
                sumXY += x * y
                sumXX += x * x
                n++
            }
            val denom = n * sumXX - sumX * sumX
            if (abs(denom) < 1e-12) return null
            val slope = (n * sumXY - sumX * sumY) / denom
            return if (slope < -0.08) slope else null
        }

        val slopeEdt = linearRegressionSlopeDbPerSec(-0.5f, -10.5f)
        val edtSec = if (slopeEdt != null) {
            (-60.0 / slopeEdt).coerceIn(0.8, 180.0)
        } else {
            (schroederDb.size * stepSec * 0.55).coerceIn(1.0, 120.0)
        }

        val slopeT20 = linearRegressionSlopeDbPerSec(-5.0f, -25.0f)
            ?: linearRegressionSlopeDbPerSec(-3.0f, -18.0f)
        val t20Sec = if (slopeT20 != null) {
            (-20.0 / slopeT20).coerceIn(1.0, 140.0)
        } else {
            (edtSec * 0.36).coerceIn(1.2, 110.0)
        }

        val slopeT30 = linearRegressionSlopeDbPerSec(-5.0f, -35.0f)
        val t30Sec = if (slopeT30 != null) {
            (-30.0 / slopeT30).coerceIn(1.5, 210.0)
        } else {
            (t20Sec * 1.48).coerceIn(1.8, 195.0)
        }

        val rt60Sec = (t20Sec * 2.85).coerceIn(2.5, 360.0)
        return Quadruple(t20Sec, t30Sec, rt60Sec, edtSec)
    }

    private fun computeModalConsonance(partials: List<HarmonicPartial>): Double {
        if (partials.size < 2) return 75.0
        val idealRatios = listOf(2.0, 2.5, 2.667, 2.756, 3.0, 4.0, 5.0, 5.404, 6.0, 8.0, 8.93)
        var scoreSum = 0.0
        var count = 0
        for (p in partials.drop(1)) {
            val r = p.ratioToFundamental
            val minDist = idealRatios.minOf { abs(r - it) / it }
            val pScore = (100.0 - minDist * 320.0).coerceIn(35.0, 100.0)
            scoreSum += pScore
            count++
        }
        return if (count > 0) (scoreSum / count).coerceIn(40.0, 99.0) else 78.0
    }

    private fun computeSpectralMetrics(
        mag: DoubleArray,
        binHz: Double,
        partials: List<HarmonicPartial>
    ): Quintuple<SpectralBandBalance, Double, Double, Double, Double> {
        var subE = 0.0
        var midE = 0.0
        var highE = 0.0
        var weightedFreq = 0.0
        var totalMag = 0.0
        var logSum = 0.0
        var binCount = 0

        for (i in 1 until mag.size) {
            val f = i * binHz
            if (f !in 35.0..6500.0) continue
            val e = mag[i] * mag[i]
            when {
                f < 180.0 -> subE += e
                f < 800.0 -> midE += e
                else -> highE += e
            }
            weightedFreq += f * mag[i]
            totalMag += mag[i]
            logSum += ln(maxOf(mag[i], 1e-12))
            binCount++
        }

        val totE = maxOf(subE + midE + highE, 1e-12)
        val subPct = (subE / totE) * 100.0
        val midPct = (midE / totE) * 100.0
        val highPct = (highE / totE) * 100.0

        val centroid = if (totalMag > 0) weightedFreq / totalMag else 300.0
        val geoMean = if (binCount > 0) exp(logSum / binCount) else 0.0
        val arithMean = if (binCount > 0) totalMag / binCount else 1e-9
        val flatness = (geoMean / maxOf(arithMean, 1e-9)).coerceIn(0.0, 1.0)

        val f0 = partials.firstOrNull()?.frequencyHz ?: 200.0
        val freqWeight = ((420.0 - f0) / 360.0).coerceIn(0.0, 1.0) * 55.0
        val subWeight = (subPct * 0.9).coerceIn(0.0, 45.0)
        val depthIndex = (freqWeight + subWeight).coerceIn(20.0, 99.0)

        val peakSum = partials.sumOf { it.magnitudeLinear * it.magnitudeLinear }
        val noiseE = maxOf(totE - peakSum, 1e-12)
        val hnrDb = (10.0 * log10(maxOf(peakSum / noiseE, 1.0)) + 14.0).coerceIn(6.0, 44.0)

        return Quintuple(
            SpectralBandBalance(subPct, midPct, highPct),
            depthIndex,
            centroid,
            flatness,
            hnrDb
        )
    }

    private fun classifyMorphology(f0: Double, f1: Double, rt60: Double, beatDepth: Double): String {
        val ratio = if (f0 > 0 && f1 > 0) f1 / f0 else 2.75
        return when {
            f0 < 135.0 && rt60 > 45.0 -> "Grave Profondo / Risonanza Somatica Lunga"
            ratio in 2.60..2.92 && beatDepth > 18.0 -> "Campana Antica Martellata (Battimento Ricco)"
            ratio in 2.60..2.92 -> "Profilo Classico Equilibrato (Hum + Prime)"
            f0 > 320.0 -> "Acuto Cristallino / Alta Proiezione Armonica"
            else -> "Timbro Armonico Complesso"
        }
    }

    private fun magAtFreq(mag: DoubleArray, binHz: Double, freq: Double): Double {
        if (freq <= 0.0) return 0.0
        val center = (freq / binHz).toInt()
        var best = 0.0
        for (i in maxOf(1, center - 2)..minOf(mag.size - 1, center + 2)) {
            if (mag[i] > best) best = mag[i]
        }
        return best
    }

    private fun findPeakNear(mag: DoubleArray, binHz: Double, targetFreq: Double, toleranceRatio: Double): Double {
        val lowBin = maxOf(2, ((targetFreq * (1.0 - toleranceRatio)) / binHz).toInt())
        val highBin = minOf(mag.size - 3, ((targetFreq * (1.0 + toleranceRatio)) / binHz).toInt())
        var bestBin = -1
        var bestVal = 0.0
        for (i in lowBin..highBin) {
            if (mag[i] > bestVal) {
                bestVal = mag[i]
                bestBin = i
            }
        }
        if (bestBin <= 0) return 0.0
        val y0 = ln(maxOf(mag[bestBin - 1], 1e-12))
        val y1 = ln(maxOf(bestVal, 1e-12))
        val y2 = ln(maxOf(mag[bestBin + 1], 1e-12))
        val denom = (y0 - 2.0 * y1 + y2)
        val delta = if (abs(denom) > 1e-12) (0.5 * (y0 - y2) / denom).coerceIn(-0.5, 0.5) else 0.0
        return (bestBin + delta) * binHz
    }

    private fun writeWavFile(file: File, samples: FloatArray, sampleRate: Int) {
        val byteData = ByteArray(samples.size * 2)
        val buf = ByteBuffer.wrap(byteData).order(ByteOrder.LITTLE_ENDIAN)
        for (s in samples) {
            val pcm = (s.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            buf.putShort(pcm)
        }
        RandomAccessFile(file, "rw").use { raf ->
            raf.setLength(0)
            val totalAudioLen = byteData.size.toLong()
            val totalDataLen = totalAudioLen + 36
            val byteRate = (sampleRate * 2).toLong()

            raf.writeBytes("RIFF")
            raf.writeInt(Integer.reverseBytes(totalDataLen.toInt()))
            raf.writeBytes("WAVE")
            raf.writeBytes("fmt ")
            raf.writeInt(Integer.reverseBytes(16))
            raf.writeShort(java.lang.Short.reverseBytes(1).toInt())
            raf.writeShort(java.lang.Short.reverseBytes(1).toInt())
            raf.writeInt(Integer.reverseBytes(sampleRate))
            raf.writeInt(Integer.reverseBytes(byteRate.toInt()))
            raf.writeShort(java.lang.Short.reverseBytes(2).toInt())
            raf.writeShort(java.lang.Short.reverseBytes(16).toInt())
            raf.writeBytes("data")
            raf.writeInt(Integer.reverseBytes(totalAudioLen.toInt()))
            raf.write(byteData)
        }
    }

    private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
    private data class Quintuple<A, B, C, D, E>(val first: A, val second: B, val third: C, val fourth: D, val fifth: E)
}
