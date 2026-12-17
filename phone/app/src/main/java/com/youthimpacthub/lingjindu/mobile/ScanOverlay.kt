package com.youthimpacthub.lingjindu.mobile

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

/**
 * 自绘扫码页：CameraX 预览 + ML Kit bundled 识别（不依赖 GMS）。
 * 识别到第一个码就交给 state.pair()，不重复触发。
 *
 * 底部两个圆按钮（对齐 HTML 原型 scan-actions）：
 * - 手电筒：CameraX cameraControl.enableTorch，可用性跟 CameraInfo.hasFlashUnit() 走
 * - 从相册选图：PickVisualMedia 取 Uri → 同一个 ML Kit client 解码，不写第二套解析
 */
@Composable
fun ScanOverlay(state: AppState, onClose: () -> Unit = { state.scan = false }, onQr: (String) -> Unit) {
    val statusPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var fired by remember { mutableStateOf(false) }
    var torchOn by remember { mutableStateOf(false) }
    var hasFlash by remember { mutableStateOf(false) }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    val ctx = LocalContext.current
    val scanner = remember { BarcodeScanning.getClient() }

    // 从相册选图：Uri 回来后用同一个 ML Kit client 解码
    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scanner.process(InputImage.fromFilePath(ctx, uri))
            .addOnSuccessListener { codes ->
                val raw = codes.firstOrNull()?.rawValue
                if (raw != null && !fired) {
                    fired = true
                    onQr(raw)
                }
            }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        CameraPreview(
            onBarcode = { raw ->
                if (!fired) {
                    fired = true
                    onQr(raw)
                }
            },
            onCameraReady = { cam ->
                cameraRef = cam
                hasFlash = cam.cameraInfo.hasFlashUnit()
            },
            lang = state.lang,
        )

        // 220u 取景框 + 四角
        Box(Modifier.align(Alignment.Center).size(220.u())) {
            Corner(Modifier.align(Alignment.TopStart), top = true, left = true)
            Corner(Modifier.align(Alignment.TopEnd), top = true, left = false)
            Corner(Modifier.align(Alignment.BottomStart), top = false, left = true)
            Corner(Modifier.align(Alignment.BottomEnd), top = false, left = false)
        }

        Box(
            Modifier.align(Alignment.TopEnd).padding(top = statusPad + 16.u(), end = 24.u())
                .size(44.u()).clip(CircleShape).background(Color(0xCC000000))
                .clickable { onClose() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Ic.close, contentDescription = t("scan.close", state.lang), tint = Color.White,
                modifier = Modifier.size(20.u()))
        }

        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 48.u()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(t("scan.title", state.lang), color = Color.White, fontSize = 15.sp)
            Spacer(Modifier.height(8.u()))
            Text(t("scan.hint", state.lang), color = Color(0xB3FFFFFF), fontSize = 12.sp)
            Spacer(Modifier.height(20.u()))
            // 手电筒 / 从相册选图
            Row(horizontalArrangement = Arrangement.spacedBy(24.u())) {
                ScanCircleButton(
                    icon = if (torchOn) Ic.flash else Ic.flashOff,
                    enabled = hasFlash,
                    on = torchOn,
                    label = t("scan.torch", state.lang),
                ) {
                    val cam = cameraRef ?: return@ScanCircleButton
                    val next = !torchOn
                    torchOn = next
                    cam.cameraControl.enableTorch(next)
                }
                ScanCircleButton(
                    icon = Ic.gallery,
                    enabled = true,
                    on = false,
                    label = t("scan.gallery", state.lang),
                ) {
                    galleryLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
            }
        }
    }
}

/** 扫码页底部的圆形按钮（直径 50u，对齐 HTML 原型 .scan-btn），点亮时用 halo 描边表示开。 */
@Composable
private fun ScanCircleButton(
    icon: ImageVector,
    enabled: Boolean,
    on: Boolean,
    label: String,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(50.u())
            .clip(CircleShape)
            .background(if (enabled) Color(0xFFEFAE9E) else Color(0x4DEFAE9E))
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .then(
                if (on) Modifier.border(4.u(), Color(0xCCFFFFFF), CircleShape)
                else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (enabled) Color.White else Color(0x66FFFFFF),
            modifier = Modifier.size(22.u()),
        )
    }
}

@Composable
private fun Corner(modifier: Modifier, top: Boolean, left: Boolean) {
    val p = LocalPalette.current
    val w = 26.u()
    Box(modifier.size(w).border(3.u(), p.accent, RoundedCornerShape(4.u())))
}

@Composable
private fun CameraPreview(
    onBarcode: (String) -> Unit,
    onCameraReady: (Camera) -> Unit,
    lang: Lang,
) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
    }
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
    }
    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(Manifest.permission.CAMERA)
    }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(granted, lifecycleOwner) {
        if (!granted) return@DisposableEffect onDispose { }
        val executor = Executors.newSingleThreadExecutor()
        val scanner: BarcodeScanner = BarcodeScanning.getClient()
        val future = ProcessCameraProvider.getInstance(ctx)
        var provider: ProcessCameraProvider? = null
        future.addListener({
            try {
                val p = future.get()
                provider = p
                val preview = Preview.Builder().build()
                    .also { it.setSurfaceProvider(previewView.surfaceProvider) }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(executor) { proxy ->
                    val media = proxy.image
                    if (media == null) {
                        proxy.close()
                        return@setAnalyzer
                    }
                    scanner.process(InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees))
                        .addOnSuccessListener { codes ->
                            codes.firstOrNull()?.rawValue?.let(onBarcode)
                        }
                        .addOnCompleteListener { proxy.close() }
                }
                p.unbindAll()
                val cam = p.bindToLifecycle(
                    lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis
                )
                onCameraReady(cam)
            } catch (t: Throwable) {
                error = "err.camera.failed|" + (t.message ?: t.javaClass.simpleName)
            }
        }, ContextCompat.getMainExecutor(ctx))
        onDispose {
            try {
                provider?.unbindAll()
            } catch (_: Throwable) {
            }
            executor.shutdown()
            scanner.close()
        }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        error?.let {
            Text(
                tf(it, lang),
                color = Color(0xFFFFB4A2),
                fontSize = 12.sp,
                modifier = Modifier.align(Alignment.Center).padding(24.u()),
            )
        }
    }
}
