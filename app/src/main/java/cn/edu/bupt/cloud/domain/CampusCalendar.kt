package cn.edu.bupt.cloud.domain

import java.time.DayOfWeek
import java.time.LocalDate

data class CalendarDayInfo(
    val isHoliday: Boolean,
    val shortLabel: String = "",
    val fullLabel: String = "",
    val isTermStart: Boolean = false
)

/**
 * BUPT 2026-2027 academic calendar holidays/vacations (through 2027-03-01 spring term start)
 * combined with 2026-2027 statutory holidays and weekends.
 */
object CampusCalendar {

    private data class HolidayRange(
        val start: LocalDate,
        val end: LocalDate,
        val fullLabel: String,
        val labelsByDate: Map<LocalDate, String> = emptyMap()
    )

    private val BUPT_VACATIONS_AND_HOLIDAYS = listOf(
        // 2026-2027 First Semester (matching school calendar)
        HolidayRange(
            start = LocalDate.of(2026, 8, 24),
            end = LocalDate.of(2026, 8, 30),
            fullLabel = "暑假"
        ),
        HolidayRange(
            start = LocalDate.of(2026, 9, 25),
            end = LocalDate.of(2026, 9, 25),
            fullLabel = "中秋节",
            labelsByDate = mapOf(LocalDate.of(2026, 9, 25) to "中秋")
        ),
        HolidayRange(
            start = LocalDate.of(2026, 10, 1),
            end = LocalDate.of(2026, 10, 7),
            fullLabel = "国庆节",
            labelsByDate = mapOf(LocalDate.of(2026, 10, 1) to "国庆")
        ),
        HolidayRange(
            start = LocalDate.of(2027, 1, 1),
            end = LocalDate.of(2027, 1, 3),
            fullLabel = "元旦",
            labelsByDate = mapOf(LocalDate.of(2027, 1, 1) to "元旦")
        ),
        HolidayRange(
            start = LocalDate.of(2027, 1, 18),
            end = LocalDate.of(2027, 2, 28),
            fullLabel = "寒假",
            labelsByDate = mapOf(
                LocalDate.of(2027, 1, 18) to "寒假",
                LocalDate.of(2027, 2, 5) to "除夕",
                LocalDate.of(2027, 2, 6) to "春节"
            )
        ),
        // Other 2026 & 2027 Chinese statutory holidays
        HolidayRange(
            start = LocalDate.of(2026, 1, 1),
            end = LocalDate.of(2026, 1, 3),
            fullLabel = "元旦",
            labelsByDate = mapOf(LocalDate.of(2026, 1, 1) to "元旦")
        ),
        HolidayRange(
            start = LocalDate.of(2026, 2, 15),
            end = LocalDate.of(2026, 2, 23),
            fullLabel = "春节",
            labelsByDate = mapOf(
                LocalDate.of(2026, 2, 16) to "除夕",
                LocalDate.of(2026, 2, 17) to "春节"
            )
        ),
        HolidayRange(
            start = LocalDate.of(2026, 4, 4),
            end = LocalDate.of(2026, 4, 6),
            fullLabel = "清明节",
            labelsByDate = mapOf(LocalDate.of(2026, 4, 5) to "清明")
        ),
        HolidayRange(
            start = LocalDate.of(2026, 5, 1),
            end = LocalDate.of(2026, 5, 5),
            fullLabel = "劳动节",
            labelsByDate = mapOf(LocalDate.of(2026, 5, 1) to "劳动")
        ),
        HolidayRange(
            start = LocalDate.of(2026, 6, 19),
            end = LocalDate.of(2026, 6, 21),
            fullLabel = "端午节",
            labelsByDate = mapOf(LocalDate.of(2026, 6, 19) to "端午")
        ),
        HolidayRange(
            start = LocalDate.of(2027, 4, 3),
            end = LocalDate.of(2027, 4, 5),
            fullLabel = "清明节",
            labelsByDate = mapOf(LocalDate.of(2027, 4, 5) to "清明")
        ),
        HolidayRange(
            start = LocalDate.of(2027, 5, 1),
            end = LocalDate.of(2027, 5, 5),
            fullLabel = "劳动节",
            labelsByDate = mapOf(LocalDate.of(2027, 5, 1) to "劳动")
        ),
        HolidayRange(
            start = LocalDate.of(2027, 6, 9),
            end = LocalDate.of(2027, 6, 11),
            fullLabel = "端午节",
            labelsByDate = mapOf(LocalDate.of(2027, 6, 9) to "端午")
        ),
        HolidayRange(
            start = LocalDate.of(2027, 9, 15),
            end = LocalDate.of(2027, 9, 15),
            fullLabel = "中秋节",
            labelsByDate = mapOf(LocalDate.of(2027, 9, 15) to "中秋")
        ),
        HolidayRange(
            start = LocalDate.of(2027, 10, 1),
            end = LocalDate.of(2027, 10, 7),
            fullLabel = "国庆节",
            labelsByDate = mapOf(LocalDate.of(2027, 10, 1) to "国庆")
        )
    )

    private val SPRING_TERM_START = LocalDate.of(2027, 3, 1)

    fun dayInfo(date: LocalDate): CalendarDayInfo {
        if (date == SPRING_TERM_START) {
            return CalendarDayInfo(
                isHoliday = false,
                shortLabel = "开学",
                fullLabel = "春季学期开学",
                isTermStart = true
            )
        }

        if (date == LocalDate.of(2027, 1, 18)) {
            return CalendarDayInfo(
                isHoliday = true,
                shortLabel = "寒假",
                fullLabel = "寒假开始"
            )
        }
        if (date == LocalDate.of(2027, 2, 5)) {
            return CalendarDayInfo(
                isHoliday = true,
                shortLabel = "除夕",
                fullLabel = "除夕 · 寒假"
            )
        }
        if (date == LocalDate.of(2027, 2, 6)) {
            return CalendarDayInfo(
                isHoliday = true,
                shortLabel = "春节",
                fullLabel = "春节 · 寒假"
            )
        }

        for (range in BUPT_VACATIONS_AND_HOLIDAYS) {
            if (!date.isBefore(range.start) && !date.isAfter(range.end)) {
                return CalendarDayInfo(
                    isHoliday = true,
                    shortLabel = range.labelsByDate[date].orEmpty(),
                    fullLabel = range.fullLabel
                )
            }
        }

        if (date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY) {
            return CalendarDayInfo(
                isHoliday = true,
                shortLabel = "",
                fullLabel = "周末"
            )
        }

        return CalendarDayInfo(isHoliday = false)
    }
}
