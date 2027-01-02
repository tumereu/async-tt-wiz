package arcanum.engine.sets.avr

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ogw.castable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Avacyn Restored chunk 02 in play: the spells with miracle (CR 702.94). The invented names carry the oracle text of Revenge of the Hunted, Terminus,
 * Banishing Stroke, Blessings of Nature, Bonfire of the Damned, Devastation Tide, Entreat the Angels, Reforge the Soul, Temporal Mastery,
 * Thunderous Wrath and Vanishment.
 */
class AvrChunk02MiracleScenariosTest {
    private val ox = Cards.invent("Copperhide Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val hound = Cards.invent("Lanternlight Hound", "{1}{G}", "Creature — Dog", "", "2/2")
    private val sneak = Cards.invent("Gallowside Sneak", "{B}", "Creature — Human Rogue", "", "1/1")
    private val sentinel = Cards.invent("Tinplate Sentinel", "{2}", "Artifact Creature — Construct", "", "1/1")
    private val mourner = Cards.invent("Vigil Lane Mourner", "{1}{B}", "Creature — Human", "When this creature dies, you gain 7 life.", "1/2")
    private val statue = Cards.invent("Chapel Watch Statue", "{3}", "Artifact Creature — Golem", "Hexproof, indestructible", "2/4")
    private val seer = Cards.invent("Patient Seer C02", "{0}", "Artifact", "{0}: Draw a card.")
    private val toll = Cards.invent("Chapel Toll Gate", "{2}", "Artifact", "Noncreature spells cost {1} more to cast.")
    private val muster = Cards.invent("Muster of Both Parishes", "{W}", "Sorcery", "Each player creates two 1/1 white Human creature tokens.")
    private val scatter = Cards.invent("Scattered Hymnals", "{B}", "Instant", "Each player discards their hand.")
    private val leveling = Cards.invent("Parish Leveling", "{W}", "Sorcery", "Destroy all creatures.")
    private val updraft = Cards.invent("Parish Updraft", "{U}", "Sorcery", "Put all creatures on top of their owners' libraries.")

    /** "Put all creatures into their owners' libraries just beneath the top X cards of those libraries." */
    private val sinking = Cards.define("Parish Sinking", CardDefinition(Layout.Normal, listOf(FaceDefinition("Parish Sinking", ManaCost.parse("{X}{U}"),
        types = listOf(CardType.Sorcery), abilities = listOf(Ability.Spell(Instructions(steps = listOf(Step.Do(Effect.Move(
            Objects.Each(ObjectFilter.Type(CardType.Creature)), Destination(Zone.Library, beneathTop = Value.Announced("X"))))))))))))

    private val hunt = Cards.invent("Hunt Without End", "{4}{G}{G}", "Sorcery", """
        Until end of turn, target creature gets +6/+6 and gains trample, and all creatures able to block it this turn do so.
        Miracle {G}
    """)
    private val vesper = Cards.invent("Last Vesper", "{4}{W}{W}", "Sorcery", "Put all creatures on the bottom of their owners' libraries.\nMiracle {W}")
    private val stroke = Cards.invent("Exiling Stroke", "{5}{W}", "Instant",
        "Put target artifact, creature, or enchantment on the bottom of its owner's library.\nMiracle {W}")
    private val thaw = Cards.invent("Gift of the Thaw", "{4}{G}", "Sorcery", "Distribute four +1/+1 counters among any number of target creatures.\nMiracle {G}")
    private val pyre = Cards.invent("Pyre of the Accursed", "{X}{X}{R}", "Sorcery", """
        Pyre of the Accursed deals X damage to target player or planeswalker and each creature that player or that planeswalker's controller controls.
        Miracle {X}{R}
    """)
    private val tide = Cards.invent("Drowning Spring Tide", "{3}{U}{U}", "Sorcery", "Return all nonland permanents to their owners' hands.\nMiracle {1}{U}")
    private val seraphs = Cards.invent("Summons of the Seraphs", "{X}{X}{W}{W}{W}", "Sorcery", "Create X 4/4 white Angel creature tokens with flying.\nMiracle {X}{W}{W}")
    private val recast = Cards.invent("Spirit Recast", "{3}{R}{R}", "Sorcery", "Each player discards their hand, then draws seven cards.\nMiracle {1}{R}")
    private val hour = Cards.invent("Hour Regained", "{5}{U}{U}", "Sorcery", "Take an extra turn after this one. Exile Hour Regained.\nMiracle {1}{U}")
    private val verdict = Cards.invent("Skyfire Verdict", "{4}{R}{R}", "Instant", "Skyfire Verdict deals 5 damage to any target.\nMiracle {R}")
    private val erasure = Cards.invent("Fleeting Erasure", "{4}{U}", "Instant", "Put target nonland permanent on top of its owner's library.\nMiracle {U}")

    private fun ScenarioPlayer.lands(name: String, count: Int) = battlefield(*Array(count) { name })

    /** Alice draws [card] in the draw step of her turn 4, reveals it and lets its miracle trigger resolve up to casting it. */
    private fun Scenario.aliceDrawsAndCasts(card: String) {
        alice.library(card, "Plains", "Plains")
        turn(number = 4, active = alice, step = TurnStep.Upkeep)
        advanceTo(TurnStep.Draw)
        may(true)
        resolveAll()
        may(true)
    }

    // ---- Last Vesper (Terminus)

    // CR 101.4, 401.4, 400.3: Alice, whose turn it is, arranges hers first though Bob's came first; a creature Alice controls goes to the library of Bob,
    // who owns it. CR 702.11b, 702.12b: hexproof and indestructible don't matter; CR 700.4: nothing died
    @Test
    fun everyOwnerArrangesTheirCreaturesAtTheBottom() = scenario(players = 3) {
        bob.battlefield(ox, mourner, sneak)
        carol.battlefield(hound)
        alice.battlefield(statue, sentinel, seer)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(ox), duration = Duration.Indefinitely)
        listOf(alice, bob, carol).forEach { it.library("Plains", "Island") }
        alice.hand(vesper)
        alice.castsWithoutCosts(vesper)
        while (pending == null) allPass()
        assertEquals(alice.id, decision<Decision.ChooseObjects>().player)
        alice.chooses(sentinel, statue)
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        bob.chooses(sneak, ox, mourner)
        assertNull(pending, "Carol has only one card there")
        expect {
            alice.library.names shouldBe listOf("Plains", "Island", sentinel, statue)
            bob.library.names shouldBe listOf("Plains", "Island", sneak, ox, mourner)
            carol.library.names shouldBe listOf("Plains", "Island", hound)
            alice.battlefield has seer
            bob.life shouldBe 20
            stack.isEmpty()
        }
    }

