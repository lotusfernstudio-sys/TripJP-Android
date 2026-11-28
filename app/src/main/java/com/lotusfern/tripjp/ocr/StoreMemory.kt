package com.lotusfern.tripjp.ocr

import android.content.Context

/**
 * Store names the user corrected, keyed by the receipt's registration number (T + 13 digits) or phone.
 * Next receipt from the same shop gets the right name. Kept only on the phone.
 */
class StoreMemory(context: Context) {
    private val prefs = context.getSharedPreferences("store_names", Context.MODE_PRIVATE)

    fun lookup(regNo: String?, phone: String?): String? =
        regNo?.let { prefs.getString("reg:$it", null) } ?: phone?.let { prefs.getString("tel:$it", null) }

    fun remember(regNo: String?, phone: String?, name: String) {
        val clean = name.trim().ifEmpty { return }
        prefs.edit().apply {
            regNo?.let { putString("reg:$it", clean) }
            phone?.let { putString("tel:$it", clean) }
        }.apply()
    }
}
