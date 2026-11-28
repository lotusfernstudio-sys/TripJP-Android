package com.lotusfern.tripjp.ui.trip

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.lotusfern.tripjp.R
import com.lotusfern.tripjp.data.ReceiptCategory
import com.lotusfern.tripjp.data.RefundStatus
import com.lotusfern.tripjp.tax.TaxReason
import com.lotusfern.tripjp.tax.TaxStatus
import com.lotusfern.tripjp.ui.theme.LocalTripPalette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

fun yen(n: Int): String = (if (n < 0) "-¥" else "¥") + String.format(Locale.JAPAN, "%,d", kotlin.math.abs(n))

private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
fun fmtDate(d: LocalDate): String = d.format(DATE_FMT)
fun fmtDay(epochDay: Long): String = fmtDate(LocalDate.ofEpochDay(epochDay))

@Composable
fun TopBar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    val palette = LocalTripPalette.current
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(painterResource(R.drawable.ic_arrow_up), stringResource(R.string.close), tint = palette.ink,
                modifier = Modifier.size(22.dp).rotate(-90f))
        }
        Text(title, Modifier.weight(1f), color = palette.ink, style = MaterialTheme.typography.titleLarge, maxLines = 2)
        actions()
    }
}

@Composable
fun SectionCard(title: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalTripPalette.current
    Column(modifier) {
        title?.let {
            Text(it, color = palette.inkSoft, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
        }
        Surface(shape = RoundedCornerShape(10.dp), color = palette.surface, border = BorderStroke(1.dp, palette.line), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

@Composable
fun Banner(text: String, color: Color, ink: Color, onClick: (() -> Unit)? = null) {
    Surface(shape = RoundedCornerShape(10.dp), color = color,
        modifier = Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }) {
        Text(text, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), color = ink, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun KeyValue(label: String, value: String, strong: Boolean = false) {
    val palette = LocalTripPalette.current
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), color = palette.inkSoft, style = MaterialTheme.typography.bodyMedium)
        Text(value, color = palette.ink, style = MaterialTheme.typography.bodyMedium, fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
fun StatusDot(status: TaxStatus, size: Int = 10) {
    Box(Modifier.size(size.dp).background(statusColor(status), CircleShape))
}

@Composable
fun statusColor(status: TaxStatus): Color {
    val p = LocalTripPalette.current
    return when (status) {
        TaxStatus.LIKELY -> p.good
        TaxStatus.CHECK -> Color(0xFFE0A100)
        TaxStatus.UNLIKELY -> p.inkFaint
        TaxStatus.INELIGIBLE -> p.bad
    }
}

@Composable
fun statusLabel(s: TaxStatus) = stringResource(
    when (s) {
        TaxStatus.LIKELY -> R.string.tax_likely
        TaxStatus.CHECK -> R.string.tax_check
        TaxStatus.UNLIKELY -> R.string.tax_unlikely
        TaxStatus.INELIGIBLE -> R.string.tax_ineligible
    }
)

@Composable
fun reasonLabel(r: TaxReason) = stringResource(
    when (r) {
        TaxReason.SERVICE -> R.string.tax_r_service
        TaxReason.NO_TAX -> R.string.tax_r_no_tax
        TaxReason.EXPIRED -> R.string.tax_r_expired
        TaxReason.OLD_SYSTEM -> R.string.tax_r_old_system
        TaxReason.BELOW_THRESHOLD -> R.string.tax_r_below
        TaxReason.PASSPORT_NO -> R.string.tax_r_passport_no
        TaxReason.TAX_ESTIMATED -> R.string.tax_r_tax_estimated
        TaxReason.CHECK_AMOUNT -> R.string.tax_r_check_amount
        TaxReason.NO_MARK -> R.string.tax_r_no_mark
        TaxReason.HIGH_VALUE -> R.string.tax_r_high_value
        TaxReason.MARK_FOUND -> R.string.tax_r_mark
        TaxReason.PASSPORT_YES -> R.string.tax_r_passport_yes
        TaxReason.THRESHOLD_MET -> R.string.tax_r_threshold
    }
)

@Composable
fun categoryLabel(c: ReceiptCategory) = stringResource(
    when (c) {
        ReceiptCategory.TRANSPORT -> R.string.rc_transport
        ReceiptCategory.FOOD -> R.string.rc_food
        ReceiptCategory.SHOPPING -> R.string.rc_shopping
        ReceiptCategory.LODGING -> R.string.rc_lodging
        ReceiptCategory.TICKETS -> R.string.rc_tickets
        ReceiptCategory.OTHER -> R.string.rc_other
    }
)

@Composable
fun refundLabel(s: RefundStatus) = stringResource(
    when (s) {
        RefundStatus.NONE -> R.string.refund_none
        RefundStatus.VERIFIED -> R.string.refund_verified
        RefundStatus.REFUNDED -> R.string.refund_refunded
        RefundStatus.REJECTED -> R.string.refund_rejected
    }
)

fun categoryOf(name: String) = runCatching { ReceiptCategory.valueOf(name) }.getOrDefault(ReceiptCategory.OTHER)
fun refundOf(name: String) = runCatching { RefundStatus.valueOf(name) }.getOrDefault(RefundStatus.NONE)

/** Read-only text field that opens a date picker. Dates are calendar days (no zone): the picker works in UTC. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, date: LocalDate, enabled: Boolean = true, modifier: Modifier = Modifier, onChange: (LocalDate) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(fmtDate(date), {}, readOnly = true, enabled = enabled, label = { Text(label) }, modifier = Modifier.fillMaxWidth())
        if (enabled) Box(Modifier.matchParentSize().clickable { open = true })
    }
    if (open) {
        val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                    open = false
                }) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(state) }
    }
}

// ── Redesign pieces (Kwong 2026-11-25: same look as the card screen, nicer and easier) ───────────────────

fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier = this.then(
    Modifier.clickable(
        interactionSource = androidx.compose.foundation.interaction.MutableInteractionSource(), indication = null, onClick = onClick,
    )
)

@Composable
fun TripIcon(res: Int, tint: Color, size: Int = 22, modifier: Modifier = Modifier) {
    Icon(painterResource(res), null, tint = tint, modifier = modifier.size(size.dp))
}

/** 54 dp square button with an outlined icon (gallery / manual entry). */
@Composable
fun SquareIconButton(icon: Int, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val p = LocalTripPalette.current
    Surface(onClick = onClick, enabled = enabled, shape = RoundedCornerShape(14.dp), color = p.surface, border = BorderStroke(1.dp, p.line),
        modifier = Modifier.size(54.dp).semantics { contentDescription = label }) {
        Box(contentAlignment = Alignment.Center) { TripIcon(icon, if (enabled) p.accent else p.inkFaint.copy(alpha = 0.5f)) }
    }
}

/** Brown banner card, like the card screen's balance banner. */
@Composable
fun HeroCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalTripPalette.current
    Surface(shape = RoundedCornerShape(14.dp), color = p.bannerBg,
        modifier = modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
fun HeroStat(label: String, value: String, modifier: Modifier = Modifier) {
    val p = LocalTripPalette.current
    Surface(shape = RoundedCornerShape(10.dp), color = p.bannerChip, modifier = modifier) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(label, color = p.bannerMuted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            Text(value, color = p.bannerInk, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        }
    }
}

/** Grouped list card (like the transactions list): rows separated by thin lines. */
@Composable
fun ListCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalTripPalette.current
    Surface(shape = RoundedCornerShape(14.dp), color = p.surface2, border = BorderStroke(1.dp, p.line), modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp), content = content)
    }
}

@Composable
fun SectionLabel(text: String, color: Color = LocalTripPalette.current.inkSoft, trailing: String? = null) {
    val p = LocalTripPalette.current
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), color = color, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
        trailing?.let { Text(it, color = p.inkFaint, style = MaterialTheme.typography.labelMedium) }
    }
}

/** Pill filter (selected = brass). */
@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    val p = LocalTripPalette.current
    Surface(onClick = onClick, shape = RoundedCornerShape(50), color = if (selected) p.accent else Color.Transparent,
        border = if (selected) null else BorderStroke(1.dp, p.line)) {
        Text(text, Modifier.padding(horizontal = 14.dp, vertical = 7.dp), color = if (selected) p.bg else p.inkSoft,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, style = MaterialTheme.typography.labelLarge)
    }
}

