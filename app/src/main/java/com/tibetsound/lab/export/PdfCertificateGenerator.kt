package com.tibetsound.lab.export

import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.tibetsound.lab.data.local.SingingBowlEntity
import com.tibetsound.lab.domain.comparator.HarmonicSetDesignResult
import com.tibetsound.lab.dsp.AcousticAnalysisResult
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs
import kotlin.math.ln

object PdfCertificateGenerator {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 30f

    private class PdfStyles {
        val primaryColor = Color.rgb(22, 32, 42)
        val accentGold = Color.rgb(184, 134, 11)
        val lightBg = Color.rgb(246, 247, 249)
        val borderColor = Color.rgb(210, 215, 220)
        val tealColor = Color.rgb(20, 115, 110)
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
            textSize = 7.5f
        }
        val subHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryColor
            textSize = 8.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(45, 45, 45)
            textSize = 7.0f
        }
        val boldBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(25, 25, 25)
            textSize = 7.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }

    fun generateCertificate(
        bowl: SingingBowlEntity,
        headerTitle: String = "CERTIFICATO DI ANALISI ACUSTICA E ORGANOLOGICA",
        outputPdfFile: File
    ): File {
        val pdfDocument = PdfDocument()
        val styles = PdfStyles()
        val dateStr = SimpleDateFormat("dd/MM/yyyy", Locale.ITALY).format(Date())

        val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create()
        val page = pdfDocument.startPage(pageInfo)
        val canvas = page.canvas

        // 1. Header
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 42f, styles.headerPaint)
        canvas.drawRect(0f, 42f, PAGE_WIDTH.toFloat(), 44.2f, styles.goldPaint)
        canvas.drawText(headerTitle, MARGIN, 18f, styles.titleTextPaint)
        canvas.drawText(
            "Codice: ${bowl.catalogCode}   \vert{}   Tipologia:${bowl.bowlTypology.label} (${bowl.ageCategory.label})   \vert{}   Data:$dateStr   |   Diapason: 432 Hz / 440 Hz",
            MARGIN, 33f, styles.metaPaint
        )

        var currentY = 51f

        // 2. Scheda Tecnica e Organologica
        val cardHeight = 86f
        canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + cardHeight, 4f, 4f, styles.bgPaint)
        canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + cardHeight, 4f, 4f, styles.borderPaint)

        val photoBoxSize = 70f
        val photoLeft = MARGIN + 8f
        val photoTop = currentY + 8f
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
            canvas.drawText(bowl.bowlTypology.label.take(12), photoLeft + 12f, photoTop + 34f, styles.boldBodyPaint)
            canvas.drawText("(\${bowl.ageCategory.label.take(12)})", photoLeft + 10f, photoTop + 45f, styles.bodyPaint)
        }

        val infoX = photoLeft + photoBoxSize + 12f
        var infoY = currentY + 13f
        canvas.drawText("SCHEDA TECNICA E ORGANOLOGICA", infoX, infoY, styles.subHeaderPaint)
        infoY += 11f
        canvas.drawText(
            "Denominazione: \${bowl.name}  [${bowl.bowlTypology.label} •${bowl.ageCategory.label}]",
            infoX, infoY, styles.boldBodyPaint
        )
        infoY += 11f
        canvas.drawText("Origine / Epoca: \${bowl.originRegion} (${bowl.estimatedEra})   \vert{}   Lega:${bowl.alloyType.label}", infoX, infoY, styles.bodyPaint)
        infoY += 10f
        canvas.drawText("Lavorazione: \${bowl.craftsmanshipType.label}", infoX, infoY, styles.bodyPaint)
        infoY += 10f
        canvas.drawText(
            "Dimensioni: Ø ${String.format("\%.1f", bowl.diameterMm)} mm \vert{} H ${String.format("%.1f", bowl.heightMm)} mm | Bordo ${String.format("\%.1f", bowl.rimThicknessMm)} mm \vert{} Peso ${String.format("%.0f", bowl.weightGrams)} g",
            infoX, infoY, styles.bodyPaint
        )
        infoY += 10f
        canvas.drawText(
            "Destinazione: ${bowl.usageCategory.label}   \vert{}   Valutazione: €${String.format("%.2f", bowl.estimatedValueEur)}",
            infoX, infoY, styles.boldBodyPaint
        )

        currentY += cardHeight + 7f

        // 3. Blocco Percussione (se presente)
        val perc = bowl.percussionAnalysis
        if (perc != null) {
            currentY = drawCompactAnalysisBlock(
                canvas, styles, perc, currentY,
                title = "1. ANALISI ACUSTICA STRUMENTALE — A) PERCUSSIONE (Diapason \${perc.preferredReference.label})",
                accentColor = styles.primaryColor
            )
        }

        // 4. Blocco Sfregamento (se presente)
        val rim = bowl.rimmingAnalysis
        if (rim != null) {
            currentY = drawCompactAnalysisBlock(
                canvas, styles, rim, currentY,
                title = "2. ANALISI ACUSTICA STRUMENTALE — B) SFREGAMENTO / RIMMING (Diapason \${rim.preferredReference.label})",
                accentColor = styles.tealColor
            )
        }

        // 5. Valutazione Caratteristiche Principali
        canvas.drawText("3. VALUTAZIONE DELLE CARATTERISTICHE PRINCIPALI", MARGIN, currentY, styles.subHeaderPaint)
        currentY += 4.5f

        val featsHeight = 36f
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

        val featValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.0f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val featDescPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(90, 95, 100)
            textSize = 5.2f
        }

        featuresList.forEachIndexed { idx, (fTitle, fScore, fDesc) ->
            val fx = MARGIN + idx * (featCardW + 5f)
            canvas.drawRoundRect(fx, currentY + 3f, fx + featCardW, currentY + featsHeight - 3f, 3f, 3f, styles.bgPaint)
            canvas.drawRoundRect(fx, currentY + 3f, fx + featCardW, currentY + featsHeight - 3f, 3f, 3f, styles.borderPaint)

            canvas.drawText(fTitle, fx + 5f, currentY + 10.5f, styles.boldBodyPaint.apply { textSize = 5.8f })
            featValuePaint.color = when {
                idx == 0 -> styles.tealColor
                idx == 1 -> styles.primaryColor
                idx == 2 -> styles.indigoColor
                else -> styles.accentGold
            }
            canvas.drawText("\$fScore/100", fx + 5f, currentY + 21f, featValuePaint)
            canvas.drawText(fDesc, fx + 5f, currentY + 29.5f, featDescPaint)
        }

        currentY += featsHeight + 7f

        // 6. Giudizio Qualità Combinato / Finale
        val qBoxHeight = 62f
        canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + qBoxHeight, 4f, 4f, styles.bgPaint)
        canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + qBoxHeight, 4f, 4f, styles.borderPaint)

        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = styles.primaryColor; style = Paint.Style.FILL }
        canvas.drawRoundRect(MARGIN + 6f, currentY + 6f, MARGIN + 78f, currentY + 56f, 4f, 4f, badgePaint)

        val bigScorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 15f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("\${bowl.totalQualityScore}/100", MARGIN + 12f, currentY + 26f, bigScorePaint)

        val labelIndexPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.LTGRAY; textSize = 6.0f }
        canvas.drawText("QUALITY INDEX", MARGIN + 13f, currentY + 36f, labelIndexPaint)

        val labelCombPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = styles.accentGold; textSize = 5.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(if (perc != null && rim != null) "COMBINATO" else "SINGOLO", MARGIN + 18f, currentY + 45f, labelCombPaint)

        val diagX = MARGIN + 86f
        val combinedTag = if (perc != null && rim != null) "COMBINATO: " else "FINALE: "
        canvas.drawText("GIUDIZIO $combinedTag${bowl.qualityReport.qualityTier.uppercase()}", diagX, currentY + 14f, styles.subHeaderPaint)

        val subScoresText = if (perc != null && rim != null) {
            val fDiff = abs(1200.0 * ln(perc.fundamentalHz / rim.fundamentalHz) / ln(2.0))
            "Percussione: ${bowl.percussionReport?.totalScore ?: bowl.totalQualityScore}/100  \vert{}  Sfregamento: ${bowl.rimmingReport?.totalScore ?: bowl.totalQualityScore}/100  |  Scarto F0: ${String.format("\%.1f", fDiff)} cents  \vert{}  Artigianato: ${bowl.qualityReport.craftsmanshipSubScore}/100"
        } else {
            "Acustica: \${bowl.qualityReport.acousticSubScore}/100  |  Artigianato: ${bowl.qualityReport.craftsmanshipSubScore}/100  \vert{}  Stabilità: ${bowl.qualityReport.pitchStabilityScore}%"
        }
        canvas.drawText(subScoresText, diagX, currentY + 23f, styles.boldBodyPaint.apply { textSize = 6.8f })

        val textPaint = TextPaint(styles.bodyPaint).apply { textSize = 6.5f }
        val availableTextWidth = (PAGE_WIDTH - MARGIN - diagX - 6f).toInt()
        val staticLayout = StaticLayout.Builder.obtain(
            bowl.qualityReport.fullDiagnosisItalian,
            0,
            bowl.qualityReport.fullDiagnosisItalian.length,
            textPaint,
            availableTextWidth
        ).setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(3).build()

        canvas.save()
        canvas.translate(diagX, currentY + 28f)
        staticLayout.draw(canvas)
        canvas.restore()

        // 7. Footer
        val footerY = PAGE_HEIGHT - 25f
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

    private fun drawCompactAnalysisBlock(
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

        // Metriche acustiche (height 54)
        val metricsH = 54f
        canvas.drawRoundRect(MARGIN, cy, PAGE_WIDTH - MARGIN, cy + metricsH, 4f, 4f, styles.bgPaint)
        canvas.drawRoundRect(MARGIN, cy, PAGE_WIDTH - MARGIN, cy + metricsH, 4f, 4f, styles.borderPaint)

        val col1 = MARGIN + 8f
        val col2 = PAGE_WIDTH / 2f + 4f
        var my = cy + 10f

        val f2Part = if (ac.secondaryHz > 0.0) " | 2ª: \${String.format("%.1f", ac.secondaryHz)} Hz" else ""
        canvas.drawText(
            "Base F0: ${String.format("\%.2f", ac.fundamentalHz)} Hz$f2Part",
            col1, my, styles.boldBodyPaint.apply { textSize = 7.2f }
        )
        canvas.drawText(
            "Sustain ISO T20 / RT60: ${String.format("\%.1f", ac.sustainT20Sec)} s / ${String.format("%.1f", ac.sustainRt60Sec)} s",
            col2, my, styles.boldBodyPaint.apply { textSize = 7.2f }
        )
        my += 10f

        canvas.drawText(
            "Intonazione 432 Hz: ${ac.noteName432} (${String.format("%+.1f", ac.centsDeviation432)} cents)",
            col1, my, styles.bodyPaint
        )
        canvas.drawText(
            "Intonazione 440 Hz: ${ac.noteName440} (${String.format("%+.1f", ac.centsDeviation440)} cents)",
            col2, my, styles.bodyPaint
        )
        my += 10f

        canvas.drawText(
            "Wha-Wha: \${String.format("%.2f", ac.beatFrequencyHz)} Hz (Prof. ${String.format("\%.0f", ac.beatModulationDepthPercent)}\%) \vert{} Stabilità: ±${String.format("%.1f", ac.fundamentalStabilityCents)}c",
            col1, my, styles.bodyPaint
        )
        canvas.drawText(
            "Schroeder EDT: \${String.format("%.1f", ac.schroederEdtSec)} s | Sustain Sel.: \${String.format("%.2f", ac.selectiveSustainRatio)}x",
            col2, my, styles.bodyPaint
        )
        my += 10f

        canvas.drawText(
            "Consonanza: \${ac.modalConsonanceIndex.toInt()}/100 | Profondità: ${ac.soundDepthIndex.toInt()}/100 \vert{} HNR:${String.format("%.1f", ac.harmonicToNoiseRatioDb)} dB",
            col1, my, styles.bodyPaint
        )
        canvas.drawText(
            "Bande: Sub \${String.format("%.0f", ac.bandBalance.subWarmthPercent)}% | Corpo ${String.format("\%.0f", ac.bandBalance.bodyMidPercent)}\% \vert{} Acuti ${String.format("%.0f", ac.bandBalance.shimmerHighPercent)}%",
            col2, my, styles.bodyPaint
        )
        my += 10f

        canvas.drawText(
            "Profilo Timbrico: \${ac.acousticMorphologyProfile.take(65)}",
            col1, my, styles.boldBodyPaint.apply { textSize = 7.0f; color = styles.primaryColor }
        )

        cy += metricsH + 4.5f

        // Trittico grafici (height 44)
        val gh = 44f
        val totalW = PAGE_WIDTH - 2 * MARGIN
        val gap = 5f
        val gw = (totalW - 2 * gap) / 3f

        val graphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        }

        // Grafico 1: Spettro FFT
        val x1 = MARGIN
        canvas.drawRoundRect(x1, cy, x1 + gw, cy + gh, 3f, 3f, styles.bgPaint)
        canvas.drawRoundRect(x1, cy, x1 + gw, cy + gh, 3f, 3f, styles.borderPaint)
        canvas.drawText("SPETTRO FFT (35–6500 Hz)", x1 + 4f, cy + 7f, styles.boldBodyPaint.apply { textSize = 5.6f; color = accentColor })

        val pts = ac.spectrumDisplayPoints
        if (pts.size > 1) {
            val path = Path()
            val fillPath = Path()
            val bottomY = cy + gh - 3f
            val topSpan = gh - 12f
            fillPath.moveTo(x1 + 3f, bottomY)
            for (i in pts.indices) {
                val px = x1 + 3f + (gw - 6f) * i / (pts.size - 1)
                val py = bottomY - pts[i] * topSpan
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                fillPath.lineTo(px, py)
            }
            fillPath.lineTo(x1 + gw - 3f, bottomY)
            fillPath.close()
            canvas.drawPath(fillPath, Paint().apply { color = Color.argb(35, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)); style = Paint.Style.FILL })
            canvas.drawPath(path, graphPaint.apply { color = accentColor })
        }

        // Grafico 2: Curva Sustain Schroeder
        val x2 = x1 + gw + gap
        canvas.drawRoundRect(x2, cy, x2 + gw, cy + gh, 3f, 3f, styles.bgPaint)
        canvas.drawRoundRect(x2, cy, x2 + gw, cy + gh, 3f, 3f, styles.borderPaint)
        canvas.drawText("CURVA SUSTAIN (dB / SCHROEDER)", x2 + 4f, cy + 7f, styles.boldBodyPaint.apply { textSize = 5.6f; color = styles.tealColor })

        val sch = ac.optimalSnapshot.schroederCurveDb.takeIf { it.isNotEmpty() } ?: ac.optimalSnapshot.decayCurveDb
        if (sch.size > 1) {
            val path = Path()
            val bottomY = cy + gh - 3f
            val topSpan = gh - 12f
            for (i in sch.indices) {
                val px = x2 + 3f + (gw - 6f) * i / (sch.size - 1)
                val norm = (sch[i] + 70f) / 70f
                val py = bottomY - norm.coerceIn(0f, 1f) * topSpan
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            canvas.drawPath(path, graphPaint.apply { color = styles.tealColor })
        }

        // Grafico 3: Forma d'onda locked
        val x3 = x2 + gw + gap
        canvas.drawRoundRect(x3, cy, x3 + gw, cy + gh, 3f, 3f, styles.bgPaint)
        canvas.drawRoundRect(x3, cy, x3 + gw, cy + gh, 3f, 3f, styles.borderPaint)
        canvas.drawText("FORMA D'ONDA (3 CICLI LOCKED)", x3 + 4f, cy + 7f, styles.boldBodyPaint.apply { textSize = 5.6f; color = styles.indigoColor })

        val wave = ac.optimalSnapshot.stabilizedWaveform
        if (wave.size > 1) {
            val path = Path()
            val midY = cy + 9f + (gh - 11f) / 2f
            val ampSpan = (gh - 13f) / 2f
            canvas.drawLine(x3 + 3f, midY, x3 + gw - 3f, midY, Paint().apply { color = styles.borderColor; strokeWidth = 0.4f })
            for (i in wave.indices) {
                val px = x3 + 3f + (gw - 6f) * i / (wave.size - 1)
                val py = midY - wave[i] * ampSpan
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            canvas.drawPath(path, graphPaint.apply { color = styles.indigoColor })
        }

        cy += gh + 4.5f

        // Tabella parziali (4 rows)
        val tableHeaders = listOf("#", "Modo", "Freq (Hz)", "Rapp.", "Amp.", "Nota 432", "Nota 440", "Batt.", "RT60")
        val colOffsets = floatArrayOf(0f, 20f, 105f, 162f, 202f, 250f, 326f, 402f, 458f)

        val headerPaint = Paint().apply { color = accentColor; style = Paint.Style.FILL }
        canvas.drawRect(MARGIN, cy, PAGE_WIDTH - MARGIN, cy + 11f, headerPaint)

        val thPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 6.2f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        for (c in tableHeaders.indices) {
            canvas.drawText(tableHeaders[c], MARGIN + 4f + colOffsets[c], cy + 8.2f, thPaint)
        }
        cy += 11f

        val rowPaint = Paint(styles.bodyPaint).apply { textSize = 6.2f }
        for (p in ac.partials.take(4)) {
            canvas.drawRect(MARGIN, cy, PAGE_WIDTH - MARGIN, cy + 9.8f, styles.borderPaint)
            val shortMode = p.modalLabel.substringBefore(" (").take(14)
            val beatCell = if (p.beatFrequencyHz != null && (p.beatDepthPercent ?: 0.0) >= 6.0) {
                "\${String.format("%.1f", p.beatFrequencyHz)}Hz"
            } else "-"

            val vals = listOf(
                "P\${p.index}",
                shortMode,
                String.format("%.2f", p.frequencyHz),
                "\${String.format("%.2f", p.ratioToFundamental)}x",
                "\${String.format("%+.1f", p.relativeDb)}dB",
                "${p.noteName432}(${String.format("%+.0f", p.centsDeviation432)}c)",
                "${p.noteName440}(${String.format("%+.0f", p.centsDeviation440)}c)",
                beatCell,
                p.decayRt60Sec?.let { "\${String.format("%.1f", it)}s" } ?: "-"
            )
            for (c in vals.indices) {
                canvas.drawText(vals[c], MARGIN + 4f + colOffsets[c], cy + 7.2f, rowPaint)
            }
            cy += 9.8f
        }

        cy += 6.5f
        return cy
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
        canvas.drawText("CERTIFICATO DI PROGETTAZIONE SET ARMONICO (\${setDesign.targetCount} CAMPANE)", MARGIN, 28f, titleTextPaint)

        val dateStr = SimpleDateFormat("dd/MM/yyyy", Locale.ITALY).format(Date())
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.LTGRAY; textSize = 8.5f }
        canvas.drawText(
            "Accordatura: \${setDesign.tuningPreference}   |   Indice Armonia Set: ${setDesign.overallSetHarmonyScore}/100   \vert{}   Data:$dateStr",
            MARGIN, 47f, metaPaint
        )

        var currentY = 78f

        val summaryHeight = 76f
        canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + summaryHeight, 6f, 6f, bgPaint)
        canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + summaryHeight, 6f, 6f, borderPaint)

        val scoreBadgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primaryColor; style = Paint.Style.FILL }
        canvas.drawRoundRect(MARGIN + 10f, currentY + 10f, MARGIN + 92f, currentY + 64f, 6f, 6f, scoreBadgePaint)
        val bigScorePaint = Paint(Paint.ANTI_ALIAS_FLAG).
