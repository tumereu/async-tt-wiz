package arcanum.engine.sets.afr

import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.sets.blb.resolveAll

/** Invented dungeons for AFR's venture scenarios (CR 309), brought in from outside the game (CR 309.2a), and a sorcery that ventures. */
internal object AfrDungeons {
    /** One room: completed by one venture (CR 701.49c, 309.6). */
    val crypt = Cards.invent("Crypt of Unmaking", null, "Dungeon", "Sealed Vault — You gain 1 life.")
    val warren = Cards.invent("Warren of Gloom", null, "Dungeon", "Sealed Vault — You gain 1 life.")
    /** Two rooms: 1 life, then 2 life. */
    val stair = Cards.invent("Echoing Stair", null, "Dungeon", """
        Upper Hall — You gain 1 life. (→ Lower Hall)
        Lower Hall — You gain 2 life.
    """.trimIndent())
    val map = Cards.invent("Tattered Dungeon Map", "{W}", "Sorcery", "Venture into the dungeon.")
}

/** Resolves everything, choosing [dungeon] when a venture asks which dungeon to enter; stops at any other decision. */
internal fun Scenario.settleVenture(dungeon: String? = null) {
    var guard = 30
    while (guard-- > 0) {
        resolveAll()
        val d = pending ?: if (state.stack.isEmpty()) return else continue
        if (d is Decision.ChooseObjects && dungeon != null)
            answer(Answer.Objects(listOf(d.options.first { state.obj(it)?.definition?.faces?.first()?.name == dungeon })))
        else return
    }
}

/** Alice casts [AfrDungeons.map] (a Plains of hers pays) and completes the one-room [dungeon] it ventures into. */
internal fun Scenario.completeWithMap(dungeon: String) {
    alice.casts(AfrDungeons.map)
    settleVenture(dungeon)
}
