package com.lotusfern.tripjp.translate

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Japanese goods names to the app language, on the phone (ML Kit). Each target language needs a one-time model
 * download (~30 MB) from Google; after that it works offline and names are never uploaded.
 * Chinese output is Simplified; Traditional users get it converted with the system ICU transliterator (API 29+).
 */
class ItemTranslator private constructor(private val context: Context, private val target: String, private val traditional: Boolean) {
    private val translator: Translator = Translation.getClient(
        TranslatorOptions.Builder().setSourceLanguage(TranslateLanguage.JAPANESE).setTargetLanguage(target).build()
    )
    private val cache = mutableMapOf<String, String>()
    /** Katakana-only names are mostly brands/loanwords: English reads better than a transliteration into Chinese/Korean. */
    private val toEnglish: Translator? = if (target == TranslateLanguage.ENGLISH) null else Translation.getClient(
        TranslatorOptions.Builder().setSourceLanguage(TranslateLanguage.JAPANESE).setTargetLanguage(TranslateLanguage.ENGLISH).build()
    )

    suspend fun isModelReady(): Boolean = suspendCancellableCoroutine { c ->
        RemoteModelManager.getInstance().isModelDownloaded(TranslateRemoteModel.Builder(target).build())
            .addOnSuccessListener { c.resume(it) }.addOnFailureListener { c.resume(false) }
    }

    /** Downloads the model; on mobile data only when [allowMobile]. Returns true when ready. */
    suspend fun download(allowMobile: Boolean): Boolean = suspendCancellableCoroutine { c ->
        val conditions = DownloadConditions.Builder().apply { if (!allowMobile) requireWifi() }.build()
        translator.downloadModelIfNeeded(conditions).addOnSuccessListener { c.resume(true) }
            .addOnFailureListener { android.util.Log.w("TripJP-TR", "model download failed", it); c.resume(false) }
    }

    private val glossaryLang: ReceiptGlossary.Lang? = when {
        target == TranslateLanguage.CHINESE && traditional -> ReceiptGlossary.Lang.HANT
        target == TranslateLanguage.CHINESE -> ReceiptGlossary.Lang.HANS
        target == TranslateLanguage.ENGLISH -> ReceiptGlossary.Lang.EN
        target == TranslateLanguage.KOREAN -> ReceiptGlossary.Lang.KO
        else -> null
    }
    private val script = when (target) {
        TranslateLanguage.CHINESE -> ReceiptGlossary.Script.CJK
        TranslateLanguage.KOREAN -> ReceiptGlossary.Script.HANGUL
        else -> ReceiptGlossary.Script.OTHER
    }

    /**
     * Glossary word as is; otherwise machine translation of the cleaned name, prefixed "≈ ", or null when it looks
     * wrong (better no line than a strange one).
     */
    /** Known chain's local name; works before the translation model is downloaded. */
    /**
     * Store name from the glossary, at once. The branch ("台東浅草橋1丁目店") stays only for Chinese, which reads the
     * kanji; other languages get the chain name alone until [translateStore] has the branch (Kwong 2026-11-25: English
     * UI showed "7-Eleven 台東浅草橋1丁目店", which looked Chinese).
     */
    fun storeLocal(name: String): String? = glossaryLang?.let { g ->
        ReceiptGlossary.splitStore(name, g)?.let { (local, rest) -> if (rest.isEmpty() || script == ReceiptGlossary.Script.CJK) joined(local, rest) else local }
    }

    /** Store name in the app language: glossary chain + machine-translated branch ("7-Eleven ≈ Taito Asakusabashi…"). */
    suspend fun translateStore(name: String): String? {
        val split = glossaryLang?.let { ReceiptGlossary.splitStore(name, it) } ?: return translate(name)
        val (local, rest) = split
        if (rest.isEmpty() || script == ReceiptGlossary.Script.CJK) return joined(local, rest)
        return machine(rest)?.let { "$local $it" } ?: local
    }

    private fun joined(local: String, rest: String) = if (rest.isEmpty()) local else "$local $rest"

    /** Goods dictionary (tools/receipt-dict); languages without their own column read the English. */
    /** Loaded on first use, off the main thread (see [translate]). */
    private val dict by lazy { ReceiptDictionary.get(context) }
    private val dictLang = glossaryLang ?: ReceiptGlossary.Lang.EN
    /** ML Kit model downloaded: unknown words may be machine-translated. Set by the receipt editor. */
    @Volatile var modelReady = false
    private val memory = context.getSharedPreferences("item_translations", Context.MODE_PRIVATE)
    private fun memoryKey(name: String) = "$target:" + ReceiptDictionary.key(ReceiptDictionary.clean(name))

    /** The user's own translation of a goods name, used next time the same name is read. */
    fun remember(name: String, translation: String) {
        val k = memoryKey(name)
        memory.edit().apply { if (translation.isBlank()) remove(k) else putString(k, translation.trim()) }.apply()
        cache.clear()
    }

