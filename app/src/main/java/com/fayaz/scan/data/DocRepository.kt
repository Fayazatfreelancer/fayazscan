package com.fayaz.scan.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.fayaz.scan.R
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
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
    val folder: String,
) {
    val thumb: File? get() = pages.firstOrNull()
}

enum class PageSize(val label: String) { AUTO("Fit to page"), A4("A4"), LETTER("Letter") }

enum class Quality(val label: String, val maxDim: Int, val jpeg: Int) {
    LOW("Small file", 1200, 60),
    MEDIUM("Standard", 1800, 78),
    HIGH("High quality", 2600, 92),
}

data class PdfOptions(
    val pageSize: PageSize = PageSize.AUTO,
    val quality: Quality = Quality.MEDIUM,
    val watermark: String = "",
    val password: String = "",
)

/**
 * Stores every document privately on the phone:
 *   files/docs/<id>/meta.json     (name, date, folder, page order)
 *   files/docs/<id>/pages/<n>.jpg (the cleaned page images)
 *   files/folders.json            (folder names)
 *   files/signatures/<n>.png      (saved signatures)
 * PDFs are generated on demand, so pages can be edited at any time.
 */
class DocRepository(private val context: Context) {

    private val root = File(context.filesDir, "docs").apply { mkdirs() }
    private val foldersFile = File(context.filesDir, "folders.json")
    private val signDir get() = File(context.filesDir, "signatures").apply { mkdirs() }
    private val exportDir get() = File(context.cacheDir, "export").apply { mkdirs() }
    private var counter = 0

