package arcanum.engine.sets.akh

import arcanum.api.Ability
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.dft.libraries
import arcanum.engine.sets.fra.chooseIfOffered
import arcanum.engine.state.TargetRef
import arcanum.engine.view.AbilityOrigin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** AKH chunk 02: exert. */
class AkhChunk02ExertScenariosTest {
    private val warcaller = Cards.invent("Festival Warcaller", "{2}{R}", "Creature — Human Warrior",
        "If this creature hasn't been exerted this turn, you may exert it as it attacks. When you do, untap all other creatures you control " +
            "and after this phase, there is an additional combat phase. (An exerted creature won't untap during your next untap step.)", "4/1")
    private val champion = Cards.invent("Sheaf-Crop Champion", "{2}{G}{W}", "Creature — Human Warrior",
        "You may exert this creature as it attacks. When you do, untap all other creatures you control. " +
            "(An exerted creature won't untap during your next untap step.)", "4/4")
    private val rammer = Cards.invent("Sheaf-Crop Rammer", "{2}{R}", "Creature — Minotaur Warrior", """
        Haste (This creature can attack and {T} as soon as it comes under your control.)
        You may exert this creature as it attacks. When you do, target creature can't block this turn. (An exerted creature won't untap during your next untap step.)
    """.trimIndent(), "3/2")
    private val scavenger = Cards.invent("Dune Field Scavenger", "{1}{R}", "Creature — Jackal Rogue", """
        You may exert this creature as it attacks. (It won't untap during your next untap step.)
        Whenever you exert a creature, you may discard a card. If you do, draw a card.
    """.trimIndent(), "2/2")
    private val minotaur = Cards.invent("Cinderhorn Minotaur", "{3}{R}", "Creature — Minotaur Warrior",
        "You may exert this creature as it attacks. When you do, it gets +1/+1 and gains menace until end of turn. " +
            "(An exerted creature won't untap during your next untap step. A creature with menace can't be blocked except by two or more creatures.)", "4/3")
    private val initiate = Cards.invent("Honor-Bound Initiate", "{1}{W}", "Creature — Human Warrior",
        "You may exert this creature as it attacks. When you do, it gets +1/+3 and gains lifelink until end of turn. " +
            "(An exerted creature won't untap during your next untap step.)", "3/1")
    private val wyrm = Cards.invent("Gloryflame Wyrm", "{3}{R}{R}", "Creature — Dragon", """
        Flying, haste
        You may exert this creature as it attacks. When you do, it deals 4 damage to target non-Dragon creature an opponent controls. (An exerted creature won't untap during your next untap step.)
    """.trimIndent(), "4/4")
    private val brawler = Cards.invent("Cowled Brawler", "{2}{G}", "Creature — Snake Warrior",
        "You may exert this creature as it attacks. When you do, it gets +2/+2 until end of turn. " +
            "(An exerted creature won't untap during your next untap step.)", "3/2")
    private val twins = Cards.invent("Truecrest Twins", "{4}{R}", "Creature — Jackal Warrior", """
        You may exert this creature as it attacks. (It won't untap during your next untap step.)
        Whenever you exert a creature, creatures you control get +1/+0 until end of turn.
    """.trimIndent(), "4/4")
    private val secondWind = Cards.invent("Second Wind Chant", "{W}", "Instant", "Untap target creature.")
    private val wyrmling = Cards.invent("Ashen Wyrmling", "{1}{R}", "Creature — Dragon", "", "2/2")
    private val ox = Cards.invent("Sandstrider Ox", "{2}{W}", "Creature — Ox", "", "3/3")
    private val heron = Cards.invent("Reedmarsh Heron", "{2}{U}", "Creature — Bird", "", "3/3")
    private val hyena = Cards.invent("Duststorm Hyena", "{2}{R}", "Creature — Hyena", "", "3/3")

    /** The origin of [name]'s "you may exert this creature as it attacks" (CR 508.1g). */
    private fun Scenario.exertOrigin(name: String): AbilityOrigin = view()[card(name)]!!.characteristics!!.abilities.first { inst ->
        (inst.ability as? Ability.Static)?.mechanics?.any { it is Mechanic.AsAttacks } == true
    }.origin

