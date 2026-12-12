package com.tibetsound.lab.export

import com.tibetsound.lab.data.local.SingingBowlEntity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object CsvJsonExporter {

    private val prettyJson = Json { prettyPrint = true }

    fun exportToCsv(bowls: List<SingingBowlEntity>, outputCsvFile: File): File {
        FileOutputStream(outputCsvFile).bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.write("\uFEFF")
            writer.write(
                listOf(
                    "CodiceCatalogo", "Nome", "Categoria", "Diametro_mm", "Altezza_mm",
                    "Peso_g", "SpessoreBordo_mm", "Lega", "Lavorazione", "Origine",
                    "Epoca", "PrezzoAcquisto_EUR", "Valutazione_EUR",
                    "Fondamentale_Hz", "Nota_440", "Cents_440", "Nota_432", "Cents_432",
                    "Riferimento_Vicinore", "Sustain_RT60_s", "Battimenti_Hz",
                    "Quality_Score", "SubScore_Acustico", "SubScore_Artigianale", "Fascia_Qualita"
                ).joinToString(";")
            )
            writer.newLine()

            for (b in bowls) {
                val ac = b.percussionAnalysis ?: b.rimmingAnalysis
                val row = listOf(
                    escapeCsv(b.catalogCode),
                    escapeCsv(b.name),
                    escapeCsv(b.usageCategory.label),
                    String.format("%.1f", b.diameterMm),
                    String.format("%.1f", b.heightMm),
                    String.format("%.1f", b.weightGrams),
                    String.format("%.1f", b.rimThicknessMm),
                    escapeCsv(b.alloyType.label),
                    escapeCsv(b.craftsmanshipType.label),
                    escapeCsv(b.originRegion),
                    escapeCsv(b.estimatedEra),
                    String.format("%.2f", b.purchasePriceEur),
                    String.format("%.2f", b.estimatedValueEur),
                    ac?.let { String.format("%.2f", it.fundamentalHz) } ?: "",
                    escapeCsv(ac?.noteName440 ?: ""),
                    ac?.let { String.format("%+.1f", it.centsDeviation440) } ?: "",
                    escapeCsv(ac?.noteName432 ?: ""),
                    ac?.let { String.format("%+.1f", it.centsDeviation432) } ?: "",
                    escapeCsv(ac?.closerReference?.name ?: ""),
                    ac?.let { String.format("%.2f", it.sustainRt60Sec) } ?: "",
                    ac?.let { String.format("%.2f", it.beatFrequencyHz) } ?: "",
                    b.totalQualityScore.toString(),
                    b.qualityReport.acousticSubScore.toString(),
                    b.qualityReport.craftsmanshipSubScore.toString(),
                    escapeCsv(b.qualityReport.qualityTier)
                ).joinToString(";")
                writer.write(row)
                writer.newLine()
            }
        }
        return outputCsvFile
    }

    fun exportFullBackupZip(bowls: List<SingingBowlEntity>, outputZipFile: File): File {
        val jsonContent = prettyJson.encodeToString(bowls)

        ZipOutputStream(BufferedOutputStream(FileOutputStream(outputZipFile))).use { zipOut ->
            zipOut.putNextEntry(ZipEntry("catalog_backup.json"))
            zipOut.write(jsonContent.toByteArray(Charsets.UTF_8))
            zipOut.closeEntry()

            val addedPaths = mutableSetOf<String>()
            for (bowl in bowls) {
                val assets = buildList {
                    addAll(bowl.photoPaths)
                    bowl.percussionWavPath?.let { add(it) }
                    bowl.rimmingWavPath?.let { add(it) }
                }
                for (path in assets) {
                    val file = File(path)
                    if (file.exists() && addedPaths.add(file.absolutePath)) {
                        val folder = if (file.extension.equals("wav", ignoreCase = true)) "audio" else "photos"
                        zipOut.putNextEntry(ZipEntry("$folder/${file.name}"))
                        FileInputStream(file).use { input ->
                            input.copyTo(zipOut)
                        }
                        zipOut.closeEntry()
                    }
                }
            }
        }
        return outputZipFile
    }

    private fun escapeCsv(value: String): String {
        val clean = value.replace("\"", "\"\"").replace("\n", " ")
        return "\"$clean\""
    }
}
