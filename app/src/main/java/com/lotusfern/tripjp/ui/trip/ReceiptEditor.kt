package com.lotusfern.tripjp.ui.trip

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.lotusfern.tripjp.tax.TaxReason
import androidx.core.content.FileProvider
import com.lotusfern.tripjp.R
import com.lotusfern.tripjp.data.ReceiptCategory
import com.lotusfern.tripjp.data.ReceiptEntity
import com.lotusfern.tripjp.data.ReceiptItemEntity
import com.lotusfern.tripjp.data.RefundStatus
import com.lotusfern.tripjp.data.TripEntity
import com.lotusfern.tripjp.ocr.ParsedReceipt
import com.lotusfern.tripjp.ocr.ReceiptOcr
import com.lotusfern.tripjp.ocr.ReceiptParser
import com.lotusfern.tripjp.ocr.StoreMemory
import com.lotusfern.tripjp.translate.ItemTranslator
import com.lotusfern.tripjp.tax.TaxFreeJudge
import com.lotusfern.tripjp.tax.TaxFreeRules
import com.lotusfern.tripjp.tax.TaxStatus
import com.lotusfern.tripjp.ui.theme.LocalTripPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/** Editable copy of an item row (prices as text while typing). */
private class ItemDraft(name: String, price: String, rate: Int?, consumable: Boolean?, usedUp: Boolean, quantity: Int = 1) {
    var name by mutableStateOf(name)
    var quantity by mutableStateOf(quantity.toString())
    var price by mutableStateOf(price)
    var rate by mutableStateOf(rate)
    var consumable by mutableStateOf(consumable)
    var usedUp by mutableStateOf(usedUp)
    fun toEntity(receiptId: Long) = ReceiptItemEntity(
        receiptId = receiptId, position = 0, name = name.trim(), priceYen = price.toIntOrNull() ?: 0,
        taxRate = rate, consumable = consumable, usedUp = consumable == true && usedUp,
        quantity = quantity.toIntOrNull()?.coerceIn(1, 999) ?: 1,
    )
}

private fun parseTime(s: String): Int? {
    val m = Regex("""^(\d{1,2})[:：](\d{2})$""").find(s.trim()) ?: return null
    val h = m.groupValues[1].toInt(); val min = m.groupValues[2].toInt()
    return if (h in 0..23 && min in 0..59) h * 60 + min else null
}

