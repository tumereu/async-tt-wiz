package arcanum.engine.sets.ktk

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
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** KTK chunk 09: prowess (CR 702.108) on each of its creatures, and with double strike, haste, lifelink, hexproof, looting and flash. */
class KtkChunk09ProwessScenariosTest {
    private val prowess = "Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)"
    private val adept = Cards.invent("Emberfist Adept", "{2}{R}", "Creature — Efreet Monk", prowess, "3/1")
    private val twins = Cards.invent("Wyrmfist Twins", "{3}{R}{R}", "Creature — Human Monk", "Double strike\n$prowess", "3/3")
    private val elder = Cards.invent("Skyreach Elder", "{1}{U}", "Creature — Human Monk",
        "$prowess\nWhenever this creature deals combat damage to a player, you may draw a card. If you do, discard a card.", "1/2")
    private val novice = Cards.invent("Skyreach Novice", "{1}{W}", "Creature — Human Monk", prowess, "1/3")
    private val lookout = Cards.invent("Skyreach Lookout", "{2}{U}", "Creature — Bird Scout", "Flying\n$prowess", "2/1")
    private val quickblade = Cards.invent("Cloister Quickblade", "{R}", "Creature — Human Monk", "Haste\n$prowess", "1/2")
    private val leviathan = Cards.invent("Mirror Lake Leviathan", "{5}{U}{U}", "Creature — Leviathan",
        "Flash\nThis spell can't be countered.\n$prowess\nReturn three lands you control to their owner's hand: Return this creature to its owner's hand.", "6/7")
    private val skydancers = Cards.invent("Rapids Skydancers", "{5}{U}", "Creature — Djinn Monk", "Flying\n$prowess", "4/5")
    private val pilgrim = Cards.invent("Pilgrim of the Path", "{1}{W}", "Creature — Human Warrior",
        "$prowess\nWhenever you cast a noncreature spell, this creature gains lifelink until end of turn.", "2/2")
    private val disciple = Cards.invent("Cyclone Disciple", "{4}{U}", "Creature — Djinn Monk",
        "Hexproof (This creature can't be the target of spells or abilities your opponents control.)\n$prowess", "4/2")

    private val masked = Cards.invent("Ktk09 Masked Ox", "{4}{G}", "Creature — Ox", "Morph {G}", "5/4")
    private val surge = Cards.invent("Ktk09 Delving Surge", "{5}{G}", "Instant", "Delve\nTarget creature gets +6/+6 until end of turn.")
    private val dust = List(5) { Cards.invent("Ktk09 Dust $it", "{9}", "Artifact") }

