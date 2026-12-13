package com.tibetsound.lab

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Summarize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tibetsound.lab.data.local.BowlAgeCategory
import com.tibetsound.lab.data.local.BowlTypology
import com.tibetsound.lab.data.local.BowlUsageCategory
import com.tibetsound.lab.data.local.SingingBowlEntity
import com.tibetsound.lab.domain.scoring.AlloyType
import com.tibetsound.lab.domain.scoring.CraftsmanshipType
import com.tibetsound.lab.domain.scoring.QualityScorer
import com.tibetsound.lab.dsp.ExcitationMode
import com.tibetsound.lab.export.CertificateTemplate
import com.tibetsound.lab.export.PdfCertificateGenerator
import com.tibetsound.lab.ui.components.PdfPreviewDialog
import com.tibetsound.lab.ui.screens.AcousticReportScreen
import com.tibetsound.lab.ui.screens.AnalyzerScreen
import com.tibetsound.lab.ui.screens.CatalogScreen
import com.tibetsound.lab.ui.screens.CompatibilityAndSetScreen
import com.tibetsound.lab.ui.screens.EmptyPlaceholderScreen
import com.tibetsound.lab.ui.screens.ParametricGuideScreen
import com.tibetsound.lab.ui.screens.SaveBowlDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

private val DarkBg = Color(0xFF0D1217)
private val SurfaceDark = Color(0xFF141B22)
private val GoldPrimary = Color(0xFFD4AF37)
private val GoldLight = Color(0xFFFFD54F)
private val TextLight = Color(0xFFECEFF1)
private val TextMuted = Color(0xFFB0BEC5)

private val TibetSoundDarkColorScheme = darkColorScheme(
    primary = GoldPrimary,
    onPrimary = Color(0xFF1A1405),
    primaryContainer = Color(0xFF2B230D),
    onPrimaryContainer = GoldLight,
    secondary = Color(0xFF80CBC4),
    onSecondary = Color(0xFF062522),
    secondaryContainer = Color(0xFF123834),
    onSecondaryContainer = Color(0xFFB2DFDB),
    background = DarkBg,
    onBackground = TextLight,
    surface = DarkBg,
    onSurface = TextLight,
    surfaceVariant = SurfaceDark,
    onSurfaceVariant = TextMuted,
    outline = Color(0xFF37474F),
    outlineVariant = Color(0xFF263238)
)

private enum class AppTab(
    val title: String,
    val icon: ImageVector
) {
    ANALYZER("Analisi", Icons.Default.GraphicEq),
    REPORT("Report", Icons.Default.Summarize),
    CATALOG("Catalogo", Icons.Default.LibraryMusic),
    SETS("Set", Icons.Default.AutoAwesome),
    GUIDE("Guida", Icons.Default.MenuBook)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = TibetSoundDarkColorScheme
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    TibetSoundRootApp()
                }
            }
        }
    }
}

private fun launchPdfPrintJob(
    context: Context,
    pdfFile: File,
    documentName: String,
    onError: (String) -> Unit
) {
    try {
        if (!pdfFile.exists() || pdfFile.length() == 0L) {
            onError("File PDF non disponibile per la stampa.")
            return
        }
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        if (printManager == null) {
            onError("Servizio di stampa non disponibile su questo dispositivo.")
            return
        }
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(documentName)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback.onLayoutFinished(info, newAttributes != oldAttributes)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                try {
                    FileInputStream(pdfFile).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                            output.flush()
                        }
                    }
                    if (cancellationSignal?.isCanceled == true) {
                        callback.onWriteCancelled()
                    } else {
                        callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                    }
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }
        printManager.print(
            documentName,
            adapter,
            PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .build()
        )
    } catch (e: Exception) {
        onError("Impossibile avviare la stampa: " + e.message)
    }
}

