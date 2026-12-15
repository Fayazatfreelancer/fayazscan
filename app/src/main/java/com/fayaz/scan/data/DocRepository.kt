package com.fayaz.scan.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.fayaz.scan.R
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One scanned document: a name plus an ordered list of page images. */
data class ScanDoc(
    val id: String,
    val name: String,
    val created: Long,
    val pages: List<File>,
) {
    val thumb: File? get() = pages.firstOrNull()
}

/**
 * Stores every document privately on the phone:
 *   files/docs/<id>/meta.json   (name, date, page order)
 *   files/docs/<id>/pages/<n>.jpg (the cleaned page images)
 * PDFs are generated on demand, so pages can be added, removed, rotated and reordered.
 */
class DocRepository(private val context: Context) {

    private val root = File(context.filesDir, "docs").apply { mkdirs() }
    private val exportDir get() = File(context.cacheDir, "export").apply { mkdirs() }
    private var counter = 0

    // ---------- reading ----------

    fun listDocs(): List<ScanDoc> =
        root.listFiles()
            ?.filter { it.isDirectory }
            ?.mapNotNull { load(it) }
            ?.sortedByDescending { it.created }
            ?: emptyList()

    fun get(id: String): ScanDoc? = load(File(root, id))

    private fun load(dir: File): ScanDoc? {
        val meta = File(dir, "meta.json")
        if (!meta.exists()) return null
        return try {
            val j = JSONObject(meta.readText())
            val order = j.optJSONArray("pages") ?: JSONArray()
            val pagesDir = File(dir, "pages")
            val pages = (0 until order.length())
                .map { File(pagesDir, order.getString(it)) }
                .filter { it.exists() }
            ScanDoc(dir.name, j.optString("name", "Scan"), j.optLong("created"), pages)
        } catch (e: Exception) {
            null
        }
    }

    private fun writeMeta(id: String, name: String, created: Long, pages: List<String>) {
        val j = JSONObject()
            .put("name", name)
            .put("created", created)
            .put("pages", JSONArray(pages))
        File(File(root, id), "meta.json").writeText(j.toString())
    }

    private fun pagesDir(id: String) = File(File(root, id), "pages").apply { mkdirs() }

    private fun newPageName(): String = "p_${System.currentTimeMillis()}_${counter++}.jpg"

    private fun copyUri(uri: Uri, dest: File) {
        val input = context.contentResolver.openInputStream(uri)
            ?: error("Could not read the scanned page")
        input.use { i -> dest.outputStream().use { o -> i.copyTo(o) } }
    }

    // ---------- writing ----------

    fun createDoc(uris: List<Uri>): String {
        val now = System.currentTimeMillis()
        val id = "doc_$now"
        val dir = pagesDir(id)
        val names = uris.map { uri -> newPageName().also { copyUri(uri, File(dir, it)) } }
        writeMeta(id, defaultName(now), now, names)
        return id
    }

    fun addPages(id: String, uris: List<Uri>) {
        val doc = get(id) ?: return
        val dir = pagesDir(id)
        val added = uris.map { uri -> newPageName().also { copyUri(uri, File(dir, it)) } }
        writeMeta(id, doc.name, doc.created, doc.pages.map { it.name } + added)
    }

    fun rename(id: String, name: String) {
        val doc = get(id) ?: return
        writeMeta(id, name, doc.created, doc.pages.map { it.name })
    }

    fun delete(id: String) {
        File(root, id).deleteRecursively()
    }

    /** Removes one page. Returns how many pages are left. */
    fun deletePage(id: String, index: Int): Int {
        val doc = get(id) ?: return 0
        val page = doc.pages.getOrNull(index) ?: return doc.pages.size
        page.delete()
        val rest = doc.pages.filterIndexed { i, _ -> i != index }.map { it.name }
        writeMeta(id, doc.name, doc.created, rest)
        return rest.size
    }

