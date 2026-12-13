package cn.edu.bupt.cloud

import cn.edu.bupt.cloud.core.LocalDatabase
import cn.edu.bupt.cloud.domain.CourseScore
import cn.edu.bupt.cloud.domain.ExamItem
import cn.edu.bupt.cloud.domain.ScoreReport
import cn.edu.bupt.cloud.network.JwglMobileClient
import cn.edu.bupt.cloud.network.JwglWebClient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.time.LocalDate

class JwglExamAndScoreParserTest {

    @Test
    fun parsesTermGpaScoreReportFixture() {
        val raw = """
            {
              "code": "1",
              "Msg": "success",
              "data": [
                {
                  "studentID": "2025XXXXXX",
                  "xqgpa": [],
                  "pjcj": "88.5",
                  "achievement": [
                    {
                      "curriculumAttributes": "必修",
                      "courseName": "高等数学A（上）",
                      "curSemesterName": "2025-2026-1",
                      "cjbs": "",
                      "courseNature": "数学与统计类",
                      "examinationNature": "正常考试",
                      "kcbh": "3132110L02",
                      "credit": 6.0,
                      "cj0708id": "AAAA0001",
                      "fraction": "92"
                    },
                    {
                      "curriculumAttributes": "选修",
                      "courseName": "数据结构",
                      "curSemesterName": "2025-2026-2",
                      "cjbs": "免修",
                      "courseNature": "计算机类",
                      "examinationNature": "正常考试",
                      "kcbh": "3132110L08",
                      "credit": 3.5,
                      "cj0708id": "AAAA0002",
                      "fraction": ""
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val report = JwglMobileClient.parseScoreReport(JSONObject(raw))
        assertEquals("2025XXXXXX", report.studentId)
        assertNotNull(report.averageScore)
        assertEquals(88.5, report.averageScore!!, 1e-4)
        assertEquals(2, report.courses.size)
        assertEquals("高等数学A（上）", report.courses[0].courseName)
        assertEquals("92", report.courses[0].scoreText)
        assertEquals(6.0, report.courses[0].credit!!, 1e-4)
        assertEquals("免修", report.courses[1].scoreFlag)
        assertEquals("2025-2026-2", report.courses[1].semester)
    }

    @Test
    fun parsesExamScheduleFixture() {
        val raw = """
            {
              "code": "1",
              "Msg": "操作成功",
              "data": [
                {
                  "kcmc": "高等数学A（上）",
                  "kssj": "2026-12-20 08:00-10:00",
                  "jsmc": "教一楼-101",
                  "zwh": "18",
                  "kcbj": "2025211301"
                }
              ]
            }
        """.trimIndent()
        val exams = JwglMobileClient.parseExamSchedule(JSONObject(raw).opt("data"))
        assertEquals(1, exams.size)
        assertEquals("高等数学A（上）", exams[0].courseName)
        assertEquals("2026-12-20 08:00-10:00", exams[0].examTime)
        assertEquals("教一楼-101", exams[0].location)
        assertEquals("18", exams[0].seatNo)
        assertEquals("2025211301", exams[0].classCohort)
    }

    @Test
    fun parsesQiangzhiWebExamHtmlAndLayuiJson() {
        val html = """
            <select name="xnxqid">
              <option value="2025-2026-2">2025-2026-2</option>
              <option value="2026-2027-1" selected="selected">2026-2027-1</option>
            </select>
            <table id="dataList">
              <tr><th>序号</th><th>校区</th><th>课程名称</th><th>考试时间</th><th>考场</th><th>座位号</th><th>考试场次</th></tr>
              <tr><td>1</td><td>沙河校区</td><td>离散数学</td><td>2026-12-22 14:00-16:00</td><td>教综N203</td><td>27</td><td>期末考试</td></tr>
            </table>
        """.trimIndent()
        assertEquals("2026-2027-1", JwglWebClient.extractSelectedSemester(html))
        val parsedHtml = JwglWebClient.parseExamHtmlTable(html)
        assertEquals(1, parsedHtml.size)
        assertEquals("离散数学", parsedHtml[0].courseName)
        assertEquals("2026-12-22 14:00-16:00", parsedHtml[0].examTime)
        assertEquals("沙河校区 · 教综N203", parsedHtml[0].location)
        assertEquals("27", parsedHtml[0].seatNo)
        assertEquals("期末考试", parsedHtml[0].examType)

        val layuiJson = """
            {"code":0,"count":1,"data":[{"kcmc":"计算机网络","kssj":"2026-12-25 08:30-10:30","ksdd":"教三-201","xqmc":"西土城校区","qz":"12","ksxz":"正常考试"}]}
        """.trimIndent()
        val parsedJson = JwglWebClient.parseExamResponse(layuiJson)
        assertEquals(1, parsedJson.size)
        assertEquals("计算机网络", parsedJson[0].courseName)
        assertEquals("西土城校区 · 教三-201", parsedJson[0].location)
        assertEquals("12", parsedJson[0].seatNo)

        assertEquals("2026-2027-1", JwglWebClient.inferCurrentSemester(LocalDate.of(2026, 12, 9)))
        assertEquals("2026-2027-2", JwglWebClient.inferCurrentSemester(LocalDate.of(2027, 4, 1)))
    }

    @Test
    fun roundTripsScoreReportAndExamItemsLocalCache() {
        val report = ScoreReport(
            studentId = "20250001",
            averageScore = 90.25,
            courses = listOf(
                CourseScore(
                    scoreId = "sc1",
                    courseName = "数据结构",
                    courseCode = "CS201",
                    credit = 3.5,
                    attributes = "必修",
                    scoreText = "94",
                    semester = "2025-2026-2"
                )
            ),
            syncedAt = 1797145600000L
        )
        val decodedReport = LocalDatabase.decodeScoreReport(LocalDatabase.encodeScoreReport(report))
        assertNotNull(decodedReport)
        assertEquals("20250001", decodedReport!!.studentId)
        assertEquals(90.25, decodedReport.averageScore!!, 1e-4)
        assertEquals(1, decodedReport.courses.size)
        assertEquals("数据结构", decodedReport.courses[0].courseName)
        assertEquals(3.5, decodedReport.courses[0].credit!!, 1e-4)
        assertEquals(1797145600000L, decodedReport.syncedAt)

        val exams = listOf(
            ExamItem(
                id = "ex1",
                courseName = "离散数学",
                examTime = "2026-12-22 14:00-16:00",
                location = "教综N203",
                seatNo = "27",
                classCohort = "2025211301",
                examType = "期末考试"
            )
        )
        val decodedExams = LocalDatabase.decodeExamItems(LocalDatabase.encodeExamItems(exams))
        assertEquals(1, decodedExams.size)
        assertEquals("离散数学", decodedExams[0].courseName)
        assertEquals("27", decodedExams[0].seatNo)
    }
}
