package com.lotusfern.tripjp.ui.trip

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.lotusfern.tripjp.R
import com.lotusfern.tripjp.data.LedgerRowEntity
import com.lotusfern.tripjp.data.ReceiptCategory
import com.lotusfern.tripjp.data.ReceiptEntity
import com.lotusfern.tripjp.data.ReceiptItemEntity
import com.lotusfern.tripjp.data.RefundStatus
import com.lotusfern.tripjp.data.TripEntity
import com.lotusfern.tripjp.data.TripRepository
import com.lotusfern.tripjp.data.todayInJapan
import com.lotusfern.tripjp.data.tripTransport
import com.lotusfern.tripjp.data.TripTransport
import com.lotusfern.tripjp.trip.TripReminders
import com.lotusfern.tripjp.ui.theme.LocalTripPalette
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.LocalDate

private sealed interface Nav {
    data object List : Nav
    data class Home(val tripId: Long) : Nav
    data class Receipt(val tripId: Long, val receiptId: Long?, val start: AddMethod?) : Nav
    data class Checklist(val tripId: Long) : Nav
    data class Summary(val tripId: Long) : Nav
    data class SpendCategory(val tripId: Long, val category: ReceiptCategory) : Nav
    data class Expense(val tripId: Long, val expenseId: Long?) : Nav
    data class Budget(val tripId: Long) : Nav
    data class Convert(val tripId: Long, val fromBudget: Boolean = false) : Nav
}

/**
 * Full-screen trip feature drawn over the main screen (like the info page).
 * @param pro false = free user: shows the read-only demo trip with an unlock button (design §8.2).
 *   A Pro user who lost Pro still sees their own trips, read-only and exportable.
 */
