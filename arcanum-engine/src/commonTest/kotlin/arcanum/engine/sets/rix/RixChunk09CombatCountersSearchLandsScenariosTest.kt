package arcanum.engine.sets.rix

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * The RIX chunk 09 and 10 cards in play: the invented names carry the oracle text of Relentless Raptor, Everdawn Champion, Deeproot
 * Elite, Elenda, the Dusk Rose, Huatli, Radiant Champion, Tetzimoc, Primal Death, Cinder Barrens (its five sister lands differ only in
 * colours), Oathsworn Vampire, the Forerunners of the Coalition, Empire, Heralds and Legion, Awakened Amalgam, Zacama, Primal Calamity
 * and Etali, Primal Storm. Jade Bearer and Sanguine Glorifier play as wordings other sets already play and are parser tests only.
 */
class RixChunk09CombatCountersSearchLandsScenariosTest {
    private val raptor = Cards.invent("Tireless Raptor", "{R}{W}", "Creature — Dinosaur", """
        Vigilance
        This creature attacks or blocks each combat if able.
    """, "3/3")
    private val champion = Cards.invent("Sunrise Champion", "{1}{W}{W}", "Creature — Human Soldier",
        "Prevent all combat damage that would be dealt to this creature.", "2/2")
    private val elite = Cards.invent("Tideroot Elite", "{1}{G}", "Creature — Merfolk Warrior",
        "Whenever another Merfolk you control enters, put a +1/+1 counter on target Merfolk you control.", "1/1")
    private val velanda = Cards.invent("Velanda, the Gloaming Rose", "{2}{W}{B}", "Legendary Creature — Vampire Knight", """
        Lifelink
        Whenever another creature dies, put a +1/+1 counter on Velanda, the Gloaming Rose.
        When Velanda, the Gloaming Rose dies, create X 1/1 white Vampire creature tokens with lifelink, where X is Velanda, the Gloaming Rose's power.
    """, "1/1")
    private val itzel = Cards.invent("Itzel, Shining Champion", "{2}{G}{W}", "Legendary Planeswalker — Huatli", """
        [+1]: Put a loyalty counter on Itzel, Shining Champion for each creature you control.
        [−1]: Target creature gets +X/+X until end of turn, where X is the number of creatures you control.
        [−8]: You get an emblem with "Whenever a creature you control enters, you may draw a card."
    """, loyalty = "3")
    private val tezcatl = Cards.invent("Tezcatl, Primeval Doom", "{4}{B}{B}", "Legendary Creature — Elder Dinosaur", """
        Deathtouch
        {B}, Reveal this card from your hand: Put a prey counter on target creature. Activate only during your turn.
        When Tezcatl, Primeval Doom enters, destroy each creature your opponents control with a prey counter on it.
    """, "6/6")
    private val barrens = Cards.invent("Sootfall Barrens", null, "Land", """
        This land enters tapped.
        {T}: Add {B} or {R}.
    """)
    private val oathbound = Cards.invent("Oathbound Vampire", "{1}{B}", "Creature — Vampire Knight", """
        This creature enters tapped.
        You may cast this card from your graveyard if you gained life this turn.
    """, "2/2")
    private val coalition = Cards.invent("Outrider of the Coalition", "{2}{B}", "Creature — Human Pirate", """
        When this creature enters, you may search your library for a Pirate card, reveal it, then shuffle and put that card on top.
        Whenever another Pirate you control enters, each opponent loses 1 life.
    """, "2/2")
    private val empire = Cards.invent("Outrider of the Empire", "{3}{R}", "Creature — Human Soldier", """
        When this creature enters, you may search your library for a Dinosaur card, reveal it, then shuffle and put that card on top.
        Whenever a Dinosaur you control enters, you may have this creature deal 1 damage to each creature.
    """, "1/3")
    private val heralds = Cards.invent("Outrider of the Heralds", "{3}{G}", "Creature — Merfolk Scout", """
        When this creature enters, you may search your library for a Merfolk card, reveal it, then shuffle and put that card on top.
        Whenever another Merfolk you control enters, put a +1/+1 counter on this creature.
    """, "3/2")
    private val legion = Cards.invent("Outrider of the Legion", "{2}{W}", "Creature — Vampire Knight", """
        When this creature enters, you may search your library for a Vampire card, reveal it, then shuffle and put that card on top.
        Whenever another Vampire you control enters, target creature gets +1/+1 until end of turn.
    """, "2/2")
    private val amalgam = Cards.invent("Roused Amalgam", "{4}", "Artifact Creature — Golem",
        "Roused Amalgam's power and toughness are each equal to the number of differently named lands you control.", "*/*")
    private val zatlani = Cards.invent("Zatlani, Primeval Ruin", "{6}{R}{G}{W}", "Legendary Creature — Elder Dinosaur", """
        Reach, vigilance, trample
        When Zatlani, Primeval Ruin enters, if you cast it, untap all lands you control.
        {2}{R}: Zatlani, Primeval Ruin deals 3 damage to target creature.
        {2}{G}: Destroy target artifact or enchantment.
        {2}{W}: You gain 3 life.
    """, "9/9")
    private val etzali = Cards.invent("Etzali, Primeval Storm", "{4}{R}{R}", "Legendary Creature — Elder Dinosaur",
        "Whenever Etzali, Primeval Storm attacks, exile the top card of each player's library, then you may cast any number of spells from among those cards without paying their mana costs.",
        "6/6")

