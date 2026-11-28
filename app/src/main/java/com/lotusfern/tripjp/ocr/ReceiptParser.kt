package com.lotusfern.tripjp.ocr

import java.text.Normalizer
import java.time.LocalDate

/** Fields read from a receipt. [unsure] lists fields the user should check (shown yellow). */
data class ParsedReceipt(
    val storeName: String? = null,
    val date: LocalDate? = null,
    val minute: Int? = null,
    val totalYen: Int? = null,
    val tax8Yen: Int? = null,
    val tax10Yen: Int? = null,
    val taxFreeMark: Boolean = false,
    /** Qualified invoice registration number "T" + 13 digits: the best store key (design §3.2). */
    val registrationNo: String? = null,
    /** Shop phone, digits only: with [registrationNo], remembers the user's corrected store name. */
    val phone: String? = null,
    /** Receipt / transaction number printed on the receipt. */
    val receiptNo: String? = null,
    /** Goods lines, best effort (design §11.3: recall ≥ 70%). Names stay in Japanese as printed. */
    val items: List<ParsedItem> = emptyList(),
    val unsure: Set<Field> = emptySet(),
) {
    enum class Field { STORE, DATE, TIME, TOTAL, TAX, ITEMS }
}

/** [taxRate] 8 when the line carries a reduced-rate mark (軽, ※, *), else null (unknown). */
/** [priceYen] is the line amount; [quantity] > 1 when the receipt prints "@116 × 2" / "(¥116 X 2個)". */
data class ParsedItem(val name: String, val priceYen: Int, val taxRate: Int?, val quantity: Int = 1)

/**
 * Turns OCR rows (see RowAssembler) into receipt fields. Pure Kotlin so it is unit tested on the JVM with
 * real receipts' text later (samples stay out of git). Bump [VERSION] when the rules change.
 */
object ReceiptParser {
    const val VERSION = 1

    private val NUM = Regex("""[¥\\]?\s*(-?\d{1,3}(?:,\d{3})+|-?\d+)\s*円?""")
    private val TOTAL_WORDS = Regex("""総合計|合\s*計|お買上計|お買上げ計|お買い上げ計|お会計|ご請求|総計|税込計|TOTAL""", RegexOption.IGNORE_CASE)
    private val NOT_TOTAL = Regex("""小\s*計|対象|内税|消費税|点数|お預|預り|釣|値引前|ポイント|税抜|商品合計|値引合計|税合計|還元|タイショウ|現計|品計|本体合計|定価合計|割引|お預り合計|取扱合計|請求合計|入金合計|現金|費税|日付|日時|[外内]\s*税\s*計""")
    private val TAX_FREE = Regex("""免税|免稅|TAX\s*-?\s*FREE|TAX\s*REFUND|輸出物品|購入記録票""", RegexOption.IGNORE_CASE)
    private val TARGET = Regex("""対象|対\s*額|タイショウ""")
    /** "レシートNo.1234", "取引番号:0012-3456", "伝票No 789", "No.000123". */
    private val RECEIPT_NO = Regex("""(?:レシート|取引|伝.|会計|お買上|受付)\s*(?:No|NO|番号|#)\.?\s*[:：]?\s*([0-9][0-9\-]{2,})|(?<![A-Za-z])No\.?\s*[:：]?\s*([0-9]{3,})""")
    private val RECEIPT_NO_LABEL = Regex("""(?:レシート|取引|伝.|会計|受付)\s*(?:No|NO|番号)""")
    private val LONG_NO = Regex("""(?<![\d\-])(\d{2,4}(?:-\d{2,5}){2,})(?![\d\-])""")
    private val PHONE = Regex("""0\d{1,4}-\d{1,4}-\d{3,4}""")
    private val REG_NO = Regex("""T\s?(\d{13})""")
    private val DATE_YMD = Regex("""(20\d{2})\s*[年/.\-]\s*(\d{1,2})\s*[月/.\-]\s*(\d{1,2})""")
    private val DATE_REIWA = Regex("""令和\s*(\d{1,2}|元)\s*年\s*(\d{1,2})\s*月\s*(\d{1,2})""")
    private val DATE_SHORT = Regex("""(?<!\d)(\d{2})[/.](\d{1,2})[/.](\d{1,2})(?!\d)""")
    private val TIME = Regex("""(?<![\d\-])([0-2]?\d)\s*[:：時]\s*([0-5]\d)(?![\d\-])""")
    private val STORE_SKIP = Regex("""領収|レシート|RECEIPT|いらっしゃい|ありがとう|登録番号|TEL|電話|〒|\d{2,4}-\d{2,4}-\d{3,4}|https?:|www\.|\.(com|jp|net)|/|税|対象|¥|様|領収|No[.\s:]|^\*|伝票""", RegexOption.IGNORE_CASE)

    /** Digits of [short] appear in order in [long] ("1,31" in 1,361; "20" in 200). */
    private fun digitsWithin(short: Int, long: Int): Boolean {
        val a = short.toString(); val b = long.toString()
        if (a.length >= b.length) return false
        var i = 0
        for (c in b) if (i < a.length && c == a[i]) i++
        return i == a.length
    }

    /** Subtotal, subtotal + 外税, and paid amounts: what the total should be when 合計 lost digits. */
    private fun totalCandidates(rows: List<String>): List<Int> {
        val subs = rows.filter { Regex("""^小\s*計""").containsMatchIn(it.trim()) }.mapNotNull { amounts(it).lastOrNull() }
        val out = subs.toMutableList()
        for (s in subs) {
            val ex = rows.filter { Regex("""外\s*税|消費税""").containsMatchIn(it) && !Regex("""対象|小\s*計|内|品計""").containsMatchIn(it) }
                .mapNotNull { amounts(it).lastOrNull() }.filter { it in 1..(s * 0.11 + 1).toInt() }.distinct()
            if (ex.isNotEmpty()) out += s + ex.sum()
        }
        out += rows.filter { Regex("""現\s*計|カード|電子マネー|支払""").containsMatchIn(it) }.mapNotNull { amounts(it).lastOrNull() }
        return out.filter { it >= 10 }
    }

