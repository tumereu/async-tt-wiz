package arcanum.engine.sets.dka

import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

/** DKA chunk 04: undying (CR 702.93) with what the rest of the card does as it returns: a trigger on creatures entering from your graveyard, entering
 * tapped, haste, an additional cost, limits on blocking, and counters that take the +1/+1 counter away. */
class DkaChunk04UndyingScenariosTest {
    private val fiend = Cards.invent("Fiend of the Ashen Pit", "{5}{R}", "Creature — Devil", """
        Undying
        Whenever this creature or another creature enters from your graveyard, that creature deals damage equal to its power to any target.
    """, "4/2")
    private val herald = Cards.invent("Herald of the Stitcher", "{B}{B}{B}", "Creature — Zombie", """
        This creature enters tapped.
        When this creature enters, target opponent loses 2 life.
        Undying
    """, "3/2")
    private val pyreWolf = Cards.invent("Cinderheart Wolf", "{2}{R}", "Creature — Wolf", """
        Whenever this creature attacks, creatures you control gain menace until end of turn. (They can't be blocked except by two or more creatures.)
        Undying
    """, "1/1")
    private val stitchling = Cards.invent("Tireless Stitchling", "{3}{U}{U}", "Creature — Zombie", """
        As an additional cost to cast this spell, exile a creature card from your graveyard.
        Undying
    """, "4/4")
    private val ghoul = Cards.invent("Eyeless Ghoul", "{3}{B}", "Creature — Zombie Soldier", """
        This creature can't block.
        Undying
    """, "2/2")
    private val galeGeist = Cards.invent("Galebound Geist", "{1}{U}{U}", "Creature — Spirit", """
        Flying
        This creature can block only creatures with flying.
        Undying
    """, "2/2")
    private val briarGeist = Cards.invent("Briarroot Geist", "{G}{G}", "Creature — Spirit", """
        Haste
        Undying
    """, "2/1")
    private val cub = Cards.invent("Springheath Cub", "{G}", "Creature — Wolf", "Undying", "1/1")

    private val bear = Cards.invent("Dka04 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Dka04 Ox", "{3}{G}", "Creature — Ox", "", "2/4")
    private val elk = Cards.invent("Dka04 Elk", "{3}{G}", "Creature — Elk", "", "3/3")
    private val hawk = Cards.invent("Dka04 Hawk", "{W}", "Creature — Bird", "Flying", "1/1")
    private val chaplain = Cards.invent("Dka04 Chaplain", "{2}{W}", "Creature — Human Cleric", "Lifelink", "3/2")
    private val revenant = Cards.invent("Dka04 Revenant", "{0}", "Creature — Spirit", "You may cast this card from your graveyard.", "2/2")
    private val slay = Cards.invent("Dka04 Slay", "{0}", "Instant", "Destroy target creature.")
    private val scour = Cards.invent("Dka04 Scour", "{0}", "Instant", "Exile target card from a graveyard.")
    private val recall = Cards.invent("Dka04 Recall", "{0}", "Sorcery", "Return target creature card from your graveyard to the battlefield.")
    private val muster = Cards.invent("Dka04 Muster", "{0}", "Sorcery", "Return all creature cards from your graveyard to the battlefield.")
    private val theft = Cards.invent("Dka04 Theft", "{0}", "Sorcery", "Put target creature card from a graveyard onto the battlefield under your control.")
    private val wither = Cards.invent("Dka04 Wither", "{0}", "Instant", "Put a -1/-1 counter on target creature.")
    private val blight = Cards.invent("Dka04 Blight", "{0}", "Instant", "Put two -1/-1 counters on target creature.")

    private val plus = CounterKind.PowerToughness(1, 1)
    private val minus = CounterKind.PowerToughness(-1, -1)

    private fun Scenario.lives() = players.map { it.life }

    /** The trigger on a creature entering from a graveyard asks [player], its controller, for a target: [name]. */
    private fun Scenario.damageTarget(player: ScenarioPlayer, name: String) {
        assertEquals(player.id, assertIs<Decision.Targets>(pending).player)
        targets(name)
    }

    /** Attacks with [names] and passes on until the blocks are declared. */
    private fun Scenario.attackToBlocks(vararg names: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(*names)
        resolveAll()
        allPass()
        assertEquals(TurnStep.DeclareBlockers, state.turn.step)
    }

    // ---- "Whenever this creature or another creature enters from your graveyard"

    // CR 603.6a, 702.93a: it sees itself return, with the counter on it; the second time it stays in the graveyard and nothing enters
    @Test
    fun theFiendDealsDamageAsUndyingReturnsIt() = scenario {
        alice.battlefield(fiend)
        alice.hand(slay, slay)
        alice.casts(slay, target = fiend)
        resolveAll()
        damageTarget(alice, "bob")
        resolveAll()
        expect {
            alice.battlefield has fiend
            fiend.counters(plus) shouldBe 1
            lives() shouldBe listOf(20, 15)
        }
        alice.casts(slay, target = fiend)
        resolveAll()
        assertNull(pending)
        expect {
            alice.graveyard has fiend
            lives() shouldBe listOf(20, 15)
        }
    }

