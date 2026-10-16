/*
 * File: ScreenCaptureService.kt
 * Path: app/src/main/java/com/example/carromaimassistant/ScreenCaptureService.kt
 * Status: আপডেট
 *
 * কাজ:
 * 1. MediaProjection দিয়ে স্ক্রিন ক্যাপচার করা (আসল স্ক্রিন মাপে)
 * 2. startForeground সবসময় সবার আগে ডাকা (দ্বিতীয়বার Start চাপলেও ক্র্যাশ নেই)
 * 3. ফ্রেম প্রতি ~৪০০ms-এ একবার বিশ্লেষণ করা (ল্যাগ ও মেমরি কমাতে)
 * 4. বিশ্লেষণের ফলাফল CarromAnalysisStore-এ জমা দেওয়া
 * 5. স্ক্রিন ঘুরলে ImageReader/VirtualDisplay নতুন মাপে সাজানো
 * 6. বন্ধ করার সময় একবারই cleanup ও একবারই broadcast
 */

package com.example.carromaimassistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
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
import android.os.Looper
import android.os.SystemClock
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
        private const val ANALYSIS_INTERVAL_MS = 400L
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var handlerThread: HandlerThread? = null
    private var captureHandler: Handler? = null

    private var captureWidth = 0
    private var captureHeight = 0
    private var captureDpi = 0

    private var stopped = false

    // নিচের তিনটি শুধু ক্যাপচার থ্রেডে ব্যবহৃত হয়
    private val analyzer = CarromBoardAnalyzer()
    private var frameBitmap: Bitmap? = null
    private var lastAnalysisAt = 0L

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
        // startForegroundService() দিয়ে চালানো হলে সবার আগে startForeground ডাকতেই হবে
        try {
            startCaptureForeground()
        } catch (e: Exception) {
            Log.e(TAG, "Unable to enter foreground.", e)
            stopSelf(startId)
            return START_NOT_STICKY
        }

        // ইতিমধ্যে চালু থাকলে নতুন কিছু করার নেই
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
            stopCapture()
            return START_NOT_STICKY
        }

        try {
            stopped = false

            val manager = getSystemService(
                Context.MEDIA_PROJECTION_SERVICE
            ) as MediaProjectionManager

            val projection = manager.getMediaProjection(resultCode, resultData)
                ?: throw IllegalStateException(
                    "MediaProjection could not be created."
                )
            mediaProjection = projection

            // Android 14+: createVirtualDisplay-এর আগে callback রেজিস্টার করতে হয়
            projection.registerCallback(
                projectionCallback,
                Handler(Looper.getMainLooper())
            )

            startScreenCapture(projection)

            AssistantState.ensureDefaults(this)
            sendBroadcast(
                Intent(ACTION_CAPTURE_STARTED).setPackage(packageName)
            )
            Log.i(TAG, "Screen capture started.")

        } catch (e: Exception) {
            Log.e(TAG, "Unable to start screen capture.", e)
            CarromAnalysisStore.updateError("ক্যাপচার শুরু করা যায়নি।")
            stopCapture()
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
        val size = ScreenUtil.realSize(this)
        captureWidth = size.first
        captureHeight = size.second
        captureDpi = resources.displayMetrics.densityDpi

        require(captureWidth > 0 && captureHeight > 0) {
            "Invalid screen dimensions."
        }

        handlerThread = HandlerThread("CarromScreenCapture").apply {
            start()
        }
        captureHandler = Handler(handlerThread!!.looper)

        val reader = createImageReader(captureWidth, captureHeight)
        imageReader = reader

        virtualDisplay = projection.createVirtualDisplay(
            "CarromAimScreenCapture",
            captureWidth,
            captureHeight,
            captureDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            captureHandler
        ) ?: throw IllegalStateException(
            "Virtual display could not be created."
        )
    }

    private fun createImageReader(width: Int, height: Int): ImageReader {
        val reader = ImageReader.newInstance(
            width,
            height,
            PixelFormat.RGBA_8888,
            2
        )
        reader.setOnImageAvailableListener(
            { r -> onImageAvailable(r) },
            captureHandler
        )
        return reader
    }

    /** ক্যাপচার থ্রেডে প্রতিটি ফ্রেমের জন্য ডাকা হয়। */
    private fun onImageAvailable(reader: ImageReader) {
        var image: Image? = null

        try {
            image = reader.acquireLatestImage() ?: return

            // ফ্রেম অবশ্যই acquire ও close করতে হয়; কিন্তু বিশ্লেষণ থ্রটল করা হয়
            val now = SystemClock.elapsedRealtime()
            if (now - lastAnalysisAt < ANALYSIS_INTERVAL_MS) return
            lastAnalysisAt = now

            val board = AssistantState.board ?: return
            val bitmap = imageToBitmap(image) ?: return

            val result = analyzer.analyze(bitmap, board)
            CarromAnalysisStore.updateResult(result)

        } catch (e: Exception) {
            Log.e(TAG, "Unable to process captured frame.", e)
            CarromAnalysisStore.updateError("ফ্রেম বিশ্লেষণে সমস্যা হয়েছে।")
        } finally {
            image?.close()
        }
    }

    /**
     * Image-কে Bitmap-এ রূপান্তর। ফেরত দেওয়া Bitmap পুনর্ব্যবহার হয়
     * (recycle করা যাবে না) এবং এর প্রস্থ রো-প্যাডিংসহ ছবির প্রস্থের চেয়ে বড় হতে পারে;
     * বোর্ডের অবস্থান সবসময় আসল প্রস্থের ভেতরে, তাই সমস্যা নেই।
     */
    private fun imageToBitmap(image: Image): Bitmap? {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride

        if (pixelStride <= 0) return null

        val rowPadding = rowStride - pixelStride * image.width
        val paddedWidth = image.width + rowPadding / pixelStride

        var bitmap = frameBitmap
        if (bitmap == null ||
            bitmap.width != paddedWidth ||
            bitmap.height != image.height
        ) {
            bitmap = Bitmap.createBitmap(
                paddedWidth,
                image.height,
                Bitmap.Config.ARGB_8888
            )
            frameBitmap = bitmap
        }

        buffer.rewind()
        bitmap.copyPixelsFromBuffer(buffer)
        return bitmap
    }

    /** স্ক্রিন ঘুরলে নতুন মাপে ImageReader ও VirtualDisplay সাজানো। */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)

        if (stopped || mediaProjection == null) return
        val display = virtualDisplay ?: return

        val size = ScreenUtil.realSize(this)
        if (size.first == captureWidth && size.second == captureHeight) return

        try {
            val oldReader = imageReader
            val newReader = createImageReader(size.first, size.second)

            display.resize(size.first, size.second, captureDpi)
            display.setSurface(newReader.surface)

            imageReader = newReader
            captureWidth = size.first
            captureHeight = size.second

            oldReader?.setOnImageAvailableListener(null, null)
            oldReader?.close()
            frameBitmap = null
        } catch (e: Exception) {
            Log.e(TAG, "Unable to adapt capture to new orientation.", e)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Carrom Aim Assistant")
            .setContentText("স্ক্রিন বিশ্লেষণ চলছে")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Screen Capture",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Screen capture status notification"
        }

        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun stopCapture() {
        if (stopped) return
        stopped = true

        try {
            virtualDisplay?.release()
            virtualDisplay = null

            imageReader?.setOnImageAvailableListener(null, null)
            imageReader?.close()
            imageReader = null

            handlerThread?.quitSafely()
            handlerThread = null
            captureHandler = null
            frameBitmap = null

            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
            mediaProjection = null

            sendBroadcast(
                Intent(ACTION_CAPTURE_STOPPED).setPackage(packageName)
            )
            CarromAnalysisStore.clear()
        } catch (e: Exception) {
            Log.e(TAG, "Error while stopping capture.", e)
        } finally {
            try {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } catch (e: Exception) {
                Log.w(TAG, "stopForeground failed.", e)
            }
            stopSelf()
        }
    }

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
