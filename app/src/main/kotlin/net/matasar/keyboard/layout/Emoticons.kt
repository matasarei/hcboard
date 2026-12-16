package net.matasar.keyboard.layout

/** One group of plain-text emoticons shown as a tab in the text smiles balloon. */
data class EmoticonCategory(
    val id: String,
    val tabText: String,
    val items: List<String>,
)

/**
 * Curated plain-text smiles: classic Western emoticons and popular Japanese kaomoji. Whole-string
 * `Paint.hasGlyph` filtering is intentionally not applied because it returns false for any
 * multi-glyph string.
 */
object Emoticons {

    const val DEFAULT_CATEGORY = "classic"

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

    val categories: List<EmoticonCategory> = listOf(
        EmoticonCategory(
            id = "classic",
            tabText = ":-)",
            items = listOf(
                ":-)", ":)", ";-)", ";)", ":-D", ":D", ":-P", ":P", ":-p", ";-P",
                ":-O", ":O", ":-(", ":(", ":'(", ":-/", ":/", ":-\\", ":-|", ":|",
                ":-*", ":*", "B-)", "8-)", "XD", "xD", "O:)", ">:)", ">:(", ":-S",
                ":-$", ":-X", ":-#", ":-3", ":3", "<3", "</3", "\\o/", "o/", "\\o",
                "^5", "=_=", "-_-", "o_O", "O_o", "T_T", "^_^", ">_<", "x_x", "@_@",
                "\$_$", "*_*", "._.", "u_u", "v_v", ":-]", ":-}",
            ),
        ),
        EmoticonCategory(
            id = "kaomoji",
            tabText = "(◕‿◕)",
            items = listOf(
                """¯\_(ツ)_/¯""",
                "(╯°□°)╯︵ ┻━┻",
                "┬─┬ノ( º _ ºノ)",
                "(◕‿◕)",
                "(｡◕‿◕｡)",
                "(づ｡◕‿‿◕｡)づ",
                "(っ˘̩╭╮˘̩)っ",
                "(ﾉ◕ヮ◕)ﾉ*:･ﾟ✧",
                "ヽ(•‿•)ノ",
                "＼(^o^)／",
                "(≧▽≦)",
                "(●'◡'●)",
                "(◠‿◠)",
                "(✿◠‿◠)",
                "(´｡• ᵕ •｡`)",
                "(⁄ ⁄•⁄ω⁄•⁄ ⁄)",
                "(¬_¬)",
                "(눈_눈)",
                "(ಠ_ಠ)",
                "(ಥ_ಥ)",
                "(╥﹏╥)",
                "(;´д｀)",
                "(⊙_⊙)",
                "(ﾟДﾟ)",
                "(°ロ°)!",
                "(•_•)",
                "( •_•)>⌐■-■",
                "(⌐■_■)",
                "ʕ•ᴥ•ʔ",
                "(=^･ω･^=)",
                "(=^-ω-^=)",
                "ʕっ•ᴥ•ʔっ",
                "(☞ﾟヮﾟ)☞",
                "☜(ﾟヮﾟ☜)",
                "(ง'̀-'́)ง",
                "ᕦ(ò_óˇ)ᕤ",
                "♪┏(・o･)┛♪",
                "ヾ(⌐■_■)ノ♪",
                "( ´ ▽ ` )ﾉ",
                "( ^_^)／",
                "m(_ _)m",
                "(人 •͈ᴗ•͈)",
                "(* ^ ω ^)",
                "(´･_･`)",
                "(´-ω-`)",
                "(-_-;)",
                "(；一_一)",
                "(｡•́︿•̀｡)",
                "(╯︵╰,)",
                "(*≧ω≦)",
                "(♡˙︶˙♡)",
                "(づ￣ ³￣)づ",
                "( ˘ ³˘)♥",
                "(っ˘з(˘⌣˘ )",
                "☆*:.｡.o(≧▽≦)o.｡.:*☆",
            ),
        ),
    )
}
