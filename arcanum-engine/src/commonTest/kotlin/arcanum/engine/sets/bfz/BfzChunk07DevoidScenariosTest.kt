package arcanum.engine.sets.bfz

import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dft.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ogw.OgwPlain
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/*
 * BFZ chunk 07: devoid cards (CR 702.114) that look for colorless creatures and spells (CR 105.2c) or use Eldrazi Scions, and a spell with one or
 * both of two modes that exiles what would die.
 */
class BfzChunk07DevoidScenariosTest {
    private val eviction = Cards.invent("Savage Eviction", "{2}{U}{R}", "Instant", """
        Devoid (This card has no color.)
        Choose one or both —
        • Return target spell or creature to its owner's hand.
        • Savage Eviction deals 2 damage to target creature or planeswalker. If that creature or planeswalker would die this turn, exile it instead.
    """)
    private val offspring = Cards.invent("Summon the Offspring", "{2}{G}", "Sorcery", """
        Devoid (This card has no color.)
        Create two 1/1 colorless Eldrazi Scion creature tokens. They have "Sacrifice this token: Add {C}."
    """)
    private val ossuary = Cards.invent("Ossuary Sifter", "{1}{B}{G}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        When this creature enters, create a 1/1 colorless Eldrazi Scion creature token. It has "Sacrifice this token: Add {C}."
        Whenever another creature you control dies, scry 1. (Look at the top card of your library. You may put that card on the bottom.)
    """, "2/3")
    private val subjugator = Cards.invent("Subjugator Drone", "{2}{B}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        Ingest (Whenever this creature deals combat damage to a player, that player exiles the top card of their library.)
        When this creature enters, if you control another colorless creature, each opponent loses 2 life.
    """, "3/2")
    private val smotherer = Cards.invent("Smotherer of Hope", "{5}{U}", "Creature — Eldrazi", """
        Devoid (This card has no color.)
        When this creature enters, create two 1/1 colorless Eldrazi Scion creature tokens. They have "Sacrifice this token: Add {C}."
        Sacrifice an Eldrazi Scion: Tap target creature.
    """, "5/5")
    private val stalker = Cards.invent("Ash Stalker", "{2}{B}{R}", "Creature — Eldrazi", """
        Devoid (This card has no color.)
        Haste
        At the beginning of each end step, if you control no other colorless creatures, return this creature to its owner's hand.
    """, "5/3")
    private val harbinger = Cards.invent("Harbinger of Carnage", "{B}{R}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        {1}: Target colorless creature gains haste until end of turn.
    """, "3/2")
    private val void = Cards.invent("Out of the Void", "{3}{G}", "Enchantment", """
        Devoid (This card has no color.)
        At the beginning of your upkeep, create a 1/1 colorless Eldrazi Scion creature token. It has "Sacrifice this token: Add {C}."
        {1}{G}, Sacrifice this enchantment: Search your library for an Eldrazi card, reveal it, put it into your hand, then shuffle.
    """)
    private val tomb = Cards.invent("Tomb Spawning", "{2}{B}", "Instant", """
        Devoid (This card has no color.)
        Target opponent exiles a card from their graveyard. You create a 1/1 colorless Eldrazi Scion creature token. It has "Sacrifice this token: Add {C}."
        Draw a card.
    """)
    private val herald = Cards.invent("Herald of the Distortion", "{1}{U}{R}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        Colorless spells you cast cost {1} less to cast.
    """, "2/4")
    private val amiss = Cards.invent("Dreadfully Amiss", "{1}{U}", "Instant", """
        Devoid (This card has no color.)
        Counter target creature spell with mana value 4 or less. If that spell is countered this way, exile it instead of putting it into its owner's graveyard.
    """)

    private fun ScenarioPlayer.lands(name: String, count: Int) = battlefield(*Array(count) { name })
    private fun Scenario.scions(): Int = tokens(OgwPlain.SCION).size
    private fun Scenario.priorityTo(player: ScenarioPlayer) { while (state.priority.holder != player.id) passPriority() }

