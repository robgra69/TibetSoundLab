package com.tibetsound.lab.export

import com.tibetsound.lab.data.local.SavedHarmonicSetEntity
import com.tibetsound.lab.data.local.SingingBowlEntity
import com.tibetsound.lab.domain.comparator.CompatibilityMatrixReport
import com.tibetsound.lab.domain.comparator.HarmonicSetDesignResult
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object CsvJsonExporter {

    private val prettyJson = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun exportToCsv(bowls: List<SingingBowlEntity>, outputCsvFile: File): File {
        FileOutputStream(outputCsvFile).bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.write("\uFEFF")
            val headers = buildList {
                addAll(
                    listOf(
                        "CodiceCatalogo", "Nome", "TipoCampana", "Epoca_NuovaAntica", "Categoria",
                        "Diametro_mm", "Altezza_mm", "Peso_g", "SpessoreBordo_mm",
                        "Lega", "Lavorazione", "Origine", "EpocaDettaglio",
                        "PrezzoAcquisto_EUR", "Valutazione_EUR",
                        "Fondamentale_Hz", "Secondaria_Hz", "Terza_Hz",
                        "Stabilita_Intonazione_Cents",
                        "Nota_432", "Cents_432", "Nota_440", "Cents_440",
                        "Riferimento_Selezionato", "Tecnica_Rilevata",
                        "Sustain_RT60_s", "Sustain_T20_s", "Sustain_T30_s",
                        "Schroeder_EDT_s", "Sustain_Selettivo_Ratio",
                        "Consonanza_Modale_0_100", "Profondita_Sonora_0_100",
                        "Battimenti_WhaWha_Hz", "Profondita_Battimento_Pct",
                        "HNR_dB", "Centroide_Spettrale_Hz", "Spectral_Bloom_Ratio",
                        "Indice_Inarmonicita_Cents", "Spectral_Flatness",
                        "Banda_Sub_Pct", "Banda_Corpo_Pct", "Banda_Acuti_Pct",
                        "Profilo_Morfologico",
                        "Quality_Score", "SubScore_Acustico", "SubScore_Artigianale",
                        "Score_SustainBalance", "Score_RicchezzaModale", "Score_StabilitaPitch",
                        "Calore_Timbrico_0_100", "Categoria_Calore",
                        "Vibrazione_Somatica_0_100", "Livello_Vibrazione",
                        "Penetrazione_Sonora_0_100", "Livello_Penetrazione",
                        "Fascia_Qualita"
                    )
                )
                for (pIdx in 1..6) {
                    add("P${pIdx}_Modo")
                    add("P${pIdx}_Freq_Hz")
                    add("P${pIdx}_Rapporto")
                    add("P${pIdx}_AmpRel_dB")
                    add("P${pIdx}_Battimento_Hz")
                    add("P${pIdx}_RT60_s")
                }
            }
            writer.write(headers.joinToString(";"))
            writer.newLine()

            for (b in bowls) {
                val ac = b.percussionAnalysis ?: b.rimmingAnalysis
                val rowValues = buildList {
                    add(escapeCsv(b.catalogCode))
                    add(escapeCsv(b.name))
                    add(escapeCsv(b.bowlTypology.label))
                    add(escapeCsv(b.ageCategory.label))
                    add(escapeCsv(b.usageCategory.label))
                    add(String.format("%.1f", b.diameterMm))
                    add(String.format("%.1f", b.heightMm))
                    add(String.format("%.1f", b.weightGrams))
                    add(String.format("%.1f", b.rimThicknessMm))
                    add(escapeCsv(b.alloyType.label))
                    add(escapeCsv(b.craftsmanshipType.label))
                    add(escapeCsv(b.originRegion))
                    add(escapeCsv(b.estimatedEra))
                    add(String.format("%.2f", b.purchasePriceEur))
                    add(String.format("%.2f", b.estimatedValueEur))

                    add(ac?.let { String.format("%.2f", it.fundamentalHz) } ?: "")
                    add(ac?.takeIf { it.secondaryHz > 0.0 }?.let { String.format("%.2f", it.secondaryHz) } ?: "")
                    add(ac?.takeIf { it.tertiaryHz > 0.0 }?.let { String.format("%.2f", it.tertiaryHz) } ?: "")
                    add(ac?.let { String.format("%.2f", it.fundamentalStabilityCents) } ?: "")
                    add(escapeCsv(ac?.noteName432 ?: ""))
                    add(ac?.let { String.format("%+.1f", it.centsDeviation432) } ?: "")
                    add(escapeCsv(ac?.noteName440 ?: ""))
                    add(ac?.let { String.format("%+.1f", it.centsDeviation440) } ?: "")
                    add(escapeCsv(ac?.preferredReference?.label ?: ""))
                    add(escapeCsv(ac?.detectedExcitationMode?.label ?: ""))
                    add(ac?.let { String.format("%.2f", it.sustainRt60Sec) } ?: "")
                    add(ac?.let { String.format("%.2f", it.sustainT20Sec) } ?: "")
                    add(ac?.let { String.format("%.2f", it.sustainT30Sec) } ?: "")
                    add(ac?.let { String.format("%.2f", it.schroederEdtSec) } ?: "")
                    add(ac?.let { String.format("%.2f", it.selectiveSustainRatio) } ?: "")
                    add(ac?.let { String.format("%.1f", it.modalConsonanceIndex) } ?: "")
                    add(ac?.let { String.format("%.1f", it.soundDepthIndex) } ?: "")
                    add(ac?.let { String.format("%.2f", it.beatFrequencyHz) } ?: "")
                    add(ac?.let { String.format("%.1f", it.beatModulationDepthPercent) } ?: "")
                    add(ac?.let { String.format("%.1f", it.harmonicToNoiseRatioDb) } ?: "")
                    add(ac?.let { String.format("%.1f", it.spectralCentroidHz) } ?: "")
                    add(ac?.let { String.format("%.2f", it.spectralBloomRatio) } ?: "")
                    add(ac?.let { String.format("%.1f", it.inharmonicityIndex) } ?: "")
                    add(ac?.let { String.format("%.4f", it.spectralFlatness) } ?: "")
                    add(ac?.let { String.format("%.1f", it.bandBalance.subWarmthPercent) } ?: "")
                    add(ac?.let { String.format("%.1f", it.bandBalance.bodyMidPercent) } ?: "")
                    add(ac?.let { String.format("%.1f", it.bandBalance.shimmerHighPercent) } ?: "")
                    add(escapeCsv(ac?.acousticMorphologyProfile ?: ""))

                    val bio = b.qualityReport.bioacousticProfile
                    add(b.totalQualityScore.toString())
                    add(b.qualityReport.acousticSubScore.toString())
                    add(b.qualityReport.craftsmanshipSubScore.toString())
                    add(b.qualityReport.sustainBalanceScore.toString())
                    add(b.qualityReport.modalRichnessScore.toString())
                    add(b.qualityReport.pitchStabilityScore.toString())
                    add(bio.timbreWarmthScore.toString())
                    add(escapeCsv(bio.warmthCategory))
                    add(bio.somaticVibrationScore.toString())
                    add(escapeCsv(bio.vibrationTier))
                    add(bio.soundPenetrationScore.toString())
                    add(escapeCsv(bio.penetrationTier))
                    add(escapeCsv(b.qualityReport.qualityTier))

                    for (pIdx in 0 until 6) {
                        val p = ac?.partials?.getOrNull(pIdx)
                        add(escapeCsv(p?.modalLabel ?: ""))
                        add(p?.let { String.format("%.2f", it.frequencyHz) } ?: "")
                        add(p?.let { String.format("%.3f", it.ratioToFundamental) } ?: "")
                        add(p?.let { String.format("%+.1f", it.relativeDb) } ?: "")
                        add(p?.beatFrequencyHz?.let { String.format("%.2f", it) } ?: "")
                        add(p?.decayRt60Sec?.let { String.format("%.2f", it) } ?: "")
                    }
                }
                writer.write(rowValues.joinToString(";"))
                writer.newLine()
            }
        }
        return outputCsvFile
    }

    fun exportCompatibilityMatrixCsv(matrix: CompatibilityMatrixReport, outputCsvFile: File): File {
        FileOutputStream(outputCsvFile).bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.write("\uFEFF")
            val header = listOf("Campana / Freq (Hz)") + matrix.bowlNames.mapIndexed { idx, name ->
                "$name (${String.format("%.1f", matrix.frequenciesHz[idx])} Hz)"
            }
            writer.write(header.joinToString(";") { escapeCsv(it) })
            writer.newLine()

            for (i in matrix.bowlNames.indices) {
                val rowLabel = "${matrix.bowlCodes[i]} - ${matrix.bowlNames[i]} (${String.format("%.1f", matrix.frequenciesHz[i])} Hz)"
                val row = listOf(escapeCsv(rowLabel)) + matrix.matrixScores[i].map { it.toString() }
                writer.write(row.joinToString(";"))
                writer.newLine()
            }

            writer.newLine()
            writer.write(
                listOf(
                    "Campana A", "Campana B", "Freq A (Hz)", "Freq B (Hz)",
                    "Intervallo", "Just Intonation", "Battimento Diretto (Hz)",
                    "Consonanza (0-100)", "Nota Terapeutica"
                ).joinToString(";")
            )
            writer.newLine()
            for (p in matrix.pairDetails) {
                writer.write(
                    listOf(
                        escapeCsv(p.bowlAName),
                        escapeCsv(p.bowlBName),
                        String.format("%.2f", p.freqAHz),
                        String.format("%.2f", p.freqBHz),
                        escapeCsv(p.intervalDescription),
                        escapeCsv(p.justIntonationMatch ?: "-"),
                        p.directBeatHz?.let { String.format("%.2f", it) } ?: "-",
                        p.consonanceScore.toString(),
                        escapeCsv(p.therapeuticRecommendation)
                    ).joinToString(";")
                )
                writer.newLine()
            }
        }
        return outputCsvFile
    }

    fun exportHarmonicSetJson(setDesign: HarmonicSetDesignResult, outputJsonFile: File): File {
        val jsonContent = prettyJson.encodeToString(setDesign)
        outputJsonFile.writeText(jsonContent, Charsets.UTF_8)
        return outputJsonFile
    }

    fun parseCatalogBackupJson(rawJson: String): List<SingingBowlEntity> {
        val trimmed = rawJson.trim().removePrefix("\uFEFF")
        return prettyJson.decodeFromString<List<SingingBowlEntity>>(trimmed)
    }

    fun parseSavedSetsBackupJson(rawJson: String): List<SavedHarmonicSetEntity> {
        val trimmed = rawJson.trim().removePrefix("\uFEFF")
        return prettyJson.decodeFromString<List<SavedHarmonicSetEntity>>(trimmed)
    }

    /** Esito di un backup ZIP: quanti file multimediali inclusi e quanti citati ma non trovati. */
    data class BackupResult(
        val file: File,
        val bowls: Int,
        val savedSets: Int,
        val photos: Int,
        val audio: Int,
        val missingFiles: Int
    )

    fun exportFullBackupZip(
        bowls: List<SingingBowlEntity>,
        outputZipFile: File,
        savedSets: List<SavedHarmonicSetEntity> = emptyList()
    ): File = exportFullBackupZipDetailed(bowls, outputZipFile, savedSets).file

    /**
     * Crea il backup completo in modo sicuro: scrive su un file temporaneo, lo rilegge per verificarlo
     * (ZIP valido, JSON presenti) e solo allora sostituisce il file finale. Include un manifest con i conteggi.
     */
    fun exportFullBackupZipDetailed(
        bowls: List<SingingBowlEntity>,
        outputZipFile: File,
        savedSets: List<SavedHarmonicSetEntity> = emptyList()
    ): BackupResult {
        val jsonContent = prettyJson.encodeToString(bowls)
        val setsJsonContent = prettyJson.encodeToString(savedSets)
        val tmpFile = File(outputZipFile.parentFile, outputZipFile.name + ".tmp")
        if (tmpFile.exists()) tmpFile.delete()

        var photos = 0
        var audio = 0
        var missing = 0
        val addedPaths = mutableSetOf<String>()
        val mediaEntries = ArrayList<Pair<String, File>>()
        for (bowl in bowls) {
            val assets = buildList {
                addAll(bowl.photoPaths)
                bowl.percussionWavPath?.let { add(it) }
                bowl.rimmingWavPath?.let { add(it) }
            }
            for (path in assets) {
                val file = File(path)
                if (!file.exists()) { missing++; continue }
                if (addedPaths.add(file.absolutePath)) {
                    val isAudio = file.extension.equals("wav", ignoreCase = true)
                    if (isAudio) audio++ else photos++
                    mediaEntries.add((if (isAudio) "audio" else "photos") + "/" + file.name to file)
                }
            }
        }

        val manifest = "{\n" +
            "  \"format\": \"TibetSoundLabBackup\",\n" +
            "  \"formatVersion\": 2,\n" +
            "  \"createdAt\": " + System.currentTimeMillis() + ",\n" +
            "  \"bowls\": " + bowls.size + ",\n" +
            "  \"savedSets\": " + savedSets.size + ",\n" +
            "  \"photos\": " + photos + ",\n" +
            "  \"audio\": " + audio + ",\n" +
            "  \"missingFiles\": " + missing + "\n" +
            "}"

        ZipOutputStream(BufferedOutputStream(FileOutputStream(tmpFile))).use { zipOut ->
            zipOut.putNextEntry(ZipEntry("backup_manifest.json"))
            zipOut.write(manifest.toByteArray(Charsets.UTF_8))
            zipOut.closeEntry()

            zipOut.putNextEntry(ZipEntry("catalog_backup.json"))
            zipOut.write(jsonContent.toByteArray(Charsets.UTF_8))
            zipOut.closeEntry()

            zipOut.putNextEntry(ZipEntry("saved_sets_backup.json"))
            zipOut.write(setsJsonContent.toByteArray(Charsets.UTF_8))
            zipOut.closeEntry()

            for ((entryName, file) in mediaEntries) {
                zipOut.putNextEntry(ZipEntry(entryName))
                FileInputStream(file).use { input -> input.copyTo(zipOut) }
                zipOut.closeEntry()
            }
        }

        // Verifica: lo ZIP deve riaprirsi e contenere manifest, catalogo, set e tutti i file multimediali.
        val expectedEntries = 3 + mediaEntries.size
        val actualEntries = java.util.zip.ZipFile(tmpFile).use { it.size() }
        if (actualEntries != expectedEntries) {
            tmpFile.delete()
            throw java.io.IOException("Backup non valido: attese $expectedEntries voci, trovate $actualEntries.")
        }
        if (outputZipFile.exists()) outputZipFile.delete()
        if (!tmpFile.renameTo(outputZipFile)) {
            tmpFile.copyTo(outputZipFile, overwrite = true)
            tmpFile.delete()
        }
        return BackupResult(outputZipFile, bowls.size, savedSets.size, photos, audio, missing)
    }

    private fun escapeCsv(value: String): String {
        val clean = value.replace("\"", "\"\"").replace("\n", " ")
        return "\"$clean\""
    }
}
