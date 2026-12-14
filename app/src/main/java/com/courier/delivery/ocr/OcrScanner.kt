package com.courier.delivery.ocr

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Reads text from an image on the phone itself with ML Kit (Latin script).
 * No API key and no internet needed: the model is bundled in the APK.
 */
object OcrScanner {

    /** From a photo file/URI (gallery picker). */
    suspend fun readLines(context: Context, uri: Uri): List<String> {
        val image = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, uri) }
        return recognize(image)
    }

    /** From a camera frame held in memory: nothing is saved on the phone. */
    suspend fun readLines(bitmap: Bitmap, rotationDegrees: Int): List<String> {
        return recognize(InputImage.fromBitmap(bitmap, rotationDegrees))
    }

    private suspend fun recognize(image: InputImage): List<String> {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            suspendCancellableCoroutine { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { result ->
                        cont.resume(result.textBlocks.flatMap { block -> block.lines.map { it.text } })
                    }
                    .addOnFailureListener { e -> cont.resumeWithException(e) }
            }
        } finally {
            recognizer.close()
        }
    }
}
