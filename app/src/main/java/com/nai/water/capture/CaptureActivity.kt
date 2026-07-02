package com.nai.water.capture

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.nai.water.reminder.ReminderScheduler
import com.nai.water.ui.theme.WaterTheme
import java.io.File
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

/**
 * Full-screen camera launched from the reminder notification. The user snaps a
 * photo; ML Kit checks that it shows a drink. On success we reset the timer via
 * [ReminderScheduler.onPhotoVerified] and close.
 */
class CaptureActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            WaterTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    CaptureScreen(onDone = { finish() })
                }
            }
        }
    }
}

private sealed interface CaptureState {
    data object Camera : CaptureState
    data object Analyzing : CaptureState
    data object Success : CaptureState
    data class Failed(val labels: String) : CaptureState
}

@Composable
private fun CaptureScreen(onDone: () -> Unit) {
    val context = LocalContext.current

    var hasCamera by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasCamera = granted }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (!hasCamera) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    if (!hasCamera) {
        CenterMessage(
            title = "Camera needed",
            body = "Allow camera access so you can photograph your drink.",
            primaryLabel = "Grant access",
            onPrimary = { permissionLauncher.launch(Manifest.permission.CAMERA) },
            secondaryLabel = "Close",
            onSecondary = onDone,
        )
        return
    }

    var state by remember { mutableStateOf<CaptureState>(CaptureState.Camera) }
    val scope = rememberCoroutineScope()

    when (val s = state) {
        is CaptureState.Camera -> CameraView(
            onCaptured = { uri ->
                state = CaptureState.Analyzing
                scope.launch {
                    val result = try {
                        DrinkClassifier.analyze(context, uri)
                    } catch (e: Exception) {
                        DrinkResult(false, "analysis failed: ${e.message}")
                    }
                    state = if (result.isDrink) {
                        ReminderScheduler.onPhotoVerified(context)
                        CaptureState.Success
                    } else {
                        CaptureState.Failed(result.labelSummary)
                    }
                }
            },
            onCancel = onDone,
        )

        CaptureState.Analyzing -> CenterMessage(
            title = "Checking your photo…",
            body = "Looking for a drink.",
            showSpinner = true,
        )

        CaptureState.Success -> CenterMessage(
            title = "Nice — logged! 💧",
            body = "Your next reminder is set. Stay hydrated!",
            primaryLabel = "Done",
            onPrimary = onDone,
        )

        is CaptureState.Failed -> CenterMessage(
            title = "Hmm, no drink detected",
            body = "We saw: ${s.labels}.\nMake sure your cup or bottle is clearly in frame and try again.",
            primaryLabel = "Retake",
            onPrimary = { state = CaptureState.Camera },
            secondaryLabel = "Cancel",
            onSecondary = onDone,
        )
    }
}

@Composable
private fun CameraView(
    onCaptured: (Uri) -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val imageCapture = remember { ImageCapture.Builder().build() }
    val cameraProvider = remember { mutableStateOf<ProcessCameraProvider?>(null) }

    // Release the camera when this screen leaves composition (e.g. after the
    // photo is taken and we move to the analyzing/result state).
    DisposableEffect(Unit) {
        onDispose { cameraProvider.value?.unbindAll() }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx)
                val providerFuture = ProcessCameraProvider.getInstance(ctx)
                providerFuture.addListener({
                    val provider = providerFuture.get()
                    cameraProvider.value = provider
                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(previewView.surfaceProvider)
                    }
                    try {
                        provider.unbindAll()
                        provider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            imageCapture,
                        )
                    } catch (_: Exception) {
                    }
                }, ContextCompat.getMainExecutor(ctx))
                previewView
            },
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                "Photograph your drink",
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
            )
            Button(
                onClick = {
                    val photoFile = File(context.cacheDir, "drink_proof.jpg")
                    val output = ImageCapture.OutputFileOptions.Builder(photoFile).build()
                    imageCapture.takePicture(
                        output,
                        ContextCompat.getMainExecutor(context),
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(results: ImageCapture.OutputFileResults) {
                                onCaptured(Uri.fromFile(photoFile))
                            }

                            override fun onError(exception: ImageCaptureException) {
                                // Stay on camera; user can retry.
                            }
                        },
                    )
                },
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape),
            ) {
                Text("Snap")
            }
            OutlinedButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}

@Composable
private fun CenterMessage(
    title: String,
    body: String,
    showSpinner: Boolean = false,
    primaryLabel: String? = null,
    onPrimary: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (showSpinner) CircularProgressIndicator()
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            Text(
                body,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
            if (primaryLabel != null && onPrimary != null) {
                Button(onClick = onPrimary) { Text(primaryLabel) }
            }
            if (secondaryLabel != null && onSecondary != null) {
                OutlinedButton(onClick = onSecondary) { Text(secondaryLabel) }
            }
        }
    }
}
