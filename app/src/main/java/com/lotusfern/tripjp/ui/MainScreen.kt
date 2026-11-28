package com.lotusfern.tripjp.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import com.lotusfern.tripjp.AppLinks
import com.lotusfern.tripjp.BuildConfig
import com.lotusfern.tripjp.R
import com.lotusfern.tripjp.felica.MapStation
import com.lotusfern.tripjp.felica.RecordCategory
import com.lotusfern.tripjp.felica.StationKey
import com.lotusfern.tripjp.pro.PlayBilling
import com.lotusfern.tripjp.pro.ProAccess
import com.lotusfern.tripjp.i18n.AppLang
import com.lotusfern.tripjp.i18n.NameTranslator
import com.lotusfern.tripjp.i18n.Ruby
import com.lotusfern.tripjp.ui.theme.JapaneseFont
import com.lotusfern.tripjp.ui.theme.LocalTripPalette
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private fun yen(n: Int): String = "¥" + String.format(Locale.JAPAN, "%,d", n)


/** Days since the last read before the "read often" hint shows (a busy day of travel can be 6–8 records). */
private const val READ_OFTEN_DAYS = 3L
@Composable
fun MainScreen(
    cards: List<String>,
    cardNames: Map<String, String>,
    onRenameCard: (String, String?) -> Unit,
    onDeleteCard: (String) -> Unit,
    aliases: List<StationStop>,
    onSetAlias: (StationKey, String?) -> Unit,
    selectedIdm: String?,
    uiModel: CardUiModel?,
    onSelectCard: (String) -> Unit,
    lang: AppLang,
    furigana: Boolean,
    onFuriganaChange: (Boolean) -> Unit,
    onLangChange: (AppLang) -> Unit,
    billing: PlayBilling,
    onBuy: (String) -> Boolean,
    nfcState: NfcState,
    onOpenNfcSettings: () -> Unit,
    tripRepo: com.lotusfern.tripjp.data.TripRepository,
    /** Set when a reminder notification was tapped; opens that trip. */
    openTripId: Long? = null,
    onTripOpened: () -> Unit = {},
) {
    val palette = LocalTripPalette.current
    var showLegend by remember { mutableStateOf(false) }
    var showTrips by remember { mutableStateOf(false) }
    LaunchedEffect(openTripId) { if (openTripId != null) showTrips = true }
    var showPro by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var showAliases by remember { mutableStateOf(false) }
    var editingStops by remember { mutableStateOf<List<StationStop>?>(null) }
    // Without Pro, tapping a train trip opens the Pro sheet instead of the nickname editor.
    val onEditAlias: (List<StationStop>) -> Unit = if (ProAccess.unlocked) { stops -> editingStops = stops } else { _ -> showPro = true }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(palette.bg).systemBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom) {
                Text("TripJP", style = MaterialTheme.typography.headlineSmall.copy(fontSize = 34.sp, lineHeight = 36.sp), color = palette.ink)
                // Pro owners see a PRO mark next to the name (sitting on the baseline); free users get the upgrade chip on the right.
                if (ProAccess.unlocked) {
                    Spacer(Modifier.width(3.dp))
                    ProBadge(onClick = { showPro = true }, modifier = Modifier.padding(bottom = 6.dp))
                }
            }
            if (!ProAccess.unlocked) ProChip(onClick = { showPro = true })
            IconButton(onClick = { showTrips = true }) {
                Icon(painterResource(R.drawable.ic_trip), stringResource(R.string.trips), tint = palette.inkSoft)
            }
            IconButton(onClick = { showLegend = true }) {
                Icon(painterResource(R.drawable.ic_info), stringResource(R.string.help), tint = palette.inkSoft)
            }
            FuriganaToggle(furigana, onFuriganaChange)
            Spacer(Modifier.width(8.dp))
            LanguageMenu(lang, onLangChange)
        }
        if (nfcState != NfcState.OK) NfcNotice(nfcState, onOpenNfcSettings)

        if (showAbout) {
            AboutDialog(onDismiss = { showAbout = false })
        }
        if (showPro) {
            ProDialog(billing, onBuy, onDismiss = { showPro = false })
        }
        if (showAliases) {
            AliasManagerDialog(
                aliases,
                onEdit = { editingStops = listOf(it) },
                onDelete = { onSetAlias(it, null) },
                onDismiss = { showAliases = false },
            )
        }
        editingStops?.let { stops ->
            AliasDialog(stops, onDismiss = { editingStops = null }) { edits ->
                edits.forEach { (key, alias) -> onSetAlias(key, alias) }
                editingStops = null
            }
        }

        if (cards.isEmpty() || uiModel == null) {
            EmptyState(Modifier.weight(1f))
            return@Column
        }


        BoxWithConstraints(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            val paneWidth = (maxWidth * 0.4f).coerceIn(280.dp, 420.dp)
            if (maxWidth >= 600.dp && maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(
                        Modifier.width(paneWidth).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CardBanner(uiModel, cards, cardNames, selectedIdm, onSelectCard, onRenameCard, onDeleteCard)
                        StatsSection(uiModel, collapsible = false)
                    }
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        LedgerHeader(uiModel)
                        LedgerList(uiModel, furigana, onEditAlias, Modifier.weight(1f))
                    }
                }
            } else {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CardBanner(uiModel, cards, cardNames, selectedIdm, onSelectCard, onRenameCard, onDeleteCard)
                    StatsSection(uiModel, collapsible = true)
                    LedgerHeader(uiModel)
                    LedgerList(uiModel, furigana, onEditAlias, Modifier.weight(1f))
                }
            }
        }
    }
    // Full-screen info page drawn over the main screen (not a Dialog window, which left it unscrollable
    // and cut off at the bottom). Pro / About / nickname dialogs open above it and return to it when closed.
    if (showTrips) {
        com.lotusfern.tripjp.ui.trip.TripFlow(
            repo = tripRepo, pro = ProAccess.unlocked, openTripId = openTripId,
            onClose = { showTrips = false; onTripOpened() },
            onOpenPro = { showPro = true },
        )
    }
    if (showLegend) {
        InfoScreen(
            billing = billing,
            onDismiss = { showLegend = false },
            onOpenPro = { showPro = true },
            onManageAliases = { showAliases = true },
            onOpenAbout = { showAbout = true },
        )
    }
    }
}

