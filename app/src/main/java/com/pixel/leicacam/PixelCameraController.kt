package com.pixel.leicacam

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.view.Surface
import kotlin.math.atan

class PixelCameraController(private val context: Context) {

    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val backgroundThread = HandlerThread("PixelCameraThread").apply { start() }
    private val backgroundHandler = Handler(backgroundThread.looper)

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewSurface: Surface? = null
    private var jpegReader: ImageReader? = null
    private var rawReader: ImageReader? = null
    private var latestCaptureResult: TotalCaptureResult? = null

    private val lensToCameraId = mutableMapOf<PixelLens, String>()
    var currentLens: PixelLens = PixelLens.WIDE
        private set
    var currentLook: LeicaLook = LeicaLook.AUTHENTIC

    init {
        discoverPhysicalLenses()
    }

    private fun discoverPhysicalLenses() {
        for (id in cameraManager.cameraIdList) {
            val chars = cameraManager.getCameraCharacteristics(id)
            if (chars.get(CameraCharacteristics.LENS_FACING) != CameraCharacteristics.LENS_FACING_BACK) continue

            val physicalIds = chars.physicalCameraIds
            val candidates = if (physicalIds.isNotEmpty()) physicalIds else setOf(id)

            for (physId in candidates) {
                val pChars = cameraManager.getCameraCharacteristics(physId)
                val focalLengths = pChars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS) ?: continue
                val sensorSize = pChars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE) ?: continue
                val fov = Math.toDegrees(2.0 * atan((sensorSize.width / (2.0 * focalLengths[0])))).toFloat()

                when {
                    fov > 95f -> lensToCameraId.putIfAbsent(PixelLens.ULTRAWIDE, physId)
                    fov in 55f..95f -> lensToCameraId.putIfAbsent(PixelLens.WIDE, physId)
                    fov < 40f -> lensToCameraId.putIfAbsent(PixelLens.TELEPHOTO, physId)
                }
            }
        }
        if (lensToCameraId.isEmpty()) {
            cameraManager.cameraIdList.firstOrNull {
                cameraManager.getCameraCharacteristics(it)
                    .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            }?.let { fallback ->
                lensToCameraId[PixelLens.WIDE] = fallback
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun openLens(lens: PixelLens, surfaceTexture: SurfaceTexture) {
        currentLens = lens
        closeCamera()

        val targetId = lensToCameraId[lens] ?: lensToCameraId[PixelLens.WIDE] ?: return
        val chars = cameraManager.getCameraCharacteristics(targetId)
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return

        val previewSize = map.getOutputSizes(SurfaceTexture::class.java)
            .firstOrNull { it.width == 1920 && it.height == 1440 }
            ?: map.getOutputSizes(SurfaceTexture::class.java).first()

        surfaceTexture.setDefaultBufferSize(previewSize.width, previewSize.height)
        previewSurface = Surface(surfaceTexture)

        val jpegSize = map.getOutputSizes(ImageFormat.JPEG).maxByOrNull { it.width * it.height }!!
        jpegReader = ImageReader.newInstance(jpegSize.width, jpegSize.height, ImageFormat.JPEG, 2).apply {
            setOnImageAvailableListener({ reader ->
                reader.acquireLatestImage()?.use { image ->
                    val buffer = image.planes[0].buffer
                    val bytes = ByteArray(buffer.remaining())
                    buffer.get(bytes)
                    saveProcessedPhoto(bytes)
                }
            }, backgroundHandler)
        }

        val rawSize = map.getOutputSizes(ImageFormat.RAW_SENSOR)?.maxByOrNull { it.width * it.height }
        if (rawSize != null) {
            rawReader = ImageReader.newInstance(rawSize.width, rawSize.height, ImageFormat.RAW_SENSOR, 2).apply {
                setOnImageAvailableListener({ reader ->
                    reader.acquireLatestImage()?.use { image ->
                        latestCaptureResult?.let { result ->
                            saveDng(chars, result, image)
                        }
                    }
                }, backgroundHandler)
            }
        }

        cameraManager.openCamera(targetId, object : CameraDevice.StateCallback() {
            override fun onOpened(camera: CameraDevice) {
                cameraDevice = camera
                createSession(camera)
            }
            override fun onDisconnected(camera: CameraDevice) { camera.close() }
            override fun onError(camera: CameraDevice, error: Int) { camera.close() }
        }, backgroundHandler)
    }

    private fun createSession(camera: CameraDevice) {
        val surfaces = mutableListOf<Surface>()
        previewSurface?.let { surfaces.add(it) }
        jpegReader?.surface?.let { surfaces.add(it) }
        rawReader?.surface?.let { surfaces.add(it) }

        camera.createCaptureSession(surfaces, object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                captureSession = session
                startPreview()
            }
            override fun onConfigureFailed(session: CameraCaptureSession) {}
        }, backgroundHandler)
    }

    private fun startPreview() {
        val camera = cameraDevice ?: return
        val session = captureSession ?: return
        val surface = previewSurface ?: return

        val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
            addTarget(surface)
            set(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_OFF)
            set(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_MINIMAL)
            set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, currentLook.exposureOffset)
            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
        }
        session.setRepeatingRequest(request.build(), null, backgroundHandler)
    }

    fun updateLook(look: LeicaLook) {
        currentLook = look
        startPreview()
    }

    fun takePhoto() {
        val camera = cameraDevice ?: return
        val session = captureSession ?: return

        val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
            jpegReader?.surface?.let { addTarget(it) }
            rawReader?.surface?.let { addTarget(it) }
            set(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_OFF)
            set(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_MINIMAL)
            set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, currentLook.exposureOffset)
            set(CaptureRequest.JPEG_QUALITY, 98.toByte())
        }

        session.capture(request.build(), object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(
                session: CameraCaptureSession,
                request: CaptureRequest,
                result: TotalCaptureResult
            ) {
                latestCaptureResult = result
            }
        }, backgroundHandler)
    }

    private fun saveProcessedPhoto(jpegBytes: ByteArray) {
        val bitmap = android.graphics.BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
            ?: return
        val framed = LeicaFrameProcessor.applyLookAndFrame(
            source = bitmap,
            lens = currentLens,
            look = currentLook,
            captureResult = latestCaptureResult
        )

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "LEICA_P11_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/LeicaPixel")
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return
        context.contentResolver.openOutputStream(uri)?.use { out ->
            framed.compress(android.graphics.Bitmap.CompressFormat.JPEG, 96, out)
        }
    }

    private fun saveDng(
        chars: CameraCharacteristics,
        result: TotalCaptureResult,
        rawImage: android.media.Image
    ) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "LEICA_P11_${System.currentTimeMillis()}.dng")
            put(MediaStore.Images.Media.MIME_TYPE, "image/x-adobe-dng")
            put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/LeicaPixel/RAW")
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return
        context.contentResolver.openOutputStream(uri)?.use { out ->
            DngCreator(chars, result).use { creator ->
                creator.writeImage(out, rawImage)
            }
        }
    }

    fun closeCamera() {
        captureSession?.close()
        captureSession = null
        cameraDevice?.close()
        cameraDevice = null
        jpegReader?.close()
        rawReader?.close()
    }
}
