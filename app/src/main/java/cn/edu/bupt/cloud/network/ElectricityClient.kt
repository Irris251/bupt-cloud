package cn.edu.bupt.cloud.network

import cn.edu.bupt.cloud.core.HostCookieJar
import cn.edu.bupt.cloud.core.HttpClient
import cn.edu.bupt.cloud.domain.DormBuilding
import cn.edu.bupt.cloud.domain.ElectricityInfo
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Client for BUPT dormitory electricity query (`https://app.bupt.edu.cn/buptdf/wap/default`).
 * API protocol & building metadata referenced from Windy-Dance/campus-api.
 */
object ElectricityClient {

    const val RECHARGE_URL = "https://app.bupt.edu.cn/buptdf/wap/default/chong"
    private const val ELEC_API_BASE = "https://app.bupt.edu.cn/buptdf/wap/default"
    private const val CAS_LOGIN_URL = "https://auth.bupt.edu.cn/authserver/login"

    private val AUTH_ERROR_MARKERS = listOf("未登录", "请先登录", "登录失效", "登录过期", "用户信息已失效", "重新进入页面")
    private val NOT_FOUND_MARKERS = listOf("未找到", "不存在", "无数据")

    private val SHAHE_FLOORS = listOf("1层", "2层", "3层", "4层", "5层", "6层", "强电")
    private val HAIDIAN_FLOORS_1_5 = listOf("1", "2", "3", "4", "5")

    val BUPT_BUILDINGS: List<DormBuilding> = listOf(
        // 沙河校区雁北园 (areaId = 2)
        DormBuilding("沙河校区雁北园A楼", "沙河校区雁北园A楼", 2, SHAHE_FLOORS),
        DormBuilding("沙河校区雁北园B楼", "沙河校区雁北园B楼", 2, SHAHE_FLOORS),
        DormBuilding("沙河校区雁北园C楼", "沙河校区雁北园C楼", 2, SHAHE_FLOORS),
        DormBuilding("沙河校区雁北园D1楼", "沙河校区雁北园D1楼", 2, SHAHE_FLOORS),
        DormBuilding("沙河校区雁北园D2楼", "沙河校区雁北园D2楼", 2, SHAHE_FLOORS),
        DormBuilding("沙河校区雁北园E楼", "沙河校区雁北园E楼", 2, SHAHE_FLOORS),
        // 沙河校区雁南园 (areaId = 2)
        DormBuilding("沙河校区雁南园S2楼", "沙河校区雁南园S2楼", 2, SHAHE_FLOORS),
        DormBuilding("沙河校区雁南园S3楼", "沙河校区雁南园S3楼", 2, SHAHE_FLOORS),
        DormBuilding("沙河校区雁南园S4楼", "沙河校区雁南园S4楼", 2, SHAHE_FLOORS),
        DormBuilding("沙河校区雁南园S5楼", "沙河校区雁南园S5楼", 2, SHAHE_FLOORS),
        DormBuilding("沙河校区雁南园S6楼", "沙河校区雁南园S6楼", 2, SHAHE_FLOORS),
        // 西土城/海淀校区学字楼 (areaId = 1)
        DormBuilding("f8067fcf9c4f48c6b2f8e793d64b7b65", "学一楼", 1, listOf("-1", "1", "2", "3", "4", "5")),
        DormBuilding("f2224047ad13475eb7091f910ae27585", "学二楼", 1, HAIDIAN_FLOORS_1_5),
        DormBuilding("f69719ee61454796b1574a314d136123", "学三楼", 1, HAIDIAN_FLOORS_1_5),
        DormBuilding("c526d2367cd24fcdac2538975d1bec75", "学四楼", 1, HAIDIAN_FLOORS_1_5),
        DormBuilding("a3d3473047464fba9196e224659cc377", "学五楼", 1, HAIDIAN_FLOORS_1_5),
        DormBuilding("ac3a79c0e22e495096577d3aef1f5532", "学六楼", 1, HAIDIAN_FLOORS_1_5),
        DormBuilding("f69719ee61454796b1574a314d136059", "学八楼", 1, HAIDIAN_FLOORS_1_5),
        DormBuilding("1c89629ec4fa41ba9773b092e3851c08", "学九楼", 1, HAIDIAN_FLOORS_1_5),
        DormBuilding("d5cf9743f0864692a18c25efb02bf16a", "学十楼", 1, HAIDIAN_FLOORS_1_5),
        DormBuilding("85a2e185790440e7978354838afb4f03", "学十一楼", 1, HAIDIAN_FLOORS_1_5),
        DormBuilding("90bc4ce8f4084b4f8695ad1fa319b839", "90学二十九楼", 1, emptyList())
    )

