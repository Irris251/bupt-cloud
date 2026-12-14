package cn.edu.bupt.cloud.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import cn.edu.bupt.cloud.core.ReminderScheduler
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
import cn.edu.bupt.cloud.ui.components.Haptics
import cn.edu.bupt.cloud.ui.components.MiuixDatePickerDialog
import cn.edu.bupt.cloud.ui.components.MiuixTimeWheelDialog
import cn.edu.bupt.cloud.ui.components.MiuixTimeWheelPicker
import cn.edu.bupt.cloud.ui.components.SectionHeading
import cn.edu.bupt.cloud.ui.components.SegmentedTabs
import cn.edu.bupt.cloud.ui.theme.LocalCloudPalette
import cn.edu.bupt.cloud.ui.theme.TabularStyle
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID

private val EVENT_ACCENT_LIGHT = listOf(
    Color(0xFF3482FF),
    Color(0xFF1FA15D),
    Color(0xFFEB6E1F),
    Color(0xFF7B61FF),
    Color(0xFFE55381)
)

private val EVENT_ACCENT_DARK = listOf(
    Color(0xFF277AF7),
    Color(0xFF34C759),
    Color(0xFFFF9F0A),
    Color(0xFF9A85FF),
    Color(0xFFFF6492)
)

private val WEEKDAY_CN = listOf("", "周一", "周二", "周三", "周四", "周五", "周六", "周日")

@Composable
fun PlannerScreen(state: AppUiState, vm: MainViewModel) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    var subTab by remember { mutableIntStateOf(0) } // 0=待办, 1=日程月历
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
                    onEdit = { vm.openTodoEditor(it, selectedDate.toString()) }
                )
            } else {
                CalendarEventsPanel(
                    state = state,
                    selectedDate = selectedDate,
                    onSelectDate = { selectedDate = it },
                    onEditEvent = { vm.openEventEditor(it, selectedDate.toString()) },
                    onToggleTodo = { vm.toggleLocalTodo(it, selectedDate) }
                )
            }
        }

        // Crisp MIUIX circular action button
        val fabInteraction = remember { MutableInteractionSource() }
        val fabPressed by fabInteraction.collectIsPressedAsState()
        val fabScale by animateFloatAsState(
            targetValue = if (fabPressed) 0.9f else 1f,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
            label = "fabScale"
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
                .size(54.dp)
                .graphicsLayer {
                    scaleX = fabScale
                    scaleY = fabScale
                }
                .clip(CircleShape)
                .background(p.accent)
                .clickable(
                    interactionSource = fabInteraction,
                    indication = null
                ) {
                    Haptics.medium(context, view)
                    if (subTab == 0) {
                        vm.openTodoEditor(null, selectedDate.toString())
                    } else {
                        vm.openEventEditor(null, selectedDate.toString())
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(AppIcons.Plus, contentDescription = "新建", tint = Color.White, modifier = Modifier.size(23.dp))
        }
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
                    onClick = { onEdit(todo) },
                    referenceDate = today
                )
            }
        }
    }
}

private const val CAL_BASE_PAGE = 600
private const val CAL_PAGE_COUNT = 1201

