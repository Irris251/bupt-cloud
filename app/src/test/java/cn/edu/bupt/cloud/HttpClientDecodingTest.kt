package cn.edu.bupt.cloud

import cn.edu.bupt.cloud.core.HttpClient
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.DeflaterOutputStream
import java.util.zip.GZIPOutputStream

class HttpClientDecodingTest {

    @Test
    fun httpDecodeResponseBytes_handlesGzipHeaderMagicDeflateAndPlain() {
        val sample = "{\"code_\":\"0\",\"result_\":true,\"message_\":\"登录成功\"}"
        val rawUtf8 = sample.toByteArray(Charsets.UTF_8)

        val gzOut = ByteArrayOutputStream()
        GZIPOutputStream(gzOut).use { it.write(rawUtf8) }
        val gzBytes = gzOut.toByteArray()

        // GZIP with Content-Encoding header
        assertEquals(
            sample,
            HttpClient.decodeResponseBytes(
                gzBytes,
                mapOf("Content-Encoding" to listOf("gzip"), "Content-Type" to listOf("application/json;charset=UTF-8"))
            )
        )
        // GZIP without Content-Encoding header (magic-byte 0x1F 0x8B fallback)
        assertEquals(sample, HttpClient.decodeResponseBytes(gzBytes, emptyMap()))

        // Deflate with Content-Encoding header
        val defOut = ByteArrayOutputStream()
        DeflaterOutputStream(defOut).use { it.write(rawUtf8) }
        assertEquals(
            sample,
            HttpClient.decodeResponseBytes(
                defOut.toByteArray(),
                mapOf("Content-Encoding" to listOf("deflate"))
            )
        )

        // Plain UTF-8 JSON
        assertEquals(sample, HttpClient.decodeResponseBytes(rawUtf8, emptyMap()))
    }
}
