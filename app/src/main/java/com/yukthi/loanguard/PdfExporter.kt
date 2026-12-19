package com.yukthi.loanguard

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.StaticLayout
import android.text.TextPaint
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import com.yukthi.loanguard.core.EvidenceChain
import com.yukthi.loanguard.core.EvidenceRecord
import com.yukthi.loanguard.core.ExportArtefact
import com.yukthi.loanguard.core.RbiDirectory
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDate
import java.time.ZoneId

sealed interface ExportResult : ExportArtefact {
    /**
     * shareUri is set below API 29, where the PDF must be shared to leave the app. [remove] deletes the file this
     * export made (Day 8: used when the vault was deleted while the export ran).
     */
    data class Done(val message: String, val shareUri: Uri? = null, val remove: () -> Unit = {}) : ExportResult {
        override fun discard() = remove()
    }

    data class Failed(val message: String) : ExportResult {
        override fun discard() {}
    }
}

/** Builds the evidence report on this phone. */
object PdfExporter {
    private const val PAGE_WIDTH = 595 // A4 in points
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 48f
    private const val CONTENT_WIDTH = PAGE_WIDTH - 2 * MARGIN
    private const val BOTTOM = PAGE_HEIGHT - 64f
    private const val FOOTER =
        "Created on this device. Tamper-evident (hash chain), not tamper-proof. Not legal advice."

    /**
     * Returns null when [stillWanted] turned false before the file was made visible; the file is then removed.
     * [exportedAtMillis] is the time printed in the report and shown on screen for this export.
     */
    fun export(
        context: Context, records: List<EvidenceRecord>, chainIntact: Boolean,
        exportedAtMillis: Long = System.currentTimeMillis(), stillWanted: () -> Boolean = { true }
    ): ExportResult? {
        val document = PdfDocument()
        return try {
            Writer(document, DirectoryLoader.load(context).directory).write(records, chainIntact, exportedAtMillis)
            val name = "LoanGuard-evidence-${LocalDate.now(ZoneId.of("Asia/Kolkata"))}.pdf"
            if (Build.VERSION.SDK_INT >= 29) saveToDownloads(context, document, name, stillWanted)
            else saveForSharing(context, document, name, stillWanted)
        } catch (e: Exception) {
            ExportResult.Failed(context.getString(R.string.pdf_failed))
        } finally {
            document.close()
        }
    }

    /** Writes the report to [out] and returns the number of pages. */
    fun write(records: List<EvidenceRecord>, chainIntact: Boolean, out: OutputStream): Int {
        val document = PdfDocument()
        return try {
            Writer(document, null).write(records, chainIntact, System.currentTimeMillis())
            document.writeTo(out)
            document.pages.size
        } finally {
            document.close()
        }
    }

    /** The report's text blocks for [records], without saving anything. For tests only. */
    internal fun reportText(records: List<EvidenceRecord>, chainIntact: Boolean, exportedAtMillis: Long): List<String> {
        val document = PdfDocument()
        return try {
            Writer(document, null).also { it.write(records, chainIntact, exportedAtMillis) }.written.toList()
        } finally {
            document.close()
        }
    }

    /** Removes the temporary copies made for sharing below API 29. */
    fun deleteCached(context: Context) {
        File(context.cacheDir, "exports").deleteRecursively()
    }

