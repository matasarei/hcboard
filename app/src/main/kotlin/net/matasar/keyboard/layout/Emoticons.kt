package net.matasar.keyboard.layout

/**
 * Curated plain-text smiles: short classic Western emoticons first, followed by the most popular
 * Japanese kaomoji. Whole-string `Paint.hasGlyph` filtering is intentionally not applied because
 * it returns false for any multi-glyph string.
 */
object Emoticons {

    /** Single curated list ordered by real-world frequency: short classic smiles first, then top kaomoji. */
    val all: List<String> = listOf(
        // Simple (short form only, no redundant nose pairs).
        ":)", ";)", ":D", ":P", ":(", ":/", ":|", ":'(", "XD",
        "<3", "</3", "\\o/", "^_^", "-_-", ">_<", "T_T", "o_O",
        // Top kaomoji ranked by usage.
        """¯\_(ツ)_/¯""",
        "( ͡° ͜ʖ ͡°)",
        "(╯°□°)╯︵ ┻━┻",
        "┬─┬ノ( º _ ºノ)",
        "ಠ_ಠ",
        "(◕‿◕)",
        "(≧▽≦)",
        "＼(^o^)／",
        "(づ｡◕‿‿◕｡)づ",
        "(ﾉ◕ヮ◕)ﾉ*:･ﾟ✧",
        "(⌐■_■)",
        "(¬_¬)",
        "(╥﹏╥)",
        "(ಥ_ಥ)",
        "(⊙_⊙)",
        "(/ω\\)",
        "ʕ•ᴥ•ʔ",
        "(=^･ω･^=)",
        "(☞ﾟヮﾟ)☞",
        "ᕦ(ò_óˇ)ᕤ",
        "ᕕ( ᐛ )ᕗ",
        "m(_ _)m",
    )
}