    /** Any printed tax agrees with total [t], included (8/108, 10/110) or added on top of t - tax. ¥-as-4 taxes too. */
    private fun taxAgrees(t: Int, rows: List<String>): Boolean {
        val taxes = rows.filter { Regex("""消費税|税等|税額|内\s*税|外\s*税""").containsMatchIn(it) && !Regex("""対象|小\s*計""").containsMatchIn(it) }
            .mapNotNull { amounts(it).lastOrNull() }
            .flatMap { x -> listOfNotNull(x, x.toString().takeIf { it.length >= 3 && it[0] == '4' }?.drop(1)?.toIntOrNull()) }
        return taxes.any { x -> listOf(8, 10).any { r ->
            kotlin.math.abs(x - t * r / (100.0 + r)) <= 2 || (x < t && kotlin.math.abs(x - (t - x) * r / 100.0) <= 2) } }
    }

    /** 合計 read with digits missing ("合計 1,31" for ¥1,361, "倉計 20" for ¥200): the matching longer candidate. */
    private fun fixTruncated(t: Int, rows: List<String>): Int? {
        val c = totalCandidates(rows)
        if (t in c || taxAgrees(t, rows)) return null
        // "41,570" next to a ¥1,570 total is the same ¥-as-4 misread, not a longer total.
        return c.filter { it > t && it.toString().length - t.toString().length <= 2 && digitsWithin(t, it) && it.toString() != "4$t" }.minOrNull()
    }

    /** The total without a leading 4 misread from ¥, or null when the 4 looks real. */
    private fun fixYenAsFour(t: Int, rows: List<String>): Int? {
        val s = t.toString()
        if (s.length < 3 || s[0] != '4') return null
        val rest = s.drop(1).trimStart('0').toIntOrNull()?.takeIf { it >= 10 } ?: return null
        val taxes = listOfNotNull(taxFor(rows, eight = true)?.let { it to 8 }, taxFor(rows, eight = false)?.let { it to 10 })
        // No rate printed ("内消費税 ¥124"): either rate may fit.
        val plain = rows.filter { Regex("""消費税|内\s*税""").containsMatchIn(it) && !it.contains("%") && !it.contains("計") }
            .mapNotNull { amounts(it).lastOrNull() }
        fun near(tax: Int, total: Int, r: Int) = kotlin.math.abs(tax - total * r / (100.0 + r)) <= 2
        fun fits(total: Int) = if (taxes.isNotEmpty()) taxes.all { (tax, r) -> near(tax, total, r) }
            else plain.isNotEmpty() && plain.any { near(it, total, 8) || near(it, total, 10) }
        if (fits(t)) return null // the tax agrees with the 4 (bench w0255: ¥4,378, tax ¥398)
        if (fits(rest)) return rest
        // Only payment / total rows count: an item could cost the same as the rest by chance.
        val paid = Regex("""預|支払|カード|現金|クレジット|電子マネー|交通系|QUIC|iD|PayPay|お買上|計|対象""")
        val taxMax = (taxes.map { it.first } + plain).map { x -> if (x > rest && x >= 100 && x.toString().startsWith("4")) x.toString().drop(1).toIntOrNull() ?: 0 else x }.maxOrNull() ?: 0
        return if (rest > taxMax && rows.any { paid.containsMatchIn(it) && rest in amounts(it) && t !in amounts(it) }) rest else null
    }

    /** Slogans and notices at the top of a receipt ("簡単・便利な…スマホを", "ぜひご利用くださいませ!"): not the shop. */
    private val PROMO = Regex("""ください|ませ|ございます|明細|\d\s*月\s*\d{1,2}\s*日|[をにへで][/!！]?\s*$|ぜひ|以内|毎日|便利|お得|^[\\\\【<＜〈]""")

    /** Address lines that are not the shop: building + floor ("第2宝山ビル1F"), 丁目/番地, "1-2-3". */
    private val ADDRESS = Regex("""ビル\s*\d*\s*[FＦ階]?\s*$|ビル\s*\d+\s*[FＦ階]|\d\s*[FＦ]\s*$|\d+\s*階|丁目|番地|\d+-\d+-\d+""")

    /** A time of day ("受付時間:16:20", "営業時間 9:00~21:00") is never the shop name. */
    private val CLOCK = Regex("""\d{1,2}\s*[:：]\s*\d{2}""")

