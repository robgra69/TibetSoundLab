package com.tibetsound.lab

import android.Manifest
import android.app.Application
import android.content.ClipData
import android.content.Context
import android.content.Intent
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
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tibetsound.lab.ui.theme.TibetPalette
import com.tibetsound.lab.ui.theme.TibetSoundTheme
import androidx.core.content.FileProvider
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
import com.tibetsound.lab.data.local.SavedHarmonicSetEntity
import com.tibetsound.lab.data.local.SingingBowlEntity
import com.tibetsound.lab.domain.comparator.HarmonicSetDesignResult
import com.tibetsound.lab.dsp.ExcitationMode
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
private val GoldPrimary = Color(0xFFE8C166)
private val GoldLight = Color(0xFFF3D58D)
private val TextLight = Color(0xFFECEFF1)
private val TextMuted = Color(0xFFB0BEC5)

private enum class AppTab(
    val title: String,
    val icon: ImageVector
) {
    ANALYZER("Analisi", Icons.Default.GraphicEq),
    REPORT("Report", Icons.Default.Summarize),
    SETS("Set", Icons.Default.AutoAwesome),
    CATALOG("Catalogo", Icons.Default.LibraryMusic),
    GUIDE("Guida", Icons.Default.MenuBook)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TibetSoundTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(TibetPalette.AppBackground)
                ) {
                    TibetSoundRootApp()
                }
            }
        }
    }
}

@Composable
private fun AppHeader(currentTab: AppTab) {
    Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(TibetPalette.GoldLight, TibetPalette.Gold, TibetPalette.GoldDeep)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.GraphicEq,
                    contentDescription = null,
                    tint = Color(0xFF1A1405),
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Tibet Sound Lab",
                    style = MaterialTheme.typography.titleLarge,
                    color = TibetPalette.GoldLight,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = currentTab.title.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = TibetPalette.TextMuted,
                    letterSpacing = 2.sp
                )
            }
        }
        HorizontalDivider(color = TibetPalette.Hairline)
    }
}