    private val ogre = Cards.invent("Rix09 Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val giant = Cards.invent("Rix09 Giant", "{3}{R}", "Creature — Giant", "", "4/4")
    private val elf = Cards.invent("Rix09 Elf", "{G}", "Creature — Elf", "", "1/1")
    private val pirate = Cards.invent("Rix09 Pirate", "{1}{B}", "Creature — Human Pirate", "", "2/2")
    private val dinosaur = Cards.invent("Rix09 Dinosaur", "{2}{G}", "Creature — Dinosaur", "", "3/3")
    private val merfolk = Cards.invent("Rix09 Merfolk", "{1}{U}", "Creature — Merfolk", "", "2/2")
    private val vampire = Cards.invent("Rix09 Vampire", "{1}{B}", "Creature — Vampire", "", "2/2")
    private val bauble = Cards.invent("Rix09 Bauble", "{1}", "Artifact")
    private val unmake = Cards.invent("Rix09 Unmake", "{B}", "Instant", "Destroy target creature.")
    private val zap = Cards.invent("Rix09 Zap", "{R}", "Instant", "Rix09 Zap deals 2 damage to any target.")
    private val calamity = Cards.invent("Rix09 Calamity", "{2}{W}{W}", "Sorcery", "Destroy all creatures.")
    private val balm = Cards.invent("Rix09 Balm", "{W}", "Instant", "You gain 2 life.")
    private val exhume = Cards.invent("Rix09 Exhume", "{B}", "Sorcery", "Return target creature card from your graveyard to the battlefield.")
    private val insight = Cards.invent("Rix09 Insight", "{1}{U}", "Sorcery", "Draw a card.")

    private val prey = CounterKind.Named("prey")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    /** Whether [player], holding priority, is offered the ability of [name] now. */
    private fun Scenario.canActivate(player: ScenarioPlayer, name: String): Boolean =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }

    private fun Scenario.canCast(player: ScenarioPlayer, name: String): Boolean =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().any { it.card == card(name) }