@Suppress("ProduceStateDoesNotAssignValue") // value is assigned in every branch; lint misreads it
@Composable
fun TripFlow(repo: TripRepository, pro: Boolean, openTripId: Long?, onClose: () -> Unit, onOpenPro: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val today = remember { todayInJapan() }

    val realTrips by remember { repo.observeTrips() }.collectAsState(initial = null)
    val ledger by remember { repo.observeDatedLedger() }.collectAsState(initial = emptyList())
    val allReceipts by remember { repo.observeAllReceipts() }.collectAsState(initial = emptyList())
    val allItems by remember { repo.observeAllItems() }.collectAsState(initial = emptyList())
    val showDemo = !pro && realTrips?.isEmpty() == true
    val readOnly = !pro
    val trips: List<TripEntity> = if (showDemo) listOf(DemoTrip.trip(today)) else realTrips ?: emptyList()

    var nav by remember { mutableStateOf<Nav>(if (showDemo) Nav.Home(DemoTrip.ID) else Nav.List) }
    LaunchedEffect(openTripId, realTrips != null) {
        if (openTripId != null && realTrips?.any { it.id == openTripId } == true) nav = Nav.Home(openTripId)
    }
    var form by remember { mutableStateOf<TripEntity?>(null) }
    var formOpen by remember { mutableStateOf(false) }

    // Fetch the goods-name translation model early (Wi-Fi only) so it's ready when a receipt is read.
    LaunchedEffect(pro) {
        if (pro && com.lotusfern.tripjp.translate.ItemTranslator.onWifi(context)) {
            com.lotusfern.tripjp.translate.ItemTranslator.forAppLocale(context)?.let { t -> runCatching { t.download(allowMobile = false) }; t.close() }
        }
    }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun askNotifications() {
        val prefs = context.getSharedPreferences("trip", 0)
        if (Build.VERSION.SDK_INT >= 33 && !TripReminders.canNotify(context) && !prefs.getBoolean("asked_notif", false)) {
            prefs.edit().putBoolean("asked_notif", true).apply()
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        TripReminders.schedule(context)
    }

    var exportTrip by remember { mutableStateOf<TripEntity?>(null) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val trip = exportTrip ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val receipts = receiptsOf(repo, trip.id, showDemo, today)
            val items = itemsOf(repo, trip.id, showDemo, today)
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(repo.csv(trip, receipts, items, today).toByteArray()) }
            }.isSuccess
            Toast.makeText(context, if (ok) R.string.export_done else R.string.export_failed, Toast.LENGTH_SHORT).show()
        }
    }
    fun export(trip: TripEntity) {
        exportTrip = trip
        exporter.launch("TripJP-${trip.name.replace(Regex("[\\\\/:*?\"<>|]"), "_")}.csv")
    }

    fun openEntry(tripId: Long, e: com.lotusfern.tripjp.trip.SpendEntry) {
        when (e.kind) {
            com.lotusfern.tripjp.trip.SpendEntry.Kind.RECEIPT -> nav = Nav.Receipt(tripId, e.id, null)
            com.lotusfern.tripjp.trip.SpendEntry.Kind.EXPENSE -> nav = Nav.Expense(tripId, e.id)
            com.lotusfern.tripjp.trip.SpendEntry.Kind.IC -> Unit
        }
    }

    fun transportFor(t: TripEntity): TripTransport = tripTransport(if (showDemo) DemoTrip.ledger(today) else ledger, t, today)

    BackHandler {
        nav = when (val n = nav) {
            Nav.List -> { onClose(); Nav.List }
            is Nav.Home -> if (showDemo) { onClose(); n } else Nav.List
            is Nav.Receipt -> Nav.Home(n.tripId)
            is Nav.Checklist -> Nav.Home(n.tripId)
            is Nav.Summary -> Nav.Home(n.tripId)
            is Nav.SpendCategory -> Nav.Home(n.tripId)
            is Nav.Expense -> Nav.Home(n.tripId)
            is Nav.Budget -> Nav.Home(n.tripId)
            is Nav.Convert -> if (n.fromBudget) Nav.Budget(n.tripId) else Nav.Home(n.tripId)
        }
    }

    /** Spending tab remembered while moving between screens. */
    var homeTab by remember { mutableStateOf(0) }
    // Goods dictionary for spending categories: loaded off the main thread (about 0.5 MB).
    val dict by produceState<com.lotusfern.tripjp.translate.ReceiptDictionary?>(null) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.lotusfern.tripjp.translate.ReceiptDictionary.get(context) }
    }
    @Composable
    fun summaryFor(trip: TripEntity): com.lotusfern.tripjp.trip.SpendSummary {
        val receipts by receiptsFlow(repo, trip.id, showDemo, today)
        val items by itemsFlow(repo, trip.id, showDemo, today)
        val expenses by remember(trip.id, showDemo) { if (showDemo) flowOf(DemoTrip.expenses(today)) else repo.observeExpenses(trip.id) }
            .collectAsState(initial = emptyList())
        val rows = if (showDemo) DemoTrip.ledger(today) else ledger
        return remember(trip, receipts, items, expenses, rows, dict) {
            com.lotusfern.tripjp.trip.Spending.summarize(trip, receipts, items, expenses, com.lotusfern.tripjp.data.icFares(rows, trip, today), today) { name ->
                dict?.category(name)
            }
        }
    }

    Surface(Modifier.fillMaxSize(), color = LocalTripPalette.current.bg) {
        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().systemBarsPadding()) {
            when (val n = nav) {
                Nav.List -> TripListScreen(
                    trips, ::transportFor, readOnly, onBack = onClose,
                    onOpen = { nav = Nav.Home(it.id) },
                    onNew = { form = null; formOpen = true },
                    onDeleteMany = { ids -> scope.launch { ids.forEach { repo.delete(it) } } },
                    statsFor = { t -> tripStats(allReceipts.filter { it.tripId == t.id }, allItems, today) },
                    today = today,
                )

                is Nav.Home -> {
                    val trip = trips.find { it.id == n.tripId }
                    if (trip == null) { if (realTrips != null) nav = Nav.List; return@Box }
                    val receipts by receiptsFlow(repo, trip.id, showDemo, today)
                    val items by itemsFlow(repo, trip.id, showDemo, today)
                    TripHomeScreen(
                        trip, receipts, items, transportFor(trip), today, readOnly, demo = showDemo,
                        onBack = { if (showDemo) onClose() else nav = Nav.List },
                        onAdd = { m -> repo.currentTripId = trip.id; nav = Nav.Receipt(trip.id, null, m) },
                        onOpenReceipt = { nav = Nav.Receipt(trip.id, it.id, null) },
                        onEdit = { form = trip; formOpen = true },
                        onEnd = { scope.launch { repo.end(trip, today) } },
                        onReopen = { scope.launch { repo.reopen(trip) } },
                        onDelete = { scope.launch { repo.delete(trip.id) }; nav = Nav.List },
                        onChecklist = { nav = Nav.Checklist(trip.id) },
                        onSummary = { nav = Nav.Summary(trip.id) },
                        onExport = { export(trip) },
                        onUnlock = onOpenPro,
                        photoOf = { if (showDemo) null else repo.photoFile(it) },
                        onDeleteReceipts = { list -> scope.launch { list.forEach { repo.deleteReceipt(it) } } },
                        tab = homeTab, onTab = { homeTab = it },
                        spending = SpendingHost(
                            summaryFor(trip),
                            onAddExpense = { nav = Nav.Expense(trip.id, null) },
                            onOpenEntry = { e -> openEntry(trip.id, e) },
                            onOpenCategory = { nav = Nav.SpendCategory(trip.id, it) },
                            onBudget = { nav = Nav.Budget(trip.id) },
                            onConvert = { nav = Nav.Convert(trip.id) },
                        ),
                    )
                }

                is Nav.SpendCategory -> {
                    val trip = trips.find { it.id == n.tripId } ?: run { nav = Nav.List; return@Box }
                    SpendCategoryScreen(trip, summaryFor(trip), n.category, onBack = { nav = Nav.Home(trip.id) },
                        onOpenReceipt = { nav = Nav.Receipt(trip.id, it, null) }, onOpenEntry = { e -> openEntry(trip.id, e) })
                }

                is Nav.Expense -> {
                    val trip = trips.find { it.id == n.tripId } ?: run { nav = Nav.List; return@Box }
                    val expenses by remember(trip.id, showDemo) { if (showDemo) flowOf(DemoTrip.expenses(today)) else repo.observeExpenses(trip.id) }
                        .collectAsState(initial = null)
                    val list = expenses ?: return@Box
                    val existing = n.expenseId?.let { id -> list.find { it.id == id } }
                    ExpenseEditorScreen(trip, existing, today, onCancel = { nav = Nav.Home(trip.id) },
                        onSave = { e -> if (!readOnly) scope.launch { repo.saveExpense(e) }; nav = Nav.Home(trip.id) },
                        onDelete = { e -> if (!readOnly) scope.launch { repo.deleteExpense(e) }; nav = Nav.Home(trip.id) })
                }

                is Nav.Budget -> {
                    val trip = trips.find { it.id == n.tripId } ?: run { nav = Nav.List; return@Box }
                    BudgetScreen(trip, readOnly || showDemo, onBack = { nav = Nav.Home(trip.id) },
                        onSave = { t -> if (!readOnly && !showDemo && t != trip) scope.launch { repo.update(t) } },
                        onConvert = { nav = Nav.Convert(trip.id, fromBudget = true) })
                }

                is Nav.Convert -> {
                    val trip = trips.find { it.id == n.tripId } ?: run { nav = Nav.List; return@Box }
                    val s = summaryFor(trip)
                    ConvertScreen(s.spentOn(today.toEpochDay()), onBack = { nav = if (n.fromBudget) Nav.Budget(trip.id) else Nav.Home(trip.id) })
                }

                is Nav.Receipt -> {
                    val trip = trips.find { it.id == n.tripId } ?: run { nav = Nav.List; return@Box }
                    val receipts by receiptsFlow(repo, trip.id, showDemo, today)
                    val existing = n.receiptId?.let { id -> receipts.find { it.id == id } }
                    if (n.receiptId != null && existing == null) return@Box // still loading
                    val existingItems by produceState<List<ReceiptItemEntity>?>(null, n.receiptId) {
                        value = when {
                            n.receiptId == null -> emptyList()
                            showDemo -> DemoTrip.items(today).filter { it.receiptId == n.receiptId }
                            else -> repo.items(n.receiptId)
                        }
                    }
                    existingItems?.let { its ->
                        ReceiptEditorScreen(
                            trip, existing, its, existing?.let { if (showDemo) null else repo.photoFile(it) }, receipts, n.start, today, readOnly,
                            onCancel = { nav = Nav.Home(trip.id) },
                            onSave = { r, items, photo, remove ->
                                scope.launch { repo.saveReceipt(r, items, photo, remove) }
                                nav = Nav.Home(trip.id)
                            },
                            onDelete = { r -> scope.launch { repo.deleteReceipt(r) }; nav = Nav.Home(trip.id) },
                        )
                    }
                }

                is Nav.Checklist -> {
                    val trip = trips.find { it.id == n.tripId } ?: run { nav = Nav.List; return@Box }
                    val receipts by receiptsFlow(repo, trip.id, showDemo, today)
                    val items by itemsFlow(repo, trip.id, showDemo, today)
                    ChecklistScreen(
                        trip, receipts, items, today, readOnly,
                        onBack = { nav = Nav.Home(trip.id) },
                        onSetStatus = { r, s -> scope.launch { repo.setRefundStatus(r, s) } },
                        onOpenReceipt = { nav = Nav.Receipt(trip.id, it.id, null) },
                    )
                }

                is Nav.Summary -> {
                    val trip = trips.find { it.id == n.tripId } ?: run { nav = Nav.List; return@Box }
                    val receipts by receiptsFlow(repo, trip.id, showDemo, today)
                    val items by itemsFlow(repo, trip.id, showDemo, today)
                    SummaryScreen(trip, receipts, items, transportFor(trip), today, onBack = { nav = Nav.Home(trip.id) }, onExport = { export(trip) })
                }
            }
        }
    }

    if (formOpen) {
        TripFormDialog(form, today, onDismiss = { formOpen = false }) { name, start, depart, port, reminders ->
            val editing = form
            formOpen = false
            scope.launch {
                if (editing == null) {
                    val id = repo.create(name, start, depart, port, reminders)
                    nav = Nav.Home(id)
                } else {
                    repo.update(editing.copy(name = name, startEpochDay = start.toEpochDay(), departEpochDay = depart.toEpochDay(),
                        departPort = port, remindersOn = reminders))
                }
            }
            if (reminders) askNotifications()
        }
    }
}

