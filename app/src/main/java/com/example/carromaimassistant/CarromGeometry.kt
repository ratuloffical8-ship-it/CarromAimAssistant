/*
 * File: CarromGeometry.kt
 * Path: app/src/main/java/com/example/carromaimassistant/CarromGeometry.kt
 * Status: নতুন ফাইল
 *
 * কাজ:
 * - বোর্ডের মাপ (গুটি, স্ট্রাইকার, পকেট) Carrom Pool-এর স্ক্রিনশট মেপে পাওয়া অনুপাতে ধরা
 * - ৪ পকেটের কেন্দ্র থেকে বোর্ড তৈরি (Board.fromPocketCenters)
 * - ৪টি পকেটের অবস্থান বের করা
 * - Ghost-ball পদ্ধতিতে Direct Shot হিসাব করা
 * - এক দেয়ালে ঠোকর (Bank Shot) হিসাব করা
 * - পথে অন্য গুটি আছে কিনা (blocking) যাচাই করা
 * - Aim angle ও Cut angle বের করা
 *
 * নোট: এই ফাইলে কোনো Android ক্লাস নেই, তাই এটি নিরাপদে টেস্ট করা যায়।
 * সব মান স্ক্রিন পিক্সেলে (x ডানে বাড়ে, y নিচে বাড়ে)।
 */

package com.example.carromaimassistant

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/** ২D বিন্দু / ভেক্টর। */
data class Pt(val x: Float, val y: Float) {
    operator fun plus(o: Pt) = Pt(x + o.x, y + o.y)
    operator fun minus(o: Pt) = Pt(x - o.x, y - o.y)
    operator fun times(k: Float) = Pt(x * k, y * k)

    fun dot(o: Pt): Float = x * o.x + y * o.y
    fun length(): Float = hypot(x, y)
    fun distanceTo(o: Pt): Float = hypot(x - o.x, y - o.y)

    fun normalized(): Pt {
        val l = length()
        return if (l < 1e-6f) Pt(0f, 0f) else Pt(x / l, y / l)
    }
}

/**
 * বোর্ডের খেলার জায়গা (বর্গাকার)।
 * অনুপাতগুলো Carrom Pool-এর স্ক্রিনশট মেপে বের করা (side = খেলার জায়গার প্রস্থ)।
 */
data class Board(val left: Float, val top: Float, val side: Float) {

    companion object {
        const val COIN_RADIUS_RATIO = 0.027f
        const val STRIKER_RADIUS_RATIO = 0.038f
        const val POCKET_RADIUS_RATIO = 0.05f

        /** পকেটের কেন্দ্র বোর্ডের কিনারা থেকে side-এর এই অনুপাতে ভেতরে। */
        const val POCKET_INSET_RATIO = 0.054f
        const val MIN_SIDE = 120f

        /** ৪ পকেটের কেন্দ্র (স্ক্রিন পিক্সেল) থেকে বোর্ড তৈরি। */
        fun fromPocketCenters(
            left: Float,
            top: Float,
            right: Float,
            bottom: Float
        ): Board {
            val spacing = ((right - left) + (bottom - top)) / 2f
            val side = spacing / (1f - 2f * POCKET_INSET_RATIO)
            return Board(
                left - POCKET_INSET_RATIO * side,
                top - POCKET_INSET_RATIO * side,
                side
            )
        }
    }

    val right: Float get() = left + side
    val bottom: Float get() = top + side
    val center: Pt get() = Pt(left + side / 2f, top + side / 2f)

    val coinRadius: Float get() = side * COIN_RADIUS_RATIO
    val strikerRadius: Float get() = side * STRIKER_RADIUS_RATIO
    val pocketRadius: Float get() = side * POCKET_RADIUS_RATIO

    /** পকেটের কেন্দ্র দুই দেয়াল থেকে এতটা ভেতরে। */
    val pocketInset: Float get() = side * POCKET_INSET_RATIO

    fun isValid(): Boolean = side >= MIN_SIDE

