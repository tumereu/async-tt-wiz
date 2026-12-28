package arcanum.engine.sets.ktk

import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** KTK chunk 08: delve (CR 702.66) for each of its cards: what it pays, what it can't, and what the spells and creatures then do. */
class KtkChunk08DelveScenariosTest {
    private val delve = "Delve (Each card you exile from your graveyard while casting this spell pays for {1}.)\n"
    private val might = Cards.invent("Swelling Might", "{5}{G}", "Instant", delve + "Target creature gets +6/+6 until end of turn.")
    private val tithe = Cards.invent("Harrowing Tithe", "{9}{B}", "Sorcery", delve + "Target player sacrifices two creatures of their choice.")
    private val sift = Cards.invent("Sift the Ages", "{6}{U}{U}", "Instant", delve +
        "Look at the top seven cards of your library. Put two of them into your hand and the rest on the bottom of your library in any order.")
    private val barrows = Cards.invent("Emptied Barrows", "{X}{X}{B}{B}{B}{B}", "Instant", delve + "Create X tapped 2/2 black Zombie creature tokens.")
    private val baboons = Cards.invent("Whooping Baboons", "{5}{G}", "Creature — Ape", delve + "Trample", "4/4")
    private val incision = Cards.invent("Lethal Incision", "{4}{B}", "Instant", delve + "Destroy target creature.")
    private val fiend = Cards.invent("Charnel Spire Fiend", "{7}{B}{B}", "Creature — Demon", delve +
        "Flying\n{X}, {T}, Exile X cards from your graveyard: Target creature gets -X/-X until end of turn.", "4/5")
    private val currents = Cards.invent("Cast to the Currents", "{5}{U}", "Sorcery", delve + "Put target nonland permanent on top of its owner's library.")
    private val retinue = Cards.invent("Lurching Retinue", "{7}{B}", "Creature — Zombie", delve +
        "Deathtouch (Any amount of damage this deals to a creature is enough to destroy it.)", "3/5")
    private val bird = Cards.invent("Marsh Carrion-Bird", "{5}{B}", "Creature — Bird Warrior", delve + "Flying", "3/3")
    private val plunder = Cards.invent("Riverboat Plunder", "{7}{U}", "Sorcery", delve + "Draw three cards.")

    private val tax = Cards.invent("Ktk08 Toll Gate", "{2}", "Artifact", "Noncreature spells cost {1} more to cast.")
    private val dust = List(10) { Cards.invent("Ktk08 Dust $it", "{9}", "Artifact") }

    /** A delve card with a fixed cost: [colored] lands named [land] pay its coloured mana, delve the [generic] rest. */
    private class Plan(val name: String, val land: String, val colored: Int, val generic: Int, val target: String? = null)
    private val plans = listOf(
        Plan(might, "Forest", 1, 5, Plain.bear), Plan(tithe, "Swamp", 1, 9, "bob"), Plan(sift, "Island", 2, 6),
        Plan(baboons, "Forest", 1, 5), Plan(incision, "Swamp", 1, 4, Plain.bear), Plan(fiend, "Swamp", 2, 7),
        Plan(currents, "Island", 1, 5, Plain.bear), Plan(retinue, "Swamp", 1, 7), Plan(bird, "Swamp", 1, 5), Plan(plunder, "Island", 1, 7),
    )

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun dust(count: Int): Array<String> = dust.take(count).toTypedArray()
    private fun Scenario.names(ids: List<arcanum.engine.state.ObjectId>): Set<String?> = ids.map { nameOf(state.objOrThrow(it)) }.toSet()

    // ---- Delve

    // CR 702.66a, 601.2h: a card from your own graveyard for each generic mana, none left over; the cards are in exile while the spell is on the Stack
    @Test
    fun aCardFromYourGraveyardPaysForEachGenericMana() {
        for (plan in plans) scenario(players = 3) {
            alice.battlefield(*lands(plan.land, plan.colored))
            alice.graveyard(*dust(plan.generic))
            alice.hand(plan.name)
            bob.battlefield(Plain.bear)
            assertTrue(plan.name in castable(), plan.name)
            alice.casts(plan.name, target = plan.target)
            expect {
                stack.names shouldBe listOf(plan.name)
                alice.exile.names.toSet() shouldBe dust(plan.generic).toSet()
                alice.graveyard.size shouldBe 0
            }
        }
    }

