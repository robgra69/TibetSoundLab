package com.tibetsound.lab

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tibetsound.lab.data.model.BowlEntity
import com.tibetsound.lab.data.model.BowlMeasurementProfile
import com.tibetsound.lab.data.model.BowlPhysicalSpecs
import com.tibetsound.lab.data.repository.BowlRepository
import com.tibetsound.lab.domain.harmonic.BowlCompatibilityReport
import com.tibetsound.lab.domain.harmonic.HarmonicEngine
import com.tibetsound.lab.domain.harmonic.HarmonicSetDesign
import com.tibetsound.lab.domain.scoring.QualityReport
import com.tibetsound.lab.domain.scoring.QualityScorer
import com.tibetsound.lab.dsp.AcousticAnalysisResult
import com.tibetsound.lab.dsp.AudioAnalyzerEngine
import com.tibetsound.lab.dsp.ExcitationMode
import com.tibetsound.lab.dsp.TuningReference
import com.tibetsound.lab.export.ExportManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class CombinedBowlEvaluation(
    val percussionAnalysis: AcousticAnalysisResult? = null,
    val percussionQuality: QualityReport? = null,
    val rimmingAnalysis: AcousticAnalysisResult? = null,
    val rimmingQuality: QualityReport? = null,
    val globalCombinedScore: Double = 0.0,
    val globalQualityTier: String = "In attesa",
    val synthesisJudgment: String = ""
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = BowlRepository(application)
    val analyzer = AudioAnalyzerEngine()
    private val scorer = QualityScorer()
    private val harmonicEngine = HarmonicEngine()
    private val exportManager = ExportManager(application)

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

    val combinedEvaluation: StateFlow<CombinedBowlEvaluation?> = combine(
        _percussionSessionResult,
        _rimmingSessionResult
    ) { perc, rim ->
        if (perc == null && rim == null) {
            null
        } else {
            buildCombinedEvaluation(perc, rim)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val catalogBowls: StateFlow<List<BowlEntity>> = repository.allBowlsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedBowlForReport = MutableStateFlow<BowlEntity?>(null)
    val selectedBowlForReport: StateFlow<BowlEntity?> = _selectedBowlForReport.asStateFlow()

    private val _pairComparison = MutableStateFlow<BowlCompatibilityReport?>(null)
    val pairComparison: StateFlow<BowlCompatibilityReport?> = _pairComparison.asStateFlow()

    private val _fullCompatibilityMatrix = MutableStateFlow<List<BowlCompatibilityReport>>(emptyList())
    val fullCompatibilityMatrix: StateFlow<List<BowlCompatibilityReport>> = _fullCompatibilityMatrix.asStateFlow()

    private val _designedSet = MutableStateFlow<HarmonicSetDesign?>(null)
    val designedSet: StateFlow<HarmonicSetDesign?> = _designedSet.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    init {
        analyzer.setOscilloscopeCycles(_oscilloscopeCycles.value)
        analyzer.setNoiseFloorDb(_noiseFloorDb.value)
        viewModelScope.launch {
            catalogBowls.collect { bowls ->
                if (bowls.size >= 2) {
                    _fullCompatibilityMatrix.value = harmonicEngine.computeFullMatrix(bowls)
                } else {
                    _fullCompatibilityMatrix.value = emptyList()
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
            _latestAnalysis.value = updated
            val report = scorer.evaluateQuality(updated)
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
                _statusMessage.value = "Rumore ambientale calibrato: ${String.format("%.1f", db)} dBFS"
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
                val quality = scorer.evaluateQuality(analysis)

                _latestAnalysis.value = analysis
                _latestQualityReport.value = quality

                if (modeToRecord == ExcitationMode.PERCUSSION) {
                    _percussionSessionResult.value = analysis to quality
                    _statusMessage.value = if (_rimmingSessionResult.value == null) {
                        "Percussione completata (${String.format("%.1f", analysis.fundamentalHz)} Hz). Ora puoi passare a B) Sfregamento."
                    } else {
                        "Profilo completo A + B aggiornato."
                    }
                } else {
                    _rimmingSessionResult.value = analysis to quality
                    _statusMessage.value = if (_percussionSessionResult.value == null) {
                        "Sfregamento completato (${String.format("%.1f", analysis.fundamentalHz)} Hz). Ora puoi eseguire A) Percussione."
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
            _statusMessage.value = "Arresto manuale richiesto, elaborazione FFT in corso..."
        }
    }

    fun saveBowlToCatalog(
        customName: String,
        diameterCm: Double,
        heightCm: Double,
        weightGrams: Double,
        wallThicknessMm: Double,
        alloyType: String,
        craftsmanship: String,
        intendedRole: String,
        notes: String,
        overwriteExistingId: String? = null
    ) {
        val perc = _percussionSessionResult.value
        val rim = _rimmingSessionResult.value
        val primary = perc ?: rim ?: return
        val combined = combinedEvaluation.value

        viewModelScope.launch {
            val id = overwriteExistingId ?: UUID.randomUUID().toString()
            val primaryAnalysis = primary.first
            val primaryQuality = primary.second

            val entity = BowlEntity(
                id = id,
                customName = customName.ifBlank { "Campana ${primaryAnalysis.noteName432}" },
                createdAtMillis = System.currentTimeMillis(),
                physicalSpecs = BowlPhysicalSpecs(
                    diameterCm = diameterCm,
                    heightCm = heightCm,
                    weightGrams = weightGrams,
                    wallThicknessMm = wallThicknessMm,
                    alloyType = alloyType,
                    craftsmanship = craftsmanship,
                    intendedRole = intendedRole,
                    notes = notes
                ),
                percussionProfile = perc?.let {
                    BowlMeasurementProfile(
                        wavFilePath = it.first.wavFilePath,
                        analysis = it.first,
                        quality = it.second
                    )
                },
                rimmingProfile = rim?.let {
                    BowlMeasurementProfile(
                        wavFilePath = it.first.wavFilePath,
                        analysis = it.first,
                        quality = it.second
                    )
                },
                primaryAnalysis = primaryAnalysis,
                primaryQuality = primaryQuality,
                globalCombinedScore = combined?.globalCombinedScore ?: primaryQuality.totalScore,
                globalQualityTier = combined?.globalQualityTier ?: primaryQuality.qualityTier,
                synthesisJudgment = combined?.synthesisJudgment ?: primaryQuality.expertVerdict
            )

            repository.saveOrUpdateBowl(entity)
            _selectedBowlForReport.value = entity
            _statusMessage.value = "Campana '${entity.customName}' salvata nel catalogo."
        }
    }

    fun deleteBowl(bowl: BowlEntity) {
        viewModelScope.launch {
            repository.deleteBowl(bowl)
            if (_selectedBowlForReport.value?.id == bowl.id) {
                _selectedBowlForReport.value = null
            }
            _statusMessage.value = "Campana '${bowl.customName}' rimossa dal catalogo."
        }
    }

    fun selectBowl(bowl: BowlEntity) {
        _selectedBowlForReport.value = bowl
        bowl.percussionProfile?.let {
            _percussionSessionResult.value = it.analysis to it.quality
        } ?: run { _percussionSessionResult.value = null }

        bowl.rimmingProfile?.let {
            _rimmingSessionResult.value = it.analysis to it.quality
        } ?: run { _rimmingSessionResult.value = null }

        _latestAnalysis.value = bowl.primaryAnalysis
        _latestQualityReport.value = bowl.primaryQuality
    }

    fun reanalyzeExistingBowl(bowl: BowlEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val updatedPerc = bowl.percussionProfile?.let { prof ->
                    val f = File(prof.wavFilePath)
                    if (f.exists()) {
                        val samples = readWavSamples(f)
                        val reAnal = analyzer.analyzeSignal(
                            signal = samples,
                            wavFilePath = prof.wavFilePath,
                            requestedMode = ExcitationMode.PERCUSSION,
                            preferredTuning = _preferredTuning.value
                        )
                        val reQual = scorer.evaluateQuality(reAnal)
                        BowlMeasurementProfile(prof.wavFilePath, reAnal, reQual)
                    } else prof
                }

                val updatedRim = bowl.rimmingProfile?.let { prof ->
                    val f = File(prof.wavFilePath)
                    if (f.exists()) {
                        val samples = readWavSamples(f)
                        val reAnal = analyzer.analyzeSignal(
                            signal = samples,
                            wavFilePath = prof.wavFilePath,
                            requestedMode = ExcitationMode.RIMMING,
                            preferredTuning = _preferredTuning.value
                        )
                        val reQual = scorer.evaluateQuality(reAnal)
                        BowlMeasurementProfile(prof.wavFilePath, reAnal, reQual)
                    } else prof
                }

                val mainProf = updatedPerc ?: updatedRim
                if (mainProf != null) {
                    val comb = buildCombinedEvaluation(
                        updatedPerc?.let { it.analysis to it.quality },
                        updatedRim?.let { it.analysis to it.quality }
                    )
                    val updatedBowl = bowl.copy(
                        percussionProfile = updatedPerc,
                        rimmingProfile = updatedRim,
                        primaryAnalysis = mainProf.analysis,
                        primaryQuality = mainProf.quality,
                        globalCombinedScore = comb.globalCombinedScore,
                        globalQualityTier = comb.globalQualityTier,
                        synthesisJudgment = comb.synthesisJudgment
                    )
                    repository.saveOrUpdateBowl(updatedBowl)
                    _selectedBowlForReport.value = updatedBowl
                }
            }
            _statusMessage.value = "Ricalcolo DSP completato per '${bowl.customName}'."
        }
    }

    fun compareTwoBowls(bowlA: BowlEntity, bowlB: BowlEntity) {
        _pairComparison.value = harmonicEngine.evaluatePairCompatibility(bowlA, bowlB)
    }

    fun generateHarmonicSet(targetSize: Int, intention: String) {
        val bowls = catalogBowls.value
        if (bowls.isEmpty()) {
            _statusMessage.value = "Aggiungi prima almeno una campana al catalogo."
            return
        }
        _designedSet.value = harmonicEngine.designOptimalHarmonicSet(bowls, targetSize, intention)
    }

    fun sharePdfCertificate(bowl: BowlEntity) {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) { exportManager.generateBowlPdfCertificate(bowl) }
            shareFile(file, "application/pdf", "Certificato Acustico - ${bowl.customName}")
        }
    }

    fun shareCsvCatalog() {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) { exportManager.exportCatalogCsv(catalogBowls.value) }
            shareFile(file, "text/csv", "Catalogo Campane Tibetane CSV")
        }
    }

    fun shareMatrixCsv() {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                exportManager.exportCompatibilityMatrixCsv(_fullCompatibilityMatrix.value)
            }
            shareFile(file, "text/csv", "Matrice Compatibilità Armonica CSV")
        }
    }

    fun shareHarmonicSetPdf() {
        val set = _designedSet.value ?: return
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) { exportManager.exportHarmonicSetPdf(set) }
            shareFile(file, "application/pdf", "Set Armonico Progettato PDF")
        }
    }

    fun shareDesignedSetJson() {
        val set = _designedSet.value ?: return
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) { exportManager.exportDesignedSetJson(set) }
            shareFile(file, "application/json", "Set Armonico JSON")
        }
    }

    fun shareZipBackup() {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) { exportManager.exportFullArchiveZip(catalogBowls.value) }
            shareFile(file, "application/zip", "Archivio Completo TibetSoundLab ZIP")
        }
    }

    fun importCatalogFromJsonUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val importedCount = withContext(Dispatchers.IO) {
                    val text = getApplication<Application>().contentResolver.openInputStream(uri)
                        ?.bufferedReader()?.use { it.readText() } ?: ""
                    repository.importFromJsonString(text)
                }
                _statusMessage.value = "Importate $importedCount campane nel catalogo."
            } catch (e: Exception) {
                _statusMessage.value = "Errore importazione: ${e.message}"
            }
        }
    }

    fun clearMessage() {
        _statusMessage.value = null
    }

    private fun buildCombinedEvaluation(
        perc: Pair<AcousticAnalysisResult, QualityReport>?,
        rim: Pair<AcousticAnalysisResult, QualityReport>?
    ): CombinedBowlEvaluation {
        val pScore = perc?.second?.totalScore
        val rScore = rim?.second?.totalScore

        val globalScore = when {
            pScore != null && rScore != null -> (pScore * 0.58 + rScore * 0.42)
            pScore != null -> pScore
            rScore != null -> rScore
            else -> 0.0
        }

        val tier = when {
            globalScore >= 88.0 -> "Eccellenza Terapeutica / Maestro"
            globalScore >= 76.0 -> "Alta Qualità Professionale"
            globalScore >= 62.0 -> "Buona Qualità Armonica"
            else -> "Standard / Uso Base"
        }

        val judgment = when {
            perc != null && rim != null -> {
                "Profilo completo A+B verificato. Percussione: ${String.format("%.1f", pScore)}/100 " +
                    "(RT60 ${String.format("%.1f", perc.first.sustainRt60Sec)}s); " +
                    "Sfregamento: ${String.format("%.1f", rScore)}/100 " +
                    "(HNR ${String.format("%.1f", rim.first.harmonicToNoiseRatioDb)} dB)."
            }
            perc != null -> {
                "Analisi A (Percussione) completata: ${String.format("%.1f", pScore)}/100. " +
                    "Esegui anche il test B (Sfregamento) per la valutazione globale."
            }
            rim != null -> {
                "Analisi B (Sfregamento) completata: ${String.format("%.1f", rScore)}/100. " +
                    "Esegui anche il test A (Percussione) per misurare il decadimento naturale."
            }
            else -> ""
        }

        return CombinedBowlEvaluation(
            percussionAnalysis = perc?.first,
            percussionQuality = perc?.second,
            rimmingAnalysis = rim?.first,
            rimmingQuality = rim?.second,
            globalCombinedScore = globalScore,
            globalQualityTier = tier,
            synthesisJudgment = judgment
        )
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
