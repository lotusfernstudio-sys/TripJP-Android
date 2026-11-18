package com.lotusfern.tripjp.data

import android.content.Context
import androidx.room.withTransaction
import com.lotusfern.tripjp.felica.CardReadResult
import com.lotusfern.tripjp.felica.StationKey
import java.time.LocalDate

class CardRepository(context: Context) {
    private val db = AppDatabase.get(context)
    private val dao = db.cardDao()

    fun observeCards() = dao.observeCards()
    fun observeLedger(idmHex: String) = dao.observeLedger(idmHex)
    fun observeGatePasses(idmHex: String) = dao.observeGatePasses(idmHex)

    suspend fun rename(idmHex: String, nickname: String?) =
        dao.setNickname(idmHex, nickname?.trim()?.ifEmpty { null })

    fun observeAliases() = dao.observeAliases()

    /** Removes the card with its history and gate times. Station nicknames are not per card, so they stay. */
    suspend fun delete(idmHex: String) = db.withTransaction {
        dao.clearLedger(idmHex)
        dao.deleteGatePasses(idmHex)
        dao.deleteCard(idmHex)
    }

    suspend fun setAlias(key: StationKey, alias: String?) {
        // Square brackets are furigana markup in the ruby strings the alias is shown in.
        val clean = alias?.replace('[', '［')?.replace(']', '］')?.trim()?.take(20)
        if (clean.isNullOrEmpty()) dao.deleteAlias(key.region, key.line, key.station)
        else dao.upsertAlias(StationAliasEntity(key.region, key.line, key.station, clean))
    }

    suspend fun save(result: CardReadResult) {
        // upsertCard REPLACEs the row, so carry the user's nickname across re-reads.
        val nickname = dao.nickname(result.idmHex)
        dao.upsertCard(
            SavedCardEntity(
                idmHex = result.idmHex,
                systemCode = result.systemCode,
                balance = result.balance,
                cardTypeName = result.cardTypeName,
                lastReadAtEpochMillis = System.currentTimeMillis(),
                nickname = nickname
            )
        )
        dao.insertGatePasses(result.gatePasses.map {
            GatePassEntity(result.idmHex, it.date.toEpochDay(), it.lineCode, it.stationCode, it.isEntry, it.time.toSecondOfDay() / 60)
        })
        dao.clearLedger(result.idmHex)
        dao.insertLedgerRows(
            result.ledger.map { entry ->
                val r = entry.record
                LedgerRowEntity(
                    cardIdmHex = result.idmHex,
                    terminalType = r.terminalType,
                    processType = r.processType,
                    dateEpochDay = r.date?.toEpochDay(),
                    entryLineCode = r.entryLineCode,
                    entryStationCode = r.entryStationCode,
                    exitLineCode = r.exitLineCode,
                    exitStationCode = r.exitStationCode,
                    balanceAfter = r.balanceAfter,
                    serialNumber = r.serialNumber,
                    regionCode = r.regionCode,
                    amount = entry.amount
                )
            }
        )
    }
}

fun LedgerRowEntity.toHistoryRecord() = com.lotusfern.tripjp.felica.HistoryRecord(
    terminalType = terminalType,
    processType = processType,
    date = dateEpochDay?.let { LocalDate.ofEpochDay(it) },
    entryLineCode = entryLineCode,
    entryStationCode = entryStationCode,
    exitLineCode = exitLineCode,
    exitStationCode = exitStationCode,
    balanceAfter = balanceAfter,
    serialNumber = serialNumber,
    regionCode = regionCode
)