    // CR 702.66a: one card too few isn't made up for by other players' graveyards, and delve never pays coloured mana
    @Test
    fun tooFewCardsOrNoColoredManaIsNotEnough() {
        for (plan in plans) for (coloredShort in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(*lands(plan.land, if (coloredShort) plan.colored - 1 else plan.colored))
            alice.graveyard(*dust(if (coloredShort) 10 else plan.generic - 1))
            alice.hand(plan.name)
            bob.battlefield(Plain.bear)
            bob.graveyard(Plain.idol, Plain.golem, Plain.charm)
            carol.graveyard(Plain.idol, Plain.golem, Plain.charm)
            assertFalse(plan.name in castable(), "${plan.name}, colored mana short: $coloredShort")
        }
    }

    // CR 702.66a, b: each generic mana is paid with mana or a card, as the player likes, with the cards they like
    @Test
    fun manaAndChosenCardsTogether() = scenario {
        alice.battlefield(Plain.bear, *lands("Forest", 4))
        alice.graveyard(*dust(4))
        alice.hand(might)
        alice.casts(might, target = Plain.bear, paying = listOf("Forest", "Forest", "Forest", "Forest", dust[1], dust[3]))
        expect {
            alice.exile.names.toSet() shouldBe setOf(dust[1], dust[3])
            alice.graveyard.names.toSet() shouldBe setOf(dust[0], dust[2])
        }
        resolveAll()
        expect {
            Plain.bear.power shouldBe 8
            Plain.bear.toughness shouldBe 8
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { Plain.bear.power shouldBe 2 } // CR 514.2
    }

    // CR 702.66a: no more cards than the generic mana of the total cost: a fifth offered for {4} stays in the graveyard
    @Test
    fun noMoreCardsThanGenericMana() = scenario {
        alice.battlefield("Swamp")
        alice.graveyard(*dust(5))
        alice.hand(incision)
        bob.battlefield(Plain.bear)
        alice.casts(incision, target = Plain.bear, paying = listOf("Swamp", *dust(5)))
        expect {
            stack.names shouldBe listOf(incision)
            alice.exile.size shouldBe 4
            alice.graveyard.size shouldBe 1
            "Swamp".tapped shouldBe true
        }
    }

    // CR 702.66b, 601.2f: delve applies to the total cost, a cost increase included
    @Test
    fun delvePaysForACostIncrease() {
        for (cards in listOf(7, 8)) scenario {
            alice.battlefield("Island")
            alice.graveyard(*dust(cards))
            alice.hand(plunder)
            alice.library("Forest", "Swamp", "Plains", "Mountain")
            bob.battlefield(tax)
            assertEquals(cards == 8, plunder in castable())
            if (cards == 8) {
                alice.casts(plunder)
                resolveAll()
                expect {
                    alice.exile.size shouldBe 8
                    alice.hand.names shouldBe listOf("Forest", "Swamp", "Plains")
                    alice.graveyard.names shouldBe listOf(plunder)
                }
            }
        }
    }

    // CR 701.6a: what a countered spell's costs exiled stays exiled
    @Test
    fun aCounteredSpellsCardsStayExiled() = scenario {
        alice.battlefield("Swamp")
        alice.graveyard(*dust(4))
        alice.hand(incision)
        bob.battlefield(Plain.bear, "Island", "Island")
        bob.hand(Plain.counterspell)
        alice.casts(incision, target = Plain.bear)
        alice.passes()
        bob.casts(Plain.counterspell, target = incision)
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Battlefield
            alice.exile.size shouldBe 4
            alice.graveyard.names shouldBe listOf(incision)
        }
    }

    // ---- The spells

    // CR 701.8a: destroyed; the spell itself goes to the graveyard its cards left (CR 608.2n)
    @Test
    fun lethalIncisionDestroys() = scenario {
        alice.battlefield("Swamp")
        alice.graveyard(*dust(4))
        alice.hand(incision)
        bob.battlefield(Plain.giant, Plain.elf)
        alice.casts(incision, target = Plain.giant)
        resolveAll()
        expect {
            bob.graveyard.names shouldBe listOf(Plain.giant)
            Plain.elf.zone shouldBe Zone.Battlefield
            alice.graveyard.names shouldBe listOf(incision)
        }
    }

