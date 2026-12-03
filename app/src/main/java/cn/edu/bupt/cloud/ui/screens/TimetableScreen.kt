package cn.edu.bupt.cloud.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.edu.bupt.cloud.domain.CourseSlot
import cn.edu.bupt.cloud.domain.SchedulePlanner
import cn.edu.bupt.cloud.ui.AppUiState
import cn.edu.bupt.cloud.ui.MainViewModel
import cn.edu.bupt.cloud.ui.components.AppIcons
import cn.edu.bupt.cloud.ui.components.EmptyNoteCard
import cn.edu.bupt.cloud.ui.components.Haptics
import cn.edu.bupt.cloud.ui.theme.LocalCloudPalette
import cn.edu.bupt.cloud.ui.theme.TabularStyle
import cn.edu.bupt.cloud.ui.theme.courseBlockColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val DAY_HEADERS = listOf("一", "二", "三", "四", "五", "六", "日")
private val SLOT_HEIGHT = 54.dp
private val TIME_COL_WIDTH = 28.dp

@Composable
fun TimetableScreen(state: AppUiState, vm: MainViewModel) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val currentWeek = remember(state.timetable) { SchedulePlanner.calculateWeek(state.timetable) }
    val maxWeek = remember(state.timetable) { maxOf(state.timetable.maxWeek, 25) }
    var nowDateTime by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            nowDateTime = LocalDateTime.now()
        }
    }
    val today = nowDateTime.toLocalDate()
    val nowTime = nowDateTime.toLocalTime()
    val targetTimeSlot = remember(nowTime) { SchedulePlanner.currentTimeSlotPosition(nowTime) }
    val nowTimeLabel = remember(nowTime) { nowTime.format(DateTimeFormatter.ofPattern("HH:mm")) }
    val animatedTimeSlot = remember { Animatable(0f) }
    LaunchedEffect(targetTimeSlot) {
        animatedTimeSlot.animateTo(
            targetValue = targetTimeSlot,
            animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing)
        )
    }
    var inspectedCourse by remember { mutableStateOf<CourseSlot?>(null) }

    val pagerState = rememberPagerState(
        initialPage = (state.selectedWeek - 1).coerceIn(0, maxWeek - 1),
        pageCount = { maxWeek }
    )
    val latestSelectedWeek by rememberUpdatedState(state.selectedWeek)

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .drop(1)
            .collect {
                Haptics.medium(context, view)
            }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { page ->
                val week = page + 1
                if (week != latestSelectedWeek) {
                    vm.selectWeek(week)
                }
            }
    }

    LaunchedEffect(state.selectedWeek, maxWeek) {
        val targetPage = (state.selectedWeek - 1).coerceIn(0, maxWeek - 1)
        if (!pagerState.isScrollInProgress && pagerState.currentPage != targetPage) {
            pagerState.animateScrollToPage(targetPage)
        }
    }

    fun jumpToWeek(week: Int) {
        val clamped = week.coerceIn(1, maxWeek)
        vm.selectWeek(clamped)
        if (state.timetable.courses.isNotEmpty()) {
            scope.launch { pagerState.animateScrollToPage(clamped - 1) }
        }
    }

    val displayWeek = if (state.timetable.courses.isEmpty()) {
        state.selectedWeek
    } else {
        pagerState.currentPage + 1
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 6.dp, vertical = 10.dp)
    ) {
        // MIUIX Week switcher header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(p.surface)
                        .clickable(
                            enabled = displayWeek > 1,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { jumpToWeek(displayWeek - 1) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        AppIcons.ChevronLeft,
                        contentDescription = "上一周",
                        tint = if (displayWeek > 1) p.ink else p.ink3.copy(alpha = 0.45f),
                        modifier = Modifier.size(16.dp)
                    )
                }
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { jumpToWeek(currentWeek) }
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "第 $displayWeek 周",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.ink,
                        style = TabularStyle
                    )
                    Text(
                        text = if (displayWeek == currentWeek) "本周" else "点击返回本周 ($currentWeek)",
                        fontSize = 10.5.sp,
                        color = if (displayWeek == currentWeek) p.accent else p.ink3
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(p.surface)
                        .clickable(
                            enabled = displayWeek < maxWeek,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { jumpToWeek(displayWeek + 1) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        AppIcons.ChevronRight,
                        contentDescription = "下一周",
                        tint = if (displayWeek < maxWeek) p.ink else p.ink3.copy(alpha = 0.45f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(11.dp))
                    .background(p.surface)
                    .clickable(
                        enabled = !state.syncingJwgl,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        Haptics.light(context, view)
                        vm.syncTimetableOnly()
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (state.syncingJwgl) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 1.8.dp, color = p.accent)
                } else {
                    Icon(AppIcons.Refresh, contentDescription = "同步课表", tint = p.accent, modifier = Modifier.size(15.dp))
                }
                Text("同步", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
            }
        }

        if (state.timetable.courses.isEmpty()) {
            Spacer(Modifier.height(16.dp))
            Box(modifier = Modifier.padding(horizontal = 10.dp)) {
                EmptyNoteCard(
                    title = "还没有课表数据",
                    subtitle = "请登录北邮移动教务系统拉取完整学期课表",
                    actionLabel = "去登录教务",
                    onAction = { vm.setShowSettings(true) }
                )
            }
        } else {
            // Pinned weekday/date header synced with active week
            val headerDates = remember(state.timetable, displayWeek) {
                SchedulePlanner.weekDates(state.timetable, displayWeek)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(Modifier.width(TIME_COL_WIDTH))
                headerDates.forEachIndexed { idx, date ->
                    val isToday = date == today
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isToday) p.accentSoft else p.bg)
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = DAY_HEADERS[idx],
                            fontSize = 11.sp,
                            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                            color = if (isToday) p.accent else p.ink2
                        )
                        Text(
                            text = date.format(DateTimeFormatter.ofPattern("M/d")),
                            fontSize = 10.sp,
                            color = if (isToday) p.accent else p.ink3,
                            style = TabularStyle
                        )
                    }
                }
            }

            // Outer vertical scroll + inner HorizontalPager so horizontal week swipes win first and never snap back halfway
            val vScroll = rememberScrollState()
            val totalHeight = SLOT_HEIGHT * 14
            val flingBehavior = PagerDefaults.flingBehavior(
                state = pagerState,
                pagerSnapDistance = PagerSnapDistance.atMost(1),
                snapPositionalThreshold = 0.2f,
                snapAnimationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(vScroll)
            ) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    flingBehavior = flingBehavior,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(totalHeight)
                ) { page ->
                    val targetWeek = page + 1
                    val weekCourses = remember(state.timetable, targetWeek) {
                        SchedulePlanner.coursesForWeek(state.timetable, targetWeek)
                    }
                    val pageDates = remember(state.timetable, targetWeek) {
                        SchedulePlanner.weekDates(state.timetable, targetWeek)
                    }
                    val todayColIdx = pageDates.indexOf(today)

                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val dayColWidth = (maxWidth - TIME_COL_WIDTH) / 7f

                        // Subtle grid lines & period labels
                        Column(modifier = Modifier.fillMaxSize()) {
                            SchedulePlanner.PERIOD_TIMES.forEach { pt ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(SLOT_HEIGHT),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .width(TIME_COL_WIDTH)
                                            .padding(top = 4.dp, end = 3.dp),
                                        horizontalAlignment = Alignment.End
                                    ) {
                                        Text(
                                            text = pt.period.toString(),
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = p.ink2,
                                            style = TabularStyle
                                        )
                                        Text(
                                            text = pt.start,
                                            fontSize = 8.sp,
                                            color = p.ink3,
                                            style = TabularStyle
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .border(0.5.dp, p.border.copy(alpha = 0.45f))
                                    )
                                }
                            }
                        }

                        // Layer 1: Today column highlight & elapsed sweep wash beneath courses
                        if (todayColIdx in 0..6) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val colLeft = TIME_COL_WIDTH.toPx() + dayColWidth.toPx() * todayColIdx
                                val colWidth = dayColWidth.toPx()
                                val pointerY = (SLOT_HEIGHT.toPx() * animatedTimeSlot.value).coerceIn(0f, size.height)

                                drawRect(
                                    color = p.accent.copy(alpha = if (p.isDark) 0.05f else 0.035f),
                                    topLeft = Offset(colLeft, 0f),
                                    size = Size(colWidth, size.height)
                                )
                                if (pointerY > 0.5f) {
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            colors = listOf(
                                                p.danger.copy(alpha = if (p.isDark) 0.04f else 0.025f),
                                                p.danger.copy(alpha = if (p.isDark) 0.16f else 0.11f)
                                            ),
                                            startY = 0f,
                                            endY = pointerY
                                        ),
                                        topLeft = Offset(colLeft, 0f),
                                        size = Size(colWidth, pointerY)
                                    )
                                }
                            }
                        }

                        // Layer 2: Tight top-aligned MIUIX course blocks with full compact room code
                        weekCourses.forEach { course ->
                            val dayIdx = (course.weekday - 1).coerceIn(0, 6)
                            val s = course.sectionStart.coerceIn(1, 14)
                            val span = (course.sectionEnd - s + 1).coerceAtLeast(1)
                            val (bgCol, fgCol) = courseBlockColors(course.name, p.isDark)

                            Box(
                                modifier = Modifier
                                    .offset(
                                        x = TIME_COL_WIDTH + dayColWidth * dayIdx + 1.5.dp,
                                        y = SLOT_HEIGHT * (s - 1) + 1.5.dp
                                    )
                                    .width(dayColWidth - 3.dp)
                                    .height(SLOT_HEIGHT * span - 3.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(bgCol)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { inspectedCourse = course }
                                    .padding(horizontal = 4.dp, vertical = 5.dp)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = course.name,
                                        fontSize = 10.5.sp,
                                        lineHeight = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = fgCol,
                                        maxLines = if (span >= 2) 4 else 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val loc = course.gridLocationDisplay
                                    if (loc.isNotBlank()) {
                                        Text(
                                            text = loc,
                                            fontSize = 9.5.sp,
                                            lineHeight = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = fgCol.copy(alpha = 0.86f),
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        // Layer 3: Sweeping current-time pointer & time badge above courses
                        if (todayColIdx in 0..6) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val colLeft = TIME_COL_WIDTH.toPx() + dayColWidth.toPx() * todayColIdx
                                val colWidth = dayColWidth.toPx()
                                val rawY = SLOT_HEIGHT.toPx() * animatedTimeSlot.value
                                val lineY = rawY.coerceIn(2.dp.toPx(), size.height - 2.dp.toPx())

                                val trailH = minOf(12.dp.toPx(), lineY)
                                if (trailH > 1f) {
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            colors = listOf(
                                                Color.Transparent,
                                                p.danger.copy(alpha = if (p.isDark) 0.22f else 0.15f)
                                            ),
                                            startY = lineY - trailH,
                                            endY = lineY
                                        ),
                                        topLeft = Offset(colLeft, lineY - trailH),
                                        size = Size(colWidth, trailH)
                                    )
                                }

                                if (todayColIdx > 0) {
                                    drawLine(
                                        color = p.danger.copy(alpha = 0.28f),
                                        start = Offset(TIME_COL_WIDTH.toPx(), lineY),
                                        end = Offset(colLeft, lineY),
                                        strokeWidth = 0.8.dp.toPx()
                                    )
                                }

                                drawLine(
                                    color = p.danger,
                                    start = Offset(colLeft, lineY),
                                    end = Offset(colLeft + colWidth, lineY),
                                    strokeWidth = 1.8.dp.toPx(),
                                    cap = StrokeCap.Round
                                )

                                val dotCenter = Offset(colLeft, lineY)
                                drawCircle(
                                    color = p.danger.copy(alpha = 0.24f),
                                    radius = 4.8.dp.toPx(),
                                    center = dotCenter
                                )
                                drawCircle(
                                    color = p.bg,
                                    radius = 3.4.dp.toPx(),
                                    center = dotCenter
                                )
                                drawCircle(
                                    color = p.danger,
                                    radius = 2.4.dp.toPx(),
                                    center = dotCenter
                                )
                            }

                            val pillTop = (SLOT_HEIGHT * animatedTimeSlot.value - 7.dp)
                                .coerceIn(0.dp, totalHeight - 14.dp)
                            Box(
                                modifier = Modifier
                                    .offset(x = 0.5.dp, y = pillTop)
                                    .width(TIME_COL_WIDTH - 1.dp)
                                    .height(14.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(p.danger),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = nowTimeLabel,
                                    fontSize = 7.5.sp,
                                    lineHeight = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false,
                                    style = TabularStyle
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    inspectedCourse?.let { c ->
        val (sTime, eTime) = SchedulePlanner.timeRangeForSections(
            c.sectionStart, c.sectionEnd, c.startTime, c.endTime
        )
        AlertDialog(
            onDismissRequest = { inspectedCourse = null },
            containerColor = p.surface,
            shape = RoundedCornerShape(22.dp),
            title = { Text(c.name, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = p.ink) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DetailLine("时间", "周${DAY_HEADERS[c.weekday - 1]} ${c.sectionLabel} ($sTime–$eTime)")
                    DetailLine("地点", c.locationDisplay.ifBlank { "未注明" })
                    DetailLine("教师", c.teacher.ifBlank { "未注明" })
                    DetailLine("周次", c.weekText.ifBlank { "全学期" })
                    if (c.classCohort.isNotBlank()) DetailLine("合班", c.classCohort)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val target = c
                    inspectedCourse = null
                    vm.openLinkedEmptyClassrooms(target)
                }) {
                    Text("查课后空教室")
                }
            },
            dismissButton = {
                TextButton(onClick = { inspectedCourse = null }) {
                    Text("关闭")
                }
            }
        )
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    val p = LocalCloudPalette.current
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, fontSize = 13.sp, color = p.ink3, modifier = Modifier.width(40.dp))
        Text(value, fontSize = 13.sp, color = p.ink, modifier = Modifier.weight(1f))
    }
}