    /** @param heights tallest text height per row (from RowAssembler.rowsWithHeight), or null. */
    fun parse(rawRows: List<String>, heights: List<Int>? = null, today: LocalDate = LocalDate.now()): ParsedReceipt {
        val kept = rawRows.indices.filter { rawRows[it].isNotBlank() }
        val rows = kept.map { normalise(rawRows[it]) }
        val rowHeights = heights?.let { h -> kept.map { h.getOrElse(it) { 0 } } }
        val unsure = mutableSetOf<ParsedReceipt.Field>()

        val date = findDate(rows) ?: findMonthDay(rows, today)
        // Prefer the time printed on the date row (a photo may also catch a phone's clock). 24:xx is kept as clock time.
        fun timeIn(r: String) = if (Regex("""\d{1,2}[:：]\d{2}\s*[-~〜～]\s*\d{1,2}[:：]\d{2}""").containsMatchIn(r)) null else TIME.find(r)?.let { m -> val h = m.groupValues[1].toInt(); if (h <= 24) (h % 24) * 60 + m.groupValues[2].toInt() else null }
        val dateRow = rows.firstOrNull { DATE_YMD.containsMatchIn(it) || DATE_REIWA.containsMatchIn(it) || DATE_SHORT.containsMatchIn(it) }
        val minute = dateRow?.let(::timeIn) ?: rows.firstNotNullOfOrNull(::timeIn)

        // 合計 is often misread (テ言計, 含計): fall back to any "…計" row with a yen amount that isn't a subtotal or tax row.
        // 対象 rows add up to the total on most receipts (cash-back rows excluded).
        val targetSum = rows.filter { (TARGET.containsMatchIn(it) || Regex("""\(\s*消\s*\d""").containsMatchIn(it)) && !Regex("""キャッシュ|還元|運元|選元|値引|ポイント""").containsMatchIn(it) }
            .mapNotNull { r -> amounts(r).takeIf { it.isNotEmpty() }?.max() }.takeIf { it.isNotEmpty() }?.sum()
        // "合計" printed alone with its amount on the row above or below (bench n0684: "(税合計 3,724" / "合計").
        // Tax amounts; "(内 10%税額" with "¥67)" on the next row counts too.
        val taxRows = rows.indices.filter { Regex("""外\s*税|消費税|内\s*税|税\s*額""").containsMatchIn(rows[it]) }
            .mapNotNull { amounts(rows[it]).lastOrNull() ?: rows.getOrNull(it + 1)?.let { n -> amounts(n).lastOrNull() } }
        val allAmounts = rows.flatMap { amounts(it) }.toSet()
        // Tax included (8/108, 10/110 of it), or two printed amounts that are a base and its tax (m0782: 1,582 + 126).
        fun taxFits(a: Int) = taxRows.any { t -> listOf(8, 10).any { rt -> kotlin.math.abs(t - a * rt / (100.0 + rt)) <= 2 } } ||
            allAmounts.any { x -> x in 100 until a && (a - x) in allAmounts && listOf(8, 10).any { rt -> kotlin.math.abs((a - x) - x * rt / 100.0) <= 1 } }
        val bareTotal = rows.indices.firstNotNullOfOrNull { i ->
            if (!Regex("""^\(?\s*(総\s*)?合\s*計\s*\)?$""").matches(rows[i].trim())) return@firstNotNullOfOrNull null
            val sub = rows.firstOrNull { Regex("""^小\s*計""").containsMatchIn(it.trim()) }?.let { amounts(it).lastOrNull() }
            // Amounts can sit half a row above their labels (m0782) or below (n2110): the neighbour the tax fits wins.
            val near = listOfNotNull(rows.getOrNull(i + 1), rows.getOrNull(i - 1))
                .filter { !it.trim().endsWith(")") && !Regex("""釣""").containsMatchIn(it) } // "(内 10%税額 ¥265)" is the tax
                .mapNotNull { r -> amounts(r).lastOrNull()?.takeIf { it >= 10 }?.let { r to it } }
            near.firstOrNull { taxFits(it.second) }?.second
                // A bare amount no smaller than 小計 (a discount can sit between them, n2110 — covered by the tax fit).
                ?: near.firstOrNull { (r, a) -> r.count { c -> c.isLetter() } == 0 && (sub == null || a >= sub) }?.second
        }
        val readTotal = bareTotal ?: (rows.filter { it.contains("総合計") } + rows.filter { TOTAL_WORDS.containsMatchIn(it) && !NOT_TOTAL.containsMatchIn(it) } +
            rows.filter { (Regex("""計\s*[¥\d]""").containsMatchIn(it) || Regex("""^合\s+¥?\s*\d""").containsMatchIn(it)) && !NOT_TOTAL.containsMatchIn(it) })
            .firstNotNullOfOrNull { r -> amounts(r).lastOrNull()?.takeIf { it >= 10 } }
            ?: totalFallback(rows)?.also { unsure += ParsedReceipt.Field.TOTAL }
            // 合計 label lost: the larger of the 対象 sum and the biggest amount alone on a row ("38,397").
            ?: listOfNotNull(targetSum, rows.filter { Regex("""^¥?\s*\d{1,3}([,.]\s?\d{3})+$|^¥\s*\d{3,6}$""").matches(it.trim()) }
                .mapNotNull { amounts(it).lastOrNull() }.maxOrNull()).maxOrNull()?.also { unsure += ParsedReceipt.Field.TOTAL }
            ?: run { unsure += ParsedReceipt.Field.TOTAL; null }

        // "¥1,380" read as "41,380": a leading 4 is a ¥ when the rest is printed elsewhere (paid, card) and the
        // total itself is not, or when only the rest fits the printed tax (bench: 41380, 41570, 42046, 4800).
        val total = readTotal?.let { t -> fixYenAsFour(t, rows) ?: t }?.let { t -> fixTruncated(t, rows) ?: t }
            ?.also { if (it != readTotal) unsure += ParsedReceipt.Field.TOTAL }

        // A tax can't exceed rate/(100+rate) of the total; "421" for ¥21 is a ¥ read as 4.
        fun sane(t: Int?, rate: Int): Int? {
            if (t == null || total == null || total <= 0) return t
            val limit = total * rate / (100.0 + rate) + 2
            if (t <= limit) return t
            val s = t.toString()
            return if (s.length > 1 && s[0] == '4' && s.drop(1).toInt() <= limit) s.drop(1).toInt() else t
        }
        var tax8 = sane(taxFor(rows, eight = true), 8)
        var tax10 = sane(taxFor(rows, eight = false), 10)
        var taxGuessed = false
        if (tax8 == null && tax10 == null) {
            // 対象 amounts per rate: tax-exclusive (外税/税抜) bases are taxed on top, others include the tax.
            fun base(r8: Boolean): Pair<Int, Boolean>? {
                val re = if (r8) Regex("""(?<!\d)8\s*%""") else Regex("""10\s*%""")
                val row = rows.firstOrNull { re.containsMatchIn(it) && TARGET.containsMatchIn(it) } ?: return null
                val amt = amounts(row).maxOrNull() ?: return null
                return amt to Regex("""外税|税抜""").containsMatchIn(row)
            }
            fun taxOf(b: Pair<Int, Boolean>, r: Int) = Math.round(if (b.second) b.first * r / 100.0 else b.first * r / (100.0 + r)).toInt()
            var b8 = base(true); var b10 = base(false)
            // Both inclusive bases should add up to the total; if not, trust the total and the smaller base.
            if (b8 != null && b10 != null && total != null && !b8.second && !b10.second && b8.first + b10.first != total) {
                if (b8.first >= b10.first) b8 = (total - b10.first) to false else b10 = (total - b8.first) to false
            }
            // One receipt-wide tax with no rate: "(内消費税等 ¥48)", "内税 ¥619", "消費税等 194円を含みます", "Tax Amount ¥1,180".
            // Several such rows (内税 241, 消費税等 2,603): the largest is the receipt's tax.
            val single = rows.filter {
                Regex("""内.{0,2}消費税|消費税|費税等|^\(?\s*内\s*税|^外\s*税\s*¥?\s*\d|Tax\s*Amount|免税額|税額""", RegexOption.IGNORE_CASE).containsMatchIn(it) &&
                    !TARGET.containsMatchIn(it) && !it.contains("%") && !it.contains("計")
            }.mapNotNull { r -> amounts(r).lastOrNull() ?: rows.getOrNull(rows.indexOf(r) + 1)?.let { amounts(it).lastOrNull() } }
                .filter { t -> total == null || t <= total * 0.11 + 1 }.maxOrNull()
            taxGuessed = true
            when {
                single != null && b8 != null && b10 != null -> { tax8 = taxOf(b8, 8); tax10 = single - tax8!! }
                single != null && b8 != null -> tax8 = single
                single != null && b10 != null -> tax10 = single
                single != null && total != null && total > 0 -> {
                    val d8 = kotlin.math.abs(single - total * 8.0 / 108); val d10 = kotlin.math.abs(single - total * 10.0 / 110)
                    if (d8 < d10) tax8 = single else tax10 = single
                }
                single == null && (b8 != null || b10 != null) -> {
                    // No tax printed at all: estimate from the 対象 amounts and ask the user to check.
                    tax8 = b8?.let { taxOf(it, 8) }; tax10 = b10?.let { taxOf(it, 10) }
                    unsure += ParsedReceipt.Field.TAX
                }
            }
        }
        if (tax8 == null && tax10 == null) unsure += ParsedReceipt.Field.TAX
        else if (total != null) {
            // Inclusive tax can't exceed 8/108 or 10/110 of the total (a little slack for rounding).
            val max = total * 10 / 110 + 2
            if ((tax8 ?: 0) + (tax10 ?: 0) > max) unsure += ParsedReceipt.Field.TAX
        }

        // Store: a known chain anywhere on the receipt (+ branch), else the biggest print among the top rows.
        val chain = StoreNames.findChain(rows)
        val store = if (chain != null) {
            val branch = StoreNames.findBranch(rows)
            // A branch line may start with the chain name misread ("ローノン教育店"): keep only the branch part.
            val chainLen = chain.length
            val cleanBranch = branch?.let { b ->
                if (!b.contains(chain) && b.length > chainLen + 1 && StoreNames.substringDistance(chain, b.take(chainLen)) <= 1) b.drop(chainLen).trim() else b
            }
            when {
                cleanBranch == null -> chain
                cleanBranch.contains(chain) -> cleanBranch
                else -> "$chain $cleanBranch"
            }
        } else {
            val candidates = rows.take(8).indices.filter { i ->
                val r = rows[i]
                !STORE_SKIP.containsMatchIn(r) && r.count { it.isLetter() } >= 2 &&
                    !DATE_YMD.containsMatchIn(r) && !DATE_REIWA.containsMatchIn(r) && !DATE_SHORT.containsMatchIn(r) &&
                    !TOTAL_WORDS.containsMatchIn(r) && !TAX_FREE.matches(r) && !ADDRESS.containsMatchIn(r) && !CLOCK.containsMatchIn(r) && !r.matches(Regex(".*(都|道|府|県|市|区|町|村).*\\d.*")) &&
                    !PROMO.containsMatchIn(r)
            }
            // A branch line ("葛西店") beats a bigger slogan; else the biggest print.
            val branchRow = candidates.firstOrNull { rows[it].trim().let { r -> r.endsWith("店") && r.length <= 16 && !r.contains("〇") } }
            val pick = branchRow ?: if (rowHeights != null) candidates.maxByOrNull { rowHeights[it] } else candidates.firstOrNull()
            // Chain name on the row above a short branch ("ライフ" + "大淀中店"): keep both.
            val joinedBranch = branchRow?.takeIf { rows[it].trim().length <= 8 }?.let { b ->
                val above = listOf(b - 2, b - 1).filter { it in candidates }
                if (above.isEmpty()) null else (above.map { rows[it].trim() } + rows[b].trim()).joinToString(" ")
            }
            // The shop name often repeats in the footer, printed cleanly ("配GOOD DAY" at the top, "GOOD DAY" below).
            val footer = rows.takeLast(4).firstOrNull { f ->
                val nf = f.lowercase().filter { it.isLetterOrDigit() }
                nf.length >= 4 && candidates.any { c -> nf in rows[c].lowercase().filter { it.isLetterOrDigit() } }
            }
            footer ?: joinedBranch?.take(40) ?: pick?.let { rows[it].take(40) }
        }
        if (chain == null) unsure += ParsedReceipt.Field.STORE // only a known chain counts as certain
        if (date == null) unsure += ParsedReceipt.Field.DATE
        if (minute == null) unsure += ParsedReceipt.Field.TIME

        // Only one tax rate on the receipt: items without a mark take it.
        var found = findItems(rows)
        // Prices paired with the wrong rows (slanted photo): names and prices in order fit the total better.
        if (total != null && found.sumOf { it.priceYen } != total) zipItems(rows)?.let { z ->
            if (kotlin.math.abs(z.sumOf { it.priceYen } - total) < kotlin.math.abs(found.sumOf { it.priceYen } - total) && z.size >= found.size) found = z
        }
        // A "*" in front of (nearly) every item is a list bullet (restaurants), not the reduced-rate mark.
        val starred = rows.count { Regex("""^\s*\*\s*\S""").containsMatchIn(it) && !Regex("""^\s*\*\s*[\d,]+$""").matches(it) }
        if (found.size >= 3 && starred >= found.size * 0.8 && tax8 == null) found = found.map { if (it.taxRate == 8) it.copy(taxRate = null) else it }
        val onlyRate = when {
            found.any { it.taxRate == 8 } -> null // reduced-rate goods present: the receipt isn't single-rate
            taxGuessed -> null // rate only inferred from one total tax: don't push it onto the goods
            tax10 != null && tax8 == null -> 10
            tax8 != null && tax10 == null -> 8
            else -> null
        }
        val items = found.map { if (it.taxRate == null && onlyRate != null) it.copy(taxRate = onlyRate) else it }
        if (items.isNotEmpty() && total != null && items.sumOf { it.priceYen } != total) unsure += ParsedReceipt.Field.ITEMS

        return ParsedReceipt(
            storeName = store,
            date = date,
            minute = minute,
            totalYen = total,
            tax8Yen = tax8,
            tax10Yen = tax10,
            taxFreeMark = rows.any { TAX_FREE.containsMatchIn(it) },
            registrationNo = rows.firstNotNullOfOrNull { r ->
                val compact = r.replace(" ", "")
                REG_NO.find(compact)?.let { m -> "T" + m.groupValues[1] }
                    ?: if (compact.contains("登録番号")) Regex("""(?<!\d)(\d{13})(?!\d)""").find(compact)?.let { "T" + it.groupValues[1] } else null
            },
            items = items,
            phone = rows.firstNotNullOfOrNull { PHONE.find(it)?.value?.filter(Char::isDigit) },
            receiptNo = findReceiptNo(rows),
            unsure = unsure,
        )
    }

