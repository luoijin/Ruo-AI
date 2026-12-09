package io.luoijin.ruo.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import io.luoijin.ruo.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.roundToInt

enum class MediaFailureCode {
    UNAUTHENTICATED,
    RATE_LIMITED,
    VALIDATION_ERROR,
    PAYLOAD_TOO_LARGE,
    STORAGE_QUOTA_EXCEEDED,
    NETWORK,
    INTERNAL,
}

data class MediaFailure(
    val code: MediaFailureCode,
    val retryAfterSec: Long? = null,
    val attachmentIdToDelete: String? = null,
)

sealed interface MediaResult<out T> {
    data class Success<T>(val value: T) : MediaResult<T>
    data class Error(val failure: MediaFailure) : MediaResult<Nothing>
}

data class UploadedAttachment(
    val id: String,
    val status: String,
    val category: String?,
)

data class TranscriptionResponse(
    val transcript: String,
    val detectedLanguage: String,
    val confidence: Float,
)

data class ExportedFile(
    val bytes: ByteArray,
    val filename: String,
    val mimeType: String,
)

data class ConversationAttachment(
    val attachmentId: String,
    val clientMsgId: String,
    val filename: String,
    val mimeType: String,
    val originalAvailable: Boolean,
)

data class PreparedMedia(
    val filename: String,
    val mimeType: String,
    val bytes: ByteArray,
)

@Singleton
class MediaApiClient @Inject constructor() {

    suspend fun uploadAttachment(
        baseUrl: String,
        accessToken: String,
        filename: String,
        mimeType: String,
        bytes: ByteArray,
        onAttachmentCreated: (String) -> Unit = {},
    ): MediaResult<UploadedAttachment> = withContext(Dispatchers.IO) {
        if (bytes.isEmpty() || bytes.size > MAX_UPLOAD_BYTES) {
            return@withContext MediaResult.Error(MediaFailure(MediaFailureCode.PAYLOAD_TOO_LARGE))
        }
        val cleanBase = baseUrl.trimEnd('/')
        if (!isTransportAllowed(cleanBase)) {
            return@withContext MediaResult.Error(MediaFailure(MediaFailureCode.VALIDATION_ERROR))
        }

        val initPayload = buildInitPayload(filename, mimeType, bytes.size)
        val initResult = postJsonAuthorized(
            urlString = "$cleanBase/v1/attachments/init",
            accessToken = accessToken,
            payload = initPayload,
        ) { json ->
            UploadedAttachment(
                id = json.getString("id"),
                status = json.optString("status", "uploading"),
                category = json.optString("category").takeIf { it.isNotBlank() && it != "null" },
            )
        }
        val created = when (initResult) {
            is MediaResult.Error -> return@withContext initResult
            is MediaResult.Success -> initResult.value
        }
        onAttachmentCreated(created.id)

        var offset = 0
        var chunkIndex = 0
        var lastStatus = created.status
        while (offset < bytes.size) {
            val end = minOf(offset + CHUNK_SIZE_BYTES, bytes.size)
            val chunk = bytes.copyOfRange(offset, end)
            val chunkResult = putChunkAuthorized(
                urlString = "$cleanBase/v1/attachments/${created.id}/chunk?chunk_index=$chunkIndex",
                accessToken = accessToken,
                chunk = chunk,
            )
            when (chunkResult) {
                is MediaResult.Error -> {
                    val cleanup = deleteAttachment(cleanBase, accessToken, created.id)
                    return@withContext when (cleanup) {
                        is MediaResult.Success -> chunkResult
                        is MediaResult.Error -> MediaResult.Error(
                            cleanup.failure.copy(attachmentIdToDelete = created.id),
                        )
                    }
                }
                is MediaResult.Success -> lastStatus = chunkResult.value
            }
            offset = end
            chunkIndex += 1
        }

        // The backend processes attachments in a background worker, so the final
        // chunk usually returns "queued". Poll until the job reaches a terminal
        // state so callers only proceed to send once the document is ready.
        if (lastStatus != STATUS_READY && lastStatus != STATUS_FAILED) {
            when (val polled = pollAttachmentStatus(cleanBase, accessToken, created.id, lastStatus)) {
                is MediaResult.Error -> return@withContext polled
                is MediaResult.Success -> lastStatus = polled.value
            }
        }
        if (lastStatus == STATUS_FAILED) {
            return@withContext MediaResult.Error(MediaFailure(MediaFailureCode.VALIDATION_ERROR))
        }

        MediaResult.Success(
            created.copy(status = lastStatus),
        )
    }