@OptIn(ExperimentalLayoutApi::class)
@Suppress("ProduceStateDoesNotAssignValue") // value is assigned from withContext; lint misreads it
@Composable
fun ReceiptEditorScreen(
    trip: TripEntity,
    existing: ReceiptEntity?,
    existingItems: List<ReceiptItemEntity>,
    existingPhoto: File?,
    tripReceipts: List<ReceiptEntity>,
    startWith: AddMethod?,
    today: LocalDate,
    readOnly: Boolean,
    onCancel: () -> Unit,
    onSave: (ReceiptEntity, List<ReceiptItemEntity>, newPhoto: Uri?, removePhoto: Boolean) -> Unit,
    onDelete: (ReceiptEntity) -> Unit,
) {
    val palette = LocalTripPalette.current
    val context = LocalContext.current
    val editable = !readOnly && trip.isActive

    var store by rememberSaveable { mutableStateOf(existing?.storeName ?: "") }
    var date by remember { mutableStateOf(existing?.let { LocalDate.ofEpochDay(it.purchaseEpochDay) } ?: today.coerceIn(trip)) }
    var time by rememberSaveable { mutableStateOf(existing?.purchaseMinute?.let { "%02d:%02d".format(it / 60, it % 60) } ?: "") }
    var total by rememberSaveable { mutableStateOf(existing?.totalYen?.toString() ?: "") }
    var tax8 by rememberSaveable { mutableStateOf(existing?.tax8Yen?.toString() ?: "") }
    var tax10 by rememberSaveable { mutableStateOf(existing?.tax10Yen?.toString() ?: "") }
    var category by rememberSaveable { mutableStateOf(existing?.category ?: ReceiptCategory.SHOPPING.name) }
    /** [PaymentMethod] name, read from the receipt or tapped. */
    var payment by rememberSaveable { mutableStateOf(existing?.payment) }
    var marker by rememberSaveable { mutableStateOf(existing?.taxFreeMarker ?: false) }
    var passport by rememberSaveable { mutableStateOf(existing?.passportShown) }
    var override by rememberSaveable { mutableStateOf(existing?.eligibilityOverride) }
    var missing by rememberSaveable { mutableStateOf(existing?.missingGoods ?: false) }
    var refund by rememberSaveable { mutableStateOf(existing?.refundStatus ?: RefundStatus.NONE.name) }
    var refundActual by rememberSaveable { mutableStateOf(existing?.refundActualYen?.toString() ?: "") }
    var note by rememberSaveable { mutableStateOf(existing?.note ?: "") }
    var receiptNo by rememberSaveable { mutableStateOf(existing?.receiptNo ?: "") }
    /** Duplicate found on save: exact = same receipt number (blocked), maybe = same store/day/time/total (can save anyway). */
    var dupExact by remember { mutableStateOf<ReceiptEntity?>(null) }
    var dupMaybe by remember { mutableStateOf<ReceiptEntity?>(null) }
    val items = remember {
        mutableStateListOf<ItemDraft>().apply {
            existingItems.forEach { add(ItemDraft(it.name, it.priceYen.toString(), it.taxRate, it.consumable, it.usedUp, it.quantity)) }
        }
    }
    var newPhoto by remember { mutableStateOf<Uri?>(null) }
    var removePhoto by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showPhoto by remember { mutableStateOf(false) }
    /** In-app camera (redesign); the phone's camera app stays as the fallback. */
    var capturing by remember { mutableStateOf(startWith == AddMethod.CAMERA) }
    var ocrText by remember { mutableStateOf(existing?.ocrText) }
    var regNo by remember { mutableStateOf(existing?.storeKey?.takeIf { it.matches(Regex("T\\d{13}")) }) }
    var unsure by remember { mutableStateOf<Set<ParsedReceipt.Field>>(emptySet()) }
    var reading by remember { mutableStateOf(false) }
    var ocrFailed by remember { mutableStateOf(false) }
    var ocrMulti by remember { mutableStateOf(false) }
    var ocrCut by remember { mutableStateOf(false) }
    val ocr = remember { ReceiptOcr.create(context.applicationContext) }
    val storeMemory = remember { StoreMemory(context.applicationContext) }
    var ocrPhone by remember { mutableStateOf<String?>(null) }
    /** Store name as OCR proposed it; if the user changes it, the correction is remembered on save. */
    var ocrStore by remember { mutableStateOf<String?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    /** Reads the photo and fills only empty fields; never overwrites what the user typed. */
    fun runOcr(uri: Uri?, file: File?, overwrite: Boolean = false) {
        if (reading) return
        reading = true; ocrFailed = false; ocrMulti = false; ocrCut = false
        scope.launch {
            val out = ocr.read(uri, file)
            reading = false
            if (out == null) { ocrFailed = true; return@launch }
            val p = out.parsed
            ocrMulti = out.multipleReceipts
            ocrCut = out.cutEdges.isNotEmpty() && !out.multipleReceipts // side by side receipts touch the border anyway
            ocrPhone = p.phone
            val remembered = storeMemory.lookup(p.registrationNo, p.phone)
            val proposed = remembered ?: p.storeName
            if (overwrite || store.isBlank()) proposed?.let { store = it }
            ocrStore = proposed
            if (overwrite || total.isBlank()) p.totalYen?.let { total = it.toString() }
            if (overwrite || tax8.isBlank()) p.tax8Yen?.let { tax8 = it.toString() }
            if (overwrite || tax10.isBlank()) p.tax10Yen?.let { tax10 = it.toString() }
            if (overwrite || time.isBlank()) p.minute?.let { time = "%02d:%02d".format(it / 60, it % 60) }
            if (overwrite || existing == null) p.date?.let { date = it }
            if (p.taxFreeMark) marker = true
            p.registrationNo?.let { regNo = it }
            if (overwrite || receiptNo.isBlank()) p.receiptNo?.let { receiptNo = it }
            if (overwrite || payment == null) com.lotusfern.tripjp.ocr.PaymentDetector.detect(out.rawText.lines())?.let { payment = it.name }
            if ((overwrite || items.none { it.name.isNotBlank() }) && p.items.isNotEmpty()) {
                items.clear()
                p.items.forEach { items.add(ItemDraft(it.name, it.priceYen.toString(), it.taxRate, null, false, it.quantity)) }
            }
            ocrText = out.rawText
            unsure = if (remembered != null) p.unsure - ParsedReceipt.Field.STORE else p.unsure
        }
    }
    // Goods-name translation (app language). null translator = app in Japanese.
    val translator = remember { ItemTranslator.forAppLocale(context) }
    androidx.compose.runtime.DisposableEffect(translator) { onDispose { translator?.close() } }
    /** null = checking, true = model ready, false = needs a download (mobile data: user taps). */
    var trReady by remember { mutableStateOf<Boolean?>(null) }
    var trDownloading by remember { mutableStateOf(false) }
    fun downloadModel(allowMobile: Boolean) {
        val t = translator ?: return
        trDownloading = true
        scope.launch { trReady = t.download(allowMobile); trDownloading = false }
    }
    LaunchedEffect(translator) {
        val t = translator ?: return@LaunchedEffect
        trReady = t.isModelReady()
        if (trReady == false && ItemTranslator.onWifi(context)) downloadModel(allowMobile = false)
    }
    // Dictionary works offline at once; ML Kit only adds the words it doesn't know once its model is in.
    LaunchedEffect(trReady) { translator?.modelReady = trReady == true }
    /** Bumped when the user fixes a translation, so rows translate again. */
    var trVersion by remember { mutableStateOf(0) }
    val translate: (suspend (String) -> String?)? = if (translator != null) ({ translator.translate(it) }) else null
    val storeTranslated by produceState<String?>(null, store, translate != null) {
        value = translator?.storeLocal(store)
        if (translator == null || translate == null || store.isBlank()) return@produceState
        kotlinx.coroutines.delay(400)
        value = translator.translateStore(store) ?: value
    }
    /** Save was pressed with a required field missing: show the errors. */
    var tried by remember { mutableStateOf(false) }

    // Camera writes into a cache file shared through FileProvider; no CAMERA permission needed.
    var pendingCamera by remember { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) { newPhoto = pendingCamera; removePhoto = false; runOcr(pendingCamera, null) }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { newPhoto = uri; removePhoto = false; runOcr(uri, null) }
    }
    fun takePhoto() {
        val f = File(context.cacheDir, "camera/${System.currentTimeMillis()}.jpg").apply { parentFile?.mkdirs() }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", f)
        pendingCamera = uri
        camera.launch(uri)
    }
    fun pickPhoto() = gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    LaunchedEffect(Unit) {
        when (startWith) {
            AddMethod.CAMERA -> Unit // shown by the in-app capture screen
            AddMethod.GALLERY -> pickPhoto()
            else -> Unit
        }
    }

    val draft = ReceiptEntity(
        id = existing?.id ?: -1, tripId = trip.id, category = category, storeName = store.ifBlank { null },
        storeKey = regNo ?: TaxFreeRules.storeKey(store), purchaseEpochDay = date.toEpochDay(), purchaseMinute = parseTime(time),
        totalYen = total.toIntOrNull() ?: 0, tax8Yen = tax8.toIntOrNull(), tax10Yen = tax10.toIntOrNull(), taxFreeMarker = marker,
        passportShown = passport, eligibilityOverride = override, missingGoods = missing, refundStatus = refund,
        refundActualYen = refundActual.toIntOrNull(), photoFile = existing?.photoFile, ocrText = ocrText,
        parserVersion = if (ocrText != existing?.ocrText) ReceiptParser.VERSION else existing?.parserVersion, note = note.ifBlank { null },
        createdAtMillis = existing?.createdAtMillis ?: 0, updatedAtMillis = existing?.updatedAtMillis ?: 0,
        receiptNo = receiptNo.trim().ifEmpty { null }, payment = payment,
    )
    val draftItems = items.map { it.toEntity(draft.id) }
    val others = tripReceipts.filter { it.id != draft.id }
    val judgement = TaxFreeJudge.judge(draft, draftItems, others + draft, today)
    val valid = total.toIntOrNull() != null

    val photo by produceState<ImageBitmap?>(null, newPhoto, removePhoto, existingPhoto) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                when {
                    newPhoto != null -> context.contentResolver.openInputStream(newPhoto!!)?.use { BitmapFactory.decodeStream(it, null, opts) }
                    !removePhoto && existingPhoto != null -> BitmapFactory.decodeFile(existingPhoto.path, opts)
                    else -> null
                }?.asImageBitmap()
            }.getOrNull()
        }
    }

    if (capturing) {
        CaptureScreen(
            title = trip.name + " · " + fmtShort(date.toEpochDay()),
            onPhoto = { uri -> capturing = false; newPhoto = uri; removePhoto = false; runOcr(uri, null) },
            onGallery = { capturing = false; pickPhoto() },
            onManual = { capturing = false },
            onSystemCamera = { capturing = false; takePhoto() },
            onClose = { capturing = false },
        )
        return
    }
    BackHandler(onBack = onCancel)
    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(if (existing == null) R.string.receipt_new else R.string.receipt), onCancel) {
            if (editable) Button(
                onClick = {
                    if (!valid) { tried = true; return@Button }
                    dupExact = others.firstOrNull { sameStoreDay(it, draft) && draft.receiptNo != null && it.receiptNo == draft.receiptNo }
                    dupMaybe = if (dupExact != null) null else others.firstOrNull {
                        sameStoreDay(it, draft) && it.totalYen == draft.totalYen && it.purchaseMinute == draft.purchaseMinute &&
                            (draft.receiptNo == null || it.receiptNo == null)
                    }
                    if (dupExact == null && dupMaybe == null) {
                        if (store.isNotBlank() && store != ocrStore) storeMemory.remember(regNo, ocrPhone, store)
                        onSave(draft.copy(id = existing?.id ?: 0), draftItems, newPhoto, removePhoto)
                    }
                },
                shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(horizontal = 18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.bg),
            ) { Text(stringResource(R.string.save), fontWeight = FontWeight.Bold) }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Summary: photo, store (with translation), date, total.
            HeroCard {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(
                        Modifier.width(84.dp).height(112.dp).clip(RoundedCornerShape(8.dp)).background(palette.bannerChip)
                            .clickable(enabled = photo != null || editable) { if (photo != null) showPhoto = true else capturing = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        photo?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                            ?: TripIcon(R.drawable.ic_tr_camera, palette.bannerMuted, 28)
                    }
                    Column(Modifier.weight(1f).heightIn(min = 112.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(store.ifBlank { stringResource(R.string.receipt_no_store) }, color = palette.bannerInk, fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium, maxLines = 3)
                        storeTranslated?.let { Text(it, color = palette.bannerMuted, style = MaterialTheme.typography.bodySmall, maxLines = 2) }
                        Text(fmtShort(date.toEpochDay()) + (parseTime(time)?.let { " · %02d:%02d".format(it / 60, it % 60) } ?: ""),
                            color = palette.bannerMuted, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.weight(1f))
                        Text(total.toIntOrNull()?.let { yen(it) } ?: "¥ —", color = palette.bannerInk, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp)
                    }
                }
            }
            if (editable) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (photo != null) {
                        ActionButton(R.drawable.ic_tr_camera, stringResource(R.string.receipt_retake), Modifier.weight(1f)) { capturing = true }
                        ActionButton(R.drawable.ic_tr_refresh, stringResource(R.string.receipt_read_again_short), Modifier.weight(1f), enabled = !reading) {
                            runOcr(newPhoto, if (newPhoto == null) existingPhoto else null, overwrite = true)
                        }
                        ActionButton(R.drawable.ic_tr_trash, stringResource(R.string.receipt_remove_short), Modifier.weight(1f), tint = palette.inkSoft) {
                            newPhoto = null; removePhoto = true
                        }
                    } else {
                        ActionButton(R.drawable.ic_tr_camera, stringResource(R.string.receipt_add_camera), Modifier.weight(1f)) { capturing = true }
                        ActionButton(R.drawable.ic_tr_image, stringResource(R.string.receipt_add_gallery), Modifier.weight(1f)) { pickPhoto() }
                    }
                }
                Text(stringResource(R.string.receipt_photo_note), color = palette.inkFaint, style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(start = 4.dp))
            }
            if (reading) Banner(stringResource(R.string.ocr_reading), palette.accentSoft, palette.ink)
            if (ocrFailed) Banner(stringResource(R.string.ocr_failed), palette.surface3, palette.ink)
            if (ocrMulti && !reading) Banner(stringResource(R.string.ocr_multi), WARN_BG, WARN_INK)
            if (ocrCut && !reading) Banner(stringResource(R.string.ocr_cut), WARN_BG, WARN_INK)
            if (unsure.isNotEmpty() && !reading) Banner(stringResource(R.string.ocr_check), WARN_BG, WARN_INK)

            // Tax-free check
            Surface(shape = RoundedCornerShape(14.dp), color = palette.surface, border = BorderStroke(1.dp, palette.line), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(judgement.effective, 12)
                        Text("  " + stringResource(R.string.tax_status_title, statusLabel(judgement.effective)), Modifier.weight(1f), color = palette.ink,
                            fontWeight = FontWeight.Bold)
                    }
                    if (judgement.estimateYen > 0) {
                        Text(stringResource(R.string.trip_estimate_value, yen(judgement.estimateYen)), color = palette.accent, fontWeight = FontWeight.SemiBold)
                    }
                    val below = TaxReason.BELOW_THRESHOLD in judgement.reasons
                    if (below) {
                        Text(stringResource(R.string.tax_progress, yen(judgement.storeDayPreTax)), color = palette.inkSoft, style = MaterialTheme.typography.bodySmall)
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { (judgement.storeDayPreTax / TaxFreeRules.MIN_PRE_TAX_PER_STORE_DAY.toFloat()).coerceIn(0f, 1f) },
                            color = statusColor(judgement.effective), trackColor = palette.surface3, drawStopIndicator = {},
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                        )
                        Row { Text(yen(judgement.storeDayPreTax), Modifier.weight(1f), color = palette.inkFaint, fontSize = 11.sp)
                            Text(yen(TaxFreeRules.MIN_PRE_TAX_PER_STORE_DAY), color = palette.inkFaint, fontSize = 11.sp) }
                    }
                    if (judgement.overridden) Text(stringResource(R.string.tax_overridden), color = palette.inkSoft, style = MaterialTheme.typography.bodySmall)
                    judgement.reasons.filter { !(below && it == TaxReason.BELOW_THRESHOLD) }.forEach {
                        Text("• " + reasonLabel(it), color = palette.inkSoft, style = MaterialTheme.typography.bodySmall)
                    }
                    if (editable && TaxFreeRules.MAX_DAYS_FROM_PURCHASE >= today.toEpochDay() - date.toEpochDay()) {
                        Text(stringResource(R.string.tax_set_manually), color = palette.inkFaint, style = MaterialTheme.typography.labelSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(override == "ELIGIBLE", { override = if (override == "ELIGIBLE") null else "ELIGIBLE" }, { Text(stringResource(R.string.tax_set_eligible)) })
                            FilterChip(override == "NOT_ELIGIBLE", { override = if (override == "NOT_ELIGIBLE") null else "NOT_ELIGIBLE" }, { Text(stringResource(R.string.tax_set_not_eligible)) })
                            if (override != null) TextButton(onClick = { override = null }) { Text(stringResource(R.string.tax_reset)) }
                        }
                    }
                }
            }

            // Details
            SectionLabel(stringResource(R.string.details_title))
            ListCard {
                FieldRow(stringResource(R.string.receipt_store), store, { store = it.take(60); unsure = unsure - ParsedReceipt.Field.STORE }, editable,
                    check = ParsedReceipt.Field.STORE in unsure, placeholder = if (editable) stringResource(R.string.receipt_store_hint) else null)
                HorizontalDivider(color = palette.line)
                DateTimeRow(stringResource(R.string.receipt_date) + " *", date, editable, { date = it }, time,
                    { time = it.take(5); unsure = unsure - ParsedReceipt.Field.TIME },
                    timeCheck = ParsedReceipt.Field.TIME in unsure && time.isNotEmpty(), timeError = time.isNotBlank() && parseTime(time) == null)
                if (date.toEpochDay() < trip.startEpochDay || date.toEpochDay() > trip.departEpochDay) {
                    Banner(stringResource(R.string.receipt_outside), WARN_BG, WARN_INK)
                    Spacer(Modifier.height(8.dp))
                }
                HorizontalDivider(color = palette.line)
                FieldRow(stringResource(R.string.receipt_total) + " *", total, { total = it.filter { c -> c.isDigit() || c == '-' }.take(9); unsure = unsure - ParsedReceipt.Field.TOTAL },
                    editable, check = ParsedReceipt.Field.TOTAL in unsure && total.isNotEmpty(), error = (tried || total.isNotEmpty()) && !valid,
                    prefix = "¥", keyboard = KeyboardType.Number, bold = true)
                if (tried && !valid) Text(stringResource(R.string.field_required), color = palette.bad, style = MaterialTheme.typography.bodySmall)
                HorizontalDivider(color = palette.line)
                val taxCheck = ParsedReceipt.Field.TAX in unsure && (tax8 + tax10).isNotEmpty()
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.tax_label), Modifier.width(104.dp), color = palette.inkSoft, style = MaterialTheme.typography.bodyMedium)
                    MiniField("8%", tax8, { tax8 = it.filter(Char::isDigit).take(8); unsure = unsure - ParsedReceipt.Field.TAX }, editable, taxCheck, Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    MiniField("10%", tax10, { tax10 = it.filter(Char::isDigit).take(8); unsure = unsure - ParsedReceipt.Field.TAX }, editable, taxCheck, Modifier.weight(1f))
                }
                Text(stringResource(R.string.receipt_tax_hint), color = palette.inkFaint, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(bottom = 8.dp))
                HorizontalDivider(color = palette.line)
                FieldRow(stringResource(R.string.receipt_no), receiptNo, { receiptNo = it.take(30) }, editable)
            }

            // Payment (for the spending view)
            SectionLabel(stringResource(R.string.expense_payment))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                com.lotusfern.tripjp.data.PaymentMethod.entries.forEach { m ->
                    Pill(paymentLabel(m), payment == m.name) { if (editable) payment = if (payment == m.name) null else m.name }
                }
            }

            // Category
            SectionLabel(stringResource(R.string.receipt_category) + " *")
            ReceiptCategory.entries.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { c ->
                        val on = category == c.name
                        Surface(
                            onClick = { category = c.name }, enabled = editable, shape = RoundedCornerShape(12.dp),
                            color = if (on) palette.accentSoft else palette.surface, border = BorderStroke(if (on) 2.dp else 1.dp, if (on) palette.accent else palette.line),
                            modifier = Modifier.weight(1f).height(64.dp),
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                TripIcon(categoryIcon(c), if (on) palette.accentInk else palette.inkSoft, 20)
                                Text(categoryLabel(c), color = if (on) palette.accentInk else palette.inkSoft, fontSize = 12.sp, maxLines = 1,
                                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                            }
                        }
                    }
                }
            }

            // Goods
            SectionLabel(stringResource(R.string.goods_count, items.count { it.name.isNotBlank() }))
            ListCard {
                Text(stringResource(R.string.items_hint), color = palette.inkFaint, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 10.dp))
                if (translate != null) Text(stringResource(R.string.tr_note), color = palette.inkFaint, style = MaterialTheme.typography.labelSmall)
                if (translator != null && trReady == false && items.any { it.name.isNotBlank() }) {
                    Text(
                        stringResource(if (trDownloading) R.string.tr_downloading else R.string.tr_download),
                        color = palette.accent, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.clickable(enabled = !trDownloading) { downloadModel(allowMobile = true) },
                    )
                }
                items.forEachIndexed { i, it ->
                    ItemRow(it, editable, translate, trVersion, onRemove = { items.removeAt(i) },
                        onFixTranslation = translator?.let { t -> { name, text -> t.remember(name, text); trVersion++ } })
                    HorizontalDivider(color = palette.line)
                }
                if (editable) TextButton(onClick = { items.add(ItemDraft("", "", null, null, false)) }, contentPadding = PaddingValues(0.dp)) {
                    Text(stringResource(R.string.items_add), color = palette.accent, fontWeight = FontWeight.SemiBold)
                }
            }

            // At the shop
            SectionLabel(stringResource(R.string.at_shop_title))
            ListCard {
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.tax_marker), Modifier.weight(1f), color = palette.ink, style = MaterialTheme.typography.bodyMedium)
                    Switch(marker, { marker = it }, enabled = editable)
                }
                HorizontalDivider(color = palette.line)
                Text(stringResource(R.string.tax_passport_q), color = palette.ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
                Segmented(listOf("YES" to stringResource(R.string.answer_yes), "NO" to stringResource(R.string.answer_no), "UNKNOWN" to stringResource(R.string.answer_unknown)),
                    passport, editable) { v -> passport = if (passport == v) null else v }
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = palette.line)
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.receipt_missing_goods), Modifier.weight(1f), color = palette.ink, style = MaterialTheme.typography.bodyMedium)
                    Switch(missing, { missing = it }, enabled = editable)
                }
                if (judgement.usedUp) { Banner(stringResource(R.string.warn_used_up), palette.badSoft, palette.ink); Spacer(Modifier.height(8.dp)) }
                if (missing) { Banner(stringResource(R.string.warn_missing_goods), palette.badSoft, palette.ink); Spacer(Modifier.height(8.dp)) }
            }

            // Refund progress (editable even after the trip ended, so the refund can be recorded later)
            SectionLabel(stringResource(R.string.refund_title))
            ListCard {
                RefundSteps(refundOf(refund), !readOnly) { refund = it.name }
                if (refund == RefundStatus.REFUNDED.name) {
                    HorizontalDivider(color = palette.line)
                    FieldRow(stringResource(R.string.refund_actual), refundActual, { refundActual = it.filter(Char::isDigit).take(8) }, !readOnly,
                        prefix = "¥", keyboard = KeyboardType.Number)
                }
            }
            OutlinedTextField(note, { note = it.take(200) }, Modifier.fillMaxWidth(), enabled = !readOnly, label = { Text(stringResource(R.string.receipt_note)) },
                shape = RoundedCornerShape(12.dp))
            Text(stringResource(R.string.tax_disclaimer), color = palette.inkFaint, style = MaterialTheme.typography.bodySmall)

            if (!readOnly && trip.isActive.not() && existing != null) {
                Button(onClick = { onSave(draft, draftItems, null, false) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.save)) }
            }
            if (editable && existing != null) {
                TextButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.receipt_delete), color = palette.bad) }
            }
        }
    }

    if (showPhoto) {
        PhotoViewer(uri = newPhoto, file = if (newPhoto == null && !removePhoto) existingPhoto else null, onClose = { showPhoto = false })
    }
    dupExact?.let { d ->
        AlertDialog(
            onDismissRequest = { dupExact = null },
            title = { Text(stringResource(R.string.dup_title)) },
            text = { Text(stringResource(R.string.dup_exact, d.storeName ?: "", fmtDay(d.purchaseEpochDay), yen(d.totalYen))) },
            confirmButton = { TextButton(onClick = { dupExact = null }) { Text(stringResource(android.R.string.ok)) } },
        )
    }
    dupMaybe?.let { d ->
        AlertDialog(
            onDismissRequest = { dupMaybe = null },
            title = { Text(stringResource(R.string.dup_title)) },
            text = { Text(stringResource(R.string.dup_maybe, d.storeName ?: "", fmtDay(d.purchaseEpochDay), yen(d.totalYen))) },
            confirmButton = {
                TextButton(onClick = {
                    dupMaybe = null
                    if (store.isNotBlank() && store != ocrStore) storeMemory.remember(regNo, ocrPhone, store)
                    onSave(draft.copy(id = existing?.id ?: 0), draftItems, newPhoto, removePhoto)
                }) {
                    Text(stringResource(R.string.dup_save_anyway))
                }
            },
            dismissButton = { TextButton(onClick = { dupMaybe = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (confirmDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.receipt_delete)) },
            text = { Text(stringResource(R.string.receipt_delete_confirm)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete(existing) }) { Text(stringResource(R.string.receipt_delete), color = palette.bad) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Suppress("ProduceStateDoesNotAssignValue") // value is assigned after the early returns; lint misreads it
@Composable
private fun ItemRow(
    item: ItemDraft, editable: Boolean, translate: (suspend (String) -> String?)?, trVersion: Int, onRemove: () -> Unit,
    onFixTranslation: ((name: String, translation: String) -> Unit)?,
) {
    val palette = LocalTripPalette.current
    var fixing by remember { mutableStateOf(false) }
    // Translation shown under the Japanese name; waits a moment while typing.
    val translated by produceState<String?>(null, item.name, translate != null, trVersion) {
        value = null
        if (translate == null || item.name.isBlank()) return@produceState
        kotlinx.coroutines.delay(400)
        value = translate(item.name)
    }
    Column(Modifier.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                InlineField(item.name, { item.name = it.take(60) }, editable, placeholder = stringResource(R.string.item_name))
                // Tap the translation to fix it; the fix is remembered for this goods name.
                val canFix = onFixTranslation != null && item.name.isNotBlank()
                (translated ?: if (canFix && editable) "＋" else null)?.let {
                    Text(it, color = palette.inkFaint, style = MaterialTheme.typography.bodySmall,
                        modifier = if (canFix) Modifier.clickable { fixing = true } else Modifier)
                }
            }
            // "¥" goes in the placeholder-free label so it sits right next to the number.
            Text("¥", color = palette.inkFaint)
            InlineField(item.price, { item.price = it.filter { c -> c.isDigit() || c == '-' }.take(9) }, editable, Modifier.width(80.dp),
                keyboard = KeyboardType.Number, bold = true, placeholder = stringResource(R.string.item_price))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.Center) {
            // Quantity, and the unit price when more than one: "×2  @¥116".
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("×", color = palette.inkFaint)
                InlineField(item.quantity, { item.quantity = it.filter { c -> c.isDigit() }.take(3) }, editable, Modifier.width(36.dp),
                    keyboard = KeyboardType.Number, placeholder = "1")
                val q = item.quantity.toIntOrNull() ?: 1
                val total = item.price.toIntOrNull()
                if (q > 1 && total != null) Text("@" + yen(total / q), color = palette.inkFaint, style = MaterialTheme.typography.bodySmall)
            }
            listOf(8, 10).forEach { r -> SmallChip("$r%", item.rate == r, editable) { item.rate = if (item.rate == r) null else r } }
            SmallChip(stringResource(R.string.item_consumable), item.consumable == true, editable) {
                item.consumable = if (item.consumable == true) null else true
                if (item.consumable != true) item.usedUp = false
            }
            if (item.consumable == true) SmallChip(stringResource(R.string.item_used_up), item.usedUp, editable) { item.usedUp = !item.usedUp }
            if (editable) Text(stringResource(R.string.item_remove), color = palette.bad, style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.clickable(onClick = onRemove).padding(horizontal = 6.dp, vertical = 6.dp))
        }
        if (fixing && onFixTranslation != null) {
            var text by remember { mutableStateOf(translated?.removePrefix("≈ ") ?: "") }
            AlertDialog(
                onDismissRequest = { fixing = false },
                title = { Text(item.name, maxLines = 2) },
                text = { OutlinedTextField(text, { text = it.take(60) }, singleLine = true, label = { Text(stringResource(R.string.item_translation)) }) },
                confirmButton = { TextButton(onClick = { onFixTranslation(item.name, text); fixing = false }) { Text(stringResource(R.string.save)) } },
                dismissButton = { TextButton(onClick = { fixing = false }) { Text(stringResource(R.string.cancel)) } },
            )
        }
        val suggest = item.consumable == null && TaxFreeRules.suggestsConsumable(item.toEntity(0))
        if (suggest && editable) {
            Text(stringResource(R.string.item_consumable_suggest), color = palette.accent, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.clickable { item.consumable = true })
        }
    }
}

@Composable
private fun SmallChip(text: String, on: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val p = LocalTripPalette.current
    Surface(onClick = onClick, enabled = enabled, shape = RoundedCornerShape(8.dp), color = if (on) p.accentSoft else Color.Transparent,
        border = BorderStroke(1.dp, if (on) p.accent else p.line)) {
        Text(text, Modifier.padding(horizontal = 10.dp, vertical = 5.dp), color = if (on) p.accentInk else p.inkSoft, style = MaterialTheme.typography.labelMedium)
    }
}

/** Borderless text input used inside list rows; yellow when the OCR was unsure. */
@Composable
private fun InlineField(
    value: String, onChange: (String) -> Unit, enabled: Boolean, modifier: Modifier = Modifier, check: Boolean = false, error: Boolean = false,
    prefix: String? = null, placeholder: String? = null, keyboard: KeyboardType = KeyboardType.Text, end: Boolean = false, bold: Boolean = false,
) {
    val p = LocalTripPalette.current
    val style = MaterialTheme.typography.bodyLarge.copy(color = if (error) p.bad else p.ink, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        textAlign = if (end) TextAlign.End else TextAlign.Start)
    BasicTextField(
        value, onChange, modifier, enabled = enabled, singleLine = true, textStyle = style, cursorBrush = SolidColor(p.accent),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        decorationBox = { inner ->
            Row(
                Modifier.clip(RoundedCornerShape(8.dp)).background(if (check) CHECK_FILL else Color.Transparent)
                    .padding(horizontal = if (check) 8.dp else 0.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                prefix?.let { Text(it, color = p.inkFaint, style = style.copy(fontWeight = FontWeight.Normal)); Spacer(Modifier.width(2.dp)) }
                Box(Modifier.weight(1f), contentAlignment = if (end) Alignment.CenterEnd else Alignment.CenterStart) {
                    if (value.isEmpty() && placeholder != null) Text(placeholder, color = p.inkFaint, style = style.copy(fontWeight = FontWeight.Normal), maxLines = 1)
                    inner()
                }
            }
        },
    )
}

@Composable
private fun FieldRow(
    label: String, value: String, onChange: (String) -> Unit, enabled: Boolean, check: Boolean = false, error: Boolean = false,
    prefix: String? = null, placeholder: String? = null, keyboard: KeyboardType = KeyboardType.Text, bold: Boolean = false,
) {
    val p = LocalTripPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(104.dp), color = if (error) p.bad else p.inkSoft, style = MaterialTheme.typography.bodyMedium)
        InlineField(value, onChange, enabled, Modifier.weight(1f), check, error, prefix, placeholder, keyboard, bold = bold)
    }
}

