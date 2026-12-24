package arcanum.engine.sets.rix

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The RIX "until end of turn" cards of chunk 04 in play: the invented names carry the oracle text of Dire Fleet Poisoner, Kumena, Tyrant
 * of Orazca, Vraska, Scheming Gorgon and Warkite Marauder. The chunk's other cards play as wordings other sets already play and are
 * parser tests only.
 */
class RixChunk04ApplyScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val venomer = Cards.invent("Bilgewater Venomer", "{1}{B}", "Creature — Human Pirate", """
        Flash
        Deathtouch
        When this creature enters, target attacking Pirate you control gets +1/+1 and gains deathtouch until end of turn.
    """, "2/2")
    private val kalumet = Cards.invent("Kalumet, Despot of the Tides", "{1}{G}{U}", "Legendary Creature — Merfolk Shaman", """
        Tap another untapped Merfolk you control: Kalumet can't be blocked this turn.
        Tap three untapped Merfolk you control: Draw a card.
        Tap five untapped Merfolk you control: Put a +1/+1 counter on each Merfolk you control.
    """, "2/4")
    private val vessika = Cards.invent("Vessika, Venomous Schemer", "{4}{B}{B}", "Legendary Planeswalker — Vraska", """
        [+2]: Creatures you control get +1/+0 until end of turn.
        [−3]: Destroy target creature.
        [−10]: Until end of turn, creatures you control gain deathtouch and "Whenever this creature deals damage to an opponent, that player loses the game."
    """, loyalty = "5")
    private val raider = Cards.invent("Gustkite Raider", "{1}{U}", "Creature — Human Pirate", """
        Flying
        Whenever this creature attacks, target creature defending player controls loses all abilities and has base power and toughness 0/1 until end of turn.
    """, "2/1")

    private val cutthroat = Cards.invent("Deckhand Cutthroat", "{1}{B}", "Creature — Human Pirate", "", "2/2")
    private val tidecrest = Cards.invent("Tidecrest Merrow", "{U}", "Creature — Merfolk", "", "1/1")
    private val reefborn = Cards.invent("Reefborn Merrow", "{U}", "Creature — Merfolk", "", "1/1")
    private val shoalscale = Cards.invent("Shoalscale Merrow", "{U}", "Creature — Merfolk", "", "1/1")
    private val kelpdrift = Cards.invent("Kelpdrift Merrow", "{U}", "Creature — Merfolk", "", "1/1")
    private val brinegill = Cards.invent("Brinegill Merrow", "{U}", "Creature — Merfolk", "", "1/1")
    private val bruin = Cards.invent("Ironjaw Bruin", "{1}{G}", "Creature — Bear", "", "2/2")
    private val raptor = Cards.invent("Sunscale Raptor", "{2}{U}", "Creature — Dinosaur", "Flying", "3/3")

    // CR 702.8a: flashed in during combat, the enters trigger may target only an attacking Pirate (CR 506.4): not the Venomer itself
    // nor a Pirate that stayed home
    @Test
    fun venomerPumpsOnlyAnAttackingPirate() = scenario {
        alice.battlefield(cutthroat, "Swamp", "Swamp")
        alice.battlefield(raider)
        alice.hand(venomer)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cutthroat)
        alice.casts(venomer)
        allPass()
        if (pending is Decision.Targets) {
            assertEquals(listOf(target(cutthroat)), decision<Decision.Targets>().options)
            answer(Answer.Targets(listOf(target(cutthroat))))
        }
        resolveAll()
        expect {
            cutthroat.power shouldBe 3
            cutthroat.toughness shouldBe 3
            cutthroat hasKeyword Keyword.Deathtouch.kind
            raider.power shouldBe 2
        }
    }

    // CR 302.6: tapping untapped Merfolk is no {T} cost, so Merfolk that came under your control this turn, Kalumet among them, pay
    // it; CR 122.1: each Merfolk you control gets a counter, the Bear none
    @Test
    fun kalumetTapsFiveSickMerfolkForCounters() = scenario {
        alice.battlefield(kalumet, tidecrest, reefborn, shoalscale, kelpdrift, sick = true)
        alice.battlefield(brinegill, bruin)
        alice.activates(kalumet, ability = 2, choosing = listOf(kalumet, tidecrest, reefborn, shoalscale, kelpdrift))
        resolveAll()
        expect {
            for (merfolk in listOf(kalumet, tidecrest, reefborn, shoalscale, kelpdrift)) {
                merfolk.tapped shouldBe true
                merfolk.counters(p1p1) shouldBe 1
            }
            brinegill.tapped shouldBe false
            brinegill.counters(p1p1) shouldBe 1
            bruin.counters(p1p1) shouldBe 0
        }
    }

    // CR 611.2c: the -10 grants deathtouch and the loss trigger only to the creatures there as it resolves; CR 104.3a, 800.4a: with 3
    // players the damaged opponent loses and the game goes on
    @Test
    fun vessikaUltimateMakesTheDamagedOpponentLose() = scenario(players = 3) {
        alice.battlefield(vessika, counters = listOf(CounterKind.Loyalty to 10))
        alice.battlefield(bruin, "Island")
        alice.hand(tidecrest)
        alice.activates(vessika, ability = 2)
        resolveAll()
        alice.casts(tidecrest)
        resolveAll()
        expect {
            bruin hasKeyword Keyword.Deathtouch.kind
            tidecrest lacksKeyword Keyword.Deathtouch.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bruin, defender = "bob")
        resolveAll()
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            state.player(bob.id).lost shouldBe true
            state.player(carol.id).lost shouldBe false
            state.player(alice.id).lost shouldBe false
        }
    }

    // CR 508.5: with 3 players the target is a creature of the player attacked, never another opponent's; CR 613.1f, 613.4b: it loses
    // flying and is a 0/1 until end of turn
    @Test
    fun raiderShrinksACreatureOfThePlayerAttacked() = scenario(players = 3) {
        alice.battlefield(raider)
        bob.battlefield(raptor)
        carol.battlefield(bruin)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(raider, defender = "bob")
        allPass()
        if (pending is Decision.Targets) {
            assertEquals(listOf(target(raptor)), decision<Decision.Targets>().options)
            answer(Answer.Targets(listOf(target(raptor))))
        }
        resolveAll()
        expect {
            raptor.power shouldBe 0
            raptor.toughness shouldBe 1
            raptor lacksKeyword Keyword.Flying.kind
            bruin.power shouldBe 2
        }
    }
}