@Composable
private fun FuriganaToggle(on: Boolean, onChange: (Boolean) -> Unit) {
    val palette = LocalTripPalette.current
    val furiganaLabel = stringResource(R.string.legend_furigana)
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (on) palette.accent else palette.surface,
        border = BorderStroke(1.dp, if (on) palette.accent else palette.line),
        onClick = { onChange(!on) },
        modifier = Modifier.semantics { contentDescription = furiganaLabel },
    ) {
        Column(
            Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val ink = if (on) palette.bg else palette.inkFaint
            Text("かな", color = ink, fontSize = 8.sp, lineHeight = 9.sp)
            Text("漢", color = ink, fontFamily = JapaneseFont, fontSize = 14.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Japanese name with furigana over each kanji (textbook style); plain kana/punctuation get an empty reading row so baselines line up. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RubyText(
    encoded: String,
    baseColor: Color = LocalTripPalette.current.ink,
    rtColor: Color = LocalTripPalette.current.accent,
    baseSize: TextUnit = 14.sp,
    baseWeight: FontWeight = FontWeight.SemiBold,
) {
    val base = MaterialTheme.typography.bodyMedium.copy(fontFamily = JapaneseFont, fontWeight = baseWeight, fontSize = baseSize, color = baseColor)
    val rt = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 10.sp, letterSpacing = (-0.3).sp, color = rtColor, fontWeight = FontWeight.Medium)
    FlowRow {
        for (seg in Ruby.parse(encoded)) {
            val pieces = if (seg.reading == null) seg.base.map { it.toString() } else listOf(seg.base)
            for (piece in pieces) {
                RubyCell(seg.reading, piece, rt, base)
            }
        }
    }
}

/** One base chunk with its reading centred above; the reading may overhang a little so kanji stay close together. */
@Composable
private fun RubyCell(reading: String?, base: String, rtStyle: TextStyle, baseStyle: TextStyle) {
    Layout(content = {
        Text(reading ?: " ", style = rtStyle, maxLines = 1, softWrap = false)
        Text(base, style = baseStyle, maxLines = 1, softWrap = false)
    }) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity)
        val rt = measurables[0].measure(loose)
        val b = measurables[1].measure(loose)
        // Fixed reading-row height for every cell (with or without a reading) keeps all base characters on one baseline.
        val rowHeight = 12.sp.roundToPx()
        val width = maxOf(b.width, if (reading == null) 0 else rt.width - 3.dp.roundToPx())
        layout(width, rowHeight + b.height) {
            if (reading != null) rt.place((width - rt.width) / 2, rowHeight - rt.height)
            b.place((width - b.width) / 2, rowHeight)
        }
    }
}

@Composable
private fun LanguageMenu(lang: AppLang, onLangChange: (AppLang) -> Unit) {
    val palette = LocalTripPalette.current
    var open by remember { mutableStateOf(false) }
    Box {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.line),
            onClick = { open = true }
        ) {
            // Flag only, to save header space (the bilingual option has two flags, 🇭🇰🇬🇧).
            Text(
                "${lang.flag} ▾",
                Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                color = palette.ink,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 13.sp)
            )
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = RoundedCornerShape(9.dp),
            containerColor = palette.surface,
            border = BorderStroke(1.5.dp, palette.accent),
            shadowElevation = 12.dp,
        ) {
            val systemLabel = stringResource(R.string.lang_system)
            for (option in AppLang.entries) {
                if (option == AppLang.SYSTEM) HorizontalDivider()
                DropdownMenuItem(
                    // Tighter rows than Material's 48dp so all 15 languages fit without much scrolling.
                    modifier = Modifier.height(38.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    leadingIcon = { Text(option.flag, fontSize = 18.sp) },
                    text = { Text(option.nativeName ?: systemLabel, fontWeight = if (option == lang) FontWeight.Bold else null) },
                    trailingIcon = { if (option == lang) Text("✓", color = palette.accent, fontWeight = FontWeight.Bold) },
                    onClick = {
                        open = false
                        if (option != lang) onLangChange(option)
                    }
                )
            }
        }
    }
}

/**
 * The ⓘ page: full screen, grouped cards. Order matters: Pro / Share / Rate first (most visible),
 * then the icon guide, then tools and About. iOS InfoView uses the same order.
 */
