package com.lotusfern.tripjp.translate

import android.content.Context
import java.text.Normalizer

/**
 * Offline goods dictionary (Kwong 2026-11-25: goods translation was poor). ~10,000 receipt words in Traditional and
 * Simplified Chinese, English and Korean, written with Claude at development time (tools/receipt-dict/, built into
 * assets/receipt_dict.tsv). A goods name is cleaned, then split by longest match; OCR that dropped a dakuten
 * (シーフート for シーフード) still matches. Pure apart from [get], JVM-tested.
 */
class ReceiptDictionary(entries: Map<String, Array<String>>) {

    /** One piece of a goods name: its translation, or the original text when the dictionary doesn't know it. */
    data class Segment(val text: String, val known: Boolean)

    /** [coverage] = share of the Japanese letters the dictionary knew. */
    data class Result(val segments: List<Segment>, val coverage: Double) {
        val complete get() = segments.all { it.known }
        val unknown get() = segments.filter { !it.known }.map { it.text }
    }

    private val exact = entries
    private val loose = HashMap<String, Array<String>>(entries.size * 2).apply { entries.forEach { (k, v) -> putIfAbsent(loosen(k), v) } }
    /** Longest key worth trying (receipt words are short; a few long product names would slow every lookup). */
    private val maxLen = minOf(entries.keys.maxOfOrNull { it.length } ?: 0, 24)
    /** Keys sorted (loosened) for prefix search: a receipt cuts long names off ("ミートボー" for ミートボール). */
    private val sortedLoose: Array<String> = loose.keys.toTypedArray().also { it.sort() }

    /** Dictionary word that starts with [prefix] (shortest such word), or null. Binary search: O(log n). */
    private fun byPrefix(prefix: String): Array<String>? {
        val p = loosen(prefix)
        var i = java.util.Arrays.binarySearch(sortedLoose, p).let { if (it >= 0) it else -it - 1 }
        var best: String? = null
        var seen = 0
        // Words sharing the prefix sit next to each other; look at a bounded few.
        while (i < sortedLoose.size && seen < 64 && sortedLoose[i].startsWith(p)) {
            val k = sortedLoose[i]
            if (best == null || k.length < best.length) best = k
            if (k.length == p.length + 1) break
            i++; seen++
        }
        return best?.let { loose[it] }
    }

    /** Column for the app language: zh-Hant, zh-Hans, English, Korean; every other language reads the English. */
    fun lookup(word: String, lang: ReceiptGlossary.Lang): String? =
        (exact[key(word)] ?: loose[loosen(key(word))])?.get(lang.ordinal)

    /**
     * Spending category of a goods name (FOOD, ALCOHOL, MEDICINE … see tools/receipt-dict/build.py): the category of the
     * longest word in it that has one. Null when no word has one.
     */
    fun category(name: String): String? {
        val s = clean(name)
        var best: String? = null
        var bestLen = 0
        var i = 0
        while (i < s.length) {
            if (s[i] == ' ') { i++; continue }
            var len = 0
            var hit: Array<String>? = null
            for (l in minOf(maxLen, s.length - i) downTo 1) {
                val sub = s.substring(i, i + l)
                if (' ' in sub) continue
                if (l == 1 && !isKanji(sub[0])) continue
                if (!wholeLatin(s, i, l)) continue
                val v = exact[sub] ?: loose[loosen(sub)]
                if (v != null) { hit = v; len = l; break }
            }
            if (hit == null) { i++; continue }
            val c = hit.getOrElse(4) { "" }
            // Alcohol wins over a drinks brand in the same name ("サッポロ" + "生ビール").
            if (c.isNotEmpty() && (len > bestLen || (c == "ALCOHOL" && best == "DRINK"))) { best = c; bestLen = len }
            i += len
        }
        return best
    }