@Composable
private fun ColumnScope.CalendarEventsPanel(
    state: AppUiState,
    selectedDate: LocalDate,
    onSelectDate: (LocalDate) -> Unit,
    onEditEvent: (LocalEvent) -> Unit,
    onToggleTodo: (LocalTodo) -> Unit
) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val today = remember { LocalDate.now() }
    val baseMonth = remember { YearMonth.from(today) }
    val eventColors = if (p.isDark) EVENT_ACCENT_DARK else EVENT_ACCENT_LIGHT

    val initialOffset = remember {
        ChronoUnit.MONTHS.between(baseMonth, YearMonth.from(selectedDate)).toInt()
    }
    val pagerState = rememberPagerState(
        initialPage = (CAL_BASE_PAGE + initialOffset).coerceIn(0, CAL_PAGE_COUNT - 1),
        pageCount = { CAL_PAGE_COUNT }
    )
    val month = remember(pagerState.currentPage) {
        baseMonth.plusMonths((pagerState.currentPage - CAL_BASE_PAGE).toLong())
    }

    LaunchedEffect(pagerState) {
        var lastPage = pagerState.settledPage
        snapshotFlow { pagerState.settledPage }.collect { page ->
            if (page != lastPage) {
                lastPage = page
                Haptics.light(context, view)
            }
        }
    }

    LaunchedEffect(selectedDate) {
        val targetOffset = ChronoUnit.MONTHS.between(baseMonth, YearMonth.from(selectedDate)).toInt()
        val targetPage = (CAL_BASE_PAGE + targetOffset).coerceIn(0, CAL_PAGE_COUNT - 1)
        if (targetPage != pagerState.currentPage) {
            pagerState.animateScrollToPage(targetPage)
        }
    }

    val eventDates = remember(state.localEvents) { state.localEvents.map { it.date }.toSet() }

    // Compact swipeable month calendar card (leaves generous vertical space for daily schedule below)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(p.surface)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        Haptics.light(context, view)
                        if (pagerState.currentPage > 0) {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    AppIcons.ChevronLeft,
                    contentDescription = "上月",
                    tint = p.ink,
                    modifier = Modifier.size(16.dp)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "${month.year}年${month.monthValue}月",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.ink,
                    style = TabularStyle
                )
                if (month != baseMonth) {
                    Text(
                        text = "今",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(p.accentSoft)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                Haptics.light(context, view)
                                onSelectDate(today)
                                scope.launch { pagerState.animateScrollToPage(CAL_BASE_PAGE) }
                            }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        Haptics.light(context, view)
                        if (pagerState.currentPage < CAL_PAGE_COUNT - 1) {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    AppIcons.ChevronRight,
                    contentDescription = "下月",
                    tint = p.ink,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            listOf("一", "二", "三", "四", "五", "六", "日").forEach { wd ->
                Text(
                    text = wd,
                    fontSize = 10.5.sp,
                    color = p.ink3,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        val currentMonthRows = remember(month) {
            val lead = month.atDay(1).dayOfWeek.value - 1
            ((lead + month.lengthOfMonth() + 6) / 7).coerceIn(4, 6)
        }
        val pagerHeight by animateDpAsState(
            targetValue = (currentMonthRows * 33).dp,
            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
            label = "calHeight"
        )
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .height(pagerHeight)
        ) { page ->
            val pageMonth = baseMonth.plusMonths((page - CAL_BASE_PAGE).toLong())
            val firstDay = pageMonth.atDay(1)
            val leadingBlanks = firstDay.dayOfWeek.value - 1
            val daysInMonth = pageMonth.lengthOfMonth()
            val rowCount = (leadingBlanks + daysInMonth + 6) / 7

            Column(modifier = Modifier.fillMaxWidth()) {
                for (row in 0 until rowCount) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        for (col in 0 until 7) {
                            val dayNum = row * 7 + col - leadingBlanks + 1
                            if (dayNum in 1..daysInMonth) {
                                val date = pageMonth.atDay(dayNum)
                                val dayInfo = remember(date) { CampusCalendar.dayInfo(date) }
                                val isSelected = date == selectedDate
                                val isToday = date == today
                                val hasEvent = date.toString() in eventDates
                                val cellShape = RoundedCornerShape(7.dp)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(1.dp)
                                        .height(31.dp)
                                        .clip(cellShape)
                                        .background(
                                            when {
                                                isSelected -> p.accent
                                                dayInfo.isHoliday -> p.holidayBg
                                                isToday -> p.accentSoft
                                                else -> Color.Transparent
                                            }
                                        )
                                        .then(
                                            if (isToday && !isSelected) {
                                                Modifier.border(1.dp, p.accent, cellShape)
                                            } else Modifier
                                        )
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) {
                                            Haptics.light(context, view)
                                            onSelectDate(date)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = dayNum.toString(),
                                            fontSize = 11.5.sp,
                                            lineHeight = 12.5.sp,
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
                                                fontSize = 7.5.sp,
                                                lineHeight = 8.5.sp,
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
                                                .padding(top = 3.dp, end = 3.dp)
                                                .size(3.5.dp)
                                                .clip(CircleShape)
                                                .background(if (isSelected) Color.White else p.accent)
                                        )
                                    }
                                }
                            } else {
                                Spacer(Modifier.weight(1f).padding(1.dp).height(31.dp))
                            }
                        }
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
            val suffix = if (selectedDayInfo.fullLabel.isNotBlank()) "（${selectedDayInfo.fullLabel}）" else ""
            SectionHeading(title = "${selectedDate.monthValue}月${selectedDate.dayOfMonth}日 安排$suffix")
        }
        if (dayCourses.isEmpty() && dayEvents.isEmpty() && dayTodos.isEmpty()) {
            item {
                EmptyNoteCard(title = "这一天暂无安排", subtitle = "点击右下角 + 添加日程")
            }
        }
        items(dayEvents, key = { "cal_ev_${it.id}" }) { ev ->
            val tagColor = eventColors[ev.colorIndex.coerceIn(0, eventColors.lastIndex)]
            HairlineCard(onClick = { onEditEvent(ev) }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(28.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(tagColor)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(ev.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = p.ink)
                            if (ev.location.isNotBlank()) {
                                Text(ev.location, fontSize = 12.sp, color = p.ink3)
                            }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("${ev.startTime}–${ev.endTime}", fontSize = 12.sp, color = tagColor, style = TabularStyle)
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
                        val courseMeta = listOf(c.locationDisplay, c.sectionLabel)
                            .filter { it.isNotBlank() }
                            .joinToString("  ")
                        Text(courseMeta, fontSize = 12.sp, color = p.ink3)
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
                onToggle = { onToggleTodo(todo) },
                referenceDate = selectedDate
            )
        }
    }
}

