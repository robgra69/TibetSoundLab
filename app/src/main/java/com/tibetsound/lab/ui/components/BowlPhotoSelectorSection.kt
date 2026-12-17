package com.tibetsound.lab.ui.components

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun createTempPhotoFile(context: Context): File {
    val photosDir = File(context.filesDir, "photos").apply { mkdirs() }
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
    return File(photosDir, "bowl_${stamp}.jpg")
}

private suspend fun saveUriToLocalPhotos(context: Context, sourceUri: Uri): String? {
    return withContext(Dispatchers.IO) {
        try {
            val destFile = createTempPhotoFile(context)
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                val rawBytes = input.readBytes()
                if (rawBytes.isEmpty()) return@withContext null
                val decoded: Bitmap? = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
                if (decoded != null) {
                    val maxSide = 1600
                    val scaled: Bitmap = if (decoded.width > maxSide || decoded.height > maxSide) {
                        val ratio = minOf(
                            maxSide.toFloat() / decoded.width.toFloat(),
                            maxSide.toFloat() / decoded.height.toFloat()
                        )
                        Bitmap.createScaledBitmap(
                            decoded,
                            (decoded.width * ratio).toInt().coerceAtLeast(1),
                            (decoded.height * ratio).toInt().coerceAtLeast(1),
                            true
                        )
                    } else {
                        decoded
                    }
                    FileOutputStream(destFile).use { out ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
                        out.flush()
                    }
                    if (scaled !== decoded && !scaled.isRecycled) {
                        scaled.recycle()
                    }
                    if (!decoded.isRecycled) {
                        decoded.recycle()
                    }
                } else {
                    FileOutputStream(destFile).use { out ->
                        out.write(rawBytes)
                        out.flush()
                    }
                }
                if (destFile.exists() && destFile.length() > 0L) destFile.absolutePath else null
            }
        } catch (_: Exception) {
            null
        }
    }
}

private fun ensureValidCapturedPhoto(photoFile: File?): String? {
    if (photoFile == null || !photoFile.exists() || photoFile.length() == 0L) return null
    return try {
        val bounds = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeFile(photoFile.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val maxSide = 1600
        if (bounds.outWidth > maxSide || bounds.outHeight > maxSide) {
            val sampleSize = maxOf(1, maxOf(bounds.outWidth / maxSide, bounds.outHeight / maxSide))
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
            }
            val decoded: Bitmap? = BitmapFactory.decodeFile(photoFile.absolutePath, decodeOptions)
            if (decoded != null) {
                val ratio = minOf(
                    maxSide.toFloat() / decoded.width.toFloat(),
                    maxSide.toFloat() / decoded.height.toFloat()
                ).coerceAtMost(1f)
                val targetW = (decoded.width * ratio).toInt().coerceAtLeast(1)
                val targetH = (decoded.height * ratio).toInt().coerceAtLeast(1)
                val finalBmp: Bitmap = if (targetW < decoded.width || targetH < decoded.height) {
                    Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
                } else {
                    decoded
                }
                FileOutputStream(photoFile).use { out ->
                    finalBmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
                    out.flush()
                }
                if (finalBmp !== decoded && !finalBmp.isRecycled) {
                    finalBmp.recycle()
                }
                if (!decoded.isRecycled) {
                    decoded.recycle()
                }
            }
        }
        photoFile.absolutePath
    } catch (_: Exception) {
        photoFile.absolutePath
    }
}

