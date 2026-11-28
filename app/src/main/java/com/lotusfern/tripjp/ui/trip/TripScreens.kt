package com.lotusfern.tripjp.ui.trip

import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lotusfern.tripjp.R
import com.lotusfern.tripjp.data.ReceiptCategory
import com.lotusfern.tripjp.data.ReceiptEntity
import com.lotusfern.tripjp.data.ReceiptItemEntity
import com.lotusfern.tripjp.data.RefundStatus
import com.lotusfern.tripjp.data.TripEntity
import com.lotusfern.tripjp.data.TripTransport
import com.lotusfern.tripjp.tax.TaxFreeJudge
import com.lotusfern.tripjp.tax.TaxFreeRules
import com.lotusfern.tripjp.tax.TaxJudgement
import com.lotusfern.tripjp.tax.TaxStatus
import com.lotusfern.tripjp.ui.theme.LocalTripPalette
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** How a new receipt starts. */
enum class AddMethod { CAMERA, GALLERY, MANUAL }

// ── Trip list ───────────────────────────────────────────────────────────────

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun TripListScreen(
    trips: List<TripEntity>,
    transportFor: (TripEntity) -> TripTransport,
    readOnly: Boolean,
    onBack: () -> Unit,
    onOpen: (TripEntity) -> Unit,
    onNew: () -> Unit,
    onDeleteMany: (List<Long>) -> Unit = {},
    statsFor: (TripEntity) -> TripStats? = { null },
    today: LocalDate = LocalDate.now(),
) {
    val palette = LocalTripPalette.current
    // Long-press a trip to start selecting; then taps toggle. Back or Cancel leaves selection.
    var selected by remember { mutableStateOf<Set<Long>?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val selecting = selected != null
    androidx.activity.compose.BackHandler(enabled = selecting) { selected = null }
    fun toggle(id: Long) {
        val s = selected ?: return
        selected = if (id in s) s - id else s + id
    }
    Column(Modifier.fillMaxSize()) {
        if (selecting) {
            TopBar(stringResource(R.string.trip_selected, selected!!.size), onBack = { selected = null }) {
                TextButton(onClick = { selected = if (selected!!.size == trips.size) emptySet() else trips.map { it.id }.toSet() }) {
                    Text(stringResource(R.string.trip_select_all))
                }
                TextButton(onClick = { confirm = true }, enabled = selected!!.isNotEmpty()) {
                    Text(stringResource(R.string.trip_delete), color = if (selected!!.isNotEmpty()) palette.bad else palette.inkFaint)
                }
            }
        } else {
            TopBar(stringResource(R.string.trips), onBack)
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (trips.isEmpty()) item {
                Text(stringResource(R.string.trip_empty), color = palette.inkSoft, style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 64.dp, horizontal = 16.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            val (active, past) = trips.partition { it.isActive }
            if (active.isNotEmpty()) item { SectionLabel(stringResource(R.string.trip_active)) }
            items(active, key = { it.id }) { t ->
                ActiveTripCard(t, transportFor(t), statsFor(t), today, checked = selected?.contains(t.id),
                    onClick = { if (selecting) toggle(t.id) else onOpen(t) },
                    onLongClick = if (readOnly) null else ({ if (!selecting) selected = setOf(t.id) else toggle(t.id) }))
            }
            if (past.isNotEmpty()) item { SectionLabel(stringResource(R.string.trip_past)) }
            if (past.isNotEmpty()) item {
                ListCard {
                    past.forEachIndexed { i, t ->
                        PastTripRow(t, statsFor(t), checked = selected?.contains(t.id),
                            onClick = { if (selecting) toggle(t.id) else onOpen(t) },
                            onLongClick = if (readOnly) null else ({ if (!selecting) selected = setOf(t.id) else toggle(t.id) }))
                        if (i < past.lastIndex) HorizontalDivider(color = palette.line)
                    }
                }
            }
            if (!readOnly && trips.size > 1 && !selecting) item {
                Text(stringResource(R.string.trip_select_hint), color = palette.inkFaint, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = 4.dp))
            }
        }
        if (!readOnly && !selecting) {
            Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp)) {
                OutlinedButton(onClick = onNew, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(14.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, palette.accent)) {
                    TripIcon(R.drawable.ic_tr_plus, palette.accent, 20)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.trip_new_plus), color = palette.accent, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
    if (confirm) {
        val n = selected?.size ?: 0
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.trip_delete)) },
            text = { Text(stringResource(R.string.trip_delete_many_confirm, n)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    selected?.let { onDeleteMany(it.toList()) }
                    selected = null
                }) { Text(stringResource(R.string.trip_delete), color = palette.bad) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ActiveTripCard(trip: TripEntity, transport: TripTransport, stats: TripStats?, today: LocalDate, checked: Boolean?,
                           onClick: () -> Unit, onLongClick: (() -> Unit)?) {
    val p = LocalTripPalette.current
    val days = (trip.departEpochDay - trip.startEpochDay + 1).toInt().coerceAtLeast(1)
    val day = (today.toEpochDay() - trip.startEpochDay + 1).toInt().coerceIn(1, days)
    Surface(shape = RoundedCornerShape(14.dp), color = if (checked == true) p.bannerChip else p.bannerBg,
        modifier = Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (checked != null) { androidx.compose.material3.Checkbox(checked, { onClick() }); Spacer(Modifier.width(4.dp)) }
                Text(trip.name, Modifier.weight(1f), color = p.bannerInk, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleLarge, maxLines = 2)
                TripIcon(R.drawable.ic_tr_chevron, p.bannerMuted, 18)
            }
            Text("${fmtShort(trip.startEpochDay)} – ${fmtShort(trip.departEpochDay)}" + (trip.departPort?.let { " · " + portLabel(it) } ?: ""),
                color = p.bannerMuted, style = MaterialTheme.typography.bodySmall)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { day / days.toFloat() }, color = p.accent, trackColor = p.bannerChip,
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)), drawStopIndicator = {},
                )
                Row {
                    Text(stringResource(R.string.trip_day_of, day, days), Modifier.weight(1f), color = p.bannerMuted, style = MaterialTheme.typography.labelMedium)
                    departureText(trip, today)?.let { Text(it, color = p.bannerMuted, style = MaterialTheme.typography.labelMedium) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeroStat(stringResource(R.string.trip_spent), yen(stats?.spent ?: 0), Modifier.weight(1f))
                HeroStat(stringResource(R.string.trip_refund_short), yen(stats?.estimate ?: 0), Modifier.weight(1f))
                HeroStat(stringResource(R.string.trip_ic_fares), yen(transport.fares), Modifier.weight(1f))
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun PastTripRow(trip: TripEntity, stats: TripStats?, checked: Boolean?, onClick: () -> Unit, onLongClick: (() -> Unit)?) {
    val p = LocalTripPalette.current
    val start = LocalDate.ofEpochDay(trip.startEpochDay)
    Row(Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (checked != null) androidx.compose.material3.Checkbox(checked, { onClick() })
        Surface(shape = RoundedCornerShape(10.dp), color = p.surface3, modifier = Modifier.size(44.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(start.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()).uppercase(), color = p.inkFaint, fontSize = 10.sp, lineHeight = 11.sp)
                Text(start.year.toString(), color = p.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 16.sp)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(trip.name, color = p.ink, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            Text("${fmtShort(trip.startEpochDay)} – ${fmtShort(trip.endedEpochDay ?: trip.departEpochDay)}" +
                (stats?.let { " · " + stringResource(R.string.trip_receipts_n, it.count) } ?: ""),
                color = p.inkFaint, style = MaterialTheme.typography.bodySmall)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(yen(stats?.spent ?: 0), color = p.ink, fontWeight = FontWeight.Bold)
            if ((stats?.refunded ?: 0) > 0) Text(stringResource(R.string.refunded_amount, yen(stats!!.refunded)), color = p.good, style = MaterialTheme.typography.bodySmall)
        }
    }
}

// ── Create / edit trip ──────────────────────────────────────────────────────

@Composable
fun defaultTripName(start: LocalDate): String =
    stringResource(R.string.trip_default_name, start.month.getDisplayName(TextStyle.FULL, Locale.getDefault()), start.year, start.monthValue)

@Composable
fun TripFormDialog(
    initial: TripEntity?,
    today: LocalDate,
    onDismiss: () -> Unit,
    onSave: (name: String, start: LocalDate, depart: LocalDate, port: String?, reminders: Boolean) -> Unit,
) {
    var start by remember { mutableStateOf(initial?.let { LocalDate.ofEpochDay(it.startEpochDay) } ?: today) }
    var depart by remember { mutableStateOf(initial?.let { LocalDate.ofEpochDay(it.departEpochDay) } ?: today.plusDays(7)) }
    val defaultName = defaultTripName(start)
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var port by remember { mutableStateOf(initial?.departPort) }
    var reminders by remember { mutableStateOf(initial?.remindersOn ?: true) }
    var portMenu by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial == null) R.string.trip_new else R.string.trip_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.required_note), color = LocalTripPalette.current.inkFaint, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(name, { name = it.take(40) }, label = { Text(stringResource(R.string.trip_name)) },
                    placeholder = { Text(defaultName) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                DateField(stringResource(R.string.trip_start) + " *", start) {
                    start = it
                    if (depart.isBefore(it)) depart = it
                }
                DateField(stringResource(R.string.trip_depart) + " *", depart) { depart = if (it.isBefore(start)) start else it }
                Box {
                    OutlinedTextField(portLabel(port), {}, readOnly = true, label = { Text(stringResource(R.string.trip_port)) }, modifier = Modifier.fillMaxWidth())
                    Box(Modifier.matchParentSize().clickable { portMenu = true })
                    DropdownMenu(portMenu, { portMenu = false }) {
                        (listOf<String?>(null) + TaxFreeRules.VJW_AIRPORTS + TaxFreeRules.PORT_OTHER).forEach { p ->
                            DropdownMenuItem(text = { Text(portLabel(p)) }, onClick = { port = p; portMenu = false })
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.trip_reminders), Modifier.weight(1f))
                    Switch(reminders, { reminders = it })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name.ifBlank { defaultName }, start, depart, port, reminders) }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun portLabel(code: String?): String = when (code) {
    null -> stringResource(R.string.trip_port_none)
    TaxFreeRules.PORT_OTHER -> stringResource(R.string.trip_port_other)
    "NRT" -> stringResource(R.string.port_nrt)
    "HND" -> stringResource(R.string.port_hnd)
    "KIX" -> stringResource(R.string.port_kix)
    "NGO" -> stringResource(R.string.port_ngo)
    "FUK" -> stringResource(R.string.port_fuk)
    "CTS" -> stringResource(R.string.port_cts)
    "OKA" -> stringResource(R.string.port_oka)
    else -> code
}

// ── Trip home ───────────────────────────────────────────────────────────────

data class TripStats(
    val count: Int,
    val spent: Int,
    val byCategory: Map<ReceiptCategory, Int>,
    val estimate: Int,
    val refunded: Int,
    val judgements: Map<Long, TaxJudgement>,
)

fun tripStats(receipts: List<ReceiptEntity>, items: List<ReceiptItemEntity>, today: LocalDate): TripStats {
    val j = receipts.associate { r -> r.id to TaxFreeJudge.judge(r, items.filter { it.receiptId == r.id }, receipts, today) }
    return TripStats(
        count = receipts.size,
        spent = receipts.sumOf { it.totalYen },
        byCategory = receipts.groupBy { categoryOf(it.category) }.mapValues { (_, v) -> v.sumOf { it.totalYen } },
        estimate = receipts.filter { refundOf(it.refundStatus) != RefundStatus.REJECTED }.sumOf { j.getValue(it.id).estimateYen },
        refunded = receipts.sumOf { it.refundActualYen ?: 0 },
        judgements = j,
    )
}

@Composable
fun TripHomeScreen(
    trip: TripEntity,
    receipts: List<ReceiptEntity>,
    items: List<ReceiptItemEntity>,
    transport: TripTransport,
    today: LocalDate,
    readOnly: Boolean,
    demo: Boolean,
    onBack: () -> Unit,
    onAdd: (AddMethod) -> Unit,
    onOpenReceipt: (ReceiptEntity) -> Unit,
    onEdit: () -> Unit,
    onEnd: () -> Unit,
    onReopen: () -> Unit,
    onDelete: () -> Unit,
    onChecklist: () -> Unit,
    onSummary: () -> Unit,
    onExport: () -> Unit,
    onUnlock: () -> Unit,
    /** Stored receipt photo, for the list thumbnail (null = no photo / demo). */
    photoOf: (ReceiptEntity) -> java.io.File? = { null },
    onDeleteReceipts: (List<ReceiptEntity>) -> Unit = {},
    /** 0 = receipts & refund, 1 = spending. */
    tab: Int = 0,
    onTab: (Int) -> Unit = {},
    spending: SpendingHost? = null,
) {
    val palette = LocalTripPalette.current
    val stats = remember(receipts, items, today) { tripStats(receipts, items, today) }
    // Store names in the app language under the Japanese name (dictionary / glossary; null when the app is in Japanese).
    val context = androidx.compose.ui.platform.LocalContext.current
    val storeTranslator = remember { com.lotusfern.tripjp.translate.ItemTranslator.forAppLocale(context) }
    androidx.compose.runtime.DisposableEffect(storeTranslator) { onDispose { storeTranslator?.close() } }
    val storeTr: (suspend (String) -> String?)? = if (storeTranslator != null) ({ name: String -> storeTranslator.translateStore(name) }) else null
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val canEdit = !readOnly && trip.isActive
    // Long-press a receipt to select several and delete them (like the trip list).
    var selected by remember { mutableStateOf<Set<Long>?>(null) }
    var confirmMany by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<java.io.File?>(null) }
    /** 0 = all, 1 = may be refundable, 2 = needs a check. */
    var filter by remember { mutableIntStateOf(0) }
    androidx.activity.compose.BackHandler(enabled = selected != null) { selected = null }
    fun toggle(id: Long) { selected = selected?.let { if (id in it) it - id else it + id } }
    fun refundable(j: TaxJudgement) = j.effective == TaxStatus.LIKELY || j.effective == TaxStatus.CHECK
    fun needsCheck(j: TaxJudgement) = j.effective == TaxStatus.CHECK || j.needsCustomsCounter
    val shown = receipts.filter {
        val j = stats.judgements.getValue(it.id)
        when (filter) { 1 -> refundable(j); 2 -> needsCheck(j); else -> true }
    }
    val candidates = receipts.filter { val j = stats.judgements.getValue(it.id); refundable(j) && !j.oldSystem }
    val counterN = candidates.count { stats.judgements.getValue(it.id).needsCustomsCounter }
    val days = (trip.departEpochDay - trip.startEpochDay + 1).toInt().coerceAtLeast(1)
    val dayNo = (today.toEpochDay() - trip.startEpochDay + 1).toInt()

    Column(Modifier.fillMaxSize()) {
        if (selected != null) {
            val sel = selected!!
            TopBar(stringResource(R.string.trip_selected, sel.size), onBack = { selected = null }) {
                TextButton(onClick = { selected = if (sel.size == receipts.size) emptySet() else receipts.map { it.id }.toSet() }) {
                    Text(stringResource(R.string.trip_select_all))
                }
                TextButton(onClick = { confirmMany = true }, enabled = sel.isNotEmpty()) {
                    Text(stringResource(R.string.receipt_delete_short), color = if (sel.isNotEmpty()) palette.bad else palette.inkFaint)
                }
            }
        } else TopBar(trip.name, onBack) {
            if (!demo) {
                Box {
                    IconButton(onClick = { menu = true }) { TripIcon(R.drawable.ic_tr_more_v, palette.inkSoft) }
                    DropdownMenu(menu, { menu = false }) {
                        if (!readOnly) DropdownMenuItem({ Text(stringResource(R.string.trip_edit)) }, { menu = false; onEdit() })
                        DropdownMenuItem({ Text(stringResource(R.string.trip_summary)) }, { menu = false; onSummary() })
                        DropdownMenuItem({ Text(stringResource(R.string.trip_export_csv)) }, { menu = false; onExport() })
                        if (!readOnly) {
                            if (trip.isActive) DropdownMenuItem({ Text(stringResource(R.string.trip_end)) }, { menu = false; onEnd() })
                            else DropdownMenuItem({ Text(stringResource(R.string.trip_reopen)) }, { menu = false; onReopen() })
                            DropdownMenuItem({ Text(stringResource(R.string.trip_delete), color = palette.bad) }, { menu = false; confirmDelete = true })
                        }
                    }
                }
            }
        }
        if (selected == null && spending != null) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp).clip(RoundedCornerShape(12.dp))
                .background(palette.surface).border(1.dp, palette.line, RoundedCornerShape(12.dp)).padding(4.dp)) {
                listOf(R.string.spend_tab_receipts, R.string.spend_tab_spending).forEachIndexed { k, label ->
                    Surface(onClick = { onTab(k) }, shape = RoundedCornerShape(9.dp), color = if (tab == k) palette.accent else Color.Transparent,
                        modifier = Modifier.weight(1f).height(38.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(stringResource(label), color = if (tab == k) palette.bg else palette.inkSoft,
                                fontWeight = if (tab == k) FontWeight.Bold else FontWeight.Normal, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }
                    }
                }
            }
        }
        if (tab == 1 && spending != null && selected == null) {
            SpendingPane(trip, spending, today, canEdit && !demo, onScan = { onAdd(AddMethod.CAMERA) }, modifier = Modifier.weight(1f))
        } else {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (demo) item { Banner(stringResource(R.string.trip_demo_note), palette.accentSoft, palette.ink) }
                item {
                    HeroCard(onClick = onSummary) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val sub = if (trip.isActive && dayNo in 1..days) stringResource(R.string.trip_day_of, dayNo, days) + " · " else ""
                            Text(sub + "${fmtShort(trip.startEpochDay)} – ${fmtShort(trip.endedEpochDay ?: trip.departEpochDay)}",
                                Modifier.weight(1f), color = palette.bannerMuted, style = MaterialTheme.typography.bodySmall)
                            val dep = departureText(trip, today) ?: if (!trip.isActive) stringResource(R.string.trip_status_ended) else null
                            dep?.let {
                                Surface(shape = RoundedCornerShape(50), color = palette.accent) {
                                    Text(it, Modifier.padding(horizontal = 10.dp, vertical = 3.dp), color = palette.bannerBg,
                                        fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                        Column {
                            Text(stringResource(R.string.trip_estimate), color = palette.bannerMuted, style = MaterialTheme.typography.bodySmall)
                            Text("≈ " + yen(stats.estimate), color = palette.bannerInk, fontWeight = FontWeight.ExtraBold, fontSize = 36.sp, lineHeight = 40.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            HeroStat(stringResource(R.string.trip_spent), yen(stats.spent), Modifier.weight(1f))
                            HeroStat(stringResource(R.string.trip_ic_fares), yen(transport.fares), Modifier.weight(1f))
                            HeroStat(stringResource(R.string.trip_receipts_label), receipts.size.toString(), Modifier.weight(1f))
                        }
                    }
                }
                if (trip.isActive) {
                    val daysToDepart = trip.departEpochDay - today.toEpochDay()
                    if (daysToDepart in 0..2 || candidates.isNotEmpty() && daysToDepart in 0..7) item {
                        Surface(onClick = onChecklist, shape = RoundedCornerShape(12.dp), color = palette.surface,
                            border = androidx.compose.foundation.BorderStroke(1.dp, if (daysToDepart in 0..2) palette.accent else palette.line)) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                TripIcon(R.drawable.ic_tr_plane, palette.accent)
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(R.string.checklist), color = palette.ink, fontWeight = FontWeight.SemiBold)
                                    Text(stringResource(R.string.checklist_counts, candidates.size - counterN, counterN), color = palette.inkSoft,
                                        style = MaterialTheme.typography.bodySmall)
                                }
                                TripIcon(R.drawable.ic_tr_chevron, palette.inkFaint, 18)
                            }
                        }
                    }
                    if (daysToDepart < 0 && !readOnly) item {
                        Banner(stringResource(R.string.trip_home_banner), palette.surface3, palette.ink, onEnd)
                    }
                } else if (!readOnly) item {
                    Text(stringResource(R.string.trip_ended_note), color = palette.inkSoft, style = MaterialTheme.typography.bodySmall)
                }
                if (receipts.isNotEmpty()) item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill(stringResource(R.string.filter_all, receipts.size), filter == 0) { filter = 0 }
                        Pill(stringResource(R.string.filter_tax_free, receipts.count { refundable(stats.judgements.getValue(it.id)) }), filter == 1) { filter = 1 }
                        val nCheck = receipts.count { needsCheck(stats.judgements.getValue(it.id)) }
                        if (nCheck > 0) Pill(stringResource(R.string.filter_check, nCheck), filter == 2) { filter = 2 }
                    }
                }
                if (receipts.isEmpty()) item {
                    Text(stringResource(R.string.receipt_empty), color = palette.inkSoft, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 16.dp))
                }
                shown.groupBy { it.purchaseEpochDay }.toSortedMap(compareByDescending { it }).forEach { (day, list) ->
                    item(key = "d$day") {
                        val outside = day < trip.startEpochDay || day > trip.departEpochDay
                        val n = (day - trip.startEpochDay + 1).toInt()
                        val label = fmtShort(day) + if (outside) " · " + stringResource(R.string.receipt_outside_short) else " · " + stringResource(R.string.trip_day_n, n)
                        SectionLabel(label, palette.ink, trailing = yen(list.sumOf { it.totalYen }))
                    }
                    item(key = "l$day") {
                        ListCard {
                            val sorted = list.sortedWith(compareBy({ it.purchaseMinute ?: 0 }, { it.id }))
                            sorted.forEachIndexed { i, r ->
                                val photo = photoOf(r)
                                ReceiptRow(
                                    r, stats.judgements.getValue(r.id), photo, checked = selected?.contains(r.id),
                                    onClick = { if (selected != null) toggle(r.id) else onOpenReceipt(r) },
                                    onLongClick = if (canEdit) ({ if (selected == null) selected = setOf(r.id) else toggle(r.id) }) else null,
                                    onThumb = if (photo != null && selected == null) ({ viewing = photo }) else null,
                                    storeTr = storeTr,
                                )
                                if (i < sorted.lastIndex) HorizontalDivider(color = palette.line)
                            }
                        }
                    }
                }
                item { Text(stringResource(R.string.tax_disclaimer), color = palette.inkFaint, style = MaterialTheme.typography.bodySmall) }
            }
            if (demo) {
                Box(Modifier.fillMaxWidth().padding(16.dp)) {
                    Button(onClick = onUnlock, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(14.dp)) {
                        Text(stringResource(R.string.trip_unlock), fontWeight = FontWeight.Bold)
                    }
                }
            } else if (canEdit && selected == null) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { onAdd(AddMethod.CAMERA) }, modifier = Modifier.weight(1f).height(54.dp), shape = RoundedCornerShape(14.dp),
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.bg)) {
                        TripIcon(R.drawable.ic_tr_camera, palette.bg)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.scan_receipt), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    }
                    SquareIconButton(R.drawable.ic_tr_image, stringResource(R.string.receipt_add_gallery)) { onAdd(AddMethod.GALLERY) }
                    SquareIconButton(R.drawable.ic_tr_edit, stringResource(R.string.receipt_add_manual)) { onAdd(AddMethod.MANUAL) }
                }
            }
        }
    }
    viewing?.let { f -> PhotoViewer(uri = null, file = f, onClose = { viewing = null }) }
    if (confirmMany) {
        val chosen = receipts.filter { selected?.contains(it.id) == true }
        AlertDialog(
            onDismissRequest = { confirmMany = false },
            title = { Text(stringResource(R.string.receipt_delete_short)) },
            text = { Text(stringResource(R.string.receipt_delete_many_confirm, chosen.size)) },
            confirmButton = {
                TextButton(onClick = { confirmMany = false; onDeleteReceipts(chosen); selected = null }) {
                    Text(stringResource(R.string.receipt_delete_short), color = palette.bad)
                }
            },
            dismissButton = { TextButton(onClick = { confirmMany = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.trip_delete)) },
            text = { Text(stringResource(R.string.trip_delete_confirm)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text(stringResource(R.string.trip_delete), color = palette.bad) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Suppress("ProduceStateDoesNotAssignValue") // assigned on every path; lint misreads it
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ReceiptRow(
    r: ReceiptEntity, j: TaxJudgement, photo: java.io.File?, checked: Boolean?,
    onClick: () -> Unit, onLongClick: (() -> Unit)?, onThumb: (() -> Unit)?,
    storeTr: (suspend (String) -> String?)? = null,
) {
    val palette = LocalTripPalette.current
    val storeTranslated by androidx.compose.runtime.produceState<String?>(null, r.storeName, storeTr) {
        val name = r.storeName
        val t = if (name != null && storeTr != null) storeTr(name) else null
        value = if (t != null && t.isNotBlank() && t != name) t else null
    }
    val refundable = (j.effective == TaxStatus.LIKELY || j.effective == TaxStatus.CHECK) && !j.oldSystem
    Row(
        Modifier.fillMaxWidth().background(if (checked == true) palette.accentSoft else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (checked != null) androidx.compose.material3.Checkbox(checked, { onClick() })
        Box(if (onThumb != null) Modifier.clickable(onClick = onThumb) else Modifier) { ReceiptThumb(photo, j.effective, categoryOf(r.category)) }
        Column(Modifier.weight(1f)) {
            Text(r.storeName ?: stringResource(R.string.receipt_no_store), color = palette.ink, fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            storeTranslated?.let {
                Text(it, color = palette.inkSoft, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            val (sub, color) = when {
                j.needsCustomsCounter && refundable -> stringResource(R.string.receipt_counter_short) to palette.bad
                refundable -> (categoryLabel(categoryOf(r.category)) + " · " + statusLabel(j.effective)) to statusColor(j.effective)
                refundOf(r.refundStatus) != RefundStatus.NONE -> refundLabel(refundOf(r.refundStatus)) to palette.inkSoft
                else -> categoryLabel(categoryOf(r.category)) to palette.inkFaint
            }
            Text(sub, color = color, style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(yen(r.totalYen), color = palette.ink, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)
            if (refundable && j.estimateYen > 0) Text(stringResource(R.string.receipt_back, yen(j.estimateYen)), color = palette.accent, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Receipt photo (or the category icon) with the tax-free status dot on its corner. */
@Suppress("ProduceStateDoesNotAssignValue") // value is assigned; lint misreads the let/withContext
@Composable
private fun ReceiptThumb(file: java.io.File?, status: TaxStatus, category: ReceiptCategory) {
    val palette = LocalTripPalette.current
    val bmp by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, file?.path, file?.lastModified()) {
        value = file?.let { f ->
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val b = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeFile(f.path, b)
                    var sample = 1
                    while (maxOf(b.outWidth, b.outHeight) / (sample * 2) >= 160) sample *= 2
                    android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
                }.getOrNull()
            }
        }
    }
    Box(Modifier.size(44.dp)) {
        val shape = RoundedCornerShape(10.dp)
        val img = bmp
        if (img != null) {
            androidx.compose.foundation.Image(img, null, Modifier.matchParentSize().clip(shape), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        } else {
            Box(Modifier.matchParentSize().clip(shape).background(palette.surface3), contentAlignment = Alignment.Center) {
                TripIcon(categoryIcon(category), palette.inkSoft)
            }
        }
        Box(Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-3).dp).background(palette.surface2, androidx.compose.foundation.shape.CircleShape).padding(2.dp)) {
            StatusDot(status)
        }
    }
}

// ── Departure checklist ─────────────────────────────────────────────────────

@Composable
fun ChecklistScreen(
    trip: TripEntity,
    receipts: List<ReceiptEntity>,
    items: List<ReceiptItemEntity>,
    today: LocalDate,
    readOnly: Boolean,
    onBack: () -> Unit,
    onSetStatus: (ReceiptEntity, RefundStatus) -> Unit,
    onOpenReceipt: (ReceiptEntity) -> Unit,
) {
    val palette = LocalTripPalette.current
    val stats = remember(receipts, items, today) { tripStats(receipts, items, today) }
    val candidates = receipts.filter {
        val s = stats.judgements.getValue(it.id).effective
        (s == TaxStatus.LIKELY || s == TaxStatus.CHECK) && !stats.judgements.getValue(it.id).oldSystem
    }
    val (counter, kiosk) = candidates.partition { stats.judgements.getValue(it.id).needsCustomsCounter }
    val done = candidates.count { refundOf(it.refundStatus) != RefundStatus.NONE }
    val total = candidates.sumOf { stats.judgements.getValue(it.id).estimateYen }
    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.checklist), onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                HeroCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                            androidx.compose.material3.CircularProgressIndicator(
                                progress = { if (candidates.isEmpty()) 0f else done / candidates.size.toFloat() },
                                modifier = Modifier.fillMaxSize(), color = palette.accent, trackColor = palette.bannerChip, strokeWidth = 5.dp,
                            )
                            Text("$done/${candidates.size}", color = palette.bannerInk, fontWeight = FontWeight.ExtraBold)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(listOfNotNull(trip.departPort?.let { portLabel(it) }, departureText(trip, today)).joinToString(" · ").ifEmpty { trip.name },
                                color = palette.bannerInk, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.checklist_refund_on, yen(total), candidates.size), color = palette.bannerMuted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            if (trip.departPort in TaxFreeRules.VJW_AIRPORTS) item {
                Banner(stringResource(R.string.checklist_vjw, portLabel(trip.departPort)), palette.accentSoft, palette.accentInk)
            }
            item {
                SectionLabel(stringResource(R.string.checklist_steps_title))
                Spacer(Modifier.height(6.dp))
                ListCard {
                    listOf(R.string.checklist_step1, R.string.checklist_step2, R.string.checklist_step3, R.string.checklist_step4).forEachIndexed { i, s ->
                        Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Surface(shape = androidx.compose.foundation.shape.CircleShape, color = palette.surface3, modifier = Modifier.size(26.dp)) {
                                Box(contentAlignment = Alignment.Center) { Text("${i + 1}", color = palette.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
                            }
                            Text(stringResource(s), color = palette.ink, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            if (candidates.isEmpty()) item {
                Text(stringResource(R.string.checklist_empty), color = palette.inkSoft, style = MaterialTheme.typography.bodyMedium)
            }
            if (kiosk.isNotEmpty()) item {
                SectionLabel(stringResource(R.string.checklist_kiosk), trailing = stringResource(R.string.checklist_tap))
                Spacer(Modifier.height(6.dp))
                ListCard {
                    kiosk.forEachIndexed { i, r ->
                        CheckRow(r, stats.judgements.getValue(r.id), readOnly, onSetStatus, onOpenReceipt)
                        if (i < kiosk.lastIndex) HorizontalDivider(color = palette.line)
                    }
                }
            }
            if (counter.isNotEmpty()) item {
                SectionLabel(stringResource(R.string.checklist_counter), palette.bad)
                Spacer(Modifier.height(6.dp))
                Surface(shape = RoundedCornerShape(14.dp), color = palette.badSoft, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.checklist_counter_note), color = palette.ink, style = MaterialTheme.typography.bodySmall)
                        counter.forEach { r ->
                            Surface(shape = RoundedCornerShape(10.dp), color = palette.surface2) {
                                Box(Modifier.padding(horizontal = 12.dp)) { CheckRow(r, stats.judgements.getValue(r.id), readOnly, onSetStatus, onOpenReceipt) }
                            }
                        }
                    }
                }
            }
            item {
                Text(listOf(R.string.checklist_tip_time, R.string.checklist_tip_receipts, R.string.checklist_tip_high_value).map { stringResource(it) }.joinToString(" ") +
                    " " + stringResource(R.string.tax_disclaimer), color = palette.inkFaint, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun CheckRow(r: ReceiptEntity, j: TaxJudgement, readOnly: Boolean, onSetStatus: (ReceiptEntity, RefundStatus) -> Unit, onOpen: (ReceiptEntity) -> Unit) {
    val p = LocalTripPalette.current
    val done = refundOf(r.refundStatus) != RefundStatus.NONE
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            onClick = { onSetStatus(r, if (done) RefundStatus.NONE else RefundStatus.VERIFIED) }, enabled = !readOnly,
            shape = RoundedCornerShape(8.dp), color = if (done) p.good else Color.Transparent,
            border = if (done) null else androidx.compose.foundation.BorderStroke(2.dp, p.line), modifier = Modifier.size(28.dp),
        ) { if (done) Box(contentAlignment = Alignment.Center) { TripIcon(R.drawable.ic_tr_check, p.bg, 16) } }
        Column(Modifier.weight(1f).clickable { onOpen(r) }) {
            Text(r.storeName ?: stringResource(R.string.receipt_no_store), color = if (done) p.inkFaint else p.ink, fontWeight = FontWeight.SemiBold,
                textDecoration = if (done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null, maxLines = 1)
            Text("${fmtShort(r.purchaseEpochDay)} · ${yen(r.totalYen)}", color = p.inkFaint, style = MaterialTheme.typography.bodySmall)
        }
        Text("≈ " + yen(j.estimateYen), color = if (done) p.good else p.accent, style = MaterialTheme.typography.bodySmall)
    }
}

// ── Summary ─────────────────────────────────────────────────────────────────

@Composable
fun SummaryScreen(
    trip: TripEntity,
    receipts: List<ReceiptEntity>,
    items: List<ReceiptItemEntity>,
    transport: TripTransport,
    today: LocalDate,
    onBack: () -> Unit,
    onExport: () -> Unit,
) {
    val palette = LocalTripPalette.current
    val stats = remember(receipts, items, today) { tripStats(receipts, items, today) }
    val days = (trip.endedEpochDay ?: trip.departEpochDay) - trip.startEpochDay + 1
    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.trip_summary), onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SectionCard(trip.name) {
                    KeyValue(stringResource(R.string.summary_days), days.toString())
                    KeyValue(stringResource(R.string.summary_receipts), receipts.size.toString())
                    KeyValue(stringResource(R.string.trip_spent), yen(stats.spent), strong = true)
                    ReceiptCategory.entries.forEach { c -> stats.byCategory[c]?.let { KeyValue("  " + categoryLabel(c), yen(it)) } }
                }
            }
            item {
                SectionCard(stringResource(R.string.summary_tax_title)) {
                    KeyValue(stringResource(R.string.trip_estimate), yen(stats.estimate))
                    KeyValue(stringResource(R.string.trip_refunded), yen(stats.refunded))
                }
            }
            item {
                SectionCard(stringResource(R.string.summary_ic_title)) {
                    KeyValue(stringResource(R.string.trip_ic_fares), yen(transport.fares))
                    KeyValue(stringResource(R.string.trip_ic_rides), transport.rides.toString())
                    KeyValue(stringResource(R.string.trip_ic_topup), yen(transport.topUp))
                }
            }
            item {
                OutlinedButton(onClick = onExport, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.trip_export_csv)) }
                Text(stringResource(R.string.summary_backup_note), color = palette.inkFaint, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}