    // CR 701.21a, 608.2d: the target player, not the caster, chooses two of their own creatures; CR 609.3: with one creature, that one
    @Test
    fun theTargetPlayerChoosesTwoCreatures() {
        for (several in listOf(true, false)) scenario(players = 3) {
            alice.battlefield("Swamp", Plain.dragon)
            alice.graveyard(*dust(9))
            alice.hand(tithe)
            bob.battlefield(Plain.flyer)
            carol.battlefield(Plain.giant, Plain.idol)
            if (several) carol.battlefield(Plain.bear, Plain.elf)
            alice.casts(tithe, target = "carol")
            resolveAll()
            if (several) {
                val choice = decision<Decision.ChooseObjects>()
                assertEquals(carol.id, choice.player)
                assertEquals(setOf<String?>(Plain.giant, Plain.bear, Plain.elf), names(choice.options))
                assertEquals(2 to 2, choice.min to choice.max)
                carol.chooses(Plain.bear, Plain.elf)
            }
            assertEquals(null, pending)
            expect {
                carol.graveyard.names.toSet() shouldBe if (several) setOf(Plain.bear, Plain.elf) else setOf(Plain.giant)
                carol.battlefield.names.toSet() shouldBe if (several) setOf(Plain.giant, Plain.idol) else setOf(Plain.idol)
                bob.battlefield.names shouldBe listOf(Plain.flyer)
                Plain.dragon.zone shouldBe Zone.Battlefield
            }
        }
    }

    // CR 401.4: the player orders the cards put on the bottom; CR 609.3: a library of fewer than seven cards shows what it has
    @Test
    fun siftOrdersTheRestOnTheBottom() {
        for (deep in listOf(true, false)) scenario {
            alice.battlefield("Island", "Island")
            alice.graveyard(*dust(6))
            alice.hand(sift)
            val shown = listOf(Plain.bear, Plain.ogre, Plain.giant, Plain.elf)
            if (deep) alice.library(*shown.toTypedArray(), Plain.flyer, Plain.dragon, Plain.turtle, Plain.wall)
            else alice.library(*shown.toTypedArray())
            alice.casts(sift)
            resolveAll()
            assertEquals(if (deep) (shown + listOf(Plain.flyer, Plain.dragon, Plain.turtle)).toSet<String?>() else shown.toSet<String?>(),
                names(decision<Decision.ChooseObjects>().options))
            alice.chooses(Plain.ogre, Plain.elf)
            val order = if (deep) listOf(Plain.turtle, Plain.giant, Plain.bear, Plain.dragon, Plain.flyer) else listOf(Plain.giant, Plain.bear)
            alice.chooses(*order.toTypedArray())
            assertEquals(null, pending)
            expect {
                alice.hand.names.toSet() shouldBe setOf(Plain.ogre, Plain.elf)
                alice.library.names shouldBe (if (deep) listOf(Plain.wall) else emptyList()) + order
            }
        }
    }

    // CR 107.3a, 601.2f, 702.66a: {X}{X} is generic mana once X is announced, so cards pay for it, two for each Zombie; CR 110.5b: they enter tapped
    @Test
    fun cardsPayForBothXs() {
        for (x in 0..2) scenario {
            alice.battlefield(*lands("Swamp", 4))
            alice.graveyard(*dust(5))
            alice.hand(barrows)
            alice.casts(barrows, x = x)
            resolveAll()
            expect {
                alice.exile.size shouldBe 2 * x
                alice.graveyard.size shouldBe 5 - 2 * x + 1
            }
            val zombies = tokens("Zombie Token")
            assertEquals(x, zombies.size)
            zombies.forEach { zombie ->
                assertTrue(state.objOrThrow(zombie).tapped)
                assertEquals(2 to 2, view()[zombie]!!.let { it.power to it.toughness })
            }
        }
    }

