package cn.edu.bupt.cloud.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cn.edu.bupt.cloud.domain.PendingUploadFile
import cn.edu.bupt.cloud.domain.UcloudAttachment
import cn.edu.bupt.cloud.domain.UcloudSession
import cn.edu.bupt.cloud.network.UcloudClient
import cn.edu.bupt.cloud.ui.theme.LocalCloudPalette
import cn.edu.bupt.cloud.ui.theme.TabularStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.Charset
import java.security.MessageDigest

sealed class InlineFilePreview {
    data object Loading : InlineFilePreview()
    data class ImageContent(val bitmap: Bitmap, val externalUrl: String? = null) : InlineFilePreview()
    data class PdfContent(val pages: List<Bitmap>, val totalPages: Int, val externalUrl: String? = null) : InlineFilePreview()
    data class TextContent(val text: String, val truncated: Boolean, val externalUrl: String? = null) : InlineFilePreview()
    data class WebContent(val url: String) : InlineFilePreview()
    data class Error(val message: String, val fallbackUrl: String? = null) : InlineFilePreview()
}

private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
private val TEXT_EXTS = setOf(
    "txt", "md", "markdown", "py", "c", "cpp", "cc", "cxx", "h", "hpp", "java", "kt", "kts",
    "js", "jsx", "ts", "tsx", "json", "xml", "yaml", "yml", "csv", "tsv", "sql", "sh", "bash",
    "tex", "log", "css", "scss", "html", "htm", "ini", "toml", "conf", "gradle", "properties",
    "rs", "go", "rb", "php", "r", "m", "asm", "v", "sv"
)
private const val MAX_INLINE_TEXT_BYTES = 2 * 1024 * 1024
private const val MAX_INLINE_TEXT_CHARS = 40_000
private const val MAX_PDF_PAGES = 12
private const val MAX_PREVIEW_DISK_CACHE_BYTES = 30L * 1024L * 1024L

private fun previewCacheDir(context: Context): File =
    File(context.cacheDir, "preview_cache").apply { mkdirs() }

private fun previewCacheFile(context: Context, resourceId: String, ext: String): File {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(resourceId.toByteArray(Charsets.UTF_8))
        .take(12)
        .joinToString("") { "%02x".format(it) }
    val safeExt = ext.filter { it.isLetterOrDigit() }.ifEmpty { "bin" }
    return File(previewCacheDir(context), "res_${digest}.$safeExt")
}

private fun writeAndTrimPreviewCache(context: Context, target: File, bytes: ByteArray) {
    try {
        target.parentFile?.mkdirs()
        target.writeBytes(bytes)
        target.setLastModified(System.currentTimeMillis())
        val dir = previewCacheDir(context)
        val files = dir.listFiles()?.filter { it.isFile }?.sortedBy { it.lastModified() }.orEmpty()
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= MAX_PREVIEW_DISK_CACHE_BYTES) break
            if (f.absolutePath == target.absolutePath) continue
            val len = f.length()
            if (f.delete()) total -= len
        }
    } catch (_: Throwable) {
    }
}

private fun decodeCachedAttachment(file: File, ext: String): InlineFilePreview? {
    if (!file.isFile || file.length() <= 0L) return null
    return try {
        file.setLastModified(System.currentTimeMillis())
        when {
            ext in IMAGE_EXTS -> {
                val bytes = file.readBytes()
                decodeSampledBitmap(bytes)?.let { InlineFilePreview.ImageContent(it, externalUrl = null) }
            }
            ext == "pdf" -> {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    val (pages, total) = renderPdfDescriptor(pfd)
                    InlineFilePreview.PdfContent(pages, total, externalUrl = null)
                }
            }
            ext in TEXT_EXTS -> {
                val bytes = file.readBytes()
                val (text, truncated) = decodeSmartText(bytes)
                InlineFilePreview.TextContent(text, truncated, externalUrl = null)
            }
            else -> null
        }
    } catch (_: Throwable) {
        file.delete()
        null
    }
}

private fun resolveExt(fileName: String, explicitExt: String = ""): String {
    val cleanExplicit = explicitExt.trim().trimStart('.').lowercase()
    if (cleanExplicit.isNotEmpty()) return cleanExplicit
    val dot = fileName.lastIndexOf('.')
    return if (dot > 0 && dot < fileName.length - 1) fileName.substring(dot + 1).lowercase() else ""
}

private fun decodeSampledBitmap(bytes: ByteArray, maxDim: Int = 2048): Bitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
    var sample = 1
    while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) {
        sample *= 2
    }
    return BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample }
    )
}

