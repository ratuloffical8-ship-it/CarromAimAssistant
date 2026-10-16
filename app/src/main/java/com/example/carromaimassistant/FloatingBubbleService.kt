/*
 * File: FloatingBubbleService.kt
 * Path: app/src/main/java/com/example/carromaimassistant/FloatingBubbleService.kt
 * Status: আপডেট
 *
 * কাজ:
 * 1. টেনে সরানো যায় এমন Floating bubble ("CA") দেখানো; ট্যাপ করলে control panel
 * 2. পুরো স্ক্রিনের স্বচ্ছ AimOverlayView (ট্যাচ-পাসথ্রু) যোগ করা
 * 3. ছোট টেনে-সরানো handle: Striker (S), বোর্ডের বাম-ওপর (TL) ও ডান-নিচ (BR)
 *    - TL টানলে পুরো বোর্ড ফ্রেম সরে, BR টানলে ফ্রেমের মাপ বদলায় (বর্গাকার থাকে)
 * 4. Aim / Angle / Bank / Queen / Target ফিল্টার / Calibrate নিয়ন্ত্রণ
 * 5. Screen capture বন্ধ হলে (broadcast) নিজেও বন্ধ হওয়া
 * 6. স্ক্রিন ঘুরলে overlay ও handle নতুন মাপে সাজানো
 */

package com.example.carromaimassistant

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.min

/** টেনে সরানোর ছোট বৃত্তাকার handle-এর চেহারা। */
private class HandleView(
    context: Context,
    private val label: String,
    private val color: Int
) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val d = resources.displayMetrics.density
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f - 3f * d

        paint.style = Paint.Style.FILL
        paint.color = Color.argb(40, Color.red(color), Color.green(color), Color.blue(color))
        canvas.drawCircle(cx, cy, r, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f * d
        paint.color = color
        canvas.drawCircle(cx, cy, r, paint)

        paint.strokeWidth = 1f * d
        canvas.drawLine(cx - r * 0.6f, cy, cx + r * 0.6f, cy, paint)
        canvas.drawLine(cx, cy - r * 0.6f, cx, cy + r * 0.6f, paint)

        paint.style = Paint.Style.FILL
        paint.textSize = 11f * d
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText(label, cx, cy - r * 0.55f, paint)
    }
}

class FloatingBubbleService : Service() {

    private class HandleWindow(
        val view: View,
        val params: WindowManager.LayoutParams
    )

    private lateinit var windowManager: WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var initialized = false
    private var receiverRegistered = false
    private var calibrating = false

    private var bubbleView: View? = null
    private var panelView: View? = null
    private var panelStatus: TextView? = null
    private var overlayView: AimOverlayView? = null
    private var strikerHandle: HandleWindow? = null
    private var topLeftHandle: HandleWindow? = null
    private var bottomRightHandle: HandleWindow? = null

    private val refreshRunnable = Runnable { refreshOverlay() }

