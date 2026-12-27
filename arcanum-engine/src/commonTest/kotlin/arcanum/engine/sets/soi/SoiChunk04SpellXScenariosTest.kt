package arcanum.engine.sets.soi

import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.soi.Soi.drudge
import arcanum.engine.sets.soi.Soi.fenHeron
import arcanum.engine.sets.soi.Soi.hauler
import arcanum.engine.sets.tla.TlaSet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

/**
 * SOI chunk 04, the X of a spell for whatever cost it is cast (CR 107.3a-b, 601.2b), found with its madness costs. An effect that lets a player cast a spell
 * asks for its X, also one only in an additional cost, between the least and the most the card allows and that can be paid (CR 601.2h). With {X} in its
 * mana cost, another cost without X leaves it at 0, unasked: a flashback cost, airbend's {2}; a cost that includes X in any way lets it be chosen.
 */
class SoiChunk04SpellXScenariosTest {
    private val omen = Cards.invent("Dawnlit Omen", "{4}{W}", "Sorcery", """
        You gain 3 life. If this spell's miracle cost was paid, you gain X life instead.
        Miracle {X}{W} (You may cast this card for its miracle cost when you draw it if it's the first card you drew this turn.)
    """)
    private val seer = Cards.invent("Patient Seer C02", "{0}", "Artifact", "{0}: Draw a card.")
    private val glimpse = Cards.invent("Stray Glimpse C41", "{1}{R}", "Sorcery",
        "Exile the top card of your library. You may cast that card. If you don't, Stray Glimpse C41 deals 2 damage to each opponent.")
    private val tithe = Cards.invent("Pyre Tithe", "{3}{U}", "Sorcery",
        "Reveal the top card of your library. If it's an instant or sorcery card, you may cast it without paying its mana cost. Otherwise, put that card into your hand.")
    private val burst = Cards.invent("Rolling Burst C41", "{X}{R}", "Sorcery", "Rolling Burst C41 deals X damage to any target.")
    private val pyre = Cards.invent("Spirit Pyre", "{3}{R}{R}", "Sorcery", """
        As an additional cost to cast this spell, blight X. X can't be greater than the greatest toughness among creatures you control. (Put X -1/-1 counters on a creature you control.)
        Spirit Pyre deals X damage to each opponent and each creature they control.
    """)
    private val deluge = Cards.invent("Sweep Probe Black Deluge", "{2}{B}", "Sorcery",
        "As an additional cost to cast this spell, pay X life.\nAll creatures get -X/-X until end of turn.")
    private val sacrifice = Cards.invent("Ishmar's Sacrifice", "{1}{R}", "Sorcery", """
        As an additional cost to cast this spell, sacrifice an artifact or creature with mana value X.
        Ishmar's Sacrifice deals X damage divided as you choose among any number of target creatures.
    """)
    private val rerun = Cards.invent("Second Burst C41", "{X}{R}", "Sorcery",
        "Second Burst C41 deals X damage to any target.\nFlashback {2}{R} (You may cast this card from your graveyard for its flashback cost. Then exile it.)")
    private val shoal = Cards.invent("Cinder Shoal", "{X}{R}{R}", "Instant", """
        You may exile a red card with mana value X from your hand rather than pay this spell's mana cost.
        Cinder Shoal deals X damage to any target.
    """)
    private val warden = Cards.invent("Number Warden C41", "{1}{W}{W}", "Creature — Human Cleric",
        "As this creature enters, choose a number.\nNoncreature spells with mana value equal to the chosen number can't be cast.", "2/2")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }

    // ---- A cast by an effect

    // CR 608.2g, 601.2h: a card an effect lets her cast for its mana cost: with two Mountains, {X}{R} with X up to 1
    @Test
    fun anXForTheManaCostIsWithinWhatCanBePaid() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.library(burst, "Island")
        alice.hand(glimpse)
        alice.castsWithoutCosts(glimpse)
        playOut()
        assertEquals(listOf(0, 1), offeredNumbers())
        answer(Answer.Number(1))
        playOut("bob")
        expect { bob.life shouldBe 19 }
    }

    // CR 702.94a, 107.3a: for a miracle cost too, drawn as the first card this turn
    @Test
    fun aMiracleCostHasItsXAnnounced() = scenario {
        alice.battlefield(seer, *lands("Plains", 5))
        alice.library(omen, "Plains")
        alice.activates(seer)
        playOut()
        assertEquals(4, decision<Decision.Announce>().max)
        answer(Answer.Number(4))
        playOut()
        expect {
            alice.life shouldBe 24
            alice.graveyard has omen
        }
    }

    // CR 107.3a, 118.9d, 119.4: an X only in an additional cost is hers to choose, up to all her life, whether she pays the mana cost or not
    @Test
    fun anXInAnAdditionalCostIsChosenHoweverTheSpellIsCast() {
        listOf(glimpse, tithe).forEach { effect ->
            scenario(players = 3) {
                alice.battlefield(*lands("Swamp", 3))
                alice.library(deluge, "Island")
                alice.hand(effect)
                bob.battlefield(hauler)
                carol.battlefield(drudge)
                alice.castsWithoutCosts(effect)
                playOut()
                val asked = decision<Decision.Announce>()
                assertEquals(0 to 20, asked.min to asked.max)
                answer(Answer.Number(3))
                playOut()
                expect {
                    bob.graveyard has hauler
                    carol.graveyard has drudge
                    alice.life shouldBe 17
                }
            }
        }
    }

    // CR 107.3a: an X the card itself doesn't allow isn't offered either, though it costs no mana
    @Test
    fun anXMoreThanTheCardAllowsIsNotOffered() = scenario {
        alice.battlefield(hauler, *lands("Mountain", 5))
        alice.library(pyre, "Island")
        alice.hand(glimpse)
        alice.castsWithoutCosts(glimpse)
        playOut()
        assertEquals(3, decision<Decision.Announce>().max)
        assertEquals(listOf(0, 1, 2, 3), offeredNumbers())
        answer(Answer.Number(3))
        playOut()
        expect {
            alice.graveyard has hauler
            bob.life shouldBe 17
        }
    }

    // CR 107.3a, 118.3, 601.2h: "a creature with mana value X": from the least to the greatest one of hers has; one that none has is refused
    @Test
    fun anXThatSaysWhatToSacrificeIsWithinWhatThereIs() = scenario(players = 3) {
        alice.battlefield(fenHeron, hauler, *lands("Mountain", 2))
        alice.library(sacrifice, "Island")
        alice.hand(glimpse)
        bob.battlefield(drudge)
        alice.castsWithoutCosts(glimpse)
        playOut()
        val asked = decision<Decision.Announce>()
        assertEquals(1 to 3, asked.min to asked.max)
        assertFailsWith<IllegalArgumentException> { answer(Answer.Number(2)) }
        answer(Answer.Number(3))
        targets(drudge)
        playOut()
        expect {
            alice.graveyard has hauler
            alice.battlefield has fenHeron
            bob.graveyard has drudge
        }
    }

    // ---- Another cost than the mana cost

    // CR 107.3b, 118.9a, 702.34a: {2}{R} includes no X, so it is 0 and isn't asked for
    @Test
    fun aFlashbackCostWithoutXLeavesItAtZero() = scenario(players = 3) {
        alice.battlefield(*lands("Mountain", 5))
        alice.graveyard(rerun)
        alice.casts(rerun, target = "bob")
        assertFalse(pending is Decision.Announce, "X isn't asked: $pending")
        playOut()
        expect {
            bob.life shouldBe 20
            alice.exile has rerun
        }
    }

    // CR 107.3b, 701.65a: nor does airbend's {2}, for the spell's owner
    @Test
    fun airbendsCostLeavesXAtZero() = scenario {
        alice.battlefield("Plains", "Island", "Island")
        alice.hand(TlaSet.kiroSwiftSavior)
        bob.battlefield(*lands("Mountain", 5))
        bob.hand(burst)
        turn(active = bob)
        bob.casts(burst, target = "alice", x = 2)
        bob.passes()
        alice.casts(TlaSet.kiroSwiftSavior)
        allPass()
        targets(burst)
        allPass()
        expect { burst.zone shouldBe Zone.Exile }
        bob.casts(burst, target = "alice")
        assertFalse(pending is Decision.Announce, "X isn't asked: $pending")
        playOut()
        expect {
            alice.life shouldBe 20
            bob.graveyard has burst
        }
    }

    // CR 107.3a-b, 118.9: a cost that includes X without any mana ("a red card with mana value X") lets it be chosen
    @Test
    fun anAlternativeCostThatIncludesXLetsItBeChosen() = scenario(players = 3) {
        alice.hand(shoal, deluge, pyre)
        perform(Engine.options(state, alice.id).single { it is Input.Cast && it.card == card(shoal) })
        answer(Answer.Number(5))
        targets("carol")
        playOut()
        expect {
            carol.life shouldBe 15
            alice.exile has pyre
            alice.hand has deluge
        }
    }

    // CR 107.3b, 601.3a: a flashback cost equal to the mana cost includes its {X}, so an X that takes the spell out of a prohibition lets it be begun
    @Test
    fun aFlashbackCostEqualToTheManaCostIncludesItsX() = scenario(players = 3) {
        alice.battlefield(*lands("Mountain", 3))
        alice.graveyard(burst)
        alice.hand("Ashes of Yesterday")
        bob.hand(warden)
        bob.castsWithoutCosts(warden)
        playOut()
        bob.answers(Answer.Number(1))
        playOut()
        alice.castsWithoutCosts("Ashes of Yesterday")
        playOut()
        alice.casts(burst, target = "carol", x = 2)
        playOut()
        expect {
            carol.life shouldBe 18
            alice.exile has burst
        }
    }
}
