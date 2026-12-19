package com.yukthi.loanguard

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import com.yukthi.loanguard.core.EvidenceJson
import com.yukthi.loanguard.core.EvidenceRecord
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Writes the evidence as JSON for tools/verify_evidence.py. Only after an explicit tap and a confirmation, because
 * the file is NOT encrypted. Records are written as stored; hashing is unchanged.
 */
object JsonExporter {
    /** Returns null when [stillWanted] turned false before the file was made visible; the file is then removed. */
    fun export(
        context: Context, records: List<EvidenceRecord>, exportedAtMillis: Long = System.currentTimeMillis(),
        stillWanted: () -> Boolean = { true }
    ): ExportResult? = try {
        val version = try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown"
        } catch (e: Exception) {
            "unknown"
        }
        val at = Instant.ofEpochMilli(exportedAtMillis).truncatedTo(ChronoUnit.SECONDS).toString()
        val bytes = EvidenceJson.encode(records, version, at)
            .toByteArray(Charsets.UTF_8)
        val name = "LoanGuard-evidence-${LocalDate.now(ZoneId.of("Asia/Kolkata"))}.json"
        if (Build.VERSION.SDK_INT >= 29) saveToDownloads(context, bytes, name, stillWanted)
        else saveForSharing(context, bytes, name, stillWanted)
    } catch (e: Exception) {
        ExportResult.Failed(context.getString(R.string.ev_json_failed))
    }

    @RequiresApi(29)
    private fun saveToDownloads(context: Context, bytes: ByteArray, name: String, stillWanted: () -> Boolean): ExportResult? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "application/json")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: throw IOException("No Downloads entry")
        try {
            (resolver.openOutputStream(uri) ?: throw IOException("No output stream")).use { it.write(bytes) }
            if (!stillWanted()) {
                resolver.delete(uri, null, null)
                return null
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        val savedName = resolver.query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: name
        return ExportResult.Done(context.getString(R.string.ev_json_saved, savedName), remove = { resolver.delete(uri, null, null) })
    }

    private fun saveForSharing(context: Context, bytes: ByteArray, name: String, stillWanted: () -> Boolean): ExportResult? {
        val folder = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(folder, name)
        file.writeBytes(bytes)
        if (!stillWanted()) {
            file.delete()
            return null
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        return ExportResult.Done(context.getString(R.string.ev_json_ready), uri, remove = { file.delete() })
    }
}