@Composable
private fun MiniField(label: String, value: String, onChange: (String) -> Unit, enabled: Boolean, check: Boolean, modifier: Modifier) {
    val p = LocalTripPalette.current
    Row(
        modifier.clip(RoundedCornerShape(8.dp)).background(if (check) CHECK_FILL else p.bg)
            .border(1.dp, if (check) Color(0xFFE0A100) else p.line, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = p.inkFaint, fontSize = 12.sp)
        Spacer(Modifier.width(6.dp))
        InlineField(value, onChange, enabled, Modifier.weight(1f), prefix = "¥", keyboard = KeyboardType.Number, placeholder = "—")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateTimeRow(
    label: String, date: LocalDate, enabled: Boolean, onDate: (LocalDate) -> Unit, time: String, onTime: (String) -> Unit,
    timeCheck: Boolean, timeError: Boolean,
) {
    val p = LocalTripPalette.current
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(104.dp), color = p.inkSoft, style = MaterialTheme.typography.bodyMedium)
        Text(fmtDate(date), Modifier.weight(1f).clickable(enabled = enabled) { open = true }.padding(vertical = 6.dp), color = p.ink,
            style = MaterialTheme.typography.bodyLarge)
        InlineField(time, onTime, enabled, Modifier.width(80.dp), timeCheck, timeError, placeholder = "14:30", keyboard = KeyboardType.Number, end = true)
    }
    if (open) {
        val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onDate(java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate()) }
                    open = false
                }) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(state) }
    }
}

