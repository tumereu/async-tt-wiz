package arcanum.engine.sets.vcube

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** VCUBE chunk 08: utility lands and equipment. */
class VcubeChunk08LandsAndEquipmentScenariosTest {
    private val charge = CounterKind.Named("charge")
    private val keep = Cards.invent("Hallspire Keep", null, "Legendary Land", """
        {T}: Add {W}.
        {T}: Return target legendary creature to its owner's hand.
    """)
    private val rampart = Cards.invent("Skyward Rampart", null, "Land", """
        This land enters tapped.
        {T}: Add {W} or {U}.
        {3}{W}{U}: Until end of turn, this land becomes a 4/4 white and blue Elemental creature with flying and vigilance. It's still a land.
    """)
    private val brinepool = Cards.invent("Seeping Brinepool", null, "Land", """
        This land enters tapped.
        {T}: Add {U} or {B}.
        {1}{U}{B}: Until end of turn, this land becomes a 3/2 blue and black Elemental creature. It's still a land. It can't be blocked this turn.
    """)
    private val atoll = Cards.invent("Brineshell Atoll", null, "Land", """
        Hideaway 4 (When this land enters, look at the top four cards of your library, exile one face down, then put the rest on the bottom in a random order.)
        This land enters tapped.
        {T}: Add {U}.
        {U}, {T}: You may play the exiled card without paying its mana cost if a library has twenty or fewer cards in it.
    """)
    private val phasegate = Cards.invent("Phasegate of Veyra", null, "Land — Gate", """
        When this land enters, up to one target creature phases out.
        {T}: Add {C}.
        {1}, {T}: Add one mana of any color.
        {4}: Put this card from your hand onto the battlefield.
    """)
    private val tomb = Cards.invent("Tomb of the Mire King", null, "Legendary Land", "Each land is a Swamp in addition to its other land types.")
    private val paleSun = Cards.invent("Vc8 Pale Sun", "{2}{R}", "Enchantment", "All lands lose all abilities except mana abilities.")
    private val boots = Cards.invent("Quicksilver Boots", "{2}", "Artifact — Equipment", """
        Equipped creature has haste and shroud. (It can't be the target of spells or abilities.)
        Equip {0}
    """)
    private val fan = Cards.invent("Osamu's War Fan", "{2}", "Legendary Artifact — Equipment", """
        Whenever equipped creature deals combat damage, put two charge counters on Osamu's War Fan.
        Remove a charge counter from Osamu's War Fan: Choose one —
        • Equipped creature gets +2/+2 until end of turn.
        • Target creature gets -1/-1 until end of turn.
        • You gain 2 life.
        Equip {2}
    """)
    private val monocle = Cards.invent("Gleamglass Monocle", "{1}{W}", "Artifact — Equipment", """
        For Mirrodin! (When this Equipment enters, create a 2/2 red Rebel creature token, then attach this to it.)
        Whenever equipped creature and at least one other creature attack, draw a card.
        Equip {1}{W}
    """)
    private val slab = Cards.invent("Millwheel Slab", "{1}", "Artifact",
        "{3}, {T}: Target player mills two cards. If two cards that share a color were milled this way, repeat this process.")
    private val extruder = Cards.invent("Golem Extruder", "{1}{R}", "Artifact", """
        When this artifact enters, it deals 2 damage to any target.
        {2}, {T}, Sacrifice another artifact: Create a 3/3 colorless Golem artifact creature token.
    """)
    private val jar = Cards.invent("Jar of Recollection", "{5}", "Artifact",
        "{T}, Sacrifice this artifact: Each player exiles all cards from their hand face down and draws seven cards. At the beginning of the next end step, each player discards their hand and returns to their hand each card they exiled this way.")

