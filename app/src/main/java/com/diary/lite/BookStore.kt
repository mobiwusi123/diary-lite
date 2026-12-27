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
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** 书籍本地导入与存储。原始文件和按章提取的纯文本均只放在 app 私有目录。 */
data class BookLibrarySnapshot(
    val books: List<Book>,
    val deletedBooks: Map<String, Long>,
)

class BookStore(private val context: Context) {
    private val libraryFile get() = AtomicFile(File(context.filesDir, "books.json"))
    private val bookFilesDir get() = File(context.filesDir, "books").apply { mkdirs() }

    @Synchronized
    fun loadAll(): List<Book> = runCatching {
        val root = readLibraryRoot() ?: return emptyList()
        val array = root.optJSONArray("books") ?: JSONArray()
        (0 until array.length()).mapNotNull { index ->
            runCatching { Book.fromJson(array.getJSONObject(index)) }.getOrNull()
        }.filter { it.chapters.isNotEmpty() }
            .sortedByDescending { it.importedAt }
    }.getOrDefault(emptyList())

    @Synchronized
    fun cloudSnapshot(): BookLibrarySnapshot = BookLibrarySnapshot(loadAll(), loadDeletedBooks())

    @Synchronized
    fun deletedBookTombstones(): Map<String, Long> = loadDeletedBooks()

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
            val coverFileName = imported.coverBytes?.let { bytes ->
                val name = "$id-cover.${imported.coverExt}"
                File(bookFilesDir, name).writeBytes(bytes)
                createdFiles.add(File(bookFilesDir, name))
                name
            } ?: ""
            val book = Book(
                id = id,
                title = imported.title.ifBlank { displayName.substringBeforeLast('.', displayName) },
                author = imported.author,
                format = format,
                originalFileName = originalName,
                chapters = storedChapters,
                nav = imported.nav,
                coverFileName = coverFileName,
            )
            saveAll(loadAll() + book)
            book
        } catch (error: Exception) {
            createdFiles.forEach { it.delete() }
            throw error
        }
    }

    /** 为旧版导入的 EPUB 补齐目录与封面；只处理确实缺的书，可重复调用。 */
    @Synchronized
    fun ensureMetadata(): Boolean {
        val needs = loadAll().filter { book ->
            book.format == BookFormat.EPUB &&
                book.chapters.isNotEmpty() &&
                (book.nav.isEmpty() || book.coverFileName.isEmpty()) &&
                File(bookFilesDir, book.originalFileName).isFile
        }
        var changed = false
        for (book in needs) {
            val rebuilt = runCatching { rebuildToc(book.id) }.getOrNull()
            if (rebuilt != null && (rebuilt.nav != book.nav || rebuilt.coverFileName != book.coverFileName)) {
                changed = true
            }
        }
        return changed
    }

    /** 对已导入但目录缺失/为占位标题的旧书，用保存的原始文件重建目录与章节标题。 */
    @Synchronized
    fun rebuildToc(bookId: String): Book {
        val book = get(bookId) ?: throw IllegalArgumentException("书籍不存在")
        val original = File(bookFilesDir, book.originalFileName)
        if (book.format != BookFormat.EPUB || !original.isFile) return book
        val imported = readEpub(original, book.title)
        if (imported.chapters.isEmpty()) return book
        // 老版本跳过空白页导致新旧章节数可能不同：正文按统一命名重写，目录与进度仍对齐
        val rebuiltChapters = imported.chapters.mapIndexed { index, chapter ->
            val fileName = "$bookId-chapter-$index.txt"
            File(bookFilesDir, fileName).writeText(chapter.text, Charsets.UTF_8)
            BookChapter(chapter.title, fileName)
        }
        val coverFileName = imported.coverBytes?.let { bytes ->
            val name = "$bookId-cover.${imported.coverExt}"
            File(bookFilesDir, name).writeBytes(bytes)
            name
        } ?: book.coverFileName
        val rebuilt = book.copy(
            chapters = rebuiltChapters,
            nav = imported.nav,
            coverFileName = coverFileName,
            lastReadChapter = book.lastReadChapter.coerceIn(0, rebuiltChapters.lastIndex),
        )
        val books = loadAll().map { if (it.id == bookId) rebuilt else it }
        saveAll(books)
        return rebuilt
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
            progressUpdatedAt = System.currentTimeMillis(),
        )
        saveAll(books)
    }

    @Synchronized
    fun delete(bookId: String): Boolean {
        val books = loadAll()
        val book = books.firstOrNull { it.id == bookId } ?: return false
        val tombstones = loadDeletedBooks().toMutableMap().apply { put(bookId, System.currentTimeMillis()) }
        saveAll(books.filterNot { it.id == bookId }, tombstones)
        deleteBookFiles(book)
        return true
    }

    fun originalFile(bookId: String): File? = get(bookId)?.let { File(bookFilesDir, it.originalFileName) }

    /** 创建可上传到 WebDAV 的逐书压缩包，包含原始文件、章节文本、目录和阅读进度。 */
    @Synchronized
    fun exportBookArchive(bookId: String, destination: File) {
        val book = get(bookId) ?: throw IllegalArgumentException("书籍不存在")
        require(isSafeBookId(book.id)) { "书籍 ID 无效" }
        val names = (listOf(book.originalFileName) + book.chapters.map { it.fileName } +
            listOfNotNull(book.coverFileName.takeIf { it.isNotBlank() })).distinct()
        require(names.all(::isSafeLocalName)) { "书籍文件名无效" }
        destination.parentFile?.mkdirs()
        ZipOutputStream(destination.outputStream().buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(JSONObject().put("version", 1).put("book", book.toJson()).toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            names.forEach { name ->
                val source = File(bookFilesDir, name)
                if (!source.isFile) throw IllegalStateException("书籍文件缺失：$name")
                zip.putNextEntry(ZipEntry("payload/$name"))
                source.inputStream().buffered().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /** 导入另一台设备上传的书籍压缩包；文件先落在临时目录，验证完整后再加入书架。 */
    @Synchronized
    fun importBookArchive(archive: File, expectedBookId: String? = null): Book {
        require(archive.isFile && archive.length() > 0L) { "云端书籍文件为空" }
        val staging = File(bookFilesDir, ".sync-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            var incoming: Book? = null
            val stagedNames = mutableSetOf<String>()
            ZipInputStream(archive.inputStream().buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (!entry.isDirectory) when {
                        entry.name == "manifest.json" -> {
                            val bytes = zip.readBoundedBytes(1024 * 1024)
                            incoming = Book.fromJson(JSONObject(bytes.toString(Charsets.UTF_8)).getJSONObject("book"))
                        }
                        entry.name.startsWith("payload/") -> {
                            val name = entry.name.removePrefix("payload/")
                            require(isSafeLocalName(name) && stagedNames.add(name)) { "书籍压缩包包含无效路径" }
                            File(staging, name).outputStream().buffered().use { output -> zip.copyTo(output) }
                        }
                        else -> throw IllegalArgumentException("书籍压缩包结构无效")
                    }
                    zip.closeEntry()
                }
            }
            val book = incoming ?: throw IllegalArgumentException("书籍压缩包缺少目录")
            require(isSafeBookId(book.id) && isSafeLocalName(book.originalFileName) &&
                book.chapters.all { isSafeLocalName(it.fileName) }) { "书籍目录包含无效文件名" }
            require(expectedBookId == null || book.id == expectedBookId) { "云端书籍 ID 与目录不匹配" }
            val requiredNames = (listOf(book.originalFileName) + book.chapters.map { it.fileName } +
                listOfNotNull(book.coverFileName.takeIf { it.isNotBlank() })).distinct()
            require(requiredNames.all { it in stagedNames }) { "书籍压缩包缺少正文文件" }

            val existing = get(book.id)
            val currentTombstone = loadDeletedBooks()[book.id] ?: 0L
            val activityAt = maxOf(book.importedAt, book.progressUpdatedAt)
            require(currentTombstone < activityAt) { "这本书已在本机删除" }
            requiredNames.forEach { name ->
                val staged = File(staging, name)
                val target = File(bookFilesDir, name)
                if (target.exists() && !target.delete()) throw IllegalStateException("无法替换书籍文件")
                if (!staged.renameTo(target)) {
                    staged.copyTo(target, overwrite = true)
                    staged.delete()
                }
            }
            val merged = if (existing == null || existing.progressUpdatedAt <= book.progressUpdatedAt) book else {
                book.copy(
                    lastReadChapter = existing.lastReadChapter,
                    lastReadOffset = existing.lastReadOffset,
                    progressUpdatedAt = existing.progressUpdatedAt,
                )
            }
            val tombstones = loadDeletedBooks().toMutableMap().apply { remove(book.id) }
            val books = loadAll().filterNot { it.id == book.id } + merged
            saveAll(books, tombstones)
            return merged
        } finally {
            staging.deleteRecursively()
        }
    }

    /** 合并云端书目和进度；新书的文件需先由 importBookArchive 下载到本机。 */
    @Synchronized
    fun mergeCloudSnapshot(remote: BookLibrarySnapshot): BookLibrarySnapshot {
        val localBooks = loadAll().associateBy { it.id }
        val remoteBooks = remote.books.associateBy { it.id }
        val tombstones = (loadDeletedBooks().keys + remote.deletedBooks.keys).associateWith { id ->
            maxOf(loadDeletedBooks()[id] ?: 0L, remote.deletedBooks[id] ?: 0L)
        }.toMutableMap()
        val mergedBooks = mutableListOf<Book>()
        (localBooks.keys + remoteBooks.keys).distinct().forEach { id ->
            val local = localBooks[id]
            val cloud = remoteBooks[id]
            val book = when {
                local == null -> cloud
                cloud == null -> local
                cloud.progressUpdatedAt > local.progressUpdatedAt -> local.copy(
                    lastReadChapter = cloud.lastReadChapter,
                    lastReadOffset = cloud.lastReadOffset,
                    progressUpdatedAt = cloud.progressUpdatedAt,
                )
                else -> local
            } ?: return@forEach
            val deletedAt = tombstones[id] ?: 0L
            if (deletedAt >= maxOf(book.importedAt, book.progressUpdatedAt)) {
                local?.let(::deleteBookFiles)
            } else {
                tombstones.remove(id)
                mergedBooks.add(book)
            }
        }
        saveAll(mergedBooks, tombstones)
        return BookLibrarySnapshot(mergedBooks.sortedByDescending { it.importedAt }, tombstones)
    }

    private fun readLibraryRoot(): JSONObject? = runCatching {
        JSONObject(libraryFile.openRead().bufferedReader().use { it.readText() })
    }.getOrNull()

    private fun loadDeletedBooks(): Map<String, Long> = runCatching {
        val deleted = readLibraryRoot()?.optJSONObject("deletedBooks") ?: JSONObject()
        val result = mutableMapOf<String, Long>()
        val keys = deleted.keys()
        while (keys.hasNext()) {
            val id = keys.next()
            val at = deleted.optLong(id, 0L)
            if (isSafeBookId(id) && at > 0L) result[id] = at
        }
        result
    }.getOrDefault(emptyMap())

    private fun saveAll(books: List<Book>, deletedBooks: Map<String, Long> = loadDeletedBooks()) {
        val json = JSONObject().apply {
            put("version", 2)
            put("books", JSONArray().apply { books.forEach { put(it.toJson()) } })
            put("deletedBooks", JSONObject().apply { deletedBooks.forEach { (id, at) -> put(id, at) } })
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

    private fun deleteBookFiles(book: Book) {
        (listOf(book.originalFileName) + book.chapters.map { it.fileName } +
            listOfNotNull(book.coverFileName.takeIf { it.isNotBlank() }))
            .filter(::isSafeLocalName)
            .forEach { File(bookFilesDir, it).delete() }
    }

    private fun isSafeBookId(id: String): Boolean = id.matches(Regex("[A-Za-z0-9_-]{1,80}"))

    private fun isSafeLocalName(name: String): Boolean = name.isNotBlank() &&
        name == File(name).name && !name.contains('/') && !name.contains('\\') && name != "." && name != ".."

    private fun java.io.InputStream.readBoundedBytes(maxBytes: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            total += read
            require(total <= maxBytes) { "书籍目录过大" }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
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
    private data class ImportedBook(
        val title: String,
        val author: String,
        val chapters: List<ImportedChapter>,
        val nav: List<BookNavItem> = emptyList(),
        val coverBytes: ByteArray? = null,
        val coverExt: String = "jpg",
    )
    private data class EpubPackage(
        val title: String,
        val author: String,
        val manifest: Map<String, ManifestItem>,
        val spine: List<String>,
        val nav: List<NavEntry>,
        val coverPath: String? = null,
    )
    private data class ManifestItem(val href: String, val mediaType: String, val title: String, val properties: String = "")
    private data class NavEntry(val path: String, val title: String, val level: Int)

    /** 供书架显示封面图；读取失败返回 null */
    fun coverFile(bookId: String): File? {
        val book = get(bookId) ?: return null
        val name = book.coverFileName
        if (name.isBlank() || !isSafeLocalName(name)) return null
        return File(bookFilesDir, name).takeIf { it.isFile }
    }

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
        if (zip.getEntry(opfPath) == null) throw IllegalArgumentException("EPUB 找不到书籍目录")
        val epubPackage = readEpubPackage(zip, opfPath)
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
        val pathToIndex = chapterItems.mapIndexed { index, item ->
            resolveZipPath(opfDirectory, item.href) to index
        }.toMap()

        // 目录标题优先取 toc.ncx / nav.xhtml，章节正文里的首个标题作兜底
        val navTitleByIndex = mutableMapOf<Int, String>()
        epubPackage.nav.forEach { entry ->
            val idx = pathToIndex[resolveZipPath(opfDirectory, entry.path)] ?: return@forEach
            if (!navTitleByIndex.containsKey(idx) || entry.level <= 2) {
                navTitleByIndex[idx] = entry.title
            }
        }
        val titleAttrByIndex = chapterItems.mapIndexed { index, item -> index to item.title }.toMap()

        val chapters = chapterItems.mapIndexedNotNull { index, item ->
            val path = resolveZipPath(opfDirectory, item.href)
            val entry = zip.getEntry(path) ?: return@mapIndexedNotNull null
            val text = runCatching { zip.getInputStream(entry).use(::extractXhtmlText) }.getOrDefault("")
            val body = normalizeText(text)
            if (body.isBlank()) return@mapIndexedNotNull null
            val title = navTitleByIndex[index]
                ?: titleAttrByIndex[index]?.takeIf { it.isNotBlank() }
                ?: firstHeading(body)
                ?: path.substringAfterLast('/').substringBeforeLast('.')
            ImportedChapter(title, body)
        }
        if (chapters.isEmpty()) throw IllegalArgumentException("EPUB 中没有可读取的章节")
        // 原 spine 下标在新 chapters 中可能前移，重映射目录 pointing
        val keptIndices = chapterItems.mapIndexedNotNull { index, item ->
            val path = resolveZipPath(opfDirectory, item.href)
            if (zip.getEntry(path) != null && normalizeText(
                    runCatching { zip.getInputStream(zip.getEntry(path)).use(::extractXhtmlText) }.getOrDefault("")
                ).isNotBlank()) index to path else null
        }.toMap()
        val newIndexByOld = keptIndices.keys.sorted().mapIndexed { newIdx, oldIdx -> oldIdx to newIdx }.toMap()
        val nav = epubPackage.nav.mapNotNull { entry ->
            val oldIdx = pathToIndex[resolveZipPath(opfDirectory, entry.path)] ?: return@mapNotNull null
            val newIdx = newIndexByOld[oldIdx] ?: return@mapNotNull null
            BookNavItem(entry.title, newIdx, entry.level)
        }
        val cover = epubPackage.coverPath?.let { path ->
            val entry = zip.getEntry(path) ?: return@let null
            val bytes = runCatching { zip.getInputStream(entry).use { it.readBytes() } }.getOrNull()
            if (bytes == null || bytes.size < 128) null else bytes
        }
        val coverExt = epubPackage.coverPath?.substringAfterLast('.', "jpg")
            ?.lowercase()?.takeIf { it in setOf("jpg", "jpeg", "png", "gif", "webp") } ?: "jpg"
        ImportedBook(
            title = epubPackage.title.ifBlank { displayName.substringBeforeLast('.', displayName) },
            author = epubPackage.author,
            chapters = chapters,
            nav = nav,
            coverBytes = cover,
            coverExt = coverExt,
        )
    }

    private fun firstHeading(text: String): String? = text.lineSequence()
        .map { it.trim() }
        .firstOrNull { it.isNotEmpty() && it.length <= 40 }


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

    private fun readEpubPackage(zip: ZipFile, opfPath: String): EpubPackage {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(zip.getInputStream(zip.getEntry(opfPath)), null)
        val opfDirectory = opfPath.substringBeforeLast('/', "")
        var insideMetadata = false
        var captureTag: String? = null
        val captureText = StringBuilder()
        var title = ""
        var author = ""
        val manifest = linkedMapOf<String, ManifestItem>()
        val spine = mutableListOf<String>()
        val nav = mutableListOf<NavEntry>()
        var coverId: String = ""

        while (true) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> when (localName(parser.name)) {
                    "metadata" -> insideMetadata = true
                    "title", "creator" -> if (insideMetadata) {
                        captureTag = localName(parser.name)
                        captureText.setLength(0)
                    }
                    "meta" -> if (attribute(parser, "name").equals("cover", true)) {
                        coverId = attribute(parser, "content")
                    }
                    "item" -> {
                        val id = attribute(parser, "id")
                        val href = attribute(parser, "href")
                        if (id.isNotBlank() && href.isNotBlank()) {
                            manifest[id] = ManifestItem(
                                href = href,
                                mediaType = attribute(parser, "media-type"),
                                title = attribute(parser, "title"),
                                properties = attribute(parser, "properties"),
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
        nav.addAll(readNcxNav(zip, opfDirectory))
        if (nav.isEmpty()) nav.addAll(readNavXhtml(zip, opfDirectory))
        val coverPath = resolveCoverPath(zip, opfDirectory, manifest, coverId, spine)
        return EpubPackage(title, author, manifest, spine, nav, coverPath)
    }

    /** 按 EPUB3 properties="cover-image"、EPUB2 meta cover、封面页 img/svg 引用、文件名兜底找封面。 */
    private fun resolveCoverPath(
        zip: ZipFile,
        opfDirectory: String,
        manifest: Map<String, ManifestItem>,
        coverId: String,
        spine: List<String>,
    ): String? {
        fun isImage(p: String): Boolean = p.substringAfterLast('.', "").lowercase() in
            setOf("jpg", "jpeg", "png", "gif", "webp")
        fun exists(path: String): Boolean = zip.getEntry(path) != null &&
            (zip.getEntry(path)?.size ?: 0L) > 128L

        manifest.values.firstOrNull { it.properties.contains("cover-image", true) }
            ?.let { resolveZipPath(opfDirectory, it.href) }?.takeIf(::exists)?.let { return it }
        manifest[coverId]?.let { resolveZipPath(opfDirectory, it.href) }
            ?.takeIf(::exists)?.let { return it }

        // 封面页（spine 里第一个 html，或含 cover 的 html）里引用的第一张图
        val firstHtml = spine.mapNotNull { manifest[it] }
            .firstOrNull { it.mediaType.contains("html", true) || it.href.endsWith(".xhtml", true) }
        val coverHtml = listOfNotNull(firstHtml) +
            manifest.values.filter { it.href.contains("cover", true) && it.mediaType.contains("html", true) }
        for (item in coverHtml.distinctBy { it.href }) {
            val path = resolveZipPath(opfDirectory, item.href)
            val htmlEntry = zip.getEntry(path) ?: continue
            val html = runCatching {
                zip.getInputStream(htmlEntry).use { it.bufferedReader().readText() }
            }.getOrNull() ?: continue
            val ref = Regex("""(?:src|xlink:href|href)\s*=\s*["']([^"']+\.(?:jpg|jpeg|png|gif|webp))["']""", RegexOption.IGNORE_CASE)
                .findAll(html).map { it.groupValues[1] }.firstOrNull() ?: continue
            val resolved = resolveZipPath(path.substringBeforeLast('/', ""), ref)
            if (exists(resolved)) return resolved
        }
        // 文件名兜底
        return manifest.values.map { resolveZipPath(opfDirectory, it.href) }
            .firstOrNull { isImage(it) && (it.contains("cover", true) || it.contains("封面")) && exists(it) }
    }

    /** 读取 EPUB2 toc.ncx 的层级目录；ncx 路径来自 spine 的 toc 属性或 OPF manifest。 */
    private fun readNcxNav(zip: ZipFile, opfDirectory: String): List<NavEntry> {
        val opf = zip.getEntry(if (opfDirectory.isEmpty()) "content.opf" else "$opfDirectory/content.opf")
            ?.let { entry ->
                runCatching { zip.getInputStream(entry).use { it.bufferedReader().readText() } }.getOrNull()
            } ?: return emptyList()
        val ncxHref = Regex("""<item\b[^>]*media-type=["']application/x-dtbncx\+xml["'][^>]*>""", RegexOption.IGNORE_CASE)
            .findAll(opf).mapNotNull { Regex("""href=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(it.value)?.groupValues?.get(1) }
            .firstOrNull() ?: return emptyList()
        val ncxEntry = zip.getEntry(resolveZipPath(opfDirectory, ncxHref)) ?: return emptyList()
        val ncx = runCatching { zip.getInputStream(ncxEntry).use { it.bufferedReader().readText() } }.getOrNull() ?: return emptyList()
        val out = mutableListOf<NavEntry>()
        var depth = 0
        val tag = Regex("""<navPoint\b[^>]*>|</navPoint>""", RegexOption.IGNORE_CASE)
        val srcRe = Regex("""<content\b[^>]*src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val textRe = Regex("""<text>([\s\S]*?)</text>""", RegexOption.IGNORE_CASE)
        for (m in tag.findAll(ncx)) {
            if (m.value.startsWith("</")) {
                if (depth > 0) depth--
                continue
            }
            depth++
            val block = ncx.substring(m.range.last + 1, minOf(ncx.length, m.range.last + 1200))
            val src = srcRe.find(block)?.groupValues?.get(1) ?: continue
            val label = textRe.find(block)?.groupValues?.get(1)?.let { unescapeXml(it).trim() } ?: continue
            if (label.isNotEmpty()) out.add(NavEntry(src.substringBefore('#'), label, depth))
        }
        return out
    }

    /** 读取 EPUB3 nav.xhtml 的层级目录（properties="nav"）。 */
    private fun readNavXhtml(zip: ZipFile, opfDirectory: String): List<NavEntry> {
        val opf = zip.getEntry(if (opfDirectory.isEmpty()) "content.opf" else "$opfDirectory/content.opf")
            ?.let { entry ->
                runCatching { zip.getInputStream(entry).use { it.bufferedReader().readText() } }.getOrNull()
            } ?: return emptyList()
        val navHref = Regex("""<item\b[^>]*properties=["'][^"']*\bnav\b[^"']*["'][^>]*>""", RegexOption.IGNORE_CASE)
            .findAll(opf).mapNotNull { Regex("""href=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(it.value)?.groupValues?.get(1) }
            .firstOrNull() ?: return emptyList()
        val navEntry = zip.getEntry(resolveZipPath(opfDirectory, navHref)) ?: return emptyList()
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
            setInput(zip.getInputStream(navEntry), null)
        }
        val out = mutableListOf<NavEntry>()
        val pathStack = mutableListOf<String>()
        var currentHref: String? = null
        val label = StringBuilder()
        var navDepth = 0
        while (true) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> when (localName(parser.name)) {
                    "nav" -> navDepth++
                    "ol" -> if (navDepth > 0) pathStack.add("ol")
                    "li" -> if (navDepth > 0) currentHref = null
                    "a" -> if (navDepth > 0) currentHref = attribute(parser, "href")
                }
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> if (navDepth > 0 && currentHref != null) label.append(parser.text)
                XmlPullParser.END_TAG -> when (localName(parser.name)) {
                    "a" -> {
                        if (navDepth > 0 && currentHref != null) {
                            val title = label.toString().trim()
                            if (title.isNotEmpty()) out.add(NavEntry(currentHref.substringBefore('#'), title, pathStack.size.coerceAtLeast(1)))
                        }
                        label.setLength(0)
                        currentHref = null
                    }
                    "ol" -> if (pathStack.isNotEmpty()) pathStack.removeAt(pathStack.lastIndex)
                    "nav" -> if (navDepth > 0) navDepth--
                }
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        return out
    }

    private fun unescapeXml(s: String): String = s
        .replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&apos;", "'")
        .replace("&amp;", "&")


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
