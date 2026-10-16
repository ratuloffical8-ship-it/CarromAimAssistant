/*
 * File: CarromBoardAnalyzer.kt
 * Path: app/src/main/java/com/example/carromaimassistant/CarromBoardAnalyzer.kt
 * Status: আপডেট
 *
 * কাজ:
 * - ব্যবহারকারীর মিলিয়ে দেওয়া বোর্ডের ফ্রেমের ভেতরের ছবি ২৪০×২৪০ গ্রিডে ছোট করা
 * - রঙ (HSV) দেখে সাদা / কালো / লাল (Queen) গুটির পিক্সেল আলাদা করা
 * - Connected-component দিয়ে গোল গুটি চেনা (আকার ও গোলাকৃতি যাচাই সহ)
 * - পকেটের কালো অংশ বাদ দেওয়া
 * - লেগে থাকা একাধিক গুটির ঝাঁক k-means দিয়ে ভাগ করা
 *
 * নোট: এটি রঙ-ভিত্তিক আনুমানিক বিশ্লেষণ। গেমের থিম/গুটির রঙ আলাদা হলে
 * ফলাফল ভুল হতে পারে। ফলাফল সবসময় চোখে যাচাই করুন।
 * সব অবস্থান স্ক্রিন পিক্সেলে ফেরত দেওয়া হয়।
 */

package com.example.carromaimassistant

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

class CarromBoardAnalyzer {

    enum class PieceType { LIGHT_COIN, DARK_COIN, RED_COIN }

    data class Piece(
        val center: Pt,
        val radius: Float,
        val type: PieceType
    )

    data class AnalysisResult(
        val board: Board,
        val coins: List<Piece>,
        val message: String,
        val timestampMs: Long
    )

    private class Cluster(val x: Float, val y: Float, val count: Int)

    companion object {
        private const val GRID = 240

        private const val NONE: Byte = 0
        private const val LIGHT: Byte = 1
        private const val DARK: Byte = 2
        private const val RED: Byte = 3

        private const val MIN_AREA_RATIO = 0.45f
        private const val MAX_SINGLE_RATIO = 1.7f
        private const val MAX_CLUSTER_RATIO = 8f
        private const val MAX_COINS = 40
    }

    // একই থ্রেড (ক্যাপচার থ্রেড) থেকে ব্যবহারের জন্য পুনর্ব্যবহারযোগ্য বাফার
    private val pixels = IntArray(GRID * GRID)
    private val codes = ByteArray(GRID * GRID)
    private val visited = BooleanArray(GRID * GRID)
    private val queue = IntArray(GRID * GRID)
    private val hsv = FloatArray(3)

