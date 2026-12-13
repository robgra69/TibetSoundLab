package com.tibetsound.lab

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tibetsound.lab.data.local.BowlAgeCategory
import com.tibetsound.lab.data.local.BowlTypology
import com.tibetsound.lab.data.local.BowlUsageCategory
import com.tibetsound.lab.data.local.SingingBowlEntity
import com.tibetsound.lab.domain.comparator.CompatibilityMatrixReport
import com.tibetsound.lab.domain.comparator.HarmonicSetDesignResult
import com.tibetsound.lab.domain.comparator.PairCompatibilityResult
import com.tibetsound.lab.domain.scoring.AlloyType
import com.tibetsound.lab.domain.scoring.CraftsmanshipType
import com.tibetsound.lab.dsp.ExcitationMode
import com.tibetsound.lab.dsp.TuningReference
import com.tibetsound.lab.ui.screens.AcousticReportScreen
import com.tibetsound.lab.ui.screens.AnalyzerScreen
import com.tibetsound.lab.ui.screens.ParametricGuideScreen

private val AppColorScheme = darkColorScheme(
    primary = Color(0xFFD4AF37),
    onPrimary = Color(0xFF1A1405),
    primaryContainer = Color(0xFF3E3012),
    onPrimaryContainer = Color(0xFFF5E6B8),
    secondary = Color(0xFF4DD0E1),
    onSecondary = Color(0xFF002024),
    secondaryContainer = Color(0xFF16383E),
    onSecondaryContainer = Color(0xFFB2EBF2),
    tertiary = Color(0xFF81C784),
    onTertiary = Color(0xFF0B260D),
    tertiaryContainer = Color(0xFF1B3A1E),
    onTertiaryContainer = Color(0xFFC8E6C9),
    background = Color(0xFF0D1318),
    surface = Color(0xFF131A21),
    surfaceVariant = Color(0xFF1E2832)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = AppColorScheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    TibetSoundMainApp()
                }
            }
        }
    }
}

