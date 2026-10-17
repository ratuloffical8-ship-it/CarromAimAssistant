/*
 * File: ShotPlanner.kt
 * Path: app/src/main/java/com/example/carromaimassistant/ShotPlanner.kt
 * Status: আপডেট
 *
 * কাজ:
 * - শনাক্ত করা গুটি ও ৪টি পকেট নিয়ে সব সম্ভাব্য শট হিসাব করা
 * - বর্তমান striker থেকে সেরা Direct ও Bank শট (striker শনাক্ত থাকলে)
 * - striker-এর সেরা বসানোর জায়গা: নিচের baseline-এ ঘুরে ঘুরে প্রতিটি অবস্থান যাচাই
 *   (striker শনাক্ত না থাকলেও চলে)
 * - প্রতিটি টার্গেট গুটির জন্য সেরা পকেট ও মারার বিন্দু (coin guide)
 * - টার্গেট ফিল্টার (অটো / সব / সাদা / কালো) ও Queen অপশন প্রয়োগ করা
 */

package com.example.carromaimassistant

/** একটি গুটি কোন পকেটে যাবে এবং গুটির কোন বিন্দুতে স্ট্রাইকার লাগাতে হবে। */
data class CoinGuide(
    val target: Pt,
    val pocket: Pt,
    /** গুটির কিনারার যে বিন্দুতে striker ছুঁতে হবে। */
    val hit: Pt
)

data class ShotPlan(
    /** বর্তমান striker থেকে সেরা Direct শট। */
    val direct: List<Shot>,
    /** বর্তমান striker থেকে সেরা Bank শট। */
    val bank: List<Shot>,
    /** striker কোথায় বসালে সেরা শট হয় (প্রতি টার্গেটে একটি)। */
    val recommended: List<Shot> = emptyList(),
    val guides: List<CoinGuide> = emptyList()
) {
    val bestDirect: Shot? get() = direct.firstOrNull()
    val bestBank: Shot? get() = bank.firstOrNull()
    val bestRecommended: Shot? get() = recommended.firstOrNull()

    companion object {
        val EMPTY = ShotPlan(emptyList(), emptyList())
    }
}

object ShotPlanner {

    private const val MAX_RESULTS = 3

    /** pocket-কেন্দ্র থেকে baseline-এর অনুপাত (স্ক্রিনশট থেকে মাপা: ০.৮৮৫)। */
    private const val BASELINE_REL = 0.885f

    /** baseline-এ striker যে সীমার মধ্যে বসানো যায় (পকেট-span-এর অনুপাতে)। */
    private const val PLACE_MIN = 0.20f
    private const val PLACE_MAX = 0.80f
    private const val PLACE_STEPS = 24

