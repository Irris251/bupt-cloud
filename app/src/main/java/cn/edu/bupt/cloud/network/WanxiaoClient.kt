package cn.edu.bupt.cloud.network

import cn.edu.bupt.cloud.core.HttpClient
import cn.edu.bupt.cloud.domain.WanxiaoDoor
import cn.edu.bupt.cloud.domain.WanxiaoSession
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.DESedeKeySpec
import javax.crypto.spec.IvParameterSpec

/**
 * Wanmei Campus v4 (`app.17wanxiao.com/campus/cam_iface46/...`) protocol client
 * + Keychain remote door execution engine (supports v4 token/deviceId template substitution & cURL import).
 */
object WanxiaoClient {

    private const val APP_BASE = "https://app.17wanxiao.com/campus"
    private const val XYK_URL = "https://server.59wanmei.com/YKT_Interface/xyk"
    private const val WANXIAO_VERSION = 10558101
    private const val WANXIAO_UA =
        "Dalvik/2.1.0 (Linux; U; Android 11; Pixel 5 Build/RQ3A.210805.001)"
    private const val DES3_IV = "66666666"

    data class SecretExchange(
        val sessionId: String,
        val appKey: String
    )

    data class DoorExecutionResult(
        val success: Boolean,
        val httpCode: Int,
        val message: String,
        val rawBody: String
    )

    fun exchangeSecretKey(): SecretExchange {
        val kp = generateRsa1024KeyPair()
        val pubB64 = Base64.getEncoder().encodeToString(kp.public.encoded)
        val reqBody = JSONObject().put("key", pubB64).toString()
        val res = HttpClient.request(
            url = "$APP_BASE/cam_iface46/exchangeSecretkey.action",
            method = "POST",
            headers = mapOf(
                "User-Agent" to WANXIAO_UA,
                "Content-Type" to "application/json;charset=UTF-8"
            ),
            body = reqBody
        )
        if (res.code !in 200..299 || res.body.isBlank()) {
            throw IllegalStateException("完美校园密钥交换失败（HTTP ${res.code}）")
        }
        val plain = rsaDecrypt(res.body.trim(), kp.private)
        val obj = JSONObject(plain)
        val sessionId = obj.optString("session")
        val appKey = obj.optString("key").take(24)
        if (sessionId.isBlank() || appKey.length < 24) {
            throw IllegalStateException("完美校园返回密钥格式异常")
        }
        return SecretExchange(sessionId, appKey)
    }

    fun loginWithPassword(
        phone: String,
        password: String,
        deviceId: String,
        existingH5Url: String = ""
    ): WanxiaoSession {
        val p = phone.trim()
        require(p.isNotEmpty() && password.isNotEmpty()) { "请填写手机号与完美校园密码" }
        val ex = exchangeSecretKey()

        val pwdArr = JSONArray()
        password.forEach { ch -> pwdArr.put(des3Encrypt(ch.toString(), ex.appKey)) }

        val args = JSONObject().apply {
            put("appCode", "M002")
            put("deviceId", deviceId)
            put("netWork", "wifi")
            put("password", pwdArr)
            put("qudao", "guanwang")
            put("requestMethod", "cam_iface46/loginnew.action")
            put("shebeixinghao", "redfin")
            put("systemType", "android")
            put("telephoneInfo", "13")
            put("telephoneModel", "Pixel 5")
            put("type", "1")
            put("userName", p)
            put("wanxiaoVersion", WANXIAO_VERSION)
        }
        val upload = JSONObject().apply {
            put("session", ex.sessionId)
            put("data", des3Encrypt(args.toString(), ex.appKey))
        }
        val payloadStr = upload.toString()
        val res = HttpClient.request(
            url = "$APP_BASE/cam_iface46/loginnew.action",
            method = "POST",
            headers = mapOf(
                "User-Agent" to WANXIAO_UA,
                "Content-Type" to "application/json;charset=UTF-8",
                "campusSign" to sha256Hex(payloadStr)
            ),
            body = payloadStr
        )
        val respJson = parseWanxiaoJson(res.body, ex.appKey, res.code)
        if (!respJson.optBoolean("result_", false)) {
            val msg = respJson.optString("message_", "登录失败")
            throw IllegalStateException("完美校园登录失败：$msg")
        }
        val schoolName = fetchSchoolName(ex.sessionId)
        return WanxiaoSession(
            phone = p,
            deviceId = deviceId,
            token = ex.sessionId,
            appKey = ex.appKey,
            h5Url = existingH5Url,
            schoolName = schoolName,
            loggedInAt = System.currentTimeMillis()
        )
    }

