package com.lotusfern.tripjp.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "saved_card")
data class SavedCardEntity(
    @PrimaryKey val idmHex: String,
    val systemCode: Int?,
    val balance: Int?,
    val cardTypeName: String?,
    val lastReadAtEpochMillis: Long,
    val nickname: String? = null
)

/** Gate passes accumulate across reads (the card itself only keeps the last few). */
@Entity(
    tableName = "gate_pass",
    primaryKeys = ["cardIdmHex", "dateEpochDay", "lineCode", "stationCode", "isEntry", "minuteOfDay"]
)
data class GatePassEntity(
    val cardIdmHex: String,
    val dateEpochDay: Long,
    val lineCode: Int,
    val stationCode: Int,
    val isEntry: Boolean,
    val minuteOfDay: Int
)

@Entity(tableName = "station_alias", primaryKeys = ["regionCode", "lineCode", "stationCode"])
data class StationAliasEntity(
    val regionCode: Int,
    val lineCode: Int,
    val stationCode: Int,
    val alias: String
)

@Entity(tableName = "ledger_row")
data class LedgerRowEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cardIdmHex: String,
    val terminalType: Int,
    val processType: Int,
    val dateEpochDay: Long?,
    val entryLineCode: Int,
    val entryStationCode: Int,
    val exitLineCode: Int,
    val exitStationCode: Int,
    val balanceAfter: Int,
    val serialNumber: Int,
    val regionCode: Int,
    val amount: Int?,
    /** Source block from [RawRecordEntity]; null = legacy row saved before v6 (no raw kept). */
    val rawHex: String? = null
)

/** Every 16-byte block ever read, deduped on card + kind + bytes. Source of truth; ledger_row is rebuilt from it. */
@Entity(
    tableName = "raw_record",
    indices = [Index(value = ["cardIdmHex", "kind", "rawHex"], unique = true)]
)
data class RawRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cardIdmHex: String,
    /** [KIND_HISTORY] / [KIND_GATE] / [KIND_ATTR]. */
    val kind: String,
    val rawHex: String,
    val firstSeenAt: Long
) {
    companion object {
        const val KIND_HISTORY = "history"
        const val KIND_GATE = "gate"
        const val KIND_ATTR = "attr"
    }
}

/** A trip: receipts and IC-card spending are grouped by its date range. See docs/plan-trip-expenses.md. */
@Entity(tableName = "trip")
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val startEpochDay: Long,
    /** Planned departure day from Japan. */
    val departEpochDay: Long,
    /** IATA code (NRT, HND, …), "OTHER", or null if not set. */
    val departPort: String? = null,
    /** [STATUS_ACTIVE] / [STATUS_ENDED]. */
    val status: String = STATUS_ACTIVE,
    val endedEpochDay: Long? = null,
    val remindersOn: Boolean = true,
    /** Phase 2 (home currency); unused (the home currency is an app setting, see trip/Rates). */
    val homeCurrency: String? = null,
    val homePerJpy: String? = null,
    val createdAtMillis: Long,
    /** Spending budget for the whole trip in yen; null = none. DB v10. */
    val budgetYen: Int? = null,
    /** Optional budgets per [ReceiptCategory]: "FOOD=30000;SHOPPING=60000". */
    val categoryBudgets: String? = null,
    /** IC-card fares on trip days count as transport spending. */
    @androidx.room.ColumnInfo(defaultValue = "1") val icAuto: Boolean = true,
    /** Refunds received are taken off the spending total. */
    @androidx.room.ColumnInfo(defaultValue = "0") val refundOffset: Boolean = false,
) {
    fun categoryBudget(c: ReceiptCategory): Int? = categoryBudgets?.split(';')?.firstNotNullOfOrNull { p ->
        p.split('=').takeIf { it.size == 2 && it[0] == c.name }?.get(1)?.toIntOrNull()
    }

    fun withCategoryBudget(c: ReceiptCategory, yen: Int?): TripEntity {
        val m = ReceiptCategory.entries.associateWith { categoryBudget(it) }.toMutableMap()
        m[c] = yen?.takeIf { it > 0 }
        val s = m.entries.filter { it.value != null }.joinToString(";") { "${it.key.name}=${it.value}" }
        return copy(categoryBudgets = s.ifEmpty { null })
    }

    val isActive get() = status == STATUS_ACTIVE
    /** Last day counted for the trip: the actual end day once ended, else the planned departure. */
    val lastEpochDay get() = endedEpochDay ?: departEpochDay

    companion object {
        const val STATUS_ACTIVE = "ACTIVE"
        const val STATUS_ENDED = "ENDED"
    }
}

