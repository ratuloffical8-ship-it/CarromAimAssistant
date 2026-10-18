/*
 * File: AimOverlayView.kt
 * Path: app/src/main/java/com/example/carromaimassistant/AimOverlayView.kt
 * Status: আপডেট
 *
 * কাজ:
 * - গেমের বোর্ডের ওপর পুরো স্ক্রিন জুড়ে স্বচ্ছ overlay হিসেবে aim guide আঁকা
 * - প্রতিটি টার্গেট গুটির জন্য হালকা সবুজ লাইন: কোন পকেটে যাবে + হলুদ বিন্দু: গুটির কোথায় মারতে হবে
 * - কমলা: striker কোথায় বসাতে হবে (বৃত্ত) ও সেখান থেকে সেরা শটের লাইন
 * - নীল (cyan): বর্তমান striker যেখানে আছে সেখান থেকে সেরা শট
 * - বেগুনি ড্যাশ: Bank shot
 * - Aim angle, Cut angle ও আনুমানিক Power % লেখা
 * - Detection মোডে বোর্ড, পকেট, শনাক্ত গুটি ও striker-এর বৃত্ত
 *
 * নোট:
 * - আঁকা লাইন ক্যাপচারে ঢুকে শনাক্তকরণ নষ্ট না করতে: তীর পকেটের কিনারায় থামে
 *   (পকেটের কালো অংশ ঢাকে না), আর Detection-এর বৃত্ত গুটির কিনারার বাইরে থাকে।
 * - ফলাফল বদলালে তবেই আবার আঁকা হয়।
 * - window অবশ্যই (0,0) তে পুরো স্ক্রিন মাপে বসাতে হবে।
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

    private var board: Board? = null
    private var striker: Pt? = null
    private var coins: List<CarromBoardAnalyzer.Piece> = emptyList()
    private var plan: ShotPlan = ShotPlan.EMPTY
    private var statusText: String = ""
    private var targetLabel: String = ""
    private var lastKey: List<Any?>? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val cyan = Color.rgb(0, 229, 255)
    private val green = Color.rgb(0, 230, 118)
    private val yellow = Color.rgb(255, 235, 59)
    private val purple = Color.rgb(213, 0, 249)
    private val orange = Color.rgb(255, 152, 0)
    private val frameBlue = Color.rgb(64, 196, 255)

    /** মূল থ্রেডে ডাকতে হবে: সর্বশেষ ফলাফল থেকে শট হিসাব করে দরকার হলে আবার আঁকে। */
    fun refresh() {
        val result = CarromAnalysisStore.getLatestResult()
        val error = CarromAnalysisStore.getLatestError()

        val newBoard = result?.board
        val newStriker = result?.striker
        val newCoins = result?.coins ?: emptyList()
        val myColor = result?.myColor

        val newPlan = if (newBoard != null) {
            ShotPlanner.plan(
                board = newBoard,
                striker = newStriker,
                coins = newCoins,
                filter = AssistantState.targetFilter,
                myColor = myColor,
                includeQueen = AssistantState.includeQueen,
                includeBank = AssistantState.showBank
            )
        } else {
            ShotPlan.EMPTY
        }

        val newStatus = error ?: result?.message ?: "বিশ্লেষণের অপেক্ষায়…"
        val newTarget = ShotPlanner
            .effectiveFilter(AssistantState.targetFilter, myColor).label

        val key = listOf(
            newBoard, newStriker, newCoins, newPlan, newStatus, newTarget,
            AssistantState.showAim, AssistantState.showAngle,
            AssistantState.showBank, AssistantState.showDebug,
            AssistantState.showCoinGuides
        )
        if (key == lastKey) return
        lastKey = key

        board = newBoard
        striker = newStriker
        coins = newCoins
        plan = newPlan
        statusText = newStatus
        targetLabel = newTarget

        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val b = board ?: run {
            drawInfo(canvas, null)
            return
        }

        if (AssistantState.showDebug) drawDebug(canvas, b)

        if (AssistantState.showCoinGuides) {
            for (g in plan.guides) drawGuide(canvas, g, b)
        }

        if (AssistantState.showAim) {
            val rec = recommendedToShow()
            if (rec != null) drawRecommended(canvas, rec, b)

            // বর্তমান striker থেকে: বিকল্প হালকা, সেরা শট সবার ওপরে
            for (i in plan.direct.indices.reversed()) {
                drawDirect(canvas, plan.direct[i], b, i == 0)
            }
        }

        if (AssistantState.showBank) {
            plan.bestBank?.let { drawBank(canvas, it, b) }
        }

        drawInfo(canvas, b)
    }

    /** বর্তমান striker-এর শট প্রায় সমান ভালো হলে আলাদা পরামর্শ দেখানো হয় না। */
    private fun recommendedToShow(): Shot? {
        val rec = plan.bestRecommended ?: return null
        val cur = plan.bestDirect ?: return rec
        return if (rec.score < cur.score - 3f) rec else null
    }

    private fun drawDebug(canvas: Canvas, b: Board) {
        paint.pathEffect = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(2f)
        paint.color = frameBlue

        canvas.drawRect(b.left, b.top, b.right, b.bottom, paint)

        // পকেট-বৃত্ত পকেটের কিনারার বাইরে, যাতে কালো অংশ ঢাকা না পড়ে
        for (p in CarromGeometry.pockets(b)) {
            canvas.drawCircle(p.x, p.y, b.pocketRadius * 1.25f, paint)
        }

        paint.strokeWidth = dp(1.5f)
        paint.color = yellow
        for (coin in coins) {
            canvas.drawCircle(coin.center.x, coin.center.y, coin.radius * 1.4f, paint)
        }

        val s = striker
        if (s != null) {
            paint.color = green
            canvas.drawCircle(s.x, s.y, b.strikerRadius * 1.3f, paint)
        }
    }

    /** তীরের মাথা পকেটের কিনারায় থামে, কেন্দ্রে নয়। */
    private fun rimPoint(from: Pt, pocket: Pt, board: Board): Pt {
        val u = (pocket - from).normalized()
        return pocket - u * (board.pocketRadius * 1.1f)
    }

    private fun drawGuide(canvas: Canvas, g: CoinGuide, board: Board) {
        val end = rimPoint(g.target, g.pocket, board)

        paint.pathEffect = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(2f)
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = withAlpha(green, 130)
        canvas.drawLine(g.target.x, g.target.y, end.x, end.y, paint)
        drawArrowHead(canvas, g.target, end, dp(9f))

        // গুটির যে বিন্দুতে মারতে হবে
        paint.style = Paint.Style.FILL
        paint.color = withAlpha(yellow, 230)
        canvas.drawCircle(g.hit.x, g.hit.y, dp(3.5f), paint)
    }

    private fun drawRecommended(canvas: Canvas, shot: Shot, board: Board) {
        paint.pathEffect = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(3f)
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = orange

        // striker বসানোর জায়গা ("S")
        canvas.drawCircle(shot.striker.x, shot.striker.y, board.strikerRadius, paint)

        textPaint.style = Paint.Style.FILL
        textPaint.color = orange
        textPaint.textSize = dp(16f)
        textPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(
            "S", shot.striker.x,
            shot.striker.y - board.strikerRadius - dp(4f), textPaint
        )

        // সেখান থেকে গুটির দিকে মারার লাইন; শেষের ছেঁড়া বৃত্ত = ধাক্কার মুহূর্তে striker
        canvas.drawLine(
            shot.striker.x, shot.striker.y,
            shot.ghost.x, shot.ghost.y, paint
        )
        drawArrowHead(canvas, shot.striker, shot.ghost, dp(10f))
        drawGhost(canvas, shot.ghost, board, orange)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(3f)

        // গুটি থেকে পকেট
        val end = rimPoint(shot.target, shot.pocket, board)
        paint.color = green
        canvas.drawLine(shot.target.x, shot.target.y, end.x, end.y, paint)
        drawArrowHead(canvas, shot.target, end, dp(12f))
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
        drawArrowHead(canvas, shot.striker, shot.ghost, dp(10f))
        drawGhost(canvas, shot.ghost, board, cyan)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = width
        paint.color = withAlpha(cyan, alpha)

        // গুটির পথ (পকেটের দিকে)
        val end = rimPoint(shot.target, shot.pocket, board)
        paint.color = withAlpha(green, alpha)
        canvas.drawLine(shot.target.x, shot.target.y, end.x, end.y, paint)
        drawArrowHead(canvas, shot.target, end, dp(12f))

        // গুটির যে বিন্দুতে মারতে হবে
        val u = (shot.pocket - shot.target).normalized()
        val contact = shot.target - u * board.coinRadius
        paint.style = Paint.Style.FILL
        paint.color = withAlpha(yellow, alpha)
        canvas.drawCircle(contact.x, contact.y, dp(5f), paint)
        paint.style = Paint.Style.STROKE
    }

    /** ধাক্কার মুহূর্তে striker কোথায় থাকবে: হালকা ছেঁড়া বৃত্ত (লক্ষ্য নয়)। */
    private fun drawGhost(canvas: Canvas, g: Pt, board: Board, color: Int) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1.5f)
        paint.color = withAlpha(color, 150)
        paint.pathEffect = DashPathEffect(floatArrayOf(dp(5f), dp(4f)), 0f)
        canvas.drawCircle(g.x, g.y, board.strikerRadius, paint)
        paint.pathEffect = null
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

        val end = rimPoint(shot.target, shot.pocket, board)
        paint.color = green
        canvas.drawLine(shot.target.x, shot.target.y, end.x, end.y, paint)
        drawArrowHead(canvas, shot.target, end, dp(12f))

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

    private fun drawInfo(canvas: Canvas, b: Board?) {
        val lines = ArrayList<String>()

        val direct = plan.bestDirect
        val bank = plan.bestBank
        val rec = recommendedToShow()

        if (b != null && AssistantState.showAngle) {
            if (AssistantState.showAim && rec != null) {
                lines.add(
                    "কমলা S জায়গায় striker বসান → Aim: ${fmt(rec.aimAngleDeg)}°" +
                        "   Cut: ${fmt(rec.cutAngleDeg)}°" +
                        "   Power ~${CarromGeometry.estimatePowerPercent(rec, b)}%"
                )
            }
            if (AssistantState.showAim && direct != null) {
                lines.add(
                    "এখান থেকে → Aim: ${fmt(direct.aimAngleDeg)}°" +
                        "   Cut: ${fmt(direct.cutAngleDeg)}°" +
                        "   Power ~${CarromGeometry.estimatePowerPercent(direct, b)}%"
                )
            }
            if (AssistantState.showBank && bank != null) {
                lines.add(
                    "Bank: ${fmt(bank.aimAngleDeg)}°   Cut: ${fmt(bank.cutAngleDeg)}°" +
                        "   Power ~${CarromGeometry.estimatePowerPercent(bank, b)}%"
                )
            }
        }

        val hasShot = (AssistantState.showAim && (direct != null || rec != null)) ||
            (AssistantState.showBank && bank != null)

        if (AssistantState.showDebug) {
            lines.add("$statusText  [$targetLabel]")
        } else if (!hasShot && b != null) {
            lines.add("পরিষ্কার শট পাওয়া যায়নি")
        } else if (b == null) {
            lines.add(statusText)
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
        val top = if (b != null) {
            (b.top - dp(10f) - boxH).coerceAtLeast(dp(48f))
        } else {
            dp(60f)
        }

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
