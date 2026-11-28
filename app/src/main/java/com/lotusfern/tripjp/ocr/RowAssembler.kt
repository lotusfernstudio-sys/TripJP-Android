package com.lotusfern.tripjp.ocr

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * Receipts put a label on the left and its amount on the right; OCR often returns them as separate lines.
 * Groups lines whose vertical centres are close into one row (left to right), rows top to bottom. Pure, JVM-tested.
 *
 * Photos are rarely straight (real-receipt bench, 2026-11-25): a few degrees of tilt moves a right-hand amount
 * into the next row's label. So the whole page is first turned straight by the lines' median baseline angle,
 * and each row is followed along its own baseline (curled or perspective photos tilt differently top and bottom).
 * A photo of two receipts side by side is split on the empty column between them; only the larger one is read.
 */
object RowAssembler {

    /** [rows] = text with the tallest glyph height of each row; [multipleReceipts] = a second receipt was dropped. */
    data class Layout(val rows: List<Pair<String, Int>>, val multipleReceipts: Boolean)

    fun rows(lines: List<OcrLine>): List<String> = rowsWithHeight(lines).map { it.first }

    /** Rows with the tallest line height in each (big print near the top is usually the store name). */
    fun rowsWithHeight(lines: List<OcrLine>): List<Pair<String, Int>> = assemble(lines).rows

    fun assemble(lines: List<OcrLine>): Layout {
        val all = lines.filter { it.text.isNotBlank() }
        if (all.isEmpty()) return Layout(emptyList(), false)
        val skew = skewDegrees(all)
        val placed = all.map { Placed.of(it, skew) }
        val (chosen, multiple) = splitColumns(placed)
        return Layout(group(chosen), multiple)
    }

    /** A line in page coordinates turned straight by [skew]; [tilt] = what is left of its own angle (radians). */
    private class Placed(val line: OcrLine, val cx: Double, val cy: Double, val w: Double, val h: Int, val tilt: Double) {
        val left get() = cx - w / 2
        val right get() = cx + w / 2

        companion object {
            fun of(l: OcrLine, skewDeg: Double): Placed {
                val t = Math.toRadians(skewDeg)
                val x = (l.left + l.right) / 2.0
                val y = (l.top + l.bottom) / 2.0
                val h = (if (l.height > 0) l.height else l.bottom - l.top).coerceAtLeast(1)
                val a = Math.toRadians(l.angle.toDouble())
                // Length along the baseline, from the axis-aligned box of a tilted (or sideways) line.
                val ca = abs(cos(a)); val sa = abs(sin(a))
                val w = when {
                    l.height <= 0 -> (l.right - l.left).toDouble()
                    ca >= sa -> ((l.right - l.left) - h * sa) / ca
                    else -> ((l.bottom - l.top) - h * ca) / sa
                }
                return Placed(l, x * cos(t) + y * sin(t), -x * sin(t) + y * cos(t), w.coerceAtLeast(1.0), h,
                    if (l.height > 0) a - t else 0.0)
            }
        }
    }

    /**
     * Page tilt: median baseline angle of lines long enough for the angle to mean something. 0 when the engine gives
     * no angles (or the photo is straight to within half a degree, which row grouping tolerates anyway).
     */
    internal fun skewDegrees(lines: List<OcrLine>): Double {
        val raw = lines.filter { it.height > 0 && it.text.trim().length >= 3 && maxOf(it.right - it.left, it.bottom - it.top) > 2 * it.height }
            .map { it.angle.toDouble() }
        if (raw.size < 3) return 0.0
        // Photos taken sideways or upside down: ML Kit still reads the text and reports ±90° / ±180°.
        val upsideDown = raw.count { abs(it) > 135 } * 2 > raw.size
        val angles = raw.map { if (upsideDown && it < 0) it + 360 else it }.sorted()
        val m = angles[angles.size / 2]
        return if (abs(m) < 0.5) 0.0 else m
    }

    private fun group(lines: List<Placed>): List<Pair<String, Int>> {
        val rows = mutableListOf<MutableList<Placed>>()
        for (l in lines.sortedBy { it.cy }) {
            // Nearest of the last few rows (a tilted amount can sort after the next row's label).
            val row = rows.takeLast(3).mapNotNull { r ->
                if (r.any { overlapsX(it, l) }) return@mapNotNull null
                val d = r.minOf { m -> abs(l.cy - expectedY(m, l.cx)) }
                if (d <= l.h * 0.5) r to d else null
            }.minByOrNull { it.second }?.first
            if (row != null) row += l else rows += mutableListOf(l)
        }
        return rows.map { r -> r.sortedBy { it.left }.joinToString(" ") { it.line.text.trim() } to r.maxOf { it.h } }
    }

    /** Where member [m]'s baseline is at x (follows its own leftover tilt when the line is long enough to trust). */
    private fun expectedY(m: Placed, x: Double): Double =
        // Short lines ("合計", "150軽") report noisy angles: only long lines are followed (bench w0216, w0494).
        if (m.w > 6 * m.h && abs(m.tilt) < Math.toRadians(15.0)) m.cy + (x - m.cx) * tan(m.tilt) else m.cy

    /** Two lines over the same columns are never one row. */
    private fun overlapsX(a: Placed, b: Placed): Boolean {
        val o = minOf(a.right, b.right) - maxOf(a.left, b.left)
        return o > 0.3 * minOf(a.w, b.w)
    }

    private val JP = Regex("""[぀-ヿ一-鿿]""")
    private val NUM = Regex("""\d[\d,]*\d|\d""")

    /** Looks like a receipt by itself: several Japanese text lines, some with amounts (not just a price column). */
    private fun receiptLike(g: List<Placed>): Boolean {
        val jp = g.filter { JP.findAll(it.line.text).count() >= 2 }
        return g.size >= 8 && jp.size >= 5 && jp.count { NUM.containsMatchIn(it.line.text) } >= 3
    }

    /**
     * Two receipts side by side leave a column no line crosses; one receipt's label and price columns do not both
     * look like receipts. Keeps the group that looks most like a receipt (totals, amounts).
     */
    private fun splitColumns(lines: List<Placed>): Pair<List<Placed>, Boolean> {
        if (lines.size < 16) return lines to false
        val minX = lines.minOf { it.left }
        val width = lines.maxOf { it.right } - minX
        val sorted = lines.sortedBy { it.left }
        var reach = sorted.first().right
        var best: Pair<List<Placed>, List<Placed>>? = null
        var bestGap = 0.0
        for (i in 1 until sorted.size) {
            val gap = sorted[i].left - reach
            if (gap >= 0.04 * width && gap > bestGap) {
                val a = sorted.subList(0, i); val b = sorted.subList(i, sorted.size)
                if (receiptLike(a) && receiptLike(b)) { best = a to b; bestGap = gap }
            }
            reach = maxOf(reach, sorted[i].right)
        }
        val (a, b) = best ?: return lines to false
        // The real receipt beats a coupon or flyer next to it: total words and amount lines.
        val pick = if (score(a) >= score(b)) a else b
        return splitColumns(pick).first to true // three or four receipts in a row: keep splitting
    }

    private val TOTALISH = Regex("""合\s*計|小\s*計|お預|釣|現\s*計""")
    private fun score(g: List<Placed>) =
        g.count { NUM.containsMatchIn(it.line.text) } + 5 * g.count { TOTALISH.containsMatchIn(it.line.text) }
}
