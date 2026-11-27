package local.gripdrop.android.gesture

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * On-device CameraX -> MediaPipe HandLandmarker (GPU) -> 30 fps pipeline.
 * Outputs pure LandmarkFrame objects into GestureStateMachine; raw frames are
 * immediately recycled/closed and never logged, saved, or transmitted.
 */
class CameraGesturePipeline(
    private val context: Context,
    private val stateMachine: GestureStateMachine,
    private val onStateUpdated: (GestureState, LandmarkPoint) -> Unit,
    private val onPipelineError: (String) -> Unit
) {
    private var handLandmarker: HandLandmarker? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var analysisExecutor: ExecutorService? = null

    fun start(lifecycleOwner: LifecycleOwner) {
        try {
            initLandmarker()
            val executor = Executors.newSingleThreadExecutor()
            analysisExecutor = executor

            val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
            cameraProviderFuture.addListener({
                try {
                    val provider = cameraProviderFuture.get()
                    cameraProvider = provider

                    val imageAnalysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                        .build()

                    imageAnalysis.setAnalyzer(executor) { imageProxy ->
                        processImageProxy(imageProxy)
                    }

                    val cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, cameraSelector, imageAnalysis)
                } catch (e: Exception) {
                    onPipelineError("CameraX bind failed: ${e.message}")
                }
            }, ContextCompat.getMainExecutor(context))
        } catch (e: Exception) {
            onPipelineError("HandLandmarker init unavailable: ${e.message}. Buttons & Debug Replay remain active.")
        }
    }

    private fun initLandmarker() {
        val modelAsset = "hand_landmarker.task"
        // Check if optional model asset is bundled; fallback gracefully if absent
        val hasModel = try {
            context.assets.open(modelAsset).close()
            true
        } catch (_: Exception) {
            false
        }
        if (!hasModel) {
            throw IllegalStateException("Bundled MediaPipe model $modelAsset not found in assets")
        }

        val options = try {
            // Prefer GPU delegate per specification
            HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(
                    BaseOptions.builder()
                        .setModelAssetPath(modelAsset)
                        .setDelegate(Delegate.GPU)
                        .build()
                )
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(1)
                .setResultListener { result, _ -> handleResult(result) }
                .setErrorListener { err -> onPipelineError(err.message ?: "MediaPipe GPU error") }
                .build()
        } catch (_: Exception) {
            HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(
                    BaseOptions.builder()
                        .setModelAssetPath(modelAsset)
                        .setDelegate(Delegate.CPU)
                        .build()
                )
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(1)
                .setResultListener { result, _ -> handleResult(result) }
                .build()
        }

        handLandmarker = HandLandmarker.createFromOptions(context, options)
    }

    private fun processImageProxy(imageProxy: ImageProxy) {
        try {
            val landmarker = handLandmarker ?: return
            val bitmap = imageProxy.toBitmap()
            val matrix = Matrix().apply {
                postRotate(imageProxy.imageInfo.rotationDegrees.toFloat())
                postScale(-1f, 1f, bitmap.width / 2f, bitmap.height / 2f) // Mirror front cam
            }
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            val mpImage = BitmapImageBuilder(rotated).build()
            landmarker.detectAsync(mpImage, System.currentTimeMillis())
            if (rotated !== bitmap) rotated.recycle()
            bitmap.recycle()
        } catch (_: Exception) {
        } finally {
            // Non-negotiable Rule 1: Immediately close frame; never persist or transmit
            imageProxy.close()
        }
    }

    private fun handleResult(result: HandLandmarkerResult) {
        val ts = System.currentTimeMillis()
        val landmarks = result.landmarks().firstOrNull()?.map { lm ->
            LandmarkPoint(lm.x(), lm.y(), lm.z())
        } ?: emptyList()

        val handedness = result.handednesses().firstOrNull()?.firstOrNull()?.categoryName() ?: "Right"
        val frame = LandmarkFrame(timestampMs = ts, handedness = handedness, landmarks = landmarks)

        val newState = stateMachine.processFrame(frame)
        onStateUpdated(newState, stateMachine.smoothedAnchor)
    }

    fun stop() {
        try { cameraProvider?.unbindAll() } catch (_: Exception) {}
        try { handLandmarker?.close() } catch (_: Exception) {}
        try { analysisExecutor?.shutdownNow() } catch (_: Exception) {}
        cameraProvider = null
        handLandmarker = null
        analysisExecutor = null
    }
}
