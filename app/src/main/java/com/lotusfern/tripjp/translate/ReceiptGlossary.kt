package com.lotusfern.tripjp.translate

import java.text.Normalizer

/**
 * Receipt goods names are abbreviations, half-width katakana, brands and model codes; machine translation of them
 * is often odd. This cleans a name before translation, answers common receipt words from a small glossary, and
 * drops translations that look wrong (better no line than a strange one). Pure, JVM-tested.
 */
object ReceiptGlossary {

    /** Half-width to full-width (NFKC), then remove model codes, quantities, prices and marks. */
    fun clean(name: String): String = Normalizer.normalize(name, Normalizer.Form.NFKC)
        .replace(Regex("""[※★☆◎●○*#]"""), " ")
        .replace(Regex("""(?i)\b[A-Z]*\d+[A-Z\d\-]*\b"""), " ") // model codes / numbers (PK03, 4901234, 2個)
        .replace(Regex("""\d+\s*(個|本|枚|点|袋|g|kg|ml|mL|L|円)"""), " ")
        .replace(Regex("""[xX×]\s*\d+"""), " ")
        .replace(Regex("""\s+"""), " ").trim()

    /** Target languages that have glossary entries: zh-Hant, zh-Hans, en, ko. */
    enum class Lang { HANT, HANS, EN, KO }

    // Japanese → Traditional, Simplified, English, Korean.
    private val WORDS: Map<String, Array<String>> = mapOf(
        "おにぎり" to arrayOf("飯糰", "饭团", "rice ball", "주먹밥"),
        "手巻おにぎり" to arrayOf("手卷飯糰", "手卷饭团", "hand-rolled rice ball", "주먹밥"),
        "弁当" to arrayOf("便當", "便当", "bento", "도시락"),
        "サンドイッチ" to arrayOf("三文治", "三明治", "sandwich", "샌드위치"),
        "パン" to arrayOf("麵包", "面包", "bread", "빵"),
        "菓子" to arrayOf("零食", "零食", "snack", "과자"),
        "お菓子" to arrayOf("零食", "零食", "snack", "과자"),
        "チョコレート" to arrayOf("朱古力", "巧克力", "chocolate", "초콜릿"),
        "せんべい" to arrayOf("仙貝", "仙贝", "rice cracker", "센베이"),
        "抹茶" to arrayOf("抹茶", "抹茶", "matcha", "말차"),
        "緑茶" to arrayOf("綠茶", "绿茶", "green tea", "녹차"),
        "お茶" to arrayOf("茶", "茶", "tea", "차"),
        "水" to arrayOf("水", "水", "water", "물"),
        "天然水" to arrayOf("天然水", "天然水", "mineral water", "천연수"),
        "コーヒー" to arrayOf("咖啡", "咖啡", "coffee", "커피"),
        "ビール" to arrayOf("啤酒", "啤酒", "beer", "맥주"),
        "日本酒" to arrayOf("日本清酒", "日本清酒", "sake", "사케"),
        "ウイスキー" to arrayOf("威士忌", "威士忌", "whisky", "위스키"),
        "牛乳" to arrayOf("牛奶", "牛奶", "milk", "우유"),
        "ヨーグルト" to arrayOf("乳酪", "酸奶", "yoghurt", "요거트"),
        "アイス" to arrayOf("雪糕", "冰淇淋", "ice cream", "아이스크림"),
        "カップ麺" to arrayOf("杯麵", "杯面", "cup noodles", "컵라면"),
        "ラーメン" to arrayOf("拉麵", "拉面", "ramen", "라멘"),
        "化粧水" to arrayOf("化妝水", "化妆水", "toner", "스킨"),
        "乳液" to arrayOf("乳液", "乳液", "emulsion", "로션"),
        "美容液" to arrayOf("精華", "精华", "serum", "세럼"),
        "クリーム" to arrayOf("面霜", "面霜", "cream", "크림"),
        "日焼け止め" to arrayOf("防曬", "防晒", "sunscreen", "선크림"),
        "洗顔" to arrayOf("洗面乳", "洗面奶", "face wash", "클렌저"),
        "シャンプー" to arrayOf("洗頭水", "洗发水", "shampoo", "샴푸"),
        "リップ" to arrayOf("潤唇膏", "润唇膏", "lip balm", "립밤"),
        "マスク" to arrayOf("口罩／面膜", "口罩／面膜", "mask", "마스크"),
        "フェイスマスク" to arrayOf("面膜", "面膜", "face mask", "마스크팩"),
        "目薬" to arrayOf("眼藥水", "眼药水", "eye drops", "안약"),
        "胃薬" to arrayOf("胃藥", "胃药", "stomach medicine", "위장약"),
        "風邪薬" to arrayOf("感冒藥", "感冒药", "cold medicine", "감기약"),
        "鎮痛剤" to arrayOf("止痛藥", "止痛药", "painkiller", "진통제"),
        "湿布" to arrayOf("藥布", "膏药贴", "pain patch", "파스"),
        "サプリ" to arrayOf("保健品", "保健品", "supplement", "영양제"),
        "サプリメント" to arrayOf("保健品", "保健品", "supplement", "영양제"),
        "歯ブラシ" to arrayOf("牙刷", "牙刷", "toothbrush", "칫솔"),
        "歯磨き粉" to arrayOf("牙膏", "牙膏", "toothpaste", "치약"),
        "レジ袋" to arrayOf("膠袋", "塑料袋", "plastic bag", "비닐봉투"),
        "袋" to arrayOf("袋", "袋", "bag", "봉투"),
        "傘" to arrayOf("雨傘", "雨伞", "umbrella", "우산"),
        "電池" to arrayOf("電池", "电池", "battery", "배터리"),
        "充電器" to arrayOf("充電器", "充电器", "charger", "충전기"),
        "ケーブル" to arrayOf("線", "数据线", "cable", "케이블"),
        "イヤホン" to arrayOf("耳機", "耳机", "earphones", "이어폰"),
        "カメラ" to arrayOf("相機", "相机", "camera", "카메라"),
        "炊飯器" to arrayOf("電飯煲", "电饭煲", "rice cooker", "밥솥"),
        "ドライヤー" to arrayOf("風筒", "吹风机", "hair dryer", "드라이어"),
        "時計" to arrayOf("手錶", "手表", "watch", "시계"),
        "Tシャツ" to arrayOf("T恤", "T恤", "T-shirt", "티셔츠"),
        "靴下" to arrayOf("襪", "袜子", "socks", "양말"),
        "タオル" to arrayOf("毛巾", "毛巾", "towel", "수건"),
        "ハンカチ" to arrayOf("手帕", "手帕", "handkerchief", "손수건"),
        "財布" to arrayOf("銀包", "钱包", "wallet", "지갑"),
        "枝豆" to arrayOf("毛豆", "毛豆", "edamame", "풋콩"),
        "唐揚げ" to arrayOf("日式炸雞", "日式炸鸡", "karaage fried chicken", "가라아게"),
        "からあげ" to arrayOf("日式炸雞", "日式炸鸡", "karaage fried chicken", "가라아게"),
        "焼き鳥" to arrayOf("串燒雞", "烤鸡串", "yakitori", "야키토리"),
        "焼鳥" to arrayOf("串燒雞", "烤鸡串", "yakitori", "야키토리"),
        "生ビール" to arrayOf("生啤", "生啤", "draft beer", "생맥주"),
        "生中" to arrayOf("中杯生啤", "中杯生啤", "draft beer (medium)", "생맥주 중"),
        "中" to arrayOf("中杯（生啤）", "中杯（生啤）", "medium (draft beer)", "중"),
        "ハイボール" to arrayOf("威士忌梳打", "威士忌苏打", "highball", "하이볼"),
        "レモンサワー" to arrayOf("檸檬沙瓦", "柠檬沙瓦", "lemon sour", "레몬사와"),
        "ウーロン茶" to arrayOf("烏龍茶", "乌龙茶", "oolong tea", "우롱차"),
        "お通し" to arrayOf("餐前小食（座位費）", "餐前小食（座位费）", "table charge snack", "기본 안주"),
        "チャージ料" to arrayOf("座位費", "座位费", "table charge", "자릿세"),
        "お冷" to arrayOf("冰水", "冰水", "water", "물"),
        "刺身" to arrayOf("刺身", "刺身", "sashimi", "사시미"),
        "寿司" to arrayOf("壽司", "寿司", "sushi", "스시"),
        "平日寿司" to arrayOf("平日壽司", "平日寿司", "weekday sushi", "평일 스시"),
        "鶏テキ" to arrayOf("雞扒", "鸡排", "chicken steak", "치킨 스테이크"),
        "じゃがバター" to arrayOf("牛油薯仔", "黄油土豆", "butter potato", "감자버터"),
        "値引" to arrayOf("折扣", "折扣", "discount", "할인"),
        "割引" to arrayOf("折扣", "折扣", "discount", "할인"),
        "クーポン値引" to arrayOf("優惠券折扣", "优惠券折扣", "coupon discount", "쿠폰 할인"),
    )

