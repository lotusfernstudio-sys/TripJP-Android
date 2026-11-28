package com.lotusfern.tripjp

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.lotusfern.tripjp.data.CardRepository
import com.lotusfern.tripjp.data.LedgerRowEntity
import com.lotusfern.tripjp.data.SavedCardEntity
import com.lotusfern.tripjp.data.toHistoryRecord
import com.lotusfern.tripjp.felica.CardReadOutcome
import com.lotusfern.tripjp.felica.CardReader
import com.lotusfern.tripjp.felica.RouteResolver
import com.lotusfern.tripjp.felica.StationKey
import com.lotusfern.tripjp.i18n.AppLang
import com.lotusfern.tripjp.i18n.FuriganaPref
import com.lotusfern.tripjp.i18n.NameTranslator
import com.lotusfern.tripjp.mdst.StationLookup
import com.lotusfern.tripjp.pro.PlayBilling
import com.lotusfern.tripjp.pro.ProAccess
import com.lotusfern.tripjp.ui.MainScreen
import com.lotusfern.tripjp.ui.NfcState
import com.lotusfern.tripjp.ui.StationStop
import com.lotusfern.tripjp.ui.buildCardUiModel
import com.lotusfern.tripjp.ui.theme.TripJPTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var nfcAdapter: NfcAdapter? = null
    private lateinit var repository: CardRepository
    private lateinit var billing: PlayBilling

    /** Set by onNewIntent when a card is read; the Compose tree picks it up and selects it. */
    private val justReadIdm = MutableStateFlow<String?>(null)

    private lateinit var appLang: AppLang

    private val nfcState = mutableStateOf(NfcState.OK)

    override fun attachBaseContext(newBase: Context) {
        appLang = AppLang.load(newBase)
        NameTranslator.lang = AppLang.resolve(appLang)
        super.attachBaseContext(AppLang.wrap(newBase, appLang))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)
        repository = CardRepository(applicationContext)
        StationLookup.ensureLoaded(applicationContext)
        ProAccess.load(applicationContext)
        billing = PlayBilling(applicationContext).also { it.start() }
        tripRepository = com.lotusfern.tripjp.data.TripRepository(applicationContext)
        com.lotusfern.tripjp.trip.TripReminders.schedule(applicationContext)
        openTripId.value = intent?.getLongExtra(com.lotusfern.tripjp.trip.TripReminders.EXTRA_TRIP, 0)?.takeIf { it != 0L }

        setContent {
            TripJPTheme {
                val savedCards by repository.observeCards().collectAsStateWithLifecycle(initialValue = emptyList())
                var selectedIdm by remember { mutableStateOf<String?>(null) }
                var furigana by remember { mutableStateOf(FuriganaPref.load(this@MainActivity)) }
                val justRead by justReadIdm.collectAsStateWithLifecycle()

                LaunchedEffect(savedCards, justRead) {
                    if (justRead != null) {
                        selectedIdm = justRead
                    } else if (selectedIdm == null) {
                        selectedIdm = savedCards.firstOrNull()?.idmHex
                    }
                }

                val ledgerRows by (selectedIdm?.let { repository.observeLedger(it) } ?: flowOf(emptyList()))
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val gatePasses by remember(selectedIdm) { selectedIdm?.let { repository.observeGatePasses(it) } ?: flowOf(emptyList()) }
                    .collectAsStateWithLifecycle(initialValue = emptyList())

                val aliasRows by remember { repository.observeAliases() }.collectAsStateWithLifecycle(initialValue = emptyList())
                val aliases = remember(aliasRows) {
                    aliasRows.associate { StationKey(it.regionCode, it.lineCode, it.stationCode) to it.alias }
                }

                val selectedCard: SavedCardEntity? = savedCards.find { it.idmHex == selectedIdm }
                val uiModel = selectedIdm?.let { idm ->
                    buildCardUiModel(
                        nickname = selectedCard?.nickname,
                        idmHex = idm,
                        cardTypeName = selectedCard?.cardTypeName,
                        balance = selectedCard?.balance,
                        // No record limit for free users.
                        records = ledgerRows.map { row: LedgerRowEntity -> row.toHistoryRecord() to row.amount },
                        gatePasses = gatePasses,
                        aliases = aliases,
                    ).copy(lastReadAt = selectedCard?.lastReadAtEpochMillis)
                }

                MainScreen(
                    cards = savedCards.map { it.idmHex },
                    cardNames = savedCards.mapIndexed { i, c ->
                        c.idmHex to (c.nickname ?: "${c.cardTypeName ?: "IC"} ${i + 1}")
                    }.toMap(),
                    onRenameCard = { idm, name -> lifecycleScope.launch { repository.rename(idm, name) } },
                    onDeleteCard = { idm ->
                        lifecycleScope.launch { repository.delete(idm) }
                        if (selectedIdm == idm) selectedIdm = savedCards.firstOrNull { it.idmHex != idm }?.idmHex
                    },
                    aliases = remember(aliases) {
                        aliases.map { (key, alias) -> StationStop(key, RouteResolver.stationLabel(key), alias) }
                    },
                    onSetAlias = { key, alias -> lifecycleScope.launch { repository.setAlias(key, alias) } },
                    selectedIdm = selectedIdm,
                    uiModel = uiModel,
                    onSelectCard = { idm -> selectedIdm = idm },
                    lang = appLang,
                    furigana = furigana,
                    onFuriganaChange = { on ->
                        FuriganaPref.save(this@MainActivity, on)
                        furigana = on
                    },
                    onLangChange = { lang ->
                        AppLang.save(this, lang)
                        recreate()
                    },
                    billing = billing,
                    onBuy = { productId -> billing.buy(this@MainActivity, productId) },
                    nfcState = nfcState.value,
                    onOpenNfcSettings = ::openNfcSettings,
                    tripRepo = tripRepository,
                    openTripId = openTripId.collectAsStateWithLifecycle().value,
                    onTripOpened = { openTripId.value = null },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Picks up purchases finished outside the app (pending payments, other devices, refunds).
        if (::billing.isInitialized) billing.refresh()
        // Re-checked on every resume: the user may come back from Settings after turning NFC on.
        nfcState.value = currentNfcState()
        val adapter = nfcAdapter ?: return
        val pendingIntent = PendingIntent.getActivity(
            this, 0, Intent(this, javaClass).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_MUTABLE
        )
        adapter.enableForegroundDispatch(this, pendingIntent, null, null)
    }

    override fun onDestroy() {
        billing.end()
        super.onDestroy()
    }

    override fun onPause() {
        nfcAdapter?.disableForegroundDispatch(this)
        super.onPause()
    }

    private lateinit var tripRepository: com.lotusfern.tripjp.data.TripRepository
    private val openTripId = kotlinx.coroutines.flow.MutableStateFlow<Long?>(null)

    override fun onNewIntent(intent: Intent) {
        intent.getLongExtra(com.lotusfern.tripjp.trip.TripReminders.EXTRA_TRIP, 0).takeIf { it != 0L }?.let { openTripId.value = it }
        super.onNewIntent(intent)
        @Suppress("DEPRECATION")
        val tag: Tag? = intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)
        if (tag == null) return

        when (val outcome = CardReader.read(tag)) {
            is CardReadOutcome.Success -> {
                if (outcome.result.ledger.isEmpty()) toast(R.string.err_no_records)
                lifecycleScope.launch {
                    repository.save(outcome.result)
                    justReadIdm.value = outcome.result.idmHex
                }
            }
            is CardReadOutcome.NotFeliCa -> toast(R.string.err_not_felica)
            // Usually the card moved away mid-read; the message asks the user to hold it still and retry.
            is CardReadOutcome.Failed -> toast(R.string.err_read_failed)
        }
    }

    private fun toast(message: Int) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private fun currentNfcState(): NfcState {
        val adapter = nfcAdapter ?: return NfcState.MISSING
        return if (adapter.isEnabled) NfcState.OK else NfcState.OFF
    }

    private fun openNfcSettings() {
        try {
            startActivity(Intent(Settings.ACTION_NFC_SETTINGS))
        } catch (e: ActivityNotFoundException) {
            runCatching { startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
        }
    }
}
