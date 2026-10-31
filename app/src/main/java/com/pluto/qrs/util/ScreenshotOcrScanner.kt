package com.pluto.qrs.util

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

data class ScreenshotItem(
    val uri: Uri,
    val name: String,
    val path: String,
    val formattedTime: String = "",
    val extractedAwbs: List<String> = emptyList()
)

object ScreenshotOcrScanner {

    /**
     * Formats timestamp into "hh:mm AM/PM dd/mm/yyyy" by parsing filename or MediaStore DATE_MODIFIED.
     */
    fun formatCreationTime(dateModifiedSecs: Long, displayName: String): String {
        val filenameRegex = Regex("""(\d{8})-(\d{6})""")
        val match = filenameRegex.find(displayName)
        if (match != null) {
            val (datePart, timePart) = match.destructured
            try {
                val parser = SimpleDateFormat("yyyyMMddHHmmss", Locale.US)
                val date = parser.parse("$datePart$timePart")
                if (date != null) {
                    val formatter = SimpleDateFormat("hh:mm a dd/MM/yyyy", Locale.US)
                    return formatter.format(date)
                }
            } catch (_: Exception) {}
        }

        if (dateModifiedSecs > 0) {
            val formatter = SimpleDateFormat("hh:mm a dd/MM/yyyy", Locale.US)
            return formatter.format(Date(dateModifiedSecs * 1000L))
        }

        return "Unknown time"
    }

    /**
     * Fetches up to [limit] (max 35) most recent screenshot items from MediaStore.
     */
    suspend fun fetchRecentScreenshotDetails(context: Context, limit: Int = 35): List<ScreenshotItem> = withContext(Dispatchers.IO) {
        val itemsList = mutableListOf<ScreenshotItem>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

        val projection = mutableListOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.DATA
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Images.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        val sortOrder = "${MediaStore.Images.Media.DATE_MODIFIED} DESC"

        try {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                sortOrder
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val dateModColumn = cursor.getColumnIndex(MediaStore.Images.Media.DATE_MODIFIED)
                val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val dataColumn = cursor.getColumnIndex(MediaStore.Images.Media.DATA)
                val relPathColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH) else -1

                var count = 0
                while (cursor.moveToNext() && count < limit.coerceAtMost(35)) {
                    val displayName = cursor.getString(nameColumn) ?: ""
                    if (displayName.contains("Amazon Mobile Delivery", ignoreCase = true)) {
                        val id = cursor.getLong(idColumn)
                        val dateModifiedSecs = if (dateModColumn >= 0) cursor.getLong(dateModColumn) else 0L
                        val contentUri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                        val rawDataPath = if (dataColumn >= 0) cursor.getString(dataColumn) else null
                        val rawRelPath = if (relPathColumn >= 0) cursor.getString(relPathColumn) else null

                        val filePath: String = when {
                            !rawDataPath.isNullOrBlank() && rawDataPath.contains(displayName) -> rawDataPath
                            !rawDataPath.isNullOrBlank() -> if (rawDataPath.endsWith("/")) "$rawDataPath$displayName" else "$rawDataPath/$displayName"
                            !rawRelPath.isNullOrBlank() -> "/storage/emulated/0/${rawRelPath.trim('/')}/$displayName"
                            else -> "/storage/emulated/0/Pictures/Screenshots/$displayName"
                        }

                        val timeString = formatCreationTime(dateModifiedSecs, displayName)

                        itemsList.add(
                            ScreenshotItem(
                                uri = contentUri,
                                name = displayName,
                                path = filePath,
                                formattedTime = timeString
                            )
                        )
                        count++
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        return@withContext itemsList
    }

    /**
     * Runs ML Kit OCR on each ScreenshotItem and extracts 12-digit AWBs found.
     */
    suspend fun scanScreenshotItemsForAwbs(
        context: Context,
        items: List<ScreenshotItem>,
        onProgress: (scanned: Int, total: Int) -> Unit
    ): List<ScreenshotItem> = withContext(Dispatchers.Default) {
        val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val updatedItems = mutableListOf<ScreenshotItem>()

        for ((index, item) in items.withIndex()) {
            var awbs = emptyList<String>()
            try {
                val inputImage = InputImage.fromFilePath(context, item.uri)
                val recognizedText = processImageText(textRecognizer, inputImage)
                android.util.Log.d("OCR_DEBUG", "Item: ${item.name}, Text:\n$recognizedText")
                if (recognizedText != null) {
                    awbs = AwbUtils.extractAwbs(recognizedText)
                    android.util.Log.d("OCR_DEBUG", "Item: ${item.name}, Extracted AWBs: $awbs")
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            updatedItems.add(item.copy(extractedAwbs = awbs))
            onProgress(index + 1, items.size)
        }

        return@withContext updatedItems
    }

    /**
     * Launches photo viewer specifically targeted to Google Files app (`com.google.android.apps.nbu.files`).
     */
    fun openPhotoViewer(context: Context, uri: Uri) {
        val preferredPackages = listOf(
            "com.google.android.apps.nbu.files",
            "com.google.android.documentsui",
            "com.google.android.apps.photos"
        )

        var launched = false
        for (pkg in preferredPackages) {
            try {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "image/*")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    setPackage(pkg)
                }
                context.startActivity(intent)
                launched = true
                break
            } catch (_: Exception) {
                // Try next preferred package
            }
        }

        if (!launched) {
            try {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "image/*")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(intent)
            } catch (e: Exception) {
                Toast.makeText(context, "Cannot open photo viewer", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private suspend fun processImageText(
        recognizer: com.google.mlkit.vision.text.TextRecognizer,
        image: InputImage
    ): String? = suspendCancellableCoroutine { continuation ->
        recognizer.process(image)
            .addOnSuccessListener { visionText ->
                if (continuation.isActive) {
                    continuation.resume(visionText.text)
                }
            }
            .addOnFailureListener {
                if (continuation.isActive) {
                    continuation.resume(null)
                }
            }
    }
}
