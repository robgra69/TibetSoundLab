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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import java.util.Locale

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
                        if (hasAudioPerm) vm.startRecordingAnalysis()
                        else permLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    onStopEarlyClick = { vm.stopRecordingEarly() },
                    onResetSessionClick = { vm.resetSessionMeasurements() }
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
                                    val missingLabel = if (percussionRes == null) {
                                        "Testa Percussione"
                                    } else {
                                        "Testa Sfregamento"
                                    }
                                    OutlinedButton(onClick = {
                                        vm.setExcitationMode(missingMode)
                                        selectedTab = 0
                                    }) {
                                        Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(missingLabel, style = MaterialTheme.typography.labelSmall)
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
                                    val bowlNow = selectedBowl
                                    val percPair = percussionRes
                                    val rimPair = rimmingRes
                                    if (bowlNow != null) {
                                        val updatedBowl = when {
                                            mode == ExcitationMode.PERCUSSION && percPair != null ->
                                                bowlNow.copy(
                                                    percussionAnalysis = percPair.first,
                                                    qualityReport = percPair.second
                                                )
                                            mode == ExcitationMode.RIMMING && rimPair != null ->
                                                bowlNow.copy(
                                                    rimmingAnalysis = rimPair.first,
                                                    qualityReport = rimPair.second
                                                )
                                            else -> bowlNow
                                        }
                                        vm.selectBowl(updatedBowl)
                                    }
                                },
                                onExportPdfClick = {
                                    val bowlNow = selectedBowl
                                    if (bowlNow != null) vm.sharePdfCertificate(bowlNow)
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
                        tuningFilter = if (tuningFilter == TuningReference.HZ_432) null else TuningReference.HZ_432
                    },
                    label = { Text("432 Hz") }
                )
            }
            item {
                FilterChip(
                    selected = sortByFreq,
                    onClick = { sortByFreq = !sortByFreq },
                    label = { Text(if (sortByFreq) "Ord: Hz ↑" else "Ord: Score ↓") }
                )
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filteredBowls, key = { it.id }) { b ->
                val ac = b.percussionAnalysis ?: b.rimmingAnalysis
                val alloyShort = b.alloyType.label.substringBefore(" ")
                ElevatedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectBowl(b) }
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${b.catalogCode} -${b.name}",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Badge(containerColor = MaterialTheme.colorScheme.primary) {
                                Text(
                                    text = "\${b.totalQualityScore}/100",
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Text(
                            text = "Tipo: \${b.bowlTypology.label}  |  Epoca: ${b.ageCategory.label}  \vert{}$alloyShort",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )

                        if (ac != null) {
                            val hzStr = String.format(Locale.US, "%.2f", ac.fundamentalHz)
                            val c432 = String.format(Locale.US, "%+.0f", ac.centsDeviation432)
                            val c440 = String.format(Locale.US, "%+.0f", ac.centsDeviation440)
                            val rt60Str = String.format(Locale.US, "%.1f", ac.sustainRt60Sec)
                            val beatStr = String.format(Locale.US, "%.2f", ac.beatFrequencyHz)
                            val pitchLine = "Base: \$hzStr Hz | 432: ${ac.noteName432} (${c432}c) | 440: ${ac.noteName440} (${c440}c)"
                            val sustainLine = "RT60: \${rt60Str}s | Wha-Wha: $beatStr Hz \vert{} Parziali:${ac.partials.size}"
                            Text(
                                text = pitchLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = sustainLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val dimsLine = "Ø \${b.diameterMm.toInt()} mm | ${b.weightGrams.toInt()} g \vert{} €${b.estimatedValueEur.toInt()}"
                            Text(
                                text = dimsLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(
                                onClick = { onReanalyzeBowl(b) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Rianalizza", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HarmonicLabComparisonScreen(
    bowls: List<SingingBowlEntity>,
    pairResult: PairCompatibilityResult?,
    matrixReport: CompatibilityMatrixReport?,
    designedSet: HarmonicSetDesignResult?,
    onComparePair: (SingingBowlEntity, SingingBowlEntity) -> Unit,
    onGenerateSet: (Int, TuningReference?) -> Unit,
    onExportMatrixCsv: (CompatibilityMatrixReport) -> Unit,
    onExportSetJson: (HarmonicSetDesignResult) -> Unit,
    onExportSetPdf: (HarmonicSetDesignResult) -> Unit
) {
    var subTab by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Laboratorio Armonico & Set",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        TabRow(selectedTabIndex = subTab) {
            Tab(selected = subTab == 0, onClick = { subTab = 0 }, text = { Text("Coppia & Matrice") })
            Tab(selected = subTab == 1, onClick = { subTab = 1 }, text = { Text("Progetta Set (3-14)") })
        }

        if (bowls.size < 2) {
            Text(
                text = "Salva almeno 2 campane in catalogo per calcolare la matrice di compatibilità (almeno 3 per progettare un set armonico).",
                style = MaterialTheme.typography.bodyMedium
            )
            return@Column
        }

        when (subTab) {
            0 -> PairAndMatrixSubView(
                bowls = bowls,
                pairResult = pairResult,
                matrixReport = matrixReport,
                onComparePair = onComparePair,
                onExportMatrixCsv = onExportMatrixCsv
            )
            1 -> HarmonicSetBuilderSubView(
                availableCount = bowls.size,
                designedSet = designedSet,
                onGenerateSet = onGenerateSet,
                onExportSetJson = onExportSetJson,
                onExportSetPdf = onExportSetPdf
            )
        }
    }
}

@Composable
private fun PairAndMatrixSubView(
    bowls: List<SingingBowlEntity>,
    pairResult: PairCompatibilityResult?,
    matrixReport: CompatibilityMatrixReport?,
    onComparePair: (SingingBowlEntity, SingingBowlEntity) -> Unit,
    onExportMatrixCsv: (CompatibilityMatrixReport) -> Unit
) {
    var selectedA by remember(bowls) { mutableStateOf(bowls.first()) }
    var selectedB by remember(bowls) { mutableStateOf(bowls.getOrElse(1) { bowls.first() }) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Seleziona Campana A:", style = MaterialTheme.typography.labelLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(bowls) { b ->
                val f = (b.percussionAnalysis ?: b.rimmingAnalysis)?.fundamentalHz ?: 0.0
                FilterChip(
                    selected = selectedA.id == b.id,
                    onClick = { selectedA = b },
                    label = { Text("${b.name} (${f.toInt()} Hz)") }
                )
            }
        }

        Text("Seleziona Campana B:", style = MaterialTheme.typography.labelLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(bowls) { b ->
                val f = (b.percussionAnalysis ?: b.rimmingAnalysis)?.fundamentalHz ?: 0.0
                FilterChip(
                    selected = selectedB.id == b.id,
                    onClick = { selectedB = b },
                    label = { Text("${b.name} (${f.toInt()} Hz)") }
                )
            }
        }

        Button(
            onClick = { onComparePair(selectedA, selectedB) },
            enabled = selectedA.id != selectedB.id,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.CompareArrows, null)
            Spacer(Modifier.width(8.dp))
            Text("Analizza Compatibilità Coppia")
        }

        pairResult?.let { res ->
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${res.bowlAName} /${res.bowlBName}", fontWeight = FontWeight.Bold)
                        Text(
                            text = "\${res.consonanceScore}/100",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text("Intervallo: \${res.intervalDescription}", style = MaterialTheme.typography.bodySmall)
                    res.justIntonationMatch?.let { ji ->
                        Text(
                            text = "Intonazione Pura: \$ji",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    res.directBeatHz?.let { beat ->
                        val beatFormatted = String.format(Locale.US, "%.2f", beat)
                        Text(
                            text = "Battimento diretto: \$beatFormatted Hz",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Text(res.therapeuticRecommendation, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        matrixReport?.let { matrix ->
            val avgFormatted = String.format(Locale.US, "%.1f", matrix.averageConsonanceScore)
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Matrice Globale (${matrix.bowlNames.size}x${matrix.bowlNames.size})",
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Consonanza media: \$avgFormatted/100",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        OutlinedButton(onClick = { onExportMatrixCsv(matrix) }) {
                            Icon(Icons.Default.Download, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Esporta CSV")
                        }
                    }

                    Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        Column {
                            Row {
                                Box(modifier = Modifier.width(86.dp).padding(4.dp)) {
                                    Text("Hz", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                }
                                matrix.frequenciesHz.forEach { freq ->
                                    Box(
                                        modifier = Modifier.width(54.dp).padding(4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("\${freq.toInt()}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            for (i in matrix.bowlNames.indices) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(modifier = Modifier.width(86.dp).padding(4.dp)) {
                                        Text(
                                            text = "\${matrix.frequenciesHz