@Composable
private fun MiuixEditorPage(
    title: String,
    onDelete: (() -> Unit)?,
    confirmEnabled: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current

    BackHandler { onDismiss() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Top bar with left back button, centered bold title, optional right delete action
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(p.surface)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            Haptics.light(context, view)
                            onDismiss()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(AppIcons.ChevronLeft, contentDescription = "返回", tint = p.ink, modifier = Modifier.size(18.dp))
                }
                Text(
                    text = title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.ink,
                    modifier = Modifier.align(Alignment.Center)
                )
                if (onDelete != null) {
                    Text(
                        text = "删除",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = p.danger,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                Haptics.reject(context, view)
                                onDelete()
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
            }

            // Scrollable content
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content
            )

            // Equal-width dual MIUIX bottom action buttons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(p.bg)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(p.surface)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                Haptics.light(context, view)
                                onDismiss()
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text("取消", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (confirmEnabled) p.accent else p.accent.copy(alpha = 0.35f))
                        .clickable(
                            enabled = confirmEnabled,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            Haptics.confirm(context, view)
                            onConfirm()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "保存",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun MiuixTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 4,
    modifier: Modifier = Modifier
) {
    val p = LocalCloudPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(14.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(p.surface)
            .then(
                if (focused) Modifier.border(1.2.dp, p.accent, shape) else Modifier
            )
            .padding(horizontal = 14.dp, vertical = 13.dp),
        contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart
    ) {
        if (value.isEmpty()) {
            Text(text = placeholder, fontSize = 14.sp, color = p.ink3)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            interactionSource = interactionSource,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            textStyle = TextStyle(fontSize = 14.sp, color = p.ink, lineHeight = 20.sp),
            cursorBrush = SolidColor(p.accent),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun MiuixSwitchRow(
    label: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    val trackColor by animateColorAsState(
        targetValue = if (checked) p.accent else p.border,
        label = "switchTrack"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
        label = "switchThumb"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(p.surface)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                Haptics.light(context, view)
                onCheckedChange(!checked)
            }
            .padding(horizontal = 14.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = p.ink)
            Text(subtitle, fontSize = 11.5.sp, color = p.ink3)
        }
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .width(46.dp)
                .height(26.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(trackColor),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

private fun formatDateCn(raw: String): String {
    val d = parseLocalDateOrNull(raw) ?: return if (raw.isBlank()) "不限日期" else raw
    return "${d.year}年${d.monthValue}月${d.dayOfMonth}日 ${WEEKDAY_CN[d.dayOfWeek.value]}"
}

private fun parseLocalDateOrNull(raw: String): LocalDate? = try {
    if (raw.isBlank()) null else LocalDate.parse(raw.trim())
} catch (_: Throwable) {
    null
}

private fun parseLocalTimeOrNull(raw: String): LocalTime? = try {
    if (raw.isBlank()) null else LocalTime.parse(raw.trim(), DateTimeFormatter.ofPattern("H:mm"))
} catch (_: Throwable) {
    null
}

@Composable
fun TodoEditorScreen(
    initial: LocalTodo?,
    defaultDate: String,
    onSave: (LocalTodo) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    val today = remember { LocalDate.now() }

    var title by remember(initial?.id, defaultDate) { mutableStateOf(initial?.title.orEmpty()) }
    var note by remember(initial?.id, defaultDate) { mutableStateOf(initial?.note.orEmpty()) }
    var dueDate by remember(initial?.id, defaultDate) { mutableStateOf(initial?.dueDate ?: defaultDate) }
    var dueTime by remember(initial?.id, defaultDate) { mutableStateOf(initial?.dueTime?.ifBlank { "09:00" } ?: "09:00") }
    var category by remember(initial?.id, defaultDate) { mutableStateOf(initial?.category ?: "学习") }
    var priority by remember(initial?.id, defaultDate) { mutableIntStateOf(initial?.priority ?: 1) }
    var repeatRule by remember(initial?.id, defaultDate) { mutableStateOf(initial?.repeatRule ?: RepeatRule.SINGLE) }
    var repeatParam by remember(initial?.id, defaultDate) { mutableStateOf(initial?.repeatParam.orEmpty()) }
    var reminder by remember(initial?.id, defaultDate) { mutableStateOf(initial?.reminderEnabled ?: false) }
    var showDateDialog by remember { mutableStateOf(false) }

    val parsedTime = parseLocalTimeOrNull(dueTime) ?: LocalTime.of(9, 0)

    MiuixEditorPage(
        title = if (initial == null) "新建待办" else "编辑待办",
        onDelete = onDelete,
        confirmEnabled = title.isNotBlank(),
        onConfirm = {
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
        },
        onDismiss = onDismiss
    ) {
        MiuixTextField(
            value = title,
            onValueChange = { title = it },
            placeholder = "待办内容，如：提交实验报告 / 复习高数"
        )

        MiuixTextField(
            value = note,
            onValueChange = { note = it },
            placeholder = "备注（可选）",
            singleLine = false,
            minLines = 2,
            maxLines = 4
        )

        // Grouped due date + inline MIUIX vertical scroll wheel time picker
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(p.surface)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("截止时间", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = p.ink2)
                Text(
                    text = dueTime.ifBlank { "09:00" },
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.accent,
                    style = TabularStyle
                )
            }

            // Inline HyperOS-style vertical wheel picker for hour & minute
            MiuixTimeWheelPicker(
                hour = parsedTime.hour,
                minute = parsedTime.minute,
                onTimeChanged = { h, m ->
                    dueTime = "%02d:%02d".format(h, m)
                },
                containerColor = p.surfaceMuted
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    label = "不限日期",
                    selected = dueDate.isBlank(),
                    onClick = { dueDate = "" }
                )
                listOf("今天" to today, "明天" to today.plusDays(1), "后天" to today.plusDays(2)).forEach { (label, d) ->
                    val str = d.toString()
                    FilterChip(label = label, selected = dueDate == str, onClick = { dueDate = str })
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(p.surfaceMuted)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        Haptics.light(context, view)
                        showDateDialog = true
                    }
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("截止日期", fontSize = 12.5.sp, color = p.ink3)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (dueDate.isBlank()) "选择日期（不限）" else formatDateCn(dueDate),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.ink,
                        style = TabularStyle
                    )
                    Icon(AppIcons.ChevronRight, contentDescription = null, tint = p.ink3, modifier = Modifier.size(14.dp))
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("重复规则", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = p.ink2)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                RepeatRule.entries.forEach { r ->
                    FilterChip(label = r.label, selected = repeatRule == r, onClick = { repeatRule = r })
                }
            }
        }

        if (repeatRule == RepeatRule.WEEKLY_DAYS || repeatRule == RepeatRule.MONTHLY_DAYS || repeatRule == RepeatRule.EVERY_N_DAYS) {
            val hint = when (repeatRule) {
                RepeatRule.WEEKLY_DAYS -> "星期数字逗号分隔 (1=周一..7=周日，如 1,3,5)"
                RepeatRule.MONTHLY_DAYS -> "每月几号逗号分隔 (如 1,15)"
                else -> "间隔天数 (如 3)"
            }
            MiuixTextField(
                value = repeatParam,
                onValueChange = { repeatParam = it },
                placeholder = hint
            )
        }

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("学习", "生活", "个人").forEach { cat ->
                FilterChip(label = cat, selected = category == cat, onClick = { category = cat })
            }
            FilterChip(
                label = if (priority == 2) "高优先" else "普通",
                selected = priority == 2,
                onClick = { priority = if (priority == 2) 1 else 2 }
            )
        }

        MiuixSwitchRow(
            label = "到点本地通知提醒",
            subtitle = "在截止时间准点发送通知，仅本地运行",
            checked = reminder,
            onCheckedChange = { reminder = it }
        )
        if (reminder) {
            ReminderPermissionPromptRow()
        }
    }

    if (showDateDialog) {
        MiuixDatePickerDialog(
            initialDate = parseLocalDateOrNull(dueDate) ?: today,
            onDismiss = { showDateDialog = false },
            onConfirm = { picked ->
                dueDate = picked.toString()
                showDateDialog = false
            }
        )
    }
}

