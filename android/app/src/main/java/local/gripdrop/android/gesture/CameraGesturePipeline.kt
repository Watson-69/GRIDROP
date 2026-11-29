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
    private var lastAnalyzedUptimeMs: Long = 0L
    private var lastHandDetectedUptimeMs: Long = 0L
    private var reusableSrcBitmap: android.graphics.Bitmap? = null
    private var reusableMirroredBitmap: android.graphics.Bitmap? = null
    private var reusableCanvas: android.graphics.Canvas? = null
    private val reusableMatrix = Matrix()
    private var cachedMatrixKey: Long = -1L

    @Volatile
    var lastProcessedFrame: LandmarkFrame? = null
        private set

    fun start(lifecycleOwner: LifecycleOwner) {
        stopped.set(false)
        cpuFallbackAttempted.set(false)
        lastFrameTs.set(0L)
        lastAnalyzedUptimeMs = 0L
        lastHandDetectedUptimeMs = 0L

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
                            Size(320, 240),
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
        val nowUptime = SystemClock.uptimeMillis()
        val handRecentlyActive = (nowUptime - lastHandDetectedUptimeMs) < 1500L
        val minIntervalMs = if (handRecentlyActive) 33L else 80L
        if (lastAnalyzedUptimeMs > 0L && (nowUptime - lastAnalyzedUptimeMs) < minIntervalMs) {
            imageProxy.close()
            return
        }
        lastAnalyzedUptimeMs = nowUptime

        var fallbackBitmap: Bitmap? = null
        try {
            val landmarker = handLandmarker ?: return
            val w = imageProxy.width
            val h = imageProxy.height
            val rot = imageProxy.imageInfo.rotationDegrees

            val plane = imageProxy.planes[0]
            val srcBmp: Bitmap = if (plane.pixelStride == 4 && plane.rowStride == w * 4) {
                val cached = reusableSrcBitmap
                val bmp = if (cached != null && cached.width == w && cached.height == h && !cached.isRecycled) {
                    cached
                } else {
                    cached?.recycle()
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { reusableSrcBitmap = it }
                }
                val buf = plane.buffer
                buf.rewind()
                bmp.copyPixelsFromBuffer(buf)
                bmp
            } else {
                imageProxy.toBitmap().also { fallbackBitmap = it }
            }

            val dstW = if (rot == 90 || rot == 270) h else w
            val dstH = if (rot == 90 || rot == 270) w else h
            val cachedDst = reusableMirroredBitmap
            val dstBmp = if (cachedDst != null && cachedDst.width == dstW && cachedDst.height == dstH && !cachedDst.isRecycled) {
                cachedDst
            } else {
                cachedDst?.recycle()
                Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888).also {
                    reusableMirroredBitmap = it
                    reusableCanvas = android.graphics.Canvas(it)
                    cachedMatrixKey = -1L
                }
            }

            val matrixKey = (w.toLong() shl 32) or (h.toLong() shl 16) or rot.toLong()
            if (cachedMatrixKey != matrixKey) {
                reusableMatrix.reset()
                reusableMatrix.postTranslate(-w / 2f, -h / 2f)
                if (rot != 0) reusableMatrix.postRotate(rot.toFloat())
                reusableMatrix.postScale(-1f, 1f)
                reusableMatrix.postTranslate(dstW / 2f, dstH / 2f)
                cachedMatrixKey = matrixKey
            }

            reusableCanvas?.drawBitmap(srcBmp, reusableMatrix, null)
            val ts = nextMonotonicTimestampMs()
            val mpImage = BitmapImageBuilder(dstBmp).build()
            landmarker.detectAsync(mpImage, ts)
        } catch (t: Throwable) {
            if (activeDelegate == Delegate.GPU && cpuFallbackAttempted.compareAndSet(false, true)) {
                fallbackToCpuAsync()
            } else if (!stopped.get()) {
                onPipelineError("Frame analysis interrupted: ${t.message}")
            }
        } finally {
            if (fallbackBitmap != null && !fallbackBitmap!!.isRecycled) {
                fallbackBitmap!!.recycle()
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

        if (landmarks.isNotEmpty()) {
            lastHandDetectedUptimeMs = SystemClock.uptimeMillis()
        }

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
        reusableCanvas = null
        reusableSrcBitmap?.recycle()
        reusableSrcBitmap = null
        reusableMirroredBitmap?.recycle()
        reusableMirroredBitmap = null
    }
}