    // CR 120.3f: the creature that entered is the source, so its lifelink counts; CR 608.2h: killed in response, it deals the power it last had
    @Test
    fun theCreatureThatEnteredDealsTheDamageAlsoOnceItHasLeft() = scenario(players = 3) {
        alice.battlefield(fiend)
        alice.graveyard(chaplain)
        alice.hand(recall)
        bob.hand(slay)
        alice.casts(recall, target = chaplain)
        resolveAll()
        damageTarget(alice, "carol")
        alice.passes()
        bob.casts(slay, target = chaplain)
        resolveAll()
        expect {
            alice.graveyard has chaplain
            lives() shouldBe listOf(23, 20, 17)
        }
    }

    // CR 603.6a: from your graveyard under another player's control; the source is that player's creature, so they gain the life
    @Test
    fun aCreatureTakenFromYourGraveyardTriggersIt() = scenario(players = 3) {
        alice.battlefield(fiend)
        alice.graveyard(chaplain)
        bob.hand(theft)
        turn(active = bob)
        bob.casts(theft, target = chaplain)
        resolveAll()
        damageTarget(alice, "carol")
        resolveAll()
        expect {
            chaplain.controller shouldBe bob.id
            lives() shouldBe listOf(20, 23, 17)
        }
    }

    // CR 400.3: another player's graveyard isn't yours, whoever gets the creature
    @Test
    fun aCreatureFromAnotherGraveyardDoesNot() = scenario(players = 3) {
        alice.battlefield(fiend)
        alice.hand(theft)
        bob.graveyard(bear)
        alice.casts(theft, target = bear)
        resolveAll()
        assertNull(pending)
        expect {
            bear.controller shouldBe alice.id
            lives() shouldBe listOf(20, 20, 20)
        }
    }

    // CR 603.6a, 400.3: whoever takes the Fiend itself from your graveyard doesn't take it from theirs
    @Test
    fun aFiendTakenByAnOpponentDoesNotSeeItselfEnter() = scenario {
        alice.graveyard(fiend)
        bob.hand(theft)
        turn(active = bob)
        bob.casts(theft, target = fiend)
        resolveAll()
        assertNull(pending)
        expect {
            fiend.controller shouldBe bob.id
            lives() shouldBe listOf(20, 20)
        }
    }

    // CR 601.2a, 608.3: a creature cast from the graveyard, like one cast from the hand, enters from the Stack
    @Test
    fun aCreatureCastFromTheGraveyardOrTheHandDoesNot() = scenario {
        alice.battlefield(fiend, "Forest", "Forest")
        alice.graveyard(revenant)
        alice.hand(bear)
        alice.casts(revenant)
        resolveAll()
        assertNull(pending)
        alice.casts(bear)
        resolveAll()
        assertNull(pending)
        expect {
            alice.battlefield has revenant
            alice.battlefield has bear
            lives() shouldBe listOf(20, 20)
        }
    }

    // CR 603.6a, 603.2c: entering together with others it sees each of them and itself
    @Test
    fun theFiendSeesWhatEntersWithIt() = scenario {
        alice.graveyard(fiend, bear)
        alice.hand(muster)
        alice.casts(muster)
        resolveAll()
        damageTarget(alice, "bob")
        resolveAll()
        damageTarget(alice, "bob")
        resolveAll()
        assertNull(pending)
        expect { lives() shouldBe listOf(20, 14) }
    }

