package com.minis.aiautomationhub.integration

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.minis.aiautomationhub.script.AppSecrets
import com.minis.aiautomationhub.script.HttpEngine
import com.minis.aiautomationhub.script.HttpRequestSpec
import com.minis.aiautomationhub.script.UrlGuard
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

internal fun isAllowedTikTokUploadUrl(rawUrl: String): Boolean {
    val uri = try { java.net.URI(rawUrl) } catch (_: Exception) { return false }
    val host = uri.host?.lowercase() ?: return false
    if (!uri.scheme.equals("https", true) || uri.userInfo != null ||
        (uri.port != -1 && uri.port != 443) ||
        host != "open-upload.tiktokapis.com") return false
    return UrlGuard.checkSyntax(rawUrl).valid
}

internal fun tikTokUploadChunkSize(size: Long): Int? {
    if (size <= 0L || size > 512L * 1024L * 1024L) return null
    return if (size < 5L * 1024L * 1024L) size.toInt() else 5 * 1024 * 1024
}

internal fun tikTokUploadChunkCount(size: Long, chunkSize: Int): Int? {
    if (chunkSize <= 0 || size <= 0L) return null
    val count = (size + chunkSize - 1) / chunkSize
    return count.takeIf { it in 1..1000 }?.toInt()
}

data class TikTokCreatorInfo(
    val nickname: String,
    val privacyOptions: List<String>,
    val maxVideoDurationSeconds: Int,
)

object TikTokPublisher {
    private const val API = "https://open.tiktokapis.com"
    private const val MAX_VIDEO_BYTES = 512L * 1024L * 1024L
    private const val MIN_CHUNK_BYTES = 5 * 1024 * 1024
    private const val MAX_CHUNK_BYTES = 64 * 1024 * 1024

    fun loadCreatorInfo(context: Context, isCancelled: () -> Boolean = { false }): TikTokCreatorInfo {
        if (isCancelled()) throw CancellationException("TikTok publishing cancelled")
        val token = requireAccessToken(context)
        val result = apiPost(
            "/v2/post/publish/creator_info/query/",
            token,
            JSONObject(),
            isCancelled
        )
        val optionsJson = result.optJSONArray("privacy_level_options") ?: JSONArray()
        val options = (0 until optionsJson.length())
            .mapNotNull { optionsJson.optString(it).takeIf(String::isNotBlank) }
            .distinct()
        if (options.isEmpty()) throw IllegalStateException("TikTok не вернул допустимые уровни приватности.")
        return TikTokCreatorInfo(
            nickname = result.optString("creator_nickname", "").take(80),
            privacyOptions = options,
            maxVideoDurationSeconds = result.optInt("max_video_post_duration_sec", 0).coerceAtLeast(0)
        )
    }

    /**
     * Uploads a user-selected video through TikTok's FILE_UPLOAD flow.
     * Runs on Dispatchers.IO. It never logs tokens, upload URLs, or raw provider bodies.
     */
    fun publishVideo(
        context: Context,
        videoUri: Uri,
        title: String,
        privacyLevel: String,
        isAiGenerated: Boolean,
        isCancelled: () -> Boolean = { false },
    ): String {
        val safeTitle = title.trim()
        if (safeTitle.isEmpty() || safeTitle.length > 2200) {
            return "Название должно содержать от 1 до 2200 символов."
        }
        if (!privacyLevel.matches(Regex("^[A-Z_]{3,64}$"))) {
            return "Выберите допустимый уровень приватности TikTok."
        }
        if (isCancelled()) throw CancellationException("TikTok publishing cancelled")
        if (!TikTokOAuthManager.refreshIfNeeded(context)) {
            return "Токен TikTok отсутствует или истёк. Выполните вход заново."
        }
        val token = AppSecrets.get("TIKTOK_ACCESS_TOKEN")
            ?: return "Сначала выполните вход через TikTok."

        var stagedFile: File? = null
        return try {
            if (isCancelled()) throw CancellationException("TikTok publishing cancelled")
            val creator = loadCreatorInfo(context, isCancelled)
            if (privacyLevel !in creator.privacyOptions) {
                return "Уровень приватности больше не доступен. Обновите настройки автора TikTok."
            }
            if (isCancelled()) throw CancellationException("TikTok publishing cancelled")
            stagedFile = stageVideo(context, videoUri, isCancelled)
            val size = stagedFile.length()
            if (size <= 0L || size > MAX_VIDEO_BYTES) {
                return "Размер видео должен быть от 1 байта до 512 МБ."
            }
            if (creator.maxVideoDurationSeconds > 0) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(stagedFile.absolutePath)
                    val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                    if (durationMs != null && durationMs > creator.maxVideoDurationSeconds * 1000L) {
                        return "Видео превышает лимит TikTok в ${creator.maxVideoDurationSeconds} секунд."
                    }
                } finally {
                    runCatching { retriever.release() }
                }
            }
            val mime = context.contentResolver.getType(videoUri)?.lowercase()
            val contentType = when (mime) {
                "video/mp4" -> "video/mp4"
                "video/quicktime" -> "video/quicktime"
                "video/webm" -> "video/webm"
                else -> return "Поддерживаются видео MP4, QuickTime и WebM."
            }
            val chunkSize = tikTokUploadChunkSize(size)
                ?: return "Размер видео должен быть от 1 байта до 512 МБ."
            val chunks = tikTokUploadChunkCount(size, chunkSize)
                ?: return "Не удалось безопасно разбить видео на части для загрузки."
            val init = JSONObject()
                .put("post_info", JSONObject()
                    .put("title", safeTitle)
                    .put("privacy_level", privacyLevel)
                    .put("disable_duet", false)
                    .put("disable_comment", false)
                    .put("disable_stitch", false)
                    .put("brand_content_toggle", false)
                    .put("brand_organic_toggle", false)
                    .put("is_aigc", isAiGenerated))
                .put("source_info", JSONObject()
                    .put("source", "FILE_UPLOAD")
                    .put("video_size", size)
                    .put("chunk_size", chunkSize)
                    .put("total_chunk_count", chunks))