private fun renderPdfDescriptor(pfd: ParcelFileDescriptor): Pair<List<Bitmap>, Int> {
    PdfRenderer(pfd).use { renderer ->
        val total = renderer.pageCount
        val count = minOf(total, MAX_PDF_PAGES)
        val bitmaps = ArrayList<Bitmap>(count)
        for (i in 0 until count) {
            renderer.openPage(i).use { page ->
                val targetW = 1080
                val scale = targetW.toFloat() / page.width.coerceAtLeast(1)
                val targetH = (page.height * scale).toInt().coerceIn(200, 2400)
                val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                Canvas(bmp).drawColor(AndroidColor.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmaps += bmp
            }
        }
        return bitmaps to total
    }
}

private fun decodeSmartText(bytes: ByteArray): Pair<String, Boolean> {
    val capped = if (bytes.size > MAX_INLINE_TEXT_BYTES) bytes.copyOf(MAX_INLINE_TEXT_BYTES) else bytes
    var text = String(capped, Charsets.UTF_8)
    if (text.contains('\uFFFD')) {
        try {
            val gbk = String(capped, Charset.forName("GB18030"))
            if (gbk.count { it == '\uFFFD' } < text.count { it == '\uFFFD' }) {
                text = gbk
            }
        } catch (_: Throwable) {
        }
    }
    val truncated = bytes.size > MAX_INLINE_TEXT_BYTES || text.length > MAX_INLINE_TEXT_CHARS
    val finalText = if (text.length > MAX_INLINE_TEXT_CHARS) text.take(MAX_INLINE_TEXT_CHARS) else text
    return finalText to truncated
}

private fun looksLikePdf(bytes: ByteArray): Boolean =
    bytes.size >= 5 &&
        bytes[0] == '%'.code.toByte() &&
        bytes[1] == 'P'.code.toByte() &&
        bytes[2] == 'D'.code.toByte() &&
        bytes[3] == 'F'.code.toByte() &&
        bytes[4] == '-'.code.toByte()

private fun looksLikeHtmlPage(contentType: String, bytes: ByteArray): Boolean {
    if (contentType.contains("text/html", ignoreCase = true)) return true
    val head = String(bytes.take(256).toByteArray(), Charsets.UTF_8).trimStart().lowercase()
    return head.startsWith("<!doctype html") || head.startsWith("<html")
}

suspend fun loadRemoteAttachmentPreview(
    context: Context,
    session: UcloudSession,
    attachment: UcloudAttachment,
    onSessionUpdated: (UcloudSession) -> Unit,
    forceReload: Boolean = false
): InlineFilePreview = withContext(Dispatchers.IO) {
    var previewUrl: String? = null
    try {
        val ext = resolveExt(attachment.name, attachment.ext)
        val cacheable = attachment.resourceId.isNotBlank() && (ext in IMAGE_EXTS || ext == "pdf" || ext in TEXT_EXTS)
        val cacheFile = if (cacheable) previewCacheFile(context, attachment.resourceId, ext) else null

        // 优先命中本地 30MB 磁盘 LRU 缓存（同一 resourceId 对应不可变原文件，二次展开免网络秒开）
        if (!forceReload && cacheFile != null) {
            decodeCachedAttachment(cacheFile, ext)?.let { return@withContext it }
        }

        val (s1, url) = UcloudClient.fetchPreviewUrl(session, attachment.resourceId)
        previewUrl = url
        if (s1 != session) onSessionUpdated(s1)

        when {
            ext in IMAGE_EXTS -> {
                val (s2, resp) = UcloudClient.downloadPreviewBytes(s1, url)
                if (s2 != s1) onSessionUpdated(s2)
                if (resp.code in 200..299 && resp.bytes.isNotEmpty() && !looksLikeHtmlPage(resp.contentType, resp.bytes)) {
                    decodeSampledBitmap(resp.bytes)?.let { bmp ->
                        if (cacheFile != null) writeAndTrimPreviewCache(context, cacheFile, resp.bytes)
                        return@withContext InlineFilePreview.ImageContent(bmp, url)
                    }
                }
                InlineFilePreview.WebContent(url)
            }
            ext == "pdf" -> {
                val (s2, resp) = UcloudClient.downloadPreviewBytes(s1, url)
                if (s2 != s1) onSessionUpdated(s2)
                if (resp.code in 200..299 && looksLikePdf(resp.bytes)) {
                    val targetFile = cacheFile ?: File(previewCacheDir(context), "pdf_${attachment.resourceId.hashCode()}.pdf")
                    writeAndTrimPreviewCache(context, targetFile, resp.bytes)
                    ParcelFileDescriptor.open(targetFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        val (pages, total) = renderPdfDescriptor(pfd)
                        return@withContext InlineFilePreview.PdfContent(pages, total, url)
                    }
                }
                InlineFilePreview.WebContent(url)
            }
            ext in TEXT_EXTS -> {
                val (s2, resp) = UcloudClient.downloadPreviewBytes(s1, url)
                if (s2 != s1) onSessionUpdated(s2)
                val allowHtml = ext in setOf("html", "htm")
                if (resp.code in 200..299 && resp.bytes.isNotEmpty() &&
                    (allowHtml || !looksLikeHtmlPage(resp.contentType, resp.bytes))
                ) {
                    if (cacheFile != null) writeAndTrimPreviewCache(context, cacheFile, resp.bytes)
                    val (text, truncated) = decodeSmartText(resp.bytes)
                    return@withContext InlineFilePreview.TextContent(text, truncated, url)
                }
                InlineFilePreview.WebContent(url)
            }
            else -> InlineFilePreview.WebContent(url)
        }
    } catch (e: Throwable) {
        InlineFilePreview.Error(e.message ?: "无法加载文件内容", previewUrl)
    }
}

suspend fun loadLocalFilePreview(
    context: Context,
    file: PendingUploadFile
): InlineFilePreview = withContext(Dispatchers.IO) {
    try {
        val uri = Uri.parse(file.uriString)
        val ext = resolveExt(file.fileName)
        val mime = file.mimeType.lowercase()
        when {
            ext in IMAGE_EXTS || mime.startsWith("image/") -> {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@withContext InlineFilePreview.Error("无法读取本地图片")
                val bmp = decodeSampledBitmap(bytes)
                    ?: return@withContext InlineFilePreview.Error("图片解码失败")
                InlineFilePreview.ImageContent(bmp, file.uriString)
            }
            ext == "pdf" || mime == "application/pdf" -> {
                val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                    ?: return@withContext InlineFilePreview.Error("无法打开 PDF 文件")
                pfd.use {
                    val (pages, total) = renderPdfDescriptor(it)
                    InlineFilePreview.PdfContent(pages, total, file.uriString)
                }
            }
            ext in TEXT_EXTS || mime.startsWith("text/") || mime.contains("json") || mime.contains("xml") -> {
                val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                    val cap = ByteArray(MAX_INLINE_TEXT_BYTES + 1)
                    var totalRead = 0
                    while (totalRead < cap.size) {
                        val n = input.read(cap, totalRead, cap.size - totalRead)
                        if (n <= 0) break
                        totalRead += n
                    }
                    cap.copyOf(totalRead)
                } ?: return@withContext InlineFilePreview.Error("无法读取文本文件")
                val (text, truncated) = decodeSmartText(bytes)
                InlineFilePreview.TextContent(text, truncated, file.uriString)
            }
            else -> InlineFilePreview.Error("暂不支持该本地格式的内嵌预览，可点击外部打开查看", file.uriString)
        }
    } catch (e: Throwable) {
        InlineFilePreview.Error(e.message ?: "本地文件读取失败", file.uriString)
    }
}

