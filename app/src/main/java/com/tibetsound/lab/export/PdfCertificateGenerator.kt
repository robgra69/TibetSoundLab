package com.tibetsound.lab.export

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Matrix
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.media.ExifInterface
import com.tibetsound.lab.data.local.SingingBowlEntity
import com.tibetsound.lab.domain.scoring.EvaluationStrictness
import com.tibetsound.lab.domain.scoring.QualityScorer
import com.tibetsound.lab.domain.comparator.HarmonicSetDesignResult
import com.tibetsound.lab.dsp.AcousticAnalysisResult
import com.tibetsound.lab.dsp.AudioAnalyzerEngine
import com.tibetsound.lab.dsp.TuningReference
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

enum class CertificateTemplate(val label: String) {
    TECHNICAL_CLASSIC("Tecnico Classico"),
    PARCHMENT_ARCHIVAL("Pergamena Archivio")
}

object PdfCertificateGenerator {

    private val ColorObsidian = Color.rgb(20, 27, 34)
    private val ColorTealHeader = Color.rgb(15, 76, 92)
    private val ColorGold = Color.rgb(184, 134, 11)
    private val ColorWarmAmber = Color.rgb(245, 158, 11)
    private val ColorTeal = Color.rgb(14, 116, 144)
    private val ColorLightGoldBg = Color.rgb(252, 248, 236)
    private val ColorSoftTealBg = Color.rgb(224, 242, 254)
    private val ColorZebraRow = Color.rgb(244, 247, 250)
    private val ColorBorder = Color.rgb(203, 213, 225)
    private val ColorTextDark = Color.rgb(24, 32, 42)
    private val ColorTextMuted = Color.rgb(90, 102, 116)

