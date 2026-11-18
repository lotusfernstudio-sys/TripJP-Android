package com.lotusfern.tripjp.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CardDao {
    @Query("SELECT * FROM saved_card ORDER BY lastReadAtEpochMillis DESC")
    fun observeCards(): Flow<List<SavedCardEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCard(card: SavedCardEntity)

    @Query("SELECT nickname FROM saved_card WHERE idmHex = :idmHex")
    suspend fun nickname(idmHex: String): String?

    @Query("UPDATE saved_card SET nickname = :nickname WHERE idmHex = :idmHex")
    suspend fun setNickname(idmHex: String, nickname: String?)

    @Query("SELECT * FROM ledger_row WHERE cardIdmHex = :idmHex ORDER BY id ASC")
    fun observeLedger(idmHex: String): Flow<List<LedgerRowEntity>>

    @Query("DELETE FROM ledger_row WHERE cardIdmHex = :idmHex")
    suspend fun clearLedger(idmHex: String)

    @Insert
    suspend fun insertLedgerRows(rows: List<LedgerRowEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertGatePasses(passes: List<GatePassEntity>)

    @Query("SELECT * FROM gate_pass WHERE cardIdmHex = :idmHex")
    fun observeGatePasses(idmHex: String): Flow<List<GatePassEntity>>

    @Query("DELETE FROM saved_card WHERE idmHex = :idmHex")
    suspend fun deleteCard(idmHex: String)

    @Query("DELETE FROM gate_pass WHERE cardIdmHex = :idmHex")
    suspend fun deleteGatePasses(idmHex: String)

    @Query("SELECT * FROM station_alias ORDER BY alias")
    fun observeAliases(): Flow<List<StationAliasEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAlias(alias: StationAliasEntity)

    @Query("DELETE FROM station_alias WHERE regionCode = :region AND lineCode = :line AND stationCode = :station")
    suspend fun deleteAlias(region: Int, line: Int, station: Int)
}
