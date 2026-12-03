package cn.edu.bupt.cloud.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

object SchedulePlanner {

    data class PeriodTime(val period: Int, val start: String, val end: String)

    // Standard BUPT 14-period timetable
    val PERIOD_TIMES = listOf(
        PeriodTime(1, "08:00", "08:45"),
        PeriodTime(2, "08:50", "09:35"),
        PeriodTime(3, "09:50", "10:35"),
        PeriodTime(4, "10:40", "11:25"),
        PeriodTime(5, "11:30", "12:15"),
        PeriodTime(6, "13:00", "13:45"),
        PeriodTime(7, "13:50", "14:35"),
        PeriodTime(8, "14:45", "15:30"),
        PeriodTime(9, "15:40", "16:25"),
        PeriodTime(10, "16:35", "17:20"),
        PeriodTime(11, "17:25", "18:10"),
        PeriodTime(12, "18:30", "19:15"),
        PeriodTime(13, "19:20", "20:05"),
        PeriodTime(14, "20:10", "20:55")
    )

    fun timeRangeForSections(start: Int, end: Int, explicitStart: String = "", explicitEnd: String = ""): Pair<String, String> {
        val s = explicitStart.ifBlank { PERIOD_TIMES.getOrNull(start - 1)?.start ?: "" }
        val e = explicitEnd.ifBlank { PERIOD_TIMES.getOrNull(end - 1)?.end ?: "" }
        return s to e
    }

    fun calculateWeek(snapshot: TimetableSnapshot, date: LocalDate = LocalDate.now()): Int {
        val ts = snapshot.termStart ?: return snapshot.currentWeek.coerceIn(1, snapshot.maxWeek)
        val days = ChronoUnit.DAYS.between(ts, date).toInt()
        val week = if (days < 0) 1 else (days / 7) + 1
        return week.coerceIn(1, maxOf(snapshot.maxWeek, 25))
    }

    fun weekDates(snapshot: TimetableSnapshot, week: Int): List<LocalDate> {
        val base = snapshot.termStart ?: LocalDate.now().with(DayOfWeek.MONDAY).minusWeeks((snapshot.currentWeek - 1).toLong())
        val monday = base.plusWeeks((week - 1).toLong())
        return (0..6).map { monday.plusDays(it.toLong()) }
    }

    fun coursesForWeek(snapshot: TimetableSnapshot, week: Int): List<CourseSlot> {
        return snapshot.courses.filter { c ->
            c.weeks.isEmpty() || week in c.weeks
        }.sortedWith(compareBy({ it.weekday }, { it.sectionStart }))
    }

    fun coursesForDate(snapshot: TimetableSnapshot, date: LocalDate): List<CourseSlot> {
        val week = calculateWeek(snapshot, date)
        val wd = date.dayOfWeek.value
        return snapshot.courses
            .filter { it.weekday == wd && (it.weeks.isEmpty() || week in it.weeks) }
            .sortedBy { it.sectionStart }
    }

    fun currentOrNextPeriod(now: LocalTime = LocalTime.now()): Int {
        for (p in PERIOD_TIMES) {
            val end = LocalTime.parse(p.end)
            if (!now.isAfter(end)) return p.period
        }
        return 14
    }

    /**
     * Maps [now] onto [0f, PERIOD_TIMES.size] ([0f, 14f]) matching equal-height period rows.
     * Breaks between periods park at the integer boundary index.
     */
    fun currentTimeSlotPosition(now: LocalTime = LocalTime.now()): Float {
        if (PERIOD_TIMES.isEmpty()) return 0f
        val firstStart = LocalTime.parse(PERIOD_TIMES.first().start)
        if (!now.isAfter(firstStart)) return 0f

        for (index in PERIOD_TIMES.indices) {
            val pt = PERIOD_TIMES[index]
            val start = LocalTime.parse(pt.start)
            val end = LocalTime.parse(pt.end)
            if (now.isBefore(start)) {
                return index.toFloat()
            }
            if (!now.isAfter(end)) {
                val totalSec = ChronoUnit.SECONDS.between(start, end).coerceAtLeast(1L)
                val elapsedSec = ChronoUnit.SECONDS.between(start, now).coerceIn(0L, totalSec)
                return index.toFloat() + (elapsedSec.toFloat() / totalSec.toFloat())
            }
        }
        return PERIOD_TIMES.size.toFloat()
    }

    data class TodayCourseHighlight(
        val ongoing: CourseSlot? = null,
        val next: CourseSlot? = null,
        val minutesRemaining: Long = 0L,
        val minutesUntilNext: Long = 0L
    )

