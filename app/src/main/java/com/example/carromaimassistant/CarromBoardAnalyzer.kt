/*
 * File: CarromBoardAnalyzer.kt
 * Path: app/src/main/java/com/example/carromaimassistant/CarromBoardAnalyzer.kt
 * Status: আপডেট
 *
 * কাজ (সব অটোমেটিক, Carrom Pool-এর স্ক্রিনশট মেপে তৈরি):
 * 1. স্ক্রিন ৩৬০ পিক্সেল চওড়া গ্রিডে ছোট করা ও রঙ (HSV) থেকে কালো/সাদা/লাল মাস্ক বানানো
 * 2. ৪টি কালো পকেট খুঁজে বোর্ডের অবস্থান ও মাপ বের করা
 * 3. বোর্ডের ভেতরে গুটি শনাক্ত করা (গোলাকৃতি, আকার, লেগে থাকা গুটি distance-transform দিয়ে ভাগ)
 * 4. নিচের baseline-এ থাকা বড় সাদা চাকতি = আমার striker
 * 5. HUD-এর স্কোরের পাশের আইকন দেখে আমি কালো না সাদা গুটি খেলছি তা বোঝা
 *
 * নোট:
 * - আমাদের নিজের আঁকা পাতলা লাইন ক্যাপচারে ঢুকলে তা মুছে ফেলতে morphological closing ব্যবহার হয়।
 * - বোর্ড একবার পেলে ধরে রাখা হয় (২টি পকেট কালো থাকলেই বহাল); গুটি ও striker
 *   কয়েক ফ্রেম মনে রাখা হয়, তাই একটি খারাপ ফ্রেমে লাইন হারায় না।
 * - লাল রঙ শুধু আসল Queen (গাঢ় লাল); বোর্ডের কমলা সাজানো বৃত্ত গুটি ধরা হয় না।
 * - সব ফলাফল স্ক্রিন পিক্সেলে।
 */

