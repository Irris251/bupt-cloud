package cn.edu.bupt.cloud.network

import cn.edu.bupt.cloud.core.HostCookieJar
import cn.edu.bupt.cloud.core.HttpClient
import cn.edu.bupt.cloud.domain.DormBuilding
import cn.edu.bupt.cloud.domain.ElectricityInfo
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.ThreadLocalRandom

/**
 * Dual-backend client for BUPT dormitory electricity query & recharge:
 * - Shahe campus (areaId = 2): `https://shgyfk.bupt.edu.cn/APIXCX` (H5 portal: `/h5/bindroom`, no CAS login required).
 * - Xitucheng campus (areaId = 1): `https://app.bupt.edu.cn/buptdf/wap/default` (CAS -> EAI SSO, referenced from Windy-Dance/campus-api).
 */
object ElectricityClient {

    const val SHAHE_RECHARGE_URL = "https://shgyfk.bupt.edu.cn/h5/bindroom"
    const val XITUCHENG_RECHARGE_URL = "https://app.bupt.edu.cn/buptdf/wap/default/chong"

    private const val SHAHE_API_BASE = "https://shgyfk.bupt.edu.cn/APIXCX"
    private const val SHAHE_API_USER = "szbdyb"
    private const val SHAHE_API_KEY = "4arcOUm6Wau+VuBX8g+IPg=="

    private const val XITUCHENG_API_BASE = "https://app.bupt.edu.cn/buptdf/wap/default"
    private const val CAS_LOGIN_URL = "https://auth.bupt.edu.cn/authserver/login"

    private val AUTH_ERROR_MARKERS = listOf("未登录", "请先登录", "登录失效", "登录过期", "用户信息已失效", "重新进入页面")
    private val NOT_FOUND_MARKERS = listOf("未找到", "不存在", "无数据")

    private val SHAHE_FLOORS_6 = listOf("1层", "2层", "3层", "4层", "5层", "6层")
    private val SHAHE_FLOORS_9 = (1..9).map { "${it}层" }
    private val SHAHE_FLOORS_10 = (1..10).map { "${it}层" }
    private val HAIDIAN_FLOORS_1_5 = listOf("1", "2", "3", "4", "5")

    fun rechargeUrlForArea(areaId: Int): String =
        if (areaId == 2) SHAHE_RECHARGE_URL else XITUCHENG_RECHARGE_URL

