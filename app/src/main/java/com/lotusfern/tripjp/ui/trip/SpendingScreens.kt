package com.lotusfern.tripjp.ui.trip

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lotusfern.tripjp.R
import com.lotusfern.tripjp.data.ExpenseEntity
import com.lotusfern.tripjp.data.PaymentMethod
import com.lotusfern.tripjp.data.ReceiptCategory
import com.lotusfern.tripjp.data.TripEntity
import com.lotusfern.tripjp.trip.Rates
import com.lotusfern.tripjp.trip.SpendEntry
import com.lotusfern.tripjp.trip.SpendSub
import com.lotusfern.tripjp.trip.SpendSummary
import com.lotusfern.tripjp.ui.theme.LocalTripPalette
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

// ── Shared bits ─────────────────────────────────────────────────────────────

/** Category colours: told apart by lightness too (blue / brass / green / coral / violet / grey). */
@Composable
fun categoryColor(c: ReceiptCategory): Color = when (c) {
    ReceiptCategory.SHOPPING -> Color(0xFF7FB3E8)
    ReceiptCategory.FOOD -> LocalTripPalette.current.accent
    ReceiptCategory.TRANSPORT -> Color(0xFF62C48F)
    ReceiptCategory.TICKETS -> Color(0xFFF08A7C)
    ReceiptCategory.LODGING -> Color(0xFFB79CE8)
    ReceiptCategory.OTHER -> Color(0xFF8C9B95)
}

@Composable
fun subLabel(s: SpendSub): String = stringResource(
    when (s) {
        SpendSub.GROCERIES -> R.string.sub_groceries
        SpendSub.DINING -> R.string.sub_dining
        SpendSub.SWEETS -> R.string.sub_sweets
        SpendSub.DRINKS -> R.string.sub_drinks
        SpendSub.ALCOHOL -> R.string.sub_alcohol
        SpendSub.MEDICINE -> R.string.sub_medicine
        SpendSub.BEAUTY -> R.string.sub_beauty
        SpendSub.HOUSEHOLD -> R.string.sub_household
        SpendSub.ELECTRONICS -> R.string.sub_electronics
        SpendSub.FASHION -> R.string.sub_fashion
        SpendSub.SOUVENIR -> R.string.sub_souvenir
        SpendSub.HOBBY -> R.string.sub_hobby
        SpendSub.TOBACCO -> R.string.sub_tobacco
        SpendSub.IC_FARES -> R.string.sub_ic
        SpendSub.OTHER -> R.string.sub_other
    }
)

@Composable
fun paymentLabel(p: PaymentMethod?): String = stringResource(
    when (p) {
        PaymentMethod.CASH -> R.string.pay_cash
        PaymentMethod.CARD -> R.string.pay_card
        PaymentMethod.IC -> R.string.pay_ic
        PaymentMethod.QR -> R.string.pay_qr
        PaymentMethod.OTHER -> R.string.pay_other
        null -> R.string.pay_unknown
    }
)

/** Store-name translator for the app language (null when the app is in Japanese), closed with the screen. */
@Composable
private fun rememberStoreTr(): (suspend (String) -> String?)? {
    val context = LocalContext.current
    val t = remember { com.lotusfern.tripjp.translate.ItemTranslator.forAppLocale(context) }
    androidx.compose.runtime.DisposableEffect(t) { onDispose { t?.close() } }
    return if (t != null) ({ name: String -> t.translateStore(name) }) else null
}

/** Translated store name, or null (same as the receipt list). */
@Suppress("ProduceStateDoesNotAssignValue") // assigned on every path; lint misreads it
@Composable
private fun storeTranslation(name: String?, tr: (suspend (String) -> String?)?): String? {
    val v by produceState<String?>(null, name, tr) {
        val t = if (name != null && tr != null) tr(name) else null
        value = if (t != null && t.isNotBlank() && t != name) t else null
    }
    return v
}

/** Rates, re-read after a refresh ([version] bumps). */
@Composable
private fun rememberRates(): Pair<Rates, Int> {
    val context = LocalContext.current
    val rates = remember { Rates.get(context) }
    var version by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { if (rates.refresh()) version++ }
    return rates to version
}

/** "≈ HK$3,928", or null when there is no rate yet (or the home currency is yen). */
private fun approx(rates: Rates, yen: Int, day: Long? = null): String? {
    if (rates.home == "JPY") return null
    return rates.toHome(yen, day)?.let { "≈ " + Rates.format(it, rates.home) }
}

@Composable
private fun Bar(fraction: Float, color: Color, track: Color = LocalTripPalette.current.surface3, height: Int = 6) {
    Box(Modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape(50)).background(track)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(50)).background(color))
    }
}

@Composable
private fun ChoiceChip(text: String, selected: Boolean, onClick: () -> Unit) = Pill(text, selected, onClick)

// ── Spending tab on the trip home ───────────────────────────────────────────

