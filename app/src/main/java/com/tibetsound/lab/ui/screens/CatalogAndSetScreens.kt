package com.tibetsound.lab.ui.screens

import com.tibetsound.lab.ui.components.LuxCard
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.StrokeCap
import com.tibetsound.lab.ui.theme.TechnicalNumericStyle
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import android.graphics.Typeface
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupProperties
import com.tibetsound.lab.data.local.BowlAgeCategory
import com.tibetsound.lab.data.local.BowlTypology
import com.tibetsound.lab.data.local.BowlUsageCategory
import com.tibetsound.lab.data.local.SingingBowlEntity
import com.tibetsound.lab.domain.comparator.CompatibilityMatrixReport
import com.tibetsound.lab.domain.comparator.HarmonicSetArchetype
import com.tibetsound.lab.domain.comparator.HarmonicSetDesignResult
import com.tibetsound.lab.domain.comparator.SetCharacteristicLevels
import com.tibetsound.lab.domain.comparator.PairCompatibilityResult
import com.tibetsound.lab.domain.scoring.AlloyType
import com.tibetsound.lab.domain.scoring.CraftsmanshipType
import com.tibetsound.lab.domain.scoring.EvaluationStrictness
import com.tibetsound.lab.domain.scoring.FiveAxisProfile
import com.tibetsound.lab.domain.scoring.QualityScorer
import com.tibetsound.lab.dsp.AudioAnalyzerEngine
import com.tibetsound.lab.dsp.ExcitationMode
import com.tibetsound.lab.dsp.TuningReference
import com.tibetsound.lab.ui.components.BowlPhotoSelectorSection
import androidx.compose.foundation.clickable
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import com.tibetsound.lab.data.local.SavedHarmonicSetEntity
import com.tibetsound.lab.domain.comparator.BodyPlacementZone
import com.tibetsound.lab.domain.comparator.BowlSetRoleInfo
import com.tibetsound.lab.domain.comparator.HarmonicComparator
import java.io.File
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin

