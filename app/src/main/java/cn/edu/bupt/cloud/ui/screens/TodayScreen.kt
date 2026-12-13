package cn.edu.bupt.cloud.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.edu.bupt.cloud.domain.CourseSlot
import cn.edu.bupt.cloud.domain.LocalTodo
import cn.edu.bupt.cloud.domain.RepeatRule
import cn.edu.bupt.cloud.domain.SchedulePlanner
import cn.edu.bupt.cloud.domain.TodoRecurrence
import cn.edu.bupt.cloud.network.UcloudClient
import cn.edu.bupt.cloud.ui.AppUiState
import cn.edu.bupt.cloud.ui.MainTab
import cn.edu.bupt.cloud.ui.MainViewModel
import cn.edu.bupt.cloud.ui.components.AppIcons
import cn.edu.bupt.cloud.ui.components.EmptyNoteCard
import cn.edu.bupt.cloud.ui.components.HairlineCard
import cn.edu.bupt.cloud.ui.components.Haptics
import cn.edu.bupt.cloud.ui.components.SectionHeading
import cn.edu.bupt.cloud.ui.theme.LocalCloudPalette
import cn.edu.bupt.cloud.ui.theme.TabularStyle
import cn.edu.bupt.cloud.ui.theme.deadlineGradientColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val WEEKDAY_CN = listOf("", "周一", "周二", "周三", "周四", "周五", "周六", "周日")

