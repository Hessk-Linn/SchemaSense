package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.SlateDarkBg
import java.util.concurrent.Executors

@Composable
fun InAppCameraCaptureView(
    onImageCaptured: (Bitmap) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val cameraProviderFuture = remember { ProcessCameraProvider.getInstance(context) }
    var imageCapture: ImageCapture? by remember { mutableStateOf(null) }
    var isFlashEnabled by remember { mutableStateOf(false) }
    var isCapturing by remember { mutableStateOf(false) }

    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        onDispose {
            cameraExecutor.shutdown()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SlateDarkBg)
            .testTag("in_app_camera_view")
    ) {
        // CameraX Viewport
        AndroidView(
            factory = { ctx ->
                val previewView = PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                }

                cameraProviderFuture.addListener({
                    val cameraProvider = cameraProviderFuture.get()
                    val preview = Preview.Builder().build().apply {
                        setSurfaceProvider(previewView.surfaceProvider)
                    }

                    imageCapture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .setFlashMode(
                            if (isFlashEnabled) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
                        )
                        .build()

                    val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

                    try {
                        cameraProvider.unbindAll()
                        cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            cameraSelector,
                            preview,
                            imageCapture
                        )
                    } catch (exc: Exception) {
                        Log.e("CameraCaptureView", "Use case binding failed", exc)
                    }
                }, ContextCompat.getMainExecutor(ctx))

                previewView
            },
            modifier = Modifier.fillMaxSize(),
            update = { _ ->
                imageCapture?.flashMode = if (isFlashEnabled) {
                    ImageCapture.FLASH_MODE_ON
                } else {
                    ImageCapture.FLASH_MODE_OFF
                }
            }
        )

        // TECHNICAL BLUEPRINT OVERLAY LINES (Grid alignments to aid schematic positioning)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidthVal = 1.dp.toPx()
            val dashPattern = floatArrayOf(8f, 8f)

            // Dynamic grid square alignments
            val segmentsCount = 4
            val heightStep = size.height / segmentsCount
            val widthStep = size.width / segmentsCount

            for (i in 1 until segmentsCount) {
                // Horizontal line
                drawLine(
                    color = Color(0x6600D2FF),
                    start = Offset(0f, i * heightStep),
                    end = Offset(size.width, i * heightStep),
                    strokeWidth = strokeWidthVal,
                    pathEffect = PathEffect.dashPathEffect(dashPattern, 0f)
                )

                // Vertical line
                drawLine(
                    color = Color(0x6600D2FF),
                    start = Offset(i * widthStep, 0f),
                    end = Offset(i * widthStep, size.height),
                    strokeWidth = strokeWidthVal,
                    pathEffect = PathEffect.dashPathEffect(dashPattern, 0f)
                )
            }

            // Central Alignment Square frame
            val margin = 48.dp.toPx()
            val frameTop = margin * 2
            val frameBottom = size.height - (margin * 3)
            val frameLeft = margin
            val frameRight = size.width - margin

            // Draw schematic guide box
            drawRect(
                color = Color(0x9900E676),
                topLeft = Offset(frameLeft, frameTop),
                size = androidx.compose.ui.geometry.Size(
                    width = frameRight - frameLeft,
                    height = frameBottom - frameTop
                ),
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 12f), 0f)
                )
            )
        }

        // Action controls overlays (Top header & bottom trigger block)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(WindowInsets.statusBars.asPaddingValues())
        ) {
            // Screen Title & close controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Close button
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .background(Color(0xAA12151B), CircleShape)
                        .size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close Camera",
                        tint = Color.White
                    )
                }

                Text(
                    text = "ALIGN SCHEMATIC",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp
                )

                // Flash toggle button
                IconButton(
                    onClick = { isFlashEnabled = !isFlashEnabled },
                    modifier = Modifier
                        .background(Color(0xAA12151B), CircleShape)
                        .size(40.dp)
                ) {
                    Icon(
                        imageVector = if (isFlashEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                        contentDescription = "Toggle Flash",
                        tint = if (isFlashEnabled) Color.Yellow else Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1.0f))

            // Instruction prompt card
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(horizontal = 24.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xCD12151B))
                    .border(BorderStroke(1.dp, CyanPrimary), RoundedCornerShape(8.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Position schematic paper/screen inside the green guide box for optimal optical processing.",
                    color = Color.White,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 15.sp,
                    fontFamily = FontFamily.SansSerif
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Shutter Control panel
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xEA12151B))
                    .padding(vertical = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isCapturing) {
                    CircularProgressIndicator(
                        color = CyanPrimary,
                        modifier = Modifier.size(56.dp)
                    )
                } else {
                    // Custom heavy duty camera shutter clicker
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable {
                                val currentCapture = imageCapture
                                if (currentCapture != null && !isCapturing) {
                                    isCapturing = true
                                    currentCapture.takePicture(
                                        cameraExecutor,
                                        object : ImageCapture.OnImageCapturedCallback() {
                                            override fun onCaptureSuccess(image: ImageProxy) {
                                                val bitmap = image.toBitmap()
                                                image.close()
                                                if (bitmap != null) {
                                                    // Sync back to main thread
                                                    ContextCompat.getMainExecutor(context).execute {
                                                        onImageCaptured(bitmap)
                                                        isCapturing = false
                                                    }
                                                } else {
                                                    ContextCompat.getMainExecutor(context).execute {
                                                        isCapturing = false
                                                    }
                                                }
                                            }

                                            override fun onError(exception: androidx.camera.core.ImageCaptureException) {
                                                Log.e("CameraCaptureView", "Error taking photo", exception)
                                                ContextCompat.getMainExecutor(context).execute {
                                                    isCapturing = false
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                            .border(BorderStroke(4.dp, CyanPrimary), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PhotoCamera,
                            contentDescription = "Capture Shutter",
                            tint = SlateDarkBg,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            }
        }
    }
}

// Utility conversion helper from ImageProxy object model mapping
private fun ImageProxy.toBitmap(): Bitmap? {
    return try {
        val buffer = planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null

        // Handle physical lens/sensor rotational state transforms
        val rotation = imageInfo.rotationDegrees
        if (rotation != 0) {
            val matrix = android.graphics.Matrix()
            matrix.postRotate(rotation.toFloat())
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } else {
            bitmap
        }
    } catch (e: Exception) {
        Log.e("CameraCaptureView", "Error converting image proxy to bitmap", e)
        null
    }
}