@Composable
fun BowlPhotoSelectorSection(
    photoPaths: List<String>,
    onPhotosChanged: (List<String>) -> Unit,
    onError: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val maxPhotos = 2
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Percorso come stringa + rememberSaveable: sopravvive alla chiusura del processo mentre l'app Fotocamera è in primo piano.
    var pendingCameraPath by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val limitedPhotos = photoPaths.distinct().take(maxPhotos)
    val canAddMore = limitedPhotos.size < maxPhotos

    val galleryMultipleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 2)
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val remainingSlots = (maxPhotos - limitedPhotos.size).coerceAtLeast(0)
            if (remainingSlots == 0) {
                onError("Massimo $maxPhotos foto per campana. Rimuovine una per sostituirla.")
                return@launch
            }
            val saved = mutableListOf<String>()
            for (uri in uris.take(remainingSlots)) {
                val path = saveUriToLocalPhotos(context, uri)
                if (path != null) saved.add(path)
            }
            if (saved.isNotEmpty()) {
                onPhotosChanged((limitedPhotos + saved).distinct().take(maxPhotos))
            } else {
                onError("Impossibile importare le foto selezionate dalla galleria.")
            }
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        val targetFile = pendingCameraPath?.let { File(it) }
        pendingCameraPath = null
        if (success) {
            val validPath = ensureValidCapturedPhoto(targetFile)
            if (validPath != null) {
                onPhotosChanged((limitedPhotos + validPath).distinct().take(maxPhotos))
            } else {
                targetFile?.delete()
                onError("Foto scattata non valida o vuota.")
            }
        } else {
            targetFile?.delete()
        }
    }

    fun launchCameraNow() {
        if (!canAddMore) {
            onError("Massimo $maxPhotos foto per campana. Rimuovine una per sostituirla.")
            return
        }
        try {
            val photoFile = createTempPhotoFile(context)
            val uri = FileProvider.getUriForFile(
                context,
                context.packageName + ".fileprovider",
                photoFile
            )
            pendingCameraPath = photoFile.absolutePath
            takePictureLauncher.launch(uri)
        } catch (e: Exception) {
            pendingCameraPath = null
            onError("Impossibile avviare la fotocamera: " + e.message)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraNow()
        } else {
            onError("Permesso fotocamera non concesso.")
        }
    }

    fun requestCameraWithPermission() {
        if (!canAddMore) {
            onError("Massimo $maxPhotos foto per campana. Rimuovine una per sostituirla.")
            return
        }
        val hasCameraPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasCameraPerm) {
            launchCameraNow()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF141B22))
            .border(1.dp, Color(0xFF263238), RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "FOTO CAMPANA (${limitedPhotos.size}/$maxPhotos)",
                style = MaterialTheme.typography.labelLarge,
                color = Color(0xFFD4AF37),
                fontWeight = FontWeight.Bold
            )
            if (limitedPhotos.isNotEmpty()) {
                Text(
                    text = "Svuota",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFFEF9A9A),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { onPhotosChanged(emptyList()) }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = {
                    galleryMultipleLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                enabled = canAddMore,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AddPhotoAlternate,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Galleria", maxLines = 1, softWrap = false)
            }

            Button(
                onClick = { requestCameraWithPermission() },
                enabled = canAddMore,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFD4AF37),
                    contentColor = Color(0xFF1A1405)
                ),
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PhotoCamera,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Fotocamera", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
        }

        if (limitedPhotos.isEmpty()) {
            Text(
                text = "Nessuna foto allegata. Puoi aggiungere fino a 2 foto da fotocamera o galleria.",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFB0BEC5)
            )
        } else {
            if (limitedPhotos.size == 2) {
                Text(
                    text = "Tocca una foto per impostarla come predefinita (Classico e Pergamena). Nel Bioacustico appaiono entrambe affiancate.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFB0BEC5)
                )
            }
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 2.dp)
            ) {
                itemsIndexed(limitedPhotos, key = { idx, path -> "${idx}_${path}" }) { index, path ->
                    val isDefault = index == 0
                    val thumbBitmap: Bitmap? = remember(path) {
                        val file = File(path)
                        if (!file.exists()) return@remember null
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(path, bounds)
                        val sample = maxOf(1, maxOf(bounds.outWidth / 240, bounds.outHeight / 240))
                        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
                    }
                    Box(
                        modifier = Modifier
                            .size(96.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF0D1217))
                            .border(
                                width = if (isDefault) 2.dp else 1.dp,
                                color = if (isDefault) Color(0xFFD4AF37) else Color(0xFF37474F),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                if (!isDefault) {
                                    val reordered = mutableListOf(path)
                                    reordered.addAll(limitedPhotos.filterIndexed { i, _ -> i != index })
                                    onPhotosChanged(reordered)
                                }
                            }
                    ) {
                        if (thumbBitmap != null && !thumbBitmap.isRecycled) {
                            Image(
                                bitmap = thumbBitmap.asImageBitmap(),
                                contentDescription = "Foto campana ${index + 1}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("N/D", color = Color.Gray, style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color(0xCC000000))
                                .clickable {
                                    val updated = limitedPhotos.toMutableList().also { it.removeAt(index) }
                                    onPhotosChanged(updated)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Rimuovi foto",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(if (isDefault) Color(0xDDD4AF37) else Color(0xBB0D1217))
                                .padding(vertical = 2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isDefault) "★ Predefinita" else "Imposta",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isDefault) Color(0xFF1A1405) else Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