/** What the trip home needs for its spending tab. */
class SpendingHost(
    val summary: SpendSummary,
    val onAddExpense: () -> Unit,
    val onOpenEntry: (SpendEntry) -> Unit,
    val onOpenCategory: (ReceiptCategory) -> Unit,
    val onBudget: () -> Unit,
    val onConvert: () -> Unit,
)

@Composable
fun SpendingPane(trip: TripEntity, host: SpendingHost, today: LocalDate, canEdit: Boolean, onScan: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalTripPalette.current
    val s = host.summary
    val (rates, ver) = rememberRates()
    val storeTr = rememberStoreTr()
    val todayDay = today.toEpochDay()
    val budget = trip.budgetYen
    Column(modifier) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "hero$ver") {
                HeroCard(onClick = host.onBudget) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val dayNo = (todayDay - trip.startEpochDay + 1).toInt()
                        val sub = if (trip.isActive && dayNo in 1..s.days) stringResource(R.string.trip_day_of, dayNo, s.days) + " · " else ""
                        Text(sub + "${fmtShort(s.firstDay)} – ${fmtShort(s.lastDay)}", Modifier.weight(1f), color = p.bannerMuted,
                            style = MaterialTheme.typography.bodySmall)
                        Surface(shape = RoundedCornerShape(50), color = p.accent) {
                            val t = if (budget != null && budget > 0) stringResource(R.string.spend_budget_pct, s.totalYen * 100 / budget)
                                else stringResource(R.string.spend_no_budget)
                            Text(t, Modifier.padding(horizontal = 10.dp, vertical = 3.dp), color = p.bannerBg, fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Row(verticalAlignment = Alignment.Bottom) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.spend_spent), color = p.bannerMuted, style = MaterialTheme.typography.bodySmall)
                            Text(yen(s.totalYen), color = p.bannerInk, fontWeight = FontWeight.ExtraBold, fontSize = 36.sp, lineHeight = 40.sp)
                            approx(rates, s.totalYen)?.let { Text(it, color = p.bannerMuted, style = MaterialTheme.typography.bodyMedium) }
                        }
                        if (budget != null && budget > 0) Column(horizontalAlignment = Alignment.End) {
                            Text(stringResource(R.string.spend_budget_of, yen(budget)), color = p.bannerMuted, style = MaterialTheme.typography.bodySmall)
                            val left = budget - s.totalYen
                            Text(if (left >= 0) stringResource(R.string.spend_left, yen(left)) else stringResource(R.string.spend_over, yen(-left)),
                                color = if (left >= 0) p.bannerMuted else Color(0xFFF08A7C), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (budget != null && budget > 0) Bar(s.totalYen.toFloat() / budget, p.accent, p.bannerChip, 8)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HeroStat(stringResource(R.string.spend_today), yen(s.spentOn(todayDay)), Modifier.weight(1f))
                        HeroStat(stringResource(R.string.spend_daily_avg), yen(s.dailyAverage(todayDay)), Modifier.weight(1f))
                        val left = s.daysLeft(todayDay)
                        if (budget != null && budget > 0 && left > 0)
                            HeroStat(stringResource(R.string.spend_per_day_left), yen(((budget - s.totalYen) / left).coerceAtLeast(0)), Modifier.weight(1f))
                        else HeroStat(stringResource(R.string.trip_ic_fares), yen(s.bySub[ReceiptCategory.TRANSPORT]?.get(SpendSub.IC_FARES) ?: 0), Modifier.weight(1f))
                    }
                    if (s.refundedYen > 0) Text(stringResource(R.string.spend_refunds, yen(s.refundedYen)), color = p.bannerMuted,
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            if (s.totalYen == 0 && s.entries.isEmpty()) item {
                Text(stringResource(R.string.spend_empty), color = p.inkSoft, modifier = Modifier.padding(vertical = 8.dp))
            }
            val cats = s.byCategory.filterValues { it != 0 }.entries.sortedByDescending { it.value }
            if (cats.isNotEmpty()) {
                item { SectionLabel(stringResource(R.string.spend_categories), p.ink, trailing = stringResource(R.string.spend_auto_note)) }
                item {
                    val gross = cats.sumOf { it.value }.coerceAtLeast(1)
                    ListCard {
                        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp).height(12.dp).clip(RoundedCornerShape(50)),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            cats.filter { it.value > 0 }.forEach { (c, v) -> Box(Modifier.weight(v.toFloat()).fillMaxHeight().background(categoryColor(c))) }
                        }
                        cats.forEachIndexed { i, (c, v) ->
                            Row(Modifier.fillMaxWidth().clickable { host.onOpenCategory(c) }.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Surface(shape = RoundedCornerShape(10.dp), color = categoryColor(c).copy(alpha = 0.18f), modifier = Modifier.size(36.dp)) {
                                    Box(contentAlignment = Alignment.Center) { TripIcon(categoryIcon(c), categoryColor(c), 20) }
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(categoryLabel(c), color = p.ink, fontWeight = FontWeight.SemiBold)
                                    val subs = s.bySub[c].orEmpty().filterValues { it > 0 }.entries.sortedByDescending { it.value }.take(3)
                                    SubSummary(subs.map { it.key to it.value })
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(yen(v), color = p.ink, fontWeight = FontWeight.Bold)
                                    Text("${v * 100 / gross}%", color = p.inkFaint, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            if (i < cats.lastIndex) HorizontalDivider(color = p.line)
                        }
                    }
                }
            }
            if (s.byDay.isNotEmpty()) {
                val perDay = budget?.takeIf { it > 0 }?.let { it / s.days }
                item { SectionLabel(stringResource(R.string.spend_daily), p.ink, trailing = perDay?.let { stringResource(R.string.spend_daily_line, yen(it)) }) }
                item { DailyBars(s, perDay, todayDay) }
            }
            val pays = s.byPayment.filterValues { it != 0 }.entries.sortedByDescending { it.value }
            if (pays.isNotEmpty()) {
                item { SectionLabel(stringResource(R.string.spend_payment), p.ink) }
                item {
                    ListCard {
                        pays.forEachIndexed { i, (m, v) ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 11.dp)) {
                                Text(paymentLabel(m), Modifier.weight(1f), color = if (m == null) p.inkSoft else p.ink)
                                Text(yen(v), color = p.ink, fontWeight = FontWeight.SemiBold)
                            }
                            if (i < pays.lastIndex) HorizontalDivider(color = p.line)
                        }
                    }
                }
            }
            s.entries.groupBy { it.epochDay }.toSortedMap(compareByDescending { it }).forEach { (day, list) ->
                item(key = "sd$day") {
                    val label = if (day == todayDay) stringResource(R.string.spend_today) else fmtShort(day)
                    SectionLabel(label, p.ink, trailing = yen(list.sumOf { it.amountYen }))
                }
                item(key = "sl$day") {
                    ListCard {
                        // IC fares of a day as one row (a day can have many rides).
                        val fares = list.filter { it.kind == SpendEntry.Kind.IC }
                        val rows = list.filter { it.kind != SpendEntry.Kind.IC }
                        rows.forEachIndexed { i, e ->
                            EntryRow(e, canEdit || e.kind == SpendEntry.Kind.RECEIPT, storeTr) { host.onOpenEntry(e) }
                            if (i < rows.lastIndex || fares.isNotEmpty()) HorizontalDivider(color = p.line)
                        }
                        if (fares.isNotEmpty()) FaresRow(fares)
                    }
                }
            }
        }
        if (canEdit) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = host.onAddExpense, modifier = Modifier.weight(1f).height(54.dp), shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.bg)) {
                    TripIcon(R.drawable.ic_tr_plus, p.bg)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.spend_add), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                }
                SquareIconButton(R.drawable.ic_tr_camera, stringResource(R.string.scan_receipt), onClick = onScan)
                // No rate yet (never online, none typed): the converter is off.
                SquareIconButton(R.drawable.ic_tr_exchange, stringResource(R.string.convert_title), enabled = ver >= 0 && rates.hasRate(), onClick = host.onConvert)
            }
        }
    }
}

