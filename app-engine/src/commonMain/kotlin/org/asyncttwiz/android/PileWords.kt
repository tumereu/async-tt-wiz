package org.asyncttwiz.android

import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent.PilePicked
import arcanum.engine.change.Meaning
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.Pending
import org.asyncttwiz.automatum.PlayerNames
import org.asyncttwiz.protocol.game.GameEvent

/** STK-296, STK-297, HIS-302: the words of piles made and picked at random (CR 700.3). */
object PileWords {
    /** "Your" for [viewer], else the player's name ("Bob's"). */
    fun whose(player: PlayerId, viewer: String, names: Map<String, String>): String =
        if (player.value == viewer) "Your" else "${PlayerNames.of(names, player.value, "The other player", "PileWords")}'s"

    /** A finished separation's heading: "Your piles", "Bob's piles". */
    fun heading(player: PlayerId, viewer: String, names: Map<String, String>): String = "${whose(player, viewer, names)} piles"

    /** Which of a player's piles was picked: "Bob's Pile 2 was picked at random", "Your Pile 3 (no cards) was picked at random", and for a player who
     * had nothing to separate "Bob had no permanents". */
    fun picked(pick: PilePicked, viewer: String, names: Map<String, String>): String =
        if (pick.separated.piles.all { it.isEmpty() })
            "${if (pick.separated.player.value == viewer) "You" else whose(pick.separated.player, viewer, names).removeSuffix("'s")} had no permanents"
        else "${whose(pick.separated.player, viewer, names)} Pile ${pick.picked + 1}${if (pick.pile.isEmpty()) " (no cards)" else ""} was picked at random"

    /** HIS-302: [picked] with the picked pile's permanents after it, and that they were sacrificed when [event] did: "Bob's Pile 2 was picked at
     * random: Goblin ×2, Ember Cub sacrificed". */
    fun pickedText(pick: PilePicked, event: GameEvent, viewer: String, names: Map<String, String>): String {
        val sacrificed = event.engine?.changes.orEmpty().filterIsInstance<Change.ZoneChange>().flatMap { it.moves }
            .filter { Meaning.Sacrificed in it.meanings }.map { it.before.id }.toSet()
        val gone = pick.pile.filter { it in sacrificed }
        val said = gone.ifEmpty { pick.pile }
        return picked(pick, viewer, names) + if (said.isEmpty()) "" else ": ${counted(said.map { pick.nameOf(it) ?: FACE_DOWN })}${if (gone.isEmpty()) "" else " sacrificed"}"
    }

    /** What a permanent without a name is called. */
    const val FACE_DOWN = "a face-down permanent"

    /** [names] in their order, those alike once with their number: "Goblin ×2, Ember Cub". */
    fun counted(names: List<String>): String = names.groupingBy { it }.eachCount().entries.joinToString { (name, n) -> if (n == 1) name else "$name ×$n" }

    /** Piles by their numbers: "Pile 1 (Goblin ×2), Pile 2 (no cards)". */
    fun listed(piles: List<List<ObjectId>>, nameOf: (ObjectId) -> String): String =
        piles.withIndex().joinToString { (i, pile) -> "Pile ${i + 1} (${if (pile.isEmpty()) "no cards" else counted(pile.map(nameOf))})" }

    /**
     * The piles the player asked [before] has made with [answer] to it and with their next answers in [event] (the app asks for all the piles at
     * once): all of them once every permanent has its pile, the last being what is left, else those made so far.
     */
    fun made(event: GameEvent, before: Pending, answer: Answer.Objects): List<List<ObjectId>> {
        val separating = before.separating ?: return emptyList()
        val piles = (separating.now + listOf(answer.chosen)).toMutableList()
        var left = (before.decision as? Decision.ChooseObjects)?.options.orEmpty() - answer.chosen.toSet()
        for (step in event.engine?.steps.orEmpty()) {
            val input = step.input as? Input.Answer ?: continue
            val chosen = (input.answer as? Answer.Objects)?.chosen ?: continue
            val asked = step.changes.firstNotNullOfOrNull { c -> (c as? Change.PendingSet)?.before?.takeIf { it.decision.id == input.decision } } ?: continue
            if (asked.decision.player != before.decision.player || asked.separating?.now?.size != piles.size) continue
            piles += chosen
            left = left - chosen.toSet()
        }
        // One with nothing left for it isn't asked, and the last never is
        if (left.isEmpty() || piles.size == separating.of - 1) while (piles.size < separating.of) { piles += left; left = emptyList() }
        return piles
    }
}