    /** Full-width to half-width (NFKC), yen signs unified, O/o/l misread inside numbers left alone. */
    fun normalise(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFKC)
        .replace('￥', '¥').replace('\\', '¥').replace('，', ',')
        .replace(Regex("""(\d+)\s*\.\s*0+\s*%"""), "$1%") // "8.00%" → "8%"
        .let(::fixMisreads)
        .trim()

    /**
     * ML Kit misreads seen on real receipts (bench 2026-11-25): ¥ as V/Y/$/f (and * in money rows), % as 96/6/9
     * ("( 896)", "1096", "10%6", "(税率109対象", "内消費税等 89 ¥11"), 軽 as 経, 合計 as 合 言十.
     */
    private fun fixMisreads(row: String): String {
        var r = row.replace(Regex("""(?<=^|[\s(])[VYfN$](?=\s*\d)"""), "¥")
            .replace(Regex("""(?<=\d),\s*(\d)\s+(\d)\s*(\d)(?!\d)"""), ",$1$2$3") // "4, 5 10" → "4,510"
        val money = Regex("""税|対象|計|預|支払|釣|合""").containsMatchIn(r)
        if (money) { // "¥17,4 O O" → "¥17,400"
            var prev: String
            do { prev = r; r = r.replace(Regex("""(?<=[\d,]\s?)[OoＯ]"""), "0") } while (r != prev)
        }
        if (money) r = r.replace(Regex("""(?<=^|[\s(])\*(?=\s*\d)"""), "¥")
        if (Regex("""税|対象""").containsMatchIn(r)) {
            r = r.replace(Regex("""(?<!\d)(8|10)\s*%\s*\d(?![\d,])"""), "$1%")      // 10%6
                .replace(Regex("""(?<![\d,¥])(8|10)9?6(?=\s*(\)|対象|\s[¥\d]))"""), "$1%") // 896, 1096
                .replace(Regex("""(?<![\d,¥])(8|10)9%"""), "$1%")                       // 89%
                .replace(Regex("""(?<![\d,¥])(8|10)9(?=\s*(対象|\s*[¥]))"""), "$1%")       // 109対象, 89 ¥11
        }
        if (Regex("""\d{2,4}\s*[/年]""").containsMatchIn(r)) r = r.replace(Regex("""(?<=[/年月\d])[oO](?=\d|\D|$)"""), "0") // "2024/05/o9"
        return r.replace(Regex("""(\d)\s*経"""), "$1軽")
            .replace(Regex("""合\s*(言十|言|訂|十)"""), "合計")
            .replace(Regex("""^[音倉]\s*計|^言\s*計"""), "合計")
    }