    // CR 508.1d, 509.1c: it must attack, whichever opponent, and, untapped thanks to vigilance, must block on another player's turn
    @Test
    fun raptorMustAttackAndThenMustBlock() = scenario(players = 3) {
        alice.battlefield(raptor)
        bob.battlefield(elf)
        listOf(alice, bob, carol).forEach { it.library("Forest", "Forest", "Forest") }
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks() }
        alice.attacks(raptor, defender = "carol")
        advanceTo(TurnStep.PostcombatMain)
        expect { carol.life shouldBe 17 }
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        bob.attacks(elf, defender = "alice")
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { alice.blocks() }
        alice.blocks(raptor to elf)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.graveyard has elf }
    }

    // CR 615.1a, 510.2: combat damage is prevented, a spell's isn't
    @Test
    fun championSurvivesCombatButNotASpell() = scenario {
        alice.battlefield(champion)
        bob.battlefield(giant)
        bob.hand(zap)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(champion)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(giant to champion)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            alice.battlefield has champion
            champion.view.obj?.damage shouldBe 0
            giant.view.obj?.damage shouldBe 2
        }
        alice.passes()
        bob.castsWithoutCosts(zap, target = champion)
        playOut()
        expect { alice.graveyard has champion }
    }

    // CR 603.2, 115.1: each other Merfolk of yours, itself among the targets; an opponent's Merfolk neither triggers it nor is one
    @Test
    fun eliteGrowsAMerfolkOfYours() = scenario(players = 3) {
        alice.battlefield(elite)
        carol.battlefield(heralds)
        alice.hand(merfolk, ogre)
        alice.castsWithoutCosts(ogre)
        playOut()
        expect { elite.counters(p1p1) shouldBe 0 }
        alice.castsWithoutCosts(merfolk)
        allPass()
        assertEquals(setOf(target(elite), target(merfolk)), decision<Decision.Targets>().options.toSet())
        targets(elite)
        playOut()
        expect {
            elite.counters(p1p1) shouldBe 1
            elite.power shouldBe 2
        }
    }

    // CR 603.2, 603.10a, 608.2h: any player's creature counts; X is her power as she last was, counters included
    @Test
    fun velandaLeavesATokenForEachPointOfPower() = scenario(players = 3) {
        alice.battlefield(velanda)
        alice.hand(unmake, zap)
        bob.battlefield(elf)
        carol.battlefield(ogre)
        carol.hand(unmake)
        alice.castsWithoutCosts(unmake, target = ogre)
        playOut()
        alice.castsWithoutCosts(zap, target = elf)
        playOut()
        expect { velanda.power shouldBe 3 }
        alice.passes()
        bob.passes()
        carol.castsWithoutCosts(unmake, target = velanda)
        playOut()
        val vampires = tokens("Vampire Token")
        assertEquals(3, vampires.size)
        expect {
            alice.graveyard has velanda
            vampires.forEach {
                val token = CardRef(it, "Vampire Token")
                token.controller shouldBe alice.id
                token.power shouldBe 1
                token hasKeyword Keyword.Lifelink.kind
            }
        }
    }

    // CR 603.10a: creatures dying with her trigger her, but she is gone before a counter could be put on her
    @Test
    fun velandaDyingWithOthersCountsOnlyThePowerSheHad() = scenario(players = 3) {
        alice.battlefield(velanda)
        alice.hand(calamity)
        bob.battlefield(elf, ogre)
        carol.battlefield(giant)
        alice.castsWithoutCosts(calamity)
        playOut()
        assertEquals(1, tokens("Vampire Token").size)
        expect { velanda.zone shouldBe Zone.Graveyard }
    }

    // CR 606.4, 608.2h: +1 for the cost, then one for each creature she controls as it resolves
    @Test
    fun itzelCountsYourCreatures() = scenario(players = 3) {
        alice.battlefield(itzel, counters = listOf(CounterKind.Loyalty to 3))
        alice.battlefield(elf, ogre)
        bob.battlefield(giant)
        alice.activates(itzel, ability = 0)
        playOut()
        expect { itzel.counters(CounterKind.Loyalty) shouldBe 6 }
    }

    // CR 608.2h, 611.2c: X is fixed as it resolves, any creature may be the target
    @Test
    fun itzelPumpsByYourCreatures() = scenario(players = 3) {
        alice.battlefield(itzel, counters = listOf(CounterKind.Loyalty to 3))
        alice.battlefield(elf, ogre)
        alice.hand(pirate)
        bob.battlefield(giant)
        alice.activates(itzel, ability = 1, target = giant)
        playOut()
        alice.castsWithoutCosts(pirate)
        playOut()
        expect {
            itzel.counters(CounterKind.Loyalty) shouldBe 2
            giant.power shouldBe 6
            giant.toughness shouldBe 6
        }
    }

    // CR 114.1, 113.6p: the emblem goes on without her; the draw is optional, and an opponent's creature draws nothing
    @Test
    fun itzelsEmblemMayDrawForEachCreature() = scenario(players = 3) {
        alice.battlefield(itzel, counters = listOf(CounterKind.Loyalty to 8))
        alice.hand(elf, ogre)
        alice.library("Island", "Forest")
        alice.activates(itzel, ability = 2)
        playOut()
        expect { alice.graveyard has itzel }
        alice.castsWithoutCosts(elf)
        playOut()
        expect { alice.hand.names.sortedBy { it } shouldBe listOf("Island", ogre) }
        alice.castsWithoutCosts(ogre)
        playOut(may = false)
        expect {
            alice.hand.names shouldBe listOf("Island")
            alice.library.names shouldBe listOf("Forest")
        }
    }

    // CR 113.6j: the ability works from the hand, where the card stays (CR 701.20b), as often as it is paid; as it enters only marked
    // creatures of opponents are destroyed, those of every opponent
    @Test
    fun tezcatlMarksItsPreyFromTheHand() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", elf)
        alice.hand(tezcatl)
        bob.battlefield(ogre, pirate)
        carol.battlefield(giant)
        for (creature in listOf(ogre, giant, elf)) {
            alice.activates(tezcatl, target = creature)
            playOut()
        }
        expect {
            alice.hand has tezcatl
            ogre.counters(prey) shouldBe 1
            giant.counters(prey) shouldBe 1
            elf.counters(prey) shouldBe 1
        }
        alice.castsWithoutCosts(tezcatl)
        playOut()
        expect {
            alice.battlefield has tezcatl
            alice.battlefield has elf
            bob.graveyard.names shouldBe listOf(ogre)
            bob.battlefield has pirate
            carol.graveyard.names shouldBe listOf(giant)
        }
    }

    // CR 113.6j: revealing it from the hand can't be paid on the battlefield
    @Test
    fun tezcatlsAbilityIsntOfferedOnTheBattlefield() = scenario {
        alice.battlefield("Swamp", tezcatl)
        bob.battlefield(ogre)
        assertTrue(!canActivate(alice, tezcatl))
        assertFails { alice.activates(tezcatl, target = ogre) }
    }

    // CR 602.5b: only during its owner's turn
    @Test
    fun tezcatlMarksOnlyOnYourTurn() = scenario {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield("Swamp")
        alice.hand(tezcatl)
        bob.battlefield(ogre)
        bob.library("Island", "Island")
        alice.library("Island", "Island")
        assertTrue(!canActivate(alice, tezcatl))
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertTrue(canActivate(alice, tezcatl))
    }

    // CR 614.1d, 605.1a: tapped as it enters; untapped the next turn it adds either colour
    @Test
    fun barrensEntersTappedAndAddsEitherColour() = scenario {
        alice.hand(barrens, zap, unmake)
        alice.library("Island", "Island")
        bob.battlefield(elf)
        bob.library("Island", "Island")
        alice.plays(barrens)
        expect { barrens.tapped shouldBe true }
        assertTrue(!canCast(alice, zap))
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { barrens.tapped shouldBe false }
        assertTrue(canCast(alice, zap) && canCast(alice, unmake))
        alice.casts(zap, target = elf)
        playOut()
        expect {
            bob.graveyard has elf
            barrens.tapped shouldBe true
        }
    }

    // CR 614.1d, 113.6f: tapped however it enters; castable from the graveyard only once its owner gained life this turn, for its cost
    @Test
    fun oathboundReturnsAfterLifeIsGained() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(balm)
        alice.graveyard(oathbound)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        assertTrue(!canCast(alice, oathbound))
        alice.castsWithoutCosts(balm)
        playOut()
        assertTrue(canCast(alice, oathbound))
        alice.casts(oathbound)
        playOut()
        expect {
            alice.battlefield has oathbound
            oathbound.tapped shouldBe true
            alice.graveyard.names shouldBe listOf(balm)
        }
    }

    // CR 119.9: another player's life gain doesn't count
    @Test
    fun oathboundIgnoresAnOpponentsLifeGain() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        alice.graveyard(oathbound)
        carol.hand(balm)
        alice.passes()
        bob.passes()
        carol.castsWithoutCosts(balm)
        playOut()
        expect { carol.life shouldBe 22 }
        assertTrue(!canCast(alice, oathbound))
    }

    /** [outrider] enters and finds [found] (its library's only card of the type, among [ogre] and lands), which stays on top. */
    private fun Scenario.findsOnTop(outrider: String, found: String) {
        alice.castsWithoutCosts(outrider)
        allPass()
        allPass()
        alice.answers(Answer.YesNo(true))
        assertFails { alice.chooses(ogre) }
        alice.chooses(found)
        playOut()
        expect {
            alice.library.size shouldBe 4
            alice.library.names.first() shouldBe found
        }
    }

    // CR 701.23a, 701.24b, 119.3: the Pirate found is on top after the shuffle; another Pirate drains each opponent
    @Test
    fun coalitionFindsAPirateAndDrains() = scenario(players = 3) {
        alice.hand(coalition, insight)
        alice.library(ogre, "Island", pirate, "Forest")
        findsOnTop(coalition, pirate)
        expect { bob.life shouldBe 20 }
        alice.castsWithoutCosts(insight)
        playOut()
        alice.castsWithoutCosts(pirate)
        playOut()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 19
            carol.life shouldBe 19
        }
    }

    // CR 603.5: a declined search leaves the library as it was
    @Test
    fun coalitionMaySkipTheSearch() = scenario {
        alice.hand(coalition)
        alice.library(ogre, "Island", pirate, "Forest")
        alice.castsWithoutCosts(coalition)
        playOut(may = false)
        expect { alice.library.names shouldBe listOf(ogre, "Island", pirate, "Forest") }
    }

    // CR 120.3, 603.5: a Dinosaur may set off 1 damage to each creature, every player's and itself
    @Test
    fun empireFindsADinosaurAndMayBurnEachCreature() = scenario(players = 3) {
        alice.hand(empire, insight, raptor)
        alice.library(ogre, "Island", dinosaur, "Forest")
        bob.battlefield(elf)
        carol.battlefield(giant)
        findsOnTop(empire, dinosaur)
        alice.castsWithoutCosts(raptor)
        playOut(may = false)
        expect { bob.battlefield has elf }
        alice.castsWithoutCosts(insight)
        playOut()
        alice.castsWithoutCosts(dinosaur)
        playOut()
        expect {
            bob.graveyard has elf
            for (creature in listOf(giant, empire, dinosaur, raptor)) creature.view.obj?.damage shouldBe 1
            alice.life shouldBe 20
        }
    }

    // CR 122.1
    @Test
    fun heraldsFindsAMerfolkAndGrows() = scenario {
        alice.hand(heralds, insight)
        alice.library(ogre, "Island", merfolk, "Forest")
        findsOnTop(heralds, merfolk)
        expect { heralds.counters(p1p1) shouldBe 0 }
        alice.castsWithoutCosts(insight)
        playOut()
        alice.castsWithoutCosts(merfolk)
        playOut()
        expect {
            heralds.counters(p1p1) shouldBe 1
            heralds.power shouldBe 4
        }
    }

    // CR 611.2a, 115.1: any creature may be the target; the bonus ends with the turn
    @Test
    fun legionFindsAVampireAndPumpsACreature() = scenario {
        alice.hand(legion, insight)
        alice.library(ogre, "Island", vampire, "Forest")
        bob.battlefield(elf)
        bob.library("Island", "Island")
        findsOnTop(legion, vampire)
        alice.castsWithoutCosts(insight)
        playOut()
        alice.castsWithoutCosts(vampire)
        allPass()
        assertEquals(setOf(target(legion), target(vampire), target(elf)), decision<Decision.Targets>().options.toSet())
        targets(elf)
        playOut()
        expect { elf.power shouldBe 2 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { elf.power shouldBe 1 }
    }

    // CR 604.3, 201.2b: two lands of one name count once, an opponent's not at all; it changes as lands come
    @Test
    fun amalgamCountsDifferentlyNamedLands() = scenario {
        alice.battlefield("Forest", "Forest", "Island", barrens, bauble, amalgam)
        alice.hand("Forest", "Swamp")
        bob.battlefield("Plains")
        expect {
            amalgam.power shouldBe 3
            amalgam.toughness shouldBe 3
        }
        alice.plays("Swamp")
        expect {
            amalgam.power shouldBe 4
            amalgam.toughness shouldBe 4
        }
    }

    // CR 603.4, 701.26b: cast, it untaps only its controller's lands; then its three abilities
    @Test
    fun zatlaniUntapsYourLandsWhenCast() = scenario(players = 3) {
        alice.battlefield("Mountain", "Forest", "Plains", "Mountain", "Forest", "Plains", "Mountain", "Forest", "Plains")
        alice.battlefield(bauble, tapped = true)
        alice.hand(zatlani)
        bob.battlefield("Island", tapped = true)
        bob.battlefield(ogre)
        carol.battlefield(amalgam, "Island", "Swamp")
        alice.casts(zatlani)
        playOut()
        expect {
            alice.battlefield has zatlani
            card("Mountain", 0).tapped shouldBe false
            card("Plains", 2).tapped shouldBe false
            bauble.tapped shouldBe true
        }
        assertEquals(true, state.obj(card("Island", owner = bob))?.tapped)
        alice.activates(zatlani, ability = 0, target = ogre)
        playOut()
        alice.activates(zatlani, ability = 1, target = amalgam)
        playOut()
        alice.activates(zatlani, ability = 2)
        playOut()
        expect {
            bob.graveyard has ogre
            carol.graveyard has amalgam
            alice.life shouldBe 23
            card("Mountain", 0).tapped shouldBe true
        }
    }

    // CR 603.4: put onto the battlefield without being cast, it doesn't trigger
    @Test
    fun zatlaniReturnedFromTheGraveyardUntapsNothing() = scenario {
        alice.battlefield("Mountain", tapped = true)
        alice.hand(exhume)
        alice.graveyard(zatlani)
        alice.castsWithoutCosts(exhume, target = zatlani)
        playOut()
        expect {
            alice.battlefield has zatlani
            "Mountain".tapped shouldBe true
        }
    }

    /** Etzali attacks bob with [zap] (alice's), [ogre] (bob's) and [insight] (carol's) on top of the libraries; alice casts [chosen] in
     * the order [order], and the names on the Stack from the first cast to the last are returned. */
    private fun Scenario.stormCasts(chosen: List<String>, order: List<String>): List<String?> {
        alice.battlefield(etzali)
        alice.library(zap, "Forest", "Forest")
        bob.library(ogre, "Forest")
        carol.library(insight, "Forest")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(etzali, defender = "bob")
        allPass()
        assertEquals(3, decision<Decision.ChooseObjects>().options.size)
        alice.chooses(*chosen.toTypedArray())
        val asked = decision<Decision.ChooseObjects>()
        assertEquals(alice.id, asked.player)
        assertEquals(chosen.map { card(it) }.toSet(), asked.options.toSet())
        alice.chooses(*order.toTypedArray())
        // the Zap's target is chosen as it is cast (CR 601.2c)
        targets("carol")
        val names = listOf(zap, ogre, insight).associateBy { card(it) }
        return state.stack.map { names[it] }
    }

    // CR 608.2g, 405.2: the caster orders the spells, not the exile or turn order; the last cast resolves first
    @Test
    fun stormSpellsAreCastInTheOrderChosen() = scenario(players = 3) {
        assertEquals(listOf<String?>(insight, zap, ogre), stormCasts(listOf(zap, ogre, insight), order = listOf(insight, zap, ogre)))
        playOut()
        expect {
            ogre.controller shouldBe alice.id
            carol.life shouldBe 18
            alice.hand has "Forest"
            // each to its owner's graveyard (CR 608.2n)
            carol.graveyard has insight
            alice.graveyard has zap
        }
    }

    // CR 608.2g: another order of two of them, the third left in exile
    @Test
    fun stormSpellsInAnotherOrderAndOneLeftInExile() = scenario(players = 3) {
        assertEquals(listOf<String?>(ogre, zap), stormCasts(listOf(zap, ogre), order = listOf(ogre, zap)))
        playOut()
        expect {
            carol.exile has insight
            carol.life shouldBe 18
            alice.battlefield has ogre
        }
    }
}
