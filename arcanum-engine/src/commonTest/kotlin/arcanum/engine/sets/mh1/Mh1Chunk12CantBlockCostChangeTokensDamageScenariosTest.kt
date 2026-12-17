package arcanum.engine.sets.mh1

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** MH1 chunk 12, played: can't block, graveyard-dependent cost reductions, gaining control, fateful hour, vanishing with a
 * token lord, morbid, damage counted from the turn's draws, and costs that only use the payer's own objects (3 players). */
class Mh1Chunk12CantBlockCostChangeTokensDamageScenariosTest {
    private val eater = Cards.invent("Mh1c12 Carrion Eater", "{B}", "Creature — Zombie", """
        This creature can't block.
        Sacrifice a creature: Put a +1/+1 counter on this creature.
    """.trimIndent(), "1/1")
    private val elemental = Cards.invent("Mh1c12 Smoldering Elemental", "{4}{R}{R}", "Creature — Elemental", """
        This spell costs {2} less to cast if there is a land card in your graveyard.
        When this creature enters, you may have it deal 2 damage to target creature.
    """.trimIndent(), "4/3")
    private val guardian = Cards.invent("Mh1c12 Scale Guardian", "{5}{R}{R}", "Creature — Dragon", """
        This spell costs {1} less to cast for each land card in your graveyard.
        Flying, haste
    """.trimIndent(), "4/4")
    private val charm = Cards.invent("Mh1c12 Wizard's Charm", "{U}{U}{U}", "Instant", """
        Choose one —
        • Counter target spell.
        • Target player draws two cards.
        • Gain control of target nonland permanent with mana value 1 or less.
    """.trimIndent())
    private val entrap = Cards.invent("Mh1c12 Spell Entrap", "{1}{U}{U}", "Instant", """
        Counter target spell.
        Fateful hour — If you have 5 or less life, draw a card.
    """.trimIndent())
    private val hermit = Cards.invent("Mh1c12 Deep Wood Hermit", "{3}{G}{G}", "Creature — Elf Druid", """
        Vanishing 3 (This creature enters with three time counters on it. At the beginning of your upkeep, remove a time counter from it. When the last is removed, sacrifice it.)
        When this creature enters, create four 1/1 green Squirrel creature tokens.
        Squirrels you control get +1/+1.
    """.trimIndent(), "1/1")
    private val imp = Cards.invent("Mh1c12 Vengeful Imp", "{1}{R}", "Creature — Devil", """
        Haste
        Morbid — {T}: This creature deals 1 damage to any target. Activate only if a creature died this turn.
    """.trimIndent(), "1/1")
    private val smite = Cards.invent("Mh1c12 Smite", "{B}", "Instant", "Destroy target creature.")
    private val flame = Cards.invent("Mh1c12 Flame of Fear", "{1}{R}", "Sorcery", "Mh1c12 Flame of Fear deals 3 damage to target creature. Cowards can't block this turn.")
    private val djinn = Cards.invent("Mh1c12 Roaring Djinn", "{3}{U}{R}", "Creature — Djinn", """
        Flying
        Whenever this creature attacks, it deals damage to any target equal to the number of cards you've drawn this turn.
    """.trimIndent(), "3/4")
    private val pair = Cards.invent("Mh1c12 Draw Pair", "{U}", "Instant", "Draw two cards.")
    private val leader = Cards.invent("Mh1c12 Goblin Pack Leader", "{3}{B}", "Creature — Goblin", """
        When this creature enters, create two 1/1 red Goblin creature tokens.
        Sacrifice a Goblin: Target player loses 1 life and you gain 1 life.
    """.trimIndent(), "1/1")
    private val sergeant = Cards.invent("Mh1c12 Rank Sergeant", "{3}{B}", "Creature — Zombie Soldier", """
        When this creature enters, you may discard a card. If you do, create a 2/2 black Zombie creature token.
        {1}{B}, {T}, Exile a creature card from your graveyard: Each opponent loses 2 life.
    """.trimIndent(), "3/1")
    private val engineer = Cards.invent("Mh1c12 Urza, Lord High Engineer", "{2}{U}{U}", "Legendary Creature — Human Artificer", """
        When Mh1c12 Urza enters, create a 0/0 colorless Construct artifact creature token with "This token gets +1/+1 for each artifact you control."
        Tap an untapped artifact you control: Add {U}.
    """.trimIndent(), "1/4")
    private val trinket = Cards.invent("Mh1c12 Trinket", "{1}", "Artifact", "")
    private val coward = Cards.invent("Mh1c12 Timid Fox", "{1}", "Creature — Coward", "", "1/1")
    private val bear = Cards.invent("Mh1c12 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val goblin = Cards.invent("Mh1c12 Goblin Raider", "{R}", "Creature — Goblin", "", "1/1")
    private val pest = Cards.invent("Mh1c12 Pest", "{1}", "Creature — Rat", "", "1/1")
    private val cheapPermanent = Cards.invent("Mh1c12 Pocket Relic", "{1}", "Artifact", "")

    // CR 509.1b: a creature that can't block can't be declared as a blocker; CR 602.2/701.21: only its controller's creatures are sacrificed
    @Test
    fun eaterCantBlockAndSacrificesOnlyYourOwnCreature() = scenario(players = 3) {
        alice.battlefield(eater, pest)
        bob.battlefield(bear)
        turn(number = 2, active = bob, priority = alice)
        alice.activates(eater)
        assertTrue(card(bear) !in (pending as Decision.ChooseObjects).options)
        alice.chooses(pest)
        resolveAll()
        expect {
            pest.zone shouldBe Zone.Graveyard
            eater.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
        }
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(bear, defender = "alice")
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { alice.blocks(eater to bear) }
    }

    /** Casting [name] left the payment open: the lands in play don't cover the cost left after the reductions (CR 601.2f). */
    private fun arcanum.engine.scenario.Scenario.paymentIsOpen() = pending is Decision.ManaPayment

    // CR 601.2f: a land card in your graveyard reduces the cost by {2}: four lands cast the six-mana creature
    @Test
    fun elementalCostsTwoLessWithALandInYourGraveyard() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.graveyard("Mountain")
        alice.hand(elemental)
        alice.casts(elemental)
        resolveAll()
        expect { elemental.zone shouldBe Zone.Battlefield }
    }

