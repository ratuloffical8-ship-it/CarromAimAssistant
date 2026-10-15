package com.example.carromaimassistant

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.view.MotionEvent
import android.view.View
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

class CarromGuideView(context: Context) : View(context) {

    private val boardPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var board = BoardGeometry(0f, 0f, 0f, 0f)

    private var striker = PointF(0.30f, 0.72f)
    private var target = PointF(0.66f, 0.34f)
    private var aimEnabled = true
    private var angleEnabled = true
    private var bankEnabled = true
    private var placingStriker = false

    private val coins = mutableListOf<Coin>()

    init {
        isClickable = true
        coins.addAll(
            listOf(
                Coin(0.50f, 0.50f, Color.RED, "Q"),
                Coin(0.46f, 0.50f, Color.BLACK),
                Coin(0.54f, 0.50f, Color.WHITE),
                Coin(0.50f, 0.46f, Color.BLACK),
                Coin(0.50f, 0.54f, Color.WHITE),
                Coin(0.44f, 0.45f, Color.BLACK),
                Coin(0.56f, 0.55f, Color.WHITE)
            )
        )
    }

    data class Coin(
        val x: Float,
        val y: Float,
        val color: Int,
        val label: String = ""
    )

    fun setGuideOptions(
        aim: Boolean,
        angle: Boolean,
        bank: Boolean
    ) {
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

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val side = min(
            width - dp(28f),
            height - dp(64f)
        ).coerceAtLeast(dp(100f))

        val left = (width - side) / 2f
        val top = dp(38f) + ((height - dp(38f) - side) / 2f)
            .coerceAtLeast(0f)

        board = BoardGeometry(left, top, left + side, top + side)

        drawBoard(canvas)
        drawBaseline(canvas)
        drawCoins(canvas)
        drawStriker(canvas)
        drawAimGuides(canvas)
        drawAngle(canvas)
        drawInstructions(canvas)
    }

    private fun drawBoard(canvas: Canvas) {
        val b = board
        val w = b.width

        boardPaint.style = Paint.Style.FILL
        boardPaint.color = Color.rgb(239, 211, 159)
        canvas.drawRect(b.left, b.top, b.right, b.bottom, boardPaint)

        boardPaint.style = Paint.Style.STROKE
        boardPaint.strokeWidth = w * 0.018f
        boardPaint.color = Color.rgb(105, 65, 40)
        canvas.drawRect(b.left, b.top, b.right, b.bottom, boardPaint)

        boardPaint.strokeWidth = w * 0.006f
        boardPaint.color = Color.rgb(255, 244, 220)
        val inset = w * 0.09f
        canvas.drawRoundRect(
            b.left + inset,
            b.top + inset,
            b.right - inset,
            b.bottom - inset,
            w * 0.025f,
            w * 0.025f,
            boardPaint
        )

        val pocketRadius = w * 0.052f
        boardPaint.style = Paint.Style.FILL
        boardPaint.color = Color.rgb(35, 25, 24)

        val offset = w * 0.045f
        val pockets = listOf(
            PointF(b.left + offset, b.top + offset),
            PointF(b.right - offset, b.top + offset),
            PointF(b.left + offset, b.bottom - offset),
            PointF(b.right - offset, b.bottom - offset)
        )

        pockets.forEach {
            canvas.drawCircle(it.x, it.y, pocketRadius, boardPaint)
        }

        boardPaint.style = Paint.Style.STROKE
        boardPaint.strokeWidth = w * 0.009f
        boardPaint.color = Color.rgb(153, 76, 42)

        val baselineInset = w * 0.17f
        val baselineY1 = b.top + w * 0.20f
        val baselineY2 = b.bottom - w * 0.20f

        canvas.drawLine(
            b.left + baselineInset, baselineY1,
            b.right - baselineInset, baselineY1, boardPaint
        )
        canvas.drawLine(
            b.left + baselineInset, baselineY2,
            b.right - baselineInset, baselineY2, boardPaint
        )

        val circleRadius = w * 0.075f
        listOf(baselineY1, baselineY2).forEach { y ->
            canvas.drawCircle(b.centerX, y, circleRadius, boardPaint)
            canvas.drawCircle(
                b.left + baselineInset, y, w * 0.025f, boardPaint
            )
            canvas.drawCircle(
                b.right - baselineInset, y, w * 0.025f, boardPaint
            )
        }

        boardPaint.style = Paint.Style.STROKE
        boardPaint.strokeWidth = w * 0.004f
        boardPaint.color = Color.rgb(174, 122, 76)
        canvas.drawCircle(b.centerX, b.centerY, w * 0.13f, boardPaint)
    }

