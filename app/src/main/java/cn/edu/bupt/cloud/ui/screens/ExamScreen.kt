package cn.edu.bupt.cloud.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.edu.bupt.cloud.domain.CourseScore
import cn.edu.bupt.cloud.domain.ExamItem
import cn.edu.bupt.cloud.ui.AppUiState
import cn.edu.bupt.cloud.ui.MainViewModel
import cn.edu.bupt.cloud.ui.components.AppIcons
import cn.edu.bupt.cloud.ui.components.EmptyNoteCard
import cn.edu.bupt.cloud.ui.components.FilterChip
import cn.edu.bupt.cloud.ui.components.HairlineCard
import cn.edu.bupt.cloud.ui.components.Haptics
import cn.edu.bupt.cloud.ui.components.MiuixSearchBar
import cn.edu.bupt.cloud.ui.components.SegmentedTabs
import cn.edu.bupt.cloud.ui.theme.LocalCloudPalette
import cn.edu.bupt.cloud.ui.theme.TabularStyle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

@Composable
fun ExamScreen(
    state: AppUiState,
    vm: MainViewModel,
    onBack: () -> Unit
) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    var subTab by remember { mutableIntStateOf(0) } // 0 = 考试安排, 1 = 考试成绩
    var selectedSemester by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }

    // 仅在本地尚无缓存时首次自动拉取；已有缓存时未点击「同步」自动读取上次缓存
    LaunchedEffect(state.ready, state.jwglCreds.username) {
        val hasCache = state.examsSyncedAt > 0L || state.scoreReport != null || state.examItems.isNotEmpty()
        if (state.ready &&
            state.jwglCreds.username.isNotBlank() &&
            !hasCache &&
            !state.loadingExams &&
            state.examError.isEmpty()
        ) {
            vm.fetchScoresAndExams()
        }
    }

    val allCourses = state.scoreReport?.courses.orEmpty()
    val semesters = remember(allCourses) {
        allCourses.map { it.semester }.filter { it.isNotBlank() }.distinct().sortedDescending()
    }
    val query = searchQuery.trim()
    val filteredScores = remember(allCourses, selectedSemester, query) {
        allCourses.filter { c ->
            (selectedSemester.isBlank() || c.semester == selectedSemester) &&
                (query.isEmpty() || c.courseName.contains(query, ignoreCase = true) || c.courseCode.contains(query, ignoreCase = true))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ToolSubHeader(
            title = "成绩与考试",
            onBack = onBack,
            trailing = {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(11.dp))
                        .background(p.surface)
                        .clickable(enabled = !state.loadingExams) {
                            Haptics.light(context, view)
                            vm.fetchScoresAndExams(forceRelogin = true)
                        }
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (state.loadingExams) {
                        CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 1.8.dp, color = p.accent)
                    } else {
                        Icon(AppIcons.Refresh, contentDescription = "刷新", tint = p.accent, modifier = Modifier.size(14.dp))
                    }
                    Text("同步", fontSize = 12.sp, color = p.ink)
                }
            }
        )

        SegmentedTabs(
            options = listOf("考试安排 (${state.examItems.size})", "考试成绩 (${allCourses.size})"),
            selectedIndex = subTab,
            onSelect = { subTab = it }
        )

        // 本地缓存状态说明条（未刷新时自动读取上次缓存）
        val hasCachedData = state.examsSyncedAt > 0L || state.scoreReport != null || state.examItems.isNotEmpty()
        val syncTimeLabel = remember(state.examsSyncedAt) { formatSyncTime(state.examsSyncedAt) }
        val cacheNotice = when {
            state.loadingExams && hasCachedData -> "正在同步最新数据，当前先展示上次本地缓存"
            state.examsFromCache && syncTimeLabel.isNotBlank() ->
                "未刷新时自动读取上次缓存（同步于 $syncTimeLabel），点击右上角「同步」更新"
            state.examsFromCache ->
                "未刷新时自动读取上次本地缓存，点击右上角「同步」拉取最新数据"
            syncTimeLabel.isNotBlank() ->
                "已同步最新数据（$syncTimeLabel），已自动缓存，下次进入未刷新将优先读取"
            else ->
                "未刷新时自动读取本地缓存，点击右上角「同步」拉取最新成绩与考试安排"
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(p.surface)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = AppIcons.Clock,
                contentDescription = null,
                tint = if (state.examsFromCache) p.accent else p.ok,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = cacheNotice,
                fontSize = 11.5.sp,
                color = p.ink2,
                lineHeight = 16.sp,
                modifier = Modifier.weight(1f)
            )
        }

        if (state.examError.isNotBlank() && !hasCachedData) {
            EmptyNoteCard(
                title = "暂无法获取教务数据",
                subtitle = state.examError,
                actionLabel = if (state.jwglCreds.username.isBlank()) "去设置登录" else "重试",
                onAction = {
                    if (state.jwglCreds.username.isBlank()) vm.setShowSettings(true) else vm.fetchScoresAndExams(forceRelogin = true)
                }
            )
            return
        }

        if (state.examError.isNotBlank() && hasCachedData) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(p.warnSoft)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "同步失败（${state.examError}），已保留本地缓存",
                    fontSize = 11.5.sp,
                    color = p.warn,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "重试",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.accent,
                    modifier = Modifier.clickable {
                        Haptics.light(context, view)
                        vm.fetchScoresAndExams(forceRelogin = true)
                    }
                )
            }
        }

        if (state.loadingExams && !hasCachedData) {
            Box(modifier = Modifier.fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = p.accent)
            }
            return
        }

        if (subTab == 0) {
            if (state.examItems.isEmpty()) {
                EmptyNoteCard(
                    title = "当前暂无已公布的考试安排",
                    subtitle = state.examScheduleNote.ifBlank {
                        "已同时查询移动教务与本科教务系统；若临近考试周可点击右上角同步刷新"
                    },
                    actionLabel = "重新同步",
                    onAction = { vm.fetchScoresAndExams(forceRelogin = true) }
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(state.examItems, key = { it.id }) { exam ->
                        ExamItemCard(exam)
                    }
                }
            }
        } else {
            if (allCourses.isEmpty()) {
                EmptyNoteCard(
                    title = "暂无已出成绩记录",
                    subtitle = "点击右上角「同步」从北邮移动教务拉取历年成绩单",
                    actionLabel = "立即同步",
                    onAction = { vm.fetchScoresAndExams() }
                )
            } else {
                // Summary card
                val totalCredits = remember(filteredScores) {
                    filteredScores.mapNotNull { it.credit }.sum()
                }
                val weightedAvg = remember(filteredScores, selectedSemester, state.scoreReport) {
                    if (selectedSemester.isBlank() && query.isEmpty() && state.scoreReport?.averageScore != null) {
                        state.scoreReport.averageScore
                    } else {
                        var sum = 0.0
                        var wSum = 0.0
                        filteredScores.forEach { c ->
                            val s = c.scoreText.toDoubleOrNull()
                            val cr = c.credit
                            if (s != null && cr != null && cr > 0) {
                                sum += s * cr
                                wSum += cr
                            }
                        }
                        if (wSum > 0) sum / wSum else null
                    }
                }

                HairlineCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        ScoreMetric(
                            label = if (selectedSemester.isBlank()) "总平均分" else "加权均分",
                            value = weightedAvg?.let { "%.2f".format(it) } ?: "--",
                            highlight = true
                        )
                        ScoreMetric(
                            label = "总学分",
                            value = "%.1f".format(totalCredits)
                        )
                        ScoreMetric(
                            label = "课程数",
                            value = filteredScores.size.toString()
                        )
                    }
                }

                // Semester filter chips
                if (semesters.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            label = "全部学期",
                            selected = selectedSemester.isBlank(),
                            onClick = { selectedSemester = "" }
                        )
                        semesters.forEach { sem ->
                            FilterChip(
                                label = sem,
                                selected = selectedSemester == sem,
                                onClick = { selectedSemester = if (selectedSemester == sem) "" else sem }
                            )
                        }
                    }
                }

                MiuixSearchBar(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "搜索课程名称或课程号"
                )

                if (filteredScores.isEmpty()) {
                    EmptyNoteCard(title = "无匹配成绩", subtitle = "尝试切换学期或更改搜索关键字")
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        items(filteredScores, key = { it.scoreId }) { item ->
                            CourseScoreRow(item)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScoreMetric(label: String, value: String, highlight: Boolean = false) {
    val p = LocalCloudPalette.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = value,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = if (highlight) p.accent else p.ink,
            style = TabularStyle
        )
        Text(label, fontSize = 11.sp, color = p.ink3)
    }
}

