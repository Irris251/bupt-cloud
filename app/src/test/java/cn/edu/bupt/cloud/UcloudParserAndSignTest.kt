package cn.edu.bupt.cloud

import cn.edu.bupt.cloud.core.LocalDatabase
import cn.edu.bupt.cloud.domain.EmptyRoom
import cn.edu.bupt.cloud.domain.UcloudAssignmentDetail
import cn.edu.bupt.cloud.domain.UcloudAttachment
import cn.edu.bupt.cloud.domain.UcloudCourse
import cn.edu.bupt.cloud.domain.UcloudTodo
import cn.edu.bupt.cloud.network.DeadlineUrgency
import cn.edu.bupt.cloud.network.UcloudClient
import cn.edu.bupt.cloud.ui.theme.deadlineGradientRgb
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class UcloudParserAndSignTest {

    @Test
    fun extractExecutionAndCaptchaId_fromCasHtml() {
        val html = """
            <html><body>
            <form method="post">
              <input type="hidden" name="execution" value="e1s1_abcXYZ" />
            </form>
            <script>
              var config = {};
              config.captcha = { id: 'cap_998877', enabled: true };
            </script>
            </body></html>
        """.trimIndent()
        assertEquals("e1s1_abcXYZ", UcloudClient.extractExecution(html))
        assertEquals("cap_998877", UcloudClient.extractCaptchaId(html))
        assertEquals("ST-12345-xyz", UcloudClient.extractTicket("https://ucloud.bupt.edu.cn/uclass?ticket=ST-12345-xyz"))
    }

    @Test
    fun parseCheckworkQr_decodesCreateTimeAndAttendanceFields() {
        val qr = "checkwork|id=18900112233&siteId=778899&classLessonId=445566&createTime=2026-11-26T09%3A50%3A00.123"
        val body = UcloudClient.parseCheckworkQr(qr, "2094129175801991291")
        assertNotNull(body)
        assertEquals("2026-11-26T09:50:00.123", body!!.getString("qrCodeCreateTime"))
        val info = body.getJSONObject("attendanceDetailInfo")
        assertEquals("18900112233", info.getString("attendanceId"))
        assertEquals("778899", info.getString("siteId"))
        assertEquals("445566", info.getString("classLessonId"))
        assertEquals("2094129175801991291", info.getString("userId"))

        assertNull(UcloudClient.parseCheckworkQr("https://example.com/hello", "123"))
        val cands = UcloudClient.buildQrSignCandidates("https://ucloud.bupt.edu.cn/sign?signCode=ABC123", "123")
        assertTrue(cands.isNotEmpty())
    }

    @Test
    fun stripHtml_cleanlyFormatsParagraphs() {
        val html = "<p>第一行&nbsp;内容</p><p>第二行<br/>换行 &amp; 测试</p>"
        val clean = UcloudClient.stripHtml(html)
        assertEquals("第一行 内容\n第二行\n换行 & 测试", clean)
    }

    @Test
    fun parseHomeworkRecord_extractsSubmitTimeAndNormalizedScore() {
        val course = UcloudCourse(siteId = "s1", siteName = "数据结构")
        val gradedJson = JSONObject(
            """
            {
              "id": "hw1",
              "assignmentTitle": "实验一 链表",
              "assignmentEndTime": "2026-12-10 23:59",
              "submitTime": "2026-12-09 20:15:30",
              "assignmentStatus": 1,
              "assignmentScore": "95.00"
            }
            """.trimIndent()
        )
        val hw1 = UcloudClient.parseHomeworkRecord(gradedJson, course)
        assertNotNull(hw1)
        assertTrue(hw1!!.isSubmitted)
        assertEquals("2026-12-09 20:15:30", hw1.submitTime)
        assertEquals("95", hw1.score)

        val ungradedWithZeroJson = JSONObject(
            """
            {
              "assignmentId": "hw2",
              "assignmentTitle": "实验二 树",
              "assignmentEndTime": "2026-12-12 23:59",
              "commitTime": "2026-12-10 08:30",
              "assignmentStatus": 0,
              "assignmentScore": "0"
            }
            """.trimIndent()
        )
        val hw2 = UcloudClient.parseHomeworkRecord(ungradedWithZeroJson, course)
        assertNotNull(hw2)
        assertTrue(hw2!!.isSubmitted)
        assertEquals(0, hw2.status)
        assertEquals("2026-12-10 08:30", hw2.submitTime)
        // assignmentStatus == 0 为未批改，即便接口默认带 0 也不应显示为 0 分
        assertEquals("", hw2.score)

        val gradedZeroJson = JSONObject(
            """
            {
              "assignmentId": "hw3",
              "assignmentTitle": "实验三 图",
              "assignmentEndTime": "2026-12-13 23:59",
              "submitTime": "2026-12-12 21:00",
              "assignmentStatus": 1,
              "assignmentScore": "0.0"
            }
            """.trimIndent()
        )
        val hw3 = UcloudClient.parseHomeworkRecord(gradedZeroJson, course)
        assertNotNull(hw3)
        assertTrue(hw3!!.isSubmitted)
        assertEquals(1, hw3.status)
        // assignmentStatus == 1 为已批改，0.0 应明确解析为 "0"（展示为 0 分）
        assertEquals("0", hw3.score)

        assertEquals("88.5", UcloudClient.normalizeScoreDisplay("88.50"))
        assertEquals("0", UcloudClient.normalizeScoreDisplay("0.00"))
        assertEquals("优", UcloudClient.normalizeScoreDisplay("优"))
        assertEquals("", UcloudClient.normalizeScoreDisplay("-1"))
    }

    @Test
    fun mergeCachedGradedHomework_onlyReusesAlreadyGradedAndPreservesFreshness() {
        val cachedGraded = UcloudTodo(
            activityId = "a1",
            title = "实验一",
            siteName = "数据结构",
            status = 1,
            isSubmitted = true,
            submitTime = "2026-12-09 20:00",
            score = "95"
        )
        // Fresh list confirms status == 1 but omits score -> reuses cached score & submitTime
        val freshGradedNoScore = cachedGraded.copy(submitTime = "", score = "")
        val merged = UcloudClient.mergeCachedGradedHomework(freshGradedNoScore, cachedGraded)
        assertEquals("95", merged.score)
        assertEquals("2026-12-09 20:00", merged.submitTime)

        // Newly graded (cached was status == 0, fresh is status == 1) -> does NOT reuse old blank/stale data
        val cachedUngraded = cachedGraded.copy(status = 0, score = "")
        val mergedNewlyGraded = UcloudClient.mergeCachedGradedHomework(freshGradedNoScore, cachedUngraded)
        assertEquals("", mergedNewlyGraded.score)

        // Still ungraded (status == 0) -> never reuses score
        val freshUngraded = cachedGraded.copy(status = 0, score = "")
        val mergedStillUngraded = UcloudClient.mergeCachedGradedHomework(freshUngraded, cachedGraded)
        assertEquals("", mergedStillUngraded.score)
    }

    @Test
    fun roundTripsEmptyRoomsAndAssignmentDetailCaches() {
        val roomsCache = LocalDatabase.CachedEmptyRooms(
            date = "2026-12-13",
            syncedAt = 1797145600000L,
            rooms = listOf(EmptyRoom("N103", "教学实验综合楼", 120, listOf(1, 2, 5, 6)))
        )
        val decodedRooms = LocalDatabase.decodeEmptyRoomsCache(LocalDatabase.encodeEmptyRoomsCache(roomsCache))
        assertNotNull(decodedRooms)
        assertEquals("2026-12-13", decodedRooms!!.date)
        assertEquals(1, decodedRooms.rooms.size)
        assertEquals("N103", decodedRooms.rooms[0].name)
        assertEquals(listOf(1, 2, 5, 6), decodedRooms.rooms[0].freeSlots)

        val detail = UcloudAssignmentDetail(
            assignmentId = "hw99",
            title = "期中大作业",
            contentText = "提交实验报告",
            beginTime = "2026-12-01",
            endTime = "2026-12-20",
            attachments = listOf(UcloudAttachment("r1", "题目.pdf", "pdf", "1.2MB")),
            isSubmitted = true,
            submittedContent = "已提交附件",
            submittedAttachments = listOf(UcloudAttachment("r2", "答案.pdf", "pdf", "800KB")),
            score = "98",
            teacherComment = "完成规范",
            submitTime = "2026-12-12 18:00"
        )
        val decodedMap = LocalDatabase.decodeDetailCacheMap(
            LocalDatabase.encodeDetailCacheMap(mapOf(detail.assignmentId to detail))
        )
        val d2 = decodedMap["hw99"]
        assertNotNull(d2)
        assertEquals("期中大作业", d2!!.title)
        assertEquals("98", d2.score)
        assertEquals("2026-12-12 18:00", d2.submitTime)
        assertEquals(1, d2.attachments.size)
        assertEquals("r2", d2.submittedAttachments[0].resourceId)
    }

    @Test
    fun evaluateDeadlineCountdown_tiersUrgencyByRemainingTime() {
        val now = LocalDateTime.of(2026, 12, 13, 16, 0)

        val past = UcloudClient.evaluateDeadlineCountdown("2026-12-13 15:00:00", now)
        assertEquals("已截止", past!!.label)
        assertEquals(DeadlineUrgency.CRITICAL, past.urgency)

        // 超时 1–59 秒时应判定为已截止，而不是截断为 0 后显示 1分钟
        val justPast = UcloudClient.evaluateDeadlineCountdown("2026-12-13 15:59:30", now)
        assertEquals("已截止", justPast!!.label)
        assertEquals(DeadlineUrgency.CRITICAL, justPast.urgency)

        val underHour = UcloudClient.evaluateDeadlineCountdown("2026-12-13 16:45", now)
        assertEquals("45分钟", underHour!!.label)
        assertEquals(DeadlineUrgency.CRITICAL, underHour.urgency)

        val hoursAndMins = UcloudClient.evaluateDeadlineCountdown("2026-12-13 18:35", now)
        assertEquals("2小时35分", hoursAndMins!!.label)
        assertEquals(DeadlineUrgency.CRITICAL, hoursAndMins.urgency)

        val hoursLeft = UcloudClient.evaluateDeadlineCountdown("2026-12-13 23:59:59", now)
        assertEquals("7小时", hoursLeft!!.label)
        assertEquals(DeadlineUrgency.CRITICAL, hoursLeft.urgency)

        val soon = UcloudClient.evaluateDeadlineCountdown("2026-12-15 23:59", now)
        assertEquals("2天7时", soon!!.label)
        assertEquals(DeadlineUrgency.SOON, soon.urgency)

        val exactDays = UcloudClient.evaluateDeadlineCountdown("2026-12-16 16:00", now)
        assertEquals("3天", exactDays!!.label)
        assertEquals(DeadlineUrgency.SOON, exactDays.urgency)

        val normal = UcloudClient.evaluateDeadlineCountdown("2026-12-18 23:59", now)
        assertEquals("5天7时", normal!!.label)
        assertEquals(DeadlineUrgency.NORMAL, normal.urgency)

        val relaxed = UcloudClient.evaluateDeadlineCountdown("2026-12-25 23:59", now)
        assertEquals("12天7时", relaxed!!.label)
        assertEquals(DeadlineUrgency.RELAXED, relaxed.urgency)

        // 仅日期格式（如个人待办未设置具体时刻）
        val todayDateOnly = UcloudClient.evaluateDeadlineCountdown("2026-12-13", now)
        assertEquals("今天截止", todayDateOnly!!.label)
        assertEquals(DeadlineUrgency.CRITICAL, todayDateOnly.urgency)

        // 当天 23:00-23:59 仍应显示「今天截止」，而非虚假的分钟数
        val lateNight = LocalDateTime.of(2026, 12, 13, 23, 20)
        val todayLateDateOnly = UcloudClient.evaluateDeadlineCountdown("2026-12-13", lateNight)
        assertEquals("今天截止", todayLateDateOnly!!.label)
        assertEquals(DeadlineUrgency.CRITICAL, todayLateDateOnly.urgency)

        // 纯日期跨天按自然日显示 x天，不显示虚假小时数
        val futureDateOnly = UcloudClient.evaluateDeadlineCountdown("2026-12-15", now)
        assertEquals("2天", futureDateOnly!!.label)
        assertEquals(DeadlineUrgency.SOON, futureDateOnly.urgency)

        val relaxedDateOnly = UcloudClient.evaluateDeadlineCountdown("2026-12-19", now)
        assertEquals("6天", relaxedDateOnly!!.label)
        assertEquals(DeadlineUrgency.RELAXED, relaxedDateOnly.urgency)

        // 连续红 -> 橙 -> 黄 -> 绿渐变色校验（6 天及以上全绿）
        assertEquals(0xFFDC2626.toInt(), deadlineGradientRgb(-30L, isDark = false))
        assertEquals(0xFFDC2626.toInt(), deadlineGradientRgb(0L, isDark = false))
        assertEquals(0xFFA16207.toInt(), deadlineGradientRgb(3L * 24 * 60, isDark = false))
        assertEquals(0xFF047857.toInt(), deadlineGradientRgb(6L * 24 * 60, isDark = false))
        assertEquals(0xFF047857.toInt(), deadlineGradientRgb(12L * 24 * 60, isDark = false))

        assertEquals(0xFFF87171.toInt(), deadlineGradientRgb(0L, isDark = true))
        assertEquals(0xFF34D399.toInt(), deadlineGradientRgb(6L * 24 * 60, isDark = true))
    }
}