    // CR 401.4, 111.7, 704.5d: only cards are arranged; tokens go to the libraries too, and cease to exist. Bob has one card among his, Carol none
    @Test
    fun tokensAreNotAmongTheCardsToArrange() {
        for (onTop in listOf(false, true)) scenario(players = 3) {
            alice.battlefield(ox, hound)
            bob.battlefield(sneak)
            listOf(alice, bob, carol).forEach { it.library("Plains", "Island") }
            val sweep = if (onTop) updraft else vesper
            alice.hand(muster, sweep)
            alice.castsWithoutCosts(muster)
            playOut()
            assertEquals(6, tokens("Human Token").size)
            alice.castsWithoutCosts(sweep)
            while (pending == null && state.stack.isNotEmpty()) allPass()
            assertEquals(setOf(card(ox), card(hound)), decision<Decision.ChooseObjects>().options.toSet())
            alice.chooses(hound, ox)
            assertNull(pending)
            fun with(vararg cards: String) = if (onTop) cards.toList() + listOf("Plains", "Island") else listOf("Plains", "Island") + cards
            expect {
                alice.library.names shouldBe with(hound, ox)
                bob.library.names shouldBe with(sneak)
                carol.library.names shouldBe with()
                tokens("Human Token").size shouldBe 0
            }
        }
    }

    // CR 401.7, 111.7: nor among those put beneath the top cards of a library, whose places the tokens don't shift
    @Test
    fun tokensAreNotArrangedDeepInALibrary() {
        for ((x, expected) in listOf(1 to listOf("Plains", hound, ox, "Island"), 5 to listOf("Plains", "Island", hound, ox))) scenario {
            alice.battlefield(ox, hound)
            alice.library("Plains", "Island")
            alice.hand(muster, sinking)
            alice.castsWithoutCosts(muster)
            playOut()
            alice.castsWithoutCosts(sinking, x = x)
            while (pending == null && state.stack.isNotEmpty()) allPass()
            assertEquals(setOf(card(ox), card(hound)), decision<Decision.ChooseObjects>().options.toSet())
            alice.chooses(hound, ox)
            assertNull(pending)
            expect { alice.library.names shouldBe expected; tokens("Human Token").size shouldBe 0 }
        }
    }