    private val appName get() = context.getString(R.string.app_name)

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
            ScanDoc(dir.name, j.optString("name", "Scan"), j.optLong("created"), pages, j.optString("folder", ""))
        } catch (e: Exception) {
            null
        }
    }

    private fun writeMeta(id: String, name: String, created: Long, pages: List<String>, folder: String) {
        val j = JSONObject()
            .put("name", name)
            .put("created", created)
            .put("folder", folder)
            .put("pages", JSONArray(pages))
        File(File(root, id), "meta.json").writeText(j.toString())
    }

    private fun save(doc: ScanDoc, name: String = doc.name, pages: List<String> = doc.pages.map { it.name }, folder: String = doc.folder) =
        writeMeta(doc.id, name, doc.created, pages, folder)

    private fun pagesDir(id: String) = File(File(root, id), "pages").apply { mkdirs() }

    private fun newPageName(): String = "p_${System.currentTimeMillis()}_${counter++}.jpg"

    private fun newDocId(): String = "doc_${System.currentTimeMillis()}_${counter++}"

    private fun copyUri(uri: Uri, dest: File) {
        val input = context.contentResolver.openInputStream(uri)
            ?: error("Could not read the scanned page")
        input.use { i -> dest.outputStream().use { o -> i.copyTo(o) } }
    }

    private fun writeJpeg(bmp: Bitmap, dest: File, quality: Int = 92) {
        dest.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, quality, it) }
    }

    /** Creates a document from page files already written by [fill]. */
    private fun newDoc(name: String, folder: String, fill: (dir: File) -> List<String>): String {
        val now = System.currentTimeMillis()
        val id = newDocId()
        val names = fill(pagesDir(id))
        if (names.isEmpty()) {
            File(root, id).deleteRecursively()
            error("No pages were found")
        }
        writeMeta(id, name.ifBlank { defaultName(now) }, now, names, folder)
        return id
    }

    // ---------- creating documents ----------

    /** Pages straight from the document scanner (already cropped and cleaned). */
    fun createDoc(uris: List<Uri>, folder: String = "", name: String = ""): String =
        newDoc(name, folder) { dir -> uris.map { uri -> newPageName().also { copyUri(uri, File(dir, it)) } } }

    /** Photos picked from the gallery: turned upright and resized. */
    fun importImages(uris: List<Uri>, folder: String = ""): String =
        newDoc("", folder) { dir ->
            uris.mapNotNull { uri ->
                val bmp = decodeUri(uri, 3000) ?: return@mapNotNull null
                newPageName().also { writeJpeg(bmp, File(dir, it)); bmp.recycle() }
            }
        }

    /** Turns each page of a PDF into a page image. */
    fun importPdf(uri: Uri, folder: String = ""): String {
        val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: error("Could not open the PDF")
        val baseName = queryName(uri)?.removeSuffix(".pdf")?.removeSuffix(".PDF") ?: ""
        return pfd.use { fd ->
            val renderer = try {
                PdfRenderer(fd)
            } catch (e: SecurityException) {
                error("This PDF is password protected")
            }
            renderer.use { r ->
                newDoc(baseName, folder) { dir ->
                    (0 until r.pageCount).map { i ->
                        r.openPage(i).use { page ->
                            val scale = (2000f / maxOf(page.width, page.height)).coerceAtMost(3f)
                            val w = (page.width * scale).toInt().coerceAtLeast(1)
                            val h = (page.height * scale).toInt().coerceAtLeast(1)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            newPageName().also { writeJpeg(bmp, File(dir, it)); bmp.recycle() }
                        }
                    }
                }
            }
        }
    }

    /** Front and back of a card placed together on one A4 page. */
    fun createIdCard(uris: List<Uri>, folder: String = ""): String {
        val cards = uris.take(2).mapNotNull { decodeUri(it, 2000) }
        require(cards.isNotEmpty()) { "No card was scanned" }
        val page = ImageTools.combineCards(cards)
        cards.forEach { it.recycle() }
        val now = System.currentTimeMillis()
        return newDoc("ID Card " + dateStamp(now), folder) { dir ->
            listOf(newPageName().also { writeJpeg(page, File(dir, it)); page.recycle() })
        }
    }

    /** Open-book scans: each wide photo is split into a left and a right page. */
    fun createBook(uris: List<Uri>, folder: String = ""): String {
        val now = System.currentTimeMillis()
        return newDoc("Book " + dateStamp(now), folder) { dir ->
            uris.flatMap { uri ->
                val bmp = decodeUri(uri, 3600) ?: return@flatMap emptyList()
                val parts = ImageTools.splitBook(bmp)
                parts.map { part -> newPageName().also { writeJpeg(part, File(dir, it)); if (part !== bmp) part.recycle() } }
                    .also { bmp.recycle() }
            }
        }
    }

    /** Copies the pages of several documents, in order, into one new document. */
    fun merge(ids: List<String>): String {
        val docs = ids.mapNotNull { get(it) }
        require(docs.size >= 2) { "Pick at least two documents to merge" }
        return newDoc("Merged " + dateStamp(System.currentTimeMillis()), docs.first().folder) { dir ->
            docs.flatMap { d -> d.pages.map { p -> newPageName().also { p.copyTo(File(dir, it)) } } }
        }
    }

    // ---------- changing documents ----------

    fun addPages(id: String, uris: List<Uri>) {
        val doc = get(id) ?: return
        val dir = pagesDir(id)
        val added = uris.map { uri -> newPageName().also { copyUri(uri, File(dir, it)) } }
        save(doc, pages = doc.pages.map { it.name } + added)
    }

    fun rename(id: String, name: String) {
        val doc = get(id) ?: return
        save(doc, name = name)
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
        save(doc, pages = rest)
        return rest.size
    }

    /** Rotates a page 90° clockwise (saved as a new file so thumbnails refresh). */
    fun rotatePage(id: String, index: Int) {
        val doc = get(id) ?: return
        val page = doc.pages.getOrNull(index) ?: return
        val src = BitmapFactory.decodeFile(page.path) ?: return
        val rotated = Bitmap.createBitmap(src, 0, 0, src.width, src.height, Matrix().apply { postRotate(90f) }, true)
        replacePage(id, index, rotated)
        src.recycle()
        rotated.recycle()
    }

    /** Saves [bmp] as the new image for page [index]. */
    fun replacePage(id: String, index: Int, bmp: Bitmap) {
        val doc = get(id) ?: return
        val old = doc.pages.getOrNull(index) ?: return
        val newName = newPageName()
        writeJpeg(bmp, File(pagesDir(id), newName))
        old.delete()
        val names = doc.pages.map { it.name }.toMutableList()
        names[index] = newName
        save(doc, pages = names)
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
        save(doc, pages = names)
        return target
    }

    /** Loads a page for editing, at most [maxDim] pixels on its longer side. */
    fun loadPage(id: String, index: Int, maxDim: Int): Bitmap? {
        val file = get(id)?.pages?.getOrNull(index) ?: return null
        return decodeScaled(file, maxDim)
    }

    // ---------- folders ----------

    fun folders(): List<String> {
        val saved = try {
            val a = JSONArray(foldersFile.takeIf { it.exists() }?.readText() ?: "[]")
            (0 until a.length()).map { a.getString(it) }
        } catch (e: Exception) {
            emptyList()
        }
        val used = listDocs().map { it.folder }.filter { it.isNotEmpty() }
        return (saved + used).distinct().sortedBy { it.lowercase() }
    }

    private fun writeFolders(list: List<String>) {
        foldersFile.writeText(JSONArray(list.distinct()).toString())
    }

    fun createFolder(name: String) {
        val clean = cleanFolder(name)
        require(clean.isNotEmpty()) { "Enter a folder name" }
        writeFolders(folders() + clean)
    }

    fun renameFolder(old: String, new: String) {
        val clean = cleanFolder(new)
        require(clean.isNotEmpty()) { "Enter a folder name" }
        listDocs().filter { it.folder == old }.forEach { save(it, folder = clean) }
        writeFolders(folders().map { if (it == old) clean else it })
    }

    /** Removes the folder; its documents move back to the main list. */
    fun deleteFolder(name: String) {
        listDocs().filter { it.folder == name }.forEach { save(it, folder = "") }
        writeFolders(folders().filter { it != name })
    }

    fun moveToFolder(ids: Collection<String>, folder: String) {
        val clean = cleanFolder(folder)
        if (clean.isNotEmpty()) writeFolders(folders() + clean)
        ids.mapNotNull { get(it) }.forEach { save(it, folder = clean) }
    }

    private fun cleanFolder(name: String) = name.replace("/", "-").trim()

    // ---------- signatures ----------

    fun signatures(): List<File> =
        signDir.listFiles()?.filter { it.extension == "png" }?.sortedByDescending { it.lastModified() } ?: emptyList()

    fun saveSignature(bmp: Bitmap): File {
        val f = File(signDir, "sign_${System.currentTimeMillis()}.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return f
    }

    fun deleteSignature(file: File) {
        file.delete()
    }

    // ---------- export ----------

    /** Builds a PDF with JPEG pages, an optional watermark and an optional password. */
    fun buildPdf(doc: ScanDoc, options: PdfOptions = PdfOptions()): File {
        require(doc.pages.isNotEmpty()) { "This document has no pages" }
        val out = File(exportDir, safeFileName(doc.name) + ".pdf")
        PDDocument().use { pd ->
            doc.pages.forEach { file ->
                var bmp = decodeScaled(file, options.quality.maxDim) ?: return@forEach
                if (options.watermark.isNotBlank()) {
                    val marked = ImageTools.watermark(bmp, options.watermark)
                    bmp.recycle()
                    bmp = marked
                }
                val ratio = bmp.height.toFloat() / bmp.width
                val (pw, ph) = when (options.pageSize) {
                    PageSize.AUTO -> 595f to 595f * ratio
                    PageSize.A4 -> 595f to 842f
                    PageSize.LETTER -> 612f to 792f
                }
                val margin = if (options.pageSize == PageSize.AUTO) 0f else 18f
                val boxW = pw - 2 * margin
                val boxH = ph - 2 * margin
                val scale = minOf(boxW / bmp.width, boxH / bmp.height)
                val w = bmp.width * scale
                val h = bmp.height * scale
                val page = PDPage(PDRectangle(pw, ph))
                pd.addPage(page)
                val img = JPEGFactory.createFromImage(pd, bmp, options.quality.jpeg / 100f)
                PDPageContentStream(pd, page).use { cs ->
                    cs.drawImage(img, (pw - w) / 2f, (ph - h) / 2f, w, h)
                }
                bmp.recycle()
            }
            if (options.password.isNotEmpty()) {
                val policy = StandardProtectionPolicy(options.password, options.password, AccessPermission())
                policy.encryptionKeyLength = 128
                pd.protect(policy)
            }
            pd.save(out)
        }
        return out
    }

    fun exportPageImage(doc: ScanDoc, index: Int): File {
        val page = doc.pages.getOrNull(index) ?: error("Page not found")
        val out = File(exportDir, "${safeFileName(doc.name)} - page ${index + 1}.jpg")
        page.copyTo(out, overwrite = true)
        return out
    }

    /** Copies every page as a JPG into the share folder, for sharing several images at once. */
    fun exportAllImages(doc: ScanDoc): List<File> =
        doc.pages.mapIndexed { i, page ->
            File(exportDir, "${safeFileName(doc.name)} - ${i + 1}.jpg").also { page.copyTo(it, overwrite = true) }
        }

    /** Saves the PDF where the user can find it. Returns a readable location. */
    fun saveToDownloads(doc: ScanDoc, options: PdfOptions = PdfOptions()): String {
        val pdf = buildPdf(doc, options)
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
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: error("Storage not available")
            pdf.copyTo(File(dir, pdf.name), overwrite = true)
            dir.absolutePath
        }
    }

    /** Saves every page as a JPG in the phone's gallery. Returns a readable location. */
    fun saveImagesToGallery(doc: ScanDoc): String {
        require(doc.pages.isNotEmpty()) { "This document has no pages" }
        return if (Build.VERSION.SDK_INT >= 29) {
            val resolver = context.contentResolver
            doc.pages.forEachIndexed { i, page ->
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "${safeFileName(doc.name)} - ${i + 1}.jpg")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + appName)
                }
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not save to the gallery")
                (resolver.openOutputStream(uri) ?: error("Could not save to the gallery"))
                    .use { o -> page.inputStream().use { it.copyTo(o) } }
            }
            "Pictures/$appName"
        } else {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: error("Storage not available")
            doc.pages.forEachIndexed { i, page -> page.copyTo(File(dir, "${safeFileName(doc.name)} - ${i + 1}.jpg"), overwrite = true) }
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
        while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) sample *= 2
        val bmp = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        return fitWithin(bmp, maxDim)
    }

    /** Decodes a gallery or scanner image, scaled down and turned upright. */
    private fun decodeUri(uri: Uri, maxDim: Int): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) sample *= 2
        val bmp = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val orientation = try {
            resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (e: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val upright = if (degrees != 0f) {
            Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(degrees) }, true)
                .also { if (it !== bmp) bmp.recycle() }
        } else bmp
        return fitWithin(upright, maxDim)
    }

    private fun fitWithin(bmp: Bitmap, maxDim: Int): Bitmap {
        val longer = maxOf(bmp.width, bmp.height)
        if (longer <= maxDim) return bmp
        val s = maxDim.toFloat() / longer
        val scaled = Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt().coerceAtLeast(1), (bmp.height * s).toInt().coerceAtLeast(1), true)
        if (scaled !== bmp) bmp.recycle()
        return scaled
    }

    private fun queryName(uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (e: Exception) {
        null
    }

    private fun safeFileName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "scan" }

    companion object {
        private fun dateStamp(time: Long): String =
            SimpleDateFormat("dd MMM yyyy HH.mm", Locale.getDefault()).format(Date(time))

        fun defaultName(time: Long): String = "Scan " + dateStamp(time)

        fun formatDate(time: Long): String =
            SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(time))
    }
}
