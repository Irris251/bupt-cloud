package cn.edu.bupt.cloud

import cn.edu.bupt.cloud.core.HttpClient
import cn.edu.bupt.cloud.domain.WanxiaoSession
import cn.edu.bupt.cloud.network.WanxiaoClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.DeflaterOutputStream
import java.util.zip.GZIPOutputStream

class WanxiaoCryptoAndCurlTest {

    @Test
    fun des3AndRsa1024_roundTripMatchesWanxiaoV4() {
        val key24 = "1234567890abcdef12345678"
        val ct = WanxiaoClient.des3Encrypt("hello-bupt-门禁", key24)
        val pt = WanxiaoClient.des3Decrypt(ct, key24)
        assertEquals("hello-bupt-门禁", pt)

        val kp = WanxiaoClient.generateRsa1024KeyPair()
        val rsaCt = WanxiaoClient.rsaEncryptForTest("{\"session\":\"tok123\",\"key\":\"$key24\"}", kp.public)
        val rsaPt = WanxiaoClient.rsaDecrypt(rsaCt, kp.private)
        assertTrue(rsaPt.contains("tok123"))
    }

    @Test
    fun parseCurlCommand_parameterizesTokenAndDeviceId() {
        val curl = """
            curl -X POST 'https://door.example.edu.cn/api/v4/open' \
              -H 'Content-Type: application/json' \
              -H 'Authorization: Bearer my_secret_token_999' \
              -d '{"token":"my_secret_token_999","deviceId":"dev_abcdef_01","doorId":"dorm_101"}'
        """.trimIndent()
        val door = WanxiaoClient.parseCurlCommand(
            curlText = curl,
            doorName = "宿舍门",
            location = "沙河雁北园",
            currentToken = "my_secret_token_999",
            currentDeviceId = "dev_abcdef_01"
        )
        assertEquals("POST", door.method)
        assertEquals("https://door.example.edu.cn/api/v4/open", door.url)
        assertTrue(door.headersJson.contains("{{token}}"))
        assertTrue(door.bodyTemplate.contains("{{token}}"))
        assertTrue(door.bodyTemplate.contains("{{deviceId}}"))

        val substituted = WanxiaoClient.applyVars(
            door.bodyTemplate,
            WanxiaoSession(token = "fresh_tok", deviceId = "fresh_dev")
        )
        assertTrue(substituted.contains("fresh_tok"))
        assertTrue(substituted.contains("fresh_dev"))
    }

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

    @Test
    fun parseWanxiaoJson_supportsPlainAndDes3EncryptedJson() {
        val key24 = "1234567890abcdef12345678"
        val jsonStr = "{\"code_\":\"0\",\"result_\":true,\"message_\":\"登录成功\"}"

        val plainObj = WanxiaoClient.parseWanxiaoJson(jsonStr, key24)
        assertTrue(plainObj.optBoolean("result_"))
        assertEquals("登录成功", plainObj.optString("message_"))

        val encrypted = WanxiaoClient.des3Encrypt(jsonStr, key24)
        val decObj = WanxiaoClient.parseWanxiaoJson(encrypted, key24)
        assertTrue(decObj.optBoolean("result_"))
        assertEquals("登录成功", decObj.optString("message_"))
    }
}
