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
import com.tibetsound.lab.data.local.SavedHarmonicSetEntity
import com.tibetsound.lab.data.local.SingingBowlEntity
import com.tibetsound.lab.domain.scoring.BioacousticProfile
import com.tibetsound.lab.domain.scoring.EvaluationStrictness
import com.tibetsound.lab.domain.scoring.QualityScorer
import com.tibetsound.lab.domain.comparator.BodyPlacementZone
import com.tibetsound.lab.domain.comparator.BowlSetRoleInfo
import com.tibetsound.lab.domain.comparator.HarmonicComparator
import com.tibetsound.lab.domain.comparator.HarmonicSetDesignResult
import com.tibetsound.lab.dsp.AcousticAnalysisResult
import com.tibetsound.lab.dsp.AudioAnalyzerEngine
import com.tibetsound.lab.dsp.TuningReference
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin

enum class CertificateTemplate(val label: String, val shortLabel: String) {
    TECHNICAL_CLASSIC("Tecnico", "Tecnico"),
    BIOACOUSTIC_REPORT("Bioacustico & Radar", "Bioacustico"),
    OFFICIAL_CERTIFICATE("Pergamena", "Pergamena"),
    COMPLETE_REPORT("Report Completo", "Completo")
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
     * Genera il certificato acustico e organologico nel modello selezionato:
     * - [CertificateTemplate.TECHNICAL_CLASSIC]
     * - [CertificateTemplate.PARCHMENT_ARCHIVAL]
     * - [CertificateTemplate.BIOACOUSTIC_REPORT]
     */
    fun generateCertificate(
        bowl: SingingBowlEntity,
        outputPdfFile: File,
        template: CertificateTemplate = CertificateTemplate.TECHNICAL_CLASSIC,
        includePhoto: Boolean = true
    ): File {
        return when (template) {
            CertificateTemplate.TECHNICAL_CLASSIC -> generateTechnicalClassicCertificate(bowl, outputPdfFile, includePhoto)
            CertificateTemplate.BIOACOUSTIC_REPORT -> generateBioacousticRadarCertificate(bowl, outputPdfFile, includePhoto)
            CertificateTemplate.OFFICIAL_CERTIFICATE -> generateOfficialCertificate(bowl, outputPdfFile, includePhoto)
            CertificateTemplate.COMPLETE_REPORT -> generateCompleteTechnicalReport(bowl, outputPdfFile, includePhoto)
        }
    }

