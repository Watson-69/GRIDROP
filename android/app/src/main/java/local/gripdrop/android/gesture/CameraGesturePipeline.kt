package local.gripdrop.android.gesture

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * On-device CameraX -> MediaPipe HandLandmarker (GPU with automatic CPU fallback) pipeline.
 * Outputs pure LandmarkFrame objects into GestureStateMachine; raw frames are
 * immediately recycled/closed and never logged, saved, or transmitted.
 */
class CameraGesturePipeline(
    private val context: Context,
    private val stateMachine: GestureStateMachine,
    private val onStateUpdated: (GestureState, LandmarkPoint, RecognizedPose) -> Unit,
    private val onPipelineError: (String) -> Unit
) {
    @Volatile
    private var handLandmarker: HandLandmarker? = null

    @Volatile
    private var activeDelegate: Delegate = Delegate.GPU

    private var cameraProvider: ProcessCameraProvider? = null
    private var analysisExecutor: ExecutorService? = null
    private val stopped = AtomicBoolean(false)
    private val cpuFallbackAttempted = AtomicBoolean(false)
    private val lastFrameTs = AtomicLong(0L)

    @Volatile
    var lastProcessedFrame: LandmarkFrame? = null
        private set

    fun start(lifecycleOwner: LifecycleOwner) {
        stopped.set(false)
        cpuFallbackAttempted.set(false)
        lastFrameTs.set(0L)

        val executor = Executors.newSingleThreadExecutor()
        analysisExecutor = executor

        // Initialize HandLandmarker on worker thread so UI startup stays instant
        executor.execute {
            if (stopped.get()) return@execute
            try {
                initLandmarker()
            } catch (t: Throwable) {
                onPipelineError("HandLandmarker init unavailable: ${t.message}. Buttons & Debug Replay remain active.")
                return@execute
            }

            ContextCompat.getMainExecutor(context).execute {
                if (stopped.get()) return@execute
                bindFrontCamera(lifecycleOwner, executor)
            }
        }
    }

    private fun bindFrontCamera(lifecycleOwner: LifecycleOwner, executor: ExecutorService) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            if (stopped.get()) return@addListener
            try {
                val provider = cameraProviderFuture.get()
                cameraProvider = provider

                val cameraSelector = if (provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    onPipelineError("Front-facing selfie camera unavailable on this device.")
                    return@addListener
                }

                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(480, 360),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    )
                    .build()

                val imageAnalysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .build()

                imageAnalysis.setAnalyzer(executor) { imageProxy ->
                    processImageProxy(imageProxy)
                }

                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, cameraSelector, imageAnalysis)
            } catch (e: Exception) {
                onPipelineError("CameraX bind failed: ${e.message}")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun buildOptions(delegate: Delegate): HandLandmarker.HandLandmarkerOptions {
        val modelAsset = "hand_landmarker.task"
        context.assets.open(modelAsset).close()

        return HandLandmarker.HandLandmarkerOptions.builder()
            .setBaseOptions(
                BaseOptions.builder()
                    .setModelAssetPath(modelAsset)
                    .setDelegate(delegate)
                    .build()
            )
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setNumHands(1)
            .setMinHandDetectionConfidence(0.45f)
            .setMinHandPresenceConfidence(0.45f)
            .setMinTrackingConfidence(0.45f)
            .setResultListener { result, _ -> handleResult(result) }
            .setErrorListener { err ->
                if (activeDelegate == Delegate.GPU && cpuFallbackAttempted.compareAndSet(false, true)) {
                    fallbackToCpuAsync()
                } else {
                    onPipelineError(err.message ?: "MediaPipe hand tracking error")
                }
            }
            .build()
    }

    private fun initLandmarker() {
        try {
            activeDelegate = Delegate.GPU
            handLandmarker = HandLandmarker.createFromOptions(context, buildOptions(Delegate.GPU))
        } catch (_: Throwable) {
            activeDelegate = Delegate.CPU
            cpuFallbackAttempted.set(true)
            handLandmarker = HandLandmarker.createFromOptions(context, buildOptions(Delegate.CPU))
        }
    }

    private fun fallbackToCpuAsync() {
        val executor = analysisExecutor ?: return
        if (stopped.get()) return
        executor.execute {
            if (stopped.get()) return@execute
            try {
                handLandmarker?.close()
                activeDelegate = Delegate.CPU
                handLandmarker = HandLandmarker.createFromOptions(context, buildOptions(Delegate.CPU))
            } catch (t: Throwable) {
                onPipelineError("MediaPipe CPU fallback failed: ${t.message}")
            }
        }
    }

    private fun processImageProxy(imageProxy: ImageProxy) {
        if (stopped.get()) {
            imageProxy.close()
            return
        }
        var bitmap: Bitmap? = null
        var uprightMirrored: Bitmap? = null
        try {
            val landmarker = handLandmarker ?: return
            bitmap = imageProxy.toBitmap()
            val rot = imageProxy.imageInfo.rotationDegrees.toFloat()
            val matrix = Matrix().apply {
                if (rot != 0f) postRotate(rot)
                postScale(-1f, 1f)
            }
            uprightMirrored = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, false)
            val ts = nextMonotonicTimestampMs()
            val mpImage = BitmapImageBuilder(uprightMirrored).build()
            landmarker.detectAsync(mpImage, ts)
        } catch (t: Throwable) {
            if (activeDelegate == Delegate.GPU && cpuFallbackAttempted.compareAndSet(false, true)) {
                fallbackToCpuAsync()
            } else if (!stopped.get()) {
                onPipelineError("Frame analysis interrupted: ${t.message}")
            }
        } finally {
            if (uprightMirrored != null && uprightMirrored !== bitmap && !uprightMirrored.isRecycled) {
                uprightMirrored.recycle()
            }
            if (bitmap != null && !bitmap.isRecycled) {
                bitmap.recycle()
            }
            // Non-negotiable Rule 1: Immediately close frame; never persist or transmit
            imageProxy.close()
        }
    }

    private fun nextMonotonicTimestampMs(): Long {
        while (true) {
            val prev = lastFrameTs.get()
            val next = maxOf(SystemClock.uptimeMillis(), prev + 1L)
            if (lastFrameTs.compareAndSet(prev, next)) return next
        }
    }

    private fun handleResult(result: HandLandmarkerResult) {
        if (stopped.get()) return
        val ts = maxOf(result.timestampMs(), 1L)
        val landmarks = result.landmarks().firstOrNull()?.map { lm ->
            LandmarkPoint(lm.x(), lm.y(), lm.z())
        } ?: emptyList()

        val handedness = result.handednesses().firstOrNull()?.firstOrNull()?.categoryName() ?: "Right"
        val frame = LandmarkFrame(timestampMs = ts, handedness = handedness, landmarks = landmarks)
        lastProcessedFrame = frame

        val newState = stateMachine.processFrame(frame, isMirroredSelfie = true)
        onStateUpdated(newState, stateMachine.smoothedAnchor, stateMachine.currentPose)
    }

    fun stop() {
        stopped.set(true)
        try {
            cameraProvider?.unbindAll()
        } catch (_: Exception) {
        }
        try {
            handLandmarker?.close()
        } catch (_: Exception) {
        }
        handLandmarker = null
        cameraProvider = null
        try {
            analysisExecutor?.shutdownNow()
        } catch (_: Exception) {
        }
        analysisExecutor = null
    }
}
