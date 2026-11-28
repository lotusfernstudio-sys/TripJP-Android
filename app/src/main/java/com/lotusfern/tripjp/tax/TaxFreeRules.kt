package com.lotusfern.tripjp.tax

import com.lotusfern.tripjp.data.ReceiptCategory
import com.lotusfern.tripjp.data.ReceiptEntity
import com.lotusfern.tripjp.data.ReceiptItemEntity
import java.text.Normalizer
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Every tax-free threshold, date, airport and keyword lives here (design doc §5). Change only this file when the rules
 * change, then bump [RULES_VERSION]. Checked against the Japan Tourism Agency FAQ (Purchasing / Departure / Refunds).
 *
 * Results are estimates only: the app never says a receipt "will" be refunded.
 */
object TaxFreeRules {
    const val RULES_VERSION = 1
    const val CHECKED_ON = "2026-11-23"
    const val FAQ_URL = "https://www.mlit.go.jp/kankocho/tax-free/page01_000001_00053.html"

    /** New refund-type system starts on this day; older purchases follow the old system and are not estimated. */
    val NEW_SYSTEM_START: LocalDate = LocalDate.of(2026, 11, 1)
    const val MIN_PRE_TAX_PER_STORE_DAY = 5_000
    /** Customs check must happen within this many days of purchase. */
    const val MAX_DAYS_FROM_PURCHASE = 90L
    const val HIGH_VALUE_ITEM = 1_000_000

    /** Airports where Visit Japan Web can be used before security (design doc §2.8). */
    val VJW_AIRPORTS = listOf("NRT", "HND", "KIX", "NGO", "FUK", "CTS", "OKA")
    const val PORT_OTHER = "OTHER"


    /** Cosmetics / medicine words that suggest a consumable (suggestion only, never stored). */
    private val CONSUMABLE_WORDS = listOf(
        "化粧", "コスメ", "クリーム", "ローション", "美容液", "マスク", "シャンプー", "医薬", "薬", "サプリ", "目薬", "菓子", "茶", "酒"
    )

    fun suggestsConsumable(item: ReceiptItemEntity): Boolean =
        item.taxRate == 8 || CONSUMABLE_WORDS.any { it in item.name }

    fun storeKey(name: String?): String? =
        name?.let { Normalizer.normalize(it, Normalizer.Form.NFKC).lowercase().filter { c -> c.isLetterOrDigit() } }?.ifEmpty { null }
}

enum class TaxStatus { LIKELY, CHECK, UNLIKELY, INELIGIBLE }

enum class TaxReason {
    SERVICE, NO_TAX, EXPIRED, OLD_SYSTEM, BELOW_THRESHOLD, PASSPORT_NO, TAX_ESTIMATED, CHECK_AMOUNT, NO_MARK,
    HIGH_VALUE, MARK_FOUND, PASSPORT_YES, THRESHOLD_MET
}

data class TaxJudgement(
    /** Status from the rules alone. */
    val auto: TaxStatus,
    /** After the user's override (R3 expiry cannot be overridden). */
    val effective: TaxStatus,
    val reasons: List<TaxReason>,
    val overridden: Boolean,
    val oldSystem: Boolean,
    /** Pre-tax total of this store on this day (R5), across the trip's receipts. */
    val storeDayPreTax: Int,
    /** Consumption tax on this receipt (printed, or inferred as 10% inclusive). */
    val taxYen: Int,
    /** Tax that could come back: 0 unless effective is LIKELY/CHECK and not old system; used-up items removed. */
    val estimateYen: Int,
    /** Used-up items or missing goods: must go to the customs counter, not the kiosk. */
    val needsCustomsCounter: Boolean,
    val usedUp: Boolean,
)

object TaxFreeJudge {

    fun taxOf(r: ReceiptEntity): Pair<Int, Boolean> =
        if (r.tax8Yen == null && r.tax10Yen == null) Pair(Math.round(r.totalYen * 10.0 / 110.0).toInt(), true)
        else Pair((r.tax8Yen ?: 0) + (r.tax10Yen ?: 0), false)

    fun preTax(r: ReceiptEntity) = r.totalYen - taxOf(r).first