    /** [player]'s [exerting] creatures attack [defender] paying their exert costs (CR 508.1g), [others] attack it without. */
    private fun Scenario.attack(exerting: List<String>, others: List<String> = emptyList(), player: ScenarioPlayer = alice,
                                defender: ScenarioPlayer = bob) =
        perform(Input.DeclareAttackers(player.id, exerting.map { Attack(card(it), TargetRef.Player(defender.id), paying = listOf(exertOrigin(it))) } +
            others.map { Attack(card(it), TargetRef.Player(defender.id)) }))

    // CR 701.43d, 603.12: exerting it untaps your other creatures, not this one (CR 701.26b) nor another player's; CR 500.8: a combat phase is
    // added right after this one, where the untapped creature attacks again
    @Test
    fun warcallerUntapsYourOtherCreaturesAndAddsACombatPhase() = scenario(players = 3) {
        libraries()
        alice.battlefield(warcaller, ox)
        carol.battlefield(heron, tapped = true)
        advanceTo(TurnStep.DeclareAttackers)
        attack(exerting = listOf(warcaller), others = listOf(ox))
        resolveAll()
        expect {
            ox.tapped shouldBe false
            warcaller.tapped shouldBe true
            heron.tapped shouldBe true
        }
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 13 }
        allPass()
        assertEquals(TurnStep.BeginningOfCombat, state.turn.step)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ox, defender = "bob")
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 10 }
    }

    // CR 701.43b: a permanent can be exerted again in a turn, but this one's condition stops it: untapped for the added combat it attacks again,
    // yet the optional cost isn't offered (CR 508.1g), so there is no third combat phase
    @Test
    fun warcallerCantBeExertedTwiceInATurn() = scenario {
        libraries()
        alice.battlefield(warcaller, "Plains")
        alice.hand(secondWind)
        advanceTo(TurnStep.DeclareAttackers)
        attack(exerting = listOf(warcaller))
        resolveAll()
        advanceTo(TurnStep.EndOfCombat)
        alice.casts(secondWind, target = warcaller)
        allPass()
        expect { warcaller.tapped shouldBe false }
        allPass()
        assertEquals(TurnStep.BeginningOfCombat, state.turn.step)
        advanceTo(TurnStep.DeclareAttackers)
        val refused = assertFailsWith<IllegalArgumentException> { attack(exerting = listOf(warcaller)) }
        assertTrue(refused.message.orEmpty().contains("no optional cost to attack"), "refused for another reason: ${refused.message}")
        attack(exerting = emptyList(), others = listOf(warcaller))
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 12 }
        allPass()
        assertEquals(TurnStep.PostcombatMain, state.turn.step)
    }

    // CR 603.12, 607.2h, 701.43d: "When you do" is a triggered ability put on the Stack once the cost is paid (audit: a false alarm): the other
    // attacker stays tapped until it resolves
    @Test
    fun championsUntapIsATriggerOnTheStack() = scenario {
        libraries()
        alice.battlefield(champion, ox)
        advanceTo(TurnStep.DeclareAttackers)
        attack(exerting = listOf(champion), others = listOf(ox))
        expect {
            stack.size shouldBe 1
            ox.tapped shouldBe true
        }
        resolveAll()
        expect {
            ox.tapped shouldBe false
            champion.tapped shouldBe true
        }
    }

    // CR 603.12, 607.2h: the bonus comes when the linked trigger resolves, not as the cost is paid (audit: a false alarm); CR 702.111b: then a
    // single creature can't block it
    @Test
    fun minotaurGetsItsBonusWhenItsTriggerResolves() = scenario {
        libraries()
        alice.battlefield(minotaur)
        bob.battlefield(heron)
        advanceTo(TurnStep.DeclareAttackers)
        attack(exerting = listOf(minotaur))
        expect {
            stack.size shouldBe 1
            minotaur.power shouldBe 4
            minotaur lacksKeyword Keyword.Menace.kind
        }
        resolveAll()
        expect {
            minotaur.power shouldBe 5
            minotaur.toughness shouldBe 4
            minotaur hasKeyword Keyword.Menace.kind
        }
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(heron to minotaur) }
    }

    // CR 702.10b: with haste it attacks the turn it was cast; CR 603.12, 509.1b: exerting it, the creature targeted can't block this turn and
    // the other one still can
    @Test
    fun rammerAttacksAtOnceAndStopsTheTargetedBlocker() = scenario {
        libraries()
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(rammer)
        bob.battlefield(heron, hyena)
        alice.casts(rammer)
        allPass()
        advanceTo(TurnStep.DeclareAttackers)
        attack(exerting = listOf(rammer))
        targets(heron)
        resolveAll()
        expect {
            heron hasMechanic { it is Mechanic.CantBlock }
            hyena lacksMechanic { it is Mechanic.CantBlock }
        }
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(heron to rammer) }
    }

    // CR 701.43a, 603.2: each creature you exert is an event of its own, this one included, so two exerted creatures rummage twice; CR 118.12:
    // a card discarded, a card drawn
    @Test
    fun scavengerRummagesForEachCreatureYouExert() = scenario {
        libraries()
        alice.battlefield(scavenger, brawler)
        alice.hand("Plains", "Swamp")
        advanceTo(TurnStep.DeclareAttackers)
        attack(exerting = listOf(scavenger, brawler))
        resolveAll()
        while (pending is Decision.May) {
            may(true)
            chooseIfOffered("Plains")
            chooseIfOffered("Swamp")
            resolveAll()
        }
        expect {
            alice.graveyard has "Plains"
            alice.graveyard has "Swamp"
            alice.hand.size shouldBe 2
            brawler.power shouldBe 5
        }
    }

    // CR 701.43a: "whenever you exert": an opponent exerting a creature doesn't trigger it
    @Test
    fun anOpponentExertingDoesntTriggerTheScavenger() = scenario {
        turn(number = 2, active = bob)
        libraries()
        alice.battlefield(scavenger)
        alice.hand("Plains")
        bob.battlefield(brawler)
        advanceTo(TurnStep.DeclareAttackers)
        attack(exerting = listOf(brawler), player = bob, defender = alice)
        resolveAll()
        expect {
            alice.hand has "Plains"
            brawler.power shouldBe 5
        }
        assertTrue(pending !is Decision.May)
    }

    // CR 701.43a, 603.2: two creatures exerted trigger it twice; CR 611.2c: each time, the creatures you control as it resolves get +1/+0,
    // one that doesn't attack too
    @Test
    fun twinsPumpYourCreaturesEachTimeYouExert() = scenario {
        libraries()
        alice.battlefield(twins, brawler, ox)
        advanceTo(TurnStep.DeclareAttackers)
        attack(exerting = listOf(twins, brawler))
        resolveAll()
        expect {
            twins.power shouldBe 6
            brawler.power shouldBe 7
            brawler.toughness shouldBe 4
            ox.power shouldBe 5
        }
    }

    // CR 702.10b: haste; CR 603.12, 115.1: the 4 damage targets a non-Dragon creature of any opponent, here carol's while it attacks bob; a
    // Dragon and alice's own creatures aren't legal targets
    @Test
    fun wyrmBurnsANonDragonOfAnyOpponent() = scenario(players = 3) {
        libraries()
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", ox)
        alice.hand(wyrm)
        bob.battlefield(heron)
        carol.battlefield(hyena, wyrmling)
        alice.casts(wyrm)
        allPass()
        advanceTo(TurnStep.DeclareAttackers)
        attack(exerting = listOf(wyrm))
        val options = decision<Decision.Targets>().options
        assertEquals(setOf(target(heron), target(hyena)), options.toSet())
        targets(hyena)
        resolveAll()
        expect {
            hyena.zone shouldBe Zone.Graveyard
            heron.zone shouldBe Zone.Battlefield
        }
    }

    // CR 603.12, 613.4c: exerted, it is a 4/4 until end of turn; CR 702.15b: its combat damage gains alice that much life
    @Test
    fun initiateGrowsAndGainsLifeWithItsDamage() = scenario {
        libraries()
        alice.battlefield(initiate)
        advanceTo(TurnStep.DeclareAttackers)
        attack(exerting = listOf(initiate))
        resolveAll()
        expect {
            initiate.power shouldBe 4
            initiate.toughness shouldBe 4
            initiate hasKeyword Keyword.Lifelink.kind
        }
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 16
            alice.life shouldBe 24
        }
    }
}