private fun printCertificateDirectly(
    scope: CoroutineScope,
    context: Context,
    vm: MainViewModel,
    bowl: SingingBowlEntity?,
    template: CertificateTemplate
) {
    scope.launch(Dispatchers.IO) {
        try {
            val exportDir = File(context.applicationContext.filesDir, "exports").apply { mkdirs() }
            if (bowl != null) {
                val pdfFile = File(exportDir, "Certificato_" + bowl.catalogCode + "_" + template.name.lowercase() + ".pdf")
                PdfCertificateGenerator.generateCertificate(
                    bowl = bowl,
                    outputPdfFile = pdfFile,
                    template = template
                )
                withContext(Dispatchers.Main) {
                    launchPdfPrintJob(
                        context = context,
                        pdfFile = pdfFile,
                        documentName = "Certificato " + template.label + " " + bowl.catalogCode,
                        onError = { vm.reportErrorMessage(it) }
                    )
                }
                return@launch
            }

            val perc = vm.percussionSessionResult.value?.first
            val rim = vm.rimmingSessionResult.value?.first
            val primary = perc ?: rim ?: vm.latestAnalysis.value
            if (primary == null) {
                withContext(Dispatchers.Main) {
                    vm.reportErrorMessage("Nessun dato di analisi disponibile per stampare il certificato.")
                }
                return@launch
            }

            val report = vm.latestQualityReport.value ?: QualityScorer.evaluate(
                acoustic = primary,
                diameterMm = 210.0,
                weightGrams = 1100.0,
                craftsmanship = CraftsmanshipType.HAND_HAMMERED,
                alloy = AlloyType.SEVEN_METALS_BRONZE,
                strictness = vm.evaluationStrictness.value,
                sessionDurationSec = 30.0
            )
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
                totalQualityScore = vm.combinedEvaluation.value?.combinedScore ?: report.totalScore
            )
            val pdfFile = File(exportDir, "Certificato_Anteprima_" + template.name.lowercase() + ".pdf")
            PdfCertificateGenerator.generateCertificate(
                bowl = tempBowl,
                outputPdfFile = pdfFile,
                template = template
            )
            withContext(Dispatchers.Main) {
                launchPdfPrintJob(
                    context = context,
                    pdfFile = pdfFile,
                    documentName = "Certificato " + template.label + " (Anteprima)",
                    onError = { vm.reportErrorMessage(it) }
                )
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                vm.reportErrorMessage("Errore preparazione stampa certificato: " + e.message)
            }
        }
    }
}

private fun printCatalogDirectly(
    scope: CoroutineScope,
    context: Context,
    vm: MainViewModel,
    bowls: List<SingingBowlEntity>
) {
    if (bowls.isEmpty()) {
        vm.reportErrorMessage("Il catalogo è vuoto: salva almeno una campana prima di stampare.")
        return
    }
    scope.launch(Dispatchers.IO) {
        try {
            val app = context.applicationContext as Application
            val dao = (app as TibetSoundApp).database.bowlDao()
            val snapshot = dao.getAllBowlsSnapshot().ifEmpty { bowls }
            val exportDir = File(app.filesDir, "exports").apply { mkdirs() }
            val pdfFile = File(exportDir, "TibetSound_Archivio_Collezione_A4.pdf")
            PdfCertificateGenerator.generateCatalogPdf(bowls = snapshot, outputPdfFile = pdfFile)
            withContext(Dispatchers.Main) {
                launchPdfPrintJob(
                    context = context,
                    pdfFile = pdfFile,
                    documentName = "Archivio Completo Collezione (A4 Orizzontale)",
                    onError = { vm.reportErrorMessage(it) }
                )
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                vm.reportErrorMessage("Errore preparazione stampa catalogo: " + e.message)
            }
        }
    }
}

