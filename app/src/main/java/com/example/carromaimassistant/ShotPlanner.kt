/*
 * File: ShotPlanner.kt
 * Path: app/src/main/java/com/example/carromaimassistant/ShotPlanner.kt
 * Status: নতুন ফাইল
 *
 * কাজ:
 * - শনাক্ত করা গুটি, স্ট্রাইকারের অবস্থান ও ৪টি পকেট নিয়ে সব সম্ভাব্য শট হিসাব করা
 * - টার্গেট ফিল্টার (অটো / সব / সাদা / কালো) ও Queen অপশন প্রয়োগ করা
 * - AUTO হলে HUD থেকে শনাক্ত করা আমার গুটির রঙ ব্যবহার করা
 * - স্কোর অনুযায়ী সেরা Direct এবং Bank শট সাজিয়ে দেওয়া
 */

package com.example.carromaimassistant

data class ShotPlan(
    val direct: List<Shot>,
    val bank: List<Shot>
) {
    val bestDirect: Shot? get() = direct.firstOrNull()
    val bestBank: Shot? get() = bank.firstOrNull()

    companion object {
        val EMPTY = ShotPlan(emptyList(), emptyList())
    }
}

object ShotPlanner {

    private const val MAX_RESULTS = 3

    fun plan(
        board: Board,
        striker: Pt,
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

        val direct = ArrayList<Shot>()
        val bank = ArrayList<Shot>()

        for (i in coins.indices) {
            val coin = coins[i]
            if (!isWanted(coin.type, effective, includeQueen)) continue

            // টার্গেট বাদে বাকি সব গুটি বাধা হিসেবে ধরা হয়
            val others = ArrayList<Pt>(centers.size)
            for (j in centers.indices) {
                if (j != i) others.add(centers[j])
            }

            for (pocket in pockets) {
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
        }

        return ShotPlan(
            direct = direct.sortedBy { it.score }.take(MAX_RESULTS),
            bank = bank.sortedBy { it.score }.take(MAX_RESULTS)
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
