package arcanum.engine.sets.hou

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * HOU sweep: siblings of the set's engine and parser fixes. What was sacrificed, destroyed, exiled or returned is read as it last existed on the
 * battlefield, not as its card (CR 608.2h); only what was really destroyed or sacrificed counts "this way" (CR 701.8a, 701.21a); "that creature" is
 * the one just picked, not the permanent whose ability it is (CR 608.2c); loyalty and player counters that can't be put pay no cost (CR 118.3, 606.4);
 * trample over planeswalkers is found with trample (CR 702.19c).
 */
class HouSweepScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private val ox = Cards.invent("Housw Ox", "{1}{W}", "Creature — Ox", "", "2/4")
    private val elk = Cards.invent("Housw Elk", "{3}{G}", "Creature — Elk", "", "3/3")
    private val chief = Cards.invent("Housw Chief", "{2}{R}", "Legendary Creature — Goblin Warrior", "", "3/2")
    private val slay = Cards.invent("Housw Slay", "{0}", "Instant", "Destroy target creature.")
    private val quiet = Cards.invent("Housw Quiet Earth", "{1}{W}", "Enchantment", "If a card would be put into a graveyard from anywhere, exile it instead.")
    private val barren = Cards.invent("Housw Barrenness", "{2}{W}", "Enchantment",
        "Players can't get counters.\nCounters can't be put on artifacts, creatures, enchantments, or lands.")

    // ---- As it last existed (CR 608.2h)

    private val borrowed = Cards.invent("Housw Borrowed Might", "{0}", "Instant", "Untap target creature you don't control and gain control of it. It gains " +
        "haste until end of turn. At the beginning of the next end step, sacrifice it. If you do, you gain life equal to its toughness.")
    private val overgrowth = Cards.invent("Housw Overgrowth", "{2}{G}", "Enchantment", "Creatures you control are Forest lands in addition to their other types.")
    private val furnace = Cards.invent("Housw Furnace", "{2}{G}", "Enchantment", "Creatures you control are artifacts in addition to their other types.")
    private val reshaping = Cards.invent("Housw Reshaping", "{X}", "Sorcery", "Sacrifice X lands. For each land sacrificed this way, draw a card. " +
        "You may play X additional lands this turn. Lands you control enter tapped this turn.")
    private val eclipse = Cards.invent("Housw Eclipse", "{X}", "Sorcery", "Destroy up to X target artifacts. If X is 5 or more, for each artifact destroyed " +
        "this way, create a token that's a copy of it. Those tokens gain haste. Exile them at the beginning of the next end step.")
    private val smelt = Cards.invent("Housw Smelt", "{0}", "Sorcery", "Destroy target artifact. Create a token that's a copy of it.")
    private val spiriting = Cards.invent("Housw Spiriting", "{0}", "Sorcery", "Exile target creature. Create a token that's a copy of it.")
    private val sire = Cards.invent("Housw Sire", "{3}{B}{R}{G}", "Creature — Dragon", "Whenever this creature attacks, for each player, choose target " +
        "permanent that player controls. Those players sacrifice those permanents. Each player who sacrificed a permanent this way reveals the top card " +
        "of their library, then puts it onto the battlefield if it's a permanent card.", "6/6")

    // CR 608.2h: the toughness of the creature as it was sacrificed, its counters included
    @Test
    fun theToughnessOfTheSacrificedCreatureIsAsItLastWas() = scenario {
        alice.hand(borrowed)
        bob.battlefield(ox, counters = listOf(p1p1 to 2))
        alice.casts(borrowed, target = ox)
        resolveAll()
        advanceTo(TurnStep.End)
        playOut()
        expect {
            bob.graveyard has ox
            alice.life shouldBe 26
        }
    }

    // CR 608.2h: the sacrificed creature was a land, though its card isn't one
    @Test
    fun aCreatureThatWasALandIsALandSacrificedThisWay() = scenario {
        alice.battlefield(overgrowth, ox, "Forest")
        alice.hand(reshaping)
        alice.library(elk, elk)
        alice.casts(reshaping, x = 1, paying = listOf("Forest"))
        playOut(ox)
        expect {
            alice.graveyard has ox
            alice.hand has elk
        }
    }

    // CR 608.2h: the destroyed creature was an artifact, though its card isn't one
    @Test
    fun aCreatureThatWasAnArtifactIsAnArtifactDestroyedThisWay() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(eclipse)
        bob.battlefield(furnace, ox)
        alice.casts(eclipse, x = 5, targets = listOf(ox))
        resolveAll()
        expect { bob.graveyard has ox }
        assertEquals(1, state.battlefield.count { id -> state.obj(id)!!.token && view()[id]!!.characteristics!!.name == ox })
    }

    // CR 608.2h, 707.2: the token copies the permanent as it last was, here itself a copy, not its card
    @Test
    fun aTokenCopiesTheRemovedPermanentAsItWas() {
        for (spell in listOf(smelt, spiriting)) scenario {
            alice.hand(spell)
            alice.battlefield(elk)
            bob.battlefield(furnace, ox)
            effect(bob, Mechanic.CopyOf(Objects.Bound("model")), on = listOf(ox), names = mapOf("model" to elk))
            alice.casts(spell, target = ox)
            resolveAll()
            assertEquals(listOf<String?>(elk), state.battlefield.filter { state.obj(it)!!.token }.map { view()[it]!!.characteristics!!.name }, spell)
        }
    }

    // CR 608.2h, 701.21a: Bob controlled and sacrificed Carol's creature, so he reveals, not Carol, its owner
    @Test
    fun whoSacrificedAPermanentIsItsLastController() = scenario(players = 3) {
        alice.battlefield(sire, "Forest")
        carol.battlefield(ox)
        alice.library("Plains")
        bob.library("Swamp")
        carol.library("Island")
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(ox), duration = Duration.Indefinitely)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(sire, defender = "bob")
        playOut("Forest", ox)
        expect {
            carol.graveyard has ox
            alice.battlefield has "Plains"
            bob.battlefield has "Swamp"
            carol.battlefield.isEmpty()
        }
    }

    // ---- Only what was really destroyed or sacrificed (CR 701.8a, 701.21a)

    private val smasher = Cards.invent("Housw Smasher", "{0}", "Artifact Creature — Construct", "When this creature enters, for each player, destroy up to one " +
        "nonbasic land that player controls. For each land destroyed this way, its controller may search their library for a basic land card, put it onto the " +
        "battlefield tapped, then shuffle.", "4/4")
    private val keep = Cards.invent("Housw Keep", null, "Land", "Indestructible\n{T}: Add {C}.")
    private val hovel = Cards.invent("Housw Hovel", null, "Land", "{T}: Add {C}.")
    private val vulture = Cards.invent("Housw Vulture", "{0}", "Creature — Bird", "When this creature enters, each opponent sacrifices a creature of their " +
        "choice. Create a Food token for each creature sacrificed this way.", "3/3")
    private val warden = Cards.invent("Housw Wardstone", "{2}{W}", "Enchantment", "Spells and abilities your opponents control can't cause you to sacrifice permanents.")

    // CR 701.8a, 702.12b: an indestructible land isn't destroyed, so Bob searches for nothing; Carol does
    @Test
    fun anIndestructibleLandWasNotDestroyedThisWay() = scenario(players = 3) {
        alice.hand(smasher)
        bob.battlefield(keep)
        carol.battlefield(hovel)
        bob.library("Forest")
        carol.library("Island")
        alice.casts(smasher)
        playOut(keep, hovel, "Forest", "Island")
        expect {
            bob.battlefield has keep
            bob.battlefield lacks "Forest"
            carol.battlefield has "Island"
        }
    }

    // CR 101.2, 701.21a: Bob sacrifices nothing, so only Carol's creature makes a Food
    @Test
    fun aCreatureThatCouldntBeSacrificedMakesNoFood() = scenario(players = 3) {
        alice.hand(vulture)
        bob.battlefield(warden, ox)
        carol.battlefield(elk)
        alice.casts(vulture)
        playOut(ox, elk)
        expect {
            bob.battlefield has ox
            carol.graveyard has elk
        }
        assertEquals(1, tokens("Food Token").size + tokens("Food").size)
    }

    // CR 614.6: a card exiled instead wasn't put into a graveyard this way
    private val wrong = Cards.invent("Housw Wrong Way Home", "{0}", "Sorcery", "Destroy target creature. If a creature card is put into a graveyard this way, " +
        "return it to the battlefield under your control. Sacrifice it at the beginning of your next end step.")

    @Test
    fun aDestroyedCreatureExiledInsteadDoesntComeBack() {
        for ((enchantment, back) in listOf(quiet to false, "Forest" to true)) scenario {
            alice.battlefield(enchantment)
            alice.hand(wrong)
            bob.battlefield(ox)
            alice.casts(wrong, target = ox)
            resolveAll()
            expect { if (back) alice.battlefield has ox else bob.exile has ox }
        }
    }

    // CR 400.7j: a discarded card is found in exile, the public zone it was put into instead
    private val roots = Cards.invent("Housw Uprooting", "{0}", "Sorcery",
        "Target player discards two cards. Put up to one land card discarded this way onto the battlefield tapped under your control.")

    @Test
    fun aDiscardedCardIsFoundInExile() = scenario {
        alice.battlefield(quiet)
        alice.hand(roots)
        bob.hand("Forest", ox)
        alice.casts(roots, target = "bob")
        playOut("Forest", ox)
        expect {
            alice.battlefield has "Forest"
            bob.exile has ox
        }
    }

    // CR 119.3, 614.1a: the life really lost, each opponent's doubled
    private val leech = Cards.invent("Housw Leeching", "{0}", "Sorcery", "Each opponent loses 3 life. You gain life equal to the life lost this way.")
    private val deepWounds = Cards.invent("Housw Deep Wounds", "{2}{B}", "Enchantment", "If an opponent would lose life, they lose twice that much life instead.")

    @Test
    fun theLifeLostThisWayIsWhatWasReallyLost() = scenario(players = 3) {
        alice.battlefield(deepWounds)
        alice.hand(leech)
        alice.casts(leech)
        resolveAll()
        expect {
            bob.life shouldBe 14
            carol.life shouldBe 14
            alice.life shouldBe 32
        }
    }

    // CR 615.1a, 702.16e: a creature the damage was prevented to wasn't dealt damage this way: it dies as usual
    private val cinders = Cards.invent("Housw Cinders", "{R}", "Sorcery",
        "Housw Cinders deals 1 damage to each creature. If a creature dealt damage this way would die this turn, exile it instead.")
    private val salamander = Cards.invent("Housw Salamander", "{1}{W}", "Creature — Salamander", "Protection from red", "2/2")

    @Test
    fun aCreatureWhoseDamageWasPreventedIsntExiled() = scenario {
        alice.battlefield("Mountain")
        alice.hand(cinders)
        bob.battlefield(salamander, elk)
        bob.hand(slay)
        alice.casts(cinders)
        resolveAll()
        change(arcanum.engine.change.Changes.counters(state, target(salamander), CounterKind.PowerToughness(-1, -1), 2))
        change(arcanum.engine.change.Changes.counters(state, target(elk), CounterKind.PowerToughness(-1, -1), 2))
        settle()
        expect {
            bob.graveyard has salamander
            bob.exile has elk
        }
    }

    // ---- "That creature" is the one just picked (CR 608.2c)

    private val doom = Cards.invent("Housw Maw", "{4}{B}", "Creature — Horror", "At the beginning of your upkeep, sacrifice a creature. You gain life equal to that creature's toughness.", "8/8")
    private val herald = Cards.invent("Housw Herald", "{0}", "Creature — Human", "When this creature enters, target opponent sacrifices a creature of their choice. " +
        "If that creature was legendary, draw a card.", "2/2")
    private val shaper = Cards.invent("Housw Shaper", "{0}", "Creature — Shapeshifter", "When this creature enters, you may sacrifice another creature. If you do, " +
        "create a token that's a copy of that creature.", "2/2")

    @Test
    fun theLifeIsTheSacrificedCreaturesToughness() = scenario {
        alice.battlefield(doom, ox)
        beginStep(TurnStep.Upkeep, alice)
        playOut(ox)
        expect {
            alice.graveyard has ox
            alice.life shouldBe 24
        }
    }

    @Test
    fun thatCreatureIsTheOneSacrificedNotTheOneEntering() {
        for ((victim, hand) in listOf(chief to 1, ox to 0)) scenario {
            alice.hand(herald)
            alice.library("Forest")
            bob.battlefield(victim)
            alice.casts(herald)
            playOut(victim)
            assertEquals(hand, state.player(alice.id).hand.size, "drawn for $victim")
        }
    }

    @Test
    fun theTokenIsACopyOfTheSacrificedCreature() = scenario {
        alice.hand(shaper)
        alice.battlefield(ox)
        alice.casts(shaper)
        playOut(ox)
        assertEquals(listOf<String?>(ox), state.battlefield.filter { state.obj(it)!!.token }.map { view()[it]!!.characteristics!!.name })
    }

    // ---- Costs that put counters where they can't be put (CR 118.3)

    private val envoy = Cards.invent("Housw Envoy", "{3}", "Planeswalker — Envoy", "[+1]: You gain 2 life.\n[−1]: Draw a card.", loyalty = "4")
    private val addict = Cards.invent("Housw Addict", "{1}{B}", "Creature — Human", "Get two poison counters: Draw a card.", "1/1")
    private val spiny = Cards.invent("Housw Spiny Toad", "{1}{G}", "Creature — Frog", "Ward—Get two poison counters.", "2/2")

    private fun Scenario.animatedEnvoy() = effect(alice, Mechanic.SetTypes(add = listOf(CardType.Creature)),
        Mechanic.SetPowerToughness(Value.Fixed(4), Value.Fixed(4)), on = listOf(envoy))

    // CR 606.4, 118.3: no loyalty counter can be put on a planeswalker that is a creature, so its +1 can't be paid; removing one can
    @Test
    fun aLoyaltyCostThatPutsCountersNeedsThemToBePut() = scenario {
        alice.battlefield(barren, envoy, counters = listOf(CounterKind.Loyalty to 4))
        alice.library("Forest")
        animatedEnvoy()
        assertFailsWith<IllegalArgumentException> { alice.activates(envoy, ability = 0) }
        alice.activates(envoy, ability = 1)
        resolveAll()
        expect { alice.hand has "Forest" }
    }

    @Test
    fun aPlaneswalkerThatIsNoCreatureStillPaysItsLoyalty() = scenario {
        alice.battlefield(barren, envoy, counters = listOf(CounterKind.Loyalty to 4))
        alice.activates(envoy, ability = 0)
        resolveAll()
        expect { alice.life shouldBe 22 }
    }

    // CR 118.3, 122.1: a player who can't get counters can't get them as a cost, activating or for ward
    @Test
    fun poisonCountersThatCantBeGottenPayNoCost() {
        scenario {
            alice.battlefield(barren, addict)
            alice.library("Forest")
            assertFailsWith<IllegalArgumentException> { alice.activates(addict) }
        }
        for ((enchantment, dies) in listOf(barren to false, "Forest" to true)) scenario {
            alice.battlefield(enchantment)
            alice.hand(slay)
            bob.battlefield(spiny)
            alice.casts(slay, target = spiny)
            playOut()
            expect { if (dies) bob.graveyard has spiny else bob.battlefield has spiny }
        }
    }

    // ---- Who puts the counters (CR 122.6, 701.68a)

    private val rot = Cards.invent("Housw Rot", "{0}", "Sorcery", "Target opponent blights 2.")
    private val swarm = Cards.invent("Housw Swarm", "{2}{B}", "Enchantment", "Whenever you put one or more -1/-1 counters on a creature, draw a card.")

    @Test
    fun theBlightingPlayerPutsTheCounters() = scenario {
        alice.battlefield(swarm)
        bob.battlefield(swarm, ox)
        alice.library("Forest")
        bob.library("Island")
        alice.hand(rot)
        alice.casts(rot, target = "bob")
        playOut(ox)
        expect {
            bob.hand has "Island"
            alice.hand.isEmpty()
        }
    }

    // ---- Variants of a keyword (CR 702.11d, 702.19c)

    private val blade = Cards.invent("Housw Blade of Virtue", "{0}", "Artifact — Equipment", "Whenever equipped creature dies, exile it.\nEquipped creature " +
        "gets +2/+0.\nAs long as a card exiled with Housw Blade of Virtue has flying, equipped creature has flying. The same is true for first strike, " +
        "double strike, deathtouch, haste, hexproof, indestructible, lifelink, menace, protection, reach, trample, and vigilance.\nEquip {0}")
    private val stomper = Cards.invent("Housw Stomper", "{2}{R}", "Creature — Giant", "Trample over planeswalkers\nHexproof from white", "4/4")

    @Test
    fun theEquippedCreatureHasTheVariantsOfTheExiledCard() = scenario {
        alice.battlefield(blade, stomper, ox)
        alice.hand(slay)
        attach(blade, stomper)
        alice.casts(slay, target = stomper)
        resolveAll()
        alice.activates(blade, target = ox)
        resolveAll()
        expect {
            alice.exile has stomper
            ox hasKeyword Keyword.TrampleOverPlaneswalkers
            ox hasKeyword Keyword.Hexproof
        }
    }
}
