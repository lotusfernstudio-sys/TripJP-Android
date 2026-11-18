/*
 * Ported from FareBot (https://github.com/codebutler/farebot), itself ported from
 * Metrodroid (https://github.com/metrodroid/metrodroid).
 * Copyright 2018 Michael Farrell, Copyright 2025 Eric Butler.
 * Licensed under GPL-3.0 — see /NOTICE-THIRD-PARTY.md at the repo root.
 *
 * Binary format ("MdST"):
 * - 4 bytes magic "MdST", 4 bytes version (must be 1, big-endian), 4 bytes stations_len (big-endian)
 * - varint-delimited StationDb protobuf header
 * - varint-delimited MdstStation protobuf messages (repeated)
 * - varint-delimited station-id -> byte-offset index map
 */
package com.lotusfern.tripjp.mdst

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.protobuf.ProtoBuf

@OptIn(ExperimentalSerializationApi::class)
class MdstStationTableReader private constructor(
    private val data: ByteArray,
    private val stationDb: StationDb,
    private val stationsStart: Int,
    private val stationsLength: Int,
) {
    private val stationIndex: Map<Int, Int> by lazy {
        val indexStart = stationsStart + stationsLength
        if (indexStart >= data.size) emptyMap()
        else parseStationIndex(readDelimitedBytes(data, indexStart).first)
    }

    val localLanguages: List<String> get() = stationDb.localLanguages

    fun getStationById(id: Int): MdstStation? {
        val offset = stationIndex[id] ?: return null
        val absoluteOffset = stationsStart + offset
        if (absoluteOffset >= data.size) return null
        return try {
            val (bytes, _) = readDelimitedBytes(data, absoluteOffset)
            ProtoBuf.decodeFromByteArray<MdstStation>(bytes)
        } catch (e: Exception) {
            null
        }
    }

    fun getOperator(id: Int): Operator? = stationDb.operators[id]
    fun getLine(id: Int): Line? = stationDb.lines[id]

    companion object {
        private val MAGIC = byteArrayOf(0x4d, 0x64, 0x53, 0x54) // "MdST"
        private const val VERSION = 1

        fun fromByteArray(data: ByteArray): MdstStationTableReader {
            if (data.size < 12) throw InvalidHeaderException("File too small")
            for (i in 0 until 4) {
                if (data[i] != MAGIC[i]) throw InvalidHeaderException("Invalid magic")
            }
            val version = readUint32BE(data, 4)
            if (version != VERSION) throw InvalidHeaderException("Unsupported version: $version")
            val stationsLength = readUint32BE(data, 8)

            val (headerBytes, headerEnd) = readDelimitedBytes(data, 12)
            val stationDb = ProtoBuf.decodeFromByteArray<StationDb>(headerBytes)

            return MdstStationTableReader(data, stationDb, headerEnd, stationsLength)
        }

        private fun readUint32BE(data: ByteArray, offset: Int): Int =
            ((data[offset].toInt() and 0xFF) shl 24) or
                ((data[offset + 1].toInt() and 0xFF) shl 16) or
                ((data[offset + 2].toInt() and 0xFF) shl 8) or
                (data[offset + 3].toInt() and 0xFF)

        private fun readDelimitedBytes(data: ByteArray, offset: Int): Pair<ByteArray, Int> {
            var pos = offset
            var length = 0
            var shift = 0
            while (pos < data.size) {
                val b = data[pos].toInt() and 0xFF
                pos++
                length = length or ((b and 0x7F) shl shift)
                if (b and 0x80 == 0) break
                shift += 7
            }
            return Pair(data.copyOfRange(pos, pos + length), pos + length)
        }

        // kotlinx.serialization.protobuf fails on proto3 map entries whose value is the
        // default (0), since proto3 omits default values from the wire but kotlinx expects
        // them present. Hand-rolled varint parser so index entries pointing at station 0
        // aren't silently dropped. See: Kotlin/kotlinx.serialization#3113
        private fun parseStationIndex(bytes: ByteArray): Map<Int, Int> {
            val map = HashMap<Int, Int>()
            var pos = 0
            while (pos < bytes.size) {
                val (tag, nextPos) = readVarint(bytes, pos)
                pos = nextPos
                val fieldNumber = tag ushr 3
                val wireType = tag and 0x07
                if (fieldNumber == 1 && wireType == 2) {
                    val (entryLen, entryStart) = readVarint(bytes, pos)
                    pos = entryStart
                    val entryEnd = pos + entryLen
                    var key = 0
                    var value = 0
                    var entryPos = pos
                    while (entryPos < entryEnd) {
                        val (entryTag, entryNext) = readVarint(bytes, entryPos)
                        entryPos = entryNext
                        val entryField = entryTag ushr 3
                        val entryWire = entryTag and 0x07
                        if (entryWire == 0) {
                            val (v, vNext) = readVarint(bytes, entryPos)
                            entryPos = vNext
                            if (entryField == 1) key = v else if (entryField == 2) value = v
                        } else break
                    }
                    map[key] = value
                    pos = entryEnd
                } else {
                    pos = skipField(bytes, pos, wireType)
                }
            }
            return map
        }

        private fun readVarint(data: ByteArray, offset: Int): Pair<Int, Int> {
            var pos = offset
            var result = 0
            var shift = 0
            while (pos < data.size) {
                val b = data[pos].toInt() and 0xFF
                pos++
                result = result or ((b and 0x7F) shl shift)
                if (b and 0x80 == 0) break
                shift += 7
            }
            return Pair(result, pos)
        }

        private fun skipField(data: ByteArray, offset: Int, wireType: Int): Int = when (wireType) {
            0 -> readVarint(data, offset).second
            1 -> offset + 8
            2 -> { val (len, start) = readVarint(data, offset); start + len }
            5 -> offset + 4
            else -> data.size
        }
    }

    class InvalidHeaderException(message: String) : Exception(message)
}
