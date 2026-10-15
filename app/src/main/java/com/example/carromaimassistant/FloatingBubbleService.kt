package com.example.carromaimassistant

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.IBinder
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

class FloatingBubbleService : Service() {

    private lateinit var windowManager: WindowManager
    private var bubble: TextView? = null
    private var panel: View? = null
    private lateinit var bubbleParams: WindowManager.LayoutParams

    private val prefs by lazy {
        getSharedPreferences("assistant_settings", Context.MODE_PRIVATE)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    override fun onCreate() {
        super.onCreate()

        windowManager =
            getSystemService(WINDOW_SERVICE) as WindowManager

        showBubble()
    }

    private fun showBubble() {
        if (bubble != null) return

        bubbleParams = WindowManager.LayoutParams(
            dp(58),
            dp(58),
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(240)
        }

        bubble = TextView(this).apply {
            text = "🎯"
            textSize = 27f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(90, 45, 155))
            elevation = dp(8).toFloat()
            contentDescription = "Open Aim Assistant"

            setOnTouchListener(createDragListener())
            setOnClickListener {
                togglePanel()
            }
        }

        windowManager.addView(bubble, bubbleParams)
    }

    private fun createDragListener() =
        object : View.OnTouchListener {

            private var startX = 0
            private var startY = 0
            private var touchX = 0f
            private var touchY = 0f
            private var moved = false

            override fun onTouch(
                view: View,
                event: MotionEvent
            ): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = bubbleParams.x
                        startY = bubbleParams.y
                        touchX = event.rawX
                        touchY = event.rawY
                        moved = false
                        return true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - touchX).toInt()
                        val dy = (event.rawY - touchY).toInt()

                        if (abs(dx) > dp(4) || abs(dy) > dp(4)) {
                            moved = true
                        }

                        bubbleParams.x = startX + dx
                        bubbleParams.y = startY + dy

                        try {
                            windowManager.updateViewLayout(
                                bubble,
                                bubbleParams
                            )
                        } catch (_: Exception) {
                        }

                        return true
                    }

                    MotionEvent.ACTION_UP -> {
                        if (!moved) view.performClick()
                        return true
                    }
                }

                return false
            }
        }

    private fun togglePanel() {
        if (panel != null) {
            try {
                windowManager.removeView(panel)
            } catch (_: Exception) {
            }
            panel = null
        } else {
            showPanel()
        }
    }

    private fun showPanel() {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setBackgroundColor(Color.rgb(250, 248, 255))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        header.addView(
            TextView(this).apply {
                text = "CARROM ASSIST"
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.rgb(27, 35, 55))
            },
            LinearLayout.LayoutParams(0, dp(44), 1f)
        )

        header.addView(Button(this).apply {
            text = "বন্ধ"
            isAllCaps = false
            setOnClickListener { togglePanel() }
        })

        card.addView(header)

        card.addView(TextView(this).apply {
            text = "সহায়ক সেটিংস"
            textSize = 14f
            setTextColor(Color.DKGRAY)
        })

        addSetting(card, "Aim Guide", "aim", true)
        addSetting(card, "Angle Guide", "angle", true)
        addSetting(card, "Bank Shot Guide", "bank", true)
        addSetting(card, "Auto Assist (পরীক্ষামূলক)", "auto", false)

        card.addView(TextView(this).apply {
            text = """
                দ্রষ্টব্য:
                এই সুইচগুলো সেটিংস সংরক্ষণ করে।
                গেমের স্ক্রিন বিশ্লেষণ, trajectory calculation
                এবং অটো-শট এখনো যুক্ত হয়নি।
            """.trimIndent()
            textSize = 12f
            setTextColor(Color.GRAY)
            setPadding(0, dp(10), 0, dp(10))
        })

        card.addView(Button(this).apply {
            text = "বাবল লুকান"
            isAllCaps = false

            setOnClickListener {
                bubble?.visibility = View.GONE
                togglePanel()

                Toast.makeText(
                    this@FloatingBubbleService,
                    "বাবল লুকানো হয়েছে।",
                    Toast.LENGTH_SHORT
                ).show()
            }
        })

        val scroll = ScrollView(this).apply {
            addView(card)
            isFillViewport = true
        }

        val panelParams = WindowManager.LayoutParams(
            dp(310),
            dp(480),
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        panel = scroll
        windowManager.addView(scroll, panelParams)
    }

    private fun addSetting(
        parent: LinearLayout,
        title: String,
        key: String,
        defaultValue: Boolean
    ) {
        val setting = Switch(this).apply {
            text = title
            textSize = 14f
            setTextColor(Color.rgb(35, 42, 58))
            isChecked = prefs.getBoolean(key, defaultValue)

            setPadding(0, dp(5), 0, dp(5))

            setOnCheckedChangeListener { _, enabled ->
                prefs.edit()
                    .putBoolean(key, enabled)
                    .apply()
            }
        }

        parent.addView(
            setting,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(50)
            )
        )
    }

    override fun onDestroy() {
        try {
            panel?.let { windowManager.removeView(it) }
        } catch (_: Exception) {
        }

        try {
            bubble?.let { windowManager.removeView(it) }
        } catch (_: Exception) {
        }

        panel = null
        bubble = null

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