    fun analyze(bitmap: Bitmap, board: Board): AnalysisResult {
        val now = System.currentTimeMillis()

        if (!board.isValid()) {
            return AnalysisResult(board, emptyList(), "বোর্ডের ফ্রেম ঠিক নেই।", now)
        }

        // বোর্ডের অংশ ছবির ভেতরে কেটে নেওয়া
        val cl = floor(board.left).toInt().coerceIn(0, bitmap.width - 1)
        val ct = floor(board.top).toInt().coerceIn(0, bitmap.height - 1)
        val cr = ceil(board.right).toInt().coerceIn(cl + 1, bitmap.width)
        val cb = ceil(board.bottom).toInt().coerceIn(ct + 1, bitmap.height)
        val cw = cr - cl
        val ch = cb - ct

        if (cw < 64 || ch < 64) {
            return AnalysisResult(
                board, emptyList(),
                "বোর্ড স্ক্রিনের বাইরে; ফ্রেম ঠিক করুন।", now
            )
        }

        val crop = Bitmap.createBitmap(bitmap, cl, ct, cw, ch)
        val scaled = Bitmap.createScaledBitmap(crop, GRID, GRID, true)
        scaled.getPixels(pixels, 0, GRID, 0, 0, GRID, GRID)
        if (scaled !== crop) scaled.recycle()
        if (crop !== bitmap) crop.recycle()

        val scaleX = cw / GRID.toFloat()
        val scaleY = ch / GRID.toFloat()
        val avgScale = (scaleX + scaleY) / 2f

        // গ্রিডে একটি গুটির প্রত্যাশিত ব্যাসার্ধ ও ক্ষেত্রফল
        val expR = board.coinRadius / avgScale
        val expArea = PI.toFloat() * expR * expR

        val total = GRID * GRID
        for (i in 0 until total) {
            Color.colorToHSV(pixels[i], hsv)
            codes[i] = classify(hsv[0], hsv[1], hsv[2])
        }
        visited.fill(false)

        val pockets = CarromGeometry.pockets(board)
        val pocketLimit = board.pocketRadius * 1.7f
        val margin = board.coinRadius * 0.5f

        fun sx(gx: Float): Float = cl + (gx + 0.5f) * scaleX
        fun sy(gy: Float): Float = ct + (gy + 0.5f) * scaleY

        fun nearPocket(p: Pt): Boolean {
            for (pk in pockets) {
                if (p.distanceTo(pk) < pocketLimit) return true
            }
            return false
        }

        fun insideBoard(p: Pt): Boolean =
            p.x in (board.left + margin)..(board.right - margin) &&
                p.y in (board.top + margin)..(board.bottom - margin)

        val found = ArrayList<Piece>()
        val fixedRadius = board.coinRadius

        for (start in 0 until total) {
            val code = codes[start]
            if (code == NONE || visited[start]) continue

            var head = 0
            var tail = 0
            queue[tail++] = start
            visited[start] = true

            var minX = GRID
            var maxX = -1
            var minY = GRID
            var maxY = -1
            var sumX = 0L
            var sumY = 0L

            while (head < tail) {
                val idx = queue[head++]
                val x = idx % GRID
                val y = idx / GRID

                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
                sumX += x
                sumY += y

                if (x > 0) {
                    val n = idx - 1
                    if (!visited[n] && codes[n] == code) {
                        visited[n] = true
                        queue[tail++] = n
                    }
                }
                if (x < GRID - 1) {
                    val n = idx + 1
                    if (!visited[n] && codes[n] == code) {
                        visited[n] = true
                        queue[tail++] = n
                    }
                }
                if (y > 0) {
                    val n = idx - GRID
                    if (!visited[n] && codes[n] == code) {
                        visited[n] = true
                        queue[tail++] = n
                    }
                }
                if (y < GRID - 1) {
                    val n = idx + GRID
                    if (!visited[n] && codes[n] == code) {
                        visited[n] = true
                        queue[tail++] = n
                    }
                }
            }

            val area = tail
            val areaF = area.toFloat()
            if (areaF < expArea * MIN_AREA_RATIO ||
                areaF > expArea * MAX_CLUSTER_RATIO
            ) {
                continue
            }

            val centroid = Pt(
                sx(sumX.toFloat() / area),
                sy(sumY.toFloat() / area)
            )
            if (nearPocket(centroid)) continue

            val type = when (code) {
                LIGHT -> PieceType.LIGHT_COIN
                DARK -> PieceType.DARK_COIN
                else -> PieceType.RED_COIN
            }

            val w = maxX - minX + 1
            val h = maxY - minY + 1
            val fill = areaF / (w * h)
            val aspect = w.toFloat() / h

            if (areaF <= expArea * MAX_SINGLE_RATIO) {
                // একটি গুটি: গোলাকৃতি যাচাই
                if (aspect in 0.7f..1.43f && fill >= 0.6f && insideBoard(centroid)) {
                    val r = (sqrt(areaF / PI.toFloat()) * avgScale)
                        .coerceIn(fixedRadius * 0.7f, fixedRadius * 1.3f)
                    found.add(Piece(centroid, r, type))
                }
            } else if (fill >= 0.35f) {
                // লেগে থাকা একাধিক গুটি
                val k = (areaF / expArea).roundToInt().coerceIn(2, 8)
                for (c in splitCluster(area, k)) {
                    if (c.count < expArea * 0.3f) continue
                    val p = Pt(sx(c.x), sy(c.y))
                    if (nearPocket(p) || !insideBoard(p)) continue
                    found.add(Piece(p, fixedRadius, type))
                }
            }
        }

        if (found.size > MAX_COINS) {
            return AnalysisResult(
                board, emptyList(),
                "অনেক বেশি অচেনা বস্তু; বোর্ডের ফ্রেম মিলিয়ে নিন।", now
            )
        }

        val message = if (found.isEmpty()) {
            "বোর্ড পাওয়া গেছে, কিন্তু গুটি শনাক্ত হয়নি।"
        } else {
            "${found.size}টি গুটি শনাক্ত হয়েছে; ফলাফল যাচাই করুন।"
        }

        return AnalysisResult(board, found, message, now)
    }

