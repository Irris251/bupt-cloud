package cn.edu.bupt.cloud.network

import cn.edu.bupt.cloud.core.HostCookieJar
import cn.edu.bupt.cloud.core.HttpBytesResponse
import cn.edu.bupt.cloud.core.HttpClient
import cn.edu.bupt.cloud.domain.UcloudAssignmentDetail
import cn.edu.bupt.cloud.domain.UcloudAttachment
import cn.edu.bupt.cloud.domain.UcloudCourse
import cn.edu.bupt.cloud.domain.UcloudSession
import cn.edu.bupt.cloud.domain.UcloudTodo
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.Base64
import java.util.concurrent.Executors

sealed class CasLoginStepResult {
    data class Success(val session: UcloudSession) : CasLoginStepResult()
    data class CaptchaRequired(
        val pendingSession: UcloudPendingCas,
        val imageBytes: ByteArray
    ) : CasLoginStepResult()
}

data class UcloudPendingCas(
    val username: String,
    val password: String,
    val execution: String,
    val postUrl: String,
    val cookieJar: HostCookieJar
)

data class QrSignOutcome(
    val success: Boolean,
    val message: String,
    val session: UcloudSession
)

enum class DeadlineUrgency {
    CRITICAL, // 已截止或不足 24 小时（红色）
    SOON,     // 剩 1-3 天（橙色）
    NORMAL,   // 剩 4-5 天（黄色）
    RELAXED   // 剩 6 天及以上（绿色）
}

data class DeadlineCountdown(
    val label: String,
    val urgency: DeadlineUrgency,
    val minutesLeft: Long = 0L
)

/**
 * Client for BUPT Unified Authentication (auth.bupt.edu.cn) & UCloud (apiucloud.bupt.edu.cn).
 * Handles CAS login (with inline captcha flow if triggered), BladeX role-scoped OAuth token,
 * homework reading, multipart file upload, assignment submission, and classroom QR sign-in.
 */
object UcloudClient {

    private const val UCLOUD_API = "https://apiucloud.bupt.edu.cn"
    private const val CAS_BASE = "https://auth.bupt.edu.cn/authserver/login"
    private const val UCLOUD_SERVICE = "https://ucloud.bupt.edu.cn/uclass"
    private const val PORTAL_BASIC = "Basic c3dvcmQ6c3dvcmRfc2VjcmV0"
    private const val TOKEN_BUFFER_MS = 60_000L

    fun beginCasLogin(username: String, password: String): CasLoginStepResult {
        val u = username.trim()
        require(u.isNotEmpty() && password.isNotEmpty()) { "请填写学号与统一认证密码" }

        val casUrl = "$CAS_BASE?service=${URLEncoder.encode(UCLOUD_SERVICE, "UTF-8")}"
        val jar = HostCookieJar()
        val getResp = HttpClient.request(
            url = casUrl,
            followRedirects = true,
            stopOnTicket = true,
            cookieJar = jar
        )

        val immediateTicket = extractTicket(getResp.location) ?: extractTicket(getResp.finalUrl)
        if (immediateTicket != null) {
            return CasLoginStepResult.Success(exchangeTicketForSession(u, password, immediateTicket))
        }

        if (getResp.code !in 200..299) {
            throw IllegalStateException("统一认证页打开失败（HTTP ${getResp.code}）")
        }

        val execution = extractExecution(getResp.body)
        if (execution.isEmpty()) {
            throw IllegalStateException("统一认证页面缺少 execution 参数（请确认网络连接）")
        }

        val postUrl = getResp.finalUrl.ifEmpty { casUrl }
        val pending = UcloudPendingCas(u, password, execution, postUrl, jar)
        val captchaId = extractCaptchaId(getResp.body)
        if (captchaId.isNotEmpty()) {
            val capUrl = "https://auth.bupt.edu.cn/authserver/captcha?captchaId=${URLEncoder.encode(captchaId, "UTF-8")}&r=${System.currentTimeMillis()}"
            val img = HttpClient.getBytes(capUrl, cookieJar = jar)
            if (img.code in 200..299 && img.bytes.isNotEmpty()) {
                return CasLoginStepResult.CaptchaRequired(pending, img.bytes)
            }
        }

        return CasLoginStepResult.Success(submitCasCredentials(pending, captcha = null))
    }

    fun completeCasLogin(pending: UcloudPendingCas, captcha: String): UcloudSession =
        submitCasCredentials(pending, captcha.trim())

    private fun submitCasCredentials(pending: UcloudPendingCas, captcha: String?): UcloudSession {
        val params = LinkedHashMap<String, String>()
        params["username"] = pending.username
        params["password"] = pending.password
        if (!captcha.isNullOrEmpty()) params["captcha"] = captcha
        params["submit"] = "登录"
        params["type"] = "username_password"
        params["execution"] = pending.execution
        params["_eventId"] = "submit"

        val postResp = HttpClient.request(
            url = pending.postUrl,
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/x-www-form-urlencoded",
                "Referer" to pending.postUrl
            ),
            body = HttpClient.formEncode(params),
            followRedirects = false,
            cookieJar = pending.cookieJar
        )

        var ticket = extractTicket(postResp.location) ?: extractTicket(postResp.finalUrl)
        if (ticket == null && postResp.code in listOf(301, 302, 303, 307, 308) && postResp.location.isNotEmpty()) {
            val followResp = HttpClient.request(
                url = postResp.location,
                followRedirects = true,
                stopOnTicket = true,
                cookieJar = pending.cookieJar,
                maxHops = 5
            )
            ticket = extractTicket(followResp.location) ?: extractTicket(followResp.finalUrl)
        }