    val BUPT_BUILDINGS: List<DormBuilding> = listOf(
        // 沙河校区 雁北园 1-6号楼 (原 A/B/C/D1/D2/E) — shgyfk.bupt.edu.cn 真实 buildingID
        DormBuilding("001000001001001", "沙河校区雁北园1号楼", 2, SHAHE_FLOORS_6, "雁北1号楼(原A)"),
        DormBuilding("001000001001002", "沙河校区雁北园2号楼", 2, SHAHE_FLOORS_6, "雁北2号楼(原B)"),
        DormBuilding("001000001001003", "沙河校区雁北园3号楼", 2, SHAHE_FLOORS_6, "雁北3号楼(原C)"),
        DormBuilding("001000001001004", "沙河校区雁北园4号楼", 2, SHAHE_FLOORS_6, "雁北4号楼(原D1)"),
        DormBuilding("001000001001005", "沙河校区雁北园5号楼", 2, SHAHE_FLOORS_6, "雁北5号楼(原D2)"),
        DormBuilding("001000001001006", "沙河校区雁北园6号楼", 2, SHAHE_FLOORS_6, "雁北6号楼(原E)"),
        // 沙河校区 雁南园 1-5号楼 (原 S2/S3/S4/S5/S6)
        DormBuilding("001000001002001", "沙河校区雁南园1号楼", 2, SHAHE_FLOORS_6, "雁南1号楼(原S2)"),
        DormBuilding("001000001002002", "沙河校区雁南园2号楼", 2, SHAHE_FLOORS_6, "雁南2号楼(原S3)"),
        DormBuilding("001000001002003", "沙河校区雁南园3号楼", 2, SHAHE_FLOORS_6, "雁南3号楼(原S4)"),
        DormBuilding("001000001002004", "沙河校区雁南园4号楼", 2, SHAHE_FLOORS_6, "雁南4号楼(原S5)"),
        DormBuilding("001000001002005", "沙河校区雁南园5号楼", 2, SHAHE_FLOORS_6, "雁南5号楼(原S6)"),
        // 沙河校区 雁西园 研究生公寓 1-6号楼 (注意服务端 buildingID 非顺序编号)
        DormBuilding("001000001003003", "沙河校区雁西园1号楼", 2, SHAHE_FLOORS_9, "雁西1号楼"),
        DormBuilding("001000001003006", "沙河校区雁西园2号楼", 2, SHAHE_FLOORS_9, "雁西2号楼"),
        DormBuilding("001000001003002", "沙河校区雁西园3号楼", 2, SHAHE_FLOORS_9, "雁西3号楼"),
        DormBuilding("001000001003005", "沙河校区雁西园4号楼", 2, SHAHE_FLOORS_9, "雁西4号楼"),
        DormBuilding("001000001003001", "沙河校区雁西园5号楼", 2, SHAHE_FLOORS_10, "雁西5号楼"),
        DormBuilding("001000001003004", "沙河校区雁西园6号楼", 2, SHAHE_FLOORS_10, "雁西6号楼"),
        // 西土城校区学字楼 (areaId = 1, app.bupt.edu.cn/buptdf)
        DormBuilding("f8067fcf9c4f48c6b2f8e793d64b7b65", "学一楼", 1, listOf("-1", "1", "2", "3", "4", "5"), "学一楼"),
        DormBuilding("f2224047ad13475eb7091f910ae27585", "学二楼", 1, HAIDIAN_FLOORS_1_5, "学二楼"),
        DormBuilding("f69719ee61454796b1574a314d136123", "学三楼", 1, HAIDIAN_FLOORS_1_5, "学三楼"),
        DormBuilding("c526d2367cd24fcdac2538975d1bec75", "学四楼", 1, HAIDIAN_FLOORS_1_5, "学四楼"),
        DormBuilding("a3d3473047464fba9196e224659cc377", "学五楼", 1, HAIDIAN_FLOORS_1_5, "学五楼"),
        DormBuilding("ac3a79c0e22e495096577d3aef1f5532", "学六楼", 1, HAIDIAN_FLOORS_1_5, "学六楼"),
        DormBuilding("f69719ee61454796b1574a314d136059", "学八楼", 1, HAIDIAN_FLOORS_1_5, "学八楼"),
        DormBuilding("1c89629ec4fa41ba9773b092e3851c08", "学九楼", 1, HAIDIAN_FLOORS_1_5, "学九楼"),
        DormBuilding("d5cf9743f0864692a18c25efb02bf16a", "学十楼", 1, HAIDIAN_FLOORS_1_5, "学十楼"),
        DormBuilding("85a2e185790440e7978354838afb4f03", "学十一楼", 1, HAIDIAN_FLOORS_1_5, "学十一楼"),
        DormBuilding("90bc4ce8f4084b4f8695ad1fa319b839", "90学二十九楼", 1, emptyList(), "学二十九楼")
    )

    // Smooth migration from previously persisted Shahe building names/legacy letters to shgyfk buildingIDs
    private val LEGACY_SHAHE_ID_MAP = mapOf(
        "雁北A" to "001000001001001", "雁北1" to "001000001001001",
        "雁北B" to "001000001001002", "雁北2" to "001000001001002",
        "雁北C" to "001000001001003", "雁北3" to "001000001001003",
        "雁北D1" to "001000001001004", "雁北4" to "001000001001004",
        "雁北D2" to "001000001001005", "雁北5" to "001000001001005",
        "雁北E" to "001000001001006", "雁北6" to "001000001001006",
        "雁南S2" to "001000001002001", "雁南1" to "001000001002001",
        "雁南S3" to "001000001002002", "雁南2" to "001000001002002",
        "雁南S4" to "001000001002003", "雁南3" to "001000001002003",
        "雁南S5" to "001000001002004", "雁南4" to "001000001002004",
        "雁南S6" to "001000001002005", "雁南5" to "001000001002005",
        "雁西1" to "001000001003003",
        "雁西2" to "001000001003006",
        "雁西3" to "001000001003002",
        "雁西4" to "001000001003005",
        "雁西5" to "001000001003001",
        "雁西6" to "001000001003004"
    )

    fun buildingsForArea(areaId: Int): List<DormBuilding> =
        BUPT_BUILDINGS.filter { it.areaId == areaId }

