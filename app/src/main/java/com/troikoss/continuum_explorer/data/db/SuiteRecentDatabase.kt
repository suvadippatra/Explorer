package com.troikoss.continuum_explorer.data.db

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.runtime.mutableStateListOf
import com.troikoss.continuum_explorer.model.UniversalFile
import com.troikoss.continuum_explorer.utils.toUniversal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class SuiteActivityType {
    CREATED,
    EDITED
}

data class SuiteRecentRecord(
    val absolutePath: String,
    val fileName: String,
    val extension: String,
    val editorToolId: String,
    val editorToolName: String,
    val activityType: SuiteActivityType,
    val timestamp: Long,
    val isPinned: Boolean = false
)

/**
 * Dedicated database for "My Suite" Recent Files, Pinned Files, and Pinned Project Folders.
 * Stores ONLY files explicitly created, edited, or pinned inside My Suite or Continuum Editors.
 */
object SuiteRecentDatabase {
    private const val DB_FILE_NAME = "suite_recent_edited_db.json"
    private const val PINNED_FOLDERS_DB_NAME = "suite_pinned_folders_db.json"
    private const val MAX_RECORDS = 60

    val records = mutableStateListOf<SuiteRecentRecord>()
    val pinnedFolders = mutableStateListOf<String>()
    private var isInitialized = false
    private val persistLock = Any()

    fun sanitizeFileName(raw: String): String {
        return raw.trim()
            .replace(Regex("[/\\\\:*?\"<>|\\r\\n]"), "_")
            .trimStart('.')
            .trim()
    }

    fun init(context: Context) {
        if (isInitialized) return
        isInitialized = true
        reload(context)
    }

    fun reload(context: Context) {
        try {
            val dbFile = File(context.filesDir, DB_FILE_NAME)
            if (dbFile.exists()) {
                val raw = dbFile.readText()
                val arr = JSONArray(raw)
                val parsed = mutableListOf<SuiteRecentRecord>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val path = obj.optString("absolutePath", "")
                    if (path.isBlank()) continue
                    val f = File(path)
                    if (!f.exists() || f.isDirectory) continue
                    parsed.add(
                        SuiteRecentRecord(
                            absolutePath = path,
                            fileName = f.name,
                            extension = f.extension.lowercase(),
                            editorToolId = obj.optString("editorToolId", resolveEditorToolId(f)),
                            editorToolName = obj.optString("editorToolName", resolveEditorToolName(f)),
                            activityType = try {
                                SuiteActivityType.valueOf(obj.optString("activityType", SuiteActivityType.EDITED.name))
                            } catch (_: Exception) {
                                SuiteActivityType.EDITED
                            },
                            timestamp = obj.optLong("timestamp", f.lastModified()),
                            isPinned = obj.optBoolean("isPinned", false)
                        )
                    )
                }
                parsed.sortWith(compareByDescending<SuiteRecentRecord> { it.isPinned }.thenByDescending { it.timestamp })
                records.clear()
                records.addAll(parsed.take(MAX_RECORDS))
            } else {
                records.clear()
            }
        } catch (_: Exception) {
            records.clear()
        }