    // CR 401.4, 614.6, 111.7: nor are they where a replacement effect puts what dies into libraries
    @Test
    fun tokensAreNotArrangedWhereAReplacementPutsThem() = scenario(players = 3) {
        alice.battlefield(ox, hound)
        bob.battlefield(sneak)
        listOf(alice, bob, carol).forEach { it.library("Plains") }
        // "If a creature would die, put it on the bottom of its owner's library instead."
        effect(alice, Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Type(CardType.Creature), from = Zone.Battlefield, to = Zone.Graveyard),
            modify = listOf(Modification.ChangeDestination(Destination(Zone.Library, libraryPosition = -1)))))
        alice.hand(muster, leveling)
        alice.castsWithoutCosts(muster)
        playOut()
        alice.castsWithoutCosts(leveling)
        while (pending == null && state.stack.isNotEmpty()) allPass()
        assertEquals(setOf(card(ox), card(hound)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(hound, ox)
        assertNull(pending)
        expect {
            alice.library.names shouldBe listOf("Plains", hound, ox)
            bob.library.names shouldBe listOf("Plains", sneak)
            carol.library.names shouldBe listOf("Plains")
        }
    }

    // CR 702.94a, 307.1: a sorcery cast in the draw step for {W}
    @Test
    fun vesperIsCastInTheDrawStep() = scenario {
        alice.battlefield("Plains")
        bob.battlefield(statue)
        bob.library("Island")
        aliceDrawsAndCasts(vesper)
        playOut()
        assertEquals(TurnStep.Draw, state.turn.step)
        expect {
            bob.library.names shouldBe listOf("Island", statue)
            alice.graveyard has vesper
            "Plains".tapped shouldBe true
        }
    }

    // ---- Hunt Without End (Revenge of the Hunted)

    // CR 509.1c, 509.1a, 702.19b: cast in the draw step it lasts through combat: each of Bob's untapped creatures must block the hound, a tapped one
    // and Carol's can't, and the rest of its damage goes through
    @Test
    fun theHuntedTurnsOnEveryoneAbleToBlock() = scenario(players = 3) {
        alice.battlefield(hound, sentinel, "Forest")
        bob.battlefield(ox, sneak)
        bob.battlefield(mourner, tapped = true)
        carol.battlefield(statue)
        aliceDrawsAndCasts(hunt)
        targets(hound)
        playOut()
        expect { hound.power shouldBe 8; hound.toughness shouldBe 8; hound hasKeyword Keyword.Trample }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hound, sentinel, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(ox to hound) }
        assertFails { bob.blocks(ox to hound, sneak to sentinel) }
        assertFails { bob.blocks() }
        bob.blocks(ox to hound, sneak to hound)
        advanceTo(TurnStep.CombatDamage)
        divideAsSuggested()
        advanceTo(TurnStep.EndOfCombat)
        expect {
            // 8 less 3 and 1, and the unblocked 1/1
            bob.life shouldBe 15
            carol.life shouldBe 20
            bob.graveyard.names.toSet() shouldBe setOf(ox, sneak)
            alice.battlefield has hound
        }
    }

    // ---- Exiling Stroke (Banishing Stroke), Fleeting Erasure (Vanishment)

    // CR 702.94a: revealed but not cast it stays in the hand, hidden again, and can be cast later for its mana cost only, {5}{W}
    @Test
    fun aDeclinedMiracleStaysInTheHand() {
        for (lands in listOf(5, 6)) scenario {
            alice.battlefield(seer)
            alice.lands("Plains", lands)
            alice.library(stroke, "Plains")
            bob.battlefield(statue, sentinel)
            bob.library("Island")
            alice.activates(seer)
            resolveAll()
            may(true)
            assertTrue(card(stroke) in Host.visible(state, bob.id), "revealed while its trigger is on the Stack")
            resolveAll()
            may(false)
            assertTrue(state.stack.isEmpty() && pending == null)
            assertFalse(card(stroke) in Host.visible(state, bob.id), "hidden again")
            assertEquals(lands == 6, stroke in castable(), "$lands lands")
            if (lands == 5) return@scenario
            alice.casts(stroke, target = sentinel)
            playOut()
            expect {
                bob.library.names shouldBe listOf("Island", sentinel)
                alice.graveyard has stroke
            }
        }
    }

    // CR 702.94b, 400.7: discarded before the trigger resolves, the card revealed can't be cast, and nothing is asked
    @Test
    fun aMiracleCardThatLeftTheHandIsNotCast() = scenario {
        alice.battlefield(seer, "Plains")
        alice.library(stroke, "Plains")
        alice.hand(scatter)
        bob.battlefield(sentinel)
        alice.activates(seer)
        resolveAll()
        may(true)
        assertEquals(1, state.stack.size)
        alice.castsWithoutCosts(scatter)
        resolveAll()
        assertNull(pending)
        expect { stack.isEmpty(); alice.graveyard has stroke; bob.battlefield has sentinel }
    }

    // CR 702.94a: the second card drawn this turn is no miracle; CR 400.3: the top of its owner's library, whoever controls it
    @Test
    fun theSecondCardDrawnIsNoMiracle() = scenario(players = 3) {
        alice.battlefield(seer)
        alice.lands("Island", 5)
        alice.library("Plains", erasure, "Plains")
        carol.battlefield(ox)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(ox), duration = Duration.Indefinitely)
        carol.library("Island")
        turn(number = 4, active = alice, step = TurnStep.Upkeep)
        advanceTo(TurnStep.Draw)
        alice.activates(seer)
        resolveAll()
        assertTrue(state.stack.isEmpty() && pending == null, "not asked to reveal it")
        alice.casts(erasure, target = ox)
        playOut()
        expect { carol.library.names shouldBe listOf(ox, "Island"); alice.graveyard has erasure }
    }

    // ---- Gift of the Thaw (Blessings of Nature)

    // CR 601.2d: as the miracle trigger casts it, the targets are chosen and the four counters divided among them, at least one each
    @Test
    fun theThawsCountersAreDividedAsTheMiracleIsCast() = scenario(players = 3) {
        alice.battlefield(hound, "Forest")
        bob.battlefield(ox)
        carol.battlefield(sneak)
        aliceDrawsAndCasts(thaw)
        targets(hound, ox)
        val divide = decision<Decision.Divide>()
        assertEquals(4, divide.amount)
        assertFails { answer(Answer.Division(divide.among.zip(listOf(4, 0)).map { (t, n) -> arcanum.engine.decision.Share(t, n) })) }
        answer(Answer.Division(divide.among.zip(listOf(3, 1)).map { (t, n) -> arcanum.engine.decision.Share(t, n) }))
        playOut()
        expect {
            hound.counters(CounterKind.PowerToughness(1, 1)) shouldBe 3
            ox.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
            sneak.power shouldBe 1
        }
    }

    // ---- Spirit Recast (Reforge the Soul), Pyre of the Accursed (Bonfire of the Damned)

    // CR 121.2, 702.94a, 603.3, 3 players: of seven cards drawn one by one the first is offered, before the second is drawn; Alice drew this turn already,
    // and Carol's is her second card. Bob's trigger resolves once the spell has, and he casts his sorcery in Alice's turn. CR 107.3a: the X of {X}{R}
    @Test
    fun theFirstOfSevenCardsIsAMiracle() = scenario(players = 3) {
        fun plains(count: Int) = Array(count) { "Plains" }
        alice.library("Plains", verdict, *plains(8))
        bob.library(pyre, *plains(8))
        carol.library("Plains", verdict, *plains(8))
        bob.hand(ox, hound)
        bob.lands("Mountain", 4)
        carol.battlefield(ox, statue)
        alice.battlefield(hound)
        alice.hand(recast)
        turn(number = 4, active = alice, step = TurnStep.Upkeep)
        advanceTo(TurnStep.PrecombatMain)
        alice.castsWithoutCosts(recast)
        while (pending == null) allPass()
        assertEquals(bob.id, decision<Decision.May>().player)
        expect { bob.hand.names shouldBe emptyList<String>(); bob.graveyard.names.toSet() shouldBe setOf(ox, hound) }
        may(true)
        expect {
            listOf(alice, bob, carol).map { it.hand.size } shouldBe listOf(7, 7, 7)
            alice.graveyard has recast
            stack.names shouldBe listOf("ability of $pyre")
        }
        resolveAll()
        may(true)
        assertEquals(3, decision<Decision.Announce>().max)
        answer(Answer.Number(3))
        targets("carol")
        playOut()
        expect {
            carol.life shouldBe 17
            carol.graveyard has ox
            card(statue).id.let { state.objOrThrow(it).damage } shouldBe 3
            alice.battlefield has hound
            alice.life shouldBe 20
        }
    }

    // ---- Drowning Spring Tide (Devastation Tide)

    // CR 400.3, 111.7: every nonland permanent to its owner's hand, tokens gone; lands stay
    @Test
    fun theTideLeavesOnlyLands() = scenario(players = 3) {
        alice.battlefield(seer)
        alice.lands("Island", 2)
        bob.battlefield(ox, "Forest")
        carol.battlefield(toll)
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(ox), duration = Duration.Indefinitely)
        alice.hand(muster, tide)
        alice.castsWithoutCosts(muster)
        playOut()
        alice.castsWithoutCosts(tide)
        playOut()
        assertEquals(listOf("Forest", "Island", "Island"), state.battlefield.map { nameOf(state.objOrThrow(it)).toString() }.sorted())
        expect {
            alice.hand.names shouldBe listOf(seer)
            bob.hand.names shouldBe listOf(ox)
            carol.hand.names shouldBe listOf(toll)
        }
    }

    // ---- Summons of the Seraphs (Entreat the Angels)

    // CR 107.3a, 118.9c: seven lands pay for X = 2 with {X}{X}{W}{W}{W}, and for up to 5 with the miracle cost {X}{W}{W}
    @Test
    fun theMiracleCostHasOneX() {
        scenario {
            alice.lands("Plains", 7)
            alice.hand(seraphs)
            alice.casts(seraphs, x = 2)
            playOut()
            expect { tokens("Angel Token").size shouldBe 2; state.battlefield.count { state.objOrThrow(it).tapped } shouldBe 7 }
        }
        scenario {
            alice.lands("Plains", 7)
            aliceDrawsAndCasts(seraphs)
            assertEquals(5, decision<Decision.Announce>().max)
            answer(Answer.Number(5))
            playOut()
            expect {
                tokens("Angel Token").size shouldBe 5
                "Angel Token" hasKeyword Keyword.Flying
            }
        }
    }

    // ---- Hour Regained (Temporal Mastery)

    // CR 702.94a, 500.7, 3 players: drawn first in Bob's turn, Alice's extra turn comes after his, before Carol's; the spell is exiled
    @Test
    fun anHourRegainedInBobsTurn() = scenario(players = 3) {
        alice.battlefield(seer)
        alice.lands("Island", 2)
        listOf(bob, carol).forEach { it.library("Plains", "Plains", "Plains") }
        alice.library(hour, "Plains", "Plains", "Plains")
        turn(number = 2, active = bob, priority = alice)
        alice.activates(seer)
        resolveAll()
        may(true)
        resolveAll()
        may(true)
        playOut()
        expect { alice.exile has hour; stack.isEmpty() }
        assertEquals(bob.id, state.turn.active)
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertEquals(alice.id, state.turn.active)
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        assertEquals(carol.id, state.turn.active)
    }

    // ---- Skyfire Verdict (Thunderous Wrath)

    // CR 118.9d: a cost increase applies to the miracle cost too: {1}{R}, so one land isn't enough and the card stays in the hand
    @Test
    fun aTaxOnTheMiracleCost() {
        for (lands in listOf(1, 2)) scenario(players = 3) {
            alice.battlefield(seer)
            alice.lands("Mountain", lands)
            bob.battlefield(toll)
            alice.library(verdict, "Plains")
            turn(number = 2, active = bob, priority = alice)
            alice.activates(seer)
            resolveAll()
            may(true)
            resolveAll()
            if (pending is Decision.May) may(true)
            if (lands == 2) targets("carol")
            playOut()
            expect {
                carol.life shouldBe if (lands == 2) 15 else 20
                if (lands == 2) alice.graveyard has verdict else alice.hand has verdict
                state.battlefield.count { state.objOrThrow(it).tapped } shouldBe if (lands == 2) 2 else 0
            }
        }
    }
}
