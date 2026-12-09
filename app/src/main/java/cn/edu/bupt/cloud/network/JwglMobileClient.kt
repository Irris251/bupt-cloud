package cn.edu.bupt.cloud.network

import cn.edu.bupt.cloud.core.HttpClient
import cn.edu.bupt.cloud.domain.CourseScore
import cn.edu.bupt.cloud.domain.CourseSlot
import cn.edu.bupt.cloud.domain.EmptyRoom
import cn.edu.bupt.cloud.domain.ExamItem
import cn.edu.bupt.cloud.domain.JwglCredentials
import cn.edu.bupt.cloud.domain.ScoreReport
import cn.edu.bupt.cloud.domain.TimetableSnapshot
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.LocalDate
import java.util.Base64

/**
 * Pure-JSON client for BUPT Mobile JWGL (`jwglweixin.bupt.edu.cn/bjyddx`).
 */
object JwglMobileClient {

    private const val BASE = "https://jwglweixin.bupt.edu.cn/bjyddx"
    private const val ORIGIN = "https://jwglweixin.bupt.edu.cn"
    private const val REFERER = "https://jwglweixin.bupt.edu.cn/sjd/"
    private const val TOKEN_BUFFER_MS = 120_000L

    private val TOKEN_EXPIRY_MARKERS = listOf("失效", "请登录", "重新登录", "过期", "token")

