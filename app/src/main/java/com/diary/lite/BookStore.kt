package com.diary.lite

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.AtomicFile
import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.Charset
import java.util.UUID
import java.util.zip.ZipFile

/** 书籍本地导入与存储。原始文件和按章提取的纯文本均只放在 app 私有目录。 */
class BookStore(private val context: Context) {
    private val libraryFile get() = AtomicFile(File(context.filesDir, "books.json"))
    private val bookFilesDir get() = File(context.filesDir, "books").apply { mkdirs() }

    @Synchronized
    fun loadAll(): List<Book> = runCatching {
        val text = libraryFile.openRead().bufferedReader().use { it.readText() }
        val root = JSONObject(text)
        val array = root.optJSONArray("books") ?: JSONArray()
        (0 until array.length()).mapNotNull { index ->
            runCatching { Book.fromJson(array.getJSONObject(index)) }.getOrNull()
        }.filter { it.chapters.isNotEmpty() }
            .sortedByDescending { it.importedAt }
    }.getOrDefault(emptyList())

    fun get(bookId: String): Book? = loadAll().firstOrNull { it.id == bookId }

    /** 通过系统文件选择器导入 UTF-8/UTF-16 TXT 或 EPUB 文件。 */
    @Synchronized
    fun importFromUri(uri: Uri): Book {
        val displayName = queryDisplayName(uri)
        val extension = displayName.substringAfterLast('.', "").lowercase()
        val format = when {
            extension == "txt" || (extension.isBlank() && context.contentResolver.getType(uri) == "text/plain") -> BookFormat.TXT
            extension == "epub" || (extension.isBlank() && context.contentResolver.getType(uri) == "application/epub+zip") -> BookFormat.EPUB
            else -> throw IllegalArgumentException("目前支持导入 TXT 和 EPUB 文件")
        }
        val id = UUID.randomUUID().toString()
        val originalName = "$id.${format.name.lowercase()}"
        val originalFile = File(bookFilesDir, originalName)
        val createdFiles = mutableListOf(originalFile)

        return try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IllegalArgumentException("无法读取所选文件")
            input.use { source -> originalFile.outputStream().buffered().use { output -> source.copyTo(output) } }
            if (originalFile.length() == 0L) throw IllegalArgumentException("所选文件为空")

            val imported = when (format) {
                BookFormat.TXT -> readTxt(originalFile, displayName)
                BookFormat.EPUB -> readEpub(originalFile, displayName)
            }
            val nonEmptyChapters = imported.chapters.mapNotNull { chapter ->
                normalizeText(chapter.text).takeIf { it.isNotBlank() }?.let { chapter.copy(text = it) }
            }
            if (nonEmptyChapters.isEmpty()) throw IllegalArgumentException("书籍中没有可阅读的正文")

            val storedChapters = nonEmptyChapters.mapIndexed { index, chapter ->
                val chapterFileName = "$id-chapter-$index.txt"
                val chapterFile = File(bookFilesDir, chapterFileName)
                chapterFile.writeText(chapter.text, Charsets.UTF_8)
                createdFiles.add(chapterFile)
                BookChapter(chapter.title.ifBlank { "第 ${index + 1} 章" }, chapterFileName)
            }
            val book = Book(
                id = id,
                title = imported.title.ifBlank { displayName.substringBeforeLast('.', displayName) },
                author = imported.author,
                format = format,
                originalFileName = originalName,
                chapters = storedChapters,
            )
            saveAll(loadAll() + book)
            book
        } catch (error: Exception) {
            createdFiles.forEach { it.delete() }
            throw error
        }
    }

    fun readChapter(bookId: String, chapterIndex: Int): String? {
        val book = get(bookId) ?: return null
        val chapter = book.chapters.getOrNull(chapterIndex) ?: return null
        return runCatching { File(bookFilesDir, chapter.fileName).readText(Charsets.UTF_8) }.getOrNull()
    }

    @Synchronized
    fun saveProgress(bookId: String, chapterIndex: Int, charOffset: Int) {
        val books = loadAll().toMutableList()
        val index = books.indexOfFirst { it.id == bookId }
        if (index < 0) return
        val book = books[index]
        books[index] = book.copy(
            lastReadChapter = chapterIndex.coerceIn(0, (book.chapterCount - 1).coerceAtLeast(0)),
            lastReadOffset = charOffset.coerceAtLeast(0),
        )
        saveAll(books)
    }

    @Synchronized
    fun delete(bookId: String): Boolean {
        val books = loadAll()
        val book = books.firstOrNull { it.id == bookId } ?: return false
        saveAll(books.filterNot { it.id == bookId })
        book.chapters.forEach { File(bookFilesDir, it.fileName).delete() }
        File(bookFilesDir, book.originalFileName).delete()
        return true
    }

    fun originalFile(bookId: String): File? = get(bookId)?.let { File(bookFilesDir, it.originalFileName) }

    private fun saveAll(books: List<Book>) {
        val json = JSONObject().apply {
            put("version", 1)
            put("books", JSONArray().apply { books.forEach { put(it.toJson()) } })
        }.toString()
        val atomic = libraryFile
        var stream: FileOutputStream? = null
        try {
            stream = atomic.startWrite()
            stream.write(json.toByteArray(Charsets.UTF_8))
            atomic.finishWrite(stream)
        } catch (error: Exception) {
            stream?.let(atomic::failWrite)
            throw error
        }
    }

    private fun queryDisplayName(uri: Uri): String {
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
        return name?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "未命名书籍.txt"
    }

    private data class ImportedChapter(val title: String, val text: String)
    private data class ImportedBook(val title: String, val author: String, val chapters: List<ImportedChapter>)
    private data class EpubPackage(
        val title: String,
        val author: String,
        val manifest: Map<String, ManifestItem>,
        val spine: List<String>,
    )
    private data class ManifestItem(val href: String, val mediaType: String, val title: String)

    private fun readTxt(file: File, displayName: String): ImportedBook {
        val bytes = file.readBytes()
        val start: Int
        val charset: java.nio.charset.Charset
        when {
            bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() -> {
                start = 3; charset = Charsets.UTF_8
            }
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> {
                start = 2; charset = Charsets.UTF_16LE
            }
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> {
                start = 2; charset = Charsets.UTF_16BE
            }
            else -> {
                val utf8 = runCatching {
                    Charsets.UTF_8.newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT)
                        .decode(ByteBuffer.wrap(bytes)).toString()
                }.getOrNull()
                if (utf8 != null) {
                    return ImportedBook(
                        title = displayName.substringBeforeLast('.', displayName),
                        author = "",
                        chapters = listOf(ImportedChapter("正文", utf8)),
                    )
                }
                start = 0
                charset = Charset.forName("GB18030")
            }
        }
        val text = String(bytes, start, bytes.size - start, charset)
        return ImportedBook(
            title = displayName.substringBeforeLast('.', displayName),
            author = "",
            chapters = listOf(ImportedChapter("正文", text)),
        )
    }

    private fun readEpub(file: File, displayName: String): ImportedBook = ZipFile(file).use { zip ->
        val container = zip.getEntry("META-INF/container.xml")
            ?: throw IllegalArgumentException("EPUB 缺少 container.xml")
        val opfPath = zip.getInputStream(container).use(::readPackagePath)
        val packageEntry = zip.getEntry(opfPath)
            ?: throw IllegalArgumentException("EPUB 找不到书籍目录")
        val epubPackage = zip.getInputStream(packageEntry).use(::readEpubPackage)
        val opfDirectory = opfPath.substringBeforeLast('/', "")

        val readingOrder = epubPackage.spine.mapNotNull { id ->
            epubPackage.manifest[id]?.takeIf { item ->
                item.mediaType.contains("html", ignoreCase = true) || item.href.endsWith(".xhtml", true)
            }
        }
        val chapterItems = if (readingOrder.isNotEmpty()) readingOrder else {
            epubPackage.manifest.values.filter { item ->
                item.mediaType.contains("html", ignoreCase = true) || item.href.endsWith(".xhtml", true)
            }
        }

        val chapters = chapterItems.mapNotNull { item ->
            val path = resolveZipPath(opfDirectory, item.href)
            val entry = zip.getEntry(path) ?: return@mapNotNull null
            val text = runCatching { zip.getInputStream(entry).use(::extractXhtmlText) }.getOrDefault("")
            text.takeIf { normalizeText(it).isNotBlank() }?.let { body ->
                ImportedChapter(item.title.ifBlank { path.substringAfterLast('/').substringBeforeLast('.') }, body)
            }
        }
        if (chapters.isEmpty()) throw IllegalArgumentException("EPUB 中没有可读取的章节")
        ImportedBook(
            title = epubPackage.title.ifBlank { displayName.substringBeforeLast('.', displayName) },
            author = epubPackage.author,
            chapters = chapters,
        )
    }

    private fun readPackagePath(input: java.io.InputStream): String {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(input, null)
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG && localName(parser.name) == "rootfile") {
                val path = parser.getAttributeValue(null, "full-path")
                if (!path.isNullOrBlank()) return normalizeZipPath(path)
            }
        }
        throw IllegalArgumentException("EPUB 目录没有指定 OPF 文件")
    }

    private fun readEpubPackage(input: java.io.InputStream): EpubPackage {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(input, null)
        var insideMetadata = false
        var captureTag: String? = null
        val captureText = StringBuilder()
        var title = ""
        var author = ""
        val manifest = linkedMapOf<String, ManifestItem>()
        val spine = mutableListOf<String>()

        while (true) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> when (localName(parser.name)) {
                    "metadata" -> insideMetadata = true
                    "title", "creator" -> if (insideMetadata) {
                        captureTag = localName(parser.name)
                        captureText.setLength(0)
                    }
                    "item" -> {
                        val id = attribute(parser, "id")
                        val href = attribute(parser, "href")
                        if (id.isNotBlank() && href.isNotBlank()) {
                            manifest[id] = ManifestItem(
                                href = href,
                                mediaType = attribute(parser, "media-type"),
                                title = attribute(parser, "title"),
                            )
                        }
                    }
                    "itemref" -> attribute(parser, "idref").takeIf { it.isNotBlank() }?.let(spine::add)
                }
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> if (captureTag != null) captureText.append(parser.text)
                XmlPullParser.END_TAG -> {
                    val name = localName(parser.name)
                    if (name == captureTag) {
                        when (captureTag) {
                            "title" -> if (title.isBlank()) title = captureText.toString().trim()
                            "creator" -> if (author.isBlank()) author = captureText.toString().trim()
                        }
                        captureTag = null
                    }
                    if (name == "metadata") insideMetadata = false
                }
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        return EpubPackage(title, author, manifest, spine)
    }

    private fun extractXhtmlText(input: java.io.InputStream): String {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
        parser.setInput(input, null)
        val output = StringBuilder()
        val skippedTags = setOf("head", "script", "style", "svg")
        val blockTags = setOf("address", "article", "blockquote", "br", "div", "h1", "h2", "h3", "h4", "h5", "h6", "li", "p", "section", "tr")
        var skipDepth = 0
        while (true) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> {
                    val name = localName(parser.name)
                    if (skipDepth > 0) skipDepth++
                    else if (name in skippedTags) skipDepth = 1
                    else if (name in blockTags && output.isNotEmpty() && output.last() != '\n') output.append('\n')
                }
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> if (skipDepth == 0) output.append(parser.text)
                XmlPullParser.END_TAG -> {
                    if (skipDepth > 0) skipDepth--
                    else if (localName(parser.name) in blockTags && output.isNotEmpty() && output.last() != '\n') output.append('\n')
                }
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        return output.toString()
    }

    private fun resolveZipPath(baseDirectory: String, href: String): String {
        val cleanHref = Uri.decode(href.substringBefore('#').substringBefore('?')).replace('\\', '/')
        val combined = if (cleanHref.startsWith('/')) cleanHref else listOf(baseDirectory, cleanHref).filter { it.isNotBlank() }.joinToString("/")
        return normalizeZipPath(combined)
    }

    private fun normalizeZipPath(path: String): String {
        val pieces = mutableListOf<String>()
        path.replace('\\', '/').split('/').forEach { piece ->
            when (piece) {
                "", "." -> Unit
                ".." -> if (pieces.isNotEmpty()) pieces.removeAt(pieces.lastIndex)
                else -> pieces.add(piece)
            }
        }
        return pieces.joinToString("/")
    }

    private fun normalizeText(text: String): String = text
        .replace('\u0000', ' ')
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .replace(Regex("[\\t ]+\\n"), "\n")
        .replace(Regex("\\n[\\t ]+"), "\n")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()

    private fun localName(name: String): String = name.substringAfterLast(':').lowercase()

    private fun attribute(parser: XmlPullParser, requested: String): String {
        for (index in 0 until parser.attributeCount) {
            if (localName(parser.getAttributeName(index)) == requested) return parser.getAttributeValue(index).orEmpty()
        }
        return ""
    }
}