        try {
            val foldersFile = File(context.filesDir, PINNED_FOLDERS_DB_NAME)
            if (foldersFile.exists()) {
                val arr = JSONArray(foldersFile.readText())
                val validFolders = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val path = arr.optString(i, "")
                    val dir = File(path)
                    if (path.isNotBlank() && dir.exists() && dir.isDirectory) {
                        validFolders.add(dir.absolutePath)
                    }
                }
                pinnedFolders.clear()
                pinnedFolders.addAll(validFolders.distinct())
            } else {
                pinnedFolders.clear()
            }
        } catch (_: Exception) {
            pinnedFolders.clear()
        }
    }

    fun recordFileActivity(
        context: Context,
        file: File,
        editorToolId: String = resolveEditorToolId(file),
        editorToolName: String = resolveEditorToolName(file),
        activityType: SuiteActivityType = SuiteActivityType.EDITED
    ) {
        if (!file.exists() || file.isDirectory) return
        val existingPinned = records.firstOrNull { it.absolutePath == file.absolutePath }?.isPinned ?: false
        val newEntry = SuiteRecentRecord(
            absolutePath = file.absolutePath,
            fileName = file.name,
            extension = file.extension.lowercase(),
            editorToolId = editorToolId,
            editorToolName = editorToolName,
            activityType = activityType,
            timestamp = System.currentTimeMillis(),
            isPinned = existingPinned
        )
        records.removeAll { it.absolutePath == file.absolutePath }
        val insertIndex = if (existingPinned) 0 else records.indexOfFirst { !it.isPinned }.takeIf { it >= 0 } ?: records.size
        records.add(insertIndex, newEntry)
        while (records.size > MAX_RECORDS) {
            records.removeAt(records.lastIndex)
        }
        persistAsync(context)
    }

    fun togglePin(context: Context, absolutePath: String) {
        val idx = records.indexOfFirst { it.absolutePath == absolutePath }
        if (idx < 0) return
        val current = records[idx]
        val updated = current.copy(isPinned = !current.isPinned)
        records[idx] = updated
        val sorted = records.sortedWith(compareByDescending<SuiteRecentRecord> { it.isPinned }.thenByDescending { it.timestamp })
        records.clear()
        records.addAll(sorted)
        persistAsync(context)
    }

    fun renameRecordFile(context: Context, oldFile: File, newNameInput: String): File? {
        val cleanName = sanitizeFileName(newNameInput)
        if (cleanName.isBlank()) return null
        val parent = oldFile.parentFile ?: return null
        val targetFile = File(parent, cleanName)
        if (targetFile.exists() && targetFile.absolutePath != oldFile.absolutePath) return null
        if (!oldFile.renameTo(targetFile)) return null

        val idx = records.indexOfFirst { it.absolutePath == oldFile.absolutePath }
        if (idx >= 0) {
            val oldRec = records[idx]
            records[idx] = oldRec.copy(
                absolutePath = targetFile.absolutePath,
                fileName = targetFile.name,
                extension = targetFile.extension.lowercase(),
                editorToolId = resolveEditorToolId(targetFile),
                editorToolName = resolveEditorToolName(targetFile),
                timestamp = System.currentTimeMillis()
            )
            persistAsync(context)
        }
        return targetFile
    }

    fun duplicateRecordFile(context: Context, sourceFile: File): File? {
        if (!sourceFile.exists() || !sourceFile.isFile) return null
        val parent = sourceFile.parentFile ?: return null
        val nextName = generateNextAvailableFileName(parent, sourceFile.name)
        val targetFile = File(parent, nextName)
        return try {
            sourceFile.copyTo(targetFile, overwrite = false)
            recordFileActivity(
                context = context,
                file = targetFile,
                editorToolId = resolveEditorToolId(targetFile),
                editorToolName = resolveEditorToolName(targetFile),
                activityType = SuiteActivityType.CREATED
            )
            targetFile
        } catch (_: Exception) {
            null
        }
    }

    fun addPinnedFolder(context: Context, folder: File) {
        if (!folder.exists() || !folder.isDirectory) return
        val path = folder.absolutePath
        if (path !in pinnedFolders) {
            pinnedFolders.add(0, path)
            persistPinnedFoldersAsync(context)
        }
    }

    fun removePinnedFolder(context: Context, folderPath: String) {
        if (pinnedFolders.remove(folderPath)) {
            persistPinnedFoldersAsync(context)
        }
    }

    /**
     * Pure read-only filter safe to call inside Compose `remember(...)` without mutating SnapshotStateList during composition.
     */
    fun getValidPinnedFolders(context: Context): List<File> {
        return pinnedFolders.mapNotNull { path ->
            val f = File(path)
            if (f.exists() && f.isDirectory) f else null
        }
    }

    fun removeRecord(context: Context, absolutePath: String) {
        records.removeAll { it.absolutePath == absolutePath }
        persistAsync(context)
    }

    fun clearAll(context: Context) {
        records.clear()
        persistAsync(context)
    }

    /**
     * Safely prunes deleted files and folders outside composition (call from `LaunchedEffect`).
     */
    fun pruneStaleRecords(context: Context) {
        if (!isInitialized) init(context)
        val stalePaths = records.filter { rec ->
            val f = File(rec.absolutePath)
            !f.exists() || !f.isFile
        }.map { it.absolutePath }.toSet()
        if (stalePaths.isNotEmpty()) {
            records.removeAll { it.absolutePath in stalePaths }
            persistAsync(context)
        }

        val staleFolders = pinnedFolders.filter { path ->
            val f = File(path)
            !f.exists() || !f.isDirectory
        }.toSet()
        if (staleFolders.isNotEmpty()) {
            pinnedFolders.removeAll { it in staleFolders }
            persistPinnedFoldersAsync(context)
        }
    }

    /**
     * Pure read-only filter safe to call inside Compose `remember(...)`.
     */
    fun getValidUniversalFiles(context: Context): List<Pair<SuiteRecentRecord, UniversalFile>> {
        val valid = mutableListOf<Pair<SuiteRecentRecord, UniversalFile>>()
        for (record in records) {
            val f = File(record.absolutePath)
            if (f.exists() && f.isFile) {
                valid.add(record to f.toUniversal())
            }
        }
        return valid
    }

    /**
     * Generates a sanitized, non-colliding filename inside [directory] so tapping Create never overwrites an existing file.
     */
    fun generateNextAvailableFileName(directory: File, templateName: String): String {
        val clean = sanitizeFileName(templateName).ifBlank { "Note.md" }
        val initialCandidate = File(directory, clean)
        if (!initialCandidate.exists()) return clean

        val base = clean.substringBeforeLast('.', clean)
        val ext = clean.substringAfterLast('.', "")
        var counter = 1
        while (counter < 999) {
            val candidateName = if (ext.isNotEmpty() && ext != clean) {
                "${base}_$counter.$ext"
            } else {
                "${base}_$counter"
            }
            if (!File(directory, candidateName).exists()) {
                return candidateName
            }
            counter++
        }
        return clean
    }

    /**
     * Produces a lightweight content preview or metadata summary for Studio Recent cards:
     * - CSV / TSV: "N rows • M cols" + header preview
     * - Images: "W×H px" dimensions
     * - Text / Markdown / Code: First 3 non-blank lines of text
     */
    fun readContentPreviewSnippet(file: File): String {
        if (!file.exists() || !file.isFile) return ""
        val ext = file.extension.lowercase()
        return try {
            when {
                ext in setOf("jpg", "jpeg", "png", "webp", "bmp") -> {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.absolutePath, opts)
                    if (opts.outWidth > 0 && opts.outHeight > 0) {
                        "${opts.outWidth}×${opts.outHeight} px"
                    } else {
                        ext.uppercase()
                    }
                }
                ext in setOf("csv", "tsv") -> {
                    val sep = if (ext == "tsv") '\t' else ','
                    var rowCount = 0
                    var colCount = 0
                    var firstLine = ""
                    file.bufferedReader().useLines { seq ->
                        seq.take(200).forEach { line ->
                            if (line.isNotBlank()) {
                                rowCount++
                                if (rowCount == 1) {
                                    firstLine = line.trim().take(60)
                                    colCount = line.split(sep).size
                                }
                            }
                        }
                    }
                    if (rowCount > 0) "$rowCount rows • $colCount cols\n$firstLine" else "Empty sheet"
                }
                else -> {
                    val lines = mutableListOf<String>()
                    file.bufferedReader().useLines { seq ->
                        for (line in seq) {
                            val trimmed = line.trim()
                            if (trimmed.isNotEmpty()) {
                                lines.add(trimmed.take(80))
                                if (lines.size >= 3) break
                            }
                        }
                    }
                    if (lines.isEmpty()) "Empty file" else lines.joinToString("\n")
                }
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun persistAsync(context: Context) {
        val snapshot = records.toList()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            synchronized(persistLock) {
                try {
                    val arr = JSONArray()
                    for (rec in snapshot) {
                        val obj = JSONObject().apply {
                            put("absolutePath", rec.absolutePath)
                            put("fileName", rec.fileName)
                            put("extension", rec.extension)
                            put("editorToolId", rec.editorToolId)
                            put("editorToolName", rec.editorToolName)
                            put("activityType", rec.activityType.name)
                            put("timestamp", rec.timestamp)
                            put("isPinned", rec.isPinned)
                        }
                        arr.put(obj)
                    }
                    val target = File(appContext.filesDir, DB_FILE_NAME)
                    val tmp = File(appContext.filesDir, "$DB_FILE_NAME.tmp")
                    tmp.writeText(arr.toString())
                    if (!tmp.renameTo(target)) {
                        target.writeText(arr.toString())
                        tmp.delete()
                    }
                } catch (_: Exception) {}
            }
        }
    }

    private fun persistPinnedFoldersAsync(context: Context) {
        val snapshot = pinnedFolders.toList()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            synchronized(persistLock) {
                try {
                    val arr = JSONArray()
                    snapshot.forEach { arr.put(it) }
                    val target = File(appContext.filesDir, PINNED_FOLDERS_DB_NAME)
                    val tmp = File(appContext.filesDir, "$PINNED_FOLDERS_DB_NAME.tmp")
                    tmp.writeText(arr.toString())
                    if (!tmp.renameTo(target)) {
                        target.writeText(arr.toString())
                        tmp.delete()
                    }
                } catch (_: Exception) {}
            }
        }
    }

    fun resolveEditorToolId(file: File): String {
        val ext = file.extension.lowercase()
        return when {
            ext in setOf("csv", "tsv") -> "csv_editor"
            ext in setOf("jpg", "jpeg", "png", "webp", "bmp") -> "image_studio"
            ext in setOf(
                "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "html", "htm", "css", "scss",
                "json", "xml", "yaml", "yml", "toml", "ini", "conf", "sh", "bash", "c", "cpp", "h",
                "hpp", "sql", "gradle", "properties", "go", "rs", "dart", "php", "rb", "lua"
            ) -> "code_studio"
            else -> "text_editor"
        }
    }

    fun resolveEditorToolName(file: File): String {
        val ext = file.extension.lowercase()
        return when {
            ext in setOf("csv", "tsv") -> "CSV & Table Studio"
            ext in setOf("jpg", "jpeg", "png", "webp", "bmp") -> "PhotoEditor Studio"
            ext in setOf(
                "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "html", "htm", "css", "scss",
                "json", "xml", "yaml", "yml", "toml", "ini", "conf", "sh", "bash", "c", "cpp", "h",
                "hpp", "sql", "gradle", "properties", "go", "rs", "dart", "php", "rb", "lua"
            ) -> "Code Studio"
            ext in setOf("md", "markdown") -> "Markor Markdown Studio"
            else -> "Markor Text Studio"
        }
    }
}
