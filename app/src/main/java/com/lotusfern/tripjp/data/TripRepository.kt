package com.lotusfern.tripjp.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.room.withTransaction
import com.lotusfern.tripjp.felica.RecordCategory
import com.lotusfern.tripjp.tax.TaxFreeJudge
import com.lotusfern.tripjp.tax.TaxFreeRules
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** Trip dates are Japanese calendar days. */
val JAPAN: ZoneId = ZoneId.of("Asia/Tokyo")
fun todayInJapan(): LocalDate = LocalDate.now(JAPAN)

/** IC-card spending inside a trip's dates, across all saved cards. Top-ups and IC shopping are listed apart, not counted. */
data class TripTransport(val train: Int, val bus: Int, val shop: Int, val topUp: Int, val rides: Int) {
    val fares get() = train + bus
}

/** Last day counted: the end day once ended, else the later of planned departure and today (design §3.3). */
fun TripEntity.rangeEnd(today: LocalDate = todayInJapan()) = endedEpochDay ?: maxOf(departEpochDay, today.toEpochDay())

fun tripTransport(rows: List<LedgerRowEntity>, trip: TripEntity, today: LocalDate = todayInJapan()): TripTransport {
    var train = 0; var bus = 0; var shop = 0; var topUp = 0; var rides = 0
    val range = trip.startEpochDay..trip.rangeEnd(today)
    rows.filter { it.dateEpochDay != null && it.dateEpochDay in range }.forEach { row ->
        val amount = row.amount ?: return@forEach
        when (row.toHistoryRecord().category) {
            RecordCategory.CHARGE -> if (amount > 0) topUp += amount
            RecordCategory.BUS -> if (amount < 0) { bus -= amount; rides++ }
            RecordCategory.SHOP -> if (amount < 0) shop -= amount
            RecordCategory.TRAIN -> if (amount < 0) { train -= amount; rides++ }
            RecordCategory.OTHER -> Unit
        }
    }
    return TripTransport(train, bus, shop, topUp, rides)
}

/** One IC-card fare on a trip day (train or bus), for the spending view. */
data class IcFare(val epochDay: Long, val amountYen: Int, val bus: Boolean, val minute: Int? = null)

/** Train and bus fares paid by IC card on the trip's days (card shop payments are left out: receipts cover those). */
fun icFares(rows: List<LedgerRowEntity>, trip: TripEntity, today: LocalDate = todayInJapan()): List<IcFare> {
    val range = trip.startEpochDay..trip.rangeEnd(today)
    return rows.filter { it.dateEpochDay != null && it.dateEpochDay in range }.mapNotNull { row ->
        val amount = row.amount ?: return@mapNotNull null
        if (amount >= 0) return@mapNotNull null
        when (row.toHistoryRecord().category) {
            RecordCategory.TRAIN -> IcFare(row.dateEpochDay!!, -amount, bus = false)
            RecordCategory.BUS -> IcFare(row.dateEpochDay!!, -amount, bus = true)
            else -> null
        }
    }
}

class TripRepository(private val context: Context) {
    private val db = AppDatabase.get(context)
    private val dao = db.cardDao()
    private val prefs = context.getSharedPreferences("trip", Context.MODE_PRIVATE)

    fun observeTrips() = dao.observeTrips()
    fun observeDatedLedger() = dao.observeAllDatedLedger()
    fun observeReceipts(tripId: Long) = dao.observeReceipts(tripId)
    fun observeItems(tripId: Long) = dao.observeTripItems(tripId)
    fun observeAllReceipts() = dao.observeAllReceipts()
    fun observeAllItems() = dao.observeAllItems()
    suspend fun items(receiptId: Long) = dao.items(receiptId)
    fun observeExpenses(tripId: Long) = dao.observeExpenses(tripId)
    suspend fun saveExpense(e: ExpenseEntity) { if (e.id == 0L) dao.insertExpense(e) else dao.updateExpense(e) }
    suspend fun deleteExpense(e: ExpenseEntity) = dao.deleteExpense(e.id)

    /** Trip chosen for new receipts when several are active. */
    var currentTripId: Long
        get() = prefs.getLong("current", 0)
        set(v) = prefs.edit().putLong("current", v).apply()

    suspend fun create(name: String, start: LocalDate, depart: LocalDate, port: String?, reminders: Boolean): Long =
        dao.insertTrip(
            TripEntity(
                name = name.trim(), startEpochDay = start.toEpochDay(), departEpochDay = depart.toEpochDay(),
                departPort = port, remindersOn = reminders, createdAtMillis = System.currentTimeMillis()
            )
        ).also { currentTripId = it }

    suspend fun update(trip: TripEntity) = dao.updateTrip(trip.copy(name = trip.name.trim()))

