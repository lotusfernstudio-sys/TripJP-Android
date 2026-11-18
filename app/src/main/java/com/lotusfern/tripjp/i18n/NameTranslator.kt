package com.lotusfern.tripjp.i18n

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale

/** A name as stored in the station database: Japanese original + MdST romanisation. */
data class LocalName(val ja: String, val en: String, val kind: NameKind) {
    /** MdST drops 線 from most line names ("東海道本", "山手"); [ja] stays raw as the lookup key. */
    val display: String
        get() = if (kind == NameKind.LINE && !LINE_SUFFIXED.containsMatchIn(ja)) ja + "線" else ja
}

private val LINE_SUFFIXED =
    Regex("(線|ライン|ライナー|ケーブル|モノレール|エクスプレス|鉄道|鐵道|電鉄|鋼索|航路|交通|バス|サービス|Suica|共通|試験|^全)$")

/** Matches the kind column of assets/names_i18n.tsv. */
enum class NameKind(val code: String) { STATION("S"), LINE("L"), OPERATOR("O") }

enum class AppLang(val tag: String?, val nativeName: String?, val short: String, val flag: String) {
    // Menu order: Traditional Chinese first, then by share of visitors to Japan; Auto (follow the system) last.
    ZH_HANT("zh-Hant-HK", "繁體中文", "繁中", "🇭🇰"),
    /** Bilingual: Traditional Chinese UI, names translated into both Traditional Chinese and English. */
    ZH_HANT_EN("zh-Hant-HK", "繁中＋English（雙語）", "繁＋EN", "🇭🇰🇬🇧"),
    ZH_HANS("zh-Hans-CN", "简体中文", "简中", "🇨🇳"),
    KO("ko-KR", "한국어", "한국어", "🇰🇷"),
    // UK flag: the English strings use British spelling (licences), and most users (HK, AU, SEA) use British English.
    EN("en", "English", "EN", "🇬🇧"),
    JA("ja-JP", "日本語", "日本語", "🇯🇵"),
    TH("th-TH", "ไทย", "ไทย", "🇹🇭"),
    VI("vi-VN", "Tiếng Việt", "VI", "🇻🇳"),
    ID("id-ID", "Bahasa Indonesia", "ID", "🇮🇩"),
    ES("es-ES", "Español", "ES", "🇪🇸"),
    FR("fr-FR", "Français", "FR", "🇫🇷"),
    DE("de-DE", "Deutsch", "DE", "🇩🇪"),
    // European Portuguese text with the Portugal flag; Brazilian users read it fine.
    PT("pt-PT", "Português", "PT", "🇵🇹"),
    RU("ru-RU", "Русский", "RU", "🇷🇺"),
    SYSTEM(null, null, "Auto", "🌐");

    companion object {
        private const val PREFS = "settings"
        private const val KEY = "app_lang"

        fun load(context: Context): AppLang =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
                ?.let { runCatching { valueOf(it) }.getOrNull() } ?: SYSTEM

        fun save(context: Context, lang: AppLang) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, lang.name).apply()
        }

        /** Concrete language for SYSTEM, from the device locale (not our per-app override). */
        fun resolve(lang: AppLang): AppLang {
            if (lang != SYSTEM) return lang
            val sys = Resources.getSystem().configuration.locales[0]
            return when (sys.language) {
                "ja" -> JA
                "zh" -> if (sys.script == "Hans" || (sys.script.isEmpty() && sys.country in setOf("CN", "SG", "MY"))) ZH_HANS else ZH_HANT
                "ko" -> KO
                "th" -> TH
                "vi" -> VI
                "id", "in" -> ID
                "es" -> ES
                "fr" -> FR
                "de" -> DE
                "pt" -> PT
                "ru" -> RU
                else -> EN
            }
        }

        /** Context whose resources use the chosen language (SYSTEM leaves it untouched). */
        fun wrap(base: Context, lang: AppLang): Context {
            val tag = lang.tag ?: run {
                Locale.setDefault(Resources.getSystem().configuration.locales[0])
                return base
            }
            val locale = Locale.forLanguageTag(tag)
            Locale.setDefault(locale)
            val config = Configuration(base.resources.configuration).apply { setLocale(locale) }
            return base.createConfigurationContext(config)
        }
    }
}

