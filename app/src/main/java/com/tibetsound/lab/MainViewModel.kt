package com.tibetsound.lab

import android.app.Application
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tibetsound.lab.data.local.BowlUsageCategory
import com.tibetsound.lab.data.local.SingingBowlEntity
import com.tibetsound.lab.domain.comparator.HarmonicComparator
import com.tibetsound.lab.domain.comparator.PairCompatibilityResult
import com.tibetsound.lab.domain.scoring.AlloyType
import com.tibetsound.lab.domain.scoring.CraftsmanshipType
import com.tibetsound.lab.domain.scoring.QualityReport
import com.tibetsound.lab.domain.scoring.QualityScorer
import com.tibetsound.lab.dsp.AcousticAnalysisResult
import com.tibetsound.lab.dsp.AudioAnalyzerEngine
import com.tibetsound.lab.dsp.ExcitationMode
import com.tibetsound.lab.export.CsvJsonExporter
import com.tibetsound.lab.export.PdfCertificateGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val dao = (application as TibetSoundApp).database.bowlDao()
    val analyzer = AudioAnalyzerEngine()

    val catalogBowls: StateFlow<List<SingingBowlEntity>> = dao.observeAllBowls()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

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

    private val _selectedBowlForReport = MutableStateFlow<SingingBowlEntity?>(null)
    val selectedBowlForReport: StateFlow<SingingBowlEntity?> = _selectedBowlForReport

    private val _pairComparison = MutableStateFlow<PairCompatibilityResult?>(null)
    val pairComparison: StateFlow<PairCompatibilityResult?> = _pairComparison

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage

    fun calibrateEnvironment() {
        viewModelScope.launch {
            _isCalibrating.value = true
            try {
                _noiseFloorDb.value = analyzer.calibrateNoiseFloor(2000L)
            } finally {
                _isCalibrating.value = false
            }
        }
    }

    fun startRecordingAnalysis() {
        viewModelScope.launch {
            _isRecording.value = true
            try {
                val audioDir = File(getApplication<Application>().filesDir, "audio").apply { mkdirs() }
                val wavFile = File(audioDir, "bowl_${System.currentTimeMillis()}.wav")
                val result = analyzer.recordAndAnalyze(wavFile, maxDurationSec = 14)
                _latestAnalysis.value = result
                _latestQualityReport.value = QualityScorer.evaluate(
                    acoustic = result,
                    diameterMm = 200.0,
                    weightGrams = 1000.0,
                    craftsmanship = CraftsmanshipType.HAND_HAMMERED,
                    alloy = AlloyType.SEVEN_METALS_BRONZE
                )
            } catch (e: Exception) {
                _statusMessage.value = "Errore acquisizione: ${e.message}"
            } finally {
                _isRecording.value = false
            }
        }
    }

    fun saveBowlToCatalog(
        name: String,
        diameterMm: Double,
        heightMm: Double,
        weightGrams: Double,
        rimThicknessMm: Double,
        alloy: AlloyType,
        craftsmanship: CraftsmanshipType,
        origin: String,
        era: String,
        purchasePrice: Double,
        estimatedValue: Double,
        category: BowlUsageCategory,
        notes: String
    ) {
        val analysis = _latestAnalysis.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val report = QualityScorer.evaluate(analysis, diameterMm, weightGrams, craftsmanship, alloy)
            _latestQualityReport.value = report

            val count = dao.getAllBowlsSnapshot().size + 1
            val code = "TSL-2026-%03d".format(count)
            val isPercussion = analysis.detectedExcitationMode == ExcitationMode.PERCUSSION

            val entity = SingingBowlEntity(
                catalogCode = code,
                name = name.ifBlank { "Campana $code" },
                createdAtTimestamp = System.currentTimeMillis(),
                diameterMm = diameterMm,
                heightMm = heightMm,
                weightGrams = weightGrams,
                rimThicknessMm = rimThicknessMm,
                alloyType = alloy,
                craftsmanshipType = craftsmanship,
                originRegion = origin.ifBlank { "Nepal / Himalaya" },
                estimatedEra = era.ifBlank { "Contemporanea" },
                purchasePriceEur = purchasePrice,
                estimatedValueEur = estimatedValue,
                conditionNotes = notes,
                usageCategory = category,
                photoPaths = emptyList(),
                percussionWavPath = if (isPercussion) analysis.wavFilePath else null,
                rimmingWavPath = if (!isPercussion) analysis.wavFilePath else null,
                percussionAnalysis = if (isPercussion) analysis else null,
                rimmingAnalysis = if (!isPercussion) analysis else null,
                qualityReport = report,
                totalQualityScore = report.totalScore
            )
            val id = dao.insertOrUpdate(entity)
            _selectedBowlForReport.value = entity.copy(id = id)
            _statusMessage.value = "Campana salvata in catalogo ($code)"
        }
    }

    fun selectBowl(bowl: SingingBowlEntity) {
        _selectedBowlForReport.value = bowl
        _latestAnalysis.value = bowl.percussionAnalysis ?: bowl.rimmingAnalysis
        _latestQualityReport.value = bowl.qualityReport
    }

    fun compareTwoBowls(a: SingingBowlEntity, b: SingingBowlEntity) {
        _pairComparison.value = HarmonicComparator.comparePair(a, b)
    }

    fun sharePdfCertificate(bowl: SingingBowlEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val exportDir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
            val pdfFile = File(exportDir, "Certificato_${bowl.catalogCode}.pdf")
            PdfCertificateGenerator.generateCertificate(bowl = bowl, outputPdfFile = pdfFile)
            launchShareIntent(pdfFile, "application/pdf", "Certificato Acustico ${bowl.catalogCode}")
        }
    }

    fun shareCsvCatalog() {
        viewModelScope.launch(Dispatchers.IO) {
            val bowls = dao.getAllBowlsSnapshot()
            val exportDir = File(getApplication<Application>().filesDir, "exports").apply { mkdirs() }
            val csvFile = File(exportDir, "TibetSound_Catalogo.csv")
            CsvJsonExporter.exportToCsv(bowls, csvFile)
            launchShareIntent(csvFile, "text/csv", "Esportazione Catalogo CSV")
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