private val CardDarkBg = Color(0xFF111822)
private val GoldAccent = Color(0xFFE8C166)
private val AmberLight = Color(0xFFF3D58D)
private val CyanAccent = Color(0xFF5CE1E6)
private val CoralAccent = Color(0xFFFF8A65)
private val DangerRed = Color(0xFFEF5350)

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
        LuxCard(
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
    onImportJsonClick: () -> Unit,
    onDeleteBowl: (SingingBowlEntity) -> Unit = {},
    onRenameBowl: (SingingBowlEntity, String) -> Unit = { _, _ -> },
    onEditBowl: (SingingBowlEntity) -> Unit = {}
) {
    var searchQuery by remember { mutableStateOf("") }
    var filterAge by remember { mutableStateOf<BowlAgeCategory?>(null) }
    var registerFilter by remember { mutableIntStateOf(0) } // 0 = Tutti, 1 = Gravi (<180Hz), 2 = Medie (180-340Hz), 3 = Acute (>340Hz)
    var selectedTypologies by remember { mutableStateOf<Set<BowlTypology>>(emptySet()) }
    var excludeTypologyMode by remember { mutableStateOf(false) }
    var bowlPendingDelete by remember { mutableStateOf<SingingBowlEntity?>(null) }
    var bowlPendingRename by remember { mutableStateOf<SingingBowlEntity?>(null) }
    var renameDraftText by remember { mutableStateOf("") }

    val filteredBowls = remember(bowls, searchQuery, filterAge, registerFilter, selectedTypologies, excludeTypologyMode) {
        val q = searchQuery.trim()
        bowls.filter { b ->
            val ac = b.percussionAnalysis ?: b.rimmingAnalysis
            val f0 = ac?.fundamentalHz ?: Double.MAX_VALUE
            val f0Str = ac?.let { String.format(Locale.US, "%.1f", it.fundamentalHz) } ?: ""
            val f1Str = ac?.takeIf { it.secondaryHz > 0.0 }?.let { String.format(Locale.US, "%.1f", it.secondaryHz) } ?: ""
            val n432 = ac?.noteName432 ?: ""
            val n440 = ac?.noteName440 ?: ""

            val matchesQuery = q.isBlank() ||
                b.name.contains(q, ignoreCase = true) ||
                b.catalogCode.contains(q, ignoreCase = true) ||
                b.bowlTypology.label.contains(q, ignoreCase = true) ||
                b.originRegion.contains(q, ignoreCase = true) ||
                f0Str.contains(q) ||
                f1Str.contains(q) ||
                n432.contains(q, ignoreCase = true) ||
                n440.contains(q, ignoreCase = true)
            val matchesAge = filterAge == null || b.ageCategory == filterAge
            val matchesRegister = when (registerFilter) {
                1 -> f0 < 180.0
                2 -> f0 in 180.0..340.0
                3 -> f0 > 340.0 && f0 < Double.MAX_VALUE
                else -> true
            }
            val matchesTypology = when {
                selectedTypologies.isEmpty() -> true
                excludeTypologyMode -> b.bowlTypology !in selectedTypologies
                else -> b.bowlTypology in selectedTypologies
            }
            matchesQuery && matchesAge && matchesRegister && matchesTypology
        }.sortedBy { b ->
            (b.percussionAnalysis ?: b.rimmingAnalysis)?.fundamentalHz ?: Double.MAX_VALUE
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
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Media: ${String.format(Locale.US, "%.1f", avgScore)}/100",
                                style = MaterialTheme.typography.labelMedium,
                                color = AmberLight,
                                fontWeight = FontWeight.Bold
                            )
                            if (totalValue > 0.0) {
                                Text(
                                    text = "Valore: € ${String.format(Locale.ITALY, "%.0f", totalValue)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFFCFD8DC),
                                    fontWeight = FontWeight.SemiBold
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
                            Text("Importa ZIP/JSON", color = AmberLight, style = MaterialTheme.typography.labelSmall)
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
                        placeholder = { Text("Cerca codice, nome, tipologia, Hz o nota...") },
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

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = filterAge == null,
                            onClick = { filterAge = null },
                            label = { Text("Tutte (${bowls.size})", style = MaterialTheme.typography.labelSmall) }
                        )
                        BowlAgeCategory.entries.forEach { age ->
                            FilterChip(
                                selected = filterAge == age,
                                onClick = { filterAge = if (filterAge == age) null else age },
                                label = { Text(age.label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            0 to "Tutti i registri",
                            1 to "Gravi (<180 Hz)",
                            2 to "Medie (180–340 Hz)",
                            3 to "Acute (>340 Hz)"
                        ).forEach { (regId, regLbl) ->
                            FilterChip(
                                selected = registerFilter == regId,
                                onClick = { registerFilter = if (registerFilter == regId && regId != 0) 0 else regId },
                                label = { Text(regLbl, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    // Filtro Tipologie con modalità Includi / Escludi
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (excludeTypologyMode) "Escludi tipologie:" else "Includi tipologie:",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (excludeTypologyMode) CoralAccent else AmberLight
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = !excludeTypologyMode,
                                onClick = { excludeTypologyMode = false },
                                label = { Text("Includi", style = MaterialTheme.typography.labelSmall) }
                            )
                            FilterChip(
                                selected = excludeTypologyMode,
                                onClick = { excludeTypologyMode = true },
                                label = { Text("Escludi", style = MaterialTheme.typography.labelSmall) }
                            )
                            if (selectedTypologies.isNotEmpty()) {
                                TextButton(
                                    onClick = { selectedTypologies = emptySet() },
                                    contentPadding = PaddingValues(horizontal = 6.dp)
                                ) {
                                    Text("Reset", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BowlTypology.entries.forEach { typ ->
                            val isSelected = typ in selectedTypologies
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    selectedTypologies = if (isSelected) {
                                        selectedTypologies - typ
                                    } else {
                                        selectedTypologies + typ
                                    }
                                },
                                label = {
                                    Text(
                                        text = if (excludeTypologyMode && isSelected) "✕ ${typ.label}" else typ.label,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        if (filteredBowls.isEmpty()) {
            item {
                LuxCard(modifier = Modifier.fillMaxWidth()) {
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
                                "Esegui un'analisi nella prima scheda e premi 'Archivia' per salvare lo strumento."
                            } else {
                                "Prova a modificare i filtri di ricerca o tipologia."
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
                    onPreviewPdf = { onExportPdf(bowl) },
                    onRequestRename = {
                        onEditBowl(bowl)
                    },
                    onRequestDelete = { bowlPendingDelete = bowl }
                )
            }
        }
    }

    bowlPendingRename?.let { target ->
        AlertDialog(
            onDismissRequest = { bowlPendingRename = null },
            title = { Text("Modifica Nome Campana", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Codice: ${target.catalogCode}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedTextField(
                        value = renameDraftText,
                        onValueChange = { renameDraftText = it },
                        label = { Text("Denominazione / Nome Campana") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (renameDraftText.isNotBlank()) {
                            onRenameBowl(target, renameDraftText.trim())
                            bowlPendingRename = null
                        }
                    },
                    enabled = renameDraftText.isNotBlank()
                ) {
                    Text("Salva Nome", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { bowlPendingRename = null }) {
                    Text("Annulla")
                }
            }
        )
    }

    bowlPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { bowlPendingDelete = null },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = DangerRed) },
            title = { Text("Eliminare definitivamente?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Stai per eliminare la campana \"${target.name}\" (${target.catalogCode}) dall'archivio. " +
                        "L'operazione è definitiva e non può essere annullata."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteBowl(target)
                        bowlPendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = Color.White)
                ) {
                    Text("Elimina", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { bowlPendingDelete = null }) {
                    Text("Annulla")
                }
            }
        )
    }
}


private data class NoteColorSpec(
    val fillColor: Color,
    val isSharp: Boolean
)

private fun resolveNoteColorSpec(bowl: SingingBowlEntity): NoteColorSpec? {
    val ac = bowl.percussionAnalysis ?: bowl.rimmingAnalysis ?: return null
    if (ac.fundamentalHz <= 0.0) return null
    val rawNote = if (ac.preferredReference == TuningReference.HZ_432) {
        ac.noteName432
    } else {
        ac.noteName440
    }
    val upper = rawNote.uppercase(Locale.US)
    val isSharp = upper.contains("#") || upper.contains("♯")
    val cleanToken = upper
        .replace(Regex("""[0-9+\-. cents]+$"""), "")
        .replace("#", "")
        .replace("♯", "")
        .replace("B", "")
        .trim()

    val baseColor = when {
        cleanToken.startsWith("DO") || cleanToken == "C" -> Color(0xFFE53935)   // Rosso (DO)
        cleanToken.startsWith("RE") || cleanToken == "D" -> Color(0xFFFB8C00)   // Arancio (RE)
        cleanToken.startsWith("MI") || cleanToken == "E" -> Color(0xFFFFEB3B)   // Giallo (MI)
        cleanToken.startsWith("FA") || cleanToken == "F" -> Color(0xFF66BB6A)   // Verde (FA)
        cleanToken.startsWith("SOL") || cleanToken == "G" -> Color(0xFFE3F2FD)  // Azzurro chiarissimo / Ghiaccio (SOL)
        cleanToken.startsWith("LA") || cleanToken == "A" -> Color(0xFF64B5F6)   // Blu (LA)
        cleanToken.startsWith("SI") || cleanToken == "B" -> Color(0xFFEC407A)   // Magenta / Rosa (SI)
        else -> return null
    }
    return NoteColorSpec(fillColor = baseColor, isSharp = isSharp)
}

@Composable
private fun NotePitchCircleBadge(
    spec: NoteColorSpec?,
    modifier: Modifier = Modifier
) {
    if (spec == null) return
    Canvas(modifier = modifier.size(15.dp)) {
        val rOuter = (size.minDimension / 2f) - 1.2.dp.toPx()
        drawCircle(
            color = spec.fillColor,
            radius = rOuter,
            center = center
        )
        drawCircle(
            color = Color.Black,
            radius = rOuter,
            center = center,
            style = Stroke(width = 1.4.dp.toPx())
        )
        if (spec.isSharp) {
            drawCircle(
                color = Color.Black,
                radius = rOuter * 0.36f,
                center = center
            )
        }
    }
}

@Composable
private fun CatalogBowlCard(
    bowl: SingingBowlEntity,
    onOpenReport: () -> Unit,
    onReanalyze: () -> Unit,
    onPreviewPdf: () -> Unit,
    onRequestRename: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val ac = bowl.percussionAnalysis ?: bowl.rimmingAnalysis
    val f0NoteText = ac?.let {
        val note = if (it.preferredReference == TuningReference.HZ_432) it.noteName432 else it.noteName440
        "${String.format(Locale.US, "%.1f", it.fundamentalHz)} Hz ($note)"
    } ?: "Nessuna misura DSP"
    val f1NoteText = ac?.takeIf { it.secondaryHz > 0.0 }?.let {
        val note1 = AudioAnalyzerEngine.formatFrequencyAsNote(it.secondaryHz, it.preferredReference, includeCents = false)
        "${String.format(Locale.US, "%.1f", it.secondaryHz)} Hz ($note1)"
    } ?: "--"
    val bioProfile = remember(bowl) {
        val existing = bowl.qualityReport.bioacousticProfile
        if (ac != null && (existing.somaticVibrationScore < 0 || existing.soundPenetrationScore < 0)) {
            QualityScorer.computeBioacousticProfile(
                acoustic = ac,
                diameterMm = bowl.diameterMm,
                weightGrams = bowl.weightGrams,
                totalScore = bowl.totalQualityScore,
                tier = bowl.qualityReport.qualityTier
            )
        } else {
            existing
        }
    }

    LuxCard(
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
                val noteSpec = remember(bowl) { resolveNoteColorSpec(bowl) }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${bowl.catalogCode}  •  ${bowl.bowlTypology.label} (${bowl.ageCategory.label})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = bowl.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        NotePitchCircleBadge(spec = noteSpec)
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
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
                    IconButton(
                        onClick = onRequestRename,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Modifica nome campana",
                            tint = AmberLight,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = onRequestDelete,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Elimina campana",
                            tint = DangerRed,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "F0: $f0NoteText",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "F1: $f1NoteText",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
                    text = "Vibr: ${bioProfile.somaticVibrationScore}/100  •  Penetr: ${bioProfile.soundPenetrationScore}/100",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = onRequestRename,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Modifica", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = onPreviewPdf,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("PDF", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = onReanalyze,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Rianalizza", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

private fun bowlToFiveAxisProfile(bowl: SingingBowlEntity): FiveAxisProfile {
    val ac = bowl.percussionAnalysis ?: bowl.rimmingAnalysis
    val rep = bowl.qualityReport
    if (ac != null && rep != null) {
        return QualityScorer.computeFiveAxisProfile(ac, rep)
    }
    return FiveAxisProfile(
        stability = (rep?.pitchStabilityScore ?: 65) / 10.0,
        sustain = (rep?.sustainBalanceScore ?: 65) / 10.0,
        harmonics = (rep?.modalRichnessScore ?: 65) / 10.0,
        depth = (ac?.soundDepthIndex ?: 55.0) / 10.0,
        power = if (ac != null) QualityScorer.computeSoundPowerOutOfTen(ac, rep?.strictnessLevel ?: EvaluationStrictness.PROFESSIONAL) else 6.0
    )
}

@Composable
private fun FiveAxisRadarChart(
    bowlsWithProfiles: List<Pair<SingingBowlEntity, FiveAxisProfile>>,
    colors: List<Color>,
    modifier: Modifier = Modifier
) {
    val axisLabels = listOf("Stabilità", "Sustain", "Armonici", "Profondità", "Potenza")
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0A0F14))
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(236.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(224.dp)) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val maxR = (minOf(size.width, size.height) / 2f) * 0.74f
                val labelR = maxR + 16.dp.toPx()
                val axes = 5

                // Griglia concentrica (2, 4, 6, 8, 10)
                for (ring in 1..5) {
                    val r = maxR * (ring / 5f)
                    val path = Path()
                    for (i in 0 until axes) {
                        val angle = (-PI / 2.0) + (2.0 * PI * i / axes)
                        val px = cx + (r * cos(angle)).toFloat()
                        val py = cy + (r * sin(angle)).toFloat()
                        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    }
                    path.close()
                    drawPath(
                        path = path,
                        color = Color.White.copy(alpha = if (ring == 5) 0.25f else 0.12f),
                        style = Stroke(width = 1.dp.toPx())
                    )
                }

                // Raggi degli assi + numeri di riferimento (1..5)
                val numberPaint = android.graphics.Paint().apply {
                    isAntiAlias = true
                    color = android.graphics.Color.parseColor("#FFD54F")
                    textSize = 12.dp.toPx()
                    textAlign = android.graphics.Paint.Align.CENTER
                    isFakeBoldText = true
                }
                val textYOffset = (numberPaint.descent() + numberPaint.ascent()) / 2f

                for (i in 0 until axes) {
                    val angle = (-PI / 2.0) + (2.0 * PI * i / axes)
                    val px = cx + (maxR * cos(angle)).toFloat()
                    val py = cy + (maxR * sin(angle)).toFloat()
                    drawLine(
                        color = Color.White.copy(alpha = 0.20f),
                        start = Offset(cx, cy),
                        end = Offset(px, py),
                        strokeWidth = 1.dp.toPx()
                    )

                    val lx = cx + (labelR * cos(angle)).toFloat()
                    val ly = cy + (labelR * sin(angle)).toFloat()
                    drawCircle(
                        color = Color(0xFF17212E),
                        radius = 10.dp.toPx(),
                        center = Offset(lx, ly)
                    )
                    drawCircle(
                        color = GoldAccent.copy(alpha = 0.65f),
                        radius = 10.dp.toPx(),
                        center = Offset(lx, ly),
                        style = Stroke(width = 1.dp.toPx())
                    )
                    drawContext.canvas.nativeCanvas.drawText(
                        "${i + 1}",
                        lx,
                        ly - textYOffset,
                        numberPaint
                    )
                }

                // Poligoni delle campane (1..3)
                bowlsWithProfiles.forEachIndexed { idx, (_, prof) ->
                    val col = colors[idx % colors.size]
                    val vals = listOf(prof.stability, prof.sustain, prof.harmonics, prof.depth, prof.power)
                    val poly = Path()
                    vals.forEachIndexed { i, v ->
                        val norm = (v / 10.0).coerceIn(0.05, 1.0).toFloat()
                        val angle = (-PI / 2.0) + (2.0 * PI * i / axes)
                        val px = cx + (maxR * norm * cos(angle)).toFloat()
                        val py = cy + (maxR * norm * sin(angle)).toFloat()
                        if (i == 0) poly.moveTo(px, py) else poly.lineTo(px, py)
                    }
                    poly.close()
                    drawPath(path = poly, color = col.copy(alpha = 0.22f))
                    drawPath(path = poly, color = col, style = Stroke(width = 2.2.dp.toPx()))
                }
            }
        }

        // Etichette assi su una sola riga
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            axisLabels.forEachIndexed { idx, lbl ->
                Text(
                    text = "${idx + 1}.$lbl",
                    fontSize = 10.sp,
                    maxLines = 1,
                    softWrap = false,
                    color = Color(0xFFB0BEC5)
                )
            }
        }

        // Legenda + punteggi sintetici
        bowlsWithProfiles.forEachIndexed { idx, (bowl, prof) ->
            val col = colors[idx % colors.size]
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(col)
                    )
                    Text(
                        text = "${bowl.catalogCode} (${bowl.name})",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
                Text(
                    text = "St:${String.format(Locale.US, "%.1f", prof.stability)} " +
                        "Su:${String.format(Locale.US, "%.1f", prof.sustain)} " +
                        "Ar:${String.format(Locale.US, "%.1f", prof.harmonics)} " +
                        "Pr:${String.format(Locale.US, "%.1f", prof.depth)} " +
                        "Po:${String.format(Locale.US, "%.1f", prof.power)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = col
                )
            }
        }
    }
}

@Composable
fun CompatibilityAndSetScreen(
    bowls: List<SingingBowlEntity>,
    savedSets: List<SavedHarmonicSetEntity> = emptyList(),
    loadedSavedSet: SavedHarmonicSetEntity? = null,
    matrix: CompatibilityMatrixReport?,
    pairResult: PairCompatibilityResult?,
    designedSet: HarmonicSetDesignResult?,
    isDesigningSet: Boolean = false,
    onComparePair: (SingingBowlEntity, SingingBowlEntity) -> Unit,
    onDesignSet: (Int, TuningReference?, SetCharacteristicLevels, HarmonicSetArchetype?, Set<Long>, Set<Long>) -> Unit,
    onEvaluateCustomSet: (List<SingingBowlEntity>, TuningReference?) -> Unit = { _, _ -> },
    onSaveSetToArchive: (HarmonicSetDesignResult, String, String, Int, SavedHarmonicSetEntity?, () -> Unit) -> Unit = { _, _, _, _, _, _ -> },
    onDeleteSavedSet: (SavedHarmonicSetEntity) -> Unit = {},
    onLoadSavedSet: (SavedHarmonicSetEntity) -> Unit = {},
    onPreviewSavedSetPdf: (SavedHarmonicSetEntity) -> Unit = {},
    onPrintSavedSetPdf: (SavedHarmonicSetEntity) -> Unit = {},
    onExportSetPdf: (HarmonicSetDesignResult) -> Unit,
    onPrintSetPdf: (HarmonicSetDesignResult) -> Unit = onExportSetPdf,
    onExportMatrixCsv: (CompatibilityMatrixReport) -> Unit,
    onExportSetJson: (HarmonicSetDesignResult) -> Unit,
    activePlayingWavPath: String? = null,
    isPlayingSetSequence: Boolean = false,
    playingSetBowlId: Long? = null,
    onTogglePlayWav: (String?) -> Unit = {},
    onTogglePlaySet: (List<SingingBowlEntity>, ExcitationMode, Boolean, Boolean) -> Unit = { _, _, _, _ -> }
) {
    val bowlsSortedByFreq = remember(bowls) {
        bowls.sortedBy { b ->
            (b.percussionAnalysis ?: b.rimmingAnalysis)?.fundamentalHz ?: Double.MAX_VALUE
        }
    }
    var activeSetSubTab by remember { mutableIntStateOf(0) } // 0 = Compositore Set, 1 = Archivio Set
    var radarSelectedIds by remember(bowlsSortedByFreq) {
        mutableStateOf(bowlsSortedByFreq.take(2).map { it.id })
    }
    var radarDropdownExpanded by remember { mutableStateOf(false) }
    var radarSearchQuery by remember { mutableStateOf("") }

    var pinnedDropdownExpanded by remember { mutableStateOf(false) }
    var pinnedSearchQuery by remember { mutableStateOf("") }
    var pinnedBowlIds by remember(bowls) { mutableStateOf<List<Long>>(emptyList()) }
    var excludedBowlIds by remember(bowls) { mutableStateOf<List<Long>>(emptyList()) }

    var manualSetDropdownExpanded by remember { mutableStateOf(false) }
    var manualSearchQuery by remember { mutableStateOf("") }

    var archetypeDropdownExpanded by remember { mutableStateOf(false) }
    var targetSetCount by remember { mutableIntStateOf(5) }
    var selectedArchetype by remember { mutableStateOf(HarmonicSetArchetype.TRIPLE_PHASE_PROGRESSIVE) }
    var characteristicLevels by remember { mutableStateOf(HarmonicSetArchetype.TRIPLE_PHASE_PROGRESSIVE.defaultLevels) }
    var showAdvancedLevels by remember { mutableStateOf(false) }
    var setTuningFilter by remember { mutableStateOf<TuningReference?>(null) }
    var manualSetMode by remember { mutableStateOf(false) }
    var manualSetSelectedIds by remember(bowls) { mutableStateOf<List<Long>>(emptyList()) }
    var showArchivePickerForSet by remember { mutableStateOf(false) }

    var sessionContextMode by remember {
        mutableStateOf(com.tibetsound.lab.domain.comparator.SessionContextMode.PERSONAL_BODY_AND_SPACE)
    }
    var groupFloorSessionMode by remember { mutableStateOf(false) }
    var showSaveSetDialog by remember { mutableStateOf(false) }
    var showProtocolDetails by remember { mutableStateOf(true) }

    val radarBowls = remember(bowls, radarSelectedIds) {
        radarSelectedIds.mapNotNull { id -> bowls.firstOrNull { it.id == id } }.take(3)
    }
    val radarColors = listOf(AmberLight, CyanAccent, CoralAccent)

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
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "ARMONIA, RADAR & ARCHIVIO SET",
                    style = MaterialTheme.typography.labelSmall,
                    color = GoldAccent,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Confronto Radar & Configuratore Set (${bowls.size} campane)",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Confronta fino a 3 campane sul grafico radar, progetta set fino a 12 campane su 6 livelli bioacustici e salva i protocolli nell'archivio dedicato.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFB0BEC5)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = activeSetSubTab == 0,
                        onClick = { activeSetSubTab = 0 },
                        label = {
                            Text(
                                text = "Compositore Set",
                                fontWeight = if (activeSetSubTab == 0) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        leadingIcon = {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = activeSetSubTab == 1,
                        onClick = { activeSetSubTab = 1 },
                        label = {
                            Text(
                                text = "Archivio Set (${savedSets.size})",
                                fontWeight = if (activeSetSubTab == 1) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        leadingIcon = {
                            Icon(Icons.Default.Bookmarks, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (activeSetSubTab == 1) {
            SavedSetsArchiveView(
                savedSets = savedSets,
                onLoadSet = { s ->
                    onLoadSavedSet(s)
                    activeSetSubTab = 0
                },
                onPreviewPdf = onPreviewSavedSetPdf,
                onPrintPdf = onPrintSavedSetPdf,
                onDeleteSet = onDeleteSavedSet
            )
            return@Column
        }

        if (bowls.isEmpty()) {
            LuxCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Archivia almeno 1 campana in Catalogo per visualizzare il grafico radar (almeno 2 per confronti e set).",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }
            return@Column
        }

        // SEZIONE 1: CONFRONTO 1-3 CAMPANE CON GRAFICO RADAR
        LuxCard(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "1. Confronto Visivo Radar (seleziona 1–3 campane)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )

                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            radarSearchQuery = ""
                            radarDropdownExpanded = true
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Seleziona campane per Radar (${radarSelectedIds.size}/3) — ord. per F0",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                            Icon(Icons.Default.ArrowDropDown, contentDescription = "Apri tendina campane")
                        }
                    }
                    PersistentMultiSelectBowlDropdown(
                        expanded = radarDropdownExpanded,
                        title = "Seleziona da 1 a 3 campane (ord. F0 crescente):",
                        bowlsSortedByFreq = bowlsSortedByFreq,
                        selectedIds = radarSelectedIds,
                        maxSelection = 3,
                        searchQuery = radarSearchQuery,
                        onSearchQueryChange = { radarSearchQuery = it },
                        onToggleBowl = { id ->
                            radarSelectedIds = if (id in radarSelectedIds) {
                                radarSelectedIds - id
                            } else if (radarSelectedIds.size < 3) {
                                radarSelectedIds + id
                            } else {
                                radarSelectedIds
                            }
                        },
                        onClearAll = { radarSelectedIds = emptyList() },
                        onConfirmClose = { radarDropdownExpanded = false }
                    )
                }

                if (radarBowls.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        radarBowls.forEach { b ->
                            val ac = b.percussionAnalysis ?: b.rimmingAnalysis
                            val hz = ac?.let { "${String.format(Locale.US, "%.1f", it.fundamentalHz)} Hz" } ?: "--"
                            FilterChip(
                                selected = true,
                                onClick = { radarSelectedIds = radarSelectedIds - b.id },
                                label = { Text("${b.catalogCode} ($hz) ✕", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                if (radarBowls.isNotEmpty()) {
                    val profiles = remember(radarBowls) {
                        radarBowls.map { it to bowlToFiveAxisProfile(it) }
                    }
                    FiveAxisRadarChart(
                        bowlsWithProfiles = profiles,
                        colors = radarColors
                    )
                }

                if (radarBowls.size == 2) {
                    Button(
                        onClick = { onComparePair(radarBowls[0], radarBowls[1]) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CompareArrows, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Analizza Compatibilità Coppia (${radarBowls[0].catalogCode} ↔ ${radarBowls[1].catalogCode})")
                    }

                    pairResult?.let {
                        val acA = radarBowls[0].percussionAnalysis ?: radarBowls[0].rimmingAnalysis
                        val acB = radarBowls[1].percussionAnalysis ?: radarBowls[1].rimmingAnalysis
                        HorizontalDivider()
                        if (acA != null && acB != null && acA.fundamentalHz > 0.0 && acB.fundamentalHz > 0.0) {
                            val fLow = minOf(acA.fundamentalHz, acB.fundamentalHz)
                            val fHigh = maxOf(acA.fundamentalHz, acB.fundamentalHz)
                            val ratio = fHigh / fLow
                            val diffHz = abs(acA.fundamentalHz - acB.fundamentalHz)
                            val cents = 1200.0 * ln(ratio) / ln(2.0)

                            Text(
                                text = "Compatibilità: ${it.consonanceScore}/100  •  Rapporto ${String.format(Locale.US, "%.2f", ratio)}x  •  Δf: ${String.format(Locale.US, "%.2f", diffHz)} Hz (${String.format(Locale.US, "%.0f", cents)}c)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = it.therapeuticRecommendation,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }

        // SEZIONE 2: COMPOSITORE SET ARMONICO (FINO A 9 CAMPANE)
        LuxCard(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "2. Compositore e Valutatore Set (fino a 12 campane)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = "Modalità Sessione (Personale vs Collettiva):",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = sessionContextMode == com.tibetsound.lab.domain.comparator.SessionContextMode.PERSONAL_BODY_AND_SPACE,
                        onClick = {
                            sessionContextMode = com.tibetsound.lab.domain.comparator.SessionContextMode.PERSONAL_BODY_AND_SPACE
                            groupFloorSessionMode = false
                            if (selectedArchetype == HarmonicSetArchetype.GROUP_FLOOR_SOUND_BATH) {
                                selectedArchetype = HarmonicSetArchetype.TRIPLE_PHASE_PROGRESSIVE
                                characteristicLevels = HarmonicSetArchetype.TRIPLE_PHASE_PROGRESSIVE.defaultLevels
                            }
                        },
                        leadingIcon = {
                            Icon(Icons.Default.SelfImprovement, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = {
                            Text(
                                text = "Personale (Corpo/Spazio)",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                softWrap = false
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = sessionContextMode == com.tibetsound.lab.domain.comparator.SessionContextMode.COLLECTIVE_FLOOR_RESONANCE,
                        onClick = {
                            sessionContextMode = com.tibetsound.lab.domain.comparator.SessionContextMode.COLLECTIVE_FLOOR_RESONANCE
                            groupFloorSessionMode = true
                            manualSetMode = false
                            selectedArchetype = HarmonicSetArchetype.GROUP_FLOOR_SOUND_BATH
                            characteristicLevels = HarmonicSetArchetype.GROUP_FLOOR_SOUND_BATH.defaultLevels
                            if (targetSetCount < 6) targetSetCount = 7
                        },
                        leadingIcon = {
                            Icon(Icons.Default.Groups, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = {
                            Text(
                                text = "Collettiva (Pavimento)",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                softWrap = false
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (sessionContextMode == com.tibetsound.lab.domain.comparator.SessionContextMode.COLLECTIVE_FLOOR_RESONANCE) {
                        Color(0xFF13222A)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.40f)
                    },
                    border = BorderStroke(
                        0.9.dp,
                        if (sessionContextMode == com.tibetsound.lab.domain.comparator.SessionContextMode.COLLECTIVE_FLOOR_RESONANCE) {
                            CyanAccent.copy(alpha = 0.55f)
                        } else {
                            GoldAccent.copy(alpha = 0.35f)
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = sessionContextMode.label.uppercase(Locale.ITALY),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (sessionContextMode == com.tibetsound.lab.domain.comparator.SessionContextMode.COLLECTIVE_FLOOR_RESONANCE) {
                                CyanAccent
                            } else {
                                AmberLight
                            },
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = sessionContextMode.hint,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFECEFF1)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = !manualSetMode,
                        onClick = { manualSetMode = false },
                        label = { Text("Composizione Automatica", style = MaterialTheme.typography.labelSmall) }
                    )
                    FilterChip(
                        selected = manualSetMode,
                        onClick = { manualSetMode = true },
                        label = { Text("Selezione Manuale (fino a 12)", style = MaterialTheme.typography.labelSmall) }
                    )
                }

                if (!manualSetMode) {
                    Text("Numero campane nel set:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12).forEach { n ->
                            FilterChip(
                                selected = targetSetCount == n,
                                onClick = { targetSetCount = n },
                                label = { Text("$n") }
                            )
                        }
                    }

                    Text("Tipologia di Set (12 Archetipi Terapeutici / Acustici):", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { archetypeDropdownExpanded = true },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = selectedArchetype.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                                Icon(Icons.Default.ArrowDropDown, contentDescription = "Scegli tipologia set")
                            }
                        }
                        DropdownMenu(
                            expanded = archetypeDropdownExpanded,
                            onDismissRequest = { archetypeDropdownExpanded = false },
                            modifier = Modifier
                                .fillMaxWidth(0.90f)
                                .heightIn(max = 380.dp)
                        ) {
                            HarmonicSetArchetype.entries.forEach { arch ->
                                DropdownMenuItem(
                                    text = {
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = arch.label,
                                                fontWeight = if (arch == selectedArchetype) FontWeight.Bold else FontWeight.SemiBold,
                                                color = if (arch == selectedArchetype) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = arch.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    onClick = {
                                        selectedArchetype = arch
                                        if (arch != HarmonicSetArchetype.CUSTOM) {
                                            characteristicLevels = arch.defaultLevels
                                        }
                                        archetypeDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    // Campane Ancora Bloccate (opzionale 0..3)
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                pinnedSearchQuery = ""
                                pinnedDropdownExpanded = true
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (pinnedBowlIds.isEmpty()) {
                                        "Campane Ancora Bloccate (opzionale 0/3) — ord. F0"
                                    } else {
                                        "Campane Ancora Bloccate (${pinnedBowlIds.size}/3 attive)"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (pinnedBowlIds.isNotEmpty()) GoldAccent else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                                Icon(Icons.Default.Lock, contentDescription = "Blocca campane ancora", modifier = Modifier.size(16.dp))
                            }
                        }
                        PersistentMultiSelectBowlDropdown(
                            expanded = pinnedDropdownExpanded,
                            title = "Blocca 1–3 campane obbligatorie nel set (ord. F0):",
                            bowlsSortedByFreq = bowlsSortedByFreq,
                            selectedIds = pinnedBowlIds,
                            maxSelection = 3,
                            searchQuery = pinnedSearchQuery,
                            onSearchQueryChange = { pinnedSearchQuery = it },
                            onToggleBowl = { id ->
                                pinnedBowlIds = if (id in pinnedBowlIds) {
                                    pinnedBowlIds - id
                                } else if (pinnedBowlIds.size < 3) {
                                    pinnedBowlIds + id
                                } else {
                                    pinnedBowlIds
                                }
                            },
                            onClearAll = { pinnedBowlIds = emptyList() },
                            onConfirmClose = { pinnedDropdownExpanded = false }
                        )
                    }

                    if (pinnedBowlIds.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            pinnedBowlIds.mapNotNull { id -> bowlsSortedByFreq.firstOrNull { it.id == id } }.forEach { b ->
                                FilterChip(
                                    selected = true,
                                    onClick = { pinnedBowlIds = pinnedBowlIds - b.id },
                                    label = { Text("🔒 ${b.catalogCode} ✕", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }

                    if (excludedBowlIds.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Escluse:",
                                style = MaterialTheme.typography.labelSmall,
                                color = CoralAccent,
                                fontWeight = FontWeight.Bold
                            )
                            excludedBowlIds.mapNotNull { id -> bowlsSortedByFreq.firstOrNull { it.id == id } }.forEach { b ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        val nextExcl = excludedBowlIds - b.id
                                        excludedBowlIds = nextExcl
                                        onDesignSet(
                                            targetSetCount,
                                            setTuningFilter,
                                            characteristicLevels,
                                            selectedArchetype,
                                            pinnedBowlIds.toSet(),
                                            nextExcl.toSet()
                                        )
                                    },
                                    label = { Text("🚫 ${b.catalogCode} ✕", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                            TextButton(
                                onClick = {
                                    excludedBowlIds = emptyList()
                                    onDesignSet(
                                        targetSetCount,
                                        setTuningFilter,
                                        characteristicLevels,
                                        selectedArchetype,
                                        pinnedBowlIds.toSet(),
                                        emptySet()
                                    )
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp)
                            ) {
                                Text("Ripristina", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Combinazione Livelli (0 = Off, 3 = Intenso):",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                TextButton(
                                    onClick = { showAdvancedLevels = !showAdvancedLevels },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) {
                                    Text(
                                        text = if (showAdvancedLevels) "Nascondi 4–6 ▲" else "Mostra 4–6 ▼",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            fun updateLevels(updated: SetCharacteristicLevels) {
                                characteristicLevels = updated
                                selectedArchetype = HarmonicSetArchetype.entries.firstOrNull {
                                    it != HarmonicSetArchetype.CUSTOM && it.defaultLevels == updated
                                } ?: HarmonicSetArchetype.CUSTOM
                            }

                            ThreeLevelSelectorRow(
                                title = "1. Detox Mentale & Chiarezza",
                                subtitle = "Frequenze medio-acute pure (alto HNR) e focus",
                                value = characteristicLevels.mentalDetoxLevel,
                                onValueChange = { updateLevels(characteristicLevels.copy(mentalDetoxLevel = it)) }
                            )

                            ThreeLevelSelectorRow(
                                title = "2. Rilassamento Somatico",
                                subtitle = "Calore timbrico, consonanza e distensione",
                                value = characteristicLevels.relaxationLevel,
                                onValueChange = { updateLevels(characteristicLevels.copy(relaxationLevel = it)) }
                            )

                            ThreeLevelSelectorRow(
                                title = "3. Ipnotico & Viaggio Mentale",
                                subtitle = "Sub-armonici profondi e battimenti Theta/Delta",
                                value = characteristicLevels.hypnoticJourneyLevel,
                                onValueChange = { updateLevels(characteristicLevels.copy(hypnoticJourneyLevel = it)) }
                            )

                            if (showAdvancedLevels) {
                                HorizontalDivider()
                                ThreeLevelSelectorRow(
                                    title = "4. Radicamento Somatico (Corpo)",
                                    subtitle = "Massa elevata e F0 grave per appoggio sul corpo",
                                    value = characteristicLevels.somaticBodyLevel,
                                    onValueChange = { updateLevels(characteristicLevels.copy(somaticBodyLevel = it)) }
                                )
                                ThreeLevelSelectorRow(
                                    title = "5. Armonia Pura (Just Intonation)",
                                    subtitle = "Intervalli naturali puri senza attriti",
                                    value = characteristicLevels.pureHarmonyLevel,
                                    onValueChange = { updateLevels(characteristicLevels.copy(pureHarmonyLevel = it)) }
                                )
                                ThreeLevelSelectorRow(
                                    title = "6. Tenuta & Avvolgimento (Sustain)",
                                    subtitle = "Lungo decadimento T20 / EDT e coda vellutata",
                                    value = characteristicLevels.sustainEnvelopeLevel,
                                    onValueChange = { updateLevels(characteristicLevels.copy(sustainEnvelopeLevel = it)) }
                                )
                            }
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
                        onClick = {
                            onDesignSet(
                                targetSetCount,
                                setTuningFilter,
                                characteristicLevels,
                                selectedArchetype,
                                pinnedBowlIds.toSet(),
                                excludedBowlIds.toSet()
                            )
                        },
                        enabled = bowls.size >= 2 && !isDesigningSet,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoldAccent,
                            contentColor = Color(0xFF1A1405)
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isDesigningSet) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color(0xFF1A1405)
                            )
                        } else {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("Genera Set ($targetSetCount campane • ${selectedArchetype.shortLabel})", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Campane scelte dall'archivio (${manualSetSelectedIds.size}/12):",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (manualSetSelectedIds.isNotEmpty()) {
                            TextButton(
                                onClick = { manualSetSelectedIds = emptyList() },
                                contentPadding = PaddingValues(horizontal = 6.dp)
                            ) {
                                Text("Svuota", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                manualSearchQuery = ""
                                manualSetDropdownExpanded = true
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Scegli campane dalla tendina (${manualSetSelectedIds.size}/12) — ord. per F0",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                                Icon(Icons.Default.ArrowDropDown, contentDescription = "Apri tendina set manuale")
                            }
                        }
                        PersistentMultiSelectBowlDropdown(
                            expanded = manualSetDropdownExpanded,
                            title = "Seleziona fino a 12 campane (ord. F0 crescente):",
                            bowlsSortedByFreq = bowlsSortedByFreq,
                            selectedIds = manualSetSelectedIds,
                            maxSelection = 12,
                            searchQuery = manualSearchQuery,
                            onSearchQueryChange = { manualSearchQuery = it },
                            onToggleBowl = { id ->
                                manualSetSelectedIds = if (id in manualSetSelectedIds) {
                                    manualSetSelectedIds - id
                                } else if (manualSetSelectedIds.size < 12) {
                                    manualSetSelectedIds + id
                                } else {
                                    manualSetSelectedIds
                                }
                            },
                            onClearAll = { manualSetSelectedIds = emptyList() },
                            onConfirmClose = { manualSetDropdownExpanded = false }
                        )
                    }

                    val chosenManualBowls = remember(bowlsSortedByFreq, manualSetSelectedIds) {
                        manualSetSelectedIds
                            .mapNotNull { id -> bowlsSortedByFreq.firstOrNull { it.id == id } }
                            .sortedBy { b -> (b.percussionAnalysis ?: b.rimmingAnalysis)?.fundamentalHz ?: Double.MAX_VALUE }
                    }

                    if (chosenManualBowls.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            chosenManualBowls.forEachIndexed { idx, b ->
                                val ac = b.percussionAnalysis ?: b.rimmingAnalysis
                                val f0Txt = ac?.let {
                                    val note = if (it.preferredReference == TuningReference.HZ_432) it.noteName432 else it.noteName440
                                    "${String.format(Locale.US, "%.1f", it.fundamentalHz)} Hz ($note)"
                                } ?: "--"
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${idx + 1}. ${b.catalogCode} • ${b.name}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "${b.bowlTypology.label} • $f0Txt • Score ${b.totalQualityScore}/100",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(
                                            onClick = { manualSetSelectedIds = manualSetSelectedIds - b.id },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Rimuovi dal set",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Button(
                        onClick = {
                            onEvaluateCustomSet(chosenManualBowls, setTuningFilter)
                        },
                        enabled = chosenManualBowls.size >= 2 && !isDesigningSet,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoldAccent,
                            contentColor = Color(0xFF1A1405)
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Verified, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Valuta Abbinamento (${chosenManualBowls.size} campane)", fontWeight = FontWeight.Bold)
                    }
                }

                designedSet?.let { rawSetRes ->
                    val setRes = remember(rawSetRes, sessionContextMode) {
                        HarmonicComparator.ensureProtocolPopulated(
                            setDesign = rawSetRes,
                            sessionMode = sessionContextMode
                        )
                    }
                    HorizontalDivider()
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = CardDarkBg,
                        border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "GIUDIZIO COMPATIBILITÀ SET (${setRes.selectedBowls.size} campane)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = GoldAccent,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${setRes.overallSetHarmonyScore}/100",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = AmberLight,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                            if (setRes.setCharacterName.isNotBlank()) {
                                Text(
                                    text = setRes.setCharacterName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (setRes.compatibilityVerdictLabel.isNotBlank()) {
                                Text(
                                    text = setRes.compatibilityVerdictLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AmberLight,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = "Profilo 6 Livelli: ${setRes.appliedLevels.extendedSummaryBadge()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = CyanAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = setRes.setSummaryItalian,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFECEFF1)
                            )
                        }
                    }

                    // SCHEMA GRAFICO POSIZIONAMENTO (SESSIONE PERSONALE SU CORPO/SPAZIO O COLLETTIVA SUL PAVIMENTO)
                    if (setRes.bowlRolesAndPlacement.isNotEmpty()) {
                        val isCollectiveFloor =
                            sessionContextMode == com.tibetsound.lab.domain.comparator.SessionContextMode.COLLECTIVE_FLOOR_RESONANCE ||
                                setRes.sessionMode == com.tibetsound.lab.domain.comparator.SessionContextMode.COLLECTIVE_FLOOR_RESONANCE ||
                                groupFloorSessionMode ||
                                setRes.setArchetypeLabel.contains("Gruppo", ignoreCase = true)
                        if (isCollectiveFloor) {
                            GroupFloorLayoutDiagram(roles = setRes.bowlRolesAndPlacement)
                        } else {
                            BodyAndSpacePlacementDiagram(roles = setRes.bowlRolesAndPlacement)
                        }
                    }

                    // COSTELLAZIONE ARMONICA DEL SET
                    HarmonicSetConstellationView(bowls = setRes.selectedBowls)

                    // PROTOCOLLO TERAPEUTICO & SEQUENZA ESECUTIVA COMPLETA
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showProtocolDetails = !showProtocolDetails },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Protocollo Terapeutico, Benefici & Sequenza Tempi",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Icon(
                                    imageVector = if (showProtocolDetails) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = null
                                )
                            }

                            if (showProtocolDetails) {
                                Text("Funzione ed Effetti Bioacustici:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                Text(setRes.functionAndEffectsItalian, style = MaterialTheme.typography.bodySmall)

                                Text("Benefici Terapeutici:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                Text(setRes.therapeuticBenefitsItalian, style = MaterialTheme.typography.bodySmall)

                                Text("Come Suonarle (Battenti & Modalità A/B):", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                Text(setRes.playingTechniqueGuideItalian, style = MaterialTheme.typography.bodySmall)

                                if (setRes.executionTimelineSteps.isNotEmpty()) {
                                    ExecutionTimelineSection(steps = setRes.executionTimelineSteps)
                                }
                            }
                        }
                    }

                    var setPlaybackMode by remember { mutableStateOf(ExcitationMode.PERCUSSION) }
                    var setPlaybackDescending by remember { mutableStateOf(false) }
                    var setPlaybackOverlap by remember { mutableStateOf(true) }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Audio Set:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FilterChip(
                            selected = setPlaybackMode == ExcitationMode.PERCUSSION,
                            onClick = { setPlaybackMode = ExcitationMode.PERCUSSION },
                            label = { Text("A • Percussione", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = setPlaybackMode == ExcitationMode.RIMMING,
                            onClick = { setPlaybackMode = ExcitationMode.RIMMING },
                            label = { Text("B • Sfregamento", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = !setPlaybackDescending,
                            onClick = { setPlaybackDescending = false },
                            label = { Text("↑ Grave → Acuto", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = setPlaybackDescending,
                            onClick = { setPlaybackDescending = true },
                            label = { Text("↓ Acuto → Grave", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = !setPlaybackOverlap,
                            onClick = { setPlaybackOverlap = false },
                            label = { Text("Sequenziale", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = setPlaybackOverlap,
                            onClick = { setPlaybackOverlap = true },
                            label = { Text("Sovrapposto (Coda 1,8s)", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            onTogglePlaySet(
                                setRes.selectedBowls,
                                setPlaybackMode,
                                setPlaybackDescending,
                                setPlaybackOverlap
                            )
                        },
                        border = BorderStroke(1.2.dp, if (isPlayingSetSequence) AmberLight else GoldAccent),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (isPlayingSetSequence) GoldAccent.copy(alpha = 0.22f) else Color.Transparent
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = if (isPlayingSetSequence) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        val modeTag = if (setPlaybackMode == ExcitationMode.RIMMING) "B" else "A"
                        val dirTag = if (setPlaybackDescending) "↓" else "↑"
                        Text(
                            text = if (isPlayingSetSequence) {
                                "Ferma Riproduzione Set"
                            } else {
                                "Ascolta Set ($modeTag $dirTag • ${setRes.selectedBowls.size} campane)"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }

                    val displayOrderedBowls = remember(setRes.selectedBowls, setPlaybackDescending) {
                        if (setPlaybackDescending) setRes.selectedBowls.reversed() else setRes.selectedBowls
                    }

                    displayOrderedBowls.forEachIndexed { idx, b ->
                        val ac = if (setPlaybackMode == ExcitationMode.RIMMING) {
                            b.rimmingAnalysis ?: b.percussionAnalysis
                        } else {
                            b.percussionAnalysis ?: b.rimmingAnalysis
                        }
                        val f0Str = ac?.let {
                            val note = if (it.preferredReference == TuningReference.HZ_432) it.noteName432 else it.noteName440
                            "${String.format(Locale.US, "%.1f", it.fundamentalHz)} Hz ($note)"
                        } ?: "--"
                        val bowlWav = (if (setPlaybackMode == ExcitationMode.RIMMING) {
                            listOfNotNull(b.rimmingWavPath, b.percussionWavPath)
                        } else {
                            listOfNotNull(b.percussionWavPath, b.rimmingWavPath)
                        }).firstOrNull { p -> File(p).exists() }
                        val isThisBowlPlaying = (isPlayingSetSequence && playingSetBowlId == b.id) ||
                            (!isPlayingSetSequence && bowlWav != null && activePlayingWavPath == bowlWav)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    color = if (isThisBowlPlaying) GoldAccent.copy(alpha = 0.18f) else Color.Transparent,
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${idx + 1}. ${b.catalogCode} • ${b.name} — $f0Str",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (isThisBowlPlaying) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.weight(1f)
                            )
                            if (bowlWav != null) {
                                IconButton(
                                    onClick = { onTogglePlayWav(bowlWav) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isThisBowlPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                                        contentDescription = "Ascolta ${b.name}",
                                        tint = if (isThisBowlPlaying) AmberLight else GoldAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            if (!manualSetMode && b.id !in pinnedBowlIds) {
                                IconButton(
                                    onClick = {
                                        val nextExcl = (excludedBowlIds + b.id).distinct()
                                        excludedBowlIds = nextExcl
                                        onDesignSet(
                                            targetSetCount,
                                            setTuningFilter,
                                            characteristicLevels,
                                            selectedArchetype,
                                            pinnedBowlIds.toSet(),
                                            nextExcl.toSet()
                                        )
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Block,
                                        contentDescription = "Escludi e sostituisci ${b.name}",
                                        tint = CoralAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    // SALVA IN ARCHIVIO SET
                    Button(
                        onClick = { showSaveSetDialog = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoldAccent,
                            contentColor = Color(0xFF1A1405)
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Salva Set nell'Archivio Dedicato", fontWeight = FontWeight.Bold)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onExportSetPdf(setRes) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Anteprima PDF", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = { onPrintSetPdf(setRes) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Stampa PDF", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = { onExportSetJson(setRes) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("JSON", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                        }
                    }

                    if (showSaveSetDialog) {
                        SaveSetToArchiveDialog(
                            setDesign = setRes,
                            loadedSavedSet = loadedSavedSet,
                            defaultDurationMin = loadedSavedSet?.sessionDurationMinutes ?: selectedArchetype.suggestedDurationMin,
                            onDismiss = { showSaveSetDialog = false },
                            onConfirmSave = { customName, customNotes, durationMin, overwriteSet ->
                                onSaveSetToArchive(setRes, customName, customNotes, durationMin, overwriteSet) {
                                    showSaveSetDialog = false
                                }
                            }
                        )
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

    if (showArchivePickerForSet) {
        ArchiveBowlMultiPickerDialog(
            bowls = bowls,
            initialSelectedIds = manualSetSelectedIds,
            maxSelection = 12,
            onDismiss = { showArchivePickerForSet = false },
            onConfirm = { newIds ->
                manualSetSelectedIds = newIds
                showArchivePickerForSet = false
            }
        )
    }
}

@Composable
private fun PersistentMultiSelectBowlDropdown(
    expanded: Boolean,
    title: String,
    bowlsSortedByFreq: List<SingingBowlEntity>,
    selectedIds: List<Long>,
    maxSelection: Int,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onToggleBowl: (Long) -> Unit,
    onClearAll: () -> Unit,
    onConfirmClose: () -> Unit
) {
    val filteredBowls = remember(bowlsSortedByFreq, searchQuery) {
        if (searchQuery.isBlank()) {
            bowlsSortedByFreq
        } else {
            val q = searchQuery.trim()
            bowlsSortedByFreq.filter { b ->
                val ac = b.percussionAnalysis ?: b.rimmingAnalysis
                val hzStr = ac?.let { String.format(Locale.US, "%.1f", it.fundamentalHz) } ?: ""
                val n432 = ac?.noteName432 ?: ""
                val n440 = ac?.noteName440 ?: ""
                b.catalogCode.contains(q, ignoreCase = true) ||
                    b.name.contains(q, ignoreCase = true) ||
                    b.bowlTypology.label.contains(q, ignoreCase = true) ||
                    hzStr.contains(q) ||
                    n432.contains(q, ignoreCase = true) ||
                    n440.contains(q, ignoreCase = true)
            }
        }
    }

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onConfirmClose,
        properties = PopupProperties(
            dismissOnClickOutside = false,
            dismissOnBackPress = true,
            focusable = true
        ),
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .heightIn(max = 460.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Filtra per codice, nome, Hz o nota...", style = MaterialTheme.typography.bodySmall) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.Clear, contentDescription = "Pulisci", modifier = Modifier.size(14.dp))
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        HorizontalDivider()
        filteredBowls.forEach { b ->
            val isSelected = b.id in selectedIds
            val canSelect = isSelected || selectedIds.size < maxSelection
            val ac = b.percussionAnalysis ?: b.rimmingAnalysis
            val f0Lbl = ac?.let {
                val n = if (it.preferredReference == TuningReference.HZ_432) it.noteName432 else it.noteName440
                "${String.format(Locale.US, "%.1f", it.fundamentalHz)} Hz ($n)"
            } ?: "N/D"
            DropdownMenuItem(
                enabled = canSelect,
                leadingIcon = {
                    Checkbox(
                        checked = isSelected,
                        enabled = canSelect,
                        onCheckedChange = null
                    )
                },
                text = {
                    Text(
                        text = "$f0Lbl • ${b.catalogCode} — ${b.name}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = when {
                            isSelected -> MaterialTheme.colorScheme.primary
                            canSelect -> MaterialTheme.colorScheme.onSurface
                            else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f)
                        }
                    )
                },
                onClick = { onToggleBowl(b.id) }
            )
        }
        HorizontalDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectedIds.isNotEmpty()) {
                TextButton(onClick = onClearAll) {
                    Text("Svuota")
                }
            } else {
                Spacer(Modifier.width(8.dp))
            }
            Button(onClick = onConfirmClose) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Conferma (${selectedIds.size}/$maxSelection)", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ExecutionTimelineSection(
    steps: List<com.tibetsound.lab.domain.comparator.SetExecutionPhaseStep>,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "SEQUENZA OTTIMALE & TEMPI DI ESECUZIONE (Cronoprogramma)",
            style = MaterialTheme.typography.labelMedium,
            color = GoldAccent,
            fontWeight = FontWeight.Bold
        )

        steps.forEachIndexed { idx, step ->
            val isLast = idx == steps.lastIndex
            val mainRange = step.timeRange.substringBefore("(").trim()
            val durationParen = step.timeRange.substringAfter("(", "").substringBefore(")", "").trim()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Colonna sinistra: Badge orario dorato + linea verticale della timeline
                Column(
                    modifier = Modifier
                        .width(108.dp)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = GoldAccent,
                        border = BorderStroke(1.dp, AmberLight),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Schedule,
                                    contentDescription = null,
                                    tint = Color(0xFF141B22),
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = mainRange,
                                    fontSize = 9.5.sp,
                                    lineHeight = 11.5.sp,
                                    color = Color(0xFF141B22),
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            if (durationParen.isNotBlank()) {
                                Text(
                                    text = "($durationParen)",
                                    fontSize = 9.5.sp,
                                    lineHeight = 11.sp,
                                    color = Color(0xFF1A1405),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    if (!isLast) {
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .weight(1f)
                                .defaultMinSize(minHeight = 18.dp)
                                .background(GoldAccent.copy(alpha = 0.65f))
                        )
                    }
                }

                // Colonna destra: Card strutturata della fase
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CardDarkBg,
                    border = BorderStroke(0.9.dp, GoldAccent.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .weight(1f)
                        .padding(bottom = if (isLast) 0.dp else 4.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = step.phaseTitle.uppercase(Locale.ITALY),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Campane: ${step.bowlsInvolved}  |  Tecnica: ${step.excitationMode}",
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberLight,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = step.executionInstructions,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFECEFF1)
                        )
                        if (step.acousticGoal.isNotBlank()) {
                            Text(
                                text = "Obiettivo: ${step.acousticGoal}",
                                style = MaterialTheme.typography.labelSmall,
                                color = CyanAccent
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun zoneHeadingLabel(zone: BodyPlacementZone): String = when (zone) {
    BodyPlacementZone.CROWN_ABOVE_HEAD -> "SOPRA LA TESTA — CORONA"
    BodyPlacementZone.EARS_BINAURAL_LEFT -> "SPAZIO SINISTRO"
    BodyPlacementZone.EARS_BINAURAL_RIGHT -> "SPAZIO DESTRO"
    BodyPlacementZone.HEART_CHEST -> "SUL CUORE"
    BodyPlacementZone.SOLAR_PLEXUS -> "PLESSO SOLARE"
    BodyPlacementZone.PELVIS_LOWER -> "BACINO / ADDOME"
    BodyPlacementZone.FEET_GROUNDING -> "AI PIEDI — RADICAMENTO"
    BodyPlacementZone.SEMICIRCLE_LEFT -> "SPAZIO SINISTRO"
    BodyPlacementZone.SEMICIRCLE_RIGHT -> "SPAZIO DESTRO"
}

private fun malletShortDesc(mallet: String): String = when {
    mallet.contains("grande", ignoreCase = true) -> "Mazza Feltro Pesante"
    mallet.contains("piccolo", ignoreCase = true) -> "Mazza Feltro Compatta"
    else -> "Mazza Feltro Media"
}

@Composable
private fun BodyAndSpacePlacementDiagram(
    roles: List<BowlSetRoleInfo>,
    modifier: Modifier = Modifier
) {
    if (roles.isEmpty()) return
    var selectedIdx by remember(roles) { mutableIntStateOf(0) }
    val nodeColors = listOf(
        AmberLight,
        CyanAccent,
        CoralAccent,
        Color(0xFF81C784),
        Color(0xFFBA68C8),
        GoldAccent,
        Color(0xFF4FC3F7),
        Color(0xFFFFB74D),
        Color(0xFFA1887F),
        Color(0xFFE57373),
        Color(0xFF90CAF9),
        Color(0xFFAED581)
    )

    // Divisione bilanciata e ordinata verticalmente (testa -> piedi) tra colonna sinistra e destra
    val (leftIndices, rightIndices) = remember(roles) {
        fun zoneVerticalOrder(z: BodyPlacementZone): Int = when (z) {
            BodyPlacementZone.CROWN_ABOVE_HEAD -> 0
            BodyPlacementZone.EARS_BINAURAL_LEFT -> 1
            BodyPlacementZone.EARS_BINAURAL_RIGHT -> 1
            BodyPlacementZone.HEART_CHEST -> 2
            BodyPlacementZone.SEMICIRCLE_LEFT -> 3
            BodyPlacementZone.SEMICIRCLE_RIGHT -> 3
            BodyPlacementZone.SOLAR_PLEXUS -> 4
            BodyPlacementZone.PELVIS_LOWER -> 5
            BodyPlacementZone.FEET_GROUNDING -> 6
        }
        val left = mutableListOf<Int>()
        val right = mutableListOf<Int>()
        val sortedByBodyY = roles.indices.sortedBy { zoneVerticalOrder(roles[it].placementZone) }
        for (idx in sortedByBodyY) {
            val z = roles[idx].placementZone
            when (z) {
                BodyPlacementZone.EARS_BINAURAL_LEFT,
                BodyPlacementZone.SEMICIRCLE_LEFT -> left.add(idx)
                BodyPlacementZone.EARS_BINAURAL_RIGHT,
                BodyPlacementZone.SEMICIRCLE_RIGHT -> right.add(idx)
                else -> {
                    if (left.size <= right.size) left.add(idx) else right.add(idx)
                }
            }
        }
        left.sortBy { zoneVerticalOrder(roles[it].placementZone) }
        right.sortBy { zoneVerticalOrder(roles[it].placementZone) }
        left to right
    }

    val rowCount = maxOf(leftIndices.size, rightIndices.size, 1)
    val diagramHeightDp = (rowCount * 66 + 96).coerceIn(300, 480)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0A0F14))
            .border(1.dp, GoldAccent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "1. POSIZIONAMENTO SUL CORPO & NELLO SPAZIO SONORO (${roles.size} CAMPANE)",
            style = MaterialTheme.typography.labelSmall,
            color = GoldAccent,
            fontWeight = FontWeight.Bold
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(diagramHeightDp.dp)
        ) {
            val topPadDp = 12f
            val bottomReserveDp = 42f
            val usableSpan = (diagramHeightDp - topPadDp - bottomReserveDp - 44f).coerceAtLeast(60f)

            val leftYs = (0 until leftIndices.size).map { i ->
                val yDp = if (leftIndices.size == 1) {
                    diagramHeightDp * 0.40f
                } else {
                    topPadDp + (usableSpan * i / (leftIndices.size - 1))
                }
                yDp.dp
            }
            val rightYs = (0 until rightIndices.size).map { i ->
                val yDp = if (rightIndices.size == 1) {
                    diagramHeightDp * 0.40f
                } else {
                    topPadDp + (usableSpan * i / (rightIndices.size - 1))
                }
                yDp.dp
            }

            // Canvas centrale: sagoma umana anatomica supina, aureola acustica, marker e connettori ortogonali
            Canvas(modifier = Modifier.matchParentSize()) {
                val cx = size.width * 0.50f
                val cy = size.height * 0.45f
                val semiRx = (size.width * 0.145f).coerceIn(46.dp.toPx(), 66.dp.toPx())
                val semiRy = (size.height * 0.40f).coerceIn(104.dp.toPx(), 172.dp.toPx())

                // Aloni concentrici delicati
                for (ring in 1..3) {
                    val rr = semiRx * (0.58f + ring * 0.18f)
                    drawCircle(
                        color = CyanAccent.copy(alpha = 0.07f),
                        radius = rr,
                        center = Offset(cx, cy - semiRy * 0.08f),
                        style = Stroke(width = 0.8.dp.toPx())
                    )
                }

                // Perimetro del campo sonoro intorno al lettino
                drawOval(
                    color = GoldAccent.copy(alpha = 0.42f),
                    topLeft = Offset(cx - semiRx, cy - semiRy),
                    size = Size(semiRx * 2f, semiRy * 2f),
                    style = Stroke(
                        width = 1.0.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 5f), 0f)
                    )
                )

                // Lettino / stuoia da massaggio sonoro sotto la figura
                val matW = semiRx * 1.15f
                val matH = semiRy * 1.62f
                drawRoundRect(
                    color = Color(0xFF15202B),
                    topLeft = Offset(cx - matW / 2f, cy - matH / 2f),
                    size = Size(matW, matH),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx(), 10.dp.toPx())
                )
                drawRoundRect(
                    color = GoldAccent.copy(alpha = 0.22f),
                    topLeft = Offset(cx - matW / 2f, cy - matH / 2f),
                    size = Size(matW, matH),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                    style = Stroke(width = 0.8.dp.toPx())
                )

                // Sagoma umana anatomica supina continua (testa, spalle arrotondate, busto sagomato, braccia, gambe e piedi)
                val bodyFill = Color(0xFF24384A)
                val bodyStroke = CyanAccent.copy(alpha = 0.72f)
                val headR = 10.5.dp.toPx()
                val headCy = cy - semiRy * 0.57f

                // Cuscino ergonomico
                drawRoundRect(
                    color = Color(0xFF1B2836),
                    topLeft = Offset(cx - 15.dp.toPx(), headCy - headR - 4.dp.toPx()),
                    size = Size(30.dp.toPx(), 10.dp.toPx()),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )

                // Testa
                drawCircle(color = bodyFill, radius = headR, center = Offset(cx, headCy))
                drawCircle(color = bodyStroke, radius = headR, center = Offset(cx, headCy), style = Stroke(width = 1.1.dp.toPx()))

                // Profilo continuo spalle -> busto -> vita -> fianchi
                val shoulderY = headCy + headR + 4.dp.toPx()
                val torsoH = semiRy * 0.76f
                val waistY = shoulderY + torsoH * 0.56f
                val hipY = shoulderY + torsoH
                val shoulderHalfW = 19.dp.toPx()
                val waistHalfW = 14.5.dp.toPx()
                val hipHalfW = 17.5.dp.toPx()

                val torsoPath = Path().apply {
                    moveTo(cx - 4.5.dp.toPx(), headCy + headR - 1.dp.toPx())
                    lineTo(cx + 4.5.dp.toPx(), headCy + headR - 1.dp.toPx())
                    quadraticTo(cx + shoulderHalfW, shoulderY, cx + shoulderHalfW, shoulderY + 10.dp.toPx())
                    cubicTo(
                        cx + shoulderHalfW, waistY - 8.dp.toPx(),
                        cx + waistHalfW, waistY,
                        cx + hipHalfW, hipY - 8.dp.toPx()
                    )
                    quadraticTo(cx + hipHalfW, hipY, cx + 11.dp.toPx(), hipY)
                    lineTo(cx - 11.dp.toPx(), hipY)
                    quadraticTo(cx - hipHalfW, hipY, cx - hipHalfW, hipY - 8.dp.toPx())
                    cubicTo(
                        cx - waistHalfW, waistY,
                        cx - shoulderHalfW, waistY - 8.dp.toPx(),
                        cx - shoulderHalfW, shoulderY + 10.dp.toPx()
                    )
                    quadraticTo(cx - shoulderHalfW, shoulderY, cx - 4.5.dp.toPx(), headCy + headR - 1.dp.toPx())
                    close()
                }
                drawPath(path = torsoPath, color = bodyFill)
                drawPath(path = torsoPath, color = bodyStroke, style = Stroke(width = 1.1.dp.toPx()))

                // Braccia distese lungo i fianchi con mani
                val armW = 5.8.dp.toPx()
                val armH = torsoH * 0.84f
                for (side in listOf(-1f, 1f)) {
                    val ax = if (side < 0f) cx - shoulderHalfW - armW - 1.5.dp.toPx() else cx + shoulderHalfW + 1.5.dp.toPx()
                    drawRoundRect(
                        color = bodyFill,
                        topLeft = Offset(ax, shoulderY + 6.dp.toPx()),
                        size = Size(armW, armH),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    )
                    drawRoundRect(
                        color = bodyStroke,
                        topLeft = Offset(ax, shoulderY + 6.dp.toPx()),
                        size = Size(armW, armH),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                        style = Stroke(width = 0.85.dp.toPx())
                    )
                }

                // Gambe affusolate + piedi
                val legTop = hipY + 1.5.dp.toPx()
                val legH = semiRy * 0.56f
                for (side in listOf(-1f, 1f)) {
                    val lx = if (side < 0f) cx - 13.5.dp.toPx() else cx + 2.dp.toPx()
                    val lw = 11.5.dp.toPx()
                    drawRoundRect(
                        color = bodyFill,
                        topLeft = Offset(lx, legTop),
                        size = Size(lw, legH),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.5.dp.toPx(), 4.5.dp.toPx())
                    )
                    drawRoundRect(
                        color = bodyStroke,
                        topLeft = Offset(lx, legTop),
                        size = Size(lw, legH),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.5.dp.toPx(), 4.5.dp.toPx()),
                        style = Stroke(width = 0.85.dp.toPx())
                    )
                }

                val numPaint = android.graphics.Paint().apply {
                    isAntiAlias = true
                    color = android.graphics.Color.parseColor("#141B22")
                    textSize = 8.5.dp.toPx()
                    textAlign = android.graphics.Paint.Align.CENTER
                    isFakeBoldText = true
                }
                val numYOff = (numPaint.descent() + numPaint.ascent()) / 2f

                var leftSlot = 0
                var rightSlot = 0
                val leftColEndPx = size.width * 0.355f
                val rightColStartPx = size.width * 0.645f
                val cardHalfH = 22.dp.toPx()

                roles.forEachIndexed { idx, r ->
                    val (bx, by) = when (r.placementZone) {
                        BodyPlacementZone.CROWN_ABOVE_HEAD -> Offset(cx, headCy - headR - 13.dp.toPx())
                        BodyPlacementZone.EARS_BINAURAL_LEFT -> Offset(cx - headR - 14.dp.toPx(), headCy)
                        BodyPlacementZone.EARS_BINAURAL_RIGHT -> Offset(cx + headR + 14.dp.toPx(), headCy)
                        BodyPlacementZone.HEART_CHEST -> Offset(cx, shoulderY + torsoH * 0.25f)
                        BodyPlacementZone.SOLAR_PLEXUS -> Offset(cx, shoulderY + torsoH * 0.54f)
                        BodyPlacementZone.PELVIS_LOWER -> Offset(cx, shoulderY + torsoH * 0.82f)
                        BodyPlacementZone.FEET_GROUNDING -> Offset(cx, legTop + legH + 11.dp.toPx())
                        BodyPlacementZone.SEMICIRCLE_LEFT -> {
                            val s = leftSlot++
                            val yPos = shoulderY + 12.dp.toPx() + s * 24.dp.toPx()
                            Offset(cx - semiRx * 0.82f, yPos.coerceAtMost(legTop + legH * 0.55f))
                        }
                        BodyPlacementZone.SEMICIRCLE_RIGHT -> {
                            val s = rightSlot++
                            val yPos = shoulderY + 12.dp.toPx() + s * 24.dp.toPx()
                            Offset(cx + semiRx * 0.82f, yPos.coerceAtMost(legTop + legH * 0.55f))
                        }
                    }

                    val col = nodeColors[idx % nodeColors.size]
                    val isSelected = idx == selectedIdx
                    val leftPos = leftIndices.indexOf(idx)
                    val rightPos = rightIndices.indexOf(idx)

                    // Connettore orizzontale pulito con gomito ordinato che non attraversa la sagoma
                    if (leftPos >= 0) {
                        val cCenterY = leftYs[leftPos].toPx() + cardHalfH
                        val busX = leftColEndPx + (5.dp.toPx() + (leftPos % 3) * 3.dp.toPx())
                        val p = Path().apply {
                            moveTo(bx, by)
                            lineTo(busX, by)
                            lineTo(busX, cCenterY)
                            lineTo(leftColEndPx, cCenterY)
                        }
                        drawPath(
                            path = p,
                            color = col.copy(alpha = if (isSelected) 0.95f else 0.58f),
                            style = Stroke(width = if (isSelected) 1.5.dp.toPx() else 0.95.dp.toPx())
                        )
                        drawCircle(color = col, radius = 2.2.dp.toPx(), center = Offset(leftColEndPx, cCenterY))
                    } else if (rightPos >= 0) {
                        val cCenterY = rightYs[rightPos].toPx() + cardHalfH
                        val busX = rightColStartPx - (5.dp.toPx() + (rightPos % 3) * 3.dp.toPx())
                        val p = Path().apply {
                            moveTo(bx, by)
                            lineTo(busX, by)
                            lineTo(busX, cCenterY)
                            lineTo(rightColStartPx, cCenterY)
                        }
                        drawPath(
                            path = p,
                            color = col.copy(alpha = if (isSelected) 0.95f else 0.58f),
                            style = Stroke(width = if (isSelected) 1.5.dp.toPx() else 0.95.dp.toPx())
                        )
                        drawCircle(color = col, radius = 2.2.dp.toPx(), center = Offset(rightColStartPx, cCenterY))
                    }

                    // Nodo campana numerato
                    drawCircle(
                        color = col.copy(alpha = if (isSelected) 0.42f else 0.20f),
                        radius = if (isSelected) 12.5.dp.toPx() else 10.dp.toPx(),
                        center = Offset(bx, by)
                    )
                    drawCircle(color = col, radius = 7.8.dp.toPx(), center = Offset(bx, by))
                    if (r.placementZone.isOnBody) {
                        drawCircle(
                            color = Color.White,
                            radius = 9.2.dp.toPx(),
                            center = Offset(bx, by),
                            style = Stroke(width = 1.1.dp.toPx())
                        )
                    } else {
                        drawCircle(
                            color = col.copy(alpha = 0.85f),
                            radius = 9.6.dp.toPx(),
                            center = Offset(bx, by),
                            style = Stroke(
                                width = 0.9.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.5f, 2.5f), 0f)
                            )
                        )
                    }
                    drawContext.canvas.nativeCanvas.drawText("${idx + 1}", bx, by - numYOff, numPaint)
                }
            }

            // Callout box colonna sinistra
            leftIndices.forEachIndexed { posIdx, idx ->
                val r = roles[idx]
                val col = nodeColors[idx % nodeColors.size]
                PlacementCalloutBox(
                    indexOneBased = idx + 1,
                    role = r,
                    accentColor = col,
                    isSelected = idx == selectedIdx,
                    onClick = { selectedIdx = idx },
                    modifier = Modifier
                        .fillMaxWidth(0.355f)
                        .align(Alignment.TopStart)
                        .offset(y = leftYs[posIdx])
                )
            }

            // Callout box colonna destra
            rightIndices.forEachIndexed { posIdx, idx ->
                val r = roles[idx]
                val col = nodeColors[idx % nodeColors.size]
                PlacementCalloutBox(
                    indexOneBased = idx + 1,
                    role = r,
                    accentColor = col,
                    isSelected = idx == selectedIdx,
                    onClick = { selectedIdx = idx },
                    modifier = Modifier
                        .fillMaxWidth(0.355f)
                        .align(Alignment.TopEnd)
                        .offset(y = rightYs[posIdx])
                )
            }

            // Barra legenda orizzontale in basso (allineata e senza sovrapposizioni)
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color(0xFF131B26),
                border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.16f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(AmberLight)
                                .border(1.dp, Color.White, androidx.compose.foundation.shape.CircleShape)
                        )
                        Text(
                            text = "Sul Corpo (Contatto diretto)",
                            fontSize = 8.5.sp,
                            color = Color(0xFFECEFF1),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(CyanAccent.copy(alpha = 0.4f))
                                .border(1.dp, CyanAccent, androidx.compose.foundation.shape.CircleShape)
                        )
                        Text(
                            text = "Nello Spazio Sonoro (Intorno)",
                            fontSize = 8.5.sp,
                            color = Color(0xFFECEFF1),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // Dettaglio completo della campana selezionata sullo schema
        roles.getOrNull(selectedIdx)?.let { activeRole ->
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = CardDarkBg,
                border = BorderStroke(0.8.dp, GoldAccent.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "${selectedIdx + 1}. ${activeRole.bowlCode} • ${activeRole.bowlName} — ${activeRole.roleTitle}",
                        style = MaterialTheme.typography.labelSmall,
                        color = AmberLight,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Posizione: ${activeRole.bodyOrSpacePlacement}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White
                    )
                    Text(
                        text = "Battente: ${activeRole.malletRecommendation}",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanAccent
                    )
                }
            }
        }
    }
}

@Composable
private fun PlacementCalloutBox(
    indexOneBased: Int,
    role: BowlSetRoleInfo,
    accentColor: Color,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val zoneTitle = zoneHeadingLabel(role.placementZone)
    val noteClean = role.noteName.substringBefore(" ").trim().takeIf { it.isNotBlank() && it != "--" }
    val hzPart = if (noteClean != null) {
        "$noteClean • ${String.format(Locale.US, "%.0f", role.frequencyHz)}Hz"
    } else {
        "${String.format(Locale.US, "%.0f", role.frequencyHz)}Hz"
    }
    val contactLabel = if (role.placementZone.isOnBody) "Sul Corpo" else "Spazio"
    val malletLbl = malletShortDesc(role.malletRecommendation)

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(6.dp),
        color = if (isSelected) Color(0xFF1C2936) else Color(0xFF131B26),
        border = BorderStroke(
            width = if (isSelected) 1.2.dp else 0.75.dp,
            color = accentColor.copy(alpha = if (isSelected) 0.92f else 0.50f)
        ),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(1.5.dp)
        ) {
            Text(
                text = "$indexOneBased • $zoneTitle",
                fontSize = 8.2.sp,
                lineHeight = 9.6.sp,
                color = accentColor,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                text = "${role.bowlCode} ($hzPart) • $contactLabel",
                fontSize = 7.6.sp,
                lineHeight = 9.0.sp,
                color = Color.White,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = malletLbl,
                fontSize = 7.2.sp,
                lineHeight = 8.6.sp,
                color = Color(0xFFB0BEC5),
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun GroupFloorLayoutDiagram(
    roles: List<BowlSetRoleInfo>,
    modifier: Modifier = Modifier
) {
    if (roles.isEmpty()) return
    var selectedIdx by remember(roles) { mutableIntStateOf(0) }
    val nodeColors = listOf(
        AmberLight,
        CyanAccent,
        CoralAccent,
        Color(0xFF81C784),
        Color(0xFFBA68C8),
        GoldAccent,
        Color(0xFF4FC3F7),
        Color(0xFFFFB74D),
        Color(0xFFA1887F),
        Color(0xFFE57373),
        Color(0xFF90CAF9),
        Color(0xFFAED581)
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0A0F14))
            .border(1.dp, CyanAccent.copy(alpha = 0.50f), RoundedCornerShape(12.dp))
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "DISPOSIZIONE SUL PAVIMENTO • SESSIONE COLLETTIVA (${roles.size} CAMPANE + OPERATORE)",
            style = MaterialTheme.typography.labelSmall,
            color = CyanAccent,
            fontWeight = FontWeight.Bold
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(356.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * 0.50f
                val cy = size.height * 0.45f
                val outerRx = (size.width * 0.34f).coerceAtMost(132.dp.toPx())
                val outerRy = (size.height * 0.30f).coerceAtMost(84.dp.toPx())

                // Perimetro sala / tappeto acustico
                drawRoundRect(
                    color = Color(0xFF131D27),
                    topLeft = Offset(6.dp.toPx(), 4.dp.toPx()),
                    size = Size(size.width - 12.dp.toPx(), size.height - 28.dp.toPx()),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(12.dp.toPx(), 12.dp.toPx())
                )

                // Anello di risonanza ambientale
                drawOval(
                    color = CyanAccent.copy(alpha = 0.12f),
                    topLeft = Offset(cx - outerRx * 1.15f, cy - outerRy * 1.15f),
                    size = Size(outerRx * 2.30f, outerRy * 2.30f),
                    style = Stroke(width = 0.8.dp.toPx())
                )

                // Perimetro di appoggio delle campane sul pavimento (cuscini/anelli isolanti)
                drawOval(
                    color = GoldAccent.copy(alpha = 0.55f),
                    topLeft = Offset(cx - outerRx, cy - outerRy),
                    size = Size(outerRx * 2f, outerRy * 2f),
                    style = Stroke(
                        width = 1.3.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 5f), 0f)
                    )
                )

                // Area centrale dei tappetini dei partecipanti
                val groupRx = outerRx * 0.54f
                val groupRy = outerRy * 0.52f
                drawOval(
                    color = CyanAccent.copy(alpha = 0.14f),
                    topLeft = Offset(cx - groupRx, cy - groupRy),
                    size = Size(groupRx * 2f, groupRy * 2f)
                )
                drawOval(
                    color = CyanAccent.copy(alpha = 0.48f),
                    topLeft = Offset(cx - groupRx, cy - groupRy),
                    size = Size(groupRx * 2f, groupRy * 2f),
                    style = Stroke(width = 1.1.dp.toPx())
                )

                // Partecipanti disposti in cerchio nell'area centrale
                val matCount = 6
                for (p in 0 until matCount) {
                    val ang = (-PI / 2.0) + (2.0 * PI * p / matCount)
                    val mx = cx + (groupRx * 0.62f * cos(ang)).toFloat()
                    val my = cy + (groupRy * 0.62f * sin(ang)).toFloat()
                    drawCircle(
                        color = Color(0xFF26A69A).copy(alpha = 0.35f),
                        radius = 8.5.dp.toPx(),
                        center = Offset(mx, my)
                    )
                    drawCircle(
                        color = Color(0xFF80CBC4).copy(alpha = 0.90f),
                        radius = 4.2.dp.toPx(),
                        center = Offset(mx, my)
                    )
                }

                val centerTxtPaint = android.graphics.Paint().apply {
                    isAntiAlias = true
                    color = android.graphics.Color.parseColor("#ECEFF1")
                    textSize = 9.8.dp.toPx()
                    textAlign = android.graphics.Paint.Align.CENTER
                    isFakeBoldText = true
                }
                drawContext.canvas.nativeCanvas.drawText("AREA GRUPPO", cx, cy + 2.5.dp.toPx(), centerTxtPaint)

                // Postazione Operatore ben evidenziata in basso al centro-sinistra con corridoio di movimento
                val opX = cx
                val opY = cy + outerRy + 32.dp.toPx()
                drawRoundRect(
                    color = Color(0xFF241E10),
                    topLeft = Offset(opX - 44.dp.toPx(), opY - 11.dp.toPx()),
                    size = Size(88.dp.toPx(), 22.dp.toPx()),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx(), 8.dp.toPx())
                )
                drawRoundRect(
                    color = GoldAccent.copy(alpha = 0.85f),
                    topLeft = Offset(opX - 44.dp.toPx(), opY - 11.dp.toPx()),
                    size = Size(88.dp.toPx(), 22.dp.toPx()),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                    style = Stroke(width = 1.1.dp.toPx())
                )
                drawCircle(color = AmberLight, radius = 4.5.dp.toPx(), center = Offset(opX - 31.dp.toPx(), opY))
                val opPaint = android.graphics.Paint().apply {
                    isAntiAlias = true
                    color = android.graphics.Color.parseColor("#FFD54F")
                    textSize = 9.4.dp.toPx()
                    textAlign = android.graphics.Paint.Align.LEFT
                    isFakeBoldText = true
                }
                drawContext.canvas.nativeCanvas.drawText("OPERATORE", opX - 22.dp.toPx(), opY + 2.5.dp.toPx(), opPaint)

                // Archi di movimento dell'operatore lungo il corridoio perimetrale
                drawLine(
                    color = GoldAccent.copy(alpha = 0.45f),
                    start = Offset(opX - 46.dp.toPx(), opY),
                    end = Offset(cx - outerRx * 0.82f, cy + outerRy * 0.65f),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f), 0f)
                )
                drawLine(
                    color = GoldAccent.copy(alpha = 0.45f),
                    start = Offset(opX + 46.dp.toPx(), opY),
                    end = Offset(cx + outerRx * 0.82f, cy + outerRy * 0.65f),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f), 0f)
                )

                val numPaint = android.graphics.Paint().apply {
                    isAntiAlias = true
                    color = android.graphics.Color.parseColor("#141B22")
                    textSize = 10.5.dp.toPx()
                    textAlign = android.graphics.Paint.Align.CENTER
                    isFakeBoldText = true
                }
                val lblPaint = android.graphics.Paint().apply {
                    isAntiAlias = true
                    color = android.graphics.Color.WHITE
                    textSize = 9.4.dp.toPx()
                    isFakeBoldText = true
                }
                val subLblPaint = android.graphics.Paint().apply {
                    isAntiAlias = true
                    color = android.graphics.Color.parseColor("#80DEEA")
                    textSize = 8.6.dp.toPx()
                }
                val numYOff = (numPaint.descent() + numPaint.ascent()) / 2f

                // Distribuisce le campane lungo l'arco superiore/laterale lasciando libero il varco basso per l'Operatore
                val startAng = (-PI / 2.0) - (PI * 0.78)
                val sweepAng = PI * 1.56
                roles.forEachIndexed { idx, r ->
                    val ang = if (roles.size == 1) {
                        -PI / 2.0
                    } else {
                        startAng + (sweepAng * idx / (roles.size - 1))
                    }
                    val cosA = cos(ang).toFloat()
                    val sinA = sin(ang).toFloat()
                    val bx = cx + outerRx * cosA
                    val by = cy + outerRy * sinA
                    val col = nodeColors[idx % nodeColors.size]
                    val isSel = idx == selectedIdx

                    // Onda di propagazione verso l'area del gruppo
                    drawLine(
                        color = col.copy(alpha = if (isSel) 0.55f else 0.18f),
                        start = Offset(bx, by),
                        end = Offset(cx + groupRx * 0.85f * cosA, cy + groupRy * 0.85f * sinA),
                        strokeWidth = if (isSel) 1.4.dp.toPx() else 0.8.dp.toPx()
                    )

                    // Cuscino/anello isolante a pavimento
                    drawCircle(
                        color = Color(0xFF1C2833),
                        radius = if (isSel) 14.5.dp.toPx() else 12.dp.toPx(),
                        center = Offset(bx, by)
                    )
                    drawCircle(
                        color = col.copy(alpha = if (isSel) 0.92f else 0.48f),
                        radius = if (isSel) 14.5.dp.toPx() else 12.dp.toPx(),
                        center = Offset(bx, by),
                        style = Stroke(width = 1.dp.toPx())
                    )
                    drawCircle(color = col, radius = 8.5.dp.toPx(), center = Offset(bx, by))
                    drawContext.canvas.nativeCanvas.drawText("${idx + 1}", bx, by - numYOff, numPaint)

                    val lx = cx + (outerRx + 17.dp.toPx()) * cosA
                    val ly = cy + (outerRy + 16.dp.toPx()) * sinA
                    val align = when {
                        abs(cosA) < 0.22f -> android.graphics.Paint.Align.CENTER
                        cosA > 0f -> android.graphics.Paint.Align.LEFT
                        else -> android.graphics.Paint.Align.RIGHT
                    }
                    lblPaint.textAlign = align
                    subLblPaint.textAlign = align

                    val tag = "${r.bowlCode} • ${String.format(Locale.US, "%.0f", r.frequencyHz)}Hz"
                    val noteShort = r.noteName.substringBefore(" ").trim().takeIf { it.isNotBlank() && it != "--" } ?: "Pavimento"
                    drawContext.canvas.nativeCanvas.drawText(tag, lx, ly - 1.dp.toPx(), lblPaint)
                    drawContext.canvas.nativeCanvas.drawText(noteShort, lx, ly + 8.dp.toPx(), subLblPaint)
                }
            }

            // Legenda in basso
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color(0xFF131B26),
                border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.16f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "● Campane su cuscino/anello a pavimento",
                        fontSize = 8.sp,
                        color = CyanAccent,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = "■ Postazione & corridoio Operatore",
                        fontSize = 8.sp,
                        color = AmberLight,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            roles.forEachIndexed { idx, r ->
                FilterChip(
                    selected = idx == selectedIdx,
                    onClick = { selectedIdx = idx },
                    label = {
                        Text(
                            text = "${idx + 1}. ${r.bowlCode} (${String.format(Locale.US, "%.0f", r.frequencyHz)}Hz)",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                )
            }
        }

        roles.getOrNull(selectedIdx)?.let { activeRole ->
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = CardDarkBg,
                border = BorderStroke(0.8.dp, CyanAccent.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "${selectedIdx + 1}. ${activeRole.bowlCode} • ${activeRole.bowlName} — ${activeRole.roleTitle}",
                        style = MaterialTheme.typography.labelSmall,
                        color = AmberLight,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Pavimento: su cuscino/anello isolante lungo il perimetro (50–80 cm dal gruppo, varco libero per l'operatore)",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White
                    )
                    Text(
                        text = "Battente: ${activeRole.malletRecommendation}",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanAccent
                    )
                }
            }
        }
    }
}

@Composable
private fun SaveSetToArchiveDialog(
    setDesign: HarmonicSetDesignResult,
    loadedSavedSet: SavedHarmonicSetEntity? = null,
    defaultDurationMin: Int,
    onDismiss: () -> Unit,
    onConfirmSave: (name: String, notes: String, durationMin: Int, overwriteSet: SavedHarmonicSetEntity?) -> Unit
) {
    var overwriteExisting by remember(loadedSavedSet) { mutableStateOf(loadedSavedSet != null) }
    var nameText by remember(setDesign, loadedSavedSet) {
        mutableStateOf(
            loadedSavedSet?.name?.takeIf { it.isNotBlank() }
                ?: setDesign.setCharacterName.ifBlank { "Set Armonico (${setDesign.selectedBowls.size} campane)" }
        )
    }
    var durationText by remember(defaultDurationMin) { mutableStateOf(defaultDurationMin.toString()) }
    var notesText by remember(loadedSavedSet) { mutableStateOf(loadedSavedSet?.customFunctionNotes ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (overwriteExisting && loadedSavedSet != null) {
                    "Aggiorna Set (${loadedSavedSet.setCode})"
                } else {
                    "Salva Set nell'Archivio"
                },
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${setDesign.selectedBowls.size} campane • Compatibilità ${setDesign.overallSetHarmonyScore}/100",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                if (loadedSavedSet != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = overwriteExisting,
                            onClick = { overwriteExisting = true },
                            label = { Text("Aggiorna ${loadedSavedSet.setCode}", style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = !overwriteExisting,
                            onClick = { overwriteExisting = false },
                            label = { Text("Salva come Nuovo", style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                OutlinedTextField(
                    value = nameText,
                    onValueChange = { nameText = it },
                    label = { Text("Nome del Set") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = durationText,
                    onValueChange = { durationText = it },
                    label = { Text("Durata Sessione Consigliata (minuti)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notesText,
                    onValueChange = { notesText = it },
                    label = { Text("Note / Obiettivo Operativo (opzionale)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val dur = durationText.toIntOrNull()?.coerceIn(15, 120) ?: 45
                    onConfirmSave(
                        nameText.trim(),
                        notesText.trim(),
                        dur,
                        if (overwriteExisting) loadedSavedSet else null
                    )
                }
            ) {
                Text(
                    text = if (overwriteExisting && loadedSavedSet != null) "Aggiorna Set" else "Salva in Archivio",
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annulla")
            }
        }
    )
}

@Composable
private fun SavedSetsArchiveView(
    savedSets: List<SavedHarmonicSetEntity>,
    onLoadSet: (SavedHarmonicSetEntity) -> Unit,
    onPreviewPdf: (SavedHarmonicSetEntity) -> Unit,
    onPrintPdf: (SavedHarmonicSetEntity) -> Unit,
    onDeleteSet: (SavedHarmonicSetEntity) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var setPendingDelete by remember { mutableStateOf<SavedHarmonicSetEntity?>(null) }

    val filteredSets = remember(savedSets, query) {
        if (query.isBlank()) savedSets
        else savedSets.filter { s ->
            s.name.contains(query, ignoreCase = true) ||
                s.setCode.contains(query, ignoreCase = true) ||
                s.archetypeLabel.contains(query, ignoreCase = true) ||
                s.bowlCodes.any { it.contains(query, ignoreCase = true) }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Cerca set per codice, nome, archetipo o campana...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Default.Clear, contentDescription = "Pulisci")
                    }
                }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        if (filteredSets.isEmpty()) {
            LuxCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (savedSets.isEmpty()) "Nessun set salvato in archivio" else "Nessun set trovato",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Genera o valuta un set nella scheda 'Compositore Set' e premi 'Salva Set nell'Archivio Dedicato'.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            filteredSets.forEach { setItem ->
                LuxCard(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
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
                                    text = "${setItem.setCode}  •  ${setItem.bowlCodes.size} Campane  •  ${setItem.sessionDurationMinutes} min",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = setItem.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = "${setItem.overallSetHarmonyScore}/100",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { setPendingDelete = setItem },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Elimina set",
                                        tint = DangerRed,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        if (setItem.archetypeLabel.isNotBlank()) {
                            Text(
                                text = setItem.archetypeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberLight
                            )
                        }
                        Text(
                            text = "Campane: ${setItem.bowlCodes.joinToString(" • ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (setItem.customFunctionNotes.isNotBlank()) {
                            Text(
                                text = "Note: ${setItem.customFunctionNotes}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }

                        HorizontalDivider()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Button(
                                onClick = { onLoadSet(setItem) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = GoldAccent,
                                    contentColor = Color(0xFF1A1405)
                                ),
                                modifier = Modifier.weight(1.1f)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("Carica", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { onPreviewPdf(setItem) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("PDF", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { onPrintPdf(setItem) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("Stampa", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }

    setPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { setPendingDelete = null },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = DangerRed) },
            title = { Text("Eliminare il set salvato?", fontWeight = FontWeight.Bold) },
            text = { Text("Stai per eliminare \"${target.name}\" (${target.setCode}) dall'archivio dei set.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSet(target)
                        setPendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed, contentColor = Color.White)
                ) {
                    Text("Elimina", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { setPendingDelete = null }) {
                    Text("Annulla")
                }
            }
        )
    }
}

@Composable
private fun HarmonicSetConstellationView(
    bowls: List<SingingBowlEntity>,
    modifier: Modifier = Modifier
) {
    if (bowls.isEmpty()) return
    val sorted = remember(bowls) {
        bowls.sortedBy { (it.percussionAnalysis ?: it.rimmingAnalysis)?.fundamentalHz ?: Double.MAX_VALUE }
    }
    val goldGlow = Color(0xFFE8C166)
    val cyanGlow = Color(0xFF5CE1E6)
    val obsidianDeep = Color(0xFF070B10)
    val slateGlass = Color(0xFF131B24)

    // Calcolo sintetico degli intervalli armonici tra i nodi del set
    val intervalStats = remember(sorted) {
        var octaves = 0
        var fifths = 0
        var otherStrong = 0
        for (i in sorted.indices) {
            for (j in (i + 1) until sorted.size) {
                val fi = (sorted[i].percussionAnalysis ?: sorted[i].rimmingAnalysis)?.fundamentalHz ?: 0.0
                val fj = (sorted[j].percussionAnalysis ?: sorted[j].rimmingAnalysis)?.fundamentalHz ?: 0.0
                if (fi > 0.0 && fj > 0.0) {
                    val ratio = maxOf(fi, fj) / minOf(fi, fj)
                    when {
                        abs(ratio - 2.0) <= 0.10 || abs(ratio - 4.0) <= 0.18 -> octaves++
                        abs(ratio - 1.5) <= 0.08 || abs(ratio - 3.0) <= 0.14 -> fifths++
                        abs(ratio - 1.25) <= 0.06 || abs(ratio - 1.333) <= 0.06 -> otherStrong++
                    }
                }
            }
        }
        Triple(octaves, fifths, otherStrong)
    }

    val harmonicPairs = intervalStats.first + intervalStats.second + intervalStats.third
    val totalPairs = (sorted.size * (sorted.size - 1)) / 2
    val consonanceHint = if (totalPairs > 0) {
        ((harmonicPairs.toDouble() / totalPairs.toDouble()) * 100.0).coerceIn(0.0, 100.0).toInt()
    } else 100

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                brush = androidx.compose.ui.graphics.Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF182433),
                        Color(0xFF0E151E),
                        obsidianDeep
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = androidx.compose.ui.graphics.Brush.linearGradient(
                    colors = listOf(
                        goldGlow.copy(alpha = 0.65f),
                        cyanGlow.copy(alpha = 0.25f),
                        goldGlow.copy(alpha = 0.40f)
                    )
                ),
                shape = RoundedCornerShape(18.dp)
            )
            .padding(horizontal = 14.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header elegante stile Bronzo & Notte UI
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "COSTELLAZIONE ARMONICA",
                    style = MaterialTheme.typography.labelMedium,
                    color = goldGlow,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp
                )
                Text(
                    text = "${sorted.size} campane ordinate per frequenza fondamentale",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (sorted.size >= 2) {
                Surface(
                    color = cyanGlow.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, cyanGlow.copy(alpha = 0.42f))
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "LEGAMI",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 8.5.sp,
                            color = cyanGlow
                        )
                        Text(
                            text = "$harmonicPairs/$totalPairs",
                            style = MaterialTheme.typography.labelLarge.merge(TechnicalNumericStyle),
                            color = Color.White
                        )
                    }
                }
            }
        }

        // Canvas della costellazione potenziato (halo multilivello, curve morbide e nodi gioiello)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(318.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    brush = androidx.compose.ui.graphics.Brush.radialGradient(
                        colors = listOf(Color(0xFF16212E), Color(0xFF0A0F15))
                    )
                )
                .border(0.8.dp, Color(0xFF2A3642).copy(alpha = 0.8f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val maxR = (minOf(size.width * 0.30f, size.height * 0.31f)).coerceAtMost(98.dp.toPx())

                // Bagliore radiale ambientale a doppio strato
                drawCircle(
                    brush = androidx.compose.ui.graphics.Brush.radialGradient(
                        colors = listOf(
                            goldGlow.copy(alpha = 0.22f),
                            cyanGlow.copy(alpha = 0.08f),
                            Color.Transparent
                        ),
                        center = Offset(cx, cy),
                        radius = maxR * 1.45f
                    ),
                    radius = maxR * 1.45f,
                    center = Offset(cx, cy)
                )

                // Cerchi orbitali sottili con accento sull'orbita esterna
                for (ring in 1..4) {
                    val rr = maxR * (ring / 4f)
                    drawCircle(
                        color = when (ring) {
                            4 -> goldGlow.copy(alpha = 0.42f)
                            2 -> cyanGlow.copy(alpha = 0.16f)
                            else -> Color(0xFF2A3642).copy(alpha = 0.55f)
                        },
                        radius = rr,
                        center = Offset(cx, cy),
                        style = Stroke(width = if (ring == 4) 1.2.dp.toPx() else 0.7.dp.toPx())
                    )
                }

                // Tacche di precisione attorno all'orbita esterna (stile strumento scientifico)
                for (t in 0 until 24) {
                    val a = (2.0 * PI * t / 24.0)
                    val inner = if (t % 6 == 0) maxR - 5.dp.toPx() else maxR - 2.5.dp.toPx()
                    val outer = maxR + 3.dp.toPx()
                    drawLine(
                        color = if (t % 6 == 0) goldGlow.copy(alpha = 0.55f) else Color(0xFF3E4E5E).copy(alpha = 0.45f),
                        start = Offset(cx + (inner * cos(a)).toFloat(), cy + (inner * sin(a)).toFloat()),
                        end = Offset(cx + (outer * cos(a)).toFloat(), cy + (outer * sin(a)).toFloat()),
                        strokeWidth = if (t % 6 == 0) 1.2.dp.toPx() else 0.7.dp.toPx()
                    )
                }

                // Posizioni dei nodi disposti in senso orario partendo dall'alto
                val points = sorted.mapIndexed { idx, _ ->
                    val angle = (-PI / 2.0) + (2.0 * PI * idx / sorted.size)
                    Offset(
                        x = cx + (maxR * cos(angle)).toFloat(),
                        y = cy + (maxR * sin(angle)).toFloat()
                    )
                }

                // Raggi radiali sottili verso il centro
                points.forEach { pt ->
                    drawLine(
                        color = goldGlow.copy(alpha = 0.12f),
                        start = Offset(cx, cy),
                        end = pt,
                        strokeWidth = 0.8.dp.toPx()
                    )
                }

                // Archi di connessione armonica (Ottave ciano, Quinte oro, altri sottili)
                for (i in points.indices) {
                    for (j in (i + 1) until points.size) {
                        val isAdjacent = (j == i + 1) || (i == 0 && j == points.lastIndex)
                        val fi = (sorted[i].percussionAnalysis ?: sorted[i].rimmingAnalysis)?.fundamentalHz ?: 0.0
                        val fj = (sorted[j].percussionAnalysis ?: sorted[j].rimmingAnalysis)?.fundamentalHz ?: 0.0
                        val ratio = if (fi > 0.0 && fj > 0.0) maxOf(fi, fj) / minOf(fi, fj) else 0.0
                        val isOctave = abs(ratio - 2.0) <= 0.10 || abs(ratio - 4.0) <= 0.18
                        val isFifth = abs(ratio - 1.5) <= 0.08 || abs(ratio - 3.0) <= 0.14

                        val lineColor = when {
                            isOctave -> cyanGlow
                            isFifth -> goldGlow
                            isAdjacent -> goldGlow.copy(alpha = 0.72f)
                            else -> cyanGlow.copy(alpha = 0.22f)
                        }
                        val isStrong = isOctave || isFifth || isAdjacent
                        if (isStrong) {
                            // Alone luminoso esterno
                            drawLine(
                                color = lineColor.copy(alpha = 0.16f),
                                start = points[i],
                                end = points[j],
                                strokeWidth = 6.0.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = lineColor.copy(alpha = 0.34f),
                                start = points[i],
                                end = points[j],
                                strokeWidth = 2.8.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                        drawLine(
                            color = lineColor.copy(alpha = if (isStrong) 0.96f else 0.25f),
                            start = points[i],
                            end = points[j],
                            strokeWidth = if (isStrong) 1.5.dp.toPx() else 0.75.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }

                // Nucleo centrale con halo multi-strato
                drawCircle(
                    brush = androidx.compose.ui.graphics.Brush.radialGradient(
                        colors = listOf(goldGlow.copy(alpha = 0.50f), Color.Transparent),
                        center = Offset(cx, cy),
                        radius = 28.dp.toPx()
                    ),
                    radius = 28.dp.toPx(),
                    center = Offset(cx, cy)
                )
                drawCircle(color = goldGlow.copy(alpha = 0.32f), radius = 12.dp.toPx(), center = Offset(cx, cy))
                drawCircle(color = goldGlow, radius = 4.6.dp.toPx(), center = Offset(cx, cy))
                drawCircle(color = Color.White.copy(alpha = 0.9f), radius = 1.8.dp.toPx(), center = Offset(cx, cy))

                val codePaint = android.graphics.Paint().apply {
                    isAntiAlias = true
                    color = android.graphics.Color.WHITE
                    textSize = 8.4.dp.toPx()
                    isFakeBoldText = true
                }
                val freqPaint = android.graphics.Paint().apply {
                    isAntiAlias = true
                    color = android.graphics.Color.parseColor("#E8C166")
                    textSize = 7.6.dp.toPx()
                }
                val numPaint = android.graphics.Paint().apply {
                    isAntiAlias = true
                    color = android.graphics.Color.parseColor("#0A0F15")
                    textSize = 9.0.dp.toPx()
                    textAlign = android.graphics.Paint.Align.CENTER
                    isFakeBoldText = true
                }
                val numYOff = (numPaint.descent() + numPaint.ascent()) / 2f

                sorted.forEachIndexed { idx, b ->
                    val angle = (-PI / 2.0) + (2.0 * PI * idx / sorted.size)
                    val cosA = cos(angle).toFloat()
                    val sinA = sin(angle).toFloat()
                    val pt = points[idx]
                    val nodeAccent = if (idx % 2 == 0) goldGlow else cyanGlow
                    val ac = b.percussionAnalysis ?: b.rimmingAnalysis
                    val noteClean = ac?.let {
                        val raw = if (it.preferredReference == TuningReference.HZ_432) it.noteName432 else it.noteName440
                        raw.substringBefore(" ").trim()
                    } ?: ""
                    val hzTxt = ac?.let {
                        if (noteClean.isNotBlank()) "${String.format(Locale.US, "%.0f", it.fundamentalHz)} Hz • $noteClean"
                        else "${String.format(Locale.US, "%.0f", it.fundamentalHz)} Hz"
                    } ?: "—"

                    // Nodo gioiello con doppio glow
                    drawCircle(
                        brush = androidx.compose.ui.graphics.Brush.radialGradient(
                            colors = listOf(nodeAccent.copy(alpha = 0.45f), Color.Transparent),
                            center = pt,
                            radius = 20.dp.toPx()
                        ),
                        radius = 20.dp.toPx(),
                        center = pt
                    )
                    drawCircle(color = Color(0xFF0A0F15), radius = 11.dp.toPx(), center = pt)
                    drawCircle(color = nodeAccent, radius = 9.5.dp.toPx(), center = pt)
                    drawCircle(color = Color.White.copy(alpha = 0.35f), radius = 9.5.dp.toPx(), center = pt, style = Stroke(width = 1.dp.toPx()))
                    drawContext.canvas.nativeCanvas.drawText(
                        "${idx + 1}",
                        pt.x,
                        pt.y - numYOff,
                        numPaint
                    )

                    // Etichetta esterna posizionata fuori dall'orbita
                    val labelR = maxR + 24.dp.toPx()
                    val lx = cx + labelR * cosA
                    val ly = cy + labelR * sinA
                    val align = when {
                        cosA > 0.30f -> android.graphics.Paint.Align.LEFT
                        cosA < -0.30f -> android.graphics.Paint.Align.RIGHT
                        else -> android.graphics.Paint.Align.CENTER
                    }
                    codePaint.textAlign = align
                    freqPaint.textAlign = align
                    val shortCode = b.catalogCode.take(10)
                    drawContext.canvas.nativeCanvas.drawText(shortCode, lx, ly - 2f, codePaint)
                    drawContext.canvas.nativeCanvas.drawText(hzTxt, lx, ly + 10.dp.toPx(), freqPaint)
                }
            }
        }

        // Legenda e pill di riepilogo armonico
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(cyanGlow))
                Text("Ottave (${intervalStats.first})", style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(goldGlow))
                Text("Quinte/3x (${intervalStats.second})", style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1)
            }
            if (sorted.size >= 2) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(slateGlass).border(1.dp, goldGlow.copy(alpha = 0.6f), CircleShape))
                    Text("Coerenza ~$consonanceHint%", style = MaterialTheme.typography.labelSmall, color = goldGlow, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ThreeLevelSelectorRow(
    title: String,
    subtitle: String,
    value: Int,
    onValueChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(0, 1, 2, 3).forEach { lvl ->
                FilterChip(
                    selected = value == lvl,
                    onClick = { onValueChange(lvl) },
                    label = {
                        Text(
                            text = "$lvl",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (value == lvl) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun ArchiveBowlMultiPickerDialog(
    bowls: List<SingingBowlEntity>,
    initialSelectedIds: List<Long>,
    maxSelection: Int = 9,
    onDismiss: () -> Unit,
    onConfirm: (List<Long>) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedIds by remember(initialSelectedIds) { mutableStateOf(initialSelectedIds) }

    val filtered = remember(bowls, searchQuery) {
        if (searchQuery.isBlank()) bowls
        else bowls.filter { b ->
            val ac = b.percussionAnalysis ?: b.rimmingAnalysis
            val note432 = ac?.noteName432 ?: ""
            val note440 = ac?.noteName440 ?: ""
            b.name.contains(searchQuery, ignoreCase = true) ||
                b.catalogCode.contains(searchQuery, ignoreCase = true) ||
                b.bowlTypology.label.contains(searchQuery, ignoreCase = true) ||
                note432.contains(searchQuery, ignoreCase = true) ||
                note440.contains(searchQuery, ignoreCase = true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Archivio Completo (${selectedIds.size}/$maxSelection)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                if (selectedIds.isNotEmpty()) {
                    TextButton(
                        onClick = { selectedIds = emptyList() },
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) {
                        Text("Svuota", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Cerca codice, nome, tipologia o nota...") },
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

                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered, key = { it.id }) { bowl ->
                        val isChecked = bowl.id in selectedIds
                        val canSelectMore = selectedIds.size < maxSelection
                        val ac = bowl.percussionAnalysis ?: bowl.rimmingAnalysis
                        val f0Info = ac?.let {
                            val note = if (it.preferredReference == TuningReference.HZ_432) it.noteName432 else it.noteName440
                            "${String.format(Locale.US, "%.1f", it.fundamentalHz)} Hz ($note)"
                        } ?: "Nessuna misura"

                        Surface(
                            onClick = {
                                selectedIds = when {
                                    isChecked -> selectedIds - bowl.id
                                    canSelectMore -> selectedIds + bowl.id
                                    else -> selectedIds
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isChecked) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            },
                            border = BorderStroke(
                                1.dp,
                                if (isChecked) GoldAccent else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    enabled = isChecked || canSelectMore,
                                    onCheckedChange = { checked ->
                                        selectedIds = when {
                                            !checked -> selectedIds - bowl.id
                                            canSelectMore -> selectedIds + bowl.id
                                            else -> selectedIds
                                        }
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${bowl.catalogCode} • ${bowl.name}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${bowl.bowlTypology.label} (${bowl.ageCategory.label}) • Ø ${String.format(Locale.US, "%.0f", bowl.diameterMm)} mm",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "F0: $f0Info  •  Score ${bowl.totalQualityScore}/100",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedIds) }
            ) {
                Text("Conferma (${selectedIds.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annulla")
            }
        }
    )
}

private fun formatCleanNumber(v: Double): String =
    if (v % 1.0 == 0.0) v.toLong().toString() else String.format(Locale.US, "%.1f", v)

@Composable
fun SaveBowlDialog(
    existingBowl: SingingBowlEntity? = null,
    existingCodes: Set<String> = emptySet(),
    initialPhotoPaths: List<String> = existingBowl?.photoPaths ?: emptyList(),
    onPhotoError: (String) -> Unit = {},
    onDismiss: () -> Unit,
    onConfirmSave: (
        catalogCode: String,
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
    val bowlKey = existingBowl?.id ?: -1L
    var catalogCodeText by rememberSaveable(bowlKey) { mutableStateOf(existingBowl?.catalogCode ?: "") }
    var name by rememberSaveable(bowlKey) { mutableStateOf(existingBowl?.name ?: "") }
    val normalizedExistingCodes = remember(existingCodes) {
        existingCodes.map { it.trim().uppercase(Locale.US) }.toSet()
    }
    val trimmedCode = catalogCodeText.trim()
    val isUnchangedOriginalCode = existingBowl != null &&
        trimmedCode.equals(existingBowl.catalogCode.trim(), ignoreCase = true)
    val collidesWithAnotherBowl = trimmedCode.isNotBlank() &&
        trimmedCode.uppercase(Locale.US) in normalizedExistingCodes
    val isCodeDuplicate = collidesWithAnotherBowl && !isUnchangedOriginalCode
    val isLegacySharedCode = collidesWithAnotherBowl && isUnchangedOriginalCode
    val suggestedUniqueCode = remember(normalizedExistingCodes, existingBowl) {
        val allNums = normalizedExistingCodes.mapNotNull { c ->
            Regex("""(\d+)$""").find(c)?.groupValues?.getOrNull(1)?.toIntOrNull()
        }
        var nextNum = (allNums.maxOrNull() ?: 0) + 1
        var candidate = String.format(Locale.US, "TSL-2026-%03d", nextNum)
        while (candidate.uppercase(Locale.US) in normalizedExistingCodes) {
            nextNum++
            candidate = String.format(Locale.US, "TSL-2026-%03d", nextNum)
        }
        candidate
    }

    var diameterText by rememberSaveable(bowlKey) {
        mutableStateOf(existingBowl?.diameterMm?.let { formatCleanNumber(it) } ?: "210")
    }
    var heightText by rememberSaveable(bowlKey) {
        mutableStateOf(existingBowl?.heightMm?.let { formatCleanNumber(it) } ?: "95")
    }
    var weightText by rememberSaveable(bowlKey) {
        mutableStateOf(existingBowl?.weightGrams?.let { formatCleanNumber(it) } ?: "1100")
    }
    var rimText by rememberSaveable(bowlKey) {
        mutableStateOf(existingBowl?.rimThicknessMm?.let { formatCleanNumber(it) } ?: "3.5")
    }
    var selectedTypology by rememberSaveable(bowlKey) {
        mutableStateOf(existingBowl?.bowlTypology ?: BowlTypology.THADOBATI)
    }
    var typologyMenuExpanded by remember { mutableStateOf(false) }
    var alloyMenuExpanded by remember { mutableStateOf(false) }
    var craftMenuExpanded by remember { mutableStateOf(false) }
    var categoryMenuExpanded by remember { mutableStateOf(false) }
    var selectedAge by rememberSaveable(bowlKey) {
        mutableStateOf(existingBowl?.ageCategory ?: BowlAgeCategory.ANTICA)
    }
    var selectedAlloy by rememberSaveable(bowlKey) {
        mutableStateOf(existingBowl?.alloyType ?: AlloyType.SEVEN_METALS_BRONZE)
    }
    var selectedCraft by rememberSaveable(bowlKey) {
        mutableStateOf(existingBowl?.craftsmanshipType ?: CraftsmanshipType.HAND_HAMMERED)
    }
    var origin by rememberSaveable(bowlKey) {
        mutableStateOf(existingBowl?.originRegion ?: "Nepal / Himalaya")
    }
    var era by rememberSaveable(bowlKey) {
        mutableStateOf(existingBowl?.estimatedEra ?: "")
    }
    var purchasePriceText by rememberSaveable(bowlKey) {
        mutableStateOf(existingBowl?.purchasePriceEur?.let { formatCleanNumber(it) } ?: "0")
    }
    var estimatedValueText by rememberSaveable(bowlKey) {
        mutableStateOf(existingBowl?.estimatedValueEur?.let { formatCleanNumber(it) } ?: "0")
    }
    var selectedCategory by rememberSaveable(bowlKey) {
        mutableStateOf(existingBowl?.usageCategory ?: BowlUsageCategory.entries.first())
    }
    var notes by rememberSaveable(bowlKey) {
        mutableStateOf(existingBowl?.conditionNotes ?: "")
    }
    var photoPaths by rememberSaveable(bowlKey) {
        mutableStateOf(initialPhotoPaths)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (existingBowl != null) {
                    "Modifica / Aggiorna (${existingBowl.catalogCode})"
                } else {
                    "Archivia Campana in Catalogo"
                },
                fontWeight = FontWeight.Bold
            )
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
                    value = catalogCodeText,
                    onValueChange = { catalogCodeText = it },
                    label = { Text("Codice Archivio (vuoto = automatico)") },
                    placeholder = { Text("es. $suggestedUniqueCode") },
                    isError = isCodeDuplicate,
                    trailingIcon = {
                        if (isCodeDuplicate || isLegacySharedCode) {
                            TextButton(
                                onClick = { catalogCodeText = suggestedUniqueCode },
                                contentPadding = PaddingValues(horizontal = 6.dp)
                            ) {
                                Text("Rigenera", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    },
                    supportingText = {
                        when {
                            isCodeDuplicate -> Text("Codice già in uso da un'altra campana: tocca Rigenera o cambialo")
                            isLegacySharedCode -> Text(
                                "Nota: codice condiviso con un'altra scheda (puoi salvare così o toccare Rigenera → $suggestedUniqueCode)",
                                color = AmberLight
                            )
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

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

                // Selezione Tipologia tramite tendina (Dropdown)
                Text("Tipologia Campana:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { typologyMenuExpanded = true },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(selectedTypology.label, fontWeight = FontWeight.SemiBold)
                            Icon(Icons.Default.ArrowDropDown, contentDescription = "Seleziona tipologia")
                        }
                    }
                    DropdownMenu(
                        expanded = typologyMenuExpanded,
                        onDismissRequest = { typologyMenuExpanded = false },
                        modifier = Modifier.fillMaxWidth(0.75f)
                    ) {
                        BowlTypology.entries.forEach { typ ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = typ.label,
                                        fontWeight = if (typ == selectedTypology) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    selectedTypology = typ
                                    typologyMenuExpanded = false
                                }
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

                Text("Lega Metallica:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { alloyMenuExpanded = true },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(selectedAlloy.label, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Icon(Icons.Default.ArrowDropDown, contentDescription = "Seleziona lega")
                        }
                    }
                    DropdownMenu(
                        expanded = alloyMenuExpanded,
                        onDismissRequest = { alloyMenuExpanded = false },
                        modifier = Modifier.fillMaxWidth(0.75f)
                    ) {
                        AlloyType.entries.forEach { al ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = al.label,
                                        fontWeight = if (al == selectedAlloy) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    selectedAlloy = al
                                    alloyMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                Text("Lavorazione / Manifattura:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { craftMenuExpanded = true },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(selectedCraft.label, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Icon(Icons.Default.ArrowDropDown, contentDescription = "Seleziona lavorazione")
                        }
                    }
                    DropdownMenu(
                        expanded = craftMenuExpanded,
                        onDismissRequest = { craftMenuExpanded = false },
                        modifier = Modifier.fillMaxWidth(0.75f)
                    ) {
                        CraftsmanshipType.entries.forEach { cr ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = cr.label,
                                        fontWeight = if (cr == selectedCraft) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    selectedCraft = cr
                                    craftMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = origin,
                        onValueChange = { origin = it },
                        label = { Text("Origine / Regione") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = era,
                        onValueChange = { era = it },
                        label = { Text("Epoca stimata") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Text("Destinazione d'Uso:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { categoryMenuExpanded = true },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(selectedCategory.label, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Icon(Icons.Default.ArrowDropDown, contentDescription = "Seleziona destinazione")
                        }
                    }
                    DropdownMenu(
                        expanded = categoryMenuExpanded,
                        onDismissRequest = { categoryMenuExpanded = false },
                        modifier = Modifier.fillMaxWidth(0.75f)
                    ) {
                        BowlUsageCategory.entries.forEach { cat ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = cat.label,
                                        fontWeight = if (cat == selectedCategory) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    selectedCategory = cat
                                    categoryMenuExpanded = false
                                }
                            )
                        }
                    }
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
                enabled = !isCodeDuplicate,
                onClick = {
                    val diam = diameterText.replace(',', '.').toDoubleOrNull() ?: 210.0
                    val height = heightText.replace(',', '.').toDoubleOrNull() ?: (diam * 0.45)
                    val weight = weightText.replace(',', '.').toDoubleOrNull() ?: 1100.0
                    val rim = rimText.replace(',', '.').toDoubleOrNull() ?: 3.5
                    val purchase = purchasePriceText.replace(',', '.').toDoubleOrNull() ?: 0.0
                    val estVal = estimatedValueText.replace(',', '.').toDoubleOrNull() ?: 0.0

                    onConfirmSave(
                        catalogCodeText.trim(),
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
                Text(if (existingBowl != null) "Salva Modifiche" else "Salva in Catalogo")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annulla")
            }
        }
    )
}
