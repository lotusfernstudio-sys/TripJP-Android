package com.lotusfern.tripjp.ui.trip

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.lotusfern.tripjp.R
import com.lotusfern.tripjp.ui.theme.LocalTripPalette
import java.io.File

/**
 * In-app receipt camera (Kwong 2026-11-25 redesign): a dashed frame and "one receipt per photo" so receipts come out
 * whole. Without camera permission it offers the phone's camera app instead (the old way, no permission needed).
 */
@Composable
fun CaptureScreen(
    title: String,
    onPhoto: (Uri) -> Unit,
    onGallery: () -> Unit,
    onManual: () -> Unit,
    onSystemCamera: () -> Unit,
    onClose: () -> Unit,
) {
    val palette = LocalTripPalette.current
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var asked by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; asked = true }
    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.CAMERA) }
    var flash by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val controller = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(LifecycleCameraController.IMAGE_CAPTURE)
            imageCaptureMode = ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
        }
    }
    LaunchedEffect(granted) { if (granted) controller.bindToLifecycle(owner) }
    LaunchedEffect(flash) { controller.imageCaptureFlashMode = if (flash) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF }
    BackHandler(onBack = onClose)

    fun shoot() {
        if (busy) return
        busy = true
        val f = File(context.cacheDir, "camera/${System.currentTimeMillis()}.jpg").apply { parentFile?.mkdirs() }
        controller.takePicture(
            ImageCapture.OutputFileOptions.Builder(f).build(), ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) { busy = false; onPhoto(Uri.fromFile(f)) }
                override fun onError(e: ImageCaptureException) { busy = false; android.util.Log.w("TripJP-CAM", "capture failed", e) }
            },
        )
    }

    Surface(Modifier.fillMaxSize(), color = Color(0xFF050807)) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_tr_close), stringResource(R.string.close), tint = palette.ink) }
                Text(title, Modifier.weight(1f), color = palette.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1)
                IconButton(onClick = { flash = !flash }, enabled = granted) {
                    Icon(painterResource(R.drawable.ic_tr_flash), null, tint = if (flash) palette.accent else palette.inkSoft)
                }
            }
            Box(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF1A2320)),
                contentAlignment = Alignment.Center,
            ) {
                if (granted) {
                    AndroidView({ PreviewView(it).apply { this.controller = controller; scaleType = PreviewView.ScaleType.FILL_CENTER } }, Modifier.fillMaxSize())
                    // Dashed guide: the whole receipt should sit inside it.
                    val accent = palette.accent
                    Box(Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 28.dp).drawBehind {
                        drawRoundRect(accent, cornerRadius = CornerRadius(14.dp.toPx()),
                            style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f))))
                    })
                    Surface(shape = RoundedCornerShape(50), color = Color(0xD10A100E), modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp)) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(painterResource(R.drawable.ic_tr_check), null, tint = palette.good, modifier = Modifier.size(16.dp))
                            Text(stringResource(R.string.capture_frame), color = palette.ink, fontSize = 13.sp)
                        }
                    }
                } else {
                    Column(Modifier.padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(stringResource(R.string.camera_permission_needed), color = palette.inkSoft, textAlign = TextAlign.Center, fontSize = 14.sp)
                        TextButton(onClick = { if (asked) onSystemCamera() else permission.launch(Manifest.permission.CAMERA) }) {
                            Text(stringResource(R.string.use_phone_camera), color = palette.accent)
                        }
                    }
                }
            }
            Text(stringResource(R.string.capture_tip), color = palette.inkSoft, fontSize = 13.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp))
            Row(Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = 8.dp, bottom = 24.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                SquareIconButton(R.drawable.ic_tr_image, stringResource(R.string.receipt_add_gallery), onClick = onGallery)
                Box(
                    Modifier.size(76.dp).border(BorderStroke(4.dp, palette.accent), CircleShape).padding(9.dp).clip(CircleShape)
                        .background(if (granted && !busy) palette.accent else palette.surface3)
                        .let { m -> if (granted) m.then(Modifier.clickableNoRipple { shoot() }) else m.then(Modifier.clickableNoRipple { onSystemCamera() }) },
                )
                SquareIconButton(R.drawable.ic_tr_edit, stringResource(R.string.receipt_add_manual), onClick = onManual)
            }
        }
    }
}
