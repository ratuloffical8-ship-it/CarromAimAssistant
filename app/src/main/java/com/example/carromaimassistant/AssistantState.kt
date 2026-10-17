/*
 * File: AssistantState.kt
 * Path: app/src/main/java/com/example/carromaimassistant/AssistantState.kt
 * Status: আপডেট
 *
 * কাজ:
 * - Aim / Angle / Bank / Queen অপশন ও টার্গেট ফিল্টার সংরক্ষণ
 * - টার্গেট ফিল্টার ডিফল্ট AUTO: স্ক্রিনের HUD দেখে নিজে বুঝে নেয় আমি সাদা না কালো
 * - স্ক্রিনের আসল মাপ বের করার সহায়ক (ScreenUtil)
 *
 * নোট: বোর্ড, গুটি ও striker এখন হাতে মেলাতে হয় না; CarromBoardAnalyzer
 * নিজে শনাক্ত করে CarromAnalysisStore-এ রাখে।
 */

package com.example.carromaimassistant

import android.content.Context
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager

enum class TargetFilter(val label: String) {
    AUTO("অটো (আমার রঙ)"),
    ALL("সব গুটি"),
    LIGHT("শুধু সাদা"),
    DARK("শুধু কালো");

    fun next(): TargetFilter = values()[(ordinal + 1) % values().size]
}

object AssistantState {

    @Volatile var showAim: Boolean = true
    @Volatile var showAngle: Boolean = true
    @Volatile var showBank: Boolean = false
    @Volatile var includeQueen: Boolean = true

    /** প্রতিটি গুটি কোন পকেটে যাবে ও কোথায় মারতে হবে তার হালকা লাইন। */
    @Volatile var showCoinGuides: Boolean = true

    /** শনাক্ত করা গুটি, পকেট ও striker চিহ্ন দেখানো (ডিবাগ)। */
    @Volatile var showDebug: Boolean = false

    @Volatile var targetFilter: TargetFilter = TargetFilter.AUTO

    /** কিছু বদলালে Overlay নতুন করে আঁকার জন্য ডাকা হয়। */
    @Volatile var onChanged: (() -> Unit)? = null

    fun notifyChanged() {
        onChanged?.invoke()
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
