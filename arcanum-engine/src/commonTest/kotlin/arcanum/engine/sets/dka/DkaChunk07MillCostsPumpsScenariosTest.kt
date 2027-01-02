package arcanum.engine.sets.dka

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.RandomKind
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ogw.castable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DKA chunk 07: milling, lands with a second ability, additional costs, and effects until end of turn. */
class DkaChunk07MillCostsPumpsScenariosTest {
    private val colossus = Cards.invent("Gravewright's Colossus", "{4}{U}{U}", "Creature — Zombie Horror", """
        When this creature enters, target player mills five cards.
        Undying
    """, "5/5")
    private val wisp = Cards.invent("Keening Wisp", "{1}{U}", "Creature — Spirit", """
        Flying
        Whenever this creature deals combat damage to a player, that player mills two cards.
    """, "1/1")
    private val rinse = Cards.invent("Mind Rinse", "{U}", "Instant", """
        Target player mills two cards.
        Draw a card.
    """)
    private val thicket = Cards.invent("Gallows Thicket", null, "Land", """
        {T}: Add {C}.
        {2}{B}{G}, {T}, Sacrifice a creature: Draw a card.
    """)
    private val fen = Cards.invent("Mourning Fen", null, "Land", """
        {T}: Add {C}.
        {3}, {T}, Sacrifice this land: Return a creature card at random from your graveyard to your hand.
    """)
    private val crypt = Cards.invent("Crypt of the Seraph", null, "Land", """
        {T}: Add {C}.
        {2}{W}{B}, {T}: Creatures you control gain deathtouch and lifelink until end of turn.
    """)
    private val castDown = Cards.invent("Cast Down the Fallen", "{1}{R}", "Instant", """
        As an additional cost to cast this spell, sacrifice a creature.
        Cast Down the Fallen deals damage equal to the sacrificed creature's power to any target.
    """)
    private val stitchwork = Cards.invent("Neckless Stitchwork", "{2}{U}", "Creature — Zombie Warrior", """
        As an additional cost to cast this spell, exile a creature card from your graveyard.
        This creature enters tapped.
    """, "3/6")
    private val brace = Cards.invent("Brace the Gates", "{2}{W}", "Instant", "Creatures you control get +0/+4 until end of turn.")
    private val charmer = Cards.invent("Charmer of Crowds", "{3}{U}{U}", "Creature — Human Wizard",
        "{T}: Gain control of target creature with power less than or equal to the number of creatures you control.", "1/1")
    private val leader = Cards.invent("Thornpack Leader", "{3}{G}", "Creature — Wolf", """
        Flash
        When this creature enters, target creature gets +2/+2 until end of turn.
    """, "3/3")
    private val countess = Cards.invent("Emberwrath Countess", "{2}{B}{R}", "Creature — Vampire Noble", """
        Flying, haste
        Sacrifice a creature: This creature gains indestructible until end of turn. If the sacrificed creature was a Human, put a +1/+1 counter on this creature.
    """, "4/1")
    private val inquisitor = Cards.invent("Emberwrath Inquisitor", "{2}{B}", "Creature — Vampire",
        "Sacrifice a creature: This creature gains flying until end of turn. If the sacrificed creature was a Human, put a +1/+1 counter on this creature.", "2/1")
    private val bonehurler = Cards.invent("Fenbog Bonehurler", "{4}{B}", "Creature — Zombie",
        "When this creature enters, target creature gets -2/-2 until end of turn.", "2/2")
    private val warmarshal = Cards.invent("Crimson Warmarshal", "{5}{R}", "Creature — Vampire Warrior", """
        Haste
        When this creature enters, up to two target creatures can't block this turn.
    """, "4/4")
    private val wyrm = Cards.invent("Moonscale Wyrm", "{3}{R}{R}{R}", "Creature — Dragon", """
        Flying
        {R}: Each creature you control gets +1/+0 until end of turn.
    """, "5/5")
    private val malice = Cards.invent("Restless Malice", "{B}", "Instant", "Target creature gains undying until end of turn.")