@Composable
private fun CourseScoreRow(score: CourseScore) {
    val p = LocalCloudPalette.current
    val displayScore = score.scoreText.ifBlank { score.scoreFlag.ifBlank { "-" } }
    val numVal = score.scoreText.toDoubleOrNull()
    val scoreColor = when {
        numVal != null && numVal >= 90.0 -> p.ok
        numVal != null && numVal < 60.0 -> p.danger
        else -> p.accent
    }

    HairlineCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = score.courseName,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (score.attributes.isNotBlank()) {
                        val isRequired = score.attributes.contains("必")
                        Text(
                            text = score.attributes,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isRequired) p.accent else p.ink2,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (isRequired) p.accentSoft else p.surfaceMuted)
                                .padding(horizontal = 5.dp, vertical = 1.5.dp)
                        )
                    }
                    if (score.credit != null) {
                        Text("${score.credit} 学分", fontSize = 11.sp, color = p.ink2, style = TabularStyle)
                    }
                    if (score.semester.isNotBlank()) {
                        Text(score.semester, fontSize = 11.sp, color = p.ink3, style = TabularStyle)
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = displayScore,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = scoreColor,
                    style = TabularStyle
                )
                if (score.scoreFlag.isNotBlank() && score.scoreText.isNotBlank()) {
                    Text(score.scoreFlag, fontSize = 10.sp, color = p.ink3)
                }
            }
        }
    }
}

