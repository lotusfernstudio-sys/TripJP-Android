package com.lotusfern.tripjp.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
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

    @Query("SELECT * FROM ledger_row WHERE cardIdmHex = :idmHex ORDER BY id ASC")
    suspend fun ledger(idmHex: String): List<LedgerRowEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRawRecords(rows: List<RawRecordEntity>)

    @Query("DELETE FROM raw_record WHERE cardIdmHex = :idmHex")
    suspend fun deleteRawRecords(idmHex: String)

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

    @Query("SELECT * FROM trip ORDER BY status = 'ACTIVE' DESC, startEpochDay DESC")
    fun observeTrips(): Flow<List<TripEntity>>

    @Insert
    suspend fun insertTrip(trip: TripEntity): Long

    @androidx.room.Update
    suspend fun updateTrip(trip: TripEntity)

    @Query("DELETE FROM trip WHERE id = :id")
    suspend fun deleteTrip(id: Long)

    /** Ledger rows of every card in a day range (IC-card spending during a trip). */
    @Query("SELECT * FROM ledger_row WHERE dateEpochDay BETWEEN :fromDay AND :toDay")
    fun observeLedgerBetween(fromDay: Long, toDay: Long): Flow<List<LedgerRowEntity>>

    @Query("SELECT * FROM ledger_row WHERE dateEpochDay IS NOT NULL")
    fun observeAllDatedLedger(): Flow<List<LedgerRowEntity>>

    @Query("SELECT * FROM receipt WHERE tripId = :tripId ORDER BY purchaseEpochDay DESC, purchaseMinute DESC, id DESC")
    fun observeReceipts(tripId: Long): Flow<List<ReceiptEntity>>

    @Query("SELECT * FROM receipt_item WHERE receiptId IN (SELECT id FROM receipt WHERE tripId = :tripId) ORDER BY receiptId, position")
    fun observeTripItems(tripId: Long): Flow<List<ReceiptItemEntity>>

    /** Every receipt and goods row (trip list totals). */
    @Query("SELECT * FROM receipt")
    fun observeAllReceipts(): Flow<List<ReceiptEntity>>

    @Query("SELECT * FROM receipt_item")
    fun observeAllItems(): Flow<List<ReceiptItemEntity>>

    @Query("SELECT * FROM receipt WHERE id = :id")
    suspend fun receipt(id: Long): ReceiptEntity?

    @Query("SELECT * FROM receipt_item WHERE receiptId = :receiptId ORDER BY position")
    suspend fun items(receiptId: Long): List<ReceiptItemEntity>

    @Query("SELECT photoFile FROM receipt WHERE tripId = :tripId AND photoFile IS NOT NULL")
    suspend fun tripPhotos(tripId: Long): List<String>

    @Insert
    suspend fun insertReceipt(receipt: ReceiptEntity): Long

    @androidx.room.Update
    suspend fun updateReceipt(receipt: ReceiptEntity)

    @Query("DELETE FROM receipt WHERE id = :id")
    suspend fun deleteReceipt(id: Long)

    @Query("DELETE FROM receipt_item WHERE receiptId = :receiptId")
    suspend fun deleteItems(receiptId: Long)

    @Insert
    suspend fun insertItems(items: List<ReceiptItemEntity>)

    @Query("SELECT * FROM expense WHERE tripId = :tripId ORDER BY epochDay DESC, minute DESC, id DESC")
    fun observeExpenses(tripId: Long): Flow<List<ExpenseEntity>>

    @Insert
    suspend fun insertExpense(e: ExpenseEntity): Long

    @Update
    suspend fun updateExpense(e: ExpenseEntity)

    @Query("DELETE FROM expense WHERE id = :id")
    suspend fun deleteExpense(id: Long)

    @Query("SELECT * FROM trip WHERE status = 'ACTIVE'")
    suspend fun activeTrips(): List<TripEntity>
}
