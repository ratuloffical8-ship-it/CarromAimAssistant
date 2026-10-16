/*
 * File: AimOverlayView.kt
 * Path: app/src/main/java/com/example/carromaimassistant/AimOverlayView.kt
 * Status: নতুন ফাইল
 *
 * কাজ:
 * - গেমের আসল বোর্ডের ওপর পুরো স্ক্রিন জুড়ে স্বচ্ছ overlay হিসেবে aim guide আঁকা
 * - সেরা Direct shot: striker → ghost ball → গুটি → পকেট
 * - সেরা Bank shot: striker → দেয়াল → ghost ball (ড্যাশ লাইন)
 * - Aim angle ও Cut angle লেখা দেখানো
 * - Calibration মোডে বোর্ডের ফ্রেম, পকেট ও শনাক্ত গুটির বৃত্ত দেখানো
 *
 * নোট:
 * - এই view-র সব অবস্থান স্ক্রিন পিক্সেলে; window অবশ্যই (0,0) তে পুরো স্ক্রিন মাপে বসাতে হবে।
 * - আঁকার রঙ ইচ্ছাকৃতভাবে নীল/সবুজ/হলুদ/বেগুনি, যাতে ক্যাপচারে গুটি হিসেবে
 *   ভুল শনাক্ত না হয়।
 */

package com.example.carromaimassistant

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.view.View
import java.util.Locale
import kotlin.math.max

class AimOverlayView(context: Context) : View(context) {

    /** Calibration মোডে ফ্রেম ও শনাক্ত গুটি দেখানো হয়। */
    var showFrame: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private var plan: ShotPlan = ShotPlan.EMPTY
    private var coins: List<CarromBoardAnalyzer.Piece> = emptyList()
    private var statusText: String = ""

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val cyan = Color.rgb(0, 229, 255)
    private val green = Color.rgb(0, 230, 118)
    private val yellow = Color.rgb(255, 235, 59)
    private val purple = Color.rgb(213, 0, 249)
    private val frameBlue = Color.rgb(64, 196, 255)

    /** মূল থ্রেডে ডাকতে হবে: সর্বশেষ ফলাফল থেকে শট হিসাব করে আবার আঁকে। */
    fun refresh() {
        val board = AssistantState.board
        val striker = AssistantState.striker
        val result = CarromAnalysisStore.getLatestResult()
        val error = CarromAnalysisStore.getLatestError()

        if (board != null && striker != null && result != null) {
            coins = result.coins
            plan = ShotPlanner.plan(
                board = board,
                striker = striker,
                coins = result.coins,
                filter = AssistantState.targetFilter,
                includeQueen = AssistantState.includeQueen,
                includeBank = AssistantState.showBank
            )
            statusText = error ?: result.message
        } else {
            coins = emptyList()
            plan = ShotPlan.EMPTY
            statusText = error ?: "বিশ্লেষণের অপেক্ষায়…"
        }

        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val board = AssistantState.board ?: return
        if (!board.isValid()) return

        if (showFrame) drawFrame(canvas, board)

        if (AssistantState.showAim) {
            // বিকল্প শট হালকা, সেরা শট সবার ওপরে
            for (i in plan.direct.indices.reversed()) {
                drawDirect(canvas, plan.direct[i], board, i == 0)
            }
        }

        if (AssistantState.showBank) {
            plan.bestBank?.let { drawBank(canvas, it, board) }
        }

        drawInfo(canvas, board)
    }

    private fun drawFrame(canvas: Canvas, board: Board) {
        paint.pathEffect = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(2f)
        paint.color = frameBlue

        canvas.drawRect(board.left, board.top, board.right, board.bottom, paint)

        // পকেট
        for (p in CarromGeometry.pockets(board)) {
            canvas.drawCircle(p.x, p.y, board.pocketRadius, paint)
        }

        // মাঝের বৃত্ত ও কেন্দ্র-চিহ্ন (মিলানোর সুবিধার জন্য)
        val c = board.center
        paint.strokeWidth = dp(1f)
        canvas.drawCircle(c.x, c.y, board.side * 0.13f, paint)
        canvas.drawLine(c.x - dp(8f), c.y, c.x + dp(8f), c.y, paint)
        canvas.drawLine(c.x, c.y - dp(8f), c.x, c.y + dp(8f), paint)

        // শনাক্ত গুটি
        paint.strokeWidth = dp(1.5f)
        paint.color = yellow
        for (coin in coins) {
            canvas.drawCircle(coin.center.x, coin.center.y, coin.radius, paint)
        }
    }