@Composable
private fun receiptsFlow(repo: TripRepository, tripId: Long, demo: Boolean, today: LocalDate) =
    remember(tripId, demo) { if (demo) flowOf(DemoTrip.receipts(today)) else repo.observeReceipts(tripId) }.collectAsState(initial = emptyList())

@Composable
private fun itemsFlow(repo: TripRepository, tripId: Long, demo: Boolean, today: LocalDate) =
    remember(tripId, demo) { if (demo) flowOf(DemoTrip.items(today)) else repo.observeItems(tripId) }.collectAsState(initial = emptyList())

private suspend fun receiptsOf(repo: TripRepository, tripId: Long, demo: Boolean, today: LocalDate) =
    if (demo) DemoTrip.receipts(today) else repo.observeReceipts(tripId).first()

private suspend fun itemsOf(repo: TripRepository, tripId: Long, demo: Boolean, today: LocalDate) =
    if (demo) DemoTrip.items(today) else repo.observeItems(tripId).first()

/** Sample trip shown to free users (and used for store screenshots). Store and item names stay Japanese. */
object DemoTrip {
    const val ID = -100L

    fun trip(today: LocalDate) = TripEntity(
        id = ID, name = "大阪 4日 (Demo)", startEpochDay = today.minusDays(2).toEpochDay(), departEpochDay = today.plusDays(1).toEpochDay(),
        departPort = "KIX", createdAtMillis = 0,
    )