    private fun pollAttachmentStatus(
        baseUrl: String,
        accessToken: String,
        attachmentId: String,
        initialStatus: String,
    ): MediaResult<String> {
        var lastStatus = initialStatus
        repeat(POLL_MAX_ATTEMPTS) {
            when (val result = getAttachmentStatus(baseUrl, accessToken, attachmentId)) {
                is MediaResult.Error -> {
                    if (result.failure.code == MediaFailureCode.UNAUTHENTICATED) return result
                }
                is MediaResult.Success -> {
                    lastStatus = result.value
                    if (lastStatus == STATUS_READY || lastStatus == STATUS_FAILED) {
                        return MediaResult.Success(lastStatus)
                    }
                }
            }
            Thread.sleep(POLL_INTERVAL_MS)
        }
        return MediaResult.Success(lastStatus)
    }

    private fun getAttachmentStatus(
        baseUrl: String,
        accessToken: String,
        attachmentId: String,
    ): MediaResult<String> {
        if (!attachmentId.matches(ATTACHMENT_ID_PATTERN)) {
            return MediaResult.Error(MediaFailure(MediaFailureCode.VALIDATION_ERROR))
        }
        val connection = (URL("$baseUrl/v1/attachments/$attachmentId").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val status = connection.responseCode
            val raw = readStream(if (status in 200..299) connection.inputStream else connection.errorStream)
            return if (status in 200..299) {
                MediaResult.Success(JSONObject(raw).optString("status", "uploading"))
            } else {
                MediaResult.Error(mapErrorResponse(status, raw, null))
            }
        } catch (_: IOException) {
            return MediaResult.Error(MediaFailure(MediaFailureCode.NETWORK))
        } catch (_: JSONException) {
            return MediaResult.Error(MediaFailure(MediaFailureCode.INTERNAL))
        } finally {
            connection.disconnect()
        }
    }

