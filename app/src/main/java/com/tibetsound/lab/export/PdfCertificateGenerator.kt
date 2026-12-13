package com.tibetsound.lab.export

import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.tibetsound.lab.data.local.SingingBowlEntity
import com.tibetsound.lab.domain.comparator.HarmonicSetDesignResult
import com.tibetsound.lab.dsp.AcousticAnalysisResult
import com.tibetsound.lab.dsp.TuningReference
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs
import kotlin.math.ln

object PdfCertificateGenerator {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 26f

    private class PdfStyles {
        val primaryColor = Color.rgb(22, 32, 42)
        val accentGold = Color.rgb(184, 134, 11)
        val warmGoldText = Color.rgb(140, 98, 8)
        val goldTintBg = Color.rgb(252, 248, 236)
        val tealTintBg = Color.rgb(238, 248, 247)
        val lightBg = Color.rgb(246, 247, 249)
        val borderColor = Color.rgb(208, 214, 220)
        val tealColor = Color.rgb(18, 118, 112)
        val indigoColor = Color.rgb(55, 70, 135)

        val bgPaint = Paint().apply { color = lightBg; style = Paint.Style.FILL }
        val borderPaint = Paint().apply { color = borderColor; style = Paint.Style.STROKE; strokeWidth = 0.7f }
        val headerPaint = Paint().apply { color = primaryColor; style = Paint.Style.FILL }
        val goldPaint = Paint().apply { color = accentGold; style = Paint.Style.FILL }

