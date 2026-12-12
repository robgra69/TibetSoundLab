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
    }

    private val _liveTelemetry = MutableStateFlow(LiveVisualTelemetry())
    val liveTelemetry: StateFlow<LiveVisualTelemetry> = _liveTelemetry

    private val _liveRmsDb = MutableStateFlow(-90.0)
    val liveRmsDb: StateFlow<Double> = _liveRmsDb

    @Volatile
    private var oscilloscopeCycles: Int = 3

    // Stato per stabilizzazione temporale (EMA) dello spettro e dell'oscilloscopio
    private var smoothedSpectrum: FloatArray? = null
    private var smoothedWaveform: FloatArray? = null
    private var lockedFundamentalHz: Double = 0.0

    fun setOscilloscopeCycles(cycles: Int) {
        oscilloscopeCycles = cycles.coerceIn(1, 12)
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
        20.0 * log10(maxOf(rms, 1e-6))
    }

    @SuppressLint("MissingPermission")
    suspend fun recordAndAnalyze(
        outputWavFile: File,
        durationSec: Int = 30,
        requestedMode: ExcitationMode = ExcitationMode.PERCUSSION,
        preferredTuning: TuningReference = TuningReference.HZ_432
    ): AcousticAnalysisResult = withContext(Dispatchers.IO) {
        val totalSamplesTarget = SAMPLE_RATE * durationSec
        val allSamples = FloatArray(totalSamplesTarget)
        var writePos = 0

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
        val updateStepSamples = SAMPLE_RATE / 15 // ~15 fps fluidi

        val decayDbHistory = ArrayList<Float>(durationSec * 15)
        val pitchCentsHistory = ArrayList<Float>(durationSec * 15)
        val beatEnvHistory = ArrayList<Float>(durationSec * 15)
        val sonogramHistory = ArrayList<List<Float>>(90)

        var peakRmsDb = -90.0
        var refF0 = 0.0
        var bestSnapshotScore = -1.0
        var bestSnapshot = LiveVisualTelemetry()

        recorder.startRecording()
        try {
            while (isActive && writePos < totalSamplesTarget) {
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
                        if (f0 in MIN_BOWL_FREQ..1200.0 && rmsDb > -65.0) {
                            lockedFundamentalHz = if (lockedFundamentalHz == 0.0) f0
                            else (lockedFundamentalHz * 0.75 + f0 * 0.25)
                        }

                        val specPts = computeLogDecibelSpectrum(linearWindow, SAMPLE_RATE, 140)
                        val wavePts = extractLockedOscilloscopeWaveform(
                            linearWindow, SAMPLE_RATE, if (lockedFundamentalHz > 0) lockedFundamentalHz else f0, oscilloscopeCycles
                        )

                        val relDb = (rmsDb - peakRmsDb).toFloat().coerceIn(-70f, 0f)
                        decayDbHistory.add(relDb)

                        if (f0 > 0.0 && rmsDb > -62.0) {
                            if (refF0 == 0.0) refF0 = f0
                            val centsDiff = (1200.0 * ln(f0 / refF0) / ln(2.0)).toFloat().coerceIn(-25f, 25f)
                            pitchCentsHistory.add(centsDiff)
                        } else {
                            pitchCentsHistory.add(0f)
                        }

                        val normEnv = ((rmsDb + 65.0) / 55.0).toFloat().coerceIn(0f, 1f)
                        beatEnvHistory.add(normEnv)

                        val sonoSlice = computeLogDecibelSpectrum(linearWindow, SAMPLE_RATE, 48)
                        if (sonogramHistory.size >= 85) sonogramHistory.removeAt(0)
                        sonogramHistory.add(sonoSlice)

                        val schroederLive = computeSchroederCurve(decayDbHistory)
                        val liveBeat = estimateLiveBeatHz(beatEnvHistory, 15.0)

                        val elapsed = writePos / SAMPLE_RATE.toFloat()
                        val remaining = maxOf(0f, durationSec - elapsed)

                        val telemetry = LiveVisualTelemetry(
                            elapsedSec = elapsed,
                            remainingSec = remaining,
                            f0Hz = if (lockedFundamentalHz > 0.0) lockedFundamentalHz else f0,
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
                        if (elapsed >= 1.2f && snapQuality > bestSnapshotScore) {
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

        // Trova la finestra di energia ottimale (subito dopo il transiente d'impatto)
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

        // Salta i primi ~0.35s di impatto metallico del battente per analizzare il corpo risonante puro
        val sustainStartSample = minOf(
            maxOf(0, signal.size - OFFLINE_FFT_SIZE),
            (peakFrame * hop) + (SAMPLE_RATE * 0.35).toInt()
        )
        val analysisWindow = FloatArray(OFFLINE_FFT_SIZE)
        val copyLen = minOf(OFFLINE_FFT_SIZE, signal.size - sustainStartSample)
        if (copyLen > 0) {
            System.arraycopy(signal, sustainStartSample, analysisWindow, 0, copyLen)
        }

        // FFT ad altissima risoluzione (65536 punti -> 0.67 Hz/bin + interpolazione parabolica < 0.05 Hz)
        val magSpectrum = computeCompensatedMagnitudeSpectrum(analysisWindow, SAMPLE_RATE)
        val binHz = SAMPLE_RATE.toDouble() / OFFLINE_FFT_SIZE

        // 1. Identificazione robusta della Fondamentale (Hum F0) e della Secondaria (Prime F1 ~ 2.5x-3.0x)
        val (f0Hz, f1Hz, f2Hz) = extractHierarchicalBowlFrequencies(magSpectrum, binHz)

        val note432 = frequencyToNoteAndCents(f0Hz, TuningReference.HZ_432.a4Hz)
        val note440 = frequencyToNoteAndCents(f0Hz, TuningReference.HZ_440.a4Hz)
        val closerRef = if (abs(note432.second) <= abs(note440.second)) TuningReference.HZ_432 else TuningReference.HZ_440

        // 2. Estrazione parziali modali (Hum, Prime, Tierce, Quint, Nominal, Super-modali)
        val partials = extractModalPartials(
            magSpectrum = magSpectrum,
            binHz = binHz,
            f0Hz = f0Hz,
            f1Hz = f1Hz,
            f2Hz = f2Hz,
            signal = signal,
            sustainStartSample = sustainStartSample
        )

        // 3. Stabilità intonativa nel tempo (cents)
        val (stabilityCents, pitchSeries) = measurePitchStabilityOverTime(signal, sustainStartSample, f0Hz)

        // 4. Decadimento ISO T20, T30, RT60 e Curva di Schroeder
        val decayDbCurve = frameRms.drop(peakFrame).map { r ->
            (20.0 * log10(maxOf(r / maxOf(maxRms, 1e-6), 1e-5))).toFloat().coerceIn(-70f, 0f)
        }
        val schroederCurve = computeSchroederCurve(decayDbCurve)
        val frameStepSec = hop.toDouble() / SAMPLE_RATE
        val (t20Sec, t30Sec, rt60Sec, edtSec) = computeIsoDecayMetrics(schroederCurve, frameStepSec)

        // Sustain selettivo (durata F0 grave vs sovratoni acuti)
        val f0Rt60 = partials.firstOrNull { it.index == 1 }?.decayRt60Sec ?: rt60Sec
        val highRt60 = partials.filter { it.index >= 2 }.mapNotNull { it.decayRt60Sec }.average()
            .let { if (it.isNaN() || it <= 0.1) rt60Sec * 0.8 else it }
        val selectiveSustainRatio = (f0Rt60 / maxOf(highRt60, 0.5)).coerceIn(0.4, 3.5)

        // 5. Battimento naturale (Wha-Wha) su F0 e F1
        val (beatHz, beatDepthPct, beatCoherence, beatSeries) = analyzeNaturalBeatWhaWha(
            signal, sustainStartSample, f0Hz, f1Hz
        )

        // 6. Consonanza modale, Profondità sonora, HNR e Bilanciamento bande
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

        // Reset e calcolo grafico spettro e forma d'onda puliti per il report finale
        smoothedSpectrum = null
        smoothedWaveform = null
        val finalSpectrumPts = computeLogDecibelSpectrum(analysisWindow, SAMPLE_RATE, 140)
        val finalWaveformPts = extractLockedOscilloscopeWaveform(analysisWindow, SAMPLE_RATE, f0Hz, oscilloscopeCycles)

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
            beatEnvelopeSeries = if (beatSeries.size >= 2) beatSeries else (capturedSnapshot?.beatEnvelopeSeries ?: emptyList())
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

    /**
     * Calcola lo spettro di magnitudo con finestra di Hann e compensazione del roll-off
     * del microfono smartphone alle basse frequenze (< 220 Hz) per non perdere l'Hum (F0).
     */
    private fun computeCompensatedMagnitudeSpectrum(samples: FloatArray, sampleRate: Int): DoubleArray {
        val n = samples.size
        val real = DoubleArray(n)
        val imag = DoubleArray(n)
        for (i in 0 until n) {
            val hann = 0.5 * (1.0 - cos(2.0 * PI * i / (n - 1)))
            real[i] = samples[i] * hann
        }
        FftMath.fftInPlace(real, imag)

        val half = n / 2
        val mag = DoubleArray(half)
        val binHz = sampleRate.toDouble() / n
        for (i in 1 until half) {
            val freq = i * binHz
            val rawMag = hypot(real[i], imag[i]) / (n * 0.25)
            // Compensazione fisica leggera per microfoni MEMS sotto 220 Hz (+6 dB a 60 Hz, 0 dB sopra 220 Hz)
            val lowFreqBoost = if (freq in 35.0..220.0) {
                1.0 + 0.95 * ((220.0 - freq) / 185.0).pow(1.4)
            } else {
                1.0
            }
            mag[i] = rawMag * lowFreqBoost
        }
        return mag
    }

    /**
     * Algoritmo gerarchico per campane tibetane:
     * 1. Trova il picco dominante reale (Hum F0) evitando che il Prime (2.7x) venga scambiato per la base.
     * 2. Cerca la Frequenza Secondaria (Prime F1) specificamente nella finestra modale [2.25x F0 .. 3.45x F0]
     *    (con estensione fino a 4.2x per campane molto spesse/Mani).
     * 3. Cerca la Terza Frequenza (Tierce F2) nella finestra [4.3x F0 .. 6.6x F0].
     */
    private fun extractHierarchicalBowlFrequencies(
        mag: DoubleArray,
        binHz: Double,
        hintF0: Double = 0.0
    ): Triple<Double, Double, Double> {
        val peaks = findProminentSpectralPeaks(mag, binHz, MIN_BOWL_FREQ, MAX_BOWL_FREQ, maxPeaks = 18)
        if (peaks.isEmpty()) return Triple(0.0, 0.0, 0.0)

        // Candidato principale: se abbiamo un aggancio valido (hintF0) lo privilegiamo entro ±4%,
        // altrimenti prendiamo il picco più energetico nella fascia tipica delle fondamentali (40 - 950 Hz)
        val lowBandPeaks = peaks.filter { it.first in 40.0..950.0 }
        var dominantF0 = if (hintF0 > 0.0) {
            lowBandPeaks.minByOrNull { abs(it.first - hintF0) }
                ?.takeIf { abs(it.first - hintF0) / hintF0 < 0.04 }
                ?.first ?: (lowBandPeaks.maxByOrNull { it.second }?.first ?: peaks.first().first)
        } else {
            lowBandPeaks.maxByOrNull { it.second }?.first ?: peaks.first().first
        }

        // Verifica sub-ottava: nelle campane tibetane il Prime (F1) è spesso ~2.6x-2.9x dell'Hum (F0).
        // Se esiste un picco significativo intorno a dominantF0 / 2.75 (rapporto 2.3x..3.2x), quello è il vero Hum F0!
        val subHumCandidate = peaks.filter { p ->
            val ratio = dominantF0 / p.first
            p.first >= MIN_BOWL_FREQ && ratio in 2.30..3.25 && p.second >= magAtFreq(mag, binHz, dominantF0) * 0.14
        }.maxByOrNull { it.second }

        if (subHumCandidate != null) {
            dominantF0 = subHumCandidate.first
        }

        // Ricerca dedicata della Frequenza Secondaria (Prime F1) nella banda fisicamente attesa [2.25x .. 3.45x F0]
        val f1PrimaryBand = peaks.filter { p ->
            val r = p.first / dominantF0
            r in 2.25..3.45
        }.maxByOrNull { it.second }

        // Fallback esteso [1.85x .. 4.30x F0] se la campana ha geometria atipica (es. Lingam/Mani)
        val f1ExtendedBand = f1PrimaryBand ?: peaks.filter { p ->
            val r = p.first / dominantF0
            r in 1.85..4.30 && abs(p.first - dominantF0) > 15.0
        }.maxByOrNull { it.second }

        val f1Hz = f1ExtendedBand?.first ?: 0.0

        // Ricerca Terza Frequenza (Tierce F2) nella banda [4.35x .. 6.80x F0]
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

    /**
     * Trova i massimi locali dello spettro con prominenza reale rispetto al rumore di fondo locale
     * e applica interpolazione parabolica logaritmica per precisione sub-Hz.
     */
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
        val minSepBins = maxOf(3, (12.0 / binHz).toInt()) // Evita lobi laterali o sdoppiamenti < 12 Hz

        for (i in minBin..maxBin) {
            val v = mag[i]
            if (v > mag[i - 1] && v >= mag[i + 1] && v > mag[i - 2] && v >= mag[i + 2]) {
                // Calcola media locale ±35 Hz per verificare la prominenza del picco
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
                    // Interpolazione parabolica in dB per precisione elevata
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

        // Ordina per ampiezza decrescente e filtra picchi troppo ravvicinati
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

    /**
     * Genera lo spettro normalizzato in decibel (-62 dB -> 0.0, 0 dB -> 1.0) su scala logaritmica,
     * con smoothing temporale leggero per rendere visibili e nitidi tutti i picchi secondari.
     */
    private fun computeLogDecibelSpectrum(samples: FloatArray, sampleRate: Int, numPoints: Int): List<Float> {
        val mag = computeCompensatedMagnitudeSpectrum(samples, sampleRate)
        val binHz = sampleRate.toDouble() / samples.size
        val maxMag = mag.maxOrNull()?.coerceAtLeast(1e-6) ?: 1e-6
        val dynamicRangeDb = 62.0

        val logMin = ln(35.0)
        val logMax = ln(6500.0)
        val current = FloatArray(numPoints)

        for (i in 0 until numPoints) {
            val fStart = exp(logMin + (logMax - logMin) * (i.toDouble() / numPoints))
            val fEnd = exp(logMin + (logMax - logMin) * ((i + 1).toDouble() / numPoints))
            val bStart = maxOf(1, (fStart / binHz).toInt())
            val bEnd = minOf(mag.size - 1, maxOf(bStart, (fEnd / binHz).toInt()))

            var peakInBin = 0.0
            for (b in bStart..bEnd) {
                if (mag[b] > peakInBin) peakInBin = mag[b]
            }

            val dbRel = 20.0 * log10(maxOf(peakInBin / maxMag, 1e-5))
            val normalized = ((dbRel + dynamicRangeDb) / dynamicRangeDb).toFloat().coerceIn(0f, 1f)
            // Leggera enfasi visiva sui picchi armonici
            current[i] = normalized.pow(1.15f)
        }

        val prev = smoothedSpectrum
        val out = if (prev != null && prev.size == numPoints) {
            FloatArray(numPoints) { idx ->
                // Attacco rapido (0.55) e rilascio morbido (0.45) per picchi chiari e non tremolanti
                val alpha = if (current[idx] > prev[idx]) 0.60f else 0.35f
                prev[idx] * (1f - alpha) + current[idx] * alpha
            }
        } else {
            current
        }
        smoothedSpectrum = out
        return out.toList()
    }

    /**
     * Oscilloscopio stabilizzato professionale:
     * 1. Applica un filtro passa-banda risonante (Biquad) centrato sulla Fondamentale F0 per eliminare
     *    il jitter da sovratoni acuti e mostrare l'onda reale della campana.
     * 2. Trova lo zero-crossing ascendente con interpolazione lineare sub-campione.
     * 3. Normalizza l'ampiezza (AGC) e applica smoothing EMA tra frame successivi per eliminare il tremolio.
     */
    private fun extractLockedOscilloscopeWaveform(
        samples: FloatArray,
        sampleRate: Int,
        fundamentalHz: Double,
        cycles: Int,
        displayPoints: Int = 220
    ): List<Float> {
        if (samples.size < 512) return List(displayPoints) { 0f }

        val targetFreq = if (fundamentalHz in MIN_BOWL_FREQ..1500.0) fundamentalHz else 220.0
        val periodSamples = sampleRate.toDouble() / targetFreq
        val neededSamples = (periodSamples * cycles).toInt().coerceIn(64, samples.size / 2)

        // Prende l'ultima porzione recente del buffer
        val tailStart = maxOf(0, samples.size - (neededSamples * 3))
        val rawTail = samples.copyOfRange(tailStart, samples.size)

        // Filtro passa-banda dolce (Q = 1.6) attorno a F0 per pulire l'onda senza snaturare la forma
        val filtered = applyBandpassFilter(rawTail, sampleRate.toDouble(), targetFreq, q = 1.6)

        // Ricerca del punto di trigger: zero-crossing ascendente nel terzo centrale con massima pendenza
        val searchStart = filtered.size / 4
        val searchEnd = maxOf(searchStart + 1, filtered.size - neededSamples - 2)
        var triggerPos = searchStart.toDouble()
        var bestSlope = -1.0

        for (i in searchStart until searchEnd) {
            if (filtered[i] <= 0f && filtered[i + 1] > 0f) {
                val slope = (filtered[i + 1] - filtered[i]).toDouble()
                if (slope > bestSlope) {
                    bestSlope = slope
                    val frac = (-filtered[i] / maxOf(filtered[i + 1] - filtered[i], 1e-6f)).toDouble()
                    triggerPos = i + frac
                }
            }
        }

        // Estrazione con interpolazione lineare e AGC (Automatic Gain Control)
        val rawCycle = FloatArray(displayPoints)
        var maxAmp = 1e-4f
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

        val scale = if (maxAmp > 0.002f) (0.85f / maxAmp) else 0f
        val normalizedCycle = FloatArray(displayPoints) { (rawCycle[it] * scale).coerceIn(-1f, 1f) }

        // Smoothing temporale (EMA) per stabilità visiva assoluta
        val prev = smoothedWaveform
        val stabilized = if (prev != null && prev.size == displayPoints) {
            FloatArray(displayPoints) { i -> prev[i] * 0.55f + normalizedCycle[i] * 0.45f }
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
        sustainStartSample: Int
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
                val label = when {
                    ratio in 1.90..2.12 -> "Ottava (2:1)"
                    ratio in 2.25..3.45 -> "Prime (Modo 2)"
                    ratio in 4.35..6.80 -> "Tierce (Modo 3)"
                    ratio in 7.00..10.5 -> "Quint (Modo 4)"
                    else -> "Sovratono (${String.format("%.2f", ratio)}x)"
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
            val partialRt60 = estimatePartialDecayRt60(signal, sustainStartSample, freq)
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

    private fun estimatePartialDecayRt60(signal: FloatArray, startSample: Int, freqHz: Double): Double? {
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
        val sch = computeSchroederCurve(envDb)
        val (_, _, rt60, _) = computeIsoDecayMetrics(sch, step.toDouble() / SAMPLE_RATE)
        return rt60.coerceIn(1.0, 90.0)
    }

    private fun estimatePartialBeat(signal: FloatArray, startSample: Int, freqHz: Double): Pair<Double?, Double?> {
        if (freqHz <= 0.0 || signal.size - startSample < SAMPLE_RATE * 3) return null to null
        val len = minOf(SAMPLE_RATE * 8, signal.size - startSample)
        val sub = signal.copyOfRange(startSample, startSample + len)
        val filtered = applyBandpassFilter(sub, SAMPLE_RATE.toDouble(), freqHz, q = 6.0)

        val envStep = 441 // 100 Hz envelope rate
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
        if (refF0 <= 0.0 || signal.size - startSample < 8192) return 1.5 to listOf(0f, 0f)
        val step = 4096
        val winSize = 8192
        val centsList = ArrayList<Float>()
        var pos = startSample
        while (pos + winSize <= signal.size && centsList.size < 60) {
            val win = signal.copyOfRange(pos, pos + winSize)
            val mag = computeCompensatedMagnitudeSpectrum(win, SAMPLE_RATE)
            val binHz = SAMPLE_RATE.toDouble() / winSize
            val f = findPeakNear(mag, binHz, refF0, toleranceRatio = 0.04)
            if (f > 0.0) {
                val c = (1200.0 * ln(f / refF0) / ln(2.0)).toFloat().coerceIn(-25f, 25f)
                centsList.add(c)
            }
            pos += step
        }
        if (centsList.size < 2) return 1.5 to listOf(0f, 0f)
        val mean = centsList.average()
        val stdDev = sqrt(centsList.map { (it - mean).pow(2) }.average()).coerceIn(0.2, 25.0)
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

        val envStep = 441 // 100 Hz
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
        FftMath.fftInPlace(real, imag)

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

    private fun computeSchroederCurve(decayDb: List<Float>): List<Float> {
        if (decayDb.size < 2) return decayDb
        val linearEnergy = DoubleArray(decayDb.size) { i ->
            10.0.pow(decayDb[i] / 10.0)
        }
        val reverseCum = DoubleArray(linearEnergy.size)
        var acc = 0.0
        for (i in linearEnergy.indices.reversed()) {
            acc += linearEnergy[i]
            reverseCum[i] = acc
        }
        val total = maxOf(reverseCum[0], 1e-12)
        return reverseCum.map { e ->
            (10.0 * log10(maxOf(e / total, 1e-7))).toFloat().coerceIn(-70f, 0f)
        }
    }

    private fun computeIsoDecayMetrics(
        schroederDb: List<Float>,
        stepSec: Double
    ): Quadruple<Double, Double, Double, Double> {
        if (schroederDb.size < 4 || stepSec <= 0.0) return Quadruple(5.0, 7.5, 15.0, 2.5)

        fun timeToDrop(fromDb: Float, toDb: Float): Double? {
            val iStart = schroederDb.indexOfFirst { it <= fromDb }
            val iEnd = schroederDb.indexOfFirst { it <= toDb }
            if (iStart >= 0 && iEnd > iStart) {
                return (iEnd - iStart) * stepSec
            }
            return null
        }

        val edtRaw = timeToDrop(0f, -10f) ?: (schroederDb.size * stepSec * 0.25)
        val edtSec = (edtRaw * 6.0).coerceIn(1.0, 80.0)

        val t20Drop = timeToDrop(-5f, -25f)
        val t20Sec = (t20Drop ?: (schroederDb.size * stepSec * 0.45)).coerceIn(1.5, 45.0)
        val rt60FromT20 = (t20Sec * 3.0).coerceIn(3.0, 95.0)

        val t30Drop = timeToDrop(-5f, -35f)
        val t30Sec = (t30Drop ?: (t20Sec * 1.45)).coerceIn(2.0, 65.0)

        return Quadruple(t20Sec, t30Sec, rt60FromT20, edtSec)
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
            f0 < 135.0 && rt60 > 22.0 -> "Grave Profondo / Risonanza Somatica Lunga"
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

    private fun frequencyToNoteAndCents(freqHz: Double, a4Ref: Double): Pair<String, Double> {
        if (freqHz <= 0.0) return "--" to 0.0
        val noteNames = arrayOf("Do", "Do#", "Re", "Re#", "Mi", "Fa", "Fa#", "Sol", "Sol#", "La", "La#", "Si")
        val midiExact = 69.0 + 12.0 * (ln(freqHz / a4Ref) / ln(2.0))
        val midiRounded = midiExact.roundToInt()
        val cents = (midiExact - midiRounded) * 100.0
        val noteIndex = ((midiRounded % 12) + 12) % 12
        val octave = (midiRounded / 12) - 1
        return "${noteNames[noteIndex]}$octave" to cents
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