    /** রঙ দেখে পিক্সেলের ধরন: গাঢ় / লাল / সাদা / কিছুই না। */
    private fun classify(h: Float, s: Float, v: Float): Byte {
        if (v < 0.22f) return DARK
        if ((h <= 18f || h >= 342f) && s >= 0.55f && v >= 0.45f) return RED
        if (s <= 0.16f && v >= 0.86f) return LIGHT
        return NONE
    }

    /**
     * queue[0 until count]-এর পিক্সেল k-means দিয়ে k ভাগে ভাগ করে।
     * শুরুর কেন্দ্র farthest-point পদ্ধতিতে বাছা হয়।
     */
    private fun splitCluster(count: Int, k: Int): List<Cluster> {
        val xs = FloatArray(count)
        val ys = FloatArray(count)
        var mx = 0f
        var my = 0f

        for (i in 0 until count) {
            val idx = queue[i]
            xs[i] = (idx % GRID).toFloat()
            ys[i] = (idx / GRID).toFloat()
            mx += xs[i]
            my += ys[i]
        }
        mx /= count
        my /= count

        val cx = FloatArray(k)
        val cy = FloatArray(k)

        var bestI = 0
        var bestD = -1f
        for (i in 0 until count) {
            val dx = xs[i] - mx
            val dy = ys[i] - my
            val d = dx * dx + dy * dy
            if (d > bestD) {
                bestD = d
                bestI = i
            }
        }
        cx[0] = xs[bestI]
        cy[0] = ys[bestI]

        for (c in 1 until k) {
            bestI = 0
            bestD = -1f
            for (i in 0 until count) {
                var minD = Float.MAX_VALUE
                for (j in 0 until c) {
                    val dx = xs[i] - cx[j]
                    val dy = ys[i] - cy[j]
                    val d = dx * dx + dy * dy
                    if (d < minD) minD = d
                }
                if (minD > bestD) {
                    bestD = minD
                    bestI = i
                }
            }
            cx[c] = xs[bestI]
            cy[c] = ys[bestI]
        }

        val sumX = FloatArray(k)
        val sumY = FloatArray(k)
        val num = IntArray(k)

        for (iter in 0 until 8) {
            sumX.fill(0f)
            sumY.fill(0f)
            num.fill(0)

            for (i in 0 until count) {
                var nearest = 0
                var nearestD = Float.MAX_VALUE
                for (j in 0 until k) {
                    val dx = xs[i] - cx[j]
                    val dy = ys[i] - cy[j]
                    val d = dx * dx + dy * dy
                    if (d < nearestD) {
                        nearestD = d
                        nearest = j
                    }
                }
                sumX[nearest] += xs[i]
                sumY[nearest] += ys[i]
                num[nearest]++
            }

            for (j in 0 until k) {
                if (num[j] > 0) {
                    cx[j] = sumX[j] / num[j]
                    cy[j] = sumY[j] / num[j]
                }
            }
        }

        val out = ArrayList<Cluster>()
        for (j in 0 until k) {
            if (num[j] > 0) out.add(Cluster(cx[j], cy[j], num[j]))
        }
        return out
    }
}
