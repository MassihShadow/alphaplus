package com.alphaplus.vpn.util

/**
 * Country catalogue used by the "Free configs" section.
 * `emoji` and `aliases` are matching data for parsing remarks of public
 * config lists; the UI itself only shows code + localized name.
 */
data class Country(
    val code: String,
    val fa: String,
    val en: String,
    val emoji: String,
    val aliases: List<String> = emptyList()
)

object Countries {

    val ALL: List<Country> = listOf(
        Country("US", "آمریکا", "United States", "🇺🇸", listOf("USA", "America", "United States", "آمریکا")),
        Country("DE", "آلمان", "Germany", "🇩🇪", listOf("Germany", "آلمان")),
        Country("NL", "هلند", "Netherlands", "🇳🇱", listOf("Holland", "Netherlands", "Amsterdam", "هلند")),
        Country("GB", "انگلیس", "United Kingdom", "🇬🇧", listOf("UK", "England", "Britain", "London", "انگلیس", "انگلستان")),
        Country("CA", "کانادا", "Canada", "🇨🇦", listOf("Canada", "کانادا")),
        Country("FR", "فرانسه", "France", "🇫🇷", listOf("France", "Paris", "فرانسه")),
        Country("TR", "ترکیه", "Turkey", "🇹🇷", listOf("Turkey", "Turkiye", "Istanbul", "ترکیه")),
        Country("SE", "سوئد", "Sweden", "🇸🇪", listOf("Sweden", "Stockholm", "سوئد")),
        Country("CH", "سوئیس", "Switzerland", "🇨🇭", listOf("Switzerland", "Zurich", "سوئیس", "سوئیت")),
        Country("FI", "فنلاند", "Finland", "🇫🇮", listOf("Finland", "Helsinki", "فنلاند")),
        Country("AT", "اتریش", "Austria", "🇦🇹", listOf("Austria", "Vienna", "اتریش")),
        Country("PL", "لهستان", "Poland", "🇵🇱", listOf("Poland", "Warsaw", "لهستان")),
        Country("UA", "اوکراین", "Ukraine", "🇺🇦", listOf("Ukraine", "Kyiv", "اوکراین")),
        Country("IT", "ایتالیا", "Italy", "🇮🇹", listOf("Italy", "Milan", "ایتالیا")),
        Country("ES", "اسپانیا", "Spain", "🇪🇸", listOf("Spain", "Madrid", "اسپانیا")),
        Country("RO", "رومانی", "Romania", "🇷🇴", listOf("Romania", "Bucharest", "رومانی")),
        Country("MD", "مولداوی", "Moldova", "🇲🇩", listOf("Moldova", "مولداوی")),
        Country("HU", "مجارستان", "Hungary", "🇭🇺", listOf("Hungary", "Budapest", "مجارستان")),
        Country("BG", "بلغارستان", "Bulgaria", "🇧🇬", listOf("Bulgaria", "بلغارستان")),
        Country("RS", "صربستان", "Serbia", "🇷🇸", listOf("Serbia", "صربستان")),
        Country("LV", "لتونی", "Latvia", "🇱🇻", listOf("Latvia", "Riga", "لتونی")),
        Country("LT", "لیتوانی", "Lithuania", "🇱🇹", listOf("Lithuania", "Vilnius", "لیتوانی")),
        Country("EE", "استونی", "Estonia", "🇪🇪", listOf("Estonia", "استونی")),
        Country("CZ", "چک", "Czechia", "🇨🇿", listOf("Czech", "Czechia", "چک")),
        Country("IE", "ایرلند", "Ireland", "🇮🇪", listOf("Ireland", "ایرلند")),
        Country("BE", "بلژیک", "Belgium", "🇧🇪", listOf("Belgium", "بلژیک")),
        Country("DK", "دانمارک", "Denmark", "🇩🇰", listOf("Denmark", "دانمارک")),
        Country("NO", "نروژ", "Norway", "🇳🇴", listOf("Norway", "نروژ")),
        Country("IS", "ایسلند", "Iceland", "🇮🇸", listOf("Iceland", "ایسلند")),
        Country("GR", "یونان", "Greece", "🇬🇷", listOf("Greece", "یونان")),
        Country("PT", "پرتغال", "Portugal", "🇵🇹", listOf("Portugal", "پرتغال")),
        Country("CY", "قبرس", "Cyprus", "🇨🇾", listOf("Cyprus", "قبرس")),
        Country("RU", "روسیه", "Russia", "🇷🇺", listOf("Russia", "Moscow", "روسیه")),
        Country("JP", "ژاپن", "Japan", "🇯🇵", listOf("Japan", "Tokyo", "ژاپن")),
        Country("SG", "سنگاپور", "Singapore", "🇸🇬", listOf("Singapore", "سنگاپور")),
        Country("KR", "کره جنوبی", "South Korea", "🇰🇷", listOf("Korea", "Seoul", "کره")),
        Country("HK", "هنگ‌کنگ", "Hong Kong", "🇭🇰", listOf("HongKong", "Hong Kong", "هنگ کنگ", "هنگ‌کنگ")),
        Country("TW", "تایوان", "Taiwan", "🇹🇼", listOf("Taiwan", "تایوان")),
        Country("CN", "چین", "China", "🇨🇳", listOf("China", "چین")),
        Country("VN", "ویتنام", "Vietnam", "🇻🇳", listOf("Vietnam", "ویتنام")),
        Country("TH", "تایلند", "Thailand", "🇹🇭", listOf("Thailand", "تایلند")),
        Country("MY", "مالزی", "Malaysia", "🇲🇾", listOf("Malaysia", "مالزی")),
        Country("ID", "اندونزی", "Indonesia", "🇮🇩", listOf("Indonesia", "اندونزی")),
        Country("IN", "هند", "India", "🇮🇳", listOf("India", "هند")),
        Country("AE", "امارات", "UAE", "🇦🇪", listOf("UAE", "Dubai", "Emirates", "امارات", "دبی")),
        Country("SA", "عربستان", "Saudi Arabia", "🇸🇦", listOf("Saudi", "Riyadh", "عربستان", "سعودی")),
        Country("QA", "قطر", "Qatar", "🇶🇦", listOf("Qatar", "قطر")),
        Country("KW", "کویت", "Kuwait", "🇰🇼", listOf("Kuwait", "کویت")),
        Country("OM", "عمان", "Oman", "🇴🇲", listOf("Oman", "عمان")),
        Country("BH", "بحرین", "Bahrain", "🇧🇭", listOf("Bahrain", "بحرین")),
        Country("IQ", "عراق", "Iraq", "🇮🇶", listOf("Iraq", "عراق")),
        Country("IR", "ایران", "Iran", "🇮🇷", listOf("Iran", "ایران")),
        Country("GE", "گرجستان", "Georgia", "🇬🇪", listOf("Georgia", "Tbilisi", "گرجستان")),
        Country("AM", "ارمنستان", "Armenia", "🇦🇲", listOf("Armenia", "Yerevan", "ارمنستان")),
        Country("AZ", "آذربایجان", "Azerbaijan", "🇦🇿", listOf("Azerbaijan", "آذربایجان")),
        Country("KZ", "قزاقستان", "Kazakhstan", "🇰🇿", listOf("Kazakhstan", "قزاقستان")),
        Country("AU", "استرالیا", "Australia", "🇦🇺", listOf("Australia", "Sydney", "استرالیا")),
        Country("NZ", "نیوزیلند", "New Zealand", "🇳🇿", listOf("New Zealand", "نیوزیلند")),
        Country("BR", "برزیل", "Brazil", "🇧🇷", listOf("Brazil", "برزیل")),
        Country("AR", "آرژانتین", "Argentina", "🇦🇷", listOf("Argentina", "آرژانتین")),
        Country("CL", "شیلی", "Chile", "🇨🇱", listOf("Chile", "شیلی")),
        Country("MX", "مکزیک", "Mexico", "🇲🇽", listOf("Mexico", "مکزیک")),
        Country("ZA", "آفریقای جنوبی", "South Africa", "🇿🇦", listOf("South Africa", "آفریقای جنوبی")),
        Country("EG", "مصر", "Egypt", "🇪🇬", listOf("Egypt", "مصر")),
        Country("MA", "مراکش", "Morocco", "🇲🇦", listOf("Morocco", "مراکش")),
        Country("NG", "نیجریه", "Nigeria", "🇳🇬", listOf("Nigeria", "نیجریه")),
        Country("TN", "تونس", "Tunisia", "🇹🇳", listOf("Tunisia", "تونس"))
    )

    private val emojiMap: Map<String, String> = ALL.associate { it.emoji to it.code }
    private val codeRegexes: Map<String, Regex> = ALL.associate {
        it.code to Regex("(^|[^A-Za-z])${Regex.escape(it.code)}([^A-Za-z]|$)")
    }

    /** Best-effort country detection from a config remark (and optionally host). */
    fun detect(remark: String, host: String = ""): String {
        if (remark.isBlank() && host.isBlank()) return ""
        for ((emoji, code) in emojiMap) {
            if (remark.contains(emoji)) return code
        }
        val haystack = "$remark $host"
        for (c in ALL) {
            if (codeRegexes[c.code]?.containsMatchIn(haystack) == true) return c.code
            for (alias in c.aliases) {
                if (haystack.contains(alias, ignoreCase = true)) return c.code
            }
        }
        return ""
    }
}