    suspend fun end(trip: TripEntity, today: LocalDate = todayInJapan()) = dao.updateTrip(
        trip.copy(
            status = TripEntity.STATUS_ENDED,
            endedEpochDay = today.toEpochDay().coerceIn(trip.startEpochDay, maxOf(trip.startEpochDay, trip.departEpochDay))
        )
    )

    suspend fun reopen(trip: TripEntity) = dao.updateTrip(trip.copy(status = TripEntity.STATUS_ACTIVE, endedEpochDay = null))

    /** Receipts and items go by foreign-key CASCADE; photos are files, so remove the trip's folder too. */
    suspend fun delete(id: Long) {
        dao.deleteTrip(id)
        File(context.filesDir, "receipts/$id").deleteRecursively()
    }

    /**
     * Inserts or updates a receipt with its items. [newPhoto] (camera temp file or picked image) is copied into
     * app storage, downscaled and rotated upright; the old photo is removed when replaced.
     */
    suspend fun saveReceipt(receipt: ReceiptEntity, items: List<ReceiptItemEntity>, newPhoto: Uri?, removePhoto: Boolean): Long {
        val now = System.currentTimeMillis()
        var photo = receipt.photoFile
        if (newPhoto != null || removePhoto) {
            photo?.let { File(context.filesDir, it).delete() }
            photo = newPhoto?.let { storePhoto(receipt.tripId, it) }
        }
        val r = receipt.copy(
            storeName = receipt.storeName?.trim()?.ifEmpty { null },
            storeKey = receipt.storeKey?.takeIf { it.matches(Regex("T\\d{13}")) } ?: TaxFreeRules.storeKey(receipt.storeName),
            photoFile = photo, updatedAtMillis = now,
            createdAtMillis = if (receipt.id == 0L) now else receipt.createdAtMillis
        )
        return db.withTransaction {
            val id = if (r.id == 0L) dao.insertReceipt(r) else r.id.also { dao.updateReceipt(r) }
            dao.deleteItems(id)
            dao.insertItems(items.filter { it.name.isNotBlank() }.mapIndexed { i, it -> it.copy(id = 0, receiptId = id, position = i) })
            id
        }
    }

    suspend fun deleteReceipt(r: ReceiptEntity) {
        r.photoFile?.let { File(context.filesDir, it).delete() }
        dao.deleteReceipt(r.id)
    }

    suspend fun setRefundStatus(r: ReceiptEntity, status: RefundStatus) =
        dao.updateReceipt(r.copy(refundStatus = status.name, updatedAtMillis = System.currentTimeMillis()))

    fun photoFile(r: ReceiptEntity): File? = r.photoFile?.let { File(context.filesDir, it) }?.takeIf { it.exists() }

    private fun storePhoto(tripId: Long, uri: Uri): String? = runCatching {
        val rel = "receipts/$tripId/${UUID.randomUUID()}.jpg"
        val out = File(context.filesDir, rel).apply { parentFile?.mkdirs() }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_PHOTO_EDGE) sample *= 2
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val rotation = context.contentResolver.openInputStream(uri)?.use {
            ExifInterface(it).rotationDegrees
        } ?: 0
        val upright = if (rotation == 0) bitmap else
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)
        out.outputStream().use { upright.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        rel
    }.getOrNull()

    /** Plain CSV of a trip (no OCR text, design §9). */
    fun csv(trip: TripEntity, receipts: List<ReceiptEntity>, items: List<ReceiptItemEntity>, today: LocalDate = todayInJapan()): String {
        fun q(s: String?) = "\"" + (s ?: "").replace("\"", "\"\"") + "\""
        val sb = StringBuilder().append(0xFEFF.toChar()).append("date,time,store,category,total_yen,tax8_yen,tax10_yen,tax_free_status,estimate_yen,refund_status,refund_actual_yen,note\n")
        receipts.sortedWith(compareBy({ it.purchaseEpochDay }, { it.purchaseMinute ?: 0 })).forEach { r ->
            val j = TaxFreeJudge.judge(r, items.filter { it.receiptId == r.id }, receipts, today)
            sb.append(listOf(
                LocalDate.ofEpochDay(r.purchaseEpochDay).toString(),
                r.purchaseMinute?.let { "%02d:%02d".format(it / 60, it % 60) } ?: "",
                q(r.storeName), r.category, r.totalYen.toString(), r.tax8Yen?.toString() ?: "", r.tax10Yen?.toString() ?: "",
                j.effective.name, j.estimateYen.toString(), r.refundStatus, r.refundActualYen?.toString() ?: "", q(r.note)
            ).joinToString(",")).append('\n')
        }
        return sb.toString()
    }

    companion object {
        private const val MAX_PHOTO_EDGE = 2000
    }
}
