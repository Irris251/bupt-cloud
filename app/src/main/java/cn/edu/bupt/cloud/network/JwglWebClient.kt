package cn.edu.bupt.cloud.network

import cn.edu.bupt.cloud.core.HostCookieJar
import cn.edu.bupt.cloud.core.HttpClient
import cn.edu.bupt.cloud.domain.ExamItem
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.LocalDate
import java.util.Base64

/**
 * Fallback/primary Qiangzhi Web JWGL (`https://jwgl.bupt.edu.cn/jsxsd/`) client
 * for student exam schedules (`xsksap_query` + `xsksap_list`), supporting both
 * LayUI JSON responses and classic HTML table responses.
 * Login protocol referenced from Windy-Dance/campus-api (`JwglSessionManager`).
 */
object JwglWebClient {

    private const val BASE = "https://jwgl.bupt.edu.cn"
    private const val LOGIN_PAGE = "$BASE/jsxsd/framework/xsMain_bjyddx.jsp"
    private const val LOGIN_POST = "$BASE/jsxsd/xk/LoginToXk"
    private const val EXAM_QUERY_PAGE = "$BASE/jsxsd/xsks/xsksap_query"
    private const val EXAM_LIST_URL = "$BASE/jsxsd/xsks/xsksap_list"

    fun fetchExamSchedule(
        username: String,
        password: String,
        preferredSemester: String = ""
    ): List<ExamItem> {
        val u = username.trim()
        require(u.isNotEmpty() && password.isNotEmpty()) { "请先填写教务学号和密码" }

        val jar = login(u, password)

        // Discover active semester options from xsksap_query page
        val queryPageResp = HttpClient.request(
            url = EXAM_QUERY_PAGE,
            headers = mapOf("Referer" to "$BASE/jsxsd/framework/xsMain.jsp"),
            followRedirects = true,
            cookieJar = jar,
            connectTimeoutMs = 8000,
            readTimeoutMs = 12000
        )
        val pageSelectedSem = extractSelectedSemester(queryPageResp.body)
        val semesterCandidates = linkedSetOf<String>().apply {
            if (preferredSemester.isNotBlank()) add(preferredSemester.trim())
            if (pageSelectedSem.isNotBlank()) add(pageSelectedSem)
            add(inferCurrentSemester())
            add("")
        }

        for (sem in semesterCandidates) {
            // 1. LayUI GET JSON endpoint
            val getQuery = buildString {
                append("pageNum=1&pageSize=200")
                if (sem.isNotEmpty()) append("&xnxqid=${URLEncoder.encode(sem, "UTF-8")}")
            }
            val getResp = HttpClient.request(
                url = "$EXAM_LIST_URL?$getQuery",
                method = "GET",
                headers = mapOf(
                    "Referer" to EXAM_QUERY_PAGE,
                    "X-Requested-With" to "XMLHttpRequest",
                    "Accept" to "application/json, text/html, */*"
                ),
                followRedirects = true,
                cookieJar = jar,
                connectTimeoutMs = 8000,
                readTimeoutMs = 12000
            )
            val fromGet = parseExamResponse(getResp.body)
            if (fromGet.isNotEmpty()) return fromGet

            // 2. Classic Qiangzhi POST HTML/JSON form submission
            val formParams = LinkedHashMap<String, String>()
            formParams["xqlb"] = ""
            formParams["xnxqid"] = sem
            formParams["kslb"] = ""
            formParams["pageNum"] = "1"
            formParams["pageSize"] = "200"
            val postResp = HttpClient.request(
                url = EXAM_LIST_URL,
                method = "POST",
                headers = mapOf(
                    "Content-Type" to "application/x-www-form-urlencoded",
                    "Referer" to EXAM_QUERY_PAGE,
                    "Origin" to BASE,
                    "Accept" to "application/json, text/html, */*"
                ),
                body = HttpClient.formEncode(formParams),
                followRedirects = true,
                cookieJar = jar,
                connectTimeoutMs = 8000,
                readTimeoutMs = 12000
            )
            val fromPost = parseExamResponse(postResp.body)
            if (fromPost.isNotEmpty()) return fromPost
        }

        return emptyList()
    }

