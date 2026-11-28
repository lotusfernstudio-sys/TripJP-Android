package com.lotusfern.tripjp.trip

import com.lotusfern.tripjp.data.ExpenseEntity
import com.lotusfern.tripjp.data.IcFare
import com.lotusfern.tripjp.data.PaymentMethod
import com.lotusfern.tripjp.data.ReceiptCategory
import com.lotusfern.tripjp.data.ReceiptEntity
import com.lotusfern.tripjp.data.ReceiptItemEntity
import com.lotusfern.tripjp.data.TripEntity
import com.lotusfern.tripjp.data.rangeEnd
import java.time.LocalDate

/**
 * Trip spending (Kwong 2026-11-26: not only tax refunds, also spending management). Pure, JVM-tested.
 *
 * Receipts with goods lines are split by goods: each line's dictionary category ([classify], e.g. ALCOHOL, MEDICINE)
 * puts it in a group and a sub-group; the receipt total is shared out in proportion to the line amounts, so discounts
 * and goods the OCR missed don't change the total. Receipts without goods count whole under their own category.
 * Hand-entered expenses and IC-card fares (when the trip says so) are added.
 */
enum class SpendSub { GROCERIES, DINING, SWEETS, DRINKS, ALCOHOL, MEDICINE, BEAUTY, HOUSEHOLD, ELECTRONICS, FASHION, SOUVENIR, HOBBY, TOBACCO, IC_FARES, OTHER }

/** One goods line with its share of the receipt total. */
data class SpendLine(
    val name: String, val receiptId: Long, val store: String?, val epochDay: Long, val amountYen: Int,
    val category: ReceiptCategory, val sub: SpendSub, val quantity: Int, val known: Boolean,
)

/** One row of the day list: a receipt, a hand-entered expense or an IC fare. */
data class SpendEntry(
    val kind: Kind, val id: Long, val epochDay: Long, val minute: Int?, val title: String?, val amountYen: Int,
    val category: ReceiptCategory, val payment: PaymentMethod?, val bus: Boolean = false,
) { enum class Kind { RECEIPT, EXPENSE, IC } }

data class SpendSummary(
    /** Spent, after refunds when the trip takes them off. */
    val totalYen: Int,
    val refundedYen: Int,
    val byCategory: Map<ReceiptCategory, Int>,
    val bySub: Map<ReceiptCategory, Map<SpendSub, Int>>,
    val byDay: Map<Long, Int>,
    val byPayment: Map<PaymentMethod?, Int>,
    val lines: List<SpendLine>,
    val entries: List<SpendEntry>,
    val firstDay: Long,
    val lastDay: Long,
) {
    val days get() = (lastDay - firstDay + 1).toInt().coerceAtLeast(1)
    fun spentOn(day: Long) = byDay[day] ?: 0
    /** Spending per day so far (days up to [today] inside the trip). */
    fun dailyAverage(today: Long): Int {
        val n = (minOf(today, lastDay) - firstDay + 1).toInt().coerceAtLeast(1)
        return totalYen / n
    }
    /** Days still to spend, counting today. */
    fun daysLeft(today: Long) = (lastDay - maxOf(today, firstDay) + 1).toInt().coerceAtLeast(0)
}

object Spending {
    /** Dictionary category (tools/receipt-dict build.py) → group and sub-group. Null for unknown words. */
    fun group(dictCategory: String?, taxRate: Int?): Pair<ReceiptCategory, SpendSub>? = when (dictCategory) {
        "FOOD" -> ReceiptCategory.FOOD to (if (taxRate == 10) SpendSub.DINING else SpendSub.GROCERIES)
        "DINING" -> ReceiptCategory.FOOD to SpendSub.DINING
        "SWEETS" -> ReceiptCategory.FOOD to SpendSub.SWEETS
        "DRINK" -> ReceiptCategory.FOOD to SpendSub.DRINKS
        "ALCOHOL" -> ReceiptCategory.FOOD to SpendSub.ALCOHOL
        "MEDICINE" -> ReceiptCategory.SHOPPING to SpendSub.MEDICINE
        "BEAUTY" -> ReceiptCategory.SHOPPING to SpendSub.BEAUTY
        "HOUSEHOLD" -> ReceiptCategory.SHOPPING to SpendSub.HOUSEHOLD
        "ELECTRONICS" -> ReceiptCategory.SHOPPING to SpendSub.ELECTRONICS
        "FASHION" -> ReceiptCategory.SHOPPING to SpendSub.FASHION
        "SOUVENIR" -> ReceiptCategory.SHOPPING to SpendSub.SOUVENIR
        "HOBBY" -> ReceiptCategory.SHOPPING to SpendSub.HOBBY
        "TOBACCO" -> ReceiptCategory.SHOPPING to SpendSub.TOBACCO
        "LODGING" -> ReceiptCategory.LODGING to SpendSub.OTHER
        "TRANSPORT" -> ReceiptCategory.TRANSPORT to SpendSub.OTHER
        "ACTIVITY" -> ReceiptCategory.TICKETS to SpendSub.OTHER
        else -> null
    }

