package com.tibetsound.lab

import android.app.Application
import android.content.Context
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
import com.tibetsound.lab.export.CsvJsonExporter
import com.tibetsound.lab.export.PdfCertificateGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("tibetsound_lab_prefs", Context.MODE_PRIVATE)
    private val dao = (application as TibetSoundApp).database.bowlDao()
    val analyzer = AudioAnalyzerEngine()

    val catalogBowls: StateFlow<List<SingingBowlEntity>> = dao.observeAllBowls()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val fullCompatibilityMatrix: StateFlow<CompatibilityMatrixReport?> = catalogBowls
        .map { list -> if (list.size >= 2) HarmonicComparator.buildCompatibilityMatrix(list) else null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _selectedExcitationMode = MutableStateFlow(ExcitationMode.PERCUSSION)
    val selectedExcitationMode: StateFlow<ExcitationMode> = _selectedExcitationMode

    private val _preferredTuning = MutableStateFlow(
        if (prefs.getString("preferred_tuning", TuningReference.HZ_432.name) == TuningReference.HZ_440.name)
            TuningReference.HZ_440 else TuningReference.HZ_432
    )
    val preferredTuning: StateFlow<TuningReference> = _preferredTuning

    // 0 = Manuale (avvio/arresto tramite pulsante microfono); altrimenti 15, 30, 45, 60 secondi
    private val _testDurationSec = MutableStateFlow(prefs.getInt("test_duration_sec", 30))
    val testDurationSec: StateFlow<Int> = _testDurationSec

    private val _evaluationStrictness = MutableStateFlow(
        runCatching {
            EvaluationStrictness.valueOf(
                prefs.getString("evaluation_strictness", EvaluationStrictness.PROFESSIONAL.name)
                    ?: EvaluationStrictness.PROFESSIONAL.name
            )
        }.getOrDefault(EvaluationStrictness.PROFESSIONAL)
    )
    val evaluationStrictness: StateFlow<EvaluationStrictness> = _evaluationStrictness

    private val _oscilloscopeCycles = MutableStateFlow(3)
    val oscilloscopeCycles: StateFlow<Int> = _oscilloscopeCycles

    private val _keepScreenOn = MutableStateFlow(true)
    val keepScreenOn: StateFlow<Boolean> = _keepScreenOn

    private val _noiseFloorDb = MutableStateFlow(prefs.getFloat("noise_floor_db", -68.0f).toDouble())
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

    private val _pairComparison = MutableStateFlow<PairCompatibilityResult?>(null)
    val pairComparison: StateFlow<PairCompatibilityResult?> = _pairComparison

    private val _designedSet = MutableStateFlow<HarmonicSetDesignResult?>(null)
    val designedSet: StateFlow<HarmonicSetDesignResult?> = _designedSet

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage

    private var activeRecordingJob: Job? = null

    init {
        analyzer.setNoiseFloorDb(_noiseFloorDb.value)
    }

    fun setExcitationMode(mode: ExcitationMode) {
        _selectedExcitationMode.value = mode
    }

    fun setPreferredTuning(ref: TuningReference) {
        _preferredTuning.value = ref
        prefs.edit().putString("preferred_tuning", ref.name).apply()
    }

    fun setTestDurationSec(sec: Int) {
        // Se si clicca nuovamente sulla durata già selezionata, passa a 0 (Manuale) e memorizza
        val nextValue = if (_testDurationSec.value == sec && sec > 0) 0 else sec.coerceIn(0, 120)
        _testDurationSec.value = nextValue
        prefs.edit().putInt("test_duration_sec", nextValue).apply()
    }

    fun setEvaluationStrictness(strictness: EvaluationStrictness) {
        _evaluationStrictness.value = strictness
        prefs.edit().putString("evaluation_strictness", strictness.name).apply()

        // Ricalcola immediatamente i report in memoria con la nuova severità
        val bowl = _selectedBowlForReport.value
        val dMm = bowl?.diameterMm ?: 210.0
        val wGr = bowl?.weightGrams ?: 1100.0
        val craft = bowl?.craftsmanshipType ?: CraftsmanshipType.HAND_HAMMERED
        val alloy = bowl?.alloyType ?: AlloyType.SEVEN_METALS_BRONZE
        val hMm = bowl?.heightMm ?: (dMm * 0.45)
        val rMm = bowl?.rimThicknessMm ?: 3.5

        _percussionSessionResult.value?.first?.let { pAc ->
            val pRep = QualityScorer.evaluate(pAc, dMm, wGr, craft, alloy, hMm, rMm, strictness)
            _percussionSessionResult.value = pAc to pRep
        }
        _rimmingSessionResult.value?.first?.let { rAc ->
            val rRep = QualityScorer.evaluate(rAc, dMm, wGr, craft, alloy, hMm, rMm, strictness)
            _rimmingSessionResult.value = rAc to rRep
        }
        _latestAnalysis.value?.let { ac ->
            _latestQualityReport.value = QualityScorer.evaluate(ac, dMm, wGr, craft, alloy, hMm, rMm, strictness)
        }
        updateCombinedEvaluationIfReady()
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
    }

    fun calibrateEnvironment() {
        viewModelScope.launch {
            _isCalibrating.value = true
            try {
                val measured = analyzer.calibrateNoiseFloor(2000L)
                _noiseFloorDb.value = measured
                analyzer.setNoiseFloorDb(measured)
                prefs.edit().putFloat("noise_floor_db", measured.toFloat()).apply()
                _statusMessage.value = "Rumore ambientale calibrato: ${String.format("%.1f", measured)} dBFS"
            } finally {
                _isCalibrating.value = false
            }
        }
    }

    fun startRecordingAnalysis(onCompleted: () -> Unit = {}) {
        activeRecordingJob?.cancel()
        analyzer.resetManualStopFlag()

        activeRecordingJob = viewModelScope.launch {
            _isRecording.value = true
            val mode = _selectedExcitationMode.value
            val tuning = _preferredTuning.value
            val duration = _testDurationSec.value
            val strictness = _evaluationStrictness.value

            try {
                val audioDir = File(getApplication<Application>().filesDir, "audio").apply { mkdirs() }
                val wavFile = File(audioDir, "bowl_${mode.name.lowercase()}_${System.currentTimeMillis()}.wav")

                val result = analyzer.recordAndAnalyze(
                    outputWavFile = wavFile,
                    durationSec = duration,
                    requestedMode = mode,
                    preferredTuning = tuning
                )
                val report = QualityScorer.evaluate(
                    acoustic = result,
                    diameterMm = 210.0,
                    weightGrams = 1100.0,
                    craftsmanship = CraftsmanshipType.HAND_HAMMERED,
                    alloy = AlloyType.SEVEN_METALS_BRONZE,
                    strictness = strictness
                )

                _latestAnalysis.value = result
                _latestQualityReport.value = report

                if (mode == ExcitationMode.PERCUSSION) {
                    _percussionSessionResult.value = result to report
                } else {
                    _rimmingSessionResult.value = result to report
                }

                updateCombinedEvaluationIfReady()
                val actualSecStr = String.format("%.1f", result.durationSec)
                _statusMessage.value = "Rilevazione ${mode.label} completata (${actualSecStr}s). Microfono spento."
                onCompleted()
            } catch (e: Exception) {
                _statusMessage.value = "Acquisizione interrotta: ${e.message}"
            } finally {
                _isRecording.value = false
            }
        }
    }

    fun stopRecordingEarly() {
        // Segnala all'engine di fermare la cattura e analizzare immediatamente l'audio acquisito finora
        analyzer.requestManualStop()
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
        notes: String
    ) {
        val perc = _percussionSessionResult.value?.first
        val rim = _rimmingSessionResult.value?.first
        val primary = perc ?: rim ?: _latestAnalysis.value ?: return
        val strictness = _evaluationStrictness.value

        viewModelScope.launch(Dispatchers.IO) {
            val report = QualityScorer.evaluate(
                acoustic = primary,
                diameterMm = diameterMm,
                weightGrams = weightGrams,
                craftsmanship = craftsmanship,
                alloy = alloy,
                heightMm = heightMm,
                rimThicknessMm = rimThicknessMm,
                strictness = strictness
            )
            _latestQualityReport.value = report

            val finalScore = _combinedEvaluation.value?.combinedScore ?: report.totalScore
            val count = dao.getAllBowlsSnapshot().size + 1
            val code = "TSL-2026-%03d".format(count)
            val resolvedEra = if (era.isBlank()) {
                if (ageCategory == BowlAgeCategory.ANTICA) "Antica / Tradizionale" else "Nuova / Contemporanea"
            } else era

            val entity = SingingBowlEntity(
                catalogCode = code,
                name = name.ifBlank { "${typology.label} $code" },
                createdAtTimestamp = System.currentTimeMillis(),
                diameterMm = diameterMm,
                heightMm = heightMm,
                weightGrams = weightGrams,
                rimThicknessMm = rimThicknessMm,
                bowlTypology = typology,
                ageCategory = ageCategory,
                alloyType = alloy,
                craftsmanshipType = craftsmanship,
                originRegion = origin.ifBlank { "Nepal / Himalaya" },
                estimatedEra = resolvedEra,
                purchasePriceEur = purchasePrice,
                estimatedValueEur = estimatedValue,
                conditionNotes = notes,
                usageCategory = category,
                photoPaths = emptyList(),
                percussionWavPath = perc?.wavFilePath ?: if (primary.detectedExcitationMode == ExcitationMode.PERCUSSION) primary.wavFilePath else null,
                rimmingWavPath = rim?.wavFilePath ?: if (primary.detectedExcitationMode == ExcitationMode.RIMMING) primary.wavFilePath else null,
                percussionAnalysis = perc ?: if (primary.detectedExcitationMode == ExcitationMode.PERCUSSION) primary else null,
                rimmingAnalysis = rim ?: if (primary.detectedExcitationMode == ExcitationMode.RIMMING) primary else null,
                qualityReport = report,
                totalQualityScore = finalScore
            )
            val id = dao.insertOrUpdate(entity)
            _selectedBowlForReport.value = entity.copy(id = id)
            _statusMessage.value = "Campana ${typology.label} (${ageCategory.label}) salvata ($code)"
        }
    }

    fun reanalyzeExistingBowl(bowl: SingingBowlEntity) {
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
                        } else null
                    } ?: bowl.percussionAnalysis

                val newRimming = bowl.rimmingWavPath
                    ?.let { File(it) }
                    ?.takeIf { it.exists() }
                    ?.let { file ->
                        val signal = readWavAsFloatArray(file)
                        if (signal.isNotEmpty()) {
                            analyzer.analyzeSignal(signal, file.absolutePath, ExcitationMode.RIMMING, tuning)
                        } else null
                    } ?: bowl.rimmingAnalysis

                val primaryAnalysis = newPercussion ?: newRimming ?: return@launch

                val updatedReport = QualityScorer.evaluate(
                    acoustic = primaryAnalysis,
                    diameterMm = bowl.diameterMm,
                    weightGrams = bowl.weightGrams,
                    craftsmanship = bowl.craftsmanshipType,
                    alloy = bowl.alloyType,
                    heightMm = bowl.heightMm,
                    rimThicknessMm = bowl.rimThicknessMm,
                    strictness = strictness
                )

                val pRep = newPercussion?.let {
                    QualityScorer.evaluate(it, bowl.diameterMm, bowl.weightGrams, bowl.craftsmanshipType, bowl.alloyType, bowl.heightMm, bowl.rimThicknessMm, strictness)
                }
                val rRep = newRimming?.let {
                    QualityScorer.evaluate(it, bowl.diameterMm, bowl.weightGrams, bowl.craftsmanshipType, bowl.alloyType, bowl.heightMm, bowl.rimThicknessMm, strictness)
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
                _statusMessage.value = "Rianalisi DSP 64K completata per ${bowl.name}"
            } catch (e: Exception) {
                _statusMessage.value = "Errore rianalisi: ${e.message}"
            }
        }
    }

    fun importCatalogFromJsonUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val content = getApplication<Application>().contentResolver
                    .openInputStream(uri)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }

                if (content.isNullOrBlank()) {
                    _statusMessage.value = "File JSON vuoto o non leggibile."
                    return@launch
                }

                val importedBowls = CsvJsonExporter.parseCatalogBackupJson(content)
                if (importedBowls.isEmpty()) {
                    _statusMessage.value = "Nessuna campana trovata nel backup selezionato."
                    return@launch
                }

                val existingMap = dao.getAllBowlsSnapshot().associateBy { it.catalogCode }
                var restoredCount = 0

                for (item in importedBowls) {
                    val existing = existingMap[item.catalogCode]
                    val sanitized = item.copy(
                        id = existing?.id ?: 0L,
                        photoPaths = item.photoPaths.filter { File(it).exists() },
                        percussionWavPath = item.percussionWavPath?.takeIf { File(it).exists() },
                        rimmingWavPath = item.rimmingWavPath?.takeIf { File(it).exists() }
                    )
                    dao.insertOrUpdate(sanitized)
                    restoredCount++
                }
                _statusMessage.value = "Importate $restoredCount campane dal backup JSON."
            } catch (e: Exception) {
                _statusMessage.value = "Errore importazione JSON: ${e.message}"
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
        val strictness = _evaluationStrictness.value
        val pAc = bowl.percussionAnalysis
        val rAc = bowl.rimmingAnalysis
        _percussionSessionResult.value = pAc?.let {
            it to QualityScorer.evaluate(it, bowl.diameterMm, bowl.weightGrams, bowl.craftsmanshipType, bowl.alloyType, bowl.heightMm, bowl.rimThicknessMm, strictness)
        }
        _rimmingSessionResult.value = rAc?.let {
            it to QualityScorer.evaluate(it, bowl.diameterMm, bowl.weightGrams, bowl.craftsmanshipType, bowl.alloyType, bowl.heightMm, bowl.rimThicknessMm, strictness)
        }
        if (_percussionSessionResult.value != null && _rimmingSessionResult.value != null) {
            updateCombinedEvaluationIfReady()
        } else {
            _combinedEvaluation.value = null
        }
        _latestAnalysis.value = pAc ?: rAc
        _latestQualityReport.value = (pAc ?: rAc)?.let {
            QualityScorer.evaluate(it, bowl.diameterMm, bowl.weightGrams, bowl.craftsmanshipType, bowl.alloyType, bowl.heightMm, bowl.rimThicknessMm, strictness)
        } ?: bowl.qualityReport
    }

    fun compareTwoBowls(a: SingingBowlEntity, b: SingingBowlEntity) {
        _pairComparison.value = HarmonicComparator.comparePair(a, b)
    }

    fun generateHarmonicSet(count: Int, preferredTuning: TuningReference?) {
        val bowls = catalogBowls.value
        if (bowls.size < 3) {
            _statusMessage.value = "Servono almeno 3 campane in catalogo per progettare un set."
            return
        }
        _designedSet.value = HarmonicComparator.designHarmonicSet(bowls, count, preferredTuning)
    }

    fun sharePdfCertificate(bowl: SingingBowlEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val exportDir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
            val pdfFile = File(exportDir, "Certificato_${bowl.catalogCode}.pdf")
            PdfCertificateGenerator.generateCertificate(bowl = bowl, outputPdfFile = pdfFile)
            launchShareIntent(pdfFile, "application/pdf", "Certificato Acustico ${bowl.catalogCode}")
        }
    }

    fun shareHarmonicSetPdf(setDesign: HarmonicSetDesignResult) {
        viewModelScope.launch(Dispatchers.IO) {
            val exportDir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
            val pdfFile = File(exportDir, "Certificato_SetArmonico_${setDesign.targetCount}Campane.pdf")
            PdfCertificateGenerator.generateHarmonicSetCertificate(setDesign = setDesign, outputPdfFile = pdfFile)
            launchShareIntent(pdfFile, "application/pdf", "Certificato Set Armonico (${setDesign.targetCount} campane)")
        }
    }

    fun shareCsvCatalog() {
        viewModelScope.launch(Dispatchers.IO) {
            val bowls = dao.getAllBowlsSnapshot()
            val exportDir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
            val csvFile = File(exportDir, "TibetSound_Catalogo_Esteso.csv")
            CsvJsonExporter.exportToCsv(bowls, csvFile)
            launchShareIntent(csvFile, "text/csv", "Esportazione Catalogo CSV Esteso")
        }
    }

    fun shareMatrixCsv(matrix: CompatibilityMatrixReport) {
        viewModelScope.launch(Dispatchers.IO) {
            val exportDir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
            val csvFile = File(exportDir, "TibetSound_Matrice_Compatibilita.csv")
            CsvJsonExporter.exportCompatibilityMatrixCsv(matrix, csvFile)
            launchShareIntent(csvFile, "text/csv", "Matrice Compatibilità Multi-Campana CSV")
        }
    }

    fun shareDesignedSetJson(setDesign: HarmonicSetDesignResult) {
        viewModelScope.launch(Dispatchers.IO) {
            val exportDir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
            val jsonFile = File(exportDir, "TibetSound_SetArmonico_${setDesign.targetCount}Campane.json")
            CsvJsonExporter.exportHarmonicSetJson(setDesign, jsonFile)
            launchShareIntent(jsonFile, "application/json", "Progetto Set Armonico (${setDesign.targetCount} campane)")
        }
    }

    fun shareZipBackup() {
        viewModelScope.launch(Dispatchers.IO) {
            val bowls = dao.getAllBowlsSnapshot()
            val exportDir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
            val zipFile = File(exportDir, "TibetSound_BackupCompleto.zip")
            CsvJsonExporter.exportFullBackupZip(bowls, zipFile)
            launchShareIntent(zipFile, "application/zip", "Backup Completo JSON + Audio")
        }
    }

    private fun launchShareIntent(file: File, mimeType: String, subject: String) {
        val ctx = getApplication<Application>()
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, subject).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(chooser)
    }

    fun clearMessage() {
        _statusMessage.value = null
    }
}
