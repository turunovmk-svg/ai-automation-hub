package com.minis.aiautomationhub.workspace

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/** Bounded UTF-8 transfer policy for user-selected Storage Access Framework documents. */
object WorkspaceTransferPolicy {
    const val MAX_TRANSFER_BYTES = WorkspaceFileService.DEFAULT_MAX_FILE_BYTES

    fun readText(input: InputStream, maxBytes: Long = MAX_TRANSFER_BYTES): WorkspaceResult<String> {
        if (maxBytes <= 0L) return WorkspaceResult.Failure("INVALID_LIMIT", "Некорректный лимит импорта")
        return try {
            val output = ByteArrayOutputStream(minOf(maxBytes, 8_192L).toInt())
            val buffer = ByteArray(8_192)
            var total = 0L
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count == 0) continue
                if (total + count.toLong() > maxBytes) {
                    return WorkspaceResult.Failure("FILE_TOO_LARGE", "Импортируемый файл превышает лимит 1 МиБ")
                }
                output.write(buffer, 0, count)
                total += count.toLong()
            }
            val decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val text = decoder.decode(ByteBuffer.wrap(output.toByteArray())).toString()
            WorkspaceResult.Success(text)
        } catch (_: java.nio.charset.CharacterCodingException) {
            WorkspaceResult.Failure("INVALID_TEXT_ENCODING", "Поддерживаются только корректные текстовые файлы UTF-8")
        } catch (_: IOException) {
            WorkspaceResult.Failure("READ_FAILED", "Не удалось прочитать выбранный файл")
        }
    }

    fun encodeText(text: String, maxBytes: Long = MAX_TRANSFER_BYTES): WorkspaceResult<ByteArray> {
        if (maxBytes <= 0L) return WorkspaceResult.Failure("INVALID_LIMIT", "Некорректный лимит экспорта")
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        return if (bytes.size.toLong() > maxBytes) {
            WorkspaceResult.Failure("FILE_TOO_LARGE", "Экспортируемый файл превышает лимит 1 МиБ")
        } else {
            WorkspaceResult.Success(bytes)
        }
    }
}
