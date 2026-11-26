package cn.edu.bupt.cloud.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.edu.bupt.cloud.domain.CampusCalendar
import cn.edu.bupt.cloud.domain.LocalEvent
import cn.edu.bupt.cloud.domain.LocalTodo
import cn.edu.bupt.cloud.domain.RepeatRule
import cn.edu.bupt.cloud.domain.SchedulePlanner
import cn.edu.bupt.cloud.domain.TodoRecurrence
import cn.edu.bupt.cloud.ui.AppUiState
import cn.edu.bupt.cloud.ui.MainViewModel
import cn.edu.bupt.cloud.ui.components.AppIcons
import cn.edu.bupt.cloud.ui.components.EmptyNoteCard
import cn.edu.bupt.cloud.ui.components.FilterChip
import cn.edu.bupt.cloud.ui.components.HairlineCard
import cn.edu.bupt.cloud.ui.components.SectionHeading
import cn.edu.bupt.cloud.ui.components.SegmentedTabs
import cn.edu.bupt.cloud.ui.theme.LocalCloudPalette
import cn.edu.bupt.cloud.ui.theme.TabularStyle
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

@Composable
fun PlannerScreen(state: AppUiState, vm: MainViewModel) {
    val p = LocalCloudPalette.current
    var subTab by remember { mutableIntStateOf(0) } // 0=待办, 1=日程月历
    var editingTodo by remember { mutableStateOf<LocalTodo?>(null) }
    var showNewTodo by remember { mutableStateOf(false) }
    var editingEvent by remember { mutableStateOf<LocalEvent?>(null) }
    var showNewEvent by remember { mutableStateOf(false) }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }

    Box(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("待办与日程", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = p.ink)

            SegmentedTabs(
                options = listOf("待办清单", "日程月历"),
                selectedIndex = subTab,
                onSelect = { subTab = it }
            )

            if (subTab == 0) {
                TodoListPanel(
                    state = state,
                    vm = vm,
                    onEdit = { editingTodo = it }
                )
            } else {
                CalendarEventsPanel(
                    state = state,
                    selectedDate = selectedDate,
                    onSelectDate = { selectedDate = it },
                    onEditEvent = { editingEvent = it },
                    onToggleTodo = { vm.toggleLocalTodo(it, selectedDate) }
                )
            }
        }

        FloatingActionButton(
            onClick = {
                if (subTab == 0) showNewTodo = true else showNewEvent = true
            },
            containerColor = p.accent,
            contentColor = p.surface,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
        ) {
            Icon(AppIcons.Plus, contentDescription = "新建", modifier = Modifier.size(22.dp))
        }
    }

    if (showNewTodo || editingTodo != null) {
        TodoEditorDialog(
            initial = editingTodo,
            defaultDate = selectedDate.toString(),
            onSave = { todo ->
                vm.saveLocalTodo(todo)
                showNewTodo = false
                editingTodo = null
            },
            onDelete = editingTodo?.let { t ->
                {
                    vm.deleteLocalTodo(t.id)
                    editingTodo = null
                }
            },
            onDismiss = {
                showNewTodo = false
                editingTodo = null
            }
        )
    }

    if (showNewEvent || editingEvent != null) {
        EventEditorDialog(
            initial = editingEvent,
            defaultDate = selectedDate.toString(),
            onSave = { ev ->
                vm.saveLocalEvent(ev)
                showNewEvent = false
                editingEvent = null
            },
            onDelete = editingEvent?.let { e ->
                {
                    vm.deleteLocalEvent(e.id)
                    editingEvent = null
                }
            },
            onDismiss = {
                showNewEvent = false
                editingEvent = null
            }
        )
    }
}

