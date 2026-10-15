/*
 * File: CarromAnalysisStore.kt
 * Path: app/src/main/java/com/example/carromaimassistant/CarromAnalysisStore.kt
 *
 * কাজ:
 * ScreenCaptureService থেকে CarromGuideView-তে
 * সর্বশেষ বিশ্লেষণের ফলাফল পাঠানো।
 */

package com.example.carromaimassistant

object CarromAnalysisStore {

    @Volatile
    private var latestResult: AnalysisResult? = null

    @Volatile
    private var latestError: String? = null

    fun updateResult(result: AnalysisResult) {
        latestResult = result
        latestError = null
    }

    fun getLatestResult(): AnalysisResult? {
        return latestResult
    }

    fun updateError(message: String) {
        latestError = message
    }

    fun getLatestError(): String? {
        return latestError
    }

    fun clear() {
        latestResult = null
        latestError = null
    }
}
