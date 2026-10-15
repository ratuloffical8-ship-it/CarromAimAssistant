/*
 * File: MainActivity.kt
 * Path: app/src/main/java/com/example/carromaimassistant/MainActivity.kt
 *
 * কাজ:
 * - Overlay permission যাচাই
 * - Screen capture permission নেওয়া
 * - ScreenCaptureService ও FloatingBubbleService চালু করা
 * - সব সার্ভিস বন্ধ করা
 */

package com.example.carromaimassistant

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    companion object {
        private const val REQUEST_SCREEN_CAPTURE = 2001
        private const val REQUEST_OVERLAY_PERMISSION = 2002
    }

    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createUI()
    }

    private fun createUI() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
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
            setPadding(0, 24, 0, 24)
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

        root.addView(
            title,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        root.addView(
            statusText,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        root.addView(
            startButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        root.addView(
            stopButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        setContentView(root)
    }

    private fun checkOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            !Settings.canDrawOverlays(this)
        ) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )

            @Suppress("DEPRECATION")
            startActivityForResult(
                intent,
                REQUEST_OVERLAY_PERMISSION
            )
            return
        }

        requestScreenCapturePermission()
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
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
                    Settings.canDrawOverlays(this)
                ) {
                    requestScreenCapturePermission()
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
                    showMessage("Screen capture অনুমতি দেওয়া হয়নি")
                }
            }
        }
    }

    private fun startAssistantServices(
        resultCode: Int,
        resultData: Intent
    ) {
        try {
            val captureIntent = Intent(
                this,
                ScreenCaptureService::class.java
            ).apply {
                putExtra(
                    ScreenCaptureService.EXTRA_RESULT_CODE,
                    resultCode
                )
                putExtra(
                    ScreenCaptureService.EXTRA_RESULT_DATA,
                    resultData
                )
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(captureIntent)
            } else {
                startService(captureIntent)
            }

            startService(
                Intent(this, FloatingBubbleService::class.java)
            )

            updateStatus("Assistant start requested")
            showMessage("Assistant চালু করার অনুরোধ পাঠানো হয়েছে")

        } catch (e: Exception) {
            updateStatus("Could not start assistant")
            showMessage("ত্রুটি: ${e.message ?: "Unknown error"}")
        }
    }

    private fun stopAssistant() {
        stopService(
            Intent(this, ScreenCaptureService::class.java)
        )

        stopService(
            Intent(this, FloatingBubbleService::class.java)
        )

        updateStatus("Assistant stopped")
        showMessage("Assistant বন্ধ করার অনুরোধ পাঠানো হয়েছে")
    }

    private fun updateStatus(message: String) {
        statusText.text = "Status: $message"
    }

    private fun showMessage(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }
}
