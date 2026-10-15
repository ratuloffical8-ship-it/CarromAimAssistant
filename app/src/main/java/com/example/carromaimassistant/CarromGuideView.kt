package com.example.carromaimassistant

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.view.MotionEvent
import android.view.View
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

class CarromGuideView(context: Context) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var board = BoardGeometry(0f, 0f, 0f, 0f)

    private var striker = PointF(0.30f, 0.72f)
    private var target = PointF(0.66f, 0.34f)

    private var aimEnabled = true
    private var angleEnabled = true
    private var bankEnabled = true
    private var placingStriker = false

    private val coins = mutableListOf(
        Coin(0.50f, 0.50f, Color.RED, "Q"),
        Coin(0.46f, 0.50f, Color.BLACK),
        Coin(0.54f, 0.50f, Color.WHITE),
        Coin(0.50f, 0.46f, Color.BLACK),
        Coin(0.50f, 0.54f, Color.WHITE),
        Coin(0.44f, 0.45f, Color.BLACK),
        Coin(0.56f, 0.55f, Color.WHITE)
    )

    data class Coin(
        val x: Float,
        val y: Float,
        val color: Int,
        val label: String = ""
    )

    fun setGuideOptions(aim: Boolean, angle: Boolean, bank: Boolean) {
        aimEnabled = aim
        angleEnabled = angle
        bankEnabled = bank
        invalidate()
    }

    fun setStrikerPosition(x: Float, y: Float) {
        striker = PointF(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
        invalidate()
    }

    fun setTargetPosition(x: Float, y: Float) {
        target = PointF(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
        invalidate()
    }

    fun setCoins(newCoins: List<Coin>) {
        coins.clear()
        coins.addAll(newCoins)
        invalidate()
    }

    fun beginStrikerPlacement() {
        placingStriker = true
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val available = min(width - dp(28f), height - dp(100f))
        val side = available.coerceAtLeast(dp(100f))
        val left = (width - side) / 2f
        val top = dp(38f) + ((height - dp(100f) - side) / 2f)
            .coerceAtLeast(0f)

        board = BoardGeometry(left, top, left + side, top + side)

        drawBoard(canvas)
        drawBaseline(canvas)
        drawCoins(canvas)
        drawStrikerAndTarget(canvas)
        drawGuides(canvas)
        drawLabels(canvas)
    }

    private fun drawBoard(canvas: Canvas) {
        val b = board
        val w = b.width

        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(239, 211, 159)
        canvas.drawRect(b.left, b.top, b.right, b.bottom, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = w * 0.018f
        paint.color = Color.rgb(105, 65, 40)
        canvas.drawRect(b.left, b.top, b.right, b.bottom, paint)

        val inset = w * 0.09f
        paint.strokeWidth = w * 0.006f
        paint.color = Color.rgb(255, 244, 220)
        canvas.drawRoundRect(
            b.left + inset, b.top + inset,
            b.right - inset, b.bottom - inset,
            w * 0.025f, w * 0.025f, paint
        )

        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(35, 25, 24)
        val offset = w * 0.045f
        val pocketRadius = w * 0.052f

        listOf(
            PointF(b.left + offset, b.top + offset),
            PointF(b.right - offset, b.top + offset),
            PointF(b.left + offset, b.bottom - offset),
            PointF(b.right - offset, b.bottom - offset)
        ).forEach {
            canvas.drawCircle(it.x, it.y, pocketRadius, paint)
        }

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = w * 0.009f
        paint.color = Color.rgb(153, 76, 42)

        val baselineInset = w * 0.17f
        val y1 = b.top + w * 0.20f
        val y2 = b.bottom - w * 0.20f

        canvas.drawLine(
            b.left + baselineInset, y1,
            b.right - baselineInset, y1, paint
        )
        canvas.drawLine(
            b.left + baselineInset, y2,
            b.right - baselineInset, y2, paint
        )

        val radius = w * 0.075f
        listOf(y1, y2).forEach { y ->
            canvas.drawCircle(b.centerX, y, radius, paint)
            canvas.drawCircle(b.left + baselineInset, y, w * 0.025f, paint)
            canvas.drawCircle(b.right - baselineInset, y, w * 0.025f, paint)
        }

        paint.strokeWidth = w * 0.004f
        paint.color = Color.rgb(174, 122, 76)
        canvas.drawCircle(b.centerX, b.centerY, w * 0.13f, paint)
    }

    private fun drawBaseline(canvas: Canvas) {
        val y = boardPoint(striker).y
        linePaint.style = Paint.Style.STROKE
        linePaint.strokeWidth = board.width * 0.003f
        linePaint.color = Color.rgb(70, 120, 190)

        canvas.drawLine(
            board.left + board.width * 0.17f, y,
            board.right - board.width * 0.17f, y, linePaint
        )
    }

    private fun drawCoins(canvas: Canvas) {
        val radius = board.width * 0.022f

        coins.forEach { coin ->
            val p = boardPoint(PointF(coin.x, coin.y))

            paint.style = Paint.Style.FILL
            paint.color = coin.color
            canvas.drawCircle(p.x, p.y, radius, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = radius * 0.13f
            paint.color = Color.rgb(255, 245, 220)
            canvas.drawCircle(p.x, p.y, radius, paint)

            if (coin.label.isNotEmpty()) {
                textPaint.color = Color.WHITE
                textPaint.textSize = radius
                textPaint.textAlign = Paint.Align.CENTER
                canvas.drawText(
                    coin.label, p.x, p.y + radius * 0.35f, textPaint
                )
            }
        }
    }

    private fun drawStrikerAndTarget(canvas: Canvas) {
        val s = boardPoint(striker)
        val t = boardPoint(target)

        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(36, 126, 240)
        canvas.drawCircle(s.x, s.y, board.width * 0.033f, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(2f)
        paint.color = Color.WHITE
        canvas.drawCircle(s.x, s.y, board.width * 0.033f, paint)

        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(225, 55, 72)
        canvas.drawCircle(t.x, t.y, board.width * 0.027f, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(2f)
        paint.color = Color.WHITE
        canvas.drawCircle(t.x, t.y, board.width * 0.027f, paint)
    }

    private fun drawGuides(canvas: Canvas) {
        val s = boardPoint(striker)
        val t = boardPoint(target)

        if (aimEnabled) {
            linePaint.pathEffect = null
            linePaint.color = Color.rgb(35, 125, 240)
            linePaint.strokeWidth = board.width * 0.008f
            linePaint.strokeCap = Paint.Cap.ROUND
            linePaint.style = Paint.Style.STROKE

            canvas.drawLine(s.x, s.y, t.x, t.y, linePaint)
            drawArrow(canvas, s, t)
        }

        if (bankEnabled) {
            val bounce = calculateBankBounce(s, t)

            if (bounce != null) {
                linePaint.color = Color.rgb(155, 65, 210)
                linePaint.strokeWidth = board.width * 0.006f
                linePaint.pathEffect =
                    android.graphics.DashPathEffect(floatArrayOf(12f, 8f), 0f)

                canvas.drawLine(s.x, s.y, bounce.x, bounce.y, linePaint)
                canvas.drawLine(bounce.x, bounce.y, t.x, t.y, linePaint)
                linePaint.pathEffect = null

                paint.style = Paint.Style.FILL
                paint.color = Color.rgb(155, 65, 210)
                canvas.drawCircle(
                    bounce.x, bounce.y, board.width * 0.018f, paint
                )
            }
        }
    }

    private fun calculateBankBounce(s: PointF, t: PointF): PointF? {
        val b = board
        val margin = b.width * 0.06f
        val left = b.left + margin
        val right = b.right - margin
        val top = b.top + margin
        val bottom = b.bottom - margin

        // Reflect the target across each board edge.
        val candidates = listOf(
            PointF(2f * left - t.x, t.y),
            PointF(2f * right - t.x, t.y),
            PointF(t.x, 2f * top - t.y),
            PointF(t.x, 2f * bottom - t.y)
        )

        for (reflected in candidates) {
            val dx = reflected.x - s.x
            val dy = reflected.y - s.y
            if (hypot(dx, dy) < 1f) continue

            val hits = mutableListOf<PointF>()

            if (dx != 0f) {
                val txLeft = (left - s.x) / dx
                val yLeft = s.y + txLeft * dy
                if (txLeft > 0f && yLeft in top..bottom) {
                    hits.add(PointF(left, yLeft))
                }

                val txRight = (right - s.x) / dx
                val yRight = s.y + txRight * dy
                if (txRight > 0f && yRight in top..bottom) {
                    hits.add(PointF(right, yRight))
                }
            }

            if (dy != 0f) {
                val tyTop = (top - s.y) / dy
                val xTop = s.x + tyTop * dx
                if (tyTop > 0f && xTop in left..right) {
                    hits.add(PointF(xTop, top))
                }

                val tyBottom = (bottom - s.y) / dy
                val xBottom = s.x + tyBottom * dx
                if (tyBottom > 0f && xBottom in left..right) {
                    hits.add(PointF(xBottom, bottom))
                }
            }

            val first = hits.minByOrNull {
                hypot(it.x - s.x, it.y - s.y)
            }

            if (first != null) return first
        }

        return null
    }

    private fun drawArrow(canvas: Canvas, start: PointF, end: PointF) {
        val dx = end.x - start.x
        val dy = end.y - start.y
        val length = hypot(dx, dy).coerceAtLeast(1f)
        val ux = dx / length
        val uy = dy / length
        val size = board.width * 0.04f

        val tip = PointF(end.x + ux * size, end.y + uy * size)

        linePaint.color = Color.rgb(30, 150, 95)
        canvas.drawLine(end.x, end.y, tip.x, tip.y, linePaint)

        val path = Path().apply {
            moveTo(tip.x, tip.y)
            lineTo(
                tip.x - ux * size * 0.7f - uy * size * 0.5f,
                tip.y - uy * size * 0.7f + ux * size * 0.5f
            )
            moveTo(tip.x, tip.y)
            lineTo(
                tip.x - ux * size * 0.7f + uy * size * 0.5f,
                tip.y - uy * size * 0.7f - ux * size * 0.5f
            )
        }
        canvas.drawPath(path, linePaint)
    }

    private fun drawLabels(canvas: Canvas) {
        textPaint.color = Color.rgb(35, 42, 58)
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = board.width * 0.034f

        val s = boardPoint(striker)
        val t = boardPoint(target)

        canvas.drawText(
            "STRIKER", s.x, s.y + board.width * 0.075f, textPaint
        )
        canvas.drawText(
            "TARGET", t.x, t.y + board.width * 0.06f, textPaint
        )

        textPaint.textAlign = Paint.Align.LEFT
        textPaint.textSize = dp(12f)
        canvas.drawText(
            if (placingStriker) "স্ট্রাইকারের অবস্থান ট্যাপ করুন"
            else "প্রথম ট্যাপ: লক্ষ্য • পরের ট্যাপ: স্ট্রাইকার",
            dp(10f), dp(22f), textPaint
        )

        if (angleEnabled) {
            val angle = Math.toDegrees(
                atan2(
                    (t.y - s.y).toDouble(),
                    (t.x - s.x).toDouble()
                )
            )
            canvas.drawText(
                "Angle: ${String.format(Locale.US, "%.1f", angle)}°",
                board.left, board.bottom + board.width * 0.075f, textPaint
            )
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_UP) return true

        val b = board
        if (b.width <= 0f || event.x !in b.left..b.right ||
            event.y !in b.top..b.bottom
        ) return true

        val x = ((event.x - b.left) / b.width).coerceIn(0f, 1f)
        val y = ((event.y - b.top) / b.height).coerceIn(0f, 1f)

        if (placingStriker) {
            striker = PointF(x, y)
            placingStriker = false
        } else {
            target = PointF(x, y)
        }

        invalidate()
        return true
    }

    private fun boardPoint(point: PointF) = PointF(
        board.left + point.x * board.width,
        board.top + point.y * board.height
    )

    private fun dp(value: Float) =
        value * resources.displayMetrics.density

    private data class BoardGeometry(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    ) {
        val width get() = right - left
        val height get() = bottom - top
        val centerX get() = (left + right) / 2f
        val centerY get() = (top + bottom) / 2f
    }
}
