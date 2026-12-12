package com.tibetsound.lab.export

import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.tibetsound.lab.data.local.SingingBowlEntity
import com.tibetsound.lab.domain.comparator.HarmonicSetDesignResult
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*

object PdfCertificateGenerator {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 36f

    fun generateCertificate(
        bowl: SingingBowlEntity,
        headerTitle: String = "CERTIFICATO DI ANALISI ACUSTICA E ORGANOLOGICA",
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
            textSize = 8.8f
        }
        val boldBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(25, 25, 25)
            textSize = 8.8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 62f, headerPaint)
        canvas.drawRect(0f, 62f, PAGE_WIDTH.toFloat(), 65f, goldPaint)
        canvas.drawText(headerTitle, MARGIN, 28f, titleTextPaint)

        val dateStr = SimpleDateFormat("dd/MM/yyyy", Locale.ITALY).format(Date())
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.LTGRAY; textSize = 8.5f }
        canvas.drawText(
            "Codice: ${bowl.catalogCode}   |   Tipologia: ${bowl.bowlTypology.label} (${bowl.ageCategory.label})   |   Data: $dateStr",
            MARGIN, 47f, metaPaint
        )

        var currentY = 76f

        val cardHeight = 128f
        canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + cardHeight, 6f, 6f, bgPaint)
        canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + cardHeight, 6f, 6f, borderPaint)

        val photoBoxSize = 106f
        val photoLeft = MARGIN + 10f
        val photoTop = currentY + 11f
        val photoFile = bowl.photoPaths.firstOrNull()?.let { File(it) }
        if (photoFile != null && photoFile.exists()) {
            val bitmap = BitmapFactory.decodeFile(photoFile.absolutePath)
            if (bitmap != null) {
                val destRect = RectF(photoLeft, photoTop, photoLeft + photoBoxSize, photoTop + photoBoxSize)
                canvas.drawBitmap(bitmap, null, destRect, null)
                bitmap.recycle()
            }
        } else {
            canvas.drawRect(photoLeft, photoTop, photoLeft + photoBoxSize, photoTop + photoBoxSize, borderPaint)
            canvas.drawText(bowl.bowlTypology.label, photoLeft + 24f, photoTop + 50f, boldBodyPaint)
            canvas.drawText("(${bowl.ageCategory.label})", photoLeft + 30f, photoTop + 64f, bodyPaint)
        }

        val infoX = photoLeft + photoBoxSize + 16f
        var infoY = currentY + 18f
        canvas.drawText("SCHEDA TECNICA E ORGANOLOGICA", infoX, infoY, subHeaderPaint)
        infoY += 15f
        canvas.drawText(
            "Denominazione: ${bowl.name}  [${bowl.bowlTypology.label} • ${bowl.ageCategory.label}]",
            infoX, infoY, boldBodyPaint
        )
        infoY += 14f
        canvas.drawText("Origine / Epoca: ${bowl.originRegion} (${bowl.estimatedEra})", infoX, infoY, bodyPaint)
        infoY += 14f
        canvas.drawText("Lega: ${bowl.alloyType.label}", infoX, infoY, bodyPaint)
        infoY += 14f
        canvas.drawText("Lavorazione: ${bowl.craftsmanshipType.label}", infoX, infoY, bodyPaint)
        infoY += 14f
        canvas.drawText(
            "Dimensioni: Ø ${String.format("%.1f", bowl.diameterMm)} mm | H ${String.format("%.1f", bowl.heightMm)} mm | Bordo ${String.format("%.1f", bowl.rimThicknessMm)} mm | Peso ${String.format("%.0f", bowl.weightGrams)} g",
            infoX, infoY, bodyPaint
        )
        infoY += 14f
        canvas.drawText(
            "Destinazione: ${bowl.usageCategory.label}  |  Valutazione: € ${String.format("%.2f", bowl.estimatedValueEur)}",
            infoX, infoY, boldBodyPaint
        )

        currentY += cardHeight + 12f

        val ac = bowl.percussionAnalysis ?: bowl.rimmingAnalysis
        if (ac != null) {
            canvas.drawText(
                "ANALISI ACUSTICA STRUMENTALE (${ac.detectedExcitationMode.label} — Diapason ${ac.preferredReference.label})",
                MARGIN, currentY, subHeaderPaint
            )
            currentY += 7f

            val metricsHeight = 96f
            canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + metricsHeight, 6f, 6f, bgPaint)
            canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + metricsHeight, 6f, 6f, borderPaint)

            val col1 = MARGIN + 10f
            val col2 = PAGE_WIDTH / 2f + 6f
            var mY = currentY + 15f

            val f2Part = if (ac.secondaryHz > 0.0) " | 2ª: ${String.format("%.1f", ac.secondaryHz)} Hz" else ""
            canvas.drawText(
                "Base F0: ${String.format("%.2f", ac.fundamentalHz)} Hz$f2Part",
                col1, mY, boldBodyPaint
            )
            canvas.drawText(
                "Sustain ISO T20 / RT60: ${String.format("%.1f", ac.sustainT20Sec)} s / ${String.format("%.1f", ac.sustainRt60Sec)} s",
                col2, mY, boldBodyPaint
            )
            mY += 14f

            canvas.drawText(
                "Intonazione 432 Hz: ${ac.noteName432} (${String.format("%+.1f", ac.centsDeviation432)} cents)",
                col1, mY, bodyPaint
            )
            canvas.drawText(
                "Intonazione 440 Hz: ${ac.noteName440} (${String.format("%+.1f", ac.centsDeviation440)} cents)",
                col2, mY, bodyPaint
            )
            mY += 14f

            canvas.drawText(
                "Wha-Wha: ${String.format("%.2f", ac.beatFrequencyHz)} Hz (Prof. ${String.format("%.0f", ac.beatModulationDepthPercent)}%)",
                col1, mY, bodyPaint
            )
            canvas.drawText(
                "Schroeder EDT: ${String.format("%.1f", ac.schroederEdtSec)} s | Sustain Sel.: ${String.format("%.2f", ac.selectiveSustainRatio)}x",
                col2, mY, bodyPaint
            )
            mY += 14f

            canvas.drawText(
                "Stabilità: ±${String.format("%.1f", ac.fundamentalStabilityCents)}c | Profondità: ${ac.soundDepthIndex.toInt()}/100",
                col1, mY, bodyPaint
            )
            canvas.drawText(
                "Consonanza Modale: ${ac.modalConsonanceIndex.toInt()}/100 | HNR: ${String.format("%.1f", ac.harmonicToNoiseRatioDb)} dB",
                col2, mY, bodyPaint
            )
            mY += 14f

            canvas.drawText(
                "Bande: Sub ${String.format("%.0f", ac.bandBalance.subWarmthPercent)}% | Corpo ${String.format("%.0f", ac.bandBalance.bodyMidPercent)}% | Acuti ${String.format("%.0f", ac.bandBalance.shimmerHighPercent)}%",
                col1, mY, bodyPaint
            )
            canvas.drawText(
                "Profilo: ${ac.acousticMorphologyProfile.take(36)}",
                col2, mY, boldBodyPaint
            )

            currentY += metricsHeight + 12f

            canvas.drawText("SPETTRO ARMONICO FFT (35 Hz – 6500 Hz)", MARGIN, currentY, subHeaderPaint)
            currentY += 6f

            val graphHeight = 76f
            val graphWidth = PAGE_WIDTH - 2 * MARGIN
            canvas.drawRect(MARGIN, currentY, MARGIN + graphWidth, currentY + graphHeight, bgPaint)
            canvas.drawRect(MARGIN, currentY, MARGIN + graphWidth, currentY + graphHeight, borderPaint)

            val specPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = primaryColor
                style = Paint.Style.STROKE
                strokeWidth = 1.6f
            }
            val fillSpecPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(45, 184, 134, 11)
                style = Paint.Style.FILL
            }

            val pts = ac.spectrumDisplayPoints
            if (pts.size > 1) {
                val path = Path()
                val fillPath = Path()
                val bottomY = currentY + graphHeight - 4f
                fillPath.moveTo(MARGIN, bottomY)

                for (i in pts.indices) {
                    val x = MARGIN + (graphWidth * i / (pts.size - 1))
                    val y = bottomY - (pts[i] * (graphHeight - 12f))
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
                fillPath.lineTo(MARGIN + graphWidth, bottomY)
                fillPath.close()

                canvas.drawPath(fillPath, fillSpecPaint)
                canvas.drawPath(path, specPaint)
            }

            currentY += graphHeight + 12f

            canvas.drawText("SCOMPOSIZIONE MODALE E BATTIMENTI DELLE PARZIALI", MARGIN, currentY, subHeaderPaint)
            currentY += 7f

            val headers = listOf("#", "Modo", "Freq (Hz)", "Rapp.", "Amp.", "Nota 432", "Nota 440", "Batt.", "RT60")
            val colOffsets = floatArrayOf(0f, 22f, 110f, 168f, 208f, 256f, 332f, 408f, 462f)

            canvas.drawRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + 16f, headerPaint)
            val tableHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; textSize = 7.8f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            for (c in headers.indices) {
                canvas.drawText(headers[c], MARGIN + 4f + colOffsets[c], currentY + 11.5f, tableHeaderPaint)
            }
            currentY += 16f

            val rowBodyPaint = Paint(bodyPaint).apply { textSize = 7.8f }
            for (p in ac.partials.take(8)) {
                canvas.drawRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + 14.5f, borderPaint)
                val shortMode = p.modalLabel.substringBefore(" (").take(15)
                val beatCell = if (p.beatFrequencyHz != null && (p.beatDepthPercent ?: 0.0) >= 6.0) {
                    "${String.format("%.1f", p.beatFrequencyHz)}Hz"
                } else "-"

                val vals = listOf(
                    "P${p.index}",
                    shortMode,
                    String.format("%.2f", p.frequencyHz),
                    "${String.format("%.2f", p.ratioToFundamental)}x",
                    "${String.format("%+.1f", p.relativeDb)}dB",
                    "${p.noteName432}(${String.format("%+.0f", p.centsDeviation432)}c)",
                    "${p.noteName440}(${String.format("%+.0f", p.centsDeviation440)}c)",
                    beatCell,
                    p.decayRt60Sec?.let { "${String.format("%.1f", it)}s" } ?: "-"
                )
                for (c in vals.indices) {
                    canvas.drawText(vals[c], MARGIN + 4f + colOffsets[c], currentY + 10.5f, rowBodyPaint)
                }
                currentY += 14.5f
            }
            currentY += 10f
        }

        val qBoxHeight = 102f
        canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + qBoxHeight, 6f, 6f, bgPaint)
        canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + qBoxHeight, 6f, 6f, borderPaint)

        val scoreBadgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primaryColor; style = Paint.Style.FILL }
        canvas.drawRoundRect(MARGIN + 10f, currentY + 10f, MARGIN + 92f, currentY + 58f, 6f, 6f, scoreBadgePaint)

        val bigScorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 19f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("${bowl.totalQualityScore}/100", MARGIN + 16f, currentY + 36f, bigScorePaint)
        val subScoreBadge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.LTGRAY; textSize = 7.5f }
        canvas.drawText("QUALITY INDEX", MARGIN + 18f, currentY + 49f, subScoreBadge)

        val diagX = MARGIN + 104f
        canvas.drawText("GIUDIZIO: ${bowl.qualityReport.qualityTier.uppercase()}", diagX, currentY + 20f, subHeaderPaint)
        canvas.drawText(
            "Acustica: ${bowl.qualityReport.acousticSubScore}/100  |  Artigianato: ${bowl.qualityReport.craftsmanshipSubScore}/100  |  Stabilità: ${bowl.qualityReport.pitchStabilityScore}%",
            diagX, currentY + 33f, boldBodyPaint
        )

        val textPaint = TextPaint(bodyPaint).apply { textSize = 8.3f }
        val availableTextWidth = (PAGE_WIDTH - MARGIN - diagX - 10f).toInt()
        val staticLayout = StaticLayout.Builder.obtain(
            bowl.qualityReport.fullDiagnosisItalian,
            0,
            bowl.qualityReport.fullDiagnosisItalian.length,
            textPaint,
            availableTextWidth
        ).setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(5).build()

        canvas.save()
        canvas.translate(diagX, currentY + 40f)
        staticLayout.draw(canvas)
        canvas.restore()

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
        canvas.drawText("CERTIFICATO DI PROGETTAZIONE SET ARMONICO (${setDesign.targetCount} CAMPANE)", MARGIN, 28f, titleTextPaint)

        val dateStr = SimpleDateFormat("dd/MM/yyyy", Locale.ITALY).format(Date())
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.LTGRAY; textSize = 8.5f }
        canvas.drawText(
            "Accordatura: ${setDesign.tuningPreference}   |   Indice Armonia Set: ${setDesign.overallSetHarmonyScore}/100   |   Data: $dateStr",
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
        canvas.drawText("${setDesign.overallSetHarmonyScore}/100", MARGIN + 16f, currentY + 38f, bigScorePaint)
        val badgeLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.LTGRAY; textSize = 7f }
        canvas.drawText("SET HARMONY", MARGIN + 20f, currentY + 52f, badgeLabel)

        val textX = MARGIN + 104f
        canvas.drawText(
            "Escursione: ${String.format("%.1f", setDesign.frequencySpanHz.first)} Hz – ${String.format("%.1f", setDesign.frequencySpanHz.second)} Hz   |   Consonanza Media: ${String.format("%.1f", setDesign.averagePairConsonance)}/100",
            textX, currentY + 20f, boldBodyPaint
        )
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
            val labelBowl = "${b.name.take(12)} (${b.bowlTypology.label.take(7)})"
            val vals = listOf(
                "${idx + 1}",
                b.catalogCode,
                labelBowl,
                "${b.diameterMm.toInt()}",
                ac?.let { String.format("%.2f", it.fundamentalHz) } ?: "-",
                ac?.let { "${it.noteName432}(${String.format("%+.0f", it.centsDeviation432)}c)" } ?: "-",
                ac?.let { "${it.noteName440}(${String.format("%+.0f", it.centsDeviation440)}c)" } ?: "-",
                ac?.let { "${String.format("%.1f", it.sustainRt60Sec)}s" } ?: "-",
                ac?.let { "${String.format("%.1f", it.beatFrequencyHz)}Hz" } ?: "-",
                "${b.totalQualityScore}"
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
                val colTitle = "#${j + 1} (${matrix.frequenciesHz[j].toInt()})"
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
                    "#${i + 1} ${matrix.bowlNames[i].take(9)}",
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
                    val label = if (i == j) "—" else "$score"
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