    // CR 601.2h: X = 3 needs six; five cards and the four Swamps the coloured mana takes don't pay it
    @Test
    fun tooLargeAnXCannotBePaid() = scenario {
        alice.battlefield(*lands("Swamp", 4))
        alice.graveyard(*dust(5))
        alice.hand(barrows)
        alice.casts(barrows, x = 3)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    // CR 400.3, 115.1: any nonland permanent, to the top of the library of its owner, not of the player who controls it
    @Test
    fun castToTheCurrentsUsesTheOwnersLibrary() = scenario(players = 3) {
        alice.battlefield("Island")
        alice.graveyard(*dust(5))
        alice.hand(currents)
        bob.battlefield("Mountain", Plain.idol)
        carol.battlefield(Plain.flyer)
        bob.library("Swamp")
        carol.library("Forest", "Plains")
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(Plain.flyer))
        alice.casts(currents)
        assertEquals(setOf<TargetRef>(target(Plain.idol), target(Plain.flyer)), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(target(Plain.flyer))))
        playOut()
        expect {
            carol.library.names shouldBe listOf(Plain.flyer, "Forest", "Plains")
            bob.library.names shouldBe listOf("Swamp")
            bob.battlefield.names.toSet() shouldBe setOf("Mountain", Plain.idol)
        }
    }

    // ---- The creatures

    // CR 702.19b, 702.2b, 704.5h
    @Test
    fun trampleAndDeathtouchInCombat() = scenario {
        alice.battlefield(baboons, retinue)
        bob.battlefield(Plain.elf, Plain.turtle)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(baboons, retinue)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.elf to baboons, Plain.turtle to retinue)
        while (pending == null && state.turn.step != TurnStep.CombatDamage) passPriority()
        if (pending is Decision.Divide) divideAsSuggested()
        expect {
            bob.life shouldBe 17
            bob.graveyard.names.toSet() shouldBe setOf(Plain.elf, Plain.turtle)
            baboons.zone shouldBe Zone.Battlefield
            retinue.zone shouldBe Zone.Battlefield
        }
    }

    // CR 702.9b
    @Test
    fun theFlyersCannotBeBlockedFromTheGround() {
        for (flyer in listOf(fiend, bird)) scenario {
            alice.battlefield(flyer, Plain.elf)
            bob.battlefield(Plain.bear)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(flyer, Plain.elf)
            advanceTo(TurnStep.DeclareBlockers)
            assertFails { bob.blocks(Plain.bear to flyer) }
        }
    }

    // CR 107.3a, 404.1, 602.2b: X mana and X cards from the graveyard of the player who activates it, which they choose; paid before it resolves
    @Test
    fun theFiendExilesItsControllersCardsOnly() = scenario(players = 3) {
        alice.battlefield(fiend, *lands("Swamp", 2))
        alice.graveyard(*dust(3))
        bob.battlefield(Plain.giant)
        bob.graveyard(Plain.idol)
        carol.graveyard(Plain.golem)
        alice.activates(fiend, target = Plain.giant, x = 2)
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(dust(3).toSet<String?>(), names(choice.options))
        assertEquals(2 to 2, choice.min to choice.max)
        alice.chooses(dust[0], dust[2])
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        expect {
            alice.exile.names.toSet() shouldBe setOf(dust[0], dust[2])
            fiend.tapped shouldBe true
            Plain.giant.power shouldBe 5
        }
        resolveAll()
        expect {
            Plain.giant.power shouldBe 3
            Plain.giant.toughness shouldBe 3
            alice.graveyard.names shouldBe listOf(dust[1])
            bob.graveyard.size shouldBe 1
            carol.graveyard.size shouldBe 1
        }
    }

    // CR 704.5f: toughness 0; CR 107.3a: X may be 0, which exiles nothing
    @Test
    fun theFiendsXFromNothingToTheWholeGraveyard() {
        for (x in listOf(0, 3)) scenario {
            alice.battlefield(fiend, *lands("Swamp", 4))
            alice.graveyard(*dust(3))
            bob.battlefield(Plain.ogre)
            alice.activates(fiend, target = Plain.ogre, x = x)
            playOut(*dust(3))
            expect {
                alice.exile.size shouldBe x
                Plain.ogre.zone shouldBe if (x == 3) Zone.Graveyard else Zone.Battlefield
            }
        }
    }

    // CR 118.3: X can't be more than the cards in its controller's graveyard, whatever the opponents' hold
    @Test
    fun theFiendsXIsLimitedByTheGraveyard() = scenario {
        alice.battlefield(fiend, *lands("Swamp", 4))
        alice.graveyard(*dust(3))
        bob.battlefield(Plain.giant)
        bob.graveyard(Plain.idol, Plain.golem)
        assertFails { alice.activates(fiend, target = Plain.giant, x = 4) }
    }

    // CR 302.6: {T} waits for its controller's next turn
    @Test
    fun aFiendThatJustCameCannotUseItsAbility() {
        for (sick in listOf(true, false)) scenario {
            alice.battlefield(fiend, sick = sick)
            alice.battlefield("Swamp")
            alice.graveyard(*dust(1))
            assertEquals(!sick, fiend in activatable())
        }
    }
}
