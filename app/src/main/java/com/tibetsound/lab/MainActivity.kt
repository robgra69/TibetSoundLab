package com.tibetsound.lab

import android.content.Intent
import android.net.Uri
import android.os.Bundle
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tibetsound.lab.data.local.SingingBowlEntity
import com.tibetsound.lab.domain.comparator.CompatibilityMatrixReport
import com.tibetsound.lab.domain.comparator.HarmonicSetDesignResult
import com.tibetsound.lab.domain.comparator.PairCompatibilityResult
import com.tibetsound.lab.dsp.TuningReference
import com.tibetsound.lab.ui.components.PdfPreviewDialog
import com.tibetsound.lab.ui.screens.AcousticReportScreen
import com.tibetsound.lab.ui.screens.AnalyzerScreen
import com.tibetsound.lab.ui.screens.CatalogScreen
import com.tibetsound.lab.ui.screens.CompatibilityAndSetScreen
import com.tibetsound.lab.ui.screens.EmptyPlaceholderScreen
import com.tibetsound.lab.ui.screens.ParametricGuideScreen
import com.tibetsound.lab.ui.screens.SaveBowlDialog
import kotlinx.coroutines.launch
import java.io.File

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
                    TibetSoundMainScreen()
                }
            }
        }
    }
}

@Composable
private fun TibetSoundMainScreen(
    vm: MainViewModel = viewModel()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val uiState by vm.uiState.collectAsState()
    val bowls by vm.bowls.collectAsState()

    var currentTab by remember { mutableStateOf(AppTab.ANALYZER) }
    var selectedTabIndex by remember { mutableIntStateOf(0) }
    var showSaveDialog by remember { mutableStateOf(false) }

    var previewPdfFile by remember { mutableStateOf<File?>(null) }
    var previewPdfTitle by remember { mutableStateOf("Anteprima PDF") }

    var pairResult by remember { mutableStateOf<PairCompatibilityResult?>(null) }
    var matrixReport by remember { mutableStateOf<CompatibilityMatrixReport?>(null) }
    var designedSet by remember { mutableStateOf<HarmonicSetDesignResult?>(null) }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            vm.importBowlsFromJson(uri) { msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
            }
        }
    }

    fun openPdfPreview(title: String, file: File?) {
        if (file != null && file.exists()) {
            previewPdfTitle = title
            previewPdfFile = file
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("Impossibile generare il file PDF.")
            }
        }
    }

    fun sharePdfFile(file: File) {
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Condividi PDF"))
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
                AppTab.entries.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = currentTab == tab,
                        onClick = {
                            currentTab = tab
                            selectedTabIndex = index
                        },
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
                        uiState = uiState,
                        onStartPercussion = { vm.startRecording(isPercussion = true) },
                        onStopPercussion = { vm.stopRecording() },
                        onStartRimming = { vm.startRecording(isPercussion = false) },
                        onStopRimming = { vm.stopRecording() },
                        onOpenReport = {
                            currentTab = AppTab.REPORT
                            selectedTabIndex = AppTab.REPORT.ordinal
                        }
                    )
                }

                AppTab.REPORT -> {
                    val activeBowl = uiState.selectedBowl
                    if (activeBowl != null || uiState.latestPercussion != null || uiState.latestRimming != null) {
                        AcousticReportScreen(
                            bowl = activeBowl,
                            percussion = activeBowl?.percussionAnalysis ?: uiState.latestPercussion,
                            rimming = activeBowl?.rimmingAnalysis ?: uiState.latestRimming,
                            onSaveBowlClick = { showSaveDialog = true },
                            onExportPdfClick = {
                                val target = activeBowl
                                if (target != null) {
                                    val pdf = vm.generateBowlCertificatePdf(target)
                                    openPdfPreview("Certificato ${target.catalogCode}", pdf)
                                } else {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Salva prima la campana in Catalogo per il certificato.")
                                    }
                                }
                            }
                        )
                    } else {
                        EmptyPlaceholderScreen(
                            title = "Nessun Report Acustico Disponibile",
                            subtitle = "Registra una percussione o una frizione nella scheda Analisi per visualizzare il report."
                        )
                    }
                }

                AppTab.CATALOG -> {
                    CatalogScreen(
                        bowls = bowls,
                        onSelectBowl = { bowl ->
                            vm.selectBowl(bowl)
                            currentTab = AppTab.REPORT
                            selectedTabIndex = AppTab.REPORT.ordinal
                        },
                        onReanalyzeBowl = { bowl ->
                            vm.selectBowl(bowl)
                            currentTab = AppTab.ANALYZER
                            selectedTabIndex = AppTab.ANALYZER.ordinal
                        },
                        onExportPdf = { bowl ->
                            val pdf = vm.generateBowlCertificatePdf(bowl)
                            openPdfPreview("Certificato ${bowl.catalogCode}", pdf)
                        },
                        onExportCatalogPdf = {
                            val pdf = vm.generateCatalogPdf(bowls)
                            openPdfPreview("Archivio Campane (${bowls.size})", pdf)
                        },
                        onExportCsv = {
                            vm.exportCatalogCsv { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            }
                        },
                        onExportZip = {
                            vm.exportBackupZip { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            }
                        },
                        onImportJsonClick = {
                            importJsonLauncher.launch(arrayOf("application/json", "text/*"))
                        }
                    )
                }

                AppTab.SETS -> {
                    CompatibilityAndSetScreen(
                        bowls = bowls,
                        matrix = matrixReport,
                        pairResult = pairResult,
                        designedSet = designedSet,
                        onComparePair = { a, b ->
                            pairResult = vm.comparePair(a, b)
                            matrixReport = vm.buildCompatibilityMatrix(bowls)
                        },
                        onDesignSet = { count, tuning: TuningReference? ->
                            designedSet = vm.designHarmonicSet(bowls, count, tuning)
                        },
                        onExportSetPdf = { setRes ->
                            val pdf = vm.generateHarmonicSetPdf(setRes)
                            openPdfPreview("Set Armonico (${setRes.selectedBowls.size})", pdf)
                        },
                        onExportMatrixCsv = { mat ->
                            vm.exportMatrixCsv(mat) { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            }
                        },
                        onExportSetJson = { setRes ->
                            vm.exportHarmonicSetJson(setRes) { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            }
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
        SaveBowlDialog(
            onDismiss = { showSaveDialog = false },
            onConfirmSave = { name, diam, height, weight, rim, typology, age, alloy, craft, origin, era, purchase, estVal, category, notes ->
                vm.saveCurrentAnalysisAsBowl(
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
                    purchasePriceEur = purchase,
                    estimatedValueEur = estVal,
                    usageCategory = category,
                    notes = notes
                ) { savedMsg ->
                    showSaveDialog = false
                    scope.launch { snackbarHostState.showSnackbar(savedMsg) }
                }
            }
        )
    }

    previewPdfFile?.let { pdf ->
        PdfPreviewDialog(
            title = previewPdfTitle,
            pdfFile = pdf,
            onDismiss = { previewPdfFile = null },
            onShare = { sharePdfFile(pdf) }
        )
    }
}