    fun findBuilding(idOrName: String, fallbackAreaId: Int = 2): DormBuilding {
        val q = idOrName.trim()
        if (q.isNotEmpty()) {
            BUPT_BUILDINGS.firstOrNull { b ->
                b.id.equals(q, ignoreCase = true) ||
                    b.name.equals(q, ignoreCase = true) ||
                    b.displayLabel.equals(q, ignoreCase = true)
            }?.let { return it }

            val norm = q.replace("沙河校区", "")
                .replace("园", "")
                .replace("号楼", "")
                .replace("楼", "")
                .replace(Regex("""\(.*\)"""), "")
                .replace(Regex("""\s+"""), "")
                .uppercase()
            LEGACY_SHAHE_ID_MAP[norm]?.let { mappedId ->
                BUPT_BUILDINGS.firstOrNull { it.id == mappedId }?.let { return it }
            }
        }
        return buildingsForArea(fallbackAreaId).firstOrNull() ?: BUPT_BUILDINGS.first()
    }

    // ---- Cached sessions ----
    @Volatile
    private var shaheToken: String = ""

    @Volatile
    private var shaheTokenExpiresAtMs: Long = 0L

    @Volatile
    private var cachedXituchengUser: String = ""

    @Volatile
    private var cachedXituchengJar: HostCookieJar? = null

    fun cachedCookiesForAppHost(): List<Pair<String, String>> =
        cachedXituchengJar?.cookiesForHost("app.bupt.edu.cn").orEmpty()

    /**
     * Adopts live `app.bupt.edu.cn` cookies from the embedded WebView so Xitucheng native queries
     * inherit browser sessions (e.g. after manual captcha verification).
     */
    fun adoptWebViewCookies(username: String, cookieHeader: String) {
        if (cookieHeader.isBlank()) return
        val jar = cachedXituchengJar ?: HostCookieJar()
        val lines = cookieHeader.split(';').map { it.trim() }.filter { it.contains('=') }
        if (lines.isEmpty()) return
        jar.absorb("app.bupt.edu.cn", mapOf("Set-Cookie" to lines))
        if (username.isNotBlank()) cachedXituchengUser = username.trim()
        cachedXituchengJar = jar
    }

    fun clearSession() {
        shaheToken = ""
        shaheTokenExpiresAtMs = 0L
        cachedXituchengUser = ""
        cachedXituchengJar = null
    }

    fun queryElectricity(
        username: String,
        password: String,
        building: DormBuilding,
        roomInput: String,
        explicitFloor: String = ""
    ): ElectricityInfo {
        val roomStr = roomInput.trim()
        require(roomStr.isNotEmpty()) { "请输入宿舍房间号（如 203 / 512）" }
        return if (building.areaId == 2) {
            queryShaheElectricity(building, roomStr, explicitFloor)
        } else {
            queryXituchengElectricity(username, password, building, roomStr, explicitFloor)
        }
    }

    // ==================== Shahe Campus (`shgyfk.bupt.edu.cn/APIXCX`) ====================

    internal fun computeShaheLoginSign(timeSeconds: Long, randomNum: String): String {
        val raw = "userName=$SHAHE_API_USER&time=$timeSeconds&num=$randomNum&key=$SHAHE_API_KEY"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun obtainShaheToken(force: Boolean = false): String {
        val now = System.currentTimeMillis()
        if (!force && shaheToken.isNotEmpty() && now < shaheTokenExpiresAtMs - 60_000L) {
            return shaheToken
        }
        val timeSec = now / 1000L
        val num = ThreadLocalRandom.current().nextInt(999, 10000).toString()
        val sign = computeShaheLoginSign(timeSec, num)
        val params = LinkedHashMap<String, String>().apply {
            put("userName", SHAHE_API_USER)
            put("time", timeSec.toString())
            put("num", num)
            put("sign", sign)
        }
        val resp = HttpClient.request(
            url = "$SHAHE_API_BASE/app/xcx/login",
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/x-www-form-urlencoded",
                "Origin" to "https://shgyfk.bupt.edu.cn",
                "Referer" to SHAHE_RECHARGE_URL
            ),
            body = HttpClient.formEncode(params)
        )
        val root = parseJsonObject(resp.body, "/app/xcx/login")
        if (root.optInt("code", -1) != 0) {
            throw IllegalStateException("沙河电费服务登录失败：${root.optString("msg").ifBlank { "code=${root.opt("code")}" }}")
        }
        val token = root.optString("token").trim()
        if (token.isEmpty()) throw IllegalStateException("沙河电费服务未返回有效令牌")
        val expireSec = root.optLong("expire", 3600L).coerceAtLeast(300L)
        shaheToken = token
        shaheTokenExpiresAtMs = now + expireSec * 1000L
        return token
    }

