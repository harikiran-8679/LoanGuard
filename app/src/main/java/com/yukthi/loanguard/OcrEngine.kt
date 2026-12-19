// The platform ExifInterface reads orientation correctly from API 24 and minSdk is 26, so no extra library is added.
@file:Suppress("ExifInterface")

package com.yukthi.loanguard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.yukthi.loanguard.core.Ocr
import com.yukthi.loanguard.core.OcrChoice
import com.yukthi.loanguard.core.OcrLanguage
import com.yukthi.loanguard.core.OcrSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class OcrError { UNREADABLE, TOO_LARGE, TIMEOUT, ENGINE }

sealed interface OcrOutcome {
    /**
     * [latin] and [devanagari] are each recognizer's own text (null when it was not run). [confidences] are ML Kit's
     * per-line confidence values of the recognizer whose text was chosen (empty when none). In memory only.
     */
    data class Read(
        val choice: OcrChoice, val bands: Int, val millis: Long,
        val latin: String? = null, val devanagari: String? = null, val confidences: List<Float> = emptyList()
    ) : OcrOutcome
    data class Failed(val error: OcrError) : OcrOutcome
}

/**
 * Reads text from an image on this phone with ML Kit's bundled models. The image is decoded into memory only.
 * Nothing is written, and the text is never logged.
 */
object OcrEngine {
    private const val TIMEOUT_MILLIS = 45_000L
    private const val OCR_DIR = "ocr"

    /** Folder for camera photos waiting to be read. */
    fun cameraDir(context: Context): File = File(context.cacheDir, OCR_DIR).apply { mkdirs() }

    /** Removes camera photos left behind if the app was stopped while reading one. */
    fun clearLeftovers(context: Context) {
        try {
            File(context.cacheDir, OCR_DIR).listFiles()?.forEach { it.delete() }
        } catch (e: Exception) {
            // Nothing to clean, or the folder is not there.
        }
    }

    /**
     * Reads [uri]. When [deleteAfter] is given (a camera photo in this app's cache) it is deleted in every case,
     * including failure and cancellation.
     */
    suspend fun read(context: Context, uri: Uri, language: OcrLanguage, deleteAfter: File? = null): OcrOutcome = try {
        val start = SystemClock.elapsedRealtime()
        withTimeoutOrNull(TIMEOUT_MILLIS) { recognize(context, uri, language, start) } ?: OcrOutcome.Failed(OcrError.TIMEOUT)
    } finally {
        deleteAfter?.let { withContext(Dispatchers.IO) { it.delete() } }
    }

    private suspend fun recognize(context: Context, uri: Uri, language: OcrLanguage, start: Long): OcrOutcome {
        val resolver = context.contentResolver
        val (width, height, rotation) = withContext(Dispatchers.IO) {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            try {
                resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            } catch (e: Exception) {
                return@withContext Triple(-1, -1, 0)
            }
            Triple(opts.outWidth, opts.outHeight, rotationOf(context, uri))
        }
        if (width <= 0 || height <= 0) return OcrOutcome.Failed(OcrError.UNREADABLE)

        // A rotated photo is decoded whole and turned upright; a tall screenshot is read band by band.
        val plan = Ocr.plan(width, height, allowTiles = rotation == 0)
        val useLatin = language != OcrLanguage.HINDI
        val useDeva = language != OcrLanguage.ENGLISH
        val latin = if (useLatin) TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) else null
        val deva = if (useDeva) TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build()) else null
        val latinParts = ArrayList<String>()
        val devaParts = ArrayList<String>()
        val latinConf = ArrayList<Float>()
        val devaConf = ArrayList<Float>()
        try {
            val region = if (plan.tiles.size > 1) withContext(Dispatchers.IO) { regionDecoder(context, uri) } else null
            try {
                for (band in plan.tiles) {
                    currentCoroutineContext().ensureActive()
                    val bitmap = withContext(Dispatchers.IO) {
                        decode(context, uri, plan.sample, band, width, region, rotation)
                    } ?: return OcrOutcome.Failed(OcrError.UNREADABLE)
                    try {
                        val image = InputImage.fromBitmap(bitmap, 0)
                        latin?.let { r ->
                            val t = r.process(image).await()
                            latinParts += t.text
                            t.textBlocks.forEach { b -> b.lines.forEach { latinConf += it.confidence } }
                        }
                        deva?.let { r ->
                            val t = r.process(image).await()
                            devaParts += t.text
                            t.textBlocks.forEach { b -> b.lines.forEach { devaConf += it.confidence } }
                        }
                    } finally {
                        bitmap.recycle()
                    }
                }
            } finally {
                region?.recycle()
            }
        } catch (e: OutOfMemoryError) {
            return OcrOutcome.Failed(OcrError.TOO_LARGE)
        } catch (e: IOException) {
            return OcrOutcome.Failed(OcrError.UNREADABLE)
        } catch (e: IllegalArgumentException) {
            return OcrOutcome.Failed(OcrError.UNREADABLE)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            return OcrOutcome.Failed(OcrError.ENGINE)
        } finally {
            latin?.close()
            deva?.close()
        }
        val latinText = if (useLatin) Ocr.clean(Ocr.joinTiles(latinParts)) else null
        val devaText = if (useDeva) Ocr.clean(Ocr.joinTiles(devaParts)) else null
        val choice = Ocr.choose(latinText, devaText, language)
        val confidences = when (choice.source) {
            OcrSource.LATIN -> latinConf
            OcrSource.DEVANAGARI -> devaConf
            OcrSource.NONE -> emptyList()
        }
        return OcrOutcome.Read(
            choice, plan.tiles.size, SystemClock.elapsedRealtime() - start, latinText, devaText, confidences
        )
    }

    // The platform ExifInterface reads orientation correctly from API 24; minSdk is 26, so no extra library is needed.
    @SuppressLint("ExifInterface")
    private fun rotationOf(context: Context, uri: Uri): Int = try {
        context.contentResolver.openInputStream(uri)?.use {
            when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_TRANSPOSE -> 90
                ExifInterface.ORIENTATION_ROTATE_180, ExifInterface.ORIENTATION_FLIP_VERTICAL -> 180
                ExifInterface.ORIENTATION_ROTATE_270, ExifInterface.ORIENTATION_TRANSVERSE -> 270
                else -> 0
            }
        } ?: 0
    } catch (e: Exception) {
        0
    }

    @Suppress("DEPRECATION")
    private fun regionDecoder(context: Context, uri: Uri): BitmapRegionDecoder? =
        context.contentResolver.openInputStream(uri)?.use {
            if (Build.VERSION.SDK_INT >= 31) BitmapRegionDecoder.newInstance(it)
            else BitmapRegionDecoder.newInstance(it, false)
        }

    private fun decode(
        context: Context, uri: Uri, sample: Int, band: IntRange, width: Int, region: BitmapRegionDecoder?, rotation: Int
    ): Bitmap? {
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = if (region != null) {
            region.decodeRegion(Rect(0, band.first, width, band.last + 1), opts)
        } else {
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        } ?: return null
        if (rotation == 0) return bitmap
        val turned = Bitmap.createBitmap(
            bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(rotation.toFloat()) }, true
        )
        if (turned !== bitmap) bitmap.recycle()
        return turned
    }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { cont.resume(it) }
        addOnFailureListener { cont.resumeWithException(it) }
        addOnCanceledListener { cont.cancel() }
    }
}
