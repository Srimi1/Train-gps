package com.railtrace.app.ui.map

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.railtrace.app.journey.TicketJourney
import com.railtrace.app.journey.TicketSearch
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Read a user-selected text PDF in memory. No persistent URI permission or ticket copy. */
internal suspend fun readTicketPdf(context: Context, uri: Uri): List<TicketJourney>? = withContext(Dispatchers.IO) {
    if (uri.scheme != "content") return@withContext null
    try {
        val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16_384)
            while (true) {
                ensureActive()
                val count = stream.read(buffer)
                if (count < 0) break
                if (out.size() + count > 5 * 1024 * 1024) return@withContext null
                out.write(buffer, 0, count)
            }
            out.toByteArray()
        } ?: return@withContext null
        if (bytes.size < 5 || String(bytes, 0, 5, Charsets.US_ASCII) != "%PDF-") return@withContext null
        PDFBoxResourceLoader.init(context.applicationContext)
        PDDocument.load(bytes).use { document ->
            if (document.isEncrypted || document.numberOfPages !in 1..12) return@withContext null
            ensureActive()
            // Preserve page boundaries so details from different tickets cannot be combined.
            val pages = (1..document.numberOfPages).map { page ->
                ensureActive()
                PDFTextStripper().apply {
                    sortByPosition = true
                    startPage = page
                    endPage = page
                }.getText(document).take(8_000)
            }
            TicketSearch.parsePages(pages).ifEmpty { null }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