        if (ticket == null) {
            val plain = stripHtml(postResp.body)
            val errMsg = when {
                plain.contains("验证码") -> "验证码错误或已失效，请重试"
                plain.contains("Invalid credentials", ignoreCase = true) ||
                    plain.contains("用户名或密码") ||
                    plain.contains("账号或密码") -> "统一认证学号或密码错误"
                postResp.code == 423 -> "账号被临时锁定（HTTP 423），请稍后再试"
                postResp.code == 401 || postResp.code == 200 -> "统一认证失败（HTTP ${postResp.code}），请核对密码"
                else -> "统一认证未返回 ticket（HTTP ${postResp.code}）"
            }
            throw IllegalStateException(errMsg)
        }

        return exchangeTicketForSession(pending.username, pending.password, ticket)
    }

    private fun exchangeTicketForSession(username: String, password: String, ticket: String): UcloudSession {
        val tokResp = HttpClient.request(
            url = "$UCLOUD_API/ykt-basics/oauth/token",
            method = "POST",
            headers = mapOf(
                "Authorization" to PORTAL_BASIC,
                "Tenant-Id" to "000000",
                "Accept" to "application/json",
                "Content-Type" to "application/x-www-form-urlencoded",
                "Referer" to "https://ucloud.bupt.edu.cn/"
            ),
            body = HttpClient.formEncode(mapOf("grant_type" to "third", "ticket" to ticket))
        )
        if (tokResp.code !in 200..299) {
            throw IllegalStateException("云邮令牌交换失败（HTTP ${tokResp.code}）")
        }
        val tj = JSONObject(tokResp.body)
        val accessToken = clean(tj.optString("access_token"))
        if (accessToken.isEmpty()) {
            throw IllegalStateException(clean(tj.optString("error_description")).ifEmpty { "云邮未返回 access_token" })
        }
        val refreshToken = clean(tj.optString("refresh_token"))
        val userId = clean(tj.optString("user_id"))
        val initial = UcloudSession(
            username = username,
            password = password,
            accessToken = accessToken,
            refreshToken = refreshToken,
            userId = userId,
            tokenAt = System.currentTimeMillis()
        )
        return fetchUserInfoAndStudentRole(initial)
    }

    private fun fetchUserInfoAndStudentRole(initial: UcloudSession): UcloudSession {
        var cur = initial
        try {
            val infoRes = HttpClient.request(
                url = "$UCLOUD_API/ykt-basics/info?id=${URLEncoder.encode(cur.userId, "UTF-8")}",
                headers = authHeaders(cur)
            )
            if (infoRes.code == 200) {
                val data = JSONObject(infoRes.body).optJSONObject("data")
                val infoId = clean(data?.optJSONObject("userInfo")?.optString("id"))
                    .ifEmpty { clean(data?.optString("id")) }
                if (infoId.isNotEmpty()) cur = cur.copy(userInfoId = infoId)
            }
        } catch (_: Throwable) {
        }

        try {
            val roleRes = HttpClient.request(
                url = "$UCLOUD_API/ykt-basics/userroledomaindept/listByUserId?userId=${URLEncoder.encode(cur.userId, "UTF-8")}",
                headers = authHeaders(cur)
            )
            if (roleRes.code == 200) {
                val arr = JSONObject(roleRes.body).optJSONArray("data")
                if (arr != null && arr.length() > 0) {
                    var picked = arr.optJSONObject(0)
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val alias = clean(o.optString("roleAliase")).ifEmpty { clean(o.optString("roleCode")) }
                        val roleName = clean(o.optString("roleName"))
                        if (alias == "JS005" || roleName.contains("学生")) {
                            picked = o
                            break
                        }
                    }
                    if (picked != null) {
                        val alias = clean(picked.optString("roleAliase")).ifEmpty { clean(picked.optString("roleCode")) }
                        val dept = clean(picked.optString("dept")).ifEmpty { clean(picked.optString("deptId")) }
                        val roleId = clean(picked.optString("id")).ifEmpty { clean(picked.optString("roleId")) }
                        val identity = when {
                            alias.isNotEmpty() && dept.isNotEmpty() -> "$alias:$dept"
                            alias.isNotEmpty() -> alias
                            else -> roleId
                        }
                        cur = cur.copy(roleId = roleId, identity = identity)
                        if (roleId.isNotEmpty() && cur.refreshToken.isNotEmpty()) {
                            val refreshRes = HttpClient.request(
                                url = "$UCLOUD_API/ykt-basics/oauth/token",
                                method = "POST",
                                headers = mapOf(
                                    "Authorization" to PORTAL_BASIC,
                                    "Tenant-Id" to "000000",
                                    "Accept" to "application/json",
                                    "Blade-Auth" to cur.accessToken,
                                    "Content-Type" to "application/x-www-form-urlencoded"
                                ),
                                body = HttpClient.formEncode(
                                    mapOf(
                                        "grant_type" to "refresh_token",
                                        "refresh_token" to cur.refreshToken,
                                        "identity" to roleId
                                    )
                                )
                            )
                            if (refreshRes.code == 200) {
                                val rj = JSONObject(refreshRes.body)
                                val newTok = clean(rj.optString("access_token"))
                                if (newTok.isNotEmpty()) {
                                    cur = cur.copy(
                                        accessToken = newTok,
                                        refreshToken = clean(rj.optString("refresh_token")).ifEmpty { cur.refreshToken },
                                        userId = clean(rj.optString("user_id")).ifEmpty { cur.userId },
                                        tokenAt = System.currentTimeMillis()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } catch (_: Throwable) {
        }
        return cur
    }

    fun ensureSession(session: UcloudSession, force: Boolean = false): UcloudSession {
        if (!force && session.accessToken.isNotBlank() && !isJwtExpired(session.accessToken)) {
            return session
        }
        if (!force && session.refreshToken.isNotBlank()) {
            try {
                val params = LinkedHashMap<String, String>()
                params["grant_type"] = "refresh_token"
                params["refresh_token"] = session.refreshToken
                if (session.roleId.isNotEmpty()) params["identity"] = session.roleId
                val r = HttpClient.request(
                    url = "$UCLOUD_API/ykt-basics/oauth/token",
                    method = "POST",
                    headers = mapOf(
                        "Authorization" to PORTAL_BASIC,
                        "Tenant-Id" to "000000",
                        "Accept" to "application/json",
                        "Content-Type" to "application/x-www-form-urlencoded"
                    ),
                    body = HttpClient.formEncode(params)
                )
                if (r.code == 200) {
                    val o = JSONObject(r.body)
                    val tok = clean(o.optString("access_token"))
                    if (tok.isNotEmpty()) {
                        return session.copy(
                            accessToken = tok,
                            refreshToken = clean(o.optString("refresh_token")).ifEmpty { session.refreshToken },
                            userId = clean(o.optString("user_id")).ifEmpty { session.userId },
                            tokenAt = System.currentTimeMillis()
                        )
                    }
                }
            } catch (_: Throwable) {
            }
        }
        require(session.username.isNotBlank() && session.password.isNotBlank()) {
            "请先在设置中登录统一认证（云邮平台）"
        }
        return when (val step = beginCasLogin(session.username, session.password)) {
            is CasLoginStepResult.Success -> step.session
            is CasLoginStepResult.CaptchaRequired ->
                throw IllegalStateException("统一认证需要验证码，请在「设置」中重新登录云邮")
        }
    }

    fun fetchUndoneAndCourses(inSession: UcloudSession): Triple<UcloudSession, List<UcloudTodo>, List<UcloudCourse>> {
        var session = ensureSession(inSession)
        val courses = fetchCoursesInternal(session) { session = it }
        val courseNameById = courses.associate { it.siteId to it.siteName }

        val uid = session.userInfoId.ifEmpty { session.userId }
        val payload = callApi(
            session,
            "GET",
            "/ykt-site/site/student/undone?userId=${URLEncoder.encode(uid, "UTF-8")}",
            onRefresh = { session = it }
        )
        val undoneArr = payload.optJSONObject("data")?.optJSONArray("undoneList") ?: JSONArray()
        val rawTodos = mutableListOf<UcloudTodo>()
        for (i in 0 until undoneArr.length()) {
            val o = undoneArr.optJSONObject(i) ?: continue
            val aid = clean(o.optString("activityId")).ifEmpty { clean(o.optString("id")) }
            if (aid.isEmpty()) continue
            val rawSiteId = clean(o.optString("siteId"))
            val siteId = if (rawSiteId.lowercase() in setOf("", "null", "none", "-1", "0")) "" else rawSiteId
            val siteName = clean(o.optString("siteName")).ifEmpty { courseNameById[siteId].orEmpty() }
            rawTodos += UcloudTodo(
                activityId = aid,
                title = clean(o.optString("activityName")).ifEmpty { clean(o.optString("assignmentTitle"), "未命名待办") },
                siteId = siteId,
                siteName = siteName,
                endTime = clean(o.optString("endTime")),
                beginTime = clean(o.optString("beginTime")),
                type = o.optInt("type", 3),
                status = 0,
                isSubmitted = false
            )
        }

        // Resolve missing course names if undoneList omitted siteId/siteName
        val missingIds = rawTodos.filter { it.siteName.isEmpty() }.map { it.activityId }.toMutableSet()
        val resolvedMap = HashMap<String, Pair<String, String>>()
        if (missingIds.isNotEmpty() && courses.isNotEmpty()) {
            for (course in courses) {
                if (missingIds.isEmpty()) break
                try {
                    val body = JSONObject().apply {
                        put("siteId", course.siteId)
                        put("userId", uid)
                        put("keyword", "")
                        put("current", 1)
                        put("size", 200)
                    }.toString()
                    val wRes = callApi(session, "POST", "/ykt-site/work/student/list", body, onRefresh = { session = it })
                    val recs = wRes.optJSONObject("data")?.optJSONArray("records") ?: JSONArray()
                    for (j in 0 until recs.length()) {
                        val r = recs.optJSONObject(j) ?: continue
                        val wid = clean(r.optString("id")).ifEmpty { clean(r.optString("assignmentId")) }
                        if (wid in missingIds) {
                            resolvedMap[wid] = course.siteId to course.siteName
                            missingIds.remove(wid)
                        }
                    }
                } catch (_: Throwable) {
                }
            }
        }

        val todos = rawTodos.map { t ->
            val r = resolvedMap[t.activityId]
            if (r != null) t.copy(siteId = t.siteId.ifEmpty { r.first }, siteName = r.second) else t
        }.sortedWith(compareBy({ it.isSubmitted }, { it.endTime.isBlank() }, { it.endTime }))
        return Triple(session, todos, courses)
    }

    internal fun parseHomeworkRecord(r: JSONObject, course: UcloudCourse): UcloudTodo? {
        val aid = clean(r.optString("id")).ifEmpty { clean(r.optString("assignmentId")) }
        if (aid.isEmpty()) return null
        val submitTime = clean(r.optString("submitTime"))
            .ifEmpty { clean(r.optString("commitTime")) }
            .ifEmpty { clean(r.optString("submitDate")) }
            .ifEmpty { clean(r.optString("studentSubmitTime")) }
        // UCloud assignmentStatus: 99=未提交, 0=已提交(未批改), 1=已批改, 2=已驳回
        val status = r.optInt("assignmentStatus", 99)
        val submitted = submitTime.isNotEmpty() || status == 0 || status == 1
        // 仅当 assignmentStatus == 1（已批改）时才读取分数；status == 0 时服务端常返回默认 0，属于未批改而非 0 分
        val score = if (status == 1) extractScoreFromJson(r) else ""
        return UcloudTodo(
            activityId = aid,
            title = clean(r.optString("assignmentTitle"), "未命名作业"),
            siteId = course.siteId,
            siteName = course.siteName,
            endTime = clean(r.optString("assignmentEndTime")),
            beginTime = clean(r.optString("assignmentBeginTime")),
            type = 3,
            status = status,
            isSubmitted = submitted,
            submitTime = submitTime,
            score = score
        )
    }

    internal fun extractScoreFromJson(obj: JSONObject): String {
        val keys = listOf("assignmentScore", "score", "studentScore", "finalScore", "stuScore", "grade")
        for (k in keys) {
            if (!obj.has(k) || obj.isNull(k)) continue
            val v = clean(obj.opt(k)?.toString())
            if (v.isEmpty() || v == "-1" || v == "-1.0" || v == "-1.00") continue
            return normalizeScoreDisplay(v)
        }
        return ""
    }

    internal fun normalizeScoreDisplay(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return ""
        val d = s.toDoubleOrNull() ?: return s
        if (d < 0.0) return ""
        return if (d == d.toLong().toDouble()) d.toLong().toString() else s.trimEnd('0').trimEnd('.')
    }

    fun evaluateDeadlineCountdown(
        endTime: String,
        now: LocalDateTime = LocalDateTime.now()
    ): DeadlineCountdown? {
        val raw = endTime.trim()
        if (raw.isEmpty()) return null
        val m = Regex("""(\d{4})[-/](\d{1,2})[-/](\d{1,2})(?:[T\s](\d{1,2}):(\d{1,2})(?::(\d{1,2}))?)?""")
            .find(raw) ?: return null
        val endDt = try {
            val y = m.groupValues[1].toInt()
            val mo = m.groupValues[2].toInt()
            val d = m.groupValues[3].toInt()
            val hasTime = m.groupValues[4].isNotEmpty()
            if (hasTime) {
                val hh = m.groupValues[4].toInt().coerceIn(0, 23)
                val mm = m.groupValues[5].toInt().coerceIn(0, 59)
                val ss = m.groupValues[6].toIntOrNull()?.coerceIn(0, 59) ?: 0
                LocalDateTime.of(y, mo, d, hh, mm, ss)
            } else {
                LocalDateTime.of(y, mo, d, 23, 59, 59)
            }
        } catch (_: Throwable) {
            return null
        }
        val hasTime = m.groupValues[4].isNotEmpty()
        val minutesLeft = Duration.between(now, endDt).toMinutes()
        if (endDt.isBefore(now)) {
            return DeadlineCountdown("已截止", DeadlineUrgency.CRITICAL, minutesLeft.coerceAtMost(-1L))
        }
        if (!hasTime) {
            val dayDiff = java.time.temporal.ChronoUnit.DAYS.between(now.toLocalDate(), endDt.toLocalDate())
            if (dayDiff <= 0L) {
                return DeadlineCountdown("今天截止", DeadlineUrgency.CRITICAL, minutesLeft)
            }
            val urgency = when {
                dayDiff <= 3L -> DeadlineUrgency.SOON
                dayDiff < 6L -> DeadlineUrgency.NORMAL
                else -> DeadlineUrgency.RELAXED
            }
            return DeadlineCountdown("${dayDiff}天", urgency, dayDiff * 24L * 60L)
        }
        if (minutesLeft < 60L) {
            val mins = minutesLeft.coerceAtLeast(1L)
            return DeadlineCountdown("${mins}分钟", DeadlineUrgency.CRITICAL, minutesLeft)
        }
        if (minutesLeft < 24L * 60L) {
            val h = minutesLeft / 60L
            val remM = minutesLeft % 60L
            val label = if (h < 6L && remM > 0L) "${h}小时${remM}分" else "${h}小时"
            return DeadlineCountdown(label, DeadlineUrgency.CRITICAL, minutesLeft)
        }
        val days = minutesLeft / (24L * 60L)
        val remHours = (minutesLeft % (24L * 60L)) / 60L
        val label = if (remHours > 0L) "${days}天${remHours}时" else "${days}天"
        val urgency = when {
            days <= 3L -> DeadlineUrgency.SOON
            days < 6L -> DeadlineUrgency.NORMAL
            else -> DeadlineUrgency.RELAXED
        }
        return DeadlineCountdown(label, urgency, minutesLeft)
    }

    fun fetchCourseHomeworks(inSession: UcloudSession, course: UcloudCourse): Pair<UcloudSession, List<UcloudTodo>> {
        var session = ensureSession(inSession)
        val uid = session.userInfoId.ifEmpty { session.userId }
        val body = JSONObject().apply {
            put("siteId", course.siteId)
            put("userId", uid)
            put("keyword", "")
            put("current", 1)
            put("size", 100)
        }.toString()
        val payload = callApi(session, "POST", "/ykt-site/work/student/list", body, onRefresh = { session = it })
        val recs = payload.optJSONObject("data")?.optJSONArray("records") ?: JSONArray()
        val out = mutableListOf<UcloudTodo>()
        for (i in 0 until recs.length()) {
            val r = recs.optJSONObject(i) ?: continue
            parseHomeworkRecord(r, course)?.let { out += it }
        }
        val sorted = out.sortedWith(compareBy({ it.isSubmitted }, { it.endTime.isBlank() }, { it.endTime }))
        return session to sorted
    }

    internal fun mergeCachedGradedHomework(
        fresh: UcloudTodo,
        cached: UcloudTodo?
    ): UcloudTodo {
        if (cached == null) return fresh
        // 仅当服务端最新列表确认「已批改 (status == 1)」且本地缓存已有分数与提交时间时才复用，
        // 绝不跳过未提交作业或状态刚从 0(未批改) 变为 1(已批改) 的新批改作业。
        if (fresh.status == 1 && cached.status == 1) {
            return fresh.copy(
                submitTime = fresh.submitTime.ifBlank { cached.submitTime },
                score = fresh.score.ifBlank { cached.score }
            )
        }
        return fresh
    }

    fun fetchSubmittedHomeworks(
        inSession: UcloudSession,
        courses: List<UcloudCourse>,
        cachedSubmittedById: Map<String, UcloudTodo> = emptyMap()
    ): Pair<UcloudSession, List<UcloudTodo>> {
        val session = ensureSession(inSession)
        if (courses.isEmpty()) return session to emptyList()
        val uid = session.userInfoId.ifEmpty { session.userId }
        val pool = Executors.newFixedThreadPool(minOf(6, courses.size.coerceAtLeast(1)))
        val collected = try {
            val futures = courses.map { course ->
                pool.submit<List<UcloudTodo>> {
                    try {
                        val body = JSONObject().apply {
                            put("siteId", course.siteId)
                            put("userId", uid)
                            put("keyword", "")
                            put("current", 1)
                            put("size", 100)
                        }.toString()
                        val payload = callApi(session, "POST", "/ykt-site/work/student/list", body, onRefresh = {})
                        val recs = payload.optJSONObject("data")?.optJSONArray("records") ?: JSONArray()
                        val list = mutableListOf<UcloudTodo>()
                        for (i in 0 until recs.length()) {
                            val r = recs.optJSONObject(i) ?: continue
                            val item = parseHomeworkRecord(r, course) ?: continue
                            if (item.isSubmitted) list += item
                        }
                        list
                    } catch (_: Throwable) {
                        emptyList()
                    }
                }
            }
            val rawUnique = futures.flatMap { it.get() }
                .distinctBy { it.activityId }
                .map { mergeCachedGradedHomework(it, cachedSubmittedById[it.activityId]) }

            // Enrich submitted items ONLY when graded(status==1) and score is still missing, or submitTime is missing
            val enrichFutures = rawUnique.map { item ->
                val needsScore = item.status == 1 && item.score.isBlank()
                val needsTime = item.submitTime.isBlank()
                if (!needsScore && !needsTime) {
                    pool.submit<UcloudTodo> { item }
                } else {
                    pool.submit<UcloudTodo> {
                        try {
                            val subPayload = callApi(
                                session,
                                "GET",
                                "/ykt-site/work/submit-view?assignmentId=${URLEncoder.encode(item.activityId, "UTF-8")}",
                                onRefresh = {}
                            )
                            val sd = subPayload.optJSONObject("data") ?: return@submit item
                            val subStatus = sd.optInt("assignmentStatus", item.status)
                            val effectiveStatus = if (subStatus in listOf(0, 1, 2)) subStatus else item.status
                            val enrichedTime = item.submitTime.ifBlank {
                                clean(sd.optString("submitTime"))
                                    .ifEmpty { clean(sd.optString("commitTime")) }
                                    .ifEmpty { clean(sd.optString("updateTime")) }
                                    .ifEmpty { clean(sd.optString("createTime")) }
                            }
                            val enrichedScore = if (effectiveStatus == 1) {
                                item.score.ifBlank { extractScoreFromJson(sd) }
                            } else {
                                ""
                            }
                            item.copy(status = effectiveStatus, submitTime = enrichedTime, score = enrichedScore)
                        } catch (_: Throwable) {
                            item
                        }
                    }
                }
            }
            enrichFutures.map { it.get() }
        } finally {
            pool.shutdown()
        }
        val sorted = collected
            .distinctBy { it.activityId }
            .sortedWith(compareBy<UcloudTodo> { it.endTime.isBlank() }.thenByDescending { it.endTime })
        return session to sorted
    }

    fun fetchAssignmentDetail(inSession: UcloudSession, assignmentId: String): Pair<UcloudSession, UcloudAssignmentDetail> {
        var session = ensureSession(inSession)
        val detailPayload = callApi(
            session,
            "GET",
            "/ykt-site/work/detail?assignmentId=${URLEncoder.encode(assignmentId, "UTF-8")}",
            onRefresh = { session = it }
        )
        val d = detailPayload.optJSONObject("data") ?: JSONObject()

        val promptAttachments = mutableListOf<UcloudAttachment>()
        val resArr = d.optJSONArray("assignmentResource") ?: JSONArray()
        val promptResIds = mutableListOf<String>()
        for (i in 0 until resArr.length()) {
            val r = resArr.optJSONObject(i) ?: continue
            val rid = clean(r.optString("resourceId")).ifEmpty { clean(r.optString("id")) }
            val rname = clean(r.optString("resourceName")).ifEmpty { clean(r.optString("name")) }
            if (rid.isNotEmpty()) {
                promptResIds += rid
                if (rname.isNotEmpty()) {
                    promptAttachments += UcloudAttachment(rid, rname, clean(r.optString("resourceType")))
                }
            }
        }
        if (promptResIds.isNotEmpty() && promptAttachments.size < promptResIds.size) {
            promptAttachments.clear()
            promptAttachments += fetchAttachmentMeta(session, promptResIds)
        }

        // Fetch student's submission view
        var isSubmitted = false
        var subContent = ""
        var score = ""
        var comment = ""
        var submitTime = ""
        val subAttachments = mutableListOf<UcloudAttachment>()
        try {
            val subPayload = callApi(
                session,
                "GET",
                "/ykt-site/work/submit-view?assignmentId=${URLEncoder.encode(assignmentId, "UTF-8")}",
                onRefresh = { session = it }
            )
            val sd = subPayload.optJSONObject("data")
            if (sd != null) {
                val returnedId = clean(sd.optString("assignmentId"))
                val statusStr = clean(sd.optString("assignmentStatus"))
                val emptySentinel = returnedId == "-1" && statusStr == "99" && clean(sd.optString("assignmentContent")).isEmpty()
                if (!emptySentinel && returnedId.isNotEmpty()) {
                    isSubmitted = true
                    subContent = stripHtml(sd.optString("assignmentContent"))
                    val subStatus = sd.optInt("assignmentStatus", -1)
                    score = when {
                        subStatus == 1 -> extractScoreFromJson(sd)
                        subStatus == -1 -> extractScoreFromJson(sd).takeIf { it != "0" }.orEmpty()
                        else -> ""
                    }
                    submitTime = clean(sd.optString("submitTime"))
                        .ifEmpty { clean(sd.optString("commitTime")) }
                        .ifEmpty { clean(sd.optString("updateTime")) }
                        .ifEmpty { clean(sd.optString("createTime")) }
                    comment = stripHtml(sd.optString("assignmentComment"))
                    val subIds = extractIdList(sd.optJSONArray("attachmentIds"))
                    if (subIds.isNotEmpty()) {
                        subAttachments += fetchAttachmentMeta(session, subIds)
                    }
                }
            }
        } catch (_: Throwable) {
        }

        val detail = UcloudAssignmentDetail(
            assignmentId = assignmentId,
            title = clean(d.optString("assignmentTitle")).ifEmpty { clean(d.optString("title")) },
            contentText = stripHtml(d.optString("assignmentContent")).ifEmpty { stripHtml(d.optString("content")) },
            beginTime = clean(d.optString("assignmentBeginTime")),
            endTime = clean(d.optString("assignmentEndTime")),
            attachments = promptAttachments,
            isSubmitted = isSubmitted,
            submittedContent = subContent,
            submittedAttachments = subAttachments,
            score = score,
            teacherComment = comment,
            submitTime = submitTime
        )
        return session to detail
    }

    fun fetchPreviewUrl(inSession: UcloudSession, resourceId: String): Pair<UcloudSession, String> {
        var session = ensureSession(inSession)
        val payload = callApi(
            session,
            "GET",
            "/blade-source/resource/preview-url?resourceId=${URLEncoder.encode(resourceId, "UTF-8")}",
            onRefresh = { session = it }
        )
        val raw = payload.opt("data")
        val url = when (raw) {
            is String -> raw.trim()
            is JSONObject -> clean(raw.optString("previewUrl"))
                .ifEmpty { clean(raw.optString("downloadUrl")) }
                .ifEmpty { clean(raw.optString("url")) }
                .ifEmpty { clean(raw.optString("fileUrl")) }
            else -> ""
        }
        if (url.isBlank()) throw IllegalStateException("未获取到该资源的预览链接")
        return session to url
    }

    fun downloadPreviewBytes(inSession: UcloudSession, url: String): Pair<UcloudSession, HttpBytesResponse> {
        var session = inSession
        val first = HttpClient.getBytes(url)
        if (first.code in 200..299 && first.bytes.isNotEmpty()) {
            return session to first
        }
        if (first.code == 401 || first.code == 403) {
            session = ensureSession(session)
            val second = HttpClient.getBytes(url, headers = authHeaders(session))
            return session to second
        }
        return session to first
    }

    fun uploadAttachment(
        inSession: UcloudSession,
        fileName: String,
        mimeType: String,
        openStream: () -> InputStream
    ): Pair<UcloudSession, UcloudAttachment> {
        val session = ensureSession(inSession)
        val uid = session.userInfoId.ifEmpty { session.userId }
        val res = HttpClient.postMultipart(
            url = "$UCLOUD_API/blade-source/resource/upload/biz",
            headers = mapOf(
                "Authorization" to PORTAL_BASIC,
                "Tenant-Id" to "000000",
                "Blade-Auth" to session.accessToken
            ),
            fields = mapOf("userId" to uid, "bizType" to "3"),
            fileFieldName = "file",
            fileName = fileName,
            mimeType = mimeType.ifBlank { "application/octet-stream" },
            openFileStream = openStream
        )
        if (res.code !in 200..299) {
            throw IllegalStateException("附件上传失败（HTTP ${res.code}）")
        }
        val json = JSONObject(res.body)
        if (!json.optBoolean("success", false) && json.optInt("code", -1) != 200) {
            throw IllegalStateException(clean(json.optString("msg"), "附件上传失败"))
        }
        val resourceId = clean(json.optString("data"))
        if (resourceId.isEmpty()) throw IllegalStateException("上传成功但未返回 resourceId")
        return session to UcloudAttachment(resourceId = resourceId, name = fileName)
    }

    fun submitAssignment(
        inSession: UcloudSession,
        assignmentId: String,
        content: String,
        attachmentIds: List<String>
    ): UcloudSession {
        var session = ensureSession(inSession)
        val uid = session.userInfoId.ifEmpty { session.userId }
        val body = JSONObject().apply {
            put("attachmentIds", JSONArray(attachmentIds))
            put("assignmentContent", content)
            put("assignmentId", assignmentId)
            put("assignmentType", 0)
            put("userId", uid)
            put("groupId", "")
            put("commitId", "")
        }.toString()
        val payload = callApi(session, "POST", "/ykt-site/work/submit", body, onRefresh = { session = it })
        if (!payload.optBoolean("success", true) && payload.optInt("code", 200) !in listOf(0, 200)) {
            throw IllegalStateException(clean(payload.optString("msg"), "作业提交失败"))
        }
        return session
    }

    fun submitQrSign(inSession: UcloudSession, rawQr: String): QrSignOutcome {
        val trimmed = rawQr.trim()
        if (trimmed.isEmpty()) return QrSignOutcome(false, "二维码内容为空", inSession)
        var session = ensureSession(inSession)
        val uid = session.userId.ifEmpty { session.userInfoId }
        val candidates = buildQrSignCandidates(trimmed, uid)
        var retried = false
        var lastMsg = "签到未成功"

        for (body in candidates) {
            var res = HttpClient.request(
                url = "$UCLOUD_API/ykt-site/attendancedetailinfo/sign",
                method = "POST",
                headers = authHeaders(session, json = true),
                body = body.toString()
            )
            if ((res.code == 401 || res.code == 403) && !retried) {
                retried = true
                session = ensureSession(session, force = true)
                val updatedUid = session.userId.ifEmpty { session.userInfoId }
                val updatedBody = parseCheckworkQr(trimmed, updatedUid) ?: body
                res = HttpClient.request(
                    url = "$UCLOUD_API/ykt-site/attendancedetailinfo/sign",
                    method = "POST",
                    headers = authHeaders(session, json = true),
                    body = updatedBody.toString()
                )
            }
            val rj = try { JSONObject(res.body) } catch (_: Throwable) { null }
            val ok = res.code == 200 && rj != null && (
                rj.optBoolean("success", false) ||
                    rj.optInt("code", -1) in listOf(0, 200)
                )
            val msg = clean(rj?.optString("msg"))
                .ifEmpty { clean(rj?.optString("message")) }
                .ifEmpty { "HTTP ${res.code}" }
            lastMsg = msg
            if (ok) {
                return QrSignOutcome(true, "签到成功：$msg", session)
            }
            // If it was definitively a BUPT checkwork QR, don't spray fallback schemas
            if (parseCheckworkQr(trimmed, uid) != null) {
                return QrSignOutcome(false, msg, session)
            }
        }
        return QrSignOutcome(false, lastMsg, session)
    }

    internal fun parseCheckworkQr(raw: String, userId: String): JSONObject? {
        val s = raw.trim()
        if (!s.contains("checkwork", ignoreCase = true)) return null
        val seg = s.substringAfter('|', "")
        if (seg.isEmpty()) return null
        val q = LinkedHashMap<String, String>()
        seg.split('&').forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) return@forEach
            val k = urlDecodeSafe(pair.substring(0, idx))
            val v = urlDecodeSafe(pair.substring(idx + 1))
            q[k] = v
        }
        val aid = q["id"]?.ifEmpty { null }
            ?: q["attendanceId"]?.ifEmpty { null }
            ?: q["attendanceDetailId"]?.ifEmpty { null }
            ?: return null
        val info = JSONObject().apply {
            put("attendanceId", aid)
            put("siteId", q["siteId"].orEmpty())
            put("userId", userId)
            val lessonId = q["classLessonId"].orEmpty()
            if (lessonId.isNotEmpty()) put("classLessonId", lessonId)
        }
        return JSONObject().apply {
            put("attendanceDetailInfo", info)
            val createTime = q["createTime"].orEmpty()
            if (createTime.isNotEmpty()) put("qrCodeCreateTime", createTime)
        }
    }

    internal fun buildQrSignCandidates(rawQr: String, userId: String): List<JSONObject> {
        val raw = rawQr.trim()
        parseCheckworkQr(raw, userId)?.let { return listOf(it) }

        val out = ArrayList<JSONObject>()
        val seen = HashSet<String>()
        fun push(obj: JSONObject) {
            val str = obj.toString()
            if (str != "{}" && seen.add(str)) out += obj
        }

        try {
            val u = URL(raw)
            val q = u.query.orEmpty()
            if (q.isNotEmpty()) {
                val qo = JSONObject()
                q.split('&').forEach { pair ->
                    val idx = pair.indexOf('=')
                    if (idx > 0) {
                        qo.put(urlDecodeSafe(pair.substring(0, idx)), urlDecodeSafe(pair.substring(idx + 1)))
                    }
                }
                if (qo.length() > 0) {
                    push(qo)
                    push(JSONObject(qo.toString()).put("url", raw))
                }
            }
        } catch (_: Throwable) {
        }

        if (raw.startsWith("{")) {
            try {
                push(JSONObject(raw))
            } catch (_: Throwable) {
            }
        }
        listOf("code", "signCode", "qrCode", "content").forEach { k ->
            push(JSONObject().put(k, raw))
        }
        return out
    }

    private fun fetchCoursesInternal(
        session: UcloudSession,
        onRefresh: (UcloudSession) -> Unit
    ): List<UcloudCourse> {
        val uid = session.userInfoId.ifEmpty { session.userId }
        val payload = callApi(
            session,
            "GET",
            "/ykt-site/site/list/student/current?size=200&current=1&userId=${URLEncoder.encode(uid, "UTF-8")}&siteRoleCode=2",
            onRefresh = onRefresh
        )
        val recs = payload.optJSONObject("data")?.optJSONArray("records") ?: JSONArray()
        val list = mutableListOf<UcloudCourse>()
        for (i in 0 until recs.length()) {
            val o = recs.optJSONObject(i) ?: continue
            val sid = clean(o.optString("id")).ifEmpty { clean(o.optString("siteId")) }
            val name = clean(o.optString("siteName"))
            if (sid.isEmpty() || name.isEmpty()) continue
            val teacher = clean(o.optString("teacherName")).ifEmpty {
                val tArr = o.optJSONArray("teachers")
                if (tArr != null) {
                    (0 until tArr.length()).mapNotNull { idx ->
                        clean(tArr.optJSONObject(idx)?.optString("name"))
                    }.filter { it.isNotEmpty() }.joinToString(", ")
                } else ""
            }
            list += UcloudCourse(
                siteId = sid,
                siteName = name,
                teacherName = teacher,
                termId = clean(o.optString("termId"))
            )
        }
        return list
    }

    private fun fetchAttachmentMeta(session: UcloudSession, ids: List<String>): List<UcloudAttachment> {
        if (ids.isEmpty()) return emptyList()
        return try {
            val payload = callApi(
                session,
                "GET",
                "/blade-source/resource/list/byId?resourceIds=${URLEncoder.encode(ids.joinToString(","), "UTF-8")}",
                onRefresh = {}
            )
            val arr = payload.optJSONArray("data") ?: JSONArray()
            (0 until arr.length()).mapNotNull { i ->
                val f = arr.optJSONObject(i) ?: return@mapNotNull null
                val rid = clean(f.optString("id")).ifEmpty { clean(f.optString("resourceId")) }
                val name = clean(f.optString("name")).ifEmpty { clean(f.optString("resourceName"), "附件") }
                UcloudAttachment(
                    resourceId = rid,
                    name = name,
                    ext = clean(f.optString("ext")),
                    sizeUnit = clean(f.optString("fileSizeUnit"))
                )
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun callApi(
        inSession: UcloudSession,
        method: String,
        path: String,
        jsonBody: String? = null,
        onRefresh: (UcloudSession) -> Unit
    ): JSONObject {
        var session = inSession
        for (attempt in 0..1) {
            val res = HttpClient.request(
                url = "$UCLOUD_API$path",
                method = method,
                headers = authHeaders(session, json = jsonBody != null),
                body = jsonBody
            )
            if ((res.code == 401 || res.code == 403) && attempt == 0) {
                session = ensureSession(session, force = true)
                onRefresh(session)
                continue
            }
            if (res.code !in 200..299) {
                throw IllegalStateException("云邮接口请求失败（HTTP ${res.code}）")
            }
            val payload = JSONObject(res.body)
            val code = payload.optInt("code", 200)
            if (code !in listOf(0, 200)) {
                val msg = clean(payload.optString("msg"), "接口返回错误")
                if (attempt == 0 && (msg.contains("token", true) || msg.contains("登录"))) {
                    session = ensureSession(session, force = true)
                    onRefresh(session)
                    continue
                }
                throw IllegalStateException("云邮错误：$msg")
            }
            return payload
        }
        throw IllegalStateException("云邮接口重试失败")
    }

    private fun authHeaders(s: UcloudSession, json: Boolean = false): Map<String, String> {
        val h = LinkedHashMap<String, String>()
        h["Authorization"] = PORTAL_BASIC
        h["Tenant-Id"] = "000000"
        h["Accept"] = "application/json"
        h["Referer"] = "https://ucloud.bupt.edu.cn/"
        if (json) h["Content-Type"] = "application/json;charset=UTF-8"
        if (s.accessToken.isNotEmpty()) h["Blade-Auth"] = s.accessToken
        val idHdr = s.identity.ifEmpty { s.roleId }
        if (idHdr.isNotEmpty()) h["identity"] = idHdr
        return h
    }

    internal fun extractExecution(html: String): String {
        val m = Regex("""<input\b[^>]*name\s*=\s*["']?execution["']?[^>]*value\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(html)
            ?: Regex("""<input\b[^>]*value\s*=\s*["']([^"']+)["'][^>]*name\s*=\s*["']?execution["']?""", RegexOption.IGNORE_CASE).find(html)
        return m?.groupValues?.get(1).orEmpty()
    }

    internal fun extractCaptchaId(html: String): String {
        val m = Regex("""config\.captcha[^{]*\{[^}]*id:\s*['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE).find(html)
        return m?.groupValues?.get(1).orEmpty()
    }

    internal fun extractTicket(urlOrLoc: String?): String? {
        if (urlOrLoc.isNullOrBlank()) return null
        return Regex("""ticket=([^&#\s]+)""", RegexOption.IGNORE_CASE).find(urlOrLoc)?.groupValues?.get(1)
    }

    internal fun isJwtExpired(token: String): Boolean {
        return try {
            val parts = token.split('.')
            if (parts.size < 2) return true
            val payload = JSONObject(String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8))
            val exp = payload.optDouble("exp", Double.NaN)
            if (exp.isNaN()) return false
            val expMs = if (exp > 1e12) exp.toLong() else (exp * 1000.0).toLong()
            System.currentTimeMillis() + TOKEN_BUFFER_MS >= expMs
        } catch (_: Throwable) {
            true
        }
    }

    private fun extractIdList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { idx ->
            val s = clean(arr.optString(idx))
            s.ifEmpty { null }
        }
    }

    fun stripHtml(raw: String?): String {
        if (raw.isNullOrBlank() || raw == "null") return ""
        return raw
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""</p>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<[^>]+>"""), "")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }

    private fun urlDecodeSafe(s: String): String =
        try { URLDecoder.decode(s, "UTF-8") } catch (_: Throwable) { s }

    private fun clean(s: String?, fallback: String = ""): String =
        if (s == null || s == "null") fallback else s.trim()
}
