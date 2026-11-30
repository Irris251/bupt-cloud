package cn.edu.bupt.cloud.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.edu.bupt.cloud.domain.PendingUploadFile
import cn.edu.bupt.cloud.domain.UcloudTodo
import cn.edu.bupt.cloud.ui.AppUiState
import cn.edu.bupt.cloud.ui.MainViewModel
import cn.edu.bupt.cloud.ui.components.AppIcons
import cn.edu.bupt.cloud.ui.components.EmptyNoteCard
import cn.edu.bupt.cloud.ui.components.HairlineCard
import cn.edu.bupt.cloud.ui.components.Haptics
import cn.edu.bupt.cloud.ui.components.SegmentedTabs
import cn.edu.bupt.cloud.ui.theme.LocalCloudPalette
import cn.edu.bupt.cloud.ui.theme.TabularStyle

@Composable
fun UcloudScreen(state: AppUiState, vm: MainViewModel) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    var subTab by remember { mutableIntStateOf(0) } // 0 = 未完成待办, 1 = 已提交待办
    var searchQuery by remember { mutableStateOf("") }

    val query = searchQuery.trim()
    val filteredUndone = remember(state.ucloudTodos, query) {
        if (query.isEmpty()) state.ucloudTodos
        else state.ucloudTodos.filter {
            it.title.contains(query, ignoreCase = true) || it.siteName.contains(query, ignoreCase = true)
        }
    }
    val filteredSubmitted = remember(state.ucloudSubmittedTodos, query) {
        if (query.isEmpty()) state.ucloudSubmittedTodos
        else state.ucloudSubmittedTodos.filter {
            it.title.contains(query, ignoreCase = true) || it.siteName.contains(query, ignoreCase = true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("云邮教学空间", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = p.ink)
                Text(
                    text = if (state.ucloudSession.accessToken.isNotBlank()) "已连接统一认证" else "未登录统一认证",
                    fontSize = 12.sp,
                    color = p.ink2
                )
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(11.dp))
                    .background(p.surface)
                    .clickable(
                        enabled = !state.syncingUcloud,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        Haptics.light(context, view)
                        vm.syncUcloudTodos()
                    }
                    .padding(horizontal = 11.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (state.syncingUcloud) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 1.8.dp, color = p.accent)
                } else {
                    Icon(AppIcons.Refresh, contentDescription = "同步", tint = p.accent, modifier = Modifier.size(15.dp))
                }
                Text("刷新", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = p.ink)
            }
        }

        // MIUIX top search bar
        val searchInteraction = remember { MutableInteractionSource() }
        val searchFocused by searchInteraction.collectIsFocusedAsState()
        val searchShape = RoundedCornerShape(14.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(searchShape)
                .background(p.surface)
                .then(
                    if (searchFocused) Modifier.border(1.2.dp, p.accent, searchShape) else Modifier
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(AppIcons.Search, contentDescription = "搜索", tint = p.ink3, modifier = Modifier.size(16.dp))
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (searchQuery.isEmpty()) {
                    Text("搜索作业标题或课程名", fontSize = 13.5.sp, color = p.ink3)
                }
                BasicTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    interactionSource = searchInteraction,
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 13.5.sp, color = p.ink),
                    cursorBrush = SolidColor(p.accent),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (searchQuery.isNotEmpty()) {
                Icon(
                    AppIcons.Close,
                    contentDescription = "清除搜索",
                    tint = p.ink3,
                    modifier = Modifier
                        .size(16.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            Haptics.light(context, view)
                            searchQuery = ""
                        }
                )
            }
        }

        SegmentedTabs(
            options = listOf("未完成待办 (${filteredUndone.size})", "已提交待办 (${filteredSubmitted.size})"),
            selectedIndex = subTab,
            onSelect = { subTab = it }
        )

        if (state.ucloudSession.accessToken.isBlank() && state.ucloudTodos.isEmpty() && state.ucloudSubmittedTodos.isEmpty()) {
            EmptyNoteCard(
                title = "尚未登录云邮平台",
                subtitle = "请使用统一身份认证账号密码登录后查看并提交作业",
                actionLabel = "去登录",
                onAction = { vm.setShowSettings(true) }
            )
            return
        }

        if (subTab == 0) {
            if (filteredUndone.isEmpty()) {
                EmptyNoteCard(
                    title = if (query.isNotEmpty()) "未找到匹配的未完成待办" else "暂无未完成待办",
                    subtitle = if (query.isNotEmpty()) "可尝试更换搜索关键词" else "所有已发布的云邮作业或问卷均已处理"
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredUndone, key = { it.activityId }) { todo ->
                        UcloudTodoCard(todo = todo, onClick = { vm.openAssignmentDetail(todo.activityId) })
                    }
                }
            }
        } else {
            if (state.loadingSubmittedTodos && state.ucloudSubmittedTodos.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.2.dp, color = p.accent)
                    Text("正在同步已提交记录...", fontSize = 12.5.sp, color = p.ink3)
                }
            } else if (filteredSubmitted.isEmpty()) {
                EmptyNoteCard(
                    title = if (query.isNotEmpty()) "未找到匹配的已提交待办" else "暂无已提交待办",
                    subtitle = if (query.isNotEmpty()) "可尝试更换搜索关键词" else "已提交的课程作业将会汇总显示在这里"
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredSubmitted, key = { it.activityId }) { hw ->
                        UcloudTodoCard(todo = hw, onClick = { vm.openAssignmentDetail(hw.activityId) })
                    }
                }
            }
        }
    }
}

@Composable
private fun UcloudTodoCard(todo: UcloudTodo, onClick: () -> Unit) {
    val p = LocalCloudPalette.current
    HairlineCard(onClick = onClick) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = todo.siteName.ifBlank {
                        when (todo.type) {
                            2 -> "问卷调查"
                            4 -> "在线测验"
                            else -> "课程作业"
                        }
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = p.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                val badge = if (todo.isSubmitted) "已提交" else "未提交"
                val badgeBg = if (todo.isSubmitted) p.okSoft else p.warnSoft
                val badgeFg = if (todo.isSubmitted) p.ok else p.warn
                Text(
                    text = badge,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = badgeFg,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(badgeBg)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            Text(todo.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = p.ink)
            if (todo.endTime.isNotBlank()) {
                Text(
                    text = "截止：${todo.endTime}",
                    fontSize = 11.sp,
                    color = p.ink3,
                    style = TabularStyle
                )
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
                            Spacer(Modifier.height(8.dp))
                            detail.attachments.forEach { att ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(p.accentSoft)
                                        .clickable { vm.openAttachmentPreview(att.resourceId) }
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(att.name, fontSize = 12.sp, color = p.accent, modifier = Modifier.weight(1f))
                                    Text("预览", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = p.accent)
                                }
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
                            if (detail.teacherComment.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text("教师评语：${detail.teacherComment}", fontSize = 12.sp, color = p.ink2)
                            }
                            if (detail.submittedAttachments.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                detail.submittedAttachments.forEach { att ->
                                    Text("已交附件：${att.name}", fontSize = 12.sp, color = p.ink2)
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
                            pendingFiles.forEachIndexed { idx, f ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 4.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(p.surfaceMuted)
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "${f.fileName} (${formatBytes(f.sizeBytes)})",
                                        fontSize = 12.sp,
                                        color = p.ink,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Icon(
                                        AppIcons.Close,
                                        contentDescription = "移除",
                                        tint = p.ink3,
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clickable { pendingFiles.removeAt(idx) }
                                    )
                                }
                            }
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
