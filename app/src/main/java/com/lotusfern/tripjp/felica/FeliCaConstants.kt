package com.lotusfern.tripjp.felica

/**
 * Community-documented (not JR-official) constants for the Japan transit-IC common format,
 * shared by Suica/PASMO/ICOCA/TOICA/PiTaPa. Source lineage: FareBot wiki, FeliCaLib, onakasuita wiki.
 */
object FeliCaConstants {
    const val SYSTEM_CODE_TRANSIT = 0x0003
    const val SERVICE_HISTORY = 0x090F
    const val SERVICE_ATTRIBUTE = 0x008B
    /** Gate entry/exit log: only the last few passes, but with times (the main history has dates only). */
    const val SERVICE_GATE = 0x108F

    // Process-type (byte 1) categorization. Source: community docs cross-checked against
    // FareBot's SuicaUtil.getProcessTypeName (same numeric codes, hex here vs decimal there).
    // Undocumented/unlisted codes default to TRAIN — the statistically dominant case —
    // rather than guessing a new category for them.
    val CHARGE_PROCESS_TYPES = setOf(0x02, 0x14, 0x15, 0x48)
    val BUS_PROCESS_TYPES = setOf(0x0d, 0x0f, 0x1f, 0x23)
    val GOODS_PROCESS_TYPES = setOf(0x46, 0x49, 0x4a, 0x4b, 0xc6, 0xcb)
    val OTHER_PROCESS_TYPES = setOf(0x07, 0x11, 0x84, 0x85)
}