    private fun login(username: String, password: String): HostCookieJar {
        val jar = HostCookieJar()
        HttpClient.request(
            url = LOGIN_PAGE,
            followRedirects = true,
            cookieJar = jar,
            connectTimeoutMs = 8000,
            readTimeoutMs = 12000
        )

        val encUser = Base64.getEncoder().encodeToString(username.toByteArray(StandardCharsets.UTF_8))
        val encPass = Base64.getEncoder().encodeToString(password.toByteArray(StandardCharsets.UTF_8))
        val resp = HttpClient.request(
            url = LOGIN_POST,
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/x-www-form-urlencoded",
                "Origin" to BASE,
                "Referer" to LOGIN_PAGE
            ),
            body = HttpClient.formEncode(
                mapOf(
                    "userAccount" to username,
                    "userPassword" to "",
                    "encoded" to "$encUser%%%$encPass"
                )
            ),
            followRedirects = true,
            cookieJar = jar,
            connectTimeoutMs = 8000,
            readTimeoutMs = 12000
        )
        if (resp.code !in 200..399) {
            throw IllegalStateException("本科教务登录失败（HTTP ${resp.code}）")
        }
        if (resp.finalUrl.contains("LoginToXk", ignoreCase = true) ||
            resp.body.contains("用户名或密码错误") ||
            resp.body.contains("密码不正确")
        ) {
            throw IllegalStateException("本科教务账号或密码错误")
        }
        return jar
    }

    internal fun inferCurrentSemester(today: LocalDate = LocalDate.now()): String {
        val y = today.year
        val m = today.monthValue
        return when {
            m >= 8 -> "$y-${y + 1}-1"
            m == 1 -> "${y - 1}-$y-1"
            else -> "${y - 1}-$y-2"
        }
    }

    internal fun extractSelectedSemester(html: String): String {
        if (html.isBlank()) return ""
        val selectBlock = Regex(
            """<select[^>]*name\s*=\s*["']?xnxqid["']?[^>]*>(.*?)</select>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).find(html)?.groupValues?.get(1) ?: return ""

        val selectedOpt = Regex(
            """<option[^>]*value\s*=\s*["']([^"']+)["'][^>]*selected[^>]*>|<option[^>]*selected[^>]*value\s*=\s*["']([^"']+)["'][^>]*>""",
            RegexOption.IGNORE_CASE
        ).find(selectBlock)
        if (selectedOpt != null) {
            val v = selectedOpt.groupValues[1].ifBlank { selectedOpt.groupValues[2] }.trim()
            if (v.isNotEmpty()) return v
        }
        return Regex("""<option[^>]*value\s*=\s*["'](\d{4}-\d{4}-\d)["']""", RegexOption.IGNORE_CASE)
            .find(selectBlock)?.groupValues?.get(1).orEmpty().trim()
    }

    internal fun parseExamResponse(body: String): List<ExamItem> {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            val fromJson = parseExamJson(trimmed)
            if (fromJson.isNotEmpty()) return fromJson
        }
        if (trimmed.contains("<tr", ignoreCase = true)) {
            return parseExamHtmlTable(trimmed)
        }
        return emptyList()
    }

    internal fun parseExamJson(raw: String): List<ExamItem> {
        return try {
            val dataNode: Any? = if (raw.startsWith("[")) {
                JSONArray(raw)
            } else {
                val obj = JSONObject(raw)
                obj.opt("data") ?: obj.opt("rows") ?: obj.opt("list")
            }
            JwglMobileClient.parseExamSchedule(dataNode)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    internal fun parseExamHtmlTable(html: String): List<ExamItem> {
        val tableHtml = Regex(
            """<table[^>]*id\s*=\s*["']?dataList["']?[^>]*>(.*?)</table>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).find(html)?.groupValues?.get(1) ?: html

        val rows = Regex("""<tr\b[^>]*>(.*?)</tr>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .findAll(tableHtml)
            .map { m ->
                Regex("""<t[hd]\b[^>]*>(.*?)</t[hd]>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                    .findAll(m.groupValues[1])
                    .map { cell -> cleanCell(cell.groupValues[1]) }
                    .toList()
            }
            .filter { it.isNotEmpty() }
            .toList()

        if (rows.size < 2) return emptyList()

        val headerRowIdx = rows.indexOfFirst { row ->
            row.any { it.contains("课程名称") || it.contains("考试时间") || it.contains("考场") }
        }
        if (headerRowIdx < 0 || headerRowIdx + 1 >= rows.size) return emptyList()

        val headers = rows[headerRowIdx]
        fun findCol(vararg keywords: String): Int =
            headers.indexOfFirst { h -> keywords.any { h.contains(it) } }

        val colName = findCol("课程名称", "课程名")
        val colTime = findCol("考试时间", "时间")
        val colPlace = findCol("考场", "考试地点", "教室")
        val colCampus = findCol("校区")
        val colSeat = findCol("座位号", "座次")
        val colType = findCol("考试场次", "考试性质", "考试方式", "考核方式")
        val colCohort = findCol("教学班", "班级", "课程编号")
        if (colName < 0) return emptyList()

        val out = mutableListOf<ExamItem>()
        val seen = HashSet<String>()
        for (i in (headerRowIdx + 1) until rows.size) {
            val cells = rows[i]
            if (cells.size <= colName) continue
            val name = cells[colName].trim()
            if (name.isEmpty() || name.contains("未查询到") || name.contains("无数据") || name == "课程名称") continue
            val time = cells.getOrNull(colTime).orEmpty().trim()
            val rawPlace = cells.getOrNull(colPlace).orEmpty().trim()
            val campus = cells.getOrNull(colCampus).orEmpty().trim()
            val place = when {
                rawPlace.isNotEmpty() && campus.isNotEmpty() && !rawPlace.contains(campus) -> "$campus · $rawPlace"
                rawPlace.isNotEmpty() -> rawPlace
                else -> campus
            }
            val seat = cells.getOrNull(colSeat).orEmpty().trim()
            val type = cells.getOrNull(colType).orEmpty().trim()
            val cohort = cells.getOrNull(colCohort).orEmpty().trim()
            val key = "$name|$time|$place"
            if (!seen.add(key)) continue
            out += ExamItem(
                id = shortHash(key),
                courseName = name,
                examTime = time,
                location = place,
                seatNo = seat,
                classCohort = cohort,
                examType = type
            )
        }
        return out.sortedWith(compareBy({ it.examTime.isBlank() }, { it.examTime }))
    }

    private fun cleanCell(raw: String): String =
        raw.replace(Regex("""<[^>]+>"""), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun shortHash(s: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(s.toByteArray(StandardCharsets.UTF_8))
        return bytes.take(8).joinToString("") { "%02x".format(it) }
    }
}
