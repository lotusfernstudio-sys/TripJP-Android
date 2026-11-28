package com.lotusfern.tripjp.trip

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.ZoneId
import java.util.Currency
import java.util.Locale

/**
 * Exchange rates for showing spending in the home currency (Kwong 2026-11-26: use international rates, many currencies,
 * both directions). Reference rates from open.er-api.com (ExchangeRate-API's free endpoint: no key, no account, nothing
 * about the user is sent; daily update, attribution shown in the app). Fetched at most once a day when the spending
 * screens are open; each day's rates are kept so a past day converts at that day's rate; offline uses the last ones.
 * The user can type a rate instead.
 */
class Rates private constructor(private val context: Context) {
    private val prefs = context.getSharedPreferences("rates", Context.MODE_PRIVATE)

    /** Home currency: the user's pick, else from the phone's region. */
    var home: String
        get() = prefs.getString("home", null) ?: defaultHome(Locale.getDefault())
        set(v) { prefs.edit().putString("home", v).apply() }

    /** Yen for one unit of [cur] on [epochDay] (that day's fetched rate, else the nearest earlier one, else the latest). */
    fun yenPer(cur: String, epochDay: Long? = null): Double? {
        manual(cur)?.let { return it }
        if (cur == "JPY") return 1.0
        if (epochDay != null) {
            val days = history().keys.filter { it <= epochDay }
            days.maxOrNull()?.let { d -> parse(prefs.getString("d$d", null))?.get(cur)?.let { return it } }
        }
        return parse(prefs.getString("latest", null))?.get(cur)
    }

    /** Day of the latest fetched rates (Japan time), or null if never fetched. */
    val updatedDay: Long? get() = prefs.getLong("latestDay", -1).takeIf { it >= 0 }
    val updatedAtMillis: Long? get() = prefs.getLong("latestAt", -1).takeIf { it >= 0 }

    fun manual(cur: String): Double? = prefs.getString("manual_$cur", null)?.toDoubleOrNull()?.takeIf { it > 0 }
    fun setManual(cur: String, yenPerUnit: Double?) {
        prefs.edit().apply { if (yenPerUnit == null) remove("manual_$cur") else putString("manual_$cur", yenPerUnit.toString()) }.apply()
    }

    /** Currencies the latest rates cover (else the built-in list). */
    fun available(): List<String> = (parse(prefs.getString("latest", null))?.keys?.toList() ?: COMMON).let { codes ->
        val set = codes.toSet()
        COMMON.filter { it in set } + codes.filter { it !in COMMON && it != "JPY" }.sorted()
    }

    /** A rate for the home currency exists (fetched once, or typed). Without one the converter is turned off. */
    fun hasRate(cur: String = home): Boolean = yenPer(cur) != null

    /** Converts [yen] to the home currency on [epochDay]; null when no rate is known yet. */
    fun toHome(yen: Int, epochDay: Long? = null): Double? = yenPer(home, epochDay)?.let { yen / it }

    /** Fetches today's rates unless already fetched today. True when rates are now available. */
    suspend fun refresh(force: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        val today = LocalDate.now(ZoneId.of("Asia/Tokyo")).toEpochDay()
        if (!force && updatedDay == today) return@withContext true
        val body = runCatching {
            val c = URL(URL_LATEST).openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 8000
            c.setRequestProperty("User-Agent", "TripJP")
            try { if (c.responseCode == 200) c.inputStream.bufferedReader().readText() else null } finally { c.disconnect() }
        }.getOrNull()
        val perJpy = body?.let { parseApi(it) }
        if (perJpy.isNullOrEmpty()) return@withContext updatedDay != null
        // API gives units of each currency per 1 JPY; store yen per unit.
        val yenPer = perJpy.filterValues { it > 0 }.mapValues { 1.0 / it.value }
        val text = encode(yenPer)
        val h = history().keys.sorted()
        prefs.edit().apply {
            putString("latest", text); putLong("latestDay", today); putLong("latestAt", System.currentTimeMillis())
            putString("d$today", text)
            // Keep about three months of daily rates.
            h.dropLast(90).forEach { remove("d$it") }
        }.apply()
        true
    }

    private fun history(): Map<Long, String> = prefs.all.mapNotNull { (k, v) ->
        if (k.startsWith("d") && v is String) k.drop(1).toLongOrNull()?.let { it to v } else null
    }.toMap()