@Composable
fun TodayScreen(state: AppUiState, vm: MainViewModel) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    val today = remember { LocalDate.now() }
    val todayStr = remember { today.toString() }
    val dateLabel = remember {
        "${today.format(DateTimeFormatter.ofPattern("M月d日"))} ${WEEKDAY_CN[today.dayOfWeek.value]}"
    }

    val currentWeek = remember(state.timetable) { SchedulePlanner.calculateWeek(state.timetable, today) }
    val todayCourses = remember(state.timetable, today) { SchedulePlanner.coursesForDate(state.timetable, today) }
    val highlight = remember(todayCourses) { SchedulePlanner.evaluateTodayHighlight(todayCourses) }
    val todayEvents = remember(state.localEvents, todayStr) {
        state.localEvents.filter { it.date == todayStr }.sortedBy { it.startTime }
    }
    val todayTodos = remember(state.localTodos, today) {
        TodoRecurrence.sortByEarliestDue(
            state.localTodos.filter {
                TodoRecurrence.isDueOnDate(it, today) || TodoRecurrence.isOverdue(it, today)
            },
            today
        )
    }
    val urgentUcloud = remember(state.ucloudTodos) { state.ucloudTodos.take(5) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // MIUIX large title header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = dateLabel,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.ink,
                        style = TabularStyle
                    )
                    val sub = if (state.timetable.courses.isNotEmpty()) {
                        "第 $currentWeek 周 · 今日 ${todayCourses.size} 节课"
                    } else {
                        "点击右上角登录教务与云邮"
                    }
                    Text(
                        text = sub,
                        fontSize = 12.sp,
                        color = p.ink2,
                        style = TabularStyle
                    )
                }
                val settingsInteraction = remember { MutableInteractionSource() }
                val settingsPressed by settingsInteraction.collectIsPressedAsState()
                val settingsScale by animateFloatAsState(
                    targetValue = if (settingsPressed) 0.9f else 1f,
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
                    label = "settingsScale"
                )
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .graphicsLayer {
                            scaleX = settingsScale
                            scaleY = settingsScale
                        }
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.surface)
                        .clickable(
                            interactionSource = settingsInteraction,
                            indication = null
                        ) {
                            Haptics.medium(context, view)
                            vm.setShowSettings(true)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(AppIcons.Settings, contentDescription = "设置", tint = p.ink, modifier = Modifier.size(20.dp))
                }
            }
        }

        // Enlarged full-width QR sign-in action button
        item {
            QrSignActionButton(
                onClick = { vm.setShowScanner(true) }
            )
        }

        // Current / Next course spotlight
        item {
            val active = highlight.ongoing ?: highlight.next
            if (active != null) {
                val isOngoing = highlight.ongoing != null
                val (sTime, eTime) = SchedulePlanner.timeRangeForSections(
                    active.sectionStart, active.sectionEnd, active.startTime, active.endTime
                )
                HairlineCard(onClick = { vm.selectTab(MainTab.TIMETABLE) }) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .width(3.5.dp)
                                .height(46.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(if (isOngoing) p.ok else p.accent)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (isOngoing) "正在上课 · 剩余 ${highlight.minutesRemaining} 分钟" else "下一节 · ${highlight.minutesUntilNext} 分钟后",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isOngoing) p.ok else p.accent,
                                    style = TabularStyle
                                )
                                Text(
                                    text = "$sTime–$eTime",
                                    fontSize = 11.5.sp,
                                    color = p.ink3,
                                    style = TabularStyle
                                )
                            }
                            Text(
                                text = active.name,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${active.locationDisplay.ifBlank { "地点待定" }} · ${active.sectionLabel}",
                                fontSize = 12.sp,
                                color = p.ink2
                            )
                        }
                    }
                }
            } else if (state.timetable.courses.isNotEmpty()) {
                HairlineCard(onClick = { vm.selectTab(MainTab.TIMETABLE) }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("今日课程已结束", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                            Text("点击查看完整课表或联动查询空教室自习", fontSize = 12.sp, color = p.ink3)
                        }
                        Text("查看课表", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = p.accent)
                    }
                }
            } else {
                EmptyNoteCard(
                    title = "尚未同步课表",
                    subtitle = "登录北邮移动教务后，课表与空教室将自动联动",
                    actionLabel = "前往设置登录",
                    onAction = { vm.setShowSettings(true) }
                )
            }
        }

        // Today's courses list (hidden once all courses today have ended)
        if (todayCourses.isNotEmpty() && (highlight.ongoing != null || highlight.next != null)) {
            item {
                SectionHeading(
                    title = "今日课表",
                    trailing = "全部",
                    onTrailingClick = { vm.selectTab(MainTab.TIMETABLE) }
                )
            }
            items(todayCourses, key = { "c_${it.id}" }) { c ->
                TodayCourseRow(course = c, onFindEmptyAfter = { vm.openLinkedEmptyClassrooms(c) })
            }
        }

        // Local schedule events today
        if (todayEvents.isNotEmpty()) {
            item {
                SectionHeading(
                    title = "今日日程",
                    trailing = "管理",
                    onTrailingClick = { vm.selectTab(MainTab.PLANNER) }
                )
            }
            items(todayEvents, key = { "ev_${it.id}" }) { ev ->
                HairlineCard {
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
                        Text(
                            text = "${ev.startTime}–${ev.endTime}",
                            fontSize = 12.sp,
                            color = p.ink2,
                            style = TabularStyle
                        )
                    }
                }
            }
        }

        // Local Todos today (sorted earliest due first)
        item {
            SectionHeading(
                title = "个人待办",
                trailing = "新增 / 管理",
                onTrailingClick = { vm.selectTab(MainTab.PLANNER) }
            )
        }
        if (todayTodos.isEmpty()) {
            item {
                HairlineCard(onClick = { vm.selectTab(MainTab.PLANNER) }) {
                    Text("今日暂无个人待办，点击前往「日程」添加", fontSize = 13.sp, color = p.ink3)
                }
            }
        } else {
            items(todayTodos, key = { "td_${it.id}" }) { todo ->
                val done = TodoRecurrence.isDoneOnDate(todo, today)
                val overdue = TodoRecurrence.isOverdue(todo, today)
                LocalTodoRow(
                    todo = todo,
                    done = done,
                    overdue = overdue,
                    onToggle = { vm.toggleLocalTodo(todo, today) }
                )
            }
        }

        // UCloud urgent undone
        item {
            SectionHeading(
                title = "云邮待办",
                trailing = if (state.ucloudTodos.isEmpty()) "去登录" else "共 ${state.ucloudTodos.size} 项",
                onTrailingClick = { vm.selectTab(MainTab.UCLOUD) }
            )
        }
        if (urgentUcloud.isEmpty()) {
            item {
                HairlineCard(onClick = { vm.selectTab(MainTab.UCLOUD) }) {
                    val hint = if (state.ucloudSession.accessToken.isBlank()) {
                        "尚未登录云邮平台，点击前往同步作业与测验"
                    } else {
                        "当前没有未完成的云邮待办"
                    }
                    Text(hint, fontSize = 13.sp, color = p.ink3)
                }
            }
        } else {
            items(urgentUcloud, key = { "uc_${it.activityId}" }) { item ->
                HairlineCard(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    onClick = { vm.openAssignmentDetail(item.activityId) }
                ) {
                    val hasEndTime = item.endTime.isNotBlank()
                    val endPad = if (hasEndTime) 96.dp else 0.dp
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 64.dp)
                    ) {
                        if (item.siteName.isNotBlank()) {
                            Text(
                                text = item.siteName,
                                fontSize = 11.sp,
                                color = p.accent,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(end = endPad)
                            )
                        }
                        Text(
                            text = item.title,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(
                                    top = if (item.siteName.isNotBlank()) 12.dp else 0.dp,
                                    bottom = 4.dp,
                                    end = endPad
                                )
                        )
                        if (hasEndTime) {
                            val countdown = remember(item.endTime) {
                                UcloudClient.evaluateDeadlineCountdown(item.endTime)
                            }
                            if (countdown != null) {
                                val (fg, _) = p.deadlineGradientColors(countdown.minutesLeft)
                                Text(
                                    text = countdown.label,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = fg,
                                    style = TabularStyle,
                                    modifier = Modifier.align(Alignment.CenterEnd)
                                )
                            }
                            Text(
                                text = item.endTime.take(16).removePrefix("${today.year}-"),
                                fontSize = 10.5.sp,
                                color = p.ink3,
                                style = TabularStyle,
                                modifier = Modifier.align(Alignment.BottomEnd)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QrSignActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
        label = "qrActionScale"
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(16.dp))
            .background(p.surface)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    Haptics.medium(context, view)
                    onClick()
                }
            )
            .padding(horizontal = 18.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(p.accentSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = AppIcons.QrScan,
                contentDescription = "扫码签到",
                tint = p.accent,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = "扫码签到",
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = p.ink
        )
    }
}

