package arcanum.engine.sets.bng

import arcanum.api.Ability
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.bng.BngPlain.balm
import arcanum.engine.sets.bng.BngPlain.bear
import arcanum.engine.sets.bng.BngPlain.goblin
import arcanum.engine.sets.bng.BngPlain.hawk
import arcanum.engine.sets.bng.BngPlain.jolt
import arcanum.engine.sets.bng.BngPlain.ogre
import arcanum.engine.sets.bng.BngPlain.ox
import arcanum.engine.sets.bng.BngPlain.slay
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Born of the Gods chunk 07 in play: what spells and abilities make of creatures for a while (CR 611.2). */
class BngChunk07ApplyScenariosTest {
    private val phalanx = Cards.invent("Phalanx of the Red Walls", "{3}{W}", "Creature — Human Soldier",
        "Vigilance\n{2}{R}: Creatures you control get +1/+0 until end of turn.", "3/3")
    private val guise = Cards.invent("Guise of the Hydra", "{G}", "Instant", "Target creature gets +X/+X until end of turn, where X is your devotion to " +
        "green. (Each {G} in the mana costs of permanents you control counts toward your devotion to green.)")
    private val blightwood = Cards.invent("Blightwood of the Marsh", "{2}{B}", "Creature — Zombie Treefolk",
        "Defender\n{B}, Tap another untapped creature you control: This creature gets +1/+1 until end of turn.", "0/5")
    private val mark = Cards.invent("Mark of the Cull", "{2}{G}", "Sorcery", "Target creature blocks this turn if able.")
    private val thumb = Cards.invent("Thumb to the Eye", "{B}", "Instant", "Target creature gets -1/-1 until end of turn. If it's a Cyclops, destroy it.")
    private val spider = Cards.invent("Tombpicker Spider", "{3}{G}", "Creature — Spider", "Reach\n{3}{B}: This creature gets +X/+X until end of turn, " +
        "where X is the number of creature cards in your graveyard. Activate only once each turn.", "2/4")
    private val prowess = Cards.invent("Prowess of the Huntress", "{4}{G}", "Sorcery", "Until end of turn, target creature gets +3/+3 and gains trample and " +
        "\"Whenever this creature deals combat damage to a player, draw that many cards.\"")
    private val kessa = Cards.invent("Kessa, the Rising Tide", "{2}{G}{U}", "Legendary Planeswalker — Kiora", """
        [+1]: Until your next turn, prevent all damage that would be dealt to and dealt by target permanent an opponent controls.
        [−1]: Draw a card. You may play an additional land this turn.
        [−5]: You get an emblem with "At the beginning of your end step, create a 9/9 blue Kraken creature token."
    """, loyalty = "2")
    private val volley = Cards.invent("Volley of Sparks", "{3}{R}", "Instant",
        "Until end of turn, creatures you control gain \"{T}: This creature deals 1 damage to any target.\"")
    private val mayhem = Cards.invent("Mayhem and Merriment", "{4}{G}", "Sorcery", "Up to two target creatures each get +4/+4 until end of turn.")
    private val ardor = Cards.invent("Ardor of Mortals", "{W}", "Instant",
        "Target creature gets +1/+1 and gains lifelink until end of turn. (Damage dealt by the creature also causes its controller to gain that much life.)")
    private val resolve = Cards.invent("Resolve of Mortals", "{1}{G}", "Instant",
        "Target creature gets +1/+1 and gains indestructible until end of turn. (Damage and effects that say \"destroy\" don't destroy it.)")
    private val helix = Cards.invent("Helix of Withdrawal", "{U}", "Instant",
        "Until end of turn, target creature gains \"{T}: Return target nonland permanent to its owner's hand.\"")

    private val twinbark = Cards.invent("Polisward Twinbark", "{G/W}{G/W}", "Creature — Treefolk", "", "1/3")
    private val cyclops = Cards.invent("Polisward Cyclops", "{4}{R}", "Creature — Cyclops", "", "5/5")
    private val shifter = Cards.invent("Polisward Shifter", "{2}{U}", "Creature — Shapeshifter", "Changeling", "3/3")
    private val wither = Cards.invent("Polisward Wither", "{1}{B}", "Instant", "Target creature gets -3/-3 until end of turn.")
    private val krakenToken = "Kraken Token"
    /** A planeswalker set up on the battlefield didn't enter, so it has only the loyalty given (CR 306.5b). */
    private val printedLoyalty = listOf(CounterKind.Loyalty to 2)