@Composable
fun ExpandableRemoteAttachmentItem(
    attachment: UcloudAttachment,
    session: UcloudSession,
    onSessionUpdated: (UcloudSession) -> Unit,
    accentSoftBg: Boolean = true
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var expanded by remember(attachment.resourceId) { mutableStateOf(false) }
    var preview by remember(attachment.resourceId) { mutableStateOf<InlineFilePreview?>(null) }
    var reloadNonce by remember(attachment.resourceId) { mutableStateOf(0) }

    LaunchedEffect(expanded, reloadNonce) {
        if (expanded && (preview == null || preview is InlineFilePreview.Error)) {
            preview = InlineFilePreview.Loading
            preview = loadRemoteAttachmentPreview(
                context = context,
                session = session,
                attachment = attachment,
                onSessionUpdated = onSessionUpdated,
                forceReload = reloadNonce > 0
            )
        }
    }

    val badge = buildString {
        val ext = resolveExt(attachment.name, attachment.ext).uppercase()
        if (ext.isNotEmpty()) append(ext)
        if (attachment.sizeUnit.isNotBlank()) {
            if (isNotEmpty()) append(" ")
            append(attachment.sizeUnit)
        }
    }

    ExpandableAttachmentShell(
        fileName = attachment.name,
        metaBadge = badge,
        expanded = expanded,
        preview = preview,
        accentSoftBg = accentSoftBg,
        onToggle = { expanded = !expanded },
        onRetry = {
            preview = null
            reloadNonce++
        },
        onOpenExternal = { urlOrUri ->
            if (!urlOrUri.isNullOrBlank()) {
                try {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(urlOrUri)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                } catch (_: Throwable) {
                }
            } else {
                // 磁盘缓存命中时按需即时获取一次新鲜预览链接再外部打开
                scope.launch {
                    try {
                        val (s1, freshUrl) = withContext(Dispatchers.IO) {
                            UcloudClient.fetchPreviewUrl(session, attachment.resourceId)
                        }
                        if (s1 != session) onSessionUpdated(s1)
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(freshUrl)).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    } catch (_: Throwable) {
                    }
                }
            }
        },
        onRemove = null,
        alwaysAllowExternal = true
    )
}

