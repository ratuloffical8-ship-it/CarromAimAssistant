/*
 * File: MainActivity.kt
 * Path: app/src/main/java/com/example/carromaimassistant/MainActivity.kt
 *
 * কাজ:
 * 1. Screen capture permission নেওয়া
 * 2. ScreenCaptureService চালু ও বন্ধ করা
 * 3. Overlay permission যাচাই করা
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
    private lateinit var startButton: Button
    private lateinit var stopButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createScreen()
        updateStatus("প্রস্তুত")
    }

    private fun createScreen() {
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
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 24)
        }

        startButton = Button(this).apply {
            text = "Start Capture"
            setOnClickListener {
                checkOverlayPermission()
            }
        }

        stopButton = Button(this).apply {
            text = "Stop Capture"
            setOnClickListener {
                stopScreenCapture()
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
                    updateStatus("Overlay permission প্রয়োজন")
                    showMessage("অনুগ্রহ করে Overlay permission চালু করো")
                }
            }

            REQUEST_SCREEN_CAPTURE -> {
                if (resultCode == RESULT_OK && data != null) {
                    startScreenCaptureService(resultCode, data)
                } else {
                    updateStatus("Screen capture অনুমতি দেওয়া হয়নি")
                    showMessage("স্ক্রিন ক্যাপচারের অনুমতি প্রয়োজন")
                }
            }
        }
    }

    private fun startScreenCaptureService(
        resultCode: Int,
        resultData: Intent
    ) {
        val serviceIntent = Intent(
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

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }

            updateStatus("Screen capture চালু করার অনুরোধ পাঠানো হয়েছে")
            showMessage("Screen capture শুরু করার অনুরোধ পাঠানো হয়েছে")
        } catch (e: Exception) {
            updateStatus("Service চালু করা যায়নি")
            showMessage("Service error: ${e.message ?: "Unknown error"}")
        }
    }

    private fun stopScreenCapture() {
        stopService(
            Intent(this, ScreenCaptureService::class.java)
        )

        updateStatus("Screen capture বন্ধ করার অনুরোধ পাঠানো হয়েছে")
        showMessage("Screen capture বন্ধ করার অনুরোধ পাঠানো হয়েছে")
    }

    private fun updateStatus(message: String) {
        if (::statusText.isInitialized) {
            statusText.text = "Status: $message"
        }
    }

    private fun showMessage(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }
}
