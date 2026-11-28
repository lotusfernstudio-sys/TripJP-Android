package com.lotusfern.tripjp.ocr

/**
 * Receipt not fully in the photo (Kwong 2026-11-25: "單不拍齊的，如知可同用戶講"). Printed text never reaches the
 * paper's edge, so text running into the photo's border means part of the receipt is outside the frame.
 * Pure, JVM-tested.
 */
object CutCheck {
    enum class Edge { TOP, BOTTOM, LEFT, RIGHT }

    /** Photo borders that text runs into. Width/height 0 = unknown size (nothing reported). */
    fun edges(lines: List<OcrLine>, width: Int, height: Int): Set<Edge> {
        if (width <= 0 || height <= 0) return emptySet()
        val text = lines.filter { it.text.count { c -> c.isLetterOrDigit() } >= 2 }
        if (text.size < 3) return emptySet()
        val mx = maxOf(3, width / 150); val my = maxOf(3, height / 150)
        val out = mutableSetOf<Edge>()
        if (text.any { it.top <= my }) out += Edge.TOP
        if (text.any { it.bottom >= height - my }) out += Edge.BOTTOM
        // A side needs two lines: one long line can just reach the border on a tight crop.
        if (text.count { it.left <= mx } >= 2) out += Edge.LEFT
        if (text.count { it.right >= width - mx } >= 2) out += Edge.RIGHT
        return out
    }
}
