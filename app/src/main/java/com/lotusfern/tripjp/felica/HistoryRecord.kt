package com.lotusfern.tripjp.felica

import java.time.LocalDate
import java.time.LocalTime

enum class RecordCategory { TRAIN, BUS, SHOP, CHARGE, OTHER }

/** One 16-byte transaction record from service 0x090F, in raw/undecided form. */
data class HistoryRecord(
    val terminalType: Int,
    val processType: Int,
    val date: LocalDate?,
    val entryLineCode: Int,
    val entryStationCode: Int,
    val exitLineCode: Int,
    val exitStationCode: Int,
    val balanceAfter: Int,
    val serialNumber: Int,
    val regionCode: Int
) {
    val category: RecordCategory
        get() = when {
            processType in FeliCaConstants.CHARGE_PROCESS_TYPES -> RecordCategory.CHARGE
            processType in FeliCaConstants.BUS_PROCESS_TYPES -> RecordCategory.BUS
            processType in FeliCaConstants.GOODS_PROCESS_TYPES -> RecordCategory.SHOP
            processType in FeliCaConstants.OTHER_PROCESS_TYPES -> RecordCategory.OTHER
            else -> RecordCategory.TRAIN
        }

    /** SHOP records repurpose bytes 6-7 (entryLineCode/entryStationCode) as a packed
     *  time-of-day instead of a station — only meaningful when [category] is SHOP. */
    val purchaseTime: LocalTime?
        get() {
            if (category != RecordCategory.SHOP) return null
            val packed = (entryLineCode shl 8) or entryStationCode
            val hour = (packed shr 11) and 0x1F
            val minute = (packed shr 5) and 0x3F
            return if (hour in 0..23 && minute in 0..59) LocalTime.of(hour, minute) else null
        }
}

/** Nickname key. [region] is the record's raw region byte, so the same station seen with a different byte gets its own key. */
data class StationKey(val region: Int, val line: Int, val station: Int) {
    val code: String get() = "%02X-%02X".format(line, station)
    val regionHex: String get() = "%02X".format(region)
}

val HistoryRecord.stationKeys: List<StationKey>
    get() = if (category != RecordCategory.TRAIN) emptyList()
    else listOf(StationKey(regionCode, entryLineCode, entryStationCode), StationKey(regionCode, exitLineCode, exitStationCode)).distinct()

fun parseHistoryRecord(data: ByteArray): HistoryRecord {
    require(data.size == 16) { "history record must be 16 bytes, got ${data.size}" }

    val dateRaw = ((data[4].toInt() and 0xFF) shl 8) or (data[5].toInt() and 0xFF)
    val year = (dateRaw shr 9) and 0x7F
    val month = (dateRaw shr 5) and 0x0F
    val day = dateRaw and 0x1F
    val date = if (month in 1..12 && day in 1..31) {
        runCatching { LocalDate.of(2000 + year, month, day) }.getOrNull()
    } else null

    val balanceAfter = (data[10].toInt() and 0xFF) or ((data[11].toInt() and 0xFF) shl 8)

    return HistoryRecord(
        terminalType = data[0].toInt() and 0xFF,
        processType = data[1].toInt() and 0xFF,
        date = date,
        entryLineCode = data[6].toInt() and 0xFF,
        entryStationCode = data[7].toInt() and 0xFF,
        exitLineCode = data[8].toInt() and 0xFF,
        exitStationCode = data[9].toInt() and 0xFF,
        balanceAfter = balanceAfter,
        serialNumber = ((data[12].toInt() and 0xFF) shl 16) or
            ((data[13].toInt() and 0xFF) shl 8) or (data[14].toInt() and 0xFF),
        regionCode = data[15].toInt() and 0xFF
    )
}

/** One gate pass from service 0x108F: byte 0 bit 7 = entry, bytes 2-3 = line/station, bytes 6-7 = date (same packing
 *  as the history), bytes 8-9 = time as BCD hh mm, bytes 10-11 = fare (LE). Verified 2026-10-28 against a real card:
 *  the fare field matched the 0x090F history for the same rides. */
data class GatePass(val isEntry: Boolean, val lineCode: Int, val stationCode: Int, val date: LocalDate, val time: LocalTime)

fun parseGatePass(data: ByteArray): GatePass? {
    if (data.size != 16) return null
    fun bcd(b: Byte): Int? {
        val v = b.toInt() and 0xFF
        val hi = v shr 4
        val lo = v and 0x0F
        return if (hi > 9 || lo > 9) null else hi * 10 + lo
    }
    val dateRaw = ((data[6].toInt() and 0xFF) shl 8) or (data[7].toInt() and 0xFF)
    val date = runCatching {
        LocalDate.of(2000 + ((dateRaw shr 9) and 0x7F), (dateRaw shr 5) and 0x0F, dateRaw and 0x1F)
    }.getOrNull() ?: return null
    val hour = bcd(data[8]) ?: return null
    val minute = bcd(data[9]) ?: return null
    if (hour > 23 || minute > 59) return null
    return GatePass(
        isEntry = (data[0].toInt() and 0x80) != 0,
        lineCode = data[2].toInt() and 0xFF,
        stationCode = data[3].toInt() and 0xFF,
        date = date,
        time = LocalTime.of(hour, minute),
    )
}