    /** গুটির কেন্দ্র যে এলাকার ভেতরে থাকতে পারে। */
    fun containsForCoin(p: Pt): Boolean {
        val r = coinRadius
        return p.x in (left + r)..(right - r) && p.y in (top + r)..(bottom - r)
    }

    /** স্ট্রাইকারের কেন্দ্র যে এলাকার ভেতরে থাকতে পারে। */
    fun containsForStriker(p: Pt): Boolean {
        val r = strikerRadius
        return p.x in (left + r)..(right - r) && p.y in (top + r)..(bottom - r)
    }
}

enum class ShotType { DIRECT, BANK }

/** একটি হিসাব করা শট। */
data class Shot(
    val type: ShotType,
    val striker: Pt,
    val target: Pt,
    val pocket: Pt,
    /** গুটির সাথে ধাক্কার মুহূর্তে স্ট্রাইকারের কেন্দ্র। */
    val ghost: Pt,
    /** Bank shot হলে দেয়ালের ঠোকর বিন্দু, নইলে null। */
    val bounce: Pt?,
    /** স্ট্রাইকার যেদিকে তাক করতে হবে (Direct: ghost, Bank: bounce)। */
    val aimPoint: Pt,
    /** ওপর = 0°, ঘড়ির কাঁটার দিকে বাড়ে (০..৩৬০)। */
    val aimAngleDeg: Float,
    /** গুটির কাটা কোণ (০° = সোজা ধাক্কা)। */
    val cutAngleDeg: Float,
    val strikerPathLength: Float,
    val targetPathLength: Float,
    /** কম স্কোর = ভালো শট। */
    val score: Float
)

object CarromGeometry {

    /** এর চেয়ে বেশি কাটা কোণে গুটি পকেটে পাঠানো বাস্তবে সম্ভব নয়। */
    const val MAX_CUT_DEGREES = 75f

    private const val DISTANCE_WEIGHT = 40f
    private const val BANK_PENALTY = 18f

    /** পকেট: বামে-ওপর, ডানে-ওপর, বামে-নিচ, ডানে-নিচ। */
    fun pockets(board: Board): List<Pt> {
        val i = board.pocketInset
        return listOf(
            Pt(board.left + i, board.top + i),
            Pt(board.right - i, board.top + i),
            Pt(board.left + i, board.bottom - i),
            Pt(board.right - i, board.bottom - i)
        )
    }

    /** বিন্দু p থেকে রেখাংশ a-b এর ন্যূনতম দূরত্ব। */
    fun distancePointToSegment(p: Pt, a: Pt, b: Pt): Float {
        val ab = b - a
        val len2 = ab.dot(ab)
        if (len2 < 1e-9f) return p.distanceTo(a)
        val t = ((p - a).dot(ab) / len2).coerceIn(0f, 1f)
        return p.distanceTo(a + ab * t)
    }

    /**
     * from → to পথে কোনো obstacle কেন্দ্র clearance-এর চেয়ে কাছে না থাকলে true।
     * (সামান্য সহনশীলতা ২%)
     */
    fun isPathClear(
        from: Pt,
        to: Pt,
        clearance: Float,
        obstacles: List<Pt>
    ): Boolean {
        val limit = clearance * 0.98f
        for (o in obstacles) {
            if (distancePointToSegment(o, from, to) < limit) return false
        }
        return true
    }

    /**
     * Ghost ball: গুটিকে পকেটে পাঠাতে হলে স্ট্রাইকারের কেন্দ্র
     * গুটির কেন্দ্র থেকে পকেটের উল্টো দিকে (গুটি ব্যাসার্ধ + স্ট্রাইকার ব্যাসার্ধ) দূরে থাকবে।
     */
    fun ghostBall(board: Board, target: Pt, pocket: Pt): Pt? {
        val toPocket = pocket - target
        val len = toPocket.length()
        if (len < 1e-3f) return null
        val u = toPocket * (1f / len)
        return target - u * (board.coinRadius + board.strikerRadius)
    }

