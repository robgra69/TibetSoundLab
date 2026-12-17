package com.tibetsound.lab

import android.app.Application
import android.content.ClipData
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.tibetsound.lab.data.local.BowlAgeCategory
import com.tibetsound.lab.data.local.BowlTypology
import com.tibetsound.lab.data.local.BowlUsageCategory
import com.tibetsound.lab.data.local.SavedHarmonicSetEntity
import com.tibetsound.lab.data.local.SingingBowlEntity
import com.tibetsound.lab.domain.comparator.CompatibilityMatrixReport
import com.tibetsound.lab.domain.comparator.HarmonicComparator
import com.tibetsound.lab.domain.comparator.HarmonicSetArchetype
import com.tibetsound.lab.domain.comparator.HarmonicSetDesignResult
import com.tibetsound.lab.domain.comparator.SetCharacteristicLevels
import com.tibetsound.lab.domain.comparator.PairCompatibilityResult
import com.tibetsound.lab.domain.scoring.AlloyType
import com.tibetsound.lab.domain.scoring.CombinedModeEvaluation
import com.tibetsound.lab.domain.scoring.CraftsmanshipType
import com.tibetsound.lab.domain.scoring.EvaluationStrictness
import com.tibetsound.lab.domain.scoring.QualityReport
import com.tibetsound.lab.domain.scoring.QualityScorer
import com.tibetsound.lab.dsp.AcousticAnalysisResult
import com.tibetsound.lab.dsp.AudioAnalyzerEngine
import com.tibetsound.lab.dsp.ExcitationMode
import com.tibetsound.lab.dsp.TuningReference
import com.tibetsound.lab.export.CertificateTemplate
import com.tibetsound.lab.export.CsvJsonExporter
import com.tibetsound.lab.export.PdfCertificateGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val dao = (application as TibetSoundApp).database.bowlDao()
    private val savedSetDao = (application as TibetSoundApp).database.savedSetDao()
    val analyzer = AudioAnalyzerEngine()

    val catalogBowls: StateFlow<List<SingingBowlEntity>> = dao.observeAllBowls()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val savedSets: StateFlow<List<SavedHarmonicSetEntity>> = savedSetDao.observeAllSavedSets()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val fullCompatibilityMatrix: StateFlow<CompatibilityMatrixReport?> = catalogBowls
        .map { list ->
            if (list.size in 2..90) {
                HarmonicComparator.buildCompatibilityMatrix(list)
            } else {
                null
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _selectedExcitationMode = MutableStateFlow(ExcitationMode.PERCUSSION)
    val selectedExcitationMode: StateFlow<ExcitationMode> = _selectedExcitationMode

    private val _preferredTuning = MutableStateFlow(TuningReference.HZ_432)
    val preferredTuning: StateFlow<TuningReference> = _preferredTuning

    private val _evaluationStrictness = MutableStateFlow(EvaluationStrictness.PROFESSIONAL)
    val evaluationStrictness: StateFlow<EvaluationStrictness> = _evaluationStrictness

    private val _selectedCertificateTemplate = MutableStateFlow(CertificateTemplate.TECHNICAL_CLASSIC)
    val selectedCertificateTemplate: StateFlow<CertificateTemplate> = _selectedCertificateTemplate

    private val _testDurationSec = MutableStateFlow(30)
    val testDurationSec: StateFlow<Int> = _testDurationSec

    private val _manualDurationEnabled = MutableStateFlow(false)
    val manualDurationEnabled: StateFlow<Boolean> = _manualDurationEnabled

    private val _autoStopOnMinThreshold = MutableStateFlow(false)
    val autoStopOnMinThreshold: StateFlow<Boolean> = _autoStopOnMinThreshold

    private val _minSilenceThresholdDb = MutableStateFlow(-58.0)
    val minSilenceThresholdDb: StateFlow<Double> = _minSilenceThresholdDb

    private val _minSilenceHoldSec = MutableStateFlow(4.0)
    val minSilenceHoldSec: StateFlow<Double> = _minSilenceHoldSec

    private val _oscilloscopeCycles = MutableStateFlow(3)
    val oscilloscopeCycles: StateFlow<Int> = _oscilloscopeCycles

    private val _keepScreenOn = MutableStateFlow(true)
    val keepScreenOn: StateFlow<Boolean> = _keepScreenOn

    private val _noiseFloorDb = MutableStateFlow(-68.0)
    val noiseFloorDb: StateFlow<Double> = _noiseFloorDb

    private val _isCalibrating = MutableStateFlow(false)
    val isCalibrating: StateFlow<Boolean> = _isCalibrating

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording

    private val _latestAnalysis = MutableStateFlow<AcousticAnalysisResult?>(null)
    val latestAnalysis: StateFlow<AcousticAnalysisResult?> = _latestAnalysis

    private val _latestQualityReport = MutableStateFlow<QualityReport?>(null)
    val latestQualityReport: StateFlow<QualityReport?> = _latestQualityReport

    private val _percussionSessionResult = MutableStateFlow<Pair<AcousticAnalysisResult, QualityReport>?>(null)
    val percussionSessionResult: StateFlow<Pair<AcousticAnalysisResult, QualityReport>?> = _percussionSessionResult

    private val _rimmingSessionResult = MutableStateFlow<Pair<AcousticAnalysisResult, QualityReport>?>(null)
    val rimmingSessionResult: StateFlow<Pair<AcousticAnalysisResult, QualityReport>?> = _rimmingSessionResult

    private val _combinedEvaluation = MutableStateFlow<CombinedModeEvaluation?>(null)
    val combinedEvaluation: StateFlow<CombinedModeEvaluation?> = _combinedEvaluation

    private val _selectedBowlForReport = MutableStateFlow<SingingBowlEntity?>(null)
    val selectedBowlForReport: StateFlow<SingingBowlEntity?> = _selectedBowlForReport

    private val _editingBowlId = MutableStateFlow<Long?>(null)
    val editingBowlId: StateFlow<Long?> = _editingBowlId

    private val _pairComparison = MutableStateFlow<PairCompatibilityResult?>(null)
    val pairComparison: StateFlow<PairCompatibilityResult?> = _pairComparison

    private val _designedSet = MutableStateFlow<HarmonicSetDesignResult?>(null)
    val designedSet: StateFlow<HarmonicSetDesignResult?> = _designedSet

    private val _loadedSavedSet = MutableStateFlow<SavedHarmonicSetEntity?>(null)
    val loadedSavedSet: StateFlow<SavedHarmonicSetEntity?> = _loadedSavedSet

    private val _isDesigningSet = MutableStateFlow(false)
    val isDesigningSet: StateFlow<Boolean> = _isDesigningSet

    private val _previewPdfState = MutableStateFlow<Pair<File, String>?>(null)
    val previewPdfState: StateFlow<Pair<File, String>?> = _previewPdfState

    // Opzione "allega foto" dei certificati (valida solo per campane in archivio con foto)
    private val _includeCertificatePhoto = MutableStateFlow(true)
    val includeCertificatePhoto: StateFlow<Boolean> = _includeCertificatePhoto

    private val _previewPhotoAvailable = MutableStateFlow(false)
    val previewPhotoAvailable: StateFlow<Boolean> = _previewPhotoAvailable

    private var previewBowlForPhotoOption: SingingBowlEntity? = null

    private val _savedBowlEvent = MutableSharedFlow<SingingBowlEntity>(extraBufferCapacity = 1)
    val savedBowlEvent: SharedFlow<SingingBowlEntity> = _savedBowlEvent

    private val _activePlayingWavPath = MutableStateFlow<String?>(null)
    val activePlayingWavPath: StateFlow<String?> = _activePlayingWavPath

    private val _isPlayingSetSequence = MutableStateFlow(false)
    val isPlayingSetSequence: StateFlow<Boolean> = _isPlayingSetSequence

    private val _playingSetBowlId = MutableStateFlow<Long?>(null)
    val playingSetBowlId: StateFlow<Long?> = _playingSetBowlId

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage

    private var activeRecordingJob: Job? = null
    private var autoStopWatchJob: Job? = null
    private var audioPlaybackJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var secondaryMediaPlayer: MediaPlayer? = null
    private var stoppedByAutoThreshold = false
    private var lastSessionDurationSec: Double = 30.0

    init {
        analyzer.setOscilloscopeCycles(_oscilloscopeCycles.value)
        analyzer.setNoiseFloorDb(_noiseFloorDb.value)
    }

    fun setExcitationMode(mode: ExcitationMode) {
        _selectedExcitationMode.value = mode
    }

    fun setPreferredTuning(ref: TuningReference) {
        _preferredTuning.value = ref
    }

    fun setCertificateTemplate(template: CertificateTemplate) {
        _selectedCertificateTemplate.value = template
    }

    fun setManualDurationEnabled(enabled: Boolean) {
        if (_isRecording.value) return
        _manualDurationEnabled.value = enabled
        if (!enabled) {
            _autoStopOnMinThreshold.value = false
        }
    }

    fun setAutoStopOnMinThreshold(enabled: Boolean) {
        if (_isRecording.value) return
        _autoStopOnMinThreshold.value = enabled
    }

    fun setMinThresholdConfig(thresholdDb: Double, holdSec: Double) {
        if (_isRecording.value) return
        _minSilenceThresholdDb.value = thresholdDb.coerceIn(-90.0, -20.0)
        _minSilenceHoldSec.value = holdSec.coerceIn(1.0, 20.0)
    }

    fun setEvaluationStrictness(strictness: EvaluationStrictness) {
        _evaluationStrictness.value = strictness
        recalculateCurrentReportsWithStrictness(strictness)
    }

    private fun recalculateCurrentReportsWithStrictness(strictness: EvaluationStrictness) {
        val bowl = _selectedBowlForReport.value
        val diam = bowl?.diameterMm ?: 210.0
        val weight = bowl?.weightGrams ?: 1100.0
        val craft = bowl?.craftsmanshipType ?: CraftsmanshipType.HAND_HAMMERED
        val alloy = bowl?.alloyType ?: AlloyType.SEVEN_METALS_BRONZE
        val height = bowl?.heightMm ?: (diam * 0.45)
        val rim = bowl?.rimThicknessMm ?: 3.5
        val sessionSec = lastSessionDurationSec

        val pAc = _percussionSessionResult.value?.first
        val rAc = _rimmingSessionResult.value?.first

        val newP = pAc?.let {
            val dur = it.durationSec.takeIf { d -> d > 0.0 } ?: sessionSec
            it to QualityScorer.evaluate(
                acoustic = it,
                diameterMm = diam,
                weightGrams = weight,
                craftsmanship = craft,
                alloy = alloy,
                heightMm = height,
                rimThicknessMm = rim,
                strictness = strictness,
                sessionDurationSec = dur
            )
        }
        val newR = rAc?.let {
            val dur = it.durationSec.takeIf { d -> d > 0.0 } ?: sessionSec
            it to QualityScorer.evaluate(
                acoustic = it,
                diameterMm = diam,
                weightGrams = weight,
                craftsmanship = craft,
                alloy = alloy,
                heightMm = height,
                rimThicknessMm = rim,
                strictness = strictness,
                sessionDurationSec = dur
            )
        }
        _percussionSessionResult.value = newP
        _rimmingSessionResult.value = newR

        if (newP != null && newR != null) {
            updateCombinedEvaluationIfReady()
        } else {
            _combinedEvaluation.value = null
        }

        _latestAnalysis.value?.let { currentAc ->
            val matchingReport = when {
                currentAc.detectedExcitationMode == ExcitationMode.PERCUSSION && newP != null -> newP.second
                currentAc.detectedExcitationMode == ExcitationMode.RIMMING && newR != null -> newR.second
                else -> QualityScorer.evaluate(
                    acoustic = currentAc,
                    diameterMm = diam,
                    weightGrams = weight,
                    craftsmanship = craft,
                    alloy = alloy,
                    heightMm = height,
                    rimThicknessMm = rim,
                    strictness = strictness,
                    sessionDurationSec = currentAc.durationSec.takeIf { d -> d > 0.0 } ?: sessionSec
                )
            }
            _latestQualityReport.value = matchingReport
        }
    }

    fun setTestDurationSec(sec: Int) {
        _testDurationSec.value = sec.coerceIn(5, 120)
    }

    fun setOscilloscopeCycles(cycles: Int) {
        val c = cycles.coerceIn(1, 12)
        _oscilloscopeCycles.value = c
        analyzer.setOscilloscopeCycles(c)
    }

    fun setKeepScreenOn(enabled: Boolean) {
        _keepScreenOn.value = enabled
    }

    fun resetSessionMeasurements() {
        _percussionSessionResult.value = null
        _rimmingSessionResult.value = null
        _combinedEvaluation.value = null
        _latestAnalysis.value = null
        _latestQualityReport.value = null
        _selectedBowlForReport.value = null
        _editingBowlId.value = null
        lastSessionDurationSec = _testDurationSec.value.toDouble()
        _statusMessage.value = "Sessione azzerata: pronto per una nuova rilevazione."
    }

    fun beginEditingExistingBowl(bowl: SingingBowlEntity, mode: ExcitationMode? = null) {
        _editingBowlId.value = bowl.id
        selectBowl(bowl)
        if (mode != null) {
            _selectedExcitationMode.value = mode
        }
        _statusMessage.value = "Modifica attiva su " + bowl.name + " (" + bowl.catalogCode + "): esegui un nuovo rilevamento o aggiorna i dati e archivia."
    }

    fun recordNewMeasurementForCurrentBowl(mode: ExcitationMode, onCompleted: () -> Unit = {}) {
        if (_isRecording.value) return
        _selectedExcitationMode.value = mode
        startRecordingAnalysis(onCompleted = onCompleted)
    }

    fun calibrateEnvironment() {
        viewModelScope.launch {
            _isCalibrating.value = true
            try {
                val db = analyzer.calibrateNoiseFloor(2000L)
                _noiseFloorDb.value = db
                analyzer.setNoiseFloorDb(db)
                val dbTxt = String.format(Locale.US, "%.1f", db)
                _statusMessage.value = "Rumore ambientale calibrato: " + dbTxt + " dBFS"
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = "Errore calibrazione ambientale: " + e.message
            } finally {
                _isCalibrating.value = false
            }
        }
    }

    fun startRecordingAnalysis(onCompleted: () -> Unit = {}) {
        if (_isRecording.value) return
        stoppedByAutoThreshold = false
        activeRecordingJob = viewModelScope.launch {
            _isRecording.value = true
            analyzer.resetManualStopFlag()

            val mode = _selectedExcitationMode.value
            val tuning = _preferredTuning.value
            val isManual = _manualDurationEnabled.value
            val autoStopEnabled = isManual && _autoStopOnMinThreshold.value
            val thresholdDb = _minSilenceThresholdDb.value
            val holdSec = _minSilenceHoldSec.value
            // 0 = modalità manuale: il motore applica MAX_MANUAL_DURATION_SEC come limite di memoria (3600 s = ~635 MB di buffer)
            val duration = if (isManual) 0 else _testDurationSec.value
            val strictness = _evaluationStrictness.value
            val startTimeMs = System.currentTimeMillis()

            val currentBowl = _selectedBowlForReport.value
            val diam = currentBowl?.diameterMm ?: 210.0
            val weight = currentBowl?.weightGrams ?: 1100.0
            val craft = currentBowl?.craftsmanshipType ?: CraftsmanshipType.HAND_HAMMERED
            val alloy = currentBowl?.alloyType ?: AlloyType.SEVEN_METALS_BRONZE
            val height = currentBowl?.heightMm ?: (diam * 0.45)
            val rim = currentBowl?.rimThicknessMm ?: 3.5

            if (autoStopEnabled) {
                startAutoThresholdWatcher(thresholdDb = thresholdDb, holdSec = holdSec)
            }

            try {
                val audioDir = File(getApplication<Application>().filesDir, "audio").apply { mkdirs() }
                val wavFile = File(audioDir, "bowl_" + mode.name.lowercase() + "_" + System.currentTimeMillis() + ".wav")

                val result = analyzer.recordAndAnalyze(
                    outputWavFile = wavFile,
                    durationSec = duration,
                    requestedMode = mode,
                    preferredTuning = tuning
                )

                val telemetryElapsed = analyzer.liveTelemetry.value.elapsedSec.toDouble()
                val wallElapsed = (System.currentTimeMillis() - startTimeMs) / 1000.0
                val actualElapsedSec = maxOf(
                    1.0,
                    if (telemetryElapsed > 0.5) telemetryElapsed else wallElapsed
                )
                lastSessionDurationSec = actualElapsedSec

                val report = QualityScorer.evaluate(
                    acoustic = result,
                    diameterMm = diam,
                    weightGrams = weight,
                    craftsmanship = craft,
                    alloy = alloy,
                    heightMm = height,
                    rimThicknessMm = rim,
                    strictness = strictness,
                    sessionDurationSec = actualElapsedSec
                )

                _latestAnalysis.value = result
                _latestQualityReport.value = report

                if (mode == ExcitationMode.PERCUSSION) {
                    _percussionSessionResult.value = result to report
                } else {
                    _rimmingSessionResult.value = result to report
                }

                updateCombinedEvaluationIfReady()

                val elapsedTxt = String.format(Locale.US, "%.0f", actualElapsedSec)
                val thresholdTxt = String.format(Locale.US, "%.0f", thresholdDb)
                _statusMessage.value = if (stoppedByAutoThreshold) {
                    "Rilevazione " + mode.label + " (" + elapsedTxt + "s) fermata su soglia minima (" + thresholdTxt + " dB). Microfono spento."
                } else {
                    "Rilevazione " + mode.label + " completata in " + elapsedTxt + "s (" + strictness.shortLabel + "). Microfono spento."
                }
                onCompleted()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: OutOfMemoryError) {
                _statusMessage.value = "Memoria insufficiente per questa registrazione: riduci la durata o chiudi altre app."
            } catch (e: Exception) {
                _statusMessage.value = "Acquisizione interrotta: " + (e.message ?: e.javaClass.simpleName)
            } finally {
                autoStopWatchJob?.cancel()
                autoStopWatchJob = null
                _isRecording.value = false
            }
        }
    }

    private fun startAutoThresholdWatcher(thresholdDb: Double, holdSec: Double) {
        autoStopWatchJob?.cancel()
        autoStopWatchJob = viewModelScope.launch {
            val pollMs = 200L
            val initialGraceSec = 3.0
            var belowThresholdSec = 0.0

            while (_isRecording.value) {
                delay(pollMs)
                val telemetry = analyzer.liveTelemetry.value
                val currentRmsDb = analyzer.liveRmsDb.value
                if (telemetry.elapsedSec >= initialGraceSec) {
                    if (currentRmsDb < thresholdDb) {
                        belowThresholdSec += pollMs / 1000.0
                        if (belowThresholdSec >= holdSec) {
                            stoppedByAutoThreshold = true
                            analyzer.requestManualStop()
                            break
                        }
                    } else {
                        belowThresholdSec = 0.0
                    }
                }
            }
        }
    }

    fun stopRecordingEarly() {
        if (_isRecording.value) {
            autoStopWatchJob?.cancel()
            autoStopWatchJob = null
            analyzer.requestManualStop()
            _statusMessage.value = "Arresto microfono ed elaborazione spettro..."
        }
    }

    private fun updateCombinedEvaluationIfReady() {
        val perc = _percussionSessionResult.value
        val rim = _rimmingSessionResult.value
        if (perc != null && rim != null) {
            _combinedEvaluation.value = QualityScorer.evaluateCombinedModes(
                percussion = perc.first,
                percussionReport = perc.second,
                rimming = rim.first,
                rimmingReport = rim.second
            )
        }
    }

    private fun generateNextUniqueCatalogCode(allBowls: List<SingingBowlEntity>): String {
        val existingCodes = allBowls.map { it.catalogCode.trim().uppercase(Locale.US) }.toSet()
        val maxNum = allBowls.mapNotNull { b ->
            Regex("""(\d+)$""").find(b.catalogCode.trim())?.groupValues?.getOrNull(1)?.toIntOrNull()
        }.maxOrNull() ?: 0
        var nextNum = maxNum + 1
        var candidate = String.format(Locale.US, "TSL-2026-%03d", nextNum)
        while (candidate.uppercase(Locale.US) in existingCodes) {
            nextNum++
            candidate = String.format(Locale.US, "TSL-2026-%03d", nextNum)
        }
        return candidate
    }

    fun saveBowlToCatalog(
        name: String,
        diameterMm: Double,
        heightMm: Double,
        weightGrams: Double,
        rimThicknessMm: Double,
        typology: BowlTypology,
        ageCategory: BowlAgeCategory,
        alloy: AlloyType,
        craftsmanship: CraftsmanshipType,
        origin: String,
        era: String,
        purchasePrice: Double,
        estimatedValue: Double,
        category: BowlUsageCategory,
        notes: String,
        photoPaths: List<String>? = null,
        catalogCode: String? = null,
        onSuccess: () -> Unit = {}
    ) {
        val perc = _percussionSessionResult.value?.first
        val rim = _rimmingSessionResult.value?.first
        val primary = perc ?: rim ?: _latestAnalysis.value
        val existingSelected = _selectedBowlForReport.value
        if (primary == null) {
            if (existingSelected != null) {
                updateArchivedBowlDetails(
                    existingBowl = existingSelected,
                    name = name,
                    diameterMm = diameterMm,
                    heightMm = heightMm,
                    weightGrams = weightGrams,
                    rimThicknessMm = rimThicknessMm,
                    typology = typology,
                    ageCategory = ageCategory,
                    alloy = alloy,
                    craftsmanship = craftsmanship,
                    origin = origin,
                    era = era,
                    purchasePrice = purchasePrice,
                    estimatedValue = estimatedValue,
                    category = category,
                    notes = notes,
                    photoPaths = photoPaths ?: existingSelected.photoPaths,
                    catalogCode = catalogCode?.takeIf { it.isNotBlank() } ?: existingSelected.catalogCode,
                    onSuccess = onSuccess
                )
            } else {
                _statusMessage.value = "Nessuna analisi acustica disponibile da archiviare."
            }
            return
        }
        val strictness = _evaluationStrictness.value
        val sessionSec = lastSessionDurationSec
        val targetId = _editingBowlId.value ?: _selectedBowlForReport.value?.id

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val allBowls = dao.getAllBowlsSnapshot()
                val existingBowl = targetId?.let { id -> allBowls.firstOrNull { it.id == id } }

                val report = QualityScorer.evaluate(
                    acoustic = primary,
                    diameterMm = diameterMm,
                    weightGrams = weightGrams,
                    craftsmanship = craftsmanship,
                    alloy = alloy,
                    heightMm = heightMm,
                    rimThicknessMm = rimThicknessMm,
                    strictness = strictness,
                    sessionDurationSec = primary.durationSec.takeIf { d -> d > 0.0 } ?: sessionSec
                )
                _latestQualityReport.value = report

                val pRep = perc?.let {
                    QualityScorer.evaluate(
                        acoustic = it,
                        diameterMm = diameterMm,
                        weightGrams = weightGrams,
                        craftsmanship = craftsmanship,
                        alloy = alloy,
                        heightMm = heightMm,
                        rimThicknessMm = rimThicknessMm,
                        strictness = strictness,
                        sessionDurationSec = it.durationSec.takeIf { d -> d > 0.0 } ?: sessionSec
                    )
                }
                val rRep = rim?.let {
                    QualityScorer.evaluate(
                        acoustic = it,
                        diameterMm = diameterMm,
                        weightGrams = weightGrams,
                        craftsmanship = craftsmanship,
                        alloy = alloy,
                        heightMm = heightMm,
                        rimThicknessMm = rimThicknessMm,
                        strictness = strictness,
                        sessionDurationSec = it.durationSec.takeIf { d -> d > 0.0 } ?: sessionSec
                    )
                }
                if (perc != null && pRep != null) _percussionSessionResult.value = perc to pRep
                if (rim != null && rRep != null) _rimmingSessionResult.value = rim to rRep
                updateCombinedEvaluationIfReady()

                val finalScore = _combinedEvaluation.value?.combinedScore ?: report.totalScore
                val requestedCode = catalogCode?.trim()?.takeIf { it.isNotBlank() }
                val code = if (requestedCode != null) {
                    val isUnchangedExisting = existingBowl != null &&
                        requestedCode.equals(existingBowl.catalogCode.trim(), ignoreCase = true)
                    val isDuplicate = !isUnchangedExisting && allBowls.any {
                        it.id != (existingBowl?.id ?: -1L) &&
                            it.catalogCode.trim().equals(requestedCode, ignoreCase = true)
                    }
                    if (isDuplicate) {
                        _statusMessage.value = "Codice \"$requestedCode\" già presente in archivio: scegli un codice univoco."
                        return@launch
                    }
                    requestedCode
                } else {
                    existingBowl?.catalogCode ?: generateNextUniqueCatalogCode(allBowls)
                }
                val resolvedEra = if (era.isBlank()) {
                    if (ageCategory == BowlAgeCategory.ANTICA) "Antica / Tradizionale" else "Nuova / Contemporanea"
                } else {
                    era
                }

                val resolvedPercAc = perc
                    ?: if (primary.detectedExcitationMode == ExcitationMode.PERCUSSION) primary else existingBowl?.percussionAnalysis
                val resolvedRimAc = rim
                    ?: if (primary.detectedExcitationMode == ExcitationMode.RIMMING) primary else existingBowl?.rimmingAnalysis
                val resolvedPhotos = (photoPaths ?: existingBowl?.photoPaths ?: emptyList())
                    .filter { path -> File(path).exists() }
                    .distinct()
                    .take(2)

                val entity = SingingBowlEntity(
                    id = existingBowl?.id ?: 0L,
                    catalogCode = code,
                    name = name.ifBlank { existingBowl?.name ?: (typology.label + " " + code) },
                    createdAtTimestamp = existingBowl?.createdAtTimestamp ?: System.currentTimeMillis(),
                    diameterMm = diameterMm,
                    heightMm = heightMm,
                    weightGrams = weightGrams,
                    rimThicknessMm = rimThicknessMm,
                    bowlTypology = typology,
                    ageCategory = ageCategory,
                    alloyType = alloy,
                    craftsmanshipType = craftsmanship,
                    originRegion = origin.ifBlank { existingBowl?.originRegion ?: "Nepal / Himalaya" },
                    estimatedEra = resolvedEra,
                    purchasePriceEur = purchasePrice,
                    estimatedValueEur = estimatedValue,
                    conditionNotes = notes,
                    usageCategory = category,
                    photoPaths = resolvedPhotos,
                    percussionWavPath = resolvedPercAc?.wavFilePath ?: existingBowl?.percussionWavPath,
                    rimmingWavPath = resolvedRimAc?.wavFilePath ?: existingBowl?.rimmingWavPath,
                    percussionAnalysis = resolvedPercAc,
                    rimmingAnalysis = resolvedRimAc,
                    qualityReport = report,
                    totalQualityScore = finalScore
                )
                val id = dao.insertOrUpdate(entity)
                val savedEntity = entity.copy(id = if (id > 0L) id else (existingBowl?.id ?: 0L))
                _selectedBowlForReport.value = savedEntity
                _editingBowlId.value = savedEntity.id
                _savedBowlEvent.tryEmit(savedEntity)
                withContext(Dispatchers.Main) { onSuccess() }
                _statusMessage.value = if (existingBowl != null) {
                    "Campana " + savedEntity.name + " aggiornata (" + code + ")"
                } else {
                    "Campana " + typology.label + " (" + ageCategory.label + ") salvata (" + code + ")"
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = "Errore archiviazione campana: " + e.message
            }
        }
    }

    fun reanalyzeExistingBowl(bowl: SingingBowlEntity) {
        _editingBowlId.value = bowl.id
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val tuning = _preferredTuning.value
                val strictness = _evaluationStrictness.value
                val newPercussion = bowl.percussionWavPath
                    ?.let { File(it) }
                    ?.takeIf { it.exists() }
                    ?.let { file ->
                        val signal = readWavAsFloatArray(file)
                        if (signal.isNotEmpty()) {
                            analyzer.analyzeSignal(signal, file.absolutePath, ExcitationMode.PERCUSSION, tuning)
                        } else {
                            null
                        }
                    } ?: bowl.percussionAnalysis

                val newRimming = bowl.rimmingWavPath
                    ?.let { File(it) }
                    ?.takeIf { it.exists() }
                    ?.let { file ->
                        val signal = readWavAsFloatArray(file)
                        if (signal.isNotEmpty()) {
                            analyzer.analyzeSignal(signal, file.absolutePath, ExcitationMode.RIMMING, tuning)
                        } else {
                            null
                        }
                    } ?: bowl.rimmingAnalysis

                val primaryAnalysis = newPercussion ?: newRimming ?: return@launch

                val wavDurationSec = (bowl.percussionWavPath ?: bowl.rimmingWavPath)
                    ?.let { File(it) }
                    ?.takeIf { it.exists() && it.length() > 44 }
                    ?.let { ((it.length() - 44).toDouble() / (44100.0 * 2.0)).coerceAtLeast(1.0) }
                    ?: lastSessionDurationSec

                val updatedReport = QualityScorer.evaluate(
                    acoustic = primaryAnalysis,
                    diameterMm = bowl.diameterMm,
                    weightGrams = bowl.weightGrams,
                    craftsmanship = bowl.craftsmanshipType,
                    alloy = bowl.alloyType,
                    heightMm = bowl.heightMm,
                    rimThicknessMm = bowl.rimThicknessMm,
                    strictness = strictness,
                    sessionDurationSec = wavDurationSec
                )

                val pRep = newPercussion?.let {
                    QualityScorer.evaluate(
                        acoustic = it,
                        diameterMm = bowl.diameterMm,
                        weightGrams = bowl.weightGrams,
                        craftsmanship = bowl.craftsmanshipType,
                        alloy = bowl.alloyType,
                        heightMm = bowl.heightMm,
                        rimThicknessMm = bowl.rimThicknessMm,
                        strictness = strictness,
                        sessionDurationSec = wavDurationSec
                    )
                }
                val rRep = newRimming?.let {
                    QualityScorer.evaluate(
                        acoustic = it,
                        diameterMm = bowl.diameterMm,
                        weightGrams = bowl.weightGrams,
                        craftsmanship = bowl.craftsmanshipType,
                        alloy = bowl.alloyType,
                        heightMm = bowl.heightMm,
                        rimThicknessMm = bowl.rimThicknessMm,
                        strictness = strictness,
                        sessionDurationSec = wavDurationSec
                    )
                }
                if (newPercussion != null && pRep != null) _percussionSessionResult.value = newPercussion to pRep
                if (newRimming != null && rRep != null) _rimmingSessionResult.value = newRimming to rRep
                updateCombinedEvaluationIfReady()

                val updatedBowl = bowl.copy(
                    percussionAnalysis = newPercussion,
                    rimmingAnalysis = newRimming,
                    qualityReport = updatedReport,
                    totalQualityScore = _combinedEvaluation.value?.combinedScore ?: updatedReport.totalScore
                )
                dao.insertOrUpdate(updatedBowl)
                _selectedBowlForReport.value = updatedBowl
                _latestAnalysis.value = primaryAnalysis
                _latestQualityReport.value = updatedReport
                _statusMessage.value = "Rianalisi DSP (" + strictness.shortLabel + ") completata per " + bowl.name
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = "Errore rianalisi: " + e.message
            }
        }
    }

    /**
     * Ripristina un backup: ZIP completo (catalogo + set + foto + audio) oppure JSON del solo catalogo.
     * - lettura in streaming (nessun caricamento dell'intero ZIP in memoria);
     * - copia di sicurezza del database prima di toccare i dati;
     * - scrittura in un'unica transazione: o si ripristina tutto o non cambia nulla.
     */
    fun importCatalogFromJsonUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val ctx = getApplication<Application>()
                val audioDir = File(ctx.filesDir, "audio").apply { mkdirs() }
                val photosDir = File(ctx.filesDir, "photos").apply { mkdirs() }
                val restoredAudioByName = mutableMapOf<String, String>()
                val restoredPhotosByName = mutableMapOf<String, String>()
                var jsonContent: String? = null
                var savedSetsJsonContent: String? = null
                var manifestJson: String? = null

                val input = ctx.contentResolver.openInputStream(uri)
                if (input == null) {
                    _statusMessage.value = "File di backup non leggibile."
                    return@launch
                }
                var isZip = false
                input.buffered().use { bis ->
                    bis.mark(4)
                    val b0 = bis.read()
                    val b1 = bis.read()
                    bis.reset()
                    if (b0 < 0) {
                        _statusMessage.value = "File di backup vuoto."
                        return@launch
                    }
                    isZip = b0 == 0x50 && b1 == 0x4B
                    if (isZip) {
                        ZipInputStream(bis).use { zis ->
                            var entry = zis.nextEntry
                            while (entry != null) {
                                if (!entry.isDirectory) {
                                    val entryName = entry.name
                                    // Solo il nome del file: nessun percorso dal backup (protezione zip-slip).
                                    val baseName = File(entryName).name
                                    when {
                                        baseName.equals("backup_manifest.json", ignoreCase = true) ->
                                            manifestJson = zis.readBytes().toString(Charsets.UTF_8)
                                        baseName.equals("saved_sets_backup.json", ignoreCase = true) ->
                                            savedSetsJsonContent = zis.readBytes().toString(Charsets.UTF_8)
                                        baseName.equals("catalog_backup.json", ignoreCase = true) ->
                                            jsonContent = zis.readBytes().toString(Charsets.UTF_8)
                                        entryName.endsWith(".json", ignoreCase = true) && jsonContent == null ->
                                            jsonContent = zis.readBytes().toString(Charsets.UTF_8)
                                        entryName.startsWith("audio/", ignoreCase = true) && baseName.isNotBlank() -> {
                                            val dest = File(audioDir, baseName)
                                            FileOutputStream(dest).use { out -> zis.copyTo(out) }
                                            restoredAudioByName[baseName] = dest.absolutePath
                                        }
                                        entryName.startsWith("photos/", ignoreCase = true) && baseName.isNotBlank() -> {
                                            val dest = File(photosDir, baseName)
                                            FileOutputStream(dest).use { out -> zis.copyTo(out) }
                                            restoredPhotosByName[baseName] = dest.absolutePath
                                        }
                                    }
                                }
                                zis.closeEntry()
                                entry = zis.nextEntry
                            }
                        }
                    } else {
                        jsonContent = bis.readBytes().toString(Charsets.UTF_8)
                    }
                }

                if (jsonContent.isNullOrBlank()) {
                    _statusMessage.value = "Nessun catalogo JSON trovato nel file selezionato."
                    return@launch
                }

                val importedBowls = CsvJsonExporter.parseCatalogBackupJson(jsonContent!!)
                if (importedBowls.isEmpty()) {
                    _statusMessage.value = "Nessuna campana trovata nel backup selezionato."
                    return@launch
                }
                val importedSets = if (!savedSetsJsonContent.isNullOrBlank()) {
                    runCatching { CsvJsonExporter.parseSavedSetsBackupJson(savedSetsJsonContent!!) }.getOrDefault(emptyList())
                } else emptyList()

                // Rete di sicurezza: copia del database prima di modificarlo.
                TibetSoundApp.backupDatabaseFile(ctx, tag = "pre_import", keep = 3)

                fun mapPhoto(orig: String): String? {
                    val fn = File(orig).name
                    return restoredPhotosByName[fn]
                        ?: File(photosDir, fn).takeIf { it.exists() }?.absolutePath
                        ?: orig.takeIf { File(it).exists() }
                }
                fun mapAudio(orig: String?): String? {
                    if (orig.isNullOrBlank()) return null
                    val fn = File(orig).name
                    return restoredAudioByName[fn]
                        ?: File(audioDir, fn).takeIf { it.exists() }?.absolutePath
                        ?: orig.takeIf { File(it).exists() }
                }

                val database = (ctx as TibetSoundApp).database
                var restoredCount = 0
                var restoredSetsCount = 0
                var missingMedia = 0

                database.withTransaction {
                    val existingMap = dao.getAllBowlsSnapshot().associateBy { it.catalogCode }
                    for (item in importedBowls) {
                        val existing = existingMap[item.catalogCode]
                        val mappedPhotos = item.photoPaths.mapNotNull { mapPhoto(it) }.distinct()
                        val mappedPerc = mapAudio(item.percussionWavPath)
                        val mappedRim = mapAudio(item.rimmingWavPath)
                        missingMedia += (item.photoPaths.size - mappedPhotos.size) +
                            (if (item.percussionWavPath != null && mappedPerc == null) 1 else 0) +
                            (if (item.rimmingWavPath != null && mappedRim == null) 1 else 0)
                        val sanitized = item.copy(
                            id = existing?.id ?: 0L,
                            photoPaths = mappedPhotos,
                            percussionWavPath = mappedPerc,
                            rimmingWavPath = mappedRim,
                            // anche il percorso WAV dentro l'analisi deve puntare al file ripristinato
                            percussionAnalysis = item.percussionAnalysis?.let { a ->
                                if (mappedPerc != null) a.copy(wavFilePath = mappedPerc) else a
                            },
                            rimmingAnalysis = item.rimmingAnalysis?.let { a ->
                                if (mappedRim != null) a.copy(wavFilePath = mappedRim) else a
                            }
                        )
                        dao.insertOrUpdate(sanitized)
                        restoredCount++
                    }

                    if (importedSets.isNotEmpty()) {
                        val updatedCatalogByCode = dao.getAllBowlsSnapshot()
                            .associateBy { it.catalogCode.trim().uppercase(Locale.US) }
                        val existingSetsByCode = savedSetDao.getAllSavedSetsSnapshot()
                            .associateBy { it.setCode.trim().uppercase(Locale.US) }
                        for (sItem in importedSets) {
                            val existingSet = existingSetsByCode[sItem.setCode.trim().uppercase(Locale.US)]
                            val remappedBowls = sItem.designResult.selectedBowls.map { sb ->
                                updatedCatalogByCode[sb.catalogCode.trim().uppercase(Locale.US)] ?: sb
                            }
                            val sanitizedSet = sItem.copy(
                                id = existingSet?.id ?: 0L,
                                bowlIds = remappedBowls.map { it.id },
                                designResult = sItem.designResult.copy(selectedBowls = remappedBowls)
                            )
                            savedSetDao.insertOrUpdateSet(sanitizedSet)
                            restoredSetsCount++
                        }
                    }
                }

                // Verifica di coerenza con il manifest (se presente nel backup).
                var manifestNote = ""
                manifestJson?.let { raw ->
                    runCatching {
                        val m = org.json.JSONObject(raw)
                        val expBowls = m.optInt("bowls", restoredCount)
                        val expSets = m.optInt("savedSets", restoredSetsCount)
                        if (expBowls != restoredCount || expSets != restoredSetsCount) {
                            manifestNote = " Attenzione: il manifest indicava " + expBowls + " campane e " + expSets + " set."
                        }
                    }
                }

                _statusMessage.value = if (isZip) {
                    "Ripristinate $restoredCount campane e $restoredSetsCount set dal backup ZIP (" +
                        restoredAudioByName.size + " audio, " + restoredPhotosByName.size + " foto)." +
                        (if (missingMedia > 0) " $missingMedia file multimediali non presenti nel backup." else "") + manifestNote
                } else {
                    "Importate $restoredCount campane dal backup JSON." +
                        (if (missingMedia > 0) " Foto e audio non inclusi: per ripristinarli usa il backup ZIP completo." else "")
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = "Errore importazione backup (nessun dato modificato): " + (e.message ?: e.javaClass.simpleName)
            }
        }
    }

    private fun readWavAsFloatArray(wavFile: File): FloatArray {
        val bytes = wavFile.readBytes()
        if (bytes.size <= 44) return FloatArray(0)
        val pcmBytes = bytes.copyOfRange(44, bytes.size)
        val shortBuf = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val shorts = ShortArray(shortBuf.remaining())
        shortBuf.get(shorts)
        return FloatArray(shorts.size) { shorts[it] / 32768f }
    }

    fun selectBowl(bowl: SingingBowlEntity) {
        _selectedBowlForReport.value = bowl
        _editingBowlId.value = bowl.id
        val strictness = _evaluationStrictness.value
        val pAc = bowl.percussionAnalysis
        val rAc = bowl.rimmingAnalysis
        _percussionSessionResult.value = pAc?.let {
            val dur = it.durationSec.takeIf { d -> d > 0.0 } ?: lastSessionDurationSec
            it to QualityScorer.evaluate(
                acoustic = it,
                diameterMm = bowl.diameterMm,
                weightGrams = bowl.weightGrams,
                craftsmanship = bowl.craftsmanshipType,
                alloy = bowl.alloyType,
                heightMm = bowl.heightMm,
                rimThicknessMm = bowl.rimThicknessMm,
                strictness = strictness,
                sessionDurationSec = dur
            )
        }
        _rimmingSessionResult.value = rAc?.let {
            val dur = it.durationSec.takeIf { d -> d > 0.0 } ?: lastSessionDurationSec
            it to QualityScorer.evaluate(
                acoustic = it,
                diameterMm = bowl.diameterMm,
                weightGrams = bowl.weightGrams,
                craftsmanship = bowl.craftsmanshipType,
                alloy = bowl.alloyType,
                heightMm = bowl.heightMm,
                rimThicknessMm = bowl.rimThicknessMm,
                strictness = strictness,
                sessionDurationSec = dur
            )
        }
        if (_percussionSessionResult.value != null && _rimmingSessionResult.value != null) {
            updateCombinedEvaluationIfReady()
        } else {
            _combinedEvaluation.value = null
        }
        val primary = pAc ?: rAc
        _latestAnalysis.value = primary
        _latestQualityReport.value = primary?.let {
            val dur = it.durationSec.takeIf { d -> d > 0.0 } ?: lastSessionDurationSec
            QualityScorer.evaluate(
                acoustic = it,
                diameterMm = bowl.diameterMm,
                weightGrams = bowl.weightGrams,
                craftsmanship = bowl.craftsmanshipType,
                alloy = bowl.alloyType,
                heightMm = bowl.heightMm,
                rimThicknessMm = bowl.rimThicknessMm,
                strictness = strictness,
                sessionDurationSec = dur
            )
        } ?: bowl.qualityReport
    }


    fun updateArchivedBowlDetails(
        existingBowl: SingingBowlEntity,
        name: String,
        diameterMm: Double,
        heightMm: Double,
        weightGrams: Double,
        rimThicknessMm: Double,
        typology: BowlTypology,
        ageCategory: BowlAgeCategory,
        alloy: AlloyType,
        craftsmanship: CraftsmanshipType,
        origin: String,
        era: String,
        purchasePrice: Double,
        estimatedValue: Double,
        category: BowlUsageCategory,
        notes: String,
        photoPaths: List<String>,
        catalogCode: String = existingBowl.catalogCode,
        onSuccess: () -> Unit = {}
    ) {
        val strictness = _evaluationStrictness.value
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val perc = existingBowl.percussionAnalysis
                val rim = existingBowl.rimmingAnalysis
                val primary = perc ?: rim

                val updatedReport = if (primary != null) {
                    QualityScorer.evaluate(
                        acoustic = primary,
                        diameterMm = diameterMm,
                        weightGrams = weightGrams,
                        craftsmanship = craftsmanship,
                        alloy = alloy,
                        heightMm = heightMm,
                        rimThicknessMm = rimThicknessMm,
                        strictness = strictness,
                        sessionDurationSec = primary.durationSec.takeIf { d -> d > 0.0 } ?: lastSessionDurationSec
                    )
                } else {
                    existingBowl.qualityReport
                }

                val pRep = perc?.let {
                    QualityScorer.evaluate(
                        acoustic = it,
                        diameterMm = diameterMm,
                        weightGrams = weightGrams,
                        craftsmanship = craftsmanship,
                        alloy = alloy,
                        heightMm = heightMm,
                        rimThicknessMm = rimThicknessMm,
                        strictness = strictness,
                        sessionDurationSec = it.durationSec.takeIf { d -> d > 0.0 } ?: lastSessionDurationSec
                    )
                }
                val rRep = rim?.let {
                    QualityScorer.evaluate(
                        acoustic = it,
                        diameterMm = diameterMm,
                        weightGrams = weightGrams,
                        craftsmanship = craftsmanship,
                        alloy = alloy,
                        heightMm = heightMm,
                        rimThicknessMm = rimThicknessMm,
                        strictness = strictness,
                        sessionDurationSec = it.durationSec.takeIf { d -> d > 0.0 } ?: lastSessionDurationSec
                    )
                }

                val combinedScore = if (perc != null && pRep != null && rim != null && rRep != null) {
                    QualityScorer.evaluateCombinedModes(perc, pRep, rim, rRep).combinedScore
                } else {
                    updatedReport.totalScore
                }

                val resolvedEra = if (era.isBlank()) {
                    if (ageCategory == BowlAgeCategory.ANTICA) "Antica / Tradizionale" else "Nuova / Contemporanea"
                } else {
                    era.trim()
                }

                val resolvedPhotos = photoPaths
                    .filter { path -> File(path).exists() }
                    .distinct()
                    .take(2)

                val allBowls = dao.getAllBowlsSnapshot()
                val desiredCode = catalogCode.trim().ifBlank { existingBowl.catalogCode }
                val isUnchangedCode = desiredCode.equals(existingBowl.catalogCode.trim(), ignoreCase = true)
                val codeConflict = !isUnchangedCode && allBowls.any {
                    it.id != existingBowl.id &&
                        it.catalogCode.trim().equals(desiredCode, ignoreCase = true)
                }
                if (codeConflict) {
                    _statusMessage.value = "Codice \"$desiredCode\" già assegnato a un'altra campana: inserisci un codice univoco."
                    return@launch
                }

                val updatedEntity = existingBowl.copy(
                    catalogCode = desiredCode,
                    name = name.ifBlank { existingBowl.name },
                    diameterMm = diameterMm,
                    heightMm = heightMm,
                    weightGrams = weightGrams,
                    rimThicknessMm = rimThicknessMm,
                    bowlTypology = typology,
                    ageCategory = ageCategory,
                    alloyType = alloy,
                    craftsmanshipType = craftsmanship,
                    originRegion = origin.ifBlank { existingBowl.originRegion },
                    estimatedEra = resolvedEra,
                    purchasePriceEur = purchasePrice,
                    estimatedValueEur = estimatedValue,
                    conditionNotes = notes,
                    usageCategory = category,
                    photoPaths = resolvedPhotos,
                    qualityReport = updatedReport,
                    totalQualityScore = combinedScore
                )

                dao.insertOrUpdate(updatedEntity)

                if (_selectedBowlForReport.value?.id == existingBowl.id) {
                    _selectedBowlForReport.value = updatedEntity
                    _latestQualityReport.value = updatedReport
                    if (perc != null && pRep != null) _percussionSessionResult.value = perc to pRep
                    if (rim != null && rRep != null) _rimmingSessionResult.value = rim to rRep
                    if (perc != null && pRep != null && rim != null && rRep != null) {
                        _combinedEvaluation.value = QualityScorer.evaluateCombinedModes(perc, pRep, rim, rRep)
                    }
                }
                withContext(Dispatchers.Main) { onSuccess() }
                _statusMessage.value = "Scheda campana \"${updatedEntity.name}\" (${updatedEntity.catalogCode}) aggiornata."
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = "Errore aggiornamento scheda campana: " + e.message
            }
        }
    }

    fun renameBowlInCatalog(bowl: SingingBowlEntity, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isBlank()) {
            _statusMessage.value = "Inserisci un nome valido per la campana."
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val updated = bowl.copy(name = trimmed)
                dao.insertOrUpdate(updated)
                if (_selectedBowlForReport.value?.id == bowl.id) {
                    _selectedBowlForReport.value = updated
                }
                _statusMessage.value = "Nome campana aggiornato: " + trimmed + " (" + bowl.catalogCode + ")"
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = "Errore aggiornamento nome campana: " + e.message
            }
        }
    }

    fun deleteBowlFromCatalog(bowl: SingingBowlEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                dao.deleteBowl(bowl)
                if (_selectedBowlForReport.value?.id == bowl.id) {
                    _selectedBowlForReport.value = null
                }
                if (_editingBowlId.value == bowl.id) {
                    _editingBowlId.value = null
                }
                _statusMessage.value = "Campana ${bowl.name} (${bowl.catalogCode}) eliminata definitivamente dall'archivio."
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = "Errore eliminazione campana: " + e.message
            }
        }
    }

    fun evaluateCustomHarmonicSet(selectedBowls: List<SingingBowlEntity>, preferredTuning: TuningReference?) {
        if (selectedBowls.size < 2) {
            _statusMessage.value = "Seleziona almeno 2 campane (fino a 9) per valutare l'abbinamento."
            return
        }
        viewModelScope.launch(Dispatchers.Default) {
            _isDesigningSet.value = true
            try {
                _designedSet.value = HarmonicComparator.evaluateCustomSet(selectedBowls.take(9), preferredTuning)
            } finally {
                _isDesigningSet.value = false
            }
        }
    }

    fun compareTwoBowls(a: SingingBowlEntity, b: SingingBowlEntity) {
        _pairComparison.value = HarmonicComparator.comparePair(a, b)
    }

    fun generateHarmonicSet(
        count: Int,
        preferredTuning: TuningReference?,
        levels: SetCharacteristicLevels = SetCharacteristicLevels(),
        archetype: HarmonicSetArchetype? = null,
        pinnedBowlIds: Set<Long> = emptySet(),
        excludedBowlIds: Set<Long> = emptySet()
    ) {
        val bowls = catalogBowls.value
        if (bowls.size < 2) {
            _statusMessage.value = "Servono almeno 2 campane in catalogo per progettare un set."
            return
        }
        viewModelScope.launch(Dispatchers.Default) {
            _isDesigningSet.value = true
            try {
                val res = HarmonicComparator.designHarmonicSet(
                    availableBowls = bowls,
                    desiredCount = count,
                    preferredTuning = preferredTuning,
                    levels = levels,
                    archetype = archetype,
                    pinnedBowlIds = pinnedBowlIds,
                    excludedBowlIds = excludedBowlIds
                )
                if (res == null) {
                    _statusMessage.value = "Troppi strumenti esclusi: servono almeno 2 campane disponibili."
                } else {
                    _designedSet.value = res
                }
            } finally {
                _isDesigningSet.value = false
            }
        }
    }

    private fun generateNextUniqueSetCode(allSets: List<SavedHarmonicSetEntity>): String {
        val existingCodes = allSets.map { it.setCode.trim().uppercase(Locale.US) }.toSet()
        val maxNum = allSets.mapNotNull { s ->
            Regex("""(\d+)$""").find(s.setCode.trim())?.groupValues?.getOrNull(1)?.toIntOrNull()
        }.maxOrNull() ?: 0
        var nextNum = maxNum + 1
        var candidate = String.format(Locale.US, "SET-2026-%03d", nextNum)
        while (candidate.uppercase(Locale.US) in existingCodes) {
            nextNum++
            candidate = String.format(Locale.US, "SET-2026-%03d", nextNum)
        }
        return candidate
    }

    fun saveSetToArchive(
        setDesign: HarmonicSetDesignResult,
        customName: String,
        customNotes: String,
        sessionDurationMinutes: Int,
        overwriteExistingSet: SavedHarmonicSetEntity? = null,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val existingSets = savedSetDao.getAllSavedSetsSnapshot()
                val setCode = overwriteExistingSet?.setCode ?: generateNextUniqueSetCode(existingSets)
                val finalName = customName.trim().ifBlank {
                    setDesign.setCharacterName.ifBlank { "Set Armonico (${setDesign.selectedBowls.size} campane)" }
                }
                val enriched = HarmonicComparator.ensureProtocolPopulated(setDesign, sessionDurationMinutes)
                val sortedBowls = enriched.selectedBowls
                val entity = SavedHarmonicSetEntity(
                    id = overwriteExistingSet?.id ?: 0L,
                    setCode = setCode,
                    name = finalName,
                    createdAtTimestamp = System.currentTimeMillis(),
                    archetypeLabel = enriched.setArchetypeLabel,
                    setCharacterName = enriched.setCharacterName,
                    compatibilityVerdictLabel = enriched.compatibilityVerdictLabel,
                    overallSetHarmonyScore = enriched.overallSetHarmonyScore,
                    averagePairConsonance = enriched.averagePairConsonance,
                    tuningPreference = enriched.tuningPreference,
                    bowlIds = sortedBowls.map { it.id },
                    bowlCodes = sortedBowls.map { it.catalogCode },
                    designResult = enriched,
                    customFunctionNotes = customNotes.trim(),
                    sessionDurationMinutes = sessionDurationMinutes.coerceIn(15, 120)
                )
                val insertedId = savedSetDao.insertOrUpdateSet(entity)
                _loadedSavedSet.value = entity.copy(id = if (insertedId > 0L) insertedId else entity.id)
                withContext(Dispatchers.Main) { onSuccess() }
                _statusMessage.value = if (overwriteExistingSet != null) {
                    "Set \"$finalName\" ($setCode) aggiornato nell'archivio."
                } else {
                    "Set \"$finalName\" salvato nell'archivio set ($setCode)."
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = "Errore salvataggio set in archivio: " + e.message
            }
        }
    }

    fun deleteSavedSetFromArchive(setEntity: SavedHarmonicSetEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                savedSetDao.deleteSavedSet(setEntity)
                if (_loadedSavedSet.value?.id == setEntity.id) {
                    _loadedSavedSet.value = null
                }
                _statusMessage.value = "Set \"${setEntity.name}\" (${setEntity.setCode}) eliminato."
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = "Errore eliminazione set: " + e.message
            }
        }
    }

    fun loadSavedSetIntoComposer(setEntity: SavedHarmonicSetEntity) {
        val currentCatalog = catalogBowls.value
        val byId = currentCatalog.associateBy { it.id }
        val byCode = currentCatalog.associateBy { it.catalogCode.trim().uppercase(Locale.US) }
        val refreshedBowls = setEntity.designResult.selectedBowls.map { savedBowl ->
            byId[savedBowl.id]
                ?: byCode[savedBowl.catalogCode.trim().uppercase(Locale.US)]
                ?: savedBowl
        }.sortedBy { (it.percussionAnalysis ?: it.rimmingAnalysis)?.fundamentalHz ?: Double.MAX_VALUE }

        val refreshedDesign = HarmonicComparator.ensureProtocolPopulated(
            setEntity.designResult.copy(selectedBowls = refreshedBowls),
            setEntity.sessionDurationMinutes
        )
        _designedSet.value = refreshedDesign
        _loadedSavedSet.value = setEntity.copy(designResult = refreshedDesign)
        _statusMessage.value = "Set \"${setEntity.name}\" (${setEntity.setCode}) caricato nel compositore."
    }

    fun previewSavedSetPdf(setEntity: SavedHarmonicSetEntity) {
        previewBowlForPhotoOption = null
        _previewPhotoAvailable.value = false
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val exportDir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
                val pdfFile = File(exportDir, "Protocollo_Set_${setEntity.setCode}.pdf")
                PdfCertificateGenerator.generateSavedSetProtocolPdf(savedSet = setEntity, outputPdfFile = pdfFile)
                if (pdfFile.exists() && pdfFile.length() > 0L) {
                    _previewPdfState.value = pdfFile to "Protocollo Set ${setEntity.setCode} — ${setEntity.name}"
                } else {
                    _statusMessage.value = "Il file PDF del set è vuoto."
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = "Errore generazione PDF set salvato: " + e.message
            }
        }
    }

    private fun resolveBowlWithLiveScores(bowl: SingingBowlEntity): SingingBowlEntity {
        val selected = _selectedBowlForReport.value
        if (selected != null && selected.id == bowl.id) {
            val liveReport = _latestQualityReport.value ?: bowl.qualityReport
            val liveScore = _combinedEvaluation.value?.combinedScore
                ?: liveReport?.totalScore
                ?: bowl.totalQualityScore
            return bowl.copy(
                percussionAnalysis = _percussionSessionResult.value?.first ?: bowl.percussionAnalysis,
                rimmingAnalysis = _rimmingSessionResult.value?.first ?: bowl.rimmingAnalysis,
                qualityReport = liveReport,
                totalQualityScore = liveScore
            )
        }
        return bowl
    }

    fun previewCertificatePdf(bowl: SingingBowlEntity) {
        val template = _selectedCertificateTemplate.value
        val hasPhoto = bowl.photoPaths.any { File(it).exists() }
        // Ripristina sempre l'opzione foto su attiva quando si apre una nuova campana con foto
        if (previewBowlForPhotoOption?.id != bowl.id) {
            _includeCertificatePhoto.value = true
        }
        val attachPhoto = hasPhoto && _includeCertificatePhoto.value
        previewBowlForPhotoOption = bowl
        _previewPhotoAvailable.value = hasPhoto
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val exportDir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
                val suffix = if (hasPhoto && !attachPhoto) "_senzafoto" else ""
                val pdfFile = File(exportDir, "Certificato_" + bowl.catalogCode + "_" + template.name.lowercase() + suffix + ".pdf")
                val effectiveBowl = resolveBowlWithLiveScores(bowl)
                PdfCertificateGenerator.generateCertificate(
                    bowl = effectiveBowl,
                    outputPdfFile = pdfFile,
                    template = template,
                    includePhoto = attachPhoto
                )
                if (pdfFile.exists() && pdfFile.length() > 0L) {
                    _previewPdfState.value = pdfFile to ("Certificato " + template.label + " " + bowl.catalogCode)
                } else {
                    _statusMessage.value = "Il file PDF generato è vuoto."
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = "Errore generazione PDF: " + e.message
            }
        }
    }

    /** Attiva/disattiva l'allegato foto e rigenera l'anteprima del certificato aperto. */
    fun setIncludeCertificatePhoto(include: Boolean) {
        _includeCertificatePhoto.value = include
        previewBowlForPhotoOption?.let { previewCertificatePdf(it) }
    }

    fun previewCurrentSessionCertificatePdf() {
        val existingBowl = _selectedBowlForReport.value
        if (existingBowl != null) {
            previewCertificatePdf(existingBowl)
            return
        }
        previewBowlForPhotoOption = null
        _previewPhotoAvailable.value = false
        val perc = _percussionSessionResult.value?.first
        val rim = _rimmingSessionResult.value?.first
        val primary = perc ?: rim ?: _latestAnalysis.value
        if (primary == null) {
            _statusMessage.value = "Nessun dato di analisi disponibile per generare il certificato."
            return
        }
        val template = _selectedCertificateTemplate.value
        val report = _latestQualityReport.value ?: QualityScorer.evaluate(
            acoustic = primary,
            diameterMm = 210.0,
            weightGrams = 1100.0,
            craftsmanship = CraftsmanshipType.HAND_HAMMERED,
            alloy = AlloyType.SEVEN_METALS_BRONZE,
            strictness = _evaluationStrictness.value,
            sessionDurationSec = lastSessionDurationSec
        )

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val tempBowl = SingingBowlEntity(
                    catalogCode = "ANTEPRIMA-LIVE",
                    name = "Campana in Analisi",
                    createdAtTimestamp = System.currentTimeMillis(),
                    diameterMm = 210.0,
                    heightMm = 95.0,
                    weightGrams = 1100.0,
                    rimThicknessMm = 3.5,
                    bowlTypology = BowlTypology.THADOBATI,
                    ageCategory = BowlAgeCategory.ANTICA,
                    alloyType = AlloyType.SEVEN_METALS_BRONZE,
                    craftsmanshipType = CraftsmanshipType.HAND_HAMMERED,
                    originRegion = "Nepal / Himalaya",
                    estimatedEra = "Rilevazione Strumentale",
                    purchasePriceEur = 0.0,
                    estimatedValueEur = 0.0,
                    conditionNotes = "",
                    usageCategory = BowlUsageCategory.entries.first(),
                    photoPaths = emptyList(),
                    percussionWavPath = perc?.wavFilePath,
                    rimmingWavPath = rim?.wavFilePath,
                    percussionAnalysis = perc,
                    rimmingAnalysis = rim,
                    qualityReport = report,
                    totalQualityScore = _combinedEvaluation.value?.combinedScore ?: report.totalScore
                )
                val exportDir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
                val pdfFile = File(exportDir, "Certificato_Anteprima_" + template.name.lowercase() + ".pdf")
                PdfCertificateGenerator.generateCertificate(
                    bowl = tempBowl,
                    outputPdfFile = pdfFile,
                    template = template
                )
                if (pdfFile.exists() && pdfFile.length() > 0L) {
                    _previewPdfState.value = pdfFile to ("Certificato " + template.label + " (Anteprima)")
                } else {
                    _statusMessage.value = "Il file PDF di anteprima è vuoto."
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = "Errore generazione certificato: " + e.message
            }
        }
    }

    fun previewCatalogPdf() {
        previewBowlForPhotoOption = null
        _previewPhotoAvailable.value = false
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val bowls = dao.getAllBowlsSnapshot()
                if (bowls.isEmpty()) {
                    _statusMessage.value = "Il catalogo è vuoto: salva almeno una campana prima di generare il PDF."
                    return@launch
                }
                val exportDir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
                val pdfFile = File(exportDir, "TibetSound_Archivio_Collezione_A4.pdf")
                PdfCertificateGenerator.generateCatalogPdf(bowls = bowls, outputPdfFile = pdfFile)
                if (pdfFile.exists() && pdfFile.length() > 0L) {
                    _previewPdfState.value = pdfFile to "Archivio Completo Collezione (A4 Orizzontale)"
                } else {
                    _statusMessage.value = "Il file PDF del catalogo è vuoto."
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = "Errore generazione catalogo PDF: " + e.message
            }
        }
    }

    fun previewHarmonicSetPdf(setDesign: HarmonicSetDesignResult) {
        previewBowlForPhotoOption = null
        _previewPhotoAvailable.value = false
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val exportDir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
                val pdfFile = File(exportDir, "Certificato_SetArmonico_" + setDesign.targetCount + "Campane.pdf")
                PdfCertificateGenerator.generateHarmonicSetCertificate(setDesign = setDesign, outputPdfFile = pdfFile)
                if (pdfFile.exists() && pdfFile.length() > 0L) {
                    _previewPdfState.value = pdfFile to ("Certificato Set Armonico (" + setDesign.targetCount + " campane)")
                } else {
                    _statusMessage.value = "Il file PDF del set armonico è vuoto."
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = "Errore generazione PDF set: " + e.message
            }
        }
    }

    fun closePdfPreview() {
        _previewPdfState.value = null
        _previewPhotoAvailable.value = false
        previewBowlForPhotoOption = null
    }

    fun reportErrorMessage(message: String) {
        _statusMessage.value = message
    }

    fun shareExistingPdfFile(file: File, subject: String) {
        viewModelScope.launch(Dispatchers.Main) {
            launchShareIntent(file, "application/pdf", subject)
        }
    }

    fun sharePdfCertificate(bowl: SingingBowlEntity) {
        val template = _selectedCertificateTemplate.value
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val exportDir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
                val pdfFile = File(exportDir, "Certificato_" + bowl.catalogCode + "_" + template.name.lowercase() + ".pdf")
                val effectiveBowl = resolveBowlWithLiveScores(bowl)
                PdfCertificateGenerator.generateCertificate(
                    bowl = effectiveBowl,
                    outputPdfFile = pdfFile,
                    template = template,
                    includePhoto = _includeCertificatePhoto.value
                )
                withContext(Dispatchers.Main) {
                    launchShareIntent(pdfFile, "application/pdf", "Certificato " + template.label + " " + bowl.catalogCode)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = "Errore condivisione certificato: " + e.message
            }
        }
    }

    fun shareHarmonicSetPdf(setDesign: HarmonicSetDesignResult) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val exportDir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
                val pdfFile = File(exportDir, "Certificato_SetArmonico_" + setDesign.targetCount + "Campane.pdf")
                PdfCertificateGenerator.generateHarmonicSetCertificate(setDesign = setDesign, outputPdfFile = pdfFile)
                withContext(Dispatchers.Main) {
                    launchShareIntent(pdfFile, "application/pdf", "Certificato Set Armonico (" + setDesign.targetCount + " campane)")
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = "Errore condivisione PDF set: " + e.message
            }
        }
    }

    fun shareCsvCatalog() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val bowls = dao.getAllBowlsSnapshot()
                val exportDir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
                val csvFile = File(exportDir, "TibetSound_Catalogo_Esteso.csv")
                CsvJsonExporter.exportToCsv(bowls, csvFile)
                withContext(Dispatchers.Main) {
                    launchShareIntent(csvFile, "text/csv", "Esportazione Catalogo CSV Esteso")
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = "Errore esportazione CSV: " + e.message
            }
        }
    }

    fun shareMatrixCsv(matrix: CompatibilityMatrixReport) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val exportDir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
                val csvFile = File(exportDir, "TibetSound_Matrice_Compatibilita.csv")
                CsvJsonExporter.exportCompatibilityMatrixCsv(matrix, csvFile)
                withContext(Dispatchers.Main) {
                    launchShareIntent(csvFile, "text/csv", "Matrice Compatibilità Multi-Campana CSV")
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = "Errore esportazione matrice CSV: " + e.message
            }
        }
    }

    fun shareDesignedSetJson(setDesign: HarmonicSetDesignResult) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val exportDir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
                val jsonFile = File(exportDir, "TibetSound_SetArmonico_" + setDesign.targetCount + "Campane.json")
                CsvJsonExporter.exportHarmonicSetJson(setDesign, jsonFile)
                withContext(Dispatchers.Main) {
                    launchShareIntent(jsonFile, "application/json", "Progetto Set Armonico (" + setDesign.targetCount + " campane)")
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = "Errore esportazione JSON set: " + e.message
            }
        }
    }

    fun shareZipBackup() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val bowls = dao.getAllBowlsSnapshot()
                val sets = savedSetDao.getAllSavedSetsSnapshot()
                val exportDir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
                val zipFile = File(exportDir, "TibetSound_BackupCompleto.zip")
                val result = CsvJsonExporter.exportFullBackupZipDetailed(bowls, zipFile, sets)
                if (result.missingFiles > 0) {
                    _statusMessage.value = "Backup creato, ma " + result.missingFiles +
                        " file (foto/audio) citati nel catalogo non sono più presenti sul dispositivo."
                }
                withContext(Dispatchers.Main) {
                    launchShareIntent(zipFile, "application/zip", "Backup Completo (Campane + Set + Audio + Foto)")
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = "Errore creazione backup ZIP: " + e.message
            }
        }
    }

    private fun launchShareIntent(file: File, mimeType: String, subject: String) {
        try {
            if (!file.exists()) {
                _statusMessage.value = "File non trovato per la condivisione: " + file.name
                return
            }
            val ctx = getApplication<Application>()
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, subject)
                clipData = ClipData.newRawUri(subject, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(intent, subject).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(chooser)
        } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
            _statusMessage.value = "Impossibile aprire la condivisione: " + e.message
        }
    }

    fun togglePlayWav(wavPath: String?) {
        if (wavPath.isNullOrBlank()) {
            _statusMessage.value = "File audio WAV non disponibile per questa modalità."
            return
        }
        val file = File(wavPath)
        if (!file.exists() || file.length() <= 44L) {
            _statusMessage.value = "Registrazione audio non trovata sul dispositivo."
            return
        }
        if (_activePlayingWavPath.value == wavPath && !_isPlayingSetSequence.value) {
            stopAudioPlayback()
            return
        }
        stopAudioPlayback()
        audioPlaybackJob = viewModelScope.launch(Dispatchers.Main) {
            try {
                _activePlayingWavPath.value = wavPath
                val mp = MediaPlayer().apply {
                    setDataSource(file.absolutePath)
                    setOnCompletionListener {
                        stopAudioPlayback()
                    }
                    setOnErrorListener { _, _, _ ->
                        stopAudioPlayback()
                        true
                    }
                    prepare()
                    start()
                }
                mediaPlayer = mp
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                stopAudioPlayback()
                _statusMessage.value = "Impossibile riprodurre l'audio: " + e.message
            }
        }
    }

    fun togglePlayHarmonicSet(
        bowls: List<SingingBowlEntity>,
        preferredMode: ExcitationMode = ExcitationMode.PERCUSSION,
        descendingOrder: Boolean = false,
        overlapLayering: Boolean = false
    ) {
        if (_isPlayingSetSequence.value) {
            stopAudioPlayback()
            return
        }
        val sortedAsc = bowls.sortedBy { b ->
            val ac = if (preferredMode == ExcitationMode.RIMMING) {
                b.rimmingAnalysis ?: b.percussionAnalysis
            } else {
                b.percussionAnalysis ?: b.rimmingAnalysis
            }
            ac?.fundamentalHz ?: Double.MAX_VALUE
        }
        val ordered = if (descendingOrder) sortedAsc.reversed() else sortedAsc
        val playable = ordered.mapNotNull { b ->
            val candidates = if (preferredMode == ExcitationMode.RIMMING) {
                listOfNotNull(b.rimmingWavPath, b.percussionWavPath)
            } else {
                listOfNotNull(b.percussionWavPath, b.rimmingWavPath)
            }
            val path = candidates.firstOrNull { p -> File(p).exists() && File(p).length() > 44L }
            if (path != null) b to path else null
        }
        if (playable.isEmpty()) {
            _statusMessage.value = "Nessuna registrazione audio disponibile per le campane del set."
            return
        }
        stopAudioPlayback()
        audioPlaybackJob = viewModelScope.launch(Dispatchers.Main) {
            _isPlayingSetSequence.value = true
            try {
                if (overlapLayering) {
                    // Riproduzione polifonica sovrapposta: la campana precedente continua a risuonare
                    // mentre quella successiva entra dopo 1,8s (evidenzia battimenti binaurali e fusione armonica)
                    for ((index, pair) in playable.withIndex()) {
                        if (!_isPlayingSetSequence.value) break
                        val (bowl, path) = pair
                        _playingSetBowlId.value = bowl.id
                        _activePlayingWavPath.value = path

                        try {
                            secondaryMediaPlayer?.let { smp ->
                                if (smp.isPlaying) smp.stop()
                                smp.reset()
                                smp.release()
                            }
                        } catch (_: Exception) {
                        } finally {
                            secondaryMediaPlayer = null
                        }

                        // Sposta il player corrente sul canale secondario (coda risuonante)
                        secondaryMediaPlayer = mediaPlayer
                        mediaPlayer = null

                        var completed = false
                        val mp = MediaPlayer().apply {
                            setDataSource(path)
                            setOnCompletionListener { completed = true }
                            setOnErrorListener { _, _, _ -> completed = true; true }
                            prepare()
                            start()
                        }
                        mediaPlayer = mp

                        val stepDelayMs = if (index == playable.lastIndex) 5200L else 1850L
                        var waited = 0L
                        while (_isPlayingSetSequence.value && !completed && waited < stepDelayMs) {
                            delay(120L)
                            waited += 120L
                        }
                    }
                } else {
                    for ((bowl, path) in playable) {
                        if (!_isPlayingSetSequence.value) break
                        _playingSetBowlId.value = bowl.id
                        _activePlayingWavPath.value = path

                        releaseMediaPlayerOnly()
                        var completed = false
                        val mp = MediaPlayer().apply {
                            setDataSource(path)
                            setOnCompletionListener { completed = true }
                            setOnErrorListener { _, _, _ -> completed = true; true }
                            prepare()
                            start()
                        }
                        mediaPlayer = mp

                        val maxAuditionMs = 5500L
                        var waited = 0L
                        while (_isPlayingSetSequence.value && !completed && waited < maxAuditionMs) {
                            delay(150L)
                            waited += 150L
                        }
                        releaseMediaPlayerOnly()
                        if (_isPlayingSetSequence.value) {
                            delay(250L)
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusMessage.value = "Errore riproduzione sequenza set: " + e.message
            } finally {
                stopAudioPlayback()
            }
        }
    }

    fun stopAudioPlayback() {
        audioPlaybackJob?.cancel()
        audioPlaybackJob = null
        releaseMediaPlayerOnly()
        _activePlayingWavPath.value = null
        _isPlayingSetSequence.value = false
        _playingSetBowlId.value = null
    }

    private fun releaseMediaPlayerOnly() {
        try {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) {
                    mp.stop()
                }
                mp.reset()
                mp.release()
            }
        } catch (_: Exception) {
        } finally {
            mediaPlayer = null
        }
        try {
            secondaryMediaPlayer?.let { smp ->
                if (smp.isPlaying) {
                    smp.stop()
                }
                smp.reset()
                smp.release()
            }
        } catch (_: Exception) {
        } finally {
            secondaryMediaPlayer = null
        }
    }

    override fun onCleared() {
        stopAudioPlayback()
        super.onCleared()
    }

    fun clearMessage() {
        _statusMessage.value = null
    }
}