@Composable
private fun InfoScreen(
    billing: PlayBilling,
    onDismiss: () -> Unit,
    onOpenPro: () -> Unit,
    onManageAliases: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val palette = LocalTripPalette.current
    val context = LocalContext.current
    val shareText = stringResource(R.string.share_text, AppLinks.PLAY_STORE_WEB)
    val shareTitle = stringResource(R.string.share_app)
    BackHandler(onBack = onDismiss)
    run {
        Surface(Modifier.fillMaxSize(), color = palette.bg) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "TripJP", color = palette.ink, modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.headlineSmall.copy(fontSize = 30.sp, lineHeight = 32.sp),
                    )
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.close), fontWeight = FontWeight.SemiBold) }
                }
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    InfoCard {
                        InfoRow(
                            icon = { ProMark() },
                            label = stringResource(R.string.pro_title),
                            value = if (ProAccess.unlocked) stringResource(R.string.pro_status_on) else billing.prices[PlayBilling.PRO],
                            onClick = onOpenPro,
                        )
                        InfoDivider()
                        InfoRow(icon = { RowIcon(R.drawable.ic_share) }, label = shareTitle, onClick = { shareApp(context, shareText, shareTitle) })
                        InfoDivider()
                        InfoRow(
                            icon = { RowIcon(R.drawable.ic_star) },
                            label = stringResource(R.string.rate_app),
                            onClick = { openUrl(context, AppLinks.PLAY_STORE_APP, AppLinks.PLAY_STORE_WEB) },
                        )
                    }
                    InfoCard(title = stringResource(R.string.legend_title)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            for (category in RecordCategory.entries) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    CategoryIcon(category, credit = category == RecordCategory.CHARGE)
                                    Text(categoryLabel(category), color = palette.ink, style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                            HorizontalDivider(color = palette.line)
                            Text(stringResource(R.string.legend_names), color = palette.inkSoft, style = MaterialTheme.typography.bodyMedium)
                            if (ProAccess.unlocked) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    Box {
                                        CategoryIcon(RecordCategory.TRAIN, credit = false)
                                        PinBadge(Modifier.align(Alignment.BottomEnd).offset(x = 5.dp, y = 5.dp))
                                    }
                                    Text(stringResource(R.string.legend_maps), color = palette.inkSoft, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                FuriganaToggle(on = true, onChange = {})
                                Text(stringResource(R.string.legend_furigana), color = palette.inkSoft, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    InfoCard {
                        InfoRow(
                            icon = { RowIcon(R.drawable.ic_pin) },
                            label = stringResource(R.string.alias_manage),
                            subtitle = stringResource(if (ProAccess.unlocked) R.string.legend_alias else R.string.pro_locked_hint),
                            onClick = if (ProAccess.unlocked) onManageAliases else onOpenPro,
                        )
                        InfoDivider()
                        InfoRow(
                            icon = { RowIcon(R.drawable.ic_info) },
                            label = stringResource(R.string.about_title),
                            value = stringResource(R.string.version_value, BuildConfig.VERSION_NAME),
                            onClick = onOpenAbout,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoCard(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalTripPalette.current
    Column {
        title?.let {
            Text(
                it, color = palette.inkSoft, fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
            )
        }
        Surface(shape = RoundedCornerShape(10.dp), color = palette.surface, border = BorderStroke(1.dp, palette.line)) {
            Column(content = content)
        }
    }
}

@Composable
private fun InfoRow(
    icon: @Composable () -> Unit,
    label: String,
    onClick: () -> Unit,
    subtitle: String? = null,
    value: String? = null,
) {
    val palette = LocalTripPalette.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        icon()
        Column(Modifier.weight(1f)) {
            Text(label, color = palette.ink, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            subtitle?.let { Text(it, color = palette.inkSoft, style = MaterialTheme.typography.bodySmall) }
        }
        value?.let { Text(it, color = palette.inkFaint, style = MaterialTheme.typography.bodyMedium) }
        Text("›", color = palette.inkFaint, fontSize = 22.sp)
    }
}

@Composable
private fun InfoDivider() = HorizontalDivider(color = LocalTripPalette.current.line, modifier = Modifier.padding(start = 62.dp))

@Composable
private fun RowIcon(res: Int) {
    val palette = LocalTripPalette.current
    Box(Modifier.size(32.dp).clip(RoundedCornerShape(6.dp)).background(palette.accentSoft), contentAlignment = Alignment.Center) {
        Icon(painterResource(res), null, tint = palette.accentInk, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun ProMark() {
    val palette = LocalTripPalette.current
    Box(Modifier.size(32.dp).clip(RoundedCornerShape(6.dp)).background(palette.accent), contentAlignment = Alignment.Center) {
        Text("PRO", color = palette.bg, fontWeight = FontWeight.Bold, fontSize = 9.sp, letterSpacing = 0.5.sp)
    }
}

private fun shareApp(context: Context, text: String, title: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, title))
}

private fun openUrl(context: Context, url: String, fallback: String? = null) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: ActivityNotFoundException) {
        fallback?.let { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) } }
    }
}

@Composable
private fun StopCaption(stop: StationStop) {
    Text(
        listOfNotNull(stop.name, stringResource(R.string.alias_code, stop.key.code, stop.key.regionHex)).joinToString(" · "),
        color = LocalTripPalette.current.inkFaint, style = MaterialTheme.typography.labelSmall
    )
}

/** One field per distinct station of a trip (entry, exit); an empty field removes that nickname. */
@Composable
private fun AliasDialog(stops: List<StationStop>, onDismiss: () -> Unit, onSave: (Map<StationKey, String?>) -> Unit) {
    val palette = LocalTripPalette.current
    val texts = remember(stops) { stops.map { mutableStateOf(it.alias.orEmpty()) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.alias_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.alias_hint), color = palette.inkSoft, style = MaterialTheme.typography.bodySmall)
                stops.forEachIndexed { i, stop ->
                    var text by texts[i]
                    Column {
                        OutlinedTextField(
                            value = text,
                            onValueChange = { text = it.take(20) },
                            singleLine = true,
                            label = if (stops.size > 1) {
                                { Text(stringResource(if (i == 0) R.string.alias_entry else R.string.alias_exit)) }
                            } else null,
                            placeholder = { Text(stringResource(R.string.alias_placeholder)) },
                            trailingIcon = if (text.isNotEmpty()) {
                                { IconButton(onClick = { text = "" }) { Text("✕", color = palette.inkFaint) } }
                            } else null,
                        )
                        StopCaption(stop)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(stops.indices.associate { stops[it].key to texts[it].value }) }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun AliasManagerDialog(
    aliases: List<StationStop>,
    onEdit: (StationStop) -> Unit,
    onDelete: (StationKey) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalTripPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
        title = { Text(stringResource(R.string.alias_manage)) },
        text = {
            if (aliases.isEmpty()) {
                Text(stringResource(R.string.alias_manage_empty), color = palette.inkSoft, style = MaterialTheme.typography.bodyMedium)
            } else {
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(aliases, key = { it.key.toString() }) { stop ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { onEdit(stop) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(stop.label, color = palette.ink, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                StopCaption(stop)
                            }
                            TextButton(onClick = { onDelete(stop.key) }) {
                                Text(stringResource(R.string.alias_remove), color = palette.bad)
                            }
                        }
                        HorizontalDivider(color = palette.line, thickness = 0.5.dp)
                    }
                }
            }
        }
    )
}

@Composable
private fun EmptyState(modifier: Modifier = Modifier) {
    val palette = LocalTripPalette.current
    Box(modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
            stringResource(R.string.empty_state),
            color = palette.inkSoft,
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

@Composable
private fun CardBanner(
    model: CardUiModel,
    cards: List<String>,
    cardNames: Map<String, String>,
    selectedIdm: String?,
    onSelectCard: (String) -> Unit,
    onRenameCard: (String, String?) -> Unit,
    onDeleteCard: (String) -> Unit,
) {
    val palette = LocalTripPalette.current
    var showCardInfo by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    if (renaming) RenameDialog(
        model,
        onDismiss = { renaming = false },
        onDelete = { onDeleteCard(model.idmHex); renaming = false },
    ) { onRenameCard(model.idmHex, it); renaming = false }
    if (showCardInfo) {
        AlertDialog(
            onDismissRequest = { showCardInfo = false },
            confirmButton = { TextButton(onClick = { showCardInfo = false }) { Text(stringResource(R.string.close)) } },
            title = { Text(model.nickname ?: model.cardTypeName ?: stringResource(R.string.card_type_unknown)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val clipboard = LocalClipboardManager.current
                    var copied by remember { mutableStateOf(false) }
                    Column {
                        Text(stringResource(R.string.card_number), color = palette.inkFaint, style = MaterialTheme.typography.labelSmall)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                model.idmHex.chunked(4).joinToString(" "),
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { clipboard.setText(AnnotatedString(model.idmHex)); copied = true }) {
                                Text(stringResource(if (copied) R.string.copied else R.string.copy))
                            }
                        }
                        Text(stringResource(R.string.card_number_note), color = palette.inkFaint, style = MaterialTheme.typography.labelSmall)
                    }
                    HorizontalDivider(color = palette.line)
                    Text(stringResource(R.string.refund_note), style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(R.string.expiry_note), style = MaterialTheme.typography.bodyMedium)
                }
            }
        )
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = palette.bannerBg
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clip(RoundedCornerShape(6.dp)).clickable { showCardInfo = true }) {
                    CardTypeBadge(model.cardTypeName ?: stringResource(R.string.card_type_unknown), cardColors(model.cardTypeName))
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f).clip(RoundedCornerShape(4.dp)).clickable { renaming = true }) {
                    Text(
                        model.nickname ?: stringResource(R.string.card_name_hint),
                        color = if (model.nickname != null) palette.bannerInk else palette.bannerMuted,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (model.nickname != null) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    model.lastDate?.let {
                        Text(
                            stringResource(R.string.valid_until, it.plusYears(10).format(RANGE_FMT)),
                            color = palette.bannerMuted, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp)
                        )
                    }
                    model.lastReadAt?.let { millis ->
                        val readAt = java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault())
                        val days = java.time.temporal.ChronoUnit.DAYS.between(readAt.toLocalDate(), java.time.LocalDate.now())
                        val ago = if (days >= 1) " · " + pluralStringResource(R.plurals.days_ago, days.toInt(), days.toInt()) else ""
                        Text(
                            stringResource(R.string.last_read, readAt.format(READ_AT_FMT)) + ago,
                            color = palette.bannerMuted, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp)
                        )
                        // The card itself keeps ~20 records; reading often lets the app keep the rest (raw_record).
                        if (days >= READ_OFTEN_DAYS) {
                            Text(
                                stringResource(R.string.read_often_hint),
                                color = palette.bannerInk, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp)
                            )
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (lowBalance(model)) {
                            Surface(shape = RoundedCornerShape(10.dp), color = palette.bad) {
                                Text(
                                    stringResource(R.string.low_balance),
                                    Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                    color = palette.bannerInk, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp)
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(stringResource(R.string.balance), color = palette.bannerMuted, style = MaterialTheme.typography.labelSmall)
                    }
                    Text(
                        model.balance?.let { yen(it) } ?: "--",
                        color = palette.bannerInk,
                        style = MaterialTheme.typography.headlineSmall.copy(fontSize = 36.sp),
                        fontWeight = FontWeight.Bold
                    )
                    model.balance?.let { balance ->
                        Text(
                            stringResource(R.string.refund_estimate, yen(refundEstimate(balance))) + " ⓘ",
                            Modifier.clip(RoundedCornerShape(4.dp)).clickable { showCardInfo = true }.padding(horizontal = 2.dp),
                            color = palette.bannerMuted, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp)
                        )
                    }
                }
            }
            if (cards.size > 1) {
                Spacer(Modifier.height(12.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(cards) { idm ->
                        val selected = idm == selectedIdm
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) palette.bannerInk else palette.bannerChip,
                            onClick = { onSelectCard(idm) }
                        ) {
                            Text(
                                cardNames[idm] ?: "IC",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                color = if (selected) palette.bannerBg else palette.bannerInk,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RenameDialog(model: CardUiModel, onDismiss: () -> Unit, onDelete: () -> Unit, onSave: (String?) -> Unit) {
    var text by rememberSaveable { mutableStateOf(model.nickname.orEmpty()) }
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_card)) },
            text = { Text(stringResource(R.string.delete_card_confirm)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) {
                    Text(stringResource(R.string.delete_card), color = LocalTripPalette.current.bad)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.card_name_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(20) },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.card_name_placeholder)) },
                )
                Text(
                    "${model.cardTypeName ?: "IC"} · IDm …${model.idmHex.takeLast(6)}",
                    color = LocalTripPalette.current.inkFaint, style = MaterialTheme.typography.labelSmall
                )
                TextButton(onClick = { confirmDelete = true }, contentPadding = PaddingValues(0.dp), modifier = Modifier.widthIn(min = 1.dp)) {
                    Text(stringResource(R.string.delete_card), color = LocalTripPalette.current.bad)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text(stringResource(R.string.save)) } },
        dismissButton = {
            Row {
                if (model.nickname != null) TextButton(onClick = { onSave(null) }) { Text(stringResource(R.string.card_name_remove)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        }
    )
}

/** Station-counter refund: balance minus the ¥220 fee (never below zero) plus the ¥500 deposit. */
private fun refundEstimate(balance: Int) = 500 + maxOf(0, balance - 220)

/** Balance below the most recent train fare paid — the next similar ride may not be covered. */
private fun lowBalance(model: CardUiModel): Boolean {
    val balance = model.balance ?: return false
    val lastFare = model.rows.firstOrNull { it.category == RecordCategory.TRAIN && (it.amount ?: 0) < 0 }?.amount ?: return false
    return balance < -lastFare
}

/** Approximate family colours (background, text) so cards are recognisable at a glance; no logos or card artwork. */
private val CARD_COLORS = mapOf(
    "Suica" to (Color(0xFF3E9A5A) to Color.White),
    "PASMO" to (Color(0xFFD0367F) to Color.White),
    "ICOCA" to (Color(0xFF3E7EC4) to Color.White),
    "TOICA" to (Color(0xFFDC8A2A) to Color.White),
    "manaca" to (Color(0xFFC4404F) to Color.White),
    "Kitaca" to (Color(0xFF86B85A) to Color(0xFF1F3A12)),
    "nimoca" to (Color(0xFFB5C23A) to Color(0xFF2B3300)),
    "SUGOCA" to (Color(0xFF2E9A92) to Color.White),
    "Hayakaken" to (Color(0xFF2A4C8C) to Color.White),
    "PiTaPa" to (Color(0xFF7E52A0) to Color.White),
)

private fun cardColors(cardTypeName: String?) = CARD_COLORS[cardTypeName] ?: (Color(0xFF5F6E68) to Color.White)

/** Small per-family lettering differences (our own fonts only — no imitation of the trademarked logotypes). */
private data class CardTypeStyle(
    val weight: FontWeight = FontWeight.Bold,
    val spacing: Float = 0.3f,
    val italic: Boolean = false,
    val sans: Boolean = false,
)

private val CARD_TYPE_STYLES = mapOf(
    "Suica" to CardTypeStyle(),
    "PASMO" to CardTypeStyle(FontWeight.ExtraBold, spacing = 1.2f),
    "ICOCA" to CardTypeStyle(spacing = 1.4f),
    "TOICA" to CardTypeStyle(spacing = 0.8f, italic = true),
    "manaca" to CardTypeStyle(FontWeight.SemiBold, spacing = 0f, sans = true),
    "Kitaca" to CardTypeStyle(FontWeight.SemiBold, spacing = 0.4f, sans = true),
    "nimoca" to CardTypeStyle(FontWeight.Medium, spacing = 0.2f, sans = true),
    "SUGOCA" to CardTypeStyle(FontWeight.ExtraBold, spacing = 1.0f),
    "Hayakaken" to CardTypeStyle(spacing = 0f),
    "PiTaPa" to CardTypeStyle(spacing = 0.5f, italic = true),
)

@Composable
private fun CardTypeBadge(name: String, colors: Pair<Color, Color>) {
    val base = colors.first
    val light = lerp(base, Color.White, 0.18f)
    val dark = lerp(base, Color.Black, 0.28f)
    val shape = RoundedCornerShape(6.dp)
    Box(
        Modifier
            .size(width = 84.dp, height = 53.dp)
            .shadow(4.dp, shape)
            .clip(shape)
            .background(Brush.linearGradient(listOf(light, base, dark)))
            .background(
                Brush.linearGradient(
                    0f to Color.White.copy(alpha = 0.16f), 0.45f to Color.Transparent,
                    start = Offset.Zero, end = Offset(140f, 90f)
                )
            )
            .border(0.75.dp, Color.White.copy(alpha = 0.22f), shape)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Text(
            "IC", color = colors.second.copy(alpha = 0.55f), fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, letterSpacing = 1.sp),
            modifier = Modifier.align(Alignment.TopStart)
        )
        val type = CARD_TYPE_STYLES[name] ?: CardTypeStyle()
        Text(
            name, color = colors.second, fontWeight = type.weight,
            fontStyle = if (type.italic) FontStyle.Italic else FontStyle.Normal,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = if (name.length > 8) 11.sp else 16.sp, lineHeight = 14.sp, letterSpacing = type.spacing.sp,
                fontFamily = if (type.sans) FontFamily.SansSerif else MaterialTheme.typography.titleMedium.fontFamily,
            ),
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart)
        )
    }
}