    private val queen = Cards.invent("Vc8 Queen", "{2}{G}", "Legendary Creature — Human Noble", "", "3/3")
    private val boar = Cards.invent("Vc8 Boar", "{1}{G}", "Creature — Boar", "", "3/3")
    private val wall = Cards.invent("Vc8 Wall", "{W}", "Creature — Wall", "Defender", "0/6")
    private val duelist = Cards.invent("Vc8 Duelist", "{1}{W}", "Creature — Human Knight", "Double strike", "2/2")
    private val colossus = Cards.invent("Vc8 Colossus", "{9}{R}", "Creature — Giant", "", "9/9")
    private val blueCard = Cards.invent("Vc8 Blue", "{U}", "Creature — Fish", "", "1/1")
    private val goldCard = Cards.invent("Vc8 Gold", "{U}{R}", "Creature — Fish Goblin", "", "2/2")
    private val redCard = Cards.invent("Vc8 Red", "{R}", "Creature — Goblin", "", "1/1")
    private val gear = Cards.invent("Vc8 Gear", "{1}", "Artifact")

    private fun ScenarioPlayer.libraryOf(size: Int, vararg top: String) = library(*top, *Array(size - top.size) { "Plains" })
    private fun Scenario.toAttack() = advanceTo(TurnStep.DeclareAttackers)

