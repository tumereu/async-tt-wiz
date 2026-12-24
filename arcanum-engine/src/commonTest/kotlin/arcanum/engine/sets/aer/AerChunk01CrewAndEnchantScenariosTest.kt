package arcanum.engine.sets.aer

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.option
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.setup.GameResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The two ways to pay the Pride's crew cost as their buttons say them. */
private const val CREATURES = "Tap any number of other untapped creatures you control with total power 3 or more"
private const val COUNTER = "Remove a loyalty counter from a planeswalker you control"

/**
 * AER chunk 01 in play: the invented names carry the oracle text of Daredevil Dragster, Heart of Kiran, Peacewalker Colossus, Aerial and Siege
 * Modification, Gremlin Infestation, Mechanized Production, Tezzeret's Touch and Caught in the Brights. The chunk's other cards play as
 * wordings other sets already play (crew-only Vehicles, attack triggers, energy, Auras on creatures and lands) and are parser tests only.
 */
class AerChunk01CrewAndEnchantScenariosTest {
    private fun crew(n: Int) =
        "Crew $n (Tap any number of creatures you control with total power $n or more: This Vehicle becomes an artifact creature until end of turn.)"

    private val roadster = Cards.invent("Breakneck Roadster", "{3}", "Artifact — Vehicle", """
        At end of combat, if this Vehicle attacked or blocked this combat, put a velocity counter on it. Then if it has two or more velocity counters on it, sacrifice it and draw two cards.
        ${crew(2)}
    """, "4/4")
    private val pride = Cards.invent("Pride of Savelle", "{2}", "Legendary Artifact — Vehicle", """
        Flying, vigilance
        ${crew(3)}
        You may remove a loyalty counter from a planeswalker you control rather than pay Pride of Savelle's crew cost.
    """, "4/4")
    private val titan = Cards.invent("Quietstride Titan", "{3}", "Artifact — Vehicle", """
        {1}{W}: Another target Vehicle you control becomes an artifact creature until end of turn.
        ${crew(4)}
    """, "6/6")
    private val harness = Cards.invent("Aer Oathbound Harness", "{2}", "Artifact — Equipment", """
        Equipped creature gets +2/+2.
        You may remove a loyalty counter from a planeswalker you control rather than pay this Equipment's equip cost.
        Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val bargain = Cards.invent("Aer Oathbound Bargain", "{1}{U}", "Sorcery", """
        As an additional cost to cast this spell, remove a loyalty counter from a planeswalker you control or pay {2}.
        Draw two cards.
    """)
    private val reading = Cards.invent("Aer Free Reading", "{U}", "Sorcery",
        "You may cast an instant or sorcery spell with mana value 3 or less from your hand without paying its mana cost.")
    private val grinder = Cards.invent("Heavywheel Grinder", "{4}", "Artifact — Vehicle", crew(3), "6/6")
    private val rivalGrinder = Cards.invent("Aer01 Rival Grinder", "{4}", "Artifact — Vehicle", crew(3), "6/6")

    private val skywardRefit = Cards.invent("Skyward Refit", "{4}{W}", "Enchantment — Aura", """
        Enchant creature or Vehicle
        As long as enchanted permanent is a Vehicle, it's a creature in addition to its other types.
        Enchanted creature gets +2/+2 and has flying.
    """)
    private val warpathRefit = Cards.invent("Warpath Refit", "{1}{R}{R}", "Enchantment — Aura", """
        Enchant creature or Vehicle
        As long as enchanted permanent is a Vehicle, it's a creature in addition to its other types.
        Enchanted creature gets +3/+0 and has first strike.
    """)
    private val nuisance = Cards.invent("Gnawing Nuisance", "{3}{R}", "Enchantment — Aura", """
        Enchant artifact
        At the beginning of your end step, this Aura deals 2 damage to enchanted artifact's controller.
        When enchanted artifact is put into a graveyard, create a 2/2 red Gremlin creature token.
    """)
    private val assembly = Cards.invent("Ceaseless Assembly", "{2}{U}{U}", "Enchantment — Aura", """
        Enchant artifact you control
        At the beginning of your upkeep, create a token that's a copy of enchanted artifact. Then if you control eight or more artifacts with the same name as one another, you win the game.
    """)
    private val stirring = Cards.invent("Artificer's Stirring", "{1}{U}{B}", "Enchantment — Aura", """
        Enchant artifact
        Enchanted artifact is a creature with base power and toughness 5/5 in addition to its other types.
        When enchanted artifact is put into a graveyard, return that card to its owner's hand.
    """)
    private val copse = Cards.invent("Drowsing Copse", "{G}", "Enchantment — Aura", """
        Enchant Forest
        When enchanted Forest is put into a graveyard, you may return this card from your graveyard to your hand.
    """)
    private val headlamps = Cards.invent("Pinned by Headlamps", "{2}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature can't attack or block.
        When a Vehicle you control attacks, exile enchanted creature.
    """)