    fun plan(
        board: Board,
        striker: Pt?,
        coins: List<CarromBoardAnalyzer.Piece>,
        filter: TargetFilter,
        myColor: CarromBoardAnalyzer.PieceType?,
        includeQueen: Boolean,
        includeBank: Boolean
    ): ShotPlan {
        if (!board.isValid() || coins.isEmpty()) return ShotPlan.EMPTY

        val effective = effectiveFilter(filter, myColor)

        val pockets = CarromGeometry.pockets(board)
        val centers = coins.map { it.center }
        val rC = board.coinRadius
        val rS = board.strikerRadius

        // নিচের baseline-এ striker বসানোর সম্ভাব্য অবস্থান (গুটির ওপর নয়)
        val span = board.side - 2f * board.pocketInset
        val baseY = board.top + board.pocketInset + BASELINE_REL * span
        val xStart = board.left + board.pocketInset + PLACE_MIN * span
        val xEnd = board.left + board.pocketInset + PLACE_MAX * span

        val places = ArrayList<Pt>()
        for (i in 0..PLACE_STEPS) {
            val p = Pt(xStart + (xEnd - xStart) * i / PLACE_STEPS, baseY)
            var free = true
            for (c in centers) {
                if (p.distanceTo(c) < (rC + rS) * 1.02f) {
                    free = false
                    break
                }
            }
            if (free) places.add(p)
        }

        val direct = ArrayList<Shot>()
        val bank = ArrayList<Shot>()
        val recommended = ArrayList<Shot>()
        val guides = ArrayList<CoinGuide>()

        for (i in coins.indices) {
            val coin = coins[i]
            if (!isWanted(coin.type, effective, includeQueen)) continue

            // টার্গেট বাদে বাকি সব গুটি বাধা হিসেবে ধরা হয়
            val others = ArrayList<Pt>(centers.size)
            for (j in centers.indices) {
                if (j != i) others.add(centers[j])
            }

            var bestGuide: CoinGuide? = null
            var bestGuideDist = Float.MAX_VALUE

            for (pocket in pockets) {
                if (striker != null) {
                    val d = CarromGeometry.directShot(
                        board, striker, coin.center, pocket, others
                    )
                    if (d != null) direct.add(d)

                    if (includeBank) {
                        val b = CarromGeometry.bankShot(
                            board, striker, coin.center, pocket, others
                        )
                        if (b != null) bank.add(b)
                    }
                }

                for (pos in places) {
                    val r = CarromGeometry.directShot(
                        board, pos, coin.center, pocket, others
                    )
                    if (r != null) recommended.add(r)
                }

                // এই গুটির জন্য পকেট-লাইন: পথ খালি থাকা সবচেয়ে কাছের পকেট
                val dist = coin.center.distanceTo(pocket)
                if (dist < bestGuideDist &&
                    CarromGeometry.isPathClear(coin.center, pocket, 2f * rC, others)
                ) {
                    val u = (pocket - coin.center).normalized()
                    bestGuide = CoinGuide(coin.center, pocket, coin.center - u * rC)
                    bestGuideDist = dist
                }
            }

            if (bestGuide != null) guides.add(bestGuide)
        }

        // প্রতিটি টার্গেট গুটির জন্য শুধু সেরা বসানোর জায়গা রাখা
        val picked = ArrayList<Shot>()
        for (shot in recommended.sortedBy { it.score }) {
            var dup = false
            for (p in picked) {
                if (p.target.distanceTo(shot.target) < 1f) {
                    dup = true
                    break
                }
            }
            if (!dup) picked.add(shot)
            if (picked.size >= MAX_RESULTS) break
        }

        return ShotPlan(
            direct = direct.sortedBy { it.score }.take(MAX_RESULTS),
            bank = bank.sortedBy { it.score }.take(MAX_RESULTS),
            recommended = picked,
            guides = guides
        )
    }

    /** AUTO হলে শনাক্ত করা নিজের রঙ; না বুঝলে সব গুটি। */
    fun effectiveFilter(
        filter: TargetFilter,
        myColor: CarromBoardAnalyzer.PieceType?
    ): TargetFilter {
        if (filter != TargetFilter.AUTO) return filter

        return when (myColor) {
            CarromBoardAnalyzer.PieceType.DARK_COIN -> TargetFilter.DARK
            CarromBoardAnalyzer.PieceType.LIGHT_COIN -> TargetFilter.LIGHT
            else -> TargetFilter.ALL
        }
    }

    fun isWanted(
        type: CarromBoardAnalyzer.PieceType,
        filter: TargetFilter,
        includeQueen: Boolean
    ): Boolean = when (type) {
        CarromBoardAnalyzer.PieceType.RED_COIN -> includeQueen
        CarromBoardAnalyzer.PieceType.LIGHT_COIN ->
            filter == TargetFilter.ALL || filter == TargetFilter.LIGHT ||
                filter == TargetFilter.AUTO
        CarromBoardAnalyzer.PieceType.DARK_COIN ->
            filter == TargetFilter.ALL || filter == TargetFilter.DARK ||
                filter == TargetFilter.AUTO
    }
}