private fun launchPdfShare(
    context: Context,
    pdfFile: File,
    subject: String,
    onError: (String) -> Unit
) {
    try {
        if (!pdfFile.exists() || pdfFile.length() == 0L) {
            onError("File PDF non disponibile per la condivisione.")
            return
        }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", pdfFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            clipData = ClipData.newRawUri(subject, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, subject))
    } catch (e: Exception) {
        onError("Impossibile aprire la condivisione: " + e.message)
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

        // Legge numero di pagine e orientamento reali del PDF (serve al servizio di stampa)
        var pdfPageCount = PrintDocumentInfo.PAGE_COUNT_UNKNOWN
        var isLandscape = false
        try {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                val renderer = android.graphics.pdf.PdfRenderer(pfd)
                try {
                    pdfPageCount = renderer.pageCount
                    if (pdfPageCount > 0) {
                        val page = renderer.openPage(0)
                        isLandscape = page.width > page.height
                        page.close()
                    }
                } finally {
                    renderer.close()
                }
            }
        } catch (_: Exception) {
            // si stampa comunque con conteggio pagine sconosciuto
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
                val info = PrintDocumentInfo.Builder(
                    if (documentName.endsWith(".pdf", ignoreCase = true)) documentName else "$documentName.pdf"
                )
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(pdfPageCount)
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
                        ParcelFileDescriptor.AutoCloseOutputStream(destination).use { output ->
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
        val mediaSize = if (isLandscape) {
            PrintAttributes.MediaSize.ISO_A4.asLandscape()
        } else {
            PrintAttributes.MediaSize.ISO_A4
        }
        printManager.print(
            documentName,
            adapter,
            PrintAttributes.Builder()
                .setMediaSize(mediaSize)
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                .build()
        )
    } catch (e: Exception) {
        onError("Impossibile avviare la stampa: " + e.message)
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

private fun printHarmonicSetDirectly(
    scope: CoroutineScope,
    context: Context,
    vm: MainViewModel,
    setDesign: HarmonicSetDesignResult
) {
    scope.launch(Dispatchers.IO) {
        try {
            val app = context.applicationContext as Application
            val exportDir = File(app.filesDir, "exports").apply { mkdirs() }
            val pdfFile = File(exportDir, "Protocollo_Set_${setDesign.targetCount}Campane.pdf")
            PdfCertificateGenerator.generateHarmonicSetCertificate(setDesign = setDesign, outputPdfFile = pdfFile)
            withContext(Dispatchers.Main) {
                launchPdfPrintJob(
                    context = context,
                    pdfFile = pdfFile,
                    documentName = "Protocollo Set Armonico (${setDesign.targetCount} campane)",
                    onError = { vm.reportErrorMessage(it) }
                )
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                vm.reportErrorMessage("Errore stampa protocollo set: " + e.message)
            }
        }
    }
}

private fun printSavedSetDirectly(
    scope: CoroutineScope,
    context: Context,
    vm: MainViewModel,
    savedSet: SavedHarmonicSetEntity
) {
    scope.launch(Dispatchers.IO) {
        try {
            val app = context.applicationContext as Application
            val exportDir = File(app.filesDir, "exports").apply { mkdirs() }
            val pdfFile = File(exportDir, "Protocollo_Set_${savedSet.setCode}.pdf")
            PdfCertificateGenerator.generateSavedSetProtocolPdf(savedSet = savedSet, outputPdfFile = pdfFile)
            withContext(Dispatchers.Main) {
                launchPdfPrintJob(
                    context = context,
                    pdfFile = pdfFile,
                    documentName = "Protocollo Set ${savedSet.setCode} — ${savedSet.name}",
                    onError = { vm.reportErrorMessage(it) }
                )
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                vm.reportErrorMessage("Errore stampa set salvato: " + e.message)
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
    val savedSets by vm.savedSets.collectAsState()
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
    val loadedSavedSet by vm.loadedSavedSet.collectAsState()
    val isDesigningSet by vm.isDesigningSet.collectAsState()
    val previewPdfState by vm.previewPdfState.collectAsState()
    val previewPhotoAvailable by vm.previewPhotoAvailable.collectAsState()
    val includeCertificatePhoto by vm.includeCertificatePhoto.collectAsState()
    val activePlayingWavPath by vm.activePlayingWavPath.collectAsState()
    val isPlayingSetSequence by vm.isPlayingSetSequence.collectAsState()
    val playingSetBowlId by vm.playingSetBowlId.collectAsState()
    val statusMessage by vm.statusMessage.collectAsState()

    val telemetry by vm.analyzer.liveTelemetry.collectAsState()
    val liveRmsDb by vm.analyzer.liveRmsDb.collectAsState()

    var currentTab by remember { mutableStateOf(AppTab.ANALYZER) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var bowlPendingFullEdit by remember { mutableStateOf<SingingBowlEntity?>(null) }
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
            vm.stopAudioPlayback()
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
        containerColor = Color.Transparent,
        contentColor = TextLight,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = { AppHeader(currentTab) },
        bottomBar = {
            Column {
            HorizontalDivider(color = TibetPalette.Hairline)
            NavigationBar(
                containerColor = Color(0xFF0F161D),
                contentColor = TextLight,
                tonalElevation = 0.dp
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
                            indicatorColor = Color(0x33E8C166),
                            unselectedIconColor = TextMuted,
                            unselectedTextColor = TextMuted
                        )
                    )
                }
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
                            onArchiveBowlClick = { showSaveDialog = true },
                            selectedBowl = selectedBowl,
                            onRenameBowl = { bowl, newName -> vm.renameBowlInCatalog(bowl, newName) },
                            onEditBowl = { bowl -> bowlPendingFullEdit = bowl },
                            activePlayingWavPath = activePlayingWavPath,
                            onTogglePlayWav = { path -> vm.togglePlayWav(path) }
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
                            importJsonLauncher.launch(arrayOf("application/zip", "application/json", "text/*", "application/octet-stream"))
                        },
                        onDeleteBowl = { bowl -> vm.deleteBowlFromCatalog(bowl) },
                        onRenameBowl = { bowl, newName -> vm.renameBowlInCatalog(bowl, newName) },
                        onEditBowl = { bowl -> bowlPendingFullEdit = bowl }
                    )
                }

                AppTab.SETS -> {
                    CompatibilityAndSetScreen(
                        bowls = bowls,
                        savedSets = savedSets,
                        loadedSavedSet = loadedSavedSet,
                        matrix = matrix,
                        pairResult = pairComparison,
                        designedSet = designedSet,
                        isDesigningSet = isDesigningSet,
                        onComparePair = { a, b -> vm.compareTwoBowls(a, b) },
                        onDesignSet = { count, tuning, levels, archetype, pinnedIds, excludedIds ->
                            vm.generateHarmonicSet(count, tuning, levels, archetype, pinnedIds, excludedIds)
                        },
                        onEvaluateCustomSet = { list, tuning -> vm.evaluateCustomHarmonicSet(list, tuning) },
                        onSaveSetToArchive = { setDesign, customName, customNotes, durationMin, overwriteSet, onSuccess ->
                            vm.saveSetToArchive(setDesign, customName, customNotes, durationMin, overwriteSet, onSuccess)
                        },
                        onDeleteSavedSet = { s -> vm.deleteSavedSetFromArchive(s) },
                        onLoadSavedSet = { s -> vm.loadSavedSetIntoComposer(s) },
                        onPreviewSavedSetPdf = { s -> vm.previewSavedSetPdf(s) },
                        onPrintSavedSetPdf = { s -> printSavedSetDirectly(scope, context, vm, s) },
                        onExportSetPdf = { setDesign -> vm.previewHarmonicSetPdf(setDesign) },
                        onPrintSetPdf = { setDesign -> printHarmonicSetDirectly(scope, context, vm, setDesign) },
                        onExportMatrixCsv = { mat -> vm.shareMatrixCsv(mat) },
                        onExportSetJson = { setDesign -> vm.shareDesignedSetJson(setDesign) },
                        activePlayingWavPath = activePlayingWavPath,
                        isPlayingSetSequence = isPlayingSetSequence,
                        playingSetBowlId = playingSetBowlId,
                        onTogglePlayWav = { path -> vm.togglePlayWav(path) },
                        onTogglePlaySet = { list, mode, descending, overlap ->
                            vm.togglePlayHarmonicSet(list, mode, descending, overlap)
                        }
                    )
                }

                AppTab.GUIDE -> {
                    ParametricGuideScreen()
                }
            }
        }
    }

    if (showSaveDialog) {
        val otherCodesForSave = bowls
            .filter { it.id != (selectedBowl?.id ?: -1L) }
            .map { it.catalogCode }
            .toSet()
        SaveBowlDialog(
            existingBowl = selectedBowl,
            existingCodes = otherCodesForSave,
            initialPhotoPaths = selectedBowl?.photoPaths ?: emptyList(),
            onPhotoError = { vm.reportErrorMessage(it) },
            onDismiss = { showSaveDialog = false },
            onConfirmSave = { catalogCode, name, diam, height, weight, rim, typology, age, alloy, craft, origin, era, purchase, estVal, category, notes, photoPaths ->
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
                    photoPaths = photoPaths,
                    catalogCode = catalogCode,
                    onSuccess = { showSaveDialog = false }
                )
            }
        )
    }


    bowlPendingFullEdit?.let { targetBowl ->
        val otherCodesForEdit = bowls
            .filter { it.id != targetBowl.id }
            .map { it.catalogCode }
            .toSet()
        SaveBowlDialog(
            existingBowl = targetBowl,
            existingCodes = otherCodesForEdit,
            initialPhotoPaths = targetBowl.photoPaths,
            onPhotoError = { vm.reportErrorMessage(it) },
            onDismiss = { bowlPendingFullEdit = null },
            onConfirmSave = { catalogCode, name, diam, height, weight, rim, typology, age, alloy, craft, origin, era, purchase, estVal, category, notes, photoPaths ->
                vm.updateArchivedBowlDetails(
                    existingBowl = targetBowl,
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
                    photoPaths = photoPaths,
                    catalogCode = catalogCode,
                    onSuccess = { bowlPendingFullEdit = null }
                )
            }
        )
    }

    previewPdfState?.let { (pdfFile, title) ->
        PdfPreviewDialog(
            title = title,
            pdfFile = pdfFile,
            showPhotoOption = previewPhotoAvailable,
            includePhoto = includeCertificatePhoto,
            onIncludePhotoChange = { vm.setIncludeCertificatePhoto(it) },
            onDismiss = { vm.closePdfPreview() },
            onShareClick = { targetFile ->
                launchPdfShare(
                    context = context,
                    pdfFile = targetFile,
                    subject = title,
                    onError = { errMsg -> vm.reportErrorMessage(errMsg) }
                )
            },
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