@Composable
private fun TodayCourseRow(course: CourseSlot, onFindEmptyAfter: () -> Unit) {
    val p = LocalCloudPalette.current
    val (s, e) = SchedulePlanner.timeRangeForSections(
        course.sectionStart, course.sectionEnd, course.startTime, course.endTime
    )
    HairlineCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.width(56.dp)) {
                Text(s, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.ink, style = TabularStyle)
                Text(e, fontSize = 11.sp, color = p.ink3, style = TabularStyle)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(course.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = p.ink)
                Text(
                    "${course.locationDisplay.ifBlank { "地点未注明" }} · ${course.sectionLabel}",
                    fontSize = 12.sp,
                    color = p.ink2
                )
            }
            Text(
                text = "空教室",
                fontSize = 11.sp,
                color = p.accent,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(p.accentSoft)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onFindEmptyAfter
                    )
                    .padding(horizontal = 9.dp, vertical = 5.dp)
            )
        }
    }
}

@Composable
fun LocalTodoRow(
    todo: LocalTodo,
    done: Boolean,
    overdue: Boolean,
    onToggle: () -> Unit,
    onClick: (() -> Unit)? = null
) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    val circleBg by animateColorAsState(
        targetValue = if (done) p.accent else p.surface,
        label = "todoBg"
    )
    HairlineCard(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(circleBg)
                    .border(
                        1.5.dp,
                        if (done) p.accent else if (todo.priority == 2) p.warn else p.ink3,
                        CircleShape
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            Haptics.medium(context, view)
                            onToggle()
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (done) {
                    Icon(AppIcons.Check, contentDescription = null, tint = p.surface, modifier = Modifier.size(13.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = todo.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (done) p.ink3 else p.ink,
                    textDecoration = if (done) TextDecoration.LineThrough else TextDecoration.None
                )
                val showRightDeadline = !done && (
                    (todo.repeatRule == RepeatRule.SINGLE && todo.dueDate.isNotBlank()) ||
                        (todo.repeatRule != RepeatRule.SINGLE && todo.dueTime.isNotBlank() &&
                            TodoRecurrence.isDueOnDate(todo, LocalDate.now()))
                )
                val metaParts = buildList {
                    add(todo.category)
                    if (todo.repeatRule.label != "单次") add(todo.repeatRule.label)
                    if (!showRightDeadline) {
                        if (todo.dueDate.isNotBlank()) add(todo.dueDate)
                        if (todo.dueTime.isNotBlank()) add(todo.dueTime)
                    }
                }
                Text(
                    text = metaParts.joinToString(" · "),
                    fontSize = 11.sp,
                    color = if (overdue) p.danger else p.ink3,
                    style = TabularStyle
                )
            }
            if (!done) {
                val deadlineStr = remember(todo.dueDate, todo.dueTime, todo.repeatRule) {
                    when {
                        todo.repeatRule == RepeatRule.SINGLE && todo.dueDate.isNotBlank() ->
                            if (todo.dueTime.isNotBlank()) "${todo.dueDate} ${todo.dueTime}" else todo.dueDate
                        todo.repeatRule != RepeatRule.SINGLE && todo.dueTime.isNotBlank() &&
                            TodoRecurrence.isDueOnDate(todo, LocalDate.now()) ->
                            "${LocalDate.now()} ${todo.dueTime}"
                        else -> ""
                    }
                }
                val countdown = remember(deadlineStr) {
                    if (deadlineStr.isNotBlank()) UcloudClient.evaluateDeadlineCountdown(deadlineStr) else null
                }
                if (countdown != null) {
                    Spacer(Modifier.width(10.dp))
                    val (fg, _) = p.deadlineGradientColors(countdown.minutesLeft)
                    val currentYearPrefix = remember { "${LocalDate.now().year}-" }
                    Column(
                        modifier = Modifier.fillMaxHeight(),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.Bottom)
                    ) {
                        Text(
                            text = countdown.label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = fg,
                            style = TabularStyle
                        )
                        Text(
                            text = deadlineStr.removePrefix(currentYearPrefix),
                            fontSize = 10.5.sp,
                            color = if (overdue) p.danger else p.ink3,
                            style = TabularStyle
                        )
                    }
                }
            }
        }
    }
}