    private val captureStoppedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            stopSelf()
        }
    }

    private val windowType: Int
        get() = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

    override fun onCreate() {
        super.onCreate()

        windowManager = getSystemService(
            Context.WINDOW_SERVICE
        ) as WindowManager

        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(
                this,
                "Overlay permission প্রয়োজন",
                Toast.LENGTH_LONG
            ).show()
            stopSelf()
            return
        }

        AssistantState.ensureDefaults(this)

        createOverlay()
        createBubble()
        createStrikerHandle()

        AssistantState.onChanged = { scheduleRefresh() }
        CarromAnalysisStore.listener = { scheduleRefresh() }

        registerCaptureStoppedReceiver()
        initialized = true
        scheduleRefresh()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        return START_NOT_STICKY
    }

    // ---------------------------------------------------------------
    // Refresh
    // ---------------------------------------------------------------

    private fun scheduleRefresh() {
        mainHandler.removeCallbacks(refreshRunnable)
        mainHandler.post(refreshRunnable)
    }

    private fun refreshOverlay() {
        overlayView?.refresh()
        panelStatus?.text = statusLine()
    }

    private fun statusLine(): String {
        val error = CarromAnalysisStore.getLatestError()
        if (error != null) return error
        val result = CarromAnalysisStore.getLatestResult()
            ?: return "বিশ্লেষণের অপেক্ষায়…"
        return result.message
    }

    private fun registerCaptureStoppedReceiver() {
        val filter = IntentFilter(ScreenCaptureService.ACTION_CAPTURE_STOPPED)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(
                captureStoppedReceiver,
                filter,
                Context.RECEIVER_NOT_EXPORTED
            )
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(captureStoppedReceiver, filter)
        }
        receiverRegistered = true
    }

    // ---------------------------------------------------------------
    // Window helpers
    // ---------------------------------------------------------------

    private fun newParams(
        width: Int,
        height: Int,
        touchable: Boolean
    ): WindowManager.LayoutParams {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

        if (!touchable) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }

        return WindowManager.LayoutParams(
            width,
            height,
            windowType,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
    }

    private fun createOverlay() {
        if (overlayView != null) return

        val size = ScreenUtil.realSize(this)
        val view = AimOverlayView(this)
        view.showFrame = calibrating

        val params = newParams(size.first, size.second, false).apply {
            x = 0
            y = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        try {
            windowManager.addView(view, params)
            overlayView = view
            view.refresh()
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Overlay দেখানো যায়নি: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun removeOverlay() {
        overlayView?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {
                // ইতিমধ্যে সরানো হয়ে গেছে
            }
        }
        overlayView = null
    }

    // ---------------------------------------------------------------
    // Handles (Striker / বোর্ডের কোণ)
    // ---------------------------------------------------------------

    private fun addHandle(
        label: String,
        color: Int,
        cx: Float,
        cy: Float,
        onDrag: (Float, Float) -> Unit
    ): HandleWindow? {
        val size = dp(48)
        val view = HandleView(this, label, color)

        val params = newParams(size, size, true).apply {
            x = (cx - size / 2f).toInt()
            y = (cy - size / 2f).toInt()
        }

        view.setOnTouchListener(object : View.OnTouchListener {
            private var downX = 0f
            private var downY = 0f
            private var startX = 0
            private var startY = 0

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX
                        downY = event.rawY
                        startX = params.x
                        startY = params.y
                    }

                    MotionEvent.ACTION_MOVE -> {
                        params.x = startX + (event.rawX - downX).toInt()
                        params.y = startY + (event.rawY - downY).toInt()
                        try {
                            windowManager.updateViewLayout(v, params)
                        } catch (e: Exception) {
                            // view সরে গেছে
                        }
                        onDrag(
                            params.x + size / 2f,
                            params.y + size / 2f
                        )
                    }
                }
                return true
            }
        })

        return try {
            windowManager.addView(view, params)
            HandleWindow(view, params)
        } catch (e: Exception) {
            null
        }
    }

    private fun removeHandle(handle: HandleWindow?) {
        if (handle == null) return
        try {
            windowManager.removeView(handle.view)
        } catch (e: Exception) {
            // ইতিমধ্যে সরানো হয়ে গেছে
        }
    }

    private fun moveHandle(handle: HandleWindow?, cx: Float, cy: Float) {
        if (handle == null) return
        handle.params.x = (cx - handle.params.width / 2f).toInt()
        handle.params.y = (cy - handle.params.height / 2f).toInt()
        try {
            windowManager.updateViewLayout(handle.view, handle.params)
        } catch (e: Exception) {
            // view সরে গেছে
        }
    }

    private fun createStrikerHandle() {
        if (strikerHandle != null) return
        val s = AssistantState.striker ?: return

        strikerHandle = addHandle(
            "S",
            Color.rgb(255, 193, 7),
            s.x,
            s.y
        ) { cx, cy ->
            AssistantState.updateStriker(cx, cy)
        }
    }

    private fun createBoardHandles() {
        val b = AssistantState.board ?: return
        val handleColor = Color.rgb(64, 196, 255)

        if (topLeftHandle == null) {
            topLeftHandle = addHandle("TL", handleColor, b.left, b.top) { cx, cy ->
                val cur = AssistantState.board
                if (cur != null) {
                    AssistantState.updateBoard(cx, cy, cur.side)
                    syncBoardHandles()
                }
            }
        }

        if (bottomRightHandle == null) {
            bottomRightHandle = addHandle("BR", handleColor, b.right, b.bottom) { cx, cy ->
                val cur = AssistantState.board
                if (cur != null) {
                    val side = (((cx - cur.left) + (cy - cur.top)) / 2f)
                        .coerceAtLeast(Board.MIN_SIDE)
                    AssistantState.updateBoard(cur.left, cur.top, side)
                    syncBoardHandles()
                }
            }
        }
    }

    private fun removeBoardHandles() {
        removeHandle(topLeftHandle)
        removeHandle(bottomRightHandle)
        topLeftHandle = null
        bottomRightHandle = null
    }

    /** বোর্ড বদলালে TL/BR handle-এর অবস্থান ফ্রেমের কোণে বসানো। */
    private fun syncBoardHandles() {
        val b = AssistantState.board ?: return
        moveHandle(topLeftHandle, b.left, b.top)
        moveHandle(bottomRightHandle, b.right, b.bottom)
    }

    private fun syncAllHandles() {
        val s = AssistantState.striker
        if (s != null) moveHandle(strikerHandle, s.x, s.y)
        syncBoardHandles()
    }

    private fun setCalibrating(on: Boolean) {
        calibrating = on
        overlayView?.showFrame = on

        if (on) {
            createBoardHandles()
        } else {
            removeBoardHandles()
        }
    }

    // ---------------------------------------------------------------
    // Bubble
    // ---------------------------------------------------------------

    private fun createBubble() {
        if (bubbleView != null) return

        val bubble = Button(this).apply {
            text = "CA"
            textSize = 14f
            contentDescription = "Carrom Assistant"
            setOnClickListener {
                togglePanel()
            }
        }

        val params = newParams(dp(56), dp(56), true).apply {
            x = dp(20)
            y = dp(180)
        }

        bubble.setOnTouchListener(object : View.OnTouchListener {
            private var downX = 0f
            private var downY = 0f
            private var startX = 0
            private var startY = 0
            private var moved = false

            override fun onTouch(view: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX
                        downY = event.rawY
                        startX = params.x
                        startY = params.y
                        moved = false
                    }

                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - downX).toInt()
                        val dy = (event.rawY - downY).toInt()

                        if (abs(dx) > dp(4) || abs(dy) > dp(4)) {
                            moved = true
                        }

                        params.x = startX + dx
                        params.y = startY + dy

                        try {
                            windowManager.updateViewLayout(bubble, params)
                        } catch (e: Exception) {
                            // view সরে গেছে
                        }
                    }

                    MotionEvent.ACTION_UP -> {
                        if (!moved) {
                            view.performClick()
                        }
                    }
                }
                return true
            }
        })

        try {
            windowManager.addView(bubble, params)
            bubbleView = bubble
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Bubble দেখানো যায়নি: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun togglePanel() {
        if (panelView == null) {
            showControlPanel()
        } else {
            closeControlPanel()
        }
    }

    // ---------------------------------------------------------------
    // Control panel
    // ---------------------------------------------------------------

    private fun addSwitch(
        parent: LinearLayout,
        label: String,
        initial: Boolean,
        onChange: (Boolean) -> Unit
    ) {
        val sw = Switch(this).apply {
            text = label
            setTextColor(Color.WHITE)
            isChecked = initial
            setOnCheckedChangeListener { _, checked ->
                onChange(checked)
            }
        }
        parent.addView(sw)
    }

    private fun addButton(
        parent: LinearLayout,
        label: String,
        onClick: (Button) -> Unit
    ) {
        val button = Button(this).apply {
            text = label
        }
        button.setOnClickListener { onClick(button) }
        parent.addView(button)
    }

    private fun showControlPanel() {
        if (panelView != null) return

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(0xFF202938.toInt())
        }

        content.addView(TextView(this).apply {
            text = "Carrom Aim Assistant"
            textSize = 18f
            setTextColor(Color.WHITE)
        })

        val status = TextView(this).apply {
            text = statusLine()
            textSize = 13f
            setTextColor(Color.rgb(255, 235, 59))
            setPadding(0, dp(6), 0, dp(6))
        }
        content.addView(status)
        panelStatus = status

        addSwitch(content, "Aim Line", AssistantState.showAim) {
            AssistantState.showAim = it
            AssistantState.notifyChanged()
        }

        addSwitch(content, "Angle", AssistantState.showAngle) {
            AssistantState.showAngle = it
            AssistantState.notifyChanged()
        }

        addSwitch(content, "Bank Shot", AssistantState.showBank) {
            AssistantState.showBank = it
            AssistantState.notifyChanged()
        }

        addSwitch(content, "Queen (লাল গুটি) ধরো", AssistantState.includeQueen) {
            AssistantState.includeQueen = it
            AssistantState.notifyChanged()
        }

        addSwitch(content, "Calibrate (বোর্ড মিলান)", calibrating) {
            setCalibrating(it)
        }

        addButton(content, "Target: ${AssistantState.targetFilter.label}") { button ->
            AssistantState.targetFilter = AssistantState.targetFilter.next()
            button.text = "Target: ${AssistantState.targetFilter.label}"
            AssistantState.notifyChanged()
        }

        addButton(content, "Reset Position") {
            AssistantState.resetCalibration(this)
            syncAllHandles()
        }

        addButton(content, "Stop Assistant") {
            stopService(Intent(this, ScreenCaptureService::class.java))
            Toast.makeText(
                this,
                "Assistant বন্ধ করা হচ্ছে",
                Toast.LENGTH_SHORT
            ).show()
            stopSelf()
        }

        addButton(content, "Close Panel") {
            closeControlPanel()
        }

        val scroll = ScrollView(this).apply {
            addView(content)
        }

        val screenHeight = ScreenUtil.realSize(this).second
        val panelHeight = min(dp(520), (screenHeight * 0.8f).toInt())

        val params = newParams(dp(300), panelHeight, true).apply {
            x = dp(16)
            y = dp(100)
        }

        try {
            windowManager.addView(scroll, params)
            panelView = scroll
        } catch (e: Exception) {
            panelStatus = null
            Toast.makeText(
                this,
                "Panel দেখানো যায়নি: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun closeControlPanel() {
        panelView?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {
                // ইতিমধ্যে সরানো হয়ে গেছে
            }
        }

        panelView = null
        panelStatus = null
    }

    // ---------------------------------------------------------------
    // Rotation
    // ---------------------------------------------------------------

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!initialized) return

        closeControlPanel()
        removeOverlay()
        removeHandle(strikerHandle)
        strikerHandle = null
        removeBoardHandles()

        AssistantState.resetCalibration(this)

        createOverlay()
        createStrikerHandle()
        if (calibrating) createBoardHandles()

        scheduleRefresh()
    }

    // ---------------------------------------------------------------
    // Utils & lifecycle
    // ---------------------------------------------------------------

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    override fun onDestroy() {
        AssistantState.onChanged = null
        CarromAnalysisStore.listener = null
        mainHandler.removeCallbacksAndMessages(null)

        if (receiverRegistered) {
            try {
                unregisterReceiver(captureStoppedReceiver)
            } catch (e: Exception) {
                // ইতিমধ্যে আনরেজিস্টার হয়েছে
            }
            receiverRegistered = false
        }

        closeControlPanel()
        removeOverlay()
        removeHandle(strikerHandle)
        strikerHandle = null
        removeBoardHandles()

        bubbleView?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {
                // ইতিমধ্যে সরানো হয়ে গেছে
            }
        }
        bubbleView = null

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
