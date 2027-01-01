package com.minis.aiautomationhub.workspace

import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.ArrayDeque
import java.util.UUID

sealed class WorkspaceResult<out T> {
    data class Success<T>(val value: T) : WorkspaceResult<T>()
    data class Failure(val code: String, val message: String) : WorkspaceResult<Nothing>()
}

data class WorkspaceFileEntry(val path: String, val isDirectory: Boolean, val sizeBytes: Long)
data class WorkspaceWriteReceipt(val path: String, val sizeBytes: Long, val replacedExistingFile: Boolean)

/**
 * App-private project files with bounded reads/writes and path confinement.
 * Paths are relative to the configured root. Symlinks are deliberately rejected.
 * Callers must obtain separate user approval before replacing or deleting existing data.
 */
class WorkspaceFileService(
    rootDirectory: File,
    private val maxFileBytes: Long = DEFAULT_MAX_FILE_BYTES,
    private val maxTotalBytes: Long = DEFAULT_MAX_TOTAL_BYTES,
    private val maxEntriesPerDirectory: Int = DEFAULT_MAX_ENTRIES_PER_DIRECTORY
) {
    private val root: File

    init {
        require(maxFileBytes > 0 && maxTotalBytes >= maxFileBytes)
        require(maxEntriesPerDirectory > 0)
        if (!rootDirectory.exists() && !rootDirectory.mkdirs()) {
            throw IllegalArgumentException("Workspace root could not be created")
        }
        root = rootDirectory.canonicalFile
        require(root.isDirectory) { "Workspace root must be a directory" }
    }

    fun list(relativePath: String = ""): WorkspaceResult<List<WorkspaceFileEntry>> = safely {
        val directory = resolve(relativePath, allowRoot = true)
        if (!directory.isDirectory) fail("NOT_DIRECTORY", "Путь не является каталогом")
        val children = directory.listFiles() ?: fail("READ_FAILED", "Не удалось прочитать каталог")
        if (children.size > maxEntriesPerDirectory) fail("ENTRY_LIMIT", "В каталоге слишком много элементов")
        children.map { child ->
            val safeChild = resolve(relativeToRoot(child), allowRoot = false)
            WorkspaceFileEntry(relativeToRoot(safeChild), safeChild.isDirectory, if (safeChild.isFile) safeChild.length() else 0L)
        }.sortedWith(compareBy<WorkspaceFileEntry>({ !it.isDirectory }, { it.path }))
    }

    fun read(relativePath: String): WorkspaceResult<String> = safely {
        val file = resolve(relativePath, allowRoot = false)
        if (!file.isFile) fail("NOT_FILE", "Путь не является файлом")
        if (file.length() > maxFileBytes) fail("FILE_TOO_LARGE", "Файл превышает допустимый размер")
        val bytes = try { Files.readAllBytes(file.toPath()) } catch (_: IOException) {
            fail("READ_FAILED", "Не удалось прочитать файл")
        }
        if (bytes.size.toLong() > maxFileBytes) fail("FILE_TOO_LARGE", "Файл превышает допустимый размер")
        String(bytes, StandardCharsets.UTF_8)
    }

    fun write(relativePath: String, content: String, overwriteApproved: Boolean = false): WorkspaceResult<WorkspaceWriteReceipt> = safely {
        val bytes = content.toByteArray(StandardCharsets.UTF_8)
        if (bytes.size.toLong() > maxFileBytes) fail("FILE_TOO_LARGE", "Новый файл превышает допустимый размер")
        var target = resolve(relativePath, allowRoot = false)
        val existed = target.exists()
        if (existed && !overwriteApproved) fail("OVERWRITE_CONFIRMATION_REQUIRED", "Для замены файла требуется подтверждение")
        if (existed && !target.isFile) fail("NOT_FILE", "Можно записывать только в файл")
        val parent = target.parentFile ?: fail("INVALID_PATH", "Некорректный путь")
        if (!parent.exists() && !parent.mkdirs()) fail("WRITE_FAILED", "Не удалось создать каталог")
        target = resolve(relativePath, allowRoot = false)
        if (target.exists() && !target.isFile) fail("NOT_FILE", "Можно записывать только в файл")
        val currentTargetSize = if (target.isFile) target.length() else 0L
        val usedBytes = totalWorkspaceBytes()
        if (usedBytes - currentTargetSize + bytes.size > maxTotalBytes) {
            fail("WORKSPACE_QUOTA_EXCEEDED", "Недостаточно места в рабочей области")
        }
        val safeParent = target.parentFile ?: fail("INVALID_PATH", "Некорректный путь")
        val temporary = File(safeParent, ".workspace-${UUID.randomUUID()}.tmp")
        try {
            Files.write(temporary.toPath(), bytes)
            try {
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (_: IOException) {
            fail("WRITE_FAILED", "Не удалось сохранить файл")
        } finally {
            runCatching { Files.deleteIfExists(temporary.toPath()) }
        }
        WorkspaceWriteReceipt(relativeToRoot(target), bytes.size.toLong(), existed)
    }

    fun delete(relativePath: String, deletionApproved: Boolean = false): WorkspaceResult<Boolean> = safely {
        if (!deletionApproved) fail("DELETE_CONFIRMATION_REQUIRED", "Для удаления требуется подтверждение")
        val target = resolve(relativePath, allowRoot = false)
        if (!target.exists()) fail("NOT_FOUND", "Файл не найден")
        if (target.isDirectory && target.listFiles()?.isNotEmpty() == true) {
            fail("DIRECTORY_NOT_EMPTY", "Сначала удалите элементы каталога")
        }
        if (!target.delete()) fail("DELETE_FAILED", "Не удалось удалить элемент")
        true
    }

    private fun totalWorkspaceBytes(): Long {
        var total = 0L
        var visited = 0
        val pending = ArrayDeque<File>()
        pending.add(root)
        while (pending.isNotEmpty()) {
            val directory = pending.removeLast()
            val children = directory.listFiles() ?: fail("READ_FAILED", "Не удалось проверить рабочую область")
            for (child in children) {
                if (++visited > MAX_TOTAL_ENTRIES) fail("ENTRY_LIMIT", "В рабочей области слишком много элементов")
                val safe = resolve(relativeToRoot(child), allowRoot = false)
                if (safe.isDirectory) pending.add(safe) else if (safe.isFile) {
                    total += safe.length()
                    if (total > maxTotalBytes) fail("WORKSPACE_QUOTA_EXCEEDED", "Рабочая область уже превышает лимит")
                }
            }
        }
        return total
    }

    private fun resolve(relativePath: String, allowRoot: Boolean): File {
        if (relativePath.indexOf('\u0000') >= 0 || relativePath.contains('\\')) {
            fail("INVALID_PATH", "Путь содержит недопустимые символы")
        }
        if (relativePath.startsWith("/") || File(relativePath).isAbsolute) {
            fail("ABSOLUTE_PATH_FORBIDDEN", "Разрешены только относительные пути")
        }
        val rawParts = relativePath.split('/').filter { it.isNotEmpty() }
        if (rawParts.any { it == "." || it == ".." }) fail("PATH_TRAVERSAL", "Переходы по относительным сегментам запрещены")
        if (rawParts.isEmpty() && !allowRoot) fail("INVALID_PATH", "Путь не может быть пустым")
        var cursor = root
        for (part in rawParts) {
            cursor = File(cursor, part)
            if (Files.isSymbolicLink(cursor.toPath())) fail("SYMLINK_FORBIDDEN", "Символические ссылки в рабочей области запрещены")
        }
        val canonical = cursor.canonicalFile
        val rootPath = root.path
        val normalizedRoot = if (rootPath.length > 1) rootPath.trimEnd(File.separatorChar) else rootPath
        val prefix = if (normalizedRoot.endsWith(File.separator)) normalizedRoot else normalizedRoot + File.separator
        if (canonical.path != normalizedRoot && !canonical.path.startsWith(prefix)) {
            fail("PATH_ESCAPE", "Путь выходит за пределы рабочей области")
        }
        if (canonical.path == normalizedRoot && !allowRoot) fail("ROOT_OPERATION_FORBIDDEN", "Операция над корнем рабочей области запрещена")
        return canonical
    }

    private fun relativeToRoot(file: File): String {
        if (Files.isSymbolicLink(file.toPath())) fail("SYMLINK_FORBIDDEN", "Символические ссылки в рабочей области запрещены")
        val canonical = file.canonicalFile
        val rootPath = root.path
        val normalizedRoot = if (rootPath.length > 1) rootPath.trimEnd(File.separatorChar) else rootPath
        if (canonical.path == normalizedRoot) return ""
        val prefix = if (normalizedRoot.endsWith(File.separator)) normalizedRoot else normalizedRoot + File.separator
        if (!canonical.path.startsWith(prefix)) fail("PATH_ESCAPE", "Путь выходит за пределы рабочей области")
        return canonical.path.removePrefix(prefix).replace(File.separatorChar, '/')
    }

    private inline fun <T> safely(action: () -> T): WorkspaceResult<T> = try {
        WorkspaceResult.Success(action())
    } catch (e: WorkspacePolicyException) {
        WorkspaceResult.Failure(e.code, e.message ?: "Операция запрещена")
    } catch (_: IOException) {
        WorkspaceResult.Failure("IO_FAILURE", "Операция с рабочей областью не выполнена")
    } catch (_: SecurityException) {
        WorkspaceResult.Failure("PERMISSION_DENIED", "Нет доступа к элементу рабочей области")
    }

    private fun fail(code: String, message: String): Nothing = throw WorkspacePolicyException(code, message)
    private class WorkspacePolicyException(val code: String, message: String) : RuntimeException(message)

    companion object {
        const val DEFAULT_MAX_FILE_BYTES = 1_048_576L
        const val DEFAULT_MAX_TOTAL_BYTES = 10_485_760L
        const val DEFAULT_MAX_ENTRIES_PER_DIRECTORY = 500
        private const val MAX_TOTAL_ENTRIES = 10_000
    }
}
