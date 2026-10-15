package com.example.carromaimassistant

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(28), dp(22), dp(24))
            setBackgroundColor(Color.rgb(246, 247, 252))
        }

        page.addView(TextView(this).apply {
            text = "Carrom Aim Assistant"
            textSize = 25f
            setTextColor(Color.rgb(22, 32, 52))
        })

        page.addView(TextView(this).apply {
            text = "Floating bubble ও aim assistant"
            textSize = 15f
            setTextColor(Color.DKGRAY)
            setPadding(0, dp(8), 0, dp(20))
        })

        page.addView(makeButton("ওভারলে অনুমতি দিন") {
            requestOverlayPermission()
        }, layoutParams(12))

        page.addView(makeButton("Floating Bubble চালু করুন") {
            if (Settings.canDrawOverlays(this)) {
                startService(
                    Intent(this, FloatingBubbleService::class.java)
                )
            } else {
                requestOverlayPermission()
            }
        }, layoutParams(12))

        page.addView(makeButton("Floating Bubble বন্ধ করুন") {
            stopService(
                Intent(this, FloatingBubbleService::class.java)
            )
        }, layoutParams(12))

        page.addView(TextView(this).apply {
            text = """
                ব্যবহার:
                ১. প্রথমে Overlay permission দিন।
                ২. Floating Bubble চালু করুন।
                ৩. বাবল সরিয়ে যেকোনো জায়গায় রাখুন।
                ৪. বাবলে ট্যাপ করে সেটিংস খুলুন।

                নোট: এই সংস্করণে গেমের গুটি শনাক্ত
                অথবা স্বয়ংক্রিয়ভাবে শট নেওয়ার ফিচার
                এখনো বাস্তবায়িত হয়নি।
            """.trimIndent()
            textSize = 14f
            setTextColor(Color.DKGRAY)
            setPadding(0, dp(20), 0, 0)
        })

        setContentView(page)
    }

    private fun requestOverlayPermission() {
        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }
    }

    private fun makeButton(
        label: String,
        action: () -> Unit
    ): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 15f
            setOnClickListener { action() }
        }
    }

    private fun layoutParams(
        topMargin: Int
    ): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(54)
        ).apply {
            this.topMargin = dp(topMargin)
        }
    }
}