    fun login(username: String, password: String): JwglCredentials {
        val u = username.trim()
        require(u.isNotEmpty() && password.isNotEmpty()) { "请填写教务学号与教务密码" }
        val res = HttpClient.request(
            url = "$BASE/login",
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/x-www-form-urlencoded",
                "Accept" to "application/json, text/plain, */*",
                "Origin" to ORIGIN,
                "Referer" to REFERER
            ),
            body = HttpClient.formEncode(mapOf("userNo" to u, "pwd" to password))
        )
        if (res.code !in 200..299) {
            throw IllegalStateException("移动教务登录失败（HTTP ${res.code}）")
        }
        val root = JSONObject(res.body)
        val code = root.opt("code")?.toString()
        if (code != "1") {
            val msg = root.optString("Msg", root.optString("msg", "账号或教务密码错误"))
            throw IllegalStateException("教务登录失败：$msg")
        }
        val token = root.optJSONObject("data")?.optString("token").orEmpty().trim()
        if (token.isEmpty()) {
            throw IllegalStateException("教务登录成功但未返回 token")
        }
        val expiresAt = parseJwtExpiryMs(token)
        return JwglCredentials(u, password, token, expiresAt)
    }

    fun ensureAuth(creds: JwglCredentials, force: Boolean = false): JwglCredentials {
        if (!force && creds.token.isNotBlank() && System.currentTimeMillis() < creds.tokenExpiresAt) {
            return creds
        }
        return login(creds.username, creds.password)
    }

    fun fetchCurriculum(creds: JwglCredentials): Pair<JwglCredentials, TimetableSnapshot> {
        var cur = ensureAuth(creds)
        val allPayload = callEndpoint(cur, "POST", "/student/curriculum?week=all") { updated ->
            cur = updated
        }
        val allArr = allPayload.optJSONArray("data")
        val allRoot = allArr?.optJSONObject(0)
            ?: throw IllegalStateException("教务课表返回空数据")

        var currentRoot: JSONObject? = null
        if (inferTermStart(allRoot) == null) {
            val nowPayload = callEndpoint(cur, "POST", "/student/curriculum?week=") { updated ->
                cur = updated
            }
            currentRoot = nowPayload.optJSONArray("data")?.optJSONObject(0)
        }
        val snapshot = parseCurriculumRoot(allRoot, currentRoot)
        return cur to snapshot
    }

    fun fetchTodayClassrooms(
        creds: JwglCredentials,
        campusId: String,
        forceRelogin: Boolean = false
    ): Pair<JwglCredentials, List<EmptyRoom>> {
        var cur = ensureAuth(creds, force = forceRelogin)
        val encoded = URLEncoder.encode(campusId, "UTF-8")
        var payload = callEndpoint(cur, "GET", "/todayClassrooms?campusId=$encoded") { updated ->
            cur = updated
        }
        var rooms = parseTodayClassroomsArray(payload.optJSONArray("data") ?: JSONArray())
        // If cached token returned an unexpected empty list, force a fresh login once and retry
        if (rooms.isEmpty() && !forceRelogin && creds.username.isNotBlank() && creds.password.isNotBlank()) {
            cur = login(creds.username, creds.password)
            payload = callEndpoint(cur, "GET", "/todayClassrooms?campusId=$encoded") { updated ->
                cur = updated
            }
            rooms = parseTodayClassroomsArray(payload.optJSONArray("data") ?: JSONArray())
        }
        return cur to rooms
    }

    fun fetchScoreReport(
        creds: JwglCredentials,
        forceRelogin: Boolean = false
    ): Pair<JwglCredentials, ScoreReport> {
        var cur = ensureAuth(creds, force = forceRelogin)
        val payload = callEndpoint(cur, "POST", "/student/termGPA") { updated ->
            cur = updated
        }
        return cur to parseScoreReport(payload)
    }

    fun fetchExamSchedule(
        creds: JwglCredentials,
        semesterId: String = "",
        forceRelogin: Boolean = false
    ): Pair<JwglCredentials, List<ExamItem>> {
        var cur = ensureAuth(creds, force = forceRelogin)
        val sem = semesterId.trim().ifBlank { JwglWebClient.inferCurrentSemester() }
        val encodedSem = URLEncoder.encode(sem, "UTF-8")

        val endpoints = listOf(
            "GET" to "/kaowu/getKsapcx?xnxqid=$encodedSem",
            "POST" to "/kaowu/getKsapcx?xnxqid=$encodedSem",
            "GET" to "/kaowu/getKsapcx",
            "POST" to "/kaowu/getKsapcx",
            "GET" to "/kaowu/findKcksapcx?xnxqid=$encodedSem",
            "GET" to "/kaowu/findKcksapcx"
        )
        for ((method, path) in endpoints) {
            try {
                val payload = callEndpoint(cur, method, path) { updated ->
                    cur = updated
                }
                val parsed = parseExamSchedule(payload.opt("data"))
                if (parsed.isNotEmpty()) return cur to parsed
            } catch (_: Throwable) {
            }
        }

        // Try querying by available exam weeks from /kaowu/get_kszc
        try {
            val weeksPayload = callEndpoint(cur, "GET", "/kaowu/get_kszc") { updated ->
                cur = updated
            }
            val weeksArr = weeksPayload.optJSONArray("data")
            if (weeksArr != null && weeksArr.length() > 0) {
                val collected = mutableListOf<ExamItem>()
                val seen = HashSet<String>()
                for (i in 0 until minOf(weeksArr.length(), 8)) {
                    val wVal = cleanText(weeksArr.optJSONObject(i)?.optString("value"))
                    if (wVal.isEmpty() || wVal == "0") continue
                    val encW = URLEncoder.encode(wVal, "UTF-8")
                    try {
                        val p = callEndpoint(cur, "GET", "/kaowu/getKsapcx?xnxqid=$encodedSem&kszc=$encW") { updated ->
                            cur = updated
                        }
                        parseExamSchedule(p.opt("data")).forEach { item ->
                            if (seen.add(item.id)) collected += item
                        }
                    } catch (_: Throwable) {
                    }
                }
                if (collected.isNotEmpty()) {
                    return cur to collected.sortedWith(compareBy({ it.examTime.isBlank() }, { it.examTime }))
                }
            }
        } catch (_: Throwable) {
        }

        return cur to emptyList()
    }

    private fun callEndpoint(
        creds: JwglCredentials,
        method: String,
        path: String,
        onRelogin: (JwglCredentials) -> Unit
    ): JSONObject {
        var active = creds
        for (attempt in 0..1) {
            val res = HttpClient.request(
                url = "$BASE$path",
                method = method,
                headers = mapOf(
                    "token" to active.token,
                    "Accept" to "application/json, text/plain, */*",
                    "Origin" to ORIGIN,
                    "Referer" to REFERER
                ),
                body = if (method == "POST") "" else null
            )
            val body = res.body.trim()
            val canRelogin = attempt == 0 && active.username.isNotBlank() && active.password.isNotBlank()
            if (res.code !in 200..299 || body.isEmpty() || body.startsWith("<")) {
                if (canRelogin) {
                    active = login(active.username, active.password)
                    onRelogin(active)
                    continue
                }
                throw IllegalStateException("教务会话已过期或服务暂时不可用（HTTP ${res.code}）")
            }
            val json = try {
                JSONObject(body)
            } catch (_: Throwable) {
                if (canRelogin) {
                    active = login(active.username, active.password)
                    onRelogin(active)
                    continue
                }
                throw IllegalStateException("教务接口返回异常内容，请重试")
            }
            val code = json.opt("code")?.toString()
            if (code == "1") return json
            val msg = json.optString("Msg", json.optString("msg", "请求失败"))
            if (canRelogin && !msg.startsWith("未授权访问")) {
                active = login(active.username, active.password)
                onRelogin(active)
                continue
            }
            throw IllegalStateException("教务接口错误：$msg")
        }
        throw IllegalStateException("教务接口重试失败")
    }

    internal fun parseJwtExpiryMs(token: String): Long {
        return try {
            val parts = token.split('.')
            if (parts.size < 2) return System.currentTimeMillis() + 1_800_000L
            val decoded = Base64.getUrlDecoder().decode(parts[1])
            val payload = JSONObject(String(decoded, StandardCharsets.UTF_8))
            val exp = payload.optDouble("exp", Double.NaN)
            if (!exp.isNaN()) {
                val ms = if (exp > 1e12) exp.toLong() else (exp * 1000.0).toLong()
                ms - TOKEN_BUFFER_MS
            } else {
                System.currentTimeMillis() + 1_800_000L
            }
        } catch (_: Throwable) {
            System.currentTimeMillis() + 1_800_000L
        }
    }

    internal fun parseCurriculumRoot(
        allRoot: JSONObject,
        currentRoot: JSONObject? = null
    ): TimetableSnapshot {
        val mergedDate = if ((allRoot.optJSONArray("date")?.length() ?: 0) > 0) {
            allRoot
        } else {
            currentRoot ?: allRoot
        }

        val topInfoArr = allRoot.optJSONArray("topInfo")
        val topInfoObj = topInfoArr?.optJSONObject(0) ?: allRoot.optJSONObject("topInfo")
        val currentTopObj = currentRoot?.optJSONArray("topInfo")?.optJSONObject(0)
            ?: currentRoot?.optJSONObject("topInfo")

        val semesterId = listOf(
            allRoot.optString("semesterId"),
            allRoot.optString("xnxq01id"),
            topInfoObj?.optString("semesterId"),
            topInfoObj?.optString("xnxq01id"),
            currentTopObj?.optString("semesterId")
        ).firstOrNull { !it.isNullOrBlank() && it != "null" }.orEmpty()

        val maxWeek = topInfoObj?.optString("maxWeek")?.toIntOrNull()
            ?: currentTopObj?.optString("maxWeek")?.toIntOrNull()
            ?: 20

        val curWeek = extractCurrentWeek(mergedDate)
            ?: topInfoObj?.optString("week")?.toIntOrNull()
            ?: currentTopObj?.optString("week")?.toIntOrNull()
            ?: 1

        val termStart = inferTermStart(mergedDate) ?: inferTermStart(allRoot)

        val rawCourses = mutableListOf<JSONObject>()
        val flat = allRoot.optJSONArray("courses")
        if (flat != null) {
            for (i in 0 until flat.length()) {
                flat.optJSONObject(i)?.let { rawCourses += it }
            }
        }
        collectNestedCourses(allRoot.opt("item"), rawCourses, 0)

        val seen = HashSet<String>()
        val slots = mutableListOf<CourseSlot>()
        for (obj in rawCourses) {
            val courseName = cleanText(obj.optString("courseName")).ifEmpty { "未命名课程" }
            val classTime = cleanText(obj.optString("classTime"))
            val weekNoteDetail = cleanText(obj.optString("weekNoteDetail"))
            val (secStart, secEnd) = parseCourseSlots(classTime, weekNoteDetail) ?: continue

            val weekday = cleanText(obj.optString("weekDay")).toIntOrNull()
                ?: classTime.firstOrNull()?.digitToIntOrNull()
                ?: continue
            if (weekday !in 1..7) continue

            val classWeek = cleanText(obj.optString("classWeek"))
            val classWeekDetails = cleanText(obj.optString("classWeekDetails"))
            val weeks = parseCourseWeekNumbers(classWeek, classWeekDetails)
            val weekText = classWeek.ifEmpty {
                if (weeks.isNotEmpty()) "${weeks.first()}-${weeks.last()}" else classWeekDetails
            }

            val teacher = cleanText(obj.optString("teacherName"))
            val building = cleanText(obj.optString("buildingName"))
            val room = cleanText(obj.optString("classroomName"))
            val startTime = cleanText(obj.optString("startTime"))
            // Note: backend literally spells "endTIme" with a capital I on some records
            val endTime = cleanText(obj.optString("endTIme")).ifEmpty { cleanText(obj.optString("endTime")) }
            val cohort = cleanText(obj.optString("ktmc"))
            val jx0408Id = cleanText(obj.optString("jx0408id"))

            val dedupKey = "$weekday|$courseName|$secStart|$secEnd|$room|$weekText"
            if (!seen.add(dedupKey)) continue

            slots += CourseSlot(
                id = shortHash(dedupKey),
                name = courseName,
                teacher = teacher,
                building = building,
                room = room,
                weekday = weekday,
                sectionStart = secStart,
                sectionEnd = secEnd,
                startTime = startTime,
                endTime = endTime,
                weeks = weeks,
                weekText = weekText,
                classCohort = cohort,
                jx0408Id = jx0408Id
            )
        }
        slots.sortWith(compareBy({ it.weekday }, { it.sectionStart }))

        return TimetableSnapshot(
            semesterId = semesterId,
            termStart = termStart,
            currentWeek = curWeek,
            maxWeek = maxWeek,
            courses = slots,
            syncedAt = System.currentTimeMillis()
        )
    }

    private fun collectNestedCourses(node: Any?, out: MutableList<JSONObject>, depth: Int) {
        if (node == null || depth > 40) return
        when (node) {
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectNestedCourses(node.opt(i), out, depth + 1)
                }
            }
            is JSONObject -> {
                if (node.has("courseName") || node.has("jx0408id")) {
                    out += node
                    return
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    collectNestedCourses(node.opt(keys.next()), out, depth + 1)
                }
            }
        }
    }

    private fun extractCurrentWeek(root: JSONObject): Int? {
        val dates = root.optJSONArray("date")
        if (dates != null) {
            for (i in 0 until dates.length()) {
                val zc = dates.optJSONObject(i)?.optString("zc")?.trim()
                val w = zc?.toIntOrNull()
                if (w != null && w in 1..60) return w
            }
        }
        val direct = root.optString("week").trim().toIntOrNull()
        if (direct != null && direct in 1..60) return direct
        return null
    }

    internal fun inferTermStart(root: JSONObject): LocalDate? {
        val dates = root.optJSONArray("date")
        if (dates != null) {
            for (i in 0 until dates.length()) {
                val d = dates.optJSONObject(i) ?: continue
                val mxrq = d.optString("mxrq").trim()
                val zc = d.optString("zc").trim()
                if (mxrq.isEmpty() || zc == "all") continue
                val week = zc.toIntOrNull() ?: root.optString("week").trim().toIntOrNull() ?: continue
                if (week !in 1..60) continue
                try {
                    val day = LocalDate.parse(mxrq)
                    val weekday = d.optString("xqid").trim().toIntOrNull()
                        ?.let { if (it == 0) 7 else it }
                        ?.takeIf { it in 1..7 }
                        ?: day.dayOfWeek.value
                    val monday = day.minusDays((weekday - 1).toLong())
                    return monday.minusWeeks((week - 1).toLong())
                } catch (_: Throwable) {
                }
            }
        }
        val topArr = root.optJSONArray("topInfo")
        val top = topArr?.optJSONObject(0) ?: root.optJSONObject("topInfo")
        if (top != null) {
            val week = top.optString("week").trim().toIntOrNull()
            val todayStr = top.optString("today").trim()
            if (week != null && week in 1..60 && todayStr.isNotEmpty()) {
                try {
                    val day = LocalDate.parse(todayStr)
                    val monday = day.minusDays((day.dayOfWeek.value - 1).toLong())
                    return monday.minusWeeks((week - 1).toLong())
                } catch (_: Throwable) {
                }
            }
        }
        return null
    }

    internal fun parseCourseSlots(classTime: String, weekNoteDetail: String = ""): Pair<Int, Int>? {
        val digits = classTime.trim()
        if (digits.length >= 3 && digits.all { it.isDigit() }) {
            val tail = digits.substring(1)
            if (tail.length % 2 == 0) {
                val nodes = (tail.indices step 2).map { tail.substring(it, it + 2).toInt() }
                if (nodes.isNotEmpty() && nodes.all { it in 1..14 }) {
                    return nodes.min() to nodes.max()
                }
            }
        }
        if (weekNoteDetail.isNotBlank()) {
            val nums = Regex("""\d+""").findAll(weekNoteDetail)
                .mapNotNull { m ->
                    val raw = m.value
                    if (raw.length == 3) raw.substring(1).toIntOrNull() else raw.toIntOrNull()
                }
                .filter { it in 1..14 }
                .toList()
            if (nums.isNotEmpty()) return nums.min() to nums.max()
        }
        return null
    }

    internal fun expandWeekNumbers(weekText: String): List<Int> {
        if (weekText.isBlank()) return emptyList()
        var raw = weekText.replace("，", ",").replace(" ", "").replace("周", "")
        val globalOdd = raw.contains("单")
        val globalEven = raw.contains("双")
        raw = raw.replace(Regex("""\[.*?]|\(.*?\)"""), "")

        val weeks = LinkedHashSet<Int>()
        for (item in raw.split(',')) {
            if (item.isEmpty()) continue
            val itemOdd = item.contains("单")
            val itemEven = item.contains("双")
            val clean = item.replace("单", "").replace("双", "")
            val dashIdx = clean.indexOf('-')
            val expanded = try {
                if (dashIdx > 0) {
                    val left = clean.substring(0, dashIdx).toInt()
                    val right = clean.substring(dashIdx + 1).toInt()
                    if (left in 1..right && right <= 60) (left..right).toList() else emptyList()
                } else {
                    val v = clean.toInt()
                    if (v in 1..60) listOf(v) else emptyList()
                }
            } catch (_: Throwable) {
                emptyList()
            }
            for (w in expanded) {
                val keep = when {
                    itemOdd || (!itemEven && globalOdd) -> w % 2 == 1
                    itemEven || (!itemOdd && globalEven) -> w % 2 == 0
                    else -> true
                }
                if (keep) weeks += w
            }
        }
        return weeks.sorted()
    }

    internal fun parseCourseWeekNumbers(classWeek: String, classWeekDetails: String = ""): List<Int> {
        var weeks = expandWeekNumbers(classWeek)
        if (weeks.isEmpty()) weeks = expandWeekNumbers(classWeekDetails)
        if (weeks.isEmpty()) {
            weeks = Regex("""\d+""").findAll(classWeekDetails)
                .mapNotNull { it.value.toIntOrNull() }
                .filter { it in 1..60 }
                .distinct()
                .sorted()
                .toList()
        }
        return weeks
    }

    internal fun parseTodayClassroomsArray(arr: JSONArray): List<EmptyRoom> {
        data class Acc(val name: String, val building: String, var cap: Int?, val slots: LinkedHashSet<Int>)
        val map = LinkedHashMap<String, Acc>()

        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            val nodeName = row.optString("NODENAME", row.optString("nodeName", ""))
            val period = Regex("""\d+""").find(nodeName)?.value?.toIntOrNull() ?: continue
            if (period !in 1..14) continue

            val raw = row.optString("CLASSROOMS", row.optString("classrooms", ""))
            for (token in raw.split(',', '，')) {
                val t = token.trim()
                if (t.isEmpty()) continue
                val capMatch = Regex("""[（(](\d+)[）)]\s*$""").find(t)
                val cap = capMatch?.groupValues?.get(1)?.toIntOrNull()
                val roomName = if (capMatch != null) t.substring(0, capMatch.range.first).trim() else t
                if (roomName.isEmpty()) continue
                val building = inferBuilding(roomName)
                val acc = map.getOrPut(roomName) { Acc(roomName, building, cap, LinkedHashSet()) }
                if (acc.cap == null && cap != null) acc.cap = cap
                acc.slots += period
            }
        }

        return map.values
            .map { EmptyRoom(it.name, it.building, it.cap, it.slots.sorted()) }
            .sortedWith(compareBy({ it.building }, { it.name }))
    }

    internal fun inferBuilding(roomName: String): String {
        val dash = roomName.indexOf('-')
        if (dash > 0) {
            val prefix = roomName.substring(0, dash).trim()
            return when (prefix) {
                "1" -> "教一楼"
                "2" -> "教二楼"
                "3" -> "教三楼"
                "4" -> "教四楼"
                else -> prefix
            }
        }
        return "其他"
    }

    internal fun parseScoreReport(payload: JSONObject): ScoreReport {
        val dataNode = payload.opt("data")
        val reportObj = when (dataNode) {
            is JSONArray -> dataNode.optJSONObject(0)
            is JSONObject -> dataNode
            else -> null
        } ?: return ScoreReport(syncedAt = System.currentTimeMillis())

        val studentId = cleanText(reportObj.optString("studentID"))
        val avgScore = cleanText(reportObj.optString("pjcj")).toDoubleOrNull()
        val arr = reportObj.optJSONArray("achievement") ?: JSONArray()
        val list = mutableListOf<CourseScore>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = cleanText(o.optString("courseName"))
            if (name.isEmpty()) continue
            val credit = if (o.has("credit") && !o.isNull("credit")) {
                cleanText(o.opt("credit")?.toString()).toDoubleOrNull()
            } else null
            val scoreId = cleanText(o.optString("cj0708id")).ifEmpty {
                shortHash("$name|${cleanText(o.optString("curSemesterName"))}|$i")
            }
            list += CourseScore(
                scoreId = scoreId,
                courseName = name,
                courseCode = cleanText(o.optString("kcbh")),
                credit = credit,
                attributes = cleanText(o.optString("curriculumAttributes")),
                courseNature = cleanText(o.optString("courseNature")),
                examNature = cleanText(o.optString("examinationNature")),
                scoreText = cleanText(o.optString("fraction")),
                scoreFlag = cleanText(o.optString("cjbs")),
                semester = cleanText(o.optString("curSemesterName"))
            )
        }
        return ScoreReport(
            studentId = studentId,
            averageScore = avgScore,
            courses = list,
            syncedAt = System.currentTimeMillis()
        )
    }

    internal fun parseExamSchedule(dataNode: Any?): List<ExamItem> {
        val objects = mutableListOf<JSONObject>()
        when (dataNode) {
            is JSONArray -> {
                for (i in 0 until dataNode.length()) {
                    dataNode.optJSONObject(i)?.let { objects += it }
                }
            }
            is JSONObject -> objects += dataNode
        }
        val out = mutableListOf<ExamItem>()
        val seen = HashSet<String>()
        for (o in objects) {
            val name = cleanText(o.optString("kcmc"))
                .ifEmpty { cleanText(o.optString("courseName")) }
                .ifEmpty { cleanText(o.optString("mc")) }
            if (name.isEmpty()) continue
            val time = cleanText(o.optString("kssj"))
                .ifEmpty { cleanText(o.optString("examTime")) }
                .ifEmpty { cleanText(o.optString("ksrq")) }
            val place = cleanText(o.optString("ksdd"))
                .ifEmpty { cleanText(o.optString("kcdd")) }
                .ifEmpty { cleanText(o.optString("jsmc")) }
                .ifEmpty { cleanText(o.optString("examPlace")) }
                .ifEmpty { cleanText(o.optString("classroomName")) }
            val campus = cleanText(o.optString("xqmc"))
            val fullPlace = when {
                place.isNotEmpty() && campus.isNotEmpty() && !place.contains(campus) -> "$campus · $place"
                place.isNotEmpty() -> place
                else -> campus
            }
            val seat = cleanText(o.optString("zwh"))
                .ifEmpty { cleanText(o.optString("qz")) }
                .ifEmpty { cleanText(o.optString("seatNo")) }
            val cohort = cleanText(o.optString("jxbmc"))
                .ifEmpty { cleanText(o.optString("kcbj")) }
                .ifEmpty { cleanText(o.optString("className")) }
            val type = cleanText(o.optString("ksxz"))
                .ifEmpty { cleanText(o.optString("ksfs")) }
                .ifEmpty { cleanText(o.optString("examType")) }
                .ifEmpty { cleanText(o.optString("kslx")) }
            val key = "$name|$time|$fullPlace"
            if (!seen.add(key)) continue
            out += ExamItem(
                id = shortHash(key),
                courseName = name,
                examTime = time,
                location = fullPlace,
                seatNo = seat,
                classCohort = cohort,
                examType = type
            )
        }
        return out.sortedWith(compareBy({ it.examTime.isBlank() }, { it.examTime }))
    }

    private fun cleanText(s: String?): String =
        if (s == null || s == "null") "" else s.trim()

    private fun shortHash(s: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(s.toByteArray(StandardCharsets.UTF_8))
        return bytes.take(8).joinToString("") { "%02x".format(it) }
    }
}
