package cn.edu.bupt.cloud.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import cn.edu.bupt.cloud.domain.PendingUploadFile
import cn.edu.bupt.cloud.domain.UcloudTodo
import cn.edu.bupt.cloud.network.UcloudClient
import cn.edu.bupt.cloud.ui.AppUiState
import cn.edu.bupt.cloud.ui.MainViewModel
import cn.edu.bupt.cloud.ui.components.AppIcons
import cn.edu.bupt.cloud.ui.components.EmptyNoteCard
import cn.edu.bupt.cloud.ui.components.ExpandableLocalAttachmentItem
import cn.edu.bupt.cloud.ui.components.ExpandableRemoteAttachmentItem
import cn.edu.bupt.cloud.ui.components.FilterChip
import cn.edu.bupt.cloud.ui.components.HairlineCard
import cn.edu.bupt.cloud.ui.components.Haptics
import cn.edu.bupt.cloud.ui.components.MiuixSearchBar
import cn.edu.bupt.cloud.ui.components.SegmentedTabs
import cn.edu.bupt.cloud.ui.theme.LocalCloudPalette
import cn.edu.bupt.cloud.ui.theme.deadlineGradientColors
import java.time.LocalDate
import cn.edu.bupt.cloud.ui.theme.TabularStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UcloudScreen(state: AppUiState, vm: MainViewModel) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    var subTab by remember { mutableIntStateOf(0) } // 0 = 未完成待办, 1 = 已提交待办
    var searchQuery by remember { mutableStateOf("") }
    var selectedCourse by remember { mutableStateOf("") }

    val query = searchQuery.trim()
    val activeSource = if (subTab == 0) state.ucloudTodos else state.ucloudSubmittedTodos

    val courseChips = remember(state.ucloudCourses, activeSource) {
        val counts = LinkedHashMap<String, Int>()
        activeSource.forEach { t ->
            val name = t.siteName.trim()
            if (name.isNotEmpty()) counts[name] = (counts[name] ?: 0) + 1
        }
        val allNames = LinkedHashSet<String>().apply {
            counts.entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .forEach { add(it.key) }
            state.ucloudCourses.forEach { c ->
                val n = c.siteName.trim()
                if (n.isNotEmpty()) add(n)
            }
        }
        allNames.map { it to (counts[it] ?: 0) }
    }

    val filteredUndone = remember(state.ucloudTodos, query, selectedCourse) {
        state.ucloudTodos.filter { item ->
            val matchCourse = selectedCourse.isEmpty() || item.siteName.trim() == selectedCourse
            val matchQuery = query.isEmpty() ||
                item.title.contains(query, ignoreCase = true) ||
                item.siteName.contains(query, ignoreCase = true)
            matchCourse && matchQuery
        }
    }
    val filteredSubmitted = remember(state.ucloudSubmittedTodos, query, selectedCourse) {
        state.ucloudSubmittedTodos.filter { item ->
            val matchCourse = selectedCourse.isEmpty() || item.siteName.trim() == selectedCourse
            val matchQuery = query.isEmpty() ||
                item.title.contains(query, ignoreCase = true) ||
                item.siteName.contains(query, ignoreCase = true)
            matchCourse && matchQuery
        }
    }

    val isRefreshing = if (subTab == 0) {
        state.syncingUcloud
    } else {
        state.syncingUcloud || state.loadingSubmittedTodos
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("云邮教学空间", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = p.ink)

        MiuixSearchBar(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = "搜索作业标题或课程名"
        )

        SegmentedTabs(
            options = listOf("未完成待办 (${filteredUndone.size})", "已提交待办 (${filteredSubmitted.size})"),
            selectedIndex = subTab,
            onSelect = { subTab = it }
        )

        if (state.ucloudSession.accessToken.isBlank() && state.ucloudSession.username.isBlank() &&
            state.ucloudTodos.isEmpty() && state.ucloudSubmittedTodos.isEmpty()
        ) {
            EmptyNoteCard(
                title = "尚未登录云邮平台",
                subtitle = "请使用统一身份认证账号密码登录后查看并提交作业",
                actionLabel = "去登录",
                onAction = { vm.setShowSettings(true) }
            )
            return
        }

        // Course filter row (applies to both 未完成待办 & 已提交待办)
        if (courseChips.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    label = "全部课程",
                    selected = selectedCourse.isEmpty(),
                    onClick = { selectedCourse = "" }
                )
                courseChips.forEach { (courseName, count) ->
                    val label = if (count > 0) "$courseName ($count)" else courseName
                    FilterChip(
                        label = label,
                        selected = selectedCourse == courseName,
                        onClick = {
                            selectedCourse = if (selectedCourse == courseName) "" else courseName
                        }
                    )
                }
            }
        }

        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                Haptics.light(context, view)
                vm.syncUcloudTodos(silent = false)
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (subTab == 0) {
                if (filteredUndone.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                        EmptyNoteCard(
                            title = when {
                                selectedCourse.isNotEmpty() -> "「$selectedCourse」暂无未完成待办"
                                query.isNotEmpty() -> "未找到匹配的未完成待办"
                                else -> "暂无未完成待办"
                            },
                            subtitle = if (query.isNotEmpty() || selectedCourse.isNotEmpty()) {
                                "可切换课程筛选或下拉刷新同步最新作业"
                            } else {
                                "所有已发布的云邮作业或问卷均已处理，下拉可刷新"
                            }
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 12.dp)
                    ) {
                        items(filteredUndone, key = { it.activityId }) { todo ->
                            UcloudTodoCard(todo = todo, onClick = { vm.openAssignmentDetail(todo.activityId) })
                        }
                    }
                }
            } else {
                if (state.loadingSubmittedTodos && state.ucloudSubmittedTodos.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(36.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.2.dp, color = p.accent)
                        Text("正在同步已提交记录与批改分数...", fontSize = 12.5.sp, color = p.ink3)
                    }
                } else if (filteredSubmitted.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                        EmptyNoteCard(
                            title = when {
                                selectedCourse.isNotEmpty() -> "「$selectedCourse」暂无已提交待办"
                                query.isNotEmpty() -> "未找到匹配的已提交待办"
                                else -> "暂无已提交待办"
                            },
                            subtitle = if (query.isNotEmpty() || selectedCourse.isNotEmpty()) {
                                "可切换课程筛选或下拉刷新同步记录"
                            } else {
                                "已提交的课程作业将会汇总显示在这里，下拉可刷新"
                            }
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 12.dp)
                    ) {
                        items(filteredSubmitted, key = { it.activityId }) { hw ->
                            UcloudTodoCard(todo = hw, onClick = { vm.openAssignmentDetail(hw.activityId) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UcloudTodoCard(todo: UcloudTodo, onClick: () -> Unit) {
    val p = LocalCloudPalette.current
    val courseLabel = todo.siteName.ifBlank {
        when (todo.type) {
            2 -> "问卷调查"
            4 -> "在线测验"
            else -> "课程作业"
        }
    }
    if (!todo.isSubmitted) {
        HairlineCard(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            onClick = onClick
        ) {
            val hasEndTime = todo.endTime.isNotBlank()
            val endPad = if (hasEndTime) 96.dp else 0.dp
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 64.dp)
            ) {
                Text(
                    text = courseLabel,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = p.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(end = endPad)
                )
                Text(
                    text = todo.title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(top = 12.dp, bottom = 4.dp, end = endPad)
                )
                if (hasEndTime) {
                    val countdown = remember(todo.endTime) {
                        UcloudClient.evaluateDeadlineCountdown(todo.endTime)
                    }
                    val currentYearPrefix = remember { "${LocalDate.now().year}-" }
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
                        text = todo.endTime.take(16).removePrefix(currentYearPrefix),
                        fontSize = 10.5.sp,
                        color = p.ink3,
                        style = TabularStyle,
                        modifier = Modifier.align(Alignment.BottomEnd)
                    )
                }
            }
        }
    } else {
        HairlineCard(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp),
            onClick = onClick
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = courseLabel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = p.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(todo.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = p.ink)
                    if (todo.endTime.isNotBlank()) {
                        Text(
                            text = "截止：${todo.endTime}",
                            fontSize = 11.sp,
                            color = p.ink3,
                            style = TabularStyle
                        )
                    }
                    if (todo.submitTime.isNotBlank()) {
                        Text(
                            text = "提交：${todo.submitTime}",
                            fontSize = 11.sp,
                            color = p.ink2,
                            style = TabularStyle
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(
                    modifier = Modifier.fillMaxHeight(),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "已提交",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.ok,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(p.okSoft)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                    val isGraded = todo.status == 1 && todo.score.isNotBlank()
                    if (isGraded) {
                        val numScore = todo.score.toDoubleOrNull()
                        val scoreLabel = if (numScore != null) "${todo.score} 分" else todo.score
                        val scoreColor = when {
                            numScore != null && numScore <= 0.0 -> p.danger
                            numScore != null && numScore >= 90.0 -> p.ok
                            else -> p.accent
                        }
                        Text(
                            text = scoreLabel,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = scoreColor,
                            style = TabularStyle
                        )
                    } else {
                        Text(
                            text = "未批改",
                            fontSize = 11.sp,
                            color = p.ink3
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AssignmentDetailDialog(
    state: AppUiState,
    vm: MainViewModel,
    onDismiss: () -> Unit
) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    val detail = state.activeDetail
    var answerText by remember(detail?.assignmentId) { mutableStateOf(detail?.submittedContent.orEmpty()) }
    val pendingFiles = remember(detail?.assignmentId) { mutableStateListOf<PendingUploadFile>() }
    var showConfirm by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        uris.forEach { uri ->
            vm.resolvePickedFile(uri)?.let { pendingFiles += it }
        }
    }

    BackHandler(enabled = !state.submittingWork) { onDismiss() }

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
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(p.bg)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("作业详情与提交", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = p.ink)
                Icon(
                    AppIcons.Close,
                    contentDescription = "关闭",
                    tint = p.ink,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable(
                            enabled = !state.submittingWork,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismiss
                        )
                )
            }

            if (state.loadingDetail || detail == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = p.accent)
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(detail.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                    if (detail.endTime.isNotBlank()) {
                        Text(
                            "起止时间：${detail.beginTime.ifBlank { "-" }} 至 ${detail.endTime}",
                            fontSize = 12.sp,
                            color = p.ink2,
                            style = TabularStyle
                        )
                    }

                    HairlineCard {
                        Text("题目要求", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.ink2)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            detail.contentText.ifBlank { "（无文字说明，请查看附件）" },
                            fontSize = 13.5.sp,
                            color = p.ink,
                            lineHeight = 20.sp
                        )
                        if (detail.attachments.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            detail.attachments.forEach { att ->
                                ExpandableRemoteAttachmentItem(
                                    attachment = att,
                                    session = state.ucloudSession,
                                    onSessionUpdated = vm::updateUcloudSession,
                                    accentSoftBg = true
                                )
                            }
                        }
                    }

                    if (detail.isSubmitted) {
                        HairlineCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("已提交记录", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.ok)
                                if (detail.score.isNotBlank()) {
                                    Text("得分：${detail.score}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.accent, style = TabularStyle)
                                }
                            }
                            if (detail.submitTime.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text("提交时间：${detail.submitTime}", fontSize = 11.5.sp, color = p.ink3, style = TabularStyle)
                            }
                            if (detail.teacherComment.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text("教师评语：${detail.teacherComment}", fontSize = 12.sp, color = p.ink2)
                            }
                            if (detail.submittedAttachments.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                Text("已上传作业文件（点击展开查看原文）", fontSize = 11.5.sp, color = p.ink3)
                                detail.submittedAttachments.forEach { att ->
                                    ExpandableRemoteAttachmentItem(
                                        attachment = att,
                                        session = state.ucloudSession,
                                        onSessionUpdated = vm::updateUcloudSession,
                                        accentSoftBg = false
                                    )
                                }
                            }
                        }
                    }

                    // Submission editor
                    HairlineCard {
                        Text("提交作答", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = answerText,
                            onValueChange = { answerText = it },
                            label = { Text("文字作答内容（可选）") },
                            minLines = 4,
                            maxLines = 8,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))

                        if (pendingFiles.isNotEmpty()) {
                            Text("待上传附件（可展开核对原文件）", fontSize = 11.5.sp, color = p.ink3)
                            pendingFiles.forEachIndexed { idx, f ->
                                ExpandableLocalAttachmentItem(
                                    file = f,
                                    sizeLabel = formatBytes(f.sizeBytes),
                                    onRemove = { pendingFiles.removeAt(idx) }
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { picker.launch(arrayOf("*/*")) },
                                enabled = !state.submittingWork,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(AppIcons.Upload, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("添加附件")
                            }
                            Button(
                                onClick = { showConfirm = true },
                                enabled = !state.submittingWork && (answerText.isNotBlank() || pendingFiles.isNotEmpty()),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (detail.isSubmitted) "重新提交" else "提交作业")
                            }
                        }
                        if (state.submittingWork && state.uploadProgressText.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = p.accent)
                                Text(state.uploadProgressText, fontSize = 12.sp, color = p.accent)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showConfirm && detail != null) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            containerColor = p.surface,
            title = { Text("确认提交作业", fontWeight = FontWeight.SemiBold, color = p.ink) },
            text = {
                Text(
                    "即将向云邮平台提交「${detail.title}」，携带 ${pendingFiles.size} 个新附件。确认继续？",
                    fontSize = 13.sp,
                    color = p.ink2
                )
            },
            confirmButton = {
                Button(onClick = {
                    Haptics.confirm(context, view)
                    showConfirm = false
                    vm.submitUcloudHomework(
                        assignmentId = detail.assignmentId,
                        contentText = answerText,
                        files = pendingFiles.toList(),
                        existingAttachmentIds = detail.submittedAttachments.map { it.resourceId }
                    )
                    pendingFiles.clear()
                }) {
                    Text("确认提交")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) { Text("取消") }
            }
        )
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "未知大小"
    val kb = bytes / 1024.0
    return if (kb < 1024) "${kb.toInt()} KB" else "${"%.1f".format(kb / 1024.0)} MB"
}