    private fun amounts(row: String): List<Int> =
        NUM.findAll(row.replace(Regex("""No\.?\s*\d+"""), " ")
            .replace(Regex("""(?<=\s|^|\()Y(?=\s*\d)"""), "¥")
            .replace(Regex("""¥\s*(\d[\d,.\s]*\d)""")) { "¥" + it.groupValues[1].replace(Regex("""[\s,.]"""), "") }
            .replace(Regex("""(\d)\s*[,.]\s*(\d{3})(?!\d)"""), "$1$2").replace(Regex("""\d+\s*%"""), " ").replace(Regex("""\d{1,2}:\d{2}"""), " "))
            .mapNotNull { it.groupValues[1].replace(",", "").toIntOrNull() }
            .toList()

    private fun findDate(allRows: List<String>): LocalDate? {
        // Point-card expiry dates ("ポイント有効期限 2015年05月31日") are not the purchase date.
        val rows = allRows.filterNot { Regex("""期限|有効|まで""").containsMatchIn(it) }
        for (r in rows) {
            DATE_YMD.find(r)?.let { m -> date(m.groupValues[1].toInt(), m.groupValues[2], m.groupValues[3])?.let { return it } }
            DATE_REIWA.find(r)?.let { m ->
                val y = if (m.groupValues[1] == "元") 1 else m.groupValues[1].toInt()
                date(2018 + y, m.groupValues[2], m.groupValues[3])?.let { return it }
            }
        }
        for (r in rows) DATE_SHORT.find(r)?.let { m -> date(2000 + m.groupValues[1].toInt(), m.groupValues[2], m.groupValues[3])?.let { return it } }
        return null
    }

    private val ITEM_PRICE = Regex("""^(.*?\S)\s+(\*)?\s*¥?\s*(-?\d{1,3}(?:,\d{3})+|-?\d{1,7})\s*円?\s*(?:[:：;]\s*(?=[軽経外内込非]))?(軽|経|※|\*|\(軽\)|外|内|込|非)?\s*$""")
    private val ITEM_SKIP = Regex("""小\s*計|合\s*計|税|対象|お預|預り|釣|点数|支払|クレジット|nanaco|Suica|PASMO|ポイント|残高|現計|現金|領\s*収|登録番号|TEL|電話\s*[:：]?\s*0|レジ|担当|No[\s.:：\-]|#|卓|テーブル|客数|名様|無料""", RegexOption.IGNORE_CASE)
    private val DISCOUNT = Regex("""値引|割引|クーポン""")
    /** Lines that are not goods: web / phone / address, notices written as sentences, company and accounting words. */
    private val NOT_GOODS = Regex("""https?:|www\.|\.(?:co\.jp|com|jp)\b|0\d{1,4}-\d{1,4}-\d{3,4}|\(0\d{1,4}\)\s*\d|〇〇|[都道府県市区郡町村]\S{0,6}\d+[-\s‐]\d+|丁目|番地|ください|ません|[まで]す[。.]|[まで]す$|お問い?合|株式会社|有限会社|法人|免許|レシート(?!ホルダー|入れ|ケース)|ご了承|お客様|ご利用|ご来店|記載|保管|剰余金|引当金|負\s*債|資本金|[?？]$""")

    /** Goods lines: between the header (date / 領収書) and the first subtotal or total row. */
    /** Rows between the header (date / 領収書, whichever comes later) and the first subtotal or total row. */
    private fun goodsRange(rows: List<String>): IntRange {
        val start = maxOf(
            rows.indexOfFirst { DATE_YMD.containsMatchIn(it) || DATE_REIWA.containsMatchIn(it) || DATE_SHORT.containsMatchIn(it) },
            rows.indexOfFirst { it.contains("領") },
        ).let { if (it < 0) 0 else it + 1 }
        val end = rows.indexOfFirst { Regex("""小\s*計|合\s*計|お買上げ?計|品計|^合\s|対象""").containsMatchIn(it) }.let { if (it < 0) rows.size else it }
        return start until end
    }

