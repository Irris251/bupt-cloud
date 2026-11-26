package cn.edu.bupt.cloud

import cn.edu.bupt.cloud.domain.CourseSlot
import cn.edu.bupt.cloud.domain.SchedulePlanner
import cn.edu.bupt.cloud.network.JwglMobileClient
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class JwglParserTest {

    @Test
    fun parseCourseSlots_decodesSectionCodesAndFallback() {
        assertEquals(3 to 4, JwglMobileClient.parseCourseSlots("10304"))
        assertEquals(3 to 5, JwglMobileClient.parseCourseSlots("1030405"))
        assertEquals(10 to 11, JwglMobileClient.parseCourseSlots("21011"))
        assertEquals(6 to 7, JwglMobileClient.parseCourseSlots("", "206,207"))
        assertNull(JwglMobileClient.parseCourseSlots("bad"))
    }

    @Test
    fun expandWeekNumbers_handlesOddEvenAndLists() {
        assertEquals(listOf(4, 5, 6), JwglMobileClient.expandWeekNumbers("4-6"))
        assertEquals(listOf(1, 3, 5, 2, 4, 6).sorted(), JwglMobileClient.expandWeekNumbers("1-5单,2-6双"))
        assertEquals(listOf(4, 5, 10), JwglMobileClient.parseCourseWeekNumbers("", ",4,5,10,"))
    }

    @Test
    fun parseCurriculumRoot_handlesEndTImeTypoAndNestedItemAndTermStart() {
        val sampleJson = JSONObject(
            """
            {
              "topInfo": [{"semesterId": "2026-2027-1", "week": "13", "today": "2026-11-26", "maxWeek": "22"}],
              "date": [{"xqmc": "一", "mxrq": "2026-11-23", "zc": "13", "xqid": "1"}],
              "courses": [
                {
                  "courseName": "计算导论与程序设计",
                  "teacherName": "左兴权",
                  "buildingName": "教学实验综合楼",
                  "classroomName": "教学实验综合楼-S216",
                  "classTime": "10304",
                  "weekDay": "1",
                  "classWeek": "4-19",
                  "startTime": "09:50",
                  "endTIme": "11:25",
                  "ktmc": "[2026211307-2026211309]班",
                  "jx0408id": "5BA21DB02CEF4771B9C4986958FD2EDC"
                }
              ],
              "item": [
                [
                  {
                    "courseName": "高等数学A",
                    "teacherName": "王老师",
                    "buildingName": "教三楼",
                    "classroomName": "3-201",
                    "classTime": "40102",
                    "weekDay": "4",
                    "classWeek": "1-16",
                    "startTime": "08:00",
                    "endTime": "09:35"
                  }
                ]
              ]
            }
            """.trimIndent()
        )
        val snap = JwglMobileClient.parseCurriculumRoot(sampleJson)
        assertEquals("2026-2027-1", snap.semesterId)
        assertEquals(13, snap.currentWeek)
        assertEquals(22, snap.maxWeek)
        assertEquals(LocalDate.of(2026, 8, 31), snap.termStart)
        assertEquals(2, snap.courses.size)

        val first = snap.courses[0]
        assertEquals("计算导论与程序设计", first.name)
        assertEquals("11:25", first.endTime)
        assertEquals(3, first.sectionStart)
        assertEquals(4, first.sectionEnd)
        assertEquals("教学实验综合楼-S216", first.locationDisplay)
        assertEquals("教综 S216", first.gridLocationDisplay)

        val second = snap.courses[1]
        assertEquals("高等数学A", second.name)
        assertEquals("教三楼-3-201", second.locationDisplay)
        assertEquals("教三 3-201", second.gridLocationDisplay)
    }

    @Test
    fun parseTodayClassroomsAndFilter_worksWithFreeGapsLinkage() {
        val arr = JSONArray(
            """
            [
              {"NODENAME": "1", "NODETIME": "08:00-08:45", "CLASSROOMS": "教学实验综合楼-N103(230),教学实验综合楼-N110(117)"},
              {"NODENAME": "2", "NODETIME": "08:50-09:35", "CLASSROOMS": "教学实验综合楼-N103(230)"},
              {"NODENAME": "3", "NODETIME": "09:50-10:35", "CLASSROOMS": "教学实验综合楼-N103(230),教学实验综合楼-S202(80)"}
            ]
            """.trimIndent()
        )
        val rooms = JwglMobileClient.parseTodayClassroomsArray(arr)
        assertEquals(3, rooms.size)
        val n103 = rooms.first { it.name == "教学实验综合楼-N103" }
        assertEquals(230, n103.capacity)
        assertEquals(listOf(1, 2, 3), n103.freeSlots)
        assertEquals("1-3节", n103.freeSpansDisplay)

        val filtered = SchedulePlanner.filterRooms(
            rooms = rooms,
            selectedSlots = setOf(1, 2),
            buildingFilter = "教学实验综合楼",
            minCapacity = 150,
            query = "n103"
        )
        assertEquals(1, filtered.size)
        assertEquals("教学实验综合楼-N103", filtered[0].name)

        // Campus inference and free gap computation
        val courses = listOf(
            CourseSlot("1", "数学", weekday = 1, sectionStart = 1, sectionEnd = 2, building = "教学实验综合楼", room = "教学实验综合楼-N103")
        )
        assertEquals("04", SchedulePlanner.inferDefaultCampus(courses))
        val gaps = SchedulePlanner.computeTodayFreeGaps(courses, LocalTime.of(10, 0))
        assertTrue(gaps.isNotEmpty())
        assertTrue(gaps.first().slots.contains(3))
    }
}