    private fun r(id: Long, day: LocalDate, store: String, cat: ReceiptCategory, total: Int, tax10: Int?, tax8: Int? = null,
                  marker: Boolean = false, passport: String? = null, missing: Boolean = false) = ReceiptEntity(
        id = id, tripId = ID, category = cat.name, storeName = store, purchaseEpochDay = day.toEpochDay(), purchaseMinute = 13 * 60,
        totalYen = total, tax8Yen = tax8, tax10Yen = tax10, taxFreeMarker = marker, passportShown = passport, missingGoods = missing,
        createdAtMillis = 0, updatedAtMillis = 0,
    )

    fun receipts(today: LocalDate): List<ReceiptEntity> {
        val d0 = today.minusDays(2); val d1 = today.minusDays(1)
        return listOf(
            r(1, d0, "道頓堀 たこ焼き", ReceiptCategory.FOOD, 1_200, 109),
            r(2, d0, "心斎橋 ドラッグストア", ReceiptCategory.SHOPPING, 16_280, 1_200, 280, marker = true, passport = "YES"),
            r(3, d1, "梅田 家電量販店", ReceiptCategory.SHOPPING, 33_000, 3_000, marker = true, passport = "YES"),
            r(4, d1, "コンビニ", ReceiptCategory.SHOPPING, 860, null, 64),
            r(5, d1, "ホテル 難波", ReceiptCategory.LODGING, 24_000, 2_181),
        )
    }

    fun items(today: LocalDate) = listOf(
        ReceiptItemEntity(1, 2, 0, "化粧水", 6_600, 10, consumable = true),
        ReceiptItemEntity(2, 2, 1, "目薬", 6_600, 10, consumable = true),
        ReceiptItemEntity(3, 2, 2, "抹茶 菓子", 3_080, 8, consumable = true, usedUp = true),
        ReceiptItemEntity(4, 3, 0, "カメラ", 33_000, 10, consumable = false),
    )

    fun expenses(today: LocalDate) = listOf(
        com.lotusfern.tripjp.data.ExpenseEntity(1, ID, today.toEpochDay(), 18 * 60 + 30, 700, ReceiptCategory.OTHER.name, "CASH", "Coin locker", 0),
        com.lotusfern.tripjp.data.ExpenseEntity(2, ID, today.minusDays(1).toEpochDay(), 10 * 60, 2_700, ReceiptCategory.TICKETS.name, "CARD", "Aquarium", 0),
    )

    /** A few IC-card fares so the transport line is not empty. */
    fun ledger(today: LocalDate): List<LedgerRowEntity> = listOf(-230, -190, -280, -310, -240).mapIndexed { i, amt ->
        LedgerRowEntity(
            cardIdmHex = "DEMO", terminalType = 0x16, processType = 0x01, dateEpochDay = today.minusDays((i % 3).toLong()).toEpochDay(),
            entryLineCode = 0, entryStationCode = 0, exitLineCode = 0, exitStationCode = 0, balanceAfter = 0, serialNumber = i,
            regionCode = 0, amount = amt,
        )
    }
}
