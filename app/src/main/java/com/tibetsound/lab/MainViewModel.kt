package com.tibetsound.lab

import android.app.Application
import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tibetsound.lab.dsp.AcousticAnalysisResult
import com.tibetsound.lab.dsp.AudioAnalyzerEngine
import com.tibetsound.lab.dsp.ExcitationMode
import com.tibetsound.lab.dsp.TuningReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

enum class BowlTypology(val label: String, val acousticTrait: String) {
    THADOBATI("Thadobati", "Pareti dritte, fondo piatto: suono bilanciato, fondamentale chiara e armonici dolci."),
    JAMBATI("Jambati", "Grande diametro, pareti curve: bassi profondi, sustain molto lungo e forte risonanza somatica."),
    MANIPURI("Manipuri", "Bassa e larga con bordo svasato: risposta rapida, brillante e rica di sovratoni."),
    ULTABATI("Ultabati", "Bordo rientrante: fondamentale molto grave con battimento lento e avvolgente."),
    REMUNA("Remuna", "Profilo elegante a pareti sottili: grande sensibilità allo sfregamento."),
    LINGAM("Lingam", "Cono centrale sul fondo: proiezione focalizzata e armonici cristallini."),
    ALTRO("Altra / Speciale", "Morfologia artigianale non standard.")
}

enum class BowlAgeCategory(val label: String) {
    ANTICA("Antica"),
    NUOVA("Nuova")
}

enum class AlloyType(val label: String) {
    SEVEN_METALS_BRONZE("Bronzo 7 Metalli (Tradizionale)"),
    BELL_METAL_BRONZE("Bronzo Campana (Cu/Sn 78/22)"),
    BRASS_ALLOY("Ottone / Lega Moderna"),
    CRYSTAL_QUARTZ("Quarzo / Cristallo")
}

enum class CraftsmanshipType(val label: String) {
    HAND_HAMMERED("Martellata a Mano"),
    CAST_TURNED("Fusa e Tornita"),
    HYBRID("Mista Artigianale")
}

enum class BowlUsageCategory(val label: String) {
    SOUND_HEALING("Bagno Sonoro / Terapia"),
    MEDITATION("Meditazione / Focus"),
    BODY_PLACEMENT("Contatto Somatico"),
    COLLECTION("Collezione / Studio")
}

@Serializable
data class QualityReport(
    val totalScore: Int,
    val tierLabel: String,
    val sustainScore: Int,
    val purityScore: Int,
    val consonanceScore: Int,
    val beatScore: Int,
    val expertVerdict: String,
    val recommendedApplications: List<String>
)

@Serializable
data class CombinedModeEvaluation(
    val combinedTotalScore: Int,
    val tierLabel: String,
    val synthesisJudgment: String
)

@Serializable
data class SingingBowlEntity(
    val id: String = UUID.randomUUID().toString(),
    val catalogCode: String,
    val name: String,
    val createdAtTimestamp: Long = System.currentTimeMillis(),
    val diameterMm: Double,
    val heightMm: Double,
    val weightGrams: Double,
    val rimThicknessMm: Double,
    val bowlTypology: BowlTypology,
    val ageCategory: BowlAgeCategory,
    val alloyType: AlloyType,
    val craftsmanshipType: CraftsmanshipType,
    val originRegion: String,
    val estimatedEra: String,
    val purchasePriceEur: Double,
    val estimatedValueEur: Double,
    val usageCategory: BowlUsageCategory,
    val conditionNotes: String,
    val percussionWavPath: String? = null,
    val rimmingWavPath: String? = null,
    val percussionAnalysis: AcousticAnalysisResult? = null,
    val rimmingAnalysis: AcousticAnalysisResult? = null,
    val qualityReport: QualityReport,
    val totalQualityScore: Int
)

