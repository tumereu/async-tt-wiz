package arcanum.engine.sets.stx

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals

/** STX fixes in play: a target filter whose alternatives look in different zones, under a condition for both. */
class StxFixesScenariosTest {
    private val purge = Cards.invent("StxFix Archive Purge", "{1}{W}", "Instant",
        "Exile target nonland permanent or card in a graveyard with mana value 2 or less.")
    private val bear = Cards.invent("StxFix Pupil Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("StxFix Pupil Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val elk = Cards.invent("StxFix Pupil Elk", "{1}{G}", "Creature — Elk", "", "2/2")

    // CR 115.1, 109.2: "nonland permanent ... with mana value 2 or less": an opponent's 2-mana creature on the battlefield is a legal target
    @Test
    fun exilesAPermanentWithManaValueTwo() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains")
        alice.hand(purge)
        bob.battlefield(bear)
        alice.casts(purge, target = bear)
        resolveAll()
        expect { bear.zone shouldBe Zone.Exile }
    }

    // CR 115.1, 404.1: "card in a graveyard with mana value 2 or less": a card in another player's graveyard is a legal target
    @Test
    fun exilesACardInAGraveyard() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains")
        alice.hand(purge)
        carol.graveyard(elk)
        alice.casts(purge, target = elk)
        resolveAll()
        expect { elk.zone shouldBe Zone.Exile }
    }

    // CR 115.1, 202.3: the mana value applies to both alternatives: a 3-mana permanent isn't offered, nor a 3-mana card in a graveyard,
    // nor a land (not a nonland permanent)
    @Test
    fun offersOnlyTheTargetsWithManaValueTwoOrLess() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains")
        alice.hand(purge)
        bob.battlefield(bear, ogre)
        carol.graveyard(elk, ogre)
        alice.casts(purge)
        val offered = decision<Decision.Targets>().options.map { (it as TargetRef.Object).id }.toSet()
        assertEquals(setOf(card(bear), card(elk)), offered)
    }
}