    private val all = listOf(adept to (3 to 1), twins to (3 to 3), elder to (1 to 2), novice to (1 to 3), lookout to (2 to 1), quickblade to (1 to 2),
        leviathan to (6 to 7), skydancers to (4 to 5), pilgrim to (2 to 2), disciple to (4 to 2))

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }

    /** Alice attacks Bob, who has no creatures, with [attacker]; she has priority in the declare attackers step. */
    private fun Scenario.attackBob(attacker: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(attacker, defender = "bob")
    }

    // CR 702.108a, 603.2, 603.3b: your noncreature spells only, whatever their type; the trigger resolves before the spell that caused it; CR 514.2:
    // until end of turn, one +1/+1 for each spell
    @Test
    fun prowessTriggersOnEachOfYourNoncreatureSpells() {
        for ((name, size) in all) scenario {
            val (power, toughness) = size
            fun grown(by: Int) = expect {
                name.power shouldBe power + by
                name.toughness shouldBe toughness + by
            }
            alice.battlefield(name, *lands("Forest", 3), *lands("Plains", 3))
            alice.hand(Plain.bear, Plain.heal, Plain.idol)
            bob.battlefield("Plains")
            bob.hand(Plain.heal)
            alice.casts(Plain.bear)
            assertEquals(1, state.stack.size, "$name: a creature spell triggers nothing")
            resolveAll()
            grown(0)
            alice.casts(Plain.heal)
            while (state.stack.size > 1 || pending != null) {
                (pending as? Decision.OrderTriggers)?.let { d -> answer(Answer.Order(d.triggers.map { it.index })) } ?: allPass()
            }
            grown(1)
            expect { alice.life shouldBe 20 }
            resolveAll()
            expect { alice.life shouldBe 22 }
            alice.casts(Plain.idol)
            resolveAll()
            grown(2)
            alice.passes()
            bob.casts(Plain.heal)
            assertEquals(1, state.stack.size, "$name: an opponent's spell triggers nothing")
            resolveAll()
            grown(2)
            advanceTo(TurnStep.Upkeep, turn = 2)
            grown(0)
        }
    }

    // CR 708.4, 116.2b: a card cast face down is a creature spell, and turning it face up casts nothing
    @Test
    fun aFaceDownCreatureSpellDoesNotTriggerProwess() = scenario {
        alice.battlefield(novice, *lands("Forest", 4))
        alice.hand(masked)
        alice.casts(masked, way = alternativeOf(masked, Keyword.Morph))
        assertEquals(1, state.stack.size)
        resolveAll()
        perform(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().single { it.source == card(masked) })
        while (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        expect {
            masked.power shouldBe 5
            stack.size shouldBe 0
            novice.power shouldBe 1
        }
    }

    // CR 702.10b, 702.66a: it attacks the turn it comes; a spell paid for with delve is a spell cast like any other: 1 + 1 + 6
    @Test
    fun theQuickbladeAttacksAtOnce() = scenario {
        alice.battlefield("Mountain", "Forest")
        alice.graveyard(*dust.toTypedArray())
        alice.hand(quickblade, surge)
        alice.casts(quickblade)
        resolveAll()
        attackBob(quickblade)
        alice.casts(surge, target = quickblade)
        resolveAll()
        expect { quickblade.power shouldBe 8 }
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 12
            alice.exile.size shouldBe 5
        }
    }

    // CR 702.4b, 510.4: a spell between the two combat damage steps counts for the second only: 3 + 4
    @Test
    fun theTwinsGrowBetweenTheirTwoStrikes() = scenario {
        alice.battlefield(twins, "Plains")
        alice.hand(Plain.heal)
        attackBob(twins)
        while (bob.life == 20) passPriority()
        expect { bob.life shouldBe 17 }
        alice.casts(Plain.heal)
        resolveAll()
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 13 }
    }

    // CR 510.3a, 118.12: the discard follows a draw chosen, and may be the card drawn or another; without the draw, no discard
    @Test
    fun theElderLoots() {
        for (draws in listOf(true, false)) scenario {
            alice.battlefield(elder)
            alice.hand(Plain.bear)
            alice.library("Island", "Swamp")
            attackBob(elder)
            while (bob.life == 20) passPriority()
            playOut(Plain.bear, may = draws)
            assertEquals(null, pending)
            expect {
                bob.life shouldBe 19
                alice.hand.names shouldBe listOf(if (draws) "Island" else Plain.bear)
                alice.graveyard.names shouldBe if (draws) listOf(Plain.bear) else emptyList()
                alice.library.size shouldBe if (draws) 1 else 2
            }
        }
    }

    // CR 702.15b, f: 2 damage and one more for each spell, gained once however often it gained lifelink; without a spell nothing is gained
    @Test
    fun thePilgrimGainsLifelinkWithASpell() {
        for (spells in 0..2) scenario {
            alice.battlefield(pilgrim, *lands("Plains", 2))
            alice.hand(*Array(spells) { Plain.heal })
            attackBob(pilgrim)
            repeat(spells) {
                alice.casts(Plain.heal)
                resolveAll()
            }
            expect { if (spells > 0) pilgrim hasKeyword Keyword.Lifelink else pilgrim lacksKeyword Keyword.Lifelink }
            advanceTo(TurnStep.PostcombatMain)
            expect {
                bob.life shouldBe 18 - spells
                alice.life shouldBe if (spells == 0) 20 else 20 + 2 * spells + 2 + spells
            }
            advanceTo(TurnStep.Upkeep, turn = 2)
            expect { pilgrim lacksKeyword Keyword.Lifelink }
        }
    }

    // CR 702.11b: its controller may target it, an opponent may not
    @Test
    fun theDiscipleIsHexproof() = scenario(players = 3) {
        alice.battlefield(disciple, Plain.elf, "Forest")
        alice.hand(Plain.pump)
        bob.battlefield("Mountain")
        bob.hand(Plain.shock)
        alice.casts(Plain.pump, target = disciple)
        resolveAll()
        expect {
            disciple.power shouldBe 6
            disciple.toughness shouldBe 4
        }
        alice.passes()
        bob.casts(Plain.shock)
        val options = decision<Decision.Targets>().options
        assertTrue(target(Plain.elf) in options)
        assertFalse(target(disciple) in options)
    }

    // CR 702.9b
    @Test
    fun theFlyersCannotBeBlockedFromTheGround() {
        for (flyer in listOf(lookout, skydancers)) scenario {
            alice.battlefield(flyer, Plain.elf)
            bob.battlefield(Plain.bear)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(flyer, Plain.elf)
            advanceTo(TurnStep.DeclareBlockers)
            assertFails { bob.blocks(Plain.bear to flyer) }
        }
    }

    // CR 702.8a, 101.2, 701.6a: cast in an opponent's turn; a spell that would counter it resolves and does nothing
    @Test
    fun theLeviathanComesInAnOpponentsTurnAndIsNotCountered() = scenario {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield(*lands("Island", 7))
        alice.hand(leviathan)
        bob.battlefield("Island", "Island")
        bob.hand(Plain.counterspell)
        alice.casts(leviathan)
        alice.passes()
        bob.casts(Plain.counterspell, target = leviathan)
        resolveAll()
        expect {
            leviathan.zone shouldBe Zone.Battlefield
            leviathan.controller shouldBe alice.id
            bob.graveyard.names shouldBe listOf(Plain.counterspell)
        }
    }

    // CR 602.2b, 109.5: three lands its controller controls, tapped ones and another player's card too, paid at once; CR 400.3: each to its owner's hand;
    // CR 608.2b: the spell that would destroy the Leviathan has no target left
    @Test
    fun theLeviathanReturnsWithThreeLands() = scenario(players = 3) {
        alice.battlefield(leviathan)
        alice.battlefield("Island", "Forest", "Plains", tapped = true)
        bob.battlefield("Mountain", "Swamp")
        bob.hand(Plain.doom)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf("Mountain"))
        alice.passes()
        bob.casts(Plain.doom, target = leviathan)
        bob.passes()
        carol.passes()
        alice.activates(leviathan)
        assertEquals(setOf<String?>("Island", "Forest", "Plains", "Mountain"),
            decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }.toSet())
        alice.chooses("Island", "Forest", "Mountain")
        expect {
            alice.hand.names.toSet() shouldBe setOf("Island", "Forest")
            bob.hand.names shouldBe listOf("Mountain")
            leviathan.zone shouldBe Zone.Battlefield
        }
        resolveAll()
        expect {
            alice.hand.names.toSet() shouldBe setOf("Island", "Forest", leviathan)
            alice.battlefield.names shouldBe listOf("Plains")
            alice.graveyard.size shouldBe 0
        }
    }

    // CR 118.3: two lands don't pay for three, whatever the opponent has
    @Test
    fun theLeviathanNeedsThreeLands() {
        for (count in 2..3) scenario {
            alice.battlefield(leviathan, *lands("Island", count))
            bob.battlefield(*lands("Island", 3))
            assertEquals(count == 3, leviathan in activatable())
        }
    }
}