fun categoryIcon(c: ReceiptCategory): Int = when (c) {
    ReceiptCategory.TRANSPORT -> R.drawable.ic_tr_transport
    ReceiptCategory.FOOD -> R.drawable.ic_tr_food
    ReceiptCategory.SHOPPING -> R.drawable.ic_tr_shop
    ReceiptCategory.LODGING -> R.drawable.ic_tr_lodging
    ReceiptCategory.TICKETS -> R.drawable.ic_tr_ticket
    ReceiptCategory.OTHER -> R.drawable.ic_tr_more
}

/** "Leaving tomorrow" etc. for an active trip, or null. */
@Composable
fun departureText(trip: com.lotusfern.tripjp.data.TripEntity, today: LocalDate): String? {
    if (!trip.isActive) return null
    val d = (trip.departEpochDay - today.toEpochDay()).toInt()
    return when {
        d < 0 -> null
        d == 0 -> stringResource(R.string.trip_leaving_today)
        d == 1 -> stringResource(R.string.trip_leaving_tomorrow)
        else -> stringResource(R.string.trip_leaving_in, d)
    }
}

/** Short date without year ("Nov 24"). */
fun fmtShort(epochDay: Long): String =
    LocalDate.ofEpochDay(epochDay).format(DateTimeFormatter.ofPattern(
        android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), "MMMd"), Locale.getDefault()))