@Composable
fun ExpandableLocalAttachmentItem(
    file: PendingUploadFile,
    sizeLabel: String,
    onRemove: () -> Unit
) {
    val context = LocalContext.current
    var expanded by remember(file.uriString) { mutableStateOf(false) }
    var preview by remember(file.uriString) { mutableStateOf<InlineFilePreview?>(null) }
    var reloadNonce by remember(file.uriString) { mutableStateOf(0) }

    LaunchedEffect(expanded, reloadNonce) {
        if (expanded && (preview == null || preview is InlineFilePreview.Error)) {
            preview = InlineFilePreview.Loading
            preview = loadLocalFilePreview(context, file)
        }
    }

    ExpandableAttachmentShell(
        fileName = file.fileName,
        metaBadge = sizeLabel,
        expanded = expanded,
        preview = preview,
        accentSoftBg = false,
        onToggle = { expanded = !expanded },
        onRetry = {
            preview = null
            reloadNonce++
        },
        onOpenExternal = {
            try {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(Uri.parse(file.uriString), file.mimeType.ifBlank { "*/*" })
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (_: Throwable) {
            }
        },
        onRemove = onRemove
    )
}

@Composable
private fun ExpandableAttachmentShell(
    fileName: String,
    metaBadge: String,
    expanded: Boolean,
    preview: InlineFilePreview?,
    accentSoftBg: Boolean,
    onToggle: () -> Unit,
    onRetry: () -> Unit,
    onOpenExternal: (String?) -> Unit,
    onRemove: (() -> Unit)?,
    alwaysAllowExternal: Boolean = false
) {
    val p = LocalCloudPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    var showFullscreen by remember { mutableStateOf(false) }

    val cardBg = if (accentSoftBg) p.accentSoft.copy(alpha = 0.7f) else p.surfaceMuted

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(cardBg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    Haptics.light(context, view)
                    onToggle()
                }
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = AppIcons.FileDoc,
                contentDescription = null,
                tint = if (accentSoftBg) p.accent else p.ink2,
                modifier = Modifier.size(16.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = fileName,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (accentSoftBg) p.accent else p.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (metaBadge.isNotBlank()) {
                    Text(
                        text = metaBadge,
                        fontSize = 10.sp,
                        color = p.ink3,
                        style = TabularStyle
                    )
                }
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (expanded) p.accent else p.surface)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = if (expanded) "收起" else "展开",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (expanded) Color.White else p.accent
                )
                Icon(
                    imageVector = if (expanded) AppIcons.ChevronUp else AppIcons.ChevronDown,
                    contentDescription = if (expanded) "收起" else "展开",
                    tint = if (expanded) Color.White else p.accent,
                    modifier = Modifier.size(12.dp)
                )
            }
            if (onRemove != null) {
                Icon(
                    imageVector = AppIcons.Close,
                    contentDescription = "移除",
                    tint = p.ink3,
                    modifier = Modifier
                        .size(17.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            Haptics.light(context, view)
                            onRemove()
                        }
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.surface)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                InlinePreviewBody(
                    preview = preview ?: InlineFilePreview.Loading,
                    inline = true,
                    onRetry = onRetry,
                    onOpenExternal = onOpenExternal
                )
                val canFullscreen = preview is InlineFilePreview.ImageContent ||
                    preview is InlineFilePreview.PdfContent ||
                    preview is InlineFilePreview.TextContent ||
                    preview is InlineFilePreview.WebContent
                val externalTarget = when (preview) {
                    is InlineFilePreview.ImageContent -> preview.externalUrl
                    is InlineFilePreview.PdfContent -> preview.externalUrl
                    is InlineFilePreview.TextContent -> preview.externalUrl
                    is InlineFilePreview.WebContent -> preview.url
                    is InlineFilePreview.Error -> preview.fallbackUrl
                    else -> null
                }
                val showExternalBtn = externalTarget != null || (alwaysAllowExternal && canFullscreen)
                if (canFullscreen || showExternalBtn) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (canFullscreen) {
                            Text(
                                text = "全屏查看",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = p.accent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(p.accentSoft)
                                    .clickable {
                                        Haptics.light(context, view)
                                        showFullscreen = true
                                    }
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                        if (showExternalBtn) {
                            Spacer(Modifier.width(8.dp))
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(p.surfaceMuted)
                                    .clickable {
                                        Haptics.light(context, view)
                                        onOpenExternal(externalTarget)
                                    }
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(AppIcons.ExternalLink, contentDescription = null, tint = p.ink2, modifier = Modifier.size(12.dp))
                                Text("外部打开", fontSize = 11.5.sp, color = p.ink2)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFullscreen && preview != null) {
        Dialog(
            onDismissRequest = { showFullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            BackHandler { showFullscreen = false }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(p.bg)
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = fileName,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(12.dp))
                    Icon(
                        AppIcons.Close,
                        contentDescription = "关闭全屏",
                        tint = p.ink,
                        modifier = Modifier
                            .size(22.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { showFullscreen = false }
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    InlinePreviewBody(
                        preview = preview,
                        inline = false,
                        onRetry = onRetry,
                        onOpenExternal = onOpenExternal
                    )
                }
            }
        }
    }
}

@Composable
private fun InlinePreviewBody(
    preview: InlineFilePreview,
    inline: Boolean,
    onRetry: () -> Unit,
    onOpenExternal: (String?) -> Unit
) {
    val p = LocalCloudPalette.current
    when (preview) {
        InlineFilePreview.Loading -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 22.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = p.accent)
                Spacer(Modifier.width(8.dp))
                Text("正在加载原文件内容...", fontSize = 12.sp, color = p.ink3)
            }
        }

        is InlineFilePreview.ImageContent -> {
            val imgMod = if (inline) {
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 380.dp)
                    .clip(RoundedCornerShape(8.dp))
            } else {
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            }
            Box(modifier = imgMod, contentAlignment = Alignment.Center) {
                Image(
                    bitmap = preview.bitmap.asImageBitmap(),
                    contentDescription = "附件图片预览",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        is InlineFilePreview.PdfContent -> {
            val containerMod = if (inline) {
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState())
            } else {
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            }
            Column(
                modifier = containerMod,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                preview.pages.forEachIndexed { index, bmp ->
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "PDF 第 ${index + 1} 页",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                        )
                        Text(
                            text = "第 ${index + 1} / ${preview.totalPages} 页",
                            fontSize = 10.sp,
                            color = p.ink3,
                            style = TabularStyle,
                            modifier = Modifier.align(Alignment.End)
                        )
                    }
                }
                if (preview.totalPages > preview.pages.size) {
                    Text(
                        text = "当前内嵌预览前 ${preview.pages.size} 页（共 ${preview.totalPages} 页），点击外部打开可查看全部页面",
                        fontSize = 11.sp,
                        color = p.ink3
                    )
                }
            }
        }

        is InlineFilePreview.TextContent -> {
            val containerMod = if (inline) {
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 80.dp, max = 340.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(p.bg)
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState())
                    .padding(10.dp)
            } else {
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.surface)
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp)
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(modifier = containerMod) {
                    SelectionContainer {
                        Text(
                            text = preview.text.ifEmpty { "（文件内容为空）" },
                            fontSize = 11.5.sp,
                            lineHeight = 16.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = p.ink
                        )
                    }
                }
                if (preview.truncated) {
                    Text("内容较长，已截断展示前 40,000 字符", fontSize = 10.5.sp, color = p.ink3)
                }
            }
        }

        is InlineFilePreview.WebContent -> {
            val wvMod = if (inline) {
                Modifier
                    .fillMaxWidth()
                    .height(420.dp)
                    .clip(RoundedCornerShape(8.dp))
            } else {
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(10.dp))
            }
            EmbeddedAuthWebView(
                url = preview.url,
                modifier = wvMod,
                enableAutoCasLogin = false,
                allowNestedScroll = inline
            )
        }

        is InlineFilePreview.Error -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp, horizontal = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(preview.message, fontSize = 12.sp, color = p.ink2)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "重试",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = p.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(p.accentSoft)
                            .clickable(onClick = onRetry)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                    if (!preview.fallbackUrl.isNullOrBlank()) {
                        Text(
                            text = "外部打开",
                            fontSize = 11.5.sp,
                            color = p.ink2,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(p.surfaceMuted)
                                .clickable { onOpenExternal(preview.fallbackUrl) }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