@Composable
fun EventEditorScreen(
    initial: LocalEvent?,
    defaultDate: String,
    onSave: (LocalEvent) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    val today = remember { LocalDate.now() }
    val eventColors = if (p.isDark) EVENT_ACCENT_DARK else EVENT_ACCENT_LIGHT

    var title by remember(initial?.id, defaultDate) { mutableStateOf(initial?.title.orEmpty()) }
    var date by remember(initial?.id, defaultDate) { mutableStateOf(initial?.date ?: defaultDate) }
    var startTime by remember(initial?.id, defaultDate) { mutableStateOf(initial?.startTime ?: "14:00") }
    var endTime by remember(initial?.id, defaultDate) { mutableStateOf(initial?.endTime ?: "15:00") }
    var location by remember(initial?.id, defaultDate) { mutableStateOf(initial?.location.orEmpty()) }
    var note by remember(initial?.id, defaultDate) { mutableStateOf(initial?.note.orEmpty()) }
    var colorIndex by remember(initial?.id, defaultDate) { mutableIntStateOf(initial?.colorIndex ?: 0) }
    var reminder by remember(initial?.id, defaultDate) { mutableStateOf(initial?.reminderEnabled ?: true) }
    var showDateDialog by remember { mutableStateOf(false) }
    var editingTimeTarget by remember { mutableStateOf<String?>(null) } // "start" or "end"

    MiuixEditorPage(
        title = if (initial == null) "新建日程" else "编辑日程",
        onDelete = onDelete,
        confirmEnabled = title.isNotBlank() && date.isNotBlank(),
        onConfirm = {
            onSave(
                LocalEvent(
                    id = initial?.id ?: UUID.randomUUID().toString().take(12),
                    title = title.trim(),
                    date = date.trim(),
                    startTime = startTime.trim(),
                    endTime = endTime.trim(),
                    location = location.trim(),
                    note = note.trim(),
                    colorIndex = colorIndex,
                    reminderEnabled = reminder
                )
            )
        },
        onDismiss = onDismiss
    ) {
        MiuixTextField(
            value = title,
            onValueChange = { title = it },
            placeholder = "日程标题，如：组会 / 实验课 / 社团活动"
        )

        // Grouped Date & Time MIUIX Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(p.surface)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("日期与时间", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.ink2)

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("今天" to today, "明天" to today.plusDays(1), "后天" to today.plusDays(2)).forEach { (label, d) ->
                    val str = d.toString()
                    FilterChip(label = label, selected = date == str, onClick = { date = str })
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(p.surfaceMuted)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        Haptics.light(context, view)
                        showDateDialog = true
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("日期", fontSize = 12.sp, color = p.ink3)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = formatDateCn(date),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.ink,
                        style = TabularStyle
                    )
                    Icon(AppIcons.ChevronRight, contentDescription = null, tint = p.ink3, modifier = Modifier.size(14.dp))
                }
            }

            Box(modifier = Modifier.fillMaxWidth().height(0.5.dp).background(p.border))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.surfaceMuted)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            Haptics.light(context, view)
                            editingTimeTarget = "start"
                        }
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("开始", fontSize = 11.sp, color = p.ink3)
                    Text(
                        text = startTime,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.ink,
                        style = TabularStyle
                    )
                }

                Text("→", fontSize = 16.sp, color = p.ink3, fontWeight = FontWeight.Medium)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.surfaceMuted)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            Haptics.light(context, view)
                            editingTimeTarget = "end"
                        }
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("结束", fontSize = 11.sp, color = p.ink3)
                    Text(
                        text = endTime,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.ink,
                        style = TabularStyle
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val startParsed = parseLocalTimeOrNull(startTime)
                val endParsed = parseLocalTimeOrNull(endTime)
                val currentMinutes = if (startParsed != null && endParsed != null) {
                    val diff = java.time.Duration.between(startParsed, endParsed).toMinutes()
                    if (diff > 0) diff else -1L
                } else -1L

                listOf("30分钟" to 30L, "1小时" to 60L, "2小时" to 120L).forEach { (label, mins) ->
                    FilterChip(
                        label = label,
                        selected = currentMinutes == mins,
                        onClick = {
                            val base = startParsed ?: LocalTime.of(14, 0)
                            val updatedEnd = base.plusMinutes(mins)
                            endTime = "%02d:%02d".format(updatedEnd.hour, updatedEnd.minute)
                        }
                    )
                }
            }
        }

        // Location & note grouped fields
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MiuixTextField(
                value = location,
                onValueChange = { location = it },
                placeholder = "地点（可选，如：沙河 教综 N204）"
            )
            MiuixTextField(
                value = note,
                onValueChange = { note = it },
                placeholder = "备注（可选）",
                singleLine = false,
                minLines = 2,
                maxLines = 4
            )
        }

        // Calm MIUIX color label picker
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(p.surface)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("标签颜色", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = p.ink2)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                eventColors.forEachIndexed { idx, col ->
                    val selected = colorIndex == idx
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(col)
                            .then(
                                if (selected) Modifier.border(2.dp, p.ink, CircleShape) else Modifier
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                Haptics.light(context, view)
                                colorIndex = idx
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                            )
                        }
                    }
                }
            }
        }

        MiuixSwitchRow(
            label = "开始前本地通知提醒",
            subtitle = "准点推送本地通知，不依赖云端",
            checked = reminder,
            onCheckedChange = { reminder = it }
        )
        if (reminder) {
            ReminderPermissionPromptRow()
        }
    }

    if (showDateDialog) {
        MiuixDatePickerDialog(
            initialDate = parseLocalDateOrNull(date) ?: today,
            onDismiss = { showDateDialog = false },
            onConfirm = { picked ->
                date = picked.toString()
                showDateDialog = false
            }
        )
    }

    if (editingTimeTarget != null) {
        val isStart = editingTimeTarget == "start"
        val cur = parseLocalTimeOrNull(if (isStart) startTime else endTime)
            ?: LocalTime.of(if (isStart) 14 else 15, 0)
        MiuixTimeWheelDialog(
            title = if (isStart) "选择开始时间" else "选择结束时间",
            initialHour = cur.hour,
            initialMinute = cur.minute,
            onDismiss = { editingTimeTarget = null },
            onConfirm = { h, m ->
                val formatted = "%02d:%02d".format(h, m)
                if (isStart) startTime = formatted else endTime = formatted
                editingTimeTarget = null
            }
        )
    }
}

