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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import android.graphics.drawable.GradientDrawable
import kotlin.math.abs

class FloatingBubbleService : Service() {

    private lateinit var windowManager: WindowManager
    private var bubble: ImageView? = null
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
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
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

        bubble = ImageView(this).apply {
            // app/src/main/res/drawable/app_logo.png
            setImageResource(R.drawable.app_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Open Carrom Aim Assistant"

            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(90, 45, 155))
            }

            setPadding(dp(4), dp(4), dp(4), dp(4))
            elevation = dp(8).toFloat()
            setOnTouchListener(createDragListener())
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
                                bubble, bubbleParams
                            )
                        } catch (_: Exception) {
                        }
                        return true
                    }

                    MotionEvent.ACTION_UP -> {
                        if (!moved) {
                            view.performClick()
                        }
                        return true
                    }

                    MotionEvent.ACTION_CANCEL -> return true
                }
                return false
            }
        }.let { listener ->
            object : View.OnTouchListener {
                override fun onTouch(
                    view: View,
                    event: MotionEvent
                ): Boolean {
                    val handled = listener.onTouch(view, event)
                    if (event.action == MotionEvent.ACTION_UP &&
                        abs(event.rawX).isFinite()
                    ) {
                        // Click is handled by performClick above.
                    }
                    return handled
                }
            }
        }

    private fun togglePanel() {
        if (panel != null) {
            closePanel()
        } else {
            showPanel()
        }
    }

    private fun closePanel() {
        try {
            panel?.let { windowManager.removeView(it) }
        } catch (_: Exception) {
        }
        panel = null
    }

    private fun showPanel() {
        if (panel != null) return

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.rgb(250, 248, 255))
                cornerRadius = dp(14).toFloat()
            }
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
            setOnClickListener { closePanel() }
        })

        card.addView(header)

        card.addView(TextView(this).apply {
            text = "সহায়ক সেটিংস"
            textSize = 14f
            setTextColor(Color.DKGRAY)
            setPadding(0, dp(8), 0, dp(8))
        })

        addSetting(card, "Aim Guide", "aim", true)
        addSetting(card, "Angle Guide", "angle", true)
        addSetting(card, "Bank Shot Guide", "bank", true)
        addSetting(card, "Auto Assist (পরীক্ষামূলক)", "auto", false)

        card.addView(TextView(this).apply {
            text = """
                অবস্থা:
                সেটিংস সংরক্ষিত হচ্ছে।
                বোর্ডের গুটি শনাক্ত করতে স্ক্রিন বিশ্লেষণ
                এবং অনুমতি প্রয়োজন।
                এই সংস্করণে স্বয়ংক্রিয় শট চালু নেই।
            """.trimIndent()
            textSize = 12f
            setTextColor(Color.GRAY)
            setPadding(0, dp(12), 0, dp(12))
        })

        card.addView(Button(this).apply {
            text = "বাবল লুকান"
            isAllCaps = false
            setOnClickListener {
                closePanel()
                bubble?.visibility = View.GONE
                Toast.makeText(
                    this@FloatingBubbleService,
                    "বাবল লুকানো হয়েছে। অ্যাপ খুলে আবার চালু করুন।",
                    Toast.LENGTH_LONG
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
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        panel = scroll

        try {
            windowManager.addView(scroll, panelParams)
        } catch (e: Exception) {
            panel = null
            Toast.makeText(
                this,
                "Panel খোলা যায়নি: ${e.message ?: "অনুমতি পরীক্ষা করুন"}",
                Toast.LENGTH_SHORT
            ).show()
        }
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
                prefs.edit().putBoolean(key, enabled).apply()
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
        closePanel()

        try {
            bubble?.let { windowManager.removeView(it) }
        } catch (_: Exception) {
        }

        bubble = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
