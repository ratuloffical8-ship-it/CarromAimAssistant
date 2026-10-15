package com.example.carromaimassistant

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * File: CarromBoardAnalyzer.kt
 * Path: app/src/main/java/com/example/carromaimassistant/CarromBoardAnalyzer.kt
 *
 * Purpose:
 * - Analyze a supplied screenshot or bitmap.
 * - Estimate the carrom board boundaries.
 * - Detect likely striker and coin positions by color.
 * - Calculate an idealized direct-shot angle and contact point.
 *
 * Important:
 * This is a basic image-processing analyzer, not a trained
 * carrom detector. Detection results depend on image colors,
 * lighting, board visibility, and screenshot quality.
 * It does not control the game or perform automatic shots.
 */
class CarromBoardAnalyzer {

    data class BoardBounds(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    ) {
        val width: Float
            get() = right - left

        val height: Float
            get() = bottom - top

        fun isValid(): Boolean =
            width > 0f && height > 0f

        fun contains(point: PointF): Boolean =
            point.x in left..right &&
            point.y in top..bottom
    }

    enum class PieceType {
        STRIKER,
        LIGHT_COIN,
        DARK_COIN,
        RED_COIN,
        UNKNOWN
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

    /**
     * Analyze an image using simple color-based detection.
     *
     * The caller must supply a screenshot or image that actually
     * contains a visible carrom board. This function does not
     * capture the screen itself.
     */
    fun analyze(bitmap: Bitmap): AnalysisResult {
        if (bitmap.width < 32 || bitmap.height < 32) {
            return AnalysisResult(
                null,
                emptyList(),
                null,
                emptyList(),
                "ছবিটি খুব ছোট।"
            )
        }

        val board = estimateBoardBounds(bitmap)

        if (board == null || !board.isValid()) {
            return AnalysisResult(
                null,
                emptyList(),
                null,
                emptyList(),
                "বোর্ডের সীমানা নির্ভরযোগ্যভাবে শনাক্ত হয়নি।"
            )
        }

        val pieces = detectPieces(bitmap, board)
        val striker = pieces
            .filter { it.type == PieceType.STRIKER }
            .maxByOrNull { it.confidence }

        val coins = pieces.filter {
            it.type == PieceType.LIGHT_COIN ||
            it.type == PieceType.DARK_COIN ||
            it.type == PieceType.RED_COIN
        }

        return AnalysisResult(
            board = board,
            pieces = pieces,
            striker = striker,
            coins = coins,
            message = if (pieces.isEmpty()) {
                "বোর্ড পাওয়া গেছে, কিন্তু গুটি নির্ভরযোগ্যভাবে শনাক্ত হয়নি।"
            } else {
                "প্রাথমিক বিশ্লেষণ সম্পন্ন। ফলাফল যাচাই করুন।"
            }
        )
    }

    /**
     * Estimate board bounds from the visible non-dark area.
     *
     * This heuristic is suitable only for images where the board
     * is visually distinct from a dark background. For accurate
     * results, replace it with a board-specific detector.
     */
    fun estimateBoardBounds(bitmap: Bitmap): BoardBounds? {
        val width = bitmap.width
        val height = bitmap.height

        val step = maxOf(1, minOf(width, height) / 300)

        var minX = width
        var minY = height
        var maxX = -1
        var maxY = -1

        for (y in 0 until height step step) {
            for (x in 0 until width step step) {
                val color = bitmap.getPixel(x, y)

                val r = Color.red(color)
                val g = Color.green(color)
                val b = Color.blue(color)

                val brightness = (r + g + b) / 3
                val warmBoardColor =
                    r > 100 &&
                    g > 65 &&
                    b > 25 &&
                    r >= g &&
                    g >= b * 0.75

                if (brightness > 75 && warmBoardColor) {
                    minX = minOf(minX, x)
                    minY = minOf(minY, y)
                    maxX = maxOf(maxX, x)
                    maxY = maxOf(maxY, y)
                }
            }
        }

        if (maxX <= minX || maxY <= minY) {
            return null
        }

        val bounds = BoardBounds(
            left = minX.toFloat(),
            top = minY.toFloat(),
            right = maxX.toFloat(),
            bottom = maxY.toFloat()
        )

        val aspectRatio = bounds.width / bounds.height

        if (aspectRatio !in 0.65f..1.45f) {
            return null
        }

        return bounds
    }

