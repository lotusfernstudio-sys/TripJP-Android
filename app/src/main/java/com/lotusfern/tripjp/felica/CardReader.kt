package com.lotusfern.tripjp.felica

import android.nfc.Tag
import android.nfc.tech.NfcF
import java.io.IOException

data class LedgerEntry(
    val record: HistoryRecord,
    /** Positive = top-up/credit, negative = fare/purchase deduction. Derived by diffing
     *  this record's balance against the next-older record's balance — no guessed
     *  "charge" process-type code needed for this, unlike the category classification. */
    val amount: Int?
)

data class CardReadResult(
    val idmHex: String,
    val systemCode: Int?,
    val balance: Int?,
    val ledger: List<LedgerEntry>,
    /** Raw, currently-undecoded bytes per block of service 0x008B. Child/adult status is
     *  NOT asserted from this: no verified byte layout for child cards exists yet. */
    val rawAttributeBlocks: List<ByteArray>,
    val gatePasses: List<GatePass>,
    /** Raw 16-byte blocks, newest first: history (0x090F) and gate (0x108F). Stored so old rows survive re-reads. */
    val rawHistoryBlocks: List<ByteArray> = emptyList(),
    val rawGateBlocks: List<ByteArray> = emptyList(),
    /** null = ambiguous/unrecognized service-code fingerprint, shown generically in the UI. */
    val cardTypeName: String?
)

sealed class CardReadOutcome {
    data class Success(val result: CardReadResult) : CardReadOutcome()
    data class NotFeliCa(val techList: List<String>) : CardReadOutcome()
    data class Failed(val message: String) : CardReadOutcome()
}

object CardReader {

    fun read(tag: Tag): CardReadOutcome {
        val nfcF = NfcF.get(tag) ?: return CardReadOutcome.NotFeliCa(tag.techList.toList())

        return try {
            nfcF.connect()
            try {
                val reader = FeliCaReader(nfcF)
                val historyBlocks = reader.readAllBlocks(FeliCaConstants.SERVICE_HISTORY)
                val attributeBlocks = reader.readAllBlocks(FeliCaConstants.SERVICE_ATTRIBUTE, maxBlocks = 4)
                val gateBlocks = reader.readAllBlocks(FeliCaConstants.SERVICE_GATE, maxBlocks = 3)

                val records = historyBlocks.map(::parseHistoryRecord)
                // records[0] is newest (block 0). Amount = this balance - next-older balance.
                val ledger = records.mapIndexed { i, record ->
                    val olderBalance = records.getOrNull(i + 1)?.balanceAfter
                    val amount = olderBalance?.let { record.balanceAfter - it }
                    LedgerEntry(record, amount)
                }

                val presentServices = reader.requestServices(CardTypeDetector.ALL_CANDIDATE_SERVICES)
                    .filterValues { it }.keys
                val cardTypeName = CardTypeDetector.detect(presentServices)

                CardReadOutcome.Success(
                    CardReadResult(
                        idmHex = reader.idm.joinToString("") { "%02X".format(it) },
                        systemCode = runCatching { nfcF.systemCode?.let { sc -> ((sc[0].toInt() and 0xFF) shl 8) or (sc[1].toInt() and 0xFF) } }.getOrNull(),
                        balance = records.firstOrNull()?.balanceAfter,
                        ledger = ledger,
                        rawAttributeBlocks = attributeBlocks,
                        gatePasses = gateBlocks.mapNotNull(::parseGatePass),
                        rawHistoryBlocks = historyBlocks,
                        rawGateBlocks = gateBlocks,
                        cardTypeName = cardTypeName
                    )
                )
            } finally {
                runCatching { nfcF.close() }
            }
        } catch (e: IOException) {
            CardReadOutcome.Failed(e.message ?: "IO error while reading tag")
        }
    }
}