    /** Rotates a page 90° clockwise (saved as a new file so thumbnails refresh). */
    fun rotatePage(id: String, index: Int) {
        val doc = get(id) ?: return
        val page = doc.pages.getOrNull(index) ?: return
        val src = BitmapFactory.decodeFile(page.path) ?: return
        val rotated = Bitmap.createBitmap(
            src, 0, 0, src.width, src.height, Matrix().apply { postRotate(90f) }, true
        )
        val newName = newPageName()
        File(pagesDir(id), newName).outputStream().use {
            rotated.compress(Bitmap.CompressFormat.JPEG, 92, it)
        }
        src.recycle()
        rotated.recycle()
        page.delete()
        val names = doc.pages.map { it.name }.toMutableList()
        names[index] = newName
        writeMeta(id, doc.name, doc.created, names)
    }

    /** Moves a page earlier (delta = -1) or later (delta = +1). Returns its new index. */
    fun movePage(id: String, index: Int, delta: Int): Int {
        val doc = get(id) ?: return index
        val target = index + delta
        if (index !in doc.pages.indices || target !in doc.pages.indices) return index
        val names = doc.pages.map { it.name }.toMutableList()
        val tmp = names[index]
        names[index] = names[target]
        names[target] = tmp
        writeMeta(id, doc.name, doc.created, names)
        return target
    }

    // ---------- export ----------

    fun buildPdf(doc: ScanDoc): File {
        require(doc.pages.isNotEmpty()) { "This document has no pages" }
        val out = File(exportDir, safeFileName(doc.name) + ".pdf")
        val pdf = PdfDocument()
        try {
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            doc.pages.forEachIndexed { i, file ->
                val bmp = decodeScaled(file, 1800) ?: return@forEachIndexed
                // A4 width (595pt); height follows the page's own shape
                val w = 595
                val h = (w.toFloat() * bmp.height / bmp.width).toInt().coerceAtLeast(1)
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(w, h, i + 1).create())
                page.canvas.drawBitmap(bmp, null, Rect(0, 0, w, h), paint)
                pdf.finishPage(page)
                bmp.recycle()
            }
            out.outputStream().use { pdf.writeTo(it) }
        } finally {
            pdf.close()
        }
        return out
    }

    fun exportPageImage(doc: ScanDoc, index: Int): File {
        val page = doc.pages.getOrNull(index) ?: error("Page not found")
        val out = File(exportDir, "${safeFileName(doc.name)} - page ${index + 1}.jpg")
        page.copyTo(out, overwrite = true)
        return out
    }

    /** Saves the PDF where the user can find it. Returns a readable location. */
    fun saveToDownloads(doc: ScanDoc): String {
        val pdf = buildPdf(doc)
        val appName = context.getString(R.string.app_name)
        return if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, pdf.name)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + appName)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create the file in Downloads")
            val output = resolver.openOutputStream(uri) ?: error("Could not write to Downloads")
            output.use { o -> pdf.inputStream().use { it.copyTo(o) } }
            "Downloads/$appName"
        } else {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
                ?: error("Storage not available")
            pdf.copyTo(File(dir, pdf.name), overwrite = true)
            dir.absolutePath
        }
    }

    // ---------- OCR ----------

    /** Reads the text on every page, on the device (no internet needed). Call off the main thread. */
    fun recognizeText(doc: ScanDoc, onProgress: (Int, Int) -> Unit): String {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val sb = StringBuilder()
            doc.pages.forEachIndexed { i, file ->
                onProgress(i + 1, doc.pages.size)
                val bmp = decodeScaled(file, 2400) ?: return@forEachIndexed
                val result = Tasks.await(recognizer.process(InputImage.fromBitmap(bmp, 0)))
                val text = result.text.trim()
                if (text.isNotEmpty()) {
                    if (doc.pages.size > 1) sb.append("— Page ${i + 1} —\n")
                    sb.append(text).append("\n\n")
                }
            }
            return sb.toString().trim()
        } finally {
            recognizer.close()
        }
    }

    // ---------- helpers ----------

    private fun decodeScaled(file: File, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun safeFileName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "scan" }

    companion object {
        fun defaultName(time: Long): String =
            "Scan " + SimpleDateFormat("dd MMM yyyy HH.mm", Locale.getDefault()).format(Date(time))

        fun formatDate(time: Long): String =
            SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(time))
    }
}