            if (isCancelled()) throw CancellationException("TikTok publishing cancelled")
            val initData = apiPost("/v2/post/publish/video/init/", token, init, isCancelled)
            val publishId = initData.optString("publish_id").takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("TikTok не вернул идентификатор публикации.")
            val uploadUrl = initData.optString("upload_url").takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("TikTok не вернул адрес загрузки.")
            uploadChunks(uploadUrl, stagedFile, contentType, chunkSize, size, isCancelled)
            pollPublishStatus(token, publishId, isCancelled)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IllegalStateException) {
            if (isCancelled()) throw CancellationException("TikTok publishing cancelled")
            error.message ?: "TikTok не смог обработать публикацию."
        } catch (_: Exception) {
            if (isCancelled()) throw CancellationException("TikTok publishing cancelled")
            "Публикация TikTok не подтверждена. Проверьте подключение, разрешения и состояние публикации в TikTok."
        } finally {
            stagedFile?.let { runCatching { it.delete() } }
        }
    }

    private fun requireAccessToken(context: Context): String {
        if (!TikTokOAuthManager.refreshIfNeeded(context)) {
            throw IllegalStateException("Токен TikTok отсутствует или истёк. Выполните вход заново.")
        }
        return AppSecrets.get("TIKTOK_ACCESS_TOKEN")
            ?: throw IllegalStateException("Сначала выполните вход через TikTok.")
    }

    private fun apiPost(
        path: String,
        token: String,
        body: JSONObject,
        isCancelled: () -> Boolean = { false }
    ): JSONObject {
        if (isCancelled()) throw CancellationException("TikTok publishing cancelled")
        val response = HttpEngine().execute(
            HttpRequestSpec(
                method = "POST",
                url = API + path,
                headers = mapOf(
                    "Authorization" to "Bearer $token",
                    "Content-Type" to "application/json; charset=UTF-8"
                ),
                body = body.toString(),
                timeoutMs = 30_000
            ),
            isCancelled
        )
        if (isCancelled()) throw CancellationException("TikTok publishing cancelled")
        if (!response.success || response.statusCode !in 200..299) {
            when (response.statusCode) {
                401 -> throw IllegalStateException("TikTok отклонил токен. Выполните вход заново.")
                403 -> throw IllegalStateException("TikTok не разрешил эту операцию. Проверьте одобрение приложения и scope video.publish.")
                429 -> throw IllegalStateException("TikTok ограничил частоту запросов. Попробуйте позже.")
                else -> throw IllegalStateException("TikTok API вернул HTTP ${response.statusCode}.")
            }
        }
        val payload = runCatching { JSONObject(response.body) }.getOrNull()
            ?: throw IllegalStateException("TikTok вернул некорректный ответ.")
        val error = payload.optJSONObject("error")
        if (error != null && error.optString("code").isNotBlank() && error.optString("code") != "ok") {
            throw IllegalStateException("TikTok отклонил запрос. Проверьте разрешения и параметры публикации.")
        }
        return payload.optJSONObject("data")
            ?: throw IllegalStateException("TikTok не вернул данные операции.")
    }

    private fun stageVideo(context: Context, uri: Uri, isCancelled: () -> Boolean): File {
        if (isCancelled()) throw CancellationException("TikTok publishing cancelled")
        val mime = context.contentResolver.getType(uri)?.lowercase()
        if (mime !in setOf("video/mp4", "video/quicktime", "video/webm")) {
            throw IllegalStateException("Поддерживаются видео MP4, QuickTime и WebM.")
        }
        val file = File.createTempFile("hub-tiktok-upload-", ".video", context.cacheDir)
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("Не удалось открыть выбранный видеофайл.")
            input.use { source ->
                FileOutputStream(file).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        if (isCancelled()) throw CancellationException("TikTok publishing cancelled")
                        val count = source.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_VIDEO_BYTES) throw IllegalStateException("Видео больше 512 МБ.")
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            }
            if (file.length() <= 0L) throw IllegalStateException("Выбранный видеофайл пуст.")
            return file
        } catch (error: Exception) {
            runCatching { file.delete() }
            throw error
        }
    }

    private fun uploadChunks(
        uploadUrl: String, file: File, contentType: String, chunkSize: Int, totalSize: Long,
        isCancelled: () -> Boolean
    ) {
        val uri = try { java.net.URI(uploadUrl) } catch (_: Exception) { null }
            ?: throw IllegalStateException("TikTok вернул некорректный адрес загрузки.")
        if (!isAllowedTikTokUploadUrl(uploadUrl)) {
            throw IllegalStateException("TikTok вернул недопустимый адрес загрузки.")
        }
        val host = uri.host
        val syntax = UrlGuard.checkSyntax(uploadUrl)
        if (!syntax.valid || syntax.host == null) {
            throw IllegalStateException("Адрес загрузки TikTok не прошёл проверку безопасности.")
        }
        val addresses = InetAddress.getAllByName(host).toList()
        val addressError = UrlGuard.checkResolvedAddresses(host, addresses)
        if (addressError != null || addresses.isEmpty()) {
            throw IllegalStateException("Адрес загрузки TikTok не прошёл проверку сетевой безопасности.")
        }
        val client = OkHttpClient.Builder()
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    return if (hostname.equals(host, ignoreCase = true)) addresses
                    else throw UnknownHostException("Unexpected upload host")
                }
            })
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .build()

        file.inputStream().buffered().use { input ->
            var offset = 0L
            while (offset < totalSize) {
                if (isCancelled()) throw CancellationException("TikTok publishing cancelled")
                val requested = minOf(chunkSize.toLong(), totalSize - offset).toInt()
                val chunk = readExactChunk(input, requested)
                if (chunk.size != requested) throw IllegalStateException("Не удалось прочитать весь видеофайл.")
                val end = offset + chunk.size - 1
                val request = Request.Builder()
                    .url(uploadUrl)
                    .put(chunk.toRequestBody(contentType.toMediaTypeOrNull()))
                    .header("Content-Range", "bytes $offset-$end/$totalSize")
                    .build()
                val call = client.newCall(request)
                val finished = AtomicBoolean(false)
                val cancellationWatcher = Thread({
                    while (!finished.get()) {
                        if (isCancelled()) {
                            call.cancel()
                            break
                        }
                        try {
                            Thread.sleep(50)
                        } catch (_: InterruptedException) {
                            break
                        }
                    }
                }, "hub-tiktok-upload-cancel").apply { isDaemon = true; start() }
                try {
                    call.execute().use {
                        if (!it.isSuccessful) {
                            throw IllegalStateException("TikTok отклонил загрузку видео (HTTP ${it.code}).")
                        }
                    }
                } finally {
                    finished.set(true)
                    cancellationWatcher.interrupt()
                }
                if (isCancelled()) throw CancellationException("TikTok publishing cancelled")
                offset += chunk.size
            }
        }
    }

    private fun readExactChunk(input: InputStream, expected: Int): ByteArray {
        val output = ByteArray(expected)
        var offset = 0
        while (offset < expected) {
            val count = input.read(output, offset, expected - offset)
            if (count < 0) break
            offset += count
        }
        return if (offset == expected) output else output.copyOf(offset)
    }

    private fun pollPublishStatus(token: String, publishId: String, isCancelled: () -> Boolean): String {
        repeat(10) { attempt ->
            if (isCancelled()) throw CancellationException("TikTok publishing cancelled")
            if (attempt > 0) {
                repeat(30) {
                    if (isCancelled()) throw CancellationException("TikTok publishing cancelled")
                    Thread.sleep(100)
                }
            }
            val data = apiPost(
                "/v2/post/publish/status/fetch/",
                token,
                JSONObject().put("publish_id", publishId),
                isCancelled
            )
            when (data.optString("status")) {
                "PUBLISH_COMPLETE" -> return "Видео опубликовано в TikTok."
                "FAILED" -> return "TikTok завершил обработку с ошибкой. Не отправляйте видео повторно, пока не проверите состояние в TikTok."
            }
        }
        return "Видео загружено в TikTok и ещё обрабатывается. Проверьте статус позже."
    }
}