    private fun drawDirect(
        canvas: Canvas,
        shot: Shot,
        board: Board,
        primary: Boolean
    ) {
        val alpha = if (primary) 255 else 80
        val width = if (primary) dp(3f) else dp(2f)

        paint.pathEffect = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = width
        paint.strokeCap = Paint.Cap.ROUND

        // স্ট্রাইকারের পথ
        paint.color = withAlpha(cyan, alpha)
        canvas.drawLine(
            shot.striker.x, shot.striker.y,
            shot.ghost.x, shot.ghost.y, paint
        )
        canvas.drawCircle(shot.ghost.x, shot.ghost.y, board.strikerRadius, paint)

        // গুটির পথ (পকেটের দিকে)
        paint.color = withAlpha(green, alpha)
        canvas.drawLine(
            shot.target.x, shot.target.y,
            shot.pocket.x, shot.pocket.y, paint
        )
        drawArrowHead(canvas, shot.target, shot.pocket, dp(12f))

        // টার্গেট গুটির বৃত্ত
        paint.color = withAlpha(yellow, alpha)
        canvas.drawCircle(
            shot.target.x, shot.target.y,
            board.coinRadius * 1.25f, paint
        )
    }

    private fun drawBank(canvas: Canvas, shot: Shot, board: Board) {
        val bounce = shot.bounce ?: return

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(3f)
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = purple
        paint.pathEffect = DashPathEffect(floatArrayOf(dp(10f), dp(8f)), 0f)

        canvas.drawLine(
            shot.striker.x, shot.striker.y, bounce.x, bounce.y, paint
        )
        canvas.drawLine(
            bounce.x, bounce.y, shot.ghost.x, shot.ghost.y, paint
        )

        paint.pathEffect = null
        canvas.drawCircle(shot.ghost.x, shot.ghost.y, board.strikerRadius, paint)

        paint.color = green
        canvas.drawLine(
            shot.target.x, shot.target.y,
            shot.pocket.x, shot.pocket.y, paint
        )
        drawArrowHead(canvas, shot.target, shot.pocket, dp(12f))

        paint.style = Paint.Style.FILL
        paint.color = purple
        canvas.drawCircle(bounce.x, bounce.y, dp(6f), paint)
    }

    private fun drawArrowHead(canvas: Canvas, from: Pt, to: Pt, size: Float) {
        val d = (to - from).normalized()
        val nx = -d.y
        val ny = d.x
        val bx = to.x - d.x * size
        val by = to.y - d.y * size

        canvas.drawLine(to.x, to.y, bx + nx * size * 0.5f, by + ny * size * 0.5f, paint)
        canvas.drawLine(to.x, to.y, bx - nx * size * 0.5f, by - ny * size * 0.5f, paint)
    }

    private fun drawInfo(canvas: Canvas, board: Board) {
        val lines = ArrayList<String>()

        val direct = plan.bestDirect
        val bank = plan.bestBank

        if (AssistantState.showAngle) {
            if (AssistantState.showAim && direct != null) {
                lines.add(
                    "Aim: ${fmt(direct.aimAngleDeg)}°   Cut: ${fmt(direct.cutAngleDeg)}°"
                )
            }
            if (AssistantState.showBank && bank != null) {
                lines.add("Bank: ${fmt(bank.aimAngleDeg)}°   Cut: ${fmt(bank.cutAngleDeg)}°")
            }
        }

        val noShot = (!AssistantState.showAim || direct == null) &&
            (!AssistantState.showBank || bank == null)

        if (showFrame || noShot) {
            lines.add(
                if (noShot && !showFrame && coins.isNotEmpty()) {
                    "পরিষ্কার শট পাওয়া যায়নি"
                } else {
                    statusText
                }
            )
        }

        if (lines.isEmpty()) return

        textPaint.style = Paint.Style.FILL
        textPaint.color = yellow
        textPaint.textSize = dp(14f)
        textPaint.textAlign = Paint.Align.LEFT

        val lineH = dp(20f)
        var maxW = 0f
        for (l in lines) maxW = max(maxW, textPaint.measureText(l))

        val boxH = lineH * lines.size + dp(8f)
        val left = dp(12f)
        val top = (board.top - dp(10f) - boxH).coerceAtLeast(dp(48f))

        boxPaint.style = Paint.Style.FILL
        boxPaint.color = Color.argb(110, 0, 0, 0)
        canvas.drawRoundRect(
            left, top, left + maxW + dp(16f), top + boxH,
            dp(6f), dp(6f), boxPaint
        )

        var y = top + dp(4f) + lineH * 0.75f
        for (l in lines) {
            canvas.drawText(l, left + dp(8f), y, textPaint)
            y += lineH
        }
    }

    private fun fmt(v: Float): String = String.format(Locale.US, "%.1f", v)

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    private fun dp(value: Float): Float =
        value * resources.displayMetrics.density
}