    // CR 601.2f: with no land card in your graveyard the full cost is due and four lands don't pay it
    @Test
    fun elementalCostsFullWithoutALandInYourGraveyard() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.graveyard(pest)
        alice.hand(elemental)
        alice.casts(elemental)
        assertTrue(paymentIsOpen())
    }

    // CR 601.2f: {1} less for each land card in your graveyard (two lands: five mana pay the seven-mana dragon)
    @Test
    fun guardianCostsOneLessPerLandInYourGraveyard() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.graveyard("Mountain", "Forest")
        alice.hand(guardian)
        alice.casts(guardian)
        resolveAll()
        expect { guardian.zone shouldBe Zone.Battlefield }
    }

    // CR 601.2f: one land card in the graveyard is not enough for five lands
    @Test
    fun guardianWithOneLandInTheGraveyardNeedsSix() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.graveyard("Mountain")
        alice.hand(guardian)
        alice.casts(guardian)
        assertTrue(paymentIsOpen())
    }

    // CR 701.10 (gain control, no duration), 115.7: the charm's third mode takes a nonland permanent of mana value 1 or less from another player
    @Test
    fun charmTakesAnOpponentsCheapPermanent() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(charm)
        carol.battlefield(cheapPermanent, "Forest")
        alice.casts(charm, modes = listOf(2), target = cheapPermanent)
        resolveAll()
        expect { cheapPermanent.controller shouldBe alice.id }
    }

    private fun arcanum.engine.scenario.Scenario.entrapSetup(life: Int) {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(entrap)
        alice.library("Forest", "Plains", "Plains")
        alice.life = life
        bob.battlefield("Island")
        bob.hand(pair)
        bob.library("Island", "Island", "Island")
        turn(number = 2, active = bob, priority = bob)
        bob.casts(pair)
        bob.passes()
        alice.casts(entrap, target = pair)
        resolveAll()
    }

    // CR 119.1, 608.2c (fateful hour): with more than 5 life the card is not drawn
    @Test
    fun entrapDrawsNothingAboveFiveLife() = scenario {
        entrapSetup(6)
        expect {
            pair.zone shouldBe Zone.Graveyard
            alice.hand lacks "Forest"
        }
    }

    // CR 119.1, 608.2c (fateful hour): with 5 life the card is drawn
    @Test
    fun entrapDrawsAtFiveLife() = scenario {
        entrapSetup(5)
        expect { alice.hand has "Forest" }
    }

    // CR 702.63a (vanishing), 613.4c: the lord's bonus lasts while it is on the battlefield; the last time counter removed sacrifices it
    @Test
    fun hermitVanishesAndTheSquirrelsShrink() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(hermit)
        alice.library("Forest", "Forest", "Forest", "Forest")
        bob.library("Island", "Island", "Island", "Island")
        alice.casts(hermit)
        resolveAll()
        expect {
            hermit.counters(CounterKind.Time) shouldBe 3
            card("Squirrel Token").power shouldBe 2
        }
        for (turn in listOf(3, 5, 7)) {
            advanceTo(TurnStep.Upkeep, turn = turn)
            resolveAll()
        }
        expect {
            hermit.zone shouldBe Zone.Graveyard
            card("Squirrel Token").power shouldBe 1
        }
    }

    // CR 602.5b: "activate only if a creature died this turn" (morbid) checks the whole turn
    @Test
    fun impPingsOnlyAfterACreatureDied() = scenario {
        alice.battlefield("Swamp", imp, pest)
        alice.hand(smite)
        assertFails { alice.activates(imp, target = "bob") }
        alice.casts(smite, target = pest)
        resolveAll()
        alice.activates(imp, target = "bob")
        resolveAll()
        expect { bob.life shouldBe 19 }
    }

    // CR 509.1b, 611.2c: only Cowards on the battlefield are stopped from blocking this turn
    @Test
    fun flameStopsCowardsFromBlocking() = scenario {
        alice.battlefield("Mountain", "Mountain", bear)
        alice.hand(flame)
        bob.battlefield(coward, pest)
        alice.casts(flame, target = pest)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(coward to bear) }
    }

    // CR 121.1, 120.3: an attack trigger's damage counts every card drawn this turn, a two-card draw counting twice
    @Test
    fun djinnDealsDamageForEveryCardDrawnThisTurn() = scenario {
        alice.battlefield("Island", djinn)
        alice.hand(pair)
        alice.library("Forest", "Forest", "Forest")
        alice.casts(pair)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(djinn)
        alice.answers(Answer.Targets(listOf(target("bob"))))
        resolveAll()
        expect { bob.life shouldBe 18 }
    }

    // CR 602.2, 406.1: with creature cards only in another player's graveyard there is nothing to exile (3 players)
    @Test
    fun sergeantCantExileFromAnotherPlayersGraveyard() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", sergeant)
        bob.graveyard(bear)
        assertFails { alice.activates(sergeant) }
    }

    // CR 602.2, 406.1: the exile cost takes a creature card from the payer's own graveyard (3 players)
    @Test
    fun sergeantExilesFromYourOwnGraveyard() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", sergeant)
        alice.graveyard(pest)
        bob.graveyard(bear)
        alice.activates(sergeant)
        resolveAll()
        expect {
            pest.zone shouldBe Zone.Exile
            bear.zone shouldBe Zone.Graveyard
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    // CR 701.21a: a sacrifice cost offers only Goblins the payer controls (3 players)
    @Test
    fun leaderSacrificesOnlyYourOwnGoblin() = scenario(players = 3) {
        alice.battlefield(leader, goblin)
        bob.battlefield(goblin)
        alice.activates(leader)
        alice.answers(Answer.Targets(listOf(target("carol"))))
        val offered = (pending as Decision.ChooseObjects).options
        assertTrue(offered.size == 2 && offered.all { it == card(leader) || it == card(goblin, owner = alice) })
        alice.chooses(goblin)
        resolveAll()
        expect {
            carol.life shouldBe 19
            alice.life shouldBe 21
        }
    }

    // CR 602.2, 701.26a: with only another player's artifact there is nothing to tap, so the ability can't be activated
    @Test
    fun engineerCantTapAnotherPlayersArtifact() = scenario(players = 3) {
        alice.battlefield(engineer)
        bob.battlefield(trinket)
        assertFails { alice.activates(engineer) }
    }

    // CR 602.2, 701.26a: the tap cost takes the payer's own untapped artifact and leaves the other player's
    @Test
    fun engineerTapsYourOwnArtifact() = scenario(players = 3) {
        alice.battlefield(engineer, cheapPermanent)
        bob.battlefield(trinket)
        alice.activates(engineer)
        expect {
            cheapPermanent.tapped shouldBe true
            trinket.tapped shouldBe false
        }
    }
}
