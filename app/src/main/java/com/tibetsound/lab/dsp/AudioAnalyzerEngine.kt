package com.tibetsound.lab.dsp

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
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

/**
 * Errore di registrazione o di analisi con messaggio già pronto da mostrare all'utente.
 * Va intercettato dal chiamante di [AudioAnalyzerEngine.recordAndAnalyze],
 * [AudioAnalyzerEngine.analyzeSignal] e [AudioAnalyzerEngine.calibrateNoiseFloor].
 */
class AudioAnalysisException(message: String, cause: Throwable? = null) : Exception(message, cause)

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
    val optimalSnapshot: LiveVisualTelemetry,
    /**
     * Misure che non è stato possibile ottenere e sono state stimate o sostituite da un valore neutro.
     * Valore di default vuoto: compatibile con i JSON già salvati.
     */
    val analysisWarnings: List<String> = emptyList()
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

        /** Sotto 1 s di audio non ha senso né registrare né analizzare. */
        const val MIN_ANALYSIS_SAMPLES = SAMPLE_RATE

        // Inviluppo a banda stretta per la misura del battimento (wha-wha): 441 campioni = 10 ms -> 100 Hz.
        private const val ENVELOPE_STEP = 441
        private const val ENVELOPE_RATE_HZ = 100.0
        private const val MOD_MIN_SECONDS = 6
        private const val MOD_MAX_SECONDS = 10
        private const val MOD_TREND_HALF_WIDTH = 150      // 1,5 s per lato: toglie il decadimento, lascia il battimento
        private const val MOD_MIN_FRAMES = 550            // 5,5 s utili sopra -30 dB
        private const val MOD_MIN_COHERENCE = 0.2

        // Valori neutri usati (e segnalati in analysisWarnings) solo quando la misura non è possibile.
        private const val DEFAULT_STABILITY_CENTS = 1.2
        private const val DEFAULT_CONSONANCE = 75.0

        // Rapporti modali fisici attesi per campane tibetane (condivisi tra consonanza modale e inarmonicità).
        private val IDEAL_MODAL_RATIOS = listOf(2.0, 2.5, 2.667, 2.756, 3.0, 4.0, 5.0, 5.404, 6.0, 8.0, 8.93)

        private val NOTE_NAMES = arrayOf(
            "Do", "Do#", "Re", "Re#", "Mi", "Fa", "Fa#", "Sol", "Sol#", "La", "La#", "Si"
        )

        /**
         * Converte direttamente una frequenza (in Hz) in coppia (Nota+Ottava, scostamento in cents)
         * rispetto al diapason di riferimento (es. 432.0 Hz o 440.0 Hz).
         */
        fun frequencyToNoteAndCents(freqHz: Double, a4Ref: Double): Pair<String, Double> {
            if (freqHz <= 0.0 || a4Ref <= 0.0 || !freqHz.isFinite() || !a4Ref.isFinite()) {
                return "--" to 0.0
            }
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
            if (freqHz <= 0.0 || !freqHz.isFinite()) return "--"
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

    // ------------------------------------------------------------------
    // Gestione AudioRecord
    // ------------------------------------------------------------------

    /**
     * Crea un AudioRecord inizializzato: prova prima la sorgente UNPROCESSED (API 24+),
     * poi MIC. Se nessuna funziona lancia [AudioAnalysisException].
     */
    @SuppressLint("MissingPermission")
    private fun createAudioRecord(bufferBytes: Int): AudioRecord {
        val sources = ArrayList<Int>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            sources.add(MediaRecorder.AudioSource.UNPROCESSED)
        }
        sources.add(MediaRecorder.AudioSource.MIC)

        for (source in sources) {
            try {
                val candidate = AudioRecord(
                    source,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes
                )
                if (candidate.state == AudioRecord.STATE_INITIALIZED) return candidate
                candidate.release()
            } catch (e: SecurityException) {
                throw AudioAnalysisException("Permesso del microfono negato.", e)
            } catch (ignored: IllegalArgumentException) {
                // sorgente non supportata: prova la successiva
            } catch (ignored: UnsupportedOperationException) {
                // sorgente non supportata: prova la successiva
            }
        }
        throw AudioAnalysisException("Microfono non disponibile: controlla il permesso di registrazione audio.")
    }

    private fun startRecordingChecked(recorder: AudioRecord) {
        recorder.startRecording()
        if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            throw AudioAnalysisException("Impossibile avviare la registrazione (microfono occupato da un'altra app?).")
        }
    }

    private fun releaseRecorder(recorder: AudioRecord) {
        try {
            if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop()
        } catch (ignored: IllegalStateException) {
            // già fermo
        }
        recorder.release()
    }

    @SuppressLint("MissingPermission")
    suspend fun calibrateNoiseFloor(durationMs: Long = 2000L): Double = withContext(Dispatchers.IO) {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            throw AudioAnalysisException("Parametri audio non supportati da questo dispositivo.")
        }
        val recorder = createAudioRecord(maxOf(minBuf, 4096))
        val buffer = ShortArray(2048)
        var sumSq = 0.0
        var count = 0L
        val endTime = System.currentTimeMillis() + durationMs

        try {
            startRecordingChecked(recorder)
            while (isActive && System.currentTimeMillis() < endTime) {
                val read = recorder.read(buffer, 0, buffer.size)
                if (read < 0) {
                    throw AudioAnalysisException("Errore di lettura dal microfono (codice $read).")
                }
                if (read > 0) {
                    for (i in 0 until read) {
                        val norm = buffer[i] / 32768.0
                        sumSq += norm * norm
                        count++
                    }
                }
            }
        } finally {
            releaseRecorder(recorder)
        }
        val rms = if (count > 0) sqrt(sumSq / count) else 1e-5
        val db = 20.0 * log10(maxOf(rms, 1e-6))
        setNoiseFloorDb(db)
        calibratedNoiseFloorDb
    }

    @SuppressLint("MissingPermission")
    suspend fun recordAndAnalyze(
        outputWavFile: File,
        durationSec: Int = 30,
        requestedMode: ExcitationMode = ExcitationMode.PERCUSSION,
        preferredTuning: TuningReference = TuningReference.HZ_432
    ): AcousticAnalysisResult = withContext(Dispatchers.IO) {
        val isManualMode = durationSec <= 0 || durationSec > MAX_MANUAL_DURATION_SEC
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
        if (minBuf <= 0) {
            throw AudioAnalysisException("Parametri audio non supportati da questo dispositivo.")
        }
        val recorder = createAudioRecord(maxOf(minBuf * 2, 8192))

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

        try {
            startRecordingChecked(recorder)
            while (isActive && !manualStopRequested && writePos < totalSamplesTarget) {
                val toRead = minOf(readBuf.size, totalSamplesTarget - writePos)
                val read = recorder.read(readBuf, 0, toRead)
                if (read < 0) {
                    throw AudioAnalysisException("Errore di lettura dal microfono (codice $read).")
                }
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
            releaseRecorder(recorder)
        }

        // Se la coroutine è stata annullata non ha senso proseguire con l'analisi pesante.
        ensureActive()

        if (writePos < MIN_ANALYSIS_SAMPLES) {
            throw AudioAnalysisException("Registrazione troppo breve o vuota: servono almeno 1 secondo di audio.")
        }

        val actualSamples = allSamples.copyOf(writePos)
        writeWavFile(outputWavFile, actualSamples, SAMPLE_RATE)

        val result = try {
            analyzeSignal(
                signal = actualSamples,
                wavFilePath = outputWavFile.absolutePath,
                requestedMode = requestedMode,
                preferredTuning = preferredTuning,
                capturedSnapshot = if (bestSnapshot.f0Hz > 0.0) bestSnapshot else _liveTelemetry.value
            )
        } catch (e: AudioAnalysisException) {
            // Analisi fallita: non lasciare un WAV orfano sul disco.
            outputWavFile.delete()
            throw e
        }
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
        if (signal.size < MIN_ANALYSIS_SAMPLES) {
            throw AudioAnalysisException("Segnale troppo breve per l'analisi: servono almeno 1 secondo di audio.")
        }
        val warnings = ArrayList<String>()
        val durationSec = signal.size.toDouble() / SAMPLE_RATE

        var clippedSamples = 0
        for (v in signal) if (abs(v) >= 0.995f) clippedSamples++
        if (clippedSamples.toDouble() / signal.size > 0.001) {
            warnings.add(
                "Segnale saturato (clipping su " + String.format(Locale.US, "%.2f", 100.0 * clippedSamples / signal.size) +
                    "% dei campioni): distorsione, T20/HNR/purezza non affidabili. Allontana il microfono o riduci la forza del colpo."
            )
        }

        // Rimuove l'eventuale offset continuo del microfono: altrimenti falsa RMS, curva di decadimento e dinamica.
        @Suppress("NAME_SHADOWING")
        val signal = run {
            var sum = 0.0
            for (v in signal) sum += v
            val mean = (sum / signal.size).toFloat()
            if (abs(mean) < 1e-5f) signal else FloatArray(signal.size) { signal[it] - mean }
        }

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
        if (f0Hz <= 0.0) {
            throw AudioAnalysisException(
                "Nessuna frequenza fondamentale rilevata: registrazione silenziosa o troppo rumorosa. " +
                    "Avvicina il microfono alla campana e ripeti la misura."
            )
        }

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

        val stability = measurePitchStabilityOverTime(signal, sustainStartSample, f0Hz)
        val stabilityCents = stability?.first ?: DEFAULT_STABILITY_CENTS
        val pitchSeries: List<Float> = stability?.second ?: emptyList()
        if (stability == null) {
            warnings.add("Stabilità intonativa non misurabile: valore indicativo.")
        }

        val frameStepSec = hop.toDouble() / SAMPLE_RATE
        val releaseFrame = if (requestedMode == ExcitationMode.RIMMING) {
            detectRimmingReleaseFrame(frameRms, peakFrame, frameStepSec)
        } else {
            null
        }
        if (requestedMode == ExcitationMode.RIMMING && releaseFrame == null) {
            warnings.add("Sfregamento continuo fino al termine: rilascio libero non rilevato, T20 stimato sul tratto finale.")
        }

        val decayAnchorFrame = releaseFrame ?: peakFrame
        val decayAnchorRms = maxOf(frameRms.getOrElse(decayAnchorFrame) { maxRms }, 1e-6)
        val decayAnchorAbsDb = 20.0 * log10(decayAnchorRms)

        val decayDbCurve = frameRms.drop(decayAnchorFrame).map { r ->
            (20.0 * log10(maxOf(r / decayAnchorRms, 1e-5))).toFloat().coerceIn(-70f, 0f)
        }
        val schroederRes = computeSchroederDetailed(decayDbCurve, decayAnchorAbsDb)
        val schroederCurve = schroederRes.curve
        if (schroederRes.tailExtrapolated) {
            warnings.add(
                "Registrazione interrotta prima del termine del decadimento: la coda è stata estrapolata. " +
                    "Per una misura diretta di T20/RT60 prolunga l'acquisizione."
            )
        }
        val iso = computeIsoDecayMetrics(schroederCurve, frameStepSec, decayAnchorAbsDb, -schroederRes.noiseRelDb)
            ?: throw AudioAnalysisException(
                "Decadimento non misurabile: dopo il picco il segnale registrato è troppo breve."
            )
        warnings.addAll(iso.warnings)
        val t20Sec = iso.t20Sec
        val t30Sec = iso.t30Sec
        val rt60Sec = iso.rt60Sec
        val edtSec = iso.edtSec

        val f0Rt60 = partials.firstOrNull { it.index == 1 }?.decayRt60Sec ?: rt60Sec
        val highMeasured = partials.filter { it.index >= 2 }.mapNotNull { it.decayRt60Sec }
        val highRt60 = if (highMeasured.isNotEmpty()) {
            highMeasured.average()
        } else {
            warnings.add("Sustain selettivo stimato: RT60 dei modi superiori non misurabile.")
            rt60Sec * 0.8
        }
        val selectiveSustainRatio = (f0Rt60 / maxOf(highRt60, 0.5)).coerceIn(0.4, 3.5)

        val beatResult = analyzeNaturalBeatWhaWha(signal, sustainStartSample, f0Hz, f1Hz)
        val beatHz = beatResult?.first ?: 0.0
        val beatDepthPct = beatResult?.second ?: 0.0
        val beatCoherence = beatResult?.third ?: 0.0
        val beatSeries: List<Float> = beatResult?.fourth ?: emptyList()
        if (beatResult == null) {
            warnings.add("Battimento (wha-wha) non misurabile: servono almeno 6 s di sustain dopo l'attacco.")
        }

        val modalConsonance = computeModalConsonance(partials) ?: run {
            warnings.add("Consonanza modale non calcolabile (un solo modo rilevato): valore neutro.")
            DEFAULT_CONSONANCE
        }
        val (bandBalance, depthIndex, centroidHz, flatness, hnrDb, hfNonTonalRelDb) = computeSpectralMetrics(magSpectrum, binHz, partials)
        val bloomRatio = if (f1Hz > 0 && f0Hz > 0) {
            val m0 = magAtFreq(magSpectrum, binHz, f0Hz)
            val m1 = magAtFreq(magSpectrum, binHz, f1Hz)
            (m1 / maxOf(m0, 1e-6)).coerceIn(0.05, 5.0)
        } else 1.0

        // Scostamento medio in cents dei parziali rispetto ai rapporti modali fisici attesi per le campane.
        val inharmonicity = partials.drop(1).map { p ->
            val nearestModal = IDEAL_MODAL_RATIOS.minByOrNull { abs(p.ratioToFundamental - it) } ?: 2.756
            abs(1200.0 * ln(p.ratioToFundamental / nearestModal) / ln(2.0))
        }.average().let { if (it.isNaN()) 0.0 else it }

        // Rumore metallico / rattle: (1) vecchio criterio di spettro piatto con HNR basso; (2) energia non tonale in alta banda
        // chiaramente superiore a quella spiegabile dal rumore di fondo misurato (banda 1,5-6,5 kHz = circa -6,4 dB del rumore a larga banda).
        val expectedHfNoiseRelDb = schroederRes.noiseRelDb - 6.4
        val buzzDetected = (hnrDb < 14.0 && flatness > 0.18) ||
            (hfNonTonalRelDb > -40.0 && hfNonTonalRelDb - expectedHfNoiseRelDb > 12.0)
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
            optimalSnapshot = finalSnapshot,
            analysisWarnings = warnings.toList()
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

        val logMin = ln(30.0)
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
                // 5x la media locale (~14 dB): per rumore gaussiano la probabilità di falso picco per bin scende da ~3e-4 a ~3e-9.
                if (v > localNoise * 5.0 && v > 1e-4) {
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

    /**
     * RT60 del singolo parziale. Restituisce null (non un valore stimato) se il decadimento
     * a banda stretta non è misurabile.
     */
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
        val schRes = computeSchroederDetailed(envDb, peakAbsDb)
        val metrics = computeIsoDecayMetrics(schRes.curve, step.toDouble() / SAMPLE_RATE, peakAbsDb, -schRes.noiseRelDb) ?: return null
        if (!metrics.t20Measured) return null
        return metrics.rt60Sec.coerceIn(1.0, 360.0)
    }

    /**
     * Battimento del singolo parziale: (frequenza Hz, profondità %) oppure (null, null)
     * se non c'è una modulazione periodica misurabile.
     */
    private fun estimatePartialBeat(signal: FloatArray, startSample: Int, freqHz: Double): Pair<Double?, Double?> {
        val env = narrowbandEnvelope(signal, startSample, freqHz, q = 6.0) ?: return null to null
        val mod = measureEnvelopeModulation(env) ?: return null to null
        if (mod.beatHz <= 0.0) return null to null
        return mod.beatHz to mod.depthPercent
    }

    /**
     * Stabilità del pitch nel tempo: (deviazione standard in cents, serie in cents)
     * oppure null se il segnale è troppo corto per misurarla.
     */
    private fun measurePitchStabilityOverTime(
        signal: FloatArray,
        startSample: Int,
        refF0: Double
    ): Pair<Double, List<Float>>? {
        if (refF0 <= 0.0 || signal.size - startSample < 8192) return null
        // Finestra più lunga per le campane gravi: la risoluzione deve restare molto più fine di 1 cent.
        val winSize = when {
            refF0 < 90.0 -> 65536
            refF0 < 180.0 -> 32768
            else -> 16384
        }
        val effectiveStart = if (signal.size - startSample >= winSize) startSample else maxOf(0, signal.size - winSize)
        val available = signal.size - effectiveStart
        if (available < 8192) return null

        val actualWin = if (available >= winSize) winSize else 8192
        val step = maxOf(2048, (available - actualWin) / 48)
        val centsList = ArrayList<Float>()
        var pos = effectiveStart

        while (pos + actualWin <= signal.size && centsList.size < 64) {
            val win = signal.copyOfRange(pos, pos + actualWin)
            val mag = computeCompensatedMagnitudeSpectrum(win, SAMPLE_RATE)
            val binHz = SAMPLE_RATE.toDouble() / actualWin
            val tonal = tonalCentroidWithSnr(mag, binHz, refF0, toleranceRatio = maxOf(0.025, 3.0 * binHz / refF0))
            // Solo finestre in cui il tono è almeno 20 dB sopra il rumore: nel rumore la frequenza "salta" a caso.
            val f = if (tonal != null && tonal.second >= 20.0) tonal.first else 0.0
            if (f > 0.0) {
                val c = (1200.0 * ln(f / refF0) / ln(2.0)).toFloat().coerceIn(-25f, 25f)
                centsList.add(c)
            }
            pos += step
        }
        if (centsList.size < 4) return null
        val mean = centsList.average()
        val stdDev = sqrt(centsList.map { (it - mean).pow(2) }.average()).coerceIn(0.15, 25.0)
        return stdDev to centsList
    }

    // ------------------------------------------------------------------
    // Battimento / wha-wha
    // ------------------------------------------------------------------

    private class ModulationResult(
        val beatHz: Double,
        val depthPercent: Double,
        val coherence: Double
    )

    /**
     * Inviluppo RMS a banda stretta (passo 10 ms) del segnale attorno a [freqHz].
     * Restituisce null se dopo [startSample] ci sono meno di [MOD_MIN_SECONDS] secondi di audio.
     */
    private fun narrowbandEnvelope(
        signal: FloatArray,
        startSample: Int,
        freqHz: Double,
        q: Double
    ): DoubleArray? {
        if (freqHz <= 0.0) return null
        val available = signal.size - startSample
        if (available < SAMPLE_RATE * MOD_MIN_SECONDS) return null

        val len = minOf(SAMPLE_RATE * MOD_MAX_SECONDS, available)
        val sub = signal.copyOfRange(startSample, startSample + len)
        val filtered = applyBandpassFilter(sub, SAMPLE_RATE.toDouble(), freqHz, q)

        val frames = len / ENVELOPE_STEP
        val env = DoubleArray(frames)
        for (f in 0 until frames) {
            val base = f * ENVELOPE_STEP
            var s = 0.0
            for (i in 0 until ENVELOPE_STEP) {
                val v = filtered[base + i].toDouble()
                s += v * v
            }
            env[f] = sqrt(s / ENVELOPE_STEP)
        }
        return env
    }

    /**
     * Misura la modulazione periodica (battimento) di un inviluppo, separandola dal decadimento.
     *
     * 1. Si usa solo la parte dell'inviluppo sopra -30 dB dal massimo (oltre c'è rumore).
     * 2. Il decadimento si toglie nel dominio logaritmico sottraendo una media mobile (1,5 s per lato);
     *    i bordi, dove la media è distorta, vengono scartati.
     * 3. Frequenza e profondità sono calcolate sulla STESSA finestra residua.
     * 4. La coerenza è la prominenza del picco di modulazione nello spettro (0..1), non una costante.
     *    Se non c'è un picco netto (coerenza < [MOD_MIN_COHERENCE]) il risultato è "nessun battimento".
     *
     * La soglia di coerenza è empirica: va verificata su registrazioni reali.
     */
    private fun measureEnvelopeModulation(env: DoubleArray): ModulationResult? {
        val skip = 5 // scarta il transitorio iniziale del filtro
        val n0 = env.size
        if (n0 < MOD_MIN_FRAMES + skip) return null

        // media mobile a 5 punti per togliere l'ondulazione dovuta al ciclo del segnale
        val sm = DoubleArray(n0) { i ->
            val a = maxOf(0, i - 2)
            val b = minOf(n0 - 1, i + 2)
            var s = 0.0
            for (k in a..b) s += env[k]
            s / (b - a + 1)
        }

        var maxE = 0.0
        for (i in skip until n0) if (sm[i] > maxE) maxE = sm[i]
        if (maxE <= 1e-9) return null

        val cutoff = maxE * 0.0316 // -30 dB
        var end = n0
        for (i in skip until n0) {
            if (sm[i] < cutoff) {
                end = i
                break
            }
        }
        val m = end - skip
        if (m < MOD_MIN_FRAMES) return null

        val logEnv = DoubleArray(m) { ln(maxOf(sm[it + skip], 1e-9)) }
        val w = MOD_TREND_HALF_WIDTH
        val prefix = DoubleArray(m + 1)
        for (i in 0 until m) prefix[i + 1] = prefix[i] + logEnv[i]

        val central = DoubleArray(m - 2 * w)
        for (i in w until m - w) {
            val trend = (prefix[i + w + 1] - prefix[i - w]) / (2 * w + 1)
            central[i - w] = logEnv[i] - trend
        }

        // Profondità: scarto 5°-95° percentile del residuo, espresso come (hi - lo) / hi sull'ampiezza.
        val sorted = central.sortedArray()
        val p05 = sorted[(sorted.size * 0.05).toInt()]
        val p95 = sorted[minOf(sorted.size - 1, (sorted.size * 0.95).toInt())]
        val depth = ((1.0 - exp(p05 - p95)) * 100.0).coerceIn(0.0, 100.0)

        // Frequenza di modulazione: FFT con zero-padding del residuo, picco in 0,2..8 Hz.
        val meanC = central.average()
        var nfft = 1024
        while (nfft < central.size * 4) nfft *= 2
        val re = DoubleArray(nfft)
        val im = DoubleArray(nfft)
        for (i in central.indices) {
            val hann = 0.5 * (1.0 - cos(2.0 * PI * i / maxOf(1, central.size - 1)))
            re[i] = (central[i] - meanC) * hann
        }
        FftMath.fft(re, im)

        val binHz = ENVELOPE_RATE_HZ / nfft
        val minBin = maxOf(1, ceil(0.2 / binHz).toInt())
        val maxBin = minOf(nfft / 2 - 2, (8.0 / binHz).toInt())
        if (maxBin <= minBin + 2) return null

        val mags = DoubleArray(maxBin - minBin + 1) { hypot(re[minBin + it], im[minBin + it]) }
        var bestIdx = 0
        for (i in mags.indices) if (mags[i] > mags[bestIdx]) bestIdx = i
        val peak = mags[bestIdx]
        val median = mags.sortedArray()[mags.size / 2]
        val ratio = peak / maxOf(median, 1e-12)
        val coherence = ((ratio - 2.0) / 10.0).coerceIn(0.0, 1.0)

        if (coherence < MOD_MIN_COHERENCE) {
            return ModulationResult(0.0, 0.0, coherence)
        }

        val b = minBin + bestIdx
        val y0 = hypot(re[b - 1], im[b - 1])
        val y2 = hypot(re[b + 1], im[b + 1])
        val denom = y0 - 2.0 * peak + y2
        val delta = if (abs(denom) > 1e-12) (0.5 * (y0 - y2) / denom).coerceIn(-0.5, 0.5) else 0.0
        val beatHz = (b + delta) * binHz

        return ModulationResult(beatHz, depth, coherence)
    }

    /**
     * Wha-wha della fondamentale: (frequenza Hz, profondità %, coerenza 0..1, inviluppo normalizzato)
     * oppure null se il sustain registrato è troppo breve per misurarlo.
     */
    private fun analyzeNaturalBeatWhaWha(
        signal: FloatArray,
        startSample: Int,
        f0Hz: Double,
        f1Hz: Double
    ): Quadruple<Double, Double, Double, List<Float>>? {
        val target = if (f0Hz > 0.0) f0Hz else f1Hz
        val env = narrowbandEnvelope(signal, startSample, target, q = 5.0) ?: return null
        val mod = measureEnvelopeModulation(env) ?: return null

        val maxE = (env.maxOrNull() ?: 1e-6).coerceAtLeast(1e-6)
        val series = env.take(120).map { (it / maxE).toFloat() }
        return Quadruple(mod.beatHz, mod.depthPercent, mod.coherence, series)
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

    /**
     * Rileva automaticamente l'istante di "rilascio" del batacchio nella modalità Sfregamento (Rimming):
     * individua l'ultimo frame del plateau sostenuto prima di un decadimento libero continuo di almeno 1.8 s.
     */
    private fun detectRimmingReleaseFrame(
        frameRms: List<Double>,
        peakFrame: Int,
        frameStepSec: Double
    ): Int? {
        if (frameRms.size < 12 || frameStepSec <= 0.0) return null
        val minFreeDecayFrames = maxOf(8, (1.8 / frameStepSec).toInt())
        val maxCandidateFrame = frameRms.size - minFreeDecayFrames
        if (maxCandidateFrame <= 2) return null

        val smoothDb = DoubleArray(frameRms.size) { i ->
            val from = maxOf(0, i - 1)
            val to = minOf(frameRms.size - 1, i + 1)
            var sum = 0.0
            for (k in from..to) {
                sum += 20.0 * log10(maxOf(frameRms[k], 1e-6))
            }
            sum / (to - from + 1)
        }

        val peakDb = smoothDb[peakFrame.coerceIn(0, smoothDb.lastIndex)]
        // Cerca dall'ultima finestra utile a ritroso l'ultimo momento in cui il canto era ancora sostenuto (entro 7 dB dal picco)
        // e da cui parte una discesa monotona senza nuovi impulsi di sfregamento.
        for (cand in maxCandidateFrame downTo maxOf(1, peakFrame)) {
            if (smoothDb[cand] < peakDb - 7.5) continue
            var monotonic = true
            var rebounds = 0
            val checkEnd = minOf(smoothDb.lastIndex, cand + minFreeDecayFrames + 6)
            for (k in (cand + 1)..checkEnd) {
                val delta = smoothDb[k] - smoothDb[k - 1]
                if (delta > 1.2) {
                    rebounds++
                    if (rebounds > 1 || delta > 2.4) {
                        monotonic = false
                        break
                    }
                }
            }
            val totalDrop = smoothDb[cand] - smoothDb[checkEnd]
            if (monotonic && totalDrop >= 3.5) {
                return cand
            }
        }
        return null
    }

    /** Curva di Schroeder + livello di rumore stimato (relativo al picco di ancoraggio). */
    private class SchroederResult(
        val curve: List<Float>,
        /** Livello di rumore in dB relativi all'ancoraggio (negativo). */
        val noiseRelDb: Double,
        /** true se la coda registrata è un plateau di rumore (stima diretta), false se usata la calibrazione. */
        val noiseMeasured: Boolean,
        /** true se la registrazione termina durante il decadimento e la coda è stata estrapolata. */
        val tailExtrapolated: Boolean = false
    )

    private fun computeSchroederCurve(decayDb: List<Float>, peakAbsDb: Double = -12.0): List<Float> =
        computeSchroederDetailed(decayDb, peakAbsDb).curve

    private fun computeSchroederDetailed(decayDb: List<Float>, peakAbsDb: Double = -12.0): SchroederResult {
        if (decayDb.size < 2) return SchroederResult(decayDb, -60.0, false)

        val tailCount = maxOf(4, (decayDb.size * 0.12).toInt())
        val tail = decayDb.takeLast(tailCount)
        val tailEstRelDb = tail.average()
        val half = tail.size / 2
        val tailDrop = tail.take(half).average() - tail.takeLast(half).average()
        val tailStd = sqrt(tail.map { (it - tailEstRelDb).pow(2) }.average())
        // Coda piatta (nessuna discesa residua, poca dispersione): è il rumore di fondo reale della registrazione.
        // La stima diretta ha la precedenza sulla calibrazione, che può essere vecchia o fatta in un altro ambiente.
        val tailIsNoisePlateau = tail.size >= 8 && tailDrop < 1.5 && tailStd < 2.5
        val calibRelDb = (calibratedNoiseFloorDb - peakAbsDb).coerceIn(-75.0, -12.0)
        val noiseFloorRelDb = if (tailIsNoisePlateau) {
            tailEstRelDb.coerceIn(-72.0, -10.0)
        } else {
            minOf(tailEstRelDb, calibRelDb + 3.0).coerceIn(-72.0, -14.0)
        }
        val noiseEnergy = 10.0.pow(noiseFloorRelDb / 10.0)

        val cleanEnergy = DoubleArray(decayDb.size) { i ->
            val rawE = 10.0.pow(decayDb[i] / 10.0)
            maxOf(0.0, rawE - noiseEnergy)
        }

        // Registrazione interrotta mentre il suono sta ancora decadendo: l'integrazione all'indietro ignorerebbe
        // l'energia che sarebbe seguita e accorcerebbe T20/RT60. Si aggiunge la coda geometrica estrapolata
        // dalla pendenza finale (correzione di coda prevista dall'integrazione di Schroeder).
        var tailEnergy = 0.0
        var tailExtrapolated = false
        if (!tailIsNoisePlateau && decayDb.size >= 40) {
            val n = maxOf(20, decayDb.size / 4)
            val seg = decayDb.takeLast(n)
            val xm = (n - 1) / 2.0
            val ym = seg.average()
            var num = 0.0
            var den = 0.0
            for (k in 0 until n) { num += (k - xm) * (seg[k] - ym); den += (k - xm) * (k - xm) }
            val slopeDbPerFrame = if (den > 0.0) num / den else 0.0
            val lastClean = cleanEnergy.last()
            if (slopeDbPerFrame < -0.0005 && lastClean > 0.0 && ym > -45.0) {
                val r = 10.0.pow(slopeDbPerFrame / 10.0).coerceAtMost(0.99995)
                tailEnergy = lastClean * r / (1.0 - r)
                tailExtrapolated = true
            }
        }

        val reverseCum = DoubleArray(cleanEnergy.size)
        var acc = tailEnergy
        for (i in cleanEnergy.indices.reversed()) {
            acc += cleanEnergy[i]
            reverseCum[i] = acc
        }
        val total = maxOf(reverseCum[0], 1e-12)
        val curve = reverseCum.map { e ->
            (10.0 * log10(maxOf(e / total, 1e-7))).toFloat().coerceIn(-70f, 0f)
        }
        return SchroederResult(curve, noiseFloorRelDb, tailIsNoisePlateau, tailExtrapolated)
    }

    private class IsoDecayMetrics(
        val t20Sec: Double,
        val t30Sec: Double,
        val rt60Sec: Double,
        val edtSec: Double,
        /** true se T20 deriva da una regressione reale e non da una stima. */
        val t20Measured: Boolean,
        val warnings: List<String>
    )

    /**
     * Metriche di decadimento dalla curva di Schroeder. Restituisce null se la curva è troppo corta.
     * Quando una pendenza non è misurabile il valore viene stimato dagli altri e la stima è segnalata in [IsoDecayMetrics.warnings].
     */
    private fun computeIsoDecayMetrics(
        schroederDb: List<Float>,
        stepSec: Double,
        peakAbsDb: Double = -12.0,
        measuredSnrDb: Double? = null
    ): IsoDecayMetrics? {
        if (schroederDb.size < 6 || stepSec <= 0.0) return null
        val warnings = ArrayList<String>()

        // Dinamica utile: S/N misurato sulla registrazione, se disponibile; altrimenti dalla calibrazione ambientale.
        val dynamicSnrDb = (measuredSnrDb ?: (peakAbsDb - calibratedNoiseFloorDb)).coerceIn(10.0, 70.0)
        val safeLowerDb = maxOf(-35f, -(dynamicSnrDb - 6.0).toFloat())
        if (dynamicSnrDb < 31.0) {
            warnings.add(
                "Dinamica insufficiente (S/N circa " + String.format(Locale.US, "%.0f", dynamicSnrDb) +
                    " dB): decadimento misurato su un intervallo ridotto, RT60 indicativo. " +
                    "Ripeti in ambiente più silenzioso o con microfono più vicino."
            )
        }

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
            warnings.add("EDT stimato: pendenza iniziale non misurabile.")
            (schroederDb.size * stepSec * 0.55).coerceIn(1.0, 120.0)
        }

        val slopeT20 = linearRegressionSlopeDbPerSec(-5.0f, -25.0f)
            ?: linearRegressionSlopeDbPerSec(-3.0f, -18.0f)
        val t20Measured = slopeT20 != null
        val t20Sec = if (slopeT20 != null) {
            (-20.0 / slopeT20).coerceIn(1.0, 140.0)
        } else {
            warnings.add("T20 stimato dall'EDT: dinamica del segnale insufficiente.")
            (edtSec * 0.36).coerceIn(1.2, 110.0)
        }

        val slopeT30 = linearRegressionSlopeDbPerSec(-5.0f, -35.0f)
        val t30Sec = if (slopeT30 != null) {
            (-30.0 / slopeT30).coerceIn(1.5, 210.0)
        } else {
            warnings.add("T30 stimato dal T20: dinamica del segnale insufficiente.")
            (t20Sec * 1.48).coerceIn(1.8, 195.0)
        }

        // ISO 3382: RT60 = 3 x (tempo per -20 dB); 2 x (tempo per -30 dB).
        val rt60Sec = (t20Sec * 3.0).coerceIn(2.5, 360.0)
        return IsoDecayMetrics(t20Sec, t30Sec, rt60Sec, edtSec, t20Measured, warnings)
    }

    /** Indice di consonanza modale 40..99, oppure null se c'è un solo modo (nulla da confrontare). */
    private fun computeModalConsonance(partials: List<HarmonicPartial>): Double? {
        if (partials.size < 2) return null
        var scoreSum = 0.0
        var count = 0
        for (p in partials.drop(1)) {
            val r = p.ratioToFundamental
            val minDist = IDEAL_MODAL_RATIOS.minOf { abs(r - it) / it }
            val pScore = (100.0 - minDist * 320.0).coerceIn(35.0, 100.0)
            scoreSum += pScore
            count++
        }
        return (scoreSum / count).coerceIn(40.0, 99.0)
    }

    private fun computeSpectralMetrics(
        mag: DoubleArray,
        binHz: Double,
        partials: List<HarmonicPartial>
    ): SpectralMetrics {
        var subE = 0.0
        var midE = 0.0
        var highE = 0.0
        var weightedFreq = 0.0
        var totalMag = 0.0
        var logSum = 0.0
        var binCount = 0

        val isHarmonicBin = BooleanArray(mag.size)
        val halfBandBins = 2
        for (p in partials) {
            if (p.frequencyHz !in 35.0..6500.0 || binHz <= 0.0) continue
            val centerBin = (p.frequencyHz / binHz).roundToInt()
            val startBin = (centerBin - halfBandBins).coerceAtLeast(1)
            val endBin = (centerBin + halfBandBins).coerceAtMost(mag.size - 1)
            for (b in startBin..endBin) {
                isHarmonicBin[b] = true
            }
        }

        // Anche i picchi non classificati come parziali (modo gemello del battimento, modi minori) sono energia tonale,
        // non rumore: si individuano come massimi locali oltre 10 volte la mediana locale (finestre da 512 bin).
        val blockSize = 512
        val blockMedian = DoubleArray(mag.size / blockSize + 1)
        for (bk in blockMedian.indices) {
            val from = bk * blockSize
            val to = minOf(mag.size, from + blockSize)
            if (to - from < 16) { blockMedian[bk] = Double.MAX_VALUE; continue }
            val arr = DoubleArray(to - from) { mag[from + it] * mag[from + it] }
            arr.sort()
            blockMedian[bk] = maxOf(arr[arr.size / 2], 1e-18)
        }
        for (i in 4 until mag.size - 4) {
            val f = i * binHz
            if (f !in 35.0..6500.0) continue
            val e = mag[i] * mag[i]
            if (e > 10.0 * blockMedian[i / blockSize] &&
                e >= mag[i - 1] * mag[i - 1] && e >= mag[i + 1] * mag[i + 1]
            ) {
                for (b in (i - 3)..(i + 3)) isHarmonicBin[b] = true
            }
        }

        var harmonicE = 0.0
        var hfNonTonalE = 0.0

        for (i in 1 until mag.size) {
            val f = i * binHz
            if (f !in 35.0..6500.0) continue
            val e = mag[i] * mag[i]
            when {
                f < 180.0 -> subE += e
                f < 800.0 -> midE += e
                else -> highE += e
            }
            if (isHarmonicBin[i]) {
                harmonicE += e
            } else if (f >= 1500.0) {
                hfNonTonalE += e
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

        val noiseE = maxOf(totE - harmonicE, 1e-12)
        val rawHnrDb = 10.0 * log10(maxOf(harmonicE / noiseE, 1e-6))
        val hnrDb = (rawHnrDb + 10.0).coerceIn(6.0, 44.0)

        val hfNonTonalRelDb = 10.0 * log10(maxOf(hfNonTonalE, 1e-18) / maxOf(harmonicE, 1e-18))
        return SpectralMetrics(
            SpectralBandBalance(subPct, midPct, highPct),
            depthIndex,
            centroid,
            flatness,
            hnrDb,
            hfNonTonalRelDb
        )
    }

    private fun classifyMorphology(f0: Double, f1: Double, rt60: Double, beatDepth: Double): String {
        // Se F1 non è stato rilevato il rapporto è sconosciuto: non si assume il valore "classico".
        val ratio: Double? = if (f0 > 0 && f1 > 0) f1 / f0 else null
        return when {
            f0 < 135.0 && rt60 > 45.0 -> "Grave Profondo / Risonanza Somatica Lunga"
            ratio != null && ratio in 2.60..2.92 && beatDepth > 18.0 -> "Campana Antica Martellata (Battimento Ricco)"
            ratio != null && ratio in 2.60..2.92 -> "Profilo Classico Equilibrato (Hum + Prime)"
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

    /**
     * Frequenza baricentrica del picco attorno a [targetFreq]: media pesata sull'energia dei bin entro 20 dB dal massimo.
     * A differenza del picco singolo non "salta" tra i due modi di una campana con battimento (modo sdoppiato),
     * quindi la stabilità intonativa non viene scambiata per instabilità.
     */
    private fun findPeakCentroidNear(mag: DoubleArray, binHz: Double, targetFreq: Double, toleranceRatio: Double): Double =
        tonalCentroidWithSnr(mag, binHz, targetFreq, toleranceRatio)?.first ?: 0.0

    /**
     * Baricentro energetico del picco entro la tolleranza, con il suo rapporto segnale/rumore locale (dB).
     * Il rumore è la mediana dell'energia in 0,6–1,6 x f0 (esclusi ±6 bin attorno al picco), riportata alla media.
     */
    private fun tonalCentroidWithSnr(
        mag: DoubleArray,
        binHz: Double,
        targetFreq: Double,
        toleranceRatio: Double
    ): Pair<Double, Double>? {
        val lowBin = maxOf(2, ((targetFreq * (1.0 - toleranceRatio)) / binHz).toInt())
        val highBin = minOf(mag.size - 3, ((targetFreq * (1.0 + toleranceRatio)) / binHz).toInt())
        if (highBin <= lowBin) return null
        var peak = 0.0
        var peakBin = lowBin
        for (i in lowBin..highBin) if (mag[i] > peak) { peak = mag[i]; peakBin = i }
        if (peak <= 0.0) return null

        val nLo = maxOf(2, (targetFreq * 0.6 / binHz).toInt())
        val nHi = minOf(mag.size - 3, (targetFreq * 1.6 / binHz).toInt())
        val noiseSamples = ArrayList<Double>()
        for (k in nLo..nHi) {
            if (abs(k - peakBin) > 6) noiseSamples.add(mag[k] * mag[k])
        }
        if (noiseSamples.size < 16) return null
        noiseSamples.sort()
        val noiseMeanE = maxOf(noiseSamples[noiseSamples.size / 2] / 0.693, 1e-18)
        val snrDb = 10.0 * log10((peak * peak) / noiseMeanE)

        val thr = maxOf(peak * peak * 0.01, noiseMeanE * 10.0)
        var sumE = 0.0
        var sumFE = 0.0
        for (i in lowBin..highBin) {
            val e = mag[i] * mag[i]
            if (e >= thr) {
                sumE += e
                sumFE += (i * binHz) * e
            }
        }
        if (sumE <= 0.0) return null
        return (sumFE / sumE) to snrDb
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
    private data class SpectralMetrics(
        val bandBalance: SpectralBandBalance,
        val depthIndex: Double,
        val centroidHz: Double,
        val flatness: Double,
        val hnrDb: Double,
        /** Energia non tonale 1,5–6,5 kHz rispetto all'energia tonale, in dB (più alto = più "fruscio/rattle"). */
        val hfNonTonalRelDb: Double
    )
}