@Composable
private fun ReminderPermissionPromptRow() {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current

    var notifGranted by remember { mutableStateOf(ReminderScheduler.hasNotificationPermission(context)) }
    var exactGranted by remember { mutableStateOf(ReminderScheduler.canScheduleExactAlarms(context)) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        notifGranted = ReminderScheduler.hasNotificationPermission(context)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notifGranted = ReminderScheduler.hasNotificationPermission(context)
        exactGranted = ReminderScheduler.canScheduleExactAlarms(context)
    }

    LaunchedEffect(Unit) {
        if (!notifGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    if (notifGranted && exactGranted) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(p.warnSoft)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = when {
                !notifGranted && !exactGranted -> "需授予通知权限与精确闹钟权限，才能在后台准点推送提醒"
                !notifGranted -> "尚未授予通知权限，到点后系统会拦截提醒通知"
                else -> "尚未授予精确闹钟权限，关闭应用后提醒可能会被系统延迟"
            },
            fontSize = 11.5.sp,
            color = p.warn,
            lineHeight = 16.sp
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!notifGranted) {
                FilterChip(
                    label = "开启通知权限",
                    selected = true,
                    onClick = {
                        Haptics.light(context, view)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            ReminderScheduler.openNotificationSettings(context)
                        }
                    }
                )
            }
            if (!exactGranted) {
                FilterChip(
                    label = "开启精确闹钟",
                    selected = true,
                    onClick = {
                        Haptics.light(context, view)
                        ReminderScheduler.openExactAlarmSettings(context)
                    }
                )
            }
        }
    }
}
