package com.example.carromaimassistant

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * File: CarromBoardAnalyzer.kt
 * Path: app/src/main/java/com/example/carromaimassistant/CarromBoardAnalyzer.kt
 *
 * Basic screenshot color analysis and shot geometry.
 * This is an approximate analyzer, not a trained detector.
 */

class CarromBoardAnalyzer {

    data class BoardBounds(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    ) {
        val width get() = right - left
        val height get() = bottom - top

        fun isValid() = width > 0f && height > 0f

        fun contains(point: PointF) =
            point.x in left..right && point.y in top..bottom
    }

    enum class PieceType {
        STRIKER, LIGHT_COIN, DARK_COIN, RED_COIN, UNKNOWN
    }

    data class Piece(
        val center: PointF,
        val radius: Float,
        val type: PieceType,
        val confidence: Float
    )

    data class ShotGuide(
        val striker: PointF,
        val target: PointF,
        val contactPoint: PointF,
        val angleDegrees: Float,
        val distance: Float,
        val valid: Boolean
    )

    data class AnalysisResult(
        val board: BoardBounds?,
        val pieces: List<Piece>,
        val striker: Piece?,
        val coins: List<Piece>,
        val message: String
    )

    fun analyze(bitmap: Bitmap): AnalysisResult {
        if (bitmap.width < 32 || bitmap.height < 32) {
            return AnalysisResult(
                null, emptyList(), null, emptyList(),
                "ছবিটি খুব ছোট।"
            )
        }

        val bounds = estimateBoardBounds(bitmap)
            ?: return AnalysisResult(
                null, emptyList(), null, emptyList(),
                "বোর্ড শনাক্ত করা যায়নি।"
            )

        val pieces = detectPieces(bitmap, bounds)
        val striker = pieces
            .filter { it.type == PieceType.STRIKER }
            .maxByOrNull { it.confidence }

        val coins = pieces.filter {
            it.type == PieceType.LIGHT_COIN ||
                it.type == PieceType.DARK_COIN ||
                it.type == PieceType.RED_COIN
        }

        return AnalysisResult(
            bounds,
            pieces,
            striker,
            coins,
            if (pieces.isEmpty()) {
                "বোর্ড পাওয়া গেছে, কিন্তু গুটি শনাক্ত হয়নি।"
            } else {
                "প্রাথমিক বিশ্লেষণ সম্পন্ন; ফলাফল যাচাই করুন।"
            }
        )
    }

    fun estimateBoardBounds(bitmap: Bitmap): BoardBounds? {
        val w = bitmap.width
        val h = bitmap.height
        val step = maxOf(1, minOf(w, h) / 300)

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1

        for (y in 0 until h step step) {
            for (x in 0 until w step step) {
                val c = bitmap.getPixel(x, y)
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)

                val boardColor =
                    r > 100 && g > 65 && b > 25 &&
                    r >= g && g >= b * 0.75

                if (boardColor) {
                    minX = minOf(minX, x)
                    minY = minOf(minY, y)
                    maxX = maxOf(maxX, x)
                    maxY = maxOf(maxY, y)
                }
            }
        }

        if (maxX <= minX || maxY <= minY) return null

        val bounds = BoardBounds(
            minX.toFloat(), minY.toFloat(),
            maxX.toFloat(), maxY.toFloat()
        )

