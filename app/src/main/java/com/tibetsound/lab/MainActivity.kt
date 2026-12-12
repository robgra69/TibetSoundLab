package com.tibetsound.lab

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tibetsound.lab.data.local.BowlUsageCategory
import com.tibetsound.lab.domain.scoring.AlloyType
import com.tibetsound.lab.domain.scoring.CraftsmanshipType
import com.tibetsound.lab.ui.screens.AcousticReportScreen
import com.tibetsound.lab.ui.screens.AnalyzerScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                TibetSoundMainApp()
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
    ) { granted -> hasAudioPerm = granted }

    LaunchedEffect(Unit) {
        if (!hasAudioPerm) permLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    val liveSpectrum by vm.analyzer.liveSpectrum.collectAsStateWithLifecycle()
    val liveRmsDb by vm.analyzer.liveRmsDb.collectAsStateWithLifecycle()
    val noiseFloorDb by vm.noiseFloorDb.collectAsStateWithLifecycle()
    val isCalibrating by vm.isCalibrating.collectAsStateWithLifecycle()
    val isRecording by vm.isRecording.collectAsStateWithLifecycle()
    val latestAnalysis by vm.latestAnalysis.collectAsStateWithLifecycle()
    val latestReport by vm.latestQualityReport.collectAsStateWithLifecycle()
    val bowls by vm.catalogBowls.collectAsStateWithLifecycle()
    val selectedBowl by vm.selectedBowlForReport.collectAsStateWithLifecycle()
    val comparison by vm.pairComparison.collectAsStateWithLifecycle()

    var showSaveDialog by remember { mutableStateOf(false) }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Mic, null) },
                    label = { Text("Analisi") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Assessment, null) },
                    label = { Text("Report") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Inventory, null) },
                    label = { Text("Catalogo") }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.CompareArrows, null) },
                    label = { Text("Confronto") }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (selectedTab) {
                0 -> AnalyzerScreen(
                    liveSpectrum = liveSpectrum,
                    liveRmsDb = liveRmsDb,
                    noiseFloorDb = noiseFloorDb,
                    isCalibrating = isCalibrating,
                    isRecording = isRecording,
                    onCalibrateClick = {
                        if (hasAudioPerm) vm.calibrateEnvironment()
                        else permLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    onRecordClick = {
                        if (hasAudioPerm) {
                            vm.startRecordingAnalysis()
                            selectedTab = 1
                        } else permLauncher.launch(Manifest.permission.RECORD_AUDIO)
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
                                horizontalArrangement = Arrangement.End
                            ) {
                                FilledTonalButton(onClick = { showSaveDialog = true }) {
                                    Icon(Icons.Default.Save, null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Salva in Catalogo")
                                }
                            }
                            AcousticReportScreen(
                                analysis = ac,
                                qualityReport = rep,
                                onExportPdfClick = {
                                    val bowl = selectedBowl
                                    if (bowl != null) vm.sharePdfCertificate(bowl)
                                    else showSaveDialog = true
                                }
                            )
                        }
                    } else {
                        Box(modifier = Modifier.fillMaxSize().padding(24.dp)) {
                            Text("Registra una campana nella scheda Analisi oppure seleziona un elemento dal Catalogo.")
                        }
                    }
                }

                2 -> {
                    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Catalogo (${bowls.size})", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { vm.shareCsvCatalog() }) { Text("CSV") }
                                OutlinedButton(onClick = { vm.shareZipBackup() }) { Text("ZIP") }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(bowls) { b ->
                                ElevatedCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            vm.selectBowl(b)
                                            selectedTab = 1
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp).fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column {
                                            Text("${b.catalogCode} - ${b.name}", fontWeight = FontWeight.Bold)
                                            Text("Ø ${b.diameterMm.toInt()} mm | ${b.weightGrams.toInt()} g | € ${b.estimatedValueEur}")
                                        }
                                        Badge { Text("${b.totalQualityScore}/100") }
                                    }
                                }
                            }
                        }
                    }
                }

                3 -> {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Confronto Armonico Multi-Campana", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        if (bowls.size < 2) {
                            Text("Salva almeno 2 campane in catalogo per verificare compatibilità armonica e battimenti.")
                        } else {
                            Button(onClick = { vm.compareTwoBowls(bowls[0], bowls[1]) }) {
                                Text("Confronta ultime due campane (${bowls[0].name} vs ${bowls[1].name})")
                            }
                            comparison?.let { res ->
                                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("Consonanza: ${res.consonanceScore}/100", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                        Text("Intervallo: ${res.intervalDescription}")
                                        Text(res.therapeuticRecommendation)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSaveDialog) {
        SaveBowlDialog(
            onDismiss = { showSaveDialog = false },
            onConfirm = { name, diam, weight, valEur ->
                vm.saveBowlToCatalog(
                    name = name,
                    diameterMm = diam,
                    heightMm = diam * 0.45,
                    weightGrams = weight,
                    rimThicknessMm = 3.5,
                    alloy = AlloyType.SEVEN_METALS_BRONZE,
                    craftsmanship = CraftsmanshipType.HAND_HAMMERED,
                    origin = "Kathmandu, Nepal",
                    era = "Contemporanea",
                    purchasePrice = valEur * 0.7,
                    estimatedValue = valEur,
                    category = BowlUsageCategory.SOUND_HEALING,
                    notes = ""
                )
                showSaveDialog = false
            }
        )
    }
}

@Composable
private fun SaveBowlDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, Double, Double, Double) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var diam by remember { mutableStateOf("210") }
    var weight by remember { mutableStateOf("1150") }
    var valueEur by remember { mutableStateOf("220") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Scheda Campana") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nome / Descrizione") })
                OutlinedTextField(value = diam, onValueChange = { diam = it }, label = { Text("Diametro (mm)") })
                OutlinedTextField(value = weight, onValueChange = { weight = it }, label = { Text("Peso (g)") })
                OutlinedTextField(value = valueEur, onValueChange = { valueEur = it }, label = { Text("Valutazione (€)") })
            }
        },
        confirmButton = {
            Button(onClick = {
                onConfirm(
                    name,
                    diam.toDoubleOrNull() ?: 200.0,
                    weight.toDoubleOrNull() ?: 1000.0,
                    valueEur.toDoubleOrNull() ?: 150.0
                )
            }) { Text("Salva") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annulla") }
        }
    )
}
