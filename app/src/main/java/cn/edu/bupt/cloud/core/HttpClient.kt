package cn.edu.bupt.cloud.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.Charset
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

data class HttpResponse(
    val code: Int,
    val body: String,
    val headers: Map<String, List<String>>,
    val finalUrl: String,
    val location: String
)

data class HttpBytesResponse(
    val code: Int,
    val bytes: ByteArray,
    val contentType: String,
    val headers: Map<String, List<String>>
)

class HostCookieJar {
    private val cookies = LinkedHashMap<String, String>()

    fun absorb(host: String, headers: Map<String, List<String>>) {
        val h = host.lowercase()
        headers.forEach { (k, values) ->
            val key: String? = k
            if (key != null && key.equals("Set-Cookie", ignoreCase = true)) {
                // Process deletions first and valid values second so header ordering cannot clobber fresh cookies
                val parsed = values.mapNotNull { line ->
                    val kv = line.substringBefore(';').trim()
                    val idx = kv.indexOf('=')
                    if (idx <= 0) return@mapNotNull null
                    val name = kv.substring(0, idx).trim()
                    val value = kv.substring(idx + 1).trim()
                    if (name.isEmpty()) return@mapNotNull null
                    val lower = line.lowercase()
                    val isDeletion = value.isEmpty() ||
                        value.equals("deleted", ignoreCase = true) ||
                        lower.contains("max-age=0") ||
                        lower.contains("1970")
                    Triple(name, value, isDeletion)
                }
                parsed.filter { it.third }.forEach { (name, _, _) ->
                    cookies.remove("$h|$name")
                }
                parsed.filter { !it.third }.forEach { (name, value, _) ->
                    cookies["$h|$name"] = value
                }
            }
        }
    }

    fun headerFor(url: String): String {
        val h = try {
            URL(url).host.lowercase()
        } catch (_: Throwable) {
            ""
        }
        if (h.isEmpty()) return ""
        val prefix = "$h|"
        return cookies.entries
            .filter { it.key.startsWith(prefix) }
            .joinToString("; ") { "${it.key.substring(prefix.length)}=${it.value}" }
    }

    fun cookiesForHost(host: String): List<Pair<String, String>> {
        val h = host.lowercase()
        if (h.isEmpty()) return emptyList()
        val prefix = "$h|"
        return cookies.entries
            .filter { it.key.startsWith(prefix) }
            .map { it.key.substring(prefix.length) to it.value }
    }
}

object HttpClient {