    private fun drawBaseline(canvas: Canvas) {
        val b = board
        val y = boardPoint(striker).y

        boardPaint.style = Paint.Style.STROKE
        boardPaint.strokeWidth = b.width * 0.003f
        boardPaint.color = Color.rgb(70, 120, 190)

        canvas.drawLine(
            b.left + b.width * 0.17f,
            y,
            b.right - b.width * 0.17f,
            y,
            boardPaint
        )
    }

    private fun drawCoins(canvas: Canvas) {
        val radius = board.width * 0.022f

        coins.forEach { coin ->
            val p = boardPoint(PointF(coin.x, coin.y))

            boardPaint.style = Paint.Style.FILL
            boardPaint.color = coin.color
            canvas.drawCircle(p.x, p.y, radius, boardPaint)

            boardPaint.style = Paint.Style.STROKE
            boardPaint.strokeWidth = radius * 0.13f
            boardPaint.color = Color.rgb(255, 245, 220)
            canvas.drawCircle(p.x, p.y, radius, boardPaint)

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

    private fun drawStriker(canvas: Canvas) {
        val p = boardPoint(striker)
        val radius = board.width * 0.033f

        boardPaint.style = Paint.Style.FILL
        boardPaint.color = Color.rgb(36, 126, 240)
        canvas.drawCircle(p.x, p.y, radius, boardPaint)

        boardPaint.style = Paint.Style.STROKE
        boardPaint.strokeWidth = dp(2f)
        boardPaint.color = Color.WHITE
        canvas.drawCircle(p.x, p.y, radius, boardPaint)

        textPaint.color = Color.rgb(35, 42, 58)
        textPaint.textSize = board.width * 0.035f
        textPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(
            "STRIKER",
            p.x,
            p.y + radius + board.width * 0.04f,
            textPaint
        )

        val t = boardPoint(target)
        boardPaint.style = Paint.Style.FILL
        boardPaint.color = Color.rgb(225, 55, 72)
        canvas.drawCircle(t.x, t.y, board.width * 0.027f, boardPaint)

        boardPaint.style = Paint.Style.STROKE
        boardPaint.strokeWidth = dp(2f)
        boardPaint.color = Color.WHITE
        canvas.drawCircle(t.x, t.y, board.width * 0.027f, boardPaint)

        textPaint.color = Color.rgb(35, 42, 58)
        textPaint.textSize = board.width * 0.034f
        canvas.drawText(
            "TARGET",
            t.x,
            t.y + board.width * 0.06f,
            textPaint
        )
    }

    private fun drawAimGuides(canvas: Canvas) {
        val s = boardPoint(striker)
        val t = boardPoint(target)

        if (aimEnabled) {
            linePaint.color = Color.rgb(35, 125, 240)
            linePaint.strokeWidth = board.width * 0.008f
            linePaint.style = Paint.Style.STROKE
            linePaint.strokeCap = Paint.Cap.ROUND

            canvas.drawLine(s.x, s.y, t.x, t.y, linePaint)

            drawArrow(canvas, s, t, linePaint.color)
        }

        if (bankEnabled) {
            val bounce = CarromBoardAnalyzer.calculateBankBounce(
                s, t, board.left, board.top, board.right, board.bottom
            )

            if (bounce != null) {
                linePaint.color = Color.rgb(155, 65, 210)
                linePaint.strokeWidth = board.width * 0.008f
                linePaint.pathEffect =
                    android.graphics.DashPathEffect(floatArrayOf(12f, 8f), 0f)

                canvas.drawLine(s.x, s.y, bounce.x, bounce.y, linePaint)
                canvas.drawLine(bounce.x, bounce.y, t.x, t.y, linePaint)

                linePaint.pathEffect = null
                boardPaint.style = Paint.Style.FILL
                boardPaint.color = linePaint.color
                canvas.drawCircle(
                    bounce.x, bounce.y, board.width * 0.018f, boardPaint
                )
            }
        }
    }

    private fun drawArrow(
        canvas: Canvas,
        start: PointF,
        end: PointF,
        color: Int
    ) {
        val dx = end.x - start.x
        val dy = end.y - start.y
        val length = hypot(dx, dy).coerceAtLeast(1f)
        val ux = dx / length
        val uy = dy / length
        val size = board.width * 0.04f

        val tip = PointF(
            end.x + ux * size,
            end.y + uy * size
        )

        linePaint.color = Color.rgb(30, 150, 95)
        linePaint.strokeWidth = board.width * 0.009f
        canvas.drawLine(end.x, end.y, tip.x, tip.y, linePaint)

        val path = Path()
        path.moveTo(tip.x, tip.y)
        path.lineTo(
            tip.x - ux * size * 0.7f - uy * size * 0.5f,
            tip.y - uy * size * 0.7f + ux * size * 0.5f
        )
        path.moveTo(tip.x, tip.y)
        path.lineTo(
            tip.x - ux * size * 0.7f + uy * size * 0.5f,
            tip.y - uy * size * 0.7f - ux * size * 0.5f
        )
        canvas.drawPath(path, linePaint)
    }

    private fun drawAngle(canvas: Canvas) {
        if (!angleEnabled) return

        val s = boardPoint(striker)
        val t = boardPoint(target)
        val angle = Math.toDegrees(
            atan2(
                (t.y - s.y).toDouble(),
                (t.x - s.x).toDouble()
            )
        )

        textPaint.color = Color.rgb(35, 42, 58)
        textPaint.textSize = board.width * 0.045f
        textPaint.textAlign = Paint.Align.LEFT

        canvas.drawText(
            "Angle: ${"%.1f".format(java.util.Locale.US, angle)}°",
            board.left,
            board.bottom + board.width * 0.075f,
            textPaint
        )
    }

    private fun drawInstructions(canvas: Canvas) {
        textPaint.color = Color.DKGRAY
        textPaint.textSize = dp(12f)
        textPaint.textAlign = Paint.Align.LEFT

        canvas.drawText(
            if (placingStriker) "ট্যাপ করে স্ট্রাইকার বসান"
            else "ট্যাপ করে লক্ষ্য অবস্থান পরিবর্তন করুন",
            dp(10f),
            dp(22f),
            textPaint
        )
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_UP) return true

        val b = board
        if (event.x !in b.left..b.right || event.y !in b.top..b.bottom) {
            return true
        }

        val x = ((event.x - b.left) / b.width).coerceIn(0f, 1f)
        val y = ((event.y - b.top) / b.height).coerceIn(0f, 1f)

        if (placingStriker) {
            striker = PointF(x, y)
        } else {
            target = PointF(x, y)
        }

        placingStriker = !placingStriker
        invalidate()
        return true
    }

    fun beginStrikerPlacement() {
        placingStriker = true
        invalidate()
    }

    private fun boardPoint(point: PointF): PointF =
        PointF(
            board.left + point.x * board.width,
            board.top + point.y * board.height
        )

    private fun dp(value: Float): Float =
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
