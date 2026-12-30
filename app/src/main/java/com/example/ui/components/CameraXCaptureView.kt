package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.Executors

/**
 * Headless CameraX live frame analyzer.
 * When [strictExternalOnly] is true, ONLY binds a real USB External UVC HAL camera
 * (`LENS_FACING_EXTERNAL`). It will NEVER silently fall back to the phone's own camera.
 */
@Composable
fun CameraXFrameCapturer(
    strictExternalOnly: Boolean,
    useBackCamera: Boolean,
    onFrame: (Bitmap, Float) -> Unit,
    onExternalUnavailable: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(strictExternalOnly, useBackCamera, lifecycleOwner) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var lastFrameTs = 0L
        var smoothedFps = 0f

        val listener = Runnable {
            val provider = try {
                providerFuture.get()
            } catch (_: Throwable) {
                if (strictExternalOnly) onExternalUnavailable()
                return@Runnable
            }

            val selector = resolveSelector(provider, strictExternalOnly, useBackCamera)
            if (selector == null) {
                onExternalUnavailable()
                return@Runnable
            }

            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
                        .build()
                )
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()

            analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                try {
                    val now = System.currentTimeMillis()
                    if (lastFrameTs > 0L) {
                        val delta = (now - lastFrameTs).coerceAtLeast(1L)
                        val inst = 1000f / delta
                        smoothedFps = if (smoothedFps == 0f) inst else smoothedFps * 0.8f + inst * 0.2f
                    }
                    lastFrameTs = now

                    val raw = imageProxy.toBitmap()
                    val rot = imageProxy.imageInfo.rotationDegrees
                    val bmp = if (rot != 0) {
                        val matrix = Matrix().apply { postRotate(rot.toFloat()) }
                        val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
                        if (rotated !== raw) raw.recycle()
                        rotated
                    } else {
                        raw
                    }
                    onFrame(bmp, smoothedFps)
                } catch (_: Throwable) {
                } finally {
                    imageProxy.close()
                }
            }

            try {
                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, selector, analysis)
            } catch (_: Throwable) {
                if (strictExternalOnly) onExternalUnavailable()
            }
        }

        providerFuture.addListener(listener, ContextCompat.getMainExecutor(context))

        onDispose {
            try {
                providerFuture.get().unbindAll()
            } catch (_: Throwable) {
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            analysisExecutor.shutdown()
        }
    }
}

private fun resolveSelector(
    provider: ProcessCameraProvider,
    strictExternalOnly: Boolean,
    useBackCamera: Boolean,
): CameraSelector? {
    val external = CameraSelector.Builder()
        .requireLensFacing(CameraSelector.LENS_FACING_EXTERNAL)
        .build()
    val hasExternal = runCatching { provider.hasCamera(external) }.getOrDefault(false)
    if (strictExternalOnly) {
        return if (hasExternal) external else null
    }
    if (hasExternal) return external
    return if (useBackCamera && runCatching { provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) }.getOrDefault(true)) {
        CameraSelector.DEFAULT_BACK_CAMERA
    } else {
        CameraSelector.DEFAULT_FRONT_CAMERA
    }
}