/**
 * Renders station / line / operator names in the app language from assets/names_i18n.tsv, which
 * tools/names/build-names.mjs builds from Wikidata. Chinese and Korean use their customary names;
 * every other language uses the English name.
 */
object NameTranslator {

    var lang: AppLang = AppLang.EN

    private const val ASSET = "names_i18n.tsv"
    private const val EN = 0
    private const val ZH_HANT = 1
    private const val ZH_HANS = 2
    private const val KO = 3
    private const val RUBY = 4

    private var table: Map<String, List<String>> = emptyMap()
    private val camelGap = Regex("(\\p{Ll})(\\p{Lu}|\\d)")

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (table.isNotEmpty()) return
        val rows = HashMap<String, List<String>>(12_000)
        context.assets.open(ASSET).bufferedReader().useLines { lines ->
            for (line in lines) {
                if (line.startsWith("#")) continue
                val c = line.split('\t')
                if (c.size < 8) continue
                rows[key(c[0], c[1], c[2])] = listOf(c[3], c[4], c[5], c[6], c[7])
            }
        }
        table = rows
    }

    private fun key(kind: String, ja: String, en: String) = "$kind\t$ja\t$en"

    /** Languages whose translation lines appear under a Japanese name, in display order. */
    fun translationLangs(): List<AppLang> = when (lang) {
        AppLang.JA, AppLang.SYSTEM -> emptyList()
        AppLang.ZH_HANT_EN -> listOf(AppLang.ZH_HANT, AppLang.EN)
        else -> listOf(lang)
    }

    /** Translation shown under the Japanese original, or null when it would read the same. */
    fun secondary(name: LocalName, lang: AppLang = this.lang): String? {
        if (lang == AppLang.JA || lang == AppLang.SYSTEM) return null
        val row = table[key(name.kind.code, name.ja, name.en)]
        // An empty English cell means the DB's English was machine-translated junk: show none.
        val en = if (row != null) row[EN] else name.en.replace(camelGap, "$1 $2")
        val alt = when (lang) {
            AppLang.ZH_HANT -> row?.get(ZH_HANT)
            AppLang.ZH_HANS -> row?.get(ZH_HANS)
            AppLang.KO -> row?.get(KO)
            else -> null
        }?.ifEmpty { null } ?: en
        return alt.takeIf { it.isNotBlank() && it != name.display }
    }

    /** [name.display] with furigana, as `[横:よこ][浜:はま]` segments ([Ruby.parse]); plain display text when there's no reading. */
    fun ruby(name: LocalName): String {
        val ruby = table[key(name.kind.code, name.ja, name.en)]?.get(RUBY).orEmpty()
        if (ruby.isEmpty()) return name.display
        val suffix = name.display.removePrefix(name.ja)
        return ruby + if (suffix == "線") "[線:せん]" else suffix
    }
}

/** Whether furigana is shown above Japanese names; remembered like the language choice. */
object FuriganaPref {
    private const val PREFS = "settings"
    private const val KEY = "furigana"

    fun load(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)

    fun save(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
    }
}

object Ruby {
    data class Segment(val base: String, val reading: String?)

    private val pattern = Regex("""\[([^:\]]+):([^\]]*)]|([^\[]+)""")

    fun parse(encoded: String): List<Segment> = pattern.findAll(encoded).map { m ->
        m.groups[3]?.let { Segment(it.value, null) } ?: Segment(m.groupValues[1], m.groupValues[2].ifEmpty { null })
    }.toList()

    fun hasReading(encoded: String) = encoded.contains('[')

    fun plain(encoded: String) = parse(encoded).joinToString("") { it.base }
}
