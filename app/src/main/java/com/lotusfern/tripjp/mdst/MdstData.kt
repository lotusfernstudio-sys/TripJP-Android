/*
 * Ported from FareBot (https://github.com/codebutler/farebot), itself ported from
 * Metrodroid (https://github.com/metrodroid/metrodroid).
 * Copyright 2018 Michael Farrell, Copyright 2025 Eric Butler.
 * Licensed under GPL-3.0 — see /NOTICE-THIRD-PARTY.md at the repo root.
 */
package com.lotusfern.tripjp.mdst

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber
import kotlinx.serialization.protobuf.ProtoPacked

enum class TransportType {
    UNKNOWN, BUS, TRAIN, TRAM, METRO, FERRY, TICKET_MACHINE,
    VENDING_MACHINE, POS, OTHER, BANNED, TROLLEYBUS, TOLL_ROAD, MONORAIL,
}

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class Names(
    @ProtoNumber(1) val english: String = "",
    @ProtoNumber(2) val local: String = "",
    @ProtoNumber(3) val englishShort: String = "",
    @ProtoNumber(4) val localShort: String = "",
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class Operator(
    @ProtoNumber(3) val name: Names = Names(),
    @ProtoNumber(4) val defaultTransport: Int = 0,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class Line(
    @ProtoNumber(3) val name: Names = Names(),
    @ProtoNumber(4) val transport: Int = 0,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class MdstStation(
    @ProtoNumber(1) val id: Int = 0,
    @ProtoNumber(8) val name: Names = Names(),
    @ProtoNumber(4) val latitude: Float = 0f,
    @ProtoNumber(5) val longitude: Float = 0f,
    @ProtoNumber(6) val operatorId: Int = 0,
    @ProtoNumber(7) @ProtoPacked val lineId: List<Int> = emptyList(),
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class StationDb(
    @ProtoNumber(1) val version: Long = 0,
    @ProtoNumber(2) val localLanguages: List<String> = emptyList(),
    @ProtoNumber(3) val operators: Map<Int, Operator> = emptyMap(),
    @ProtoNumber(4) val lines: Map<Int, Line> = emptyMap(),
    @ProtoNumber(5) val ttsHintLanguage: String = "",
    @ProtoNumber(6) val licenseNotice: String = "",
)
