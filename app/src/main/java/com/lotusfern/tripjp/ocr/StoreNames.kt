package com.lotusfern.tripjp.ocr

import java.text.Normalizer

/**
 * Chains tourists shop at, so a store name can be recognised anywhere on the receipt (logos are often images, the
 * name may only appear in the footer) and despite one misread character. Canonical names as the chains print them.
 */
object StoreNames {
    /** NFKC, lower case, no spaces/dots/dashes; dakuten removed (OCR often drops them: ブ→フ). */
    private fun norm(s: String) = Normalizer.normalize(Normalizer.normalize(s, Normalizer.Form.NFKC), Normalizer.Form.NFD)
        .replace(Regex("""[\u3099\u309A\u0300-\u036F]"""), "")
        .lowercase()
        .replace(Regex("""[\s・･\-‐ー－=〓]"""), "")

    /** (normalised spelling, canonical name), longest first so 松屋銀座 wins over 松屋 and ナチュラルローソン over ローソン. */
    private val INDEX: List<Pair<String, String>> = StoreDirectory.ALL.flatMap { e -> (listOf(e.ja) + e.aliases).map { norm(it) to e.ja } }
        .sortedByDescending { it.first.length }
        .filter { it.first.length >= 2 }

    /** Canonical chain name found in [rows] (exact, or one wrong character for names of 4+ letters). */
    fun findChain(rows: List<String>): String? {
        // Header and footer only: goods lines can contain brand names (ロイズ生チョコ at a convenience store).
        val texts = rows.map(::norm)
        val near = (texts.take(8) + texts.takeLast(4)).distinct()
        // ASCII short forms (USJ, KFC, GU) must be whole words; Japanese names may be anywhere in the row.
        INDEX.forEach { (key, name) ->
            if (key.length >= 3 && near.any { if (key.all { it.code < 128 } && key.length <= 4) Regex("(?<![a-z])" + Regex.escape(key) + "(?![a-z])").containsMatchIn(it) else key in it }) return name
        }
        INDEX.forEach { (key, name) -> if (key.length == 2 && near.any { it == key || it.startsWith(key) && it.length <= 4 }) return name }
        // Short names misread by one character at the start of a row ("ローノン教育店" → ローソン).
        INDEX.forEach { (key, name) -> if (key.length in 3..4 && key.none { it.code < 128 } && near.take(4).any { it.length >= key.length && substringDistance(key, it.take(key.length)) <= 1 && it.take(key.length).count { c -> c in key } >= key.length - 1 }) return name }
        // OCR misreads: 1 edit for 4–6 letters, 2 for 7+ (insert, delete or replace).
        INDEX.forEach { (key, name) ->
            // Short names only fuzzy at a row start (below): "ション" inside セルフメディケーション is not ジョーシン.
            val allowed = when { key.all { it.code < 128 } && key.length < 6 -> 0; key.length >= 7 -> 2; key.length >= 5 -> 1; else -> 0 }
            if (allowed > 0 && near.take(6).plus(near.takeLast(4)).any { substringDistance(key, it) <= allowed }) return name
        }
        return null
    }

    /** Smallest edit distance between [key] and any substring of [text] (Sellers). */
    internal fun substringDistance(key: String, text: String): Int {
        var prev = IntArray(text.length + 1) // 0 everywhere: a match may start anywhere in text
        for (i in 1..key.length) {
            val cur = IntArray(text.length + 1).also { it[0] = i }
            for (j in 1..text.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (key[i - 1] == text[j - 1]) 0 else 1)
            }
            prev = cur
        }
        return prev.min()
    }

    /** Branch line such as "千代田店" / "心斎橋筋店" / "梅田本店" near the top. */
    fun findBranch(rows: List<String>): String? = rows.take(8).map { Normalizer.normalize(it, Normalizer.Form.NFKC).trim() }
        .firstNotNullOfOrNull { r ->
            // "福生東口駅前店 TL042(552) 4288" → 福生東口駅前店; "はま寿司 都島本通店" kept whole (it contains the chain).
            Regex("""(?:^|\s)([^\s¥:：\-()（）]{1,16}(?:本店|店))(?=\s|$)""").find(r)?.let { m ->
                val before = r.substring(0, m.range.first).trim()
                val token = m.groupValues[1]
                if (token.count { it.isLetter() && it != 'ー' } < 2) null
                else if (before.isNotEmpty() && before.count { it.isLetter() } >= 2 && !before.any(Char::isDigit)) "$before $token" else token
            }
        }
}
