package com.lotusfern.tripjp.ocr

import com.lotusfern.tripjp.data.PaymentMethod

/**
 * How a receipt was paid, from its OCR rows: "PASMO支払", "クレジット", "PayPay", "お預り". Android only for now
 * (kept out of ReceiptParser so the iOS parity bench is unchanged; port with the iOS spending screens).
 */
object PaymentDetector {
    private val QR = Regex("""PayPay|ペイペイ|d\s*払い|楽天\s*ペイ|au\s*PAY|メルペイ|ゆうちょPay|Alipay|支付宝|WeChat|微信|銀聯\s*QR|QR\s*(コード)?\s*(決済|支払)""", RegexOption.IGNORE_CASE)
    private val IC = Regex("""Suica|PASMO|ICOCA|TOICA|manaca|SUGOCA|nimoca|はやかけん|Kitaca|PiTaPa|交通系|nanaco|WAON|Edy|(?<![A-Za-z])iD(?![A-Za-z])|QUICPay|電子マネー""", RegexOption.IGNORE_CASE)
    private val CARD = Regex("""クレジット|ｸﾚｼﾞｯﾄ|VISA|JCB|Master\s*Card|MASTER|AMEX|アメックス|ダイナース|Diners|銀聯|UnionPay|カード\s*(支払|払|決済|売上)|CREDIT""", RegexOption.IGNORE_CASE)
    private val CASH = Regex("""お?預\s*[りか]|現\s*金|お\s*釣|釣\s*銭|CASH""", RegexOption.IGNORE_CASE)
    /** Lines about payment (not ads at the bottom: "PayPayが使えます"). */
    private val PAY_LINE = Regex("""支払|払い|決済|残高|預り|預かり|お釣|釣銭|現金|利用|売上|¥|\d""")

    fun detect(rows: List<String>): PaymentMethod? {
        val lines = rows.filter { PAY_LINE.containsMatchIn(it) && !Regex("""使え|ご利用いただけ|対応""").containsMatchIn(it) }
        return when {
            lines.any { QR.containsMatchIn(it) } -> PaymentMethod.QR
            lines.any { IC.containsMatchIn(it) } -> PaymentMethod.IC
            lines.any { CARD.containsMatchIn(it) } -> PaymentMethod.CARD
            lines.any { CASH.containsMatchIn(it) } -> PaymentMethod.CASH
            else -> null
        }
    }
}
