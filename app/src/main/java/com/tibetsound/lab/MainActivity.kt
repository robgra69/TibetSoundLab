package com.tibetsound.lab

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tibetsound.lab.ui.components.PdfPreviewDialog
import com.tibetsound.lab.ui.screens.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            TibetSoundTheme {
                TibetSoundLabAppRoot()
            }
        }
    }
}

@Composable
fun TibetSoundTheme(content: @Composable () -> Unit) {
    val scheme = lightColorScheme(
        primary = Color(0xFF8D5B23),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFF6E3C5),
        onPrimaryContainer = Color(0xFF2B1700),
        secondary = Color(0xFF4A635D),
        secondaryContainer = Color(0xFFCCE8E0),
        tertiary = Color(0xFF6B5778),
        tertiaryContainer = Color(0xFFF2DAFF),
        background = Color(0xFFFAF8F5),
        surface = Color(0xFFFAF8F5)
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TibetSoundLabAppRoot(vm: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val activity = context as? ComponentActivity

    var currentTab by remember { mutableIntStateOf(0) }
    var showSaveDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val jsonImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            vm.importCatalogFromJsonUri(uri)
        }
    }

    val telemetry by vm.analyzer.liveTelemetry.collectAsState()
    val liveRmsDb by vm.analyzer.liveRmsDb.collectAsState()
    val noiseFloorDb by vm.noiseFloorDb.collectAsState()
    val selectedMode by vm.selectedExcitationMode.collectAsState()
    val preferredTuning by vm.preferredTuning.collectAsState()
    val strictness by vm.evaluationStrictness.collectAsState()
    val testDurationSec by vm.testDurationSec.collectAsState()
    val manualDurationEnabled by vm.manualDurationEnabled.collectAsState()
    val autoStopOnMinThreshold by vm.autoStopOnMinThreshold.collectAsState()
    val minSilenceThresholdDb by vm.minSilenceThresholdDb.collectAsState()
    val minSilenceHoldSec by vm.minSilenceHoldSec.collectAsState()
    val oscilloscopeCycles by vm.oscilloscopeCycles.collectAsState()
    val keepScreenOn by vm.keepScreenOn.collectAsState()
    val isCalibrating by vm.isCalibrating.collectAsState()
    val isRecording by vm.isRecording.collectAsState()
    val latestAnalysis by vm.latestAnalysis.collectAsState()
    val latestQuality by vm.latestQualityReport.collectAsState()
    val percussionSession by vm.percussionSessionResult.collectAsState()
    val rimmingSession by vm.rimmingSessionResult.collectAsState()
    val combinedEvaluation by vm.combinedEvaluation.collectAsState()
    val catalogBowls by vm.catalogBowls.collectAsState()
    val compatibilityMatrix by vm.fullCompatibilityMatrix.collectAsState()
    val pairComparison by vm.pairComparison.collectAsState()
    val designedSet by vm.designedSet.collectAsState()
    val previewPdfState by vm.previewPdfState.collectAsState()
    val statusMessage by vm.statusMessage.collectAsState()

    DisposableEffect(keepScreenOn, isRecording) {
        val window = activity?.window
        if (keepScreenOn || isRecording) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose { }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            vm.startRecordingAnalysis { currentTab = 1 }
        }
    }

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            vm.clearMessage()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = currentTab == 0,
                    onClick = { currentTab = 0 },
                    icon = { Icon(Icons.Default.GraphicEq, contentDescription = null) },
                    label = { Text("Analisi") }
                )
                NavigationBarItem(
                    selected = currentTab == 1,
                    onClick = { currentTab = 1 },
                    icon = { Icon(Icons.Default.Assessment, contentDescription = null) },
                    label = { Text("Report") }
                )
                NavigationBarItem(
                    selected = currentTab == 2,
                    onClick = { currentTab = 2 },
                    icon = { Icon(Icons.Default.Inventory2, contentDescription = null) },
                    label = { Text("Catalogo") }
                )
                NavigationBarItem(
                    selected = currentTab == 3,
                    onClick = { currentTab = 3 },
                    icon = { Icon(Icons.Default.Hub, contentDescription = null) },
                    label = { Text("Set & Accordi") }
                )
                NavigationBarItem(
                    selected = currentTab == 4,
                    onClick = { currentTab = 4 },
                    icon = { Icon(Icons.Default.MenuBook, contentDescription = null) },
                    label = { Text("Guida") }
                )
            }
        },
        floatingActionButton = {
            if (currentTab == 1 && latestAnalysis != null) {
                ExtendedFloatingActionButton(
                    onClick = { showSaveDialog = true },
                    icon = { Icon(Icons.Default.Save, contentDescription = null) },
                    text = { Text("Salva Campana") }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when (currentTab) {
                0 -> AnalyzerScreen(
                    telemetry = telemetry,
                    liveRmsDb = liveRmsDb,
                    noiseFloorDb = noiseFloorDb,
                    selectedMode = selectedMode,
                    preferredTuning = preferredTuning,
                    strictness = strictness,
                    testDurationSec = testDurationSec,
                    oscilloscopeCycles = oscilloscopeCycles,
                    keepScreenOn = keepScreenOn,
                    hasPercussionDone = percussionSession != null,
                    hasRimmingDone = rimmingSession != null,
                    isCalibrating = isCalibrating,
                    isRecording = isRecording,
                    latestAnalysis = latestAnalysis,
                    onModeChange = vm::setExcitationMode,
                    onTuningChange = vm::setPreferredTuning,
                    onStrictnessChange = vm::setEvaluationStrictness,
                    onDurationChange = vm::setTestDurationSec,
                    onCyclesChange = vm::setOscilloscopeCycles,
                    onKeepScreenOnChange = vm::setKeepScreenOn,
                    onCalibrateClick = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                            == PackageManager.PERMISSION_GRANTED
                        ) {
                            vm.calibrateEnvironment()
                        } else {
                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    onRecordClick = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                            == PackageManager.PERMISSION_GRANTED
                        ) {
                            vm.startRecordingAnalysis { currentTab = 1 }
                        } else {
                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    onStopEarlyClick = vm::stopRecordingEarly,
                    onResetSessionClick = vm::resetSessionMeasurements,
                    manualDurationEnabled = manualDurationEnabled,
                    autoStopOnMinThreshold = autoStopOnMinThreshold,
                    minSilenceThresholdDb = minSilenceThresholdDb,
                    minSilenceHoldSec = minSilenceHoldSec,
                    onManualDurationChange = vm::setManualDurationEnabled,
                    onAutoStopMinThresholdChange = vm::setAutoStopOnMinThreshold,
                    onMinThresholdConfigChange = vm::setMinThresholdConfig
                )

                1 -> {
                    val ac = latestAnalysis
                    val qr = latestQuality
                    if (ac != null && qr != null) {
                        AcousticReportScreen(
                            analysis = ac,
                            qualityReport = qr,
                            strictness = strictness,
                            onStrictnessChange = vm::setEvaluationStrictness,
                            percussionResult = percussionSession,
                            rimmingResult = rimmingSession,
                            combinedEvaluation = combinedEvaluation,
                            oscilloscopeCycles = oscilloscopeCycles,
                            onCyclesChange = vm::setOscilloscopeCycles,
                            onSelectModeReport = { mode ->
                                if (mode == com.tibetsound.lab.dsp.ExcitationMode.PERCUSSION) {
                                    percussionSession?.let {
                                        vm.setExcitationMode(mode)
                                    }
                                } else {
                                    rimmingSession?.let {
                                        vm.setExcitationMode(mode)
                                    }
                                }
                            },
                            onExportPdfClick = {
                                vm.previewCurrentSessionCertificatePdf()
                            }
                        )
                    } else {
                        EmptyPlaceholderScreen(
                            title = "Nessun Report Disponibile",
                            subtitle = "Avvia una rilevazione nella scheda Analisi (Percussione e/o Sfregamento) per generare la scheda spettrale."
                        )
                    }
                }

                2 -> CatalogScreen(
                    bowls = catalogBowls,
                    onSelectBowl = { bowl ->
                        vm.selectBowl(bowl)
                        currentTab = 1
                    },
                    onReanalyzeBowl = vm::reanalyzeExistingBowl,
                    onExportPdf = vm::previewCertificatePdf,
                    onExportCatalogPdf = vm::previewCatalogPdf,
                    onExportCsv = vm::shareCsvCatalog,
                    onExportZip = vm::shareZipBackup,
                    onImportJsonClick = {
                        jsonImportLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    }
                )

                3 -> CompatibilityAndSetScreen(
                    bowls = catalogBowls,
                    matrix = compatibilityMatrix,
                    pairResult = pairComparison,
                    designedSet = designedSet,
                    onComparePair = vm::compareTwoBowls,
                    onDesignSet = vm::generateHarmonicSet,
                    onExportSetPdf = vm::previewHarmonicSetPdf,
                    onExportMatrixCsv = vm::shareMatrixCsv,
                    onExportSetJson = vm::shareDesignedSetJson
                )

                4 -> ParametricGuideScreen()
            }
        }
    }

    previewPdfState?.let { (pdfFile, title) ->
        PdfPreviewDialog(
            pdfFile = pdfFile,
            title = title,
            onDismiss = vm::closePdfPreview,
            onShareOrPrintClick = { file ->
                vm.shareExistingPdfFile(file, title)
            }
        )
    }

    if (showSaveDialog) {
        SaveBowlDialog(
            onDismiss = { showSaveDialog = false },
            onConfirmSave = { name, diam, height, weight, rim, typology, ageCategory, alloy, craft, origin, era, price, estVal, cat, notes ->
                vm.saveBowlToCatalog(
                    name = name,
                    diameterMm = diam,
                    heightMm = height,
                    weightGrams = weight,
                    rimThicknessMm = rim,
                    typology = typology,
                    ageCategory = ageCategory,
                    alloy = alloy,
                    craftsmanship = craft,
                    origin = origin,
                    era = era,
                    purchasePrice = price,
                    estimatedValue = estVal,
                    category = cat,
                    notes = notes
                )
                showSaveDialog = false
            }
        )
    }
}
