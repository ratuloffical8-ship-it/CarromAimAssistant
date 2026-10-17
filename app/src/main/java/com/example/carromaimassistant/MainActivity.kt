/*
 * File: MainActivity.kt
 * Path: app/src/main/java/com/example/carromaimassistant/MainActivity.kt
 * Status: আপডেট
 *
 * কাজ:
 * - Overlay permission যাচাই
 * - Android 13+ এ নোটিফিকেশন permission চাওয়া
 * - Screen capture permission নেওয়া (বোর্ড/গুটি/striker এখন অটোমেটিক শনাক্ত হয়)
 * - ScreenCaptureService ও FloatingBubbleService চালু করা
 * - সব সার্ভিস বন্ধ করা
 * - ব্যবহারের ধাপ দেখানো
 */

package com.example.carromaimassistant

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    companion object {
        private const val REQUEST_SCREEN_CAPTURE = 2001
        private const val REQUEST_OVERLAY_PERMISSION = 2002
        private const val REQUEST_NOTIFICATIONS = 2003
    }

    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createUI()
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun createUI() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(32), dp(16), dp(32))
        }

        val title = TextView(this).apply {
            text = "Carrom Aim Assistant"
            textSize = 24f
            gravity = Gravity.CENTER
        }

        statusText = TextView(this).apply {
            text = "Status: Ready"
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(16))
        }

        val startButton = Button(this).apply {
            text = "Start Assistant"
            setOnClickListener {
                checkOverlayPermission()
            }
        }

        val stopButton = Button(this).apply {
            text = "Stop Assistant"
            setOnClickListener {
                stopAssistant()
            }
        }

        val help = TextView(this).apply {
            text = "ব্যবহারের ধাপ:\n" +
                "১. Start চাপুন ও অনুমতিগুলো দিন; অ্যাপ নিজে ব্যাকগ্রাউন্ডে যাবে।\n" +
                "২. Carrom Pool-এর ম্যাচ খুলুন। বোর্ড, গুটি, striker ও আপনার রঙ " +
                "(সাদা/কালো) নিজে শনাক্ত হবে; কিছু মেলাতে হবে না।\n" +
                "৩. আপনার পালায় striker নিচের লাইনে থাকলে সেরা শটের লাইন, " +
                "Aim angle, Cut angle ও আনুমানিক Power % দেখাবে।\n" +
                "৪. CA বাবলে ট্যাপ করে Aim, Angle, Bank, Queen ও Target বদলান। " +
                "ভুল শনাক্ত হলে \"Detection দেখাও\" চালু করে দেখুন।\n\n" +
                "নোট: Power % শুধু আনুমানিক; spin হিসাব করা হয় না।"
            textSize = 14f
            setPadding(0, dp(24), 0, 0)
        }

        val matchWidth = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )

        root.addView(title, matchWidth)
        root.addView(statusText, matchWidth)
        root.addView(startButton, matchWidth)
        root.addView(stopButton, matchWidth)
        root.addView(help, matchWidth)

        val scroll = ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)
    }

    private fun checkOverlayPermission() {
        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )

            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_OVERLAY_PERMISSION)
            return
        }

        requestNotificationPermissionThenCapture()
    }

    private fun requestNotificationPermissionThenCapture() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQUEST_NOTIFICATIONS
            )
            return
        }

        requestScreenCapturePermission()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)

        if (requestCode == REQUEST_NOTIFICATIONS) {
            // নোটিফিকেশন অনুমতি না দিলেও সার্ভিস চলবে; শুধু নোটিফিকেশন দেখা যাবে না
            requestScreenCapturePermission()
        }
    }

    private fun requestScreenCapturePermission() {
        val manager = getSystemService(
            Context.MEDIA_PROJECTION_SERVICE
        ) as MediaProjectionManager

        @Suppress("DEPRECATION")
        startActivityForResult(
            manager.createScreenCaptureIntent(),
            REQUEST_SCREEN_CAPTURE
        )
    }

    @Deprecated("Uses activity result callback for compatibility")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        when (requestCode) {
            REQUEST_OVERLAY_PERMISSION -> {
                if (Settings.canDrawOverlays(this)) {
                    requestNotificationPermissionThenCapture()
                } else {
                    updateStatus("Overlay permission denied")
                    showMessage("Overlay permission চালু করতে হবে")
                }
            }

            REQUEST_SCREEN_CAPTURE -> {
                if (resultCode == RESULT_OK && data != null) {
                    startAssistantServices(resultCode, data)
                } else {
                    updateStatus("Screen capture permission denied")
                    showMessage("Screen capture অনুমতি দেওয়া হয়নি")
                }
            }
        }
    }

    private fun startAssistantServices(
        resultCode: Int,
        resultData: Intent
    ) {
        try {
            CarromAnalysisStore.clear()

            val captureIntent = Intent(
                this,
                ScreenCaptureService::class.java
            ).apply {
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
                putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, resultData)
            }

            startForegroundService(captureIntent)
            startService(Intent(this, FloatingBubbleService::class.java))

            updateStatus("Assistant started")
            showMessage("Assistant চালু হয়েছে; এখন গেম খুলুন")

            // অ্যাপ ব্যাকগ্রাউন্ডে পাঠানো, যাতে ব্যবহারকারী গেমে যেতে পারেন
            moveTaskToBack(true)

        } catch (e: Exception) {
            updateStatus("Could not start assistant")
            showMessage("ত্রুটি: ${e.message ?: "Unknown error"}")
        }
    }

    private fun stopAssistant() {
        stopService(Intent(this, ScreenCaptureService::class.java))
        stopService(Intent(this, FloatingBubbleService::class.java))
        CarromAnalysisStore.clear()

        updateStatus("Assistant stopped")
        showMessage("Assistant বন্ধ করা হয়েছে")
    }

    private fun updateStatus(message: String) {
        statusText.text = "Status: $message"
    }

    private fun showMessage(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }
}