    fun translate(name: String, lang: ReceiptGlossary.Lang): Result? {
        val s = clean(name)
        if (s.isEmpty()) return null
        val out = mutableListOf<Segment>()
        val unknown = StringBuilder()
        var jpTotal = 0
        var jpKnown = 0
        fun flush() {
            val u = unknown.toString().trim()
            unknown.clear()
            // A lone particle between two words ("サトウのごはん") says nothing on its own.
            if (u.isEmpty() || u in PARTICLES) return
            out += Segment(u, known = false)
        }
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == ' ') { flush(); i++; continue }
            var hit: Array<String>? = null
            var len = 0
            // The rest of the name is one word cut off by the receipt printer ("ミートボー" for ミートボール):
            // complete it before splitting it into shorter words (ミート + ボー).
            val rest = s.substring(i)
            if (rest.length >= 3 && rest.all(::isKana) && exact[rest] == null && loose[loosen(rest)] == null) {
                val v = byPrefix(rest)
                if (v != null) { hit = v; len = rest.length }
            }
            if (hit == null) for (l in minOf(maxLen, s.length - i) downTo 1) {
                val sub = s.substring(i, i + l)
                if (' ' in sub) continue
                // One-letter kana is never a word on its own ("の", "ー"); one kanji can be (鮭, 梅).
                if (l == 1 && !isKanji(sub[0]) && !sub[0].isLetterOrDigit()) continue
                if (l == 1 && isKana(sub[0])) continue
                if (!wholeLatin(s, i, l)) continue
                val v = exact[sub] ?: loose[loosen(sub)]
                if (v != null) { hit = v; len = l; break }
            }
            if (hit != null) {
                flush()
                out += Segment(hit[lang.ordinal], known = true)
                val jp = s.substring(i, i + len).count(::isJapanese)
                jpTotal += jp; jpKnown += jp
                i += len
            } else {
                if (isJapanese(c)) jpTotal++
                unknown.append(c)
                i++
            }
        }
        flush()
        if (out.isEmpty() || out.none { it.known }) return Result(out, 0.0).takeIf { out.isNotEmpty() }
        return Result(out, if (jpTotal == 0) 1.0 else jpKnown.toDouble() / jpTotal)
    }

    companion object {
        @Volatile private var shared: ReceiptDictionary? = null

        /** Loaded once from assets (about 0.5 MB). */
        fun get(context: Context): ReceiptDictionary = shared ?: synchronized(this) {
            shared ?: parse(context.assets.open("receipt_dict.tsv").bufferedReader().readText()).also { shared = it }
        }

        fun parse(tsv: String): ReceiptDictionary {
            // File order kept: when two words loosen to the same key, the earlier one wins (same as iOS).
            val map = LinkedHashMap<String, Array<String>>()
            tsv.lineSequence().forEach { line ->
                val p = line.split('\t')
                if (p.size >= 5) map.putIfAbsent(key(p[0]), arrayOf(p[1], p[2], p[3], p[4], p.getOrElse(5) { "" }))
            }
            return ReceiptDictionary(map)
        }

        private val PARTICLES = setOf("の", "と", "や", "が", "入", "入り", "付", "付き", "風", "用")

        fun key(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFKC).replace(" ", "")

        /** Kana with dakuten / handakuten → plain kana; long-vowel look-alikes → ー. Built once (fast per character). */
        private val LOOSE_CHAR: Map<Char, Char> = HashMap<Char, Char>().apply {
            for (c in '\u3041'..'\u30FF') {
                val base = Normalizer.normalize(c.toString(), Normalizer.Form.NFD)[0]
                if (base != c) put(c, base)
            }
            "ｰ-－—―‐".forEach { put(it, 'ー') }
        }

        /** Without dakuten / handakuten and with one kind of long-vowel mark: OCR often drops or swaps them. */
        fun loosen(s: String): String {
            val b = StringBuilder(s.length)
            for (c in s) b.append(LOOSE_CHAR[c] ?: c)
            return b.toString()
        }

        /**
         * Receipt noise removed before lookup: section codes ("510_"), marks, sizes and counts ("525ml", "2個",
         * "x2", "@570"), prices and JAN codes. Half-width katakana becomes full-width (NFKC).
         */
        fun clean(name: String): String = Normalizer.normalize(name, Normalizer.Form.NFKC)
            .replace(Regex("""^\s*[A-Za-z]?\d{2,5}\s*[_\-:：.]\s*"""), " ")
            .replace(Regex("""[※★☆◎●○◇◆■□*＊#【】\[\]「」『』()（）]"""), " ")
            .replace(Regex("""[@＠]\s*\d[\d,]*"""), " ")
            .replace(Regex("""\d*\s*[コ個]?\s*[xX×✕]\s*単?\s*\d+"""), " ")
            .replace(Regex("""(?<=\d)\s*軽|\s軽$|^!?特\s"""), " ")
            .replace(Regex("""\d+(\.\d+)?\s*(ml|mL|ML|l|L|g|G|kg|KG|個|本|枚|袋|入|コ|P|p|cm|mm|%|円)"""), " ")
            .replace(Regex("""\b\d+\b"""), " ")
            .replace(Regex("""(?<=\D)\d+$"""), " ")
            .replace(Regex("""\s+"""), " ").trim()

        /** A match may not start or end inside a Latin word ("GO" in "GOOD", "OD" in "GOOD"). */
        private fun wholeLatin(s: String, i: Int, l: Int): Boolean {
            fun latin(c: Char) = c in 'A'..'Z' || c in 'a'..'z'
            if (latin(s[i]) && i > 0 && latin(s[i - 1])) return false
            if (latin(s[i + l - 1]) && i + l < s.length && latin(s[i + l])) return false
            return true
        }

        private fun isKanji(c: Char) = c in '一'..'鿿' || c == '々'
        private fun isKana(c: Char) = c in '぀'..'ヿ'
        private fun isJapanese(c: Char) = isKanji(c) || (isKana(c) && c != 'ー')
    }
}
