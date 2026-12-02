package com.infinitestudio.chronoapplock.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileOutputStream

/**
 * Captures a silent front-camera intruder photo offline when CAMERA permission is granted.
 */
object IntruderCameraHelper {

    fun captureFrontPhoto(context: Context, onComplete: (String?) -> Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            onComplete(null)
            return
        }

        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        if (cameraManager == null) {
            onComplete(null)
            return
        }

        val frontCameraId = runCatching {
            cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
            }
        }.getOrNull()

        if (frontCameraId == null) {
            onComplete(null)
            return
        }

        val thread = HandlerThread("IntruderCameraThread").apply { start() }
        val handler = Handler(thread.looper)

        fun finish(path: String?, camera: CameraDevice?, reader: ImageReader?) {
            runCatching { camera?.close() }
            runCatching { reader?.close() }
            runCatching { thread.quitSafely() }
            onComplete(path)
        }

        try {
            val imageReader = ImageReader.newInstance(640, 480, ImageFormat.JPEG, 1)
            var activeCamera: CameraDevice? = null

            imageReader.setOnImageAvailableListener({ reader ->
                val image = runCatching { reader.acquireLatestImage() }.getOrNull()
                if (image == null) {
                    finish(null, activeCamera, imageReader)
                    return@setOnImageAvailableListener
                }
                var savedPath: String? = null
                try {
                    val buffer = image.planes[0].buffer
                    val bytes = ByteArray(buffer.remaining())
                    buffer.get(bytes)

                    val dir = File(context.filesDir, "intruders").apply { mkdirs() }
                    val outFile = File(dir, "intruder_${System.currentTimeMillis()}.jpg")
                    FileOutputStream(outFile).use { it.write(bytes) }
                    savedPath = outFile.absolutePath
                } catch (_: Exception) {
                    savedPath = null
                } finally {
                    image.close()
                    finish(savedPath, activeCamera, imageReader)
                }
            }, handler)

            cameraManager.openCamera(frontCameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    activeCamera = camera
                    runCatching {
                        val surface = imageReader.surface
                        val builder = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                            addTarget(surface)
                            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                            set(CaptureRequest.JPEG_ORIENTATION, 270)
                        }
                        @Suppress("DEPRECATION")
                        camera.createCaptureSession(listOf(surface), object : CameraCaptureSession.StateCallback() {
                            override fun onConfigured(session: CameraCaptureSession) {
                                runCatching {
                                    session.capture(builder.build(), null, handler)
                                }.onFailure {
                                    finish(null, camera, imageReader)
                                }
                            }

                            override fun onConfigureFailed(session: CameraCaptureSession) {
                                finish(null, camera, imageReader)
                            }
                        }, handler)
                    }.onFailure {
                        finish(null, camera, imageReader)
                    }
                }

                override fun onDisconnected(camera: CameraDevice) {
                    finish(null, camera, imageReader)
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    finish(null, camera, imageReader)
                }
            }, handler)
        } catch (_: SecurityException) {
            runCatching { thread.quitSafely() }
            onComplete(null)
        } catch (_: Exception) {
            runCatching { thread.quitSafely() }
            onComplete(null)
        }
    }
}
