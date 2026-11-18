/*
 * Service-code sets per card family ported from FareBot's SuicaUtil.kt, which carries its
 * own Apache-2.0 header there (distinct from the GPL-3.0 MDST station database elsewhere
 * in this file's neighborhood) — see /NOTICE-THIRD-PARTY.md.
 * Source: https://www.wdic.org/w/RAIL/%E3%82%B5%E3%82%A4%E3%83%90%E3%83%8D%E8%A6%8F%E6%A0%BC (IC%E3%82%AB%E3%83%BC%E3%83%89)
 */
package com.lotusfern.tripjp.felica

object CardTypeDetector {

    private val HAYAKAKEN = setOf(0x1f88, 0x1f8a, 0x2048, 0x204a, 0x2448, 0x244a, 0x2488, 0x248a, 0x24c8, 0x24ca, 0x2508, 0x250a, 0x2548, 0x254a)
    private val ICOCA = setOf(0x1a48, 0x1a4a, 0x1a88, 0x1a8a, 0x9608, 0x960a)
    private val KITACA = setOf(0x1848, 0x184b, 0x2088, 0x208b, 0x20c8, 0x20cb, 0x2108, 0x210b, 0x2148, 0x214b, 0x2188, 0x218b)
    private val MANACA = setOf(0x9888, 0x988b, 0x98cc, 0x98cf, 0x9908, 0x990a, 0x9948, 0x994a, 0x9988, 0x998b)
    private val NIMOCA = setOf(0x1f48, 0x1f4a, 0x1f88, 0x1f8a, 0x1fc8, 0x1fca, 0x2008, 0x200a, 0x2048, 0x204a)
    private val PASMO = setOf(0x1848, 0x184b, 0x1908, 0x190a, 0x1948, 0x194b, 0x1988, 0x198b, 0x1cc8, 0x1cca, 0x1d08, 0x1d0a, 0x2308, 0x230a, 0x2348, 0x234b, 0x2388, 0x238b, 0x23c8, 0x23cb)
    private val PITAPA = setOf(0x1b88, 0x1b8a, 0x9748, 0x974a)
    private val SUGOCA = setOf(0x1f88, 0x1f8a, 0x2048, 0x204b, 0x21c8, 0x21cb, 0x2208, 0x220a, 0x2248, 0x224a, 0x2288, 0x228a)
    private val SUICA = setOf(0x1808, 0x180a, 0x1848, 0x184b, 0x18c8, 0x18ca, 0x1908, 0x190a, 0x1948, 0x194b, 0x1988, 0x198b, 0x2308, 0x230a, 0x2348, 0x234b, 0x2388, 0x238b, 0x23c8, 0x23cb)
    private val TOICA = setOf(0x1848, 0x184b, 0x1e08, 0x1e0a, 0x1e48, 0x1e4a, 0x1e88, 0x1e8a, 0x1e8b, 0x1ecc, 0x1ecf)

    private val ALL_FAMILIES = mapOf(
        "Hayakaken" to HAYAKAKEN, "ICOCA" to ICOCA, "Kitaca" to KITACA, "manaca" to MANACA,
        "nimoca" to NIMOCA, "PASMO" to PASMO, "PiTaPa" to PITAPA, "SUGOCA" to SUGOCA,
        "Suica" to SUICA, "TOICA" to TOICA,
    )

    private val UNIQUE_SERVICES: Map<String, Set<Int>> = ALL_FAMILIES.mapValues { (name, services) ->
        ALL_FAMILIES.filterKeys { it != name }.values.fold(services) { acc, other -> acc - other }
    }

    val ALL_CANDIDATE_SERVICES: List<Int> = ALL_FAMILIES.values.flatten().distinct()

    /** [presentServices] = every service code from [ALL_CANDIDATE_SERVICES] confirmed present
     *  on the card via a Request Service probe. Returns null if ambiguous or no match. */
    fun detect(presentServices: Set<Int>): String? =
        UNIQUE_SERVICES.entries
            .map { (name, unique) -> name to (unique intersect presentServices).size }
            .filter { it.second > 0 }
            .singleOrNull()
            ?.first
}
