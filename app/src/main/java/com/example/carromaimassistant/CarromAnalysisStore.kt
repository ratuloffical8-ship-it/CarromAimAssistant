/*
 * File: CarromAnalysisStore.kt
 * Path: app/src/main/java/com/example/carromaimassistant/CarromAnalysisStore.kt
 */

package com.example.carromaimassistant

object CarromAnalysisStore {

    @Volatile
    private var latestResult: CarromBoardAnalyzer.AnalysisResult? = null

    @Volatile
    private var latestError: String? = null

    fun updateResult(result: CarromBoardAnalyzer.AnalysisResult) {
        latestResult = result
        latestError = null
    }

    fun getLatestResult(): CarromBoardAnalyzer.AnalysisResult? {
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
