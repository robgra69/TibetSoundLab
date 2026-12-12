package com.tibetsound.lab

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tibetsound.lab.data.local.AppDatabase
import com.tibetsound.lab.data.local.BowlAgeCategory
import com.tibetsound.lab.data.local.BowlTypology
import com.tibetsound.lab.data.local.BowlUsageCategory
import com.tibetsound.lab.data.local.SingingBowlEntity
import com.tibetsound.lab.domain.comparator.CompatibilityMatrixReport
import com.tibetsound.lab.domain.comparator.HarmonicComparatorEngine
import com.tibetsound.lab.domain.comparator.HarmonicSetDesignResult
import com.tibetsound.lab.domain.comparator.PairCompatibilityResult
import com.tibetsound.lab.domain.export.ReportAndArchiveExporter
import com.tibetsound.lab.domain.scoring.AlloyType
import com.tibetsound.lab.domain.scoring.CombinedModeEvaluation
import com.tibetsound.lab.domain.scoring.CraftsmanshipType
import com.tibetsound.lab.domain.scoring.QualityReport
import com.tibetsound.lab.domain.scoring.QualityScoringEngine
import com.tibetsound.lab.dsp.AcousticAnalysisResult
import com.tibetsound.lab.dsp.AudioAnalyzerEngine
import com.tibetsound.lab.dsp.ExcitationMode
import com.tibetsound.lab.dsp.TuningReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getDatabase(application)
    private val dao = database.singingBowlDao()
    val analyzer = AudioAnalyzerEngine()
    private val scoringEngine = QualityScoringEngine()
    private val comparatorEngine = HarmonicComparatorEngine()
    private val exporter = ReportAndArchiveExporter(application)

    private val _selectedExcitationMode = MutableStateFlow(ExcitationMode.PERCUSSION)
    val selectedExcitationMode: StateFlow<ExcitationMode> = _selectedExcitationMode.asStateFlow()

    private val _preferredTuning = MutableStateFlow(TuningReference.HZ_432)
    val preferredTuning: StateFlow<TuningReference> = _preferredTuning.asStateFlow()

    private val _testDurationSec = MutableStateFlow(15)
    val testDurationSec: StateFlow<Int> = _testDurationSec.asStateFlow()

    private val _oscilloscopeCycles = MutableStateFlow(3)
    val oscilloscopeCycles: StateFlow<Int> = _oscilloscopeCycles.asStateFlow()

    private val _keepScreenOn = MutableStateFlow(true)
    val keepScreenOn: StateFlow<Boolean> = _keepScreenOn.asStateFlow()

    private val _noiseFloorDb = MutableStateFlow(-68.0)
    val noiseFloorDb: StateFlow<Double> = _noiseFloorDb.asStateFlow()

    private val _isCalibrating = MutableStateFlow(false)
    val isCalibrating: StateFlow<Boolean> = _isCalibrating.asStateFlow()

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _percussionSessionResult = MutableStateFlow<Pair<AcousticAnalysisResult, QualityReport>?>(null)
    val percussionSessionResult: StateFlow<Pair<AcousticAnalysisResult, QualityReport>?> = _percussionSessionResult.asStateFlow()

    private val _rimmingSessionResult = MutableStateFlow<Pair<AcousticAnalysisResult, QualityReport>?>(null)
    val rimmingSessionResult: StateFlow<Pair<AcousticAnalysisResult, QualityReport>?> = _rimmingSessionResult.asStateFlow()

    private val _latestAnalysis = MutableStateFlow<AcousticAnalysisResult?>(null)
    val latestAnalysis: StateFlow<AcousticAnalysisResult?> = _latestAnalysis.asStateFlow()

    private val _latestQualityReport = MutableStateFlow<QualityReport?>(null)
    val latestQualityReport: StateFlow<QualityReport?> = _latestQualityReport.asStateFlow()

    val combinedEvaluation: StateFlow<CombinedModeEvaluation?> = combine(
        _percussionSessionResult,
        _rimmingSessionResult
    ) { perc, rim ->
        if (perc == null && rim == null) {
            null
        } else {
            scoringEngine.evaluateCombinedModes(perc?.first, rim?.first)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val catalogBowls: StateFlow<List<SingingBowlEntity>> = dao.getAllBowls()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedBowlForReport = MutableStateFlow<SingingBowlEntity?>(null)
    val selectedBowlForReport: StateFlow<SingingBowlEntity?> = _selectedBowlForReport.asStateFlow()

    private val _pairComparison = MutableStateFlow<PairCompatibilityResult?>(null)
    val pairComparison: StateFlow<PairCompatibilityResult?> = _pairComparison.asStateFlow()

    private val _fullCompatibilityMatrix = MutableStateFlow<CompatibilityMatrixReport?>(null)
    val fullCompatibilityMatrix: StateFlow<CompatibilityMatrixReport?> = _fullCompatibilityMatrix.asStateFlow()

    private val _designedSet = MutableStateFlow<HarmonicSetDesignResult?>(null)
    val designedSet: StateFlow<HarmonicSetDesignResult?> = _designedSet.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    init {
        analyzer.setOscilloscopeCycles(_oscilloscopeCycles.value)
        analyzer.setNoiseFloorDb(_noiseFloorDb.value)
        viewModelScope.launch {
            catalogBowls.collect { bowls ->
                _fullCompatibilityMatrix.value = if (bowls.size >= 2) {
                    comparatorEngine.generateCompatibilityMatrix(bowls)
                } else {
                    null
                }
            }
        }
    }

    fun setExcitationMode(mode: ExcitationMode) {
        _selectedExcitationMode.value = mode
        when (mode) {
            ExcitationMode.PERCUSSION -> _percussionSessionResult.value?.let {
                _latestAnalysis.value = it.first
                _latestQualityReport.value = it.second
            }
            ExcitationMode.RIMMING -> _rimmingSessionResult.value?.let {
                _latestAnalysis.value = it.first
                _latestQualityReport.value = it.second
            }
        }
    }

    fun setPreferredTuning(tuning: TuningReference) {
        _preferredTuning.value = tuning
        _latestAnalysis.value?.let { current ->
            val updated = current.copy(preferredReference = tuning)
            val report = scoringEngine.evaluateBowl(updated)
            _latestAnalysis.value = updated
            _latestQualityReport.value = report
            if (updated.detectedExcitationMode == ExcitationMode.PERCUSSION) {
                _percussionSessionResult.value = updated to report
            } else {
                _rimmingSessionResult.value = updated to report
            }
        }
    }

    fun setTestDurationSec(sec: Int) {
        _testDurationSec.value = sec
    }

    fun setOscilloscopeCycles(cycles: Int) {
        val clamped = cycles.coerceIn(1, 12)
        _oscilloscopeCycles.value = clamped
        analyzer.setOscilloscopeCycles(clamped)
    }

    fun setKeepScreenOn(keep: Boolean) {
        _keepScreenOn.value = keep
    }

    fun resetSessionMeasurements() {
        _percussionSessionResult.value = null
        _rimmingSessionResult.value = null
        _latestAnalysis.value = null
        _latestQualityReport.value = null
        _statusMessage.value = "Sessione azzerata: pronto per una nuova campana."
    }

    fun calibrateEnvironment() {
        if (_isCalibrating.value || _isRecording.value) return
        viewModelScope.launch {
            _isCalibrating.value = true
            try {
                val db = analyzer.calibrateNoiseFloor(2000L)
                _noiseFloorDb.value = db
                analyzer.setNoiseFloorDb(db)
                _statusMessage.value = "Rumore ambientale calibrato: ${String.format(Locale.US, "%.1f", db)} dBFS"
            } catch (e: Exception) {
                _statusMessage.value = "Errore calibrazione: ${e.message}"
            } finally {
                _isCalibrating.value = false
            }
        }
    }

    fun startRecordingAnalysis() {
        if (_isRecording.value || _isCalibrating.value) return
        viewModelScope.launch {
            _isRecording.value = true
            analyzer.resetManualStopFlag()
            val modeToRecord = _selectedExcitationMode.value
            val tuningToUse = _preferredTuning.value
            try {
                val audioDir = File(getApplication<Application>().filesDir, "recordings").apply { mkdirs() }
                val wavFile = File(audioDir, "bowl_${modeToRecord.name.lowercase()}_${System.currentTimeMillis()}.wav")

                val analysis = analyzer.recordAndAnalyze(
                    outputWavFile = wavFile,
                    durationSec = _testDurationSec.value,
                    requestedMode = modeToRecord,
                    preferredTuning = tuningToUse
                )
                val report = scoringEngine.evaluateBowl(analysis)

                _latestAnalysis.value = analysis
                _latestQualityReport.value = report

                if (modeToRecord == ExcitationMode.PERCUSSION) {
                    _percussionSessionResult.value = analysis to report
                    _statusMessage.value = if (_rimmingSessionResult.value == null) {
                        "Percussione completata (${String.format(Locale.US, "%.1f", analysis.fundamentalHz)} Hz). Ora puoi testare B) Sfregamento."
                    } else {
                        "Profilo completo A + B aggiornato."
                    }
                } else {
                    _rimmingSessionResult.value = analysis to report
                    _statusMessage.value = if (_percussionSessionResult.value == null) {
                        "Sfregamento completato (${String.format(Locale.US, "%.1f", analysis.fundamentalHz)} Hz). Ora puoi testare A) Percussione."
                    } else {
                        "Profilo completo A + B aggiornato."
                    }
                }
            } catch (e: Exception) {
                _statusMessage.value = "Errore registrazione: ${e.message}"
            } finally {
                _isRecording.value = false
            }
        }
    }

    fun stopRecordingEarly() {
        if (_isRecording.value) {
            analyzer.requestManualStop()
            _statusMessage.value = "Arresto manuale richiesto, elaborazione spettro in corso..."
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
        notes: String
    ) {
        val perc = _percussionSessionResult.value
        val rim = _rimmingSessionResult.value
        val primary = perc ?: rim ?: return
        val combined = combinedEvaluation.value

        viewModelScope.launch {
            val count = catalogBowls.value.size + 1
            val code = String.format(Locale.US, "TSL-%03d", count)
            val entity = SingingBowlEntity(
                catalogCode = code,
                name = name.ifBlank { "${typology.label} ${primary.first.noteName432}" },
                createdAtTimestamp = System.currentTimeMillis(),
                diameterMm = diameterMm,
                heightMm = heightMm,
                weightGrams = weightGrams,
                rimThicknessMm = rimThicknessMm,
                bowlTypology = typology,
                ageCategory = ageCategory,
                alloyType = alloy,
                craftsmanshipType = craftsmanship,
                originRegion = origin,
                estimatedEra = era,
                purchasePriceEur = purchasePrice,
                estimatedValueEur = estimatedValue,
                usageCategory = category,
                conditionNotes = notes,
                photoPaths = emptyList(),
                percussionWavPath = perc?.first?.wavFilePath,
                rimmingWavPath = rim?.first?.wavFilePath,
                percussionAnalysis = perc?.first,
                rimmingAnalysis = rim?.first,
                qualityReport = primary.second,
                totalQualityScore = combined?.combinedTotalScore ?: primary.second.totalScore
            )
            dao.upsertBowl(entity)
            _selectedBowlForReport.value = entity
            _statusMessage.value = "Campana '${entity.name}' catalogata ($code)."
        }
    }

    fun selectBowl(bowl: SingingBowlEntity) {
        _selectedBowlForReport.value = bowl
        val pAnal = bowl.percussionAnalysis
        val rAnal = bowl.rimmingAnalysis

        _percussionSessionResult.value = pAnal?.let { it to scoringEngine.evaluateBowl(it) }
        _rimmingSessionResult.value = rAnal?.let { it to scoringEngine.evaluateBowl(it) }

        val activeAnal = pAnal ?: rAnal
        if (activeAnal != null) {
            _latestAnalysis.value = activeAnal
            _latestQualityReport.value = bowl.qualityReport
        }
    }

    fun reanalyzeExistingBowl(bowl: SingingBowlEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val newPerc = bowl.percussionAnalysis?.let { old ->
                    val path = bowl.percussionWavPath ?: old.wavFilePath
                    val f = File(path)
                    if (f.exists()) {
                        analyzer.analyzeSignal(
                            signal = readWavSamples(f),
                            wavFilePath = path,
                            requestedMode = ExcitationMode.PERCUSSION,
                            preferredTuning = _preferredTuning.value
                        )
                    } else old
                }

                val newRim = bowl.rimmingAnalysis?.let { old ->
                    val path = bowl.rimmingWavPath ?: old.wavFilePath
                    val f = File(path)
                    if (f.exists()) {
                        analyzer.analyzeSignal(
                            signal = readWavSamples(f),
                            wavFilePath = path,
                            requestedMode = ExcitationMode.RIMMING,
                            preferredTuning = _preferredTuning.value
                        )
                    } else old
                }

                val mainAnal = newPerc ?: newRim
                if (mainAnal != null) {
                    val newReport = scoringEngine.evaluateBowl(mainAnal)
                    val newComb = scoringEngine.evaluateCombinedModes(newPerc, newRim)
                    val updated = bowl.copy(
                        percussionAnalysis = newPerc,
                        rimmingAnalysis = newRim,
                        qualityReport = newReport,
                        totalQualityScore = newComb.combinedTotalScore
                    )
                    dao.upsertBowl(updated)
                    _selectedBowlForReport.value = updated
                }
            }
            _statusMessage.value = "Rianalisi DSP completata per '${bowl.name}'."
        }
    }

    fun compareTwoBowls(bowlA: SingingBowlEntity, bowlB: SingingBowlEntity) {
        _pairComparison.value = comparatorEngine.comparePair(bowlA, bowlB)
    }

    fun generateHarmonicSet(targetCount: Int, tuningPreference: TuningReference?) {
        val bowls = catalogBowls.value
        if (bowls.size < 3) {
            _statusMessage.value = "Servono almeno 3 campane in catalogo."
            return
        }
        _designedSet.value = comparatorEngine.designOptimalHarmonicSet(bowls, targetCount, tuningPreference)
    }

    fun sharePdfCertificate(bowl: SingingBowlEntity) {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) { exporter.exportSingleBowlPdf(bowl) }
            shareFile(file, "application/pdf", "Certificato Acustico - ${bowl.name}")
        }
    }

    fun shareCsvCatalog() {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) { exporter.exportCatalogCsv(catalogBowls.value) }
            shareFile(file, "text/csv", "Catalogo TibetSoundLab CSV")
        }
    }

    fun shareZipBackup() {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) { exporter.exportFullBackupZip(catalogBowls.value) }
            shareFile(file, "application/zip", "Backup Completo TibetSoundLab ZIP")
        }
    }

    fun shareMatrixCsv(matrix: CompatibilityMatrixReport) {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) { exporter.exportCompatibilityMatrixCsv(matrix) }
            shareFile(file, "text/csv", "Matrice Compatibilità CSV")
        }
    }

    fun shareDesignedSetJson(set: HarmonicSetDesignResult) {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) { exporter.exportHarmonicSetJson(set) }
            shareFile(file, "application/json", "Set Armonico JSON")
        }
    }

    fun shareHarmonicSetPdf(set: HarmonicSetDesignResult) {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) { exporter.exportHarmonicSetPdf(set) }
            shareFile(file, "application/pdf", "Set Armonico PDF")
        }
    }

    fun importCatalogFromJsonUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val importedCount = withContext(Dispatchers.IO) {
                    val json = getApplication<Application>().contentResolver.openInputStream(uri)
                        ?.bufferedReader()?.use { it.readText() } ?: ""
                    val bowls = exporter.importBowlsFromJson(json)
                    bowls.forEach { dao.upsertBowl(it) }
                    bowls.size
                }
                _statusMessage.value = "Importate $importedCount campane nel catalogo."
            } catch (e: Exception) {
                _statusMessage.value = "Errore importazione JSON: ${e.message}"
            }
        }
    }

    fun clearMessage() {
        _statusMessage.value = null
    }

    private fun readWavSamples(file: File): FloatArray {
        val bytes = file.readBytes()
        if (bytes.size <= 44) return FloatArray(0)
        val numSamples = (bytes.size - 44) / 2
        val out = FloatArray(numSamples)
        var offset = 44
        for (i in 0 until numSamples) {
            val lo = bytes[offset].toInt() and 0xFF
            val hi = bytes[offset + 1].toInt()
            val sample = (hi shl 8) or lo
            out[i] = sample / 32768f
            offset += 2
        }
        return out
    }

    private fun shareFile(file: File, mimeType: String, title: String) {
        val ctx = getApplication<Application>()
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(chooser)
    }
}
