package cn.edu.bupt.cloud.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import cn.edu.bupt.cloud.ui.AppUiState
import cn.edu.bupt.cloud.ui.MainViewModel
import cn.edu.bupt.cloud.ui.components.AppIcons
import cn.edu.bupt.cloud.ui.components.Haptics
import cn.edu.bupt.cloud.ui.theme.LocalCloudPalette
import cn.edu.bupt.cloud.ui.theme.TabularStyle
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Full-screen edge-to-edge QR scanner for classroom attendance:
 * maximizes camera viewport, pinch-to-zoom + tap-to-focus only (zero clutter).
 */
@Composable
fun QrScannerScreen(
    state: AppUiState,
    vm: MainViewModel,
    onClose: () -> Unit
) {
    val p = LocalCloudPalette.current
    val ctx = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current

    BackHandler { onClose() }

    var hasCamPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCamPerm = granted
    }

    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var maxHwZoom by remember { mutableFloatStateOf(4f) }
    val maxPinchZoom = maxOf(6f, maxHwZoom)
    var hasFlash by remember { mutableStateOf(false) }
    var torchOn by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!hasCamPerm) permLauncher.launch(Manifest.permission.CAMERA)
    }

    LaunchedEffect(zoomRatio, cameraRef) {
        val cam = cameraRef ?: return@LaunchedEffect
        val maxZ = cam.cameraInfo.zoomState.value?.maxZoomRatio ?: 4f
        maxHwZoom = maxZ
        cam.cameraControl.setZoomRatio(zoomRatio.coerceIn(1f, maxZ))
    }

    LaunchedEffect(torchOn, cameraRef) {
        val cam = cameraRef ?: return@LaunchedEffect
        if (cam.cameraInfo.hasFlashUnit()) {
            cam.cameraControl.enableTorch(torchOn)
        }
    }

    LaunchedEffect(state.lastSignInStatus) {
        val status = state.lastSignInStatus ?: return@LaunchedEffect
        if (status.first) Haptics.confirm(ctx, view) else Haptics.reject(ctx, view)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (!hasCamPerm) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("需要相机权限以扫描课堂签到二维码", fontSize = 15.sp, color = Color.White)
                Spacer(Modifier.height(14.dp))
                Button(onClick = { permLauncher.launch(Manifest.permission.CAMERA) }) {
                    Text("授予相机权限")
                }
            }
        } else {
            val executor = remember { Executors.newSingleThreadExecutor() }
            val mainHandler = remember { Handler(Looper.getMainLooper()) }
            val pausedState by rememberUpdatedState(paused || state.signInBusy)
            val zoomState by rememberUpdatedState(zoomRatio)
            val maxHwState by rememberUpdatedState(maxHwZoom)

            DisposableEffect(Unit) {
                onDispose { executor.shutdown() }
            }

            // Full-bleed edge-to-edge camera preview behind transparent status & nav bars
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(maxPinchZoom) {
                        detectTransformGestures { _, _, zoomChange, _ ->
                            if (zoomChange != 1f) {
                                zoomRatio = (zoomRatio * zoomChange).coerceIn(1f, maxPinchZoom)
                            }
                        }
                    }
                    .pointerInput(cameraRef, previewViewRef) {
                        detectTapGestures { offset ->
                            val cam = cameraRef ?: return@detectTapGestures
                            val pv = previewViewRef ?: return@detectTapGestures
                            triggerFocus(cam, pv, offset.x, offset.y)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                AndroidView(
                    factory = { context ->
                        val pv = PreviewView(context).apply {
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                        }
                        previewViewRef = pv
                        val future = ProcessCameraProvider.getInstance(context)
                        future.addListener({
                            try {
                                val provider = future.get()
                                val resSelector = ResolutionSelector.Builder()
                                    .setResolutionStrategy(
                                        ResolutionStrategy(
                                            Size(1920, 1080),
                                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                                        )
                                    )
                                    .build()
                                val preview = Preview.Builder()
                                    .setResolutionSelector(resSelector)
                                    .build()
                                    .also { it.surfaceProvider = pv.surfaceProvider }
                                val analysis = ImageAnalysis.Builder()
                                    .setResolutionSelector(resSelector)
                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .build()

                                val decoder = FastQrDecoder()
                                var lastHit = 0L

                                analysis.setAnalyzer(executor) { proxy ->
                                    try {
                                        if (!pausedState) {
                                            val extraCrop = if (zoomState > maxHwState) {
                                                (zoomState / maxHwState.coerceAtLeast(1f)).coerceIn(1f, 3f)
                                            } else 1f
                                            val nowMs = System.currentTimeMillis()
                                            if (nowMs - lastHit > 1200L) {
                                                decoder.decode(proxy, extraCrop)?.let { text ->
                                                    lastHit = nowMs
                                                    mainHandler.post {
                                                        paused = true
                                                        vm.submitQrSignIn(text)
                                                    }
                                                }
                                            }
                                        }
                                    } finally {
                                        proxy.close()
                                    }
                                }

                                provider.unbindAll()
                                val cam = provider.bindToLifecycle(
                                    lifecycleOwner,
                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview,
                                    analysis
                                )
                                cameraRef = cam
                                hasFlash = cam.cameraInfo.hasFlashUnit()
                                maxHwZoom = cam.cameraInfo.zoomState.value?.maxZoomRatio ?: 4f
                                cam.cameraControl.setZoomRatio(zoomState.coerceIn(1f, maxHwZoom))
                            } catch (_: Throwable) {
                            }
                        }, ContextCompat.getMainExecutor(context))
                        pv
                    },
                    modifier = Modifier.fillMaxSize()
                )

                // Clean framing box
                Box(
                    modifier = Modifier
                        .size(230.dp)
                        .border(
                            2.dp,
                            if (paused) p.ok else Color.White.copy(alpha = 0.8f),
                            RoundedCornerShape(18.dp)
                        )
                )
            }
        }

        // Floating top bar over camera feed
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text("课堂签到", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                Text("双指捏合变焦 · 点画面对焦", fontSize = 11.sp, color = Color.White.copy(alpha = 0.78f))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (hasFlash && hasCamPerm) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (torchOn) p.accent else Color.Black.copy(alpha = 0.45f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                Haptics.light(ctx, view)
                                torchOn = !torchOn
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (torchOn) AppIcons.FlashOn else AppIcons.FlashOff,
                            contentDescription = "闪光灯",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onClose
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(AppIcons.Close, contentDescription = "关闭", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }

        // Floating zoom indicator + sign-in result at bottom
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AnimatedVisibility(
                visible = zoomRatio > 1.05f,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Text(
                    text = "${"%.1f".format(zoomRatio)}×",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = TabularStyle,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }

            if (state.signInBusy) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(p.surface.copy(alpha = 0.94f))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = p.accent)
                    Text("正在提交云邮签到...", fontSize = 13.5.sp, color = p.ink, fontWeight = FontWeight.Medium)
                }
            } else {
                state.lastSignInStatus?.let { (ok, msg) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(p.surface.copy(alpha = 0.95f))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = msg,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (ok) p.ok else p.danger,
                            modifier = Modifier.weight(1f)
                        )
                        if (paused) {
                            Spacer(Modifier.width(10.dp))
                            Button(
                                onClick = { paused = false },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("继续扫码", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun triggerFocus(cam: Camera, pv: PreviewView, x: Float, y: Float) {
    try {
        val pt = pv.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(pt, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(4, TimeUnit.SECONDS)
            .build()
        cam.cameraControl.startFocusAndMetering(action)
    } catch (_: Throwable) {
    }
}

/**
 * Zero-allocation-per-frame QR decoder with center digital crop fallback + 2x downsampling for moire
 * + inverted pass for dark-theme classroom projection screens.
 */
private class FastQrDecoder {
    private val reader = QRCodeReader()
    private val fastHints = mapOf(DecodeHintType.CHARACTER_SET to "UTF-8")
    private val hardHints = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.CHARACTER_SET to "UTF-8")

    private var yData = ByteArray(0)
    private var rowBuf = ByteArray(0)
    private var halfData = ByteArray(0)
    private var frameCounter = 0

    fun decode(proxy: ImageProxy, extraDigitalCrop: Float): String? {
        val plane = proxy.planes.firstOrNull() ?: return null
        val w = proxy.width
        val h = proxy.height
        if (w <= 0 || h <= 0) return null

        extractLuma(plane, w, h)
        val idx = frameCounter++

        val minDim = minOf(w, h)
        val cropFactor = extraDigitalCrop.coerceAtLeast(1f) * 1.35f
        val side = (minDim / cropFactor).toInt().coerceIn(80, minDim)
        val left = (w - side) / 2
        val top = (h - side) / 2
        val centerSrc = PlanarYUVLuminanceSource(yData, w, h, left, top, side, side, false)

        decodeGlobal(centerSrc, fastHints)?.let { return it }

        val hw = w / 2
        val hh = h / 2
        if (hw >= 80 && hh >= 80) {
            downsample2x(w, h, hw, hh)
            val halfSrc = PlanarYUVLuminanceSource(halfData, hw, hh, 0, 0, hw, hh, false)
            decodeHybrid(halfSrc, fastHints)?.let { return it }
            if ((idx and 3) == 1) {
                decodeHybrid(halfSrc.invert(), fastHints)?.let { return it }
            }
        }

        return if ((idx and 1) == 0) {
            decodeHybrid(centerSrc, hardHints)
        } else {
            decodeHybrid(centerSrc.invert(), hardHints)
        }
    }

    private fun extractLuma(plane: ImageProxy.PlaneProxy, w: Int, h: Int) {
        val needed = w * h
        if (yData.size < needed) yData = ByteArray(needed)
        val buf = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        buf.rewind()
        if (rowStride == w && pixelStride == 1) {
            buf.get(yData, 0, minOf(buf.remaining(), needed))
            return
        }
        if (rowBuf.size < rowStride) rowBuf = ByteArray(rowStride)
        for (row in 0 until h) {
            val toRead = minOf(rowStride, buf.remaining())
            if (toRead <= 0) break
            buf.get(rowBuf, 0, toRead)
            val dstOff = row * w
            if (pixelStride == 1) {
                System.arraycopy(rowBuf, 0, yData, dstOff, minOf(w, toRead))
            } else {
                var c = 0
                while (c < w && c * pixelStride < toRead) {
                    yData[dstOff + c] = rowBuf[c * pixelStride]
                    c++
                }
            }
        }
    }

    private fun downsample2x(w: Int, h: Int, hw: Int, hh: Int) {
        val needed = hw * hh
        if (halfData.size < needed) halfData = ByteArray(needed)
        for (y in 0 until hh) {
            val srcRow = (y shl 1) * w
            val dstRow = y * hw
            for (x in 0 until hw) {
                halfData[dstRow + x] = yData[srcRow + (x shl 1)]
            }
        }
    }

    private fun decodeGlobal(src: LuminanceSource, hints: Map<DecodeHintType, Any>): String? {
        return try {
            reader.decode(BinaryBitmap(GlobalHistogramBinarizer(src)), hints).text
        } catch (_: Throwable) {
            null
        } finally {
            reader.reset()
        }
    }

    private fun decodeHybrid(src: LuminanceSource, hints: Map<DecodeHintType, Any>): String? {
        return try {
            reader.decode(BinaryBitmap(HybridBinarizer(src)), hints).text
        } catch (_: Throwable) {
            null
        } finally {
            reader.reset()
        }
    }
}