@Composable
private fun ColumnScope.TodoListPanel(
    state: AppUiState,
    vm: MainViewModel,
    onEdit: (LocalTodo) -> Unit
) {
    var filter by remember { mutableIntStateOf(0) } // 0=今日, 1=未完成, 2=全部, 3=已完成
    val today = remember { LocalDate.now() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf("今日", "未完成", "全部", "已完成").forEachIndexed { idx, label ->
            FilterChip(label = label, selected = filter == idx, onClick = { filter = idx })
        }
    }

    val filtered = remember(state.localTodos, filter, today) {
        val subset = state.localTodos.filter { t ->
            val doneToday = TodoRecurrence.isDoneOnDate(t, today)
            when (filter) {
                0 -> TodoRecurrence.isDueOnDate(t, today) || TodoRecurrence.isOverdue(t, today)
                1 -> !doneToday
                3 -> doneToday
                else -> true
            }
        }
        TodoRecurrence.sortByEarliestDue(subset, today)
    }

    if (filtered.isEmpty()) {
        EmptyNoteCard(title = "暂无待办", subtitle = "点击右下角 + 添加本地待办，支持重复与准点提醒")
    } else {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 72.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filtered, key = { it.id }) { todo ->
                val done = TodoRecurrence.isDoneOnDate(todo, today)
                val overdue = TodoRecurrence.isOverdue(todo, today)
                LocalTodoRow(
                    todo = todo,
                    done = done,
                    overdue = overdue,
                    onToggle = { vm.toggleLocalTodo(todo, today) },
                    onClick = { onEdit(todo) }
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.CalendarEventsPanel(
    state: AppUiState,
    selectedDate: LocalDate,
    onSelectDate: (LocalDate) -> Unit,
    onEditEvent: (LocalEvent) -> Unit,
    onToggleTodo: (LocalTodo) -> Unit
) {
    val p = LocalCloudPalette.current
    var month by remember(selectedDate) { mutableStateOf(YearMonth.from(selectedDate)) }
    val today = remember { LocalDate.now() }

    val firstDay = month.atDay(1)
    val leadingBlanks = firstDay.dayOfWeek.value - 1
    val daysInMonth = month.lengthOfMonth()
    val totalCells = ((leadingBlanks + daysInMonth + 6) / 7) * 7

    val eventDates = remember(state.localEvents) { state.localEvents.map { it.date }.toSet() }

    // Month header
    HairlineCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { month = month.minusMonths(1) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    AppIcons.ChevronLeft,
                    contentDescription = "上月",
                    tint = p.ink,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = "${month.year}年${month.monthValue}月",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = p.ink,
                style = TabularStyle
            )
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { month = month.plusMonths(1) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    AppIcons.ChevronRight,
                    contentDescription = "下月",
                    tint = p.ink,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            listOf("一", "二", "三", "四", "五", "六", "日").forEach { wd ->
                Text(
                    text = wd,
                    fontSize = 11.sp,
                    color = p.ink3,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        for (row in 0 until totalCells / 7) {
            Row(modifier = Modifier.fillMaxWidth()) {
                for (col in 0 until 7) {
                    val cellIdx = row * 7 + col
                    val dayNum = cellIdx - leadingBlanks + 1
                    if (dayNum in 1..daysInMonth) {
                        val date = month.atDay(dayNum)
                        val dayInfo = remember(date) { CampusCalendar.dayInfo(date) }
                        val isSelected = date == selectedDate
                        val isToday = date == today
                        val hasEvent = date.toString() in eventDates
                        val cellShape = RoundedCornerShape(8.dp)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(1.5.dp)
                                .height(42.dp)
                                .clip(cellShape)
                                .background(
                                    when {
                                        isSelected -> p.accent
                                        dayInfo.isHoliday -> p.holidayBg
                                        isToday -> p.accentSoft
                                        else -> p.surface
                                    }
                                )
                                .then(
                                    if (isToday && !isSelected) {
                                        Modifier.border(1.2.dp, p.accent, cellShape)
                                    } else Modifier
                                )
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { onSelectDate(date) },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = dayNum.toString(),
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected || isToday) FontWeight.SemiBold else FontWeight.Normal,
                                    color = when {
                                        isSelected -> Color.White
                                        isToday -> p.accent
                                        dayInfo.isHoliday -> p.holidayInk
                                        else -> p.ink
                                    },
                                    style = TabularStyle
                                )
                                if (dayInfo.shortLabel.isNotBlank()) {
                                    Text(
                                        text = dayInfo.shortLabel,
                                        fontSize = 8.5.sp,
                                        lineHeight = 9.5.sp,
                                        maxLines = 1,
                                        color = when {
                                            isSelected -> Color.White.copy(alpha = 0.92f)
                                            dayInfo.isTermStart -> p.accent
                                            else -> p.holidayInk
                                        }
                                    )
                                }
                            }
                            if (hasEvent) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 4.dp, end = 4.dp)
                                        .size(4.dp)
                                        .clip(CircleShape)
                                        .background(if (isSelected) Color.White else p.accent)
                                )
                            }
                        }
                    } else {
                        Spacer(Modifier.weight(1f).padding(1.5.dp).height(42.dp))
                    }
                }
            }
        }
    }

    val dayStr = selectedDate.toString()
    val selectedDayInfo = remember(selectedDate) { CampusCalendar.dayInfo(selectedDate) }
    val dayCourses = remember(state.timetable, selectedDate) {
        SchedulePlanner.coursesForDate(state.timetable, selectedDate)
    }
    val dayEvents = remember(state.localEvents, dayStr) {
        state.localEvents.filter { it.date == dayStr }.sortedBy { it.startTime }
    }
    val dayTodos = remember(state.localTodos, selectedDate) {
        state.localTodos.filter { TodoRecurrence.isDueOnDate(it, selectedDate) }
    }

    LazyColumn(
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(bottom = 72.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            val suffix = if (selectedDayInfo.fullLabel.isNotBlank()) " · ${selectedDayInfo.fullLabel}" else ""
            SectionHeading(title = "${selectedDate.monthValue}月${selectedDate.dayOfMonth}日 安排$suffix")
        }
        if (dayCourses.isEmpty() && dayEvents.isEmpty() && dayTodos.isEmpty()) {
            item {
                EmptyNoteCard(title = "这一天暂无安排", subtitle = "点击右下角 + 添加日程")
            }
        }
        items(dayEvents, key = { "cal_ev_${it.id}" }) { ev ->
            HairlineCard(onClick = { onEditEvent(ev) }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(ev.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = p.ink)
                        if (ev.location.isNotBlank()) {
                            Text(ev.location, fontSize = 12.sp, color = p.ink3)
                        }
                    }
                    Text("${ev.startTime}–${ev.endTime}", fontSize = 12.sp, color = p.accent, style = TabularStyle)
                }
            }
        }
        items(dayCourses, key = { "cal_c_${it.id}" }) { c ->
            val (s, e) = SchedulePlanner.timeRangeForSections(c.sectionStart, c.sectionEnd, c.startTime, c.endTime)
            HairlineCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(c.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = p.ink)
                        Text("${c.locationDisplay} · ${c.sectionLabel}", fontSize = 12.sp, color = p.ink3)
                    }
                    Text("$s–$e", fontSize = 12.sp, color = p.ink2, style = TabularStyle)
                }
            }
        }
        items(dayTodos, key = { "cal_td_${it.id}" }) { todo ->
            LocalTodoRow(
                todo = todo,
                done = TodoRecurrence.isDoneOnDate(todo, selectedDate),
                overdue = false,
                onToggle = { onToggleTodo(todo) }
            )
        }
    }
}