@Composable
private fun StatsSection(model: CardUiModel, collapsible: Boolean) {
    val palette = LocalTripPalette.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(9.dp), color = palette.surface2, border = BorderStroke(1.dp, palette.line)
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable(enabled = collapsible) { expanded = !expanded }.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.stats_toggle), color = palette.ink, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (collapsible) Text(if (expanded) "▴" else "▾", color = palette.inkSoft)
            }
            AnimatedVisibility(expanded || !collapsible) {
                Column(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatsGrid(model)
                    SpendTrend(model)
                }
            }
        }
    }
}

/** The terms Japanese IC-card history screens use, with furigana. */
private val CATEGORY_JA = mapOf(
    RecordCategory.TRAIN to "[電:でん][車:しゃ]",
    RecordCategory.BUS to "バス",
    RecordCategory.SHOP to "[物:ぶっ][販:ぱん]",
    RecordCategory.CHARGE to "チャージ",
    RecordCategory.OTHER to "[窓:まど][口:ぐち][処:しょ][理:り]",
)

@Composable
private fun categoryLabel(category: RecordCategory): String = stringResource(categoryLabelRes(category))

private fun categoryLabelRes(category: RecordCategory): Int = when (category) {
    RecordCategory.TRAIN -> R.string.cat_train
    RecordCategory.BUS -> R.string.cat_bus
    RecordCategory.SHOP -> R.string.cat_shop
    RecordCategory.CHARGE -> R.string.cat_charge
    RecordCategory.OTHER -> R.string.cat_other
}

