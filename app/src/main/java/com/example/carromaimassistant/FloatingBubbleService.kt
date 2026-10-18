/*
 * File: FloatingBubbleService.kt
 * Path: app/src/main/java/com/example/carromaimassistant/FloatingBubbleService.kt
 * Status: আপডেট
 *
 * কাজ:
 * 1. টেনে সরানো যায় এমন Floating bubble দেখানো; ট্যাপ করলে control panel খোলে
 *    (bubble-এ আপনার লোগো দেখায় যদি res/drawable বা res/mipmap-এ এই নামগুলোর
 *    কোনো একটি ছবি থাকে: bubble_icon, floating_icon, ic_bubble, bubble,
 *    bubble_logo, ic_floating, app_logo, logo; না থাকলে "CA" লেখা দেখায়)
 * 2. পুরো স্ক্রিনের স্বচ্ছ AimOverlayView (ট্যাচ-পাসথ্রু) যোগ করা
 * 3. Aim / Angle / Bank / Queen / Target ফিল্টার / Detection দেখাও নিয়ন্ত্রণ
 * 4. Screen capture বন্ধ হলে (broadcast) নিজেও বন্ধ হওয়া
 * 5. স্ক্রিন ঘুরলে overlay নতুন মাপে সাজানো
 *
 * নোট: বোর্ড, গুটি ও striker এখন হাতে মেলাতে হয় না; সব অটোমেটিক শনাক্ত হয়।
 */

package com.example.carromaimassistant

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Color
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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.min

class FloatingBubbleService : Service() {

    private lateinit var windowManager: WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var initialized = false
    private var receiverRegistered = false

    private var bubbleView: View? = null
    private var panelView: View? = null
    private var panelStatus: TextView? = null
    private var overlayView: AimOverlayView? = null

    private val refreshRunnable = Runnable { refreshOverlay() }

    private val captureStoppedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            stopSelf()
        }
    }

    private val windowType: Int
        get() = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

    private val bubbleIconNames = listOf(
        "bubble_icon", "floating_icon", "ic_bubble", "bubble",
        "bubble_logo", "ic_floating", "app_logo", "logo"
    )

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

        createOverlay()
        createBubble()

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
    // Bubble
    // ---------------------------------------------------------------

    /** আপনার লোগো ছবির resource id; না পেলে 0। */
    private fun findBubbleIcon(): Int {
        for (name in bubbleIconNames) {
            val inDrawable = resources.getIdentifier(name, "drawable", packageName)
            if (inDrawable != 0) return inDrawable

            val inMipmap = resources.getIdentifier(name, "mipmap", packageName)
            if (inMipmap != 0) return inMipmap
        }
        return 0
    }

    private fun createBubble() {
        if (bubbleView != null) return

        val iconRes = findBubbleIcon()

        val bubble: View = if (iconRes != 0) {
            ImageView(this).apply {
                setImageResource(iconRes)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = "Carrom Assistant"
            }
        } else {
            Button(this).apply {
                text = "CA"
                textSize = 14f
                contentDescription = "Carrom Assistant"
            }
        }

        bubble.setOnClickListener {
            togglePanel()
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

        addSwitch(content, "প্রতিটি গুটির পকেট-লাইন", AssistantState.showCoinGuides) {
            AssistantState.showCoinGuides = it
            AssistantState.notifyChanged()
        }

        addSwitch(content, "Angle ও Power", AssistantState.showAngle) {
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

        addSwitch(content, "Detection দেখাও (হলুদ বৃত্ত = শনাক্ত গুটি)", AssistantState.showDebug) {
            AssistantState.showDebug = it
            AssistantState.notifyChanged()
        }

        addButton(content, "Target: ${AssistantState.targetFilter.label}") { button ->
            AssistantState.targetFilter = AssistantState.targetFilter.next()
            button.text = "Target: ${AssistantState.targetFilter.label}"
            AssistantState.notifyChanged()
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
        createOverlay()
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