    // ---- "Choose one or both" (CR 700.2)

    // CR 700.2d, 608.2c, 614.6: both modes, each on its own target: the spell goes to its owner's hand, the creature is exiled, not put into a graveyard
    @Test
    fun bothModesEachWithItsOwnTarget() = scenario {
        turn(number = 2, active = bob)
        alice.lands("Island", 2)
        alice.lands("Mountain", 2)
        alice.hand(eviction)
        bob.lands("Mountain", 3)
        bob.battlefield(Plain.bear)
        bob.hand(Plain.ogre)
        bob.casts(Plain.ogre)
        priorityTo(alice)
        alice.casts(eviction, modes = listOf(0, 1), targets = listOf(Plain.ogre, Plain.bear))
        resolveAll()
        expect {
            bob.hand.names shouldBe listOf(Plain.ogre)
            bob.exile.names shouldBe listOf(Plain.bear)
            bob.graveyard.isEmpty()
        }
    }

    // CR 614.1a, 700.4: what survives the 2 damage is exiled when something else kills it later this turn, a creature. A planeswalker put into the
    // graveyard dies too (CR 700.4)
    @Test
    fun exiledWhenAnythingKillsItLaterThisTurn() = listOf(Plain.ogre, Plain.walker).forEach { victim ->
        scenario {
            alice.lands("Island", 2)
            alice.lands("Mountain", 3)
            alice.hand(eviction, Plain.shock)
            if (victim == Plain.walker) bob.battlefield(victim, counters = listOf(arcanum.api.CounterKind.Loyalty to 3)) else bob.battlefield(victim)
            alice.casts(eviction, modes = listOf(1), target = victim, paying = listOf("Island", "Island#1", "Mountain", "Mountain#1"))
            resolveAll()
            expect { victim.zone shouldBe Zone.Battlefield }
            alice.casts(Plain.shock, target = victim)
            resolveAll()
            expect { bob.exile.names shouldBe listOf(victim) }
        }
    }

    // CR 115.3: "target" is written twice, so one creature may be both; returned first, it is dealt no damage (CR 608.2c, 400.7)
    @Test
    fun oneCreatureForBothModes() = scenario {
        alice.lands("Island", 2)
        alice.lands("Mountain", 2)
        alice.hand(eviction)
        bob.battlefield(Plain.bear)
        alice.casts(eviction, modes = listOf(0, 1), targets = listOf(Plain.bear, Plain.bear))
        resolveAll()
        expect {
            bob.hand.names shouldBe listOf(Plain.bear)
            bob.exile.isEmpty()
        }
    }

    // ---- "Another colorless creature" (CR 105.2c, 603.4)