    private val ox = Cards.invent("Aer01 Harbor Ox", "{3}{G}", "Creature — Ox", "", "4/4")
    private val rivalOx = Cards.invent("Aer01 Rival Ox", "{3}{G}", "Creature — Ox", "", "4/4")
    private val cub = Cards.invent("Aer01 Moss Cub", "{G}", "Creature — Bear", "", "1/1")
    private val raider = Cards.invent("Aer01 Dust Raider", "{1}{R}", "Creature — Human Warrior", "", "2/2")
    private val kite = Cards.invent("Aer01 Sky Kite", "{1}{U}", "Creature — Bird", "Flying", "2/2")
    private val hearthWarden = Cards.invent("Aer01 Hearth Warden", "{2}{W}", "Legendary Planeswalker — Gideon", "[+1]: You gain 1 life.", loyalty = "3")
    private val stormWarden = Cards.invent("Aer01 Storm Warden", "{2}{U}", "Legendary Planeswalker — Jace", "[+1]: You gain 1 life.", loyalty = "3")
    private val rivalWarden = Cards.invent("Aer01 Rival Warden", "{2}{R}", "Legendary Planeswalker — Chandra", "[+1]: You gain 1 life.", loyalty = "4")
    private val lantern = Cards.invent("Aer01 Tin Lantern", "{1}", "Artifact")
    private val cog = Cards.invent("Aer01 Copper Cog", "{1}", "Artifact")
    private val breakdown = Cards.invent("Aer01 Clean Breakdown", "{R}", "Instant", "Destroy target artifact.")
    private val hush = Cards.invent("Aer01 Hush the Charm", "{W}", "Instant", "Destroy target enchantment.")
    private val landslide = Cards.invent("Aer01 Landslide", "{R}", "Instant", "Destroy target land.")
    private val bareEarth = Cards.invent("Aer01 Bare Earth", "{R}", "Instant", "Destroy two target permanents.")
    private val cinderImp = Cards.invent("Aer01 Cinder Imp", "{1}{R}", "Creature — Imp",
        "When you discard this card, return this card from your graveyard to your hand at the beginning of the next end step.", "1/1")
    private val marrowSpider = Cards.invent("Aer01 Marrow Spider", "{2}{B}", "Creature — Spider",
        "When this creature dies, you may gain 1 life for each creature card in your graveyard. If you do, exile this card from your graveyard.", "3/3")
    private val hollowSeal = Cards.invent("Aer01 Hollow Seal", "{1}{B}", "Enchantment", "If a card would be put into a graveyard from anywhere, exile it instead.")
    private val idleThought = Cards.invent("Aer01 Idle Thought", "{U}", "Sorcery", "Draw a card, then discard a card.")
    private val yardTactics = Cards.invent("Aer01 Yard Tactics", "{R}", "Instant", """
        Teamwork 3 (As an additional cost to cast this spell, you may tap any number of creatures you control with total power 3 or more.)
        Target creature gains double strike until end of turn. If this spell was cast using teamwork, that creature also gains trample until end of turn.
    """)

    private val caseRunner = Cards.invent("Aer01 Case Runner", "{U}", "Creature — Bird Detective", """
        As an additional cost to cast this spell, you may collect evidence 6. (Exile cards with total mana value 6 or greater from your graveyard.)
        Flying
    """, "1/1")

    private val velocity = CounterKind.Named("velocity")
    private val loyalty = CounterKind.Loyalty
    private val artifactCreature = listOf(CardType.Artifact, CardType.Creature)

