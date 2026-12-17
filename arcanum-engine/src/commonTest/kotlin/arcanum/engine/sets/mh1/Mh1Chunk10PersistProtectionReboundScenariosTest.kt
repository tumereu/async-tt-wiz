package arcanum.engine.sets.mh1

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** MH1 chunk 10, played: a discard as an additional cost with persist, a leveler's protection from instants and from everything, and
 * rebound over three players (it comes back at the caster's next upkeep only). */
class Mh1Chunk10PersistProtectionReboundScenariosTest {
    private val m1m1 = CounterKind.PowerToughness(-1, -1)
    private val level = CounterKind.Level
    private val mantichore = Cards.invent("Lesser Mantichore", "{2}", "Artifact Creature — Masticore", """
        As an additional cost to cast this spell, discard a card.
        {4}: This creature deals 1 damage to target creature.
        Persist (When this creature dies, if it had no -1/-1 counters on it, return it to the battlefield under its owner's control with a -1/-1 counter on it.)
    """.trimIndent(), "2/2")
    private val hexwarden = Cards.invent("Hexwarden", "{G}", "Creature — Snake", """
        Level up {1} ({1}: Put a level counter on this. Level up only as a sorcery.)
        LEVEL 3-7
        4/4
        Protection from instants
        LEVEL 8+
        6/6
        Protection from everything
    """.trimIndent(), "2/1")
    private val tether = Cards.invent("Ephemeral Tether", "{W}", "Instant", """
        Exile target creature you control, then return it to the battlefield under its owner's control.
        Rebound (If you cast this spell from your hand, exile it as it resolves. At the beginning of your next upkeep, you may cast this card from exile without paying its mana cost.)
    """.trimIndent())
    private val bolt = Cards.invent("Mh1c10 Dusk Bolt", "{B}", "Instant", "Destroy target creature.")
    private val hex = Cards.invent("Mh1c10 Curse", "{B}", "Sorcery", "Destroy target creature.")
    private val bear = Cards.invent("Mh1c10 Bear", "{1}{G}", "Creature — Bear", "", "2/2")

    // CR 601.2b, 118.8: the discard is paid in casting; CR 702.79a: persist returns it once, with a -1/-1 counter
    @Test
    fun mantichoreDiscardsToCastThenPersistsOnce() = scenario {
        alice.battlefield("Mountain", "Mountain", "Swamp", "Swamp")
        alice.hand(mantichore, "Island", bolt, bolt)
        alice.casts(mantichore, paying = listOf("Mountain", "Mountain"), choosing = listOf("Island"))
        resolveAll()
        expect {
            alice.graveyard has "Island"
            mantichore.zone shouldBe Zone.Battlefield
        }
        alice.casts(bolt, target = mantichore)
        resolveAll()
        expect {
            mantichore.zone shouldBe Zone.Battlefield
            mantichore.counters(m1m1) shouldBe 1
            mantichore.power shouldBe 1
        }
        alice.casts(bolt, target = mantichore)
        resolveAll()
        expect { mantichore.zone shouldBe Zone.Graveyard }
    }

    // CR 601.2b: with no card to discard, it can't be cast
    @Test
    fun mantichoreCantBeCastWithoutACardToDiscard() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(mantichore)
        assertFails { alice.casts(mantichore) }
    }

    // CR 602.2: the {4} ability deals 1 damage to a target creature
    @Test
    fun mantichorePings() = scenario {
        alice.battlefield(mantichore, "Mountain", "Mountain", "Mountain", "Mountain")
        bob.battlefield(bear)
        alice.activates(mantichore, target = bear)
        resolveAll()
        expect { bear.view.obj?.damage shouldBe 1 }
    }

    // CR 711.2a, 702.16a: from level 3 it has protection from instants, so an instant can't target it
    @Test
    fun levelThreeCantBeTargetedByAnInstant() = scenario {
        alice.battlefield(hexwarden, counters = listOf(level to 3))
        bob.battlefield("Swamp")
        bob.hand(bolt)
        expect { hexwarden.power shouldBe 4 }
        alice.passes()
        assertFails { bob.casts(bolt, target = hexwarden) }
    }

    // CR 702.16b: but a sorcery can, protection from instants only
    @Test
    fun levelThreeIsStillTargetedBySorcery() = scenario {
        alice.battlefield(hexwarden, "Swamp", counters = listOf(level to 3))
        alice.hand(hex)
        alice.casts(hex, target = hexwarden)
        resolveAll()
        expect { hexwarden.zone shouldBe Zone.Graveyard }
    }

    // CR 711.2a: below level 3 it is the printed 2/1 with no protection
    @Test
    fun levelTwoIsTargetedByAnInstant() = scenario {
        alice.battlefield(hexwarden, counters = listOf(level to 2))
        bob.battlefield("Swamp")
        bob.hand(bolt)
        alice.passes()
        bob.casts(bolt, target = hexwarden)
        resolveAll()
        expect { hexwarden.zone shouldBe Zone.Graveyard }
    }

    // CR 702.16j: from level 8 it has protection from everything: no spell targets it, and damage to it is prevented
    @Test
    fun levelEightHasProtectionFromEverything() = scenario {
        alice.battlefield(hexwarden, "Swamp", counters = listOf(level to 8))
        alice.hand(hex)
        expect { hexwarden.power shouldBe 6 }
        assertFails { alice.casts(hex, target = hexwarden) }
    }

    // CR 702.88a: rebound exiles it as it resolves; only at its caster's next upkeep (turn 4 of three players) may it be cast again
    @Test
    fun reboundCastsAgainAtTheCastersNextUpkeepOnly() = scenario(players = 3) {
        alice.battlefield("Plains", bear)
        alice.hand(tether)
        alice.library("Island", "Island", "Island")
        bob.library("Island", "Island", "Island")
        carol.library("Island", "Island", "Island")
        alice.casts(tether, target = bear)
        resolveAll()
        expect {
            alice.exile has tether
            bear.zone shouldBe Zone.Battlefield
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            assertTrue(pending == null, "Bob's upkeep doesn't offer Alice's rebound")
            alice.exile has tether
        }
        advanceTo(TurnStep.Upkeep, turn = 4)
        allPass()
        alice.answers(Answer.YesNo(true))
        if (pending is Decision.Targets) alice.answers(Answer.Targets(listOf(target(bear))))
        allPass()
        expect {
            alice.graveyard has tether
            bear.zone shouldBe Zone.Battlefield
        }
    }
}
