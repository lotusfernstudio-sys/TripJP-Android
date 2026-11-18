/*
 * Station-ID formulas (rail: (areaCode shl 16) or (lineCode shl 8) or stationCode, where
 * areaCode = regionCode shr 6; bus: (lineCode shl 8) or stationCode) ported from FareBot's
 * SuicaUtil.kt — see /NOTICE-THIRD-PARTY.md. The Suica record format itself (which bytes hold
 * region/line/station codes) is separately documented community knowledge, not FareBot's IP.
 */
package com.lotusfern.tripjp.mdst

import android.content.Context
import com.lotusfern.tripjp.i18n.LocalName
import com.lotusfern.tripjp.i18n.NameKind
import com.lotusfern.tripjp.i18n.NameTranslator

data class StationInfo(
    val stationName: LocalName,
    val companyName: LocalName?,
    val lineNames: List<LocalName>,
    val latitude: Double?,
    val longitude: Double?,
)

object StationLookup {
    private const val RAIL_ASSET = "suica_rail.mdst"
    private const val BUS_ASSET = "suica_bus.mdst"

    private var railReader: MdstStationTableReader? = null
    private var busReader: MdstStationTableReader? = null
    private var loaded = false

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (loaded) return
        railReader = runCatching {
            MdstStationTableReader.fromByteArray(context.assets.open(RAIL_ASSET).use { it.readBytes() })
        }.getOrNull()
        busReader = runCatching {
            MdstStationTableReader.fromByteArray(context.assets.open(BUS_ASSET).use { it.readBytes() })
        }.getOrNull()
        NameTranslator.ensureLoaded(context)
        loaded = true
    }

    fun getRailStation(regionCode: Int, lineCode: Int, stationCode: Int): StationInfo? {
        val reader = railReader ?: return null
        val areaCode = (regionCode shr 6) and 0xFF
        val stationId = (areaCode shl 16) or ((lineCode and 0xFF) shl 8) or (stationCode and 0xFF)
        if (stationId == 0) return null
        return resolve(reader, stationId)
    }

    fun getBusStop(lineCode: Int, stationCode: Int): StationInfo? {
        val reader = busReader ?: return null
        val stationId = ((lineCode and 0xFF) shl 8) or (stationCode and 0xFF)
        if (stationId == 0) return null
        return resolve(reader, stationId)
    }

    private fun resolve(reader: MdstStationTableReader, stationId: Int): StationInfo? {
        val station = reader.getStationById(stationId) ?: return null
        val name = bestName(station.name, NameKind.STATION) ?: return null
        val company = station.operatorId.takeIf { it != 0 }
            ?.let { reader.getOperator(it) }
            ?.let { bestName(it.name, NameKind.OPERATOR) }
        val lines = station.lineId.mapNotNull { lineId -> reader.getLine(lineId)?.let { bestName(it.name, NameKind.LINE) } }
        val hasGeo = station.latitude != 0f || station.longitude != 0f
        return StationInfo(
            name, company, lines,
            latitude = station.latitude.toDouble().takeIf { hasGeo },
            longitude = station.longitude.toDouble().takeIf { hasGeo },
        )
    }

    private fun bestName(names: Names, kind: NameKind): LocalName? {
        val ja = names.local.ifEmpty { names.english }
        return if (ja.isEmpty()) null else LocalName(ja, names.english, kind)
    }
}
