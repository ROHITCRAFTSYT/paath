package com.paath.app.ui

import android.graphics.Bitmap
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor

/**
 * Live camera preview with a single "capture page" button. The photo is converted on a
 * background thread; [onCaptured] and [onFailed] are always called on the main thread.
 */
@Composable
fun CameraCapture(
    onCaptured: (Bitmap) -> Unit,
    onFailed: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainExecutor = remember { ContextCompat.getMainExecutor(context) }
    val controller = remember {
        LifecycleCameraController(context).apply { setEnabledUseCases(CameraController.IMAGE_CAPTURE) }
    }
    var capturing by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        controller.bindToLifecycle(lifecycleOwner)
        onDispose { controller.unbind() }
    }

    fun deliver(result: () -> Unit) = mainExecutor.execute {
        capturing = false
        result()
    }

    val callback = remember {
        object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val photo = try {
                    image.use { it.toUprightBitmap() }
                } catch (e: RuntimeException) {
                    deliver { onFailed("Couldn't process the photo: ${e.message}") }
                    return
                } catch (e: OutOfMemoryError) {
                    deliver { onFailed("Photo too large for memory; try again") }
                    return
                }
                deliver { onCaptured(photo) }
            }

            override fun onError(exception: ImageCaptureException) {
                deliver { onFailed("Camera error: ${exception.message}") }
            }
        }
    }

    Box(modifier.fillMaxSize()) {
        AndroidView(
            factory = { PreviewView(it).apply { this.controller = controller } },
            modifier = Modifier.fillMaxSize(),
        )
        Text(
            text = "Hold the page flat and fill the frame",
            color = Color.White,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(16.dp)
                .background(Color.Black.copy(alpha = 0.5f))
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
        Button(
            enabled = !capturing,
            onClick = {
                capturing = true
                try {
                    controller.takePicture(Dispatchers.Default.asExecutor(), callback)
                } catch (e: IllegalStateException) {
                    // Tapped before the camera finished starting.
                    capturing = false
                    onFailed("Camera is still starting; try again")
                }
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(24.dp),
        ) {
            Text(if (capturing) "Capturing…" else "Capture page")
        }
    }
}
