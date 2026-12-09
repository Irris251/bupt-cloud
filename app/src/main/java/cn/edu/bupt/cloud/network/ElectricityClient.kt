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
 * API protocol & base building metadata referenced from Windy-Dance/campus-api,
 * updated for Shahe dormitory renaming (雁北园 1-6号楼 = 原 A/B/C/D1/D2/E, 雁南园 1-5号楼 = 原 S2-S6, 雁西园).
 */
object ElectricityClient {

    const val RECHARGE_URL = "https://app.bupt.edu.cn/buptdf/wap/default/chong"
    private const val ELEC_API_BASE = "https://app.bupt.edu.cn/buptdf/wap/default"
    private const val CAS_LOGIN_URL = "https://auth.bupt.edu.cn/authserver/login"

    private val AUTH_ERROR_MARKERS = listOf("未登录", "请先登录", "登录失效", "登录过期", "用户信息已失效", "重新进入页面")
    private val NOT_FOUND_MARKERS = listOf("未找到", "不存在", "无数据")

    private val SHAHE_FLOORS = listOf("1层", "2层", "3层", "4层", "5层", "6层", "强电")
    private val HAIDIAN_FLOORS_1_5 = listOf("1", "2", "3", "4", "5")

    private fun shaheBuilding(
        park: String,
        num: Int,
        legacyLetter: String? = null
    ): DormBuilding {
        val fullNew = "沙河校区${park}园${num}号楼"
        val shortNew = "${park}园${num}号楼"
        val compactNew = "${park}${num}号楼"
        val display = if (legacyLetter != null) {
            "${park}${num}号楼(原${legacyLetter})"
        } else {
            "${park}${num}号楼"
        }
        val aliasList = buildList {
            add(fullNew)
            add(shortNew)
            add("沙河校区${park}${num}号楼")
            add(compactNew)
            if (legacyLetter != null) {
                add("沙河校区${park}园${legacyLetter}楼")
                add("${park}园${legacyLetter}楼")
                add("${park}${legacyLetter}楼")
                add("${park}${legacyLetter}")
            }
        }
        return DormBuilding(
            id = fullNew,
            name = fullNew,
            areaId = 2,
            defaultFloors = SHAHE_FLOORS,
            displayLabel = display,
            aliases = aliasList
        )
    }

