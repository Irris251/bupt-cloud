package cn.edu.bupt.cloud.ui.screens

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.edu.bupt.cloud.domain.CourseSlot
import cn.edu.bupt.cloud.domain.SchedulePlanner
import cn.edu.bupt.cloud.ui.AppUiState
import cn.edu.bupt.cloud.ui.MainViewModel
import cn.edu.bupt.cloud.ui.components.AppIcons
import cn.edu.bupt.cloud.ui.components.EmptyNoteCard
import cn.edu.bupt.cloud.ui.theme.LocalCloudPalette
import cn.edu.bupt.cloud.ui.theme.TabularStyle
import cn.edu.bupt.cloud.ui.theme.courseBlockColors
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.hypot

private val DAY_HEADERS = listOf("一", "二", "三", "四", "五", "六", "日")
private val SLOT_HEIGHT = 54.dp
private val TIME_COL_WIDTH = 28.dp

@Composable
fun TimetableScreen(state: AppUiState, vm: MainViewModel) {
    val p = LocalCloudPalette.current
    val view = LocalView.current
    val currentWeek = remember(state.timetable) { SchedulePlanner.calculateWeek(state.timetable) }
    val maxWeek = remember(state.timetable) { maxOf(state.timetable.maxWeek, 25) }
    val today = remember { LocalDate.now() }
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
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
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
        if (pagerState.targetPage != targetPage) {
            pagerState.animateScrollToPage(targetPage)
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
                        ) { vm.selectWeek((displayWeek - 1).coerceIn(1, maxWeek)) },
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
                        ) { vm.selectWeek(currentWeek.coerceIn(1, maxWeek)) }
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
                        ) { vm.selectWeek((displayWeek + 1).coerceIn(1, maxWeek)) },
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
                    ) { vm.syncTimetableOnly() }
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
            // Directional axis-lock: lock horizontal vs vertical early to stop diagonal swipe misfires.
            val lockedAxisRef = remember { intArrayOf(0) } // 0=undecided, 1=horizontal, 2=vertical
            var verticalScrollEnabled by remember { mutableStateOf(true) }
            var pagerScrollEnabled by remember { mutableStateOf(true) }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            lockedAxisRef[0] = 0
                            verticalScrollEnabled = true
                            pagerScrollEnabled = true
                            val startPos = down.position
                            try {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val active = event.changes.firstOrNull { it.pressed } ?: break
                                    if (lockedAxisRef[0] == 0) {
                                        val dx = active.position.x - startPos.x
                                        val dy = active.position.y - startPos.y
                                        if (hypot(dx, dy) >= 8f) {
                                            if (abs(dx) * 1.15f >= abs(dy)) {
                                                lockedAxisRef[0] = 1
                                                verticalScrollEnabled = false
                                            } else {
                                                lockedAxisRef[0] = 2
                                                pagerScrollEnabled = false
                                            }
                                        }
                                    }
                                }
                            } finally {
                                lockedAxisRef[0] = 0
                                verticalScrollEnabled = true
                                pagerScrollEnabled = true
                            }
                        }
                    }
            ) {
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    userScrollEnabled = pagerScrollEnabled,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    val targetWeek = page + 1
                    val weekDates = remember(state.timetable, targetWeek) {
                        SchedulePlanner.weekDates(state.timetable, targetWeek)
                    }
                    val weekCourses = remember(state.timetable, targetWeek) {
                        SchedulePlanner.coursesForWeek(state.timetable, targetWeek)
                    }
                    val vScroll = rememberScrollState()
                    val blockVerticalWhenHorizontal = remember(pagerState) {
                        object : NestedScrollConnection {
                            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                                return if (lockedAxisRef[0] == 1 || pagerState.isScrollInProgress) {
                                    Offset(0f, available.y)
                                } else Offset.Zero
                            }

                            override suspend fun onPreFling(available: Velocity): Velocity {
                                return if (lockedAxisRef[0] == 1 || pagerState.isScrollInProgress) {
                                    Velocity(0f, available.y)
                                } else Velocity.Zero
                            }
                        }
                    }

                    Column(modifier = Modifier.fillMaxSize()) {
                        // Day header row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Spacer(Modifier.width(TIME_COL_WIDTH))
                            weekDates.forEachIndexed { idx, date ->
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

                        // Scrollable 14-period grid
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .nestedScroll(blockVerticalWhenHorizontal)
                        ) {
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(vScroll, enabled = verticalScrollEnabled)
                            ) {
                                val totalHeight = SLOT_HEIGHT * 14
                                val dayColWidth = (maxWidth - TIME_COL_WIDTH) / 7f

                                Box(modifier = Modifier.fillMaxWidth().height(totalHeight)) {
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

                                    // Tight top-aligned MIUIX course blocks with full compact room code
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
                                }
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
