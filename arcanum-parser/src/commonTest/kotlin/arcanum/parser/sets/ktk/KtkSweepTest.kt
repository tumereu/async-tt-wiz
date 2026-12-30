package arcanum.parser.sets.ktk

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.DefinitionChecks
import arcanum.api.FaceDefinition
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** KTK sweep: siblings of the set's parser fixes. A wording that isn't read yet is no misread: only what reads is checked, except where reading is the point. */
class KtkSweepTest {
    private fun definition(type: String, text: String): FaceDefinition = OracleParser.parse(
        OracleCard("Sweeping Oddity", "{2}{B}", type, text, if ("Creature" in type) "2" else null, if ("Creature" in type) "2" else null, null, null, null))

    private fun FaceDefinition.read(): Boolean = abilities.none { it is Ability.Unparsed }
    private fun FaceDefinition.model(): String = abilities.joinToString("\n") { Json.encodeToString(Ability.serializer(), it) }

    /** Every wrong one of [cards] (type to text) at once: what reads and doesn't satisfy [right]. */
    private fun check(cards: List<Pair<String, String>>, mustRead: Boolean = false, right: (FaceDefinition) -> Boolean) {
        val wrong = cards.mapNotNull { (type, text) ->
            val d = definition(type, text)
            if (!d.read()) "UNREAD $text".takeIf { mustRead } else if (right(d)) null else "WRONG $text\n   ${d.model()}"
        }
        assertTrue(wrong.isEmpty(), wrong.joinToString("\n"))
    }

    // CR 614.15, 603.7: the instructions' own replacement reads the event it replaces, wherever the instructions stand
    @Test
    fun ownReplacementsInModesAndReflexiveTriggersAreSound() {
        val exile = "Counter target spell. If that spell is countered this way, exile it instead of putting it into its owner's graveyard."
        val cards = listOf(
            "Creature — Wizard" to "When this creature enters, choose one —\n• $exile\n• Draw a card.",
            "Creature — Wizard" to "When this creature enters, you may discard a card. When you do, ${exile.replaceFirstChar { it.lowercase() }}",
            "Creature — Wizard" to "Whenever an opponent casts a spell, counter that spell. If that spell is countered this way, exile it instead of putting it into its owner's graveyard.",
        )
        cards.forEach { (type, text) -> assertEquals(emptyList(), DefinitionChecks.problems(CardDefinition(arcanum.api.Layout.Normal, listOf(definition(type, text)))), text) }
    }

    // CR 108.3: a noun's owner, wherever the noun stands
    @Test
    fun nounsAnOpponentOwnsRead() = check(listOf(
        "Instant" to "Destroy target creature an opponent owns.",
        "Creature — Rogue" to "Whenever a creature an opponent owns dies, draw a card.",
        "Enchantment" to "Creatures your opponents own get -1/-1.",
        "Sorcery" to "Return all creatures your opponents own to their owners' hands.",
    ), mustRead = true) { "\"owned-by\",\"players\":{\"type\":\"opponent\"}" in it.model() }

    // CR 107.3, 118.3: a cost of "one or more" can't be paid with none
    @Test
    fun oneOrMoreIsAtLeastOneInEveryCost() = check(listOf(
        "Sorcery" to "As an additional cost to cast this spell, sacrifice one or more creatures.\nDraw a card for each creature sacrificed this way.",
        "Sorcery" to "As an additional cost to cast this spell, exile one or more cards from your graveyard.\nDraw a card.",
        "Sorcery" to "As an additional cost to cast this spell, discard one or more cards.\nDraw a card.",
        "Sorcery" to "As an additional cost to cast this spell, remove one or more +1/+1 counters from among creatures you control.\nDraw a card.",
        "Artifact" to "Tap one or more untapped creatures you control: Draw a card.",
        "Artifact" to "{T}, Discard one or more cards: Draw a card.",
        "Artifact" to "{T}, Exile one or more cards from your graveyard: Draw a card.",
        "Artifact" to "{T}, Return one or more lands you control to their owner's hand: Draw a card.",
        "Artifact" to "{T}, Pay one or more {E}: Draw a card.",
    )) { d -> listOf("\"atLeast\":1", "\"minimumX\":1", "\"x-at-least\"").any { it in d.model() } }

    // CR 608.2c, 400.7: "it" after a card is put onto the battlefield is that permanent, never the source of the ability
    @Test
    fun itAfterACardPutOntoTheBattlefieldIsThatPermanent() {
        val gains = "It gains haste until end of turn."
        val puts = listOf(
            "return a creature card at random from your graveyard to the battlefield.",
            "put a creature card from your hand onto the battlefield.",
            "you may put a creature card from your hand onto the battlefield.",
            "search your library for a creature card, put it onto the battlefield, then shuffle.",
            "return target creature card from your graveyard to the battlefield.",
            "reveal the top card of your library. If it's a creature card, put it onto the battlefield.",
        )
        val cards = puts.flatMap { put -> listOf(
            "Sorcery" to "${put.replaceFirstChar { it.uppercase() }} $gains",
            "Creature — Goblin" to "When this creature enters, $put $gains",
            "Creature — Goblin" to "{2}{B}, {T}: ${put.replaceFirstChar { it.uppercase() }} $gains",
        ) }
        check(cards) { d ->
            val last = d.model().substringAfterLast("\"affects\":")
            "\"type\":\"bound\"" in last && "\"self\"" !in last.substringBefore("\"duration\"") && "\"event\"" !in last.substringBefore("\"duration\"")
        }
    }

    // CR 406.3: who looked at a card as it was exiled face down may go on looking at it
    @Test
    fun aCardLookedAtAndExiledFaceDownMayBeLookedAtLater() = check(listOf(
        "Sorcery" to "Search your library for a card, exile it face down, then shuffle.",
        "Sorcery" to "Look at the top five cards of your library. Exile one of them face down and put the rest on the bottom of your library in a random order.",
        "Sorcery" to "Look at the top three cards of target opponent's library, exile one of them face down, then put the rest on the bottom of that library in a random order.",
        "Creature — Rogue" to "When this creature enters, look at the top three cards of your library, exile one of them face down, then put the rest on the bottom of your library in a random order.",
        "Creature — Rogue" to "Whenever this creature deals combat damage to a player, look at the top card of that player's library, then exile it face down.",
        "Artifact" to "{2}, {T}: Look at the top three cards of your library. Exile one of them face down and put the rest on the bottom of your library in any order.",
        "Enchantment — Saga" to "(As this Saga enters and after your draw step, add a lore counter. Sacrifice after I.)\nI — Search your library for a card, exile it face down, then shuffle.",
    )) { "may-look-at" in it.model() }
}
