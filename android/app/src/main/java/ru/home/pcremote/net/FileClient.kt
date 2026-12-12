package ru.home.pcremote.net

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager

/** HTTP-клиент для передачи файлов (TLS с проверкой отпечатка + токен). */
class FileClient(host: String, port: Int, fingerprint: String?, private val token: String) {
    private val baseUrl = "https://$host:$port"
    private val client: OkHttpClient

    init {
        val trust = PinnedTrustManager(fingerprint)
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(trust), SecureRandom())
        }
        client = OkHttpClient.Builder()
            .sslSocketFactory(sslContext.socketFactory, trust)
            .hostnameVerifier { _, _ -> true }
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun request(
        method: String,
        path: String,
        headers: Map<String, String> = emptyMap(),
        body: RequestBody? = null,
    ): Request {
        val builder = Request.Builder()
            .url("$baseUrl/files/$path")
            .header("Authorization", "Bearer $token")
        headers.forEach { (key, value) -> builder.header(key, value) }
        builder.method(method, body)
        return builder.build()
    }

    /** Сколько байт файла уже есть на ПК и существует ли он целиком. */
    fun uploadOffset(path: String): Pair<Long, Boolean> {
        client.newCall(request("HEAD", "upload?path=" + encode(path))).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Сервер ответил ${response.code}")
            val offset = response.header("X-Offset")?.toLongOrNull() ?: 0L
            val exists = response.header("X-Exists") == "1"
            return offset to exists
        }
    }

    fun uploadStream(
        path: String,
        offset: Long,
        input: InputStream,
        totalSize: Long,
        onProgress: (Long) -> Unit,
    ): Boolean {
        val body = object : RequestBody() {
            override fun contentType() = "application/octet-stream".toMediaType()
            override fun contentLength() = totalSize - offset
            override fun writeTo(sink: BufferedSink) {
                val buffer = ByteArray(64 * 1024)
                var written = offset
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    sink.write(buffer, 0, read)
                    written += read
                    onProgress(written)
                }
            }
        }
        val url = "upload?path=" + encode(path) + "&offset=" + offset
        client.newCall(
            request("PUT", url, mapOf("X-File-Size" to totalSize.toString()), body),
        ).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException("Загрузка не удалась: ${response.code} $text")
            return text.contains("\"done\":true")
        }
    }

    fun download(
        path: String,
        offset: Long,
        output: OutputStream,
        onProgress: (Long, Long) -> Unit,
    ): Long {
        val headers = if (offset > 0) mapOf("Range" to "bytes=$offset-") else emptyMap()
        client.newCall(request("GET", "download?path=" + encode(path), headers)).execute().use { response ->
            if (response.code != 200 && response.code != 206) {
                throw IOException("Скачивание не удалось: ${response.code}")
            }
            val body = response.body ?: throw IOException("Пустой ответ сервера")
            val total = if (body.contentLength() > 0) offset + body.contentLength() else 0L
            var written = offset
            body.byteStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    written += read
                    onProgress(written, total)
                }
            }
            return written
        }
    }
}