    /**
     * Goods name in the app language: the user's own translation, else the dictionary (whole name known: shown
     * as is), else dictionary + machine translation of the unknown words ("≈ …"), else ML Kit alone.
     */
    suspend fun translate(text: String): String? {
        memory.getString(memoryKey(text), null)?.let { return it }
        // No kana or kanji ("GOOD DAY", "KALDI"): already readable. Only a known chain name is shown; the dictionary
        // would cut the letters into pieces ("GO" + "OD" + "DAY").
        if (text.none { it in '\u3040'..'\u30FF' || it in '\u4E00'..'\u9FFF' || it == '々' }) {
            storeLocal(text)?.let { return it }
            return glossaryLang?.let { g -> ReceiptGlossary.clean(text).takeIf { it.isNotEmpty() }?.let { ReceiptGlossary.lookup(it, g) } }
        }
        // Dictionary load (first call) and lookup run off the main thread: the editor calls this while drawing.
        val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { dict.translate(text, dictLang) }
        if (r != null && r.complete) return r.segments.joinToString(" ") { it.text }
        if (r != null && r.coverage >= 0.5) {
            val parts = r.segments.mapNotNull { seg ->
                when {
                    seg.known -> seg.text
                    modelReady -> machine(seg.text)?.removePrefix("≈ ") ?: seg.text.takeIf { script == ReceiptGlossary.Script.CJK }
                    script == ReceiptGlossary.Script.CJK -> seg.text // Chinese readers read the kanji
                    else -> null
                }
            }
            if (parts.isNotEmpty()) return "≈ " + parts.joinToString(" ")
        }
        storeLocal(text)?.let { return it }
        val key = ReceiptGlossary.clean(text)
        if (key.isEmpty()) return null
        cache[key]?.let { return it }
        glossaryLang?.let { g -> ReceiptGlossary.lookup(key, g)?.let { cache[key] = it; return it } }
        return if (modelReady) machine(key) else null
    }

    /** ML Kit translation prefixed "≈ ", or null when it looks wrong. Katakana-only text goes to English. */
    private suspend fun machine(key: String): String? {
        cache[key]?.let { return it }
        val katakanaOnly = key.all { it in '\u30A0'..'\u30FF' || it == ' ' }
        if (katakanaOnly && toEnglish != null) {
            val en: String? = suspendCancellableCoroutine { c ->
                toEnglish.translate(key).addOnSuccessListener { c.resume(it) }.addOnFailureListener { c.resume(null) }
            }
            if (com.lotusfern.tripjp.BuildConfig.DEBUG) android.util.Log.d("TripJP-TR", "$key -> (en) $en")
            return en?.takeIf { ReceiptGlossary.plausible(key, it, ReceiptGlossary.Script.OTHER) }?.let { "≈ $it" }?.also { cache[key] = it }
        }
        val out: String? = suspendCancellableCoroutine { c ->
            translator.translate(key).addOnSuccessListener { c.resume(it) }.addOnFailureListener { c.resume(null) }
        }
        val converted = out?.let { if (traditional) toTraditional(it) else it } ?: return null
        if (com.lotusfern.tripjp.BuildConfig.DEBUG) android.util.Log.d("TripJP-TR", "$key -> $converted")
        if (!ReceiptGlossary.plausible(key, converted, script)) return null
        return "≈ $converted".also { cache[key] = it }
    }

    fun close() { translator.close(); toEnglish?.close() }

    companion object {
        /** null when the app is in Japanese (nothing to translate) or the language isn't supported. */
        fun forAppLocale(context: Context): ItemTranslator? {
            val locale = context.resources.configuration.locales[0]
            val target = when (locale.language) {
                "zh" -> TranslateLanguage.CHINESE
                "en" -> TranslateLanguage.ENGLISH
                "ko" -> TranslateLanguage.KOREAN
                "th" -> TranslateLanguage.THAI
                "vi" -> TranslateLanguage.VIETNAMESE
                "in", "id" -> TranslateLanguage.INDONESIAN
                "es" -> TranslateLanguage.SPANISH
                "fr" -> TranslateLanguage.FRENCH
                "de" -> TranslateLanguage.GERMAN
                "pt" -> TranslateLanguage.PORTUGUESE
                "ru" -> TranslateLanguage.RUSSIAN
                else -> return null
            }
            return ItemTranslator(context.applicationContext, target, target == TranslateLanguage.CHINESE && isTraditional(locale))
        }

        private fun isTraditional(l: Locale) = l.script == "Hant" || l.country in setOf("HK", "TW", "MO")

        private fun toTraditional(s: String): String =
            if (Build.VERSION.SDK_INT >= 29) runCatching { android.icu.text.Transliterator.getInstance("Hans-Hant").transliterate(s) }.getOrDefault(s) else s

        fun onWifi(context: Context): Boolean {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
            val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
            return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        }
    }
}
