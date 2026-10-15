package com.example.carromaimassistant

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * File: CarromGuideView.kt
 * Path: app/src/main/java/com/example/carromaimassistant/CarromGuideView.kt
 *
 * Custom carrom-board diagram with:
 * 1. Aim Guide
 * 2. Angle Guide
 * 3. Bank Shot Guide
 *
 * The striker and target positions are manually adjustable.
 * This view does not automatically detect a real game screen.
 */
class CarromGuideView(context: Context) : View(context) {

    private val prefs = context.getSharedPreferences(
        "assistant_settings",
        Context.MODE_PRIVATE
    )

    private val boardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(239, 214, 169)
        style = Paint.Style.FILL
    }

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(112, 69, 38)
        style = Paint.Style.STROKE
        strokeWidth = dp(4f)
    }

    private val pocketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(35, 25, 24)
        style = Paint.Style.FILL
    }

    private val strikerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(35, 115, 245)
        style = Paint.Style.FILL
    }

    private val targetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(220, 45, 65)
        style = Paint.Style.FILL
    }

    private val aimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(25, 125, 245)
        strokeWidth = dp(2f)
        style = Paint.Style.STROKE
    }

    private val anglePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(30, 160, 90)
        strokeWidth = dp(2f)
        style = Paint.Style.STROKE
    }

    private val bankPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(155, 65, 220)
        strokeWidth = dp(2f)
        style = Paint.Style.STROKE
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(35, 35, 45)
        textSize = dp(13f)
        style = Paint.Style.FILL
    }

    private val striker = Point(0.32f, 0.72f)
    private val target = Point(0.69f, 0.34f)

    private enum class DragItem {
        NONE, STRIKER, TARGET
    }

    private var dragging = DragItem.NONE

    private data class Point(
        var x: Float,
        var y: Float
    )

    private fun dp(value: Float): Float =
        value * resources.displayMetrics.density

    private fun guideEnabled(key: String, default: Boolean): Boolean {
        return prefs.getBoolean(key, default)
    }

    private fun boardRect(): RectF {
        val padding = dp(26f)
        val top = dp(42f)

        val availableWidth = max(1f, width - padding * 2)
        val availableHeight = max(1f, height - top - dp(24f))

        // Keep the board approximately square.
        val side = min(availableWidth, availableHeight)

        val left = (width - side) / 2f
        return RectF(left, top, left + side, top + side)
    }

    private fun screenPoint(point: Point, board: RectF): Point {
        return Point(
            board.left + point.x * board.width(),
            board.top + point.y * board.height()
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val board = boardRect()

        canvas.drawColor(Color.rgb(250, 248, 255))

        textPaint.textSize = dp(15f)
        canvas.drawText(
            "CARROM SHOT GUIDE",
            board.left,
            dp(25f),
            textPaint
        )

        // Board and border.
        canvas.drawRoundRect(
            board, dp(8f), dp(8f), boardPaint
        )
        canvas.drawRoundRect(
            board, dp(8f), dp(8f), borderPaint
        )

        // Inner playing area.
        val inset = board.width() * 0.09f
        val inner = RectF(
            board.left + inset,
            board.top + inset,
            board.right - inset,
            board.bottom - inset
        )

        canvas.drawRoundRect(
            inner,
            dp(4f),
            dp(4f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(250, 234, 202)
                style = Paint.Style.STROKE
                strokeWidth = dp(1.5f)
            }
        )

        // Four pockets.
        val pocketRadius = board.width() * 0.045f
        canvas.drawCircle(
            board.left + pocketRadius,
            board.top + pocketRadius,
            pocketRadius,
            pocketPaint
        )
        canvas.drawCircle(
            board.right - pocketRadius,
            board.top + pocketRadius,
            pocketRadius,
            pocketPaint
        )
        canvas.drawCircle(
            board.left + pocketRadius,
            board.bottom - pocketRadius,
            pocketRadius,
            pocketPaint
        )
        canvas.drawCircle(
            board.right - pocketRadius,
            board.bottom - pocketRadius,
            pocketRadius,
            pocketPaint
        )

        val s = screenPoint(striker, board)
        val t = screenPoint(target, board)
        val pieceRadius = board.width() * 0.035f

        // Aim Guide: striker to target.
        if (guideEnabled("aim", true)) {
            canvas.drawLine(s.x, s.y, t.x, t.y, aimPaint)
            drawArrow(canvas, s.x, s.y, t.x, t.y, aimPaint)
        }

        // Angle Guide: direction and approximate angle.
        if (guideEnabled("angle", true)) {
            val angle = Math.toDegrees(
                atan2(
                    (t.y - s.y).toDouble(),
                    (t.x - s.x).toDouble()
                )
            )

            val angleLabel = String.format(
                java.util.Locale.US,
                "Angle: %.1f°",
                angle
            )

            textPaint.textSize = dp(12f)
            canvas.drawText(
                angleLabel,
                board.left + dp(8f),
                board.bottom + dp(18f),
                textPaint
            )

            // Approximate target travel direction.
            val dx = t.x - s.x
            val dy = t.y - s.y
            val length = hypot(dx, dy)

            if (length > 0f) {
                val endX = t.x + (dx / length) * pieceRadius * 2.5f
                val endY = t.y + (dy / length) * pieceRadius * 2.5f

                canvas.drawLine(
                    t.x, t.y, endX, endY, anglePaint
                )
                drawArrow(
                    canvas, t.x, t.y, endX, endY, anglePaint
                )
            }
        }

        // Bank Shot Guide: approximate reflection off the right rail.
        if (guideEnabled("bank", true)) {
            drawBankGuide(canvas, board, s, t)
        }

        // Draw pieces after guide lines.
        canvas.drawCircle(s.x, s.y, pieceRadius, strikerPaint)
        canvas.drawCircle(t.x, t.y, pieceRadius, targetPaint)

        val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = dp(2f)
        }

        canvas.drawCircle(s.x, s.y, pieceRadius, outline)
        canvas.drawCircle(t.x, t.y, pieceRadius, outline)

        textPaint.textSize = dp(10f)
        canvas.drawText(
            "STRIKER",
            s.x - dp(21f),
            s.y + pieceRadius + dp(13f),
            textPaint
        )
        canvas.drawText(
            "TARGET",
            t.x - dp(19f),
            t.y + pieceRadius + dp(13f),
            textPaint
        )
    }

    private fun drawBankGuide(
        canvas: Canvas,
        board: RectF,
        s: Point,
        t: Point
    ) {
        // Reflect target across the right rail.
        val reflectedX = 2f * board.right - t.x
        val reflectedY = t.y

        val dx = reflectedX - s.x
        val dy = reflectedY - s.y

        if (dx <= 0f) return

        val fraction = (board.right - s.x) / dx
        val bounceX = board.right
        val bounceY = s.y + fraction * dy

        // Only draw a valid bounce point on the board.
        if (bounceY < board.top || bounceY > board.bottom) {
            return
        }

        val dashedPaint = Paint(bankPaint).apply {
            pathEffect = android.graphics.DashPathEffect(
                floatArrayOf(dp(7f), dp(5f)),
                0f
            )
        }

        // Striker -> rail bounce -> target.
        canvas.drawLine(
            s.x, s.y,
            bounceX, bounceY,
            bankPaint
        )

        canvas.drawLine(
            bounceX, bounceY,
            t.x, t.y,
            dashedPaint
        )

        canvas.drawCircle(
            bounceX,
            bounceY,
            dp(4f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(155, 65, 220)
                style = Paint.Style.FILL
            }
        )
    }

    private fun drawArrow(
        canvas: Canvas,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        paint: Paint
    ) {
        val angle = atan2(endY - startY, endX - startX)
        val headLength = dp(10f)
        val spread = Math.toRadians(28.0).toFloat()

        val path = Path().apply {
            moveTo(endX, endY)
            lineTo(
                endX - headLength * kotlin.math.cos(angle - spread),
                endY - headLength * kotlin.math.sin(angle - spread)
            )
            moveTo(endX, endY)
            lineTo(
                endX - headLength * kotlin.math.cos(angle + spread),
                endY - headLength * kotlin.math.sin(angle + spread)
            )
        }

        canvas.drawPath(path, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val board = boardRect()

        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                val s = screenPoint(striker, board)
                val t = screenPoint(target, board)

                val ds = hypot(event.x - s.x, event.y - s.y)
                val dt = hypot(event.x - t.x, event.y - t.y)

                dragging = when {
                    ds < dt && ds < dp(45f) ->
                        DragItem.STRIKER

                    dt < dp(45f) ->
                        DragItem.TARGET

                    else -> DragItem.NONE
                }

                return dragging != DragItem.NONE
            }

            MotionEvent.ACTION_MOVE -> {
                val point = when (dragging) {
                    DragItem.STRIKER -> striker
                    DragItem.TARGET -> target
                    DragItem.NONE -> return false
                }

                point.x = (
                    (event.x - board.left) / board.width()
                ).coerceIn(0.12f, 0.88f)

                point.y = (
                    (event.y - board.top) / board.height()
                ).coerceIn(0.12f, 0.88f)

                invalidate()
                return true
            }

            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                val handled = dragging != DragItem.NONE
                dragging = DragItem.NONE
                performClick()
                return handled
            }
        }

        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
