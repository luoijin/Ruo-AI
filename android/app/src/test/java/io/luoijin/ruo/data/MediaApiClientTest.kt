package io.luoijin.ruo.data

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets

class MediaApiClientTest {

    @Test
    fun `scaledDimensions keeps smaller images unchanged and caps long edge at 2048`() {
        assertEquals(1200 to 900, MediaApiClient.scaledDimensions(1200, 900, 2048))
        assertEquals(2048 to 1536, MediaApiClient.scaledDimensions(4096, 3072, 2048))
        assertEquals(410 to 2048, MediaApiClient.scaledDimensions(1000, 5000, 2048))
    }

    @Test
    fun `calculateSampleSize picks power of two downsampling`() {
        assertEquals(1, MediaApiClient.calculateSampleSize(1920, 1080, 2048))
        assertEquals(2, MediaApiClient.calculateSampleSize(4096, 3072, 2048))
        assertEquals(4, MediaApiClient.calculateSampleSize(8192, 6144, 2048))
    }

    @Test
    fun `inferMimeType and sanitizeFilename handle supported formats safely`() {
        assertEquals("application/pdf", MediaApiClient.inferMimeType("notes.PDF"))
        assertEquals(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            MediaApiClient.inferMimeType("essay.docx"),
        )
        assertEquals("image/jpeg", MediaApiClient.inferMimeType("photo.jpeg"))
        assertEquals(".._.._secret.pdf", MediaApiClient.sanitizeFilename("../../secret.pdf"))
    }

    @Test
    fun `mapErrorResponse maps status codes to MediaFailureCode`() {
        assertEquals(MediaFailureCode.UNAUTHENTICATED, MediaApiClient.mapErrorResponse(401, "{}", null).code)
        assertEquals(MediaFailureCode.PAYLOAD_TOO_LARGE, MediaApiClient.mapErrorResponse(413, "{}", null).code)
        assertEquals(
            MediaFailureCode.STORAGE_QUOTA_EXCEEDED,
            MediaApiClient.mapErrorResponse(
                413,
                """{"code":"ATTACHMENT_STORAGE_QUOTA_EXCEEDED"}""",
                null,
            ).code,
        )
        val rateLimited = MediaApiClient.mapErrorResponse(429, "{}", 12L)
        assertEquals(MediaFailureCode.RATE_LIMITED, rateLimited.code)
        assertEquals(12L, rateLimited.retryAfterSec)
        assertEquals(MediaFailureCode.VALIDATION_ERROR, MediaApiClient.mapErrorResponse(422, "{}", null).code)
        assertEquals(MediaFailureCode.INTERNAL, MediaApiClient.mapErrorResponse(503, "{}", null).code)
    }