    /** From the declared attack to the end of combat step, whose triggers are on the Stack then; Alice blocks as [blocks] says, nobody else. */
    private fun Scenario.fightOut(vararg blocks: Pair<String, String>) {
        resolveAll()
        if (blocks.isNotEmpty()) {
            advanceTo(TurnStep.DeclareBlockers)
            alice.blocks(*blocks)
        }
        advanceTo(TurnStep.EndOfCombat)
    }

    // ---- Breakneck Roadster (Daredevil Dragster)

    /** The Roadster blocks Bob's Raider: a counter at the end of that combat. Carol's combat goes on without it: no counter. In Alice's own it
     * attacks: the second counter, so it is sacrificed and she draws two cards. */
    // CR 511.2 (it triggers as each end of combat step begins, whoever's turn it is), 603.4 (not at all when it neither attacked nor blocked),
    // 509.1g, 508.1 (blocked or attacked: declared so); CR 608.2c, 701.21a
    @Test
    fun roadsterCountsTheCombatsItFoughtAndGoesAfterTheSecond() = scenario(players = 3) {
        turn(number = 1, active = bob)
        alice.battlefield(roadster, ox)
        alice.library("Forest", "Island", "Swamp", "Plains")
        bob.battlefield(raider)
        carol.battlefield(kite)
        carol.library("Forest", "Forest")
        bob.passes()
        carol.passes()
        alice.activates(roadster, choosing = listOf(ox))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(raider, defender = "alice")
        fightOut(roadster to raider)
        expect { stack.size shouldBe 1 }
        resolveAll()
        expect {
            roadster.counters(velocity) shouldBe 1
            alice.hand.isEmpty()
            bob.graveyard has raider
        }
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        carol.attacks(kite, defender = "alice")
        fightOut()
        expect {
            alice.life shouldBe 18
            stack.isEmpty()
            roadster.counters(velocity) shouldBe 1
        }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { alice.hand.size shouldBe 1 }
        alice.activates(roadster, choosing = listOf(ox))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        alice.attacks(roadster, defender = "bob")
        fightOut()
        resolveAll()
        expect {
            bob.life shouldBe 16
            alice.graveyard has roadster
            alice.hand.size shouldBe 3
        }
    }

    // ---- Pride of Savelle (Heart of Kiran)

    /** The Ox or a loyalty counter can pay: Alice says which each time she crews it. The counter taps nothing, the crew ability makes the Pride a
     * creature as ever, and her planeswalker can still use its own loyalty ability this turn. Another Vehicle of hers has its crew cost only. */
    // CR 118.9, 601.2b, 602.2b (announced as it is activated); CR 702.122a; CR 606.3 (crew is no loyalty ability of the planeswalker)
    @Test
    fun prideIsCrewedWithALoyaltyCounterOrWithCreatures() = scenario {
        alice.battlefield(pride, grinder, ox)
        alice.battlefield(hearthWarden, counters = listOf(loyalty to 3))
        alice.activates(pride)
        assertEquals(listOf("Tap any number of other untapped creatures you control with total power 3 or more",
            "Remove a loyalty counter from a planeswalker you control"), decision<Decision.ChooseOption>().options)
        option("Remove a loyalty counter")
        expect {
            hearthWarden.counters(loyalty) shouldBe 2
            ox.tapped shouldBe false
            pride.types shouldBe listOf(CardType.Artifact)
            stack.size shouldBe 1
        }
        resolveAll()
        expect {
            pride.types shouldBe artifactCreature
            pride.power shouldBe 4
        }
        alice.activates(hearthWarden)
        resolveAll()
        expect {
            alice.life shouldBe 21
            hearthWarden.counters(loyalty) shouldBe 3
        }
        alice.activates(grinder)
        assertTrue(pending is Decision.ChooseObjects, "the Grinder's crew asks only for creatures: $pending")
        alice.chooses(ox)
        resolveAll()
        expect {
            grinder.types shouldBe artifactCreature
            ox.tapped shouldBe true
            hearthWarden.counters(loyalty) shouldBe 3
        }
    }

    /** The same question answered the other way: the Ox crews it and no counter leaves the planeswalker. */
    // CR 118.9 (the alternative may be paid, it needn't), 702.122a
    @Test
    fun prideCrewedWithTheOxCostsNoLoyalty() = scenario {
        alice.battlefield(pride, ox)
        alice.battlefield(hearthWarden, counters = listOf(loyalty to 3))
        alice.activates(pride, option = "Tap any number", choosing = listOf(ox))
        resolveAll()
        expect {
            pride.types shouldBe artifactCreature
            ox.tapped shouldBe true
            hearthWarden.counters(loyalty) shouldBe 3
        }
    }