    suspend fun deleteAttachment(
        baseUrl: String,
        accessToken: String,
        attachmentId: String,
    ): MediaResult<Unit> = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trimEnd('/')
        if (!isTransportAllowed(cleanBase) || !attachmentId.matches(ATTACHMENT_ID_PATTERN)) {
            return@withContext MediaResult.Error(MediaFailure(MediaFailureCode.VALIDATION_ERROR))
        }
        val connection = (URL("$cleanBase/v1/attachments/$attachmentId").openConnection() as HttpURLConnection).apply {
            requestMethod = "DELETE"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val status = connection.responseCode
            if (status in 200..299) {
                readStream(connection.inputStream)
                MediaResult.Success(Unit)
            } else if (status == HttpURLConnection.HTTP_NOT_FOUND) {
                MediaResult.Success(Unit)
            } else {
                val raw = readStream(connection.errorStream)
                val retryAfter = connection.getHeaderField("Retry-After")?.toLongOrNull()
                MediaResult.Error(mapErrorResponse(status, raw, retryAfter))
            }
        } catch (_: IOException) {
            MediaResult.Error(MediaFailure(MediaFailureCode.NETWORK))
        } finally {
            connection.disconnect()
        }
    }

    suspend fun transcribeAudio(
        baseUrl: String,
        accessToken: String,
        audioFile: File,
        mimeType: String = "audio/mp4",
        languageHint: String? = null,
    ): MediaResult<TranscriptionResponse> = withContext(Dispatchers.IO) {
        if (!audioFile.exists() || audioFile.length() <= 0L || audioFile.length() > MAX_UPLOAD_BYTES) {
            return@withContext MediaResult.Error(MediaFailure(MediaFailureCode.PAYLOAD_TOO_LARGE))
        }
        val cleanBase = baseUrl.trimEnd('/')
        if (!isTransportAllowed(cleanBase)) {
            return@withContext MediaResult.Error(MediaFailure(MediaFailureCode.VALIDATION_ERROR))
        }

        val boundary = "RuoBoundary-${UUID.randomUUID()}"
        val connection = (URL("$cleanBase/v1/audio/transcribe").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = UPLOAD_READ_TIMEOUT_MS
            doOutput = true
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            setRequestProperty("Accept", "application/json")
        }

        try {
            DataOutputStream(connection.outputStream).use { out ->
                if (!languageHint.isNullOrBlank()) {
                    out.writeBytes("--$boundary\r\n")
                    out.writeBytes("Content-Disposition: form-data; name=\"language_hint\"\r\n\r\n")
                    out.write(languageHint.trim().toByteArray(StandardCharsets.UTF_8))
                    out.writeBytes("\r\n")
                }
                out.writeBytes("--$boundary\r\n")
                out.writeBytes(
                    "Content-Disposition: form-data; name=\"file\"; filename=\"${sanitizeFilename(audioFile.name)}\"\r\n",
                )
                out.writeBytes("Content-Type: $mimeType\r\n\r\n")
                audioFile.inputStream().use { input ->
                    input.copyTo(out)
                }
                out.writeBytes("\r\n--$boundary--\r\n")
                out.flush()
            }

            val status = connection.responseCode
            val raw = readStream(if (status in 200..299) connection.inputStream else connection.errorStream)
            if (status in 200..299) {
                val json = JSONObject(raw)
                MediaResult.Success(
                    TranscriptionResponse(
                        transcript = json.optString("transcript", ""),
                        detectedLanguage = json.optString("detected_language", "en"),
                        confidence = json.optDouble("confidence", 0.0).toFloat(),
                    ),
                )
            } else {
                val retryAfter = connection.getHeaderField("Retry-After")?.toLongOrNull()
                MediaResult.Error(mapErrorResponse(status, raw, retryAfter))
            }
        } catch (_: IOException) {
            MediaResult.Error(MediaFailure(MediaFailureCode.NETWORK))
        } catch (_: JSONException) {
            MediaResult.Error(MediaFailure(MediaFailureCode.INTERNAL))
        } finally {
            connection.disconnect()
        }
    }

    suspend fun getAttachmentOriginal(
        baseUrl: String,
        accessToken: String,
        attachmentId: String,
    ): MediaResult<ExportedFile> = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trimEnd('/')
        if (!isTransportAllowed(cleanBase) || !attachmentId.matches(ATTACHMENT_ID_PATTERN)) {
            return@withContext MediaResult.Error(MediaFailure(MediaFailureCode.VALIDATION_ERROR))
        }
        val connection = (URL("$cleanBase/v1/attachments/$attachmentId/original")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = UPLOAD_READ_TIMEOUT_MS
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Accept", "application/octet-stream")
        }
        try {
            val status = connection.responseCode
            if (status in 200..299) {
                val bytes = connection.inputStream.use { it.readBytes() }
                val mime = connection.contentType?.substringBefore(';')?.trim()
                    ?.takeIf(String::isNotBlank)
                    ?: "application/octet-stream"
                val filename = connection.getHeaderField("Content-Disposition")
                    ?.substringAfter("filename=", "")
                    ?.trim()
                    ?.trim('"')
                    ?.takeIf(String::isNotBlank)
                    ?: "attachment-$attachmentId"
                MediaResult.Success(ExportedFile(bytes, filename, mime))
            } else {
                val raw = readStream(connection.errorStream)
                val retryAfter = connection.getHeaderField("Retry-After")?.toLongOrNull()
                MediaResult.Error(mapErrorResponse(status, raw, retryAfter))
            }
        } catch (_: IOException) {
            MediaResult.Error(MediaFailure(MediaFailureCode.NETWORK))
        } finally {
            connection.disconnect()
        }
    }

    suspend fun listConversationAttachments(
        baseUrl: String,
        accessToken: String,
        conversationId: String,
    ): MediaResult<List<ConversationAttachment>> = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trimEnd('/')
        if (!isTransportAllowed(cleanBase)) {
            return@withContext MediaResult.Error(MediaFailure(MediaFailureCode.VALIDATION_ERROR))
        }
        val connection = (URL("$cleanBase/v1/conversations/$conversationId/attachments")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val status = connection.responseCode
            val raw = readStream(if (status in 200..299) connection.inputStream else connection.errorStream)
            if (status in 200..299) {
                val json = org.json.JSONArray(raw)
                MediaResult.Success(
                    buildList(json.length()) {
                        for (index in 0 until json.length()) {
                            val item = json.getJSONObject(index)
                            add(
                                ConversationAttachment(
                                    attachmentId = item.getString("attachment_id"),
                                    clientMsgId = item.getString("client_msg_id"),
                                    filename = item.getString("filename"),
                                    mimeType = item.getString("mime_type"),
                                    originalAvailable = item.optBoolean("original_available"),
                                ),
                            )
                        }
                    },
                )
            } else {
                val retryAfter = connection.getHeaderField("Retry-After")?.toLongOrNull()
                MediaResult.Error(mapErrorResponse(status, raw, retryAfter))
            }
        } catch (_: IOException) {
            MediaResult.Error(MediaFailure(MediaFailureCode.NETWORK))
        } catch (_: JSONException) {
            MediaResult.Error(MediaFailure(MediaFailureCode.INTERNAL))
        } finally {
            connection.disconnect()
        }
    }

    suspend fun exportAttachment(
        baseUrl: String,
        accessToken: String,
        attachmentId: String,
        format: String,
    ): MediaResult<ExportedFile> = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trimEnd('/')
        if (!isTransportAllowed(cleanBase)) {
            return@withContext MediaResult.Error(MediaFailure(MediaFailureCode.VALIDATION_ERROR))
        }
        val normalized = format.trim().lowercase()
        val url = "$cleanBase/v1/attachments/$attachmentId/export?format=$normalized"
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = UPLOAD_READ_TIMEOUT_MS
            setRequestProperty("Authorization", "Bearer $accessToken")
        }
        try {
            val status = connection.responseCode
            if (status in 200..299) {
                val bytes = connection.inputStream.use { it.readBytes() }
                val mime = connection.contentType?.substringBefore(';')?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?: "application/octet-stream"
                val filename = connection.getHeaderField("Content-Disposition")
                    ?.substringAfter("filename=", "")
                    ?.trim()
                    ?.trim('"')
                    ?.takeIf { it.isNotBlank() }
                    ?: "attachment-$attachmentId.${if (normalized == "pdf") "pdf" else "txt"}"
                MediaResult.Success(ExportedFile(bytes = bytes, filename = filename, mimeType = mime))
            } else {
                val raw = readStream(connection.errorStream)
                val retryAfter = connection.getHeaderField("Retry-After")?.toLongOrNull()
                MediaResult.Error(mapErrorResponse(status, raw, retryAfter))
            }
        } catch (_: IOException) {
            MediaResult.Error(MediaFailure(MediaFailureCode.NETWORK))
        } finally {
            connection.disconnect()
        }
    }

    suspend fun prepareImageBytes(context: Context, uri: Uri): PreparedMedia = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val rawName = resolveDisplayName(context, uri) ?: "photo_${System.currentTimeMillis()}.jpg"
        val baseName = rawName.substringBeforeLast('.').ifBlank { "photo_${System.currentTimeMillis()}" }
        val outputFilename = "$baseName.jpg"

        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        val boundsStream = resolver.openInputStream(uri) ?: throw IOException("Unable to open image stream")
        boundsStream.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOptions)
        }

        if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) {
            throw IllegalArgumentException("Invalid image dimensions")
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = calculateSampleSize(boundsOptions.outWidth, boundsOptions.outHeight, MAX_IMAGE_EDGE_PX)
        }
        val decodeStream = resolver.openInputStream(uri) ?: throw IOException("Unable to open image stream")
        val decoded = decodeStream.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: throw IOException("Unable to decode image")

        val (targetWidth, targetHeight) = scaledDimensions(decoded.width, decoded.height, MAX_IMAGE_EDGE_PX)
        val scaled = if (targetWidth != decoded.width || targetHeight != decoded.height) {
            Bitmap.createScaledBitmap(decoded, targetWidth, targetHeight, true).also {
                if (it !== decoded) {
                    decoded.recycle()
                }
            }
        } else {
            decoded
        }

        val out = ByteArrayOutputStream()
        try {
            if (!scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) {
                throw IOException("Failed to compress image")
            }
        } finally {
            scaled.recycle()
        }

        val jpegBytes = out.toByteArray()
        if (jpegBytes.isEmpty() || jpegBytes.size > MAX_UPLOAD_BYTES) {
            throw IllegalArgumentException("Compressed image exceeds upload limit")
        }
        PreparedMedia(
            filename = outputFilename,
            mimeType = "image/jpeg",
            bytes = jpegBytes,
        )
    }

    suspend fun readFileBytes(context: Context, uri: Uri): PreparedMedia = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val filename = resolveDisplayName(context, uri) ?: "document_${System.currentTimeMillis()}"
        val mimeType = resolver.getType(uri)?.takeIf { it.isNotBlank() } ?: inferMimeType(filename)
        val bytes = resolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            val out = ByteArrayOutputStream()
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                total += read
                if (total > MAX_UPLOAD_BYTES) {
                    throw IllegalArgumentException("File exceeds 15 MB limit")
                }
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        } ?: throw IOException("Unable to open file stream")

        if (bytes.isEmpty()) {
            throw IllegalArgumentException("File is empty")
        }
        PreparedMedia(
            filename = filename,
            mimeType = mimeType,
            bytes = bytes,
        )
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val value = cursor.getString(idx)
                    if (!value.isNullOrBlank()) {
                        return sanitizeFilename(value)
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }?.let(::sanitizeFilename)
    }

    private fun <T> postJsonAuthorized(
        urlString: String,
        accessToken: String,
        payload: JSONObject,
        parseSuccess: (JSONObject) -> T,
    ): MediaResult<T> {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            connection.outputStream.use { out ->
                out.write(payload.toString().toByteArray(StandardCharsets.UTF_8))
            }
            val status = connection.responseCode
            val raw = readStream(if (status in 200..299) connection.inputStream else connection.errorStream)
            if (status in 200..299) {
                MediaResult.Success(parseSuccess(JSONObject(raw)))
            } else {
                val retryAfter = connection.getHeaderField("Retry-After")?.toLongOrNull()
                MediaResult.Error(mapErrorResponse(status, raw, retryAfter))
            }
        } catch (_: IOException) {
            MediaResult.Error(MediaFailure(MediaFailureCode.NETWORK))
        } catch (_: JSONException) {
            MediaResult.Error(MediaFailure(MediaFailureCode.INTERNAL))
        } finally {
            connection.disconnect()
        }
    }

    private fun putChunkAuthorized(
        urlString: String,
        accessToken: String,
        chunk: ByteArray,
    ): MediaResult<String> {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = UPLOAD_READ_TIMEOUT_MS
            doOutput = true
            setFixedLengthStreamingMode(chunk.size)
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Content-Type", "application/octet-stream")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            connection.outputStream.use { out ->
                out.write(chunk)
            }
            val status = connection.responseCode
            val raw = readStream(if (status in 200..299) connection.inputStream else connection.errorStream)
            if (status in 200..299) {
                val json = JSONObject(raw)
                MediaResult.Success(json.optString("status", "uploading"))
            } else {
                val retryAfter = connection.getHeaderField("Retry-After")?.toLongOrNull()
                MediaResult.Error(mapErrorResponse(status, raw, retryAfter))
            }
        } catch (_: IOException) {
            MediaResult.Error(MediaFailure(MediaFailureCode.NETWORK))
        } catch (_: JSONException) {
            MediaResult.Error(MediaFailure(MediaFailureCode.INTERNAL))
        } finally {
            connection.disconnect()
        }
    }

    private fun readStream(stream: java.io.InputStream?): String {
        if (stream == null) return ""
        return stream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
    }

    companion object {
        const val MAX_UPLOAD_BYTES = 15 * 1024 * 1024
        const val CHUNK_SIZE_BYTES = 2 * 1024 * 1024
        const val MAX_IMAGE_EDGE_PX = 2048
        private const val JPEG_QUALITY = 85
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 30_000
        private const val UPLOAD_READ_TIMEOUT_MS = 60_000
        private const val POLL_MAX_ATTEMPTS = 60
        private const val POLL_INTERVAL_MS = 500L
        private const val STATUS_READY = "ready"
        private const val STATUS_FAILED = "failed"
        private val ATTACHMENT_ID_PATTERN = Regex("[A-Za-z0-9_-]+")

        internal fun buildInitPayload(filename: String, mimeType: String, sizeBytes: Int): JSONObject =
            JSONObject()
                .put("filename", sanitizeFilename(filename))
                .put("mime_type", mimeType)
                .put("size_bytes", sizeBytes)

        internal fun calculateSampleSize(width: Int, height: Int, maxEdge: Int): Int {
            var sampleSize = 1
            var longest = max(width, height)
            while (longest / 2 >= maxEdge) {
                longest /= 2
                sampleSize *= 2
            }
            return sampleSize
        }

        internal fun scaledDimensions(width: Int, height: Int, maxEdge: Int): Pair<Int, Int> {
            val longest = max(width, height)
            if (longest <= maxEdge || longest <= 0) {
                return width to height
            }
            val ratio = maxEdge.toDouble() / longest.toDouble()
            return max(1, (width * ratio).roundToInt()) to max(1, (height * ratio).roundToInt())
        }

        internal fun sanitizeFilename(name: String): String =
            name.replace(Regex("[^A-Za-z0-9._ -]"), "_").take(120).ifBlank { "attachment" }

        internal fun inferMimeType(filename: String): String =
            when (filename.substringAfterLast('.', "").lowercase()) {
                "pdf" -> "application/pdf"
                "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                "txt" -> "text/plain"
                "csv" -> "text/csv"
                "png" -> "image/png"
                "jpg", "jpeg" -> "image/jpeg"
                "webp" -> "image/webp"
                else -> "application/octet-stream"
            }

        internal fun mapErrorResponse(status: Int, rawBody: String, retryAfterSec: Long?): MediaFailure {
            val code = try {
                val obj = JSONObject(rawBody)
                obj.optString("code").takeIf(String::isNotBlank)
                    ?: obj.optJSONObject("error")?.optString("code")
                    ?: obj.optString("detail")
            } catch (_: JSONException) {
                ""
            }
            return when {
                code == "ATTACHMENT_STORAGE_QUOTA_EXCEEDED" -> MediaFailure(MediaFailureCode.STORAGE_QUOTA_EXCEEDED)
                status == 401 || code == "UNAUTHENTICATED" -> MediaFailure(MediaFailureCode.UNAUTHENTICATED)
                status == 413 -> MediaFailure(MediaFailureCode.PAYLOAD_TOO_LARGE)
                status == 429 || code == "RATE_LIMITED" -> MediaFailure(MediaFailureCode.RATE_LIMITED, retryAfterSec)
                status in 400..499 -> MediaFailure(MediaFailureCode.VALIDATION_ERROR)
                else -> MediaFailure(MediaFailureCode.INTERNAL)
            }
        }

        internal fun isTransportAllowed(baseUrl: String): Boolean {
            val uri = try {
                URI(baseUrl)
            } catch (_: Exception) {
                return false
            }
            return when (uri.scheme?.lowercase()) {
                "https" -> !uri.host.isNullOrBlank()
                "http" -> BuildConfig.DEBUG && (uri.host == "localhost" || uri.host == "127.0.0.1" || uri.host == "10.0.2.2")
                else -> false
            }
        }
    }
}
