package com.lotusfern.tripjp.pro

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lotusfern.tripjp.BuildConfig

/**
 * Single place that decides Pro features (station/line names, maps, station nicknames).
 * Backed by Compose state so the UI recomposes when a purchase lands. The last known value is
 * cached so Pro works offline; [PlayBilling] corrects it whenever Play answers.
 * Debug builds can force Pro on/off from the Pro dialog to test both modes without Play.
 */
object ProAccess {
    private const val PREFS = "pro"
    private const val KEY_PURCHASED = "purchased"
    private const val KEY_DEBUG_FORCE = "debug_force"

    private var purchased by mutableStateOf(false)
    private var debugForce by mutableStateOf<Boolean?>(null)

    val unlocked: Boolean get() = debugForce ?: purchased

    /** True when the unlock comes from a real purchase (not a debug override). */
    val purchasedPro: Boolean get() = purchased

    val debugOverride: Boolean? get() = debugForce

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        purchased = prefs.getBoolean(KEY_PURCHASED, false)
        // Debug builds default to Pro on, so development keeps every feature visible.
        debugForce = if (!BuildConfig.DEBUG) null
        else if (prefs.contains(KEY_DEBUG_FORCE)) prefs.getBoolean(KEY_DEBUG_FORCE, true) else true
    }

    internal fun setPurchased(context: Context, value: Boolean) {
        purchased = value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_PURCHASED, value).apply()
    }

    fun setDebugForce(context: Context, value: Boolean) {
        if (!BuildConfig.DEBUG) return
        debugForce = value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_DEBUG_FORCE, value).apply()
    }
}