    /** The Cub's power 1 can't crew 3, so only a loyalty counter is left: Alice is asked for it all the same (aer fixes, the owner's answer
     * of 2026-12-24: the engine took that way unasked), then which of her two planeswalkers gives it, never Bob's. The last counter of one kills
     * it with the crew ability on the Stack, which resolves all the same. */
    // CR 118.3 (a cost it can't pay in full isn't one to choose), 601.2b, 306.9, 704.5i, 113.7a (the ability doesn't need what paid for it)
    @Test
    fun prideTakesAPlaneswalkersLastCounterWhenTheCrewIsTooWeak() = scenario(players = 3) {
        alice.battlefield(pride, cub)
        alice.battlefield(hearthWarden, counters = listOf(loyalty to 3))
        alice.battlefield(stormWarden, counters = listOf(loyalty to 1))
        bob.battlefield(rivalWarden, counters = listOf(loyalty to 4))
        alice.activates(pride)
        option("Remove a loyalty counter")
        assertEquals(setOf(card(hearthWarden), card(stormWarden)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(stormWarden)
        expect {
            alice.graveyard has stormWarden
            hearthWarden.counters(loyalty) shouldBe 3
            cub.tapped shouldBe false
            pride.types shouldBe listOf(CardType.Artifact)
        }
        resolveAll()
        expect { pride.types shouldBe artifactCreature }
    }

    /** Too little power and no planeswalker of her own: Alice can't crew it, whatever Bob's planeswalker has. The refusals name what is short. */
    // CR 118.3, 602.2b
    @Test
    fun prideCantBeCrewedWithAnOpponentsPlaneswalker() = scenario {
        alice.battlefield(pride, grinder, cub)
        bob.battlefield(rivalWarden, counters = listOf(loyalty to 4))
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().none { it.source == card(pride) }, "crew isn't offered")
        val neither = assertFailsWith<IllegalArgumentException> { alice.activates(pride) }
        assertEquals("None of [Tap any number of other untapped creatures you control with total power 3 or more, " +
            "Remove a loyalty counter from a planeswalker you control] can be paid", neither.message)
        val tooWeak = assertFailsWith<IllegalArgumentException> { alice.activates(grinder) }
        assertEquals("Their total power can't reach 3", tooWeak.message)
    }

    /** On Bob's turn, his Kite attacks Alice; with nobody to crew it she takes a counter off her planeswalker, and the Pride blocks. */
    // CR 117.1b, 702.122a (crew at any time she has priority; the counter is a cost, no loyalty ability, CR 606.3); CR 702.9b
    @Test
    fun prideIsCrewedByAPlaneswalkerOnAnOpponentsTurn() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(pride)
        alice.battlefield(hearthWarden, counters = listOf(loyalty to 3))
        bob.battlefield(kite)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(kite, defender = "alice")
        bob.passes()
        carol.passes()
        alice.activates(pride)
        option("Remove a loyalty counter")
        resolveAll()
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(pride to kite)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            hearthWarden.counters(loyalty) shouldBe 2
            alice.life shouldBe 20
            bob.graveyard has kite
            pride.zone shouldBe Zone.Battlefield
        }
    }

    /** The only way left removes a loyalty counter: it isn't taken for Alice. The question names the way that can't be paid, which is refused and
     * not listed; cancelling pays nothing. */
    // CR 601.2b, 602.2b (how a cost is paid is announced by its player), 118.3, 734.1 (an activation not completed is reversed)
    @Test
    fun aLoyaltyCounterIsNeverRemovedUnasked() = scenario(players = 3) {
        alice.battlefield(pride, cub)
        alice.battlefield(hearthWarden, counters = listOf(loyalty to 3))
        alice.activates(pride)
        val asked = decision<Decision.ChooseOption>()
        assertEquals(listOf(CREATURES, COUNTER), asked.options)
        assertEquals(listOf(CREATURES), asked.unpayable)
        assertEquals(listOf(Answer.Option(COUNTER)), Engine.options(state, alice.id).filterIsInstance<Input.Answer>().map { it.answer })
        assertEquals("That way can't be paid now: $CREATURES", assertFailsWith<IllegalArgumentException> { answer(Answer.Option(CREATURES)) }.message)
        perform(Input.Cancel(alice.id))
        assertNull(pending)
        expect {
            stack.isEmpty()
            hearthWarden.counters(loyalty) shouldBe 3
            cub.tapped shouldBe false
            pride.types shouldBe listOf(CardType.Artifact)
        }
    }

    /** Both ways can be paid: neither is named as unpayable. With the only planeswalker Bob's, the Ox's power is taken for the cost unasked. */
    // CR 601.2b, 118.3
    @Test
    fun onlyACounterThatCouldBeRemovedIsAskedAbout() = scenario(players = 3) {
        alice.battlefield(pride, ox)
        alice.battlefield(hearthWarden, counters = listOf(loyalty to 3))
        bob.battlefield(rivalWarden, counters = listOf(loyalty to 4))
        alice.activates(pride)
        assertEquals(emptyList(), decision<Decision.ChooseOption>().unpayable)
        perform(Input.Cancel(alice.id))
        move(hearthWarden, Zone.Graveyard)
        alice.activates(pride)
        assertEquals(listOf(card(ox)), decision<Decision.ChooseObjects>().options)
    }

    /** With three lands both the equip cost of {3} and the counter can pay; with only the Forest left the mana is told apart the same way. */
    // CR 118.3, 118.9, 602.2b, 702.6a
    @Test
    fun manaThatIsntThereIsAWayThatCantBePaid() = scenario {
        alice.battlefield(harness, ox, "Forest", "Plains", "Island")
        alice.battlefield(hearthWarden, counters = listOf(loyalty to 3))
        alice.activates(harness)
        assertEquals(emptyList(), decision<Decision.ChooseOption>().unpayable)
        perform(Input.Cancel(alice.id))
        move("Plains", Zone.Graveyard)
        move("Island", Zone.Graveyard)
        alice.activates(harness)
        assertEquals(listOf("Pay {3}"), decision<Decision.ChooseOption>().unpayable)
        assertEquals(listOf(Answer.Option(COUNTER)), Engine.options(state, alice.id).filterIsInstance<Input.Answer>().map { it.answer })
        option("Remove a loyalty counter")
        targets(ox)
        resolveAll()
        expect {
            hearthWarden.counters(loyalty) shouldBe 2
            ox.power shouldBe 6
            "Forest".tapped shouldBe false
        }
    }

    /** A spell's own cost that a loyalty counter can pay asks the same way, here of a spell cast while another resolves: Alice has no mana left for
     * the {2}, and the counter isn't taken for her. */
    // CR 118.8, 601.2b, 608.2g
    @Test
    fun aSpellsCostAsksForTheCounterToo() = scenario {
        alice.battlefield("Island")
        alice.battlefield(hearthWarden, counters = listOf(loyalty to 3))
        alice.hand(reading, bargain)
        alice.library("Plains", "Plains")
        alice.casts(reading)
        playOut(bargain)
        val asked = decision<Decision.ChooseOption>()
        assertEquals(listOf(COUNTER, "Pay {2}"), asked.options)
        assertEquals(listOf("Pay {2}"), asked.unpayable)
        assertEquals(listOf(Answer.Option(COUNTER)), Engine.options(state, alice.id).filterIsInstance<Input.Answer>().map { it.answer })
        playOut(options = listOf(COUNTER))
        expect {
            hearthWarden.counters(loyalty) shouldBe 2
            alice.hand.size shouldBe 2
            alice.graveyard has bargain
        }
    }

    /** An optional extra cost with a total to reach is judged the same way: with power 1, teamwork 3 can't be paid, and the question says so. */
    // CR 118.3, 601.2b (ATW greys its "Yes", STK-258)
    @Test
    fun anExtraCostWhoseTotalCantBeReachedIsntPayable() = scenario {
        alice.battlefield("Mountain", cub)
        alice.hand(yardTactics)
        alice.casts(yardTactics, target = cub)
        assertFalse(decision<Decision.May>().payable, "teamwork 3 with power 1")
        answer(Answer.YesNo(false))
        playOut(cub)
        expect {
            cub hasKeyword Keyword.DoubleStrike.kind
            cub lacksKeyword Keyword.Trample.kind
            cub.tapped shouldBe false
        }
    }

    /** Collecting evidence has a total to reach as well: with mana value 2 in her graveyard Alice can't choose to collect evidence 6. */
    // CR 701.59b, 601.2b (STK-258)
    @Test
    fun evidenceThatCantBeCollectedIsntPayable() = scenario {
        alice.battlefield("Island")
        alice.hand(caseRunner)
        alice.graveyard(raider)
        alice.casts(caseRunner)
        assertFalse(decision<Decision.May>().payable, "evidence 6 with mana value 2")
        assertFailsWith<IllegalArgumentException> { answer(Answer.YesNo(true)) }
        answer(Answer.YesNo(false))
        playOut()
        expect {
            caseRunner.zone shouldBe Zone.Battlefield
            alice.graveyard has raider
        }
    }

    // ---- Quietstride Titan (Peacewalker Colossus)

    /** The Titan animates another Vehicle of Alice's: not itself, not Bob's. */
    // CR 115.1, 109.5 ("another target Vehicle you control"); CR 205.1b, 301.7b, 514.2 (until end of turn)
    @Test
    fun titanAnimatesAnotherVehicleOfItsController() = scenario {
        alice.battlefield(titan, grinder, "Plains", "Plains")
        bob.battlefield(rivalGrinder)
        alice.activates(titan, ability = 0)
        assertEquals(listOf(target(grinder)), decision<Decision.Targets>().options)
        targets(grinder)
        playOut()
        expect {
            grinder.types shouldBe artifactCreature
            grinder.power shouldBe 6
            grinder.toughness shouldBe 6
            titan.types shouldBe listOf(CardType.Artifact)
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { grinder.types shouldBe listOf(CardType.Artifact) }
    }

    // ---- Skyward Refit and Warpath Refit (Aerial and Siege Modification)

    /** A Refit makes the uncrewed Grinder an artifact creature with its printed 6/6 and the bonus, and a creature gets the bonus alone. With the
     * Aura gone the Grinder is only an artifact again. */
    // CR 611.3a, 613.1d (layer 4), 205.1b, 301.7b, 613.4c (layer 7c)
    @Test
    fun aRefitMakesAVehicleACreatureAsLongAsItIsAttached() = scenario {
        alice.battlefield(grinder, ox, skywardRefit, warpathRefit)
        attach(skywardRefit, grinder)
        attach(warpathRefit, ox)
        bob.battlefield("Plains")
        bob.hand(hush)
        expect {
            grinder.types shouldBe artifactCreature
            grinder.power shouldBe 8
            grinder.toughness shouldBe 8
            grinder hasKeyword Keyword.Flying.kind
            ox.types shouldBe listOf(CardType.Creature)
            ox.power shouldBe 7
            ox.toughness shouldBe 4
            ox hasKeyword Keyword.FirstStrike.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(grinder)
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 12 }
        alice.passes()
        bob.casts(hush, target = skywardRefit)
        resolveAll()
        expect {
            grinder.types shouldBe listOf(CardType.Artifact)
            grinder lacksKeyword Keyword.Flying.kind
            alice.graveyard has skywardRefit
        }
    }

    // ---- Gnawing Nuisance (Gremlin Infestation)

    /** Alice's Aura on Bob's Lantern: 2 damage to Bob alone at her end step, nothing at his. Carol destroys the Lantern: the Gremlin is Alice's. */
    // CR 303.4e (the enchanted artifact's controller isn't the Aura's), 513.1, 120.1; CR 603.6c, 603.10a, 603.6e, 704.5m
    @Test
    fun nuisanceHurtsTheArtifactsControllerAndLeavesAGremlin() = scenario(players = 3) {
        alice.battlefield(nuisance)
        bob.battlefield(lantern)
        attach(nuisance, lantern)
        bob.library("Forest", "Forest")
        carol.battlefield("Mountain")
        carol.hand(breakdown)
        carol.library("Forest", "Forest")
        advanceTo(TurnStep.End)
        expect { stack.size shouldBe 1 }
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 18
            carol.life shouldBe 20
        }
        advanceTo(TurnStep.End, turn = 2)
        expect {
            stack.isEmpty()
            bob.life shouldBe 18
        }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        carol.casts(breakdown, target = lantern)
        resolveAll()
        expect {
            bob.graveyard has lantern
            alice.graveyard has nuisance
            alice.battlefield.names shouldBe listOf("Gremlin Token")
            "Gremlin Token".power shouldBe 2
            "Gremlin Token".toughness shouldBe 2
            "Gremlin Token".colors shouldBe listOf(Color.Red)
        }
    }

    // ---- Ceaseless Assembly (Mechanized Production)

    /** How many artifacts named like the Lantern Alice controls. */
    private fun Scenario.lanterns(): Int = view().let { v ->
        state.battlefield.count { id -> v[id]?.let { it.controller == alice.id && it.characteristics?.name == lantern } == true }
    }

    /** Seven Lanterns are eight with the token of her upkeep: Alice wins, against both opponents. */
    // CR 503.1a, 707.2 (the token has the Lantern's name), 608.2c, 201.2a; CR 104.2b
    @Test
    fun assemblyWinsWithItsEighthLantern() = scenario(players = 3) {
        alice.battlefield(*Array(7) { lantern }, assembly)
        attach(assembly, lantern)
        beginStep(TurnStep.Upkeep)
        resolve()
        assertEquals(GameResult.Won(alice.id), Engine.result(state))
    }

    /** With the token Alice has seven Lanterns and two Cogs; Bob's Lantern isn't hers and the Cogs have another name, so the game goes on. */
    // CR 109.5 ("you control"), 201.2a
    @Test
    fun assemblyCountsOnlyItsControllersArtifactsOfOneName() = scenario(players = 3) {
        alice.battlefield(*Array(6) { lantern }, cog, cog, assembly)
        bob.battlefield(lantern)
        attach(assembly, lantern)
        beginStep(TurnStep.Upkeep)
        resolve()
        assertEquals(7, lanterns())
        assertNull(Engine.result(state))
    }

    // ---- Artificer's Stirring (Tezzeret's Touch)

    /** Carol's Lantern, under Bob's control and Alice's Aura, is a 5/5 artifact creature; destroyed, the card goes back to Carol's hand. */
    // CR 205.1b, 613.1d, 613.4b; CR 603.6e, 603.10a (the card it became in the graveyard), 400.3 (its owner's hand), 704.5m
    @Test
    fun stirringReturnsTheArtifactToItsOwnersHand() = scenario(players = 3) {
        carol.battlefield(lantern)
        alice.battlefield(stirring, "Mountain")
        alice.hand(breakdown)
        attach(stirring, lantern)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(lantern), duration = Duration.Indefinitely)
        expect {
            lantern.types shouldBe artifactCreature
            lantern.power shouldBe 5
            lantern.toughness shouldBe 5
            lantern.controller shouldBe bob.id
        }
        alice.casts(breakdown, target = lantern)
        resolveAll()
        expect {
            carol.hand has lantern
            bob.hand.isEmpty()
            alice.graveyard has stirring
        }
    }

    // ---- Drowsing Copse (the same trigger on a card outside the set, Genju of the Cedars)

    /** Alice's Aura on Bob's Forest, once both are in the graveyards and its ability is on the Stack. */
    private fun Scenario.copseFollowsItsForest(spell: String, vararg targets: String) {
        alice.battlefield(copse, "Mountain")
        alice.hand(spell)
        bob.battlefield("Forest")
        attach(copse, "Forest")
        alice.casts(spell, targets = targets.toList())
        allPass()
        expect {
            bob.graveyard has "Forest"
            alice.graveyard has copse
            stack.size shouldBe 1
        }
        allPass()
    }

    /** The Aura goes to the graveyard after its Forest: the ability finds the card it became there, and Alice takes it back. */
    // CR 704.5m, 400.7f, 603.10a
    @Test
    fun copseReturnsAfterFollowingItsForest() = scenario {
        copseFollowsItsForest(landslide, "Forest")
        answer(Answer.YesNo(true))
        expect {
            alice.hand has copse
            alice.graveyard lacks copse
        }
    }

    /** Destroyed together with its Forest, it returns all the same. */
    // CR 400.7f, 603.10a (both left at once: the trigger looks back)
    @Test
    fun copseDestroyedWithItsForestReturns() = scenario {
        copseFollowsItsForest(bareEarth, "Forest", copse)
        answer(Answer.YesNo(true))
        expect {
            alice.hand has copse
            alice.graveyard lacks copse
        }
    }

    /** "You may": it stays in the graveyard when she declines. */
    // CR 608.2c
    @Test
    fun copseStaysWhenItsControllerDeclines() = scenario {
        copseFollowsItsForest(landslide, "Forest")
        answer(Answer.YesNo(false))
        expect {
            alice.graveyard has copse
            alice.hand.isEmpty()
        }
    }

    /** Bob controls the Aura as it leaves, so the ability is his, but the card is in Alice's graveyard, not his: it stays there. */
    // CR 109.5 ("your graveyard": the ability's controller's), 400.3, 603.3a
    @Test
    fun copseInAnotherPlayersGraveyardStays() = scenario(players = 3) {
        alice.battlefield(copse, "Mountain")
        alice.hand(landslide)
        carol.battlefield("Forest")
        attach(copse, "Forest")
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(copse), duration = Duration.Indefinitely)
        alice.casts(landslide, target = "Forest")
        allPass()
        expect {
            alice.graveyard has copse
            stack.size shouldBe 1
        }
        allPass()
        answer(Answer.YesNo(true))
        expect {
            alice.graveyard has copse
            alice.hand.isEmpty()
        }
    }

    // ---- "This card from your graveyard" where another trigger put the card there (cards outside the set, Sand Golem and Skyfisher Spider)

    /** Discarded into exile, it isn't in the graveyard for its ability to return. */
    // CR 614.6, 400.7e, 603.7
    @Test
    fun impDiscardedIntoExileStaysThere() = scenario {
        alice.battlefield(hollowSeal, "Island")
        alice.library("Island")
        alice.hand(idleThought, cinderImp)
        alice.casts(idleThought)
        allPass()
        answer(Answer.Objects(listOf(card(cinderImp))))
        allPass()
        advanceTo(TurnStep.End)
        expect {
            alice.exile has cinderImp
            stack.size shouldBe 1
        }
        allPass()
        expect {
            alice.exile has cinderImp
            alice.hand lacks cinderImp
        }
    }

    /** Bob controls Alice's Spider as it dies: he counts the creature cards in his own graveyard, and her Spider isn't there to exile. */
    // CR 109.5, 400.3, 118.12
    @Test
    fun spiderInAnotherPlayersGraveyardIsntExiled() = scenario(players = 3) {
        alice.battlefield(marrowSpider, "Mountain")
        alice.hand(bareEarth)
        bob.graveyard(ox)
        carol.battlefield("Forest")
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(marrowSpider), duration = Duration.Indefinitely)
        alice.casts(bareEarth, targets = listOf(marrowSpider, "Forest"))
        allPass()
        allPass()
        answer(Answer.YesNo(true))
        expect {
            bob.life shouldBe 21
            alice.graveyard has marrowSpider
            alice.exile lacks marrowSpider
        }
    }

    // ---- Pinned by Headlamps (Caught in the Brights)

    /** Bob's Ox under Alice's Aura can't attack; Bob's own attacking Vehicle doesn't matter; Alice's Vehicle, attacking Carol, exiles the Ox. */
    // CR 303.4e, 109.5 ("a Vehicle you control": the Aura's controller), 508.3a; CR 508.1c, 704.5m
    @Test
    fun headlampsExileTheOxOnlyWhenTheAurasControllersVehicleAttacks() = scenario(players = 3) {
        turn(number = 1, active = bob)
        bob.battlefield(rivalOx, raider, kite, rivalGrinder)
        alice.battlefield(headlamps, grinder, ox)
        attach(headlamps, rivalOx)
        alice.library("Forest", "Forest")
        carol.library("Forest", "Forest")
        bob.activates(rivalGrinder, choosing = listOf(raider, kite))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { bob.attacks(rivalOx, defender = "carol") }
        bob.attacks(rivalGrinder, defender = "carol")
        expect { stack.isEmpty() }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { rivalOx.zone shouldBe Zone.Battlefield }
        alice.activates(grinder, choosing = listOf(ox))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        alice.attacks(grinder, defender = "carol")
        resolveAll()
        expect {
            bob.exile has rivalOx
            alice.graveyard has headlamps
        }
    }
}