package com.example.carromaimassistant

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class CarromBoardAnalyzer {

    enum class PieceType { LIGHT_COIN, DARK_COIN, RED_COIN }

    data class Piece(
        val center: Pt,
        val radius: Float,
        val type: PieceType
    )

    data class AnalysisResult(
        val board: Board?,
        val coins: List<Piece>,
        val striker: Pt?,
        /** আমার গুটির রঙ: DARK_COIN / LIGHT_COIN, না বুঝলে null। */
        val myColor: PieceType?,
        val message: String,
        val timestampMs: Long
    )

    /** একটি সংযুক্ত অংশ (গ্রিড স্থানাঙ্কে)। */
    private class Comp(
        val area: Int,
        val minX: Int,
        val minY: Int,
        val maxX: Int,
        val maxY: Int,
        val cx: Float,
        val cy: Float,
        val idx: IntArray
    ) {
        val w: Int get() = maxX - minX + 1
        val h: Int get() = maxY - minY + 1
    }

    /** ৪ পকেটের কেন্দ্র (গ্রিড স্থানাঙ্কে)। */
    private class Pockets(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    ) {
        val d: Float get() = ((right - left) + (bottom - top)) / 2f
    }

    private class GPiece(val x: Float, val y: Float, val type: PieceType)

    /** একটি গুটির অবস্থান যা কয়েকটি ফ্রেম ধরে মনে রাখা হয়। */
    private class Track(var x: Float, var y: Float, val type: PieceType, var miss: Int)

    companion object {
        private const val GRID_W = 360

        private const val ON: Byte = 1
        private const val OFF: Byte = 0

        // গ্রিডে মাস্ক-ব্যাসার্ধ, বোর্ডের side-এর অনুপাতে (স্ক্রিনশট থেকে মাপা)
        private const val COIN_MASK_RATIO = 0.0242f
        private const val STRIKER_MASK_RATIO = 0.0358f

        private const val MIN_AREA_RATIO = 0.45f
        private const val MAX_SINGLE_RATIO = 1.7f
        private const val MAX_CLUSTER_RATIO = 8f
        private const val MAX_PEAKS = 9

        private const val CLOSE_RADIUS = 3
        private const val BOARD_HOLD_MS = 1500L
        private const val STRIKER_HOLD_MS = 30000L
        private const val MISS_LIMIT = 3
        private const val MAX_DEGRADED = 12

        private const val CHAMFER_A = 0.955f
        private const val CHAMFER_B = 1.3693f
    }

    private var gw = 0
    private var gh = 0

    private var maskDark = ByteArray(0)
    private var maskWhite = ByteArray(0)
    private var maskRed = ByteArray(0)
    private var closedDark = ByteArray(0)
    private var closedWhite = ByteArray(0)
    private var closedRed = ByteArray(0)
    private var tmpA = ByteArray(0)
    private var tmpB = ByteArray(0)
    private var visited = BooleanArray(0)
    private var queue = IntArray(0)
    private var rowBuf = IntArray(0)
    private val hsv = FloatArray(3)

    private val foundG = ArrayList<GPiece>()
    private var strikerG: FloatArray? = null

    private var lastPockets: Pockets? = null
    private var lastPocketsAt = 0L
    private var lastMyColor: PieceType? = null

    private val tracks = ArrayList<Track>()
    private var degradedStreak = 0
    private var strikerElsewhere = false
    private var heldStriker: FloatArray? = null
    private var heldStrikerAt = 0L
    private var strikerSnapshot = FloatArray(0)

    fun analyze(bitmap: Bitmap, screenW: Int, screenH: Int): AnalysisResult {
        val now = System.currentTimeMillis()

        val sw = min(screenW, bitmap.width)
        val sh = min(screenH, bitmap.height)
        if (sw < 64 || sh < 64) {
            return AnalysisResult(
                null, emptyList(), null, lastMyColor, "ছবিটি খুব ছোট।", now
            )
        }

        val w = GRID_W
        val h = max(1, (sh.toFloat() * w / sw).roundToInt())
        ensureBuffers(w, h, sw)
        buildMasks(bitmap, sw, sh, w, h)

        // বোর্ড একবার পেলে ধরে রাখা হয়; ২টি পকেট এখনো কালো দেখালে বোর্ড বহাল
        var pk = findPockets(w, h)
        val held = lastPockets
        if (pk != null) {
            if (held == null) resetTracking()
            lastPockets = pk
            lastPocketsAt = now
        } else if (held != null) {
            val stillDark = pocketsStillDark(held, w, h)
            if (stillDark || now - lastPocketsAt <= BOARD_HOLD_MS) {
                pk = held
                if (stillDark) lastPocketsAt = now
            } else {
                resetTracking()
                lastPockets = null
            }
        }

        if (pk == null) {
            return AnalysisResult(
                null, emptyList(), null, lastMyColor,
                "গেমের বোর্ড পাওয়া যায়নি।", now
            )
        }

        val scaleX = sw.toFloat() / w
        val scaleY = sh.toFloat() / h

        val board = Board.fromPocketCenters(
            (pk.left + 0.5f) * scaleX,
            (pk.top + 0.5f) * scaleY,
            (pk.right + 0.5f) * scaleX,
            (pk.bottom + 0.5f) * scaleY
        )

        detectPieces(pk, w, h)

        val sideG = pk.d / (1f - 2f * Board.POCKET_INSET_RATIO)
        val coinRg = COIN_MASK_RATIO * sideG
        val stable = updateTracks(coinRg)
        val sg = resolveStriker(now, coinRg)

        val coins = ArrayList<Piece>(stable.size)
        for (g in stable) {
            coins.add(
                Piece(
                    Pt((g.x + 0.5f) * scaleX, (g.y + 0.5f) * scaleY),
                    board.coinRadius,
                    g.type
                )
            )
        }

        val striker = if (sg != null) {
            Pt((sg[0] + 0.5f) * scaleX, (sg[1] + 0.5f) * scaleY)
        } else {
            null
        }

        val hud = detectMyColor(w, h)
        if (hud != null) lastMyColor = hud

        val message = when {
            coins.isEmpty() -> "বোর্ড পাওয়া গেছে, কিন্তু গুটি শনাক্ত হয়নি।"
            striker == null -> "${coins.size}টি গুটি শনাক্ত; striker নিচের লাইনে নেই।"
            else -> "${coins.size}টি গুটি ও striker শনাক্ত হয়েছে।"
        }

        return AnalysisResult(board, coins, striker, lastMyColor, message, now)
    }

    // ---------------------------------------------------------------
    // স্থিরতা: বোর্ড, গুটি ও striker কয়েক ফ্রেম ধরে মনে রাখা
    // ---------------------------------------------------------------

    private fun resetTracking() {
        tracks.clear()
        degradedStreak = 0
        heldStriker = null
    }

    /** ৪ পকেটের মধ্যে অন্তত ২টির কেন্দ্র এখনো কালো আছে কিনা। */
    private fun pocketsStillDark(pk: Pockets, w: Int, h: Int): Boolean {
        val xs = floatArrayOf(pk.left, pk.right, pk.left, pk.right)
        val ys = floatArrayOf(pk.top, pk.top, pk.bottom, pk.bottom)
        var count = 0

        for (i in 0 until 4) {
            val cx = xs[i].roundToInt()
            val cy = ys[i].roundToInt()
            var dark = false

            for (dy in -1..1) {
                for (dx in -1..1) {
                    val x = cx + dx
                    val y = cy + dy
                    if (x in 0 until w && y in 0 until h &&
                        maskDark[y * w + x] != OFF
                    ) {
                        dark = true
                    }
                }
            }
            if (dark) count++
        }
        return count >= 2
    }

    /**
     * নতুন শনাক্ত গুটিগুলোকে আগের গুটির সাথে মেলায়। কোনো ফ্রেমে অর্ধেকের বেশি গুটি
     * হারালে (ব্যানার, ঝলকানি ইত্যাদি) সেটাকে ত্রুটিপূর্ণ ফ্রেম ধরে পুরোনো গুটি রাখে।
     */
    private fun updateTracks(coinRg: Float): List<GPiece> {
        val degraded = tracks.size >= 6 &&
            foundG.size * 2 < tracks.size &&
            degradedStreak < MAX_DEGRADED
        degradedStreak = if (degraded) degradedStreak + 1 else 0

        val used = BooleanArray(foundG.size)
        val matchDist = coinRg * 0.9f

        for (t in tracks) {
            var best = -1
            var bestDist = matchDist

            for (i in foundG.indices) {
                if (used[i]) continue
                val g = foundG[i]
                if (g.type != t.type) continue
                val dd = hypot(g.x - t.x, g.y - t.y)
                if (dd < bestDist) {
                    bestDist = dd
                    best = i
                }
            }

            if (best >= 0) {
                used[best] = true
                t.x = foundG[best].x
                t.y = foundG[best].y
                t.miss = 0
            } else if (!degraded) {
                t.miss++
            }
        }

        for (i in foundG.indices) {
            if (!used[i]) {
                tracks.add(Track(foundG[i].x, foundG[i].y, foundG[i].type, 0))
            }
        }

        tracks.removeAll { it.miss >= MISS_LIMIT }

        val out = ArrayList<GPiece>(tracks.size)
        for (t in tracks) out.add(GPiece(t.x, t.y, t.type))
        return out
    }

    /**
     * striker দেখা গেলে সেটাই; aim করার সময় আঙুল/তীর ঢেকে দিলে শেষ জানা অবস্থান
     * ধরে রাখে। গুটি নড়লে বা অন্য জায়গায় striker দেখা গেলে ছেড়ে দেয়।
     */
    private fun resolveStriker(now: Long, coinRg: Float): FloatArray? {
        val seen = strikerG
        if (seen != null) {
            heldStriker = seen
            heldStrikerAt = now

            val snap = ArrayList<Float>()
            for (t in tracks) {
                if (t.miss == 0) {
                    snap.add(t.x)
                    snap.add(t.y)
                }
            }
            strikerSnapshot = snap.toFloatArray()
            return seen
        }

        val held = heldStriker ?: return null

        if (strikerElsewhere ||
            now - heldStrikerAt > STRIKER_HOLD_MS ||
            coinsMovedSinceSnapshot(coinRg) >= 2
        ) {
            heldStriker = null
            return null
        }
        return held
    }

    private fun coinsMovedSinceSnapshot(coinRg: Float): Int {
        var moved = 0
        val limit = coinRg * 1.2f

        for (t in tracks) {
            if (t.miss != 0) continue

            var matched = false
            var i = 0
            while (i + 1 < strikerSnapshot.size) {
                if (hypot(t.x - strikerSnapshot[i], t.y - strikerSnapshot[i + 1]) < limit) {
                    matched = true
                    break
                }
                i += 2
            }
            if (!matched) moved++
        }
        return moved
    }

    // ---------------------------------------------------------------
    // বাফার ও মাস্ক
    // ---------------------------------------------------------------

    private fun ensureBuffers(w: Int, h: Int, sw: Int) {
        if (w == gw && h == gh && rowBuf.size >= sw) return

        gw = w
        gh = h
        val n = w * h
        maskDark = ByteArray(n)
        maskWhite = ByteArray(n)
        maskRed = ByteArray(n)
        closedDark = ByteArray(n)
        closedWhite = ByteArray(n)
        closedRed = ByteArray(n)
        tmpA = ByteArray(n)
        tmpB = ByteArray(n)
        visited = BooleanArray(n)
        queue = IntArray(n)
        rowBuf = IntArray(max(sw, rowBuf.size))
    }

    private fun buildMasks(bitmap: Bitmap, sw: Int, sh: Int, w: Int, h: Int) {
        val topSkip = (h * 0.045f).toInt()
        var lastSrcY = -1

        for (gy in 0 until h) {
            val srcY = min(sh - 1, ((gy + 0.5f) * sh / h).toInt())
            if (srcY != lastSrcY) {
                bitmap.getPixels(rowBuf, 0, sw, 0, srcY, sw, 1)
                lastSrcY = srcY
            }

            for (gx in 0 until w) {
                val x0 = gx * sw / w
                val x1 = max(x0 + 1, (gx + 1) * sw / w)
                val p0 = rowBuf[x0]
                val p1 = rowBuf[(x0 + x1) / 2]
                val p2 = rowBuf[x1 - 1]

                val r = (Color.red(p0) + Color.red(p1) + Color.red(p2)) / 3
                val g = (Color.green(p0) + Color.green(p1) + Color.green(p2)) / 3
                val b = (Color.blue(p0) + Color.blue(p1) + Color.blue(p2)) / 3

                Color.RGBToHSV(r, g, b, hsv)
                val hue = hsv[0]
                val s = hsv[1]
                val v = hsv[2]

                val i = gy * w + gx
                maskDark[i] = if (gy >= topSkip && v < 0.30f && s < 0.45f) ON else OFF
                maskWhite[i] = if (s < 0.30f && v > 0.80f) ON else OFF
                maskRed[i] =
                    if ((hue <= 9f || hue >= 340f) && s >= 0.72f && v >= 0.5f) ON else OFF
            }
        }
    }

    // ---------------------------------------------------------------
    // Morphology (region-এর বাইরের অংশ নিরপেক্ষ ধরা হয়)
    // ---------------------------------------------------------------

    private fun dilate(
        src: ByteArray, dst: ByteArray, tmp: ByteArray,
        w: Int, x0: Int, y0: Int, x1: Int, y1: Int, r: Int
    ) {
        for (y in y0 until y1) {
            val row = y * w
            for (x in x0 until x1) {
                var v = OFF
                var k = max(x0, x - r)
                val kEnd = min(x1 - 1, x + r)
                while (k <= kEnd) {
                    if (src[row + k] != OFF) {
                        v = ON
                        break
                    }
                    k++
                }
                tmp[row + x] = v
            }
        }

        for (y in y0 until y1) {
            for (x in x0 until x1) {
                var v = OFF
                var k = max(y0, y - r)
                val kEnd = min(y1 - 1, y + r)
                while (k <= kEnd) {
                    if (tmp[k * w + x] != OFF) {
                        v = ON
                        break
                    }
                    k++
                }
                dst[y * w + x] = v
            }
        }
    }

    private fun erode(
        src: ByteArray, dst: ByteArray, tmp: ByteArray,
        w: Int, x0: Int, y0: Int, x1: Int, y1: Int, r: Int
    ) {
        for (y in y0 until y1) {
            val row = y * w
            for (x in x0 until x1) {
                var v = ON
                var k = max(x0, x - r)
                val kEnd = min(x1 - 1, x + r)
                while (k <= kEnd) {
                    if (src[row + k] == OFF) {
                        v = OFF
                        break
                    }
                    k++
                }
                tmp[row + x] = v
            }
        }

        for (y in y0 until y1) {
            for (x in x0 until x1) {
                var v = ON
                var k = max(y0, y - r)
                val kEnd = min(y1 - 1, y + r)
                while (k <= kEnd) {
                    if (tmp[k * w + x] == OFF) {
                        v = OFF
                        break
                    }
                    k++
                }
                dst[y * w + x] = v
            }
        }
    }

    /** closing = dilate তারপর erode; পাতলা লাইন/ফাঁক ভরাট করে। dst, tmpA, tmpB আলাদা হতে হবে। */
    private fun closeMask(
        src: ByteArray, dst: ByteArray,
        w: Int, x0: Int, y0: Int, x1: Int, y1: Int, r: Int
    ) {
        dilate(src, tmpB, tmpA, w, x0, y0, x1, y1, r)
        erode(tmpB, dst, tmpA, w, x0, y0, x1, y1, r)
    }

    // ---------------------------------------------------------------
    // Connected components
    // ---------------------------------------------------------------

    private fun labelComponents(
        mask: ByteArray,
        w: Int,
        x0: Int, y0: Int, x1: Int, y1: Int,
        minArea: Int,
        onComp: (Comp) -> Unit
    ) {
        for (y in y0 until y1) {
            java.util.Arrays.fill(visited, y * w + x0, y * w + x1, false)
        }

        for (sy in y0 until y1) {
            for (sx in x0 until x1) {
                val start = sy * w + sx
                if (mask[start] == OFF || visited[start]) continue

                var head = 0
                var tail = 0
                queue[tail++] = start
                visited[start] = true

                var minX = sx
                var maxX = sx
                var minY = sy
                var maxY = sy
                var sumX = 0L
                var sumY = 0L

                while (head < tail) {
                    val idx = queue[head++]
                    val x = idx % w
                    val y = idx / w

                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                    sumX += x
                    sumY += y

                    if (x > x0) {
                        val n = idx - 1
                        if (!visited[n] && mask[n] != OFF) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    }
                    if (x < x1 - 1) {
                        val n = idx + 1
                        if (!visited[n] && mask[n] != OFF) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    }
                    if (y > y0) {
                        val n = idx - w
                        if (!visited[n] && mask[n] != OFF) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    }
                    if (y < y1 - 1) {
                        val n = idx + w
                        if (!visited[n] && mask[n] != OFF) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    }
                }

                if (tail >= minArea) {
                    onComp(
                        Comp(
                            tail, minX, minY, maxX, maxY,
                            sumX.toFloat() / tail,
                            sumY.toFloat() / tail,
                            queue.copyOfRange(0, tail)
                        )
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------------
    // ১) পকেট → বোর্ড
    // ---------------------------------------------------------------

    private fun findPockets(w: Int, h: Int): Pockets? {
        val y0 = (h * 0.12f).toInt()
        val y1 = (h * 0.92f).toInt()
        if (y1 - y0 < 40) return null

        // পাতলা লাইন ভরাট করে, তারপর erode করলে শুধু বড় পকেটের চাকতি টিকে থাকে
        closeMask(maskDark, closedDark, w, 0, y0, w, y1, 2)
        erode(closedDark, tmpB, tmpA, w, 0, y0, w, y1, 7)

        val all = ArrayList<Comp>()
        labelComponents(tmpB, w, 0, y0, w, y1, 1) { c ->
            if (c.w <= 24 && c.h <= 24) all.add(c)
        }

        val cands = all.sortedByDescending { it.area }.take(8)

        var best: Pockets? = null
        var bestWidth = 0f

        for (tl in cands) {
            for (tr in cands) {
                if (tr === tl || tr.cx <= tl.cx || abs(tr.cy - tl.cy) > 6f) continue

                for (bl in cands) {
                    if (bl === tl || bl === tr) continue
                    if (bl.cy <= tl.cy || abs(bl.cx - tl.cx) > 6f) continue

                    val wd = tr.cx - tl.cx
                    val ht = bl.cy - tl.cy
                    if (wd < 0.5f * w || abs(wd - ht) > 0.1f * wd) continue

                    for (br in cands) {
                        if (br === tl || br === tr || br === bl) continue
                        if (abs(br.cx - tr.cx) > 6f || abs(br.cy - bl.cy) > 6f) continue
                        if (br.cx <= bl.cx || br.cy <= tr.cy) continue

                        if (wd > bestWidth) {
                            bestWidth = wd
                            best = Pockets(
                                (tl.cx + bl.cx) / 2f,
                                (tl.cy + tr.cy) / 2f,
                                (tr.cx + br.cx) / 2f,
                                (bl.cy + br.cy) / 2f
                            )
                        }
                    }
                }
            }
        }

        return best
    }

    // ---------------------------------------------------------------
    // ২) গুটি ও striker
    // ---------------------------------------------------------------

    private fun detectPieces(pk: Pockets, w: Int, h: Int) {
        foundG.clear()
        strikerG = null
        strikerElsewhere = false

        val d = pk.d
        val sideG = d / (1f - 2f * Board.POCKET_INSET_RATIO)
        val pocketR = Board.POCKET_RADIUS_RATIO * sideG
        val coinR = COIN_MASK_RATIO * sideG
        val coinArea = PI.toFloat() * coinR * coinR
        val strikerR = STRIKER_MASK_RATIO * sideG
        val strikerArea = PI.toFloat() * strikerR * strikerR

        val boardLeft = pk.left - Board.POCKET_INSET_RATIO * sideG
        val boardTop = pk.top - Board.POCKET_INSET_RATIO * sideG

        val rx0 = max(0, floor(boardLeft).toInt())
        val ry0 = max(0, floor(boardTop).toInt())
        val rx1 = min(w, ceil(boardLeft + sideG).toInt())
        val ry1 = min(h, ceil(boardTop + sideG).toInt())
        if (rx1 - rx0 < 60 || ry1 - ry0 < 60) return

        closeMask(maskDark, closedDark, w, rx0, ry0, rx1, ry1, CLOSE_RADIUS)
        closeMask(maskWhite, closedWhite, w, rx0, ry0, rx1, ry1, CLOSE_RADIUS)
        closeMask(maskRed, closedRed, w, rx0, ry0, rx1, ry1, CLOSE_RADIUS)

        val pocketXY = floatArrayOf(
            pk.left, pk.top,
            pk.right, pk.top,
            pk.left, pk.bottom,
            pk.right, pk.bottom
        )

        processMask(
            closedDark, PieceType.DARK_COIN, false, pk, d, coinR, coinArea,
            strikerArea, pocketR, pocketXY, rx0, ry0, rx1, ry1
        )
        processMask(
            closedWhite, PieceType.LIGHT_COIN, true, pk, d, coinR, coinArea,
            strikerArea, pocketR, pocketXY, rx0, ry0, rx1, ry1
        )
        processMask(
            closedRed, PieceType.RED_COIN, false, pk, d, coinR, coinArea,
            strikerArea, pocketR, pocketXY, rx0, ry0, rx1, ry1
        )
    }

    private fun processMask(
        mask: ByteArray,
        type: PieceType,
        mayContainStriker: Boolean,
        pk: Pockets,
        d: Float,
        coinR: Float,
        coinArea: Float,
        strikerArea: Float,
        pocketR: Float,
        pocketXY: FloatArray,
        rx0: Int, ry0: Int, rx1: Int, ry1: Int
    ) {
        val minArea = (coinArea * MIN_AREA_RATIO).toInt()

        labelComponents(mask, gw, rx0, ry0, rx1, ry1, minArea) { c ->
            val areaF = c.area.toFloat()

            if (areaF > coinArea * MAX_CLUSTER_RATIO) return@labelComponents
            if (nearPocket(c.cx, c.cy, pocketXY, pocketR * 1.25f)) {
                return@labelComponents
            }

            val fill = areaF / (c.w * c.h)
            val aspect = c.w.toFloat() / c.h

            if (areaF <= coinArea * MAX_SINGLE_RATIO) {
                // একটি গুটি: গোলাকৃতি যাচাই
                if (aspect in 0.7f..1.43f && fill >= 0.6f) {
                    foundG.add(GPiece(c.cx, c.cy, type))
                }
            } else if (mayContainStriker &&
                areaF >= 0.75f * strikerArea &&
                areaF <= 1.5f * strikerArea &&
                aspect in 0.85f..1.18f &&
                fill >= 0.7f
            ) {
                // বড় সাদা গোল চাকতি: striker (শুধু নিচের baseline-এ থাকলে আমার)
                val rel = (c.cy - pk.top) / d
                if (rel in 0.78f..0.98f) {
                    val cur = strikerG
                    if (cur == null || c.cy > cur[1]) {
                        strikerG = floatArrayOf(c.cx, c.cy)
                    }
                } else {
                    // বোর্ডের অন্য জায়গায় striker-সাইজ চাকতি: শট হয়ে গেছে বা প্রতিপক্ষের পালা
                    strikerElsewhere = true
                }
            } else if (type != PieceType.RED_COIN) {
                // লেগে থাকা একাধিক গুটি
                val peaks = distancePeaks(c, coinR)
                if (peaks.isNotEmpty() &&
                    peaks.size <= MAX_PEAKS &&
                    areaF <= 1.6f * peaks.size * coinArea
                ) {
                    for (p in peaks) foundG.add(GPiece(p[0], p[1], type))
                }
            }
        }
    }

    private fun nearPocket(x: Float, y: Float, pocketXY: FloatArray, limit: Float): Boolean {
        var i = 0
        while (i < pocketXY.size) {
            if (hypot(x - pocketXY[i], y - pocketXY[i + 1]) < limit) return true
            i += 2
        }
        return false
    }

    /**
     * Distance transform (chamfer) দিয়ে অংশের ভেতরের গোল গুটির কেন্দ্র খোঁজে।
     * ফেরত: গ্রিড স্থানাঙ্কে কেন্দ্রের তালিকা।
     */
    private fun distancePeaks(c: Comp, coinR: Float): List<FloatArray> {
        val bw = c.w + 2
        val bh = c.h + 2
        val dt = FloatArray(bw * bh)
        val inf = 1e6f

        for (k in c.idx) {
            val x = k % gw - c.minX + 1
            val y = k / gw - c.minY + 1
            dt[y * bw + x] = inf
        }

        for (y in 1 until bh - 1) {
            for (x in 1 until bw - 1) {
                val i = y * bw + x
                if (dt[i] == 0f) continue
                var v = dt[i]
                v = min(v, dt[i - bw - 1] + CHAMFER_B)
                v = min(v, dt[i - bw] + CHAMFER_A)
                v = min(v, dt[i - bw + 1] + CHAMFER_B)
                v = min(v, dt[i - 1] + CHAMFER_A)
                dt[i] = v
            }
        }

        for (y in bh - 2 downTo 1) {
            for (x in bw - 2 downTo 1) {
                val i = y * bw + x
                if (dt[i] == 0f) continue
                var v = dt[i]
                v = min(v, dt[i + bw + 1] + CHAMFER_B)
                v = min(v, dt[i + bw] + CHAMFER_A)
                v = min(v, dt[i + bw - 1] + CHAMFER_B)
                v = min(v, dt[i + 1] + CHAMFER_A)
                dt[i] = v
            }
        }

        val candidates = ArrayList<Int>()
        for (i in dt.indices) {
            if (dt[i] >= 0.6f * coinR && dt[i] < inf) candidates.add(i)
        }
        candidates.sortByDescending { dt[it] }

        val minDist = 1.7f * coinR
        val picked = ArrayList<FloatArray>()

        for (i in candidates) {
            val x = (i % bw).toFloat()
            val y = (i / bw).toFloat()

            var ok = true
            for (p in picked) {
                if (hypot(x - p[0], y - p[1]) < minDist) {
                    ok = false
                    break
                }
            }

            if (ok) {
                picked.add(floatArrayOf(x, y))
                if (picked.size > MAX_PEAKS) break
            }
        }

        val out = ArrayList<FloatArray>(picked.size)
        for (p in picked) {
            out.add(floatArrayOf(p[0] + c.minX - 1, p[1] + c.minY - 1))
        }
        return out
    }

    // ---------------------------------------------------------------
    // ৩) আমার গুটির রঙ (HUD-এর বাম পাশের স্কোর-আইকন)
    // ---------------------------------------------------------------

    private fun detectMyColor(w: Int, h: Int): PieceType? {
        val y0 = (h * 0.12f).toInt()
        val y1 = (h * 0.19f).toInt()
        val x1 = w / 2
        if (y1 <= y0) return null

        var result: PieceType? = null

        labelComponents(maskDark, w, 0, y0, x1, y1, 40) { c ->
            if (isHudIcon(c)) result = PieceType.DARK_COIN
        }
        if (result != null) return result

        labelComponents(maskWhite, w, 0, y0, x1, y1, 40) { c ->
            if (isHudIcon(c)) result = PieceType.LIGHT_COIN
        }
        return result
    }

    private fun isHudIcon(c: Comp): Boolean {
        val eqR = kotlin.math.sqrt(c.area / PI.toFloat())
        val fill = c.area.toFloat() / (c.w * c.h)
        val aspect = c.w.toFloat() / c.h
        return eqR in 6.5f..10f && fill >= 0.6f && aspect in 0.8f..1.25f
    }
}