    private val bear = Cards.invent("Dka07 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Dka07 Ox", "{3}{G}", "Creature — Ox", "", "2/4")
    private val elk = Cards.invent("Dka07 Elk", "{3}{G}", "Creature — Elk", "", "3/3")
    private val villager = Cards.invent("Dka07 Villager", "{W}", "Creature — Human Peasant", "", "1/1")
    private val cub = Cards.invent("Dka07 Cub", "{G}", "Creature — Wolf", "Undying", "1/1")
    private val latecomer = Cards.invent("Dka07 Latecomer", "{0}", "Creature — Spirit", "", "1/1")
    private val slay = Cards.invent("Dka07 Slay", "{0}", "Instant", "Destroy target creature.")
    private val muster = Cards.invent("Dka07 Muster", "{0}", "Sorcery", "Create a 1/1 white Soldier creature token.")

    private val plus = CounterKind.PowerToughness(1, 1)

    private fun Scenario.lives() = players.map { it.life }

    /** [player] attacks with [names], and everyone passes on until the blocks are declared. */
    private fun Scenario.attackToBlocks(player: ScenarioPlayer, vararg names: String) {
        advanceTo(TurnStep.DeclareAttackers)
        player.attacks(*names)
        resolveAll()
        allPass()
        assertEquals(TurnStep.DeclareBlockers, state.turn.step)
    }

    // ---- Mill

    // CR 701.17b: a shorter library is milled whole; CR 702.93a, 603.6a: returned by undying, it enters again and mills again
    @Test
    fun theColossusMillsAgainWhenItReturns() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(colossus, slay)
        bob.library("Forest", "Forest", "Forest")
        carol.library("Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.casts(colossus)
        resolveAll()
        assertEquals(3, decision<Decision.Targets>().options.size)
        targets("bob")
        resolveAll()
        expect {
            bob.library.isEmpty()
            bob.graveyard.size shouldBe 3
        }
        alice.casts(slay, target = colossus)
        resolveAll()
        targets("carol")
        resolveAll()
        expect {
            colossus.counters(plus) shouldBe 1
            carol.library.size shouldBe 1
            carol.graveyard.size shouldBe 5
        }
    }

    // CR 510.3a: the player dealt the damage mills, not another opponent
    @Test
    fun theWispMillsThePlayerItHit() = scenario(players = 3) {
        alice.battlefield(wisp)
        bob.library("Forest", "Forest", "Forest")
        carol.library("Forest", "Forest", "Forest")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(wisp, defender = "carol")
        advanceTo(TurnStep.PostcombatMain)
        expect {
            lives() shouldBe listOf(20, 20, 19)
            carol.graveyard.size shouldBe 2
            carol.library.size shouldBe 1
            bob.library.size shouldBe 3
        }
    }

    // CR 608.2c: in the order written, so the card drawn is the third from the top
    @Test
    fun youDrawBelowWhatYouMilled() = scenario {
        alice.battlefield("Island")
        alice.hand(rinse)
        alice.library("Plains", "Swamp", "Forest", "Mountain")
        alice.casts(rinse, target = "alice")
        resolveAll()
        expect {
            alice.graveyard has "Plains"
            alice.graveyard has "Swamp"
            alice.hand has "Forest"
            alice.library.size shouldBe 1
        }
    }

    // ---- Lands with a second ability

    // CR 602.2b, 601.2h
    @Test
    fun theThicketTurnsACreatureIntoACard() = scenario {
        alice.battlefield(thicket, "Swamp", "Forest", "Mountain", "Plains", bear, ox)
        alice.library("Island", "Island")
        alice.activates(thicket, ability = 1, choosing = listOf(bear))
        resolveAll()
        expect {
            alice.graveyard has bear
            alice.battlefield has ox
            alice.hand has "Island"
            thicket.tapped shouldBe true
        }
    }

    // CR 118.3: tapped for its own cost, it can't also be tapped for the mana
    @Test
    fun aLandDoesNotPayForItsOwnAbility() = scenario {
        alice.battlefield(crypt, "Plains", "Swamp", "Forest", bear)
        alice.activates(crypt, ability = 1)
        expect { decision<Decision.ManaPayment>().suggestion shouldBe emptyList() }
    }

