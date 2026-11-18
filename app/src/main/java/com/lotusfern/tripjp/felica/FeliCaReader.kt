package com.lotusfern.tripjp.felica

import android.nfc.tech.NfcF

data class BlockReadResult(val ok: Boolean, val statusFlag1: Int, val statusFlag2: Int, val data: ByteArray?)

/** Raw FeliCa "Read Without Encryption" (0x06) transport over an already-connected [NfcF] tech. */
class FeliCaReader(private val nfcF: NfcF) {

    val idm: ByteArray = nfcF.tag.id

    fun readBlock(serviceCode: Int, blockNumber: Int): BlockReadResult {
        val response = nfcF.transceive(buildReadCommand(idm, serviceCode, blockNumber))
        return parseReadResponse(response)
    }

    /** Reads block 0, 1, 2, ... until the card reports the block doesn't exist. */
    fun readAllBlocks(serviceCode: Int, maxBlocks: Int = 32): List<ByteArray> {
        val blocks = mutableListOf<ByteArray>()
        for (block in 0 until maxBlocks) {
            val result = readBlock(serviceCode, block)
            if (!result.ok || result.data == null) break
            blocks.add(result.data)
        }
        return blocks
    }

    /** FeliCa "Request Service" (0x02) — checks which of [serviceCodes] exist on the card,
     *  without reading any block data. Used only for card-family fingerprinting. */
    fun requestServices(serviceCodes: List<Int>): Map<Int, Boolean> {
        val result = mutableMapOf<Int, Boolean>()
        for (chunk in serviceCodes.chunked(32)) {
            val body = mutableListOf<Byte>()
            body += 0x02.toByte()
            body += idm.toList()
            body += chunk.size.toByte()
            for (code in chunk) {
                body += (code and 0xFF).toByte()
                body += ((code shr 8) and 0xFF).toByte()
            }
            val frame = ByteArray(body.size + 1)
            frame[0] = frame.size.toByte()
            body.forEachIndexed { i, b -> frame[i + 1] = b }

            val resp = try {
                nfcF.transceive(frame)
            } catch (e: Exception) {
                continue
            }
            if (resp.size < 11) continue
            val numNode = resp[10].toInt() and 0xFF
            for (i in 0 until numNode) {
                val off = 11 + i * 2
                if (off + 1 >= resp.size || i >= chunk.size) break
                val keyVer = (resp[off].toInt() and 0xFF) or ((resp[off + 1].toInt() and 0xFF) shl 8)
                result[chunk[i]] = keyVer != 0xFFFF
            }
        }
        return result
    }

    private fun buildReadCommand(idm: ByteArray, serviceCode: Int, blockNumber: Int): ByteArray {
        val body = mutableListOf<Byte>()
        body += 0x06.toByte()                              // Read Without Encryption
        body += idm.toList()
        body += 0x01.toByte()                              // number of services
        body += (serviceCode and 0xFF).toByte()             // service code, little-endian
        body += ((serviceCode shr 8) and 0xFF).toByte()
        body += 0x01.toByte()                               // number of blocks
        body += 0x80.toByte()                                // block list element: 2-byte form, service index 0
        body += blockNumber.toByte()

        val frame = ByteArray(body.size + 1)
        frame[0] = frame.size.toByte()
        body.forEachIndexed { i, b -> frame[i + 1] = b }
        return frame
    }

    private fun parseReadResponse(resp: ByteArray): BlockReadResult {
        if (resp.size < 12) return BlockReadResult(false, -1, -1, null)
        val sf1 = resp[10].toInt() and 0xFF
        val sf2 = resp[11].toInt() and 0xFF
        if (sf1 != 0x00 || resp.size < 13 + 16) return BlockReadResult(false, sf1, sf2, null)
        val numBlocks = resp[12].toInt() and 0xFF
        if (numBlocks < 1) return BlockReadResult(false, sf1, sf2, null)
        return BlockReadResult(true, sf1, sf2, resp.copyOfRange(13, 29))
    }
}