    private fun Scenario.casts(name: String, vararg on: String) {
        alice.castsWithoutCosts(name, targets = on.toList())
        playOut()
    }

    /** The names of the permanents the open target decision offers. */
    private fun Scenario.offered(): Set<String> = decision<Decision.Targets>().options.filterIsInstance<TargetRef.Object>()
        .map { view()[it.id]!!.characteristics!!.name!! }.toSet()

    // ---- Your creatures

    // CR 611.2c: the creatures she controls as it resolves, not one that enters later, nor Bob's
    @Test
    fun thePhalanxLeadsTheCreaturesThere() = scenario {
        alice.battlefield(phalanx, bear, "Mountain", "Mountain", "Mountain")
        bob.battlefield(ogre)
        alice.hand(ox)
        alice.activates(phalanx)
        playOut()
        casts(ox)
        expect {
            listOf(phalanx, bear, ox, ogre).map { it.power } shouldBe listOf(4, 3, 1, 4)
            bear.toughness shouldBe 2
        }
    }

    // CR 302.6, 611.2c, 514.2: each creature there got the ability, one that came this turn can't use it yet, one that comes later never had it
    @Test
    fun theVolleyArmsTheCreaturesThere() = scenario {
        alice.battlefield(bear)
        alice.battlefield(ox, sick = true)
        alice.hand(volley, hawk)
        bob.battlefield(ogre)
        casts(volley)
        casts(hawk)
        assertEquals(listOf<String?>(bear), activatable())
        expect {
            fun pings(name: String) = name.view.characteristics!!.abilities.any { it.ability is Ability.Activated }
            listOf(bear, ox, hawk, ogre).map { pings(it) } shouldBe listOf(true, true, false, false)
        }
        alice.activates(bear, target = bob.id.value)
        playOut()
        expect { bob.life shouldBe 19; bear.tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { ox.view.characteristics!!.abilities.isEmpty() shouldBe true }
    }

    // CR 118.3, 302.6, 701.26a: her own other untapped creatures, one that came this turn too (no {T} in the cost); not Bob's
    @Test
    fun theBlightwoodTapsItsControllersCreatures() = scenario {
        alice.battlefield(blightwood, hawk, "Swamp")
        alice.battlefield(ox, sick = true)
        alice.battlefield(bear, tapped = true)
        bob.battlefield(ogre)
        alice.activates(blightwood)
        assertEquals(setOf(hawk, ox), decision<Decision.ChooseObjects>().options.map { view()[it]!!.characteristics!!.name!! }.toSet())
        alice.chooses(ox)
        playOut()
        expect {
            ox.tapped shouldBe true
            ogre.tapped shouldBe false
            blightwood.tapped shouldBe false
            blightwood.power shouldBe 1
            blightwood.toughness shouldBe 6
        }
    }

    // CR 118.3: with only a tapped creature beside it, itself and Bob's creature don't pay
    @Test
    fun theBlightwoodNeedsAnotherUntappedCreature() = scenario {
        alice.battlefield(blightwood, "Swamp")
        alice.battlefield(bear, tapped = true)
        bob.battlefield(ogre)
        assertTrue(blightwood !in activatable())
    }

    // ---- X

    // CR 700.5, 107.4e: a hybrid symbol is green too; Bob's permanents don't count; CR 608.2h: counted once
    @Test
    fun theHydrasGuiseCountsDevotionOnce() = scenario {
        alice.battlefield(bear, twinbark)
        bob.battlefield(ox)
        alice.hand(guise, slay)
        casts(guise, bear)
        expect { bear.power shouldBe 5; bear.toughness shouldBe 5 }
        casts(slay, twinbark)
        expect { twinbark.zone shouldBe Zone.Graveyard; bear.power shouldBe 5 }
    }

    // CR 602.5b, 608.2h: creature cards of her graveyard as it resolves; once a turn, and again in the next one
    @Test
    fun theSpiderPicksOnceEachTurn() = scenario {
        alice.battlefield(spider, *Array(8) { "Swamp" })
        alice.library("Forest", "Forest")
        bob.library("Forest", "Forest")
        alice.graveyard(bear, ogre, balm)
        bob.graveyard(ox)
        alice.activates(spider)
        assertTrue(spider !in activatable())
        playOut()
        expect { spider.power shouldBe 4; spider.toughness shouldBe 6 }
        assertTrue(spider !in activatable())
        advanceTo(TurnStep.Upkeep, turn = 2)
        bob.passes()
        assertTrue(spider in activatable())
        expect { spider.power shouldBe 2 }
    }

    // ---- One target

    // CR 608.2c, 702.73a: a Cyclops is destroyed, a changeling is one; another only shrinks
    @Test
    fun aThumbedCyclopsIsDestroyed() = scenario {
        bob.battlefield(cyclops, shifter, ogre)
        alice.hand(thumb, thumb, thumb)
        listOf(cyclops, shifter, ogre).forEach { casts(thumb, it) }
        expect {
            cyclops.zone shouldBe Zone.Graveyard
            shifter.zone shouldBe Zone.Graveyard
            ogre.power shouldBe 3
            ogre.toughness shouldBe 3
        }
    }

    // CR 120.3f
    @Test
    fun ardorGainsLife() = scenario {
        alice.battlefield(bear)
        alice.hand(ardor)
        casts(ardor, bear)
        attacksUnblocked(bear)
        expect { bob.life shouldBe 17; alice.life shouldBe 23 }
    }

    // CR 702.12b, 704.5f: neither damage nor "destroy" takes it, toughness 0 does
    @Test
    fun resolveStopsOnlyDestruction() = scenario {
        alice.battlefield(bear)
        alice.hand(resolve)
        bob.hand(slay, jolt, jolt, wither)
        casts(resolve, bear)
        listOf(slay, jolt, jolt).forEach { bob.castsWithoutCosts(it, target = bear); playOut() }
        expect { bear.zone shouldBe Zone.Battlefield; bear.power shouldBe 3; bear hasKeyword Keyword.Indestructible }
        bob.castsWithoutCosts(wither, target = bear)
        playOut()
        expect { bear.zone shouldBe Zone.Graveyard }
    }

    // CR 115.1c, 400.3: any nonland permanent, itself too; it goes to its owner's hand
    @Test
    fun theHelixReturnsANonlandPermanent() = scenario {
        alice.battlefield(bear, "Island")
        alice.hand(helix)
        bob.battlefield(ogre, twinbark, "Forest")
        casts(helix, bear)
        alice.activates(bear)
        assertEquals(setOf(bear, ogre, twinbark), offered())
        targets(ogre)
        playOut()
        expect { bob.hand has ogre; bear.tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { bear.view.characteristics!!.abilities.isEmpty() shouldBe true }
    }

    // CR 115.6, 608.2b: none, one or two; with one target gone the other still grows
    @Test
    fun mayhemTakesUpToTwo() {
        scenario {
            alice.battlefield(bear, ox)
            alice.hand(mayhem)
            bob.hand(slay)
            alice.castsWithoutCosts(mayhem, targets = listOf(bear, ox))
            bob.castsWithoutCosts(slay, target = ox)
            playOut()
            expect { ox.zone shouldBe Zone.Graveyard; bear.power shouldBe 6; bear.toughness shouldBe 6 }
        }
        scenario {
            alice.battlefield(bear)
            alice.hand(mayhem)
            casts(mayhem)
            expect { alice.graveyard has mayhem; bear.power shouldBe 2 }
        }
    }

    // ---- Combat

    // CR 509.1c: attacked, Bob must block with it, whichever attacker; another creature needn't
    @Test
    fun theMarkedCreatureBlocks() = scenario {
        alice.battlefield(ogre, bear)
        bob.battlefield(ox, goblin)
        alice.hand(mark)
        casts(mark, ox)
        attacksToBlocks(alice, ogre, bear)
        assertFailsWith<IllegalArgumentException> { bob.blocks() }
        assertFailsWith<IllegalArgumentException> { bob.blocks(goblin to bear) }
        bob.blocks(ox to bear)
    }

    // CR 509.1a, 509.1c: Carol's marked creature can't block for Bob, who is attacked, and asks nothing of him
    @Test
    fun aMarkedCreatureOfAnotherPlayerDoesntBlock() = scenario(players = 3) {
        alice.battlefield(ogre)
        bob.battlefield(goblin)
        carol.battlefield(ox)
        alice.hand(mark)
        casts(mark, ox)
        attacksToBlocks(alice, ogre, defender = bob)
        bob.blocks()
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 16; carol.life shouldBe 20 }
    }

    // CR 510.3a, 702.19b: cards for the damage dealt to the player, not for what the blocker took
    @Test
    fun theHuntressDrawsForTheDamageToThePlayer() = scenario {
        alice.battlefield(bear)
        bob.battlefield(ox)
        alice.hand(prowess)
        alice.library(*Array(7) { "Plains" })
        casts(prowess, bear)
        expect { bear.power shouldBe 5; bear hasKeyword Keyword.Trample }
        attacksToBlocks(alice, bear)
        bob.blocks(ox to bear)
        playOutCombat()
        expect { ox.zone shouldBe Zone.Graveyard; bob.life shouldBe 16; alice.hand.size shouldBe 4 }
    }

    // ---- Kessa, the Rising Tide (Kiora, the Crashing Wave)

    // CR 115.1c, 615.1a: any opponent's permanent, lands too, never her own
    @Test
    fun kessaTargetsAnyOpponentsPermanent() = scenario(players = 3) {
        alice.battlefield(kessa, bear, "Island")
        bob.battlefield(ogre, "Mountain")
        carol.battlefield(hawk, "Plains")
        alice.activates(kessa)
        assertEquals(setOf(ogre, "Mountain", hawk, "Plains"), offered())
    }

    // CR 615.1a, 611.2a: damage to and by the target is prevented through Bob's turn, others' isn't; it ends as Alice's next turn begins
    @Test
    fun kessaCalmsAPermanentUntilHerNextTurn() = scenario {
        alice.battlefield(kessa, counters = printedLoyalty)
        alice.hand(jolt, jolt)
        bob.battlefield(bear, ox)
        listOf(alice, bob).forEach { it.library(*Array(4) { "Plains" }) }
        alice.activates(kessa, target = bear)
        playOut()
        expect { kessa.loyalty shouldBe 3 }
        casts(jolt, bear)
        expect { bear.zone shouldBe Zone.Battlefield; bear.view.obj?.damage shouldBe 0 }
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        bob.attacks(bear, ox)
        advanceTo(TurnStep.EndOfCombat, turn = 2)
        expect { alice.life shouldBe 19 }
        advanceTo(TurnStep.Upkeep, turn = 3)
        casts(jolt, bear)
        expect { bear.zone shouldBe Zone.Graveyard }
    }

    // CR 305.2: two lands this turn, no third
    @Test
    fun kessaAllowsAnotherLand() = scenario {
        alice.battlefield(kessa, counters = printedLoyalty)
        alice.hand("Forest", "Swamp")
        alice.library("Island", "Plains")
        alice.activates(kessa, ability = 1)
        playOut()
        expect { alice.hand has "Island"; kessa.loyalty shouldBe 1 }
        alice.plays("Forest")
        alice.plays("Swamp")
        assertFailsWith<IllegalArgumentException> { alice.plays("Island") }
    }

    // CR 114.2, 114.4, 109.5: the emblem works without Kessa, at the end of Alice's turns only
    @Test
    fun kessasEmblemBringsAKrakenEachOfHerTurns() = scenario {
        alice.battlefield(kessa, counters = listOf(CounterKind.Loyalty to 5))
        listOf(alice, bob).forEach { it.library(*Array(4) { "Plains" }) }
        alice.activates(kessa, ability = 2)
        playOut()
        expect { kessa.zone shouldBe Zone.Graveyard }
        val counts = (1..3).map { turn ->
            advanceTo(TurnStep.End, turn = turn)
            playOut()
            tokens(krakenToken).size
        }
        assertEquals(listOf(1, 1, 2), counts)
        expect { krakenToken.power shouldBe 9; krakenToken.toughness shouldBe 9 }
    }

    // ---- Driving

    private fun Scenario.attacksUnblocked(vararg names: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(*names)
        advanceTo(TurnStep.EndOfCombat)
    }

    private fun Scenario.playOutCombat() {
        var guard = 20
        while (state.turn.step != TurnStep.EndOfCombat && guard-- > 0) if (pending != null || state.stack.isNotEmpty()) playOut() else allPass()
    }
}