    /** Line clean-up shared by both item readers: digit groups, list numbers, JAN / item / department codes, dakuten. */
    private fun cleanRow(row: String): String = voiceMarks(row.trim().replace(Regex("""(\d)\s*[,.]\s*(\d{3})(?!\d)"""), "$1,$2")
        .replace(Regex("""^\d{1,2}\.\s*"""), "")                 // "1. 生ビール"
        .replace(Regex("""^\d{2,4}\s+\d{8,14}\s+"""), "")         // "01 4525069295212 通信サービス"
        .replace(Regex("""^[\s★☆◆◇◎○●■□・]*\d{3}-[\d\-]{5,}\s+"""), "") // "★ 601-000002-000 アレルギー…"
        .replace(Regex("""^\d{8,14}\s+"""), "")                    // JAN
        .replace(Regex("""^(?:#\s*\d{3}\s*[_.・-]?|\d{3}\s*[_.・-])\s*(?=\S)"""), "") // department code "514_チョコパイ", "#514チョコ"
        .replace(Regex("""^\d{2,5}\s+(?=\D)"""), ""))               // item code "083 寿司"

    /** OCR reads a dakuten as " or * ("ヘ"プシ", "チース*豆"): join it to the kana before it. A * at the end stays (reduced-rate mark). */
    private fun voiceMarks(s: String): String = Regex("""([\u3041-\u3096\u30A1-\u30FA])["”*＊](?=[^\s\d¥*＊])""").replace(s) { m ->
        val c = m.groupValues[1]
        val v = java.text.Normalizer.normalize(c + "\u3099", java.text.Normalizer.Form.NFC)
        // Already voiced ("バ""): the mark was a handakuten (パ).
        val base = java.text.Normalizer.normalize(c, java.text.Normalizer.Form.NFD)
        val p = if (base.length == 2 && base[1] == '\u3099') java.text.Normalizer.normalize(base[0] + "\u309A", java.text.Normalizer.Form.NFC) else ""
        when {
            v.length == 1 -> v
            p.length == 1 -> p
            else -> m.value
        }
    }

    /** Pack sizes inside goods names ("700ML", "500g"): digits that are not a price. */
    private val SIZE = Regex("""\d+(?:\.\d+)?\s*(?:ml|mL|ML|l|L|g|G|kg|KG|cm|mm|枚|個|本|袋|入|P)""")

    /** "(¥116 X 2個) 642": unit price × count (information about the row above), then what follows on the row. */
    private val QTY_INFO = Regex("""^\(\s*[¥\\]?\s*([\d,]+)\s*[xX×✕]\s*(\d+)\s*[個コ点]?\s*\)\s*(.*)$""")

    /** Quantity from a quantity text ("@570x 2", "2コ✕単68"): the smaller factor when the two multiply to [price]. */
    private fun quantityOf(text: String, price: Int): Int? {
        val n = Regex("""\d[\d,]*""").findAll(text).mapNotNull { it.value.replace(",", "").toIntOrNull() }.toList()
        return if (n.size == 2 && n[0] * n[1] == kotlin.math.abs(price) && minOf(n[0], n[1]) in 2..99) minOf(n[0], n[1]) else null
    }

    private fun cleanName(raw: String): String = raw.replace(Regex("""[\s※★☆*＊]+$"""), "").replace(Regex("""^[\s*＊※★☆◆◇◎○●■□・]+"""), "")
        .replace(Regex("""^[O0©®]\s*(?=[\u3040-\u30FF\u4E00-\u9FFF])"""), "") // ◎ misread as O / ©
        .replace(Regex("""\s*[※](?!\d)|\s*\(軽\)|\s+軽$"""), "")
        .replace(Regex("""\s*[x×X✕]\s*\d+$"""), "")
        .replace(Regex("""\s*\d+\s*(個|点|本|枚|杯|コ)\s*$"""), "")
        .trim().trimEnd('¥', '*', '、', '■').trim()

    /**
     * Slanted photos pair prices with the wrong rows ("(¥150 X 4個) 642" where 642 belongs to the next name). Reads the
     * goods area as two lists, names in order and prices in order, and pairs them. Null unless both lists are the same size.
     */
    private fun zipItems(rows: List<String>): List<ParsedItem>? {
        val range = goodsRange(rows)
        if (range.isEmpty()) return null
        val names = mutableListOf<String>()
        val prices = mutableListOf<Pair<Int, Boolean>>() // amount, reduced-rate mark
        val infos = mutableListOf<Pair<Int, Int>>()       // line amount, count
        val price = Regex("""^(.*?)\s*([*＊])?\s*¥?\s*(\d{1,3}(?:,\d{3})+|\d{1,6})\s*(軽|※|外|内|込|非)?\s*$""")
        for (i in range) {
            var raw = cleanRow(rows[i])
            if (Regex("""^P?\d{8,14}$""").matches(raw.replace(" ", ""))) continue
            if (ITEM_SKIP.containsMatchIn(raw) || NOT_GOODS.containsMatchIn(raw) || Regex("""品\s*名|数\s*量|単\s*価|金\s*額|^コード""").containsMatchIn(raw)) continue
            QTY_INFO.find(raw)?.let { q ->
                val n = q.groupValues[2].toIntOrNull() ?: 1
                infos += ((q.groupValues[1].replace(",", "").toIntOrNull() ?: 0) * n) to n
                raw = q.groupValues[3].trim()
            }
            if (raw.isEmpty()) continue
            val m = price.find(raw)
            val name = cleanName(m?.groupValues?.get(1) ?: raw)
            if (m != null) prices += (m.groupValues[3].replace(",", "").toIntOrNull() ?: 0) to (m.groupValues[2].isNotEmpty() || m.groupValues[4] in setOf("軽", "※"))
            if (name.count { it.isLetter() } >= 2 && !name.replace(SIZE, "").contains(Regex("""\d{3,}"""))) names += name
            else if (m == null) return null // a row that is neither name nor price: not this layout
        }
        if (names.size < 3 || names.size != prices.size) return null
        val used = BooleanArray(names.size)
        val qty = IntArray(names.size) { 1 }
        for ((amount, n) in infos) {
            val k = prices.indices.firstOrNull { !used[it] && prices[it].first == amount && n in 2..99 } ?: continue
            used[k] = true; qty[k] = n
        }
        return names.indices.map { ParsedItem(names[it].take(60), prices[it].first, if (prices[it].second) 8 else null, qty[it]) }
    }

