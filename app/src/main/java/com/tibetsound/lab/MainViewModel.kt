package com.tibetsound.lab

import android.app.Application
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tibetsound.lab.data.local.BowlAgeCategory
import com.tibetsound.lab.data.local.BowlTypology
import com.tibetsound.lab.data.local.BowlUsageCategory
import com.tibetsound.lab.data.local.SingingBowlEntity
import com.tibetsound.lab.domain.comparator.CompatibilityMatrixReport
import com.tibetsound.lab.domain.comparator.HarmonicComparator
import com.tibetsound.lab.domain.comparator.HarmonicSetDesignResult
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val dao = (application as TibetSoundApp).database.bowlDao()
    val analyzer = AudioAnalyzerEngine()

    val catalogBowls: StateFlow<List<SingingBowlEntity>> = dao.observeAllBowls()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val fullCompatibilityMatrix: StateFlow<CompatibilityMatrixReport?> = catalogBowls
        .map { list -> if (list.size >= 2) HarmonicComparator.buildCompatibilityMatrix(list) else null }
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

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage

    private var activeRecordingJob: Job? = null
    private var autoStopWatchJob: Job? = null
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
        if (!_isRecording.value) {
            _testDurationSec.value = strictness.recommendedDurationSec
            if (strictness == EvaluationStrictness.MASTER) {
                _manualDurationEnabled.value = true
                _autoStopOnMinThreshold.value = true
            } else {
                _manualDurationEnabled.value = false
                _autoStopOnMinThreshold.value = false
            }
        }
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
            it to QualityScorer.evaluate(
                acoustic = it,
                diameterMm = diam,
                weightGrams = weight,
                craftsmanship = craft,
                alloy = alloy,
                heightMm = height,
                rimThicknessMm = rim,
                strictness = strictness,
                sessionDurationSec = sessionSec
            )
        }
        val newR = rAc?.let {
            it to QualityScorer.evaluate(
                acoustic = it,
                diameterMm = diam,
                weightGrams = weight,
                craftsmanship = craft,
                alloy = alloy,
                heightMm = height,
                rimThicknessMm = rim,
                strictness = strictness,
                sessionDurationSec = sessionSec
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
                    sessionDurationSec = sessionSec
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
            val duration = if (isManual) 3600 else _testDurationSec.value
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
            } catch (e: Exception) {
                _statusMessage.value = "Acquisizione interrotta: " + e.message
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
        photoPaths: List<String>? = null
    ) {
        val perc = _percussionSessionResult.value?.first
        val rim = _rimmingSessionResult.value?.first
        val primary = perc ?: rim ?: _latestAnalysis.value
        if (primary == null) {
            _statusMessage.value = "Nessuna analisi acustica disponibile da archiviare."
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
                    sessionDurationSec = sessionSec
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
                        sessionDurationSec = sessionSec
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
                        sessionDurationSec = sessionSec
                    )
                }
                if (perc != null && pRep != null) _percussionSessionResult.value = perc to pRep
                if (rim != null && rRep != null) _rimmingSessionResult.value = rim to rRep
                updateCombinedEvaluationIfReady()

                val finalScore = _combinedEvaluation.value?.combinedScore ?: report.totalScore
                val code = existingBowl?.catalogCode ?: String.format(Locale.US, "TSL-2026-%03d", allBowls.size + 1)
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
                    percussionWavPath = resolvedPercAc?.wavFilePath ?: existingBowl
