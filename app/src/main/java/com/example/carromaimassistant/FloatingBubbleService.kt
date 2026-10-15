/*
 * File: FloatingBubbleService.kt
 * Path: app/src/main/java/com/example/carromaimassistant/FloatingBubbleService.kt
 *
 * কাজ:
 * 1. Floating bubble ও control panel দেখানো
 * 2. Aim, Angle এবং Bank Shot অপশন নিয়ন্ত্রণ
 * 3. Screen Capture বন্ধ করার ব্যবস্থা
 */

package com.example.carromaimassistant

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class FloatingBubbleService : Service() {

    private lateinit var windowManager: WindowManager
    private var bubbleView: View? = null
    private var panelView: View? = null
    private var guideView: CarromGuideView? = null

    private var showAim = true
    private var showAngle = true
    private var showBank = false

    private val windowType: Int
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    override fun onCreate() {
        super.onCreate()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            !android.provider.Settings.canDrawOverlays(this)
        ) {
            Toast.makeText(
                this,
                "Overlay permission প্রয়োজন",
                Toast.LENGTH_LONG
            ).show()
            stopSelf()
            return
        }

        windowManager = getSystemService(
            Context.WINDOW_SERVICE
        ) as WindowManager

        createBubble()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        return START_NOT_STICKY
    }

    private fun createBubble() {
        if (bubbleView != null) return

        val bubble = Button(this).apply {
            text = "CA"
            textSize = 14f
            contentDescription = "Carrom Assistant"
            setOnClickListener {
                if (panelView == null) {
                    showControlPanel()
                } else {
                    closeControlPanel()
                }
            }
        }

        val params = WindowManager.LayoutParams(
            dp(56),
            dp(56),
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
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
                        return true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - downX).toInt()
                        val dy = (event.rawY - downY).toInt()

                        if (kotlin.math.abs(dx) > dp(4) ||
                            kotlin.math.abs(dy) > dp(4)
                        ) {
                            moved = true
                        }

                        params.x = startX + dx
                        params.y = startY + dy

                        try {
                            windowManager.updateViewLayout(bubble, params)
                        } catch (_: Exception) {
                        }
                        return true
                    }

                    MotionEvent.ACTION_UP -> {
                        if (!moved) {
                            if (panelView == null) {
                                showControlPanel()
                            } else {
                                closeControlPanel()
                            }
                        }
                        return true
                    }
                }
                return false
            }
        })

        windowManager.addView(bubble, params)
        bubbleView = bubble
    }

    private fun showControlPanel() {
        if (panelView != null) return

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(0xFF202938.toInt())
        }

        val heading = TextView(this).apply {
            text = "Carrom Aim Assistant"
            textSize = 18f
            setTextColor(0xFFFFFFFF.toInt())
        }
        root.addView(heading)

        guideView = CarromGuideView(this).apply {
            setGuideOptions(showAim, showAngle, showBank)
        }

        root.addView(
            guideView,
            LinearLayout.LayoutParams(
                dp(280),
                dp(280)
            )
        )

        val aimSwitch = Switch(this).apply {
            text = "Aim Line"
            setTextColor(0xFFFFFFFF.toInt())
            isChecked = showAim
            setOnCheckedChangeListener { _, checked ->
                showAim = checked
                refreshGuide()
            }
        }
        root.addView(aimSwitch)

        val angleSwitch = Switch(this).apply {
            text = "Angle"
            setTextColor(0xFFFFFFFF.toInt())
            isChecked = showAngle
            setOnCheckedChangeListener { _, checked ->
                showAngle = checked
                refreshGuide()
            }
        }
        root.addView(angleSwitch)

        val bankSwitch = Switch(this).apply {
            text = "Bank Shot"
            setTextColor(0xFFFFFFFF.toInt())
            isChecked = showBank
            setOnCheckedChangeListener { _, checked ->
                showBank = checked
                refreshGuide()
            }
        }
        root.addView(bankSwitch)

        val stopCaptureButton = Button(this).apply {
            text = "Stop Screen Capture"
            setOnClickListener {
                stopService(
                    Intent(
                        this@FloatingBubbleService,
                        ScreenCaptureService::class.java
                    )
                )
                closeControlPanel()
                Toast.makeText(
                    this@FloatingBubbleService,
                    "Screen capture বন্ধ করার অনুরোধ পাঠানো হয়েছে",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        root.addView(stopCaptureButton)

        val closeButton = Button(this).apply {
            text = "Close Panel"
            setOnClickListener {
                closeControlPanel()
            }
        }
        root.addView(closeButton)

        val params = WindowManager.LayoutParams(
            dp(310),
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(100)
        }

        try {
            windowManager.addView(root, params)
            panelView = root
        } catch (e: Exception) {
            guideView = null
            Toast.makeText(
                this,
                "Panel দেখানো যায়নি: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun refreshGuide() {
        guideView?.setGuideOptions(
            showAim,
            showAngle,
            showBank
        )
    }

    private fun closeControlPanel() {
        panelView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }

        panelView = null
        guideView = null
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    override fun onDestroy() {
        closeControlPanel()

        bubbleView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }

        bubbleView = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