    fun sendSmsCode(phone: String, deviceId: String): SecretExchange {
        val p = phone.trim()
        require(p.isNotEmpty()) { "请先填写手机号" }
        val ex = exchangeSecretKey()
        val args = JSONObject().apply {
            put("action", "registAndLogin")
            put("deviceId", deviceId)
            put("mobile", p)
            put("requestMethod", "cam_iface46/gainMatrixCaptcha.action")
            put("type", "sms")
        }
        val upload = JSONObject().apply {
            put("session", ex.sessionId)
            put("data", des3Encrypt(args.toString(), ex.appKey))
        }
        val payloadStr = upload.toString()
        val res = HttpClient.request(
            url = "$APP_BASE/cam_iface46/gainMatrixCaptcha.action",
            method = "POST",
            headers = mapOf(
                "User-Agent" to WANXIAO_UA,
                "Content-Type" to "application/json;charset=UTF-8",
                "campusSign" to sha256Hex(payloadStr)
            ),
            body = payloadStr
        )
        val json = parseWanxiaoJson(res.body, ex.appKey, res.code)
        if (!json.optBoolean("result_", false)) {
            throw IllegalStateException("发送验证码失败：${json.optString("message_", res.body)}")
        }
        return ex
    }

    fun loginWithSms(
        phone: String,
        smsCode: String,
        deviceId: String,
        exchange: SecretExchange,
        existingH5Url: String = ""
    ): WanxiaoSession {
        val p = phone.trim()
        val code = smsCode.trim()
        require(p.isNotEmpty() && code.isNotEmpty()) { "请填写手机号与短信验证码" }
        val args = JSONObject().apply {
            put("appCode", "M002")
            put("deviceId", deviceId)
            put("netWork", "wifi")
            put("qudao", "guanwang")
            put("requestMethod", "cam_iface46/registerUsersByTelAndLoginNew.action")
            put("shebeixinghao", "redfin")
            put("sms", code)
            put("systemType", "android")
            put("telephoneInfo", "13")
            put("telephoneModel", "Pixel 5")
            put("mobile", p)
            put("type", "2")
            put("wanxiaoVersion", WANXIAO_VERSION)
        }
        val upload = JSONObject().apply {
            put("session", exchange.sessionId)
            put("data", des3Encrypt(args.toString(), exchange.appKey))
        }
        val payloadStr = upload.toString()
        val res = HttpClient.request(
            url = "$APP_BASE/cam_iface46/registerUsersByTelAndLoginNew.action",
            method = "POST",
            headers = mapOf(
                "User-Agent" to WANXIAO_UA,
                "Content-Type" to "application/json;charset=UTF-8",
                "campusSign" to sha256Hex(payloadStr)
            ),
            body = payloadStr
        )
        val respJson = parseWanxiaoJson(res.body, exchange.appKey, res.code)
        if (!respJson.optBoolean("result_", false)) {
            throw IllegalStateException("验证码登录失败：${respJson.optString("message_", "未知错误")}")
        }
        val schoolName = fetchSchoolName(exchange.sessionId)
        return WanxiaoSession(
            phone = p,
            deviceId = deviceId,
            token = exchange.sessionId,
            appKey = exchange.appKey,
            h5Url = existingH5Url,
            schoolName = schoolName,
            loggedInAt = System.currentTimeMillis()
        )
    }

    fun fetchSchoolName(token: String): String {
        if (token.isBlank()) return ""
        return try {
            val res = HttpClient.request(
                url = XYK_URL,
                method = "POST",
                headers = mapOf("Content-Type" to "application/x-www-form-urlencoded"),
                body = HttpClient.formEncode(
                    mapOf("token" to token, "method" to "WX_BASE_INFO", "param" to "{}")
                )
            )
            if (res.code == 200) {
                JSONObject(res.body).optJSONObject("data")?.optString("customerName").orEmpty()
            } else ""
        } catch (_: Throwable) {
            ""
        }
    }