@Composable
private fun TibetSoundRootApp(
    vm: MainViewModel = viewModel()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val bowls by vm.catalogBowls.collectAsState()
    val matrix by vm.fullCompatibilityMatrix.collectAsState()
    val selectedMode by vm.selectedExcitationMode.collectAsState()
    val preferredTuning by vm.preferredTuning.collectAsState()
    val strictness by vm.evaluationStrictness.collectAsState()
    val selectedCertificateTemplate by vm.selectedCertificateTemplate.collectAsState()
    val testDurationSec by vm.testDurationSec.collectAsState()
    val manualDurationEnabled by vm.manualDurationEnabled.collectAsState()
    val autoStopOnMinThreshold by vm.autoStopOnMinThreshold.collectAsState()
    val minSilenceThresholdDb by vm.minSilenceThresholdDb.collectAsState()
    val minSilenceHoldSec by vm.minSilenceHoldSec.collectAsState()
    val oscilloscopeCycles by vm.oscilloscopeCycles.collectAsState()
    val keepScreenOn by vm.keepScreenOn.collectAsState()
    val noiseFloorDb by vm.noiseFloorDb.collectAsState()
    val isCalibrating by vm.isCalibrating.collectAsState()
    val isRecording by vm.isRecording.collectAsState()
    val latestAnalysis by vm.latestAnalysis.collectAsState()
    val latestQualityReport by vm.latestQualityReport.collectAsState()
    val percussionSession by vm.percussionSessionResult.collectAsState()
    val rimmingSession by vm.rimmingSessionResult.collectAsState()
    val combinedEvaluation by vm.combinedEvaluation.collectAsState()
    val selectedBowl by vm.selectedBowlForReport.collectAsState()
    val pairComparison by vm.pairComparison.collectAsState()
    val designedSet by vm.designedSet.collectAsState()
    val previewPdfState by vm.previewPdfState.collectAsState()
    val statusMessage by vm.statusMessage.collectAsState()

    val telemetry by vm.analyzer.liveTelemetry.collectAsState()
    val liveRmsDb by vm.analyzer.liveRmsDb.collectAsState()

    var currentTab by remember { mutableStateOf(AppTab.ANALYZER) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var reportDisplayMode by remember { mutableStateOf<ExcitationMode?>(null) }

    val activity = context as? ComponentActivity
    DisposableEffect(keepScreenOn, activity) {
        val window = activity?.window
        if (window != null) {
            if (keepScreenOn) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(statusMessage) {
        val msg = statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            vm.clearMessage()
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            vm.startRecordingAnalysis()
        } else {
            vm.clearMessage()
        }
    }

    fun startRecordingWithPermissionCheck() {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            vm.startRecordingAnalysis()
        } else {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            vm.importCatalogFromJsonUri(uri)
        }
    }

    Scaffold(
        containerColor = DarkBg,
        contentColor = TextLight,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            NavigationBar(
                containerColor = SurfaceDark,
                contentColor = TextLight
            ) {
                AppTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = currentTab == tab,
                        onClick = { currentTab = tab },
                        icon = {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.title
                            )
                        },
                        label = {
                            Text(
                                text = tab.title,
                                fontWeight = if (currentTab == tab) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = GoldLight,
                            selectedTextColor = GoldLight,
                            indicatorColor = Color(0xFF2B230D),
                            unselectedIconColor = TextMuted,
                            unselectedTextColor = TextMuted
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (currentTab) {
                AppTab.ANALYZER -> {
                    AnalyzerScreen(
                        telemetry = telemetry,
                        liveRmsDb = liveRmsDb,
                        noiseFloorDb = noiseFloorDb,
                        selectedMode = selectedMode,
                        preferredTuning = preferredTuning,
                        strictness = strictness,
                        testDurationSec = testDurationSec,
                        manualDurationEnabled = manualDurationEnabled,
                        autoStopOnMinThreshold = autoStopOnMinThreshold,
                        minSilenceThresholdDb = minSilenceThresholdDb,
                        minSilenceHoldSec = minSilenceHoldSec,
                        oscilloscopeCycles = oscilloscopeCycles,
                        keepScreenOn = keepScreenOn,
                        hasPercussionDone = percussionSession != null,
                        hasRimmingDone = rimmingSession != null,
                        isCalibrating = isCalibrating,
                        isRecording = isRecording,
                        latestAnalysis = latestAnalysis,
                        onModeChange = { vm.setExcitationMode(it) },
                        onTuningChange = { vm.setPreferredTuning(it) },
                        onStrictnessChange = { vm.setEvaluationStrictness(it) },
                        onDurationChange = { vm.setTestDurationSec(it) },
                        onManualDurationChange = { vm.setManualDurationEnabled(it) },
                        onAutoStopMinThresholdChange = { vm.setAutoStopOnMinThreshold(it) },
                        onMinThresholdConfigChange = { db, hold -> vm.setMinThresholdConfig(db, hold) },
                        onCyclesChange = { vm.setOscilloscopeCycles(it) },
                        onKeepScreenOnChange = { vm.setKeepScreenOn(it) },
                        onCalibrateClick = { vm.calibrateEnvironment() },
                        onRecordClick = { startRecordingWithPermissionCheck() },
                        onStopEarlyClick = { vm.stopRecordingEarly() },
                        onResetSessionClick = {
                            reportDisplayMode = null
                            vm.resetSessionMeasurements()
                        },
                        onOpenReportClick = { currentTab = AppTab.REPORT },
                        onArchiveBowlClick = { showSaveDialog = true }
                    )
                }

                AppTab.REPORT -> {
                    val chosenPair = when (reportDisplayMode) {
                        ExcitationMode.PERCUSSION -> percussionSession
                        ExcitationMode.RIMMING -> rimmingSession
                        null -> null
                    }
                    val activeAnalysis = chosenPair?.first
                        ?: selectedBowl?.percussionAnalysis
                        ?: selectedBowl?.rimmingAnalysis
                        ?: latestAnalysis
                    val activeReport = chosenPair?.second
                        ?: selectedBowl?.qualityReport
                        ?: latestQualityReport

                    if (activeAnalysis != null && activeReport != null) {
                        AcousticReportScreen(
                            analysis = activeAnalysis,
                            qualityReport = activeReport,
                            strictness = strictness,
                            onStrictnessChange = { vm.setEvaluationStrictness(it) },
                            percussionResult = percussionSession,
                            rimmingResult = rimmingSession,
                            combinedEvaluation = combinedEvaluation,
                            oscilloscopeCycles = oscilloscopeCycles,
                            onCyclesChange = { vm.setOscilloscopeCycles(it) },
                            onSelectModeReport = { mode ->
                                reportDisplayMode = mode
                            },
                            selectedCertificateTemplate = selectedCertificateTemplate,
                            onCertificateTemplateChange = { vm.setCertificateTemplate(it) },
                            onExportPdfClick = {
                                if (selectedBowl != null) {
                                    vm.previewCertificatePdf(selectedBowl!!)
                                } else {
                                    vm.previewCurrentSessionCertificatePdf()
                                }
                            },
                            onPrintCertificateClick = {
                                printCertificateDirectly(
                                    scope = scope,
                                    context = context,
                                    vm = vm,
                                    bowl = selectedBowl,
                                    template = selectedCertificateTemplate
                                )
                            },
                            onArchiveBowlClick = { showSaveDialog = true }
                        )
                    } else {
                        EmptyPlaceholderScreen(
                            title = "Nessun Report Acustico Disponibile",
                            subtitle = "Avvia una rilevazione in Analisi oppure seleziona una campana dal Catalogo."
                        )
                    }
                }

                AppTab.CATALOG -> {
                    CatalogScreen(
                        bowls = bowls,
                        onSelectBowl = { bowl ->
                            reportDisplayMode = null
                            vm.selectBowl(bowl)
                            currentTab = AppTab.REPORT
                        },
                        onReanalyzeBowl = { bowl ->
                            reportDisplayMode = null
                            vm.reanalyzeExistingBowl(bowl)
                            currentTab = AppTab.REPORT
                        },
                        onExportPdf = { bowl -> vm.previewCertificatePdf(bowl) },
                        onExportCatalogPdf = { vm.previewCatalogPdf() },
                        onPrintCatalogPdf = {
                            printCatalogDirectly(
                                scope = scope,
                                context = context,
                                vm = vm,
                                bowls = bowls
                            )
                        },
                        onExportCsv = { vm.shareCsvCatalog() },
                        onExportZip = { vm.shareZipBackup() },
                        onImportJsonClick = {
                            importJsonLauncher.launch(arrayOf("application/json", "text/*"))
                        }
                    )
                }

                AppTab.SETS -> {
                    CompatibilityAndSetScreen(
                        bowls = bowls,
                        matrix = matrix,
                        pairResult = pairComparison,
                        designedSet = designedSet,
                        onComparePair = { a, b -> vm.compareTwoBowls(a, b) },
                        onDesignSet = { count, tuning -> vm.generateHarmonicSet(count, tuning) },
                        onExportSetPdf = { setDesign -> vm.previewHarmonicSetPdf(setDesign) },
                        onExportMatrixCsv = { mat -> vm.shareMatrixCsv(mat) },
                        onExportSetJson = { setDesign -> vm.shareDesignedSetJson(setDesign) }
                    )
                }

                AppTab.GUIDE -> {
                    ParametricGuideScreen()
                }
            }
        }
    }

    if (showSaveDialog) {
        SaveBowlDialog(
            initialPhotoPaths = selectedBowl?.photoPaths ?: emptyList(),
            onPhotoError = { vm.reportErrorMessage(it) },
            onDismiss = { showSaveDialog = false },
            onConfirmSave = { name, diam, height, weight, rim, typology, age, alloy, craft, origin, era, purchase, estVal, category, notes, photoPaths ->
                vm.saveBowlToCatalog(
                    name = name,
                    diameterMm = diam,
                    heightMm = height,
                    weightGrams = weight,
                    rimThicknessMm = rim,
                    typology = typology,
                    ageCategory = age,
                    alloy = alloy,
                    craftsmanship = craft,
                    origin = origin,
                    era = era,
                    purchasePrice = purchase,
                    estimatedValue = estVal,
                    category = category,
                    notes = notes,
                    photoPaths = photoPaths
                )
                showSaveDialog = false
            }
        )
    }

    previewPdfState?.let { (pdfFile, title) ->
        PdfPreviewDialog(
            title = title,
            pdfFile = pdfFile,
            onDismiss = { vm.closePdfPreview() },
            onShareClick = { targetFile -> vm.shareExistingPdfFile(targetFile, title) },
            onPrintClick = { targetFile ->
                launchPdfPrintJob(
                    context = context,
                    pdfFile = targetFile,
                    documentName = title,
                    onError = { errMsg -> vm.reportErrorMessage(errMsg) }
                )
            }
        )
    }
}
