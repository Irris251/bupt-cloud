package cn.edu.bupt.cloud

import cn.edu.bupt.cloud.domain.UcloudCourse
import cn.edu.bupt.cloud.network.UcloudClient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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

        val ungradedJson = JSONObject(
            """
            {
              "assignmentId": "hw2",
              "assignmentTitle": "实验二 树",
              "assignmentEndTime": "2026-12-12 23:59",
              "commitTime": "2026-12-10 08:30",
              "assignmentStatus": 0,
              "assignmentScore": "-1"
            }
            """.trimIndent()
        )
        val hw2 = UcloudClient.parseHomeworkRecord(ungradedJson, course)
        assertNotNull(hw2)
        assertTrue(hw2!!.isSubmitted)
        assertEquals("2026-12-10 08:30", hw2.submitTime)
        assertEquals("", hw2.score)

        assertEquals("88.5", UcloudClient.normalizeScoreDisplay("88.50"))
        assertEquals("优", UcloudClient.normalizeScoreDisplay("优"))
        assertEquals("", UcloudClient.normalizeScoreDisplay("-1"))
    }
}