    companion object {
        const val URL_LATEST = "https://open.er-api.com/v6/latest/JPY"
        const val ATTRIBUTION_URL = "https://www.exchangerate-api.com"

        /** Shown first in pickers: currencies of the app's visitors, then the big ones. */
        val COMMON = listOf("HKD", "TWD", "CNY", "KRW", "USD", "SGD", "THB", "MYR", "PHP", "IDR", "VND", "AUD", "NZD", "CAD", "GBP", "EUR", "CHF", "INR")

        @Volatile private var shared: Rates? = null
        fun get(context: Context): Rates = shared ?: synchronized(this) { shared ?: Rates(context.applicationContext).also { shared = it } }

        fun defaultHome(locale: Locale): String = when (locale.country) {
            "HK" -> "HKD"; "MO" -> "MOP"; "TW" -> "TWD"; "CN" -> "CNY"; "KR" -> "KRW"; "SG" -> "SGD"; "TH" -> "THB"; "MY" -> "MYR"
            "PH" -> "PHP"; "ID" -> "IDR"; "VN" -> "VND"; "AU" -> "AUD"; "NZ" -> "NZD"; "CA" -> "CAD"; "GB" -> "GBP"; "US" -> "USD"
            "IN" -> "INR"; "CH" -> "CHF"; "RU" -> "RUB"; "BR" -> "BRL"; "MX" -> "MXN"
            "DE", "FR", "ES", "IT", "PT", "NL", "BE", "AT", "IE", "FI", "GR" -> "EUR"
            else -> runCatching { Currency.getInstance(locale).currencyCode }.getOrNull()?.takeIf { it != "JPY" } ?: "USD"
        }

        /** "rates":{"HKD":0.0513,...} from the API body (no JSON library, so this stays JVM-testable). */
        fun parseApi(body: String): Map<String, Double> {
            if (!Regex(""""result"\s*:\s*"success"""").containsMatchIn(body)) return emptyMap()
            val block = Regex(""""rates"\s*:\s*\{([^}]*)\}""").find(body)?.groupValues?.get(1) ?: return emptyMap()
            return Regex(""""([A-Z]{3})"\s*:\s*([0-9.eE+-]+)""").findAll(block)
                .mapNotNull { m -> m.groupValues[2].toDoubleOrNull()?.let { m.groupValues[1] to it } }.toMap()
        }

        fun encode(m: Map<String, Double>) = m.entries.joinToString(";") { "${it.key}=${it.value}" }
        fun parse(s: String?): Map<String, Double>? = s?.split(';')?.mapNotNull { p ->
            p.split('=').takeIf { it.size == 2 }?.let { (k, v) -> v.toDoubleOrNull()?.let { k to it } }
        }?.toMap()?.takeIf { it.isNotEmpty() }

        /** Digits after the point for amounts in [cur] (KRW, VND… have none in practice). */
        fun decimals(cur: String): Int = runCatching { Currency.getInstance(cur).defaultFractionDigits }.getOrDefault(2)
            .let { if (cur in setOf("TWD", "KRW", "VND", "IDR", "HUF", "CLP")) 0 else it.coerceAtLeast(0) }

        fun symbol(cur: String, locale: Locale = Locale.getDefault()): String = when (cur) {
            "HKD" -> "HK$"; "TWD" -> "NT$"; "CNY" -> "CN¥"; "USD" -> "US$"; "SGD" -> "S$"; "AUD" -> "A$"; "NZD" -> "NZ$"; "CAD" -> "C$"
            "KRW" -> "₩"; "THB" -> "฿"; "GBP" -> "£"; "EUR" -> "€"; "PHP" -> "₱"; "VND" -> "₫"; "INR" -> "₹"; "MYR" -> "RM"; "IDR" -> "Rp"
            else -> runCatching { Currency.getInstance(cur).getSymbol(locale) }.getOrDefault(cur)
        }

        fun name(cur: String, locale: Locale = Locale.getDefault()): String =
            runCatching { Currency.getInstance(cur).getDisplayName(locale) }.getOrDefault(cur)

        fun format(amount: Double, cur: String): String {
            val d = decimals(cur)
            return symbol(cur) + String.format(Locale.US, "%,.${d}f", amount)
        }
    }
}
