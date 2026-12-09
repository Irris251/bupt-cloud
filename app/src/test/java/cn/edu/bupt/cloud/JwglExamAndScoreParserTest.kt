package cn.edu.bupt.cloud

import cn.edu.bupt.cloud.network.JwglMobileClient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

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
}
