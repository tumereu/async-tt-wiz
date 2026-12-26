package arcanum.engine.sets.xln

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertFails

/**
 * XLN sweep: siblings of the set's engine and parser fixes. A must-attack creature that can't attack alone takes company (CR 508.1c-d):
 * the same for blocking, and company attacking another player; "for each creature that died this turn" counts creatures, not events
 * (CR 700.4): the same for X and for cards drawn together; "from your hand / graveyard" is one you own (CR 400.3): the same for a
 * permission to cast from your graveyard.
 */
class XlnSweepScenariosTest {
    private val sentry = Cards.invent("Grudging Shieldbearer", "{1}{W}", "Creature — Human Soldier", """
        This creature attacks or blocks each combat if able.
        This creature can't block alone.
    """, "1/4")
    private val pikeman = Cards.invent("Stout Deckhand", "{1}{W}", "Creature — Human Pirate", "", "2/2")
    private val raider = Cards.invent("Bilgewater Raider", "{2}{R}", "Creature — Orc Pirate", "", "3/3")
    private val brute = Cards.invent("Sullen Gunner", "{2}{R}", "Creature — Ogre Pirate", """
        This creature attacks each combat if able.
        This creature can't attack alone.
    """, "4/4")
    private val wipe = Cards.invent("Brinewash Reckoning", "{2}{B}{B}", "Sorcery", "Destroy all creatures.")
    private val tally = Cards.invent("Grim Tally", "{1}{B}", "Instant", "Draw a card for each creature that died this turn.")
    private val toll = Cards.invent("Mourner's Toll", "{1}{B}", "Instant",
        "Target player loses X life, where X is the number of creatures that died this turn.")
    private val study = Cards.invent("Hasty Study", "{1}{U}", "Sorcery", "Draw two cards.")
    private val ledger = Cards.invent("Scribe's Ledger", "{1}{W}", "Instant", "You gain life equal to the number of cards you've drawn this turn.")
    private val chronicle = Cards.invent("Tidewatch Chronicle", "{2}{U}", "Enchantment",
        "At the beginning of your end step, if you've drawn two or more cards this turn, you gain 3 life.")
    private val necropolis = Cards.invent("Gravetide Sanctum", "{3}{B}", "Enchantment", "You may cast creature spells from your graveyard.")
    private val lurker = Cards.invent("Brinebound Lurker", "{1}{B}", "Creature — Zombie Pirate", "", "2/1")
    private val drowned = Cards.invent("Drowned Corsair", "{1}{B}", "Creature — Zombie Pirate", "", "2/2")

    // CR 509.1b-c: a creature that must block but can't block alone obeys its requirement only beside another blocker: with one that
    // could join it, blocking with neither obeys fewer requirements than can be obeyed, and it can't block alone
    @Test
    fun aCreatureThatMustBlockButCantBlockAloneTakesCompany() = scenario {
        alice.battlefield(raider)
        bob.battlefield(sentry, pikeman)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(raider)
        allPass()
        assertFails { perform(Input.DeclareBlockers(bob.id, emptyList())) }
        assertFails { bob.blocks(sentry to raider) }
        bob.blocks(sentry to raider, pikeman to raider)
    }

    // CR 508.1c-d: "can't attack alone" asks only for another attacker, whichever player it attacks (3 players)
    @Test
    fun aCreatureThatCantAttackAloneMayHaveCompanyAttackingAnotherPlayer() = scenario(players = 3) {
        alice.battlefield(brute, raider)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(
            arcanum.engine.input.Attack(card(brute), target("bob")), arcanum.engine.input.Attack(card(raider), target("carol")))))
        expect {
            brute.tapped shouldBe true
            raider.tapped shouldBe true
        }
    }

    // CR 508.1c-d, 302.6: a creature that came under its controller's control this turn can't attack, so it gives no company and the one
    // that can't attack alone stays home
    @Test
    fun aSummoningSickCreatureGivesNoCompany() = scenario {
        alice.battlefield(brute)
        alice.battlefield(raider, sick = true)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, emptyList()))
        expect { brute.tapped shouldBe false }
    }

    // CR 700.4: two creatures destroyed by one spell are two creatures that died: two cards
    @Test
    fun drawingForEachCreatureThatDiedCountsCreaturesDyingTogether() = scenario(players = 3) {
        bob.battlefield(raider)
        carol.battlefield(pikeman)
        alice.library("Island", "Island", "Island")
        alice.hand(wipe, tally)
        alice.castsWithoutCosts(wipe)
        resolveAll()
        alice.castsWithoutCosts(tally)
        resolveAll()
        expect { alice.hand.size shouldBe 2 }
    }

    // CR 700.4, 107.3: X is the number of creatures that died, several at once too
    @Test
    fun xForTheCreaturesThatDiedCountsCreaturesDyingTogether() = scenario(players = 3) {
        bob.battlefield(raider)
        carol.battlefield(pikeman, drowned)
        alice.hand(wipe, tally, toll)
        alice.castsWithoutCosts(wipe)
        resolveAll()
        alice.castsWithoutCosts(toll, target = "carol")
        resolveAll()
        expect { carol.life shouldBe 17 }
    }

    // CR 121.2: drawing two cards is two draws, one after another: the cards drawn this turn are two
    @Test
    fun cardsDrawnTogetherCountOneByOne() = scenario {
        alice.library("Island", "Island", "Island")
        alice.hand(study, ledger)
        alice.castsWithoutCosts(study)
        resolveAll()
        alice.castsWithoutCosts(ledger)
        resolveAll()
        expect { alice.life shouldBe 22 }
    }

    // CR 121.2, 603.4: "two or more cards" drawn by one instruction meets the intervening if
    @Test
    fun twoCardsDrawnTogetherAreTwoOrMoreCardsDrawn() = scenario {
        alice.battlefield(chronicle)
        alice.library("Island", "Island", "Island")
        alice.hand(study)
        advanceTo(TurnStep.PrecombatMain)
        alice.castsWithoutCosts(study)
        resolveAll()
        advanceTo(TurnStep.End)
        resolveAll()
        expect { alice.life shouldBe 23 }
    }

    // CR 400.3, 601.2a: "your graveyard" is the one you own: the permission doesn't reach a creature card in an opponent's graveyard
    // (3 players); one in yours is cast
    @Test
    fun castingCreatureSpellsFromYourGraveyardIsntFromAnOpponents() = scenario(players = 3) {
        alice.battlefield(necropolis, "Swamp", "Swamp")
        bob.graveyard(drowned)
        alice.graveyard(lurker)
        advanceTo(TurnStep.PrecombatMain)
        assertFails { alice.casts(drowned) }
        alice.casts(lurker)
        resolveAll()
        expect {
            alice.battlefield.size shouldBe 4
            bob.graveyard.size shouldBe 1
        }
    }
}
