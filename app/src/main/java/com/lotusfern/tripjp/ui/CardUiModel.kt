package com.lotusfern.tripjp.ui

import com.lotusfern.tripjp.data.GatePassEntity
import com.lotusfern.tripjp.felica.HistoryRecord
import com.lotusfern.tripjp.felica.MapStation
import com.lotusfern.tripjp.felica.RecordCategory
import com.lotusfern.tripjp.felica.RouteResolver
import com.lotusfern.tripjp.felica.StationKey
import com.lotusfern.tripjp.felica.stationKeys
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

data class LedgerRowUi(
    val category: RecordCategory,
    /** Japanese original place name(s); null for rows with no place (shown as the category label). */
    val primary: String?,
    /** Translation lines (app language; two in bilingual mode). */
    val translations: List<String>,
    val dateText: String,
    val amount: Int?,
    val balanceAfter: Int,
    val stations: List<MapStation> = emptyList(),
    val primaryRuby: String? = null,
    val date: LocalDate? = null,
    val operator: String? = null,
    val stops: List<StationStop> = emptyList(),
)

/** A train entry/exit station the user can nickname; [name] comes from the station database. */
data class StationStop(val key: StationKey, val name: String?, val alias: String?) {
    val label: String get() = alias ?: name ?: key.code
}

data class DayTotal(val label: String, val yen: Int)

data class CardUiModel(
    val idmHex: String,
    val cardTypeName: String?,
    val balance: Int?,
    val totalSpend: Int,
    val totalTopUp: Int,
    val rideCount: Int,
    val lastUsedDate: String?,
    val lastUsedRow: LedgerRowUi?,
    val spark: List<DayTotal>,
    val rows: List<LedgerRowUi>,
    /** Spending per day across every stored record; periods are counted back from [lastDate], not today. */
    val spendByDay: Map<LocalDate, Int> = emptyMap(),
    val lastDate: LocalDate? = null,
    val nickname: String? = null,
    val topStation: Pair<StationStop, Int>? = null,
    /** When this phone last read the card (device time), for the "Read …" line. */
    val lastReadAt: Long? = null,
)

private val DATE_FMT = DateTimeFormatter.ofPattern("yyyy/MM/dd")
private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm")

private fun timeSuffix(record: HistoryRecord, gateTime: (HistoryRecord, Boolean) -> LocalTime?): String {
    record.purchaseTime?.let { return " " + it.format(TIME_FMT) }
    if (record.category != RecordCategory.TRAIN) return ""
    val inTime = gateTime(record, true)
    val outTime = gateTime(record, false)
    if (inTime == null && outTime == null) return ""
    return " " + (inTime?.format(TIME_FMT) ?: "") + "→" + (outTime?.format(TIME_FMT) ?: "")
}
private val SPARK_YEAR_FMT = DateTimeFormatter.ofPattern("yy")
private val SPARK_DAY_FMT = DateTimeFormatter.ofPattern("MM/dd")

fun buildCardUiModel(
    nickname: String? = null,
    idmHex: String,
    cardTypeName: String?,
    balance: Int?,
    records: List<Pair<HistoryRecord, Int?>>,
    gatePasses: List<GatePassEntity> = emptyList(),
    aliases: Map<StationKey, String> = emptyMap(),
): CardUiModel {
    fun stop(key: StationKey) = StationStop(key, RouteResolver.stationLabel(key), aliases[key])

    // A ride gets a time only when exactly one saved gate pass matches its date + station.
    fun gateTime(record: HistoryRecord, entry: Boolean): LocalTime? {
        val day = record.date?.toEpochDay() ?: return null
        val line = if (entry) record.entryLineCode else record.exitLineCode
        val station = if (entry) record.entryStationCode else record.exitStationCode
        return gatePasses
            .filter { it.isEntry == entry && it.dateEpochDay == day && it.lineCode == line && it.stationCode == station }
            .singleOrNull()?.let { LocalTime.ofSecondOfDay(it.minuteOfDay * 60L) }
    }

    val rows = records.map { (record, amount) ->
        val desc = RouteResolver.describe(record, aliases)
        LedgerRowUi(
            category = record.category,
            primary = desc.primary,
            translations = desc.translations,
            dateText = (record.date?.format(DATE_FMT) ?: "----/--/--") + timeSuffix(record, ::gateTime),
            amount = amount,
            balanceAfter = record.balanceAfter,
            stations = desc.stations,
            primaryRuby = desc.primaryRuby,
            date = record.date,
            operator = desc.operator,
            stops = record.stationKeys.map(::stop),
        )
    }
    val topStation = records.flatMap { it.first.stationKeys }
        .groupingBy { it }.eachCount()
        .maxByOrNull { it.value }
        ?.let { stop(it.key) to it.value }

    val totalSpend = rows.mapNotNull { it.amount }.filter { it < 0 }.sumOf { -it }
    val totalTopUp = rows.mapNotNull { it.amount }.filter { it > 0 }.sum()
    val rideCount = rows.count { it.category == RecordCategory.TRAIN || it.category == RecordCategory.BUS }

    val today = records.firstOrNull()?.first?.date ?: LocalDate.now()
    val last7Days = (0..6).map { today.minusDays(it.toLong()) }.reversed()
    val spendByDay = records
        .mapNotNull { (r, amt) -> if (amt != null && amt < 0 && r.date != null) r.date to -amt else null }
        .groupBy({ it.first }, { it.second })
        .mapValues { it.value.sum() }
    val spark = last7Days.map { day ->
        DayTotal("${day.format(SPARK_YEAR_FMT)}\n${day.format(SPARK_DAY_FMT)}", spendByDay[day] ?: 0)
    }

    return CardUiModel(
        idmHex, cardTypeName, balance, totalSpend, totalTopUp, rideCount,
        lastUsedDate = rows.firstOrNull()?.dateText,
        lastUsedRow = rows.firstOrNull(),
        spark = spark,
        rows = rows,
        spendByDay = spendByDay,
        lastDate = records.firstOrNull()?.first?.date,
        nickname = nickname,
        topStation = topStation,
    )
}