    private fun shaheGet(path: String, params: Map<String, String>, retryOnAuth: Boolean = true): JSONObject {
        val token = obtainShaheToken(force = !retryOnAuth)
        val query = buildString {
            append("token=").append(URLEncoder.encode(token, "UTF-8"))
            params.forEach { (k, v) ->
                append('&')
                append(URLEncoder.encode(k, "UTF-8"))
                append('=')
                append(URLEncoder.encode(v, "UTF-8"))
            }
        }
        val resp = HttpClient.request(
            url = "$SHAHE_API_BASE$path?$query",
            method = "GET",
            headers = mapOf(
                "Accept" to "application/json, text/plain, */*",
                "Referer" to SHAHE_RECHARGE_URL
            )
        )
        val root = parseJsonObject(resp.body, path)
        val code = root.optInt("code", -1)
        if (code == 401 && retryOnAuth) {
            shaheToken = ""
            shaheTokenExpiresAtMs = 0L
            return shaheGet(path, params, retryOnAuth = false)
        }
        if (code != 0) {
            val msg = root.optString("msg").trim().takeIf { it != "null" }.orEmpty()
            throw IllegalStateException("沙河电费接口异常：${msg.ifEmpty { "code=$code" }}")
        }
        return root
    }

    private fun fetchShaheChildren(parentBuildingId: String): List<Pair<String, String>> {
        val root = shaheGet("/app/meterinfo/getbuildinginfo1", mapOf("buildingID" to parentBuildingId))
        val arr = root.optJSONArray("data") ?: JSONArray()
        val out = mutableListOf<Pair<String, String>>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("buildingID").trim()
            val name = o.optString("buildingName").trim()
            if (id.isNotEmpty()) out += id to name.ifEmpty { id }
        }
        return out
    }

    private fun queryShaheElectricity(
        building: DormBuilding,
        roomStr: String,
        explicitFloor: String
    ): ElectricityInfo {
        val floors = fetchShaheChildren(building.id)
        if (floors.isEmpty()) {
            throw IllegalStateException("未查询到「${building.shortLabel}」的楼层信息")
        }

        val targetFloorName = if (explicitFloor.isNotBlank()) {
            explicitFloor.trim()
        } else {
            inferFloorName(roomStr, building.defaultFloors, areaId = 2)
                ?: floors.first().second
        }
        val targetKey = normalizeFloorKey(targetFloorName)

        val orderedFloors = mutableListOf<Pair<String, String>>()
        floors.firstOrNull { (_, fname) ->
            fname == targetFloorName || normalizeFloorKey(fname) == targetKey
        }?.let { orderedFloors += it }

        if (explicitFloor.isBlank()) {
            floors.forEach { pair ->
                if (orderedFloors.none { it.first == pair.first }) orderedFloors += pair
            }
        } else if (orderedFloors.isEmpty()) {
            throw IllegalStateException("未在「${building.shortLabel}」找到楼层「$targetFloorName」")
        }

        var matchedFloorName = orderedFloors.first().second
        var matchedRoomId = ""
        var matchedRoomName = ""

        val maxProbes = if (explicitFloor.isBlank()) orderedFloors.size else 1
        for (i in 0 until maxProbes) {
            val (fid, fname) = orderedFloors[i]
            val rooms = fetchShaheChildren(fid)
            var bestScore = 0
            var bestId = ""
            var bestName = ""
            for ((rid, rname) in rooms) {
                val score = roomMatchScore(rname, rid, roomStr)
                if (score > bestScore) {
                    bestScore = score
                    bestId = rid
                    bestName = rname
                }
            }
            if (bestId.isNotEmpty()) {
                matchedFloorName = fname
                matchedRoomId = bestId
                matchedRoomName = bestName
                break
            }
        }

        if (matchedRoomId.isEmpty()) {
            throw IllegalStateException("未在「${building.shortLabel} $matchedFloorName」找到房间「$roomStr」，请核对楼栋或房间号")
        }

        val meterRoot = shaheGet("/app/xcx/meterinfo/getMeterStatus1", mapOf("buildingID" to matchedRoomId))
        return parseShaheMeterInfo(
            root = meterRoot,
            buildingLabel = building.shortLabel,
            floorName = matchedFloorName,
            roomName = matchedRoomName
        )
    }

    internal fun parseShaheMeterInfo(
        root: JSONObject,
        buildingLabel: String,
        floorName: String,
        roomName: String
    ): ElectricityInfo {
        val arr = root.optJSONArray("data")
        if (arr == null || arr.length() == 0) {
            throw IllegalStateException("未查询到「$buildingLabel $roomName」的电表数据")
        }
        var meterObj = arr.optJSONObject(0)
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val type = item.optString("type").trim()
            if (type == "电表" || type.contains("电")) {
                meterObj = item
                break
            }
        }
        val obj = meterObj ?: throw IllegalStateException("沙河电表返回格式异常")

        fun optDouble(key: String): Double? {
            if (!obj.has(key) || obj.isNull(key)) return null
            val raw = obj.opt(key)?.toString()?.trim().orEmpty()
            return if (raw.isEmpty() || raw == "null") null else raw.toDoubleOrNull()
        }

        val surplus = optDouble("leftMoney") ?: optDouble("yffye") ?: 0.0
        val price = optDouble("price")?.takeIf { it > 0.0 } ?: 0.48
        val totalConsumed = optDouble("meterData")
        val time = obj.optString("updateDateTime").trim().takeIf { it != "null" }.orEmpty()
        val meterNo = obj.optString("comAddress").trim().takeIf { it != "null" }.orEmpty()
        val roomDisplay = obj.optString("buildingName").trim().takeIf { it.isNotEmpty() && it != "null" } ?: roomName
        val rawStatus = obj.optString("meterStatus").trim().takeIf { it != "null" }.orEmpty()
            .trimEnd('-', ' ')
        val preUseDay = obj.optString("preUseDay").trim().takeIf { it.isNotEmpty() && it != "null" }.orEmpty()

        return ElectricityInfo(
            surplus = surplus,
            price = price,
            totalConsumedKwh = totalConsumed,
            time = time,
            building = buildingLabel,
            floor = floorName,
            room = roomDisplay,
            meterNumber = meterNo,
            meterStatus = rawStatus,
            preUseDay = preUseDay
        )
    }

    // ==================== Xitucheng Campus (`app.bupt.edu.cn/buptdf`) ====================

    private fun primeXituchengSession(username: String, password: String, force: Boolean = false): HostCookieJar {
        val u = username.trim()
        require(u.isNotEmpty() && password.isNotEmpty()) { "查询西土城校区电费需先在设置中填写统一身份认证学号和密码" }
        val existing = cachedXituchengJar
        if (!force && existing != null && cachedXituchengUser == u && existing.cookiesForHost("app.bupt.edu.cn").isNotEmpty()) {
            return existing
        }

        val jar = HostCookieJar()
        val casGet = HttpClient.request(
            url = CAS_LOGIN_URL,
            followRedirects = true,
            cookieJar = jar,
            maxHops = 10
        )
        if (casGet.code !in 200..299) {
            throw IllegalStateException("统一认证登录页打开失败（HTTP ${casGet.code}）")
        }

        val execution = UcloudClient.extractExecution(casGet.body)
        if (execution.isEmpty()) {
            throw IllegalStateException("无法获取统一认证登录参数，请检查网络或使用「网页端充值」")
        }
        if (UcloudClient.extractCaptchaId(casGet.body).isNotEmpty()) {
            throw IllegalStateException("统一认证触发图形验证码，请点击「在线充值」在网页端完成登录验证")
        }

        val postUrl = casGet.finalUrl.ifBlank { CAS_LOGIN_URL }
        val params = LinkedHashMap<String, String>().apply {
            put("username", u)
            put("password", password)
            put("submit", "登录")
            put("type", "username_password")
            put("execution", execution)
            put("_eventId", "submit")
        }

        val casPost = HttpClient.request(
            url = postUrl,
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/x-www-form-urlencoded",
                "Referer" to postUrl
            ),
            body = HttpClient.formEncode(params),
            followRedirects = true,
            cookieJar = jar,
            maxHops = 10
        )

        if (casPost.finalUrl.contains("authserver/login", ignoreCase = true)) {
            val plain = UcloudClient.stripHtml(casPost.body)
            val msg = when {
                plain.contains("验证码") -> "统一认证需要图形验证码，请使用「在线充值」网页端登录"
                plain.contains("用户名或密码") || plain.contains("账号或密码") ||
                    plain.contains("Invalid credentials", ignoreCase = true) -> "统一认证学号或密码错误"
                else -> "统一认证登录失败，请检查设置中的统一认证账号"
            }
            throw IllegalStateException(msg)
        }

        val chongResp = HttpClient.request(
            url = XITUCHENG_RECHARGE_URL,
            followRedirects = true,
            cookieJar = jar,
            maxHops = 12
        )
        if (chongResp.finalUrl.contains("authserver/login", ignoreCase = true)) {
            val ex2 = UcloudClient.extractExecution(chongResp.body)
            if (ex2.isNotEmpty() && UcloudClient.extractCaptchaId(chongResp.body).isEmpty()) {
                val p2 = LinkedHashMap<String, String>().apply {
                    put("username", u)
                    put("password", password)
                    put("submit", "登录")
                    put("type", "username_password")
                    put("execution", ex2)
                    put("_eventId", "submit")
                }
                val url2 = chongResp.finalUrl
                HttpClient.request(
                    url = url2,
                    method = "POST",
                    headers = mapOf(
                        "Content-Type" to "application/x-www-form-urlencoded",
                        "Referer" to url2
                    ),
                    body = HttpClient.formEncode(p2),
                    followRedirects = true,
                    cookieJar = jar,
                    maxHops = 12
                )
            }
        }

        cachedXituchengUser = u
        cachedXituchengJar = jar
        return jar
    }

    private fun postXituchengApi(
        username: String,
        password: String,
        path: String,
        params: Map<String, String>,
        retryOnAuthFail: Boolean = true
    ): Any {
        val jar = primeXituchengSession(username, password, force = !retryOnAuthFail)
        val resp = HttpClient.request(
            url = "$XITUCHENG_API_BASE$path",
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/x-www-form-urlencoded",
                "Accept" to "application/json, text/plain, */*",
                "Origin" to "https://app.bupt.edu.cn",
                "Referer" to XITUCHENG_RECHARGE_URL,
                "X-Requested-With" to "XMLHttpRequest"
            ),
            body = HttpClient.formEncode(params),
            followRedirects = false,
            cookieJar = jar
        )

        val trimmed = resp.body.trim()
        val isAuthRedirect = resp.code in listOf(301, 302, 303, 307, 308, 401, 403) ||
            trimmed.isEmpty() ||
            trimmed.startsWith("<")

        if (isAuthRedirect) {
            if (retryOnAuthFail) {
                cachedXituchengJar = null
                return postXituchengApi(username, password, path, params, retryOnAuthFail = false)
            }
            throw IllegalStateException("西土城电费平台登录态已失效，请检查网络或点击下方「打开官方网页端」")
        }

        return try {
            extractXituchengEnvelopeData(trimmed, path)
        } catch (e: AuthExpiredException) {
            if (retryOnAuthFail) {
                cachedXituchengJar = null
                return postXituchengApi(username, password, path, params, retryOnAuthFail = false)
            }
            throw IllegalStateException(e.message ?: "西土城电费平台鉴权失败")
        }
    }

    private fun queryXituchengElectricity(
        username: String,
        password: String,
        building: DormBuilding,
        roomStr: String,
        explicitFloor: String
    ): ElectricityInfo {
        val areaIdStr = "1"
        val floorsRaw = postXituchengApi(
            username,
            password,
            "/floor",
            mapOf("partmentId" to building.id, "areaid" to areaIdStr)
        )
        val floors = parseFloorItems(floorsRaw)
        if (floors.isEmpty()) {
            throw IllegalStateException("未在「${building.shortLabel}」查询到楼层信息（可点击下方「打开官方网页端」查看）")
        }

        val targetFloorName = if (explicitFloor.isNotBlank()) {
            explicitFloor.trim()
        } else {
            inferFloorName(roomStr, building.defaultFloors, areaId = 1) ?: floors.first().first
        }
        val targetKey = normalizeFloorKey(targetFloorName)

        val floorsToTry = mutableListOf<Pair<String, String>>()
        floors.firstOrNull { (fname, fid) ->
            fname == targetFloorName || normalizeFloorKey(fname) == targetKey || normalizeFloorKey(fid) == targetKey
        }?.let { floorsToTry += it }

        if (explicitFloor.isBlank()) {
            floors.forEach { pair ->
                if (floorsToTry.none { it.second == pair.second }) floorsToTry += pair
            }
        } else if (floorsToTry.isEmpty()) {
            floorsToTry += floors.first()
        }

        var resolvedFloorName = targetFloorName
        var resolvedFloorId = ""
        var bestRoomName = ""
        var bestRoomNum = ""

        val maxProbes = if (explicitFloor.isBlank()) floorsToTry.size else 1
        for (idx in 0 until maxProbes) {
            val (fname, fid) = floorsToTry[idx]
            val roomsRaw = postXituchengApi(
                username,
                password,
                "/drom",
                mapOf("partmentId" to building.id, "floorId" to fid, "areaid" to areaIdStr)
            )
            val roomsArr = roomsRaw as? JSONArray ?: JSONArray()
            var bestScore = 0
            var localName = ""
            var localNum = ""
            for (i in 0 until roomsArr.length()) {
                val rObj = roomsArr.optJSONObject(i) ?: continue
                val rName = firstNonBlank(rObj, "dromName", "drom_name", "name")
                val rNum = firstNonBlank(rObj, "dromNum", "dromNumber", "dromId", "drom_num", "drom_id", "id")
                    .ifEmpty { rName }
                val score = roomMatchScore(rName, rNum, roomStr)
                if (score > bestScore && rNum.isNotEmpty()) {
                    bestScore = score
                    localName = rName.ifEmpty { roomStr }
                    localNum = rNum
                }
            }
            if (localNum.isNotEmpty()) {
                resolvedFloorName = fname
                resolvedFloorId = fid
                bestRoomName = localName
                bestRoomNum = localNum
                break
            }
        }

        if (bestRoomNum.isEmpty()) {
            throw IllegalStateException("未在「${building.shortLabel} $resolvedFloorName」找到宿舍「$roomStr」，请核对楼层或房间号")
        }

        val meterRaw = postXituchengApi(
            username,
            password,
            "/search",
            mapOf(
                "partmentId" to building.id,
                "floorId" to resolvedFloorId,
                "dromNumber" to bestRoomNum,
                "areaid" to areaIdStr
            )
        )
        val meterObj = meterRaw as? JSONObject
            ?: throw IllegalStateException("电费查询返回数据格式异常")

        return parseXituchengElectricityInfo(
            data = meterObj,
            building = building.shortLabel,
            floor = resolvedFloorName,
            room = bestRoomName,
            meterNumber = bestRoomNum
        )
    }

    // ==================== Shared Parsing & Matching Helpers ====================

    internal class AuthExpiredException(message: String) : IllegalStateException(message)

    internal fun extractXituchengEnvelopeData(body: String, path: String): Any {
        val root = parseJsonObject(body, path)
        if (!root.has("e")) {
            throw IllegalStateException("电费接口($path)缺少状态字段 e")
        }
        val status = root.opt("e")?.toString().orEmpty()
        val msg = root.optString("m").trim().takeIf { it != "null" }.orEmpty()
        if (status == "10013" || AUTH_ERROR_MARKERS.any { msg.contains(it) }) {
            throw AuthExpiredException("电费平台登录态失效：${msg.ifEmpty { "code $status" }}")
        }
        if (status != "0") {
            if (NOT_FOUND_MARKERS.any { msg.contains(it) }) {
                throw IllegalStateException("未查询到对应宿舍电表：${msg.ifEmpty { status }}")
            }
            val detail = if (msg.isNotEmpty() && msg != status) "$msg (code=$status)" else "code=$status"
            throw IllegalStateException("西土城电费接口($path)错误：$detail")
        }
        val d = root.optJSONObject("d")
            ?: throw IllegalStateException("电费接口($path)缺少字段 d")
        val data = d.opt("data")
            ?: throw IllegalStateException("电费接口($path)缺少字段 d.data")
        if (path == "/search" && data !is JSONObject) {
            throw IllegalStateException("电费查询 d.data 不是 JSON 对象")
        }
        if (path != "/search" && data !is JSONArray && data !is JSONObject) {
            throw IllegalStateException("电费接口($path)的 d.data 格式异常")
        }
        return data
    }

    internal fun parseFloorItems(raw: Any): List<Pair<String, String>> {
        val arr = when (raw) {
            is JSONArray -> raw
            is JSONObject -> raw.optJSONArray("list") ?: raw.optJSONArray("rows") ?: JSONArray()
            else -> JSONArray()
        }
        val out = mutableListOf<Pair<String, String>>()
        for (i in 0 until arr.length()) {
            val fObj = arr.optJSONObject(i) ?: continue
            val fname = firstNonBlank(fObj, "floorName", "floor_name", "name")
            val fid = firstNonBlank(fObj, "floorId", "floor_id", "id").ifEmpty { fname }
            if (fid.isNotEmpty()) out += fname.ifEmpty { fid } to fid
        }
        return out
    }

    internal fun normalizeFloorKey(raw: String): String {
        val cleaned = raw.trim()
            .replace("负一", "-1")
            .replace("负二", "-2")
            .replace("B1", "-1", ignoreCase = true)
            .replace("地下一层", "-1")
            .replace("层", "")
            .replace("楼", "")
            .replace("F", "", ignoreCase = true)
            .trim()
        val cnMap = mapOf(
            "一" to "1", "二" to "2", "三" to "3", "四" to "4", "五" to "5",
            "六" to "6", "七" to "7", "八" to "8", "九" to "9", "十" to "10",
            "十一" to "11", "十二" to "12"
        )
        return cnMap[cleaned] ?: cleaned
    }

    internal fun inferFloorName(roomStr: String, candidateFloors: List<String>, areaId: Int): String? {
        val digitGroups = Regex("""\d+""").findAll(roomStr).map { it.value }.toList()
        if (digitGroups.isEmpty()) return candidateFloors.firstOrNull()
        val roomDigits = digitGroups.firstOrNull { it.length >= 3 } ?: digitGroups.last()
        val floorNum = if (roomDigits.length >= 3) {
            roomDigits.dropLast(2)
        } else {
            roomDigits
        }
        val suffix = if (areaId == 2) "层" else ""
        val target = "$floorNum$suffix"
        return candidateFloors.firstOrNull { it == target || normalizeFloorKey(it) == floorNum }
            ?: if (candidateFloors.isEmpty()) target else candidateFloors.firstOrNull()
    }

    internal fun normalizeRoomKey(value: String): String =
        value.trim()
            .replace(Regex("""[室房寝]+$"""), "")
            .replace("宿舍", "")
            .replace(Regex("""[\s_-]+"""), "")
            .uppercase()

    internal fun roomMatchScore(roomName: String, roomNumber: String, query: String): Int {
        val q = normalizeRoomKey(query)
        if (q.isEmpty()) return 0
        val rawStripped = listOf(roomName, roomNumber)
            .map { it.trim().replace(Regex("""[室房寝]+$"""), "").replace("宿舍", "").uppercase() }
            .filter { it.isNotEmpty() }
        val candidates = rawStripped.map { normalizeRoomKey(it) }.filter { it.isNotEmpty() }
        if (candidates.any { it == q }) return 4
        val boundaryRegex = Regex("""(^|[^\d])${Regex.escape(q)}$""")
        if (rawStripped.any { boundaryRegex.containsMatchIn(it) }) return 3
        if (candidates.any { it.endsWith(q) || q.endsWith(it) }) return 2
        if (candidates.any { it.contains(q) }) return 1
        return 0
    }

    internal fun parseXituchengElectricityInfo(
        data: JSONObject,
        building: String,
        floor: String,
        room: String,
        meterNumber: String
    ): ElectricityInfo {
        fun optDouble(key: String): Double? {
            if (!data.has(key) || data.isNull(key)) return null
            val raw = data.opt(key)?.toString()?.trim().orEmpty()
            return if (raw.isEmpty() || raw == "null") null else raw.toDoubleOrNull()
        }
        val surplus = optDouble("surplus") ?: 0.0
        val price = optDouble("price")?.takeIf { it > 0.0 } ?: 0.48
        val totalConsumed = optDouble("vTotal") ?: optDouble("freeEnd")
        val time = data.optString("time").trim().takeIf { it != "null" }.orEmpty()
        val parName = data.optString("parName").trim().takeIf { it.isNotEmpty() && it != "null" } ?: building
        val floorName = data.optString("floorName").trim().takeIf { it.isNotEmpty() && it != "null" } ?: floor
        return ElectricityInfo(
            surplus = surplus,
            price = price,
            totalConsumedKwh = totalConsumed,
            time = time,
            building = parName,
            floor = floorName,
            room = room,
            meterNumber = meterNumber
        )
    }

    private fun parseJsonObject(body: String, path: String): JSONObject =
        try {
            JSONObject(body)
        } catch (_: Throwable) {
            throw IllegalStateException("电费接口($path)返回非 JSON 数据")
        }

    private fun firstNonBlank(obj: JSONObject, vararg keys: String): String {
        for (k in keys) {
            if (!obj.has(k) || obj.isNull(k)) continue
            val v = obj.opt(k)?.toString()?.trim().orEmpty()
            if (v.isNotEmpty() && v != "null") return v
        }
        return ""
    }
}