    // CR 603.4: only a colorless creature of yours other than the Drone itself; a colored creature, a colorless artifact or an opponent's doesn't count
    @Test
    fun eachOpponentLosesLifeWithAnotherColorlessCreature() = listOf(true, false).forEach { another ->
        scenario(players = 3) {
            alice.battlefield(Plain.bear, Plain.idol)
            if (another) alice.battlefield(harbinger)
            alice.lands("Swamp", 3)
            alice.hand(subjugator)
            bob.battlefield(Plain.golem)
            alice.casts(subjugator)
            resolve()
            expect { stack.size shouldBe (if (another) 1 else 0) }
            resolveAll()
            val life = if (another) 18 else 20
            expect {
                subjugator.zone shouldBe Zone.Battlefield
                listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, life, life)
            }
        }
    }

    // CR 603.4: the condition is checked again as the ability resolves
    @Test
    fun noLifeIsLostOnceTheOtherCreatureIsGone() = scenario {
        alice.battlefield(Plain.golem)
        alice.lands("Swamp", 4)
        alice.hand(subjugator, Plain.doom)
        alice.casts(subjugator)
        resolve()
        expect { stack.size shouldBe 1 }
        alice.casts(Plain.doom, target = Plain.golem)
        resolveAll()
        expect {
            Plain.golem.zone shouldBe Zone.Graveyard
            bob.life shouldBe 20
        }
    }

    // CR 603.4, 513.1: it stays while another colorless creature is there, and returns at an opponent's end step too once that one is gone
    @Test
    fun theStalkerReturnsAtAnyEndStepWhenAlone() = scenario {
        alice.battlefield(stalker, Plain.golem)
        alice.lands("Swamp", 1)
        alice.hand(Plain.doom)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        advanceTo(TurnStep.End)
        expect { stack.isEmpty() }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        priorityTo(alice)
        alice.casts(Plain.doom, target = Plain.golem)
        resolveAll()
        expect { stalker.zone shouldBe Zone.Battlefield }
        advanceTo(TurnStep.End)
        resolveAll()
        expect { alice.hand.names shouldBe listOf(stalker) }
    }

    // CR 603.4: a Scion made in response keeps it on the battlefield
    @Test
    fun aScionMadeInResponseKeepsTheStalker() = scenario {
        alice.battlefield(stalker)
        alice.lands("Swamp", 3)
        alice.hand(tomb)
        alice.library("Island", "Island")
        advanceTo(TurnStep.End)
        expect { stack.size shouldBe 1 }
        alice.casts(tomb, target = "bob")
        resolveAll()
        assertEquals(1, scions())
        expect { stalker.zone shouldBe Zone.Battlefield }
    }

    // CR 400.3, 109.5: "you" is its controller, whose creatures count; it goes to its owner's hand
    @Test
    fun aStolenStalkerReturnsToItsOwner() = scenario {
        bob.battlefield(stalker, Plain.golem)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(stalker), duration = Duration.Indefinitely)
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            bob.hand.names shouldBe listOf(stalker)
            alice.hand.isEmpty()
        }
    }

    // CR 115.1, 702.10b: any colorless creature, itself and an opponent's too, never a colored one; a summoning-sick one can attack
    @Test
    fun hasteForAColorlessCreature() = scenario {
        alice.battlefield(harbinger, Plain.bear, "Mountain")
        alice.battlefield(Plain.golem, sick = true)
        bob.battlefield(stalker, Plain.elf)
        alice.activates(harbinger)
        assertEquals(setOf(harbinger, Plain.golem, stalker).map { target(it) }.toSet(), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(target(Plain.golem))))
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.golem)
        expect { Plain.golem.tapped shouldBe true }
    }

    // ---- Colorless spells cost less (CR 601.2f, 118.7a)

    // CR 105.2c, 702.114a: artifacts and devoid spells, not colored ones; only the generic part of the cost, and only for the Herald's controller
    @Test
    fun colorlessSpellsCostLess() {
        fun offered(vararg lands: String, mine: Boolean = true): Set<String?> {
            var seen = emptySet<String?>()
            scenario {
                (if (mine) alice else bob).battlefield(herald)
                alice.battlefield(*lands)
                alice.hand(Plain.idol, Plain.golem, Plain.bear, offspring, harbinger)
                seen = castable().toSet()
            }
            return seen
        }
        assertEquals(setOf<String?>(Plain.idol), offered("Forest"))
        assertEquals(setOf<String?>(Plain.idol), offered("Swamp"), "{B}{R} has no generic mana to reduce")
        assertEquals(setOf<String?>(Plain.idol, Plain.golem, Plain.bear, offspring), offered("Forest", "Forest"))
        assertEquals(setOf<String?>(Plain.idol, Plain.bear), offered("Forest", "Forest", mine = false))
    }

    // ---- Eldrazi Scions (CR 111.4)

    // CR 602.2b, 603.3, 701.22a: only a Scion pays, not another Eldrazi; the Scion dying triggers the Sifter, whose scry resolves first
    @Test
    fun aScionSacrificedTapsACreatureAndScries() = scenario {
        alice.battlefield(ossuary)
        alice.lands("Island", 6)
        alice.hand(smotherer)
        alice.library(Plain.bear, Plain.elf)
        bob.battlefield(Plain.giant)
        alice.casts(smotherer)
        resolveAll()
        assertEquals(2, scions())
        alice.activates(smotherer, target = Plain.giant, choosing = listOf(OgwPlain.SCION))
        assertEquals(1, scions())
        expect { stack.size shouldBe 2 }
        playOut(Plain.bear)
        expect {
            Plain.giant.tapped shouldBe true
            alice.library.names shouldBe listOf(Plain.elf, Plain.bear)
        }
    }

    // CR 603.2: neither an opponent's creature nor the Sifter itself is "another creature you control"
    @Test
    fun otherDeathsDontScry() = scenario {
        alice.battlefield(ossuary)
        alice.lands("Swamp", 2)
        alice.hand(Plain.doom, Plain.doom)
        alice.library(Plain.bear, Plain.elf)
        bob.battlefield(Plain.giant)
        listOf(Plain.giant, ossuary).forEach { victim ->
            alice.casts(Plain.doom, target = victim)
            resolve()
            expect {
                victim.zone shouldBe Zone.Graveyard
                stack.isEmpty()
            }
        }
    }

    // CR 503.1a, 701.23a: a Scion on your upkeep only; the search finds an Eldrazi card, nothing else
    @Test
    fun aScionEachUpkeepAndAnEldraziCard() = scenario {
        alice.battlefield(void)
        alice.lands("Forest", 2)
        alice.library("Island", Plain.bear, harbinger, "Island")
        bob.library("Island", "Island")
        advanceTo(TurnStep.Draw, turn = 2)
        assertEquals(0, scions())
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        assertEquals(1, scions())
        alice.activates(void)
        if (pending is Decision.ManaPayment) playOut()
        expect { void.zone shouldBe Zone.Graveyard }
        allPass()
        assertFails { alice.chooses(Plain.bear) }
        alice.chooses(harbinger)
        resolveAll()
        expect { alice.hand.names shouldBe listOf(harbinger) }
    }

    // CR 608.2d: the target opponent chooses which of their cards is exiled, the caster gets the Scion and the card
    @Test
    fun theOpponentChoosesTheCardToExile() = scenario(players = 3) {
        alice.lands("Swamp", 3)
        alice.hand(tomb)
        alice.graveyard(Plain.idol)
        alice.library("Island", "Island")
        bob.graveyard(Plain.bear, Plain.ogre)
        carol.graveyard(Plain.elf)
        alice.casts(tomb, target = "bob")
        allPass()
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        bob.chooses(Plain.ogre)
        resolveAll()
        expect {
            bob.exile.names shouldBe listOf(Plain.ogre)
            bob.graveyard.names shouldBe listOf(Plain.bear)
            carol.graveyard.names shouldBe listOf(Plain.elf)
            OgwPlain.SCION.controller shouldBe alice.id
            alice.hand.names shouldBe listOf("Island")
        }
    }

    // CR 609.3: with an empty graveyard the rest still happens
    @Test
    fun anEmptyGraveyardStopsNothingElse() = scenario {
        alice.lands("Swamp", 3)
        alice.hand(tomb)
        alice.library("Island", "Island")
        alice.casts(tomb, target = "bob")
        resolveAll()
        assertEquals(1, scions())
        expect { alice.hand.names shouldBe listOf("Island") }
    }

    // ---- Countered and exiled

    // CR 701.6a, 614.6, 202.3: mana value 3 is countered and exiled; mana value 5 or a noncreature spell is no target
    @Test
    fun onlyACheapCreatureSpellIsCounteredAndExiled() = listOf(Plain.ogre, Plain.giant, Plain.idol).forEach { spell ->
        scenario {
            turn(number = 2, active = bob)
            alice.lands("Island", 2)
            alice.hand(amiss)
            bob.lands("Mountain", 3)
            bob.lands("Forest", 2)
            bob.hand(spell)
            bob.casts(spell)
            priorityTo(alice)
            if (spell == Plain.ogre) {
                assertTrue(amiss in castable())
                alice.casts(amiss, target = spell)
                resolveAll()
                expect { bob.exile.names shouldBe listOf(spell) }
            } else {
                assertFalse(amiss in castable())
            }
        }
    }
}