    /** Sub-group for spending the goods don't tell (no goods lines, or a word the dictionary doesn't know). */
    private fun fallbackSub(c: ReceiptCategory, taxRate: Int?, tax8: Int?, tax10: Int?): SpendSub = when {
        c != ReceiptCategory.FOOD -> SpendSub.OTHER
        taxRate == 8 -> SpendSub.GROCERIES
        taxRate == 10 -> SpendSub.DINING
        taxRate == null && tax8 != null && tax10 == null -> SpendSub.GROCERIES
        taxRate == null && tax10 != null && tax8 == null -> SpendSub.DINING
        else -> SpendSub.OTHER
    }

    fun payment(name: String?): PaymentMethod? = name?.let { runCatching { PaymentMethod.valueOf(it) }.getOrNull() }
    fun category(name: String): ReceiptCategory = runCatching { ReceiptCategory.valueOf(name) }.getOrDefault(ReceiptCategory.OTHER)

    fun summarize(
        trip: TripEntity,
        receipts: List<ReceiptEntity>,
        items: List<ReceiptItemEntity>,
        expenses: List<ExpenseEntity>,
        fares: List<IcFare>,
        today: LocalDate,
        classify: (String) -> String?,
    ): SpendSummary {
        val byCat = HashMap<ReceiptCategory, Int>()
        val bySub = HashMap<ReceiptCategory, HashMap<SpendSub, Int>>()
        val byDay = HashMap<Long, Int>()
        val byPay = HashMap<PaymentMethod?, Int>()
        val lines = mutableListOf<SpendLine>()
        val entries = mutableListOf<SpendEntry>()
        fun add(c: ReceiptCategory, sub: SpendSub, yen: Int) {
            byCat[c] = (byCat[c] ?: 0) + yen
            val m = bySub.getOrPut(c) { HashMap() }
            m[sub] = (m[sub] ?: 0) + yen
        }
        fun day(d: Long, yen: Int) { byDay[d] = (byDay[d] ?: 0) + yen }
        fun pay(p: PaymentMethod?, yen: Int) { byPay[p] = (byPay[p] ?: 0) + yen }

        val itemsOf = items.groupBy { it.receiptId }
        for (r in receipts) {
            val c = category(r.category)
            val goods = itemsOf[r.id].orEmpty().filter { it.name.isNotBlank() }.sortedBy { it.position }
            val sum = goods.sumOf { it.priceYen }
            if (goods.isNotEmpty() && sum > 0) {
                // Share the receipt total out in proportion; the last line takes the rounding.
                var left = r.totalYen
                goods.forEachIndexed { i, it ->
                    val share = if (i == goods.lastIndex) left else Math.round(it.priceYen.toDouble() * r.totalYen / sum).toInt()
                    left -= share
                    val g = group(classify(it.name), it.taxRate)
                    val gc = g?.first ?: c
                    val sub = g?.second ?: fallbackSub(c, it.taxRate, r.tax8Yen, r.tax10Yen)
                    add(gc, sub, share)
                    lines += SpendLine(it.name, r.id, r.storeName, r.purchaseEpochDay, share, gc, sub, it.quantity, g != null)
                }
            } else {
                add(c, fallbackSub(c, null, r.tax8Yen, r.tax10Yen), r.totalYen)
            }
            day(r.purchaseEpochDay, r.totalYen)
            pay(payment(r.payment), r.totalYen)
            entries += SpendEntry(SpendEntry.Kind.RECEIPT, r.id, r.purchaseEpochDay, r.purchaseMinute, r.storeName, r.totalYen, c, payment(r.payment))
        }
        for (e in expenses) {
            val c = category(e.category)
            add(c, SpendSub.OTHER, e.amountYen)
            day(e.epochDay, e.amountYen)
            pay(payment(e.payment), e.amountYen)
            entries += SpendEntry(SpendEntry.Kind.EXPENSE, e.id, e.epochDay, e.minute, e.note, e.amountYen, c, payment(e.payment))
        }
        if (trip.icAuto) fares.forEachIndexed { i, f ->
            add(ReceiptCategory.TRANSPORT, SpendSub.IC_FARES, f.amountYen)
            day(f.epochDay, f.amountYen)
            pay(PaymentMethod.IC, f.amountYen)
            entries += SpendEntry(SpendEntry.Kind.IC, i.toLong(), f.epochDay, f.minute, null, f.amountYen, ReceiptCategory.TRANSPORT, PaymentMethod.IC, f.bus)
        }
        val refunded = if (trip.refundOffset) receipts.filter { it.refundStatus == "REFUNDED" }.sumOf { it.refundActualYen ?: 0 } else 0
        val gross = byCat.values.sum()
        return SpendSummary(
            totalYen = gross - refunded, refundedYen = refunded,
            byCategory = byCat, bySub = bySub, byDay = byDay, byPayment = byPay,
            lines = lines.sortedByDescending { it.amountYen },
            entries = entries.sortedWith(compareByDescending<SpendEntry> { it.epochDay }.thenByDescending { it.minute ?: -1 }),
            firstDay = trip.startEpochDay, lastDay = trip.rangeEnd(today),
        )
    }
}