    /**
     * @param tripReceipts every receipt of the trip (including [r]) for the same-store-same-day total.
     */
    fun judge(
        r: ReceiptEntity,
        items: List<ReceiptItemEntity>,
        tripReceipts: List<ReceiptEntity>,
        today: LocalDate,
    ): TaxJudgement {
        val reasons = mutableListOf<TaxReason>()
        val purchase = LocalDate.ofEpochDay(r.purchaseEpochDay)
        val category = runCatching { ReceiptCategory.valueOf(r.category) }.getOrDefault(ReceiptCategory.OTHER)
        val (tax, estimated) = taxOf(r)
        val key = r.storeKey ?: TaxFreeRules.storeKey(r.storeName)
        val storeDay = if (key == null) preTax(r) else tripReceipts
            .filter { it.purchaseEpochDay == r.purchaseEpochDay && (it.storeKey ?: TaxFreeRules.storeKey(it.storeName)) == key }
            .let { same -> if (same.none { it.id == r.id }) same + r else same }
            .sumOf { preTax(it) }
        val oldSystem = purchase.isBefore(TaxFreeRules.NEW_SYSTEM_START)
        val expired = ChronoUnit.DAYS.between(purchase, today) > TaxFreeRules.MAX_DAYS_FROM_PURCHASE
        val usedUp = items.any { it.usedUp }

        if (items.any { it.priceYen >= TaxFreeRules.HIGH_VALUE_ITEM }) reasons += TaxReason.HIGH_VALUE
        if (oldSystem) reasons += TaxReason.OLD_SYSTEM

        val auto: TaxStatus = when {
            expired -> { reasons += TaxReason.EXPIRED; TaxStatus.INELIGIBLE }
            category in SERVICE -> { reasons += TaxReason.SERVICE; TaxStatus.INELIGIBLE }
            !estimated && tax == 0 -> { reasons += TaxReason.NO_TAX; TaxStatus.INELIGIBLE }
            storeDay < TaxFreeRules.MIN_PRE_TAX_PER_STORE_DAY -> { reasons += TaxReason.BELOW_THRESHOLD; TaxStatus.UNLIKELY }
            r.passportShown == "NO" -> { reasons += TaxReason.PASSPORT_NO; TaxStatus.UNLIKELY }
            else -> {
                reasons += TaxReason.THRESHOLD_MET
                var strong = 0
                if (r.taxFreeMarker) { strong++; reasons += TaxReason.MARK_FOUND } else reasons += TaxReason.NO_MARK
                if (r.passportShown == "YES") { strong++; reasons += TaxReason.PASSPORT_YES }
                var s = if (strong >= 1) TaxStatus.LIKELY else TaxStatus.CHECK
                if (estimated) { reasons += TaxReason.TAX_ESTIMATED; s = TaxStatus.CHECK }
                if (items.isNotEmpty() && items.sumOf { it.priceYen } != r.totalYen) { reasons += TaxReason.CHECK_AMOUNT; s = TaxStatus.CHECK }
                s
            }
        }

        val override = r.eligibilityOverride
        val effective = when {
            expired || override == null -> auto
            override == "ELIGIBLE" -> TaxStatus.LIKELY
            else -> TaxStatus.INELIGIBLE
        }
        val counted = !oldSystem && (effective == TaxStatus.LIKELY || effective == TaxStatus.CHECK)
        val usedTax = items.filter { it.usedUp }.sumOf { itemTax(it) }
        return TaxJudgement(
            auto = auto,
            effective = effective,
            reasons = reasons,
            overridden = override != null && !expired,
            oldSystem = oldSystem,
            storeDayPreTax = storeDay,
            taxYen = tax,
            estimateYen = if (counted) maxOf(0, tax - usedTax) else 0,
            needsCustomsCounter = usedUp || r.missingGoods,
            usedUp = usedUp,
        )
    }

    private fun itemTax(i: ReceiptItemEntity): Int {
        val rate = i.taxRate ?: 10
        return Math.round(i.priceYen * rate.toDouble() / (100 + rate)).toInt()
    }

    private val SERVICE = setOf(ReceiptCategory.TRANSPORT, ReceiptCategory.FOOD, ReceiptCategory.LODGING, ReceiptCategory.TICKETS)
}