@Composable
private fun TodoEditorDialog(
    initial: LocalTodo?,
    defaultDate: String,
    onSave: (LocalTodo) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val p = LocalCloudPalette.current
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var note by remember { mutableStateOf(initial?.note.orEmpty()) }
    var dueDate by remember { mutableStateOf(initial?.dueDate ?: defaultDate) }
    var dueTime by remember { mutableStateOf(initial?.dueTime ?: "09:00") }
    var category by remember { mutableStateOf(initial?.category ?: "学习") }
    var priority by remember { mutableIntStateOf(initial?.priority ?: 1) }
    var repeatRule by remember { mutableStateOf(initial?.repeatRule ?: RepeatRule.SINGLE) }
    var repeatParam by remember { mutableStateOf(initial?.repeatParam.orEmpty()) }
    var reminder by remember { mutableStateOf(initial?.reminderEnabled ?: false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surface,
        title = { Text(if (initial == null) "新建待办" else "编辑待办", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = p.ink) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("待办内容") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("备注（可选）") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = dueDate,
                        onValueChange = { dueDate = it },
                        label = { Text("日期 yyyy-MM-dd") },
                        singleLine = true,
                        modifier = Modifier.weight(1.2f)
                    )
                    OutlinedTextField(
                        value = dueTime,
                        onValueChange = { dueTime = it },
                        label = { Text("时间 HH:mm") },
                        singleLine = true,
                        modifier = Modifier.weight(0.8f)
                    )
                }
                Text("重复规则", fontSize = 12.sp, color = p.ink2)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RepeatRule.entries.forEach { r ->
                        FilterChip(label = r.label, selected = repeatRule == r, onClick = { repeatRule = r })
                    }
                }
                if (repeatRule == RepeatRule.WEEKLY_DAYS || repeatRule == RepeatRule.MONTHLY_DAYS || repeatRule == RepeatRule.EVERY_N_DAYS) {
                    val hint = when (repeatRule) {
                        RepeatRule.WEEKLY_DAYS -> "星期数字逗号分隔 (1=周一..7=周日，如 1,3,5)"
                        RepeatRule.MONTHLY_DAYS -> "每月几号逗号分隔 (如 1,15)"
                        else -> "间隔天数 (如 3)"
                    }
                    OutlinedTextField(
                        value = repeatParam,
                        onValueChange = { repeatParam = it },
                        label = { Text(hint) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("学习", "生活", "个人").forEach { cat ->
                        FilterChip(label = cat, selected = category == cat, onClick = { category = cat })
                    }
                    FilterChip(
                        label = if (priority == 2) "高优先" else "普通",
                        selected = priority == 2,
                        onClick = { priority = if (priority == 2) 1 else 2 }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = reminder, onCheckedChange = { reminder = it })
                    Text("到点本地通知提醒", fontSize = 13.sp, color = p.ink)
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text("删除", color = p.danger) }
                }
                Button(
                    enabled = title.isNotBlank(),
                    onClick = {
                        onSave(
                            LocalTodo(
                                id = initial?.id ?: UUID.randomUUID().toString().take(12),
                                title = title.trim(),
                                note = note.trim(),
                                dueDate = dueDate.trim(),
                                dueTime = dueTime.trim(),
                                priority = priority,
                                category = category,
                                repeatRule = repeatRule,
                                repeatParam = repeatParam.trim(),
                                subtasks = initial?.subtasks ?: emptyList(),
                                completedDates = initial?.completedDates ?: emptySet(),
                                isDone = initial?.isDone ?: false,
                                reminderEnabled = reminder,
                                createdAt = initial?.createdAt ?: System.currentTimeMillis()
                            )
                        )
                    }
                ) {
                    Text("保存")
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun EventEditorDialog(
    initial: LocalEvent?,
    defaultDate: String,
    onSave: (LocalEvent) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val p = LocalCloudPalette.current
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var date by remember { mutableStateOf(initial?.date ?: defaultDate) }
    var startTime by remember { mutableStateOf(initial?.startTime ?: "14:00") }
    var endTime by remember { mutableStateOf(initial?.endTime ?: "15:00") }
    var location by remember { mutableStateOf(initial?.location.orEmpty()) }
    var note by remember { mutableStateOf(initial?.note.orEmpty()) }
    var reminder by remember { mutableStateOf(initial?.reminderEnabled ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surface,
        title = { Text(if (initial == null) "新建日程" else "编辑日程", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = p.ink) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("日程标题") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = date,
                    onValueChange = { date = it },
                    label = { Text("日期 yyyy-MM-dd") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = startTime,
                        onValueChange = { startTime = it },
                        label = { Text("开始 HH:mm") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = endTime,
                        onValueChange = { endTime = it },
                        label = { Text("结束 HH:mm") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text("地点（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("备注（可选）") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = reminder, onCheckedChange = { reminder = it })
                    Text("开始前本地通知提醒", fontSize = 13.sp, color = p.ink)
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text("删除", color = p.danger) }
                }
                Button(
                    enabled = title.isNotBlank() && date.isNotBlank(),
                    onClick = {
                        onSave(
                            LocalEvent(
                                id = initial?.id ?: UUID.randomUUID().toString().take(12),
                                title = title.trim(),
                                date = date.trim(),
                                startTime = startTime.trim(),
                                endTime = endTime.trim(),
                                location = location.trim(),
                                note = note.trim(),
                                reminderEnabled = reminder
                            )
                        )
                    }
                ) {
                    Text("保存")
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