    private fun fmt1(v: Double): String = String.format(Locale.US, "%.1f", v)
    private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)
    private fun fmt0(v: Double): String = String.format(Locale.US, "%.0f", v)

    /**
     * Genera il certificato acustico e organologico nel modello selezionato
     * ([CertificateTemplate.TECHNICAL_CLASSIC] oppure [CertificateTemplate.PARCHMENT_ARCHIVAL]).
     */
    fun generateCertificate(
        bowl: SingingBowlEntity,
        outputPdfFile: File,
        template: CertificateTemplate = CertificateTemplate.TECHNICAL_CLASSIC,
        includePhoto: Boolean = true
    ): File {
        return when (template) {
            CertificateTemplate.TECHNICAL_CLASSIC -> generateTechnicalClassicCertificate(bowl, outputPdfFile, includePhoto)
            CertificateTemplate.PARCHMENT_ARCHIVAL -> generateParchmentArchivalCertificate(bowl, outputPdfFile, includePhoto)
        }
    }


    // ------------------------------------------------------------------
    // DOCUMENTAZIONE FOTOGRAFICA (pagina aggiuntiva dei certificati)
    // ------------------------------------------------------------------

    /** Decodifica una foto ridimensionata (max [maxDim] px) applicando la rotazione EXIF. */
    private fun decodePhotoForPdf(path: String, maxDim: Int = 1200): Bitmap? {
        return try {
            val file = File(path)
            if (!file.exists() || file.length() == 0L) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxDim || bounds.outHeight / (sample * 2) >= maxDim) {
                sample *= 2
            }
            val decoded = BitmapFactory.decodeFile(
                path,
                BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: return null
            val rotation = try {
                when (ExifInterface(path).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } catch (_: Exception) {
                0f
            }
            if (rotation == 0f) {
                decoded
            } else {
                val rotated = Bitmap.createBitmap(
                    decoded, 0, 0, decoded.width, decoded.height,
                    Matrix().apply { postRotate(rotation) }, true
                )
                if (rotated !== decoded) decoded.recycle()
                rotated
            }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Aggiunge al documento una pagina con le foto della campana (se presenti e leggibili).
     * Restituisce true se la pagina e' stata aggiunta.
     */
    private fun appendPhotoPage(
        pdfDocument: PdfDocument,
        bowl: SingingBowlEntity,
        pageNumber: Int,
        pageWidth: Int,
        pageHeight: Int,
        parchmentStyle: Boolean
    ): Boolean {
        val bitmaps = bowl.photoPaths
            .distinct()
            .mapNotNull { decodePhotoForPdf(it) }
            .take(6)
        if (bitmaps.isEmpty()) return false

        val page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        val canvas = page.canvas
        val margin = 28f

        val bgColor = if (parchmentStyle) Color.rgb(250, 246, 236) else Color.WHITE
        val headerColor = if (parchmentStyle) Color.rgb(122, 92, 34) else ColorObsidian
        val lineColor = if (parchmentStyle) Color.rgb(184, 146, 68) else ColorGold
        val frameColor = if (parchmentStyle) Color.rgb(184, 146, 68) else ColorBorder

        canvas.drawRect(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat(), Paint().apply { color = bgColor })
        canvas.drawRect(0f, 0f, pageWidth.toFloat(), 46f, Paint().apply { color = headerColor })
        canvas.drawRect(0f, 46f, pageWidth.toFloat(), 48.5f, Paint().apply { color = lineColor })

        val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(226, 232, 240)
            textSize = 8.2f
        }
        canvas.drawText("DOCUMENTAZIONE FOTOGRAFICA", margin, 20f, pTitle)
        canvas.drawText(bowl.name + "  •  " + bowl.catalogCode, margin, 36f, pSub)

        val n = bitmaps.size
        val cols = if (n == 1) 1 else 2
        val rows = (n + cols - 1) / cols
        val top = 66f
        val bottom = pageHeight - 44f
        val gap = 14f
        val captionH = 14f
        val cellW = (pageWidth - margin * 2f - gap * (cols - 1)) / cols
        val cellH = (bottom - top - gap * (rows - 1)) / rows

        val pFrame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = frameColor
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        }
        val pCaption = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 7.2f
        }
        val pBitmap = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        bitmaps.forEachIndexed { i, bmp ->
            val col = i % cols
            val row = i / cols
            val x = margin + col * (cellW + gap)
            val y = top + row * (cellH + gap)
            val imgAreaH = cellH - captionH
            val scale = minOf(cellW / bmp.width, imgAreaH / bmp.height)
            val w = bmp.width * scale
            val h = bmp.height * scale
            val left = x + (cellW - w) / 2f
            val topImg = y + (imgAreaH - h) / 2f
            canvas.drawBitmap(bmp, null, RectF(left, topImg, left + w, topImg + h), pBitmap)
            canvas.drawRect(left, topImg, left + w, topImg + h, pFrame)
            canvas.drawText("Foto " + (i + 1) + " di " + n, x, y + cellH - 3f, pCaption)
        }

        val pFoot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 7f
        }
        canvas.drawText(
            "TibetSound Lab — Scheda " + bowl.catalogCode + " — Pagina " + pageNumber,
            margin,
            pageHeight - 22f,
            pFoot
        )
        pdfDocument.finishPage(page)
        return true
    }


    /** Prima foto leggibile della campana, oppure null. */
    private fun loadFirstPhotoBitmap(bowl: SingingBowlEntity): Bitmap? {
        for (path in bowl.photoPaths.distinct()) {
            val bmp = decodePhotoForPdf(path, 1400)
            if (bmp != null) return bmp
        }
        return null
    }

    /** Disegna la foto ritagliata al centro dentro [target] (miniatura). */
    private fun drawBitmapCenterCrop(canvas: Canvas, bmp: Bitmap, target: RectF) {
        val scale = maxOf(target.width() / bmp.width, target.height() / bmp.height)
        val srcW = target.width() / scale
        val srcH = target.height() / scale
        val srcLeft = (bmp.width - srcW) / 2f
        val srcTop = (bmp.height - srcH) / 2f
        val src = android.graphics.Rect(
            srcLeft.toInt(), srcTop.toInt(),
            (srcLeft + srcW).toInt().coerceAtMost(bmp.width),
            (srcTop + srcH).toInt().coerceAtMost(bmp.height)
        )
        canvas.drawBitmap(bmp, src, target, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    }

    /** Righe sintetiche di didascalia che descrivono l'esemplare analizzato. */
    private fun buildPhotoCaptionLines(bowl: SingingBowlEntity, f0Label: String, tierLabel: String): List<String> {
        val lines = mutableListOf<String>()
        lines.add(bowl.bowlTypology.label + " " + bowl.ageCategory.label + " · Lega: " + bowl.alloyType.label + " · " + bowl.craftsmanshipType.label)
        lines.add(
            "Ø " + fmt1(bowl.diameterMm) + " mm · H " + fmt1(bowl.heightMm) + " mm · Bordo " +
                fmt1(bowl.rimThicknessMm) + " mm · Peso " + fmt0(bowl.weightGrams) + " g"
        )
        lines.add("Origine: " + bowl.originRegion)
        lines.add("Fondamentale F0: " + f0Label)
        lines.add("Quality Index: " + bowl.totalQualityScore + "/100 — " + tierLabel)
        val diag = bowl.qualityReport?.fullDiagnosisItalian?.trim().orEmpty()
        if (diag.isNotBlank()) {
            val firstSentence = diag.split(". ").firstOrNull()?.trim().orEmpty()
            val short = if (firstSentence.length > 170) firstSentence.take(167).trimEnd() + "…" else firstSentence
            if (short.isNotBlank()) lines.add("Sintesi: " + short)
        }
        return lines
    }

    /**
     * Riquadro tecnico con foto (altezza max 5 cm = 141,7 pt) e didascalia dell'esemplare.
     * Restituisce false se lo spazio disponibile e' insufficiente (nulla viene disegnato).
     */
    private fun drawPhotoTechnicalBox(
        canvas: Canvas,
        bitmap: Bitmap,
        left: Float,
        top: Float,
        width: Float,
        maxBottom: Float,
        sectionTitle: String,
        captionTitle: String,
        captionLines: List<String>,
        titleColor: Int,
        accentColor: Int,
        boxBgColor: Int,
        borderColor: Int,
        textColor: Int,
        mutedColor: Int
    ): Boolean {
        val maxBoxH = 141.7f
        val titleH = 14f
        val boxTop = top + titleH
        val availH = maxBottom - boxTop
        val boxHLimit = minOf(maxBoxH, availH)
        if (boxHLimit < 80f) return false

        val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = titleColor
            textSize = 8.4f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(sectionTitle, left, top + 7f, pTitle)
        canvas.drawLine(left, top + 10f, left + width, top + 10f, Paint().apply {
            color = accentColor
            strokeWidth = 1.6f
        })

        val pad = 4f
        val maxPhotoH = boxHLimit - pad * 2f
        val maxPhotoW = width * 0.46f
        val scale = minOf(maxPhotoW / bitmap.width, maxPhotoH / bitmap.height)
        val photoW = bitmap.width * scale
        val photoH = bitmap.height * scale
        val boxH = maxOf(photoH + pad * 2f, 84f).coerceAtMost(boxHLimit)

        val pBg = Paint().apply { color = boxBgColor }
        val pBorder = Paint().apply {
            color = borderColor
            strokeWidth = 0.7f
            style = Paint.Style.STROKE
        }
        canvas.drawRect(left, boxTop, left + width, boxTop + boxH, pBg)
        canvas.drawRect(left, boxTop, left + width, boxTop + boxH, pBorder)

        val photoLeft = left + pad
        val photoTop = boxTop + (boxH - photoH) / 2f
        canvas.drawBitmap(
            bitmap,
            null,
            RectF(photoLeft, photoTop, photoLeft + photoW, photoTop + photoH),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        )
        canvas.drawRect(photoLeft, photoTop, photoLeft + photoW, photoTop + photoH, pBorder)

        val capX = photoLeft + photoW + 10f
        val capW = (left + width - 6f) - capX
        val pCapTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textSize = 8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pCapText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textSize = 7.2f
        }
        val pCapMuted = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedColor
            textSize = 6.6f
        }
        var ty = boxTop + 12f
        canvas.drawText(truncate("Fig. 1 — " + captionTitle, capW, pCapTitle), capX, ty, pCapTitle)
        ty += 4f
        canvas.drawLine(capX, ty, capX + capW, ty, pBorder)
        ty += 9f
        val lineH = 9.3f
        val bottomLimit = boxTop + boxH - 10f
        loop@ for (raw in captionLines) {
            for (ln in wrapText(raw, capW, pCapText)) {
                if (ty > bottomLimit) break@loop
                canvas.drawText(ln, capX, ty, pCapText)
                ty += lineH
            }
        }
        canvas.drawText("Esemplare analizzato — foto allegata alla scheda di archivio", capX, boxTop + boxH - 4f, pCapMuted)
        return true
    }

    /**
     * 1A. CERTIFICATO DI ANALISI ACUSTICA E ORGANOLOGICA — MODELLO TECNICO CLASSICO
     * (1 Pagina A4 Verticale: 595 x 842 pt)
     */
    private fun generateTechnicalClassicCertificate(
        bowl: SingingBowlEntity,
        outputPdfFile: File,
        includePhoto: Boolean = true
    ): File {
        val photoBmp: Bitmap? = if (includePhoto) loadFirstPhotoBitmap(bowl) else null
        val pageWidth = 595
        val pageHeight = 842
        val margin = 22f
        val contentWidth = pageWidth - (margin * 2f)

        val pdfDocument = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = pdfDocument.startPage(pageInfo)
        val canvas = page.canvas

        val paintHeaderBg = Paint().apply { color = ColorObsidian }
        val paintTealBanner = Paint().apply { color = ColorTealHeader }
        val paintGoldLine = Paint().apply { color = ColorGold; strokeWidth = 1.6f }
        val paintZebra = Paint().apply { color = ColorZebraRow }
        val paintGoldBg = Paint().apply { color = ColorLightGoldBg }
        val paintBorder = Paint().apply {
            color = ColorBorder
            strokeWidth = 0.7f
            style = Paint.Style.STROKE
        }

        val paintTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 12.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val paintMetaBar = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark
            textSize = 7.4f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val paintSecTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorObsidian
            textSize = 8.4f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val paintLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 6.9f
        }
        val paintValue = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark
            textSize = 7.1f
        }
        val paintValueBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark
            textSize = 7.1f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val paintTblHead = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark
            textSize = 6.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val paintTblCell = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark
            textSize = 6.4f
        }
        val paintFooter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 7.0f
        }

        val dateStr = SimpleDateFormat("dd/MM/yyyy", Locale.ITALY).format(Date())
        val perc = bowl.percussionAnalysis
        val rim = bowl.rimmingAnalysis
        val primaryAc = perc ?: rim
        val refLabel = if (primaryAc?.preferredReference == TuningReference.HZ_440) "440 Hz" else "432 Hz"

        // --- 1. BANNER PRINCIPALE ---
        val bannerH = 26f
        canvas.drawRect(margin, margin, pageWidth - margin, margin + bannerH, paintHeaderBg)
        canvas.drawText(
            "TIBETSOUND LAB - CERTIFICATO DI ANALISI ACUSTICA E ORGANOLOGICA",
            margin + 10f,
            margin + 17f,
            paintTitle
        )
        var curY = margin + bannerH

        // Barra metadata sottostante
        val metaH = 15f
        canvas.drawRect(margin, curY, pageWidth - margin, curY + metaH, paintZebra)
        canvas.drawLine(margin, curY + metaH, pageWidth - margin, curY + metaH, paintBorder)
        val metaText = "Codice: ${bowl.catalogCode}  |  Tipologia: ${bowl.bowlTypology.label} (${bowl.ageCategory.label})  |  Data: $dateStr  |  Diapason: $refLabel (432 Hz / 440 Hz)"
        canvas.drawText(truncate(metaText, contentWidth - 12f, paintMetaBar), margin + 8f, curY + 10.2f, paintMetaBar)
        curY += metaH + 7f

        // --- 2. SCHEDA TECNICA E ORGANOLOGICA ---
        canvas.drawText("SCHEDA TECNICA E ORGANOLOGICA", margin, curY + 7f, paintSecTitle)
        curY += 10f
        canvas.drawLine(margin, curY, pageWidth - margin, curY, paintGoldLine)
        curY += 4f

        val bioH = 56f
        canvas.drawRect(margin, curY, pageWidth - margin, curY + bioH, paintZebra)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + bioH, paintBorder)

        val imgRect = RectF(margin + 5f, curY + 4f, margin + 53f, curY + bioH - 4f)
        canvas.drawRect(imgRect, Paint().apply { color = Color.rgb(226, 232, 240) })
        val phPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 6.2f
            textAlign = Paint.Align.CENTER
        }
        if (photoBmp != null) {
            drawBitmapCenterCrop(canvas, photoBmp, imgRect)
        } else {
            canvas.drawText("FOTO", imgRect.centerX(), imgRect.centerY() - 1f, phPaint)
            canvas.drawText("CAMPANA", imgRect.centerX(), imgRect.centerY() + 7f, phPaint)
        }
        canvas.drawRect(imgRect, paintBorder)

        val infoX = margin + 60f
        val infoMaxW = (pageWidth - margin - 8f) - infoX
        canvas.drawText(
            truncate("Denominazione: ${bowl.name} [${bowl.bowlTypology.label} ${bowl.ageCategory.label}]", infoMaxW, paintValueBold),
            infoX,
            curY + 11f,
            paintValueBold
        )
        canvas.drawText(
            truncate("Origine / Epoca: ${bowl.originRegion} (${bowl.ageCategory.label})  |  Lega: ${bowl.alloyType.label}", infoMaxW, paintValue),
            infoX,
            curY + 21f,
            paintValue
        )
        canvas.drawText(
            truncate("Lavorazione: ${bowl.craftsmanshipType.label}", infoMaxW, paintValue),
            infoX,
            curY + 31f,
            paintValue
        )
        canvas.drawText(
            truncate("Dimensioni: Ø ${fmt1(bowl.diameterMm)} mm | H ${fmt1(bowl.heightMm)} mm | Bordo ${fmt1(bowl.rimThicknessMm)} mm | Peso ${fmt0(bowl.weightGrams)} g", infoMaxW, paintValue),
            infoX,
            curY + 41f,
            paintValue
        )
        val valText = if (bowl.estimatedValueEur > 0.0) "€ ${fmt2(bowl.estimatedValueEur)}" else "--"
        canvas.drawText(
            truncate("Destinazione: ${bowl.usageCategory.label}  |  Valutazione: $valText", infoMaxW, paintValue),
            infoX,
            curY + 51f,
            paintValue
        )
        curY += bioH + 7f

        // --- 3. SEZIONE A: PERCUSSIONE ---
        curY = drawModeSection(
            canvas = canvas,
            left = margin,
            top = curY,
            width = contentWidth,
            sectionTitle = "1. ANALISI ACUSTICA STRUMENTALE — A) PERCUSSIONE (Diapason $refLabel)",
            ac = perc,
            paintSecTitle = paintSecTitle,
            paintGoldLine = paintGoldLine,
            paintValue = paintValue,
            paintTblHead = paintTblHead,
            paintTblCell = paintTblCell,
            paintZebra = paintZebra,
            paintBorder = paintBorder
        )
        curY += 6f

        // --- 4. SEZIONE B: SFREGAMENTO / RIMMING ---
        curY = drawModeSection(
            canvas = canvas,
            left = margin,
            top = curY,
            width = contentWidth,
            sectionTitle = "2. ANALISI ACUSTICA STRUMENTALE — B) SFREGAMENTO / RIMMING (Diapason $refLabel)",
            ac = rim,
            paintSecTitle = paintSecTitle,
            paintGoldLine = paintGoldLine,
            paintValue = paintValue,
            paintTblHead = paintTblHead,
            paintTblCell = paintTblCell,
            paintZebra = paintZebra,
            paintBorder = paintBorder
        )
        curY += 7f

        // --- 5. BANNER FREQUENZA PRINCIPALE (F0) & FREQUENZA SECONDARIA (F1) ---
        val fBannerH = 38f
        val fGap = 8f
        val fBoxW = (contentWidth - fGap) / 2f

        val f0Val = primaryAc?.fundamentalHz ?: 0.0
        val f1Val = primaryAc?.secondaryHz ?: 0.0
        val activeTuning = primaryAc?.preferredReference ?: TuningReference.HZ_432
        val f0Note = if (f0Val > 0.0) {
            AudioAnalyzerEngine.formatFrequencyAsNote(f0Val, activeTuning, includeCents = true)
        } else "--"
        val f1Note = if (f1Val > 0.0) {
            val nStr = AudioAnalyzerEngine.formatFrequencyAsNote(f1Val, activeTuning, includeCents = false)
            if (f0Val > 0.0) "$nStr (Rapporto: ${fmt2(f1Val / f0Val)}x)" else nStr
        } else "--"

        drawFrequencyHighlightBox(
            canvas = canvas,
            left = margin,
            top = curY,
            width = fBoxW,
            height = fBannerH,
            headerText = "FREQUENZA PRINCIPALE (F0)",
            hzText = if (f0Val > 0.0) "${fmt2(f0Val)} Hz" else "--",
            badgeText = f0Note,
            badgeBgColor = ColorSoftTealBg,
            badgeTextColor = ColorTeal,
            subText = "Suono di radicamento profondo (Hum), onda fondamentale dominante",
            borderPaint = paintBorder
        )

        drawFrequencyHighlightBox(
            canvas = canvas,
            left = margin + fBoxW + fGap,
            top = curY,
            width = fBoxW,
            height = fBannerH,
            headerText = "FREQUENZA SECONDARIA (F1)",
            hzText = if (f1Val > 0.0) "${fmt2(f1Val)} Hz" else "--",
            badgeText = f1Note,
            badgeBgColor = ColorSoftTealBg,
            badgeTextColor = ColorTeal,
            subText = "Primo modo armonico / sovratono principale (Prime)",
            borderPaint = paintBorder
        )
        curY += fBannerH + 7f

        // --- 6. VALUTAZIONE DELLE CARATTERISTICHE PRINCIPALI (4 COLONNE) ---
        canvas.drawText("3. VALUTAZIONE DELLE CARATTERISTICHE PRINCIPALI", margin, curY + 7f, paintSecTitle)
        curY += 10f
        canvas.drawLine(margin, curY, pageWidth - margin, curY, paintGoldLine)
        curY += 4f

        val report = bowl.qualityReport
        val sustainScore: Int? = report?.sustainBalanceScore
        val harmonicScore: Int? = report?.modalRichnessScore
        val stabilityScore: Int? = report?.pitchStabilityScore
        val modalRaw = report?.modalRichnessScore
        val sustainRaw = report?.sustainBalanceScore
        val purityScore: Int? =
            if (modalRaw != null && sustainRaw != null) ((modalRaw + sustainRaw) / 2.0).toInt() else null

        fun scoreLabel(s: Int?): String = if (s != null) "$s/100" else "--"
        val noData = "Dato non disponibile"

        val charCols = listOf(
            QuadChar(
                title = "Tenuta Sonora (Sustain T20)",
                score = scoreLabel(sustainScore),
                subtitle = when {
                    sustainScore == null -> noData
                    sustainScore >= 70 -> "Lunga risonanza e decadimento costante"
                    else -> "Decadimento progressivo e controllato"
                }
            ),
            QuadChar(
                title = "Struttura Armonica",
                score = scoreLabel(harmonicScore),
                subtitle = when {
                    harmonicScore == null -> noData
                    harmonicScore >= 70 -> "Parziali modali ricchi e consonanti"
                    else -> "Profilo modale caratteristico"
                }
            ),
            QuadChar(
                title = "Stabilità Intonativa",
                score = scoreLabel(stabilityScore),
                subtitle = when {
                    stabilityScore == null -> noData
                    stabilityScore >= 70 -> "Oscillazione trascurabile nella coda"
                    else -> "Lievi flessioni naturali di intonazione"
                }
            ),
            QuadChar(
                title = "Purezza Timbrica & Lega",
                score = scoreLabel(purityScore),
                subtitle = when {
                    purityScore == null -> noData
                    purityScore >= 70 -> "Lega tradizionale, priva di fruscii o crepe"
                    else -> "Timbro materico con armonici propri"
                }
            )
        )

        val charGap = 6f
        val charW = (contentWidth - (charGap * 3f)) / 4f
        val charH = 38f
        charCols.forEachIndexed { idx, qc ->
            val cx = margin + idx * (charW + charGap)
            canvas.drawRect(cx, curY, cx + charW, curY + charH, paintZebra)
            canvas.drawRect(cx, curY, cx + charW, curY + charH, paintBorder)
            canvas.drawText(truncate(qc.title, charW - 8f, paintValueBold), cx + 5f, curY + 10.5f, paintValueBold)
            val scorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ColorObsidian
                textSize = 11.5f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText(qc.score, cx + 5f, curY + 23.5f, scorePaint)
            canvas.drawText(truncate(qc.subtitle, charW - 8f, paintLabel), cx + 5f, curY + 33.5f, paintLabel)
        }
        curY += charH + 7f

        // --- 7. GIUDIZIO COMBINATO / FINALE ---
        canvas.drawText("GIUDIZIO COMBINATO / FINALE", margin, curY + 7f, paintSecTitle)
        curY += 10f
        canvas.drawLine(margin, curY, pageWidth - margin, curY, paintGoldLine)
        curY += 4f

        val finalH = 62f
        val leftScoreW = 94f
        canvas.drawRect(margin, curY, margin + leftScoreW, curY + finalH, paintTealBanner)
        canvas.drawRect(margin, curY, margin + leftScoreW, curY + finalH, paintBorder)

        val bigScorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 19.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val scoreSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(224, 242, 254)
            textSize = 7.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("${bowl.totalQualityScore}/100", margin + leftScoreW / 2f, curY + 28f, bigScorePaint)
        canvas.drawText("QUALITY INDEX", margin + leftScoreW / 2f, curY + 40f, scoreSubPaint)
        canvas.drawText("COMBINATO", margin + leftScoreW / 2f, curY + 49f, scoreSubPaint)

        val diagLeft = margin + leftScoreW
        canvas.drawRect(diagLeft, curY, pageWidth - margin, curY + finalH, paintGoldBg)
        canvas.drawRect(diagLeft, curY, pageWidth - margin, curY + finalH, paintBorder)

        val diagX = diagLeft + 8f
        val diagW = (pageWidth - margin - 6f) - diagX
        val tierName = report?.qualityTier?.takeIf { it.isNotBlank() }?.uppercase()
            ?: "VALUTAZIONE NON DISPONIBILE"
        canvas.drawText(
            truncate("GIUDIZIO COMBINATO: $tierName", diagW, paintValueBold),
            diagX,
            curY + 10.5f,
            paintValueBold
        )

        val t20PercStr = perc?.let { fmt1(it.sustainT20Sec) + "s" } ?: "--"
        val t20RimStr = rim?.let { fmt1(it.sustainT20Sec) + "s" } ?: "--"
        val deltaF0Str = if (perc != null && rim != null) {
            fmt1(abs(perc.fundamentalHz - rim.fundamentalHz)) + " Hz"
        } else "--"
        val metricsLine = "T20 Perc/Sfr: $t20PercStr / $t20RimStr  |  Scarto F0: $deltaF0Str  |  Score: ${bowl.totalQualityScore}/100"
        canvas.drawText(truncate(metricsLine, diagW, paintLabel), diagX, curY + 20.5f, paintLabel)

        val fullDiag = report?.fullDiagnosisItalian?.takeIf { it.isNotBlank() }
            ?: "Diagnosi qualitativa non disponibile per questo strumento."
        val diagLines = wrapText(fullDiag, diagW, paintValue).take(3)
        var dy = curY + 30.5f
        for (line in diagLines) {
            canvas.drawText(line, diagX, dy, paintValue)
            dy += 9.2f
        }

        // --- 7B. RIQUADRO FOTO TECNICO (max 5 cm di altezza) ---
        var photoPlacedClassic = true
        if (photoBmp != null) {
            val f0Cap = if (f0Val > 0.0) f0Note else "--"
            photoPlacedClassic = drawPhotoTechnicalBox(
                canvas = canvas,
                bitmap = photoBmp,
                left = margin,
                top = curY + finalH + 7f,
                width = contentWidth,
                maxBottom = (pageHeight - 12f - 8f) - 6f,
                sectionTitle = "DOCUMENTAZIONE FOTOGRAFICA",
                captionTitle = bowl.name + " — " + bowl.catalogCode,
                captionLines = buildPhotoCaptionLines(bowl, f0Cap, tierName),
                titleColor = ColorObsidian,
                accentColor = ColorGold,
                boxBgColor = ColorZebraRow,
                borderColor = ColorBorder,
                textColor = ColorTextDark,
                mutedColor = ColorTextMuted
            )
        }

        // --- 8. PIÈ DI PAGINA ---
        val footerY = pageHeight - 12f
        canvas.drawLine(margin, footerY - 8f, pageWidth - margin, footerY - 8f, paintBorder)
        canvas.drawText(
            "TibetSound Lab — Progettato e realizzato da Roberto Grasso",
            margin,
            footerY,
            paintFooter
        )
        val signText = "Timbro e Firma: ______________________"
        canvas.drawText(signText, pageWidth - margin - paintFooter.measureText(signText), footerY, paintFooter)

        pdfDocument.finishPage(page)
        if (includePhoto && photoBmp != null && !photoPlacedClassic) {
            appendPhotoPage(pdfDocument, bowl, 2, pageWidth, pageHeight, false)
        }
        outputPdfFile.parentFile?.mkdirs()
        FileOutputStream(outputPdfFile).use { out ->
            pdfDocument.writeTo(out)
        }
        pdfDocument.close()
        return outputPdfFile
    }

    /**
     * 1B. CERTIFICATO DI ARCHIVIAZIONE & SCHEDA TECNICA — MODELLO PERGAMENA ARCHIVIO
     * (1 Pagina A4 Verticale: 595 x 842 pt)
     */
    private fun generateParchmentArchivalCertificate(
        bowl: SingingBowlEntity,
        outputPdfFile: File,
        includePhoto: Boolean = true
    ): File {
        val photoBmp: Bitmap? = if (includePhoto) loadFirstPhotoBitmap(bowl) else null
        val pageWidth = 595
        val pageHeight = 842
        val margin = 24f
        val contentWidth = pageWidth - (margin * 2f)

        val colorParchment = Color.rgb(250, 246, 236)
        val colorCreamBox = Color.rgb(245, 239, 224)
        val colorGoldFrame = Color.rgb(184, 146, 68)
        val colorGoldDark = Color.rgb(122, 92, 34)
        val colorInkDark = Color.rgb(34, 30, 24)
        val colorInkMuted = Color.rgb(104, 96, 84)
        val colorRowAlt = Color.rgb(242, 235, 219)

        val pdfDocument = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = pdfDocument.startPage(pageInfo)
        val canvas = page.canvas

        canvas.drawRect(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat(), Paint().apply { color = colorParchment })
        val frameOuter = Paint().apply {
            color = colorGoldFrame
            strokeWidth = 1.8f
            style = Paint.Style.STROKE
        }
        val frameInner = Paint().apply {
            color = colorGoldFrame
            strokeWidth = 0.7f
            style = Paint.Style.STROKE
        }
        canvas.drawRect(14f, 14f, pageWidth - 14f, pageHeight - 14f, frameOuter)
        canvas.drawRect(18f, 18f, pageWidth - 18f, pageHeight - 18f, frameInner)

        val pBrand = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorGoldDark
            textSize = 16.5f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val pSubBrand = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkDark
            textSize = 7.4f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pDocTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkDark
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pSecTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkDark
            textSize = 8.4f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pBody = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkDark
            textSize = 7.2f
        }
        val pBodyBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkDark
            textSize = 7.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pMuted = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkMuted
            textSize = 6.8f
        }
        val pBoxBg = Paint().apply { color = colorCreamBox }
        val pAltBg = Paint().apply { color = colorRowAlt }
        val pBorder = Paint().apply {
            color = colorGoldFrame
            strokeWidth = 0.7f
            style = Paint.Style.STROKE
        }

        val dateStr = SimpleDateFormat("dd MMMM yyyy", Locale.ITALY).format(Date())
        val perc = bowl.percussionAnalysis
        val rim = bowl.rimmingAnalysis
        val primary = perc ?: rim
        val tuningRef = primary?.preferredReference ?: TuningReference.HZ_432
        val report = bowl.qualityReport

        // --- TESTATA ---
        var curY = margin + 4f
        canvas.drawText("TIBETSOUND LAB", margin + 8f, curY + 14f, pBrand)
        canvas.drawText("LABORATORIO DI ANALISI ACUSTICA • PROTOCOLLO ROBERTO GRASSO", margin + 8f, curY + 24f, pSubBrand)
        canvas.drawText("CERTIFICATO DI ARCHIVIAZIONE & SCHEDA TECNICA", margin + 8f, curY + 37f, pDocTitle)
        canvas.drawText(
            "Archivio Collezione Campane Tibetane • Registro N. ${bowl.catalogCode}",
            margin + 8f,
            curY + 46f,
            pMuted
        )
        val metaRight = "Data: $dateStr • Diapason: ${tuningRef.label}"
        canvas.drawText(metaRight, pageWidth - margin - pMuted.measureText(metaRight) - 6f, curY + 46f, pMuted)
        curY += 54f
        canvas.drawLine(margin, curY, pageWidth - margin, curY, frameOuter)
        curY += 8f

        // --- RIQUADRO PUNTEGGIO GLOBALE E IDENTIFICAZIONE ---
        val sumH = 54f
        canvas.drawRect(margin, curY, pageWidth - margin, curY + sumH, pBoxBg)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + sumH, pBorder)
        canvas.drawText(
            truncate("ID ARCHIVIO: ${bowl.catalogCode}  •  CATEGORIA: ${bowl.bowlTypology.label} / ${bowl.ageCategory.label}", contentWidth - 16f, pBodyBold),
            margin + 8f, curY + 12f, pBodyBold
        )
        val tier = report?.qualityTier?.uppercase() ?: "QUALITÀ STANDARD"
        val strictLabel = report?.strictnessLevel?.label ?: "2. Professionale"
        canvas.drawText("PUNTEGGIO GLOBALE: ${bowl.totalQualityScore} / 100", margin + 8f, curY + 26f, pDocTitle)
        canvas.drawText("LIVELLO: $tier", margin + 8f, curY + 37f, pBodyBold)
        canvas.drawText("Taratura: $strictLabel", margin + 8f, curY + 47f, pMuted)

        val rightBoxX = margin + contentWidth * 0.56f
        val percLabel = if (perc != null) "PERCUSSIONE (A): Rilevata" else "PERCUSSIONE (A): --"
        val rimLabel = if (rim != null) "SFREGAMENTO (B): Rilevato" else "SFREGAMENTO (B): --"
        canvas.drawText(percLabel, rightBoxX, curY + 25f, pBodyBold)
        canvas.drawText(rimLabel, rightBoxX, curY + 36f, pBodyBold)
        canvas.drawText("Valutazione Combinata (A + B): ${bowl.totalQualityScore} / 100", rightBoxX, curY + 47f, pBodyBold)
        curY += sumH + 10f

        // --- DATI ORGANOLOGICI ---
        canvas.drawText("DATI ORGANOLOGICI DELLO STRUMENTO", margin, curY + 7f, pSecTitle)
        curY += 11f
        val orgH = 28f
        canvas.drawRect(margin, curY, pageWidth - margin, curY + orgH, pBoxBg)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + orgH, pBorder)
        canvas.drawText(
            "Diametro: ${fmt1(bowl.diameterMm)} mm   |   Peso: ${fmt0(bowl.weightGrams)} g   |   Altezza: ${fmt1(bowl.heightMm)} mm   |   Bordo: ${fmt1(bowl.rimThicknessMm)} mm",
            margin + 8f, curY + 11f, pBody
        )
        canvas.drawText(
            truncate("Lega: ${bowl.alloyType.label}   |   Manifattura: ${bowl.craftsmanshipType.label}", contentWidth - 16f, pBody),
            margin + 8f, curY + 22f, pBody
        )
        curY += orgH + 10f

        // --- CARATTERISTICHE ACUSTICHE PRINCIPALI (SCALA 0 - 10) ---
        canvas.drawText("CARATTERISTICHE ACUSTICHE PRINCIPALI (Scala 0 – 10)", margin, curY + 7f, pSecTitle)
        curY += 12f
        val sStab = ((report?.pitchStabilityScore ?: 75) / 10.0).coerceIn(0.0, 10.0)
        val sSust = ((report?.sustainBalanceScore ?: 70) / 10.0).coerceIn(0.0, 10.0)
        val sArm = ((((report?.modalRichnessScore ?: 75) * 0.55) + ((primary?.modalConsonanceIndex ?: 75.0) * 0.45)) / 10.0).coerceIn(0.0, 10.0)
        val sProf = ((primary?.soundDepthIndex ?: 50.0) / 10.0).coerceIn(0.0, 10.0)
        val sPot = if (primary != null) {
            QualityScorer.computeSoundPowerOutOfTen(
                acoustic = primary,
                strictness = report?.strictnessLevel ?: EvaluationStrictness.PROFESSIONAL
            )
        } else 5.0

        val bars = listOf(
            Triple("Stabilità Intonativa", sStab, Color.rgb(104, 159, 56)),
            Triple("Profondità Sonora", sProf, Color.rgb(69, 123, 157)),
            Triple("Durata / Sustain", sSust, Color.rgb(217, 155, 38)),
            Triple("Potenza del Suono", sPot, Color.rgb(209, 102, 74)),
            Triple("Struttura Armonica", sArm, Color.rgb(42, 140, 146))
        )
        val colW = (contentWidth - 16f) / 2f
        bars.forEachIndexed { idx, (label, score10, barCol) ->
            val col = idx % 2
            val row = idx / 2
            val bx = margin + col * (colW + 16f)
            val by = curY + row * 19f
            canvas.drawText("$label: ${fmt1(score10)} / 10", bx, by + 7f, pBodyBold)
            val barTop = by + 10f
            canvas.drawRect(bx, barTop, bx + colW, barTop + 5.5f, Paint().apply { color = Color.rgb(228, 221, 205) })
            canvas.drawRect(bx, barTop, bx + colW * (score10 / 10.0).toFloat(), barTop + 5.5f, Paint().apply { color = barCol })
        }
        curY += 62f

        // --- MISURE STRUMENTALI ANALITICHE ---
        canvas.drawText("MISURE STRUMENTALI ANALITICHE", margin, curY + 7f, pSecTitle)
        curY += 11f
        val f0 = primary?.fundamentalHz ?: 0.0
        val f1 = primary?.secondaryHz ?: 0.0
        val f2 = primary?.tertiaryHz ?: 0.0
        val f0Note = AudioAnalyzerEngine.formatFrequencyAsNote(f0, tuningRef)
        val f1Note = AudioAnalyzerEngine.formatFrequencyAsNote(f1, tuningRef)
        val ratioStr = if (f0 > 0.0 && f1 > 0.0) "${fmt2(f1 / f0)}x" else "--"
        val qFactor = if (primary != null) 27.3 * maxOf(f0, 40.0) * (maxOf(primary.sustainT20Sec, 0.5) / 20.0) else 0.0

        val rows = listOf(
            "Frequenza Fondamentale (Hum - F0)" to if (f0 > 0) "${fmt2(f0)} Hz (Nota: $f0Note)" else "--",
            "Frequenza Secondaria (Prime - F1)" to if (f1 > 0) "${fmt2(f1)} Hz (Nota: $f1Note)" else "--",
            "Terza Frequenza (Tierce - F2)" to if (f2 > 0) "${fmt2(f2)} Hz" else "--",
            "Rapporto Prime / Hum (F1 / F0)" to ratioStr,
            "Consonanza Modale" to (primary?.let { "${it.modalConsonanceIndex.toInt()} / 100" } ?: "--"),
            "Decadimento ISO T20 / RT60" to (primary?.let { "${fmt1(it.sustainT20Sec)} s / ${fmt1(it.sustainRt60Sec)} s" } ?: "--"),
            "Early Decay Time (Schroeder EDT)" to (primary?.let { "${fmt1(it.schroederEdtSec)} s" } ?: "--"),
            "Sustain Selettivo (F0 / Armonici)" to (primary?.let { "${fmt2(it.selectiveSustainRatio)}x" } ?: "--"),
            "Fattore di Merito Q" to if (qFactor > 0) fmt0(qFactor) else "--",
            "Battimento Naturale (Wha-Wha)" to (primary?.let { "${fmt2(it.beatFrequencyHz)} Hz (Profondità: ${fmt0(it.beatModulationDepthPercent)}%)" } ?: "--"),
            "Harmonic-to-Noise Ratio (HNR)" to (primary?.let { "${fmt1(it.harmonicToNoiseRatioDb)} dB" } ?: "--"),
            "Stabilità di Frequenza" to (primary?.let { "±${fmt1(it.fundamentalStabilityCents)} cents" } ?: "--")
        )

        val tblRowH = 14.5f
        val splitX = margin + contentWidth * 0.48f
        canvas.drawRect(margin, curY, pageWidth - margin, curY + tblRowH, pBoxBg)
        canvas.drawText("Parametro", margin + 6f, curY + 10f, pBodyBold)
        canvas.drawText("Valore Misurato", splitX + 6f, curY + 10f, pBodyBold)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + tblRowH, pBorder)
        curY += tblRowH

        rows.forEachIndexed { idx, (k, v) ->
            if (idx % 2 == 1) canvas.drawRect(margin, curY, pageWidth - margin, curY + tblRowH, pAltBg)
            canvas.drawText(k, margin + 6f, curY + 10f, pBody)
            canvas.drawText(v, splitX + 6f, curY + 10f, pBodyBold)
            canvas.drawRect(margin, curY, pageWidth - margin, curY + tblRowH, pBorder)
            curY += tblRowH
        }
        curY += 10f

        // --- PROFILO SPETTRALE E GRAFICI ACUSTICI ---
        if (primary != null) {
            canvas.drawText("PROFILO SPETTRALE E GRAFICI ACUSTICI", margin, curY + 7f, pSecTitle)
            curY += 11f
            val gGap = 8f
            val gW = (contentWidth - gGap * 2f) / 3f
            val gH = 62f
            drawMiniSpectrumBox(canvas, margin, curY, gW, gH, primary, pBorder)
            drawMiniWaveBox(canvas, margin + gW + gGap, curY, gW, gH, primary.optimalSnapshot.stabilizedWaveform, pBorder)
            drawMiniDecayBox(canvas, margin + (gW + gGap) * 2f, curY, gW, gH, primary, pBorder)
            curY += gH + 10f
        }

        // --- VERDETTO TECNICO & DIAGNOSI ---
        canvas.drawText("VERDETTO TECNICO & DIAGNOSI", margin, curY + 7f, pSecTitle)
        curY += 11f
        val diagText = report?.fullDiagnosisItalian?.takeIf { it.isNotBlank() }
            ?: "Analisi acustica e organologica eseguita tramite rilevazione spettrale FFT e decadimento energetico."
        val diagLines = wrapText(diagText, contentWidth - 16f, pBody).take(4)
        val diagBoxH = (diagLines.size * 10.5f) + 12f
        canvas.drawRect(margin, curY, pageWidth - margin, curY + diagBoxH, pBoxBg)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + diagBoxH, pBorder)
        var dy = curY + 12f
        for (line in diagLines) {
            canvas.drawText(line, margin + 8f, dy, pBody)
            dy += 10.5f
        }

        // --- RIQUADRO FOTO TECNICO (max 5 cm di altezza) ---
        var photoPlacedParchment = true
        if (photoBmp != null) {
            val f0Cap = if (f0 > 0.0) f0Note else "--"
            photoPlacedParchment = drawPhotoTechnicalBox(
                canvas = canvas,
                bitmap = photoBmp,
                left = margin,
                top = curY + diagBoxH + 8f,
                width = contentWidth,
                maxBottom = (pageHeight - 36f - 12f) - 6f,
                sectionTitle = "DOCUMENTAZIONE FOTOGRAFICA",
                captionTitle = bowl.name + " — " + bowl.catalogCode,
                captionLines = buildPhotoCaptionLines(bowl, f0Cap, tier),
                titleColor = colorGoldDark,
                accentColor = colorGoldFrame,
                boxBgColor = colorCreamBox,
                borderColor = colorGoldFrame,
                textColor = colorInkDark,
                mutedColor = colorInkMuted
            )
        }

        // --- PIÈ DI PAGINA: DEDICA & FIRMA ---
        val footY = pageHeight - 36f
        canvas.drawLine(margin, footY - 12f, pageWidth - margin, footY - 12f, pBorder)
        canvas.drawText("Dedicato al Maestro Thonla Sonam •", margin + 4f, footY, pBodyBold)
        canvas.drawText("Per la diffusione della consapevolezza del suono.", margin + 4f, footY + 10f, pMuted)

        val signX = pageWidth - margin - 175f
        canvas.drawText("FIRMA DEL PERITO ACUSTICO:", signX, footY, pBodyBold)
        canvas.drawText("Roberto Grasso  _____________________", signX, footY + 12f, pBody)

        pdfDocument.finishPage(page)
        if (includePhoto && photoBmp != null && !photoPlacedParchment) {
            appendPhotoPage(pdfDocument, bowl, 2, pageWidth, pageHeight, true)
        }
        outputPdfFile.parentFile?.mkdirs()
        FileOutputStream(outputPdfFile).use { out ->
            pdfDocument.writeTo(out)
        }
        pdfDocument.close()
        return outputPdfFile
    }

    private data class QuadChar(val title: String, val score: String, val subtitle: String)

    private fun drawModeSection(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        sectionTitle: String,
        ac: AcousticAnalysisResult?,
        paintSecTitle: Paint,
        paintGoldLine: Paint,
        paintValue: Paint,
        paintTblHead: Paint,
        paintTblCell: Paint,
        paintZebra: Paint,
        paintBorder: Paint
    ): Float {
        var curY = top
        canvas.drawText(sectionTitle, left, curY + 7f, paintSecTitle)
        curY += 10f
        canvas.drawLine(left, curY, left + width, curY, paintGoldLine)
        curY += 4f

        val chartsColW = 128f
        val gapW = 8f
        val dataColW = width - chartsColW - gapW
        val blockH = 122f

        if (ac == null) {
            canvas.drawRect(left, curY, left + width, curY + 26f, paintZebra)
            canvas.drawRect(left, curY, left + width, curY + 26f, paintBorder)
            canvas.drawText("Rilevazione non acquisita in questa modalità.", left + 8f, curY + 15.5f, paintValue)
            return curY + 26f
        }

        val paramsH = 54f
        val subColW = dataColW / 2f
        val f0 = ac.fundamentalHz
        val f2Mode = ac.tertiaryHz
        val note432Str = "${ac.noteName432} (${String.format(Locale.US, "%+.1f", ac.centsDeviation432)}c)"
        val note440Str = "${ac.noteName440} (${String.format(Locale.US, "%+.1f", ac.centsDeviation440)}c)"
        val whaStr = if (ac.beatModulationDepthPercent >= 6.0) {
            "${fmt2(ac.beatFrequencyHz)} Hz (Prof. ${fmt0(ac.beatModulationDepthPercent)}%)"
        } else "Lineare"
        val bandsStr = "Sub ${fmt0(ac.bandBalance.subWarmthPercent)}% | Corpo ${fmt0(ac.bandBalance.bodyMidPercent)}% | Acuti ${fmt0(ac.bandBalance.shimmerHighPercent)}%"

        val leftParamLines = listOf(
            "Base F0: ${fmt2(f0)} Hz  |  2°: ${if (f2Mode > 0.0) fmt1(f2Mode) + " Hz" else "--"}",
            "Intonazione 432 Hz: $note432Str",
            "Wha-Wha: $whaStr  |  Stab: ±${fmt1(ac.fundamentalStabilityCents)}c",
            "Consonanza: ${ac.modalConsonanceIndex.toInt()}/100  |  Profondità: ${ac.soundDepthIndex.toInt()}/100",
            truncate("Profilo: ${ac.acousticMorphologyProfile}", subColW - 6f, paintValue)
        )
        val rightParamLines = listOf(
            "Sustain ISO T20 / RT60: ${fmt1(ac.sustainT20Sec)}s / ${fmt1(ac.sustainRt60Sec)}s",
            "Intonazione 440 Hz: $note440Str",
            "Schroeder EDT: ${fmt1(ac.schroederEdtSec)}s  |  Sel: ${fmt2(ac.selectiveSustainRatio)}x",
            "HNR: ${fmt1(ac.harmonicToNoiseRatioDb)} dB",
            truncate("Bande: $bandsStr", subColW - 6f, paintValue)
        )

        for (r in leftParamLines.indices) {
            val ry = curY + r * 10.6f
            canvas.drawText(truncate(leftParamLines[r], subColW - 6f, paintValue), left + 2f, ry + 8f, paintValue)
            canvas.drawText(truncate(rightParamLines[r], subColW - 4f, paintValue), left + subColW + 2f, ry + 8f, paintValue)
        }

        val tblTop = curY + paramsH + 2f
        val tblHeadH = 12f
        canvas.drawRect(left, tblTop, left + dataColW, tblTop + tblHeadH, paintZebra)
        canvas.drawLine(left, tblTop + tblHeadH, left + dataColW, tblTop + tblHeadH, paintBorder)

        val colOffsets = listOf(3f, 22f, 74f, 114f, 146f, 178f, 232f, 286f, 322f)
        val headers = listOf("#", "Modo", "Freq (Hz)", "Rapp.", "Amp.", "Nota 432", "Nota 440", "Batt.", "RT60")
        headers.forEachIndexed { idx, h ->
            canvas.drawText(h, left + colOffsets[idx], tblTop + 8.5f, paintTblHead)
        }

        val rowsToShow = ac.partials.take(4)
        val rowH = 11.5f
        rowsToShow.forEachIndexed { idx, p ->
            val ry = tblTop + tblHeadH + idx * rowH
            if (idx % 2 == 1) {
                canvas.drawRect(left, ry, left + dataColW, ry + rowH, paintZebra)
            }
            val n432 = "${p.noteName432} (${String.format(Locale.US, "%+.0f", p.centsDeviation432)}c)"
            val n440 = "${p.noteName440} (${String.format(Locale.US, "%+.0f", p.centsDeviation440)}c)"
            val bStr = if (p.beatFrequencyHz != null && p.beatDepthPercent != null && p.beatDepthPercent >= 6.0) {
                "${fmt1(p.beatFrequencyHz)}Hz"
            } else "--"
            val rtStr = p.decayRt60Sec?.let { "${fmt0(it)}s" } ?: "--"

            canvas.drawText("P${p.index}", left + colOffsets[0], ry + 8f, paintTblCell)
            canvas.drawText(truncate(p.modalLabel, 50f, paintTblCell), left + colOffsets[1], ry + 8f, paintTblCell)
            canvas.drawText(fmt2(p.frequencyHz), left + colOffsets[2], ry + 8f, paintTblCell)
            canvas.drawText("${fmt2(p.ratioToFundamental)}x", left + colOffsets[3], ry + 8f, paintTblCell)
            canvas.drawText(String.format(Locale.US, "%+.1fdB", p.relativeDb), left + colOffsets[4], ry + 8f, paintTblCell)
            canvas.drawText(truncate(n432, 52f, paintTblCell), left + colOffsets[5], ry + 8f, paintTblCell)
            canvas.drawText(truncate(n440, 52f, paintTblCell), left + colOffsets[6], ry + 8f, paintTblCell)
            canvas.drawText(bStr, left + colOffsets[7], ry + 8f, paintTblCell)
            canvas.drawText(rtStr, left + colOffsets[8], ry + 8f, paintTblCell)
        }

        val chartX = left + dataColW + gapW
        val miniGap = 4f
        val miniH = (blockH - (miniGap * 2f)) / 3f

        drawMiniSpectrumBox(
            canvas = canvas,
            left = chartX,
            top = curY,
            width = chartsColW,
            height = miniH,
            ac = ac,
            borderPaint = paintBorder
        )
        drawMiniDecayBox(
            canvas = canvas,
            left = chartX,
            top = curY + miniH + miniGap,
            width = chartsColW,
            height = miniH,
            ac = ac,
            borderPaint = paintBorder
        )
        drawMiniWaveBox(
            canvas = canvas,
            left = chartX,
            top = curY + (miniH + miniGap) * 2f,
            width = chartsColW,
            height = miniH,
            waveform = ac.optimalSnapshot.stabilizedWaveform,
            borderPaint = paintBorder
        )

        return curY + blockH
    }

    private fun drawFrequencyHighlightBox(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        headerText: String,
        hzText: String,
        badgeText: String,
        badgeBgColor: Int,
        badgeTextColor: Int,
        subText: String,
        borderPaint: Paint
    ) {
        canvas.drawRect(left, top, left + width, top + height, Paint().apply { color = Color.WHITE })
        canvas.drawRect(left, top, left + width, top + height, borderPaint)

        val hdrPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 6.8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val hzPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorObsidian
            textSize = 12.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 6.5f
        }

        canvas.drawText(headerText, left + 7f, top + 9.5f, hdrPaint)
        canvas.drawText(hzText, left + 7f, top + 23.5f, hzPaint)

        val hzWidth = hzPaint.measureText(hzText)
        val badgeLeft = left + 12f + hzWidth
        val badgeRight = left + width - 6f
        if (badgeRight > badgeLeft + 24f) {
            val badgeRect = RectF(badgeLeft, top + 12.5f, badgeRight, top + 25.5f)
            canvas.drawRect(badgeRect, Paint().apply { color = badgeBgColor })
            val bPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = badgeTextColor
                textSize = 6.6f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText(truncate(badgeText, badgeRect.width() - 6f, bPaint), badgeRect.left + 3f, badgeRect.top + 8.8f, bPaint)
        }

        canvas.drawText(truncate(subText, width - 14f, subPaint), left + 7f, top + 34f, subPaint)
    }

    private fun drawMiniSpectrumBox(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        ac: AcousticAnalysisResult,
        borderPaint: Paint
    ) {
        canvas.drawRect(left, top, left + width, top + height, Paint().apply { color = Color.WHITE })
        canvas.drawRect(left, top, left + width, top + height, borderPaint)

        val tPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark
            textSize = 6.0f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val aPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 5.5f
        }
        canvas.drawText("SPETTRO FFT (Log: 40–1200 Hz)", left + 4f, top + 7.2f, tPaint)

        val pLeft = left + 4f
        val pRight = left + width - 4f
        val pTop = top + 10f
        val pBottom = top + height - 8f
        val pW = (pRight - pLeft).coerceAtLeast(10f)
        val pH = (pBottom - pTop).coerceAtLeast(8f)

        val pts = ac.spectrumDisplayPoints.ifEmpty { ac.optimalSnapshot.spectrumPoints }
        val viewLogMin = ln(40.0)
        val viewLogMax = ln(1200.0)
        val srcLogMin = ln(35.0)
        val srcLogMax = ln(6500.0)

        if (pts.size >= 2) {
            val path = Path()
            val samples = 100
            for (i in 0 until samples) {
                val t = i.toDouble() / (samples - 1)
                val freq = exp(viewLogMin + (viewLogMax - viewLogMin) * t)
                val srcNorm = ((ln(freq) - srcLogMin) / (srcLogMax - srcLogMin)).coerceIn(0.0, 1.0)
                val exactIdx = srcNorm * (pts.size - 1)
                val i0 = exactIdx.toInt().coerceIn(0, pts.size - 2)
                val frac = (exactIdx - i0).toFloat()
                val amp = (pts[i0] * (1f - frac) + pts[i0 + 1] * frac).coerceIn(0f, 1f)
                val x = pLeft + (t * pW).toFloat()
                val y = pBottom - amp * pH * 0.9f
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ColorObsidian
                strokeWidth = 1.0f
                style = Paint.Style.STROKE
            })
        }

        if (ac.fundamentalHz in 40.0..1200.0) {
            val fx = pLeft + (((ln(ac.fundamentalHz) - viewLogMin) / (viewLogMax - viewLogMin)).toFloat().coerceIn(0f, 1f) * pW)
            canvas.drawLine(fx, pTop, fx, pBottom, Paint().apply {
                color = ColorTeal
                strokeWidth = 0.8f
                pathEffect = DashPathEffect(floatArrayOf(3f, 2f), 0f)
            })
            canvas.drawText("F0 (${fmt1(ac.fundamentalHz)})", (fx + 2f).coerceAtMost(pRight - 34f), pTop + 6f, aPaint)
        }
        canvas.drawText("40", pLeft, top + height - 1.5f, aPaint)
        canvas.drawText("100", pLeft + pW * 0.25f, top + height - 1.5f, aPaint)
        canvas.drawText("200", pLeft + pW * 0.48f, top + height - 1.5f, aPaint)
        canvas.drawText("500", pLeft + pW * 0.75f, top + height - 1.5f, aPaint)
        canvas.drawText("1200", pRight - 16f, top + height - 1.5f, aPaint)
    }

    private fun drawMiniDecayBox(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        ac: AcousticAnalysisResult,
        borderPaint: Paint
    ) {
        canvas.drawRect(left, top, left + width, top + height, Paint().apply { color = Color.WHITE })
        canvas.drawRect(left, top, left + width, top + height, borderPaint)

        val tPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark
            textSize = 6.0f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("CURVA SUSTAIN (dB / SCHROEDER)", left + 4f, top + 7.2f, tPaint)

        val pLeft = left + 4f
        val pRight = left + width - 4f
        val pTop = top + 10f
        val pBottom = top + height - 3f
        val pW = (pRight - pLeft).coerceAtLeast(10f)
        val pH = (pBottom - pTop).coerceAtLeast(8f)

        val sch = ac.optimalSnapshot.schroederCurveDb
        if (sch.size >= 2) {
            val path = Path()
            for (i in sch.indices) {
                val x = pLeft + pW * i / (sch.size - 1)
                val norm = ((sch[i].coerceIn(-70f, 0f) + 70f) / 70f)
                val y = pBottom - norm * pH
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ColorWarmAmber
                strokeWidth = 1.2f
                style = Paint.Style.STROKE
            })
        }
    }

    private fun drawMiniWaveBox(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        waveform: List<Float>,
        borderPaint: Paint
    ) {
        canvas.drawRect(left, top, left + width, top + height, Paint().apply { color = Color.WHITE })
        canvas.drawRect(left, top, left + width, top + height, borderPaint)

        val tPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark
            textSize = 6.0f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("FORMA D'ONDA (3 CICLI LOCKED)", left + 4f, top + 7.2f, tPaint)

        val pLeft = left + 4f
        val pRight = left + width - 4f
        val pTop = top + 10f
        val pBottom = top + height - 3f
        val midY = (pTop + pBottom) / 2f
        val halfH = (pBottom - pTop) / 2f

        canvas.drawLine(pLeft, midY, pRight, midY, Paint().apply {
            color = Color.rgb(215, 222, 230)
            strokeWidth = 0.6f
        })

        if (waveform.size >= 2) {
            val path = Path()
            val w = (pRight - pLeft).coerceAtLeast(10f)
            for (i in waveform.indices) {
                val x = pLeft + w * i / (waveform.size - 1)
                val y = midY - (waveform[i].coerceIn(-1f, 1f) * halfH * 0.85f)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ColorTeal
                strokeWidth = 1.1f
                style = Paint.Style.STROKE
            })
        }
    }

    /**
     * 2. CERTIFICATO SET ARMONICO PROGETTATO (A4 Verticale: 595 x 842 pt)
     * Campane ordinate per frequenza fondamentale crescente, con paginazione automatica.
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
            color = ColorGold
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

        val sortedBowls = setDesign.selectedBowls.sortedBy { b ->
            (b.percussionAnalysis ?: b.rimmingAnalysis)?.fundamentalHz ?: Double.MAX_VALUE
        }
        val avgSetQuality = if (sortedBowls.isNotEmpty()) {
            sortedBowls.map { it.totalQualityScore }.average()
        } else 0.0

        var pageNum = 1
        var page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas = page.canvas

        val footerY = pageHeight - 24f
        val maxY = footerY - 20f

        fun drawFooter() {
            canvas.drawLine(margin, footerY - 12f, pageWidth - margin, footerY - 12f, paintBorder)
            canvas.drawText("TibetSound Lab — Certificato Set Armonico", margin, footerY, paintFooter)
            val pageLabel = "Pag. $pageNum"
            canvas.drawText(pageLabel, pageWidth - margin - paintFooter.measureText(pageLabel), footerY, paintFooter)
        }

        fun startNextPage(): Float {
            drawFooter()
            pdfDocument.finishPage(page)
            pageNum++
            page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
            canvas = page.canvas
            canvas.drawRect(margin, margin, pageWidth - margin, margin + 30f, paintHeaderBg)
            canvas.drawLine(margin, margin + 30f, pageWidth - margin, margin + 30f, paintGoldLine)
            canvas.drawText(
                "TIBETSOUND LAB • PROGETTAZIONE SET ARMONICO (segue)",
                margin + 14f,
                margin + 20f,
                paintSubtitle
            )
            return margin + 50f
        }

        canvas.drawRect(margin, margin, pageWidth - margin, margin + 68f, paintHeaderBg)
        canvas.drawLine(margin, margin + 68f, pageWidth - margin, margin + 68f, paintGoldLine)
        canvas.drawText("TIBETSOUND LAB • PROGETTAZIONE SET ARMONICO", margin + 14f, margin + 20f, paintSubtitle)
        canvas.drawText("Configurazione Set da ${setDesign.targetCount} Campane", margin + 14f, margin + 41f, paintTitle)
        canvas.drawText(
            "Qualità Media Set: ${fmt1(avgSetQuality)}/100   •   Data: $dateStr",
            margin + 14f,
            margin + 58f,
            paintHeaderMeta
        )

        var curY = margin + 88f

        canvas.drawText("1. CAMPANE SELEZIONATE IN ORDINE DI FREQUENZA", margin, curY, paintSectionTitle)
        curY += 6f
        canvas.drawLine(margin, curY, pageWidth - margin, curY, paintGoldLine)
        curY += 12f

        val rowH = 26f
        sortedBowls.forEachIndexed { idx, bowl ->
            if (curY + rowH > maxY) {
                curY = startNextPage()
            }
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

        val summaryNote = "Configurazione armonica ottimizzata su ${sortedBowls.size} strumenti selezionati dalla collezione per equilibrio intervallare, continuità timbrica e risonanza reciproca."
        val lines = wrapText(summaryNote, contentWidth - 16f, paintValueRegular)
        val boxH = (lines.size * 14f) + 16f

        if (curY + 18f + boxH > maxY) {
            curY = startNextPage()
        }

        canvas.drawText("2. SINTESI ACUSTICA DEL SET", margin, curY, paintSectionTitle)
        curY += 6f
        canvas.drawLine(margin, curY, pageWidth - margin, curY, paintGoldLine)
        curY += 12f

        canvas.drawRect(margin, curY, pageWidth - margin, curY + boxH, paintGoldBoxBg)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + boxH, paintBorder)

        var ty = curY + 16f
        for (line in lines) {
            canvas.drawText(line, margin + 10f, ty, paintValueRegular)
            ty += 14f
        }

        drawFooter()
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
     */
    fun generateCatalogPdf(
        bowls: List<SingingBowlEntity>,
        outputPdfFile: File
    ): File {
        val pageWidth = 842
        val pageHeight = 595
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
            color = ColorGold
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

        data class ColSpec(val title: String, val width: Float)
        val columns = listOf(
            ColSpec("CODICE", 72f),
            ColSpec("DENOMINAZIONE", 136f),
            ColSpec("TIPOLOGIA", 84f),
            ColSpec("EPOCA", 48f),
            ColSpec("DIAMETRO", 60f),
            ColSpec("F0 (HUM) & NOTA", 108f),
            ColSpec("F1 (PRIME)", 62f),
            ColSpec("T20 / RT60", 68f),
            ColSpec("WHA-WHA", 46f),
            ColSpec("SCORE", 38f),
            ColSpec("VALORE", 50f)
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

        val rowHeight = 19f
        val summaryHeight = 26f
        val firstRowY = margin + 56f + 22f
        val maxBodyY = pageHeight - 36f
        val rowsPerPage = ((maxBodyY - firstRowY) / rowHeight).toInt().coerceAtLeast(1)

        val bodyPages = if (bowls.isEmpty()) 1 else (bowls.size + rowsPerPage - 1) / rowsPerPage
        val lastPageRows = if (bowls.isEmpty()) 0 else ((bowls.size - 1) % rowsPerPage) + 1
        val summaryFitsOnLastPage =
            firstRowY + lastPageRows * rowHeight + summaryHeight + 10f <= maxBodyY
        val totalPages = bodyPages + if (summaryFitsOnLastPage) 0 else 1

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

            canvas.drawText(truncate(bowl.catalogCode, columns[0].width - 6f, paintCellBold), cx, textY, paintCellBold)
            cx += columns[0].width

            canvas.drawText(truncate(bowl.name, columns[1].width - 6f, paintCellBold), cx, textY, paintCellBold)
            cx += columns[1].width

            canvas.drawText(truncate(bowl.bowlTypology.label, columns[2].width - 6f, paintCellRegular), cx, textY, paintCellRegular)
            cx += columns[2].width

            canvas.drawText(truncate(bowl.ageCategory.label, columns[3].width - 6f, paintCellRegular), cx, textY, paintCellRegular)
            cx += columns[3].width

            canvas.drawText(
                String.format(Locale.US, "Ø %.0f mm", bowl.diameterMm),
                cx,
                textY,
                paintCellRegular
            )
            cx += columns[4].width

            canvas.drawText(truncate(f0WithNoteStr, columns[5].width - 6f, paintCellBold), cx, textY, paintCellBold)
            cx += columns[5].width

            canvas.drawText(f1Str, cx, textY, paintCellRegular)
            cx += columns[6].width

            canvas.drawText(t20Str, cx, textY, paintCellRegular)
            cx += columns[7].width

            canvas.drawText(beatStr, cx, textY, paintCellRegular)
            cx += columns[8].width

            canvas.drawText("${bowl.totalQualityScore}/100", cx, textY, paintCellBold)
            cx += columns[9].width

            canvas.drawText(truncate(valStr, columns[10].width - 4f, paintCellRegular), cx, textY, paintCellRegular)

            canvas.drawLine(margin, curY + rowHeight, pageWidth - margin, curY + rowHeight, paintGridLine)
            canvas.drawLine(margin, curY, margin, curY + rowHeight, paintGridLine)
            canvas.drawLine(pageWidth - margin, curY, pageWidth - margin, curY + rowHeight, paintGridLine)

            curY += rowHeight
        }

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

    private fun truncate(text: String, maxWidth: Float, paint: Paint): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end) + "…"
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