    private fun drawNotePitchCircle(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        rawNote: String
    ) {
        val upper = rawNote.uppercase(Locale.US)
        val isSharp = upper.contains("#") || upper.contains("♯")
        val cleanToken = upper
            .replace(Regex("""[0-9+\-. cents]+$"""), "")
            .replace("#", "").replace("♯", "").replace("B", "").trim()
        val fillCol: Int = when {
            cleanToken.startsWith("DO") || cleanToken == "C" -> Color.rgb(229, 57, 53)
            cleanToken.startsWith("RE") || cleanToken == "D" -> Color.rgb(251, 140, 0)
            cleanToken.startsWith("MI") || cleanToken == "E" -> Color.rgb(255, 235, 59)
            cleanToken.startsWith("FA") || cleanToken == "F" -> Color.rgb(102, 187, 106)
            cleanToken.startsWith("SOL") || cleanToken == "G" -> Color.rgb(227, 242, 253)
            cleanToken.startsWith("LA") || cleanToken == "A" -> Color.rgb(100, 181, 246)
            cleanToken.startsWith("SI") || cleanToken == "B" -> Color.rgb(236, 64, 122)
            else -> return
        }
        canvas.drawCircle(cx, cy, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillCol })
        canvas.drawCircle(cx, cy, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            strokeWidth = maxOf(0.85f, radius * 0.24f)
            style = Paint.Style.STROKE
        })
        if (isSharp) {
            canvas.drawCircle(cx, cy, radius * 0.36f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK })
        }
    }

    private fun resolveBioacoustic(bowl: SingingBowlEntity, primaryAc: AcousticAnalysisResult?): BioacousticProfile {
        val rep = bowl.qualityReport
        val existing = rep.bioacousticProfile
        if (primaryAc == null) return existing
        // Se i valori non sono quelli di default (55/55/55), usa quelli salvati, altrimenti calcolali al volo
        val isDefaultPlaceholder = existing.timbreWarmthScore < 0 ||
            existing.somaticVibrationScore < 0 ||
            existing.soundPenetrationScore < 0
        return if (!isDefaultPlaceholder) {
            existing
        } else {
            QualityScorer.computeBioacousticProfile(
                acoustic = primaryAc,
                diameterMm = bowl.diameterMm,
                weightGrams = bowl.weightGrams,
                totalScore = bowl.totalQualityScore,
                tier = rep.qualityTier
            )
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


    /** Prima foto leggibile della campana (predefinita), oppure null. */
    private fun loadFirstPhotoBitmap(bowl: SingingBowlEntity): Bitmap? {
        for (path in bowl.photoPaths.distinct()) {
            val bmp = decodePhotoForPdf(path, 1400)
            if (bmp != null) return bmp
        }
        return null
    }

    /** Fino a 2 foto leggibili della campana (per il report Bioacustico affiancato). */
    private fun loadUpToTwoPhotoBitmaps(bowl: SingingBowlEntity): List<Bitmap> {
        val result = mutableListOf<Bitmap>()
        for (path in bowl.photoPaths.distinct()) {
            val bmp = decodePhotoForPdf(path, 1400)
            if (bmp != null) {
                result.add(bmp)
                if (result.size >= 2) break
            }
        }
        return result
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
        val purityScore: Int? = report?.timbralPurityScore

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
        val hasPhoto = includePhoto && loadFirstPhotoBitmap(bowl) != null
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
            textSize = 17.5f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val pSubBrand = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkDark
            textSize = 7.6f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pDocTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkDark
            textSize = 10.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pSecTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkDark
            textSize = 8.8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pBody = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkDark
            textSize = 7.8f
        }
        val pBodyBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkDark
            textSize = 7.8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pMuted = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkMuted
            textSize = 7.2f
        }
        val pVerdictBody = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkDark
            textSize = 9.2f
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
        canvas.drawText("TIBETSOUND LAB", margin + 8f, curY + 15f, pBrand)
        canvas.drawText("LABORATORIO DI ANALISI ACUSTICA • PROTOCOLLO ROBERTO GRASSO", margin + 8f, curY + 26f, pSubBrand)
        canvas.drawText("CERTIFICATO DI ARCHIVIAZIONE & SCHEDA TECNICA", margin + 8f, curY + 40f, pDocTitle)
        canvas.drawText(
            "Archivio Collezione Campane Tibetane • Registro N. ${bowl.catalogCode}",
            margin + 8f,
            curY + 50f,
            pMuted
        )
        val metaRight = "Data: $dateStr • Diapason: ${tuningRef.label}"
        canvas.drawText(metaRight, pageWidth - margin - pMuted.measureText(metaRight) - 6f, curY + 50f, pMuted)
        curY += 58f
        canvas.drawLine(margin, curY, pageWidth - margin, curY, frameOuter)
        curY += 10f

        // --- RIQUADRO PUNTEGGIO GLOBALE E IDENTIFICAZIONE ---
        val sumH = 60f
        canvas.drawRect(margin, curY, pageWidth - margin, curY + sumH, pBoxBg)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + sumH, pBorder)
        canvas.drawText(
            truncate("ID ARCHIVIO: ${bowl.catalogCode}  •  CATEGORIA: ${bowl.bowlTypology.label} / ${bowl.ageCategory.label}", contentWidth - 16f, pBodyBold),
            margin + 10f, curY + 14f, pBodyBold
        )
        val tier = report?.qualityTier?.uppercase() ?: "QUALITÀ STANDARD"
        val strictLabel = report?.strictnessLevel?.label ?: "2. Professionale"
        canvas.drawText("PUNTEGGIO GLOBALE: ${bowl.totalQualityScore} / 100", margin + 10f, curY + 30f, pDocTitle)
        canvas.drawText("LIVELLO: $tier", margin + 10f, curY + 42f, pBodyBold)
        canvas.drawText("Taratura: $strictLabel", margin + 10f, curY + 53f, pMuted)

        val rightBoxX = margin + contentWidth * 0.54f
        val percLabel = if (perc != null) "PERCUSSIONE (A): Rilevata" else "PERCUSSIONE (A): --"
        val rimLabel = if (rim != null) "SFREGAMENTO (B): Rilevato" else "SFREGAMENTO (B): --"
        canvas.drawText(percLabel, rightBoxX, curY + 28f, pBodyBold)
        canvas.drawText(rimLabel, rightBoxX, curY + 40f, pBodyBold)
        canvas.drawText("Valutazione Combinata (A + B): ${bowl.totalQualityScore} / 100", rightBoxX, curY + 52f, pBodyBold)
        curY += sumH + 12f

        // --- DATI ORGANOLOGICI (più alti e ariosi) ---
        canvas.drawText("DATI ORGANOLOGICI DELLO STRUMENTO", margin, curY + 8f, pSecTitle)
        curY += 12f
        val orgH = 38f
        canvas.drawRect(margin, curY, pageWidth - margin, curY + orgH, pBoxBg)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + orgH, pBorder)
        canvas.drawText(
            "Diametro: ${fmt1(bowl.diameterMm)} mm   |   Peso: ${fmt0(bowl.weightGrams)} g   |   Altezza: ${fmt1(bowl.heightMm)} mm   |   Bordo: ${fmt1(bowl.rimThicknessMm)} mm",
            margin + 10f, curY + 15f, pBody
        )
        canvas.drawText(
            truncate("Lega: ${bowl.alloyType.label}   |   Manifattura: ${bowl.craftsmanshipType.label}   |   Origine: ${bowl.originRegion}", contentWidth - 20f, pBody),
            margin + 10f, curY + 29f, pBody
        )
        curY += orgH + 11f

        // --- PROFILO BIOACUSTICO & TIMBRICO (più alto e con caratteri ingranditi) ---
        val bioParch = resolveBioacoustic(bowl, primary)
        canvas.drawText("PROFILO BIOACUSTICO & TIMBRICO", margin, curY + 8f, pSecTitle)
        curY += 12f
        val bioBoxH = 52f
        canvas.drawRect(margin, curY, pageWidth - margin, curY + bioBoxH, pBoxBg)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + bioBoxH, pBorder)
        canvas.drawText(
            "Calore Timbrico: ${bioParch.timbreWarmthScore} / 100 (${bioParch.warmthCategory})",
            margin + 10f,
            curY + 15f,
            pBodyBold
        )
        drawWarmthGradientBar(canvas, margin + 235f, curY + 7.5f, contentWidth - 247f, 8.0f, bioParch.timbreWarmthScore)
        val colHalf = (contentWidth - 20f) / 2f
        canvas.drawText(
            "Vibrazione Somatica: ${bioParch.somaticVibrationScore} / 100 (${bioParch.vibrationTier})",
            margin + 10f,
            curY + 33f,
            pBodyBold
        )
        canvas.drawText(
            truncate(bioParch.vibrationDescription, colHalf - 8f, pMuted),
            margin + 10f,
            curY + 44f,
            pMuted
        )
        canvas.drawText(
            "Penetrazione Sonora: ${bioParch.soundPenetrationScore} / 100 (${bioParch.penetrationTier})",
            margin + 10f + colHalf + 10f,
            curY + 33f,
            pBodyBold
        )
        canvas.drawText(
            truncate(bioParch.penetrationDescription, colHalf - 8f, pMuted),
            margin + 10f + colHalf + 10f,
            curY + 44f,
            pMuted
        )
        curY += bioBoxH + 11f

        // --- CARATTERISTICHE ACUSTICHE PRINCIPALI (SCALA 0 - 10) ---
        canvas.drawText("CARATTERISTICHE ACUSTICHE PRINCIPALI (Scala 0 – 10)", margin, curY + 8f, pSecTitle)
        curY += 13f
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
            val by = curY + row * 21f
            canvas.drawText("$label: ${fmt1(score10)} / 10", bx, by + 8f, pBodyBold)
            val barTop = by + 11.5f
            canvas.drawRect(bx, barTop, bx + colW, barTop + 6.0f, Paint().apply { color = Color.rgb(228, 221, 205) })
            canvas.drawRect(bx, barTop, bx + colW * (score10 / 10.0).toFloat(), barTop + 6.0f, Paint().apply { color = barCol })
        }
        curY += 68f

        // --- MISURE STRUMENTALI ANALITICHE ---
        canvas.drawText("MISURE STRUMENTALI ANALITICHE", margin, curY + 8f, pSecTitle)
        curY += 12f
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

        val tblRowH = 15.8f
        val splitX = margin + contentWidth * 0.48f
        canvas.drawRect(margin, curY, pageWidth - margin, curY + tblRowH, pBoxBg)
        canvas.drawText("Parametro", margin + 8f, curY + 11f, pBodyBold)
        canvas.drawText("Valore Misurato", splitX + 8f, curY + 11f, pBodyBold)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + tblRowH, pBorder)
        curY += tblRowH

        rows.forEachIndexed { idx, (k, v) ->
            if (idx % 2 == 1) canvas.drawRect(margin, curY, pageWidth - margin, curY + tblRowH, pAltBg)
            canvas.drawText(k, margin + 8f, curY + 11f, pBody)
            canvas.drawText(v, splitX + 8f, curY + 11f, pBodyBold)
            canvas.drawRect(margin, curY, pageWidth - margin, curY + tblRowH, pBorder)
            curY += tblRowH
        }
        curY += 12f

        // --- PROFILO SPETTRALE E GRAFICI ACUSTICI ---
        if (primary != null) {
            canvas.drawText("PROFILO SPETTRALE E GRAFICI ACUSTICI", margin, curY + 8f, pSecTitle)
            curY += 12f
            val gGap = 8f
            val gW = (contentWidth - gGap * 2f) / 3f
            val gH = 72f
            drawMiniSpectrumBox(canvas, margin, curY, gW, gH, primary, pBorder)
            drawMiniWaveBox(canvas, margin + gW + gGap, curY, gW, gH, primary.optimalSnapshot.stabilizedWaveform, pBorder)
            drawMiniDecayBox(canvas, margin + (gW + gGap) * 2f, curY, gW, gH, primary, pBorder)
            curY += gH + 12f
        }

        // --- VERDETTO TECNICO & DIAGNOSI (carattere più grande e ampio respiro; foto spostata su Pagina 2) ---
        canvas.drawText("VERDETTO TECNICO & DIAGNOSI", margin, curY + 8f, pSecTitle)
        curY += 12f
        val footY = pageHeight - 38f
        val diagText = report?.fullDiagnosisItalian?.takeIf { it.isNotBlank() }
            ?: "Analisi acustica e organologica eseguita tramite rilevazione spettrale FFT e decadimento energetico."
        val availVerdictH = (footY - 18f - curY).coerceAtLeast(64f)
        val maxVerdictLines = ((availVerdictH - 14f) / 13.0f).toInt().coerceIn(4, 7)
        val diagLines = wrapText(diagText, contentWidth - 20f, pVerdictBody).take(maxVerdictLines)
        val diagBoxH = maxOf((diagLines.size * 13.0f) + 16f, availVerdictH.coerceAtMost(108f))
        canvas.drawRect(margin, curY, pageWidth - margin, curY + diagBoxH, pBoxBg)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + diagBoxH, pBorder)
        var dy = curY + 15.5f
        for (line in diagLines) {
            canvas.drawText(line, margin + 10f, dy, pVerdictBody)
            dy += 13.0f
        }

        // --- PIÈ DI PAGINA: DEDICA & FIRMA ---
        canvas.drawLine(margin, footY - 12f, pageWidth - margin, footY - 12f, pBorder)
        canvas.drawText("Dedicato al Maestro Thonla Sonam •", margin + 4f, footY, pBodyBold)
        canvas.drawText("Per la diffusione della consapevolezza del suono.", margin + 4f, footY + 11f, pMuted)

        val signX = pageWidth - margin - 185f
        canvas.drawText("FIRMA DEL PERITO ACUSTICO:", signX, footY, pBodyBold)
        canvas.drawText("Roberto Grasso  _____________________", signX, footY + 13f, pBody)

        pdfDocument.finishPage(page)
        if (hasPhoto) {
            appendPhotoPage(pdfDocument, bowl, 2, pageWidth, pageHeight, true)
        }
        outputPdfFile.parentFile?.mkdirs()
        FileOutputStream(outputPdfFile).use { out ->
            pdfDocument.writeTo(out)
        }
        pdfDocument.close()
        return outputPdfFile
    }

    /**
     * 1D. NUOVO MODELLO "CERTIFICATO" — LAYOUT DEDICATO CON FOTO NEL BOX PUNTEGGIO,
     * SCALA TEMPERATURA TIMBRICA CHIARA SOTTO LA RILEVAZIONE A SINISTRA E
     * VIBRAZIONE SOMATICA / PENETRAZIONE DEL SUONO IMPILATE A DESTRA.
     */
    private fun generateOfficialCertificate(
        bowl: SingingBowlEntity,
        outputPdfFile: File,
        includePhoto: Boolean = true
    ): File {
        val photoBmp: Bitmap? = if (includePhoto) loadFirstPhotoBitmap(bowl) else null
        val pageWidth = 595
        val pageHeight = 842
        val margin = 24f
        val contentWidth = pageWidth - (margin * 2f)

        val colorParchment = Color.rgb(248, 240, 222)
        val colorCreamBox = Color.rgb(242, 231, 206)
        val colorHighlightRow = Color.rgb(235, 220, 184)
        val colorGoldFrame = Color.rgb(168, 126, 48)
        val colorGoldDark = Color.rgb(108, 76, 22)
        val colorInkDark = Color.rgb(34, 28, 20)
        val colorInkMuted = Color.rgb(104, 92, 74)
        val colorRowAlt = Color.rgb(238, 227, 202)

        val pdfDocument = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = pdfDocument.startPage(pageInfo)
        val canvas = page.canvas

        // Sfondo pergamena antica con doppia cornice e decorazioni angolari
        canvas.drawRect(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat(), Paint().apply { color = colorParchment })
        val frameOuter = Paint().apply {
            color = colorGoldFrame
            strokeWidth = 2.0f
            style = Paint.Style.STROKE
        }
        val frameInner = Paint().apply {
            color = colorGoldFrame
            strokeWidth = 0.8f
            style = Paint.Style.STROKE
        }
        canvas.drawRect(13f, 13f, pageWidth - 13f, pageHeight - 13f, frameOuter)
        canvas.drawRect(17.5f, 17.5f, pageWidth - 17.5f, pageHeight - 17.5f, frameInner)
        // Fregi angolari geometrici
        val cornerLen = 14f
        val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorGoldDark
            strokeWidth = 1.6f
            style = Paint.Style.STROKE
        }
        listOf(
            Pair(13f, 13f) to Pair(1f, 1f),
            Pair(pageWidth - 13f, 13f) to Pair(-1f, 1f),
            Pair(13f, pageHeight - 13f) to Pair(1f, -1f),
            Pair(pageWidth - 13f, pageHeight - 13f) to Pair(-1f, -1f)
        ).forEach { (pt, dir) ->
            val (cx, cy) = pt
            val (dx, dy) = dir
            canvas.drawRect(
                minOf(cx, cx + dx * cornerLen),
                minOf(cy, cy + dy * cornerLen),
                maxOf(cx, cx + dx * cornerLen),
                maxOf(cy, cy + dy * cornerLen),
                cornerPaint
            )
        }

        val pBrand = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorGoldDark
            textSize = 18.0f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val pSubBrand = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkDark
            textSize = 7.6f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val pDocTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkDark
            textSize = 11.2f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val pDocSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkMuted
            textSize = 7.2f
            textAlign = Paint.Align.CENTER
        }
        val pSecTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorGoldDark
            textSize = 8.9f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pBody = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkDark
            textSize = 7.8f
        }
        val pBodyBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkDark
            textSize = 7.8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pHighlight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorGoldDark
            textSize = 8.4f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pBowlName = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkDark
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val pMuted = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkMuted
            textSize = 7.0f
        }
        val pVerdictBody = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkDark
            textSize = 8.8f
        }
        val pBoxBg = Paint().apply { color = colorCreamBox }
        val pHighlightBg = Paint().apply { color = colorHighlightRow }
        val pAltBg = Paint().apply { color = colorRowAlt }
        val pBorder = Paint().apply {
            color = colorGoldFrame
            strokeWidth = 0.75f
            style = Paint.Style.STROKE
        }

        val dateStr = SimpleDateFormat("dd MMMM yyyy", Locale.ITALY).format(Date())
        val perc = bowl.percussionAnalysis
        val rim = bowl.rimmingAnalysis
        val primary = perc ?: rim
        val tuningRef = primary?.preferredReference ?: TuningReference.HZ_432
        val report = bowl.qualityReport

        // --- TESTATA CENTRATA STILE PERGAMENA ---
        var curY = margin + 4f
        canvas.drawText("TIBETSOUND LAB • LABORATORIO DI ANALISI ACUSTICA", pageWidth / 2f, curY + 15f, pBrand)
        canvas.drawText("PROTOCOLLO ROBERTO GRASSO", pageWidth / 2f, curY + 25.5f, pSubBrand)
        canvas.drawText("CERTIFICATO PERGAMENA • SCHEDA DI ARCHIVIAZIONE E ANALISI ACUSTICA", pageWidth / 2f, curY + 41f, pDocTitle)
        canvas.drawText(
            "Registro Archivio Collezione Campane Tibetane • N. ${bowl.catalogCode} • Data: $dateStr • Diapason: ${tuningRef.label}",
            pageWidth / 2f,
            curY + 51.5f,
            pDocSub
        )
        curY += 59f
        canvas.drawLine(margin, curY, pageWidth - margin, curY, frameOuter)
        curY += 9f

        // --- 1. BOX INTESTAZIONE CON FOTO A SINISTRA E NOME STRUMENTO IN EVIDENZA A DESTRA ---
        val sumH = 82f
        canvas.drawRect(margin, curY, pageWidth - margin, curY + sumH, pBoxBg)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + sumH, pBorder)

        val infoStartX: Float
        if (photoBmp != null) {
            val photoW = 92f
            val photoH = sumH - 12f
            val pRect = RectF(margin + 6f, curY + 6f, margin + 6f + photoW, curY + 6f + photoH)
            drawBitmapCenterCrop(canvas, photoBmp, pRect)
            canvas.drawRect(pRect, Paint().apply { color = colorGoldDark; strokeWidth = 1.2f; style = Paint.Style.STROKE })
            infoStartX = margin + photoW + 18f
        } else {
            infoStartX = margin + 12f
        }
        val infoW = (pageWidth - margin - 10f) - infoStartX
        canvas.drawText("NOME STRUMENTO:", infoStartX, curY + 14f, pMuted)
        canvas.drawText(truncate(bowl.name.uppercase(Locale.ITALY), infoW, pBowlName), infoStartX, curY + 28f, pBowlName)
        canvas.drawText(
            truncate("Modello / Tipologia: ${bowl.bowlTypology.label} (${bowl.ageCategory.label})  •  ID: ${bowl.catalogCode}", infoW, pBody),
            infoStartX, curY + 41f, pBody
        )
        val tier = report?.qualityTier?.uppercase() ?: "QUALITÀ STANDARD"
        val strictLabel = report?.strictnessLevel?.label ?: "2. Professionale"
        canvas.drawText(
            "PUNTEGGIO GLOBALE: ${bowl.totalQualityScore} / 100  •  LIVELLO: $tier",
            infoStartX, curY + 55f, pBodyBold
        )
        val percLabel = if (perc != null) "Rilevata" else "--"
        val rimLabel = if (rim != null) "Rilevato" else "--"
        canvas.drawText(
            "Taratura: $strictLabel  •  Percussione (A): $percLabel  •  Sfregamento (B): $rimLabel",
            infoStartX, curY + 68f, pMuted
        )
        curY += sumH + 9f

        // --- 2. DATI ORGANOLOGICI ---
        canvas.drawText("1. DATI ORGANOLOGICI DELLO STRUMENTO", margin, curY + 8f, pSecTitle)
        curY += 11.5f
        val orgH = 38f
        canvas.drawRect(margin, curY, pageWidth - margin, curY + orgH, pBoxBg)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + orgH, pBorder)
        canvas.drawText(
            "Diametro: ${fmt1(bowl.diameterMm)} mm   |   Peso: ${fmt0(bowl.weightGrams)} g   |   Altezza: ${fmt1(bowl.heightMm)} mm   |   Bordo: ${fmt1(bowl.rimThicknessMm)} mm",
            margin + 10f, curY + 14.5f, pBody
        )
        canvas.drawText(
            truncate("Lega: ${bowl.alloyType.label}   |   Manifattura: ${bowl.craftsmanshipType.label}   |   Origine: ${bowl.originRegion}", contentWidth - 20f, pBody),
            margin + 10f, curY + 29f, pBody
        )
        curY += orgH + 9f

        // --- 3. PROFILO BIOACUSTICO & TIMBRICO (Freddo a sinistra -> Caldo a destra) ---
        val bioCert = resolveBioacoustic(bowl, primary)
        canvas.drawText("2. PROFILO BIOACUSTICO & TIMBRICO", margin, curY + 8f, pSecTitle)
        curY += 11.5f
        val bioBoxH = 68f
        canvas.drawRect(margin, curY, pageWidth - margin, curY + bioBoxH, pBoxBg)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + bioBoxH, pBorder)

        canvas.drawText(
            "CALORE TIMBRICO: ${bioCert.timbreWarmthScore} / 100 (${bioCert.warmthCategory})",
            margin + 10f, curY + 15f, pBodyBold
        )
        val pScaleLbl = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInkMuted
            textSize = 6.3f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val barLeft = margin + 10f
        val barW = contentWidth - 20f
        canvas.drawText("FREDDO / CRISTALLINO", barLeft, curY + 26f, pScaleLbl)
        val wRightLbl = "CALDO / AVVOLGENTE"
        canvas.drawText(wRightLbl, barLeft + barW - pScaleLbl.measureText(wRightLbl), curY + 26f, pScaleLbl)

        drawClearTimbreTemperatureBar(
            canvas = canvas,
            left = barLeft,
            top = curY + 29.5f,
            width = barW,
            height = 11.5f,
            score0to100 = bioCert.timbreWarmthScore
        )

        val colHalf = (contentWidth - 20f) / 2f
        canvas.drawText(
            "Vibrazione Somatica: ${bioCert.somaticVibrationScore} / 100 (${bioCert.vibrationTier})",
            margin + 10f, curY + 56f, pBodyBold
        )
        canvas.drawText(
            "Penetrazione Sonora: ${bioCert.soundPenetrationScore} / 100 (${bioCert.penetrationTier})",
            margin + 10f + colHalf + 10f, curY + 56f, pBodyBold
        )
        curY += bioBoxH + 9f

        // --- 4. CARATTERISTICHE ACUSTICHE PRINCIPALI (SCALA 0 - 10) ---
        canvas.drawText("3. CARATTERISTICHE ACUSTICHE PRINCIPALI (Scala 0 – 10)", margin, curY + 8f, pSecTitle)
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
            Triple("Durata / Sustain", sSust, Color.rgb(198, 138, 32)),
            Triple("Potenza del Suono", sPot, Color.rgb(194, 92, 62)),
            Triple("Struttura Armonica", sArm, Color.rgb(42, 130, 136))
        )
        val colW = (contentWidth - 16f) / 2f
        bars.forEachIndexed { idx, (label, score10, barCol) ->
            val col = idx % 2
            val row = idx / 2
            val bx = margin + col * (colW + 16f)
            val by = curY + row * 19f
            canvas.drawText("$label: ${fmt1(score10)} / 10", bx, by + 7.5f, pBodyBold)
            val barTop = by + 10.5f
            canvas.drawRect(bx, barTop, bx + colW, barTop + 5.6f, Paint().apply { color = Color.rgb(220, 209, 185) })
            canvas.drawRect(bx, barTop, bx + colW * (score10 / 10.0).toFloat(), barTop + 5.6f, Paint().apply { color = barCol })
        }
        curY += 62f

        // --- 5. TABELLA MISURE STRUMENTALI ANALITICHE (F0 e F1 EVIDENZIATE IN BANDA ORO) ---
        canvas.drawText("4. TABELLA MISURE STRUMENTALI ANALITICHE", margin, curY + 8f, pSecTitle)
        curY += 11.5f
        val f0 = primary?.fundamentalHz ?: 0.0
        val f1 = primary?.secondaryHz ?: 0.0
        val f2 = primary?.tertiaryHz ?: 0.0
        val f0Note = AudioAnalyzerEngine.formatFrequencyAsNote(f0, tuningRef)
        val f1Note = AudioAnalyzerEngine.formatFrequencyAsNote(f1, tuningRef)
        val ratioStr = if (f0 > 0.0 && f1 > 0.0) "${fmt2(f1 / f0)}x" else "--"
        val qFactor = if (primary != null) 27.3 * maxOf(f0, 40.0) * (maxOf(primary.sustainT20Sec, 0.5) / 20.0) else 0.0

        // Bande evidenziate per Frequenza Base (F0) e Frequenza Armonica (F1)
        val hlRowH = 19.5f
        canvas.drawRect(margin, curY, pageWidth - margin, curY + hlRowH, pHighlightBg)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + hlRowH, pBorder)
        canvas.drawText(
            "• FREQUENZA BASE (F0 - HUM):  ${if (f0 > 0) "${fmt2(f0)} Hz (Nota: $f0Note)" else "--"}",
            margin + 8f, curY + 13f, pHighlight
        )
        curY += hlRowH

        canvas.drawRect(margin, curY, pageWidth - margin, curY + hlRowH, pHighlightBg)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + hlRowH, pBorder)
        canvas.drawText(
            "• FREQUENZA ARMONICA (F1 - PRIME):  ${if (f1 > 0) "${fmt2(f1)} Hz (Nota: $f1Note)" else "--"}   •   Rapporto: $ratioStr",
            margin + 8f, curY + 13f, pHighlight
        )
        curY += hlRowH

        val rows = listOf(
            "Terza Frequenza (Tierce - F2)" to if (f2 > 0) "${fmt2(f2)} Hz" else "--",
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
        rows.forEachIndexed { idx, (k, v) ->
            if (idx % 2 == 1) canvas.drawRect(margin, curY, pageWidth - margin, curY + tblRowH, pAltBg)
            canvas.drawText(k, margin + 8f, curY + 10f, pBody)
            canvas.drawText(v, splitX + 8f, curY + 10f, pBodyBold)
            canvas.drawRect(margin, curY, pageWidth - margin, curY + tblRowH, pBorder)
            curY += tblRowH
        }
        curY += 10f

        // --- 6. PROFILO SPETTRALE E GRAFICI ACUSTICI ---
        if (primary != null) {
            canvas.drawText("5. PROFILO SPETTRALE E GRAFICI ACUSTICI", margin, curY + 8f, pSecTitle)
            curY += 11.5f
            val gGap = 8f
            val gW = (contentWidth - gGap * 2f) / 3f
            val gH = 64f
            drawMiniSpectrumBox(canvas, margin, curY, gW, gH, primary, pBorder)
            drawMiniWaveBox(canvas, margin + gW + gGap, curY, gW, gH, primary.optimalSnapshot.stabilizedWaveform, pBorder)
            drawMiniDecayBox(canvas, margin + (gW + gGap) * 2f, curY, gW, gH, primary, pBorder)
            curY += gH + 10f
        }

        // --- 7. VERDETTO TECNICO & DIAGNOSI ---
        canvas.drawText("6. VERDETTO TECNICO & DIAGNOSI", margin, curY + 8f, pSecTitle)
        curY += 11.5f
        val footY = pageHeight - 36f
        val diagText = report?.fullDiagnosisItalian?.takeIf { it.isNotBlank() }
            ?: "Analisi acustica e organologica eseguita tramite rilevazione spettrale FFT e decadimento energetico."
        val availVerdictH = (footY - 16f - curY).coerceAtLeast(52f)
        val maxVerdictLines = ((availVerdictH - 12f) / 12.0f).toInt().coerceIn(3, 6)
        val diagLines = wrapText(diagText, contentWidth - 20f, pVerdictBody).take(maxVerdictLines)
        val diagBoxH = maxOf((diagLines.size * 12.0f) + 14f, availVerdictH.coerceAtMost(84f))
        canvas.drawRect(margin, curY, pageWidth - margin, curY + diagBoxH, pBoxBg)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + diagBoxH, pBorder)
        var dy = curY + 14f
        for (line in diagLines) {
            canvas.drawText(line, margin + 10f, dy, pVerdictBody)
            dy += 12.0f
        }

        // --- PIÈ DI PAGINA (SENZA DEDICA AL MAESTRO THONLA SONAM) ---
        canvas.drawLine(margin, footY - 12f, pageWidth - margin, footY - 12f, pBorder)
        canvas.drawText("TibetSound Lab — Certificato Pergamena Ufficiale", margin + 4f, footY, pBodyBold)
        canvas.drawText("Archivio Strumentale • ${bowl.catalogCode}", margin + 4f, footY + 10f, pMuted)

        val signX = pageWidth - margin - 185f
        canvas.drawText("FIRMA DEL PERITO ACUSTICO:", signX, footY, pBodyBold)
        canvas.drawText("Roberto Grasso  _____________________", signX, footY + 12f, pBody)

        pdfDocument.finishPage(page)
        outputPdfFile.parentFile?.mkdirs()
        FileOutputStream(outputPdfFile).use { out ->
            pdfDocument.writeTo(out)
        }
        pdfDocument.close()
        return outputPdfFile
    }

    /** Scala chiara della temperatura timbrica: FREDDO (sinistra, azzurro) -> CALDO (destra, ambra/rosso). */
    private fun drawClearTimbreTemperatureBar(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        score0to100: Int
    ) {
        val steps = 64
        val sw = width / steps
        val p = Paint()
        for (i in 0 until steps) {
            val t = i.toFloat() / (steps - 1)
            val color = if (t < 0.5f) {
                val u = t / 0.5f
                Color.rgb(
                    (74 + (238 - 74) * u).toInt(),
                    (168 + (226 - 168) * u).toInt(),
                    (222 + (178 - 222) * u).toInt()
                )
            } else {
                val u = (t - 0.5f) / 0.5f
                Color.rgb(
                    (238 + (212 - 238) * u).toInt(),
                    (226 + (86 - 226) * u).toInt(),
                    (178 + (42 - 178) * u).toInt()
                )
            }
            p.color = color
            canvas.drawRect(left + i * sw, top, left + (i + 1) * sw + 0.4f, top + height, p)
        }
        canvas.drawRoundRect(
            RectF(left, top, left + width, top + height),
            3f,
            3f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(148, 108, 36)
                strokeWidth = 0.85f
                style = Paint.Style.STROKE
            }
        )
        for (pct in listOf(0.25f, 0.50f, 0.75f)) {
            val tx = left + width * pct
            canvas.drawLine(tx, top, tx, top + height, Paint().apply {
                color = Color.argb(95, 70, 62, 48)
                strokeWidth = 0.65f
            })
        }
        val mx = left + width * (score0to100.coerceIn(0, 100) / 100f)
        canvas.drawLine(mx, top - 2f, mx, top + height + 2f, Paint().apply {
            color = Color.rgb(34, 28, 20)
            strokeWidth = 1.6f
        })
        canvas.drawCircle(mx, top + height / 2f, 3.8f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(108, 76, 22)
        })
        canvas.drawCircle(mx, top + height / 2f, 1.7f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
        })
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
        val cardRect = RectF(left, top, left + width, top + height)
        canvas.drawRoundRect(cardRect, 4f, 4f, Paint().apply { color = Color.WHITE })
        canvas.drawRoundRect(cardRect, 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderPaint.color
            strokeWidth = 0.8f
            style = Paint.Style.STROKE
        })

        val tPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorObsidian
            textSize = 6.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("SPETTRO FFT (Log: 40–1200 Hz)", left + width / 2f, top + 8.5f, tPaint)

        val pLeft = left + 16.5f
        val pRight = left + width - 5.5f
        val pTop = top + 13.5f
        val pBottom = top + height - 10.5f
        val pW = (pRight - pLeft).coerceAtLeast(10f)
        val pH = (pBottom - pTop).coerceAtLeast(8f)

        val yAxisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 4.9f
            textAlign = Paint.Align.RIGHT
        }
        val gridMajor = Paint().apply {
            color = Color.rgb(224, 228, 232)
            strokeWidth = 0.5f
        }
        val gridMinor = Paint().apply {
            color = Color.rgb(238, 241, 244)
            strokeWidth = 0.4f
        }
        for (yVal in listOf(0, 20, 40, 60, 80)) {
            val gy = pBottom - (yVal / 80f) * pH
            canvas.drawLine(pLeft, gy, pRight, gy, gridMajor)
            canvas.drawText("$yVal", pLeft - 2.5f, gy + 1.7f, yAxisPaint)
        }

        val viewLogMin = ln(35.0)
        val viewLogMax = ln(1200.0)
        val srcLogMin = ln(35.0)
        val srcLogMax = ln(6500.0)
        val majorFreqs = setOf(40.0, 200.0, 500.0, 1000.0)
        val minorFreqs = listOf(40.0, 50.0, 60.0, 70.0, 80.0, 90.0, 100.0, 150.0, 200.0, 300.0, 400.0, 500.0, 600.0, 700.0, 800.0, 900.0, 1000.0)
        val xAxisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 5.0f
            textAlign = Paint.Align.CENTER
        }
        for (mf in minorFreqs) {
            val gx = pLeft + (((ln(mf) - viewLogMin) / (viewLogMax - viewLogMin)).toFloat().coerceIn(0f, 1f) * pW)
            val isMaj = mf in majorFreqs
            canvas.drawLine(gx, pTop, gx, pBottom, if (isMaj) gridMajor else gridMinor)
            if (isMaj) {
                canvas.drawText(fmt0(mf), gx, top + height - 2.5f, xAxisPaint)
            }
        }

        val pts = ac.spectrumDisplayPoints.ifEmpty { ac.optimalSnapshot.spectrumPoints }
        val curveColor = Color.rgb(29, 63, 92)
        if (pts.size >= 2) {
            val path = Path()
            val samples = 130
            for (i in 0 until samples) {
                val t = i.toDouble() / (samples - 1)
                val freq = exp(viewLogMin + (viewLogMax - viewLogMin) * t)
                val srcNorm = ((ln(freq) - srcLogMin) / (srcLogMax - srcLogMin)).coerceIn(0.0, 1.0)
                val exactIdx = srcNorm * (pts.size - 1)
                val i0 = exactIdx.toInt().coerceIn(0, pts.size - 2)
                val frac = (exactIdx - i0).toFloat()
                val amp = (pts[i0] * (1f - frac) + pts[i0 + 1] * frac).coerceIn(0f, 1f)
                val yScaled = (amp * 76f).coerceIn(0f, 78f)
                val x = pLeft + (t * pW).toFloat()
                val y = pBottom - (yScaled / 80f) * pH
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = curveColor
                strokeWidth = 1.3f
                style = Paint.Style.STROKE
            })
        }

        val peakLblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorObsidian
            textSize = 5.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.LEFT
        }
        if (ac.fundamentalHz in 35.0..1200.0) {
            val fx = pLeft + (((ln(ac.fundamentalHz) - viewLogMin) / (viewLogMax - viewLogMin)).toFloat().coerceIn(0f, 1f) * pW)
            val fy = pTop + pH * 0.22f
            canvas.drawLine(fx, fy, fx, pBottom, Paint().apply {
                color = curveColor
                strokeWidth = 0.8f
            })
            canvas.drawCircle(fx, fy, 1.9f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = curveColor })
            canvas.drawText("F0 (${fmt1(ac.fundamentalHz)} Hz)", (fx + 2.5f).coerceAtMost(pRight - 40f), fy - 2.5f, peakLblPaint)
        }
        if (ac.secondaryHz in 35.0..1200.0) {
            val f1x = pLeft + (((ln(ac.secondaryHz) - viewLogMin) / (viewLogMax - viewLogMin)).toFloat().coerceIn(0f, 1f) * pW)
            val f1y = pTop + pH * 0.42f
            canvas.drawCircle(f1x, f1y, 1.7f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = curveColor })
            canvas.drawText("F1 (${fmt1(ac.secondaryHz)} Hz)", (f1x - 16f).coerceIn(pLeft + 2f, pRight - 42f), f1y - 3.0f, peakLblPaint)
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
        val cardRect = RectF(left, top, left + width, top + height)
        canvas.drawRoundRect(cardRect, 4f, 4f, Paint().apply { color = Color.WHITE })
        canvas.drawRoundRect(cardRect, 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderPaint.color
            strokeWidth = 0.8f
            style = Paint.Style.STROKE
        })

        val tPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorObsidian
            textSize = 6.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("FORMA D'ONDA (3 CICLI LOCKED)", left + width / 2f, top + 8.5f, tPaint)

        val pLeft = left + 8f
        val pRight = left + width - 8f
        val pTop = top + 13.5f
        val pBottom = top + height - 10.5f
        val midY = (pTop + pBottom) / 2f
        val halfH = (pBottom - pTop) / 2f
        val w = (pRight - pLeft).coerceAtLeast(10f)

        val gridMajor = Paint().apply {
            color = Color.rgb(224, 228, 232)
            strokeWidth = 0.5f
        }
        val gridMinor = Paint().apply {
            color = Color.rgb(238, 241, 244)
            strokeWidth = 0.45f
        }
        for (frac in listOf(0.15f, 0.35f, 0.7f, 0.9f)) {
            val gy = pTop + (pBottom - pTop) * frac
            canvas.drawLine(pLeft, gy, pRight, gy, gridMajor)
        }
        for (sIdx in 1..5) {
            val gx = pLeft + w * (sIdx / 6f)
            canvas.drawLine(gx, pTop, gx, pBottom, gridMinor)
        }
        canvas.drawLine(pLeft, midY, pRight, midY, Paint().apply {
            color = Color.rgb(156, 164, 172)
            strokeWidth = 0.75f
        })

        if (waveform.size >= 2) {
            val path = Path()
            for (i in waveform.indices) {
                val x = pLeft + w * i / (waveform.size - 1)
                val y = midY - (waveform[i].coerceIn(-1f, 1f) * halfH * 0.86f)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(29, 63, 92)
                strokeWidth = 1.4f
                style = Paint.Style.STROKE
            })
        }

        val timeTicks = listOf("0", "0.05", "0.1", "0.15", "0.2", "0.25", "0.3")
        val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 5.0f
            textAlign = Paint.Align.CENTER
        }
        timeTicks.forEachIndexed { idx, lbl ->
            val tx = pLeft + w * (idx.toFloat() / (timeTicks.size - 1))
            timePaint.textAlign = when (idx) {
                0 -> Paint.Align.LEFT
                timeTicks.lastIndex -> Paint.Align.RIGHT
                else -> Paint.Align.CENTER
            }
            canvas.drawText(lbl, tx, top + height - 2.5f, timePaint)
        }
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
        val cardRect = RectF(left, top, left + width, top + height)
        canvas.drawRoundRect(cardRect, 4f, 4f, Paint().apply { color = Color.WHITE })
        canvas.drawRoundRect(cardRect, 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderPaint.color
            strokeWidth = 0.8f
            style = Paint.Style.STROKE
        })

        val tPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorObsidian
            textSize = 6.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("CURVA SUSTAIN (dB / SCHROEDER)", left + width / 2f, top + 8.5f, tPaint)

        val pLeft = left + 20.5f
        val pRight = left + width - 7.5f
        val pTop = top + 13.5f
        val pBottom = top + height - 10.5f
        val pW = (pRight - pLeft).coerceAtLeast(10f)
        val pH = (pBottom - pTop).coerceAtLeast(8f)

        val dbAxisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 4.6f
            textAlign = Paint.Align.RIGHT
        }
        val gridMajor = Paint().apply {
            color = Color.rgb(224, 228, 232)
            strokeWidth = 0.5f
        }
        val gridMinor = Paint().apply {
            color = Color.rgb(238, 241, 244)
            strokeWidth = 0.4f
        }
        for (dbVal in 0 downTo -70 step 10) {
            val gy = pTop + ((-dbVal) / 70f) * pH
            canvas.drawLine(pLeft, gy, pRight, gy, if (dbVal % 20 == 0) gridMajor else gridMinor)
            canvas.drawText("$dbVal dB", pLeft - 2.5f, gy + 1.6f, dbAxisPaint)
        }
        for (pIdx in 1..4) {
            val gx = pLeft + pW * (pIdx / 5f)
            canvas.drawLine(gx, pTop, gx, pBottom, gridMinor)
        }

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
                color = Color.rgb(29, 63, 92)
                strokeWidth = 1.4f
                style = Paint.Style.STROKE
            })
        }

        // Valori rilevati dall'analisi tecnica integrati dentro il grafico Sustain
        val infoTxt = "T20: ${fmt1(ac.sustainT20Sec)}s • RT60: ${fmt1(ac.sustainRt60Sec)}s • EDT: ${fmt1(ac.schroederEdtSec)}s"
        val pInfo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorObsidian
            textSize = 5.1f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val bw = (pInfo.measureText(infoTxt) + 7f).coerceAtMost(pW - 4f)
        val bx1 = pLeft + 2f
        val bx2 = (bx1 + bw).coerceAtMost(pRight - 2f)
        val by2 = pBottom - 2f
        val by1 = (by2 - 10.0f).coerceAtLeast(pTop + 2f)
        val badgeRect = RectF(bx1, by1, bx2, by2)
        canvas.drawRoundRect(badgeRect, 2.5f, 2.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(250, 247, 239)
        })
        canvas.drawRoundRect(badgeRect, 2.5f, 2.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorGold
            strokeWidth = 0.6f
            style = Paint.Style.STROKE
        })
        canvas.drawText(truncate(infoTxt, badgeRect.width() - 4f, pInfo), badgeRect.centerX(), by1 + 7.2f, pInfo)

        val pctTicks = listOf("0%", "20%", "40%", "60%", "80%", "100%")
        val pctPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 4.9f
            textAlign = Paint.Align.CENTER
        }
        pctTicks.forEachIndexed { idx, lbl ->
            val px = pLeft + pW * (idx.toFloat() / (pctTicks.size - 1))
            pctPaint.textAlign = when (idx) {
                0 -> Paint.Align.LEFT
                pctTicks.lastIndex -> Paint.Align.RIGHT
                else -> Paint.Align.CENTER
            }
            canvas.drawText(lbl, px, top + height - 2.5f, pctPaint)
        }
    }

    /**
     * 1C. REPORT BIOACUSTICO & TIMBRICO CON GRAFICO RADAR (A4 Verticale: 595 x 842 pt)
     * Margini ridotti, sezione frequenze (F0, F1, Battimento Wha-Wha), profilo bioacustico
     * con icone di livello, grafico radar a 5 assi, 3 grafici strumentali e verdetto esteso.
     */
    private fun generateBioacousticRadarCertificate(
        bowl: SingingBowlEntity,
        outputPdfFile: File,
        includePhoto: Boolean = true
    ): File {
        val photoBmps: List<Bitmap> = if (includePhoto) loadUpToTwoPhotoBitmaps(bowl) else emptyList()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 18f
        val contentWidth = pageWidth - (margin * 2f)

        val pdfDocument = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = pdfDocument.startPage(pageInfo)
        val canvas = page.canvas

        // Sfondo avorio caldo pulito
        canvas.drawRect(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat(), Paint().apply {
            color = Color.rgb(252, 250, 245)
        })

        val perc = bowl.percussionAnalysis
        val rim = bowl.rimmingAnalysis
        val primary = perc ?: rim
        val report = bowl.qualityReport
        val bio = resolveBioacoustic(bowl, primary)
        val tuningRef = primary?.preferredReference ?: TuningReference.HZ_432
        val refLabel = if (tuningRef == TuningReference.HZ_440) "440 Hz" else "432 Hz"
        val dateStr = SimpleDateFormat("dd MMMM yyyy", Locale.ITALY).format(Date())

        val paintHeaderBg = Paint().apply { color = ColorObsidian }
        val paintGoldLine = Paint().apply { color = ColorGold; strokeWidth = 2.0f }
        val paintMetaBg = Paint().apply { color = Color.rgb(245, 241, 232) }
        val paintCardBg = Paint().apply { color = Color.WHITE }
        val paintCardCream = Paint().apply { color = Color.rgb(250, 247, 239) }
        val paintBorder = Paint().apply {
            color = Color.rgb(206, 200, 186)
            strokeWidth = 0.75f
            style = Paint.Style.STROKE
        }
        val paintGoldBorder = Paint().apply {
            color = ColorGold
            strokeWidth = 1.0f
            style = Paint.Style.STROKE
        }

        val pHdrTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(235, 195, 82)
            textSize = 13.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val pHdrSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 8.0f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val pMetaBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark
            textSize = 8.4f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val pMetaMuted = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 7.0f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val pSecTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorObsidian
            textSize = 8.4f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pCardHead = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorObsidian
            textSize = 7.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pBody = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark
            textSize = 6.8f
        }
        val pBodyBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark
            textSize = 6.8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pMuted = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 6.2f
        }

        var curY = margin

        // --- TESTATA PRINCIPALE ---
        val headerH = 38f
        canvas.drawRect(margin, curY, pageWidth - margin, curY + headerH, paintHeaderBg)
        canvas.drawLine(margin, curY + headerH, pageWidth - margin, curY + headerH, paintGoldLine)
        canvas.drawText(
            "TIBETSOUND LAB • LABORATORIO DI ANALISI ACUSTICA",
            pageWidth / 2f,
            curY + 16.5f,
            pHdrTitle
        )
        canvas.drawText(
            "REPORT BIOACUSTICO & TIMBRICO • CERTIFICATO DI ANALISI STRUMENTALE N. ${bowl.catalogCode}",
            pageWidth / 2f,
            curY + 30.5f,
            pHdrSub
        )
        curY += headerH

        // Barra metadata strumento (dati campana ben leggibili)
        val metaH = 26f
        canvas.drawRect(margin, curY, pageWidth - margin, curY + metaH, paintMetaBg)
        canvas.drawLine(margin, curY + metaH, pageWidth - margin, curY + metaH, paintBorder)
        val metaLine1 = "Esemplare: ${bowl.name} (${bowl.bowlTypology.label} ${bowl.ageCategory.label})  |  Perito: Roberto Grasso  |  Data Analisi: $dateStr"
        val metaLine2 = "Diametro: ${fmt1(bowl.diameterMm)} mm • Altezza: ${fmt1(bowl.heightMm)} mm • Peso: ${fmt0(bowl.weightGrams)} g • Spessore Bordo: ${fmt1(bowl.rimThicknessMm)} mm • Lega: ${bowl.alloyType.label} • Diapason: $refLabel"
        canvas.drawText(truncate(metaLine1, contentWidth - 12f, pMetaBold), pageWidth / 2f, curY + 10.5f, pMetaBold)
        canvas.drawText(truncate(metaLine2, contentWidth - 12f, pMetaMuted), pageWidth / 2f, curY + 21.5f, pMetaMuted)
        curY += metaH + 7f

        // --- 1. VALUTAZIONE GLOBALE & DATI GENERALI ---
        canvas.drawText("1. VALUTAZIONE GLOBALE & DATI GENERALI", margin, curY + 7f, pSecTitle)
        curY += 10.5f

        val sec1H = 104f
        val tierShort = when {
            bowl.totalQualityScore >= 88 -> "LIVELLO MASTER"
            bowl.totalQualityScore >= 76 -> "PROFESSIONALE SUPERIORE"
            bowl.totalQualityScore >= 64 -> "QUALITÀ TERAPEUTICA"
            bowl.totalQualityScore >= 50 -> "QUALITÀ STANDARD"
            else -> "LIVELLO BASE"
        }
        val fasciaCode = when {
            bowl.totalQualityScore >= 92 -> "FASCIA A+"
            bowl.totalQualityScore >= 85 -> "FASCIA A"
            bowl.totalQualityScore >= 75 -> "FASCIA B+"
            bowl.totalQualityScore >= 64 -> "FASCIA B"
            else -> "FASCIA C"
        }

        if (photoBmps.isNotEmpty()) {
            val leftW = contentWidth * 0.55f
            val rightX = margin + leftW + 8f
            val rightW = (pageWidth - margin) - rightX

            // Pannello crema con bordo oro + riquadro scuro arrotondato centrale
            canvas.drawRoundRect(
                RectF(margin, curY, margin + leftW, curY + sec1H),
                5f,
                5f,
                paintCardCream
            )
            canvas.drawRoundRect(
                RectF(margin, curY, margin + leftW, curY + sec1H),
                5f,
                5f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorGold
                    strokeWidth = 1.15f
                    style = Paint.Style.STROKE
                }
            )

            val darkBoxW = leftW * 0.63f
            val darkBoxH = 63f
            val darkBoxX = margin + (leftW - darkBoxW) / 2f
            val darkBoxY = curY + 6.5f
            canvas.drawRoundRect(
                RectF(darkBoxX, darkBoxY, darkBoxX + darkBoxW, darkBoxY + darkBoxH),
                5.5f,
                5.5f,
                paintHeaderBg
            )
            canvas.drawRoundRect(
                RectF(darkBoxX, darkBoxY, darkBoxX + darkBoxW, darkBoxY + darkBoxH),
                5.5f,
                5.5f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorGold
                    strokeWidth = 1.35f
                    style = Paint.Style.STROKE
                }
            )

            val pValTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 7.8f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val pBigScore = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(235, 195, 82)
                textSize = 24.0f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val pTierGold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(235, 195, 82)
                textSize = 8.0f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val pFascia = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ColorObsidian
                textSize = 8.2f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val pFasciaSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ColorTextMuted
                textSize = 6.8f
                textAlign = Paint.Align.CENTER
            }

            val lCenter = margin + leftW / 2f
            canvas.drawText("VALUTAZIONE GLOBALE", lCenter, darkBoxY + 13.0f, pValTitle)
            canvas.drawLine(darkBoxX + 12f, darkBoxY + 17.5f, darkBoxX + darkBoxW - 12f, darkBoxY + 17.5f, paintGoldBorder)
            canvas.drawText("${bowl.totalQualityScore} / 100", lCenter, darkBoxY + 41.5f, pBigScore)
            canvas.drawText(tierShort, lCenter, darkBoxY + 53.5f, pTierGold)

            canvas.drawText("$fasciaCode • QUALITÀ CERTIFICATA", lCenter, curY + 82f, pFascia)
            canvas.drawText(
                truncate("Idoneità eccellente per ${bowl.usageCategory.label.lowercase(Locale.ITALY)}.", leftW - 12f, pFasciaSub),
                lCenter,
                curY + 93.5f,
                pFasciaSub
            )

            // Box foto esemplare a destra
            canvas.drawRect(rightX, curY, rightX + rightW, curY + sec1H, paintCardBg)
            canvas.drawRect(rightX, curY, rightX + rightW, curY + sec1H, paintBorder)
            val pPhotoHead = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ColorObsidian
                textSize = 7.4f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val pPhotoCap = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ColorTextDark
                textSize = 6.4f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
                textAlign = Paint.Align.CENTER
            }
            val photoHeaderLabel = if (photoBmps.size >= 2) {
                "FOTO DELL'ESEMPLARE (${bowl.catalogCode}) • 2 VISTE"
            } else {
                "FOTO DELL'ESEMPLARE (${bowl.catalogCode})"
            }
            canvas.drawText(photoHeaderLabel, rightX + rightW / 2f, curY + 11.5f, pPhotoHead)
            if (photoBmps.size >= 2) {
                val padX = 8f
                val gapX = 6f
                val singleW = (rightW - padX * 2f - gapX) / 2f
                val imgRect1 = RectF(rightX + padX, curY + 15f, rightX + padX + singleW, curY + sec1H - 14f)
                val imgRect2 = RectF(rightX + padX + singleW + gapX, curY + 15f, rightX + rightW - padX, curY + sec1H - 14f)
                drawBitmapCenterCrop(canvas, photoBmps[0], imgRect1)
                canvas.drawRect(imgRect1, paintBorder)
                drawBitmapCenterCrop(canvas, photoBmps[1], imgRect2)
                canvas.drawRect(imgRect2, paintBorder)
            } else {
                val imgRect = RectF(rightX + 26f, curY + 15f, rightX + rightW - 26f, curY + sec1H - 14f)
                drawBitmapCenterCrop(canvas, photoBmps[0], imgRect)
                canvas.drawRect(imgRect, paintBorder)
            }
            canvas.drawText(
                truncate("Fig. 1 — ${bowl.name} (${bowl.catalogCode})", rightW - 12f, pPhotoCap),
                rightX + rightW / 2f,
                curY + sec1H - 4.5f,
                pPhotoCap
            )
        } else {
            // Versione senza foto: card punteggio a sinistra + scheda organologica e morfologica a destra
            val leftW = contentWidth * 0.43f
            val rightX = margin + leftW + 8f
            val rightW = (pageWidth - margin) - rightX

            val darkBoxH = 74f
            canvas.drawRect(margin, curY, margin + leftW, curY + darkBoxH, paintHeaderBg)
            canvas.drawRect(margin + 2.5f, curY + 2.5f, margin + leftW - 2.5f, curY + darkBoxH - 2.5f, paintGoldBorder)

            val pValTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 8.4f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val pBigScore = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(235, 195, 82)
                textSize = 27.0f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val pTierGold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(235, 195, 82)
                textSize = 8.4f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val pFascia = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ColorObsidian
                textSize = 8.2f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val pFasciaSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ColorTextMuted
                textSize = 6.7f
                textAlign = Paint.Align.CENTER
            }
            val lCenter = margin + leftW / 2f
            canvas.drawText("VALUTAZIONE GLOBALE", lCenter, curY + 15f, pValTitle)
            canvas.drawText("${bowl.totalQualityScore} / 100", lCenter, curY + 46f, pBigScore)
            canvas.drawText(tierShort, lCenter, curY + 62f, pTierGold)
            canvas.drawText("$fasciaCode • QUALITÀ CERTIFICATA", lCenter, curY + darkBoxH + 13f, pFascia)
            canvas.drawText(
                truncate("Taratura: ${report.strictnessLevel.shortLabel}", leftW - 8f, pFasciaSub),
                lCenter,
                curY + darkBoxH + 24f,
                pFasciaSub
            )

            canvas.drawRect(rightX, curY, rightX + rightW, curY + sec1H, paintCardCream)
            canvas.drawRect(rightX, curY, rightX + rightW, curY + sec1H, paintBorder)
            canvas.drawText("SCHEDA ORGANOLOGICA & PROFILO STRUMENTALE", rightX + 8f, curY + 13f, pCardHead)
            canvas.drawLine(rightX + 8f, curY + 16.5f, rightX + rightW - 8f, curY + 16.5f, paintGoldLine)
            val orgLines = listOf(
                "Tipologia & Epoca: ${bowl.bowlTypology.label} (${bowl.ageCategory.label}) • ${bowl.estimatedEra}",
                "Origine & Lavorazione: ${bowl.originRegion} • ${bowl.craftsmanshipType.label}",
                "Destinazione d'Uso: ${bowl.usageCategory.label}",
                "Profilo Acustico: ${primary?.acousticMorphologyProfile ?: bowl.bowlTypology.acousticTrait}",
                if (bowl.conditionNotes.isNotBlank()) "Note: ${bowl.conditionNotes}" else "Integrità Strutturale: Verificata strumentalmente"
            )
            var oy = curY + 29f
            for (ol in orgLines) {
                canvas.drawText(truncate(ol, rightW - 16f, pBody), rightX + 8f, oy, pBody)
                oy += 14.5f
            }
        }
        curY += sec1H + 7f

        // --- 2. ANALISI DELLE FREQUENZE & MISURAZIONE DEL BATTIMENTO ---
        canvas.drawText("2. ANALISI DELLE FREQUENZE & MISURAZIONE DEL BATTIMENTO", margin, curY + 7f, pSecTitle)
        curY += 10.5f

        val fCardGap = 6f
        val fCardW = (contentWidth - fCardGap * 2f) / 3f
        val fCardH = 88f

        val f0 = primary?.fundamentalHz ?: 0.0
        val f1 = primary?.secondaryHz ?: 0.0
        val stab = primary?.fundamentalStabilityCents ?: 0.0
        val subBodyPct = primary?.let { it.bandBalance.subWarmthPercent + it.bandBalance.bodyMidPercent } ?: 0.0
        val consIdx = primary?.modalConsonanceIndex?.toInt() ?: 0
        val beatHz = primary?.beatFrequencyHz ?: 0.0
        val beatDepth = primary?.beatModulationDepthPercent ?: 0.0
        val phaseCohPct = ((primary?.beatPhaseCoherence ?: 0.0) * 100.0).coerceIn(0.0, 100.0)

        val f0NoteText = if (f0 > 0.0) {
            "Nota: " + AudioAnalyzerEngine.formatFrequencyAsNote(f0, tuningRef, includeCents = true)
        } else "Nota: --"
        val f1NoteText = if (f1 > 0.0) {
            val n1 = AudioAnalyzerEngine.formatFrequencyAsNote(f1, tuningRef, includeCents = false)
            if (f0 > 0.0) "Nota: $n1 (Rapporto: ${fmt2(f1 / f0)}x F0)" else "Nota: $n1"
        } else "Sovratono non rilevato"
        val f1Partial = primary?.partials?.getOrNull(1)
        val f1RelDbStr = f1Partial?.let { String.format(Locale.US, "%+.1f dB", it.relativeDb) } ?: "--"
        val f1T20Str = f1Partial?.decayRt60Sec?.let { "${fmt1(it / 3.0)} s" }
            ?: (primary?.let { "${fmt1(it.sustainT20Sec * 0.78)} s" } ?: "--")

        val periodStr = if (beatHz > 0.05) "${fmt2(1.0 / beatHz)} s" else "--"

        // Card 2A: Frequenza Principale F0 (Blu/Teal)
        drawFrequencyDetailCard(
            canvas = canvas,
            left = margin,
            top = curY,
            width = fCardW,
            height = fCardH,
            bgColor = Color.rgb(240, 246, 251),
            borderColor = Color.rgb(38, 92, 132),
            accentColor = Color.rgb(22, 68, 108),
            iconType = 0,
            titleLine1 = "FREQUENZA PRINCIPALE",
            titleLine2 = "(F0 - HUM / FONDAMENTALE)",
            bigValueText = if (f0 > 0.0) "${fmt1(f0)} Hz" else "--",
            badgeText = f0NoteText,
            subtitleText = "Onda Fondamentale • Radicamento Profondo",
            stat1Label = "Ampiezza:",
            stat1Val = "0.0 dB (Rif.)",
            stat2Label = "Stabilità:",
            stat2Val = "±${fmt1(stab)} cents",
            stat3Label = "Energia Spettrale:",
            stat3Val = "${fmt1(subBodyPct)}%"
        )

        // Card 2B: Frequenza Armonica F1 (Verde Smeraldo)
        drawFrequencyDetailCard(
            canvas = canvas,
            left = margin + fCardW + fCardGap,
            top = curY,
            width = fCardW,
            height = fCardH,
            bgColor = Color.rgb(238, 249, 246),
            borderColor = Color.rgb(36, 128, 104),
            accentColor = Color.rgb(22, 108, 88),
            iconType = 1,
            titleLine1 = "FREQUENZA ARMONICA",
            titleLine2 = "(F1 - PRIME / SOVRATONO)",
            bigValueText = if (f1 > 0.0) "${fmt1(f1)} Hz" else "--",
            badgeText = f1NoteText,
            subtitleText = "Primo Modo Armonico • Fusione Timbrica",
            stat1Label = "Ampiezza Rel.:",
            stat1Val = f1RelDbStr,
            stat2Label = "Consonanza:",
            stat2Val = "$consIdx/100",
            stat3Label = "Decadimento T20:",
            stat3Val = f1T20Str
        )

        // Card 2C: Misurazione del Battimento Wha-Wha (Ambra/Oro)
        drawFrequencyDetailCard(
            canvas = canvas,
            left = margin + (fCardW + fCardGap) * 2f,
            top = curY,
            width = fCardW,
            height = fCardH,
            bgColor = Color.rgb(253, 248, 236),
            borderColor = Color.rgb(204, 146, 28),
            accentColor = Color.rgb(196, 130, 16),
            iconType = 2,
            titleLine1 = "MISURAZIONE DEL BATTIMENTO",
            titleLine2 = "(WHA-WHA)",
            bigValueText = if (beatDepth >= 6.0 && beatHz > 0.0) "${fmt1(beatHz)} Hz" else "Lineare",
            badgeText = if (beatDepth >= 6.0) "Profondità: ${fmt0(beatDepth)}% • Periodo: $periodStr" else "Modulazione minima (<6%)",
            subtitleText = "Battimento Naturale Modulato • Pulsazione",
            stat1Label = "Oscill. Bordo:",
            stat1Val = if (beatHz > 0.0) "${fmt2(beatHz)} Hz" else "--",
            stat2Label = "Coerenza Fase:",
            stat2Val = "${fmt0(phaseCohPct)}%",
            stat3Label = "Pulsazione:",
            stat3Val = if (beatDepth >= 10.0) "Continua" else "Lieve"
        )
        curY += fCardH + 7f

        // --- 3. PROFILO BIOACUSTICO & CARATTERISTICHE ACUSTICHE (GRAFICO RADAR) ---
        canvas.drawText("3. PROFILO BIOACUSTICO & CARATTERISTICHE ACUSTICHE (GRAFICO RADAR)", margin, curY + 7f, pSecTitle)
        curY += 10.5f

        val sec3H = 148f
        val bioLeftW = contentWidth * 0.53f
        val radarX = margin + bioLeftW + 7f
        val radarW = (pageWidth - margin) - radarX

        // Card Sinistra: Profilo Bioacustico & Timbrico
        canvas.drawRect(margin, curY, margin + bioLeftW, curY + sec3H, paintCardBg)
        canvas.drawRect(margin, curY, margin + bioLeftW, curY + sec3H, paintBorder)
        canvas.drawText(
            "PROFILO BIOACUSTICO & TIMBRICO",
            margin + bioLeftW / 2f,
            curY + 11f,
            Paint(pCardHead).apply { textAlign = Paint.Align.CENTER }
        )

        val bx = margin + 8f
        val bw = bioLeftW - 16f
        canvas.drawText("• TEMPERATURA TIMBRICA (CALDO vs. FREDDO)", bx, curY + 23f, pBodyBold)
        canvas.drawText("FREDDO • METALLICO (0)", bx, curY + 32f, Paint(pMuted).apply { textSize = 5.6f })
        canvas.drawText("EQUILIBRATO (50)", bx + bw / 2f, curY + 32f, Paint(pMuted).apply { textSize = 5.6f; textAlign = Paint.Align.CENTER })
        canvas.drawText("CALDO • VELLUTATO (100)", bx + bw, curY + 32f, Paint(pMuted).apply { textSize = 5.6f; textAlign = Paint.Align.RIGHT })

        drawWarmthGradientBar(canvas, bx, curY + 35f, bw, 7.5f, bio.timbreWarmthScore)

        val pBioRowTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark
            textSize = 7.4f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pBioDetail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 6.3f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val warmTitle = "${bio.timbreWarmthScore} / 100 • ${bio.warmthCategory.uppercase(Locale.ITALY)}"
        canvas.drawText(
            warmTitle,
            bx + bw / 2f,
            curY + 53f,
            Paint(pBodyBold).apply { textSize = 7.8f; textAlign = Paint.Align.CENTER }
        )
        val warmMetrics = "Corpo Grave: ${fmt1(subBodyPct)}% | Consonanza: $consIdx/100 | Sustain: ${fmt2(primary?.selectiveSustainRatio ?: 1.0)}x | Centroide: ${fmt0(primary?.spectralCentroidHz ?: 220.0)} Hz"
        canvas.drawText(
            truncate(warmMetrics, bw, pBioDetail),
            bx + bw / 2f,
            curY + 62f,
            Paint(pBioDetail).apply { textSize = 6.1f; textAlign = Paint.Align.CENTER }
        )
        canvas.drawLine(bx, curY + 66.5f, bx + bw, curY + 66.5f, paintBorder)

        // Riga Vibrazione Somatica con icona dinamica + barre di livello
        val vibY = curY + 71f
        drawVibrationLevelIcon(canvas, bx + 13f, vibY + 15f, 12f, bio.somaticVibrationScore)
        val txStart = bx + 30f
        canvas.drawText(
            truncate("VIBRAZIONE SOMATICA (${bio.vibrationTier.uppercase(Locale.ITALY)})", bw - 88f, pBioRowTitle),
            txStart,
            vibY + 8.5f,
            pBioRowTitle
        )
        drawLevelSegments(
            canvas = canvas,
            rightX = bx + bw,
            topY = vibY + 2.5f,
            score = bio.somaticVibrationScore,
            activeColor = Color.rgb(206, 146, 32)
        )
        val vibLine1 = "Hum ${fmt1(f0)} Hz • Battimento Wha-Wha ${fmt1(beatHz)} Hz (${fmt0(beatDepth)}%) • Massa ${fmt2(bowl.weightGrams / 1000.0)} kg"
        val vibLine2 = "Trasmissione Tissutale: ${bio.tissueResonanceScore}/100 • Risonanza somatica."
        canvas.drawText(truncate(vibLine1, bw - 32f, pBioDetail), txStart, vibY + 18.5f, pBioDetail)
        canvas.drawText(truncate(vibLine2, bw - 32f, pBioDetail), txStart, vibY + 26.5f, pBioDetail)

        canvas.drawLine(bx, curY + 104f, bx + bw, curY + 104f, paintBorder)

        // Riga Penetrazione del Suono con icona dinamica + barre di livello
        val penY = curY + 108.5f
        drawPenetrationLevelIcon(canvas, bx + 13f, penY + 15f, 12f, bio.soundPenetrationScore)
        canvas.drawText(
            truncate("PENETRAZIONE DEL SUONO (${bio.penetrationTier.uppercase(Locale.ITALY)})", bw - 88f, pBioRowTitle),
            txStart,
            penY + 8.5f,
            pBioRowTitle
        )
        drawLevelSegments(
            canvas = canvas,
            rightX = bx + bw,
            topY = penY + 2.5f,
            score = bio.soundPenetrationScore,
            activeColor = ColorTeal
        )
        val penLine1 = "HNR: ${fmt1(primary?.harmonicToNoiseRatioDb ?: 0.0)} dB • Focalizz. Modale: ${bio.modalFocusScore}/100 • T20: ${fmt1(primary?.sustainT20Sec ?: 0.0)} s"
        val penLine2 = "Conduzione ossea (${bio.boneConductionScore}/100) e proiezione nello spazio."
        canvas.drawText(truncate(penLine1, bw - 32f, pBioDetail), txStart, penY + 18.5f, pBioDetail)
        canvas.drawText(truncate(penLine2, bw - 32f, pBioDetail), txStart, penY + 26.5f, pBioDetail)

        // Card Destra: Caratteristiche Acustiche (Grafico Radar)
        canvas.drawRect(radarX, curY, radarX + radarW, curY + sec3H, paintCardBg)
        canvas.drawRect(radarX, curY, radarX + radarW, curY + sec3H, paintBorder)
        canvas.drawText(
            "CARATTERISTICHE ACUSTICHE (GRAFICO RADAR)",
            radarX + radarW / 2f,
            curY + 11f,
            Paint(pCardHead).apply { textAlign = Paint.Align.CENTER }
        )

        val prof5 = if (primary != null) {
            QualityScorer.computeFiveAxisProfile(primary, report)
        } else {
            com.tibetsound.lab.domain.scoring.FiveAxisProfile(7.5, 7.5, 7.5, 7.5, 7.5)
        }
        drawVectorHexagonRadar(
            canvas = canvas,
            left = radarX + 4f,
            top = curY + 15f,
            width = radarW - 8f,
            height = sec3H - 18f,
            profile = prof5,
            purityScore = report.timbralPurityScore
        )
        curY += sec3H + 7f

        // --- 4. ANALISI GRAFICA STRUMENTALE (I TRE GRAFICI PRINCIPALI) ---
        canvas.drawText("4. ANALISI GRAFICA STRUMENTALE (I TRE GRAFICI PRINCIPALI)", margin, curY + 7f, pSecTitle)
        curY += 10.5f

        val gGap = 6f
        val gW = (contentWidth - gGap * 2f) / 3f
        val gH = 142f
        if (primary != null) {
            drawMiniSpectrumBox(canvas, margin, curY, gW, gH, primary, paintBorder)
            drawMiniWaveBox(canvas, margin + gW + gGap, curY, gW, gH, primary.optimalSnapshot.stabilizedWaveform, paintBorder)
            drawMiniDecayBox(canvas, margin + (gW + gGap) * 2f, curY, gW, gH, primary, paintBorder)
        } else {
            canvas.drawRect(margin, curY, pageWidth - margin, curY + gH, paintCardCream)
            canvas.drawRect(margin, curY, pageWidth - margin, curY + gH, paintBorder)
            canvas.drawText("Grafici strumentali non disponibili.", margin + 10f, curY + 38f, pBody)
        }
        curY += gH + 7f

        // --- 5. COMMENTO COMPLETO & VERDETTO TECNICO (Caratteri ingranditi) ---
        canvas.drawText("5. COMMENTO COMPLETO & VERDETTO TECNICO", margin, curY + 7f, pSecTitle)
        curY += 10.5f

        val footerY = pageHeight - 12f
        val commentH = (footerY - 12f - curY).coerceAtLeast(110f)
        val commentRect = RectF(margin, curY, pageWidth - margin, curY + commentH)
        canvas.drawRoundRect(commentRect, 4.5f, 4.5f, paintCardCream)
        canvas.drawRoundRect(commentRect, 4.5f, 4.5f, paintGoldBorder)
        val midX = margin + contentWidth / 2f
        canvas.drawLine(midX, curY + 6f, midX, curY + commentH - 6f, paintBorder)

        val cColW = contentWidth / 2f
        val cRowH = commentH / 2f

        val pCommentTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorObsidian
            textSize = 7.8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pCommentBody = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark
            textSize = 7.6f
        }

        val commentCards = listOf(
            "VERDETTO TECNICO" to (bio.technicalVerdictShort + " " + report.fullDiagnosisItalian),
            "DIAGNOSI" to bio.diagnosticSummary,
            "CARATTERISTICA PRINCIPALE" to (bio.mainCharacteristic + " " + bio.warmthDescription),
            "UTILIZZO CONSIGLIATO" to bio.recommendedUse
        )

        commentCards.forEachIndexed { idx, (cTitle, cBody) ->
            val col = idx % 2
            val row = idx / 2
            val cx = margin + col * cColW
            val cy = curY + row * cRowH

            canvas.drawText(cTitle, cx + 9f, cy + 12.5f, pCommentTitle)
            val maxLines = ((cRowH - 18f) / 9.8f).toInt().coerceAtLeast(3)
            val wrapped = wrapText(cBody, cColW - 18f, pCommentBody).take(maxLines)
            var ty = cy + 23.0f
            for (lnText in wrapped) {
                canvas.drawText(lnText, cx + 9f, ty, pCommentBody)
                ty += 9.8f
            }
        }

        // --- PIÈ DI PAGINA PULITO (senza firma perito e senza diritti riservati) ---
        canvas.drawLine(margin, footerY - 8f, pageWidth - margin, footerY - 8f, paintBorder)
        val cleanFooter = "TibetSound Lab — Report Tecnico di Certificazione Bioacustica ${bowl.catalogCode}"
        val pCleanFoot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 6.8f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(cleanFooter, pageWidth / 2f, footerY, pCleanFoot)

        pdfDocument.finishPage(page)
        outputPdfFile.parentFile?.mkdirs()
        FileOutputStream(outputPdfFile).use { out ->
            pdfDocument.writeTo(out)
        }
        pdfDocument.close()
        return outputPdfFile
    }

    private fun drawFrequencyDetailCard(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        bgColor: Int,
        borderColor: Int,
        accentColor: Int,
        iconType: Int,
        titleLine1: String,
        titleLine2: String,
        bigValueText: String,
        badgeText: String,
        subtitleText: String,
        stat1Label: String,
        stat1Val: String,
        stat2Label: String,
        stat2Val: String,
        stat3Label: String,
        stat3Val: String
    ) {
        canvas.drawRect(left, top, left + width, top + height, Paint().apply { color = bgColor })
        canvas.drawRect(left, top, left + width, top + height, Paint().apply {
            color = borderColor
            strokeWidth = 1.1f
            style = Paint.Style.STROKE
        })

        // Mini icon box in alto a sinistra con sfondo pieno ad alto contrasto
        val iconRect = RectF(left + 6.5f, top + 5.5f, left + 24.5f, top + 23.5f)
        canvas.drawRoundRect(iconRect, 3.5f, 3.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor })
        val icPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            strokeWidth = 1.3f
            style = Paint.Style.STROKE
        }
        val icx = iconRect.centerX()
        val icy = iconRect.centerY()
        when (iconType) {
            0 -> {
                // Diapason stilizzato
                canvas.drawLine(icx, icy + 1f, icx, icy + 6f, icPaint)
                canvas.drawArc(RectF(icx - 3f, icy - 4f, icx + 3f, icy + 2f), 0f, 180f, false, icPaint)
                canvas.drawLine(icx - 3f, icy - 5f, icx - 3f, icy - 1f, icPaint)
                canvas.drawLine(icx + 3f, icy - 5f, icx + 3f, icy - 1f, icPaint)
            }
            1 -> {
                // Onda armonica
                val wp = Path()
                wp.moveTo(icx - 5.5f, icy)
                wp.quadTo(icx - 2.8f, icy - 5f, icx, icy)
                wp.quadTo(icx + 2.8f, icy + 5f, icx + 5.5f, icy)
                canvas.drawPath(wp, icPaint)
            }
            else -> {
                // Battimento modulato
                val bp = Path()
                bp.moveTo(icx - 6f, icy)
                bp.lineTo(icx - 3.5f, icy - 4.5f)
                bp.lineTo(icx - 1f, icy + 4.5f)
                bp.lineTo(icx + 1.5f, icy - 3f)
                bp.lineTo(icx + 4f, icy + 3f)
                bp.lineTo(icx + 6f, icy)
                canvas.drawPath(bp, icPaint)
            }
        }

        val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorObsidian
            textSize = 6.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pSubTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 5.6f
        }
        canvas.drawText(truncate(titleLine1, width - 28f, pTitle), left + 25f, top + 11.5f, pTitle)
        canvas.drawText(truncate(titleLine2, width - 28f, pSubTitle), left + 25f, top + 19.0f, pSubTitle)

        // Valore principale in Hz
        val pBig = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            textSize = 15.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(bigValueText, left + width / 2f, top + 36.5f, pBig)

        // Pill badge
        val badgeRect = RectF(left + 10f, top + 40.5f, left + width - 10f, top + 51.5f)
        canvas.drawRoundRect(badgeRect, 3f, 3f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor })
        val pBadge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 5.8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(truncate(badgeText, badgeRect.width() - 6f, pBadge), badgeRect.centerX(), badgeRect.top + 8.0f, pBadge)

        val pDesc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark
            textSize = 5.5f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(truncate(subtitleText, width - 8f, pDesc), left + width / 2f, top + 60.5f, pDesc)

        // 3 mini-colonne statistiche in basso
        val statsTop = top + 64f
        val divPaint = Paint().apply { color = Color.argb(65, Color.red(borderColor), Color.green(borderColor), Color.blue(borderColor)); strokeWidth = 0.6f }
        canvas.drawLine(left + 4f, statsTop, left + width - 4f, statsTop, divPaint)

        val col3W = (width - 8f) / 3f
        val pSLbl = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorTextMuted; textSize = 5.1f; textAlign = Paint.Align.CENTER }
        val pSVal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorObsidian
            textSize = 5.6f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val items = listOf(stat1Label to stat1Val, stat2Label to stat2Val, stat3Label to stat3Val)
        items.forEachIndexed { idx, (lbl, v) ->
            val cx = left + 4f + col3W * (idx + 0.5f)
            if (idx > 0) {
                val dx = left + 4f + col3W * idx
                canvas.drawLine(dx, statsTop + 2f, dx, top + height - 3f, divPaint)
            }
            canvas.drawText(truncate(lbl, col3W - 2f, pSLbl), cx, statsTop + 8.5f, pSLbl)
            canvas.drawText(truncate(v, col3W - 2f, pSVal), cx, statsTop + 16.5f, pSVal)
        }
    }

    private fun drawWarmthGradientBar(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        score0to100: Int
    ) {
        val steps = 48
        val sw = width / steps
        val p = Paint()
        for (i in 0 until steps) {
            val t = i.toFloat() / (steps - 1)
            val color = if (t < 0.5f) {
                val u = t / 0.5f
                Color.rgb(
                    (58 + (216 - 58) * u).toInt(),
                    (134 + (212 - 134) * u).toInt(),
                    (188 + (182 - 188) * u).toInt()
                )
            } else {
                val u = (t - 0.5f) / 0.5f
                Color.rgb(
                    (216 + (217 - 216) * u).toInt(),
                    (212 + (134 - 212) * u).toInt(),
                    (182 + (24 - 182) * u).toInt()
                )
            }
            p.color = color
            canvas.drawRect(left + i * sw, top, left + (i + 1) * sw + 0.4f, top + height, p)
        }
        canvas.drawRect(left, top, left + width, top + height, Paint().apply {
            color = ColorBorder
            strokeWidth = 0.6f
            style = Paint.Style.STROKE
        })

        val midX = left + width * 0.5f
        canvas.drawLine(midX, top - 1.2f, midX, top + height + 1.2f, Paint().apply {
            color = Color.rgb(130, 138, 146)
            strokeWidth = 0.65f
        })

        val mx = left + width * (score0to100.coerceIn(0, 100) / 100f)
        canvas.drawLine(mx, top - 1.2f, mx, top + height + 1.2f, Paint().apply {
            color = ColorObsidian
            strokeWidth = 1.2f
        })

        val triPath = Path().apply {
            moveTo(mx, top + height + 2.0f)
            lineTo(mx - 3.5f, top + height + 6.8f)
            lineTo(mx + 3.5f, top + height + 6.8f)
            close()
        }
        canvas.drawPath(triPath, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(18, 56, 78)
            style = Paint.Style.FILL
        })
    }

    /** Icona vibrazione somatica: il numero di archi concentrici attivi (1..4) scala con il punteggio. */
    private fun drawVibrationLevelIcon(canvas: Canvas, cx: Float, cy: Float, maxR: Float, score: Int) {
        val activeRings = when {
            score >= 82 -> 4
            score >= 65 -> 3
            score >= 45 -> 2
            else -> 1
        }
        val activeCol = Color.rgb(206, 146, 32)
        val inactiveCol = Color.rgb(222, 218, 208)

        canvas.drawCircle(cx, cy, maxR * 0.24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = activeCol })
        for (ring in 1..4) {
            val r = maxR * (0.34f + ring * 0.165f)
            val paintArc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (ring <= activeRings) activeCol else inactiveCol
                strokeWidth = if (ring <= activeRings) 1.25f else 0.75f
                style = Paint.Style.STROKE
            }
            val rect = RectF(cx - r, cy - r, cx + r, cy + r)
            canvas.drawArc(rect, -55f, 110f, false, paintArc)
            canvas.drawArc(rect, 125f, 110f, false, paintArc)
        }
    }

    /** Icona penetrazione sonora: il numero di onde direzionali attive (1..4) scala con il punteggio. */
    private fun drawPenetrationLevelIcon(canvas: Canvas, cx: Float, cy: Float, maxR: Float, score: Int) {
        val activeWaves = when {
            score >= 82 -> 4
            score >= 65 -> 3
            score >= 45 -> 2
            else -> 1
        }
        val activeCol = ColorTeal
        val inactiveCol = Color.rgb(212, 224, 228)
        val originX = cx - maxR * 0.65f

        canvas.drawCircle(originX, cy, maxR * 0.24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = activeCol })
        for (w in 1..4) {
            val r = maxR * (0.38f + w * 0.26f)
            val paintWave = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (w <= activeWaves) activeCol else inactiveCol
                strokeWidth = if (w <= activeWaves) 1.3f else 0.75f
                style = Paint.Style.STROKE
            }
            val rect = RectF(originX - r, cy - r * 0.85f, originX + r, cy + r * 0.85f)
            canvas.drawArc(rect, -48f, 96f, false, paintWave)
        }
    }

    /** Indicatore a 5 tacche + valore numerico /100 allineato a destra. */
    private fun drawLevelSegments(canvas: Canvas, rightX: Float, topY: Float, score: Int, activeColor: Int) {
        val pVal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = activeColor
            textSize = 6.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("$score/100", rightX, topY + 6f, pVal)

        val filledCount = ((score / 100.0) * 5.0).roundToInt().coerceIn(1, 5)
        val segW = 5.5f
        val segH = 5.5f
        val segGap = 2.0f
        val totalSegW = 5 * segW + 4 * segGap
        val startX = rightX - 27f - totalSegW

        for (i in 0 until 5) {
            val sx = startX + i * (segW + segGap)
            canvas.drawRoundRect(
                RectF(sx, topY + 0.5f, sx + segW, topY + 0.5f + segH),
                1.2f,
                1.2f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (i < filledCount) activeColor else Color.rgb(220, 224, 228)
                }
            )
        }
    }

    /** Grafico Radar esagonale a 6 assi per il PDF Bioacustico (identico al modello certificato). */
    private fun drawVectorHexagonRadar(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        profile: com.tibetsound.lab.domain.scoring.FiveAxisProfile,
        purityScore: Int
    ) {
        val cx = left + width * 0.49f
        val cy = top + height * 0.47f
        val maxR = minOf(width * 0.225f, height * 0.30f)
        val axes = 6

        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(212, 208, 198)
            strokeWidth = 0.65f
            style = Paint.Style.STROKE
        }
        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 4.6f
            textAlign = Paint.Align.LEFT
        }

        // 5 esagoni concentrici (20, 40, 60, 80, 100)
        for (ring in 1..5) {
            val r = maxR * (ring / 5f)
            val poly = Path()
            for (i in 0 until axes) {
                val ang = (-PI / 2.0) + (2.0 * PI * i / axes)
                val px = cx + (r * cos(ang)).toFloat()
                val py = cy + (r * sin(ang)).toFloat()
                if (i == 0) poly.moveTo(px, py) else poly.lineTo(px, py)
            }
            poly.close()
            canvas.drawPath(poly, gridPaint)
            canvas.drawText("${ring * 20}", cx + 4.5f, cy - r + 2.5f, tickPaint)
        }

        // Assi radiali
        for (i in 0 until axes) {
            val ang = (-PI / 2.0) + (2.0 * PI * i / axes)
            canvas.drawLine(
                cx,
                cy,
                cx + (maxR * cos(ang)).toFloat(),
                cy + (maxR * sin(ang)).toFloat(),
                gridPaint
            )
        }

        // Poligono dati campana (ordine orario da alto: Profondità, Stabilità, Armonici, Sustain, Potenza, Purezza)
        val values100 = listOf(
            (profile.depth * 10.0).roundToInt().coerceIn(8, 100),
            (profile.stability * 10.0).roundToInt().coerceIn(8, 100),
            (profile.harmonics * 10.0).roundToInt().coerceIn(8, 100),
            (profile.sustain * 10.0).roundToInt().coerceIn(8, 100),
            (profile.power * 10.0).roundToInt().coerceIn(8, 100),
            purityScore.coerceIn(8, 100)
        )
        val dataPoly = Path()
        val pts = ArrayList<Pair<Float, Float>>(axes)
        values100.forEachIndexed { i, v ->
            val norm = (v / 100.0).coerceIn(0.08, 1.0).toFloat()
            val ang = (-PI / 2.0) + (2.0 * PI * i / axes)
            val px = cx + (maxR * norm * cos(ang)).toFloat()
            val py = cy + (maxR * norm * sin(ang)).toFloat()
            pts.add(px to py)
            if (i == 0) dataPoly.moveTo(px, py) else dataPoly.lineTo(px, py)
        }
        dataPoly.close()

        canvas.drawPath(dataPoly, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(90, 218, 168, 62)
            style = Paint.Style.FILL
        })
        canvas.drawPath(dataPoly, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(198, 146, 36)
            strokeWidth = 1.5f
            style = Paint.Style.STROKE
        })
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(198, 146, 36)
            style = Paint.Style.FILL
        }
        pts.forEach { (px, py) -> canvas.drawCircle(px, py, 2.0f, dotPaint) }

        val labels = listOf(
            "Profondità Sonora:" to "${values100[0]}/100",
            "Stabilità Intonativa:" to "${values100[1]}/100",
            "Struttura Armonica:" to "${values100[2]}/100",
            "Tenuta / Sustain:" to "${values100[3]}/100",
            "Potenza del Suono:" to "${values100[4]}/100",
            "Purezza Timbrica & Lega:" to "${values100[5]}/100"
        )
        val pLbl = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark
            textSize = 5.4f
        }
        val pSc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorObsidian
            textSize = 6.0f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        labels.forEachIndexed { i, (name, scTxt) ->
            val ang = (-PI / 2.0) + (2.0 * PI * i / axes)
            val cosA = cos(ang).toFloat()
            val sinA = sin(ang).toFloat()
            val dist = maxR + 7.0f
            val lx = cx + dist * cosA
            val ly = cy + dist * sinA

            val align = when {
                abs(cosA) < 0.20f -> Paint.Align.CENTER
                cosA > 0f -> Paint.Align.LEFT
                else -> Paint.Align.RIGHT
            }
            pLbl.textAlign = align
            pSc.textAlign = align

            val yBase = when {
                sinA < -0.7f -> ly - 7.0f
                sinA > 0.7f -> ly + 6.5f
                else -> ly - 1.5f
            }
            canvas.drawText(name, lx, yBase, pLbl)
            canvas.drawText(scTxt, lx, yBase + 6.8f, pSc)
        }

        // Legenda compatta in basso a destra
        val legRect = RectF(left + width * 0.62f, top + height - 19f, left + width - 4f, top + height - 2f)
        canvas.drawRoundRect(legRect, 2.5f, 2.5f, Paint().apply { color = Color.rgb(250, 246, 234) })
        canvas.drawRoundRect(legRect, 2.5f, 2.5f, Paint().apply { color = ColorBorder; strokeWidth = 0.55f; style = Paint.Style.STROKE })
        canvas.drawRect(legRect.left + 4f, legRect.top + 3.5f, legRect.left + 10.5f, legRect.top + 8.5f, Paint().apply {
            color = Color.rgb(218, 168, 62)
        })
        val pLeg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorTextDark; textSize = 4.6f }
        canvas.drawText("Profilo acustico con dominanza", legRect.left + 13f, legRect.top + 7.6f, pLeg)
        canvas.drawText("di profondità somatica e tenuta", legRect.left + 13f, legRect.top + 13.6f, pLeg)
    }

    private fun pdfZoneFullTitle(zone: BodyPlacementZone): String = when (zone) {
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

    private fun pdfMalletShort(mallet: String): String = when {
        mallet.contains("grande", ignoreCase = true) -> "Mazza Feltro Pesante"
        mallet.contains("piccolo", ignoreCase = true) -> "Mazza Feltro Compatta"
        else -> "Mazza Feltro Media"
    }

    /**
     * Disegna lo schema grafico vettoriale del posizionamento delle campane intorno e sul corpo
     * fedele al layout approvato (sagoma supina centrale, semicerchio sonoro, marker numerati e callout laterali).
     */
    private fun drawSetBodyPlacementDiagram(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        roles: List<BowlSetRoleInfo>
    ) {
        val boxRect = RectF(left, top, left + width, top + height)
        canvas.drawRoundRect(boxRect, 6f, 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorObsidian })
        canvas.drawRoundRect(boxRect, 6f, 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorGold
            strokeWidth = 1.1f
            style = Paint.Style.STROKE
        })

        val pHead = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(235, 195, 82)
            textSize = 7.8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            "POSIZIONAMENTO SUL CORPO & NELLO SPAZIO SONORO (${roles.size} CAMPANE)",
            left + width / 2f,
            top + 13f,
            pHead
        )

        val cx = left + width * 0.50f
        val cy = top + height * 0.49f
        val semiRx = 56f
        val semiRy = minOf(height * 0.37f, 76f)

        // Aloni concentrici radiali
        val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(22, 77, 208, 225)
            strokeWidth = 0.7f
            style = Paint.Style.STROKE
        }
        for (ring in 1..3) {
            canvas.drawCircle(cx, cy - semiRy * 0.08f, semiRx * (0.55f + ring * 0.17f), auraPaint)
        }

        // Semicerchio esterno acustico tratteggiato
        val semiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 212, 175, 55)
            strokeWidth = 1.0f
            style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(5f, 4f), 0f)
        }
        canvas.drawOval(RectF(cx - semiRx, cy - semiRy, cx + semiRx, cy + semiRy), semiPaint)

        // Sagoma anatomica supina continua (testa, spalle arrotondate, busto sagomato, braccia, gambe)
        val bodyFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(36, 56, 74)
            style = Paint.Style.FILL
        }
        val bodyStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(185, 128, 203, 196)
            strokeWidth = 0.95f
            style = Paint.Style.STROKE
        }

        val headR = 9.5f
        val headCy = cy - semiRy * 0.57f
        canvas.drawRoundRect(
            RectF(cx - 13f, headCy - headR - 3.5f, cx + 13f, headCy - headR + 4.5f),
            3.5f,
            3.5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(27, 40, 54) }
        )
        canvas.drawCircle(cx, headCy, headR, bodyFill)
        canvas.drawCircle(cx, headCy, headR, bodyStroke)

        val shoulderY = headCy + headR + 3.5f
        val torsoH = semiRy * 0.76f
        val waistY = shoulderY + torsoH * 0.56f
        val hipY = shoulderY + torsoH
        val shoulderHalfW = 16.5f
        val waistHalfW = 12.5f
        val hipHalfW = 15.0f

        val torsoPath = Path().apply {
            moveTo(cx - 4f, headCy + headR - 1f)
            lineTo(cx + 4f, headCy + headR - 1f)
            quadTo(cx + shoulderHalfW, shoulderY, cx + shoulderHalfW, shoulderY + 8f)
            cubicTo(
                cx + shoulderHalfW, waistY - 6f,
                cx + waistHalfW, waistY,
                cx + hipHalfW, hipY - 6f
            )
            quadTo(cx + hipHalfW, hipY, cx + 9.5f, hipY)
            lineTo(cx - 9.5f, hipY)
            quadTo(cx - hipHalfW, hipY, cx - hipHalfW, hipY - 6f)
            cubicTo(
                cx - waistHalfW, waistY,
                cx - shoulderHalfW, waistY - 6f,
                cx - shoulderHalfW, shoulderY + 8f
            )
            quadTo(cx - shoulderHalfW, shoulderY, cx - 4f, headCy + headR - 1f)
            close()
        }
        canvas.drawPath(torsoPath, bodyFill)
        canvas.drawPath(torsoPath, bodyStroke)

        val armW = 5.0f
        val armH = torsoH * 0.84f
        val leftArm = RectF(cx - shoulderHalfW - armW - 1.5f, shoulderY + 5f, cx - shoulderHalfW - 1.5f, shoulderY + 5f + armH)
        val rightArm = RectF(cx + shoulderHalfW + 1.5f, shoulderY + 5f, cx + shoulderHalfW + 1.5f + armW, shoulderY + 5f + armH)
        canvas.drawRoundRect(leftArm, 2.8f, 2.8f, bodyFill)
        canvas.drawRoundRect(leftArm, 2.8f, 2.8f, bodyStroke)
        canvas.drawRoundRect(rightArm, 2.8f, 2.8f, bodyFill)
        canvas.drawRoundRect(rightArm, 2.8f, 2.8f, bodyStroke)

        val legsTop = hipY + 1.5f
        val legsBottom = legsTop + semiRy * 0.56f
        val leftLeg = RectF(cx - 12f, legsTop, cx - 1.8f, legsBottom)
        val rightLeg = RectF(cx + 1.8f, legsTop, cx + 12f, legsBottom)
        canvas.drawRoundRect(leftLeg, 3.5f, 3.5f, bodyFill)
        canvas.drawRoundRect(leftLeg, 3.5f, 3.5f, bodyStroke)
        canvas.drawRoundRect(rightLeg, 3.5f, 3.5f, bodyFill)
        canvas.drawRoundRect(rightLeg, 3.5f, 3.5f, bodyStroke)

        val bowlColors = listOf(
            Color.rgb(255, 213, 79),
            Color.rgb(77, 208, 225),
            Color.rgb(255, 138, 101),
            Color.rgb(129, 199, 132),
            Color.rgb(186, 104, 200),
            Color.rgb(212, 175, 55),
            Color.rgb(79, 195, 247),
            Color.rgb(255, 183, 77),
            Color.rgb(161, 136, 127),
            Color.rgb(229, 115, 115),
            Color.rgb(144, 202, 249),
            Color.rgb(174, 213, 129)
        )

        fun zoneOrder(z: BodyPlacementZone): Int = when (z) {
            BodyPlacementZone.CROWN_ABOVE_HEAD -> 0
            BodyPlacementZone.EARS_BINAURAL_LEFT, BodyPlacementZone.EARS_BINAURAL_RIGHT -> 1
            BodyPlacementZone.HEART_CHEST -> 2
            BodyPlacementZone.SEMICIRCLE_LEFT, BodyPlacementZone.SEMICIRCLE_RIGHT -> 3
            BodyPlacementZone.SOLAR_PLEXUS -> 4
            BodyPlacementZone.PELVIS_LOWER -> 5
            BodyPlacementZone.FEET_GROUNDING -> 6
        }

        val leftList = mutableListOf<Int>()
        val rightList = mutableListOf<Int>()
        for (idx in roles.indices.sortedBy { zoneOrder(roles[it].placementZone) }) {
            when (roles[idx].placementZone) {
                BodyPlacementZone.EARS_BINAURAL_LEFT,
                BodyPlacementZone.SEMICIRCLE_LEFT -> leftList.add(idx)
                BodyPlacementZone.EARS_BINAURAL_RIGHT,
                BodyPlacementZone.SEMICIRCLE_RIGHT -> rightList.add(idx)
                else -> if (leftList.size <= rightList.size) leftList.add(idx) else rightList.add(idx)
            }
        }
        leftList.sortBy { zoneOrder(roles[it].placementZone) }
        rightList.sortBy { zoneOrder(roles[it].placementZone) }

        val cardW = (cx - semiRx - left - 18f).coerceAtLeast(138f)
        val leftCardX = left + 10f
        val rightCardX = left + width - 10f - cardW

        val cardCenterY = mutableMapOf<Int, Float>()
        val availSpan = height - 56f
        leftList.forEachIndexed { posIdx, roleIdx ->
            val y = if (leftList.size == 1) top + height * 0.45f else top + 30f + (availSpan * posIdx / (leftList.size - 1))
            cardCenterY[roleIdx] = y
        }
        rightList.forEachIndexed { posIdx, roleIdx ->
            val y = if (rightList.size == 1) top + height * 0.45f else top + 30f + (availSpan * posIdx / (rightList.size - 1))
            cardCenterY[roleIdx] = y
        }

        var leftSlot = 0
        var rightSlot = 0

        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorObsidian
            textSize = 7.0f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val pCardTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 5.9f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pCardSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(207, 216, 220)
            textSize = 5.2f
        }
        val numYOff = (numPaint.descent() + numPaint.ascent()) / 2f

        roles.forEachIndexed { idx, r ->
            val (bx, by) = when (r.placementZone) {
                BodyPlacementZone.CROWN_ABOVE_HEAD -> cx to (headCy - headR - 12f)
                BodyPlacementZone.EARS_BINAURAL_LEFT -> (cx - headR - 14f) to headCy
                BodyPlacementZone.EARS_BINAURAL_RIGHT -> (cx + headR + 14f) to headCy
                BodyPlacementZone.HEART_CHEST -> cx to (shoulderY + torsoH * 0.25f)
                BodyPlacementZone.SOLAR_PLEXUS -> cx to (shoulderY + torsoH * 0.54f)
                BodyPlacementZone.PELVIS_LOWER -> cx to (shoulderY + torsoH * 0.82f)
                BodyPlacementZone.FEET_GROUNDING -> cx to (legsBottom + 11f)
                BodyPlacementZone.SEMICIRCLE_LEFT -> {
                    val s = leftSlot++
                    (cx - semiRx * 0.82f) to (shoulderY + 12f + s * 22f).coerceAtMost(legsBottom - 8f)
                }
                BodyPlacementZone.SEMICIRCLE_RIGHT -> {
                    val s = rightSlot++
                    (cx + semiRx * 0.82f) to (shoulderY + 12f + s * 22f).coerceAtMost(legsBottom - 8f)
                }
            }

            val col = bowlColors[idx % bowlColors.size]
            val isLeft = idx in leftList
            val posInCol = if (isLeft) leftList.indexOf(idx) else rightList.indexOf(idx)
            val cY = cardCenterY[idx] ?: by
            val cH = 22f
            val cTop = cY - cH / 2f
            val cLeft = if (isLeft) leftCardX else rightCardX
            val cRight = cLeft + cardW
            val edgeX = if (isLeft) cRight else cLeft
            val busX = if (isLeft) edgeX + 5f + (posInCol % 3) * 2.5f else edgeX - 5f - (posInCol % 3) * 2.5f

            val lPath = Path().apply {
                moveTo(bx, by)
                lineTo(busX, by)
                lineTo(busX, cY)
                lineTo(edgeX, cY)
            }
            canvas.drawPath(lPath, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(175, Color.red(col), Color.green(col), Color.blue(col))
                strokeWidth = 0.85f
                style = Paint.Style.STROKE
            })
            canvas.drawCircle(edgeX, cY, 1.8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col })

            val cRect = RectF(cLeft, cTop, cRight, cTop + cH)
            canvas.drawRoundRect(cRect, 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(21, 30, 40) })
            canvas.drawRoundRect(cRect, 4f, 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(165, Color.red(col), Color.green(col), Color.blue(col))
                strokeWidth = 0.7f
                style = Paint.Style.STROKE
            })
            pCardTitle.color = col
            val noteClean = r.noteName.substringBefore(" ").trim().takeIf { it.isNotBlank() && it != "--" }
            val hzLbl = if (noteClean != null) "$noteClean • ${fmt0(r.frequencyHz)}Hz" else "${fmt0(r.frequencyHz)}Hz"
            val line1 = "${idx + 1} • ${pdfZoneFullTitle(r.placementZone)}"
            val contactTxt = if (r.placementZone.isOnBody) "Sul Corpo" else "Spazio"
            val line2 = "${r.bowlCode} ($hzLbl) • $contactTxt • ${pdfMalletShort(r.malletRecommendation)}"
            canvas.drawText(truncate(line1, cardW - 8f, pCardTitle), cLeft + 4f, cTop + 9.0f, pCardTitle)
            canvas.drawText(truncate(line2, cardW - 8f, pCardSub), cLeft + 4f, cTop + 18.0f, pCardSub)

            canvas.drawCircle(bx, by, 9.6f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(65, Color.red(col), Color.green(col), Color.blue(col))
            })
            canvas.drawCircle(bx, by, 6.8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col })
            if (r.placementZone.isOnBody) {
                canvas.drawCircle(bx, by, 8.2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    strokeWidth = 0.85f
                    style = Paint.Style.STROKE
                })
            } else {
                canvas.drawCircle(bx, by, 8.6f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = col
                    strokeWidth = 0.75f
                    style = Paint.Style.STROKE
                    pathEffect = DashPathEffect(floatArrayOf(2.5f, 2f), 0f)
                })
            }
            canvas.drawText("${idx + 1}", bx, by - numYOff, numPaint)
        }

        // Legenda orizzontale pulita centrata in basso
        val legW = 246f
        val legH = 14f
        val legLeft = left + (width - legW) / 2f
        val legTop = top + height - 6f - legH
        val legRect = RectF(legLeft, legTop, legLeft + legW, legTop + legH)
        canvas.drawRoundRect(legRect, 3.5f, 3.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(21, 30, 40) })
        canvas.drawRoundRect(legRect, 3.5f, 3.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(70, 255, 255, 255)
            strokeWidth = 0.6f
            style = Paint.Style.STROKE
        })
        val pLeg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(225, 232, 240)
            textSize = 5.3f
        }
        canvas.drawCircle(legLeft + 10f, legTop + 7f, 3.0f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 213, 79) })
        canvas.drawCircle(legLeft + 10f, legTop + 7f, 3.9f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; strokeWidth = 0.6f; style = Paint.Style.STROKE
        })
        canvas.drawText("Sul Corpo (Contatto diretto)", legLeft + 17f, legTop + 8.8f, pLeg)

        canvas.drawCircle(legLeft + 128f, legTop + 7f, 3.0f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(77, 208, 225) })
        canvas.drawCircle(legLeft + 128f, legTop + 7f, 4.0f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(77, 208, 225); strokeWidth = 0.6f; style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(2f, 1.5f), 0f)
        })
        canvas.drawText("Nello Spazio Sonoro (Intorno)", legLeft + 135f, legTop + 8.8f, pLeg)
    }

    private fun drawGroupFloorPlacementDiagram(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        roles: List<BowlSetRoleInfo>
    ) {
        val boxRect = RectF(left, top, left + width, top + height)
        canvas.drawRoundRect(boxRect, 6f, 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorObsidian })
        canvas.drawRoundRect(boxRect, 6f, 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTeal
            strokeWidth = 1.1f
            style = Paint.Style.STROKE
        })

        val pHead = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(77, 208, 225)
            textSize = 7.8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            "DISPOSIZIONE SUL PAVIMENTO • SESSIONE COLLETTIVA (${roles.size} CAMPANE + OPERATORE)",
            left + width / 2f,
            top + 13f,
            pHead
        )

        val cx = left + width * 0.50f
        val cy = top + height * 0.45f
        val outerRx = minOf(width * 0.31f, 142f)
        val outerRy = minOf(height * 0.30f, 58f)

        // Cerchio esterno di risonanza ambientale
        canvas.drawOval(
            RectF(cx - outerRx * 1.15f, cy - outerRy * 1.15f, cx + outerRx * 1.15f, cy + outerRy * 1.15f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(32, 77, 208, 225)
                strokeWidth = 0.7f
                style = Paint.Style.STROKE
            }
        )

        // Perimetro delle campane su cuscini/anelli isolanti
        canvas.drawOval(
            RectF(cx - outerRx, cy - outerRy, cx + outerRx, cy + outerRy),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(145, 212, 175, 55)
                strokeWidth = 1.1f
                style = Paint.Style.STROKE
                pathEffect = DashPathEffect(floatArrayOf(5f, 4f), 0f)
            }
        )

        val grpRx = outerRx * 0.54f
        val grpRy = outerRy * 0.52f
        canvas.drawOval(
            RectF(cx - grpRx, cy - grpRy, cx + grpRx, cy + grpRy),
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(32, 77, 208, 225) }
        )
        canvas.drawOval(
            RectF(cx - grpRx, cy - grpRy, cx + grpRx, cy + grpRy),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(120, 77, 208, 225)
                strokeWidth = 0.85f
                style = Paint.Style.STROKE
            }
        )

        // Tappetini dei partecipanti disposti in cerchio
        for (p in 0 until 6) {
            val ang = (-PI / 2.0) + (2.0 * PI * p / 6)
            val mx = cx + (grpRx * 0.62f * cos(ang)).toFloat()
            val my = cy + (grpRy * 0.62f * sin(ang)).toFloat()
            canvas.drawCircle(mx, my, 4.0f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(175, 128, 203, 196)
            })
        }

        val pGrp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 6.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("AREA GRUPPO", cx, cy + 2f, pGrp)

        // Postazione Operatore in basso con corridoio libero
        val opX = cx
        val opY = cy + outerRy + 21f
        val opRect = RectF(opX - 38f, opY - 8.5f, opX + 38f, opY + 8.5f)
        canvas.drawRoundRect(opRect, 5f, 5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(36, 30, 16) })
        canvas.drawRoundRect(opRect, 5f, 5f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorGold
            strokeWidth = 0.9f
            style = Paint.Style.STROKE
        })
        canvas.drawCircle(opX - 27f, opY, 3.2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 213, 79) })
        val pOp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 213, 79)
            textSize = 6.0f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.LEFT
        }
        canvas.drawText("OPERATORE", opX - 19f, opY + 2.1f, pOp)

        val dashOp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 212, 175, 55)
            strokeWidth = 0.8f
            style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(4f, 3f), 0f)
        }
        canvas.drawLine(opX - 40f, opY, cx - outerRx * 0.82f, cy + outerRy * 0.65f, dashOp)
        canvas.drawLine(opX + 40f, opY, cx + outerRx * 0.82f, cy + outerRy * 0.65f, dashOp)

        val bowlColors = listOf(
            Color.rgb(255, 213, 79),
            Color.rgb(77, 208, 225),
            Color.rgb(255, 138, 101),
            Color.rgb(129, 199, 132),
            Color.rgb(186, 104, 200),
            Color.rgb(212, 175, 55),
            Color.rgb(79, 195, 247),
            Color.rgb(255, 183, 77),
            Color.rgb(161, 136, 127),
            Color.rgb(229, 115, 115),
            Color.rgb(144, 202, 249),
            Color.rgb(174, 213, 129)
        )

        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorObsidian
            textSize = 7.8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 6.8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subTagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(128, 222, 234)
            textSize = 6.1f
        }
        val numYOff = (numPaint.descent() + numPaint.ascent()) / 2f

        val startAng = (-PI / 2.0) - (PI * 0.78)
        val sweepAng = PI * 1.56
        roles.forEachIndexed { idx, r ->
            val ang = if (roles.size == 1) -PI / 2.0 else startAng + (sweepAng * idx / (roles.size - 1))
            val cosA = cos(ang).toFloat()
            val sinA = sin(ang).toFloat()
            val bx = cx + outerRx * cosA
            val by = cy + outerRy * sinA
            val col = bowlColors[idx % bowlColors.size]

            canvas.drawLine(
                bx,
                by,
                cx + grpRx * 0.85f * cosA,
                cy + grpRy * 0.85f * sinA,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(65, Color.red(col), Color.green(col), Color.blue(col))
                    strokeWidth = 0.7f
                }
            )

            canvas.drawCircle(bx, by, 9.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(120, Color.red(col), Color.green(col), Color.blue(col))
                strokeWidth = 0.8f
                style = Paint.Style.STROKE
            })
            canvas.drawCircle(bx, by, 7.0f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col })
            canvas.drawText("${idx + 1}", bx, by - numYOff, numPaint)

            val lx = cx + (outerRx + 13f) * cosA
            val ly = cy + (outerRy + 12f) * sinA
            val align = when {
                abs(cosA) < 0.22f -> Paint.Align.CENTER
                cosA > 0f -> Paint.Align.LEFT
                else -> Paint.Align.RIGHT
            }
            tagPaint.textAlign = align
            subTagPaint.textAlign = align
            val noteClean = r.noteName.substringBefore(" ").trim().takeIf { it.isNotBlank() && it != "--" } ?: "Pavimento"
            canvas.drawText("${r.bowlCode} • ${fmt0(r.frequencyHz)}Hz", lx, ly - 1f, tagPaint)
            canvas.drawText(noteClean, lx, ly + 5.5f, subTagPaint)
        }

        val pFoot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(195, 208, 218)
            textSize = 5.4f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            "Campane disposte sul pavimento su cuscino/anello isolante (50–80 cm dal gruppo) • Postazione Operatore dedicata con corridoio libero",
            left + width / 2f,
            top + height - 6f,
            pFoot
        )
    }

    /**
     * 2A. PROTOCOLLO TERAPEUTICO & ESECUTIVO DA SET SALVATO IN ARCHIVIO
     */
    fun generateSavedSetProtocolPdf(
        savedSet: SavedHarmonicSetEntity,
        outputPdfFile: File
    ): File {
        return generateHarmonicSetCertificate(
            setDesign = savedSet.designResult,
            outputPdfFile = outputPdfFile,
            savedSetCode = savedSet.setCode,
            savedSetName = savedSet.name,
            customNotes = savedSet.customFunctionNotes,
            sessionDurationMin = savedSet.sessionDurationMinutes
        )
    }

    /**
     * 2. CERTIFICATO & PROTOCOLLO TERAPEUTICO/ESECUTIVO DEL SET ARMONICO (A4 Verticale: 595 x 842 pt)
     */
    fun generateHarmonicSetCertificate(
        setDesign: HarmonicSetDesignResult,
        outputPdfFile: File,
        savedSetCode: String = "",
        savedSetName: String = "",
        customNotes: String = "",
        sessionDurationMin: Int = 45
    ): File {
        val enriched = HarmonicComparator.ensureProtocolPopulated(setDesign, sessionDurationMin)
        val pageWidth = 595
        val pageHeight = 842
        val margin = 30f
        val contentWidth = pageWidth - (margin * 2f)

        val pdfDocument = PdfDocument()

        val paintHeaderBg = Paint().apply { color = ColorObsidian }
        val paintGoldLine = Paint().apply { color = ColorGold; strokeWidth = 2.0f }
        val paintBoxBg = Paint().apply { color = ColorZebraRow }
        val paintGoldBoxBg = Paint().apply { color = ColorLightGoldBg }
        val paintTealBoxBg = Paint().apply { color = Color.rgb(240, 248, 252) }
        val paintTableHead = Paint().apply { color = ColorObsidian }
        val paintBorder = Paint().apply {
            color = ColorBorder
            strokeWidth = 0.75f
            style = Paint.Style.STROKE
        }
        val paintGoldBorder = Paint().apply {
            color = ColorGold
            strokeWidth = 1.0f
            style = Paint.Style.STROKE
        }

        val paintSubtitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(235, 195, 82)
            textSize = 8.6f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val paintTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 14.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val paintHeaderMeta = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(220, 226, 232)
            textSize = 8.0f
        }
        val paintSectionTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorObsidian
            textSize = 9.8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val paintBoxHead = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorObsidian
            textSize = 8.4f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val paintValueBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark
            textSize = 8.1f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val paintValueRegular = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark
            textSize = 8.0f
        }
        val paintLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 7.5f
        }
        val paintTblHead = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 7.4f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val paintFooter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextMuted
            textSize = 7.5f
        }

        val dateStr = SimpleDateFormat("dd/MM/yyyy", Locale.ITALY).format(Date())
        val sortedBowls = enriched.selectedBowls.sortedBy { b ->
            (b.percussionAnalysis ?: b.rimmingAnalysis)?.fundamentalHz ?: Double.MAX_VALUE
        }
        val minF = enriched.frequencySpanHz.first
        val maxF = enriched.frequencySpanHz.second

        var pageNum = 1
        var page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas = page.canvas

        val footerY = pageHeight - 20f
        val maxY = footerY - 16f

        fun drawFooter() {
            canvas.drawLine(margin, footerY - 10f, pageWidth - margin, footerY - 10f, paintBorder)
            val codeTag = if (savedSetCode.isNotBlank()) " • Registro $savedSetCode" else ""
            canvas.drawText("TibetSound Lab — Protocollo Terapeutico & Esecutivo Set Armonico$codeTag", margin, footerY, paintFooter)
            val pageLabel = "Pag. $pageNum"
            canvas.drawText(pageLabel, pageWidth - margin - paintFooter.measureText(pageLabel), footerY, paintFooter)
        }

        fun startNextPage(): Float {
            drawFooter()
            pdfDocument.finishPage(page)
            pageNum++
            page = pdfDocument.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
            canvas = page.canvas
            canvas.drawRect(margin, margin, pageWidth - margin, margin + 28f, paintHeaderBg)
            canvas.drawLine(margin, margin + 28f, pageWidth - margin, margin + 28f, paintGoldLine)
            val hdrCont = if (savedSetName.isNotBlank()) {
                "TIBETSOUND LAB • $savedSetName (segue)"
            } else {
                "TIBETSOUND LAB • PROTOCOLLO SET ARMONICO (segue)"
            }
            canvas.drawText(truncate(hdrCont, contentWidth - 24f, paintSubtitle), margin + 12f, margin + 18.5f, paintSubtitle)
            return margin + 42f
        }

        fun ensureSpace(neededHeight: Float, currentY: Float): Float {
            return if (currentY + neededHeight > maxY) startNextPage() else currentY
        }

        // --- BANNER INTESTAZIONE ---
        val bannerH = 76f
        canvas.drawRect(margin, margin, pageWidth - margin, margin + bannerH, paintHeaderBg)
        canvas.drawLine(margin, margin + bannerH, pageWidth - margin, margin + bannerH, paintGoldLine)
        val topSub = if (savedSetCode.isNotBlank()) {
            "TIBETSOUND LAB • ARCHIVIO SET ARMONICI • CODICE $savedSetCode"
        } else {
            "TIBETSOUND LAB • PROTOCOLLO TERAPEUTICO & ESECUTIVO DEL SET"
        }
        canvas.drawText(topSub, margin + 12f, margin + 17f, paintSubtitle)

        val mainTitle = savedSetName.takeIf { it.isNotBlank() }
            ?: enriched.setCharacterName.takeIf { it.isNotBlank() }
            ?: "Set Armonico da ${enriched.targetCount} Campane"
        canvas.drawText(truncate(mainTitle, contentWidth - 24f, paintTitle), margin + 12f, margin + 36f, paintTitle)

        val compatHdr = enriched.compatibilityVerdictLabel.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""
        canvas.drawText(
            truncate(
                "Compatibilità: ${enriched.overallSetHarmonyScore}/100$compatHdr • Estensione: ${fmt1(minF)}–${fmt1(maxF)} Hz • Durata: $sessionDurationMin min",
                contentWidth - 24f,
                paintHeaderMeta
            ),
            margin + 12f,
            margin + 52f,
            paintHeaderMeta
        )
        canvas.drawText(
            truncate(
                "Profilo 6 Livelli: ${enriched.appliedLevels.extendedSummaryBadge()} • Data: $dateStr",
                contentWidth - 24f,
                paintHeaderMeta
            ),
            margin + 12f,
            margin + 66f,
            paintHeaderMeta
        )

        var curY = margin + bannerH + 14f

        // --- SEZIONE 1: FUNZIONE, EFFETTI BIOACUSTICI E BENEFICI TERAPEUTICI ---
        curY = ensureSpace(130f, curY)
        canvas.drawText("1. FUNZIONE, EFFETTI BIOACUSTICI & BENEFICI TERAPEUTICI", margin, curY, paintSectionTitle)
        curY += 5f
        canvas.drawLine(margin, curY, pageWidth - margin, curY, paintGoldLine)
        curY += 9f

        val funcLines = wrapText(enriched.functionAndEffectsItalian, contentWidth - 18f, paintValueRegular)
        val funcBoxH = (funcLines.size * 11.2f) + 24f
        curY = ensureSpace(funcBoxH + 8f, curY)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + funcBoxH, paintTealBoxBg)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + funcBoxH, paintBorder)
        canvas.drawText("FUNZIONE PRIMARIA & MECCANISMO NEURO-ACUSTICO", margin + 9f, curY + 13f, paintBoxHead)
        var fy = curY + 25f
        for (ln in funcLines) {
            canvas.drawText(ln, margin + 9f, fy, paintValueRegular)
            fy += 11.2f
        }
        curY += funcBoxH + 8f

        val rawBenefitLines = enriched.therapeuticBenefitsItalian.split("\n").flatMap { para ->
            wrapText(para, contentWidth - 18f, paintValueRegular)
        }
        val benBoxH = (rawBenefitLines.size * 11.2f) + 24f
        curY = ensureSpace(benBoxH + 8f, curY)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + benBoxH, paintGoldBoxBg)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + benBoxH, paintGoldBorder)
        canvas.drawText("EFFETTI FISIOLOGICI & BENEFICI TERAPEUTICI ATTESI", margin + 9f, curY + 13f, paintBoxHead)
        var by = curY + 25f
        for (ln in rawBenefitLines) {
            canvas.drawText(ln, margin + 9f, by, paintValueRegular)
            by += 11.2f
        }
        curY += benBoxH + 8f

        if (customNotes.isNotBlank()) {
            val noteLines = wrapText(customNotes, contentWidth - 18f, paintValueRegular)
            val noteBoxH = (noteLines.size * 11.2f) + 24f
            curY = ensureSpace(noteBoxH + 8f, curY)
            canvas.drawRect(margin, curY, pageWidth - margin, curY + noteBoxH, paintBoxBg)
            canvas.drawRect(margin, curY, pageWidth - margin, curY + noteBoxH, paintBorder)
            canvas.drawText("NOTE OPERATIVE DELL'OPERATORE", margin + 9f, curY + 13f, paintBoxHead)
            var ny = curY + 25f
            for (ln in noteLines) {
                canvas.drawText(ln, margin + 9f, ny, paintValueRegular)
                ny += 11.2f
            }
            curY += noteBoxH + 8f
        }

        curY += 4f

        // --- SEZIONE 2: COME SUONARLE — TECNICA ESECUTIVA & BATTENTI ---
        val guideParas = enriched.playingTechniqueGuideItalian.split("\n").flatMap { para ->
            wrapText(para, contentWidth - 18f, paintValueRegular)
        }
        val guideBoxH = (guideParas.size * 11.2f) + 24f
        curY = ensureSpace(guideBoxH + 22f, curY)
        canvas.drawText("2. COME SUONARLE — TECNICA ESECUTIVA, BATTENTI & GESTIONE CODE", margin, curY, paintSectionTitle)
        curY += 5f
        canvas.drawLine(margin, curY, pageWidth - margin, curY, paintGoldLine)
        curY += 9f

        canvas.drawRect(margin, curY, pageWidth - margin, curY + guideBoxH, paintBoxBg)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + guideBoxH, paintBorder)
        canvas.drawText("PROTOCOLLO STRUMENTALE DI ECCITAZIONE (PERCUSSIONE A vs SFREGAMENTO B)", margin + 9f, curY + 13f, paintBoxHead)
        var gy = curY + 25f
        for (ln in guideParas) {
            canvas.drawText(ln, margin + 9f, gy, paintValueRegular)
            gy += 11.2f
        }
        curY += guideBoxH + 12f

        // --- SEZIONE 3: SCHEMA POSIZIONAMENTO & ORGANICO STRUMENTALE ---
        val diagH = 222f
        curY = ensureSpace(diagH + 62f, curY)
        canvas.drawText("3. SCHEMA DI POSIZIONAMENTO & ORGANICO STRUMENTALE (ORD. F0)", margin, curY, paintSectionTitle)
        curY += 5f
        canvas.drawLine(margin, curY, pageWidth - margin, curY, paintGoldLine)
        curY += 9f

        if (enriched.bowlRolesAndPlacement.isNotEmpty()) {
            val isPdfCollectiveFloor =
                enriched.sessionMode == com.tibetsound.lab.domain.comparator.SessionContextMode.COLLECTIVE_FLOOR_RESONANCE ||
                    enriched.setArchetypeLabel.contains("Gruppo", ignoreCase = true) ||
                    enriched.setArchetypeLabel.contains("Collettiv", ignoreCase = true)
            if (isPdfCollectiveFloor) {
                drawGroupFloorPlacementDiagram(
                    canvas = canvas,
                    left = margin,
                    top = curY,
                    width = contentWidth,
                    height = diagH,
                    roles = enriched.bowlRolesAndPlacement
                )
            } else {
                drawSetBodyPlacementDiagram(
                    canvas = canvas,
                    left = margin,
                    top = curY,
                    width = contentWidth,
                    height = diagH,
                    roles = enriched.bowlRolesAndPlacement
                )
            }
            curY += diagH + 8f
        }

        val colWidths = listOf(128f, 84f, 138f, contentWidth - 350f)
        val tblHdrH = 18f
        curY = ensureSpace(tblHdrH + 30f, curY)
        canvas.drawRect(margin, curY, pageWidth - margin, curY + tblHdrH, paintTableHead)
        var hx = margin + 5f
        listOf("CAMPANA", "F0 (NOTA) & T20", "RUOLO & BATTENTE", "POSIZIONAMENTO SPAZIALE / CORPO").forEachIndexed { i, title ->
            canvas.drawText(title, hx, curY + 12f, paintTblHead)
            hx += colWidths[i]
        }
        curY += tblHdrH

        sortedBowls.forEachIndexed { idx, bowl ->
            val roleInfo = enriched.bowlRolesAndPlacement.getOrNull(idx)
            val ac = bowl.percussionAnalysis ?: bowl.rimmingAnalysis
            val f0Txt = ac?.let {
                val n = if (it.preferredReference == TuningReference.HZ_432) it.noteName432 else it.noteName440
                "${fmt1(it.fundamentalHz)} Hz ($n)"
            } ?: "--"
            val t20Txt = ac?.let { "T20: ${fmt1(it.sustainT20Sec)}s" } ?: "--"

            val roleLines = wrapText(
                "${roleInfo?.roleTitle ?: "Voce Armonica"} — ${roleInfo?.malletRecommendation ?: "Feltro medio"}",
                colWidths[2] - 8f,
                paintLabel
            )
            val placeLines = wrapText(
                roleInfo?.bodyOrSpacePlacement ?: "Semicerchio armonico",
                colWidths[3] - 8f,
                paintLabel
            )
            val maxLines = maxOf(2, roleLines.size, placeLines.size)
            val rH = maxOf(26f, maxLines * 9.8f + 8f)

            if (curY + rH > maxY) {
                curY = startNextPage()
                canvas.drawRect(margin, curY, pageWidth - margin, curY + tblHdrH, paintTableHead)
                var nhx = margin + 5f
                listOf("CAMPANA", "F0 (NOTA) & T20", "RUOLO & BATTENTE", "POSIZIONAMENTO SPAZIALE / CORPO").forEachIndexed { i, title ->
                    canvas.drawText(title, nhx, curY + 12f, paintTblHead)
                    nhx += colWidths[i]
                }
                curY += tblHdrH
            }

            if (idx % 2 == 1) {
                canvas.drawRect(margin, curY, pageWidth - margin, curY + rH, paintBoxBg)
            }
            canvas.drawRect(margin, curY, pageWidth - margin, curY + rH, paintBorder)

            var cx = margin + 5f
            val rawNote = ac?.let {
                if (it.preferredReference == TuningReference.HZ_432) it.noteName432 else it.noteName440
            }.orEmpty()
            val titleStr = truncate("${idx + 1}. ${bowl.catalogCode} • ${bowl.name}", colWidths[0] - 18f, paintValueBold)
            canvas.drawText(titleStr, cx, curY + 11f, paintValueBold)
            if (rawNote.isNotBlank()) {
                val nCx = (cx + paintValueBold.measureText(titleStr) + 6.0f).coerceAtMost(margin + colWidths[0] - 6.0f)
                drawNotePitchCircle(
                    canvas = canvas,
                    cx = nCx,
                    cy = curY + 8.5f,
                    radius = 3.6f,
                    rawNote = rawNote
                )
            }
            canvas.drawText(truncate("${bowl.bowlTypology.label} • Ø ${fmt0(bowl.diameterMm)}mm", colWidths[0] - 8f, paintLabel), cx, curY + 21f, paintLabel)
            cx += colWidths[0]

            canvas.drawText(truncate(f0Txt, colWidths[1] - 8f, paintValueBold), cx, curY + 11f, paintValueBold)
            canvas.drawText(t20Txt, cx, curY + 21f, paintLabel)
            cx += colWidths[1]

            var ry1 = curY + 10.5f
            for (rl in roleLines) {
                canvas.drawText(rl, cx, ry1, paintLabel)
                ry1 += 9.5f
            }
            cx += colWidths[2]

            var ry2 = curY + 10.5f
            for (pl in placeLines) {
                canvas.drawText(pl, cx, ry2, paintLabel)
                ry2 += 9.5f
            }

            curY += rH
        }

        curY += 14f

        // --- SEZIONE 4: SEQUENZA OTTIMALE & TEMPI DI ESECUZIONE (Cronoprogramma) ---
        curY = ensureSpace(80f, curY)
        canvas.drawText("4. SEQUENZA OTTIMALE & TEMPI DI ESECUZIONE (CRONOPROGRAMMA)", margin, curY, paintSectionTitle)
        curY += 5f
        canvas.drawLine(margin, curY, pageWidth - margin, curY, paintGoldLine)
        curY += 10f

        val timeColW = 104f
        val cardLeftX = margin + timeColW + 10f
        val cardW = contentWidth - timeColW - 10f
        val pTimeBadge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorObsidian
            textSize = 7.4f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val pTimeSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(34, 28, 12)
            textSize = 6.8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        enriched.executionTimelineSteps.forEachIndexed { idx, step ->
            val isLast = idx == enriched.executionTimelineSteps.lastIndex
            val mainRange = step.timeRange.substringBefore("(").trim()
            val durParen = step.timeRange.substringAfter("(", "").substringBefore(")", "").trim()

            val instrLines = wrapText(step.executionInstructions, cardW - 18f, paintValueRegular)
            val goalLines = wrapText("Obiettivo: ${step.acousticGoal}", cardW - 18f, paintLabel)
            val cardH = 30f + instrLines.size * 10.5f + goalLines.size * 9.5f
            curY = ensureSpace(cardH + 8f, curY)

            // Badge orario dorato a sinistra
            val pillH = 26f
            val pillRect = RectF(margin, curY, margin + timeColW, curY + pillH)
            canvas.drawRoundRect(pillRect, 5f, 5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(218, 175, 58) })
            canvas.drawRoundRect(pillRect, 5f, 5f, paintGoldBorder)
            canvas.drawText(mainRange, pillRect.centerX(), curY + 11.5f, pTimeBadge)
            if (durParen.isNotBlank()) {
                canvas.drawText("($durParen)", pillRect.centerX(), curY + 21f, pTimeSub)
            }

            // Linea verticale di collegamento timeline
            if (!isLast) {
                val lineX = pillRect.centerX()
                canvas.drawLine(lineX, curY + pillH, lineX, curY + cardH + 8f, Paint().apply {
                    color = ColorGold
                    strokeWidth = 1.6f
                })
            }

            // Card fase a destra
            val bg = if (idx % 2 == 0) paintGoldBoxBg else paintTealBoxBg
            val stepRect = RectF(cardLeftX, curY, cardLeftX + cardW, curY + cardH)
            canvas.drawRoundRect(stepRect, 5f, 5f, bg)
            canvas.drawRoundRect(stepRect, 5f, 5f, paintBorder)

            canvas.drawText(truncate(step.phaseTitle.uppercase(Locale.ITALY), cardW - 18f, paintBoxHead), cardLeftX + 9f, curY + 12.5f, paintBoxHead)
            canvas.drawText(
                truncate("Campane: ${step.bowlsInvolved}  |  Tecnica: ${step.excitationMode}", cardW - 18f, paintValueBold),
                cardLeftX + 9f,
                curY + 23.5f,
                paintValueBold
            )

            var sy = curY + 34.5f
            for (il in instrLines) {
                canvas.drawText(il, cardLeftX + 9f, sy, paintValueRegular)
                sy += 10.5f
            }
            for (gl in goalLines) {
                canvas.drawText(gl, cardLeftX + 9f, sy, paintLabel)
                sy += 9.5f
            }
            curY += cardH + 8f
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
        val margin = 22f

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

        val sortedBowls = bowls.sortedBy { b ->
            (b.percussionAnalysis ?: b.rimmingAnalysis)?.fundamentalHz ?: Double.MAX_VALUE
        }

        data class ColSpec(val title: String, val width: Float)
        val columns = listOf(
            ColSpec("CODICE", 52f),
            ColSpec("DENOMINAZIONE", 124f),
            ColSpec("TIPOLOGIA", 62f),
            ColSpec("EPOCA", 34f),
            ColSpec("DIAMETRO", 42f),
            ColSpec("F0 (HUM)", 78f),
            ColSpec("F1 (PRIME)", 78f),
            ColSpec("T20 / RT60", 54f),
            ColSpec("TIMBRO", 64f),
            ColSpec("WHA-WHA", 42f),
            ColSpec("VIBR.", 36f),
            ColSpec("PENETR.", 38f),
            ColSpec("SCORE", 36f),
            ColSpec("VALORE", 28f)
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

        sortedBowls.forEachIndexed { index, bowl ->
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
            val bio = resolveBioacoustic(bowl, ac)
            val f0WithNoteStr = ac?.let {
                val note = if (it.preferredReference == TuningReference.HZ_432) it.noteName432 else it.noteName440
                String.format(Locale.US, "%.1f Hz (%s)", it.fundamentalHz, note)
            } ?: "--"
            val f1WithNoteStr = ac?.takeIf { it.secondaryHz > 0.0 }?.let {
                val note1 = AudioAnalyzerEngine.formatFrequencyAsNote(it.secondaryHz, it.preferredReference, includeCents = false)
                String.format(Locale.US, "%.1f Hz (%s)", it.secondaryHz, note1)
            } ?: "--"
            val t20Str = ac?.let {
                String.format(Locale.US, "%.1fs / %.0fs", it.sustainT20Sec, it.sustainRt60Sec)
            } ?: "--"
            val warmthShort = bio.warmthCategory.substringBefore(" ").trim().takeIf { it.isNotBlank() } ?: ""
            val timbreStr = if (warmthShort.isNotBlank()) {
                "${bio.timbreWarmthScore} $warmthShort"
            } else {
                "${bio.timbreWarmthScore}/100"
            }
            val beatStr = ac?.takeIf { it.beatModulationDepthPercent >= 6.0 }
                ?.let { String.format(Locale.US, "%.2f Hz", it.beatFrequencyHz) } ?: "Lineare"
            val vibrStr = "${bio.somaticVibrationScore}/100"
            val penetrStr = "${bio.soundPenetrationScore}/100"
            val valStr = if (bowl.estimatedValueEur > 0.0) {
                String.format(Locale.ITALY, "€ %.0f", bowl.estimatedValueEur)
            } else {
                "--"
            }

            var cx = margin + 4f
            val textY = curY + 12.5f

            canvas.drawText(truncate(bowl.catalogCode, columns[0].width - 4f, paintCellBold), cx, textY, paintCellBold)
            cx += columns[0].width

            // Cerchio colorato della nota posizionato DAVANTI alla denominazione
            val catNoteRaw = ac?.let {
                if (it.preferredReference == TuningReference.HZ_432) it.noteName432 else it.noteName440
            }.orEmpty()
            var nameStartX = cx
            if (catNoteRaw.isNotBlank()) {
                val badgeX = cx + 5.2f
                drawNotePitchCircle(
                    canvas = canvas,
                    cx = badgeX,
                    cy = textY - 2.6f,
                    radius = 4.2f,
                    rawNote = catNoteRaw
                )
                nameStartX = cx + 13.0f
            }
            val availNameW = (cx + columns[1].width - 4f) - nameStartX
            canvas.drawText(truncate(bowl.name, availNameW, paintCellBold), nameStartX, textY, paintCellBold)
            cx += columns[1].width

            canvas.drawText(truncate(bowl.bowlTypology.label, columns[2].width - 4f, paintCellRegular), cx, textY, paintCellRegular)
            cx += columns[2].width

            canvas.drawText(truncate(bowl.ageCategory.label, columns[3].width - 4f, paintCellRegular), cx, textY, paintCellRegular)
            cx += columns[3].width

            canvas.drawText(
                String.format(Locale.US, "Ø %.0f", bowl.diameterMm),
                cx,
                textY,
                paintCellRegular
            )
            cx += columns[4].width

            canvas.drawText(truncate(f0WithNoteStr, columns[5].width - 4f, paintCellBold), cx, textY, paintCellBold)
            cx += columns[5].width

            canvas.drawText(truncate(f1WithNoteStr, columns[6].width - 4f, paintCellRegular), cx, textY, paintCellRegular)
            cx += columns[6].width

            canvas.drawText(truncate(t20Str, columns[7].width - 4f, paintCellRegular), cx, textY, paintCellRegular)
            cx += columns[7].width

            canvas.drawText(truncate(timbreStr, columns[8].width - 4f, paintCellRegular), cx, textY, paintCellRegular)
            cx += columns[8].width

            canvas.drawText(truncate(beatStr, columns[9].width - 4f, paintCellRegular), cx, textY, paintCellRegular)
            cx += columns[9].width

            canvas.drawText(truncate(vibrStr, columns[10].width - 4f, paintCellRegular), cx, textY, paintCellRegular)
            cx += columns[10].width

            canvas.drawText(truncate(penetrStr, columns[11].width - 4f, paintCellRegular), cx, textY, paintCellRegular)
            cx += columns[11].width

            canvas.drawText(truncate("${bowl.totalQualityScore}/100", columns[12].width - 4f, paintCellBold), cx, textY, paintCellBold)
            cx += columns[12].width

            canvas.drawText(truncate(valStr, columns[13].width - 4f, paintCellRegular), cx, textY, paintCellRegular)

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

    /**
     * Genera il Report Tecnico-Acustico Completo (2 pagine A4) con tutti i dati della campana,
     * grafici spettrali/temporali, valutazione bioacustica, armonici/rapporti modali e giudizio globale.
     */
    private fun generateCompleteTechnicalReport(
        bowl: SingingBowlEntity,
        outputPdfFile: File,
        includePhoto: Boolean = true
    ): File {
        val doc = PdfDocument()
        val pageW = 595
        val pageH = 842
        val margin = 28f
        val contentW = pageW - margin * 2f

        val primary = bowl.percussionAnalysis ?: bowl.rimmingAnalysis
        val report = bowl.qualityReport
        val bio = resolveBioacoustic(bowl, primary)
        val f0 = primary?.fundamentalHz ?: 0.0
        val f1 = primary?.secondaryHz ?: 0.0
        val f2 = primary?.tertiaryHz ?: 0.0
        val f1f0 = if (f0 > 0.0 && f1 > 0.0) f1 / f0 else 0.0
        val is432Closer = if (primary != null) abs(primary.centsDeviation432) <= abs(primary.centsDeviation440) else true

        val pBg = Paint().apply { color = Color.rgb(248, 250, 252) }
        val pHeader = Paint().apply { color = ColorObsidian }
        val pGold = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorGold; style = Paint.Style.FILL }
        val pGoldStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorGold; style = Paint.Style.STROKE; strokeWidth = 1.2f }
        val pCyanStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorTeal; style = Paint.Style.STROKE; strokeWidth = 1.2f }
        val pCard = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
        val pCardBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorBorder; style = Paint.Style.STROKE; strokeWidth = 0.8f }
        val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 15f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val pSub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(180, 198, 212); textSize = 8.5f }
        val pSecTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorObsidian; textSize = 9.8f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val pLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorTextMuted; textSize = 7.8f }
        val pVal = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorTextDark; textSize = 8.2f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val pBody = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorTextDark; textSize = 7.8f }

        fun drawCard(c: Canvas, l: Float, t: Float, r: Float, b: Float) {
            c.drawRoundRect(RectF(l, t, r, b), 6f, 6f, pCard)
            c.drawRoundRect(RectF(l, t, r, b), 6f, 6f, pCardBorder)
        }

        // ==================== PAGINA 1 ====================
        val page1Info = PdfDocument.PageInfo.Builder(pageW, pageH, 1).create()
        val page1 = doc.startPage(page1Info)
        val c1 = page1.canvas
        c1.drawRect(0f, 0f, pageW.toFloat(), pageH.toFloat(), pBg)

        // Header
        c1.drawRect(0f, 0f, pageW.toFloat(), 66f, pHeader)
        c1.drawRect(0f, 64f, pageW.toFloat(), 66.5f, pGold)
        c1.drawText("TIBETSOUND LAB • REPORT TECNICO-ACUSTICO COMPLETO", margin, 26f, pTitle)
        c1.drawText("Campana: ${bowl.name}  |  Codice: ${bowl.code}  |  Diametro: ${fmt0(bowl.diameterMm)} mm  |  Peso: ${fmt0(bowl.weightGrams)} g", margin, 42f, pSub)
        val dateStr = SimpleDateFormat("dd/MM/yyyy", Locale.ITALY).format(Date())
        c1.drawText("Data referto: $dateStr  |  Taratura: ${report.strictnessLevel.label}  |  Punteggio Globale: ${report.totalScore}/100 (${report.qualityTierItalian})", margin, 54f, pSub)

        var y = 78f

        // Sezione 1: Identificazione & Diapason 432/440 Hz
        val topCardH = 74f
        drawCard(c1, margin, y, margin + contentW, y + topCardH)
        c1.drawText("1. RILEVAZIONE FREQUENZE & CONFRONTO DIAPASON (432 Hz vs 440 Hz)", margin + 10f, y + 14f, pSecTitle)
        c1.drawLine(margin + 10f, y + 18f, margin + contentW - 10f, y + 18f, pCardBorder)

        val colW = (contentW - 30f) / 3f
        val baseX = margin + 10f
        // F0 / F1 / F2
        c1.drawText("Frequenza Base (Hum F0): ${if (f0 > 0) fmt2(f0) + " Hz" else "--"}", baseX, y + 32f, pVal)
        c1.drawText("Prime (F1): ${if (f1 > 0) fmt2(f1) + " Hz" else "--"}", baseX, y + 45f, pBody)
        c1.drawText("Tierce (F2): ${if (f2 > 0) fmt2(f2) + " Hz" else "--"}", baseX, y + 58f, pBody)
        c1.drawText("Rapporto F1 / F0: ${if (f1f0 > 0) fmt2(f1f0) + "x" else "--"}", baseX, y + 69f, pLabel)

        // Box 432 Hz
        val b1L = baseX + colW + 5f
        val b1R = b1L + colW - 4f
        c1.drawRoundRect(RectF(b1L, y + 24f, b1R, y + 66f), 4f, 4f, Paint().apply {
            color = if (is432Closer) ColorLightGoldBg else ColorZebraRow
        })
        if (is432Closer) c1.drawRoundRect(RectF(b1L, y + 24f, b1R, y + 66f), 4f, 4f, pGoldStroke)
        c1.drawText("Diapason 432 Hz" + if (is432Closer) " (piu vicino)" else "", b1L + 6f, y + 36f, pLabel)
        c1.drawText(primary?.noteName432 ?: "--", b1L + 6f, y + 51f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark; textSize = 13f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        })
        c1.drawText("${primary?.let { String.format(Locale.US, "%+.1f cents", it.centsDeviation432) } ?: "--"}", b1L + 6f, y + 62f, pLabel)

        // Box 440 Hz
        val b2L = b1R + 8f
        val b2R = margin + contentW - 10f
        c1.drawRoundRect(RectF(b2L, y + 24f, b2R, y + 66f), 4f, 4f, Paint().apply {
            color = if (!is432Closer) ColorSoftTealBg else ColorZebraRow
        })
        if (!is432Closer) c1.drawRoundRect(RectF(b2L, y + 24f, b2R, y + 66f), 4f, 4f, pCyanStroke)
        c1.drawText("Standard 440 Hz" + if (!is432Closer) " (piu vicino)" else "", b2L + 6f, y + 36f, pLabel)
        c1.drawText(primary?.noteName440 ?: "--", b2L + 6f, y + 51f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorTextDark; textSize = 13f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        })
        c1.drawText("${primary?.let { String.format(Locale.US, "%+.1f cents", it.centsDeviation440) } ?: "--"}", b2L + 6f, y + 62f, pLabel)

        y += topCardH + 10f

        // Sezione 2: Punteggi Caratteristiche Principali + Bioacustica
        val halfW = (contentW - 10f) / 2f
        val midCardH = 148f
        drawCard(c1, margin, y, margin + halfW, y + midCardH)
        c1.drawText("2. VALUTAZIONE CARATTERISTICHE (0-100)", margin + 10f, y + 14f, pSecTitle)
        c1.drawLine(margin + 10f, y + 18f, margin + halfW - 10f, y + 18f, pCardBorder)
        val powerScore100 = primary?.let { QualityScorer.computeSoundPowerScore(it, report.strictnessLevel) } ?: 0
        val scoresList = listOf(
            Triple("Qualita Globale", report.totalScore, ColorGold),
            Triple("Durata / Sustain", report.sustainBalanceScore, ColorWarmAmber),
            Triple("Ricchezza Armonica", report.modalRichnessScore, ColorTeal),
            Triple("Stabilita Intonativa", report.pitchStabilityScore, Color.rgb(76, 175, 80)),
            Triple("Purezza Timbrica", report.timbralPurityScore, Color.rgb(124, 179, 66)),
            Triple("Potenza Acustica", powerScore100, Color.rgb(229, 115, 115))
        )
        var sy = y + 32f
        scoresList.forEach { (lbl, sc, col) ->
            c1.drawText(lbl, margin + 10f, sy, pLabel)
            c1.drawText("$sc/100", margin + halfW - 42f, sy, pVal)
            val barX = margin + 10f
            val barW = halfW - 20f
            c1.drawRoundRect(RectF(barX, sy + 3f, barX + barW, sy + 8f), 2.5f, 2.5f, Paint().apply { color = ColorZebraRow })
            c1.drawRoundRect(RectF(barX, sy + 3f, barX + barW * (sc.coerceIn(0, 100) / 100f), sy + 8f), 2.5f, 2.5f, Paint().apply { color = col })
            sy += 19f
        }

        // Card Bioacustica
        val rCardL = margin + halfW + 10f
        drawCard(c1, rCardL, y, margin + contentW, y + midCardH)
        c1.drawText("3. VALUTAZIONE BIOACUSTICA & SOMATICA", rCardL + 10f, y + 14f, pSecTitle)
        c1.drawLine(rCardL + 10f, y + 18f, margin + contentW - 10f, y + 18f, pCardBorder)
        val bioRows = listOf(
            "Calore Timbrico" to "${bio.timbreWarmthScore}/100 (${bio.warmthCategory})",
            "Vibrazione Somatica" to "${bio.somaticVibrationScore}/100 (${bio.vibrationTier})",
            "Penetrazione Sonora" to "${bio.soundPenetrationScore}/100 (${bio.penetrationTier})",
            "Focalizz. Modale" to "${bio.modalFocusScore}/100",
            "Conduzione Ossea" to "${bio.boneConductionScore}/100",
            "Profondita Sonora" to "${primary?.soundDepthIndex?.toInt() ?: 0}/100"
        )
        var by = y + 32f
        bioRows.forEach { (k, v) ->
            c1.drawText(k, rCardL + 10f, by, pLabel)
            c1.drawText(v, rCardL + halfW - 10f - pVal.measureText(v), by, pVal)
            by += 14f
        }
        c1.drawLine(rCardL + 10f, by, margin + contentW - 10f, by, pCardBorder)
        c1.drawText("Uso ideale: ${bio.recommendedApplications.joinToString(", ").ifBlank { "Meditazione & Armonizzazione" }}", rCardL + 10f, by + 13f, pLabel)
        c1.drawText(bio.warmthDescription.take(62), rCardL + 10f, by + 25f, pBody)

        y += midCardH + 10f

        // Sezione 4: Misure Strumentali Analitiche
        val mCardH = 128f
        drawCard(c1, margin, y, margin + contentW, y + mCardH)
        c1.drawText("4. MISURE STRUMENTALI ANALITICHE & BILANCIAMENTO ENERGETICO", margin + 10f, y + 14f, pSecTitle)
        c1.drawLine(margin + 10f, y + 18f, margin + contentW - 10f, y + 18f, pCardBorder)

        val leftMetrics = listOf(
            "Stabilita Intonativa" to (primary?.let { "±${fmt1(it.fundamentalStabilityCents)} cents" } ?: "--"),
            "Consonanza Modale" to (primary?.let { "${it.modalConsonanceIndex.toInt()}/100" } ?: "--"),
            "Durata ISO T20 / RT60" to (primary?.let { "${fmt1(it.sustainT20Sec)} s / ${fmt1(it.sustainRt60Sec)} s" } ?: "--"),
            "Schroeder EDT" to (primary?.let { "${fmt1(it.schroederEdtSec)} s" } ?: "--"),
            "Sustain Selettivo (F0/Arm.)" to (primary?.let { "${fmt2(it.selectiveSustainRatio)}x" } ?: "--"),
            "Battimento (Wha-Wha)" to (primary?.let { "${fmt2(it.beatFrequencyHz)} Hz (${fmt0(it.beatModulationDepthPercent)}%)" } ?: "--"),
            "Harmonic-to-Noise (HNR)" to (primary?.let { "${fmt1(it.harmonicToNoiseRatioDb)} dB" } ?: "--")
        )
        var my = y + 32f
        leftMetrics.forEach { (k, v) ->
            c1.drawText(k, margin + 10f, my, pLabel)
            c1.drawText(v, margin + halfW - 14f - pVal.measureText(v), my, pVal)
            my += 13.5f
        }

        // Bilanciamento Energetico Spettrale (destra)
        val bb = primary?.bandBalance
        val bands = listOf(
            Triple("Sub / Corpo Grave (<180 Hz)", bb?.subWarmthPercent ?: 0.0, Color.rgb(184, 134, 11)),
            Triple("Medio-Grave (180-800 Hz)", bb?.bodyMidPercent ?: 0.0, Color.rgb(245, 158, 11)),
            Triple("Brillantezza (>800 Hz)", bb?.shimmerHighPercent ?: 0.0, ColorTeal)
        )
        var bby = y + 34f
        c1.drawText("Distribuzione Energetica per Bande", rCardL + 10f, bby, pVal)
        bby += 14f
        bands.forEach { (lbl, pct, col) ->
            c1.drawText(lbl, rCardL + 10f, bby, pLabel)
            c1.drawText("${fmt1(pct)}%", margin + contentW - 10f - pVal.measureText("${fmt1(pct)}%"), bby, pVal)
            val bx = rCardL + 10f
            val bw = halfW - 20f
            c1.drawRoundRect(RectF(bx, bby + 3f, bx + bw, bby + 9f), 3f, 3f, Paint().apply { color = ColorZebraRow })
            c1.drawRoundRect(RectF(bx, bby + 3f, bx + bw * (pct.coerceIn(0.0, 100.0) / 100.0).toFloat(), bby + 9f), 3f, 3f, Paint().apply { color = col })
            bby += 24f
        }
        c1.drawText("Centroide spettrale: ${primary?.let { fmt0(it.spectralCentroidHz) + " Hz" } ?: "--"}", rCardL + 10f, bby + 2f, pLabel)

        y += mCardH + 10f

        // Sezione 5: Grafico Spettro Frequenze (F0 / F1 / F2)
        val gCardH = 148f
        drawCard(c1, margin, y, margin + contentW, y + gCardH)
        c1.drawText("5. PROFILO SPETTRALE E PICCHI MODALI (F0, F1, F2)", margin + 10f, y + 14f, pSecTitle)
        c1.drawLine(margin + 10f, y + 18f, margin + contentW - 10f, y + 18f, pCardBorder)
        val gl = margin + 20f
        val gt = y + 26f
        val gr = margin + contentW - 16f
        val gb = y + gCardH - 22f
        c1.drawLine(gl, gb, gr, gb, pCardBorder)
        c1.drawLine(gl, gt, gl, gb, pCardBorder)
        val partials = primary?.partials ?: emptyList()
        if (partials.isNotEmpty()) {
            val maxFreq = maxOf(partials.maxOf { it.frequencyHz }, 1000.0) * 1.08
            partials.take(10).forEachIndexed { idx, part ->
                val px = gl + ((part.frequencyHz / maxFreq) * (gr - gl)).toFloat()
                val ampNorm = ((part.relativeDb + 45.0) / 45.0).coerceIn(0.08, 1.0).toFloat()
                val py = gb - ampNorm * (gb - gt - 6f)
                val barColor = when (idx) {
                    0 -> ColorGold
                    1 -> ColorTeal
                    2 -> Color.rgb(76, 175, 80)
                    else -> Color.rgb(120, 144, 156)
                }
                c1.drawLine(px, gb, px, py, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = barColor; strokeWidth = 3.2f })
                c1.drawCircle(px, py, 2.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = barColor })
                c1.drawText("P${part.index}", px - 5f, py - 4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = barColor; textSize = 6.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) })
                c1.drawText("${fmt0(part.frequencyHz)}", px - 8f, gb + 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorTextMuted; textSize = 6f })
            }
        } else {
            c1.drawText("Dati spettrali non disponibili per questa analisi.", gl + 10f, (gt + gb) / 2f, pLabel)
        }

        // Footer Pagina 1
        c1.drawText("TibetSound Lab • Pagina 1 di 2 • Report Tecnico-Acustico Completo", margin, pageH - 14f, pLabel)
        doc.finishPage(page1)

        // ==================== PAGINA 2 ====================
        val page2Info = PdfDocument.PageInfo.Builder(pageW, pageH, 2).create()
        val page2 = doc.startPage(page2Info)
        val c2 = page2.canvas
        c2.drawRect(0f, 0f, pageW.toFloat(), pageH.toFloat(), pBg)

        c2.drawRect(0f, 0f, pageW.toFloat(), 44f, pHeader)
        c2.drawRect(0f, 42f, pageW.toFloat(), 44.5f, pGold)
        c2.drawText("TIBETSOUND LAB • ARMONICI, DECADIMENTO & GIUDIZIO GLOBALE", margin, 26f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 12f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        })

        var y2 = 56f

        // Sezione 6: Tabella Analisi degli Armonici e Rapporti Modali
        val tCardH = 220f
        drawCard(c2, margin, y2, margin + contentW, y2 + tCardH)
        c2.drawText("6. ANALISI DEGLI ARMONICI E RAPPORTI MODALI (P1–P10)", margin + 10f, y2 + 14f, pSecTitle)
        c2.drawText("Riferimenti: F1/F0 ~2.6x-2.9x (campane antiche), scarto <= ±10 cents (centrato), Sustain Selettivo > 1.0x", margin + 10f, y2 + 25f, pLabel)
        c2.drawLine(margin + 10f, y2 + 30f, margin + contentW - 10f, y2 + 30f, pCardBorder)

        val txCols = listOf(margin + 12f, margin + 100f, margin + 165f, margin + 220f, margin + 320f, margin + 425f)
        val headers = listOf("Parziale", "Freq. (Hz)", "Rapporto", "432 Hz (cents)", "440 Hz (cents)", "Livello (dB)")
        headers.forEachIndexed { idx, h -> c2.drawText(h, txCols[idx], y2 + 42f, pVal) }
        var ty = y2 + 56f
        partials.take(10).forEachIndexed { idx, p ->
            if (idx % 2 == 0) {
                c2.drawRect(margin + 8f, ty - 9f, margin + contentW - 8f, ty + 5f, Paint().apply { color = ColorZebraRow })
            }
            c2.drawText("P${p.index} ${p.modalLabel}".take(16), txCols[0], ty, pBody)
            c2.drawText(fmt2(p.frequencyHz), txCols[1], ty, pBody)
            c2.drawText("${fmt2(p.ratioToFundamental)}x", txCols[2], ty, pBody)
            c2.drawText("${p.noteName432} (${String.format(Locale.US, "%+.0f", p.centsDeviation432)}c)", txCols[3], ty, pBody)
            c2.drawText("${p.noteName440} (${String.format(Locale.US, "%+.0f", p.centsDeviation440)}c)", txCols[4], ty, pBody)
            c2.drawText("${String.format(Locale.US, "%+.1f", p.relativeDb)} dB", txCols[5], ty, pBody)
            ty += 15.5f
        }
        y2 += tCardH + 12f

        // Sezione 7: Curva di Decadimento (Sustain T20 / RT60) & Battimento
        val dCardH = 160f
        drawCard(c2, margin, y2, margin + contentW, y2 + dCardH)
        c2.drawText("7. CURVA DI DECADIMENTO (SUSTAIN T20 / RT60) & STABILITA TONALE", margin + 10f, y2 + 14f, pSecTitle)
        c2.drawLine(margin + 10f, y2 + 18f, margin + contentW - 10f, y2 + 18f, pCardBorder)
        val dl = margin + 22f
        val dt = y2 + 28f
        val dr = margin + contentW - 18f
        val db = y2 + dCardH - 24f
        c2.drawLine(dl, db, dr, db, pCardBorder)
        c2.drawLine(dl, dt, dl, db, pCardBorder)
        val rt60 = maxOf(primary?.sustainRt60Sec ?: 15.0, 2.0)
        val decayPath = Path()
        val steps = 60
        for (i in 0..steps) {
            val frac = i.toFloat() / steps
            val tSec = frac * rt60
            val dbDrop = (60.0 * (tSec / rt60)).coerceIn(0.0, 60.0)
            val px = dl + frac * (dr - dl)
            val py = dt + ((dbDrop / 60.0) * (db - dt)).toFloat()
            if (i == 0) decayPath.moveTo(px, py) else decayPath.lineTo(px, py)
        }
        c2.drawPath(decayPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorTeal; style = Paint.Style.STROKE; strokeWidth = 2f })
        c2.drawText("0 dB", dl - 19f, dt + 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorTextMuted; textSize = 6f })
        c2.drawText("-60 dB", dl - 21f, db, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorTextMuted; textSize = 6f })
        c2.drawText("0 s", dl, db + 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorTextMuted; textSize = 6f })
        c2.drawText("RT60: ${fmt1(rt60)} s", dr - 48f, db + 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorTeal; textSize = 6.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) })
        y2 += dCardH + 12f

        // Sezione 8: Commento Tecnico Professionale & Valutazione Globale
        val cCardH = 190f
        drawCard(c2, margin, y2, margin + contentW, y2 + cCardH)
        c2.drawText("8. COMMENTO TECNICO PROFESSIONALE & VALUTAZIONE GLOBALE", margin + 10f, y2 + 14f, pSecTitle)
        c2.drawLine(margin + 10f, y2 + 18f, margin + contentW - 10f, y2 + 18f, pCardBorder)
        c2.drawText("Verdetto complessivo: ${report.totalScore}/100 — ${report.qualityTierItalian}", margin + 10f, y2 + 34f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorGold; textSize = 9.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        })
        val diagLines = wrapText(report.fullDiagnosisItalian, pBody, contentW - 20f)
        var dy = y2 + 50f
        diagLines.take(10).forEach { ln ->
            c2.drawText(ln, margin + 10f, dy, pBody)
            dy += 12f
        }
        c2.drawText("Firma Tecnica / Laboratorio: TibetSound Lab Acoustic Protocol", margin + 10f, y2 + cCardH - 12f, pLabel)

        // Footer Pagina 2
        c2.drawText("TibetSound Lab • Pagina 2 di 2 • Report Tecnico-Acustico Completo", margin, pageH - 14f, pLabel)
        doc.finishPage(page2)

        FileOutputStream(outputPdfFile).use { doc.writeTo(it) }
        doc.close()
        return outputPdfFile
    }

}