    /**
     * আনুমানিক পাওয়ার (%): স্ট্রাইকারের পথ + গুটির পকেট-পথ যত লম্বা, তত বেশি।
     * গেমের ভেতরের ঘর্ষণ জানা নেই, তাই এটি শুধু দিকনির্দেশক অনুমান; ২৫–১০০ এর মধ্যে।
     */
    fun estimatePowerPercent(shot: Shot, board: Board): Int {
        val travel = shot.strikerPathLength + 1.6f * shot.targetPathLength
        val p = 30f + 70f * (travel / (2.2f * board.side))
        return p.coerceIn(25f, 100f).roundToInt()
    }

    /** দিক-ভেক্টর d এর কোণ: ওপর = 0°, ঘড়ির কাঁটার দিকে, ০..৩৬০। */
    fun aimAngleDegrees(d: Pt): Float {
        var a = Math.toDegrees(
            atan2(d.x.toDouble(), (-d.y).toDouble())
        ).toFloat()
        if (a < 0f) a += 360f
        return a
    }

    private fun cutDegrees(approachDir: Pt, toPocketDir: Pt): Float {
        val c = approachDir.dot(toPocketDir).coerceIn(-1f, 1f)
        return Math.toDegrees(acos(c.toDouble())).toFloat()
    }

    /**
     * Direct shot: striker → ghost → (গুটি) → pocket।
     * others = target বাদে বোর্ডের সব গুটির কেন্দ্র।
     * শট সম্ভব না হলে null।
     */
    fun directShot(
        board: Board,
        striker: Pt,
        target: Pt,
        pocket: Pt,
        others: List<Pt>
    ): Shot? {
        if (!board.isValid()) return null

        val rC = board.coinRadius
        val rS = board.strikerRadius

        val ghost = ghostBall(board, target, pocket) ?: return null
        if (!board.containsForStriker(ghost)) return null

        // স্ট্রাইকার গুটির ওপর বসে থাকলে শট অসম্ভব
        if (striker.distanceTo(target) < (rC + rS) * 0.98f) return null

        val u = (pocket - target).normalized()
        val approach = ghost - striker
        val approachLen = approach.length()
        if (approachLen < 1e-3f) return null

        val d = approach * (1f / approachLen)
        val cutDeg = cutDegrees(d, u)
        if (cutDeg > MAX_CUT_DEGREES) return null

        if (!isPathClear(striker, ghost, rC + rS, others)) return null

        val targetPath = target.distanceTo(pocket)
        if (!isPathClear(target, pocket, 2f * rC, others)) return null

        val score = cutDeg +
            DISTANCE_WEIGHT * (approachLen + targetPath) / board.side

        return Shot(
            type = ShotType.DIRECT,
            striker = striker,
            target = target,
            pocket = pocket,
            ghost = ghost,
            bounce = null,
            aimPoint = ghost,
            aimAngleDeg = aimAngleDegrees(d),
            cutAngleDeg = cutDeg,
            strikerPathLength = approachLen,
            targetPathLength = targetPath,
            score = score
        )
    }