@Composable
private fun SubSummary(subs: List<Pair<SpendSub, Int>>) {
    if (subs.isEmpty()) return
    val text = subs.map { (k, v) -> subLabel(k) + " " + yen(v) }.joinToString(" · ")
    Text(text, color = LocalTripPalette.current.inkFaint, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun DailyBars(s: SpendSummary, perDay: Int?, todayDay: Long) {
    val p = LocalTripPalette.current
    val days = (s.firstDay..s.lastDay).toList().takeLast(14)
    val max = (days.maxOf { s.spentOn(it) }.coerceAtLeast(perDay ?: 0)).coerceAtLeast(1)
    val over = perDay != null && s.spentOn(todayDay) > perDay
    ListCard {
        Box(Modifier.fillMaxWidth().padding(top = 16.dp).height(130.dp)) {
            if (perDay != null) {
                val f = perDay.toFloat() / max
                Column(Modifier.fillMaxSize()) {
                    Spacer(Modifier.weight((1f - f * 0.85f).coerceAtLeast(0.01f)))
                    HorizontalDivider(color = p.inkFaint, thickness = 1.dp)
                    Spacer(Modifier.weight((f * 0.85f).coerceAtLeast(0.01f)))
                }
            }
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                days.forEach { d ->
                    val v = s.spentOn(d)
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (days.size <= 7) Text(if (v > 0) shortYen(v) else "—", color = if (d == todayDay && over) Color(0xFFF08A7C) else p.inkSoft,
                            fontSize = 10.sp, maxLines = 1)
                        val h = if (v > 0) (v.toFloat() / max * 0.85f) else 0.02f
                        Box(Modifier.fillMaxWidth().height((110 * h).dp.coerceAtLeast(3.dp)).clip(RoundedCornerShape(6.dp, 6.dp, 2.dp, 2.dp))
                            .background(if (d == todayDay) p.accent else p.bannerChip))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            days.forEach { d ->
                Text(if (d == todayDay) stringResource(R.string.spend_today) else LocalDate.ofEpochDay(d).let { "${it.monthValue}/${it.dayOfMonth}" },
                    Modifier.weight(1f), color = if (d == todayDay) p.ink else p.inkFaint, fontSize = 11.sp, maxLines = 1,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        if (over) Text(stringResource(R.string.spend_today_over, yen(s.spentOn(todayDay) - perDay!!)), color = Color(0xFFF08A7C),
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 10.dp))
    }
}

private fun shortYen(v: Int): String = if (v >= 10_000) "¥" + String.format(java.util.Locale.US, "%.1fk", v / 1000.0) else yen(v)

@Composable
private fun EntryRow(e: SpendEntry, enabled: Boolean, storeTr: (suspend (String) -> String?)? = null, onClick: () -> Unit) {
    val p = LocalTripPalette.current
    val translated = storeTranslation(if (e.kind == SpendEntry.Kind.RECEIPT) e.title else null, storeTr)
    Row(Modifier.fillMaxWidth().let { if (enabled) it.clickable(onClick = onClick) else it }.padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(e.title?.takeIf { it.isNotBlank() } ?: categoryLabel(e.category), color = p.ink, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (e.kind == SpendEntry.Kind.EXPENSE) Tag(stringResource(R.string.spend_manual), p.inkSoft, p.line)
            }
            translated?.let { Text(it, color = p.inkSoft, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            val parts = listOfNotNull(e.minute?.let { "%02d:%02d".format(it / 60, it % 60) }, categoryLabel(e.category), e.payment?.let { paymentLabel(it) })
            Text(parts.joinToString(" · "), color = p.inkFaint, style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
        Text(yen(e.amountYen), color = p.ink, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun FaresRow(fares: List<SpendEntry>) {
    val p = LocalTripPalette.current
    val train = fares.filter { !it.bus }
    val bus = fares.filter { it.bus }
    Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.sub_ic), color = p.ink, fontWeight = FontWeight.SemiBold)
                Tag(stringResource(R.string.spend_ic_auto), Color(0xFF62C48F), Color(0xFF2F5E45))
            }
            val parts = listOfNotNull(
                train.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.spend_ic_train, it.size) },
                bus.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.spend_ic_bus, it.size) },
            )
            Text(parts.joinToString(" · "), color = p.inkFaint, style = MaterialTheme.typography.bodySmall)
        }
        Text(yen(fares.sumOf { it.amountYen }), color = p.ink, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Tag(text: String, ink: Color, line: Color) {
    Surface(shape = RoundedCornerShape(50), color = Color.Transparent, border = BorderStroke(1.dp, line)) {
        Text(text, Modifier.padding(horizontal = 7.dp, vertical = 1.dp), color = ink, fontSize = 11.sp, maxLines = 1)
    }
}

// ── Category detail ─────────────────────────────────────────────────────────

@Suppress("ProduceStateDoesNotAssignValue") // assigned in every path; lint misreads it inside the loop
@Composable
fun SpendCategoryScreen(
    trip: TripEntity, s: SpendSummary, category: ReceiptCategory, onBack: () -> Unit, onOpenReceipt: (Long) -> Unit,
    onOpenEntry: (SpendEntry) -> Unit,
) {
    val p = LocalTripPalette.current
    val (rates, ver) = rememberRates()
    val context = LocalContext.current
    val translator = remember { com.lotusfern.tripjp.translate.ItemTranslator.forAppLocale(context) }
    androidx.compose.runtime.DisposableEffect(translator) { onDispose { translator?.close() } }
    val storeTr: (suspend (String) -> String?)? = if (translator != null) ({ name: String -> translator.translateStore(name) }) else null
    val total = s.byCategory[category] ?: 0
    val gross = s.byCategory.values.sum().coerceAtLeast(1)
    val budget = trip.categoryBudget(category)
    val subs = s.bySub[category].orEmpty().filterValues { it != 0 }.entries.sortedByDescending { it.value }
    val lines = s.lines.filter { it.category == category }
    val linesReceipts = lines.map { it.receiptId }.toSet()
    // Receipts without goods lines, hand entries and fares in this category.
    val whole = s.entries.filter { it.category == category && !(it.kind == SpendEntry.Kind.RECEIPT && it.id in linesReceipts) && it.kind != SpendEntry.Kind.IC }
    Column(Modifier.fillMaxSize()) {
        TopBar(categoryLabel(category), onBack)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "h$ver") {
                HeroCard {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Column(Modifier.weight(1f)) {
                            Text(categoryLabel(category), color = p.bannerMuted, style = MaterialTheme.typography.bodySmall)
                            Text(yen(total), color = p.bannerInk, fontWeight = FontWeight.ExtraBold, fontSize = 34.sp, lineHeight = 38.sp)
                            Text(listOfNotNull(approx(rates, total), "${total * 100 / gross}%").joinToString(" · "), color = p.bannerMuted,
                                style = MaterialTheme.typography.bodyMedium)
                        }
                        if (budget != null) Column(horizontalAlignment = Alignment.End) {
                            Text(stringResource(R.string.spend_budget_of, yen(budget)), color = p.bannerMuted, style = MaterialTheme.typography.bodySmall)
                            val left = budget - total
                            Text(if (left >= 0) stringResource(R.string.spend_left, yen(left)) else stringResource(R.string.spend_over, yen(-left)),
                                color = if (left >= 0) p.bannerMuted else Color(0xFFF08A7C), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (budget != null) Bar(total.toFloat() / budget, p.accent, p.bannerChip, 8)
                }
            }
            if (subs.size > 1 || subs.firstOrNull()?.key != SpendSub.OTHER) {
                item { SectionLabel(stringResource(R.string.spend_breakdown), p.ink) }
                item {
                    ListCard {
                        subs.forEach { (k, v) ->
                            Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row { Text(subLabel(k), Modifier.weight(1f), color = p.ink); Text(yen(v), color = p.ink, fontWeight = FontWeight.SemiBold) }
                                Bar(v.toFloat() / total.coerceAtLeast(1), categoryColor(category))
                            }
                        }
                    }
                }
            }
            if (lines.isNotEmpty()) {
                item { SectionLabel(stringResource(R.string.spend_goods), p.ink, trailing = stringResource(R.string.spend_goods_hint)) }
                item {
                    ListCard {
                        lines.take(60).forEachIndexed { i, l ->
                            val storeName = storeTranslation(l.store, storeTr) ?: l.store
                            val tr by produceState<String?>(null, l.name) {
                                val t = translator?.translate(l.name)
                                value = if (t != l.name) t else null
                            }
                            Row(Modifier.fillMaxWidth().clickable { onOpenReceipt(l.receiptId) }.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text((tr ?: l.name) + if (l.quantity > 1) " ×${l.quantity}" else "", color = p.ink, fontWeight = FontWeight.SemiBold,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(listOfNotNull(if (tr != null) l.name else null, storeName, fmtShort(l.epochDay)).joinToString(" · "),
                                        color = p.inkFaint, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Tag(subLabel(l.sub), if (l.known) p.accent else p.inkSoft, if (l.known) p.accentSoft else p.line)
                                Text(yen(l.amountYen), color = p.ink, fontWeight = FontWeight.Bold)
                            }
                            if (i < minOf(lines.size, 60) - 1) HorizontalDivider(color = p.line)
                        }
                    }
                }
            }
            if (whole.isNotEmpty()) {
                item { SectionLabel(stringResource(R.string.spend_whole_receipts), p.ink) }
                item {
                    ListCard {
                        whole.forEachIndexed { i, e ->
                            EntryRow(e, true, storeTr) { onOpenEntry(e) }
                            if (i < whole.lastIndex) HorizontalDivider(color = p.line)
                        }
                    }
                }
            }
            item { Text(stringResource(R.string.spend_split_note), color = p.inkFaint, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

// ── Add / edit an expense ───────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExpenseEditorScreen(
    trip: TripEntity, existing: ExpenseEntity?, today: LocalDate, onCancel: () -> Unit, onSave: (ExpenseEntity) -> Unit, onDelete: (ExpenseEntity) -> Unit,
) {
    val p = LocalTripPalette.current
    val (rates, _) = rememberRates()
    var amount by rememberSaveable { mutableStateOf(existing?.amountYen?.toString() ?: "") }
    var inHome by rememberSaveable { mutableStateOf(false) }
    var category by rememberSaveable { mutableStateOf(existing?.category ?: ReceiptCategory.OTHER.name) }
    var payment by rememberSaveable { mutableStateOf(existing?.payment ?: PaymentMethod.CASH.name) }
    var note by rememberSaveable { mutableStateOf(existing?.note ?: "") }
    val firstDay = trip.startEpochDay
    val lastDay = maxOf(trip.lastEpochDay, today.toEpochDay())
    var day by rememberSaveable { mutableStateOf(existing?.epochDay ?: today.toEpochDay().coerceIn(firstDay, lastDay)) }
    val nowMinute = LocalTime.now(ZoneId.of("Asia/Tokyo")).let { it.hour * 60 + it.minute }
    var time by rememberSaveable { mutableStateOf((existing?.minute ?: if (existing == null) nowMinute else null)?.let { "%02d:%02d".format(it / 60, it % 60) } ?: "") }
    var confirmDelete by remember { mutableStateOf(false) }
    val home = rates.home
    val rate = rates.yenPer(home, day)
    val typed = amount.replace(",", "").toDoubleOrNull()
    val yenValue: Int? = typed?.let { if (inHome && rate != null) Math.round(it * rate).toInt() else Math.round(it).toInt() }?.takeIf { it != 0 }
    fun minuteOf(s: String): Int? = Regex("""^(\d{1,2})[:：](\d{2})$""").find(s.trim())?.let {
        val h = it.groupValues[1].toInt(); val m = it.groupValues[2].toInt(); if (h in 0..23 && m in 0..59) h * 60 + m else null
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(if (existing == null) R.string.expense_title else R.string.expense_edit), onCancel) {
            if (existing != null) TextButton(onClick = { confirmDelete = true }) { Text(stringResource(R.string.expense_delete), color = p.bad) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Surface(shape = RoundedCornerShape(14.dp), color = p.surface2, border = BorderStroke(1.dp, p.line)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(amount, { amount = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(12) }, Modifier.weight(1f),
                            singleLine = true, label = { Text(stringResource(R.string.expense_amount)) },
                            prefix = { Text(if (inHome) Rates.symbol(home) else "¥") },
                            textStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                        if (home != "JPY" && rate != null) {
                            Spacer(Modifier.width(10.dp))
                            Row(Modifier.clip(RoundedCornerShape(10.dp)).background(p.surface).padding(3.dp)) {
                                listOf(false to "¥", true to Rates.symbol(home)).forEach { (h, label) ->
                                    Surface(onClick = { inHome = h }, shape = RoundedCornerShape(8.dp), color = if (inHome == h) p.accent else Color.Transparent) {
                                        Text(label, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), color = if (inHome == h) p.bg else p.inkSoft,
                                            fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                    val other = when {
                        yenValue == null -> null
                        inHome -> yen(yenValue)
                        else -> approx(rates, yenValue, day)
                    }
                    other?.let { Text(if (inHome) "= $it" else it, color = p.inkSoft) }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.expense_category), color = p.inkSoft, style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReceiptCategory.entries.forEach { c -> ChoiceChip(categoryLabel(c), category == c.name) { category = c.name } }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.expense_payment), color = p.inkSoft, style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaymentMethod.entries.forEach { m -> ChoiceChip(paymentLabel(m), payment == m.name) { payment = m.name } }
                }
            }
            OutlinedTextField(note, { note = it.take(60) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.expense_note)) })
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.expense_day), color = p.inkSoft, style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    (firstDay..lastDay).toList().takeLast(21).forEach { d ->
                        ChoiceChip(if (d == today.toEpochDay()) stringResource(R.string.spend_today) else fmtShort(d), day == d) { day = d }
                    }
                }
            }
            OutlinedTextField(time, { time = it.take(5) }, Modifier.width(140.dp), singleLine = true, label = { Text(stringResource(R.string.expense_time)) },
                isError = time.isNotBlank() && minuteOf(time) == null, placeholder = { Text("18:30") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            Spacer(Modifier.height(8.dp))
        }
        Box(Modifier.fillMaxWidth().padding(16.dp)) {
            Button(
                onClick = {
                    val v = yenValue ?: return@Button
                    onSave(ExpenseEntity(id = existing?.id ?: 0, tripId = trip.id, epochDay = day, minute = minuteOf(time), amountYen = v,
                        category = category, payment = payment, note = note.trim().ifEmpty { null }, createdAtMillis = existing?.createdAtMillis ?: System.currentTimeMillis()))
                },
                enabled = yenValue != null, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.bg),
            ) { Text(stringResource(R.string.save), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium) }
        }
    }
    if (confirmDelete && existing != null) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(stringResource(R.string.expense_delete)) },
        confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete(existing) }) { Text(stringResource(R.string.expense_delete), color = p.bad) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

// ── Budget & exchange rate ──────────────────────────────────────────────────

@Composable
fun BudgetScreen(trip: TripEntity, readOnly: Boolean, onBack: () -> Unit, onSave: (TripEntity) -> Unit, onConvert: () -> Unit) {
    val p = LocalTripPalette.current
    val context = LocalContext.current
    val rates = remember { Rates.get(context) }
    var ver by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    var updating by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { updating = true; if (rates.refresh()) ver++; updating = false }
    var edited by remember(trip.id) { mutableStateOf(trip) }
    var budgetText by remember(trip.id) { mutableStateOf(trip.budgetYen?.toString() ?: "") }
    val catText = remember(trip.id) { ReceiptCategory.entries.associateWith { mutableStateOf(trip.categoryBudget(it)?.toString() ?: "") } }
    var picking by remember { mutableStateOf(false) }
    var manualOpen by remember { mutableStateOf(false) }
    val uri = LocalUriHandler.current
    fun save() {
        var t = edited.copy(budgetYen = budgetText.toIntOrNull()?.takeIf { it > 0 })
        ReceiptCategory.entries.forEach { c -> t = t.withCategoryBudget(c, catText.getValue(c).value.toIntOrNull()) }
        onSave(t)
    }
    androidx.activity.compose.BackHandler { if (!readOnly) save(); onBack() }
    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.spend_budget_title), { if (!readOnly) save(); onBack() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionLabel(stringResource(R.string.budget_section), p.ink)
            ListCard {
                BudgetField(stringResource(R.string.budget_trip), budgetText, !readOnly) { budgetText = it }
                HorizontalDivider(color = p.line)
                val days = (trip.lastEpochDay - trip.startEpochDay + 1).toInt().coerceAtLeast(1)
                Row(Modifier.fillMaxWidth().padding(vertical = 13.dp)) {
                    Text(stringResource(R.string.budget_daily_auto), Modifier.weight(1f), color = p.inkSoft)
                    Text(budgetText.toIntOrNull()?.let { yen(it / days) } ?: "—", color = p.ink)
                }
                ReceiptCategory.entries.forEach { c ->
                    HorizontalDivider(color = p.line)
                    BudgetField(stringResource(R.string.budget_category_opt, categoryLabel(c)), catText.getValue(c).value, !readOnly) { catText.getValue(c).value = it }
                }
            }
            ListCard {
                SwitchRow(stringResource(R.string.budget_ic_auto), stringResource(R.string.budget_ic_auto_sub), edited.icAuto, !readOnly) { edited = edited.copy(icAuto = it) }
                HorizontalDivider(color = p.line)
                SwitchRow(stringResource(R.string.budget_refund_offset), stringResource(R.string.budget_refund_offset_sub), edited.refundOffset, !readOnly) {
                    edited = edited.copy(refundOffset = it)
                }
            }
            SectionLabel(stringResource(R.string.home_currency), p.ink)
            Keyed(ver) {
                Surface(onClick = { picking = true }, shape = RoundedCornerShape(12.dp), color = p.surface2, border = BorderStroke(1.dp, p.line)) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${rates.home} · ${Rates.name(rates.home)}", Modifier.weight(1f), color = p.ink, fontWeight = FontWeight.SemiBold)
                        TripIcon(R.drawable.ic_tr_chevron, p.inkFaint, 18)
                    }
                }
                ListCard {
                    Column(Modifier.padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val r = rates.yenPer(rates.home)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.rate), Modifier.weight(1f), color = p.inkSoft)
                            Text(r?.let { rateText(rates.home, it) } ?: "—", color = p.ink, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        }
                        val manual = rates.manual(rates.home) != null
                        Text(
                            when {
                                manual -> stringResource(R.string.rate_manual)
                                rates.updatedAtMillis != null -> stringResource(R.string.rate_updated,
                                    android.text.format.DateUtils.getRelativeTimeSpanString(rates.updatedAtMillis!!).toString())
                                else -> stringResource(R.string.rate_none)
                            },
                            color = if (manual || rates.updatedAtMillis != null) Color(0xFF62C48F) else p.bad, style = MaterialTheme.typography.bodySmall,
                        )
                        Text(stringResource(R.string.rate_note), color = p.inkFaint, style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { scope.launch { updating = true; if (rates.refresh(force = true)) ver++; updating = false } }, enabled = !updating,
                                modifier = Modifier.weight(1f)) { Text(stringResource(R.string.rate_update_now)) }
                            if (manual) TextButton(onClick = { rates.setManual(rates.home, null); ver++ }, modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.rate_use_auto))
                            } else TextButton(onClick = { manualOpen = true }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.rate_enter)) }
                        }
                        Text(stringResource(R.string.rate_source), color = p.inkFaint, style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.clickable { uri.openUri(Rates.ATTRIBUTION_URL) })
                    }
                }
            }
            val canConvert = ver >= 0 && rates.hasRate()
            Surface(onClick = onConvert, enabled = canConvert, shape = RoundedCornerShape(12.dp), color = p.surface,
                border = BorderStroke(1.dp, if (canConvert) p.accent else p.line), modifier = Modifier.alpha(if (canConvert) 1f else 0.5f)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TripIcon(R.drawable.ic_tr_exchange, if (canConvert) p.accent else p.inkFaint)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.convert_title), color = p.ink, fontWeight = FontWeight.SemiBold)
                        Text(stringResource(if (canConvert) R.string.convert_open_sub else R.string.rate_none), color = p.inkSoft,
                            style = MaterialTheme.typography.bodySmall)
                    }
                    TripIcon(R.drawable.ic_tr_chevron, p.inkFaint, 18)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (picking) CurrencyPicker(rates, rates.home, onDismiss = { picking = false }) { rates.home = it; picking = false; ver++ }
    if (manualOpen) {
        var t by remember { mutableStateOf(rates.yenPer(rates.home)?.let { String.format(java.util.Locale.US, "%.4f", it) } ?: "") }
        AlertDialog(
            onDismissRequest = { manualOpen = false },
            title = { Text(stringResource(R.string.rate_enter)) },
            text = {
                OutlinedTextField(t, { t = it.filter { c -> c.isDigit() || c == '.' }.take(10) }, singleLine = true,
                    label = { Text("¥ / 1 ${rates.home}") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            },
            confirmButton = { TextButton(onClick = { t.toDoubleOrNull()?.let { rates.setManual(rates.home, it) }; manualOpen = false; ver++ }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton(onClick = { manualOpen = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Keyed(v: Int, content: @Composable () -> Unit) = androidx.compose.runtime.key(v) { content() }

private fun rateText(cur: String, yenPer: Double): String =
    if (yenPer >= 1) "1 $cur = ¥" + String.format(java.util.Locale.US, "%,.2f", yenPer)
    else "100 $cur = ¥" + String.format(java.util.Locale.US, "%,.2f", yenPer * 100)

@Composable
private fun BudgetField(label: String, value: String, enabled: Boolean, onChange: (String) -> Unit) {
    val p = LocalTripPalette.current
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = p.inkSoft)
        OutlinedTextField(value, { onChange(it.filter(Char::isDigit).take(9)) }, Modifier.width(150.dp), enabled = enabled, singleLine = true,
            prefix = { Text("¥") }, placeholder = { Text("—") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    }
}

@Composable
private fun SwitchRow(title: String, sub: String, on: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalTripPalette.current
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, color = p.ink)
            Text(sub, color = p.inkFaint, style = MaterialTheme.typography.bodySmall)
        }
        Switch(on, onChange, enabled = enabled, colors = SwitchDefaults.colors(checkedTrackColor = p.accent, checkedThumbColor = p.bg))
    }
}

@Composable
private fun CurrencyPicker(rates: Rates, current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val p = LocalTripPalette.current
    val list = remember { rates.available() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.choose_currency)) },
        text = {
            LazyColumn(Modifier.height(420.dp)) {
                items(list) { c ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(c) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(c, Modifier.width(56.dp), color = if (c == current) p.accent else p.ink, fontWeight = FontWeight.Bold)
                        Text(Rates.name(c), color = if (c == current) p.accent else p.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// ── Converter ───────────────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConvertScreen(todaySpent: Int?, onBack: () -> Unit) {
    val p = LocalTripPalette.current
    val (rates, ver) = rememberRates()
    var amount by rememberSaveable { mutableStateOf("10000") }
    var fromYen by rememberSaveable { mutableStateOf(true) }
    var cur by rememberSaveable { mutableStateOf(rates.home.takeIf { it != "JPY" } ?: "USD") }
    var picking by remember { mutableStateOf(false) }
    val rate = remember(cur, ver) { rates.yenPer(cur) }
    val n = amount.replace(",", "").toDoubleOrNull() ?: 0.0
    val result = rate?.let { if (fromYen) Rates.format(n / it, cur) else yen(Math.round(n * it).toInt()) }
    val quick = remember(ver) { (listOf(rates.home) + Rates.COMMON).filter { it != "JPY" }.distinct().take(11) }
    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.convert_title), onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            HeroCard {
                Text(if (fromYen) "JPY · ${Rates.name("JPY")}" else "$cur · ${Rates.name(cur)}", color = p.bannerMuted, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(amount, { amount = it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(12) }, Modifier.fillMaxWidth(),
                    singleLine = true, prefix = { Text(if (fromYen) "¥" else Rates.symbol(cur), color = p.bannerInk) },
                    textStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, color = p.bannerInk),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HorizontalDivider(Modifier.weight(1f), color = p.bannerChip)
                    Surface(onClick = { fromYen = !fromYen }, shape = RoundedCornerShape(50), color = p.bannerChip, border = BorderStroke(1.dp, p.accent),
                        modifier = Modifier.padding(horizontal = 10.dp).size(44.dp)) {
                        Box(contentAlignment = Alignment.Center) { TripIcon(R.drawable.ic_tr_swap, p.bannerInk, 20) }
                    }
                    HorizontalDivider(Modifier.weight(1f), color = p.bannerChip)
                }
                Text(if (fromYen) "$cur · ${Rates.name(cur)}" else "JPY · ${Rates.name("JPY")}", color = p.bannerMuted, style = MaterialTheme.typography.bodySmall)
                Text(result ?: stringResource(R.string.rate_none), color = p.bannerInk, fontWeight = FontWeight.ExtraBold,
                    fontSize = if (result != null) 34.sp else 16.sp, lineHeight = 38.sp)
                rate?.let { Text(rateText(cur, it) + " · ¥100 = " + Rates.format(100 / it, cur), color = p.bannerMuted, style = MaterialTheme.typography.bodySmall) }
            }
            SectionLabel(stringResource(R.string.choose_currency), p.ink)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                quick.forEach { c -> ChoiceChip(c, c == cur) { cur = c } }
                ChoiceChip(stringResource(R.string.convert_more), false) { picking = true }
            }
            if (rate != null) {
                SectionLabel(stringResource(R.string.convert_examples), p.ink)
                ListCard {
                    val ex = listOfNotNull(
                        stringResource(R.string.ex_ramen) to 1000, stringResource(R.string.ex_taxfree) to 5000,
                        todaySpent?.takeIf { it > 0 }?.let { stringResource(R.string.ex_today) to it },
                    )
                    ex.forEachIndexed { i, (label, y) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                            Text(label, Modifier.weight(1f), color = p.inkSoft)
                            Text(yen(y) + " ≈ " + Rates.format(y / rate, cur), color = p.ink)
                        }
                        if (i < ex.lastIndex) HorizontalDivider(color = p.line)
                    }
                }
            }
            Text(stringResource(R.string.rate_note), color = p.inkFaint, style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.rate_source), color = p.inkFaint, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(16.dp))
        }
    }
    if (picking) CurrencyPicker(rates, cur, onDismiss = { picking = false }) { cur = it; picking = false }
}