    @RequiresApi(29)
    private fun saveToDownloads(context: Context, document: PdfDocument, name: String, stillWanted: () -> Boolean): ExportResult? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("No Downloads entry")
        try {
            val out: OutputStream = resolver.openOutputStream(uri) ?: throw IOException("No output stream")
            out.use { document.writeTo(it) }
            // Day 8: never publish a report of evidence that was deleted meanwhile.
            if (!stillWanted()) {
                resolver.delete(uri, null, null)
                return null
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        // The system adds "(1)" and so on when the name is already taken.
        val savedName = resolver.query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: name
        return ExportResult.Done(context.getString(R.string.pdf_saved, savedName), remove = { resolver.delete(uri, null, null) })
    }

    private fun saveForSharing(context: Context, document: PdfDocument, name: String, stillWanted: () -> Boolean): ExportResult? {
        val folder = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(folder, name)
        file.outputStream().use { document.writeTo(it) }
        if (!stillWanted()) {
            file.delete()
            return null
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        return ExportResult.Done(context.getString(R.string.pdf_ready), uri, remove = { file.delete() })
    }

    /** Lays text out line by line and starts a new page when the current one is full. */
    private class Writer(private val document: PdfDocument, private val directory: RbiDirectory?) {
        private val title = paint(18f, bold = true)
        private val heading = paint(13f, bold = true)
        private val body = paint(11.5f)
        private val small = paint(9f, color = Color.DKGRAY)
        private var page: PdfDocument.Page? = null
        private var number = 0
        private var y = MARGIN

        fun write(records: List<EvidenceRecord>, chainIntact: Boolean, exportedAtMillis: Long) {
            newPage()
            text("LoanGuard evidence report", title)
            gap(8f)
            text("Generated: ${formatIst(exportedAtMillis)}", body)
            text("Times come from this phone's clock.", body)
            text("This export: ${records.size} records (a snapshot taken when the export started).", body)
            text("This export's head hash: ${records.lastOrNull()?.hash ?: EvidenceChain.GENESIS}", body)
            text(
                if (chainIntact) "Chain check: verified. No change to the records was detected."
                else "Chain check: FAILED. The records were changed after they were saved.",
                body
            )

            records.forEachIndexed { i, record ->
                val info = details(record, directory)
                gap(16f)
                keepTogether(70f)
                text("Record ${i + 1}", heading)
                text("${if (savedByUser(record.source)) "Saved on" else "Received"}: ${formatIst(record.timestampMillis)}", body)
                text(
                    "Source: " + when (record.source) {
                        MANUAL_SOURCE -> "added by hand"
                        LINK_GUARD_SOURCE -> "Saved from Link Guard"
                        else -> record.source
                    },
                    body
                )
                text("$REANALYSED: ${info.categories.joinToString(", ").ifEmpty { "no threat wording found" }}", body)
                if (info.outsideHours) text("Arrived outside 08:00-19:00 IST.", body)
                gap(4f)
                text(record.text, body)
            }

            gap(20f)
            keepTogether(120f)
            text("What to do next", heading)
            gap(4f)
            text("- National Cyber Crime Helpline: 1930 (24 hours). Official portal: cybercrime.gov.in", body)
            text(
                "- Report the app to the lender's Grievance Redressal Officer. " +
                    "RBI's Digital Lending Apps directory lists the lender's officer.",
                body
            )
            text("- If you feel overwhelmed: Tele-MANAS 14416 (free, 24x7 mental-health helpline).", body)
            finishPage()
        }

        private fun paint(size: Float, bold: Boolean = false, color: Int = Color.BLACK) =
            TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.LINEAR_TEXT_FLAG or Paint.SUBPIXEL_TEXT_FLAG).also {
                it.textSize = size
                it.color = color
                // Default typeface, so Telugu and Hindi fall back to the system fonts.
                it.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }

        private fun layout(text: String, paint: TextPaint): StaticLayout =
            StaticLayout.Builder.obtain(text, 0, text.length, paint, CONTENT_WIDTH.toInt())
                .setLineSpacing(2f, 1f)
                .build()

        /** Every text block written, in order; read only by tests (instrumented) to check the report's wording. */
        val written = ArrayList<String>()

        private fun text(value: String, paint: TextPaint) {
            written.add(value)
            val layout = layout(value, paint)
            for (line in 0 until layout.lineCount) {
                val top = layout.getLineTop(line)
                val height = (layout.getLineBottom(line) - top).toFloat()
                keepTogether(height)
                val canvas: Canvas = page!!.canvas
                val start = layout.getLineStart(line)
                val end = layout.getLineVisibleEnd(line)
                canvas.drawText(value, start, end, MARGIN, y + (layout.getLineBaseline(line) - top), paint)
                y += height
            }
        }

        private fun gap(height: Float) {
            y += height
        }

        private fun keepTogether(height: Float) {
            if (y + height > BOTTOM) {
                finishPage()
                newPage()
            }
        }

        private fun newPage() {
            number++
            page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, number).create())
            y = MARGIN
        }

        private fun finishPage() {
            val current = page ?: return
            current.canvas.drawText(FOOTER, MARGIN, PAGE_HEIGHT - 36f, small)
            current.canvas.drawText("Page $number", MARGIN, PAGE_HEIGHT - 22f, small)
            document.finishPage(current)
            page = null
        }
    }
}