    /**
     * Basic color classification.
     * Positions are approximate and may include false positives.
     */
    fun detectPieces(
        bitmap: Bitmap,
        board: BoardBounds
    ): List<Piece> {
        if (!board.isValid()) return emptyList()

        val result = mutableListOf<Piece>()

        val left = board.left.toInt().coerceIn(0, bitmap.width - 1)
        val top = board.top.toInt().coerceIn(0, bitmap.height - 1)
        val right = board.right.toInt().coerceIn(left + 1, bitmap.width)
        val bottom = board.bottom.toInt().coerceIn(top + 1, bitmap.height)

        val step = maxOf(1, minOf(right - left, bottom - top) / 250)

        val minPieceRadius =
            minOf(board.width, board.height) * 0.006f

        val maxPieceRadius =
            minOf(board.width, board.height) * 0.065f

        val candidates = mutableListOf<Piece>()

        for (y in top until bottom step step) {
            for (x in left until right step step) {
                val color = bitmap.getPixel(x, y)
                val r = Color.red(color)
                val g = Color.green(color)
                val b = Color.blue(color)

                val type = classifyColor(r, g, b)
                    ?: continue

                // Group nearby pixels only approximately.
                // This is not a full connected-component detector.
                val radius = minPieceRadius * 1.8f

                candidates.add(
                    Piece(
                        center = PointF(x.toFloat(), y.toFloat()),
                        radius = radius.coerceIn(
                            minPieceRadius,
                            maxPieceRadius
                        ),
                        type = type,
                        confidence = 0.45f
                    )
                )
            }
        }

        // Merge nearby candidates of the same type into approximate
        // centers to avoid returning every colored pixel separately.
        for (candidate in candidates) {
            val existing = result.firstOrNull {
                it.type == candidate.type &&
                distance(it.center, candidate.center) <
                    candidate.radius * 2.5f
            }

            if (existing == null) {
                result.add(candidate)
            }
        }

        return result
    }

    private fun classifyColor(
        r: Int,
        g: Int,
        b: Int
    ): PieceType? {
        // Red queen: red-dominant pixels.
        if (r > 145 && r > g * 1.35 && r > b * 1.25) {
            return PieceType.RED_COIN
        }

        // Dark coins and striker cannot reliably be distinguished
        // by color alone.
        if (r < 65 && g < 65 && b < 65) {
            return PieceType.DARK_COIN
        }

        // Light coins / white striker candidates.
        if (r > 205 && g > 195 && b > 175) {
            return PieceType.LIGHT_COIN
        }

        return null
    }

    /**
     * Calculate the direct-shot line and the idealized contact point.
     *
     * striker and target must use the same coordinate system as
     * the screenshot. targetRadius is the approximate target radius.
     *
     * This is a geometric estimate, not a physics simulation.
     */
    fun calculateDirectShot(
        striker: PointF,
        target: PointF,
        targetRadius: Float
    ): ShotGuide {
        val dx = target.x - striker.x
        val dy = target.y - striker.y
        val distance = hypot(dx, dy)

        if (
            distance <= 0.001f ||
            targetRadius < 0f
        ) {
            return ShotGuide(
                striker = striker,
                target = target,
                contactPoint = target,
                angleDegrees = 0f,
                distance = 0f,
                valid = false
            )
        }

        val unitX = dx / distance
        val unitY = dy / distance

        // Contact point on the near side of the target.
        val contact = PointF(
            target.x - unitX * targetRadius,
            target.y - unitY * targetRadius
        )

        val angle = Math.toDegrees(
            atan2(
                (contact.y - striker.y).toDouble(),
                (contact.x - striker.x).toDouble()
            )
        ).toFloat()

        return ShotGuide(
            striker = striker,
            target = target,
            contactPoint = contact,
            angleDegrees = angle,
            distance = distance,
            valid = true
        )
    }

    /**
     * Calculate a simple one-wall reflected target point.
     *
     * This unfolds the reflection geometrically. It does not
     * account for friction, spin, collisions, or pocket geometry.
     */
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

        val reflectedTarget = if (reflectFromVerticalWall) {
            PointF(
                if (target.x < (board.left + board.right) / 2f) {
                    2f * board.right - target.x
                } else {
                    2f * board.left - target.x
                },
                target.y
            )
        } else {
            PointF(
                target.x,
                if (target.y < (board.top + board.bottom) / 2f) {
                    2f * board.bottom - target.y
                } else {
                    2f * board.top - target.y
                }
            )
        }

        val dx = reflectedTarget.x - striker.x
        val dy = reflectedTarget.y - striker.y

        val angle = Math.toDegrees(
            atan2(dy.toDouble(), dx.toDouble())
        ).toFloat()

        return ShotGuide(
            striker = striker,
            target = target,
            contactPoint = reflectedTarget,
            angleDegrees = angle,
            distance = hypot(dx, dy),
            valid = true
        )
    }

    private fun distance(a: PointF, b: PointF): Float =
        hypot(a.x - b.x, a.y - b.y)
}