    fun executeDoorUnlock(door: WanxiaoDoor, session: WanxiaoSession): DoorExecutionResult {
        require(door.url.startsWith("https://", ignoreCase = true)) {
            "门禁接口地址必须使用 HTTPS 协议"
        }
        val resolvedUrl = applyVars(door.url, session)
        val headersMap = LinkedHashMap<String, String>()
        try {
            val hj = JSONObject(door.headersJson.ifBlank { "{}" })
            val keys = hj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                headersMap[k] = applyVars(hj.optString(k), session)
            }
        } catch (_: Throwable) {
        }
        val body = if (door.bodyTemplate.isNotBlank() && door.method.uppercase() != "GET") {
            applyVars(door.bodyTemplate, session)
        } else null

        val res = HttpClient.request(
            url = resolvedUrl,
            method = door.method.uppercase().ifBlank { "POST" },
            headers = headersMap,
            body = body
        )

        val parsedMsg = try {
            val j = JSONObject(res.body)
            j.optString("msg")
                .ifEmpty { j.optString("message") }
                .ifEmpty { j.optString("message_") }
                .ifEmpty { res.body.take(180) }
        } catch (_: Throwable) {
            res.body.take(180)
        }

        val ok = res.code in 200..299 && try {
            val j = JSONObject(res.body)
            j.optBoolean("success", false) ||
                j.optBoolean("result_", false) ||
                j.optInt("code", -1) in listOf(0, 200, 1) ||
                j.optString("code_") == "0"
        } catch (_: Throwable) {
            true
        }
        return DoorExecutionResult(
            success = ok,
            httpCode = res.code,
            message = if (parsedMsg.isNotBlank()) parsedMsg else "HTTP ${res.code}",
            rawBody = res.body
        )
    }

    /**
     * Parses a pasted cURL command (from Charles/Reqable/mitmproxy) into a reusable WanxiaoDoor,
     * optionally substituting the current session token/deviceId with template variables.
     */
    fun parseCurlCommand(
        curlText: String,
        doorName: String,
        location: String,
        currentToken: String = "",
        currentDeviceId: String = ""
    ): WanxiaoDoor {
        val tokens = tokenizeShellArgs(curlText.replace("\\\r\n", " ").replace("\\\n", " "))
        var url = ""
        var method = ""
        val headers = JSONObject()
        var body = ""

        var i = 0
        while (i < tokens.size) {
            val tok = tokens[i]
            when {
                tok == "curl" -> Unit
                tok == "-X" || tok == "--request" -> {
                    if (i + 1 < tokens.size) method = tokens[++i].uppercase()
                }
                tok == "-H" || tok == "--header" -> {
                    if (i + 1 < tokens.size) {
                        val h = tokens[++i]
                        val colon = h.indexOf(':')
                        if (colon > 0) {
                            val hk = h.substring(0, colon).trim()
                            var hv = h.substring(colon + 1).trim()
                            hv = parameterize(hv, currentToken, currentDeviceId)
                            if (!hk.equals("Content-Length", true) && !hk.equals("Host", true)) {
                                headers.put(hk, hv)
                            }
                        }
                    }
                }
                tok == "-d" || tok == "--data" || tok == "--data-raw" || tok == "--data-binary" -> {
                    if (i + 1 < tokens.size) {
                        body = parameterize(tokens[++i], currentToken, currentDeviceId)
                    }
                }
                tok.startsWith("http://", ignoreCase = true) || tok.startsWith("https://", ignoreCase = true) -> {
                    url = parameterize(tok, currentToken, currentDeviceId)
                }
            }
            i++
        }
        require(url.isNotBlank()) { "未能从 cURL 命令中解析出请求 URL" }
        val finalMethod = method.ifBlank { if (body.isNotEmpty()) "POST" else "GET" }
        return WanxiaoDoor(
            id = UUID.randomUUID().toString().take(12),
            name = doorName.ifBlank { "门禁开门" },
            location = location,
            method = finalMethod,
            url = url,
            headersJson = headers.toString(),
            bodyTemplate = body
        )
    }

    private fun parameterize(value: String, token: String, deviceId: String): String {
        var out = value
        if (token.length >= 8) out = out.replace(token, "{{token}}")
        if (deviceId.length >= 8) out = out.replace(deviceId, "{{deviceId}}")
        return out
    }

    internal fun applyVars(template: String, session: WanxiaoSession): String =
        template
            .replace("{{token}}", session.token)
            .replace("{{deviceId}}", session.deviceId)
            .replace("{{phone}}", session.phone)

    private fun tokenizeShellArgs(input: String): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var quote: Char? = null
        var i = 0
        while (i < input.length) {
            val c = input[i]
            when {
                quote != null -> {
                    if (c == quote) {
                        quote = null
                    } else if (c == '\\' && quote == '"' && i + 1 < input.length) {
                        sb.append(input[++i])
                    } else {
                        sb.append(c)
                    }
                }
                c == '\'' || c == '"' -> quote = c
                c.isWhitespace() -> {
                    if (sb.isNotEmpty()) {
                        out += sb.toString()
                        sb.clear()
                    }
                }
                else -> sb.append(c)
            }
            i++
        }
        if (sb.isNotEmpty()) out += sb.toString()
        return out
    }

    // --- Wanmei Campus v4 Cryptography (RSA-1024 PKCS1 + 3DES-CBC PKCS5) ---

    internal fun generateRsa1024KeyPair(): KeyPair {
        val gen = KeyPairGenerator.getInstance("RSA")
        gen.initialize(1024)
        return gen.generateKeyPair()
    }

    internal fun rsaDecrypt(cipherBase64: String, privateKey: PrivateKey): String {
        val cipherBytes = Base64.getDecoder().decode(cipherBase64.replace("\n", "").replace("\r", ""))
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.DECRYPT_MODE, privateKey)
        return String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
    }

    internal fun rsaEncryptForTest(plain: String, publicKey: java.security.PublicKey): String {
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, publicKey)
        return Base64.getEncoder().encodeToString(cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8)))
    }

    internal fun des3Encrypt(plain: String, key24: String, iv8: String = DES3_IV): String {
        val keySpec = DESedeKeySpec(key24.toByteArray(StandardCharsets.UTF_8))
        val key = SecretKeyFactory.getInstance("DESede").generateSecret(keySpec)
        val cipher = Cipher.getInstance("DESede/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, key, IvParameterSpec(iv8.toByteArray(StandardCharsets.UTF_8)))
        val ct = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
        return Base64.getEncoder().encodeToString(ct)
    }

    internal fun des3Decrypt(cipherBase64: String, key24: String, iv8: String = DES3_IV): String {
        val keySpec = DESedeKeySpec(key24.toByteArray(StandardCharsets.UTF_8))
        val key = SecretKeyFactory.getInstance("DESede").generateSecret(keySpec)
        val cipher = Cipher.getInstance("DESede/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, key, IvParameterSpec(iv8.toByteArray(StandardCharsets.UTF_8)))
        val pt = cipher.doFinal(Base64.getDecoder().decode(cipherBase64.replace("\n", "")))
        return String(pt, StandardCharsets.UTF_8)
    }

    internal fun parseWanxiaoJson(body: String, appKey: String? = null, httpCode: Int = 200): JSONObject {
        val trimmed = body.trim().trimStart('\uFEFF')
        if (trimmed.startsWith("{")) {
            return JSONObject(trimmed)
        }
        if (appKey != null && appKey.length >= 24 && trimmed.isNotEmpty()) {
            val decrypted = try {
                des3Decrypt(trimmed, appKey).trim().trimStart('\uFEFF')
            } catch (_: Throwable) {
                ""
            }
            if (decrypted.startsWith("{")) {
                return JSONObject(decrypted)
            }
        }
        throw IllegalStateException("完美校园返回异常（HTTP $httpCode）：${trimmed.take(80)}")
    }

    internal fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