    // CR 702.93a: it returns under its owner's control, so the owner's trigger sees it come from their own graveyard
    @Test
    fun aStolenFiendReturnsToItsOwner() = scenario {
        alice.battlefield(fiend)
        alice.hand(slay)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(fiend), duration = Duration.Indefinitely)
        expect { fiend.controller shouldBe bob.id }
        alice.casts(slay, target = fiend)
        resolveAll()
        damageTarget(alice, "bob")
        resolveAll()
        expect {
            fiend.controller shouldBe alice.id
            fiend.counters(plus) shouldBe 1
            lives() shouldBe listOf(20, 15)
        }
    }

    // ---- Undying with the rest of the card

    // CR 614.1d, 603.6a: returned, it enters tapped again and its trigger asks for an opponent again
    @Test
    fun theHeraldReturnsTapped() = scenario(players = 3) {
        alice.battlefield(herald)
        alice.hand(slay)
        alice.casts(slay, target = herald)
        resolveAll()
        assertEquals(2, assertIs<Decision.Targets>(pending).options.size)
        targets("carol")
        resolveAll()
        expect {
            herald.tapped shouldBe true
            herald.power shouldBe 4
            lives() shouldBe listOf(20, 20, 18)
        }
    }

    // CR 702.111b: one creature can't block a creature with menace, two can
    @Test
    fun theWolfGivesTheOthersMenace() = scenario {
        alice.battlefield(pyreWolf, bear)
        bob.battlefield(ox, elk)
        attackToBlocks(pyreWolf, bear)
        assertFailsWith<IllegalArgumentException> { bob.blocks(ox to bear) }
        bob.blocks(ox to bear, elk to bear)
    }

    // CR 113.7a, 611.2c: the trigger resolves without the Wolf that attacked; the Wolf back by then is a creature you control, no longer attacking (CR 506.4)
    @Test
    fun theWolfKilledInResponseIsBackForItsTrigger() = scenario {
        alice.battlefield(pyreWolf, bear)
        alice.hand(slay)
        bob.battlefield(ox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(pyreWolf)
        alice.casts(slay, target = pyreWolf)
        resolveAll()
        expect {
            pyreWolf.counters(plus) shouldBe 1
            pyreWolf hasKeyword Keyword.Menace.kind
            bear hasKeyword Keyword.Menace.kind
        }
        advanceTo(TurnStep.PostcombatMain)
        expect { lives() shouldBe listOf(20, 20) }
    }

    // CR 601.2b: a creature card of your choice is exiled to cast it; returned by undying it isn't cast, so nothing more is exiled
    @Test
    fun theStitchlingExilesACardOnlyToBeCast() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        alice.graveyard(bear, ox)
        alice.hand(stitchling, slay)
        alice.casts(stitchling, choosing = listOf(ox))
        resolveAll()
        expect {
            alice.battlefield has stitchling
            alice.exile has ox
            alice.graveyard has bear
        }
        alice.casts(slay, target = stitchling)
        resolveAll()
        expect {
            alice.battlefield has stitchling
            stitchling.counters(plus) shouldBe 1
            alice.graveyard has bear
        }
    }

    // CR 509.1b
    @Test
    fun theGhoulCantBlock() = scenario {
        alice.battlefield(bear)
        bob.battlefield(ghoul, ox)
        attackToBlocks(bear)
        assertFailsWith<IllegalArgumentException> { bob.blocks(ghoul to bear) }
        bob.blocks(ox to bear)
    }

    // CR 509.1b, 702.9b
    @Test
    fun theGaleboundGeistBlocksOnlyFlyers() = scenario {
        alice.battlefield(bear, hawk)
        bob.battlefield(galeGeist)
        attackToBlocks(bear, hawk)
        assertFailsWith<IllegalArgumentException> { bob.blocks(galeGeist to bear) }
        bob.blocks(galeGeist to hawk)
    }

    // CR 302.6, 702.10b: back this turn, its haste lets it attack at once
    @Test
    fun theBriarrootGeistAttacksTheTurnItReturns() = scenario {
        alice.battlefield(briarGeist)
        alice.hand(slay)
        alice.casts(slay, target = briarGeist)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(briarGeist)
        advanceTo(TurnStep.PostcombatMain)
        expect { lives() shouldBe listOf(20, 17) }
    }

    // ---- Undying and counters

    // CR 704.5q: a -1/-1 counter takes the +1/+1 counter with it, so undying works again
    @Test
    fun aCounterTakenAwayLetsItReturnAgain() = scenario {
        alice.battlefield(cub, counters = listOf(plus to 1))
        alice.hand(wither, slay)
        alice.casts(wither, target = cub)
        resolveAll()
        expect {
            cub.counters(plus) shouldBe 0
            cub.counters(minus) shouldBe 0
        }
        alice.casts(slay, target = cub)
        resolveAll()
        expect {
            alice.battlefield has cub
            cub.counters(plus) shouldBe 1
        }
    }

    // CR 704.3, 704.5f, 704.5q: it dies as the counters go, all at once, so it last had its +1/+1 counter and stays dead (CR 603.10a)
    @Test
    fun dyingOfMinusCountersWithAPlusCounterItStays() = scenario {
        alice.battlefield(cub, counters = listOf(plus to 1))
        alice.hand(blight)
        alice.casts(blight, target = cub)
        resolveAll()
        expect {
            alice.graveyard has cub
            alice.battlefield lacks cub
        }
    }

    // CR 400.7: exiled from the graveyard in response, it isn't found there
    @Test
    fun exiledInResponseItStaysExiled() = scenario {
        alice.battlefield(cub)
        alice.hand(slay)
        bob.hand(scour)
        alice.casts(slay, target = cub)
        allPass()
        assertEquals(1, state.stack.size)
        alice.passes()
        bob.casts(scour, target = cub)
        resolveAll()
        expect { cub.zone shouldBe Zone.Exile }
    }
}
