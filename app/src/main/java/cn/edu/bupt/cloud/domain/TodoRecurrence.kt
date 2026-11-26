package cn.edu.bupt.cloud.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

object TodoRecurrence {

    fun isDueOnDate(todo: LocalTodo, date: LocalDate): Boolean {
        val dateStr = date.toString()
        val anchor = try {
            if (todo.dueDate.isNotBlank()) LocalDate.parse(todo.dueDate)
            else Instant.ofEpochMilli(todo.createdAt).atZone(ZoneId.systemDefault()).toLocalDate()
        } catch (_: Throwable) {
            date
        }

        if (todo.repeatRule != RepeatRule.SINGLE && date.isBefore(anchor)) {
            return false
        }

        return when (todo.repeatRule) {
            RepeatRule.SINGLE -> todo.dueDate == dateStr || (todo.dueDate.isBlank() && date == LocalDate.now() && !todo.isDone)
            RepeatRule.DAILY -> true
            RepeatRule.WORKDAY -> date.dayOfWeek !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
            RepeatRule.WEEKEND -> date.dayOfWeek in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
            RepeatRule.WEEKLY_DAYS -> {
                val days = todo.repeatParam.split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()
                if (days.isEmpty()) date.dayOfWeek == anchor.dayOfWeek else date.dayOfWeek.value in days
            }
            RepeatRule.MONTHLY_DAYS -> {
                val days = todo.repeatParam.split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()
                if (days.isEmpty()) date.dayOfMonth == anchor.dayOfMonth else date.dayOfMonth in days
            }
            RepeatRule.EVERY_N_DAYS -> {
                val step = todo.repeatParam.trim().toIntOrNull()?.coerceAtLeast(1) ?: 1
                val diff = ChronoUnit.DAYS.between(anchor, date)
                diff >= 0 && diff % step == 0L
            }
        }
    }

    fun isDoneOnDate(todo: LocalTodo, date: LocalDate): Boolean {
        return when (todo.repeatRule) {
            RepeatRule.SINGLE -> todo.isDone
            else -> date.toString() in todo.completedDates
        }
    }

    fun toggleForDate(todo: LocalTodo, date: LocalDate): LocalTodo {
        return when (todo.repeatRule) {
            RepeatRule.SINGLE -> todo.copy(isDone = !todo.isDone)
            else -> {
                val key = date.toString()
                val next = todo.completedDates.toMutableSet()
                if (key in next) next.remove(key) else next.add(key)
                todo.copy(completedDates = next)
            }
        }
    }

    fun isOverdue(todo: LocalTodo, today: LocalDate = LocalDate.now()): Boolean {
        if (todo.repeatRule != RepeatRule.SINGLE || todo.isDone || todo.dueDate.isBlank()) return false
        return try {
            LocalDate.parse(todo.dueDate).isBefore(today)
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Sort todos by completion state (undone first), then earliest dueDate + dueTime ascending.
     * Undated todos appear after dated ones; ties break by higher priority, then creation order.
     */
    fun sortByEarliestDue(
        todos: List<LocalTodo>,
        referenceDate: LocalDate = LocalDate.now()
    ): List<LocalTodo> {
        return todos.sortedWith(
            compareBy<LocalTodo>(
                { isDoneOnDate(it, referenceDate) },
                { it.dueDate.isBlank() },
                { it.dueDate },
                { it.dueTime.isBlank() },
                { it.dueTime },
                { -it.priority },
                { it.createdAt }
            )
        )
    }
}
