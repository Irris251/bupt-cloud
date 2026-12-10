package cn.edu.bupt.cloud.ui.screens

import android.Manifest
import android.graphics.BitmapFactory
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import cn.edu.bupt.cloud.core.ReminderScheduler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.edu.bupt.cloud.ui.AppUiState
import cn.edu.bupt.cloud.ui.MainViewModel
import cn.edu.bupt.cloud.ui.components.AppIcons
import cn.edu.bupt.cloud.ui.components.FilterChip
import cn.edu.bupt.cloud.ui.components.HairlineCard
import cn.edu.bupt.cloud.ui.components.Haptics
import cn.edu.bupt.cloud.ui.components.MiuixSwitch
import cn.edu.bupt.cloud.ui.theme.LocalCloudPalette
import java.time.LocalDate

@Composable
fun SettingsDialog(
    state: AppUiState,
    vm: MainViewModel,
    onClose: () -> Unit
) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current

    var jwglUser by remember(state.jwglCreds.username) { mutableStateOf(state.jwglCreds.username) }
    var jwglPwd by remember(state.jwglCreds.password) { mutableStateOf(state.jwglCreds.password) }
    var casUser by remember(state.ucloudSession.username) { mutableStateOf(state.ucloudSession.username) }
    var casPwd by remember(state.ucloudSession.password) { mutableStateOf(state.ucloudSession.password) }
    var confirmClear by remember { mutableStateOf(false) }
    var notifGranted by remember { mutableStateOf(ReminderScheduler.hasNotificationPermission(context)) }
    var exactGranted by remember { mutableStateOf(ReminderScheduler.canScheduleExactAlarms(context)) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        notifGranted = ReminderScheduler.hasNotificationPermission(context)
        if (!notifGranted) ReminderScheduler.openNotificationSettings(context)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notifGranted = ReminderScheduler.hasNotificationPermission(context)
        exactGranted = ReminderScheduler.canScheduleExactAlarms(context)
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) vm.exportBackupToUri(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importBackupFromUri(uri)
    }

    BackHandler { onClose() }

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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(p.bg)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("账号与本地设置", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = p.ink)
                Icon(
                    AppIcons.Close,
                    contentDescription = "关闭",
                    tint = p.ink,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onClose
                        )
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. JWGL Mobile Credentials
                HairlineCard {
                    Text("教务系统（用于查看课表与空教室）", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                    Text("使用教务管理密码（jwglweixin.bupt.edu.cn），非统一认证密码", fontSize = 11.5.sp, color = p.ink3)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = jwglUser,
                        onValueChange = { jwglUser = it },
                        label = { Text("学号") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = jwglPwd,
                        onValueChange = { jwglPwd = it },
                        label = { Text("教务密码") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { vm.loginAndSyncJwgl(jwglUser, jwglPwd) },
                        enabled = !state.syncingJwgl && jwglUser.isNotBlank() && jwglPwd.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (state.syncingJwgl) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = p.surface)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(if (state.timetable.courses.isNotEmpty()) "重新登录并同步课表" else "登录教务并拉取课表")
                    }
                }

                // 2. CAS / UCloud Credentials
                HairlineCard {
                    Text("统一身份认证（用于云邮作业与课堂签到）", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                    Text("连接 auth.bupt.edu.cn，支持作业查看提交与扫码签到", fontSize = 11.5.sp, color = p.ink3)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = casUser,
                        onValueChange = { casUser = it },
                        label = { Text("学号") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = casPwd,
                        onValueChange = { casPwd = it },
                        label = { Text("统一认证密码") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { vm.beginUcloudLogin(casUser, casPwd) },
                        enabled = !state.syncingUcloud && casUser.isNotBlank() && casPwd.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (state.syncingUcloud) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = p.surface)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(if (state.ucloudSession.accessToken.isNotBlank()) "重新登录并同步云邮" else "登录统一认证并同步云邮")
                    }
                }

                // 3. Global Haptic Feedback Switch
                HairlineCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                val next = !state.hapticsEnabled
                                vm.setHapticsEnabled(next)
                                if (next) Haptics.light(context, view)
                            },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text("全局震动反馈", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                            Text("控制底栏切换、课表滑动及操作提示的触感反馈", fontSize = 11.5.sp, color = p.ink3)
                        }
                        Spacer(Modifier.width(12.dp))
                        MiuixSwitch(checked = state.hapticsEnabled)
                    }
                }

                // 3.5 Local Notification & Exact Alarm Permissions
                HairlineCard {
                    Text("本地通知与准点提醒", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "基于系统闹钟离线触发，支持开机自动重排与重复待办续排",
                        fontSize = 11.5.sp,
                        color = p.ink3
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            label = if (notifGranted) "通知权限已开启" else "开启通知权限",
                            selected = !notifGranted,
                            onClick = {
                                if (!notifGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    ReminderScheduler.openNotificationSettings(context)
                                }
                            }
                        )
                        FilterChip(
                            label = if (exactGranted) "精确闹钟已开启" else "开启精确闹钟",
                            selected = !exactGranted,
                            onClick = { ReminderScheduler.openExactAlarmSettings(context) }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            Haptics.light(context, view)
                            val ok = ReminderScheduler.sendTestNotification(context)
                            if (ok) {
                                vm.toast("已发送测试通知")
                            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                ReminderScheduler.openNotificationSettings(context)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("发送测试通知", fontSize = 12.sp)
                    }
                }

                // 4. Local Backup & Privacy
                HairlineCard {
                    Text("本地数据与隐私", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "所有课表、待办、日程、签到记录及加密凭据均仅保存在本机（Android Keystore + 本地 SQLite），绝不上传至任何第三方云端。",
                        fontSize = 12.sp,
                        color = p.ink2,
                        lineHeight = 18.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { exportLauncher.launch("bupt-cloud-backup-${LocalDate.now()}.json") },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("导出备份", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("导入备份", fontSize = 12.sp)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { confirmClear = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("清除所有本地数据与账号", fontSize = 12.sp, color = p.danger)
                    }
                }
            }
        }
    }

    // Inline CAS Captcha prompt when auth.bupt.edu.cn requires captcha
    val capBytes = state.pendingCasCaptchaBytes
    if (state.pendingCas != null && capBytes != null) {
        var capCode by remember { mutableStateOf("") }
        val bmp = remember(capBytes) { BitmapFactory.decodeByteArray(capBytes, 0, capBytes.size) }
        AlertDialog(
            onDismissRequest = vm::dismissCaptcha,
            containerColor = p.surface,
            title = { Text("输入统一认证验证码", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = p.ink) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (state.casCaptchaError.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(p.dangerSoft, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = state.casCaptchaError,
                                fontSize = 12.sp,
                                color = p.danger
                            )
                        }
                    }
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "验证码",
                            modifier = Modifier.fillMaxWidth().height(64.dp)
                        )
                    }
                    OutlinedTextField(
                        value = capCode,
                        onValueChange = { capCode = it },
                        label = { Text("图形验证码") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(enabled = capCode.isNotBlank(), onClick = { vm.completeUcloudCaptcha(capCode) }) {
                    Text("确认登录")
                }
            },
            dismissButton = {
                TextButton(onClick = vm::dismissCaptcha) { Text("取消") }
            }
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = p.surface,
            title = { Text("清除全部本地数据", fontWeight = FontWeight.SemiBold, color = p.ink) },
            text = { Text("将删除本地保存的所有密码、令牌、课表、待办和日程数据，确定继续？", fontSize = 13.sp, color = p.ink2) },
            confirmButton = {
                Button(onClick = {
                    confirmClear = false
                    vm.clearAllLocalData()
                }) {
                    Text("确认清除")
                }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消") } }
        )
    }
}