    // CR 608.2c, 608.2h: one of the creature cards there as it resolves, the one that died in response too; no other card
    @Test
    fun theFenReturnsACreatureCardAtRandom() = scenario {
        alice.battlefield(fen, "Forest", "Forest", "Forest", ox)
        alice.graveyard(bear, rinse)
        alice.hand(slay)
        random({ kind ->
            val among = (kind as RandomKind.Objects).among
            assertEquals(setOf(card(bear), card(ox)), among.toSet())
            Answer.RandomObjects(listOf(card(ox)))
        })
        alice.activates(fen, ability = 1)
        alice.casts(slay, target = ox)
        resolveAll()
        expect {
            alice.hand has ox
            alice.graveyard has bear
            alice.graveyard has rinse
            alice.graveyard has fen
        }
    }

    // CR 609.3: with no creature card there, nothing is returned
    @Test
    fun theFenFindsNoCreatureCard() = scenario {
        alice.battlefield(fen, "Forest", "Forest", "Forest")
        alice.graveyard(rinse)
        bob.graveyard(bear)
        alice.activates(fen, ability = 1)
        resolveAll()
        assertNull(pending)
        expect {
            alice.hand.isEmpty()
            alice.graveyard has rinse
            bob.graveyard has bear
        }
    }

    // CR 611.2c: the creatures you control as it resolves; CR 702.2b, 702.15b: 2 damage destroys the Ox and gains 2 life
    @Test
    fun theCryptArmsTheCreaturesYouHave() = scenario {
        alice.battlefield(crypt, "Plains", "Swamp", "Forest", "Forest", bear)
        alice.hand(latecomer)
        bob.battlefield(ox)
        alice.activates(crypt, ability = 1)
        resolveAll()
        alice.casts(latecomer)
        resolveAll()
        expect {
            bear hasKeyword Keyword.Deathtouch.kind
            bear hasKeyword Keyword.Lifelink.kind
            latecomer lacksKeyword Keyword.Deathtouch.kind
            latecomer lacksKeyword Keyword.Lifelink.kind
            ox lacksKeyword Keyword.Deathtouch.kind
        }
        attackToBlocks(alice, bear)
        bob.blocks(ox to bear)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.graveyard has ox
            lives() shouldBe listOf(22, 20)
        }
    }

    // ---- Additional costs

    // CR 118.8, 601.2h: without a creature to sacrifice it can't be cast
    @Test
    fun castDownNeedsACreature() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(castDown, latecomer)
        bob.battlefield(bear)
        assertTrue(castDown !in castable())
        alice.casts(latecomer)
        resolveAll()
        assertTrue(castDown in castable())
    }

    // CR 603.3b: undying returns the sacrificed creature first; CR 400.7, 608.2h: the damage is its power as it was sacrificed (1), not the returned one's (2)
    @Test
    fun aCreatureThatReturnedIsNotTheOneSacrificed() = scenario {
        alice.battlefield("Mountain", "Mountain", cub, ox)
        alice.hand(castDown)
        alice.casts(castDown, target = "bob", choosing = listOf(cub))
        resolveAll()
        expect {
            cub.power shouldBe 2
            lives() shouldBe listOf(20, 19)
        }
    }

    // CR 118.8: a creature card from your own graveyard; CR 614.1d
    @Test
    fun theStitchworkEntersTapped() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.graveyard(bear, ox)
        alice.hand(stitchwork)
        alice.casts(stitchwork, choosing = listOf(bear))
        resolveAll()
        expect {
            stitchwork.tapped shouldBe true
            alice.exile has bear
            alice.graveyard has ox
        }
    }

    // CR 601.2h
    @Test
    fun theStitchworkNeedsACreatureCardOfYourOwn() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.graveyard(slay)
        alice.hand(stitchwork, rinse)
        bob.graveyard(bear)
        assertTrue(rinse in castable())
        assertTrue(stitchwork !in castable())
    }

    // ---- Effects on creatures

    // CR 611.2c
    @Test
    fun theGatesAreBracedForThoseThere() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", bear)
        alice.hand(brace, latecomer)
        bob.battlefield(ox)
        alice.casts(brace)
        resolveAll()
        alice.casts(latecomer)
        resolveAll()
        expect {
            bear.power shouldBe 2
            bear.toughness shouldBe 6
            latecomer.toughness shouldBe 1
            ox.toughness shouldBe 4
        }
    }

    // CR 611.2c: each activation takes the creatures there as it resolves
    @Test
    fun theWyrmPumpsEveryCreatureEachTime() = scenario {
        alice.battlefield(wyrm, bear, "Mountain", "Mountain")
        alice.hand(latecomer)
        bob.battlefield(ox)
        alice.activates(wyrm)
        resolveAll()
        alice.casts(latecomer)
        resolveAll()
        alice.activates(wyrm)
        resolveAll()
        expect {
            wyrm.power shouldBe 7
            wyrm.toughness shouldBe 5
            bear.power shouldBe 4
            latecomer.power shouldBe 2
            ox.power shouldBe 2
        }
    }

    // CR 115.1, 601.2c: two creatures, so power 2 or less; CR 611.2a: the control outlasts the Charmer
    @Test
    fun theCharmerKeepsWhatItTook() = scenario {
        alice.battlefield(charmer, bear)
        alice.hand(slay)
        bob.battlefield(ox, elk)
        alice.activates(charmer)
        assertEquals(setOf(target(charmer), target(bear), target(ox)), decision<Decision.Targets>().options.toSet())
        targets(ox)
        resolveAll()
        expect {
            ox.controller shouldBe alice.id
            charmer.tapped shouldBe true
        }
        alice.casts(slay, target = charmer)
        resolveAll()
        expect {
            alice.graveyard has charmer
            ox.controller shouldBe alice.id
        }
    }

    // CR 608.2b: with one creature left, a creature with power 2 is no longer a legal target
    @Test
    fun theCharmerCountsAgainAsItResolves() = scenario {
        alice.battlefield(charmer, bear)
        bob.battlefield(ox)
        bob.hand(slay)
        alice.activates(charmer, target = ox)
        alice.passes()
        bob.casts(slay, target = bear)
        resolveAll()
        expect {
            alice.graveyard has bear
            ox.controller shouldBe bob.id
        }
    }

    // CR 702.8a: cast after blocks in another player's turn; CR 510.1, 704.5g: the 4/4 Bear kills the Elk and survives
    @Test
    fun theLeaderComesToABlockersHelp() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield("Forest", "Forest", "Forest", "Forest", bear)
        alice.hand(leader)
        bob.battlefield(elk)
        attackToBlocks(bob, elk)
        alice.blocks(bear to elk)
        bob.passes()
        alice.casts(leader)
        resolveAll()
        targets(bear)
        resolveAll()
        expect {
            bear.power shouldBe 4
            bear.toughness shouldBe 4
            leader.power shouldBe 3
        }
        advanceTo(TurnStep.PostcombatMain)
        expect {
            alice.battlefield has bear
            bob.graveyard has elk
        }
    }

    // CR 702.12b: indestructible in response, it isn't destroyed; CR 608.2h: a counter for a Human only
    @Test
    fun theCountessSavesHerself() = scenario {
        alice.battlefield(countess, villager, bear)
        bob.hand(slay)
        alice.passes()
        bob.casts(slay, target = countess)
        bob.passes()
        alice.activates(countess, choosing = listOf(villager))
        resolveAll()
        expect {
            alice.battlefield has countess
            countess hasKeyword Keyword.Indestructible.kind
            countess.counters(plus) shouldBe 1
            alice.graveyard has villager
        }
        alice.activates(countess, choosing = listOf(bear))
        resolveAll()
        expect {
            alice.graveyard has bear
            countess.counters(plus) shouldBe 1
        }
    }

    // CR 113.7a, 400.7: sacrificed to its own ability, it is gone as the ability resolves
    @Test
    fun theCountessMayBeTheOneSacrificed() = scenario {
        alice.battlefield(countess, villager)
        alice.activates(countess, choosing = listOf(countess))
        resolveAll()
        assertNull(pending)
        expect {
            alice.graveyard has countess
            alice.battlefield has villager
        }
    }

    // CR 608.2h
    @Test
    fun theInquisitorGrowsOnlyOnHumans() = scenario {
        alice.battlefield(inquisitor, villager, bear)
        alice.activates(inquisitor, choosing = listOf(bear))
        resolveAll()
        expect {
            inquisitor hasKeyword Keyword.Flying.kind
            inquisitor.counters(plus) shouldBe 0
        }
        alice.activates(inquisitor, choosing = listOf(villager))
        resolveAll()
        expect {
            inquisitor.counters(plus) shouldBe 1
            inquisitor.power shouldBe 3
        }
    }

    // CR 704.5f
    @Test
    fun theBonehurlerKillsASmallCreature() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(bonehurler)
        bob.battlefield(bear, ox)
        alice.casts(bonehurler)
        resolveAll()
        targets(bear)
        resolveAll()
        expect {
            bob.graveyard has bear
            bob.battlefield has ox
            alice.battlefield has bonehurler
        }
    }

    // CR 603.3d, 601.2c: the target isn't optional, so alone on the battlefield it is its own
    @Test
    fun theBonehurlerAloneTargetsItself() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(bonehurler)
        alice.casts(bonehurler)
        resolveAll()
        assertNull(pending)
        expect { alice.graveyard has bonehurler }
    }

    // CR 509.1b; CR 702.10b: it attacks the turn it came
    @Test
    fun theWarmarshalClearsTwoBlockers() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(warmarshal)
        bob.battlefield(ox, elk, bear)
        alice.casts(warmarshal)
        resolveAll()
        assertEquals(2, decision<Decision.Targets>().max)
        targets(ox, elk)
        resolveAll()
        attackToBlocks(alice, warmarshal)
        assertFailsWith<IllegalArgumentException> { bob.blocks(ox to warmarshal) }
        assertFailsWith<IllegalArgumentException> { bob.blocks(elk to warmarshal) }
        bob.blocks(bear to warmarshal)
    }

    // CR 115.6: "up to two" may be none
    @Test
    fun theWarmarshalMayTargetNothing() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(warmarshal)
        bob.battlefield(ox)
        alice.casts(warmarshal)
        resolveAll()
        targets()
        resolveAll()
        attackToBlocks(alice, warmarshal)
        bob.blocks(ox to warmarshal)
    }

    // CR 702.93a; CR 400.7: the returned creature is a new object without the undying it was given
    @Test
    fun maliceBringsACreatureBackOnce() = scenario {
        alice.battlefield("Swamp", bear)
        alice.hand(malice, slay, slay)
        alice.casts(malice, target = bear)
        resolveAll()
        expect { bear hasKeyword Keyword.Undying.kind }
        alice.casts(slay, target = bear)
        resolveAll()
        expect {
            alice.battlefield has bear
            bear.counters(plus) shouldBe 1
            bear lacksKeyword Keyword.Undying.kind
        }
        alice.casts(slay, target = bear)
        resolveAll()
        expect { alice.graveyard has bear }
    }

    // CR 702.93a, 603.4: with a +1/+1 counter on it as it died, it stays in the graveyard
    @Test
    fun maliceDoesNotBringBackOneWithACounter() = scenario {
        alice.battlefield("Swamp")
        alice.battlefield(bear, counters = listOf(plus to 1))
        alice.hand(malice, slay)
        alice.casts(malice, target = bear)
        resolveAll()
        alice.casts(slay, target = bear)
        resolveAll()
        expect { alice.graveyard has bear }
    }

    // CR 111.7, 111.8: a token that left the battlefield can't come back
    @Test
    fun maliceDoesNotBringBackAToken() = scenario {
        alice.battlefield("Swamp")
        alice.hand(muster, malice, slay)
        alice.casts(muster)
        resolveAll()
        alice.casts(malice, target = "Soldier Token")
        resolveAll()
        alice.casts(slay, target = "Soldier Token")
        resolveAll()
        assertNull(pending)
        expect { alice.battlefield lacks "Soldier Token" }
    }
}