@Serializable
data class PairCompatibilityResult(
    val bowlAName: String,
    val bowlBName: String,
    val f0A: Double,
    val f0B: Double,
    val ratio: Double,
    val centsInterval: Double,
    val intervalDescription: String,
    val justIntonationMatch: String?,
    val directBeatHz: Double?,
    val consonanceScore: Int,
    val therapeuticRecommendation: String
)

@Serializable
data class CompatibilityMatrixReport(
    val bowlNames: List<String>,
    val frequenciesHz: List<Double>,
    val matrixScores: List<List<Int>>,
    val averageConsonanceScore: Double
)

@Serializable
data class HarmonicSetDesignResult(
    val targetCount: Int,
    val tuningPreference: String,
    val overallSetHarmonyScore: Int,
    val setSummaryItalian: String,
    val recommendedSequence: List<String>
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val jsonCodec = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val catalogFile = File(application.filesDir, "tibetsound_catalog_v2.json")

    val analyzer = AudioAnalyzerEngine()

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
        if (perc == null && rim == null) null
        else evaluateCombinedModes(perc, rim)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _catalogBowls = MutableStateFlow<List<SingingBowlEntity>>(emptyList())
    val catalogBowls: StateFlow<List<SingingBowlEntity>> = _catalogBowls.asStateFlow()

    private val _selectedBowlForReport = MutableStateFlow<SingingBowlEntity?>(null)
    val selectedBowlForReport: StateFlow<SingingBowlEntity?> = _selectedBowlForReport.asStateFlow()

    private val _pairComparison = MutableStateFlow<PairCompatibilityResult?>(null)
    val pairComparison: StateFlow<PairCompatibilityResult?> = _pairComparison.asStateFlow()

    val fullCompatibilityMatrix: StateFlow<CompatibilityMatrixReport?> = _catalogBowls.map { bowls ->
        if (bowls.size >= 2) buildCompatibilityMatrix(bowls) else null
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _designedSet = MutableStateFlow<HarmonicSetDesignResult?>(null)
    val designedSet: StateFlow<HarmonicSetDesignResult?> = _designedSet.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    init {
        analyzer.setOscilloscopeCycles(_oscilloscopeCycles.value)
        analyzer.setNoiseFloorDb(_noiseFloorDb.value)
        loadCatalogFromDisk()
    }

    private fun loadCatalogFromDisk() {
        viewModelScope.launch(Dispatchers.IO) {
            if (catalogFile.exists()) {
                try {
                    val text = catalogFile.readText()
                    val list = jsonCodec.decodeFromString<List<SingingBowlEntity>>(text)
                    _catalogBowls.value = list
                } catch (_: Exception) {
                    _catalogBowls.value = emptyList()
                }
            }
        }
    }

    private suspend fun persistCatalogToDisk(list: List<SingingBowlEntity>) = withContext(Dispatchers.IO) {
        catalogFile.writeText(jsonCodec.encodeToString(list))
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
            val report = evaluateAcousticQuality(updated)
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
        _selectedBowlForReport.value = null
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
                val report = evaluateAcousticQuality(analysis)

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
            val currentList = _catalogBowls.value.toMutableList()
            val code = String.format(Locale.US, "TSL-%03d", currentList.size + 1)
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
                percussionWavPath = perc?.first?.wavFilePath,
                rimmingWavPath = rim?.first?.wavFilePath,
                percussionAnalysis = perc?.first,
                rimmingAnalysis = rim?.first,
                qualityReport = primary.second,
                totalQualityScore = combined?.combinedTotalScore ?: primary.second.totalScore
            )
            currentList.add(0, entity)
            _catalogBowls.value = currentList
            persistCatalogToDisk(currentList)
            _selectedBowlForReport.value = entity
            _statusMessage.value = "Campana '${entity.name}' catalogata ($code)."
        }
    }

    fun selectBowl(bowl: SingingBowlEntity) {
        _selectedBowlForReport.value = bowl
        val pAnal = bowl.percussionAnalysis
        val rAnal = bowl.rimmingAnalysis

        _percussionSessionResult.value = pAnal?.let { it to evaluateAcousticQuality(it) }
        _rimmingSessionResult.value = rAnal?.let { it to evaluateAcousticQuality(it) }

        val activeAnal = pAnal ?: rAnal
        if (activeAnal != null) {
            _latestAnalysis.value = activeAnal
            _latestQualityReport.value = bowl.qualityReport
        }
    }

    fun deleteBowl(bowl: SingingBowlEntity) {
        viewModelScope.launch {
            val updated = _catalogBowls.value.filterNot { it.id == bowl.id }
            _catalogBowls.value = updated
            persistCatalogToDisk(updated)
            if (_selectedBowlForReport.value?.id == bowl.id) {
                _selectedBowlForReport.value = null
            }
            _statusMessage.value = "Campana '${bowl.name}' eliminata."
        }
    }

    fun reanalyzeExistingBowl(bowl: SingingBowlEntity) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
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

                val mainAnal = newPerc ?: newRim ?: return@withContext bowl
                val newReport = evaluateAcousticQuality(mainAnal)
                val comb = evaluateCombinedModes(
                    newPerc?.let { it to evaluateAcousticQuality(it) },
                    newRim?.let { it to evaluateAcousticQuality(it) }
                )
                bowl.copy(
                    percussionAnalysis = newPerc,
                    rimmingAnalysis = newRim,
                    qualityReport = newReport,
                    totalQualityScore = comb.combinedTotalScore
                )
            }

            val newList = _catalogBowls.value.map { if (it.id == updated.id) updated else it }
            _catalogBowls.value = newList
            persistCatalogToDisk(newList)
            _selectedBowlForReport.value = updated
            _statusMessage.value = "Rianalisi DSP completata per '${updated.name}'."
        }
    }

    fun compareTwoBowls(bowlA: SingingBowlEntity, bowlB: SingingBowlEntity) {
        val fA = (bowlA.percussionAnalysis ?: bowlA.rimmingAnalysis)?.fundamentalHz ?: return
        val fB = (bowlB.percussionAnalysis ?: bowlB.rimmingAnalysis)?.fundamentalHz ?: return
        if (fA <= 0.0 || fB <= 0.0) return

        val low = minOf(fA, fB)
        val high = maxOf(fA, fB)
        val ratio = high / low
        val cents = 1200.0 * ln(ratio) / ln(2.0)
        val directDiff = abs(fA - fB)

        val justRatios = listOf(
            1.0 to "Unisono (1:1)",
            1.125 to "Seconda Maggiore Pitagorica (9:8)",
            1.20 to "Terza Minore Giusta (6:5)",
            1.25 to "Terza Maggiore Giusta (5:4)",
            1.3333 to "Quarta Giusta (4:3)",
            1.50 to "Quinta Giusta (3:2)",
            1.60 to "Sesta Minore Giusta (8:5)",
            1.6667 to "Sesta Maggiore Giusta (5:3)",
            2.00 to "Ottava Giusta (2:1)",
            2.50 to "Decima Maggiore (5:2)",
            3.00 to "Dodicesima / Quinta d'Ottava (3:1)"
        )

        val closest = justRatios.minByOrNull { abs(1200.0 * ln(ratio / it.first) / ln(2.0)) }!!
        val errorCents = abs(1200.0 * ln(ratio / closest.first) / ln(2.0))

        val beatHz: Double? = when {
            directDiff in 0.5..14.0 -> directDiff
            abs(high - low * closest.first) in 0.5..12.0 -> abs(high - low * closest.first)
            else -> null
        }

        val score = when {
            beatHz != null && beatHz in 1.5..8.0 -> 94
            errorCents <= 12.0 -> 92
            errorCents <= 25.0 -> 82
            errorCents <= 45.0 -> 70
            else -> 54
        }

        val rec = when {
            directDiff in 1.5..4.0 -> "Battimento binaurale naturale in banda Delta (${String.format(Locale.US, "%.2f", directDiff)} Hz): ideale per rilassamento profondo e sonno."
            directDiff in 4.0..8.0 -> "Battimento binaurale in banda Theta (${String.format(Locale.US, "%.2f", directDiff)} Hz): eccellente per visualizzazione onirica e meditazione."
            errorCents <= 18.0 -> "Consonanza armonica pura (${closest.second}): fusione timbrica stabile senza asperità."
            else -> "Intervallo di tensione creativa (${String.format(Locale.US, "%.0f", cents)} cents): usare in transizione dinamica."
        }

        _pairComparison.value = PairCompatibilityResult(
            bowlAName = bowlA.name,
            bowlBName = bowlB.name,
            f0A = fA,
            f0B = fB,
            ratio = ratio,
            centsInterval = cents,
            intervalDescription = "${String.format(Locale.US, "%.2f", low)} Hz → ${String.format(Locale.US, "%.2f", high)} Hz (rapporto ${String.format(Locale.US, "%.3f", ratio)})",
            justIntonationMatch = "${closest.second} (scarto ${String.format(Locale.US, "%.1f", errorCents)} cents)",
            directBeatHz = beatHz,
            consonanceScore = score,
            therapeuticRecommendation = rec
        )
    }

    private fun buildCompatibilityMatrix(bowls: List<SingingBowlEntity>): CompatibilityMatrixReport {
        val n = bowls.size
        val names = bowls.map { it.name }
        val freqs = bowls.map { (it.percussionAnalysis ?: it.rimmingAnalysis)?.fundamentalHz ?: 0.0 }
        val scores = Array(n) { IntArray(n) { 100 } }
        var sum = 0.0
        var pairs = 0

        for (i in 0 until n) {
            for (j in i + 1 until n) {
                val f1 = freqs[i]
                val f2 = freqs[j]
                val sc = if (f1 > 0.0 && f2 > 0.0) {
                    val r = maxOf(f1, f2) / minOf(f1, f2)
                    val diff = abs(f1 - f2)
                    val targets = listOf(1.0, 1.2, 1.25, 1.3333, 1.5, 1.6667, 2.0, 2.5, 3.0)
                    val minCents = targets.minOf { abs(1200.0 * ln(r / it) / ln(2.0)) }
                    when {
                        diff in 1.5..8.0 -> 93
                        minCents <= 15.0 -> 91
                        minCents <= 30.0 -> 80
                        minCents <= 50.0 -> 68
                        else -> 52
                    }
                } else 50
                scores[i][j] = sc
                scores[j][i] = sc
                sum += sc
                pairs++
            }
        }

        return CompatibilityMatrixReport(
            bowlNames = names,
            frequenciesHz = freqs,
            matrixScores = scores.map { it.toList() },
            averageConsonanceScore = if (pairs > 0) sum / pairs else 0.0
        )
    }

    fun generateHarmonicSet(targetCount: Int, tuningPreference: TuningReference?) {
        val bowls = _catalogBowls.value
        if (bowls.size < 3) {
            _statusMessage.value = "Servono almeno 3 campane in catalogo."
            return
        }
        val filtered = if (tuningPreference != null) {
            val matching = bowls.filter {
                (it.percussionAnalysis ?: it.rimmingAnalysis)?.closerReference == tuningPreference
            }
            if (matching.size >= 3) matching else bowls
        } else bowls

        val sorted = filtered
            .sortedBy { (it.percussionAnalysis ?: it.rimmingAnalysis)?.fundamentalHz ?: Double.MAX_VALUE }
            .take(targetCount.coerceIn(3, filtered.size))

        val seq = sorted.mapIndexed { idx, b ->
            val ac = b.percussionAnalysis ?: b.rimmingAnalysis
            val hz = ac?.fundamentalHz ?: 0.0
            val note = if (tuningPreference == TuningReference.HZ_440) ac?.noteName440 else ac?.noteName432
            "${idx + 1}. ${b.name} — ${String.format(Locale.US, "%.2f", hz)} Hz (${note ?: "--"}) • Score ${b.totalQualityScore}/100"
        }

        val avgQuality = sorted.map { it.totalQualityScore }.average().roundToInt()
        _designedSet.value = HarmonicSetDesignResult(
            targetCount = sorted.size,
            tuningPreference = tuningPreference?.label ?: "Misto 432 / 440 Hz",
            overallSetHarmonyScore = avgQuality.coerceIn(50, 99),
            setSummaryItalian = "Set progressivo dal grave all'acuto costruito massimizzando qualità acustica e progressione modale su ${sorted.size} campane.",
            recommendedSequence = seq
        )
    }

    fun sharePdfCertificate(bowl: SingingBowlEntity) {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                val out = File(getApplication<Application>().cacheDir, "certificato_${bowl.catalogCode}.pdf")
                val doc = PdfDocument()
                val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
                val c = page.canvas
                val titlePaint = Paint().apply { textSize = 18f; isFakeBoldText = true }
                val bodyPaint = Paint().apply { textSize = 12f }
                var y = 50f
                c.drawText("TibetSoundLab — Certificato Acustico", 40f, y, titlePaint); y += 28f
                c.drawText("Codice: ${bowl.catalogCode} | Nome: ${bowl.name}", 40f, y, bodyPaint); y += 20f
                c.drawText("Tipologia: ${bowl.bowlTypology.label} (${bowl.ageCategory.label})", 40f, y, bodyPaint); y += 20f
                c.drawText("Dimensioni: Ø ${bowl.diameterMm} mm | H ${bowl.heightMm} mm | Peso ${bowl.weightGrams} g", 40f, y, bodyPaint); y += 20f
                val ac = bowl.percussionAnalysis ?: bowl.rimmingAnalysis
                if (ac != null) {
                    c.drawText("Fondamentale (Hum F0): ${String.format(Locale.US, "%.2f", ac.fundamentalHz)} Hz", 40f, y, bodyPaint); y += 20f
                    c.drawText("Secondaria (Prime F1): ${String.format(Locale.US, "%.2f", ac.secondaryHz)} Hz", 40f, y, bodyPaint); y += 20f
                    c.drawText("Nota 432 Hz: ${ac.noteName432} (${String.format(Locale.US, "%+.1f", ac.centsDeviation432)} cents)", 40f, y, bodyPaint); y += 20f
                    c.drawText("Nota 440 Hz: ${ac.noteName440} (${String.format(Locale.US, "%+.1f", ac.centsDeviation440)} cents)", 40f, y, bodyPaint); y += 20f
                    c.drawText("Sustain RT60: ${String.format(Locale.US, "%.2f", ac.sustainRt60Sec)} s | Battimento: ${String.format(Locale.US, "%.2f", ac.beatFrequencyHz)} Hz", 40f, y, bodyPaint); y += 20f
                }
                c.drawText("Indice Qualità Globale: ${bowl.totalQualityScore}/100 — ${bowl.qualityReport.tierLabel}", 40f, y, titlePaint)
                doc.finishPage(page)
                FileOutputStream(out).use { doc.writeTo(it) }
                doc.close()
                out
            }
            shareFile(file, "application/pdf", "Certificato Acustico - ${bowl.name}")
        }
    }

    fun shareCsvCatalog() {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                val out = File(getApplication<Application>().cacheDir, "catalogo_tibetsoundlab.csv")
                val sb = StringBuilder("Codice,Nome,Tipologia,Epoca,Diametro_mm,Peso_g,F0_Hz,F1_Hz,Nota_432,Nota_440,RT60_s,Battimento_Hz,Score\n")
                _catalogBowls.value.forEach { b ->
                    val ac = b.percussionAnalysis ?: b.rimmingAnalysis
                    sb.append("${b.catalogCode},\"${b.name}\",${b.bowlTypology.label},${b.ageCategory.label},${b.diameterMm},${b.weightGrams},${ac?.fundamentalHz ?: 0.0},${ac?.secondaryHz ?: 0.0},${ac?.noteName432 ?: ""},${ac?.noteName440 ?: ""},${ac?.sustainRt60Sec ?: 0.0},${ac?.beatFrequencyHz ?: 0.0},${b.totalQualityScore}\n")
                }
                out.writeText(sb.toString())
                out
            }
            shareFile(file, "text/csv", "Catalogo TibetSoundLab CSV")
        }
    }

    fun shareZipBackup() {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                val out = File(getApplication<Application>().cacheDir, "backup_tibetsoundlab.zip")
                ZipOutputStream(FileOutputStream(out)).use { zos ->
                    zos.putNextEntry(ZipEntry("catalogo.json"))
                    zos.write(jsonCodec.encodeToString(_catalogBowls.value).toByteArray())
                    zos.closeEntry()
                }
                out
            }
            shareFile(file, "application/zip", "Backup Completo TibetSoundLab ZIP")
        }
    }

    fun shareMatrixCsv(matrix: CompatibilityMatrixReport) {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                val out = File(getApplication<Application>().cacheDir, "matrice_armonica.csv")
                val sb = StringBuilder("Campana," + matrix.bowlNames.joinToString(",") + "\n")
                matrix.bowlNames.forEachIndexed { i, name ->
                    sb.append("\"$name\"," + matrix.matrixScores[i].joinToString(",") + "\n")
                }
                out.writeText(sb.toString())
                out
            }
            shareFile(file, "text/csv", "Matrice Compatibilità CSV")
        }
    }

    fun shareDesignedSetJson(set: HarmonicSetDesignResult) {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                val out = File(getApplication<Application>().cacheDir, "set_armonico.json")
                out.writeText(jsonCodec.encodeToString(set))
                out
            }
            shareFile(file, "application/json", "Set Armonico JSON")
        }
    }

    fun shareHarmonicSetPdf(set: HarmonicSetDesignResult) {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                val out = File(getApplication<Application>().cacheDir, "set_armonico.pdf")
                val doc = PdfDocument()
                val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
                val c = page.canvas
                val titlePaint = Paint().apply { textSize = 18f; isFakeBoldText = true }
                val bodyPaint = Paint().apply { textSize = 12f }
                var y = 50f
                c.drawText("Set Armonico Ottimale (${set.targetCount} Campane)", 40f, y, titlePaint); y += 24f
                c.drawText("Diapason: ${set.tuningPreference} | Armonia: ${set.overallSetHarmonyScore}/100", 40f, y, bodyPaint); y += 28f
                set.recommendedSequence.forEach { step ->
                    c.drawText(step, 40f, y, bodyPaint)
                    y += 20f
                }
                doc.finishPage(page)
                FileOutputStream(out).use { doc.writeTo(it) }
                doc.close()
                out
            }
            shareFile(file, "application/pdf", "Set Armonico PDF")
        }
    }

    fun importCatalogFromJsonUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val imported = withContext(Dispatchers.IO) {
                    val text = getApplication<Application>().contentResolver.openInputStream(uri)
                        ?.bufferedReader()?.use { it.readText() } ?: "[]"
                    jsonCodec.decodeFromString<List<SingingBowlEntity>>(text)
                }
                val merged = (_catalogBowls.value + imported).distinctBy { it.id }
                _catalogBowls.value = merged
                persistCatalogToDisk(merged)
                _statusMessage.value = "Importate ${imported.size} campane nel catalogo."
            } catch (e: Exception) {
                _statusMessage.value = "Errore importazione JSON: ${e.message}"
            }
        }
    }

    fun clearMessage() {
        _statusMessage.value = null
    }

    private fun evaluateAcousticQuality(a: AcousticAnalysisResult): QualityReport {
        val sustainSc = ((a.sustainRt60Sec / 28.0) * 100.0).roundToInt().coerceIn(25, 100)
        val puritySc = ((a.harmonicToNoiseRatioDb / 34.0) * 100.0).roundToInt().coerceIn(25, 100)
        val consonanceSc = a.modalConsonanceIndex.roundToInt().coerceIn(30, 100)
        val beatSc = when {
            a.beatFrequencyHz in 1.2..6.5 && a.beatModulationDepthPercent >= 12.0 -> 95
            a.beatFrequencyHz in 0.4..9.0 -> 82
            else -> 68
        }
        val total = ((sustainSc * 0.32) + (puritySc * 0.25) + (consonanceSc * 0.25) + (beatSc * 0.18))
            .roundToInt().coerceIn(20, 99)

        val tier = when {
            total >= 88 -> "Eccellenza Terapeutica / Maestro"
            total >= 76 -> "Alta Qualità Professionale"
            total >= 62 -> "Buona Qualità Armonica"
            else -> "Qualità Standard / Studio"
        }

        val apps = buildList {
            if (a.fundamentalHz < 160.0) add("Contatto Somatico & Radicamento (Chakra Base / Sacrale)")
            if (a.fundamentalHz in 160.0..340.0) add("Riequilibrio Plesso / Cuore & Bagno Sonoro")
            if (a.fundamentalHz > 340.0) add("Chiarezza Mentale, Apertura & Chiusura Sessione")
            if (a.beatFrequencyHz in 1.5..7.5) add("Induzione Onde Theta/Delta tramite Battimento Naturale")
        }

        return QualityReport(
            totalScore = total,
            tierLabel = tier,
            sustainScore = sustainSc,
            purityScore = puritySc,
            consonanceScore = consonanceSc,
            beatScore = beatSc,
            expertVerdict = "${a.acousticMorphologyProfile}. Sustain RT60 di ${String.format(Locale.US, "%.1f", a.sustainRt60Sec)}s e rapporto F1/F0 pari a ${if (a.fundamentalHz > 0 && a.secondaryHz > 0) String.format(Locale.US, "%.2f", a.secondaryHz / a.fundamentalHz) else "--"}.",
            recommendedApplications = apps
        )
    }

    private fun evaluateCombinedModes(
        perc: Pair<AcousticAnalysisResult, QualityReport>?,
        rim: Pair<AcousticAnalysisResult, QualityReport>?
    ): CombinedModeEvaluation {
        val p = perc?.second?.totalScore
        val r = rim?.second?.totalScore
        val score = when {
            p != null && r != null -> (p * 0.58 + r * 0.42).roundToInt()
            p != null -> p
            r != null -> r
            else -> 0
        }
        val tier = when {
            score >= 88 -> "Eccellenza Terapeutica / Maestro"
            score >= 76 -> "Alta Qualità Professionale"
            score >= 62 -> "Buona Qualità Armonica"
            else -> "Qualità Standard"
        }
        val judgment = when {
            perc != null && rim != null -> "Profilo completo A+B: Percussione ${p}/100 (RT60 ${String.format(Locale.US, "%.1f", perc.first.sustainRt60Sec)}s), Sfregamento ${r}/100 (HNR ${String.format(Locale.US, "%.1f", rim.first.harmonicToNoiseRatioDb)} dB)."
            perc != null -> "Test A (Percussione) registrato (${p}/100). Esegui anche B (Sfregamento) per la valutazione completa."
            rim != null -> "Test B (Sfregamento) registrato (${r}/100). Esegui anche A (Percussione) per misurare il decadimento naturale."
            else -> ""
        }
        return CombinedModeEvaluation(score, tier, judgment)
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