@Composable
private fun ActionButton(icon: Int, text: String, modifier: Modifier, enabled: Boolean = true, tint: Color = LocalTripPalette.current.accent, onClick: () -> Unit) {
    val p = LocalTripPalette.current
    Surface(onClick = onClick, enabled = enabled, shape = RoundedCornerShape(10.dp), color = p.surface, border = BorderStroke(1.dp, p.line),
        modifier = modifier.height(42.dp)) {
        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            TripIcon(icon, if (enabled) tint else p.inkFaint, 16)
            Spacer(Modifier.width(6.dp))
            Text(text, color = if (enabled) tint else p.inkFaint, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@Composable
private fun Segmented(options: List<Pair<String, String>>, selected: String?, enabled: Boolean, onPick: (String) -> Unit) {
    val p = LocalTripPalette.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(p.bg).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        options.forEach { (v, label) ->
            val on = selected == v
            Surface(onClick = { onPick(v) }, enabled = enabled, shape = RoundedCornerShape(8.dp), color = if (on) p.surface3 else Color.Transparent,
                modifier = Modifier.weight(1f).height(38.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Text(label, color = if (on) p.ink else p.inkSoft, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
    }
}

/** Not done → checked at the airport → refund received; "refused" sits apart. */
@Composable
private fun RefundSteps(current: RefundStatus, enabled: Boolean, onPick: (RefundStatus) -> Unit) {
    val p = LocalTripPalette.current
    val steps = listOf(RefundStatus.NONE, RefundStatus.VERIFIED, RefundStatus.REFUNDED)
    val reached = steps.indexOf(current)
    Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.Top) {
        steps.forEachIndexed { i, s ->
            if (i > 0) Box(Modifier.padding(top = 12.dp).width(20.dp).height(2.dp).background(if (i <= reached) p.accent else p.line))
            Column(Modifier.weight(1f).clickable(enabled = enabled) { onPick(s) }, horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val on = i <= reached
                Box(Modifier.size(26.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (on) p.accent else Color.Transparent)
                    .border(2.dp, if (on) p.accent else p.line, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                    if (i < reached) TripIcon(R.drawable.ic_tr_check, p.bg, 14)
                    else Text("${i + 1}", color = if (on) p.bg else p.inkFaint, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Text(refundLabel(s), color = if (i == reached) p.ink else p.inkFaint, fontSize = 12.sp, textAlign = TextAlign.Center)
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.End) {
        SmallChip(refundLabel(RefundStatus.REJECTED), current == RefundStatus.REJECTED, enabled) {
            onPick(if (current == RefundStatus.REJECTED) RefundStatus.NONE else RefundStatus.REJECTED)
        }
    }
}

private val CHECK_FILL = Color(0x33FFC400)

private fun LocalDate.coerceIn(trip: TripEntity): LocalDate {
    val d = toEpochDay()
    return if (d < trip.startEpochDay || d > trip.departEpochDay) LocalDate.ofEpochDay(trip.startEpochDay.coerceAtLeast(minOf(d, trip.departEpochDay))) else this
}

/** Yellow background for fields OCR was unsure about (design §2.5). */
@Composable
private fun checkColors(on: Boolean) = if (!on) androidx.compose.material3.OutlinedTextFieldDefaults.colors() else
    androidx.compose.material3.OutlinedTextFieldDefaults.colors(
        focusedContainerColor = Color(0x33FFC400), unfocusedContainerColor = Color(0x33FFC400),
    )

/** Light yellow with fixed dark text: readable in light and dark theme. */
private val WARN_BG = Color(0xFFFFF1C2)
private val WARN_INK = Color(0xFF3D2E00)

@Composable
private fun SmallButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick, enabled = enabled, modifier = modifier.height(38.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 0.dp),
    ) { Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1) }
}

/** Same store (registration number or normalised name) on the same day. */
private fun sameStoreDay(a: ReceiptEntity, b: ReceiptEntity): Boolean {
    if (a.purchaseEpochDay != b.purchaseEpochDay) return false
    val ka = a.storeKey ?: TaxFreeRules.storeKey(a.storeName)
    val kb = b.storeKey ?: TaxFreeRules.storeKey(b.storeName)
    val na = TaxFreeRules.storeKey(a.storeName); val nb = TaxFreeRules.storeKey(b.storeName)
    return (ka != null && ka == kb) || (na != null && na == nb)
}
