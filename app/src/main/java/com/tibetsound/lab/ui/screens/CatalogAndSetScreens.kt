package com.tibetsound.lab.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tibetsound.lab.data.local.BowlAgeCategory
import com.tibetsound.lab.data.local.BowlTypology
import com.tibetsound.lab.data.local.BowlUsageCategory
import com.tibetsound.lab.data.local.SingingBowlEntity
import com.tibetsound.lab.domain.comparator.CompatibilityMatrixReport
import com.tibetsound.lab.domain.comparator.HarmonicSetDesignResult
import com.tibetsound.lab.domain.comparator.PairCompatibilityResult
import com.tibetsound.lab.domain.scoring.AlloyType
import com.tibetsound.lab.domain.scoring.CraftsmanshipType
import com.tibetsound.lab.dsp.TuningReference
import com.tibetsound.lab.ui.components.BowlPhotoSelectorSection
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln

private val CardDarkBg = Color(0xFF141B22)
private val GoldAccent = Color(0xFFD4AF37)
private val AmberLight = Color(0xFFFFD54F)

@Composable
fun EmptyPlaceholderScreen(
    title: String,
    subtitle: String
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        ElevatedCard(
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.GraphicEq,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun CatalogScreen(
    bowls: List<SingingBowlEntity>,
    onSelectBowl: (SingingBowlEntity) -> Unit,
    onReanalyzeBowl: (SingingBowlEntity) -> Unit,
    onExportPdf: (SingingBowlEntity) -> Unit,
    onExportCatalogPdf: () -> Unit = {},
    onPrintCatalogPdf: () -> Unit = onExportCatalogPdf,
    onExportCsv: () -> Unit,
    onExportZip: () -> Unit,
    onImportJsonClick: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var filterAge by remember { mutableStateOf<BowlAgeCategory?>(null) }

    val filteredBowls = remember(bowls, searchQuery, filterAge) {
        bowls.filter { b ->
            val matchesQuery = searchQuery.isBlank() ||
                b.name.contains(searchQuery, ignoreCase = true) ||
                b.catalogCode.contains(searchQuery, ignoreCase = true) ||
                b.bowlTypology.label.contains(searchQuery, ignoreCase = true)
            val matchesAge = filterAge == null || b.ageCategory == filterAge
            matchesQuery && matchesAge
        }
    }

    val totalValue = remember(bowls) { bowls.sumOf { it.estimatedValueEur } }
    val avgScore = remember(bowls) {
        if (bowls.isNotEmpty()) bowls.map { it.totalQualityScore }.average() else 0.0
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = CardDarkBg,
                border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "ARCHIVIO STRUMENTALE",
                                style = MaterialTheme.typography.labelSmall,
                                color = GoldAccent,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Collezione Campane (${bowls.size})",
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Media: ${String.format(Locale.US, "%.1f", avgScore)}/100",
                                style = MaterialTheme.typography.labelMedium,
                                color = AmberLight,
                                fontWeight = FontWeight.Bold
                            )
                            if (totalValue > 0.0) {
                                Text(
                                    text = "Valore: € ${String.format(Locale.ITALY, "%.0f", totalValue)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFCFD8DC)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onExportCatalogPdf,
                            enabled = bowls.isNotEmpty(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Anteprima",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        Button(
                            onClick = onPrintCatalogPdf,
                            enabled = bowls.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GoldAccent,
                                contentColor = Color(0xFF1A1405)
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Stampa",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = onExportCsv,
                            enabled = bowls.isNotEmpty(),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("CSV", color = Color.White, style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = onExportZip,
                            enabled = bowls.isNotEmpty(),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Backup ZIP", color = Color.White, style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = onImportJsonClick,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Importa JSON", color = AmberLight, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        if (bowls.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Cerca per codice, nome o tipologia...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Pulisci")
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = filterAge == null,
                            onClick = { filterAge = null },
                            label = { Text("Tutte (${bowls.size})") }
                        )
                        BowlAgeCategory.entries.forEach { age ->
                            FilterChip(
                                selected = filterAge == age,
                                onClick = { filterAge = if (filterAge == age) null else age },
                                label = { Text(age.label) }
                            )
                        }
                    }
                }
            }
        }

        if (filteredBowls.isEmpty()) {
            item {
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (bowls.isEmpty()) "Nessuna campana in catalogo" else "Nessun risultato trovato",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (bowls.isEmpty()) {
                                "Esegui un'analisi nella prima scheda e premi 'Salva Campana' nel Report per archiviare lo strumento."
                            } else {
                                "Prova a modificare il filtro di ricerca."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(filteredBowls, key = { it.id }) { bowl ->
                CatalogBowlCard(
                    bowl = bowl,
                    onOpenReport = { onSelectBowl(bowl) },
                    onReanalyze = { onReanalyzeBowl(bowl) },
                    onPreviewPdf = { onExportPdf(bowl) }
                )
            }
        }
    }
}

@Composable
private fun CatalogBowlCard(
    bowl: SingingBowlEntity,
    onOpenReport: () -> Unit,
    onReanalyze: () -> Unit,
    onPreviewPdf: () -> Unit
) {
    val ac = bowl.percussionAnalysis ?: bowl.rimmingAnalysis
    val f0NoteText = ac?.let {
        val note = if (it.preferredReference == TuningReference.HZ_432) it.noteName432 else it.noteName440
        "${String.format(Locale.US, "%.1f", it.fundamentalHz)} Hz ($note)"
    } ?: "Nessuna misura DSP"

    ElevatedCard(
        onClick = onOpenReport,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${bowl.catalogCode}  •  ${bowl.bowlTypology.label} (${bowl.ageCategory.label})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = bowl.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "${bowl.totalQualityScore}/100",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Ø ${String.format(Locale.US, "%.0f", bowl.diameterMm)} mm",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "F0: $f0NoteText",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold
                )
                if (bowl.estimatedValueEur > 0.0) {
                    Text(
                        text = "€ ${String.format(Locale.ITALY, "%.0f", bowl.estimatedValueEur)}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onPreviewPdf,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Certificato PDF", style = MaterialTheme.typography.labelSmall)
                }
                OutlinedButton(
                    onClick = onReanalyze,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Rianalizza", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
fun CompatibilityAndSetScreen(
    bowls: List<SingingBowlEntity>,
    matrix: CompatibilityMatrixReport?,
    pairResult: PairCompatibilityResult?,
    designedSet: HarmonicSetDesignResult?,
    onComparePair: (SingingBowlEntity, SingingBowlEntity) -> Unit,
    onDesignSet: (Int, TuningReference?) -> Unit,
    onExportSetPdf: (HarmonicSetDesignResult) -> Unit,
    onExportMatrixCsv: (CompatibilityMatrixReport) -> Unit,
    onExportSetJson: (HarmonicSetDesignResult) -> Unit
) {
    var selectedBowlA by remember(bowls) { mutableStateOf(bowls.firstOrNull()) }
    var selectedBowlB by remember(bowls) { mutableStateOf(bowls.getOrNull(1)) }
    var targetSetCount by remember { mutableIntStateOf(5) }
    var setTuningFilter by remember { mutableStateOf<TuningReference?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = CardDarkBg,
            border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "ARMONIA & ACCOPPIAMENTO",
                    style = MaterialTheme.typography.labelSmall,
                    color = GoldAccent,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Confronto Coppie e Progettazione Set",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Analizza gli intervalli armonici tra due campane o genera un set equilibrato dalla collezione.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFB0BEC5)
                )
            }
        }

        if (bowls.size < 2) {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Salva almeno 2 campane in Catalogo per confrontare gli intervalli armonici e progettare set.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }
            return@Column
        }

        ElevatedCard(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "1. Confronto Armonico tra Due Campane",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )

                Text("Campana A:", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    bowls.take(4).forEach { b ->
                        FilterChip(
                            selected = selectedBowlA?.id == b.id,
                            onClick = { selectedBowlA = b },
                            label = { Text(b.catalogCode, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Text("Campana B:", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    bowls.take(4).forEach { b ->
                        FilterChip(
                            selected = selectedBowlB?.id == b.id,
                            onClick = { selectedBowlB = b },
                            label = { Text(b.catalogCode, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Button(
                    onClick = {
                        val a = selectedBowlA
                        val b = selectedBowlB
                        if (a != null && b != null && a.id != b.id) {
                            onComparePair(a, b)
                        }
                    },
                    enabled = selectedBowlA != null && selectedBowlB != null && selectedBowlA?.id != selectedBowlB?.id,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.CompareArrows, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Calcola Compatibilità Coppia")
                }

                pairResult?.let {
                    val acA = selectedBowlA?.percussionAnalysis ?: selectedBowlA?.rimmingAnalysis
                    val acB = selectedBowlB?.percussionAnalysis ?: selectedBowlB?.rimmingAnalysis
                    HorizontalDivider()
                    if (acA != null && acB != null && acA.fundamentalHz > 0.0 && acB.fundamentalHz > 0.0) {
                        val fLow = minOf(acA.fundamentalHz, acB.fundamentalHz)
                        val fHigh = maxOf(acA.fundamentalHz, acB.fundamentalHz)
                        val ratio = fHigh / fLow
                        val diffHz = abs(acA.fundamentalHz - acB.fundamentalHz)
                        val cents = 1200.0 * ln(ratio) / ln(2.0)

                        Text(
                            text = "Rapporto: ${String.format(Locale.US, "%.2f", ratio)}x  •  Δf: ${String.format(Locale.US, "%.2f", diffHz)} Hz (${String.format(Locale.US, "%.0f", cents)} cents)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = when {
                                diffHz in 0.5..8.0 -> "Battimento binaurale attivo (${String.format(Locale.US, "%.2f", diffHz)} Hz): ideale per induzione alfa/theta e risonanza somatica."
                                abs(ratio - 1.5) < 0.04 -> "Intervallo di Quinta Giusta (~3:2): massima consonanza armonica e apertura."
                                abs(ratio - 2.0) < 0.05 -> "Intervallo di Ottava (2:1): fusione timbrica profonda e rinforzo della fondamentale."
                                abs(ratio - 1.333) < 0.04 -> "Intervallo di Quarta Giusta (~4:3): equilibrio tonale stabile e distensivo."
                                else -> "Complementarità timbrica su fasce spettrali distinte (${String.format(Locale.US, "%.1f", fLow)} Hz ↔ ${String.format(Locale.US, "%.1f", fHigh)} Hz)."
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        Text(
                            text = "Confronto registrato tra ${selectedBowlA?.catalogCode} e ${selectedBowlB?.catalogCode}.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        ElevatedCard(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "2. Compositore Automatico Set Armonico",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )

                Text("Numero campane nel set:", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(3, 4, 5, 7).forEach { n ->
                        FilterChip(
                            selected = targetSetCount == n,
                            onClick = { targetSetCount = n },
                            label = { Text("$n campane") }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = setTuningFilter == null,
                        onClick = { setTuningFilter = null },
                        label = { Text("Tutti") }
                    )
                    FilterChip(
                        selected = setTuningFilter == TuningReference.HZ_432,
                        onClick = { setTuningFilter = TuningReference.HZ_432 },
                        label = { Text("432 Hz") }
                    )
                    FilterChip(
                        selected = setTuningFilter == TuningReference.HZ_440,
                        onClick = { setTuningFilter = TuningReference.HZ_440 },
                        label = { Text("440 Hz") }
                    )
                }

                Button(
                    onClick = { onDesignSet(targetSetCount, setTuningFilter) },
                    enabled = bowls.size >= 3,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Genera Set Armonico Ottimale")
                }

                designedSet?.let { setRes ->
                    HorizontalDivider()
                    Text(
                        text = "Set Selezionato (${setRes.selectedBowls.size} strumenti):",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    setRes.selectedBowls.forEachIndexed { idx, b ->
                        val ac = b.percussionAnalysis ?: b.rimmingAnalysis
                        val f0Str = ac?.let {
                            val note = if (it.preferredReference == TuningReference.HZ_432) it.noteName432 else it.noteName440
                            "${String.format(Locale.US, "%.1f", it.fundamentalHz)} Hz ($note)"
                        } ?: "--"
                        Text(
                            text = "${idx + 1}. ${b.catalogCode} • ${b.name} — $f0Str",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onExportSetPdf(setRes) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Anteprima PDF Set", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = { onExportSetJson(setRes) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Esporta JSON", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        matrix?.let { mat ->
            OutlinedButton(
                onClick = { onExportMatrixCsv(mat) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Esporta Matrice Compatibilità Completa (CSV)")
            }
        }
    }
}

@Composable
fun SaveBowlDialog(
    initialPhotoPaths: List<String> = emptyList(),
    onPhotoError: (String) -> Unit = {},
    onDismiss: () -> Unit,
    onConfirmSave: (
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
        notes: String,
        photoPaths: List<String>
    ) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var diameterText by remember { mutableStateOf("210") }
    var heightText by remember { mutableStateOf("95") }
    var weightText by remember { mutableStateOf("1100") }
    var rimText by remember { mutableStateOf("3.5") }
    var selectedTypology by remember { mutableStateOf(BowlTypology.THADOBATI) }
    var selectedAge by remember { mutableStateOf(BowlAgeCategory.ANTICA) }
    var selectedAlloy by remember { mutableStateOf(AlloyType.SEVEN_METALS_BRONZE) }
    var selectedCraft by remember { mutableStateOf(CraftsmanshipType.HAND_HAMMERED) }
    var origin by remember { mutableStateOf("Nepal / Himalaya") }
    var era by remember { mutableStateOf("") }
    var purchasePriceText by remember { mutableStateOf("0") }
    var estimatedValueText by remember { mutableStateOf("0") }
    var selectedCategory by remember { mutableStateOf(BowlUsageCategory.entries.first()) }
    var notes by remember { mutableStateOf("") }
    var photoPaths by remember(initialPhotoPaths) { mutableStateOf(initialPhotoPaths) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Archivia Campana in Catalogo", fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Denominazione / Nome Campana") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                BowlPhotoSelectorSection(
                    photoPaths = photoPaths,
                    onPhotosChanged = { photoPaths = it },
                    onError = onPhotoError
                )

                Text("Epoca:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BowlAgeCategory.entries.forEach { age ->
                        FilterChip(
                            selected = selectedAge == age,
                            onClick = { selectedAge = age },
                            label = { Text(age.label) }
                        )
                    }
                }

                Text("Tipologia:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BowlTypology.entries.take(4).forEach { typ ->
                        FilterChip(
                            selected = selectedTypology == typ,
                            onClick = { selectedTypology = typ },
                            label = { Text(typ.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                if (BowlTypology.entries.size > 4) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BowlTypology.entries.drop(4).forEach { typ ->
                            FilterChip(
                                selected = selectedTypology == typ,
                                onClick = { selectedTypology = typ },
                                label = { Text(typ.label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = diameterText,
                        onValueChange = { diameterText = it },
                        label = { Text("Diametro Ø (mm)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = heightText,
                        onValueChange = { heightText = it },
                        label = { Text("Altezza (mm)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = weightText,
                        onValueChange = { weightText = it },
                        label = { Text("Peso (g)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = rimText,
                        onValueChange = { rimText = it },
                        label = { Text("Bordo (mm)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = purchasePriceText,
                        onValueChange = { purchasePriceText = it },
                        label = { Text("Costo (€)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = estimatedValueText,
                        onValueChange = { estimatedValueText = it },
                        label = { Text("Valore (€)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Note organologiche") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val diam = diameterText.replace(',', '.').toDoubleOrNull() ?: 210.0
                    val height = heightText.replace(',', '.').toDoubleOrNull() ?: (diam * 0.45)
                    val weight = weightText.replace(',', '.').toDoubleOrNull() ?: 1100.0
                    val rim = rimText.replace(',', '.').toDoubleOrNull() ?: 3.5
                    val purchase = purchasePriceText.replace(',', '.').toDoubleOrNull() ?: 0.0
                    val estVal = estimatedValueText.replace(',', '.').toDoubleOrNull() ?: 0.0

                    onConfirmSave(
                        name.trim(),
                        diam,
                        height,
                        weight,
                        rim,
                        selectedTypology,
                        selectedAge,
                        selectedAlloy,
                        selectedCraft,
                        origin.trim(),
                        era.trim(),
                        purchase,
                        estVal,
                        selectedCategory,
                        notes.trim(),
                        photoPaths
                    )
                }
            ) {
                Text("Salva in Catalogo")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annulla")
            }
        }
    )
}