    val BUPT_BUILDINGS: List<DormBuilding> = listOf(
        // 沙河校区雁北园 1-6号楼 (原 A/B/C/D1/D2/E)
        shaheBuilding("雁北", 1, "A"),
        shaheBuilding("雁北", 2, "B"),
        shaheBuilding("雁北", 3, "C"),
        shaheBuilding("雁北", 4, "D1"),
        shaheBuilding("雁北", 5, "D2"),
        shaheBuilding("雁北", 6, "E"),
        // 沙河校区雁南园 1-5号楼 (原 S2/S3/S4/S5/S6)
        shaheBuilding("雁南", 1, "S2"),
        shaheBuilding("雁南", 2, "S3"),
        shaheBuilding("雁南", 3, "S4"),
        shaheBuilding("雁南", 4, "S5"),
        shaheBuilding("雁南", 5, "S6"),
        // 沙河校区雁西园 研究生公寓 1-6号楼
        shaheBuilding("雁西", 1, null),
        shaheBuilding("雁西", 2, null),
        shaheBuilding("雁西", 3, null),
        shaheBuilding("雁西", 4, null),
        shaheBuilding("雁西", 5, null),
        shaheBuilding("雁西", 6, null),
        // 西土城/海淀校区学字楼 (areaId = 1)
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

    fun buildingsForArea(areaId: Int): List<DormBuilding> =
        BUPT_BUILDINGS.filter { it.areaId == areaId }

    fun findBuilding(
        idOrName: String,
        fallbackAreaId: Int = 2,
        livePool: List<DormBuilding> = emptyList()
    ): DormBuilding {
        val q = idOrName.trim()
        if (q.isNotEmpty()) {
            // Check live buildings first
            livePool.firstOrNull { b -> matchesBuildingKey(b, q) }?.let { return it }
            // Check built-in catalog (handles legacy D2 -> 5号楼 migration seamlessly)
            BUPT_BUILDINGS.firstOrNull { b -> matchesBuildingKey(b, q) }?.let { matchedStatic ->
                // If livePool exists, map matched static building to its live counterpart
                if (livePool.isNotEmpty()) {
                    livePool.firstOrNull { live ->
                        live.id == matchedStatic.id ||
                            matchedStatic.aliases.any { a ->
                                live.name.equals(a, ignoreCase = true) ||
                                    live.id.equals(a, ignoreCase = true) ||
                                    live.aliases.any { la -> la.equals(a, ignoreCase = true) }
                            }
                    }?.let { return it }
                }
                return matchedStatic
            }
        }
        return livePool.firstOrNull()
            ?: buildingsForArea(fallbackAreaId).firstOrNull()
            ?: BUPT_BUILDINGS.first()
    }

    private fun matchesBuildingKey(b: DormBuilding, q: String): Boolean {
        if (b.id.equals(q, ignoreCase = true) ||
            b.name.equals(q, ignoreCase = true) ||
            b.displayLabel.equals(q, ignoreCase = true)
        ) return true
        return b.aliases.any { it.equals(q, ignoreCase = true) }
    }

    @Volatile
    private var cachedUser: String = ""

    @Volatile
    private var cachedJar: HostCookieJar? = null

    private val liveAreaIds = ConcurrentHashMap<Int, String>() // 1=西土城, 2=沙河 -> live areaid from chong HTML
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
     * Fetches the live building list for [areaId] directly from `POST /part` and annotates
     * renamed Shahe buildings with legacy letters (e.g. `雁北5号楼(原D2)`).
     */
    fun fetchBuildingsForArea(
        username: String,
        password: String,
        areaId: Int
    ): List<DormBuilding> {
        primeSession(username, password)
        val areaIdStr = liveAreaIds[areaId] ?: areaId.toString()
        val parts = fetchLiveParts(username, password, areaIdStr)
        if (parts.isEmpty()) return emptyList()
        return parts.map { (pid, pname) -> toLiveDormBuilding(pid, pname, areaId) }
    }

    internal fun toLiveDormBuilding(partmentId: String, partmentName: String, areaId: Int): DormBuilding {
        val cleanName = partmentName.ifBlank { partmentId }.trim()
        val staticMatch = BUPT_BUILDINGS.firstOrNull { b ->
            b.areaId == areaId && (
                b.id.equals(partmentId, ignoreCase = true) ||
                    b.name.equals(cleanName, ignoreCase = true) ||
                    b.aliases.any { a ->
                        a.equals(cleanName, ignoreCase = true) ||
                            a.equals(partmentId, ignoreCase = true) ||
                            cleanName.removePrefix("沙河校区").equals(a.removePrefix("沙河校区"), ignoreCase = true)
                    }
                )
        }
        val label = staticMatch?.displayLabel?.ifBlank { null } ?: annotateDisplayLabel(cleanName)
        val floors = staticMatch?.defaultFloors ?: if (areaId == 2) SHAHE_FLOORS else HAIDIAN_FLOORS_1_5
        val mergedAliases = linkedSetOf<String>().apply {
            add(partmentId)
            add(cleanName)
            add(cleanName.removePrefix("沙河校区").trim())
            staticMatch?.aliases?.let { addAll(it) }
        }.filter { it.isNotBlank() }

        return DormBuilding(
            id = partmentId,
            name = cleanName,
            areaId = areaId,
            defaultFloors = floors,
            displayLabel = label,
            aliases = mergedAliases
        )
    }

    internal fun annotateDisplayLabel(rawName: String): String {
        val trimmed = rawName.removePrefix("沙河校区").trim()
        val yanbeiMap = mapOf("1" to "A", "2" to "B", "3" to "C", "4" to "D1", "5" to "D2", "6" to "E")
        val yannanMap = mapOf("1" to "S2", "2" to "S3", "3" to "S4", "4" to "S5", "5" to "S6")
        val yanbeiLetterToNum = yanbeiMap.entries.associate { (k, v) -> v to k }
        val yannanLetterToNum = yannanMap.entries.associate { (k, v) -> v to k }

        Regex("""雁北园?([1-6])号?楼?""").find(trimmed)?.let { m ->
            val n = m.groupValues[1]
            val old = yanbeiMap[n]
            if (old != null) return "雁北${n}号楼(原$old)"
        }
        Regex("""雁北园?(D1|D2|[ABCE])楼?""", RegexOption.IGNORE_CASE).find(trimmed)?.let { m ->
            val letter = m.groupValues[1].uppercase()
            val num = yanbeiLetterToNum[letter]
            if (num != null) return "雁北${num}号楼(原$letter)"
        }
        Regex("""雁南园?([1-5])号?楼?""").find(trimmed)?.let { m ->
            val n = m.groupValues[1]
            val old = yannanMap[n]
            if (old != null) return "雁南${n}号楼(原$old)"
        }
        Regex("""雁南园?(S[2-6])楼?""", RegexOption.IGNORE_CASE).find(trimmed)?.let { m ->
            val letter = m.groupValues[1].uppercase()
            val num = yannanLetterToNum[letter]
            if (num != null) return "雁南${num}号楼(原$letter)"
        }
        Regex("""雁西园?(\d+)号?楼?""").find(trimmed)?.let { m ->
            return "雁西${m.groupValues[1]}号楼"
        }
        return trimmed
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
                    Thread.sleep(400L)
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
                val nested = raw.optJSONArray("list") ?: raw.optJSONArray("rows") ?: raw.optJSONArray("items")
                if (nested != null) return parsePartItems(nested)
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
        val aliasKeys = linkedSetOf<String>().apply {
            add(building.id.trim())
            add(building.name.trim())
            add(building.name.removePrefix("沙河校区").trim())
            building.aliases.forEach { add(it.trim()) }
        }.filter { it.isNotEmpty() }

        // 1. Exact ID or exact name match against any alias (covers both new "5号楼" and legacy "D2楼")
        for (alias in aliasKeys) {
            liveParts.firstOrNull { (pid, pname) ->
                pid.equals(alias, ignoreCase = true) ||
                    pname.equals(alias, ignoreCase = true) ||
                    pname.removePrefix("沙河校区").trim().equals(alias.removePrefix("沙河校区").trim(), ignoreCase = true)
            }?.let { return it.first }
        }

        // 2. Normalized key match (strips spaces/hyphens/"沙河校区"/"园")
        fun norm(s: String): String =
            s.replace("沙河校区", "")
                .replace("园", "")
                .replace(Regex("""[\s_-]+"""), "")
                .uppercase()

        val normAliases = aliasKeys.map(::norm).filter { it.isNotEmpty() }
        for (na in normAliases) {
            liveParts.firstOrNull { (pid, pname) ->
                val np = norm(pname)
                val nid = norm(pid)
                np == na || nid == na || np.contains(na) || na.contains(np)
            }?.let { return it.first }
        }
        return null
    }

    internal fun buildCandidatePartmentIds(
        building: DormBuilding,
        liveParts: List<Pair<String, String>>
    ): List<String> {
        val out = LinkedHashSet<String>()
        // 1. Live matched partmentId from /part ALWAYS goes first
        matchLivePartmentId(building, liveParts)?.let { out += it }
        // 2. Selected building's primary ID and short name
        if (building.id.isNotBlank()) out += building.id
        if (building.name.isNotBlank()) out += building.name
        val shortName = building.name.removePrefix("沙河校区").trim()
        if (shortName.isNotBlank()) out += shortName
        // 3. Full new/legacy aliases (e.g. 沙河校区雁北园5号楼, 雁北园5号楼, 沙河校区雁北园D2楼, 雁北园D2楼)
        building.aliases.forEach { alias ->
            if (alias.length >= 4) out += alias
        }
        return out.toList()
    }

    fun queryElectricity(
        username: String,
        password: String,
        building: DormBuilding,
        roomInput: String,
        explicitFloor: String = ""
    ): Pair<ElectricityInfo, HostCookieJar> {
        val roomStr = roomInput.trim()
        require(roomStr.isNotEmpty()) { "请输入宿舍房间号（如 203 / 512）" }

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

        // 1. Resolve live /part list and build ordered candidate partmentIds (live match -> new n号楼 -> legacy letter)
        val liveParts = fetchLiveParts(username, password, areaIdStr)
        val candidates = buildCandidatePartmentIds(building, liveParts)

        var activePartmentId = candidates.firstOrNull() ?: building.id
        var allFloors = emptyList<Pair<String, String>>()
        var lastFloorErr: Throwable? = null

        for (candidateId in candidates) {
            try {
                val floorsRaw = postApi(
                    username,
                    password,
                    "/floor",
                    mapOf("partmentId" to candidateId, "areaid" to areaIdStr),
                    transientRetriesLeft = if (candidateId == candidates.first()) 1 else 0
                ).first
                val parsedFloors = parseFloorItems(floorsRaw)
                if (parsedFloors.isNotEmpty()) {
                    activePartmentId = candidateId
                    allFloors = parsedFloors
                    lastFloorErr = null
                    break
                }
            } catch (e: Throwable) {
                lastFloorErr = e
                // Continue trying remaining name candidates (e.g., new 5号楼 vs legacy D2楼)
            }
        }

        // Resolve target floor(s) to query rooms from
        val floorsToTry = mutableListOf<Pair<String, String>>()
        if (allFloors.isNotEmpty()) {
            val targetKey = normalizeFloorKey(targetFloorName)
            val matched = allFloors.firstOrNull { (fname, fid) ->
                fname == targetFloorName ||
                    normalizeFloorKey(fname) == targetKey ||
                    normalizeFloorKey(fid) == targetKey
            }
            if (matched != null) {
                floorsToTry += matched
            }
            if (explicitFloor.isBlank()) {
                allFloors.forEach { pair ->
                    if (floorsToTry.none { it.second == pair.second }) floorsToTry += pair
                }
            } else if (floorsToTry.isEmpty()) {
                floorsToTry += allFloors.first()
            }
        } else if (building.areaId == 2) {
            // Last-resort direct Shahe floorId attempt if /floor itself failed across all candidates
            floorsToTry += targetFloorName to targetFloorName
            val bareNum = normalizeFloorKey(targetFloorName)
            if (bareNum.isNotEmpty() && bareNum != targetFloorName) {
                floorsToTry += targetFloorName to bareNum
            }
        } else {
            throw decorateElectricityError(
                lastFloorErr ?: IllegalStateException("未在「${building.shortLabel}」找到楼层「$targetFloorName」"),
                building.areaId,
                areaIdStr,
                activePartmentId,
                liveParts.size
            )
        }

        // 2. Resolve room dromNum via /drom (checks preferred floor first, then falls back across other floors if auto-inferred)
        var resolvedFloorName = targetFloorName
        var resolvedFloorId = ""
        var bestRoomName = ""
        var bestRoomNum = ""
        var lastDromErr: Throwable? = null

        val maxFloorProbes = if (explicitFloor.isBlank()) minOf(floorsToTry.size, 6) else 1
        for (idx in 0 until maxFloorProbes) {
            val (fname, fid) = floorsToTry[idx]
            try {
                val (roomsRaw, _) = postApi(
                    username,
                    password,
                    "/drom",
                    mapOf("partmentId" to activePartmentId, "floorId" to fid, "areaid" to areaIdStr),
                    transientRetriesLeft = if (idx == 0) 1 else 0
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
            } catch (e: Throwable) {
                lastDromErr = e
            }
        }

        if (bestRoomNum.isEmpty()) {
            val err = lastFloorErr ?: lastDromErr
            if (err != null) {
                throw decorateElectricityError(err, building.areaId, areaIdStr, activePartmentId, liveParts.size)
            }
            throw IllegalStateException("未在「${building.shortLabel} $resolvedFloorName」找到宿舍「$roomStr」，请核对楼层或房间号")
        }

        // 3. Query electricity balance via /search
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
            throw decorateElectricityError(e, building.areaId, areaIdStr, activePartmentId, liveParts.size)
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
        partmentId: String,
        livePartCount: Int
    ): IllegalStateException {
        if (err is UpstreamConnectException) {
            val campus = if (areaId == 2) "沙河" else "西土城"
            return IllegalStateException(
                "北邮电费平台连接${campus}电表后端失败（${err.path} 返回 ${err.rawCode}，areaid=$resolvedAreaId，楼栋=$partmentId，实时楼栋数=$livePartCount）。" +
                    "可点击下方「打开官方网页端」直接查看或充值。"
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