@Composable
fun TibetSoundMainApp(vm: MainViewModel = viewModel()) {
    val context = LocalContext.current
    var hasAudioPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioPerm = granted
    }

    val jsonImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importCatalogFromJsonUri(uri)
    }

    LaunchedEffect(Unit) {
        if (!hasAudioPerm) permLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    val liveTelemetry by vm.analyzer.liveTelemetry.collectAsStateWithLifecycle()
    val liveRmsDb by vm.analyzer.liveRmsDb.collectAsStateWithLifecycle()
    val noiseFloorDb by vm.noiseFloorDb.collectAsStateWithLifecycle()
    val selectedMode by vm.selectedExcitationMode.collectAsStateWithLifecycle()
    val preferredTuning by vm.preferredTuning.collectAsStateWithLifecycle()
    val strictness by vm.evaluationStrictness.collectAsStateWithLifecycle()
    val testDurationSec by vm.testDurationSec.collectAsStateWithLifecycle()
    val oscilloscopeCycles by vm.oscilloscopeCycles.collectAsStateWithLifecycle()
    val keepScreenOn by vm.keepScreenOn.collectAsStateWithLifecycle()

    val isCalibrating by vm.isCalibrating.collectAsStateWithLifecycle()
    val isRecording by vm.isRecording.collectAsStateWithLifecycle()
    val latestAnalysis by vm.latestAnalysis.collectAsStateWithLifecycle()
    val latestReport by vm.latestQualityReport.collectAsStateWithLifecycle()
    val percussionRes by vm.percussionSessionResult.collectAsStateWithLifecycle()
    val rimmingRes by vm.rimmingSessionResult.collectAsStateWithLifecycle()
    val combinedEval by vm.combinedEvaluation.collectAsStateWithLifecycle()

    val bowls by vm.catalogBowls.collectAsStateWithLifecycle()
    val selectedBowl by vm.selectedBowlForReport.collectAsStateWithLifecycle()
    val comparison by vm.pairComparison.collectAsStateWithLifecycle()
    val fullMatrix by vm.fullCompatibilityMatrix.collectAsStateWithLifecycle()
    val designedSet by vm.designedSet.collectAsStateWithLifecycle()
    val statusMessage by vm.statusMessage.collectAsStateWithLifecycle()

    DisposableEffect(keepScreenOn) {
        val window = (context as? Activity)?.window
        if (keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    var showSaveDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusMessage) {
        statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearMessage()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF10161C)) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Mic, null) },
                    label = { Text("Analisi", maxLines = 1) }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Assessment, null) },
                    label = { Text("Report", maxLines = 1) }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Inventory, null) },
                    label = { Text("Catalogo", maxLines = 1) }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.CompareArrows, null) },
                    label = { Text("Set", maxLines = 1) }
                )
                NavigationBarItem(
                    selected = selectedTab == 4,
                    onClick = { selectedTab = 4 },
                    icon = { Icon(Icons.Default.MenuBook, null) },
                    label = { Text("Guida", maxLines = 1) }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (selectedTab) {
                0 -> AnalyzerScreen(
                    telemetry = liveTelemetry,
                    liveRmsDb = liveRmsDb,
                    noiseFloorDb = noiseFloorDb,
                    selectedMode = selectedMode,
                    preferredTuning = preferredTuning,
                    strictness = strictness,
                    testDurationSec = testDurationSec,
                    oscilloscopeCycles = oscilloscopeCycles,
                    keepScreenOn = keepScreenOn,
                    hasPercussionDone = percussionRes != null,
                    hasRimmingDone = rimmingRes != null,
                    isCalibrating = isCalibrating,
                    isRecording = isRecording,
                    latestAnalysis = latestAnalysis,
                    onModeChange = { vm.setExcitationMode(it) },
                    onTuningChange = { vm.setPreferredTuning(it) },
                    onStrictnessChange = { vm.setEvaluationStrictness(it) },
                    onDurationChange = { vm.setTestDurationSec(it) },
                    onCyclesChange = { vm.setOscilloscopeCycles(it) },
                    onKeepScreenOnChange = { vm.setKeepScreenOn(it) },
                    onCalibrateClick = {
                        if (hasAudioPerm) vm.calibrateEnvironment()
                        else permLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    onRecordClick = {
                        if (hasAudioPerm) {
                            vm.startRecordingAnalysis()
                        } else {
                            permLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    onStopEarlyClick = {
                        vm.stopRecordingEarly()
                    },
                    onResetSessionClick = {
                        vm.resetSessionMeasurements()
                    }
                )

                1 -> {
                    val ac = latestAnalysis
                    val rep = latestReport
                    if (ac != null && rep != null) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                            ) {
                                if (percussionRes == null || rimmingRes == null) {
                                    val missingMode = if (percussionRes == null) {
                                        ExcitationMode.PERCUSSION
                                    } else {
                                        ExcitationMode.RIMMING
                                    }
                                    OutlinedButton(onClick = {
                                        vm.setExcitationMode(missingMode)
                                        selectedTab = 0
                                    }) {
                                        Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = "Testa \${missingMode.label.substringAfter(") ")}",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                                FilledTonalButton(onClick = { showSaveDialog = true }) {
                                    Icon(Icons.Default.Save, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Cataloga", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            AcousticReportScreen(
                                analysis = ac,
                                qualityReport = rep,
                                strictness = strictness,
                                onStrictnessChange = { vm.setEvaluationStrictness(it) },
                                percussionResult = percussionRes,
                                rimmingResult = rimmingRes,
                                combinedEvaluation = combinedEval,
                                oscilloscopeCycles = oscilloscopeCycles,
                                onCyclesChange = { vm.setOscilloscopeCycles(it) },
                                onSelectModeReport = { mode ->
                                    val target = if (mode == ExcitationMode.PERCUSSION) {
                                        percussionRes
                                    } else {
                                        rimmingRes
                                    }
                                    val currentBowl = selectedBowl
                                    if (target != null && currentBowl != null) {
                                        val updated = currentBowl.copy(
                                            percussionAnalysis = if (mode == ExcitationMode.PERCUSSION) target.first else currentBowl.percussionAnalysis,
                                            rimmingAnalysis = if (mode == ExcitationMode.RIMMING) target.first else currentBowl.rimmingAnalysis,
                                            qualityReport = target.second
                                        )
                                        vm.selectBowl(updated)
                                    }
                                },
                                onExportPdfClick = {
                                    val bowl = selectedBowl
                                    if (bowl != null) vm.sharePdfCertificate(bowl)
                                    else showSaveDialog = true
                                }
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Esegui una rilevazione in Percussione o Sfregamento nella scheda Analisi per generare il report.")
                        }
                    }
                }

                2 -> EnhancedCatalogScreen(
                    bowls = bowls,
                    onSelectBowl = { bowl ->
                        vm.selectBowl(bowl)
                        selectedTab = 1
                    },
                    onReanalyzeBowl = { vm.reanalyzeExistingBowl(it) },
                    onExportCsv = { vm.shareCsvCatalog() },
                    onExportZip = { vm.shareZipBackup() },
                    onImportJsonClick = {
                        jsonImportLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    }
                )

                3 -> HarmonicLabComparisonScreen(
                    bowls = bowls,
                    pairResult = comparison,
                    matrixReport = fullMatrix,
                    designedSet = designedSet,
                    onComparePair = { a, b -> vm.compareTwoBowls(a, b) },
                    onGenerateSet = { count, tuning -> vm.generateHarmonicSet(count, tuning) },
                    onExportMatrixCsv = { vm.shareMatrixCsv(it) },
                    onExportSetJson = { vm.shareDesignedSetJson(it) },
                    onExportSetPdf = { vm.shareHarmonicSetPdf(it) }
                )

                4 -> ParametricGuideScreen()
            }
        }
    }

    if (showSaveDialog) {
        SaveBowlDialog(
            onDismiss = { showSaveDialog = false },
            onConfirm = { name, diam, height, weight, rim, typology, ageCat, alloy, craft, origin, valEur, cat, notes ->
                vm.saveBowlToCatalog(
                    name = name,
                    diameterMm = diam,
                    heightMm = height,
                    weightGrams = weight,
                    rimThicknessMm = rim,
                    typology = typology,
                    ageCategory = ageCat,
                    alloy = alloy,
                    craftsmanship = craft,
                    origin = origin,
                    era = if (ageCat == BowlAgeCategory.ANTICA) "Antica" else "Nuova",
                    purchasePrice = valEur * 0.7,
                    estimatedValue = valEur,
                    category = cat,
                    notes = notes
                )
                showSaveDialog = false
            }
        )
    }
}

@Composable
private fun EnhancedCatalogScreen(
    bowls: List<SingingBowlEntity>,
    onSelectBowl: (SingingBowlEntity) -> Unit,
    onReanalyzeBowl: (SingingBowlEntity) -> Unit,
    onExportCsv: () -> Unit,
    onExportZip: () -> Unit,
    onImportJsonClick: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var tuningFilter by remember { mutableStateOf<TuningReference?>(null) }
    var ageFilter by remember { mutableStateOf<BowlAgeCategory?>(null) }
    var sortByFreq by remember { mutableStateOf(false) }

    val filteredBowls = remember(bowls, searchQuery, tuningFilter, ageFilter, sortByFreq) {
        bowls.filter { b ->
            val ac = b.percussionAnalysis ?: b.rimmingAnalysis
            val matchesQuery = searchQuery.isBlank() ||
                b.name.contains(searchQuery, ignoreCase = true) ||
                b.catalogCode.contains(searchQuery, ignoreCase = true) ||
                b.bowlTypology.label.contains(searchQuery, ignoreCase = true) ||
                (ac?.noteName440?.contains(searchQuery, ignoreCase = true) == true) ||
                (ac?.noteName432?.contains(searchQuery, ignoreCase = true) == true)
            val matchesTuning = tuningFilter == null || ac?.closerReference == tuningFilter
            val matchesAge = ageFilter == null || b.ageCategory == ageFilter
            matchesQuery && matchesTuning && matchesAge
        }.let { list ->
            if (sortByFreq) {
                list.sortedBy { (it.percussionAnalysis ?: it.rimmingAnalysis)?.fundamentalHz ?: Double.MAX_VALUE }
            } else {
                list.sortedByDescending { it.totalQualityScore }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Catalogo (${filteredBowls.size}/${bowls.size})",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(
                    onClick = onImportJsonClick,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Default.UploadFile, null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("JSON", style = MaterialTheme.typography.labelSmall)
                }
                OutlinedButton(
                    onClick = onExportCsv,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Default.TableChart, null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("CSV", style = MaterialTheme.typography.labelSmall)
                }
                OutlinedButton(
                    onClick = onExportZip,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Default.FolderZip, null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("ZIP", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Cerca per nome, tipologia (es. Jambati), codice o nota...") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                FilterChip(
                    selected = ageFilter == null,
                    onClick = { ageFilter = null },
                    label = { Text("Tutte") }
                )
            }
            item {
                FilterChip(
                    selected = ageFilter == BowlAgeCategory.ANTICA,
                    onClick = { ageFilter = BowlAgeCategory.ANTICA },
                    label = { Text("Antiche") }
                )
            }
            item {
                FilterChip(
                    selected = ageFilter == BowlAgeCategory.NUOVA,
                    onClick = { ageFilter = BowlAgeCategory.NUOVA },
                    label = { Text("Nuove") }
                )
            }
            item {
                FilterChip(
                    selected = tuningFilter == TuningReference.HZ_432,
                    onClick = {
                        tuningFilter = if (tuningFilter == TuningReference.HZ
