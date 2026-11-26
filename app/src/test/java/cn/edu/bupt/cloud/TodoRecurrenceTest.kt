package cn.edu.bupt.cloud

import cn.edu.bupt.cloud.domain.LocalTodo
import cn.edu.bupt.cloud.domain.RepeatRule
import cn.edu.bupt.cloud.domain.TodoRecurrence
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TodoRecurrenceTest {

    @Test
    fun repeatRules_evaluateDatesCorrectly() {
        val mon = LocalDate.of(2026, 11, 23) // Monday
        val sat = LocalDate.of(2026, 11, 28) // Saturday
        val wed = LocalDate.of(2026, 11, 25) // Wednesday

        val workdayTodo = LocalTodo(id = "1", title = "早读", dueDate = "2026-11-23", repeatRule = RepeatRule.WORKDAY)
        assertTrue(TodoRecurrence.isDueOnDate(workdayTodo, mon))
        assertTrue(TodoRecurrence.isDueOnDate(workdayTodo, wed))
        assertFalse(TodoRecurrence.isDueOnDate(workdayTodo, sat))

        val weeklyTodo = LocalTodo(id = "2", title = "实验", dueDate = "2026-11-23", repeatRule = RepeatRule.WEEKLY_DAYS, repeatParam = "1,3")
        assertTrue(TodoRecurrence.isDueOnDate(weeklyTodo, mon))
        assertTrue(TodoRecurrence.isDueOnDate(weeklyTodo, wed))
        assertFalse(TodoRecurrence.isDueOnDate(weeklyTodo, sat))

        val every2 = LocalTodo(id = "3", title = "跑步", dueDate = "2026-11-23", repeatRule = RepeatRule.EVERY_N_DAYS, repeatParam = "2")
        assertTrue(TodoRecurrence.isDueOnDate(every2, mon))
        assertTrue(TodoRecurrence.isDueOnDate(every2, wed))
        assertFalse(TodoRecurrence.isDueOnDate(every2, LocalDate.of(2026, 11, 24)))

        val toggled = TodoRecurrence.toggleForDate(every2, wed)
        assertTrue(TodoRecurrence.isDoneOnDate(toggled, wed))
        assertFalse(TodoRecurrence.isDoneOnDate(toggled, mon))
    }

    @Test
    fun overdueDetection_onlyTriggersForIncompletePastSingleTodo() {
        val today = LocalDate.of(2026, 11, 26)
        val past = LocalTodo(id = "1", title = "交报告", dueDate = "2026-11-25", repeatRule = RepeatRule.SINGLE, isDone = false)
        assertTrue(TodoRecurrence.isOverdue(past, today))
        assertFalse(TodoRecurrence.isOverdue(past.copy(isDone = true), today))
    }

    @Test
    fun sortByEarliestDue_ordersEarliestDeadlineFirstAndDoneLast() {
        val today = LocalDate.of(2026, 11, 26)
        val later = LocalTodo(id = "a", title = "下周交", dueDate = "2026-12-02", dueTime = "09:00", priority = 2)
        val undated = LocalTodo(id = "b", title = "无截止", dueDate = "", dueTime = "", priority = 2)
        val earliest = LocalTodo(id = "c", title = "明天交", dueDate = "2026-11-27", dueTime = "08:00", priority = 0)
        val todayPm = LocalTodo(id = "d", title = "今晚交", dueDate = "2026-11-26", dueTime = "20:00", priority = 1)
        val doneEarlier = LocalTodo(id = "e", title = "已完成", dueDate = "2026-11-25", dueTime = "08:00", isDone = true)

        val sorted = TodoRecurrence.sortByEarliestDue(listOf(later, undated, doneEarlier, earliest, todayPm), today)
        assertTrue(sorted.map { it.id } == listOf("d", "c", "a", "b", "e"))
    }
}