    private fun findItems(rows: List<String>): List<ParsedItem> {
        val range = goodsRange(rows)
        val start = range.first; val end = range.last + 1
        if (start >= end) return emptyList()
        // "品名 数量 単価" receipts print the unit price: the line amount is quantity × unit price.
        val unitPrice = rows.subList(0, end).any { it.contains("単価") } && rows.subList(0, end).none { it.contains("金額") }
        val out = mutableListOf<ParsedItem>()
        var pending: String? = null
        var want: Pair<Int, Int>? = null // (line amount, count) from a "(¥a X n個)" row not yet matched
        for (row in rows.subList(start, end)) {
            var raw = cleanRow(row)
            QTY_INFO.find(raw)?.let { q ->
                val unit = q.groupValues[1].replace(",", "").toIntOrNull() ?: 0
                val n = q.groupValues[2].toIntOrNull() ?: 1
                val last = out.lastOrNull()
                if (last != null && last.priceYen == unit * n && n in 2..99) out[out.size - 1] = last.copy(quantity = n)
                else want = unit * n to n
                raw = q.groupValues[3].trim()
            }
            if (raw.isEmpty()) continue
            if (Regex("""^P?\d{8,14}$""").matches(raw.replace(" ", ""))) continue // JAN line under an item
            if (ITEM_SKIP.containsMatchIn(raw) || Regex("""品\s*名|数\s*量|単\s*価|金\s*額|^コード|^お買上$""").containsMatchIn(raw)) { pending = null; continue }
            if (NOT_GOODS.containsMatchIn(raw)) { pending = null; continue }
            // Rate printed before the name: "外8 コーラ ¥178外", "外10 ケーキ ¥299外".
            var rate: Int? = null
            Regex("""^[外内]\s*(8|10)\s+""").find(raw)?.let { rate = it.groupValues[1].toInt(); raw = raw.substring(it.range.last + 1) }
            // Quantity lines that complete the name on the row above.
            val qty = Regex(
                """^(?:[@eａa®©]?\s*[\d,]+\s*[x×X✕]\s*\d+\s*[コ個点]?|[@eａa®©]\s*[\d,]+\s+\d+|\d+\s*[コ個点]\s*(?:[x×X✕]\s*[単@]?|[単@])\s*[\d,]+|\d+\s*点|\d{1,3}\s+[\d,]+(?=\s+[\d,]+\s*\S?$)|[\d,]+(?=\s+[\d,]+\s*\S?$))\s*"""
            ).find(raw)
            if (qty != null && Regex("""^\(.*\)$""").matches(raw)) continue // "( 2個 × 89)": info only
            val joined = when {
                qty != null && pending != null -> pending + " " + raw.substring(qty.range.last + 1)
                qty != null -> raw.substring(qty.range.last + 1)
                // Wrapped name: "カシスウーロ" + "ン 1 600外"
                pending != null && Regex("""^[ーンッャュョァィゥェォ]""").containsMatchIn(raw) -> pending + raw
                // Price alone on the next row: "丸大豆せん枝豆" + "*905"
                pending != null && Regex("""^[*＊]?\s*¥?\s*[\d,]+\s*\S?$""").matches(raw) -> "$pending $raw"
                else -> raw
            }
            val m = ITEM_PRICE.find(joined.replace(Regex("""(\d)\s*[,.]\s*(\d{3})(?!\d)"""), "$1,$2"))
            if (m == null) {
                // No price yet: the name may continue, or its price is on the next row.
                val name = raw.trim()
                if (name.count { it.isLetter() } >= 2 && !name.contains(Regex("""\d{3,}"""))) {
                    pending = if (pending != null && (pending + name).length <= 40 && !name.contains(":")) "$pending $name" else name
                }
                continue
            }
            pending = null
            var name = m.groupValues[1]
            var count = 1
            if (unitPrice) Regex("""\s+(\d{1,3})$""").find(name)?.let { count = it.groupValues[1].toInt(); name = name.substring(0, it.range.first) }
            val reduced = m.groupValues[2] == "*" || m.groupValues[4] in setOf("軽", "経", "※", "*", "(軽)") ||
                Regex("""^[*＊※](?!\d)|[※](?!\d)|\(軽\)|\s軽$""").containsMatchIn(name)
            name = cleanName(name)
            if (name.count { it.isLetter() } < 2) continue
            var price = (m.groupValues[3].replace(",", "").toIntOrNull() ?: continue) * count
            if (DISCOUNT.containsMatchIn(name) && price > 0) price = -price
            val itemRate = rate ?: when {
                reduced -> 8
                m.groupValues[4] == "非" -> 0
                else -> null
            }
            val w = want
            val quantity = when {
                count > 1 -> count
                qty != null -> quantityOf(qty.value, price)
                else -> null
            } ?: if (w != null && w.first == price) w.second else 1
            want = null
            out += ParsedItem(name.take(60), price, itemRate, quantity)
        }
        return out
    }


    /** No 合計 found: an IC/card payment row (cash お預り is excluded), or a lone yen amount right after the subtotal. */
    private fun totalFallback(rows: List<String>): Int? {
        // Tax-exclusive receipt without a 合計 line: 外税品計 / 小計(税抜) + the 外税 tax rows.
        val exclusiveBase = rows.firstOrNull { Regex("""外税品計|小\s*計\s*\(?税抜""").containsMatchIn(it) }?.let { amounts(it).lastOrNull() }
        if (exclusiveBase != null) {
            val taxes = rows.filter { Regex("""消費税|外税|税額""").containsMatchIn(it) && !Regex("""品計|対象|小\s*計|内""").containsMatchIn(it) }
                .mapNotNull { amounts(it).lastOrNull() }.filter { it < exclusiveBase * 0.11 + 1 }
            if (taxes.isNotEmpty()) return exclusiveBase + taxes.sum()
        }
        // Hand-style 領収証: "¥2,463-" on its own line.
        rows.firstNotNullOfOrNull { Regex("""¥\s*(\d{1,3}(,\d{3})+|\d{3,})\s*[-―ー](?!\d)""").find(it) }
            ?.let { it.groupValues[1].replace(",", "").toIntOrNull() }?.let { return it }
        // 領収書 "金額 ¥3,300" / "金額: 22,200円 (税込)"
        rows.firstNotNullOfOrNull { Regex("""^金\s*額\s*[:：]?\s*¥?\s*(\d{1,3}(,\d{3})+|\d+)""").find(it.trim()) }
            ?.let { it.groupValues[1].replace(",", "").toIntOrNull() }?.let { return it }
        rows.firstOrNull { Regex("""(PASMO|Suica|ICOCA|nanaco|WAON|楽天Edy|iD|QUICPay|クレジット|カード|PayPay|電子マネー).{0,4}支払|^支\s*払\s""", RegexOption.IGNORE_CASE).containsMatchIn(it) }
            ?.let { amounts(it).lastOrNull() }?.let { return it }
        // Tax-inclusive receipt (内税) without a 合計 line: the subtotal is the total.
        if (rows.any { Regex("""内\s*税|内消費税""").containsMatchIn(it) } && rows.none { Regex("""外\s*税""").containsMatchIn(it) }) {
            rows.firstOrNull { Regex("""^小\s*計\s*額?\s*¥?\s*\d""").containsMatchIn(it) }?.let { amounts(it).lastOrNull() }?.let { return it }
        }
        // Only 小計 and a tax line: the tax says whether it is included (8/108, 10/110) or added on top (8%, 10%).
        val subAmt = rows.firstOrNull { Regex("""^小\s*計""").containsMatchIn(it.trim()) }?.let { amounts(it).lastOrNull() }
        if (subAmt != null && subAmt >= 10) {
            val taxes = rows.filter { Regex("""消費税|税等|税額|内\s*税|外\s*税""").containsMatchIn(it) && !Regex("""対象|小\s*計""").containsMatchIn(it) }
                .mapNotNull { amounts(it).lastOrNull() }
            for (t in taxes) for (r in listOf(8, 10)) {
                if (kotlin.math.abs(t - subAmt * r / (100.0 + r)) <= 1.0) return subAmt
                if (kotlin.math.abs(t - subAmt * r / 100.0) <= 1.0) return subAmt + t
            }
        }
        val sub = rows.indexOfLast { Regex("""小\s*計""").containsMatchIn(it) }
        if (sub >= 0) rows.getOrNull(sub + 1)?.takeIf { r -> r.count { it.isLetter() } == 0 }?.let { amounts(it).lastOrNull() }?.let { return it }
        return null
    }

