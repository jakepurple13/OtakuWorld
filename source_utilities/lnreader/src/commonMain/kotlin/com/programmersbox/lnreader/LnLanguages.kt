package com.programmersbox.lnreader

/** LNReader repos name a language in the language itself. */
object LnLanguages {
    private const val LEFT_TO_RIGHT_MARK = "\u200E"

    private val codes = mapOf(
        "العربية" to "ar",
        "বাংলা" to "bn",
        "中文, 汉语, 漢語" to "zh",
        "English" to "en",
        "Français" to "fr",
        "Bahasa Indonesia" to "id",
        "日本語" to "ja",
        "조선말, 한국어" to "ko",
        "Polski" to "pl",
        "Português" to "pt",
        "Русский" to "ru",
        "Español" to "es",
        "ไทย" to "th",
        "Türkçe" to "tr",
        "Українська" to "uk",
        "Tiếng Việt" to "vi",
        "Multi" to "all",
    )

    /** Null for an unknown [name]. */
    fun codeFor(name: String): String? = codes[name.replace(LEFT_TO_RIGHT_MARK, "").trim()]
}