    fun lookup(cleaned: String, lang: Lang): String? = WORDS[cleaned.replace(" ", "")]?.get(lang.ordinal)

    /** Known chain at the start of a store name: its local name, plus the rest (branch) as printed. */
    fun lookupStore(storeName: String, lang: Lang): String? =
        splitStore(storeName, lang)?.let { (local, rest) -> if (rest.isEmpty()) local else "$local $rest" }

    /** Known chain at the start of [storeName]: (its local name, the branch as printed, e.g. "台東浅草橋1丁目店"). */
    fun splitStore(storeName: String, lang: Lang): Pair<String, String>? {
        val name = storeName.trim()
        val e = com.lotusfern.tripjp.ocr.StoreDirectory.ALL.filter { name.startsWith(it.ja) }.maxByOrNull { it.ja.length } ?: return null
        val local = when (lang) { Lang.HANT -> e.hant; Lang.HANS -> e.hans; Lang.EN -> e.en; Lang.KO -> e.ko ?: e.en }
        return local to name.removePrefix(e.ja).trim()
    }

    private val JAPANESE = Regex("""[぀-ヿ]""")
    private val CJK = Regex("""[一-鿿]""")
    private val HANGUL = Regex("""[가-힯]""")

    /** Hides translations that look wrong: still Japanese, unchanged, or not in the target script. */
    fun plausible(source: String, translated: String, targetScript: Script): Boolean {
        val t = translated.trim()
        if (t.isEmpty() || t == source.trim()) return false
        if (JAPANESE.containsMatchIn(t)) return false
        return when (targetScript) {
            Script.CJK -> CJK.containsMatchIn(t)
            Script.HANGUL -> HANGUL.containsMatchIn(t)
            Script.OTHER -> !CJK.containsMatchIn(t)
        }
    }

    enum class Script { CJK, HANGUL, OTHER }
}