    /** Number after a receipt-number label, or on the row just above/below a bare label. */
    private fun findReceiptNo(rows: List<String>): String? {
        // Priority: レシートNo, then 取引番号, then 伝票番号; a bare "No" (店No, 卓No, レジNo) is not a receipt number.
        for (label in listOf("レシート", "取引", "伝.")) {
            val re = Regex(label + """\s*(?:No|NO|番号|#)\.?\s*[:：\-]?\s*([0-9][0-9\-]{2,})""")
            rows.firstNotNullOfOrNull { re.find(it)?.groupValues?.get(1) }?.let { return it }
        }
        val i = rows.indexOfFirst { RECEIPT_NO_LABEL.containsMatchIn(it) }
        if (i < 0) {
            // Last resort: a bare "No.000123", but not 店No / 卓No / レジNo / お客様No.
            return rows.firstNotNullOfOrNull { Regex("""(?<![店卓ジ様客A-Za-z])No\.?\s*[:：]?\s*(\d{3,})""").find(it)?.groupValues?.get(1) }
        }
        return listOfNotNull(rows.getOrNull(i + 1), rows.getOrNull(i - 1)).firstNotNullOfOrNull { LONG_NO.find(it)?.groupValues?.get(1) }
    }

    private val DATE_MD = Regex("""(?<!\d)(\d{1,2})\s*月\s*(\d{1,2})\s*日""")

    /** "11月11日 (木)" with no year: this year, or last year if that day hasn't come yet. */
    private fun findMonthDay(allRows: List<String>, today: LocalDate): LocalDate? {
        val rows = allRows.filterNot { Regex("""期限|有効|まで|期間|応募""").containsMatchIn(it) }
        val m = rows.firstNotNullOfOrNull { DATE_MD.find(it) } ?: return null
        val d = date(today.year, m.groupValues[1], m.groupValues[2]) ?: return null
        return if (d.isAfter(today)) d.minusYears(1) else d
    }

    private fun date(y: Int, m: String, d: String) = runCatching { LocalDate.of(y, m.toInt(), d.toInt()) }.getOrNull()

    /**
     * Tax at one rate. Receipts print e.g. "(内消費税等 8% ¥80)", "8%対象 ¥1,080 (内税 ¥80)" or
     * "10%対象 ¥1,100" with "消費税 ¥100" on the next row.
     */
    /**
     * Tax at one rate. Prefers the receipt-wide "(内消費税等 10% ¥74)"; otherwise adds up that rate's tax rows
     * (外8% ¥361 + 内8% ¥90 on mixed supermarket receipts), including a tax printed on the row after its 対象 row.
     */
    private fun taxFor(rows: List<String>, eight: Boolean): Int? {
        val rate = if (eight) Regex("""(?<!\d)8\s*%|軽減""") else Regex("""10\s*%""")
        val taxWord = Regex("""消費税|費税|内税|税額|税等|\(\s*消""")
        rows.firstOrNull { rate.containsMatchIn(it) && Regex("""内\s*消費税""").containsMatchIn(it) && !TARGET.containsMatchIn(it) }
            ?.let { amounts(it).lastOrNull() }?.let { return it }
        val found = mutableListOf<Int>()
        val used = mutableSetOf<Int>()
        val seenRows = mutableSetOf<String>() // the same tax line printed twice (copies) counts once
        rows.forEachIndexed { i, r ->
            if (i in used || !rate.containsMatchIn(r) || Regex("""小\s*計|税抜""").containsMatchIn(r)) return@forEachIndexed
            if (!seenRows.add(r.replace(Regex("""\s"""), ""))) return@forEachIndexed
            val a = amounts(r)
            val target = TARGET.containsMatchIn(r)
            when {
                target && a.size >= 2 -> found += a.min()
                target && a.size == 1 -> rows.getOrNull(i + 1)?.let { n ->
                    val na = amounts(n)
                    // Next row's tax belongs to this rate unless it is the receipt-wide "(内消費税等 ¥20)" with no rate.
                    val wide = !rate.containsMatchIn(n) && Regex("""内.{0,2}消費税""").containsMatchIn(n)
                    if (!wide && !TARGET.containsMatchIn(n) && (taxWord.containsMatchIn(n) || rate.containsMatchIn(n)) && na.size == 1) {
                        found += na[0]; used += i + 1
                    }
                }
                // "外8% ¥361", "(内10% ¥90)", "消費税等( 8%) ¥21"
                !target && a.isNotEmpty() && (taxWord.containsMatchIn(r) || Regex("""^\(?\s*[外内]\s*(8|10)\s*%""").containsMatchIn(r)) -> found += a.last()
            }
        }
        // The same tax printed on two differently-read rows ("消費税 ¥361" twice) counts once (bench n0973).
        return found.distinct().takeIf { it.isNotEmpty() }?.sum()
    }

}