    fun buildingsForArea(areaId: Int): List<DormBuilding> =
        BUPT_BUILDINGS.filter { it.areaId == areaId }

    fun findBuilding(idOrName: String, fallbackAreaId: Int = 2): DormBuilding =
        BUPT_BUILDINGS.firstOrNull { it.id == idOrName || it.name == idOrName }
            ?: buildingsForArea(fallbackAreaId).firstOrNull()
            ?: BUPT_BUILDINGS.first()

    @Volatile
    private var cachedUser: String = ""

    @Volatile
    private var cachedJar: HostCookieJar? = null

    private val liveAreaIds = ConcurrentHashMap<Int, String>() // 1=西土城, 2=沙河 -> live areaid from chong page
    private val livePartsCache = ConcurrentHashMap<String, List<Pair<String, String>>>() // areaid -> (partmentId, partmentName)

    fun cachedCookiesForAppHost(): List<Pair<String, String>> =
        cachedJar?.cookiesForHost("app.bupt.edu.cn").orEmpty()

    /**
     * Adopts live `app.bupt.edu.cn` cookies from the embedded WebView so native queries
     * immediately inherit browser sessions (even after manual captcha verification).
     */
    fun adoptWebViewCookies(username: String, cookieHeader: String) {
        if (cookieHeader.isBlank()) return
        val jar = cachedJar ?: HostCookieJar()
        val lines = cookieHeader.split(';').map { it.trim() }.filter { it.contains('=') }
        if (lines.isEmpty()) return
        jar.absorb("app.bupt.edu.cn", mapOf("Set-Cookie" to lines))
        if (username.isNotBlank()) cachedUser = username.trim()
        cachedJar = jar
    }

    fun clearSession() {
        cachedUser = ""
        cachedJar = null
        liveAreaIds.clear()
        livePartsCache.clear()
    }

