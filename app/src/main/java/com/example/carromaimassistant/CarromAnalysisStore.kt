/*
 * File: CarromAnalysisStore.kt
 * Path: app/src/main/java/com/example/carromaimassistant/CarromAnalysisStore.kt
 * Status: আপডেট
 *
 * কাজ:
 * - সর্বশেষ বিশ্লেষণের ফলাফল ও ত্রুটি রাখা (থ্রেড-সেফ)
 * - নতুন ফলাফল এলে listener-কে জানানো, যাতে Overlay নতুন করে আঁকে
 *
 * নোট: listener ক্যাপচার থ্রেড থেকে ডাকা হয়; UI আপডেট করতে listener-এর
 * ভেতরে main thread-এ post করতে হবে।
 */

package com.example.carromaimassistant

object CarromAnalysisStore {

    @Volatile
    private var latestResult: CarromBoardAnalyzer.AnalysisResult? = null

    @Volatile
    private var latestError: String? = null

    @Volatile
    var listener: (() -> Unit)? = null

    fun updateResult(result: CarromBoardAnalyzer.AnalysisResult) {
        latestResult = result
        latestError = null
        listener?.invoke()
    }

    fun getLatestResult(): CarromBoardAnalyzer.AnalysisResult? {
        return latestResult
    }

    fun updateError(message: String) {
        latestError = message
        listener?.invoke()
    }

    fun getLatestError(): String? {
        return latestError
    }

    fun clear() {
        latestResult = null
        latestError = null
        listener?.invoke()
    }
}