        val titleTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.LTGRAY
            textSize = 7.4f
        }
        val subHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryColor
            textSize = 8.0f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(45, 45, 45)
            textSize = 6.9f
        }
        val boldBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(25, 25, 25)
            textSize = 7.1f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }

    fun generateCertificate(
        bowl: SingingBowlEntity,
        headerTitle: String = "TIBETSOUND LAB - CERTIFICATO DI ANALISI ACUSTICA E ORGANOLOGICA",
        outputPdfFile: File
    ): File {
        val pdfDocument = PdfDocument()
        val styles = PdfStyles()
        val dateStr = SimpleDateFormat("dd/MM/yyyy", Locale.ITALY).format(Date())

        val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create()
        val page = pdfDocument.startPage(pageInfo)
        val canvas = page.canvas

        // 1. Header
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 40f, styles.headerPaint)
        canvas.drawRect(0f, 40f, PAGE_WIDTH.toFloat(), 42.2f, styles.goldPaint)
        canvas.drawText(headerTitle, MARGIN, 17.5f, styles.titleTextPaint)
        val metaLine = "Codice: " + bowl.catalogCode +
            "   |   Tipologia: " + bowl.bowlTypology.label + " (" + bowl.ageCategory.label + ")" +
            "   |   Data: " + dateStr + "   |   Diapason: 432 Hz / 440 Hz"
        canvas.drawText(metaLine, MARGIN, 31.5f, styles.metaPaint)

        var currentY = 48f

        // 2. Scheda Tecnica e Organologica
        val cardHeight = 76f
        canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + cardHeight, 4f, 4f, styles.bgPaint)
        canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + cardHeight, 4f, 4f, styles.borderPaint)

        val photoBoxSize = 62f
        val photoLeft = MARGIN + 7f
        val photoTop = currentY + 7f
        val photoFile = bowl.photoPaths.firstOrNull()?.let { File(it) }
        if (photoFile != null && photoFile.exists()) {
            val bitmap = BitmapFactory.decodeFile(photoFile.absolutePath)
            if (bitmap != null) {
                val destRect = RectF(photoLeft, photoTop, photoLeft + photoBoxSize, photoTop + photoBoxSize)
                canvas.drawBitmap(bitmap, null, destRect, null)
                bitmap.recycle()
            }
        } else {
            canvas.drawRect(photoLeft, photoTop, photoLeft + photoBoxSize, photoTop + photoBoxSize, styles.borderPaint)
            canvas.drawText(bowl.bowlTypology.label.take(12), photoLeft + 8f, photoTop + 30f, styles.boldBodyPaint)
            canvas.drawText("(" + bowl.ageCategory.label.take(12) + ")", photoLeft + 7f, photoTop + 40f, styles.bodyPaint)
        }

        val infoX = photoLeft + photoBoxSize + 11f
        var infoY = currentY + 12f
        canvas.drawText("SCHEDA TECNICA E ORGANOLOGICA", infoX, infoY, styles.subHeaderPaint)
        infoY += 10f
        canvas.drawText(
            "Denominazione: " + bowl.name + "  [" + bowl.bowlTypology.label + " • " + bowl.ageCategory.label + "]",
            infoX, infoY, styles.boldBodyPaint
        )
        infoY += 9.5f
        canvas.drawText(
            "Origine / Epoca: " + bowl.originRegion + " (" + bowl.estimatedEra + ")   |   Lega: " + bowl.alloyType.label,
            infoX, infoY, styles.bodyPaint
        )
        infoY += 9.5f
        canvas.drawText("Lavorazione: " + bowl.craftsmanshipType.label, infoX, infoY, styles.bodyPaint)
        infoY += 9.5f
        val dimText = String.format(
            Locale.US,
            "Dimensioni: Ø %.1f mm | H %.1f mm | Bordo %.1f mm | Peso %.0f g",
            bowl.diameterMm, bowl.heightMm, bowl.rimThicknessMm, bowl.weightGrams
        )
        canvas.drawText(dimText, infoX, infoY, styles.bodyPaint)
        infoY += 9.5f
        val destText = "Destinazione: " + bowl.usageCategory.label +
            "   |   Valutazione: € " + String.format(Locale.US, "%.2f", bowl.estimatedValueEur)
        canvas.drawText(destText, infoX, infoY, styles.boldBodyPaint)

        currentY += cardHeight + 7f

        // 3. Blocco A) Percussione (Tabella a sinistra, Grafici con FFT Log 40-1200 Hz a destra)
        val perc = bowl.percussionAnalysis
        if (perc != null) {
            currentY = drawSideBySideAnalysisBlock(
                canvas = canvas,
                styles = styles,
                ac = perc,
                startY = currentY,
                title = "1. ANALISI ACUSTICA STRUMENTALE — A) PERCUSSIONE (Diapason " + perc.preferredReference.label + ")",
                accentColor = styles.primaryColor
            )
        }

        // 4. Blocco B) Sfregamento / Rimming (Tabella a sinistra, Grafici con FFT Log 40-1200 Hz a destra)
        val rim = bowl.rimmingAnalysis
        if (rim != null) {
            currentY = drawSideBySideAnalysisBlock(
                canvas = canvas,
                styles = styles,
                ac = rim,
                startY = currentY,
                title = "2. ANALISI ACUSTICA STRUMENTALE — B) SFREGAMENTO / RIMMING (Diapason " + rim.preferredReference.label + ")",
                accentColor = styles.tealColor
            )
        }

        // 5. Due Riquadri: Frequenza Principale (F0) e Frequenza Secondaria (F1) prima della Sezione 3
        val primaryAc = perc ?: rim
        if (primaryAc != null) {
            currentY = drawPrimaryAndSecondaryFrequencyCards(canvas, styles, primaryAc, currentY)
        }

        // 6. Valutazione delle Caratteristiche Principali
        canvas.drawText("3. VALUTAZIONE DELLE CARATTERISTICHE PRINCIPALI", MARGIN, currentY, styles.subHeaderPaint)
        currentY += 4f

        val featsHeight = 35f
        canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + featsHeight, 4f, 4f, styles.bgPaint)
        canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + featsHeight, 4f, 4f, styles.borderPaint)

        val totalW = PAGE_WIDTH - 2 * MARGIN
        val featCardW = (totalW - 15f) / 4f

        val featuresList = listOf(
            Triple("Tenuta Sonora (Sustain T20)", bowl.qualityReport.sustainBalanceScore, "Lunga risonanza e decadimento costante"),
            Triple("Struttura Armonica", bowl.qualityReport.modalRichnessScore, "Parziali modali ricchi e consonanti"),
            Triple("Stabilità Intonativa", bowl.qualityReport.pitchStabilityScore, "Oscillazione trascurabile nella coda"),
            Triple("Purezza Timbrica & Lega", bowl.qualityReport.acousticSubScore, "Lega tradizionale, priva di fruscii o crepe")
        )

        val featTitlePaint = Paint(styles.boldBodyPaint).apply { textSize = 5.7f }
        val featValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.0f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val featDescPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(90, 95, 100)
            textSize = 5.1f
        }

        featuresList.forEachIndexed { idx, item ->
            val fTitle = item.first
            val fScore = item.second
            val fDesc = item.third
            val fx = MARGIN + idx * (featCardW + 5f)
            canvas.drawRoundRect(fx, currentY + 2.5f, fx + featCardW, currentY + featsHeight - 2.5f, 3f, 3f, styles.bgPaint)
            canvas.drawRoundRect(fx, currentY + 2.5f, fx + featCardW, currentY + featsHeight - 2.5f, 3f, 3f, styles.borderPaint)

            canvas.drawText(fTitle, fx + 5f, currentY + 10f, featTitlePaint)
            featValuePaint.color = when (idx) {
                0 -> styles.tealColor
                1 -> styles.primaryColor
                2 -> styles.indigoColor
                else -> styles.accentGold
            }
            canvas.drawText(fScore.toString() + "/100", fx + 5f, currentY + 20.5f, featValuePaint)
            canvas.drawText(fDesc, fx + 5f, currentY + 28.5f, featDescPaint)
        }

        currentY += featsHeight + 6.5f

        // 7. Giudizio Combinato / Finale (posizionato in basso prima del footer)
        val footerY = PAGE_HEIGHT - 22f
        val qBoxHeight = (footerY - 6f - currentY).coerceIn(54f, 64f)

        canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + qBoxHeight, 4f, 4f, styles.bgPaint)
        canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + qBoxHeight, 4f, 4f, styles.borderPaint)

        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = styles.primaryColor; style = Paint.Style.FILL }
        canvas.drawRoundRect(MARGIN + 6f, currentY + 5f, MARGIN + 78f, currentY + qBoxHeight - 5f, 4f, 4f, badgePaint)

        val bigScorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 14.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(bowl.totalQualityScore.toString() + "/100", MARGIN + 12f, currentY + 24f, bigScorePaint)

        val labelIndexPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.LTGRAY; textSize = 5.8f }
        canvas.drawText("QUALITY INDEX", MARGIN + 13f, currentY + 34f, labelIndexPaint)

        val labelCombPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = styles.accentGold; textSize = 5.4f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(if (perc != null && rim != null) "COMBINATO" else "SINGOLO", MARGIN + 18f, currentY + 43f, labelCombPaint)

        val diagX = MARGIN + 86f
        val combinedTag = if (perc != null && rim != null) "COMBINATO: " else "FINALE: "
        canvas.drawText(
            "GIUDIZIO " + combinedTag + bowl.qualityReport.qualityTier.uppercase(Locale.ITALY),
            diagX, currentY + 13f, styles.subHeaderPaint
        )

        val subScoresText = if (perc != null && rim != null && perc.fundamentalHz > 0.0 && rim.fundamentalHz > 0.0) {
            val fDiff = abs(1200.0 * ln(perc.fundamentalHz / rim.fundamentalHz) / ln(2.0))
            String.format(
                Locale.US,
                "T20 Perc/Sfr: %.1fs / %.1fs  |  Scarto F0: %.1f cents  |  Acustica: %d/100  |  Artigianato: %d/100",
                perc.sustainT20Sec, rim.sustainT20Sec, fDiff,
                bowl.qualityReport.acousticSubScore,
                bowl.qualityReport.craftsmanshipSubScore
            )
        } else {
            String.format(
                Locale.US,
                "Acustica: %d/100  |  Artigianato: %d/100  |  Stabilità: %d%%",
                bowl.qualityReport.acousticSubScore,
                bowl.qualityReport.craftsmanshipSubScore,
                bowl.qualityReport.pitchStabilityScore
            )
        }
        val subScorePaint = Paint(styles.boldBodyPaint).apply { textSize = 6.6f }
        canvas.drawText(subScoresText, diagX, currentY + 22f, subScorePaint)

        val textPaint = TextPaint(styles.bodyPaint).apply { textSize = 6.3f }
        val availableTextWidth = (PAGE_WIDTH - MARGIN - diagX - 6f).toInt()
        val staticLayout = StaticLayout.Builder.obtain(
            bowl.qualityReport.fullDiagnosisItalian,
            0,
            bowl.qualityReport.fullDiagnosisItalian.length,
            textPaint,
            availableTextWidth
        ).setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(3).build()

        canvas.save()
        canvas.translate(diagX, currentY + 26.5f)
        staticLayout.draw(canvas)
        canvas.restore()

        // 8. Footer
        canvas.drawLine(MARGIN, footerY, PAGE_WIDTH - MARGIN, footerY, styles.borderPaint)
        canvas.drawText("TibetSound Lab — Progettato e realizzato da Roberto Grasso", MARGIN, footerY + 10f, styles.bodyPaint)
        canvas.drawText("Timbro e Firma: ___________________________", PAGE_WIDTH - MARGIN - 175f, footerY + 10f, styles.bodyPaint)

        pdfDocument.finishPage(page)
        FileOutputStream(outputPdfFile).use { out ->
            pdfDocument.writeTo(out)
        }
        pdfDocument.close()
        return outputPdfFile
    }

    /**
     * Disegna la sezione di analisi acustica con:
     * - Sinistra: Tabella modale (4 parziali) + riga sintetizzata dei parametri ISO / Schroeder / Wha-Wha
     * - Destra: Spettro FFT con scala logaritmica 40 Hz - 1.200 Hz (sopra) + Curva Sustain e Forma d'Onda (sotto)
     */
    private fun drawSideBySideAnalysisBlock(
        canvas: Canvas,
        styles: PdfStyles,
        ac: AcousticAnalysisResult,
        startY: Float,
        title: String,
        accentColor: Int
    ): Float {
        var cy = startY
        canvas.drawText(title, MARGIN, cy, styles.subHeaderPaint)
        cy += 4.5f

        val totalW = PAGE_WIDTH - 2 * MARGIN
        val gap = 8f
        val leftW = totalW * 0.545f
        val rightW = totalW - leftW - gap
        val leftX = MARGIN
        val rightX = MARGIN + leftW + gap

        // --- COLONNA SINISTRA: TABELLA MODALE + METRICHE ---
        val thH = 12f
        val rowH = 12.5f
        val tableH = thH + 4 * rowH
        val summaryStripH = 15f
        val blockH = tableH + 3f + summaryStripH

        val headerFill = Paint().apply { color = accentColor; style = Paint.Style.FILL }
        canvas.drawRect(leftX, cy, leftX + leftW, cy + thH, headerFill)

        val headers = listOf("#", "Modo", "Freq(Hz)", "Rapp.", "Amp.", "Nota432", "Nota440", "Batt.", "RT60")
        val colOffsets = floatArrayOf(0f, 15f, 68f, 106f, 133f, 165f, 212f, 258f, 286f)
        val thPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 5.4f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        for (c in headers.indices) {
            canvas.drawText(headers[c], leftX + 2.5f + colOffsets[c], cy + 8.5f, thPaint)
        }

        val rowPaint = Paint(styles.bodyPaint).apply { textSize = 5.3f }
        val boldRowPaint = Paint(styles.boldBodyPaint).apply { textSize = 5.3f }
        val altRowBg = Paint().apply { color = Color.rgb(250, 251, 252); style = Paint.Style.FILL }

        var ty = cy + thH
        val partialsToDraw = ac.partials.take(4)
        for (idx in 0 until 4) {
            if (idx % 2 == 1) {
                canvas.drawRect(leftX, ty, leftX + leftW, ty + rowH, altRowBg)
            }
            canvas.drawRect(leftX, ty, leftX + leftW, ty + rowH, styles.borderPaint)
            if (idx < partialsToDraw.size) {
                val p = partialsToDraw[idx]
                val shortMode = p.modalLabel.substringBefore(" (").take(11)
                val beatCell = if (p.beatFrequencyHz != null && (p.beatDepthPercent ?: 0.0) >= 6.0) {
                    String.format(Locale.US, "%.1fHz", p.beatFrequencyHz)
                } else "-"
                val note432Str = p.noteName432 + String.format(Locale.US, "(%+.0fc)", p.centsDeviation432)
                val note440Str = p.noteName440 + String.format(Locale.US, "(%+.0fc)", p.centsDeviation440)
                val rt60Str = p.decayRt60Sec?.let { String.format(Locale.US, "%.1fs", it) } ?: "-"

                val vals = listOf(
                    p.index.toString(),
                    shortMode,
                    String.format(Locale.US, "%.2f", p.frequencyHz),
                    String.format(Locale.US, "%.2f", p.ratioToFundamental),
                    String.format(Locale.US, "%+.1fdB", p.relativeDb),
                    note432Str,
                    note440Str,
                    beatCell,
                    rt60Str
                )
                for (c in vals.indices) {
                    val pUse = if (c == 0 || c == 2) boldRowPaint else rowPaint
                    canvas.drawText(vals[c], leftX + 2.5f + colOffsets[c], ty + 8.6f, pUse)
                }
            }
            ty += rowH
        }

        // Riga riepilogo acustico sotto la tabella
        val stripY = ty + 3f
        canvas.drawRoundRect(leftX, stripY, leftX + leftW, stripY + summaryStripH, 3f, 3f, styles.bgPaint)
        canvas.drawRoundRect(leftX, stripY, leftX + leftW, stripY + summaryStripH, 3f, 3f, styles.borderPaint)
        val stripPaint = Paint(styles.bodyPaint).apply { textSize = 5.4f }
        val summaryLine = String.format(
            Locale.US,
            "ISO T20: %.1fs | RT60: %.1fs | EDT: %.1fs | Wha-Wha: %.2fHz (%.0f%%) | HNR: %.1fdB",
            ac.sustainT20Sec, ac.sustainRt60Sec, ac.schroederEdtSec,
            ac.beatFrequencyHz, ac.beatModulationDepthPercent, ac.harmonicToNoiseRatioDb
        )
        canvas.drawText(summaryLine, leftX + 4f, stripY + 10f, stripPaint)

        // --- COLONNA DESTRA: GRAFICI (SOPRA: FFT LOG 40-1200 Hz, SOTTO: SUSTAIN + FORMA D'ONDA) ---
        val fftH = 44f
        val subGraphH = blockH - fftH - 4f
        val subGap = 4f
        val subGraphW = (rightW - subGap) / 2f

        val graphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        }

        // 1) SPETTRO FFT (Scala Logaritmica 40 Hz - 1.200 Hz)
        canvas.drawRoundRect(rightX, cy, rightX + rightW, cy + fftH, 3f, 3f, styles.bgPaint)
        canvas.drawRoundRect(rightX, cy, rightX + rightW, cy + fftH, 3f, 3f, styles.borderPaint)

        val fftTitlePaint = Paint(styles.boldBodyPaint).apply { textSize = 5.4f; color = accentColor }
        canvas.drawText("SPETTRO FFT (Log: 40 Hz – 1200 Hz)", rightX + 4f, cy + 7f, fftTitlePaint)

        val plotLeft = rightX + 4f
        val plotRight = rightX + rightW - 4f
        val plotWidth = plotRight - plotLeft
        val plotTop = cy + 10f
        val plotBottom = cy + fftH - 8.5f
        val plotHeight = plotBottom - plotTop

        val log40 = ln(40.0)
        val log1200 = ln(1200.0)
        val log35 = ln(35.0)
        val log6500 = ln(6500.0)

        // Griglia logaritmica verticale (40 Hz, 100 Hz, 300 Hz, 1000 Hz)
        val gridFreqs = listOf(40.0 to "40 Hz", 100.0 to "100 Hz", 300.0 to "", 1000.0 to "1000 Hz")
        val gridLinePaint = Paint().apply { color = Color.rgb(222, 226, 230); strokeWidth = 0.45f }
        val axisLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(100, 105, 110); textSize = 4.6f }

        for ((gf, label) in gridFreqs) {
            val normX = ((ln(gf) - log40) / (log1200 - log40)).toFloat().coerceIn(0f, 1f)
            val gx = plotLeft + normX * plotWidth
            canvas.drawLine(gx, plotTop, gx, plotBottom, gridLinePaint)
            if (label.isNotEmpty()) {
                val tx = when (gf) {
                    40.0 -> gx
                    1000.0 -> gx - 16f
                    else -> gx - 8f
                }
                canvas.drawText(label, tx, cy + fftH - 2f, axisLabelPaint)
            }
        }
        canvas.drawText("1200 Hz", plotRight - 17f, cy + fftH - 2f, axisLabelPaint)

        // Curva FFT ricampionata logaritmicamente tra 40 Hz e 1200 Hz
        val pts = ac.spectrumDisplayPoints
        if (pts.size > 1) {
            val samples = 110
            val path = Path()
            val fillPath = Path()
            fillPath.moveTo(plotLeft, plotBottom)

            for (s in 0..samples) {
                val u = s.toDouble() / samples.toDouble()
                val targetLogFreq = log40 + u * (log1200 - log40)
                // Converte dalla scala logaritmica sorgente (35..6500 Hz) all'indice di spectrumDisplayPoints
                val srcPos = ((targetLogFreq - log35) / (log6500 - log35)) * (pts.size - 1)
                val idx0 = srcPos.toInt().coerceIn(0, pts.size - 1)
                val idx1 = (idx0 + 1).coerceIn(0, pts.size - 1)
                val frac = (srcPos - idx0).toFloat().coerceIn(0f, 1f)
                val amp = (pts[idx0] * (1f - frac) + pts[idx1] * frac).coerceIn(0f, 1f)

                val px = plotLeft + u.toFloat() * plotWidth
                val py = plotBottom - amp * plotHeight
                if (s == 0) path.moveTo(px, py) else path.lineTo(px, py)
                fillPath.lineTo(px, py)
            }
            fillPath.lineTo(plotRight, plotBottom)
            fillPath.close()

            val fillAlphaPaint = Paint().apply {
                color = Color.argb(38, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                style = Paint.Style.FILL
            }
            canvas.drawPath(fillPath, fillAlphaPaint)
            graphPaint.color = accentColor
            canvas.drawPath(path, graphPaint)
        }

        // Marcatori F0 e F1 sullo spettro logaritmico
        val peakMarkerPaint = Paint().apply { color = styles.accentGold; strokeWidth = 0.6f }
        val peakTagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = styles.warmGoldText
            textSize = 4.6f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        if (ac.fundamentalHz in 40.0..1200.0) {
            val fx0 = plotLeft + (((ln(ac.fundamentalHz) - log40) / (log1200 - log40)).toFloat()) * plotWidth
            canvas.drawLine(fx0, plotTop, fx0, plotBottom, peakMarkerPaint)
            canvas.drawText(
                String.format(Locale.US, "F0 (%.1f Hz)", ac.fundamentalHz),
                (fx0 + 2f).coerceAtMost(plotRight - 36f),
                plotTop + 5.5f,
                peakTagPaint
            )
        }
        if (ac.secondaryHz in 40.0..1200.0) {
            peakMarkerPaint.color = styles.tealColor
            peakTagPaint.color = styles.tealColor
            val fx1 = plotLeft + (((ln(ac.secondaryHz) - log40) / (log1200 - log40)).toFloat()) * plotWidth
            canvas.drawLine(fx1, plotTop, fx1, plotBottom, peakMarkerPaint)
            canvas.drawText(
                String.format(Locale.US, "F1 (%.1f Hz)", ac.secondaryHz),
                (fx1 + 2f).coerceAtMost(plotRight - 36f),
                plotTop + 11f,
                peakTagPaint
            )
        }

        // 2) CURVA SUSTAIN (dB / SCHROEDER) in basso a sinistra del blocco grafici
        val subY = cy + fftH + 4f
        canvas.drawRoundRect(rightX, subY, rightX + subGraphW, subY + subGraphH, 3f, 3f, styles.bgPaint)
        canvas.drawRoundRect(rightX, subY, rightX + subGraphW, subY + subGraphH, 3f, 3f, styles.borderPaint)
        val schTitlePaint = Paint(styles.boldBodyPaint).apply { textSize = 4.7f; color = styles.tealColor }
        canvas.drawText("CURVA SUSTAIN (SCHROEDER)", rightX + 3f, subY + 6.5f, schTitlePaint)

        val sch = ac.optimalSnapshot.schroederCurveDb.takeIf { it.isNotEmpty() } ?: ac.optimalSnapshot.decayCurveDb
        if (sch.size > 1) {
            val path = Path()
            val bottomY = subY + subGraphH - 2.5f
            val topSpan = subGraphH - 10f
            for (i in sch.indices) {
                val px = rightX + 3f + (subGraphW - 6f) * i / (sch.size - 1)
                val norm = (sch[i] + 70f) / 70f
                val py = bottomY - norm.coerceIn(0f, 1f) * topSpan
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            graphPaint.color = styles.tealColor
            canvas.drawPath(path, graphPaint)
        }

        // 3) FORMA D'ONDA (3 CICLI LOCKED) in basso a destra del blocco grafici
        val waveX = rightX + subGraphW + subGap
        canvas.drawRoundRect(waveX, subY, waveX + subGraphW, subY + subGraphH, 3f, 3f, styles.bgPaint)
        canvas.drawRoundRect(waveX, subY, waveX + subGraphW, subY + subGraphH, 3f, 3f, styles.borderPaint)
        val waveTitlePaint = Paint(styles.boldBodyPaint).apply { textSize = 4.7f; color = styles.indigoColor }
        canvas.drawText("FORMA D'ONDA (3 CICLI)", waveX + 3f, subY + 6.5f, waveTitlePaint)

        val wave = ac.optimalSnapshot.stabilizedWaveform
        if (wave.size > 1) {
            val path = Path()
            val midY = subY + 8f + (subGraphH - 10f) / 2f
            val ampSpan = (subGraphH - 11f) / 2f
            val zeroLinePaint = Paint().apply { color = styles.borderColor; strokeWidth = 0.4f }
            canvas.drawLine(waveX + 3f, midY, waveX + subGraphW - 3f, midY, zeroLinePaint)
            for (i in wave.indices) {
                val px = waveX + 3f + (subGraphW - 6f) * i / (wave.size - 1)
                val py = midY - wave[i] * ampSpan
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            graphPaint.color = styles.indigoColor
            canvas.drawPath(path, graphPaint)
        }

        return cy + blockH + 7f
    }

    /**
     * Disegna i due riquadri affiancati con Frequenza Principale (F0) e Frequenza Secondaria (F1)
     * prima della Sezione 3.
     */
    private fun drawPrimaryAndSecondaryFrequencyCards(
        canvas: Canvas,
        styles: PdfStyles,
        ac: AcousticAnalysisResult,
        startY: Float
    ): Float {
        val totalW = PAGE_WIDTH - 2 * MARGIN
        val gap = 10f
        val boxW = (totalW - gap) / 2f
        val boxH = 54f

        val goldFill = Paint().apply { color = styles.goldTintBg; style = Paint.Style.FILL }
        val goldStroke = Paint().apply { color = styles.accentGold; style = Paint.Style.STROKE; strokeWidth = 1.0f }
        val tealFill = Paint().apply { color = styles.tealTintBg; style = Paint.Style.FILL }
        val tealStroke = Paint().apply { color = styles.tealColor; style = Paint.Style.STROKE; strokeWidth = 1.0f }

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = styles.primaryColor
            textSize = 6.8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val hzBigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 15.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 6.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val descPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(65, 70, 75)
            textSize = 5.8f
        }

        // --- RIQUADRO SINISTRO: FREQUENZA PRINCIPALE (F0) ---
        val x1 = MARGIN
        canvas.drawRoundRect(x1, startY, x1 + boxW, startY + boxH, 5f, 5f, goldFill)
        canvas.drawRoundRect(x1, startY, x1 + boxW, startY + boxH, 5f, 5f, goldStroke)

        val title1 = "FREQUENZA PRINCIPALE (F0)"
        canvas.drawText(title1, x1 + (boxW - labelPaint.measureText(title1)) / 2f, startY + 10.5f, labelPaint)

        hzBigPaint.color = styles.warmGoldText
        val f0Text = String.format(Locale.US, "%.2f Hz", ac.fundamentalHz)
        canvas.drawText(f0Text, x1 + (boxW - hzBigPaint.measureText(f0Text)) / 2f, startY + 26.5f, hzBigPaint)

        val noteStr = if (ac.preferredReference == TuningReference.HZ_432) {
            String.format(Locale.US, "%s  (432 Hz: %+.1f cents)", ac.noteName432, ac.centsDeviation432)
        } else {
            String.format(Locale.US, "%s  (440 Hz: %+.1f cents)", ac.noteName440, ac.centsDeviation440)
        }
        val pill1W = pillTextPaint.measureText(noteStr) + 14f
        val pill1Left = x1 + (boxW - pill1W) / 2f
        val pill1Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = styles.accentGold; style = Paint.Style.FILL }
        canvas.drawRoundRect(pill1Left, startY + 30.5f, pill1Left + pill1W, startY + 40.5f, 3f, 3f, pill1Paint)
        canvas.drawText(noteStr, pill1Left + 7f, startY + 37.5f, pillTextPaint)

        val desc1 = "Suono di radicamento profondo (Hum), onda fondamentale dominante"
        canvas.drawText(desc1, x1 + (boxW - descPaint.measureText(desc1)) / 2f, startY + 49f, descPaint)

        // --- RIQUADRO DESTRO: FREQUENZA SECONDARIA (F1) ---
        val x2 = MARGIN + boxW + gap
        canvas.drawRoundRect(x2, startY, x2 + boxW, startY + boxH, 5f, 5f, tealFill)
        canvas.drawRoundRect(x2, startY, x2 + boxW, startY + boxH, 5f, 5f, tealStroke)

        val title2 = "FREQUENZA SECONDARIA (F1)"
        canvas.drawText(title2, x2 + (boxW - labelPaint.measureText(title2)) / 2f, startY + 10.5f, labelPaint)

        hzBigPaint.color = styles.tealColor
        val hasF1 = ac.secondaryHz > 0.0
        val f1Text = if (hasF1) String.format(Locale.US, "%.2f Hz", ac.secondaryHz) else "Non rilevata"
        canvas.drawText(f1Text, x2 + (boxW - hzBigPaint.measureText(f1Text)) / 2f, startY + 26.5f, hzBigPaint)

        val p2 = ac.partials.firstOrNull { it.index == 2 }
        val pill2Str = if (hasF1 && ac.fundamentalHz > 0.0) {
            val ratio = ac.secondaryHz / ac.fundamentalHz
            val n2 = p2?.let { if (ac.preferredReference == TuningReference.HZ_432) it.noteName432 else it.noteName440 } ?: "Prime"
            String.format(Locale.US, "%s  (Rapporto: %.2fx)", n2, ratio)
        } else {
            "Sovratono modale superiore"
        }
        val pill2W = pillTextPaint.measureText(pill2Str) + 14f
        val pill2Left = x2 + (boxW - pill2W) / 2f
        val pill2Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = styles.tealColor; style = Paint.Style.FILL }
        canvas.drawRoundRect(pill2Left, startY + 30.5f, pill2Left + pill2W, startY + 40.5f, 3f, 3f, pill2Paint)
        canvas.drawText(pill2Str, pill2Left + 7f, startY + 37.5f, pillTextPaint)

        val desc2 = "Primo modo di bordo (Prime), brillantezza armonica consonante"
        canvas.drawText(desc2, x2 + (boxW - descPaint.measureText(desc2)) / 2f, startY + 49f, descPaint)

        return startY + boxH + 7f
    }

    fun generateHarmonicSetCertificate(
        setDesign: HarmonicSetDesignResult,
        outputPdfFile: File
    ): File {
        val pdfDocument = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create()
        val page = pdfDocument.startPage(pageInfo)
        val canvas = page.canvas

        val primaryColor = Color.rgb(22, 32, 42)
        val accentGold = Color.rgb(184, 134, 11)
        val lightBg = Color.rgb(246, 247, 249)
        val borderColor = Color.rgb(210, 215, 220)

        val bgPaint = Paint().apply { color = lightBg; style = Paint.Style.FILL }
        val borderPaint = Paint().apply { color = borderColor; style = Paint.Style.STROKE; strokeWidth = 1f }
        val headerPaint = Paint().apply { color = primaryColor; style = Paint.Style.FILL }
        val goldPaint = Paint().apply { color = accentGold; style = Paint.Style.FILL }

        val titleTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryColor
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(45, 45, 45)
            textSize = 8.5f
        }
        val boldBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(25, 25, 25)
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 62f, headerPaint)
        canvas.drawRect(0f, 62f, PAGE_WIDTH.toFloat(), 65f, goldPaint)
        canvas.drawText(
            "CERTIFICATO DI PROGETTAZIONE SET ARMONICO (" + setDesign.targetCount + " CAMPANE)",
            MARGIN, 28f, titleTextPaint
        )

        val dateStr = SimpleDateFormat("dd/MM/yyyy", Locale.ITALY).format(Date())
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.LTGRAY; textSize = 8.5f }
        canvas.drawText(
            "Accordatura: " + setDesign.tuningPreference + "   |   Indice Armonia Set: " + setDesign.overallSetHarmonyScore + "/100   |   Data: " + dateStr,
            MARGIN, 47f, metaPaint
        )

        var currentY = 78f

        val summaryHeight = 76f
        canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + summaryHeight, 6f, 6f, bgPaint)
        canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + summaryHeight, 6f, 6f, borderPaint)

        val scoreBadgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primaryColor; style = Paint.Style.FILL }
        canvas.drawRoundRect(MARGIN + 10f, currentY + 10f, MARGIN + 92f, currentY + 64f, 6f, 6f, scoreBadgePaint)
        val bigScorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 19f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(setDesign.overallSetHarmonyScore.toString() + "/100", MARGIN + 16f, currentY + 38f, bigScorePaint)
        val badgeLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.LTGRAY; textSize = 7f }
        canvas.drawText("SET HARMONY", MARGIN + 20f, currentY + 52f, badgeLabel)

        val textX = MARGIN + 104f
        val spanText = String.format(
            Locale.US,
            "Escursione: %.1f Hz – %.1f Hz   |   Consonanza Media: %.1f/100",
            setDesign.frequencySpanHz.first,
            setDesign.frequencySpanHz.second,
            setDesign.averagePairConsonance
        )
        canvas.drawText(spanText, textX, currentY + 20f, boldBodyPaint)
        val textPaint = TextPaint(bodyPaint)
        val staticLayout = StaticLayout.Builder.obtain(
            setDesign.setSummaryItalian,
            0,
            setDesign.setSummaryItalian.length,
            textPaint,
            (PAGE_WIDTH - MARGIN - textX - 10f).toInt()
        ).setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(4).build()

        canvas.save()
        canvas.translate(textX, currentY + 27f)
        staticLayout.draw(canvas)
        canvas.restore()

        currentY += summaryHeight + 14f

        canvas.drawText("COMPOSIZIONE E SEQUENZA ORDINATA DEL SET (DAL GRAVE ALL'ACUTO)", MARGIN, currentY, subHeaderPaint)
        currentY += 8f

        val headers = listOf("#", "Codice", "Campana / Tipo", "Ø", "Freq (Hz)", "Nota 432", "Nota 440", "RT60", "Batt.", "Score")
        val colOffsets = floatArrayOf(0f, 18f, 84f, 214f, 246f, 304f, 368f, 432f, 468f, 500f)

        canvas.drawRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + 17f, headerPaint)
        val tableHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 7.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        for (c in headers.indices) {
            canvas.drawText(headers[c], MARGIN + 3f + colOffsets[c], currentY + 12f, tableHeaderPaint)
        }
        currentY += 17f

        val rowPaint = Paint(bodyPaint).apply { textSize = 7.4f }
        setDesign.selectedBowls.forEachIndexed { idx, b ->
            canvas.drawRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + 15f, borderPaint)
            val ac = b.percussionAnalysis ?: b.rimmingAnalysis
            val labelBowl = b.name.take(12) + " (" + b.bowlTypology.label.take(7) + ")"
            val vals = listOf(
                (idx + 1).toString(),
                b.catalogCode,
                labelBowl,
                b.diameterMm.toInt().toString(),
                ac?.let { String.format(Locale.US, "%.2f", it.fundamentalHz) } ?: "-",
                ac?.let { it.noteName432 + String.format(Locale.US, "(%+.0fc)", it.centsDeviation432) } ?: "-",
                ac?.let { it.noteName440 + String.format(Locale.US, "(%+.0fc)", it.centsDeviation440) } ?: "-",
                ac?.let { String.format(Locale.US, "%.1fs", it.sustainRt60Sec) } ?: "-",
                ac?.let { String.format(Locale.US, "%.1fHz", it.beatFrequencyHz) } ?: "-",
                b.totalQualityScore.toString()
            )
            for (c in vals.indices) {
                canvas.drawText(vals[c], MARGIN + 3f + colOffsets[c], currentY + 11f, rowPaint)
            }
            currentY += 15f
        }

        currentY += 16f

        val matrix = setDesign.matrix
        val n = matrix.bowlNames.size
        if (n >= 2) {
            canvas.drawText("MATRICE DI CONSONANZA INCROCIATA (0 - 100)", MARGIN, currentY, subHeaderPaint)
            currentY += 8f

            val totalWidth = PAGE_WIDTH - 2 * MARGIN
            val labelColW = 78f
            val cellW = (totalWidth - labelColW) / n
            val cellH = 18f

            canvas.drawRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + cellH, headerPaint)
            canvas.drawText("Campana / Hz", MARGIN + 4f, currentY + 12f, tableHeaderPaint)
            for (j in 0 until n) {
                val colTitle = "#" + (j + 1) + " (" + matrix.frequenciesHz[j].toInt() + ")"
                canvas.drawText(colTitle, MARGIN + labelColW + j * cellW + 2f, currentY + 12f, tableHeaderPaint)
            }
            currentY += cellH

            val cellFillPaint = Paint().apply { style = Paint.Style.FILL }
            val cellTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(30, 30, 30)
                textSize = if (n > 10) 6.5f else 7.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }

            for (i in 0 until n) {
                val left = MARGIN
                val top = currentY
                canvas.drawRect(left, top, left + labelColW, top + cellH, bgPaint)
                canvas.drawRect(left, top, left + labelColW, top + cellH, borderPaint)
                canvas.drawText(
                    "#" + (i + 1) + " " + matrix.bowlNames[i].take(9),
                    left + 3f,
                    top + 12f,
                    rowPaint
                )

                for (j in 0 until n) {
                    val cLeft = left + labelColW + j * cellW
                    val score = matrix.matrixScores[i][j]
                    cellFillPaint.color = when {
                        i == j -> Color.rgb(230, 232, 236)
                        score >= 82 -> Color.rgb(200, 230, 201)
                        score >= 65 -> Color.rgb(255, 243, 205)
                        else -> Color.rgb(248, 215, 218)
                    }
                    canvas.drawRect(cLeft, top, cLeft + cellW, top + cellH, cellFillPaint)
                    canvas.drawRect(cLeft, top, cLeft + cellW, top + cellH, borderPaint)
                    val label = if (i == j) "—" else score.toString()
                    canvas.drawText(label, cLeft + (cellW * 0.28f), top + 12f, cellTextPaint)
                }
                currentY += cellH
            }
        }

        val footerY = PAGE_HEIGHT - 42f
        canvas.drawLine(MARGIN, footerY, PAGE_WIDTH - MARGIN, footerY, borderPaint)
        canvas.drawText("TibetSound Lab — Progettato e realizzato da Roberto Grasso", MARGIN, footerY + 14f, bodyPaint)
        canvas.drawText("Timbro e Firma: ___________________________", PAGE_WIDTH - MARGIN - 205f, footerY + 14f, bodyPaint)

        pdfDocument.finishPage(page)
        FileOutputStream(outputPdfFile).use { out ->
            pdfDocument.writeTo(out)
        }
        pdfDocument.close()
        return outputPdfFile
    }
}
