package arcanum.engine.sets.hou

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.option
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ecl.paySuggested
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Hour of Devastation chunk 11 in play: indestructible Horses made in any end step you gained life before, tapping a Desert as a cost, life for
 * spells of three colors, opponents choosing between life, a permanent and a card, lands played from or returned out of the graveyard, an
 * Equipment's afflict beside the creature's own, Deserts counted in two zones, and exiling cards of the right player's graveyard (3 players). */
class HouChunk11LifeLandsAndGraveyardExileScenariosTest {
    private val broodmare = Cards.invent("Hou11 Broodmare", "{3}{W}{W}", "Creature — Horse", """
        Other Horses you control have indestructible.
        At the beginning of each end step, if you gained life this turn, create a 5/5 white Horse creature token.
    """, "5/5")
    private val tomb = Cards.invent("Hou11 Undying Tomb", null, "Land", """
        When this land enters, you gain 1 life.
        {T}: Add {C}.
        {1}, {T}: Add {U}, {B}, or {R}.
    """)
    private val seer = Cards.invent("Hou11 Sandwell Seer", "{2}{G}", "Creature — Snake Cleric",
        "{1}, Tap an untapped Desert you control: You gain 1 life.", "2/3")
    private val devout = Cards.invent("Hou11 Devout", "{W}", "Creature — Human Wizard",
        "Whenever you cast a blue, black, or red spell, you gain 1 life.", "0/4")
    private val betrayer = Cards.invent("Hou11 Nicodar", "{5}{U}{B}{R}", "Legendary Planeswalker — Bolas", """
        [+3]: Each opponent loses 3 life unless that player sacrifices a nonland permanent of their choice or discards a card.
        [−3]: Destroy target creature. Draw a card.
        [−11]: Hou11 Nicodar deals 7 damage to each opponent. You draw seven cards.
    """, loyalty = "5")
    private val unearther = Cards.invent("Hou11 Unearther", "{2}{G}", "Creature — Snake Cleric", "You may play lands from your graveyard.", "2/3")
    private val kris = Cards.invent("Hou11 Kris", "{2}", "Artifact — Equipment", """
        Equipped creature gets +2/+0 and has afflict 1. (Whenever it becomes blocked, defending player loses 1 life.)
        Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val hydra = Cards.invent("Hou11 Dune Hydra", "{3}{G}", "Creature — Snake Hydra", """
        Reach, vigilance, trample
        This creature gets +1/+1 as long as you control a Desert.
        This creature gets +1/+1 as long as there is a Desert card in your graveyard.
    """, "3/3")
    private val staff = Cards.invent("Hou11 Staff of Censure", "{2}", "Artifact", """
        {1}, {T}: Exile target card from a graveyard.
        {1}, Exile this artifact: Exile all graveyards.
    """)
    private val mummy = Cards.invent("Hou11 Refuse Mummy", "{2}{W}", "Creature — Zombie Jackal",
        "When this creature enters, exile target card from an opponent's graveyard.", "2/3")
    private val doomstroke = Cards.invent("Hou11 Doomstroke", "{2}{B}", "Sorcery", """
        Choose one —
        • Target opponent exiles a creature they control.
        • Target opponent reveals their hand. You choose a nonland card from it. Exile that card.
    """)
    private val horror = Cards.invent("Hou11 Etched Horror", "{3}", "Artifact Creature — Horror",
        "Whenever this creature attacks, exile target card from defending player's graveyard.", "3/1")
    private val scarab = Cards.invent("Hou11 Quarry Scarab", "{4}{G}", "Creature — Insect",
        "When this creature enters, you may return target land card from your graveyard to the battlefield.", "4/5")
    private val rat = Cards.invent("Hou11 Rubble Rat", "{1}{B}", "Creature — Rat", """
        Deathtouch
        When this creature dies, exile target card from an opponent's graveyard.
    """, "1/1")

    private val desert = Cards.invent("Hou11 Plain Desert", null, "Land — Desert", "{T}: Add {C}.")
    private val bear = Cards.invent("Hou11 Reed Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Hou11 Shale Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val eternal = Cards.invent("Hou11 Lesser Eternal", "{2}{B}", "Creature — Zombie",
        "Afflict 2 (Whenever this creature becomes blocked, defending player loses 2 life.)", "1/4")
    private val trinket = Cards.invent("Hou11 Trinket", "{1}", "Artifact")
    private val salve = Cards.invent("Hou11 Salve", "{W}", "Instant", "You gain 2 life.")
    private val hybrid = Cards.invent("Hou11 Twin Omen", "{U}{B}", "Instant", "You gain 5 life.")
    private val verdict = Cards.invent("Hou11 Last Verdict", "{1}{B}", "Instant", "Destroy target creature.")
    private val warden = Cards.invent("Hou11 Dune Warden", "{2}{G}", "Legendary Planeswalker — Nissa", "[+1]: You gain 1 life.", loyalty = "3")

    private fun loyal(n: Int) = listOf(CounterKind.Loyalty to n)
    private fun Scenario.targetOptions() = decision<Decision.Targets>().options.toSet()
    private fun Scenario.landPlays(player: ScenarioPlayer) =
        Engine.options(state, player.id).filterIsInstance<Input.PlayLand>().map { it.card }.toSet()

    // ---- Horses

    // CR 603.4, 513.1: life gained in Bob's turn makes a Horse in Bob's end step, once however often it was gained; not for another player's life
    @Test
    fun broodmareFoalsInAnyEndStep() {
        scenario(players = 3) {
            alice.battlefield(broodmare, "Plains", "Plains")
            alice.hand(salve, salve)
            turn(number = 2, active = bob, priority = alice)
            alice.casts(salve)
            resolveAll()
            passPriority()
            passPriority()
            alice.casts(salve)
            resolveAll()
            advanceTo(TurnStep.End)
            resolveAll()
            assertEquals(1, tokens("Horse Token").size)
            val foal = CardRef(tokens("Horse Token").single(), "foal")
            expect {
                foal.power shouldBe 5
                foal.toughness shouldBe 5
                foal.colors shouldBe listOf(Color.White)
                foal.controller shouldBe alice.id
            }
        }
        scenario(players = 3) {
            alice.battlefield(broodmare)
            bob.battlefield("Plains")
            bob.hand(salve)
            turn(number = 2, active = bob)
            bob.casts(salve)
            resolveAll()
            advanceTo(TurnStep.End)
            resolveAll()
            assertEquals(0, tokens("Horse Token").size)
        }
    }

    // CR 603.4: life gained only once the end step has begun is too late
    @Test
    fun broodmareMissesLifeGainedInTheEndStep() = scenario {
        alice.battlefield(broodmare, "Plains")
        alice.hand(salve)
        advanceTo(TurnStep.End)
        alice.casts(salve)
        resolveAll()
        expect { alice.life shouldBe 22 }
        assertEquals(0, tokens("Horse Token").size)
    }

    // CR 702.12b: the Horse survives, the Broodmare itself doesn't, and with it gone the Horse can be destroyed
    @Test
    fun broodmareProtectsOnlyOtherHorses() = scenario {
        alice.battlefield(broodmare, "Plains")
        alice.hand(salve)
        bob.battlefield(*Array(6) { "Swamp" })
        bob.hand(verdict, verdict, verdict)
        alice.casts(salve)
        resolveAll()
        advanceTo(TurnStep.End)
        resolveAll()
        val foal = CardRef(tokens("Horse Token").single(), "foal")
        expect {
            foal hasKeyword Keyword.Indestructible.kind
            broodmare lacksKeyword Keyword.Indestructible.kind
        }
        passPriority()
        bob.casts(verdict, target = "Horse Token")
        resolveAll()
        assertEquals(1, tokens("Horse Token").size)
        passPriority()
        bob.casts(verdict, target = broodmare)
        resolveAll()
        expect {
            alice.graveyard has broodmare
            foal lacksKeyword Keyword.Indestructible.kind
        }
        passPriority()
        bob.casts(verdict, target = "Horse Token")
        resolveAll()
        assertEquals(0, tokens("Horse Token").size)
    }

    // ---- Lands and life

    // CR 603.6a, 605.3b (the mana comes without the Stack), 106.1b
    @Test
    fun tombGainsLifeAndFiltersMana() = scenario {
        alice.battlefield("Forest")
        alice.hand(tomb)
        alice.plays(tomb)
        resolveAll()
        expect { alice.life shouldBe 21 }
        alice.activates(tomb, ability = 1, paying = listOf("Forest"))
        assertEquals(setOf(Color.Blue, Color.Black, Color.Red), decision<Decision.ChooseColor>().among.toSet())
        answer(Answer.ColorChoice(Color.Black))
        if (pending is Decision.ManaPayment) paySuggested()
        expect {
            alice.pool.map { it.color } shouldBe listOf<Color?>(Color.Black)
            "Forest".tapped shouldBe true
            tomb.tapped shouldBe true
            stack.isEmpty()
        }
    }

    // CR 118.3, 701.26a: only an untapped Desert its controller controls; tapping it as a cost makes no mana
    @Test
    fun seerTapsADesert() = scenario {
        alice.battlefield(seer, desert, "Forest", "Forest")
        bob.battlefield(desert)
        alice.activates(seer, paying = listOf("Forest"))
        playOut(desert)
        expect {
            alice.life shouldBe 21
            alice.pool.size shouldBe 0
            card(desert, 0).tapped shouldBe true
            card(desert, 1).tapped shouldBe false
        }
        assertFailsWith<Throwable> { alice.activates(seer) }
    }

    // CR 601.2h, 602.2b: one Desert can't both pay {1} and be tapped as the other part of the cost
    @Test
    fun seerNeedsManaBesideTheDesert() = scenario {
        alice.battlefield(seer, desert)
        runCatching {
            alice.activates(seer)
            playOut(desert)
        }
        expect {
            alice.life shouldBe 20
            stack.isEmpty()
        }
    }

    // CR 603.2, 105.2: once for a spell of two of the colors; not for a white spell or an opponent's black one. It resolves before the spell
    @Test
    fun devoutGainsForYourBlueBlackAndRedSpells() = scenario(players = 3) {
        alice.battlefield(devout, "Island", "Swamp", "Plains")
        alice.hand(hybrid, salve)
        bob.battlefield("Swamp", "Swamp", ogre)
        bob.hand(verdict)
        alice.casts(hybrid, paying = listOf("Island", "Swamp"))
        assertEquals(2, state.stack.size)
        resolve()
        expect {
            alice.life shouldBe 21
            stack has hybrid
        }
        resolveAll()
        expect { alice.life shouldBe 26 }
        alice.casts(salve)
        assertEquals(1, state.stack.size)
        resolveAll()
        expect { alice.life shouldBe 28 }
        passPriority()
        bob.casts(verdict, target = ogre)
        assertEquals(1, state.stack.size)
    }

    // ---- The Betrayer

    // CR 118.12a, 101.4: Bob sacrifices, Carol has nothing to give up but a land and loses 3
    @Test
    fun betrayerTakesLifeOrAPermanent() = scenario(players = 3) {
        alice.battlefield(betrayer, counters = loyal(5))
        alice.battlefield(bear)
        bob.battlefield(trinket, "Swamp")
        bob.hand(ogre)
        carol.battlefield("Forest")
        alice.activates(betrayer, ability = 0)
        resolveAll()
        assertEquals(bob.id, decision<Decision.May>().player)
        may(true)
        if (pending is Decision.ChooseOption) option("sacrifice")
        playOut(trinket, may = false)
        expect {
            betrayer.counters(CounterKind.Loyalty) shouldBe 8
            bob.graveyard.names shouldBe listOf(trinket)
            bob.hand.names shouldBe listOf(ogre)
            bob.life shouldBe 20
            carol.life shouldBe 17
            carol.battlefield.names shouldBe listOf("Forest")
            alice.life shouldBe 20
            alice.battlefield has bear
        }
    }

    // CR 118.12a: a discard pays too; both may be declined, and life is lost with permanents and cards kept
    @Test
    fun betrayerTakesACardOrIsRefused() = scenario(players = 3) {
        alice.battlefield(betrayer, counters = loyal(5))
        bob.battlefield(trinket)
        bob.hand("Swamp")
        carol.battlefield(bear)
        carol.hand(ogre)
        alice.activates(betrayer, ability = 0)
        resolveAll()
        assertEquals(bob.id, decision<Decision.May>().player)
        may(true)
        option("discard")
        if ((pending as? Decision.ChooseObjects)?.player == bob.id) bob.chooses("Swamp")
        assertEquals(carol.id, decision<Decision.May>().player)
        playOut(may = false)
        expect {
            bob.graveyard.names shouldBe listOf("Swamp")
            bob.battlefield has trinket
            bob.life shouldBe 20
            carol.life shouldBe 17
            carol.hand has ogre
            carol.battlefield has bear
        }
    }

    // CR 606.4, 120.3a: eleven loyalty for 7 damage to each opponent and seven cards; the Betrayer at 0 is put into the graveyard (CR 704.5i)
    @Test
    fun betrayerDestroysThenDevastates() = scenario(players = 3) {
        alice.battlefield(betrayer, counters = loyal(11))
        alice.library(*Array(9) { "Island" })
        alice.activates(betrayer, ability = 2)
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 13
            carol.life shouldBe 13
            alice.hand.size shouldBe 7
            alice.graveyard has betrayer
        }
    }

    // CR 608.2b: with its only target gone the ability draws nothing
    @Test
    fun betrayersCardNeedsTheTarget() {
        for (responds in listOf(false, true)) scenario {
            alice.battlefield(betrayer, counters = loyal(5))
            alice.library("Island")
            bob.battlefield(ogre, "Swamp", "Swamp")
            bob.hand(verdict)
            alice.activates(betrayer, ability = 1, target = ogre)
            if (responds) {
                passPriority()
                bob.casts(verdict, target = ogre)
            }
            resolveAll()
            expect {
                betrayer.counters(CounterKind.Loyalty) shouldBe 2
                bob.graveyard has ogre
                alice.hand.size shouldBe (if (responds) 0 else 1)
            }
        }
    }

    // ---- Lands from the graveyard

    // CR 305.1, 305.2: only lands, only her own, and only one a turn from the hand and graveyard together
    @Test
    fun uneartherPlaysOneLandFromYourGraveyard() = scenario {
        alice.battlefield(unearther)
        alice.hand("Plains")
        alice.graveyard(desert, trinket)
        bob.graveyard("Swamp")
        assertEquals(setOf(card(desert), card("Plains")), landPlays(alice))
        alice.plays(desert)
        assertEquals(emptySet(), landPlays(alice))
        expect {
            alice.battlefield has desert
            alice.graveyard.names shouldBe listOf(trinket)
            alice.hand has "Plains"
        }
    }

    // CR 603.5, 305.1: the returned land is untapped and isn't the turn's land play; an opponent's land card is no target
    @Test
    fun scarabReturnsALandWithoutALandPlay() {
        for (returns in listOf(true, false)) scenario {
            alice.battlefield(*Array(5) { "Forest" })
            alice.hand(scarab, "Plains")
            alice.graveyard(desert, "Island", bear)
            bob.graveyard("Swamp")
            alice.casts(scarab)
            resolveAll()
            assertEquals(setOf(target(desert), target("Island")), targetOptions())
            targets(desert)
            resolveAll()
            may(returns)
            expect { (if (returns) alice.battlefield else alice.graveyard) has desert }
            if (returns) expect { desert.tapped shouldBe false }
            alice.plays("Plains")
            expect { alice.battlefield has "Plains" }
        }
    }

    // ---- Afflict and Deserts

    // CR 702.130a, 702.130b: the Kris' afflict beside the creature's own, 3 life of the attacked player; CR 613.4c
    @Test
    fun krisAddsItsAfflict() = scenario(players = 3) {
        alice.battlefield(kris, eternal, "Forest", "Forest")
        carol.battlefield(bear, ogre)
        alice.activates(kris, target = eternal)
        resolveAll()
        expect {
            eternal.power shouldBe 3
            eternal.toughness shouldBe 4
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(eternal, defender = "carol")
        allPass()
        carol.blocks(bear to eternal)
        playOut()
        expect {
            carol.life shouldBe 17
            bob.life shouldBe 20
            alice.life shouldBe 20
        }
    }

    // CR 611.3a, 613.4c: one bonus for any number of Deserts on the battlefield, one for any in the graveyard; an opponent's count for neither
    @Test
    fun hydraCountsDesertsInBothZones() {
        fun hydraWith(battlefield: Int, graveyard: Int, size: Int) = scenario {
            alice.battlefield(hydra, "Forest", *Array(battlefield) { desert })
            alice.graveyard("Forest", *Array(graveyard) { desert })
            bob.battlefield(desert)
            bob.graveyard(desert)
            expect {
                hydra.power shouldBe size
                hydra.toughness shouldBe size
            }
        }
        hydraWith(battlefield = 0, graveyard = 0, size = 3)
        hydraWith(battlefield = 2, graveyard = 0, size = 4)
        hydraWith(battlefield = 0, graveyard = 2, size = 4)
        hydraWith(battlefield = 1, graveyard = 1, size = 5)
    }

    // ---- Graveyards

    // CR 602.2b, 608.2b: tapped for its first ability the Staff can still be exiled for the second in response, which takes the target away and
    // every other card, hers too
    @Test
    fun staffExilesOneCardOrEveryGraveyard() = scenario(players = 3) {
        alice.battlefield(staff, "Forest", "Forest")
        alice.graveyard(bear)
        bob.graveyard(ogre, trinket)
        carol.graveyard("Swamp")
        alice.activates(staff, ability = 0, paying = listOf("Forest"))
        assertEquals(setOf(target(bear), target(ogre), target(trinket), target("Swamp")), targetOptions())
        targets(ogre)
        if (pending is Decision.ManaPayment) paySuggested()
        assertEquals(1, state.stack.size)
        alice.activates(staff, ability = 1)
        expect { alice.exile has staff }
        resolveAll()
        expect {
            alice.graveyard.isEmpty()
            bob.graveyard.isEmpty()
            carol.graveyard.isEmpty()
            alice.exile.names.toSet() shouldBe setOf(staff, bear)
            bob.exile.names.toSet() shouldBe setOf(ogre, trinket)
            carol.exile.names shouldBe listOf("Swamp")
        }
    }

    // CR 115.1, 603.3d: a card of either opponent, not one of its controller's
    @Test
    fun mummyExilesAnOpponentsCard() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains")
        alice.hand(mummy)
        alice.graveyard(bear)
        bob.graveyard(ogre)
        carol.graveyard("Swamp", trinket)
        alice.casts(mummy)
        resolveAll()
        assertEquals(setOf(target(ogre), target("Swamp"), target(trinket)), targetOptions())
        targets("Swamp")
        resolveAll()
        expect {
            carol.exile.names shouldBe listOf("Swamp")
            carol.graveyard.names shouldBe listOf(trinket)
            bob.graveyard has ogre
        }
    }

    // CR 508.5, 508.5a: the graveyard of the player attacked, or of the controller of the planeswalker attacked
    @Test
    fun horrorExilesFromTheDefendingPlayersGraveyard() {
        for (atPlaneswalker in listOf(false, true)) scenario(players = 3) {
            alice.battlefield(horror)
            alice.graveyard("Forest")
            bob.graveyard(bear, "Island")
            carol.battlefield(warden, counters = loyal(3))
            carol.graveyard(ogre, "Swamp")
            advanceTo(TurnStep.DeclareAttackers)
            perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(horror),
                if (atPlaneswalker) TargetRef.Object(card(warden)) else TargetRef.Player(carol.id)))))
            assertEquals(setOf(target(ogre), target("Swamp")), targetOptions())
            targets(ogre)
            resolveAll()
            expect {
                carol.exile.names shouldBe listOf(ogre)
                carol.graveyard.names shouldBe listOf("Swamp")
                bob.graveyard.size shouldBe 2
            }
        }
    }

    // CR 603.3d, 603.6c: the creature that dies beside the Rat is in the graveyard before the trigger's target is chosen; the Rat's own controller's
    // cards are no targets
    @Test
    fun ratExilesTheCreatureItTradesWith() = scenario(players = 3) {
        alice.battlefield(rat)
        alice.graveyard("Forest")
        bob.battlefield(ogre)
        carol.graveyard("Swamp")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(rat, defender = "bob")
        allPass()
        bob.blocks(ogre to rat)
        while (pending == null) passPriority()
        assertEquals(setOf(target(ogre), target("Swamp")), targetOptions())
        targets(ogre)
        resolveAll()
        expect {
            bob.exile.names shouldBe listOf(ogre)
            carol.graveyard has "Swamp"
            alice.graveyard has rat
        }
    }

    // ---- Doomstroke

    // CR 700.2a, 608.2d: the targeted opponent picks among their own creatures
    @Test
    fun doomstrokeLetsTheOpponentChooseTheCreature() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", eternal)
        alice.hand(doomstroke)
        bob.battlefield(bear)
        carol.battlefield(ogre, rat, trinket)
        alice.casts(doomstroke, modes = listOf(0), target = "carol")
        resolveAll()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(carol.id, choice.player)
        assertEquals(setOf(card(ogre), card(rat)), choice.options.toSet())
        carol.chooses(rat)
        resolveAll()
        expect {
            carol.exile.names shouldBe listOf(rat)
            carol.battlefield.names.toSet() shouldBe setOf(ogre, trinket)
            bob.battlefield has bear
        }
    }

    // CR 701.20a, 608.2d: Alice picks a nonland card; a hand of lands is only revealed (CR 609.3)
    @Test
    fun doomstrokeTakesANonlandCardFromTheHand() {
        scenario {
            alice.battlefield("Swamp", "Swamp", "Swamp")
            alice.hand(doomstroke)
            bob.hand("Forest", ogre, salve)
            alice.casts(doomstroke, modes = listOf(1), target = "bob")
            resolveAll()
            val choice = decision<Decision.ChooseObjects>()
            assertEquals(alice.id, choice.player)
            assertTrue(card(ogre) in choice.options && card(salve) in choice.options)
            assertFalse(card("Forest") in choice.options)
            alice.chooses(ogre)
            resolveAll()
            expect {
                bob.exile.names shouldBe listOf(ogre)
                bob.hand.names.toSet() shouldBe setOf("Forest", salve)
            }
        }
        scenario {
            alice.battlefield("Swamp", "Swamp", "Swamp")
            alice.hand(doomstroke)
            bob.hand("Forest")
            alice.casts(doomstroke, modes = listOf(1), target = "bob")
            resolveAll()
            expect {
                bob.hand has "Forest"
                bob.exile.isEmpty()
                alice.graveyard has doomstroke
            }
        }
    }
}