/** Category label in each translation language (bilingual mode adds English after the UI language). */
@Composable
private fun categoryLabels(category: RecordCategory): List<String> {
    val local = categoryLabel(category)
    if (NameTranslator.lang != AppLang.ZH_HANT_EN) return listOf(local)
    val context = LocalContext.current
    val english = remember(context) {
        context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(Locale.ENGLISH) }).resources
    }
    return listOf(local, english.getString(categoryLabelRes(category)))
}

@Composable
private fun TranslationLines(lines: List<String>, color: Color, fontSize: TextUnit = 12.sp) {
    lines.forEachIndexed { i, line ->
        Text(
            line,
            color = if (i == 0) color else color.copy(alpha = 0.8f),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = fontSize)
        )
    }
}

@Composable
private fun StatsGrid(model: CardUiModel) {
    val last = model.lastUsedRow
    val lastText = if (last == null) "--" else {
        val place = last.translations.firstOrNull() ?: last.primary ?: categoryLabel(last.category)
        "${model.lastUsedDate}\n$place"
    }
    val tiles = listOf(
        stringResource(R.string.total_spend) to yen(model.totalSpend),
        stringResource(R.string.total_topup) to yen(model.totalTopUp),
        stringResource(R.string.ride_count) to stringResource(R.string.ride_count_value, model.rideCount),
        stringResource(R.string.last_used) to lastText,
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (rowTiles in tiles.chunked(2)) {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((label, value) in rowTiles) {
                    StatTile(label, value, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
        model.topStation?.let { (stop, count) ->
            StatTile(stringResource(R.string.top_station), stringResource(R.string.top_station_value, stop.label, count), Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier) {
    val palette = LocalTripPalette.current
    Surface(modifier = modifier, shape = RoundedCornerShape(8.dp), color = palette.bg) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(label, color = palette.inkFaint, style = MaterialTheme.typography.labelSmall)
            Text(
                value, color = palette.ink,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SpendTrend(model: CardUiModel) {
    val palette = LocalTripPalette.current
    var open by remember { mutableStateOf(false) }
    val maxVal = (model.spark.maxOfOrNull { it.yen } ?: 0).coerceAtLeast(1)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp), color = palette.bg,
        onClick = { open = true }
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.spend_7d), color = palette.inkSoft, style = MaterialTheme.typography.labelSmall)
                    model.lastDate?.let {
                        Text(rangeText(it.minusDays(6), it), color = palette.inkFaint, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp))
                    }
                }
                Text("⤢", color = palette.accent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().height(76.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (day in model.spark) {
                    val isPeak = day.yen == maxVal && day.yen > 0
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            day.yen.toString(),
                            color = if (isPeak) palette.accent else palette.inkSoft,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 10.sp),
                            maxLines = 1, softWrap = false
                        )
                        Box(Modifier.weight(1f).fillMaxWidth(0.6f), contentAlignment = Alignment.BottomCenter) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight((day.yen.toFloat() / maxVal).coerceAtLeast(0.04f))
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(if (isPeak) palette.accent else palette.surface3)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            day.label, color = palette.inkFaint,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, lineHeight = 9.sp),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
    if (open) SpendDialog(model, onDismiss = { open = false })
}

private val RANGE_FMT = DateTimeFormatter.ofPattern("yyyy/MM/dd")
private val MONTH_FMT = DateTimeFormatter.ofPattern("yyyy/MM")

private fun rangeText(from: LocalDate, to: LocalDate) = "${from.format(RANGE_FMT)} – ${to.format(RANGE_FMT)}"

private enum class SpendPeriod(val label: Int) {
    DAYS_7(R.string.period_7d), DAYS_30(R.string.period_30d), MONTHS_12(R.string.period_12m), ALL(R.string.period_all)
}

/** Spending by period, counted back from the card's last use; one row per day (7/30 days) or month (12 months / all). */
@Composable
private fun SpendDialog(model: CardUiModel, onDismiss: () -> Unit) {
    val palette = LocalTripPalette.current
    var period by rememberSaveable { mutableStateOf(SpendPeriod.DAYS_7) }
    val last = model.lastDate ?: return
    val first = model.spendByDay.keys.minOrNull() ?: last
    val buckets: List<Pair<String, Int>> = when (period) {
        SpendPeriod.DAYS_7, SpendPeriod.DAYS_30 -> {
            val days = if (period == SpendPeriod.DAYS_7) 7L else 30L
            (0 until days).map { last.minusDays(it) }.map { it.format(RANGE_FMT) to (model.spendByDay[it] ?: 0) }
        }
        SpendPeriod.MONTHS_12, SpendPeriod.ALL -> {
            val lastMonth = YearMonth.from(last)
            val months = if (period == SpendPeriod.MONTHS_12) 12L
            else ChronoUnit.MONTHS.between(YearMonth.from(first), lastMonth) + 1
            val byMonth = model.spendByDay.entries.groupBy({ YearMonth.from(it.key) }, { it.value }).mapValues { it.value.sum() }
            (0 until months).map { lastMonth.minusMonths(it) }.map { it.format(MONTH_FMT) to (byMonth[it] ?: 0) }
        }
    }
    val from = when (period) {
        SpendPeriod.DAYS_7 -> last.minusDays(6)
        SpendPeriod.DAYS_30 -> last.minusDays(29)
        SpendPeriod.MONTHS_12 -> YearMonth.from(last).minusMonths(11).atDay(1)
        SpendPeriod.ALL -> first
    }
    val total = buckets.sumOf { it.second }
    val maxVal = (buckets.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
        title = { Text(stringResource(R.string.spend_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (p in SpendPeriod.entries) {
                        val selected = p == period
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) palette.accent else palette.surface,
                            border = BorderStroke(1.dp, if (selected) palette.accent else palette.line),
                            onClick = { period = p }
                        ) {
                            Text(
                                stringResource(p.label),
                                Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                color = if (selected) palette.bg else palette.ink,
                                style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                Column {
                    Text(stringResource(R.string.spend_total, yen(total)), color = palette.ink, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(rangeText(from, last), color = palette.inkFaint, style = MaterialTheme.typography.labelSmall)
                    Text(stringResource(R.string.spend_anchor_note), color = palette.inkFaint, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp))
                }
                HorizontalDivider(color = palette.line)
                val byOperator = model.rows
                    .filter { it.date != null && it.date >= from && it.date <= last && (it.amount ?: 0) < 0 && it.operator != null }
                    .groupBy({ it.operator!! }, { -(it.amount ?: 0) })
                    .mapValues { it.value.sum() }
                    .entries.sortedByDescending { it.value }
                run {
                    LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(buckets) { (label, amount) ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(label, color = palette.inkSoft, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(72.dp))
                                Box(Modifier.weight(1f).height(12.dp)) {
                                    if (amount > 0) {
                                        Box(
                                            Modifier.fillMaxHeight().fillMaxWidth(amount.toFloat() / maxVal)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(if (amount == maxVal) palette.accent else palette.surface3)
                                        )
                                    }
                                }
                                Text(
                                    yen(amount),
                                    color = if (amount > 0) palette.ink else palette.inkFaint,
                                    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.End, modifier = Modifier.width(64.dp)
                                )
                            }
                        }
                        if (byOperator.isNotEmpty()) {
                            item {
                                Text(
                                    stringResource(R.string.by_operator), color = palette.ink,
                                    style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp)
                                )
                            }
                            items(byOperator) { (op, amount) ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(op, color = palette.inkSoft, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                                    Text(yen(amount), color = palette.ink, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    )
}

@Composable
private fun LedgerHeader(model: CardUiModel) {
    val palette = LocalTripPalette.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
        Text(stringResource(R.string.ledger_title), color = palette.ink, style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.ledger_count, model.rows.size), color = palette.inkFaint, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun LedgerList(model: CardUiModel, furigana: Boolean, onEditAlias: (List<StationStop>) -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalTripPalette.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(9.dp), color = palette.surface2, border = BorderStroke(1.dp, palette.line)
    ) {
        LazyColumn(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
            items(model.rows) { row ->
                LedgerRowView(row, furigana, onEditAlias)
                HorizontalDivider(color = palette.line, thickness = 0.5.dp)
            }
        }
    }
}

@Composable
private fun LedgerRowView(row: LedgerRowUi, furigana: Boolean, onEditAlias: (List<StationStop>) -> Unit) {
    val palette = LocalTripPalette.current
    val isCredit = (row.amount ?: 0) > 0
    val context = LocalContext.current
    var pickStation by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(7.dp))
                .background(if (pickStation) palette.accentSoft.copy(alpha = 0.5f) else Color.Transparent)
                .padding(vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (row.stations.isEmpty()) {
                CategoryIcon(row.category, isCredit)
            } else {
                Box {
                    Box(
                        Modifier.clip(RoundedCornerShape(6.dp)).clickable {
                            if (row.stations.size == 1) openInMaps(context, row.stations[0]) else pickStation = true
                        }
                    ) {
                        CategoryIcon(row.category, isCredit)
                    }
                    PinBadge(Modifier.align(Alignment.BottomEnd).offset(x = 5.dp, y = 5.dp), active = pickStation)
                    StationMenu(row.stations, pickStation, furigana, onDismiss = { pickStation = false }) { openInMaps(context, it) }
                }
            }
            val editable = row.stops.isNotEmpty()
            Column(
                Modifier.weight(1f)
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(enabled = editable) { onEditAlias(row.stops) }
            ) {
                // Rows without a place (purchase, top-up…) show the Japanese term like a station name, label translated below.
                val categoryJa = CATEGORY_JA.getValue(row.category)
                val placeWithCategory = row.category == RecordCategory.CHARGE && row.primary != null
                val ruby = when {
                    placeWithCategory -> categoryJa + "　" + row.primaryRuby
                    else -> row.primaryRuby ?: categoryJa
                }
                val lines = when {
                    placeWithCategory -> categoryLabels(row.category).mapIndexed { i, label -> label + "　" + (row.translations.getOrNull(i) ?: row.primary) }
                    row.primary != null -> row.translations
                    else -> categoryLabels(row.category).filter { it != Ruby.plain(ruby) }
                }
                if (furigana && Ruby.hasReading(ruby)) {
                    RubyText(ruby)
                } else {
                    Text(
                        Ruby.plain(ruby),
                        color = palette.ink,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JapaneseFont),
                        fontWeight = FontWeight.SemiBold
                    )
                }
                TranslationLines(lines, palette.inkSoft)
                Text(row.dateText, color = palette.inkFaint, style = MaterialTheme.typography.labelSmall)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    row.amount?.let { if (it > 0) "+${yen(it)}" else "−${yen(-it)}" } ?: "--",
                    color = if (isCredit) palette.good else palette.bad,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    stringResource(R.string.balance_after, yen(row.balanceAfter)),
                    color = palette.inkFaint, style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
private fun PinBadge(modifier: Modifier = Modifier, active: Boolean = false) {
    val palette = LocalTripPalette.current
    Box(
        modifier.size(18.dp).clip(CircleShape)
            .background(if (active) palette.accentInk else palette.accent)
            .border(1.5.dp, palette.surface2, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(painterResource(R.drawable.ic_pin), null, tint = palette.surface2, modifier = Modifier.size(11.dp))
    }
}

@Composable
private fun StationMenu(stations: List<MapStation>, expanded: Boolean, furigana: Boolean, onDismiss: () -> Unit, onPick: (MapStation) -> Unit) {
    val palette = LocalTripPalette.current
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        offset = DpOffset(0.dp, 6.dp),
        shape = RoundedCornerShape(9.dp),
        containerColor = palette.accentSoft,
        border = BorderStroke(1.5.dp, palette.accent),
        shadowElevation = 12.dp,
    ) {
        Text(
            stringResource(R.string.open_in_maps),
            Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            color = palette.accentInk, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold
        )
        for (station in stations) {
            DropdownMenuItem(
                leadingIcon = { Icon(painterResource(R.drawable.ic_pin), null, tint = palette.accent) },
                text = {
                    Column {
                        if (furigana && Ruby.hasReading(station.ruby)) {
                            RubyText(station.ruby, baseColor = palette.accentInk, rtColor = palette.accent, baseSize = 16.sp, baseWeight = FontWeight.Bold)
                        } else {
                            Text(station.name, color = palette.accentInk, fontFamily = JapaneseFont, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                        TranslationLines(station.translations, palette.accentInk.copy(alpha = 0.8f), 13.sp)
                    }
                },
                onClick = {
                    onDismiss()
                    onPick(station)
                }
            )
        }
    }
}

/** Searches for the station around its coordinates, so same-name stations (日本橋 Tokyo/Osaka) resolve correctly. */
private fun openInMaps(context: Context, station: MapStation) {
    val name = if (station.name.endsWith("駅")) station.name else station.name + "駅"
    val geo = Uri.parse("geo:${station.latitude},${station.longitude}?q=${Uri.encode(name)}")
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, geo))
    } catch (e: ActivityNotFoundException) {
        val web = Uri.parse("https://www.google.com/maps/search/?api=1&query=${station.latitude},${station.longitude}")
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, web)) }
    }
}

@Composable
private fun CategoryIcon(category: RecordCategory, credit: Boolean) {
    val palette = LocalTripPalette.current
    Box(
        Modifier.size(32.dp).clip(RoundedCornerShape(6.dp))
            .background(if (credit) palette.goodSoft else palette.surface3),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painterResource(
                when (category) {
                    RecordCategory.TRAIN -> R.drawable.ic_cat_train
                    RecordCategory.BUS -> R.drawable.ic_cat_bus
                    RecordCategory.SHOP -> R.drawable.ic_cat_shop
                    RecordCategory.CHARGE -> R.drawable.ic_cat_charge
                    RecordCategory.OTHER -> R.drawable.ic_cat_other
                }
            ),
            contentDescription = categoryLabel(category),
            tint = if (credit) palette.good else palette.ink,
            modifier = Modifier.size(20.dp)
        )
    }
}

/** Whether this phone can read cards right now; re-checked on every resume. */
enum class NfcState { OK, OFF, MISSING }

private val READ_AT_FMT = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm")

@Composable
private fun NfcNotice(state: NfcState, onOpenSettings: () -> Unit) {
    val palette = LocalTripPalette.current
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = palette.badSoft,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(if (state == NfcState.MISSING) R.string.nfc_missing else R.string.nfc_off),
                color = palette.bad, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
            )
            if (state == NfcState.OFF) {
                TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.open_settings), color = palette.bad, fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@Composable
private fun ProChip(onClick: () -> Unit) {
    val palette = LocalTripPalette.current
    // Free users only: outlined with an up arrow, so it reads as "upgrade to Pro".
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, palette.accent),
        onClick = onClick,
    ) {
        Row(Modifier.padding(start = 7.dp, end = 10.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_arrow_up), null, tint = palette.accent, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(3.dp))
            Text(
                "PRO", color = palette.accent, fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
            )
        }
    }
}

/** Solid brass "PRO" mark shown right of the app name once Pro is unlocked. */
@Composable
private fun ProBadge(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalTripPalette.current
    // Not Surface(onClick): that forces a 48dp touch height and pushed the mark up off the baseline.
    Box(modifier.clip(RoundedCornerShape(3.dp)).background(palette.accent).clickable(onClick = onClick)) {
        Text(
            "PRO", color = palette.bg, fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp, letterSpacing = 0.2.sp),
            modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp),
        )
    }
}

@Composable
private fun ProDialog(billing: PlayBilling, onBuy: (String) -> Boolean, onDismiss: () -> Unit) {
    val palette = LocalTripPalette.current
    val context = LocalContext.current
    var unavailable by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { billing.refresh() }
    fun buy(id: String) { unavailable = !onBuy(id) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
        title = { Text(stringResource(R.string.pro_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.pro_intro), color = palette.inkSoft, style = MaterialTheme.typography.bodyMedium)
                for (feature in listOf(R.string.pro_feature_trips, R.string.pro_feature_names, R.string.pro_feature_maps, R.string.pro_feature_alias, R.string.pro_feature_future)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("✓", color = palette.accentInk, fontWeight = FontWeight.Bold)
                        Text(stringResource(feature), color = palette.ink, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (ProAccess.purchasedPro) {
                    Text(stringResource(R.string.pro_owned), color = palette.accentInk, fontWeight = FontWeight.SemiBold)
                } else {
                    Button(onClick = { buy(PlayBilling.PRO) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)) {
                        val price = billing.prices[PlayBilling.PRO]
                        Text(if (price != null) stringResource(R.string.pro_buy_price, price) else stringResource(R.string.pro_buy))
                    }
                    TextButton(onClick = { billing.refresh() }, contentPadding = PaddingValues(0.dp), modifier = Modifier.widthIn(min = 1.dp)) {
                        Text(stringResource(R.string.pro_restore))
                    }
                }
                // Roadmap preview, kept visually apart from what Pro includes today (store copy only lists shipped features).
                HorizontalDivider(color = palette.line)
                Text(stringResource(R.string.pro_soon_title), color = palette.ink, fontWeight = FontWeight.SemiBold)
                for (soon in listOf(R.string.pro_soon_widget)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("•", color = palette.inkFaint)
                        Text(stringResource(soon), color = palette.inkSoft, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Text(stringResource(R.string.pro_soon_note), color = palette.inkFaint, style = MaterialTheme.typography.bodySmall)
                HorizontalDivider(color = palette.line)
                Text(stringResource(R.string.tip_title), color = palette.ink, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.tip_intro), color = palette.inkSoft, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (id in PlayBilling.TIPS) {
                        OutlinedButton(onClick = { buy(id) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp), shape = RoundedCornerShape(8.dp)) {
                            Text(billing.prices[id] ?: "☕", maxLines = 1)
                        }
                    }
                }
                if (billing.thanked) {
                    Text(stringResource(R.string.tip_thanks), color = palette.accentInk, fontWeight = FontWeight.SemiBold)
                }
                if (unavailable) {
                    Text(stringResource(R.string.billing_unavailable), color = palette.inkSoft, style = MaterialTheme.typography.bodySmall)
                }
                ProAccess.debugOverride?.let { forced ->
                    HorizontalDivider(color = palette.line)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Debug: force Pro", color = palette.inkFaint, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Switch(checked = forced, onCheckedChange = { ProAccess.setDebugForce(context, it) })
                    }
                }
            }
        }
    )
    DisposableEffect(Unit) { onDispose { billing.thanked = false } }
}

@Composable
private fun AboutDialog(onDismiss: () -> Unit) {
    val palette = LocalTripPalette.current
    val context = LocalContext.current
    @Composable
    fun Header(id: Int) = Text(stringResource(id), color = palette.ink, fontWeight = FontWeight.SemiBold)
    @Composable
    fun Body(text: String) = Text(text, color = palette.inkSoft, style = MaterialTheme.typography.bodyMedium)
    @Composable
    fun Link(label: String, onClick: () -> Unit) =
        TextButton(onClick = onClick, contentPadding = PaddingValues(0.dp), modifier = Modifier.widthIn(min = 1.dp)) { Text("$label ›", fontWeight = FontWeight.SemiBold) }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
        title = { Text(stringResource(R.string.about_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("TripJP", color = palette.ink, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Body(stringResource(R.string.version_value, BuildConfig.VERSION_NAME))
                HorizontalDivider(color = palette.line)
                Header(R.string.disclaimer_header)
                Body(stringResource(R.string.disclaimer_body))
                HorizontalDivider(color = palette.line)
                Header(R.string.privacy_header)
                Body(stringResource(R.string.privacy_body))
                Link(stringResource(R.string.privacy_policy)) { openUrl(context, AppLinks.PRIVACY_POLICY) }
                HorizontalDivider(color = palette.line)
                Header(R.string.licenses_header)
                Body(stringResource(R.string.license_gpl))
                Link(stringResource(R.string.source_code)) { openUrl(context, AppLinks.SOURCE_CODE) }
                Text(stringResource(R.string.license_attributions), color = palette.inkFaint, style = MaterialTheme.typography.bodySmall)
            }
        }
    )
}