    /**
     * Mirrors Windy-Dance/campus-api's 2-step CAS -> EAI priming and parses live area IDs
     * from the `/buptdf/wap/default/chong` HTML page.
     */
    private fun primeSession(username: String, password: String, force: Boolean = false): HostCookieJar {
        val u = username.trim()
        require(u.isNotEmpty() && password.isNotEmpty()) { "请先在设置中填写统一身份认证学号和密码" }
        val existing = cachedJar
        if (!force && existing != null && cachedUser == u && existing.cookiesForHost("app.bupt.edu.cn").isNotEmpty()) {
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
            throw IllegalStateException("无法获取统一认证登录参数，请检查网络或使用下方「网页端充值」")
        }
        val captchaId = UcloudClient.extractCaptchaId(casGet.body)
        if (captchaId.isNotEmpty()) {
            throw IllegalStateException("统一认证触发图形验证码，请点击「在线充值」在网页端完成登录验证")
        }

        val postUrl = casGet.finalUrl.ifBlank { CAS_LOGIN_URL }
        val params = LinkedHashMap<String, String>()
        params["username"] = u
        params["password"] = password
        params["submit"] = "登录"
        params["type"] = "username_password"
        params["execution"] = execution
        params["_eventId"] = "submit"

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

        var chongResp = HttpClient.request(
            url = RECHARGE_URL,
            followRedirects = true,
            cookieJar = jar,
            maxHops = 12
        )
        if (chongResp.finalUrl.contains("authserver/login", ignoreCase = true)) {
            val ex2 = UcloudClient.extractExecution(chongResp.body)
            if (ex2.isNotEmpty() && UcloudClient.extractCaptchaId(chongResp.body).isEmpty()) {
                val p2 = LinkedHashMap<String, String>()
                p2["username"] = u
                p2["password"] = password
                p2["submit"] = "登录"
                p2["type"] = "username_password"
                p2["execution"] = ex2
                p2["_eventId"] = "submit"
                val url2 = chongResp.finalUrl
                chongResp = HttpClient.request(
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

        parseAreaIdsFromHtml(chongResp.body).forEach { (k, v) -> liveAreaIds[k] = v }

        cachedUser = u
        cachedJar = jar
        return jar
    }

    internal fun parseAreaIdsFromHtml(html: String): Map<Int, String> {
        if (html.isBlank()) return emptyMap()
        val found = LinkedHashMap<Int, String>()
        val optRegex = Regex(
            """<option[^>]*value\s*=\s*["']([^"']+)["'][^>]*>(.*?)</option>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        optRegex.findAll(html).forEach { m ->
            val value = m.groupValues[1].trim()
            val label = m.groupValues[2].replace(Regex("""<[^>]+>"""), "").trim()
            if (value.isEmpty() || label.isEmpty()) return@forEach
            when {
                label.contains("沙河") -> found[2] = value
                label.contains("西土城") || label.contains("海淀") || label.contains("本部") -> found[1] = value
            }
        }
        return found
    }

    private fun postApi(
        username: String,
        password: String,
        path: String,
        params: Map<String, String>,
        retryOnAuthFail: Boolean = true,
        transientRetriesLeft: Int = 1
    ): Pair<Any, HostCookieJar> {
        val jar = primeSession(username, password, force = !retryOnAuthFail)
        val resp = HttpClient.request(
            url = "$ELEC_API_BASE$path",
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/x-www-form-urlencoded",
                "Accept" to "application/json, text/plain, */*",
                "Origin" to "https://app.bupt.edu.cn",
                "Referer" to RECHARGE_URL,
                "X-Requested-With" to "XMLHttpRequest"
            ),
            body = HttpClient.formEncode(params),
            followRedirects = false,
            cookieJar = jar
        )

        val trimmed = resp.body.trim()
        val isAuthRedirect = resp.code in listOf(301, 302, 303, 307, 308) ||
            resp.code in listOf(401, 403) ||
            trimmed.isEmpty() ||
            trimmed.startsWith("<")

        if (isAuthRedirect) {
            if (retryOnAuthFail) {
                clearSession()
                return postApi(username, password, path, params, retryOnAuthFail = false, transientRetriesLeft = transientRetriesLeft)
            }
            throw IllegalStateException("电费平台登录态已失效，请检查校园网或统一认证后重试")
        }

        return try {
            extractEnvelopeData(trimmed, path) to jar
        } catch (e: AuthExpiredException) {
            if (retryOnAuthFail) {
                clearSession()
                return postApi(username, password, path, params, retryOnAuthFail = false, transientRetriesLeft = transientRetriesLeft)
            }
            throw IllegalStateException(e.message ?: "电费平台鉴权失败")
        } catch (e: UpstreamConnectException) {
            if (transientRetriesLeft > 0) {
                try {
                    Thread.sleep(450L)
                } catch (_: InterruptedException) {
                }
                return postApi(
                    username,
                    password,
                    path,
                    params,
                    retryOnAuthFail = retryOnAuthFail,
                    transientRetriesLeft = transientRetriesLeft - 1
                )
            }
            throw e
        }
    }

    private fun fetchLiveParts(
        username: String,
        password: String,
        areaIdStr: String
    ): List<Pair<String, String>> {
        livePartsCache[areaIdStr]?.let { if (it.isNotEmpty()) return it }
        return try {
            val (partsRaw, _) = postApi(
                username,
                password,
                "/part",
                mapOf("areaid" to areaIdStr),
                transientRetriesLeft = 1
            )
            val parsed = parsePartItems(partsRaw)
            if (parsed.isNotEmpty()) livePartsCache[areaIdStr] = parsed
            parsed
        } catch (_: Throwable) {
            emptyList()
        }
    }

    internal fun parsePartItems(raw: Any): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        when (raw) {
            is JSONArray -> {
                for (i in 0 until raw.length()) {
                    val o = raw.optJSONObject(i) ?: continue
                    val pid = firstNonBlank(o, "partmentId", "partment_id", "id")
                    val pname = firstNonBlank(o, "partmentName", "partment_name", "name").ifEmpty { pid }
                    if (pid.isNotEmpty()) out += pid to pname
                }
            }
            is JSONObject -> {
                val keys = raw.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = raw.opt(k)
                    when (v) {
                        is JSONObject -> {
                            val pid = firstNonBlank(v, "partmentId", "partment_id", "id").ifEmpty { k }
                            val pname = firstNonBlank(v, "partmentName", "partment_name", "name").ifEmpty { pid }
                            if (pid.isNotEmpty()) out += pid to pname
                        }
                        is String -> if (v.isNotBlank()) out += k to v.trim()
                    }
                }
            }
        }
        return out
    }

    internal fun matchLivePartmentId(
        building: DormBuilding,
        liveParts: List<Pair<String, String>>
    ): String? {
        if (liveParts.isEmpty()) return null
        val targetFull = building.name.trim()
        val targetShort = targetFull.removePrefix("沙河校区").trim()
        val targetToken = Regex("""([A-Z]\d?|S\d+|学[一二三四五六七八九十百\d]+)楼?""").find(targetShort)?.value.orEmpty()

        liveParts.firstOrNull { (pid, pname) -> pid == building.id || pname == targetFull }?.let { return it.first }
        liveParts.firstOrNull { (_, pname) -> pname.removePrefix("沙河校区").trim() == targetShort }?.let { return it.first }
        if (targetToken.isNotEmpty()) {
            liveParts.firstOrNull { (_, pname) -> pname.contains(targetToken, ignoreCase = true) }?.let { return it.first }
        }
        return liveParts.firstOrNull { (_, pname) ->
            pname.contains(targetShort, ignoreCase = true) || targetShort.contains(pname.removePrefix("沙河校区").trim(), ignoreCase = true)
        }?.first
    }

    fun queryElectricity(
        username: String,
        password: String,
        building: DormBuilding,
        roomInput: String,
        explicitFloor: String = ""
    ): Pair<ElectricityInfo, HostCookieJar> {
        val roomStr = roomInput.trim()
        require(roomStr.isNotEmpty()) { "请输入宿舍房间号（如 512 / 308）" }

        // Ensure session primed so liveAreaIds from chong HTML are populated
        primeSession(username, password)
        val areaIdStr = liveAreaIds[building.areaId] ?: building.areaId.toString()

        val targetFloorName = if (explicitFloor.isNotBlank()) {
            val f = explicitFloor.trim()
            if (building.areaId == 2 && !f.endsWith("层") && f.all { it.isDigit() }) "${f}层" else f
        } else {
            inferFloorName(roomStr, building.defaultFloors, building.areaId)
                ?: building.defaultFloors.firstOrNull()
                ?: if (building.areaId == 2) "1层" else "1"
        }

        // 1. Resolve live partmentId from /part first so stale static IDs never break queries
        val liveParts = fetchLiveParts(username, password, areaIdStr)
        val activePartmentId = matchLivePartmentId(building, liveParts) ?: building.id

        // 2. Resolve floorId via /floor (if /floor hits upstream code 7 on Shahe, try direct floorName fallback to /drom)
        var resolvedFloorId = ""
        var resolvedFloorName = targetFloorName
        var floorErr: Throwable? = null
        try {
            val floorsRaw = postApi(
                username,
                password,
                "/floor",
                mapOf("partmentId" to activePartmentId, "areaid" to areaIdStr)
            ).first
            val floorsArr = floorsRaw as? JSONArray ?: JSONArray()
            val allFloors = mutableListOf<Pair<String, String>>()
            for (i in 0 until floorsArr.length()) {
                val fObj = floorsArr.optJSONObject(i) ?: continue
                val fname = firstNonBlank(fObj, "floorName", "floor_name")
                val fid = firstNonBlank(fObj, "floorId", "floor_id").ifEmpty { fname }
                if (fid.isEmpty()) continue
                allFloors += fname to fid
                if (fname == targetFloorName || fname.replace("层", "") == targetFloorName.replace("层", "")) {
                    resolvedFloorId = fid
                    resolvedFloorName = fname
                }
            }
            if (resolvedFloorId.isEmpty() && allFloors.isNotEmpty()) {
                resolvedFloorName = allFloors.first().first
                resolvedFloorId = allFloors.first().second
            }
        } catch (e: Throwable) {
            floorErr = e
            if (building.areaId == 2) {
                // On Shahe campus, floorId is commonly identical to floorName (e.g. "2层"); try direct /drom before failing
                resolvedFloorId = targetFloorName
                resolvedFloorName = targetFloorName
            } else {
                throw decorateElectricityError(e, building.areaId, areaIdStr, activePartmentId)
            }
        }

        if (resolvedFloorId.isEmpty()) {
            throw IllegalStateException("未在「${building.name}」找到楼层「$targetFloorName」")
        }

        // 3. Resolve room dromNum
        val (roomsRaw, _) = try {
            postApi(
                username,
                password,
                "/drom",
                mapOf("partmentId" to activePartmentId, "floorId" to resolvedFloorId, "areaid" to areaIdStr)
            )
        } catch (e: Throwable) {
            val primaryErr = if (floorErr != null && e is UpstreamConnectException) floorErr else e
            throw decorateElectricityError(primaryErr, building.areaId, areaIdStr, activePartmentId)
        }
        val roomsArr = roomsRaw as? JSONArray ?: JSONArray()
        var bestScore = 0
        var bestRoomName = ""
        var bestRoomNum = ""
        for (i in 0 until roomsArr.length()) {
            val rObj = roomsArr.optJSONObject(i) ?: continue
            val rName = firstNonBlank(rObj, "dromName", "drom_name")
            val rNum = firstNonBlank(rObj, "dromNum", "dromNumber", "dromId", "drom_num", "drom_id")
                .ifEmpty { rName }
            val score = roomMatchScore(rName, rNum, roomStr)
            if (score > bestScore && rNum.isNotEmpty()) {
                bestScore = score
                bestRoomName = rName.ifEmpty { roomStr }
                bestRoomNum = rNum
            }
        }
        if (bestRoomNum.isEmpty()) {
            throw IllegalStateException("未在「${building.name} $resolvedFloorName」找到宿舍「$roomStr」，请核对楼层或房间号")
        }

        // 4. Query electricity balance
        val (meterRaw, jar) = try {
            postApi(
                username,
                password,
                "/search",
                mapOf(
                    "partmentId" to activePartmentId,
                    "floorId" to resolvedFloorId,
                    "dromNumber" to bestRoomNum,
                    "areaid" to areaIdStr
                )
            )
        } catch (e: Throwable) {
            throw decorateElectricityError(e, building.areaId, areaIdStr, activePartmentId)
        }
        val meterObj = meterRaw as? JSONObject
            ?: throw IllegalStateException("电费查询返回数据格式异常")

        val info = parseElectricityInfo(
            data = meterObj,
            building = building.name,
            floor = resolvedFloorName,
            room = bestRoomName,
            meterNumber = bestRoomNum
        )
        return info to jar
    }

    private fun firstNonBlank(obj: JSONObject, vararg keys: String): String {
        for (k in keys) {
            if (!obj.has(k) || obj.isNull(k)) continue
            val v = obj.opt(k)?.toString()?.trim().orEmpty()
            if (v.isNotEmpty() && v != "null") return v
        }
        return ""
    }

    private fun decorateElectricityError(
        err: Throwable,
        areaId: Int,
        resolvedAreaId: String,
        partmentId: String
    ): IllegalStateException {
        if (err is UpstreamConnectException) {
            val campus = if (areaId == 2) "沙河" else "西土城"
            return IllegalStateException(
                "北邮电费平台连接${campus}电表后端超时（${err.path} 返回 ${err.rawCode}，areaid=$resolvedAreaId，楼栋=$partmentId）。" +
                    "这通常是学校电费上游接口暂时不可用或维护中，可点击下方「打开官方网页端」确认或稍后重试。"
            )
        }
        val base = err.message ?: "电费查询失败"
        return if (areaId == 1 && !base.contains("西土城")) {
            IllegalStateException("$base（西土城部分宿舍楼可能不兼容此接口，可点下方「打开官方网页端」查看）")
        } else {
            IllegalStateException(base)
        }
    }

    internal class AuthExpiredException(message: String) : IllegalStateException(message)
    internal class UpstreamConnectException(
        val path: String,
        val rawCode: String,
        message: String
    ) : IllegalStateException(message)

    internal fun extractEnvelopeData(body: String, path: String): Any {
        val root = try {
            JSONObject(body)
        } catch (_: Throwable) {
            throw IllegalStateException("电费接口($path)返回非 JSON 数据")
        }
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
            if (status == "1" && (msg.startsWith("7") || msg.startsWith("28") || msg.startsWith("6"))) {
                throw UpstreamConnectException(
                    path = path,
                    rawCode = "e=$status, m=$msg",
                    message = "电费接口($path)上游电表服务器连接异常：$msg (code=$status)"
                )
            }
            val detail = when {
                msg.isNotEmpty() && msg != status -> "$msg (code=$status)"
                msg.isNotEmpty() -> "code=$msg"
                else -> "code=$status"
            }
            throw IllegalStateException("电费接口($path)错误：$detail")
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

    internal fun inferFloorName(roomStr: String, candidateFloors: List<String>, areaId: Int): String? {
        val digitGroups = Regex("""\d+""").findAll(roomStr).map { it.value }.toList()
        if (digitGroups.isEmpty()) return candidateFloors.firstOrNull()
        val roomDigits = digitGroups.last()
        val floorNum = if (roomDigits.length >= 3) {
            roomDigits.dropLast(2)
        } else {
            roomDigits
        }
        val suffix = if (areaId == 2) "层" else ""
        val target = "$floorNum$suffix"
        return candidateFloors.firstOrNull { it == target || it.replace("层", "") == floorNum }
            ?: if (candidateFloors.isEmpty()) target else candidateFloors.firstOrNull()
    }

    internal fun normalizeRoomKey(value: String): String =
        value.trim().replace(Regex("""[\s_-]+"""), "").uppercase()

    internal fun roomMatchScore(roomName: String, roomNumber: String, query: String): Int {
        val q = normalizeRoomKey(query)
        if (q.isEmpty()) return 0
        val candidates = listOf(normalizeRoomKey(roomName), normalizeRoomKey(roomNumber)).filter { it.isNotEmpty() }
        if (candidates.any { it == q }) return 3
        if (candidates.any { it.endsWith(q) || q.endsWith(it) }) return 2
        if (candidates.any { it.contains(q) }) return 1
        return 0
    }

    internal fun parseElectricityInfo(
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
        val price = optDouble("price") ?: 0.48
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
}
