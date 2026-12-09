package cn.edu.bupt.cloud.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import cn.edu.bupt.cloud.ui.AppUiState
import cn.edu.bupt.cloud.ui.MainViewModel
import cn.edu.bupt.cloud.ui.components.AppIcons
import cn.edu.bupt.cloud.ui.components.EmbeddedAuthWebView
import cn.edu.bupt.cloud.ui.components.Haptics
import cn.edu.bupt.cloud.ui.components.rememberWebViewController
import cn.edu.bupt.cloud.ui.theme.LocalCloudPalette

private const val UCLOUD_WEB_URL = "https://ucloud.bupt.edu.cn/"

@Composable
fun UcloudWebScreen(
    state: AppUiState,
    vm: MainViewModel,
    onBack: () -> Unit
) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    val controller = rememberWebViewController()

    var pageTitle by remember { mutableStateOf("云邮教学空间") }
    var currentUrl by remember { mutableStateOf(UCLOUD_WEB_URL) }
    var progress by remember { mutableIntStateOf(0) }
    var banner by remember { mutableStateOf<String?>(null) }

    val hasCasCreds = state.ucloudSession.username.isNotBlank() && state.ucloudSession.password.isNotBlank()
    val onCasLoginPage = currentUrl.contains("auth.bupt.edu.cn/authserver/login", ignoreCase = true)

    BackHandler {
        if (!controller.goBack()) onBack()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(p.bg)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.surface)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        Haptics.light(context, view)
                        if (!controller.goBack()) onBack()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(AppIcons.ChevronLeft, contentDescription = "返回", tint = p.ink, modifier = Modifier.size(18.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = pageTitle.ifBlank { "云邮教学空间" },
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "ucloud.bupt.edu.cn",
                    fontSize = 10.5.sp,
                    color = p.ink3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (hasCasCreds && onCasLoginPage) {
                Text(
                    text = "自动登录",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(p.accentSoft)
                        .clickable {
                            Haptics.medium(context, view)
                            controller.triggerCasAutoFill()
                        }
                        .padding(horizontal = 9.dp, vertical = 6.dp)
                )
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.surface)
                    .clickable {
                        Haptics.light(context, view)
                        controller.reload()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(AppIcons.Refresh, contentDescription = "刷新", tint = p.accent, modifier = Modifier.size(16.dp))
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.surface)
                    .clickable {
                        Haptics.light(context, view)
                        val target = controller.currentUrl().ifBlank { UCLOUD_WEB_URL }
                        try {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(target)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (_: Throwable) {
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(AppIcons.ExternalLink, contentDescription = "浏览器打开", tint = p.ink2, modifier = Modifier.size(16.dp))
            }
        }

        if (progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = p.accent,
                trackColor = p.border
            )
        }

        if (!hasCasCreds && onCasLoginPage) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(p.warnSoft)
                    .clickable { vm.setShowSettings(true) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("尚未写入统一认证账号，点击去设置后可自动登录", fontSize = 11.5.sp, color = p.warn)
                Text("去设置", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = p.warn)
            }
        } else if (!banner.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(p.accentSoft)
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(banner.orEmpty(), fontSize = 11.5.sp, color = p.accent)
            }
        }

        EmbeddedAuthWebView(
            url = UCLOUD_WEB_URL,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            controller = controller,
            casUsername = state.ucloudSession.username,
            casPassword = state.ucloudSession.password,
            enableAutoCasLogin = hasCasCreds,
            onTitleChanged = { pageTitle = it },
            onUrlChanged = { currentUrl = it },
            onProgressChanged = { progress = it },
            onStatusBanner = { banner = it }
        )
    }
}
