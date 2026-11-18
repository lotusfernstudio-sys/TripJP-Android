package com.lotusfern.tripjp.data

import androidx.room.Entity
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
    val amount: Int?
)
