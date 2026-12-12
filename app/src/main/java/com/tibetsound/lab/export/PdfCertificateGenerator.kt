package com.tibetsound.lab.export

import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.tibetsound.lab.data.local.SingingBowlEntity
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

        val primaryColor = Color.rgb(34, 49, 63)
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
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(45, 45, 45)
            textSize = 9.5f
        }
        val boldBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(25, 25, 25)
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 66f, headerPaint)
        canvas.drawRect(0f, 66f, PAGE_WIDTH.toFloat(), 69f, goldPaint)
        canvas.drawText(headerTitle, MARGIN, 30f, titleTextPaint)

        val dateStr = SimpleDateFormat("dd/MM/yyyy", Locale.ITALY).format(Date())
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.LTGRAY; textSize = 9f }
        canvas.drawText("Codice Catalogo: ${bowl.catalogCode}   |   Data Emissione: $dateStr", MARGIN, 50f, metaPaint)

        var currentY = 86f

        val cardHeight = 135f
        canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + cardHeight, 6f, 6f, bgPaint)
        canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + cardHeight, 6f, 6f, borderPaint)

        val photoBoxSize = 115f
        val photoLeft = MARGIN + 10f
        val photoTop = currentY + 10f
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
            canvas.drawText("Nessuna foto", photoLeft + 24f, photoTop + 60f, bodyPaint)
        }

        val infoX = photoLeft + photoBoxSize + 18f
        var infoY = currentY + 20f
        canvas.drawText("SCHEDA TECNICA E ORGANOLOGICA", infoX, infoY, subHeaderPaint)
        infoY += 18f
        canvas.drawText("Denominazione: ${bowl.name}", infoX, infoY, boldBodyPaint)
        infoY += 15f
        canvas.drawText("Origine / Epoca: ${bowl.originRegion} (${bowl.estimatedEra})", infoX, infoY, bodyPaint)
        infoY += 15f
        canvas.drawText("Lega: ${bowl.alloyType.label}", infoX, infoY, bodyPaint)
        infoY += 15f
        canvas.drawText("Lavorazione: ${bowl.craftsmanshipType.label}", infoX, infoY, bodyPaint)
        infoY += 15f
        canvas.drawText(
            "Dimensioni: Ø ${String.format("%.1f", bowl.diameterMm)} mm  |  H ${String.format("%.1f", bowl.heightMm)} mm  |  Peso ${String.format("%.0f", bowl.weightGrams)} g",
            infoX, infoY, bodyPaint
        )
        infoY += 15f
        canvas.drawText(
            "Categoria: ${bowl.usageCategory.label}  |  Valutazione: € ${String.format("%.2f", bowl.estimatedValueEur)}",
            infoX, infoY, boldBodyPaint
        )

        currentY += cardHeight + 16f

        val ac = bowl.percussionAnalysis ?: bowl.rimmingAnalysis
        if (ac != null) {
            canvas.drawText("ANALISI ACUSTICA E INTONAZIONE (440 Hz vs. 432 Hz)", MARGIN, currentY, subHeaderPaint)
            currentY += 10f

            val metricsHeight = 76f
            canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + metricsHeight, 6f, 6f, bgPaint)
            canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + metricsHeight, 6f, 6f, borderPaint)

            val col1 = MARGIN + 12f
            val col2 = PAGE_WIDTH / 2f + 8f
            var mY = currentY + 18f

            canvas.drawText("Frequenza Fondamentale: ${String.format("%.2f", ac.fundamentalHz)} Hz", col1, mY, boldBodyPaint)
            canvas.drawText("Sustain (RT60): ${String.format("%.1f", ac.sustainRt60Sec)} s (T20: ${String.format("%.1f", ac.sustainT20Sec)} s)", col2, mY, boldBodyPaint)
            mY += 16f

            canvas.drawText(
                "Intonazione 440 Hz: ${ac.noteName440} (${String.format("%+.1f", ac.centsDeviation440)} cents)",
                col1, mY, bodyPaint
            )
            canvas.drawText(
                "Intonazione 432 Hz: ${ac.noteName432} (${String.format("%+.1f", ac.centsDeviation432)} cents)",
                col2, mY, bodyPaint
            )
            mY += 16f

            canvas.drawText(
                "Battimenti: ${String.format("%.2f", ac.beatFrequencyHz)} Hz (Prof. ${String.format("%.0f", ac.beatModulationDepthPercent)}%)",
                col1, mY, bodyPaint
            )
            canvas.drawText(
                "HNR: ${String.format("%.1f", ac.harmonicToNoiseRatioDb)} dB  |  Modo: ${ac.detectedExcitationMode.name}",
                col2, mY, bodyPaint
            )

            currentY += metricsHeight + 16f

            canvas.drawText("SPETTRO ARMONICO FFT (SCALA LOGARITMICA 60 Hz - 6000 Hz)", MARGIN, currentY, subHeaderPaint)
            currentY += 8f

            val graphHeight = 95f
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
                    val y = bottomY - (pts[i] * (graphHeight - 14f))
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
                fillPath.lineTo(MARGIN + graphWidth, bottomY)
                fillPath.close()

                canvas.drawPath(fillPath, fillSpecPaint)
                canvas.drawPath(path, specPaint)
            }

            currentY += graphHeight + 16f

            canvas.drawText("SCOMPOSIZIONE SPETTRALE DELLE PARZIALI", MARGIN, currentY, subHeaderPaint)
            currentY += 10f

            val headers = listOf("#", "Freq (Hz)", "Rapporto", "Amp. Rel.", "Nota 440", "Nota 432", "RT60 (s)")
            val colOffsets = floatArrayOf(0f, 32f, 105f, 175f, 250f, 345f, 440f)

            canvas.drawRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + 18f, headerPaint)
            val tableHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; textSize = 8.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            for (c in headers.indices) {
                canvas.drawText(headers[c], MARGIN + 6f + colOffsets[c], currentY + 13f, tableHeaderPaint)
            }
            currentY += 18f

            for (p in ac.partials.take(6)) {
                canvas.drawRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + 16f, borderPaint)
                val vals = listOf(
                    "P${p.index}",
                    String.format("%.2f", p.frequencyHz),
                    "${String.format("%.2f", p.ratioToFundamental)}x",
                    "${String.format("%+.1f", p.relativeDb)} dB",
                    "${p.noteName440} (${String.format("%+.0f", p.centsDeviation440)}c)",
                    "${p.noteName432} (${String.format("%+.0f", p.centsDeviation432)}c)",
                    p.decayRt60Sec?.let { String.format("%.1f", it) } ?: "-"
                )
                for (c in vals.indices) {
                    canvas.drawText(vals[c], MARGIN + 6f + colOffsets[c], currentY + 12f, bodyPaint)
                }
                currentY += 16f
            }
            currentY += 14f
        }

        val qBoxHeight = 115f
        canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + qBoxHeight, 6f, 6f, bgPaint)
        canvas.drawRoundRect(MARGIN, currentY, PAGE_WIDTH - MARGIN, currentY + qBoxHeight, 6f, 6f, borderPaint)

        val scoreBadgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = primaryColor; style = Paint.Style.FILL }
        canvas.drawRoundRect(MARGIN + 10f, currentY + 10f, MARGIN + 95f, currentY + 62f, 6f, 6f, scoreBadgePaint)

        val bigScorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 20f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("${bowl.totalQualityScore}/100", MARGIN + 18f, currentY + 38f, bigScorePaint)
        val subScoreBadge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.LTGRAY; textSize = 7.5f }
        canvas.drawText("QUALITY INDEX", MARGIN + 20f, currentY + 52f, subScoreBadge)

        val diagX = MARGIN + 108f
        canvas.drawText("GIUDIZIO: ${bowl.qualityReport.qualityTier.uppercase()}", diagX, currentY + 22f, subHeaderPaint)
        canvas.drawText(
            "Sub-score Acustico: ${bowl.qualityReport.acousticSubScore}/100 (70%)   |   Sub-score Artigianale: ${bowl.qualityReport.craftsmanshipSubScore}/100 (30%)",
            diagX, currentY + 36f, boldBodyPaint
        )

        val textPaint = TextPaint(bodyPaint)
        val availableTextWidth = (PAGE_WIDTH - MARGIN - diagX - 10f).toInt()
        val staticLayout = StaticLayout.Builder.obtain(
            bowl.qualityReport.fullDiagnosisItalian,
            0,
            bowl.qualityReport.fullDiagnosisItalian.length,
            textPaint,
            availableTextWidth
        ).setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(5).build()

        canvas.save()
        canvas.translate(diagX, currentY + 44f)
        staticLayout.draw(canvas)
        canvas.restore()

        val footerY = PAGE_HEIGHT - 48f
        canvas.drawLine(MARGIN, footerY, PAGE_WIDTH - MARGIN, footerY, borderPaint)
        canvas.drawText("TibetSound Lab — Analisi Strumentale Offline", MARGIN, footerY + 16f, bodyPaint)
        canvas.drawText("Timbro e Firma del Perito / Laboratorio: ___________________________", PAGE_WIDTH - MARGIN - 275f, footerY + 16f, bodyPaint)

        pdfDocument.finishPage(page)
        FileOutputStream(outputPdfFile).use { out ->
            pdfDocument.writeTo(out)
        }
        pdfDocument.close()
        return outputPdfFile
    }
}
