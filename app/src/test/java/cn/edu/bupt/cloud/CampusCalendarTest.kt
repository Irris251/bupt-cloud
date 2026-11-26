package cn.edu.bupt.cloud

import cn.edu.bupt.cloud.domain.CampusCalendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CampusCalendarTest {

    @Test
    fun semesterOneHolidaysAndVacationsAreMarked() {
        val midAutumn = CampusCalendar.dayInfo(LocalDate.of(2026, 9, 25))
        assertTrue(midAutumn.isHoliday)
        assertEquals("中秋", midAutumn.shortLabel)

        for (day in 1..7) {
            val national = CampusCalendar.dayInfo(LocalDate.of(2026, 10, day))
            assertTrue(national.isHoliday)
            assertEquals(if (day == 1) "国庆" else "", national.shortLabel)
        }

        val newYear = CampusCalendar.dayInfo(LocalDate.of(2027, 1, 1))
        assertTrue(newYear.isHoliday)
        assertEquals("元旦", newYear.shortLabel)

        val winterStart = CampusCalendar.dayInfo(LocalDate.of(2027, 1, 18))
        assertTrue(winterStart.isHoliday)
        assertEquals("寒假", winterStart.shortLabel)

        val eve = CampusCalendar.dayInfo(LocalDate.of(2027, 2, 5))
        assertTrue(eve.isHoliday)
        assertEquals("除夕", eve.shortLabel)

        val springFest = CampusCalendar.dayInfo(LocalDate.of(2027, 2, 6))
        assertTrue(springFest.isHoliday)
        assertEquals("春节", springFest.shortLabel)

        val winterEnd = CampusCalendar.dayInfo(LocalDate.of(2027, 2, 28))
        assertTrue(winterEnd.isHoliday)
    }

    @Test
    fun marchFirstSpringTermStartIsMarkedAndNotHoliday() {
        val termStart = CampusCalendar.dayInfo(LocalDate.of(2027, 3, 1))
        assertFalse(termStart.isHoliday)
        assertTrue(termStart.isTermStart)
        assertEquals("开学", termStart.shortLabel)
        assertEquals("春季学期开学", termStart.fullLabel)
    }

    @Test
    fun weekdaysAndWeekendsDistinguished() {
        val weekday = CampusCalendar.dayInfo(LocalDate.of(2026, 11, 26))
        assertFalse(weekday.isHoliday)
        assertEquals("", weekday.shortLabel)

        val weekend = CampusCalendar.dayInfo(LocalDate.of(2026, 11, 28))
        assertTrue(weekend.isHoliday)
        assertEquals("周末", weekend.fullLabel)
    }
}
