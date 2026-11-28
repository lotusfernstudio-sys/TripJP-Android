package com.lotusfern.tripjp.data

import com.lotusfern.tripjp.felica.HistoryRecord

/** One history block from the current read, newest first. */
data class ReadHistory(val rawHex: String, val record: HistoryRecord)

/**
 * Merges a fresh card read into the stored ledger instead of replacing it: the card only keeps ~20 records, so rows
 * that have scrolled off the card must survive. Pure, so it is unit tested on the JVM.
 *
 * - Rows from the current read win; stored rows with the same rawHex are replaced.
 * - Legacy rows (saved before v6, no rawHex) are dropped when the current read contains the same record.
 * - Amount: within the current read, diff to the next-older block (as before). The oldest block of the read uses a
 *   stored row whose serial is exactly one lower; failing that, the amount already stored for that block.
 *   Stored rows not in this read keep their amount.
 *
 * Result is newest first (date, then serial), with ids reset so Room assigns them in display order.
 */
fun mergeLedger(cardIdmHex: String, stored: List<LedgerRowEntity>, current: List<ReadHistory>): List<LedgerRowEntity> {
    val currentHex = current.map { it.rawHex }.toSet()
    val storedByHex = stored.filter { it.rawHex != null }.associateBy { it.rawHex }
    val kept = stored.filter { row ->
        if (row.rawHex != null) row.rawHex !in currentHex
        else current.none { sameRecord(row, it.record) }
    }

    val fresh = current.mapIndexed { i, h ->
        val older = current.getOrNull(i + 1)?.record
        val amount = when {
            older != null -> h.record.balanceAfter - older.balanceAfter
            else -> kept.firstOrNull { it.serialNumber == h.record.serialNumber - 1 }?.let { h.record.balanceAfter - it.balanceAfter }
                ?: storedByHex[h.rawHex]?.amount
        }
        h.record.toEntity(cardIdmHex, amount, h.rawHex)
    }

    return (fresh + kept)
        .sortedWith(compareByDescending<LedgerRowEntity> { it.dateEpochDay ?: Long.MIN_VALUE }.thenByDescending { it.serialNumber })
        .map { it.copy(id = 0) }
}

private fun sameRecord(row: LedgerRowEntity, r: HistoryRecord) =
    row.serialNumber == r.serialNumber && row.balanceAfter == r.balanceAfter && row.processType == r.processType &&
        row.terminalType == r.terminalType && row.dateEpochDay == r.date?.toEpochDay() && row.regionCode == r.regionCode

fun HistoryRecord.toEntity(cardIdmHex: String, amount: Int?, rawHex: String?) = LedgerRowEntity(
    cardIdmHex = cardIdmHex,
    terminalType = terminalType,
    processType = processType,
    dateEpochDay = date?.toEpochDay(),
    entryLineCode = entryLineCode,
    entryStationCode = entryStationCode,
    exitLineCode = exitLineCode,
    exitStationCode = exitStationCode,
    balanceAfter = balanceAfter,
    serialNumber = serialNumber,
    regionCode = regionCode,
    amount = amount,
    rawHex = rawHex
)

fun ByteArray.toHex(): String = joinToString("") { "%02X".format(it) }