    @Test
    fun `uploadAttachment chunks payloads larger than 2MB and sets bearer auth`() = runBlocking {
        val seenChunks = mutableListOf<Pair<String, Int>>()
        var createdAttachmentId: String? = null
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/attachments/init") { exchange ->
            assertEquals("POST", exchange.requestMethod)
            assertEquals("Bearer test-token", exchange.requestHeaders.getFirst("Authorization"))
            val body = exchange.requestBody.readBytes().toString(StandardCharsets.UTF_8)
            assertTrue(body.contains("\"filename\":\"big.pdf\""))
            val resp = """{"id":"att-123","status":"uploading","category":null}""".toByteArray(StandardCharsets.UTF_8)
            exchange.sendResponseHeaders(201, resp.size.toLong())
            exchange.responseBody.use { it.write(resp) }
        }
        server.createContext("/v1/attachments/att-123/chunk") { exchange ->
            assertEquals("att-123", createdAttachmentId)
            assertEquals("PUT", exchange.requestMethod)
            assertEquals("Bearer test-token", exchange.requestHeaders.getFirst("Authorization"))
            val chunkBytes = exchange.requestBody.readBytes()
            seenChunks.add((exchange.requestURI.query ?: "") to chunkBytes.size)
            val status = if (seenChunks.size == 2) "ready" else "uploading"
            val resp = """{"attachment_id":"att-123","chunk_index":${seenChunks.size - 1},"status":"$status"}"""
                .toByteArray(StandardCharsets.UTF_8)
            exchange.sendResponseHeaders(200, resp.size.toLong())
            exchange.responseBody.use { it.write(resp) }
        }
        server.start()
        try {
            val client = MediaApiClient()
            val payloadSize = MediaApiClient.CHUNK_SIZE_BYTES + 512
            val data = ByteArray(payloadSize) { (it % 127).toByte() }
            val result = client.uploadAttachment(
                baseUrl = "http://127.0.0.1:${server.address.port}",
                accessToken = "test-token",
                filename = "big.pdf",
                mimeType = "application/pdf",
                bytes = data,
                onAttachmentCreated = { createdAttachmentId = it },
            )
            assertTrue(result is MediaResult.Success)
            val uploaded = (result as MediaResult.Success).value
            assertEquals("att-123", uploaded.id)
            assertEquals("ready", uploaded.status)
            assertEquals(
                listOf(
                    "chunk_index=0" to MediaApiClient.CHUNK_SIZE_BYTES,
                    "chunk_index=1" to 512,
                ),
                seenChunks,
            )
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `uploadAttachment polls until background processing reports ready`() = runBlocking {
        var getCalls = 0
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/attachments/init") { exchange ->
            val resp = """{"id":"att-poll","status":"uploading"}""".toByteArray(StandardCharsets.UTF_8)
            exchange.sendResponseHeaders(201, resp.size.toLong())
            exchange.responseBody.use { it.write(resp) }
        }
        server.createContext("/v1/attachments/att-poll/chunk") { exchange ->
            exchange.requestBody.readBytes()
            val resp = """{"attachment_id":"att-poll","chunk_index":0,"status":"queued"}"""
                .toByteArray(StandardCharsets.UTF_8)
            exchange.sendResponseHeaders(200, resp.size.toLong())
            exchange.responseBody.use { it.write(resp) }
        }
        server.createContext("/v1/attachments/att-poll") { exchange ->
            assertEquals("GET", exchange.requestMethod)
            assertEquals("Bearer test-token", exchange.requestHeaders.getFirst("Authorization"))
            getCalls += 1
            val status = if (getCalls >= 2) "ready" else "indexing"
            val resp = """{"id":"att-poll","status":"$status"}""".toByteArray(StandardCharsets.UTF_8)
            exchange.sendResponseHeaders(200, resp.size.toLong())
            exchange.responseBody.use { it.write(resp) }
        }
        server.start()
        try {
            val result = MediaApiClient().uploadAttachment(
                baseUrl = "http://127.0.0.1:${server.address.port}",
                accessToken = "test-token",
                filename = "notes.txt",
                mimeType = "text/plain",
                bytes = "hello".toByteArray(StandardCharsets.UTF_8),
            )
            assertTrue(result is MediaResult.Success)
            assertEquals("ready", (result as MediaResult.Success).value.status)
            assertTrue(getCalls >= 2)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `deleteAttachment sends authenticated delete request`() = runBlocking {
        var deleted = false
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/attachments/att-123") { exchange ->
            assertEquals("DELETE", exchange.requestMethod)
            assertEquals("Bearer delete-token", exchange.requestHeaders.getFirst("Authorization"))
            deleted = true
            val response = """{"status":"ok"}""".toByteArray(StandardCharsets.UTF_8)
            exchange.sendResponseHeaders(200, response.size.toLong())
            exchange.responseBody.use { it.write(response) }
        }
        server.start()
        try {
            val result = MediaApiClient().deleteAttachment(
                baseUrl = "http://127.0.0.1:${server.address.port}",
                accessToken = "delete-token",
                attachmentId = "att-123",
            )
            assertTrue(result is MediaResult.Success)
            assertTrue(deleted)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `deleteAttachment treats an already missing attachment as deleted`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/attachments/att-123") { exchange ->
            assertEquals("DELETE", exchange.requestMethod)
            exchange.sendResponseHeaders(404, -1)
            exchange.close()
        }
        server.start()
        try {
            val result = MediaApiClient().deleteAttachment(
                baseUrl = "http://127.0.0.1:${server.address.port}",
                accessToken = "delete-token",
                attachmentId = "att-123",
            )
            assertTrue(result is MediaResult.Success)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `original download and conversation attachment list use authenticated account endpoints`() = runBlocking {
        val originalBytes = byteArrayOf(1, 2, 3, 4)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/attachments/att-123/original") { exchange ->
            assertEquals("GET", exchange.requestMethod)
            assertEquals("Bearer account-token", exchange.requestHeaders.getFirst("Authorization"))
            exchange.responseHeaders.add("Content-Type", "image/jpeg")
            exchange.responseHeaders.add("Content-Disposition", """attachment; filename="photo.jpg"""")
            exchange.sendResponseHeaders(200, originalBytes.size.toLong())
            exchange.responseBody.use { it.write(originalBytes) }
        }
        server.createContext("/v1/conversations/conv-123/attachments") { exchange ->
            assertEquals("GET", exchange.requestMethod)
            assertEquals("Bearer account-token", exchange.requestHeaders.getFirst("Authorization"))
            val response = """[{"attachment_id":"att-123","client_msg_id":"msg-1","filename":"photo.jpg","mime_type":"image/jpeg","size_bytes":4,"original_available":true}]"""
                .toByteArray(StandardCharsets.UTF_8)
            exchange.sendResponseHeaders(200, response.size.toLong())
            exchange.responseBody.use { it.write(response) }
        }
        server.start()
        try {
            val client = MediaApiClient()
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val original = client.getAttachmentOriginal(baseUrl, "account-token", "att-123")
            assertTrue(original is MediaResult.Success)
            val file = (original as MediaResult.Success).value
            assertEquals("photo.jpg", file.filename)
            assertEquals("image/jpeg", file.mimeType)
            assertTrue(originalBytes.contentEquals(file.bytes))

            val linked = client.listConversationAttachments(baseUrl, "account-token", "conv-123")
            assertTrue(linked is MediaResult.Success)
            val attachment = (linked as MediaResult.Success).value.single()
            assertEquals("att-123", attachment.attachmentId)
            assertEquals("msg-1", attachment.clientMsgId)
            assertTrue(attachment.originalAvailable)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `uploadAttachment deletes partial upload when a chunk fails`() = runBlocking {
        var deleted = false
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/attachments/init") { exchange ->
            val response = """{"id":"att-123","status":"uploading"}""".toByteArray(StandardCharsets.UTF_8)
            exchange.sendResponseHeaders(201, response.size.toLong())
            exchange.responseBody.use { it.write(response) }
        }
        server.createContext("/v1/attachments/att-123/chunk") { exchange ->
            exchange.sendResponseHeaders(500, -1)
            exchange.close()
        }
        server.createContext("/v1/attachments/att-123") { exchange ->
            assertEquals("DELETE", exchange.requestMethod)
            deleted = true
            val response = """{"status":"ok"}""".toByteArray(StandardCharsets.UTF_8)
            exchange.sendResponseHeaders(200, response.size.toLong())
            exchange.responseBody.use { it.write(response) }
        }
        server.start()
        try {
            val result = MediaApiClient().uploadAttachment(
                baseUrl = "http://127.0.0.1:${server.address.port}",
                accessToken = "test-token",
                filename = "notes.txt",
                mimeType = "text/plain",
                bytes = byteArrayOf(1, 2, 3),
            )
            assertTrue(result is MediaResult.Error)
            assertTrue(deleted)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `uploadAttachment returns orphan id when cleanup is unauthorized`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/attachments/init") { exchange ->
            val response = """{"id":"att-123","status":"uploading"}""".toByteArray(StandardCharsets.UTF_8)
            exchange.sendResponseHeaders(201, response.size.toLong())
            exchange.responseBody.use { it.write(response) }
        }
        server.createContext("/v1/attachments/att-123/chunk") { exchange ->
            exchange.sendResponseHeaders(401, -1)
            exchange.close()
        }
        server.createContext("/v1/attachments/att-123") { exchange ->
            assertEquals("DELETE", exchange.requestMethod)
            exchange.sendResponseHeaders(401, -1)
            exchange.close()
        }
        server.start()
        try {
            val result = MediaApiClient().uploadAttachment(
                baseUrl = "http://127.0.0.1:${server.address.port}",
                accessToken = "expired-token",
                filename = "notes.txt",
                mimeType = "text/plain",
                bytes = byteArrayOf(1, 2, 3),
            )
            assertTrue(result is MediaResult.Error)
            val failure = (result as MediaResult.Error).failure
            assertEquals(MediaFailureCode.UNAUTHENTICATED, failure.code)
            assertEquals("att-123", failure.attachmentIdToDelete)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `transcribeAudio sends multipart file and parses transcript response`() = runBlocking {
        var capturedBody = ""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/audio/transcribe") { exchange ->
            assertEquals("POST", exchange.requestMethod)
            assertEquals("Bearer mic-token", exchange.requestHeaders.getFirst("Authorization"))
            capturedBody = exchange.requestBody.readBytes().toString(StandardCharsets.UTF_8)
            val resp = """{"transcript":"Ano ang photosynthesis?","detected_language":"fil","confidence":0.95}"""
                .toByteArray(StandardCharsets.UTF_8)
            exchange.sendResponseHeaders(200, resp.size.toLong())
            exchange.responseBody.use { it.write(resp) }
        }
        server.start()
        val tempAudio = File.createTempFile("voice-test", ".m4a").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4, 5))
        }
        try {
            val client = MediaApiClient()
            val result = client.transcribeAudio(
                baseUrl = "http://127.0.0.1:${server.address.port}",
                accessToken = "mic-token",
                audioFile = tempAudio,
                mimeType = "audio/mp4",
                languageHint = "fil",
            )
            assertTrue(result is MediaResult.Success)
            val parsed = (result as MediaResult.Success).value
            assertEquals("Ano ang photosynthesis?", parsed.transcript)
            assertEquals("fil", parsed.detectedLanguage)
            assertTrue(capturedBody.contains("name=\"file\""))
            assertTrue(capturedBody.contains("name=\"language_hint\""))
        } finally {
            tempAudio.delete()
            server.stop(0)
        }
    }
}