        val ratio = bounds.width / bounds.height
        return bounds.takeIf { ratio in 0.65f..1.45f }
    }

    fun detectPieces(
        bitmap: Bitmap,
        board: BoardBounds
    ): List<Piece> {
        if (!board.isValid()) return emptyList()

        val left = board.left.toInt().coerceIn(0, bitmap.width - 1)
        val top = board.top.toInt().coerceIn(0, bitmap.height - 1)
        val right = board.right.toInt().coerceIn(left + 1, bitmap.width)
        val bottom = board.bottom.toInt().coerceIn(top + 1, bitmap.height)

        val step = maxOf(1, minOf(right - left, bottom - top) / 250)
        val radius = minOf(board.width, board.height) * 0.012f
        val candidates = mutableListOf<Piece>()

        for (y in top until bottom step step) {
            for (x in left until right step step) {
                val c = bitmap.getPixel(x, y)
                val type = classifyColor(
                    Color.red(c), Color.green(c), Color.blue(c)
                ) ?: continue

                candidates.add(
                    Piece(PointF(x.toFloat(), y.toFloat()), radius, type, 0.45f)
                )
            }
        }

        val result = mutableListOf<Piece>()
        for (candidate in candidates) {
            val nearby = result.indexOfFirst {
                it.type == candidate.type &&
                    distance(it.center, candidate.center) < radius * 2.5f
            }

            if (nearby < 0) {
                result.add(candidate)
            }
        }

        return result
    }

    private fun classifyColor(r: Int, g: Int, b: Int): PieceType? {
        if (r > 145 && r > g * 1.35 && r > b * 1.25) {
            return PieceType.RED_COIN
        }

        if (r < 65 && g < 65 && b < 65) {
            return PieceType.DARK_COIN
        }

        if (r > 205 && g > 195 && b > 175) {
            return PieceType.LIGHT_COIN
        }

        return null
    }

    fun calculateDirectShot(
        striker: PointF,
        target: PointF,
        targetRadius: Float
    ): ShotGuide {
        val dx = target.x - striker.x
        val dy = target.y - striker.y
        val distance = hypot(dx, dy)

        if (distance <= 0.001f || targetRadius < 0f) {
            return ShotGuide(
                striker, target, target, 0f, 0f, false
            )
        }

        val ux = dx / distance
        val uy = dy / distance
        val contact = PointF(
            target.x - ux * targetRadius,
            target.y - uy * targetRadius
        )

        val angle = Math.toDegrees(
            atan2(
                (contact.y - striker.y).toDouble(),
                (contact.x - striker.x).toDouble()
            )
        ).toFloat()

        return ShotGuide(
            striker, target, contact, angle,
            hypot(contact.x - striker.x, contact.y - striker.y),
            true
        )
    }

    fun calculateBankShot(
        striker: PointF,
        target: PointF,
        board: BoardBounds,
        reflectFromVerticalWall: Boolean
    ): ShotGuide {
        if (!board.isValid()) {
            return calculateDirectShot(striker, target, 0f)
                .copy(valid = false)
        }

        val reflected = if (reflectFromVerticalWall) {
            PointF(
                if (target.x < (board.left + board.right) / 2f)
                    2f * board.right - target.x
                else
                    2f * board.left - target.x,
                target.y
            )
        } else {
            PointF(
                target.x,
                if (target.y < (board.top + board.bottom) / 2f)
                    2f * board.bottom - target.y
                else
                    2f * board.top - target.y
            )
        }

        val dx = reflected.x - striker.x
        val dy = reflected.y - striker.y

        return ShotGuide(
            striker = striker,
            target = target,
            contactPoint = reflected,
            angleDegrees = Math.toDegrees(
                atan2(dy.toDouble(), dx.toDouble())
            ).toFloat(),
            distance = hypot(dx, dy),
            valid = true
        )
    }

    /**
     * Finds the first approximate board-edge bounce point
     * for the guide view's illustrative bank-shot line.
     */
    fun calculateBankBounce(
        striker: PointF,
        target: PointF,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float
    ): PointF? {
        if (right <= left || bottom <= top) return null

        val margin = (right - left) * 0.06f
        val l = left + margin
        val r = right - margin
        val t = top + margin
        val b = bottom - margin

        val reflectedTargets = listOf(
            PointF(2f * l - target.x, target.y),
            PointF(2f * r - target.x, target.y),
            PointF(target.x, 2f * t - target.y),
            PointF(target.x, 2f * b - target.y)
        )

        for (reflected in reflectedTargets) {
            val dx = reflected.x - striker.x
            val dy = reflected.y - striker.y
            if (hypot(dx, dy) < 1f) continue

            val hits = mutableListOf<PointF>()

            if (dx != 0f) {
                val tx1 = (l - striker.x) / dx
                val y1 = striker.y + tx1 * dy
                if (tx1 > 0f && y1 in t..b) hits.add(PointF(l, y1))

                val tx2 = (r - striker.x) / dx
                val y2 = striker.y + tx2 * dy
                if (tx2 > 0f && y2 in t..b) hits.add(PointF(r, y2))
            }

            if (dy != 0f) {
                val ty1 = (t - striker.y) / dy
                val x1 = striker.x + ty1 * dx
                if (ty1 > 0f && x1 in l..r) hits.add(PointF(x1, t))

                val ty2 = (b - striker.y) / dy
                val x2 = striker.x + ty2 * dx
                if (ty2 > 0f && x2 in l..r) hits.add(PointF(x2, b))
            }

            val first = hits.minByOrNull {
                distance(striker, it)
            }
            if (first != null) return first
        }

        return null
    }

    private fun distance(a: PointF, b: PointF): Float =
        hypot(a.x - b.x, a.y - b.y)
}