    const val DEFAULT_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    fun formEncode(params: Map<String, String>): String =
        params.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }

    fun headerValue(headers: Map<String, List<String>>, name: String): String? {
        for ((k, v) in headers) {
            val key: String? = k
            if (key != null && key.equals(name, ignoreCase = true)) return v.firstOrNull()
        }
        return null
    }

    fun request(
        url: String,
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
        followRedirects: Boolean = true,
        stopOnTicket: Boolean = false,
        cookieJar: HostCookieJar? = null,
        maxHops: Int = 8,
        connectTimeoutMs: Int = 15000,
        readTimeoutMs: Int = 25000
    ): HttpResponse {
        var cur = url
        var curMethod = method
        var curBody = body
        val jar = cookieJar ?: HostCookieJar()
        var lastCode = 0
        var lastBody = ""
        var lastHeaders: Map<String, List<String>> = emptyMap()
        var lastLoc = ""

        for (hop in 0 until maxHops) {
            val parsedUrl = URL(cur)
            val host = parsedUrl.host ?: ""
            val conn = (parsedUrl.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                requestMethod = curMethod
                setRequestProperty("User-Agent", DEFAULT_UA)
                setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9")
                headers.forEach { (k, v) ->
                    if (curMethod == "GET" && (k.equals("Content-Type", true) || k.equals("Content-Length", true))) {
                        return@forEach
                    }
                    setRequestProperty(k, v)
                }
                val jarCookie = jar.headerFor(cur)
                if (jarCookie.isNotEmpty()) {
                    val existing = headers.entries.firstOrNull { it.key.equals("Cookie", true) }?.value
                    setRequestProperty("Cookie", if (existing.isNullOrEmpty()) jarCookie else "$existing; $jarCookie")
                }
                if (curBody != null && curMethod != "GET") {
                    doOutput = true
                    outputStream.use { it.write(curBody!!.toByteArray(Charsets.UTF_8)) }
                }
            }

            lastCode = conn.responseCode
            lastHeaders = conn.headerFields ?: emptyMap()
            jar.absorb(host, lastHeaders)

            val rawLoc = headerValue(lastHeaders, "Location").orEmpty()
            lastLoc = if (rawLoc.isNotEmpty()) {
                try {
                    URL(parsedUrl, rawLoc).toString()
                } catch (_: Throwable) {
                    rawLoc
                }
            } else ""

            val stream = if (lastCode in 200..399) conn.inputStream else conn.errorStream
            lastBody = if (stream != null) {
                val buf = ByteArrayOutputStream()
                stream.use { it.copyTo(buf) }
                decodeResponseBytes(buf.toByteArray(), lastHeaders)
            } else ""
            conn.disconnect()

            if (lastCode in listOf(301, 302, 303, 307, 308) && lastLoc.isNotEmpty()) {
                if (stopOnTicket && Regex("""ticket=([^&#\s]+)""", RegexOption.IGNORE_CASE).containsMatchIn(lastLoc)) {
                    break
                }
                if (followRedirects) {
                    if (lastCode == 303 || ((lastCode == 301 || lastCode == 302) && curMethod == "POST")) {
                        curMethod = "GET"
                        curBody = null
                    }
                    cur = lastLoc
                    continue
                }
            }
            break
        }
        return HttpResponse(lastCode, lastBody, lastHeaders, cur, lastLoc)
    }

    fun getBytes(
        url: String,
        headers: Map<String, String> = emptyMap(),
        cookieJar: HostCookieJar? = null
    ): HttpBytesResponse {
        val parsed = URL(url)
        val conn = (parsed.openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15000
            readTimeout = 25000
            requestMethod = "GET"
            setRequestProperty("User-Agent", DEFAULT_UA)
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
            val jarCookie = cookieJar?.headerFor(url).orEmpty()
            if (jarCookie.isNotEmpty()) {
                val existing = headers.entries.firstOrNull { it.key.equals("Cookie", true) }?.value
                setRequestProperty("Cookie", if (existing.isNullOrEmpty()) jarCookie else "$existing; $jarCookie")
            }
        }
        val code = conn.responseCode
        val respHeaders = conn.headerFields ?: emptyMap()
        cookieJar?.absorb(parsed.host ?: "", respHeaders)
        val ct = headerValue(respHeaders, "Content-Type").orEmpty()
        val stream = if (code in 200..399) conn.inputStream else conn.errorStream
        val bytes = if (stream != null) {
            val out = ByteArrayOutputStream()
            stream.use { it.copyTo(out) }
            out.toByteArray()
        } else ByteArray(0)
        conn.disconnect()
        return HttpBytesResponse(code, bytes, ct, respHeaders)
    }

    fun postMultipart(
        url: String,
        headers: Map<String, String>,
        fields: Map<String, String>,
        fileFieldName: String,
        fileName: String,
        mimeType: String,
        openFileStream: () -> InputStream
    ): HttpResponse {
        val boundary = "----BuptCloud${UUID.randomUUID().toString().replace("-", "")}"
        val parsed = URL(url)
        val conn = (parsed.openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 20000
            readTimeout = 90000
            requestMethod = "POST"
            doOutput = true
            setChunkedStreamingMode(16 * 1024)
            setRequestProperty("User-Agent", DEFAULT_UA)
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            headers.forEach { (k, v) ->
                if (!k.equals("Content-Type", true)) setRequestProperty(k, v)
            }
        }

        conn.outputStream.use { out ->
            fields.forEach { (k, v) ->
                writeAscii(out, "--$boundary\r\n")
                writeAscii(out, "Content-Disposition: form-data; name=\"$k\"\r\n\r\n")
                out.write(v.toByteArray(Charsets.UTF_8))
                writeAscii(out, "\r\n")
            }
            val safeFileName = fileName.replace("\"", "_")
            writeAscii(out, "--$boundary\r\n")
            writeAscii(
                out,
                "Content-Disposition: form-data; name=\"$fileFieldName\"; filename=\"$safeFileName\"\r\n"
            )
            writeAscii(out, "Content-Type: $mimeType\r\n\r\n")
            openFileStream().use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    out.write(buf, 0, read)
                }
            }
            writeAscii(out, "\r\n--$boundary--\r\n")
            out.flush()
        }

        val code = conn.responseCode
        val respHeaders = conn.headerFields ?: emptyMap()
        val stream = if (code in 200..399) conn.inputStream else conn.errorStream
        val body = if (stream != null) {
            val buf = ByteArrayOutputStream()
            stream.use { it.copyTo(buf) }
            decodeResponseBytes(buf.toByteArray(), respHeaders)
        } else ""
        conn.disconnect()
        return HttpResponse(code, body, respHeaders, url, "")
    }

    internal fun decodeResponseBytes(raw: ByteArray, headers: Map<String, List<String>>): String {
        if (raw.isEmpty()) return ""
        val encoding = headerValue(headers, "Content-Encoding").orEmpty().lowercase()
        val isGzipMagic = raw.size >= 2 && raw[0] == 0x1F.toByte() && raw[1] == 0x8B.toByte()

        val bytes = when {
            encoding.contains("gzip") || isGzipMagic -> try {
                GZIPInputStream(ByteArrayInputStream(raw)).use { it.readBytes() }
            } catch (_: Throwable) {
                raw
            }
            encoding.contains("deflate") -> try {
                InflaterInputStream(ByteArrayInputStream(raw)).use { it.readBytes() }
            } catch (_: Throwable) {
                try {
                    val inf = Inflater(true)
                    try {
                        InflaterInputStream(ByteArrayInputStream(raw), inf).use { it.readBytes() }
                    } finally {
                        inf.end()
                    }
                } catch (_: Throwable) {
                    raw
                }
            }
            else -> raw
        }

        val ct = headerValue(headers, "Content-Type").orEmpty()
        val csName = Regex("""charset=([^;\s"]+)""", RegexOption.IGNORE_CASE)
            .find(ct)?.groupValues?.getOrNull(1)?.trim()
        val charset = if (!csName.isNullOrBlank()) {
            try {
                Charset.forName(csName)
            } catch (_: Throwable) {
                Charsets.UTF_8
            }
        } else Charsets.UTF_8

        return String(bytes, charset)
    }

    private fun writeAscii(out: OutputStream, text: String) {
        out.write(text.toByteArray(Charsets.UTF_8))
    }
}
