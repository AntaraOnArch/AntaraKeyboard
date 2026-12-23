package com.example.antarakeyboard

object SpecialChars {

    val DIACRITICS = listOf(
        "á","à","ä","â","ã","å",
        "é","è","ë","ê",
        "í","ì","ï","î",
        "ó","ò","ö","ô","õ",
        "ú","ù","ü","û",
        "č","ć","š","ž","đ"
    )

    val CURRENCY = listOf("€","$","£","¥","¢","₿","₹","₽","₩","₺","₴","₦","₱","¤")

    val SYMBOLS = listOf(
        "@","#","&","%","*","+","=",
        "!","?","~","^","|","\\",
        "-","_","/","<",">","`",
        "°","•","§","©","®","™",
        "¶","†","‡","‰","¦","¬",
        "○","●","□","■","◇","◆","△","▲",
        "☆","★","♤","♡","♢","♧","✓","✗","♪","♫"
    )

    val BRACKETS = listOf(
        "(",")","[","]","{","}"
    )

    val PUNCTUATION = listOf(
        ".",",",";",":","'","\"","…",
        "„","“","”","«","»","–","—","¿","¡",
        "‚","‘","’","‹","›"
    )

    val MATH = listOf(
        "±","÷","×","√","∞","≈","≠",
        "²","³","½",
        "≤","≥","¼","¾","¹","⁰","∑","∆","∫"
    )

    val ARROWS = listOf("←","↑","→","↓","↵","↔","↕","⇒","⇐","⇔")

    /** Symbols a new symbols page is filled with (no letters, no Enter arrow). */
    val SYMBOL_POOL: List<String>
        get() = (CURRENCY + SYMBOLS + BRACKETS + PUNCTUATION + MATH + ARROWS).filter { it != "↵" }

    val ALL =
        DIACRITICS +
                CURRENCY +
                SYMBOLS +
                BRACKETS +
                PUNCTUATION +
                MATH +
                ARROWS
}