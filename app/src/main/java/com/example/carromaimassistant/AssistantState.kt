/*
 * File: AssistantState.kt
 * Path: app/src/main/java/com/example/carromaimassistant/AssistantState.kt
 * Status: নতুন ফাইল
 *
 * কাজ:
 * - Aim / Angle / Bank অপশন এবং টার্গেট ফিল্টার সংরক্ষণ
 * - ব্যবহারকারীর ঠিক করা বোর্ডের ফ্রেম (calibration) ও স্ট্রাইকারের অবস্থান রাখা
 * - স্ক্রিনের আসল মাপ বের করার সহায়ক (ScreenUtil)
 *
 * সব অবস্থান স্ক্রিন পিক্সেলে, যা ScreenCaptureService-এর ক্যাপচার করা ছবির
 * পিক্সেলের সাথে মেলে।
 */

package com.example.carromaimassistant

import android.content.Context
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import kotlin.math.max
import kotlin.math.min

enum class TargetFilter(val label: String) {
    ALL("সব গুটি"),
    LIGHT("সাদা গুটি"),
    DARK("কালো গুটি");

    fun next(): TargetFilter = values()[(ordinal + 1) % values().size]
}

object AssistantState {

    @Volatile var showAim: Boolean = true
    @Volatile var showAngle: Boolean = true
    @Volatile var showBank: Boolean = false
    @Volatile var includeQueen: Boolean = true
    @Volatile var targetFilter: TargetFilter = TargetFilter.ALL

    /** ব্যবহারকারীর মিলিয়ে দেওয়া বোর্ডের খেলার জায়গা। */
    @Volatile var board: Board? = null

    /** ব্যবহারকারীর বসানো স্ট্রাইকারের কেন্দ্র। */
    @Volatile var striker: Pt? = null

    /** কিছু বদলালে Overlay নতুন করে আঁকার জন্য ডাকা হয়। */
    @Volatile var onChanged: (() -> Unit)? = null

    fun notifyChanged() {
        onChanged?.invoke()
    }

    /** বোর্ড/স্ট্রাইকার না থাকলে স্ক্রিনের মাঝখানে ডিফল্ট বসায়। */
    fun ensureDefaults(context: Context) {
        if (board != null && striker != null) return

        val size = ScreenUtil.realSize(context)
        val w = size.first.toFloat()
        val h = size.second.toFloat()

        val side = min(w, h) * 0.92f
        val left = (w - side) / 2f
        val top = (h - side) / 2f
        val b = Board(left, top, side)

        if (board == null) board = b
        if (striker == null) {
            striker = Pt(b.center.x, b.bottom - side * 0.14f)
        }
    }

    /** রোটেশন বা নতুন সেশনে calibration মুছে ডিফল্টে ফেরে। */
    fun resetCalibration(context: Context) {
        board = null
        striker = null
        ensureDefaults(context)
        notifyChanged()
    }

    fun updateBoard(left: Float, top: Float, side: Float) {
        board = Board(left, top, max(side, Board.MIN_SIDE))
        notifyChanged()
    }

    fun updateStriker(x: Float, y: Float) {
        striker = Pt(x, y)
        notifyChanged()
    }
}

object ScreenUtil {

    /** ডিভাইসের আসল স্ক্রিন মাপ (পিক্সেল): Pair(width, height)। */
    fun realSize(context: Context): Pair<Int, Int> {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
            Pair(bounds.width(), bounds.height())
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            Pair(metrics.widthPixels, metrics.heightPixels)
        }
    }
}