    // CR 115.1, 400.3: any player's legendary creature, to its owner's hand; a nonlegendary one is no target
    @Test
    fun keepReturnsALegendToItsOwner() = scenario(players = 3) {
        alice.battlefield(keep)
        bob.battlefield(queen, boar)
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(queen), duration = Duration.Indefinitely)
        alice.activates(keep, ability = 1)
        assertEquals(listOf(target(queen)), decision<Decision.Targets>().options)
        playOut(queen)
        expect {
            bob.hand has queen
            boar.zone shouldBe Zone.Battlefield
        }
    }

    // CR 614.1c, 205.1b, 702.20b: enters tapped; attacks as a 4/4 flier without tapping, and still taps for mana; a land again next turn
    @Test
    fun rampartBecomesACreatureAndStaysALand() = scenario {
        alice.hand(brinepool)
        alice.battlefield(rampart, "Plains", "Island", "Island", "Island", "Island")
        alice.libraryOf(5)
        bob.libraryOf(5)
        alice.plays(brinepool)
        expect { brinepool.tapped shouldBe true }
        alice.activates(rampart, ability = 1, paying = listOf("Plains", "Island", "Island", "Island", "Island"))
        playOut()
        toAttack()
        alice.attacks(rampart)
        expect {
            rampart.power shouldBe 4
            rampart.toughness shouldBe 4
            rampart.colors.toSet() shouldBe setOf(Color.White, Color.Blue)
            rampart.types.toSet() shouldBe setOf(CardType.Land, CardType.Creature)
            rampart hasKeyword Keyword.Flying
            rampart.tapped shouldBe false
        }
        alice.activates(rampart, color = Color.White)
        expect { alice.pool.size shouldBe 1 }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect {
            rampart.types shouldBe listOf(CardType.Land)
            bob.life shouldBe 16
        }
    }

    // CR 509.1b
    @Test
    fun brinepoolCantBeBlocked() = scenario {
        alice.battlefield(brinepool, queen, "Island", "Swamp", "Island")
        bob.battlefield(boar)
        alice.activates(brinepool, ability = 1, paying = listOf("Island", "Swamp", "Island"))
        playOut()
        toAttack()
        alice.attacks(brinepool, queen)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(boar to brinepool) }
        declareNone()
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 14 }
    }

    /** Alice hides the 9/9; three turns later she activates the land. Carol's library has [carols] cards then, the others' more than twenty. */
    private fun Scenario.hideAndActivate(carols: Int) {
        alice.hand(atoll)
        alice.battlefield("Island")
        alice.libraryOf(40, colossus)
        bob.libraryOf(40)
        carol.libraryOf(carols + 1)
        alice.plays(atoll)
        playOut(colossus)
        expect {
            colossus.zone shouldBe Zone.Exile
            atoll.tapped shouldBe true
        }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        expect { carol.library.size shouldBe carols }
        alice.activates(atoll, ability = 1, paying = listOf("Island"))
        playOut()
    }

    // CR 702.75a, 608.2c: one player's library with twenty cards is enough, an opponent's too
    @Test
    fun atollPlaysTheHiddenCardForAnyPlayersSmallLibrary() = scenario(players = 3) {
        hideAndActivate(carols = 20)
        expect {
            colossus.zone shouldBe Zone.Battlefield
            colossus.controller shouldBe alice.id
        }
    }

    @Test
    fun atollDoesNothingWhileEveryLibraryHasMoreThanTwenty() = scenario(players = 3) {
        hideAndActivate(carols = 21)
        expect {
            colossus.zone shouldBe Zone.Exile
            atoll.tapped shouldBe true
        }
    }

    // CR 702.26d, g: the token phases out with its Equipment and both come back, still attached, in its controller's untap step; CR 113.6m: put onto
    // the battlefield from the hand at instant speed, no land play
    @Test
    fun phasegatePhasesOutATokenWithItsEquipment() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains")
        alice.hand(monocle)
        bob.battlefield("Island", "Island", "Island", "Island")
        bob.hand(phasegate)
        listOf(alice, bob, carol).forEach { it.libraryOf(5) }
        alice.casts(monocle)
        playOut()
        val token = card("Rebel Token")
        alice.passes()
        bob.activates(phasegate, ability = 2)
        playOut("Rebel Token")
        expect { phasegate.zone shouldBe Zone.Battlefield }
        assertTrue(state.objOrThrow(token).phasedOut)
        assertTrue(state.objOrThrow(card(monocle)).phasedOut)
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertTrue(state.objOrThrow(token).phasedOut)
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        assertFalse(state.objOrThrow(token).phasedOut)
        assertFalse(state.objOrThrow(card(monocle)).phasedOut)
        assertEquals(target("Rebel Token"), state.objOrThrow(card(monocle)).attachedTo)
    }

    // CR 115.6: "up to one": no target may be chosen
    @Test
    fun phasegateMayPhaseOutNothing() = scenario {
        alice.battlefield(boar)
        alice.hand(phasegate)
        alice.plays(phasegate)
        val targets = decision<Decision.Targets>()
        assertEquals(0 to 1, targets.min to targets.max)
        answer(Answer.Targets(emptyList()))
        playOut()
        assertFalse(state.objOrThrow(card(boar)).phasedOut)
    }

    // CR 305.6, 305.7: every player's lands, itself included, gain the type and its mana ability and keep their own
    @Test
    fun tombMakesEveryLandASwamp() = scenario(players = 3) {
        alice.battlefield(tomb, "Island")
        carol.battlefield(keep)
        expect {
            tomb.subtypes shouldBe listOf(Subtype("Swamp"))
            "Island".subtypes.toSet() shouldBe setOf(Subtype("Island"), Subtype("Swamp"))
            keep.subtypes shouldBe listOf(Subtype("Swamp"))
        }
        alice.activates(tomb)
        expect { alice.pool.map { it.color } shouldBe listOf(Color.Black) }
    }

    // CR 613.8a: with "Nonbasic lands are Mountains" its ability is gone before it applies, whichever came first
    @Test
    fun tombUnderMountainsMakesNoSwamps() = scenario {
        alice.battlefield(tomb, "Crimson Eclipse", "Island")
        expect {
            tomb.subtypes shouldBe listOf(Subtype("Mountain"))
            "Island".subtypes shouldBe listOf(Subtype("Island"))
        }
    }

    // CR 613.1d, f, 613.6: abilities are lost in layer 6, after the types were added in layer 4; the Swamps keep their mana ability
    @Test
    fun tombStillAppliesWhenLandsLoseAbilitiesInLayerSix() = scenario {
        alice.battlefield(tomb, paleSun, "Island")
        expect { "Island".subtypes.toSet() shouldBe setOf(Subtype("Island"), Subtype("Swamp")) }
        alice.activates(tomb)
        expect { alice.pool.map { it.color } shouldBe listOf(Color.Black) }
    }

    // CR 702.10b, 702.18a: attacks at once; not even its controller can target it, so the boots leave it only for another creature
    @Test
    fun bootsGiveHasteAndShroud() = scenario {
        alice.battlefield(boar, queen, sick = true)
        alice.battlefield(boots, keep)
        alice.activates(boots, target = queen)
        playOut()
        expect { queen hasKeyword Keyword.Shroud }
        assertFails { alice.activates(keep, ability = 1, target = queen) }
        alice.activates(boots, target = boar)
        playOut()
        expect {
            queen lacksKeyword Keyword.Shroud
            boar hasKeyword Keyword.Haste
        }
        toAttack()
        alice.attacks(boar)
        expect { boar.tapped shouldBe true }
    }

    // CR 603.2c, 702.4b: one trigger in each combat damage step, however many creatures it damages; the counters of the first step pump it before
    // the second
    @Test
    fun fanTriggersOnceInEachDamageStep() = scenario {
        alice.battlefield(duelist, fan)
        attach(fan, duelist)
        bob.battlefield(wall, boar)
        toAttack()
        alice.attacks(duelist)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(wall to duelist, boar to duelist)
        while (state.turn.step != TurnStep.PostcombatMain && state.objOrThrow(card(fan)).counters.isEmpty()) step()
        expect { fan.counters(charge) shouldBe 2 }
        alice.activates(fan, modes = listOf(0))
        alice.activates(fan, modes = listOf(0))
        playOut()
        expect {
            fan.counters(charge) shouldBe 0
            duelist.power shouldBe 6
        }
        while (state.turn.step != TurnStep.PostcombatMain) step()
        expect {
            fan.counters(charge) shouldBe 2
            duelist.zone shouldBe Zone.Battlefield
        }
    }

    /** Moves the combat on: a division as suggested, else what is open or on the Stack, else the next pass. */
    private fun Scenario.step() {
        when {
            pending is Decision.Divide -> divideAsSuggested()
            pending != null -> playOut()
            else -> allPass()
        }
    }

    // CR 602.2b, 700.2a: a counter for each activation; -1/-1 needs a target, the life doesn't; unattached, the first mode does nothing
    @Test
    fun fanModes() = scenario(players = 3) {
        alice.battlefield(fan, counters = listOf(charge to 3))
        carol.battlefield(blueCard)
        alice.activates(fan, modes = listOf(1), target = blueCard)
        playOut()
        alice.activates(fan, modes = listOf(2))
        playOut()
        alice.activates(fan, modes = listOf(0))
        playOut()
        expect {
            carol.graveyard has blueCard
            alice.life shouldBe 22
            fan.counters(charge) shouldBe 0
        }
        assertFails { alice.activates(fan, modes = listOf(2)) }
    }

    // CR 508.1, 508.3a: the other attacker may attack another player
    @Test
    fun monocleDrawsWhenAnotherAttacksToo() = scenario(players = 3) {
        alice.battlefield(boar, monocle, blueCard)
        attach(monocle, boar)
        alice.libraryOf(3)
        toAttack()
        perform(arcanum.engine.input.Input.DeclareAttackers(alice.id, listOf(
            arcanum.engine.input.Attack(card(boar), target("bob")), arcanum.engine.input.Attack(card(blueCard), target("carol")))))
        playOut()
        expect { alice.hand.size shouldBe 1 }
    }

    @Test
    fun monocleDrawsNothingForALoneAttackerOrTheOthers() {
        listOf(arrayOf(boar), arrayOf(blueCard, redCard)).forEach { attackers ->
            scenario {
                alice.battlefield(boar, monocle, blueCard, redCard)
                attach(monocle, boar)
                alice.libraryOf(3)
                toAttack()
                alice.attacks(*attackers)
                playOut()
                expect { alice.hand.size shouldBe 0 }
            }
        }
    }

    private fun Scenario.grind(vararg library: String) {
        alice.battlefield(slab, "Island", "Island", "Island")
        bob.library(*library)
        alice.activates(slab, target = "bob")
        playOut()
    }

    // CR 608.2c, 105.2: a gold card shares a color with each of its colors; it stops at a pair that shares none
    @Test
    fun slabRepeatsWhileThePairSharesAColor() = scenario {
        grind(blueCard, goldCard, goldCard, redCard, blueCard, redCard, blueCard, blueCard)
        expect {
            bob.graveyard.size shouldBe 6
            bob.library.names shouldBe listOf(blueCard, blueCard)
        }
    }

    // CR 105.2c: colorless cards share no color
    @Test
    fun slabStopsAtColorlessCards() = scenario {
        grind("Island", "Island", blueCard, blueCard)
        expect { bob.graveyard.size shouldBe 2 }
    }

    // CR 701.17b, 105.4: it ends with one card left, and with an empty library
    @Test
    fun slabEndsWithTheLibrary() {
        scenario {
            grind(blueCard, blueCard, blueCard)
            expect { bob.graveyard.size shouldBe 3 }
        }
        scenario {
            grind(blueCard, blueCard, blueCard, blueCard)
            expect {
                bob.graveyard.size shouldBe 4
                bob.library.isEmpty()
                stack.isEmpty()
            }
        }
    }

    // CR 602.2b: another artifact, never itself
    @Test
    fun extruderNeedsAnotherArtifact() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", gear)
        alice.hand(extruder)
        alice.casts(extruder)
        playOut("bob")
        expect { bob.life shouldBe 18 }
        alice.activates(extruder)
        playOut(gear)
        expect {
            alice.graveyard has gear
            "Golem Token".power shouldBe 3
            "Golem Token".colors shouldBe emptyList()
        }
    }

    @Test
    fun extruderAloneCannotBeActivated() = scenario {
        alice.battlefield("Mountain", "Mountain", extruder)
        assertFails { alice.activates(extruder) }
    }

    // CR 406.3, 603.7c, 400.3: nobody sees the exiled cards; at the next end step each player discards the new hand and gets back their own cards; a
    // player with no hand exiles nothing and still draws
    @Test
    fun jarGivesEachPlayerSevenCardsAndTheirHandBack() = scenario(players = 3) {
        alice.battlefield(jar)
        alice.hand(boar, queen)
        bob.hand(redCard)
        listOf(alice, bob, carol).forEach { it.libraryOf(10) }
        alice.activates(jar)
        playOut()
        expect {
            alice.graveyard has jar
            listOf(alice, bob, carol).map { it.hand.size } shouldBe listOf(7, 7, 7)
            listOf(alice, bob, carol).map { it.exile.size } shouldBe listOf(2, 1, 0)
        }
        listOf(boar, queen, redCard).map { card(it, zone = Zone.Exile) }.forEach { id ->
            assertTrue(state.objOrThrow(id).faceDown)
            listOf(alice, bob, carol).forEach { assertFalse(id in Host.visible(state, it.id), "${it.id} can't look at $id") }
        }
        advanceTo(TurnStep.End)
        playOut()
        expect {
            alice.hand.names.toSet() shouldBe setOf(boar, queen)
            bob.hand.names shouldBe listOf(redCard)
            carol.hand.size shouldBe 0
            listOf(alice, bob, carol).map { it.graveyard.names.count { n -> n == "Plains" } } shouldBe listOf(7, 7, 7)
            listOf(alice, bob, carol).map { it.exile.size } shouldBe listOf(0, 0, 0)
        }
    }

    // CR 603.7c: each ability returns only the cards it exiled: the first to resolve gives back a hand that the second discards
    @Test
    fun twoJarsEachReturnTheirOwnCards() = scenario {
        alice.battlefield(jar)
        alice.hand(boar)
        bob.battlefield(jar)
        alice.library(*Array(7) { blueCard }, *Array(7) { redCard })
        bob.libraryOf(14)
        alice.activates(jar)
        playOut()
        alice.passes()
        bob.activates(jar)
        playOut()
        advanceTo(TurnStep.End)
        playOut()
        // bob's trigger resolves first (CR 603.3b): the seven blue cards come back, and alice's trigger discards them and returns the boar
        expect {
            alice.hand.names shouldBe listOf(boar)
            alice.graveyard.names.count { it == blueCard } shouldBe 7
            alice.graveyard.names.count { it == redCard } shouldBe 7
        }
    }
}
