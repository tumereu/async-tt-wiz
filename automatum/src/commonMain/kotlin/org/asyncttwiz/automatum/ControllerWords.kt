package org.asyncttwiz.automatum

/**
 * STK-220 (owner 2026-12-01): another player's spell's or ability's own "you", "your", "yours" and "yourself" (its controller)
 * keep the card's words, with its controller's name in brackets after the first of them, so the text still reads as printed
 * and says whom it means: "you (Bob) gain 2 life", "return a card from your (Bob) graveyard to your hand", "deals 1 damage to
 * you (Bob)". "Opponent" phrases ("each opponent", "target opponent") are left as printed: they resolve to no one player.
 */
object ControllerWords {
    /** A piece of the text: [Name] is the controller's name put in, [Plain] the rest. */
    sealed interface Part {
        val text: String
        data class Plain(override val text: String) : Part
        data class Name(override val text: String) : Part
    }

    /** Whether [text] has a word [parts] names the controller after. */
    fun names(text: String): Boolean = WORD.containsMatchIn(text)

    /** [text] with [name] in brackets after the first of its controller's words. */
    fun parts(text: String, name: String): List<Part> {
        val out = mutableListOf<Part>()
        var at = 0
        for (match in listOfNotNull(WORD.find(text))) {
            out += Part.Plain(text.substring(at, match.range.last + 1) + " (")
            out += Part.Name(name)
            out += Part.Plain(")")
            at = match.range.last + 1
        }
        if (at < text.length) out += Part.Plain(text.substring(at))
        // Neighbouring plain pieces as one
        return out.fold(mutableListOf()) { merged, part ->
            val last = merged.lastOrNull()
            if (part is Part.Plain && last is Part.Plain) merged[merged.size - 1] = Part.Plain(last.text + part.text) else merged += part
            merged
        }
    }

    /** [parts] as one plain string. */
    fun text(text: String, name: String): String = parts(text, name).joinToString("") { it.text }

    private val WORD = Regex("""\b[Yy]ou(?:r(?:s|self)?|['’](?:re|ve|ll|d))?\b""")
}