/** One receipt in a trip. Tax-free status is never stored: it is recomputed by TaxFreeRules each time. */
@Entity(
    tableName = "receipt",
    foreignKeys = [ForeignKey(entity = TripEntity::class, parentColumns = ["id"], childColumns = ["tripId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("tripId"), Index("storeKey", "purchaseEpochDay")]
)
data class ReceiptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tripId: Long,
    /** [ReceiptCategory] name. */
    val category: String,
    val storeName: String? = null,
    /** Groups receipts of one store for the ¥5,000 per-store-per-day rule (normalised name for now). */
    val storeKey: String? = null,
    val purchaseEpochDay: Long,
    val purchaseMinute: Int? = null,
    val totalYen: Int,
    val tax8Yen: Int? = null,
    val tax10Yen: Int? = null,
    /** Receipt shows a tax-free mark (user-set until OCR exists). */
    val taxFreeMarker: Boolean = false,
    /** "YES" / "NO" / "UNKNOWN" / null. */
    val passportShown: String? = null,
    /** "ELIGIBLE" / "NOT_ELIGIBLE" / null = automatic. */
    val eligibilityOverride: String? = null,
    val missingGoods: Boolean = false,
    /** [RefundStatus] name. */
    val refundStatus: String = "NONE",
    val refundActualYen: Int? = null,
    /** Relative to filesDir. */
    val photoFile: String? = null,
    val ocrText: String? = null,
    val parserVersion: Int? = null,
    val note: String? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    /** Number printed on the receipt (レシートNo, 取引番号…): used to stop the same receipt being added twice. */
    val receiptNo: String? = null,
    /** [PaymentMethod] name; read from the receipt (PASMO支払, クレジット…) or set by the user. DB v10. */
    val payment: String? = null,
)

@Entity(
    tableName = "receipt_item",
    foreignKeys = [ForeignKey(entity = ReceiptEntity::class, parentColumns = ["id"], childColumns = ["receiptId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("receiptId")]
)
data class ReceiptItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val receiptId: Long,
    val position: Int,
    /** Kept in Japanese as printed; user may edit. */
    val name: String,
    val priceYen: Int,
    /** 8 / 10 / 0 / null. */
    val taxRate: Int? = null,
    /** null = not marked; suggestions are never stored. */
    val consumable: Boolean? = null,
    val usedUp: Boolean = false,
    /** Count bought; [priceYen] is the line amount (all of them). DB v9. */
    @androidx.room.ColumnInfo(defaultValue = "1") val quantity: Int = 1,
)

enum class ReceiptCategory { TRANSPORT, FOOD, SHOPPING, LODGING, TICKETS, OTHER }

/** How a receipt or manual expense was paid. IC = transport IC card or other e-money card. */
enum class PaymentMethod { CASH, CARD, IC, QR, OTHER }

/** Spending entered by hand (no receipt): coin lockers, tips, a market stall. DB v10. */
@Entity(
    tableName = "expense",
    foreignKeys = [ForeignKey(entity = TripEntity::class, parentColumns = ["id"], childColumns = ["tripId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("tripId")]
)
data class ExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tripId: Long,
    val epochDay: Long,
    val minute: Int? = null,
    val amountYen: Int,
    /** [ReceiptCategory] name. */
    val category: String,
    /** [PaymentMethod] name or null. */
    val payment: String? = null,
    val note: String? = null,
    val createdAtMillis: Long,
)
enum class RefundStatus { NONE, VERIFIED, REFUNDED, REJECTED }