@Composable
private fun ExamItemCard(exam: ExamItem) {
    val p = LocalCloudPalette.current
    val countdown = remember(exam.examTime) { computeExamCountdown(exam.examTime) }

    HairlineCard {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = exam.courseName,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.ink,
                    modifier = Modifier.weight(1f)
                )
                if (countdown != null) {
                    val (label, urgent) = countdown
                    val ended = label == "已结束"
                    Text(
                        text = label,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            ended -> p.ink3
                            urgent -> p.danger
                            else -> p.accent
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                when {
                                    ended -> p.surfaceMuted
                                    urgent -> p.dangerSoft
                                    else -> p.accentSoft
                                }
                            )
                            .padding(horizontal = 7.dp, vertical = 2.5.dp)
                    )
                }
            }
            if (exam.examTime.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(AppIcons.Clock, contentDescription = null, tint = p.ink3, modifier = Modifier.size(13.dp))
                    Text(exam.examTime, fontSize = 12.5.sp, color = p.ink2, style = TabularStyle)
                }
            }
            if (exam.location.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(AppIcons.Pin, contentDescription = null, tint = p.ink3, modifier = Modifier.size(13.dp))
                    val seatSuffix = if (exam.seatNo.isNotBlank()) "（座位 ${exam.seatNo}）" else ""
                    Text("${exam.location}$seatSuffix", fontSize = 12.5.sp, color = p.ink2, style = TabularStyle)
                }
            }
            if (exam.classCohort.isNotBlank() || exam.examType.isNotBlank()) {
                val extra = listOfNotNull(
                    exam.examType.ifBlank { null },
                    exam.classCohort.ifBlank { null }?.let { "班级 $it" }
                ).joinToString("  ")
                Text(extra, fontSize = 11.sp, color = p.ink3)
            }
        }
    }
}

private fun formatSyncTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return ""
    return try {
        Instant.ofEpochMilli(timestampMs)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
    } catch (_: Throwable) {
        ""
    }
}

private fun computeExamCountdown(examTime: String): Pair<String, Boolean>? {
    val dateStr = Regex("""\d{4}-\d{2}-\d{2}""").find(examTime)?.value ?: return null
    return try {
        val examDate = LocalDate.parse(dateStr)
        val days = ChronoUnit.DAYS.between(LocalDate.now(), examDate)
        when {
            days < 0 -> "已结束" to false
            days == 0L -> "今天" to true
            days <= 3L -> "${days}天后" to true
            else -> "${days}天后" to false
        }
    } catch (_: Throwable) {
        null
    }
}
