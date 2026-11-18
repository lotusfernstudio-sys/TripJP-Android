package com.lotusfern.tripjp.felica

import com.lotusfern.tripjp.i18n.LocalName
import com.lotusfern.tripjp.i18n.NameTranslator
import com.lotusfern.tripjp.mdst.StationInfo
import com.lotusfern.tripjp.mdst.StationLookup
import com.lotusfern.tripjp.pro.ProAccess

/**
 * [primary] = Japanese original; [translations] = one line per translation language (two in the
 * bilingual mode, none when the app language is Japanese or a line would read the same). [primary]
 * is null for rows with no place name (top-up, purchase, counter) — the UI shows the category instead.
 */
data class RouteDescription(
    val primary: String?,
    val translations: List<String> = emptyList(),
    val stations: List<MapStation> = emptyList(),
    /** [primary] with furigana segments (see [com.lotusfern.tripjp.i18n.Ruby]). */
    val primaryRuby: String? = null,
    /** Operator in the first translation language (Japanese if none), for spending-by-operator totals. */
    val operator: String? = null,
)

/** A rail station that can be opened in a map app. */
data class MapStation(val name: String, val translations: List<String>, val latitude: Double, val longitude: Double, val ruby: String = name)

/** [StationLookup.ensureLoaded] must have been called already (e.g. at app startup). */
object RouteResolver {

    /** [alts] is parallel to [NameTranslator.translationLangs]; null where the translation reads the same as [ja]. */
    private class Part(val ja: String, val alts: List<String?>, val ruby: String = ja)

    private fun part(n: LocalName) = Part(n.display, translations(n), NameTranslator.ruby(n))
    private fun plain(text: String) = Part(text, NameTranslator.translationLangs().map { null })
    private fun raw(lineCode: Int, stationCode: Int) = plain("%02X-%02X".format(lineCode, stationCode))

    /** Station/line/operator names and map data are Pro: without Pro every lookup misses, so rows show raw codes (or an alias). */
    private fun rail(region: Int, line: Int, station: Int): StationInfo? =
        if (ProAccess.unlocked) StationLookup.getRailStation(region, line, station) else null

    private fun bus(line: Int, station: Int) =
        if (ProAccess.unlocked) StationLookup.getBusStop(line, station) else null

    private fun translations(n: LocalName): List<String?> = NameTranslator.translationLangs().map { NameTranslator.secondary(n, it) }

    /** Station name in the first translation language (Japanese if none), or null when the database doesn't know it. */
    fun stationLabel(key: StationKey): String? =
        rail(key.region, key.line, key.station)?.stationName?.let(::localLabel)

    fun describe(record: HistoryRecord, aliases: Map<StationKey, String> = emptyMap()): RouteDescription = when (record.category) {
        RecordCategory.OTHER, RecordCategory.SHOP -> RouteDescription(null)
        RecordCategory.CHARGE -> {
            // Ticket-machine top-ups record the station; other top-ups (mobile, shops) don't resolve and stay placeless.
            val station = rail(record.regionCode, record.entryLineCode, record.entryStationCode)
            if (station == null) RouteDescription(null)
            else combine(null, part(station.stationName)).copy(stations = listOfNotNull(mapStation(station)))
        }
        RecordCategory.BUS -> {
            val stop = bus(record.entryLineCode, record.entryStationCode)
            combine(
                stop?.companyName?.let(::part),
                stop?.stationName?.let(::part) ?: raw(record.entryLineCode, record.entryStationCode),
            ).copy(operator = stop?.companyName?.let(::localLabel))
        }
        RecordCategory.TRAIN -> {
            val from = rail(record.regionCode, record.entryLineCode, record.entryStationCode)
            val to = rail(record.regionCode, record.exitLineCode, record.exitStationCode)
            val fromAlias = aliases[StationKey(record.regionCode, record.entryLineCode, record.entryStationCode)]
            val toAlias = aliases[StationKey(record.regionCode, record.exitLineCode, record.exitStationCode)]
            val fromPart = fromAlias?.let(::plain) ?: from?.stationName?.let(::part) ?: raw(record.entryLineCode, record.entryStationCode)
            val toPart = toAlias?.let(::plain) ?: to?.stationName?.let(::part) ?: raw(record.exitLineCode, record.exitStationCode)
            val route = if (toPart.ja != fromPart.ja) {
                Part(
                    "${fromPart.ja} → ${toPart.ja}",
                    fromPart.alts.zip(toPart.alts) { f, t ->
                        if (f != null || t != null) "${f ?: fromPart.ja} → ${t ?: toPart.ja}" else null
                    },
                    "${fromPart.ruby} → ${toPart.ruby}",
                )
            } else fromPart
            val line = ((from ?: to)?.lineNames?.firstOrNull() ?: (from ?: to)?.companyName)?.let(::part)
            val stations = listOfNotNull(from, to).distinctBy { it.stationName.ja }.mapNotNull(::mapStation)
            combine(line, route).copy(stations = stations, operator = (from ?: to)?.companyName?.let(::localLabel))
        }
    }

    private fun localLabel(n: LocalName) = translations(n).firstOrNull { it != null } ?: n.display

    private fun mapStation(info: StationInfo): MapStation? {
        val lat = info.latitude ?: return null
        val lng = info.longitude ?: return null
        val name = info.stationName
        return MapStation(name.display, translations(name).filterNotNull(), lat, lng, NameTranslator.ruby(name))
    }

    private fun combine(prefix: Part?, label: Part): RouteDescription {
        val primary = listOfNotNull(prefix?.ja, label.ja).joinToString("　")
        val translations = label.alts.indices.mapNotNull { i ->
            val p = prefix?.alts?.get(i)
            val l = label.alts[i]
            if (p == null && l == null) null
            else listOfNotNull(prefix?.let { p ?: it.ja }, l ?: label.ja).joinToString("　")
        }
        val ruby = listOfNotNull(prefix?.ruby, label.ruby).joinToString("　")
        return RouteDescription(primary, translations, primaryRuby = ruby)
    }
}