    fun evaluateTodayHighlight(todayCourses: List<CourseSlot>, now: LocalTime = LocalTime.now()): TodayCourseHighlight {
        var ongoing: CourseSlot? = null
        var next: CourseSlot? = null
        var minRem = 0L
        var minUntil = 0L

        for (c in todayCourses) {
            val (sStr, eStr) = timeRangeForSections(c.sectionStart, c.sectionEnd, c.startTime, c.endTime)
            val sTime = try { LocalTime.parse(sStr) } catch (_: Throwable) { continue }
            val eTime = try { LocalTime.parse(eStr) } catch (_: Throwable) { continue }

            if (!now.isBefore(sTime) && !now.isAfter(eTime)) {
                ongoing = c
                minRem = ChronoUnit.MINUTES.between(now, eTime).coerceAtLeast(0L)
            } else if (now.isBefore(sTime) && next == null) {
                next = c
                minUntil = ChronoUnit.MINUTES.between(now, sTime).coerceAtLeast(0L)
            }
        }
        return TodayCourseHighlight(ongoing, next, minRem, minUntil)
    }

    /**
     * Infers the student's primary campus ("04" = Shahe, "01" = Xitucheng) from their timetable locations.
     */
    fun inferDefaultCampus(courses: List<CourseSlot>): String {
        var shaheScore = 0
        var xituchengScore = 0
        for (c in courses) {
            val loc = "${c.building} ${c.room}"
            when {
                loc.contains("沙河") || loc.contains("教学实验综合楼") || loc.contains("雁") -> shaheScore++
                loc.contains("教一") || loc.contains("教二") || loc.contains("教三") || loc.contains("教四") ||
                    loc.contains("主楼") || loc.startsWith("1-") || loc.startsWith("2-") || loc.startsWith("3-") || loc.startsWith("4-") -> xituchengScore++
            }
        }
        return if (shaheScore >= xituchengScore) "04" else "01"
    }

    /**
     * Computes continuous free-period blocks today between/around scheduled classes
     * so students can find empty study classrooms in one tap.
     */
    fun computeTodayFreeGaps(todayCourses: List<CourseSlot>, now: LocalTime = LocalTime.now()): List<FreeGap> {
        val currentPeriod = currentOrNextPeriod(now)
        val occupied = BooleanArray(15)
        for (c in todayCourses) {
            for (p in c.sectionStart.coerceIn(1, 14)..c.sectionEnd.coerceIn(1, 14)) {
                occupied[p] = true
            }
        }

        val gaps = mutableListOf<FreeGap>()
        // 1. Current ongoing/next free block if not in class
        if (!occupied[currentPeriod]) {
            var end = currentPeriod
            while (end + 1 <= 14 && !occupied[end + 1] && end - currentPeriod < 3) {
                end++
            }
            val label = if (currentPeriod == end) "当前空档 ${currentPeriod}节" else "当前空档 $currentPeriod-${end}节"
            gaps += FreeGap(label, (currentPeriod..end).toList())
        }

        // 2. Remaining continuous daytime/evening gaps (up to 3 useful blocks)
        val blocks = listOf(
            "上午 1-5节" to (1..5),
            "下午 6-11节" to (6..11),
            "晚间 12-14节" to (12..14)
        )
        for ((prefix, range) in blocks) {
            if (range.last < currentPeriod) continue
            val startFrom = maxOf(range.first, currentPeriod)
            val freeInBlock = (startFrom..range.last).filter { !occupied[it] }
            if (freeInBlock.isNotEmpty() && gaps.none { it.slots == freeInBlock }) {
                val spanText = if (freeInBlock.size == 1) {
                    "${freeInBlock.first()}节"
                } else {
                    "${freeInBlock.first()}-${freeInBlock.last()}节"
                }
                val shortPrefix = prefix.substringBefore(' ')
                gaps += FreeGap("${shortPrefix}空闲 $spanText", freeInBlock)
            }
        }
        return gaps.distinctBy { it.slots }.take(4)
    }

    fun filterRooms(
        rooms: List<EmptyRoom>,
        selectedSlots: Set<Int>,
        buildingFilter: String,
        minCapacity: Int,
        query: String
    ): List<EmptyRoom> {
        val q = query.trim().lowercase()
        return rooms.filter { r ->
            (selectedSlots.isEmpty() || r.freeSlots.containsAll(selectedSlots)) &&
                (buildingFilter.isBlank() || r.building == buildingFilter) &&
                (minCapacity <= 0 || (r.capacity != null && r.capacity >= minCapacity)) &&
                (q.isEmpty() || r.name.lowercase().contains(q) || r.building.lowercase().contains(q))
        }
    }
}
