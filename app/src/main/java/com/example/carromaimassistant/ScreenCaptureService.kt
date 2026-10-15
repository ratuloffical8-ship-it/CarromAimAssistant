/*
 * File: ScreenCaptureService.kt
 * Path: app/src/main/java/com/example/carromaimassistant/ScreenCaptureService.kt
 *
 * কাজ:
 * 1. MediaProjection দিয়ে স্ক্রিন ক্যাপচার করা
 * 2. ক্যাপচার করা ছবি Bitmap-এ রূপান্তর করা
 * 3. CarromBoardAnalyzer দিয়ে ছবির বিশ্লেষণ শুরু করা
 */

package com.example.carromaimassistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.Log

class ScreenCaptureService : Service() {

    companion object {
        const val EXTRA_RESULT_CODE = "screen_capture_result_code"
        const val EXTRA_RESULT_DATA = "screen_capture_result_data"

        const val ACTION_CAPTURE_STARTED =
            "com.example.carromaimassistant.CAPTURE_STARTED"

        const val ACTION_CAPTURE_STOPPED =
            "com.example.carromaimassistant.CAPTURE_STOPPED"

        private const val TAG = "ScreenCaptureService"
        private const val CHANNEL_ID = "screen_capture_channel"
        private const val NOTIFICATION_ID = 1001
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var handlerThread: HandlerThread? = null
    private var captureHandler: Handler? = null

    private var isCleaningUp = false

    private val projectionCallback =
        object : MediaProjection.Callback() {
            override fun onStop() {
                Log.i(TAG, "Screen capture stopped by Android or user.")
                stopCapture()
            }
        }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        if (mediaProjection != null) {
            return START_NOT_STICKY
        }

        val resultCode = intent?.getIntExtra(
            EXTRA_RESULT_CODE,
            Int.MIN_VALUE
        ) ?: Int.MIN_VALUE

        val resultData = getResultData(intent)

        if (resultCode == Int.MIN_VALUE || resultData == null) {
            Log.e(TAG, "Screen-capture permission data is missing.")
            stopSelf(startId)
            return START_NOT_STICKY
        }

        try {
            startCaptureForeground()

            val manager = getSystemService(
                Context.MEDIA_PROJECTION_SERVICE
            ) as MediaProjectionManager

            mediaProjection = manager.getMediaProjection(
                resultCode,
                resultData
            )

            val projection = mediaProjection
                ?: throw IllegalStateException(
                    "MediaProjection could not be created."
                )

            projection.registerCallback(
                projectionCallback,
                Handler(mainLooper)
            )

            startScreenCapture(projection)

            sendBroadcast(Intent(ACTION_CAPTURE_STARTED))
            Log.i(TAG, "Screen capture started.")

        } catch (e: Exception) {
            Log.e(TAG, "Unable to start screen capture.", e)
            stopCapture()
            stopSelf(startId)
        }

        return START_NOT_STICKY
    }

    @Suppress("DEPRECATION")
    private fun getResultData(intent: Intent?): Intent? {
        if (intent == null) return null

        return if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(
                EXTRA_RESULT_DATA,
                Intent::class.java
            )
        } else {
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
    }

    private fun startCaptureForeground() {
        val notification = buildNotification()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startScreenCapture(projection: MediaProjection) {
        val metrics = resources.displayMetrics
        val screenWidth = metrics.widthPixels
        val screenHeight = metrics.heightPixels
        val screenDensity = metrics.densityDpi

        require(screenWidth > 0 && screenHeight > 0) {
            "Invalid screen dimensions."
        }

        handlerThread = HandlerThread("CarromScreenCapture").apply {
            start()
        }
        captureHandler = Handler(handlerThread!!.looper)

        imageReader = ImageReader.newInstance(
            screenWidth,
            screenHeight,
            PixelFormat.RGBA_8888,
            2
        )

        imageReader?.setOnImageAvailableListener(
            { reader ->
                var image: Image? = null

                try {
                    image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener

                    val bitmap = imageToBitmap(image)
                    if (bitmap != null) {
                        try {
                            // বিশ্লেষণ চালু করার ভিত্তি।
                            // Analyzer-এর ফলাফল UI-তে দেখানোর সংযোগ আলাদা করে করতে হবে।
                        
                            val analyzer = CarromBoardAnalyzer()
val result = analyzer.analyze(bitmap)
CarromAnalysisStore.updateResult(result)
                        } catch (e: Exception) {
                            Log.e(TAG, "Frame analysis failed.", e)
                        } finally {
                            bitmap.recycle()
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Unable to process captured frame.", e)
                } finally {
                    image?.close()
                }
            },
            captureHandler
        )

        virtualDisplay = projection.createVirtualDisplay(
            "CarromAimScreenCapture",
            screenWidth,
            screenHeight,
            screenDensity,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface,
            null,
            captureHandler
        ) ?: throw IllegalStateException(
            "Virtual display could not be created."
        )
    }

    private fun imageToBitmap(image: Image): Bitmap? {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride

        if (pixelStride <= 0) return null

        val rowPadding = rowStride - pixelStride * image.width
        val paddedWidth = image.width + rowPadding / pixelStride

        val paddedBitmap = Bitmap.createBitmap(
            paddedWidth,
            image.height,
            Bitmap.Config.ARGB_8888
        )

        buffer.rewind()
        paddedBitmap.copyPixelsFromBuffer(buffer)

        val result = Bitmap.createBitmap(
            paddedBitmap,
            0,
            0,
            image.width,
            image.height
        )

        paddedBitmap.recycle()
        return result
    }

    private fun buildNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            android.app.Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            android.app.Notification.Builder(this)
        }

        return builder
            .setContentTitle("Carrom Aim Assistant")
            .setContentText("স্ক্রিন বিশ্লেষণ চলছে")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Screen Capture",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Screen capture status notification"
            }

            val manager = getSystemService(
                NotificationManager::class.java
            )
            manager.createNotificationChannel(channel)
        }
    }

    private fun stopCapture() {
        if (isCleaningUp) return
        isCleaningUp = true

        try {
            virtualDisplay?.release()
            virtualDisplay = null

            imageReader?.setOnImageAvailableListener(null, null)
            imageReader?.close()
            imageReader = null

            handlerThread?.quitSafely()
            handlerThread = null
            captureHandler = null

            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
            mediaProjection = null

            sendBroadcast(Intent(ACTION_CAPTURE_STOPPED))
        } catch (e: Exception) {
            Log.e(TAG, "Error while stopping capture.", e)
        } finally {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            isCleaningUp = false
        }
    }

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
