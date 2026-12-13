package com.tibetsound.lab.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.tibetsound.lab.data.local.SingingBowlEntity
import com.tibetsound.lab.domain.comparator.HarmonicSetDesignResult
import com.tibetsound.lab.dsp.TuningReference
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfCertificateGenerator {

    private val ColorObsidian = Color.rgb(20, 27, 34)
    private val ColorGold = Color.rgb(184, 134, 11)
    private val ColorBrightGold = Color.rgb(212, 175, 55)
    private val ColorLightGoldBg = Color.rgb(252, 248, 236)
    private val ColorZebraRow = Color.rgb(245, 247, 250)
    private val ColorBorder = Color.rgb(210, 218, 226)
    private val ColorTextDark = Color.rgb(28, 35, 43)
    private val ColorTextMuted = Color.rgb(96, 108, 120)

    private fun fmt1(v: Double): String = String.format(Locale.US, "%.1f", v)
    private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)
    private fun fmt0(v: Double): String = String.format(Locale.US, "%.0f", v)

    /**
     * 1. CERTIFICATO ACUSTICO & ORGANOLOGICO SINGOLA CAMPANA (A4 Verticale: 595 x 842 pt)
     */
    fun generateCertificate(
        bowl: SingingBowlEntity,
        outputPdfFile: File
    ): File {
        val pageWidth = 595
        val pageHeight = 842
        val margin = 36f
        val contentWidth = pageWidth - (margin * 2f)

        val pdfDocument = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = pdfDocument.startPage(pageInfo)
        val canvas = page.canvas

        val paintHeaderBg = Paint().apply { color = ColorObsidian }
        val paintGoldLine = Paint().apply { color = ColorGold; strokeWidth = 2.2f }
        val paintBoxBg = Paint().apply { color = ColorZebraRow }
        val paintGoldBoxBg = Paint().apply { color = ColorLightGoldBg }
        val paintBorder = Paint().apply {
            color = ColorBorder
            strokeWidth = 0.8f
            style = Paint.Style.STROKE
        }
        val paintGoldBorder = Paint().apply {
            color = ColorGold
            strokeWidth = 1.2f
            style = Paint.Style.STROKE
        }

        val paintSubtitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorBrightGold
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val paintTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 17f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val paintHeaderMeta = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(215, 222, 230)
            textSize = 8.5f
        }
        val paintSectionTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorObsidian
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val paintLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 8.8f
        }
        val paintValueBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark
            textSize = 9.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val paintValueRegular = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark
            textSize = 9.0f
        }
        val paintScoreBig = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorObsidian
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val paintFooter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 8.0f
        }

        val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ITALY).format(Date())

        // Intestazione
        canvas.drawRect(margin, margin, pageWidth - margin, margin + 68f, paintHeaderBg)
        canvas.drawLine(margin, margin + 68f, pageWidth - margin, margin + 68f, paintGoldLine)
        canvas.drawText("TIBETSOUND LAB • CERTIFICATO STRUMENTALE", margin + 14f, margin + 20f, paintSubtitle)
        canvas.drawText("Scheda di Analisi Acustica e Organologica", margin + 14f, margin + 41f, paintTitle)
        canvas.drawText(
            "Codice: ${bowl.catalogCode}   •   Data emissione: $dateStr",
            margin + 14f,
            margin + 58f,
            paintHeaderMeta
        )

        var curY = margin + 84f

        // Riquadro Identità e Score Globale
        val idBoxHeight = 86f
        canvas.drawRect(margin, curY, pageWidth - margin, curY + idBoxHeight, paintGoldBoxBg)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + idBoxHeight, paintGoldBorder)

        canvas.drawText(bowl.name, margin + 12f, curY + 20f, paintSectionTitle.apply { textSize = 13f })
        paintSectionTitle.textSize = 11f
        canvas.drawText(
            "Tipologia: ${bowl.bowlTypology.label}   •   Epoca: ${bowl.ageCategory.label}",
            margin + 12f,
            curY + 37f,
            paintValueRegular
        )
        canvas.drawText(
            "Lega: ${bowl.alloyType.label}",
            margin + 12f,
            curY + 52f,
            paintValueRegular
        )
        canvas.drawText(
            "Lavorazione: ${bowl.craftsmanshipType.label}   •   Origine: ${bowl.originRegion}",
            margin + 12f,
            curY + 67f,
            paintLabel
        )
        canvas.drawText(
            "Dimensioni: Ø ${fmt0(bowl.diameterMm)} mm × H ${fmt0(bowl.heightMm)} mm   •   Peso: ${fmt0(bowl.weightGrams)} g   •   Bordo: ${fmt1(bowl.rimThicknessMm)} mm",
            margin + 12f,
            curY + 80f,
            paintLabel
        )

        // Badge Score a destra
        val badgeLeft = pageWidth - margin - 106f
        val badgeRight = pageWidth - margin - 10f
        canvas.drawRect(badgeLeft, curY + 10f, badgeRight, curY + idBoxHeight - 10f, Paint().apply { color = ColorBrightGold })
        val badgeCenterX = (badgeLeft + badgeRight) / 2f
        canvas.drawText("${bowl.totalQualityScore}/100", badgeCenterX, curY + 42f, paintScoreBig)
        val badgeSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorObsidian
            textSize = 7.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("INDICE QUALITÀ", badgeCenterX, curY + 58f, badgeSubPaint)

        curY += idBoxHeight + 16f

        val ac = bowl.percussionAnalysis ?: bowl.rimmingAnalysis
        val report = bowl.qualityReport

        // Sezione 1: Parametri Spettrali e Modali
        canvas.drawText("1. PARAMETRI SPETTRALI, INTONATIVI E TEMPORALI", margin, curY, paintSectionTitle)
        curY += 6f
        canvas.drawLine(margin, curY, pageWidth - margin, curY, paintGoldLine)
        curY += 12f

        if (ac != null) {
            val is432 = ac.preferredReference == TuningReference.HZ_432
            val mainNote = if (is432) "${ac.noteName432} (${String.format(Locale.US, "%+.1f", ac.centsDeviation432)}c @ 432 Hz)"
            else "${ac.noteName440} (${String.format(Locale.US, "%+.1f", ac.centsDeviation440)}c @ 440 Hz)"
            val altNote = if (is432) "${ac.noteName440} (${String.format(Locale.US, "%+.1f", ac.centsDeviation440)}c @ 440 Hz)"
            else "${ac.noteName432} (${String.format(Locale.US, "%+.1f", ac.centsDeviation432)}c @ 432 Hz)"

            val rows = listOf(
                "Frequenza Fondamentale (Hum F0)" to "${fmt2(ac.fundamentalHz)} Hz — Nota: $mainNote",
                "Riferimento Alternativo" to altNote,
                "Primo Sovratono (Prime F1)" to if (ac.secondaryHz > 0.0) "${fmt2(ac.secondaryHz)} Hz (rapporto ${fmt2(ac.secondaryHz / maxOf(ac.fundamentalHz, 1.0))}x)" else "Non rilevato",
                "Terzo Modo (Tierce F2)" to if (ac.tertiaryHz > 0.0) "${fmt2(ac.tertiaryHz)} Hz" else "Non rilevato",
                "Durata Decadimento (ISO T20 / RT60)" to "${fmt1(ac.sustainT20Sec)} s / ${fmt1(ac.sustainRt60Sec)} s",
                "Schroeder EDT / Sustain Selettivo" to "${fmt1(ac.schroederEdtSec)} s / ${fmt2(ac.selectiveSustainRatio)}x",
                "Stabilità Intonativa / Consonanza Modale" to "±${fmt1(ac.fundamentalStabilityCents)} cents  •  ${ac.modalConsonanceIndex.toInt()}/100",
                "Battimento Naturale (Wha-Wha)" to if (ac.beatModulationDepthPercent >= 6.0) "${fmt2(ac.beatFrequencyHz)} Hz (profondità ${fmt0(ac.beatModulationDepthPercent)}%)" else "Emissione lineare continua",
                "Rapporto Segnale/Rumore (HNR)" to "${fmt1(ac.harmonicToNoiseRatioDb)} dB  •  Profondità sonora: ${ac.soundDepthIndex.toInt()}/100"
            )

            rows.forEachIndexed { idx, (k, v) ->
                val rowH = 19f
                if (idx % 2 == 0) {
                    canvas.drawRect(margin, curY, pageWidth - margin, curY + rowH, paintBoxBg)
                }
                canvas.drawText(k, margin + 8f, curY + 13f, paintLabel)
                canvas.drawText(v, margin + 225f, curY + 13f, paintValueBold)
                curY += rowH
            }
        } else {
            canvas.drawText("Nessuna rilevazione DSP associata a questo strumento.", margin + 8f, curY + 14f, paintLabel)
            curY += 24f
        }

        curY += 14f

        // Sezione 2: Modi Risonanti Principali
        if (ac != null && ac.partials.isNotEmpty()) {
            canvas.drawText("2. STRUTTURA DEGLI ARMONICI RILEVATI", margin, curY, paintSectionTitle)
            curY += 6f
            canvas.drawLine(margin, curY, pageWidth - margin, curY, paintGoldLine)
            curY += 10f

            val topPartials = ac.partials.take(6)
            topPartials.forEachIndexed { idx, p ->
                val rowH = 17f
                if (idx % 2 == 0) {
                    canvas.drawRect(margin, curY, pageWidth - margin, curY + rowH, paintBoxBg)
                }
                val noteP = if (ac.preferredReference == TuningReference.HZ_432) p.noteName432 else p.noteName440
                val leftStr = "P${p.index} • ${p.modalLabel}"
                val midStr = "${fmt2(p.frequencyHz)} Hz (${fmt2(p.ratioToFundamental)}x) — Nota $noteP"
                val rightStr = "${String.format(Locale.US, "%+.1f", p.relativeDb)} dB"

                canvas.drawText(leftStr, margin + 8f, curY + 12f, paintValueBold)
                canvas.drawText(midStr, margin + 175f, curY + 12f, paintValueRegular)
                canvas.drawText(rightStr, pageWidth - margin - 52f, curY + 12f, paintLabel)
                curY += rowH
            }
            curY += 14f
        }

        // Sezione 3: Valutazione Qualitativa & Diagnosi Tecnica
        if (report != null) {
            canvas.drawText("3. DIAGNOSI ACUSTICA E CLASSIFICAZIONE (${report.qualityTier.uppercase()})", margin, curY, paintSectionTitle)
            curY += 6f
            canvas.drawLine(margin, curY, pageWidth - margin, curY, paintGoldLine)
            curY += 12f

            val wrappedLines = wrapText(report.fullDiagnosisItalian, contentWidth - 16f, paintValueRegular)
            val diagBoxH = (wrappedLines.size * 14f) + 16f
            canvas.drawRect(margin, curY, pageWidth - margin, curY + diagBoxH, paintGoldBoxBg)
            canvas.drawRect(margin, curY, pageWidth - margin, curY + diagBoxH, paintBorder)

            var textY = curY + 16f
            for (line in wrappedLines) {
                canvas.drawText(line, margin + 10f, textY, paintValueRegular)
                textY += 14f
            }
            curY += diagBoxH + 12f
        }

        // Note personali / stato di conservazione se presenti
        if (bowl.conditionNotes.isNotBlank() && curY < pageHeight - 70f) {
            canvas.drawText("Note organologiche: ${bowl.conditionNotes}", margin, curY + 10f, paintLabel)
        }

        // Piè di pagina
        val footerY = pageHeight - 24f
        canvas.drawLine(margin, footerY - 12f, pageWidth - margin, footerY - 12f, paintBorder)
        canvas.drawText(
            "TibetSound Lab — Certificato Strumentale • Destinazione: ${bowl.usageCategory.label}",
            margin,
            footerY,
            paintFooter
        )
        val rightSign = "Analisi DSP certificata"
        canvas.drawText(rightSign, pageWidth - margin - paintFooter.measureText(rightSign), footerY, paintFooter)

        pdfDocument.finishPage(page)
        outputPdfFile.parentFile?.mkdirs()
        FileOutputStream(outputPdfFile).use { out ->
            pdfDocument.writeTo(out)
        }
        pdfDocument.close()
        return outputPdfFile
    }

    /**
     * 2. CERTIFICATO SET ARMONICO PROGETTATO (A4 Verticale: 595 x 842 pt)
     */
    fun generateHarmonicSetCertificate(
        setDesign: HarmonicSetDesignResult,
        outputPdfFile: File
    ): File {
        val pageWidth = 595
        val pageHeight = 842
        val margin = 36f
        val contentWidth = pageWidth - (margin * 2f)

        val pdfDocument = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = pdfDocument.startPage(pageInfo)
        val canvas = page.canvas

        val paintHeaderBg = Paint().apply { color = ColorObsidian }
        val paintGoldLine = Paint().apply { color = ColorGold; strokeWidth = 2.2f }
        val paintBoxBg = Paint().apply { color = ColorZebraRow }
        val paintGoldBoxBg = Paint().apply { color = ColorLightGoldBg }
        val paintBorder = Paint().apply {
            color = ColorBorder
            strokeWidth = 0.8f
            style = Paint.Style.STROKE
        }

        val paintSubtitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorBrightGold
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val paintTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 16.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val paintHeaderMeta = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(215, 222, 230)
            textSize = 8.5f
        }
        val paintSectionTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorObsidian
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val paintValueBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark
            textSize = 9.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val paintValueRegular = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark
            textSize = 9.0f
        }
        val paintLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 8.5f
        }
        val paintFooter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 8.0f
        }

        val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ITALY).format(Date())

        canvas.drawRect(margin, margin, pageWidth - margin, margin + 68f, paintHeaderBg)
        canvas.drawLine(margin, margin + 68f, pageWidth - margin, margin + 68f, paintGoldLine)
        canvas.drawText("TIBETSOUND LAB • PROGETTAZIONE SET ARMONICO", margin + 14f, margin + 20f, paintSubtitle)
        canvas.drawText("Configurazione Set da ${setDesign.targetCount} Campane", margin + 14f, margin + 41f, paintTitle)
        canvas.drawText(
            "Indice Armonia Set: ${setDesign.overallHarmonyScore}/100   •   Data: $dateStr",
            margin + 14f,
            margin + 58f,
            paintHeaderMeta
        )

        var curY = margin + 88f

        canvas.drawText("1. CAMPANE SELEZIONATE IN ORDINE DI FREQUENZA", margin, curY, paintSectionTitle)
        curY += 6f
        canvas.drawLine(margin, curY, pageWidth - margin, curY, paintGoldLine)
        curY += 12f

        setDesign.selectedBowls.forEachIndexed { idx, bowl ->
            val rowH = 26f
            if (idx % 2 == 0) {
                canvas.drawRect(margin, curY, pageWidth - margin, curY + rowH, paintBoxBg)
            }
            val ac = bowl.percussionAnalysis ?: bowl.rimmingAnalysis
            val freqInfo = ac?.let {
                val note = if (it.preferredReference == TuningReference.HZ_432) it.noteName432 else it.noteName440
                "${fmt1(it.fundamentalHz)} Hz ($note)"
            } ?: "--"

            canvas.drawText("${idx + 1}. ${bowl.catalogCode} — ${bowl.name}", margin + 8f, curY + 11f, paintValueBold)
            canvas.drawText(
                "${bowl.bowlTypology.label} • ${bowl.ageCategory.label} • Ø ${fmt0(bowl.diameterMm)} mm",
                margin + 8f,
                curY + 22f,
                paintLabel
            )
            canvas.drawText(freqInfo, pageWidth - margin - 165f, curY + 15f, paintValueBold)
            canvas.drawText("Score ${bowl.totalQualityScore}/100", pageWidth - margin - 62f, curY + 15f, paintLabel)
            curY += rowH
        }

        curY += 16f

        if (setDesign.rationaleItalian.isNotBlank()) {
            canvas.drawText("2. ANALISI DI COESIONE ARMONICA DEL SET", margin, curY, paintSectionTitle)
            curY += 6f
            canvas.drawLine(margin, curY, pageWidth - margin, curY, paintGoldLine)
            curY += 12f

            val lines = wrapText(setDesign.rationaleItalian, contentWidth - 16f, paintValueRegular)
            val boxH = (lines.size * 14f) + 16f
            canvas.drawRect(margin, curY, pageWidth - margin, curY + boxH, paintGoldBoxBg)
            canvas.drawRect(margin, curY, pageWidth - margin, curY + boxH, paintBorder)

            var ty = curY + 16f
            for (line in lines) {
                canvas.drawText(line, margin + 10f, ty, paintValueRegular)
                ty += 14f
            }
        }

        val footerY = pageHeight - 24f
        canvas.drawLine(margin, footerY - 12f, pageWidth - margin, footerY - 12f, paintBorder)
        canvas.drawText("TibetSound Lab — Certificato Set Armonico", margin, footerY, paintFooter)

        pdfDocument.finishPage(page)
        outputPdfFile.parentFile?.mkdirs()
        FileOutputStream(outputPdfFile).use { out ->
            pdfDocument.writeTo(out)
        }
        pdfDocument.close()
        return outputPdfFile
    }

    /**
     * 3. STAMPA ARCHIVIO COMPLETO COLLEZIONE IN FORMATO A4 ORIZZONTALE (842 x 595 pt)
     * Layout compatto a singola riga per campana:
     * - Solo Epoca (Antica / Nuova)
     * - Solo Diametro (Ø mm)
     * - Nota musicale accanto alla frequenza F0 in Hz
     */
    fun generateCatalogPdf(
        bowls: List<SingingBowlEntity>,
        outputPdfFile: File
    ): File {
        val pageWidth = 842   // A4 Landscape width in pt
        val pageHeight = 595  // A4 Landscape height in pt
        val margin = 32f

        val pdfDocument = PdfDocument()

        val paintHeaderBg = Paint().apply { color = ColorObsidian }
        val paintGoldLine = Paint().apply {
            color = ColorGold
            strokeWidth = 2f
        }
        val paintTableHeaderBg = Paint().apply { color = ColorObsidian }
        val paintZebra = Paint().apply { color = ColorZebraRow }
        val paintSummaryBg = Paint().apply { color = ColorLightGoldBg }
        val paintGridLine = Paint().apply {
            color = ColorBorder
            strokeWidth = 0.7f
        }

        val paintTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val paintSubtitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorBrightGold
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val paintMetaRight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(220, 226, 232)
            textSize = 8.5f
            textAlign = Paint.Align.RIGHT
        }
        val paintColHeader = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 8.0f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val paintCellBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark
            textSize = 8.3f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val paintCellRegular = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark
            textSize = 8.2f
        }
        val paintFooter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 7.8f
        }

        // Definizione colonne (somma larghezze = 778 pt = 842 - 64)
        data class ColSpec(val title: String, val width: Float)
        val columns = listOf(
            ColSpec("CODICE", 72f),
            ColSpec("DENOMINAZIONE", 156f),
            ColSpec("TIPOLOGIA", 84f),
            ColSpec("EPOCA", 48f),
            ColSpec("DIAMETRO", 60f),
            ColSpec("F0 (HUM) & NOTA", 108f),
            ColSpec("F1 (PRIME)", 62f),
            ColSpec("T20 / RT60", 68f),
            ColSpec("WHA-WHA", 46f),
            ColSpec("SCORE", 38f),
            ColSpec("VALORE", 36f)
        )

        val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ITALY).format(Date())

        fun drawPageHeaderAndTableHead(canvas: Canvas, pageNum: Int, totalPages: Int): Float {
            canvas.drawRect(margin, margin, pageWidth - margin, margin + 46f, paintHeaderBg)
            canvas.drawLine(margin, margin + 46f, pageWidth - margin, margin + 46f, paintGoldLine)

            canvas.drawText("TIBETSOUND LAB • ARCHIVIO GENERALE COLLEZIONE", margin + 12f, margin + 17f, paintSubtitle)
            canvas.drawText("Inventario Organologico e Spettrale delle Campane Tibetane", margin + 12f, margin + 35f, paintTitle)

            canvas.drawText("Data stampa: $dateStr", pageWidth - margin - 12f, margin + 18f, paintMetaRight)
            canvas.drawText("Totale strumenti: ${bowls.size}  •  Pagina $pageNum di $totalPages", pageWidth - margin - 12f, margin + 34f, paintMetaRight)

            val tableTop = margin + 56f
            val headerHeight = 22f
            canvas.drawRect(margin, tableTop, pageWidth - margin, tableTop + headerHeight, paintTableHeaderBg)

            var curX = margin + 4f
            for (col in columns) {
                canvas.drawText(col.title, curX, tableTop + 14f, paintColHeader)
                curX += col.width
            }
            return tableTop + headerHeight
        }

        fun drawPageFooter(canvas: Canvas, pageNum: Int, totalPages: Int) {
            val footerY = pageHeight - 16f
            canvas.drawLine(margin, footerY - 10f, pageWidth - margin, footerY - 10f, paintGridLine)
            canvas.drawText(
                "TibetSound Lab — Protocollo Strumentale di Analisi Acustica e Organologica",
                margin,
                footerY,
                paintFooter
            )
            val rightFooter = "Pag. $pageNum / $totalPages"
            val textW = paintFooter.measureText(rightFooter)
            canvas.drawText(rightFooter, pageWidth - margin - textW, footerY, paintFooter)
        }

        fun truncateText(text: String, maxWidth: Float, paint: Paint): String {
            if (paint.measureText(text) <= maxWidth) return text
            var end = text.length
            while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
                end--
            }
            return text.substring(0, end) + "…"
        }

        val rowHeight = 19f
        val firstRowY = margin + 56f + 22f
        val maxBodyY = pageHeight - 36f
        val rowsPerPage = ((maxBodyY - firstRowY) / rowHeight).toInt().coerceAtLeast(1)
        val totalPages = if (bowls.isEmpty()) 1 else ((bowls.size + rowsPerPage - 1) / rowsPerPage)

        var currentPageNum = 1
        var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, currentPageNum).create()
        var page = pdfDocument.startPage(pageInfo)
        var canvas = page.canvas
        var curY = drawPageHeaderAndTableHead(canvas, currentPageNum, totalPages)

        bowls.forEachIndexed { index, bowl ->
            if (index > 0 && index % rowsPerPage == 0) {
                drawPageFooter(canvas, currentPageNum, totalPages)
                pdfDocument.finishPage(page)

                currentPageNum++
                pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, currentPageNum).create()
                page = pdfDocument.startPage(pageInfo)
                canvas = page.canvas
                curY = drawPageHeaderAndTableHead(canvas, currentPageNum, totalPages)
            }

            if (index % 2 == 1) {
                canvas.drawRect(margin, curY, pageWidth - margin, curY + rowHeight, paintZebra)
            }

            val ac = bowl.percussionAnalysis ?: bowl.rimmingAnalysis
            val f0WithNoteStr = ac?.let {
                val note = if (it.preferredReference == TuningReference.HZ_432) it.noteName432 else it.noteName440
                String.format(Locale.US, "%.1f Hz (%s)", it.fundamentalHz, note)
            } ?: "--"
            val f1Str = ac?.takeIf { it.secondaryHz > 0.0 }
                ?.let { String.format(Locale.US, "%.1f Hz", it.secondaryHz) } ?: "--"
            val t20Str = ac?.let {
                String.format(Locale.US, "%.1fs / %.0fs", it.sustainT20Sec, it.sustainRt60Sec)
            } ?: "--"
            val beatStr = ac?.takeIf { it.beatModulationDepthPercent >= 6.0 }
                ?.let { String.format(Locale.US, "%.2f Hz", it.beatFrequencyHz) } ?: "Lineare"
            val valStr = if (bowl.estimatedValueEur > 0.0) {
                String.format(Locale.ITALY, "€ %.0f", bowl.estimatedValueEur)
            } else {
                "--"
            }

            var cx = margin + 4f
            val textY = curY + 12.5f

            // Col 1: Codice
            canvas.drawText(truncateText(bowl.catalogCode, columns[0].width - 6f, paintCellBold), cx, textY, paintCellBold)
            cx += columns[0].width

            // Col 2: Denominazione
            canvas.drawText(truncateText(bowl.name, columns[1].width - 6f, paintCellBold), cx, textY, paintCellBold)
            cx += columns[1].width

            // Col 3: Tipologia
            canvas.drawText(truncateText(bowl.bowlTypology.label, columns[2].width - 6f, paintCellRegular), cx, textY, paintCellRegular)
            cx += columns[2].width

            // Col 4: Solo Epoca (Antica / Nuova)
            canvas.drawText(truncateText(bowl.ageCategory.label, columns[3].width - 6f, paintCellRegular), cx, textY, paintCellRegular)
            cx += columns[3].width

            // Col 5: Solo Diametro
            canvas.drawText(
                String.format(Locale.US, "Ø %.0f mm", bowl.diameterMm),
                cx,
                textY,
                paintCellRegular
            )
            cx += columns[4].width

            // Col 6: F0 & Nota accanto
            canvas.drawText(truncateText(f0WithNoteStr, columns[5].width - 6f, paintCellBold), cx, textY, paintCellBold)
            cx += columns[5].width

            // Col 7: F1
            canvas.drawText(f1Str, cx, textY, paintCellRegular)
            cx += columns[6].width

            // Col 8: T20 / RT60
            canvas.drawText(t20Str, cx, textY, paintCellRegular)
            cx += columns[7].width

            // Col 9: Wha-Wha
            canvas.drawText(beatStr, cx, textY, paintCellRegular)
            cx += columns[8].width

            // Col 10: Score
            canvas.drawText("${bowl.totalQualityScore}/100", cx, textY, paintCellBold)
            cx += columns[9].width

            // Col 11: Valore
            canvas.drawText(valStr, cx, textY, paintCellRegular)

            canvas.drawLine(margin, curY + rowHeight, pageWidth - margin, curY + rowHeight, paintGridLine)
            canvas.drawLine(margin, curY, margin, curY + rowHeight, paintGridLine)
            canvas.drawLine(pageWidth - margin, curY, pageWidth - margin, curY + rowHeight, paintGridLine)

            curY += rowHeight
        }

        // Box riepilogo finale collezione
        val summaryHeight = 26f
        if (curY + summaryHeight + 10f > maxBodyY) {
            drawPageFooter(canvas, currentPageNum, totalPages)
            pdfDocument.finishPage(page)
            currentPageNum++
            pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, currentPageNum).create()
            page = pdfDocument.startPage(pageInfo)
            canvas = page.canvas
            curY = drawPageHeaderAndTableHead(canvas, currentPageNum, totalPages)
        }

        val totalValue = bowls.sumOf { it.estimatedValueEur }
        val totalPurchase = bowls.sumOf { it.purchasePriceEur }
        val avgScore = if (bowls.isNotEmpty()) bowls.map { it.totalQualityScore }.average() else 0.0

        val sumTop = curY + 8f
        canvas.drawRect(margin, sumTop, pageWidth - margin, sumTop + summaryHeight, paintSummaryBg)
        canvas.drawRect(
            margin,
            sumTop,
            pageWidth - margin,
            sumTop + summaryHeight,
            Paint().apply {
                color = ColorBorder
                strokeWidth = 0.8f
                style = Paint.Style.STROKE
            }
        )

        val summaryText = String.format(
            Locale.ITALY,
            "RIEPILOGO COLLEZIONE:  %d Campane  •  Qualità media: %.1f/100  •  Costo acquisto totale: € %.2f  •  Valore stimato complessivo: € %.2f",
            bowls.size,
            avgScore,
            totalPurchase,
            totalValue
        )
        canvas.drawText(summaryText, margin + 10f, sumTop + 16f, paintCellBold)

        drawPageFooter(canvas, currentPageNum, totalPages)
        pdfDocument.finishPage(page)

        outputPdfFile.parentFile?.mkdirs()
        FileOutputStream(outputPdfFile).use { out ->
            pdfDocument.writeTo(out)
        }
        pdfDocument.close()
        return outputPdfFile
    }

    private fun wrapText(text: String, maxWidth: Float, paint: Paint): List<String> {
        if (text.isBlank()) return emptyList()
        val words = text.split(" ")
        val lines = mutableListOf<String>()
        var currentLine = StringBuilder()

        for (word in words) {
            val candidate = if (currentLine.isEmpty()) word else "$currentLine $word"
            if (paint.measureText(candidate) <= maxWidth) {
                currentLine = StringBuilder(candidate)
            } else {
                if (currentLine.isNotEmpty()) {
                    lines.add(currentLine.toString())
                }
                currentLine = StringBuilder(word)
            }
        }
        if (currentLine.isNotEmpty()) {
            lines.add(currentLine.toString())
        }
        return lines
    }
}