    /**
     * Bank shot: striker → (এক দেয়ালে ঠোকর) → ghost → (গুটি) → pocket।
     * Ghost বিন্দুকে দেয়ালের ওপারে প্রতিফলিত করে সোজা রেখা টানা হয়
     * (আপতন কোণ = প্রতিফলন কোণ, স্পিন ও শক্তি-ক্ষয় ধরা হয়নি)।
     * সব দেয়ালের মধ্যে সেরা স্কোরের শট ফেরত দেয়; না পেলে null।
     */
    fun bankShot(
        board: Board,
        striker: Pt,
        target: Pt,
        pocket: Pt,
        others: List<Pt>
    ): Shot? {
        if (!board.isValid()) return null

        val rC = board.coinRadius
        val rS = board.strikerRadius

        if (!board.containsForStriker(striker)) return null
        if (striker.distanceTo(target) < (rC + rS) * 0.98f) return null

        val ghost = ghostBall(board, target, pocket) ?: return null
        if (!board.containsForStriker(ghost)) return null

        val u = (pocket - target).normalized()
        val targetPath = target.distanceTo(pocket)
        if (!isPathClear(target, pocket, 2f * rC, others)) return null

        // স্ট্রাইকারের কেন্দ্র দেয়াল থেকে rS দূরে থাকা অবস্থায় ঠোকর খায়
        val minX = board.left + rS
        val maxX = board.right - rS
        val minY = board.top + rS
        val maxY = board.bottom - rS

        // পকেটের মুখে ঠোকর বাদ দিতে কোণ থেকে এতটা জায়গা ছাড়তে হবে
        val keepOut = board.pocketInset + board.pocketRadius + rS

        var best: Shot? = null

        for (wall in 0 until 4) {
            val reflected = when (wall) {
                0 -> Pt(2f * minX - ghost.x, ghost.y)
                1 -> Pt(2f * maxX - ghost.x, ghost.y)
                2 -> Pt(ghost.x, 2f * minY - ghost.y)
                else -> Pt(ghost.x, 2f * maxY - ghost.y)
            }

            val hit = when (wall) {
                0 -> crossVertical(striker, reflected, minX)
                1 -> crossVertical(striker, reflected, maxX)
                2 -> crossHorizontal(striker, reflected, minY)
                else -> crossHorizontal(striker, reflected, maxY)
            } ?: continue

            val inRange = if (wall < 2) {
                hit.y in (board.top + keepOut)..(board.bottom - keepOut)
            } else {
                hit.x in (board.left + keepOut)..(board.right - keepOut)
            }
            if (!inRange) continue

            val leg1 = hit - striker
            val leg1Len = leg1.length()
            val leg2 = ghost - hit
            val leg2Len = leg2.length()
            if (leg1Len < 1e-3f || leg2Len < 1e-3f) continue

            val d1 = leg1 * (1f / leg1Len)
            val d2 = leg2 * (1f / leg2Len)

            val cutDeg = cutDegrees(d2, u)
            if (cutDeg > MAX_CUT_DEGREES) continue

            if (!isPathClear(striker, hit, rC + rS, others)) continue
            if (!isPathClear(hit, ghost, rC + rS, others)) continue

            // প্রথম পথে টার্গেট গুটিতে লেগে গেলে চলবে না
            if (distancePointToSegment(target, striker, hit) < (rC + rS) * 0.98f) {
                continue
            }

            val score = cutDeg +
                DISTANCE_WEIGHT * (leg1Len + leg2Len + targetPath) / board.side +
                BANK_PENALTY

            if (best == null || score < best.score) {
                best = Shot(
                    type = ShotType.BANK,
                    striker = striker,
                    target = target,
                    pocket = pocket,
                    ghost = ghost,
                    bounce = hit,
                    aimPoint = hit,
                    aimAngleDeg = aimAngleDegrees(d1),
                    cutAngleDeg = cutDeg,
                    strikerPathLength = leg1Len + leg2Len,
                    targetPathLength = targetPath,
                    score = score
                )
            }
        }

        return best
    }

    /** a→b রেখা x = wallX উল্লম্ব দেয়ালকে (a,b এর মাঝে) যেখানে ছেদ করে। */
    private fun crossVertical(a: Pt, b: Pt, wallX: Float): Pt? {
        val dx = b.x - a.x
        if (abs(dx) < 1e-6f) return null
        val t = (wallX - a.x) / dx
        if (t <= 0f || t >= 1f) return null
        return Pt(wallX, a.y + (b.y - a.y) * t)
    }

    /** a→b রেখা y = wallY আনুভূমিক দেয়ালকে (a,b এর মাঝে) যেখানে ছেদ করে। */
    private fun crossHorizontal(a: Pt, b: Pt, wallY: Float): Pt? {
        val dy = b.y - a.y
        if (abs(dy) < 1e-6f) return null
        val t = (wallY - a.y) / dy
        if (t <= 0f || t >= 1f) return null
        return Pt(a.x + (b.x - a.x) * t, wallY)
    }
}
