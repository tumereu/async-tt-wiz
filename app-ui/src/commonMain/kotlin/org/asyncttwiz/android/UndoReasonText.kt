package org.asyncttwiz.android

/**
 * HIS-107 (problem report JJY3ZY): why undoing to a point needs [opponent]'s approval, in plain words, for the Undo dialog that
 * opens when the server found an undo shown as free isn't: [reason] is the judgement's code ([org.asyncttwiz.protocol.game.Rewind]:
 * "otherPlayersInput", "shown", "random", …) at the event [author] (an account id) made, [eventText] that event's words on the
 * timeline ("Bob chose yes · You may pay {1}."), null when it has none there.
 */
fun undoReasonText(reason: String, author: String, eventText: String?, viewer: String, opponent: String, names: Map<String, String>): String {
    val what = eventText?.trim()?.trimEnd('.')?.takeIf { it.isNotEmpty() }
    fun withWhat(sentence: String) = sentence + (what?.let { ": $it" } ?: "") + "."
    return when (reason) {
        "shown" -> withWhat("You saw a new card after this point")
        "random" -> withWhat("A random result came after this point")
        "confirmed" -> "$opponent has seen what you assumed for them after this point."
        "hiddenSource" -> "$opponent has a choice from a card you can't see after this point."
        // Their real input, their table-only event on what the undo takes back, their pass (the game's setting counting them)
        else -> what?.let { "After this point: $it." } ?: run {
            val who = if (author == viewer) "You" else org.asyncttwiz.automatum.PlayerNames.of(names, author, opponent, "UndoReasonText")
            "$who acted after this point."
        }
    }
}
