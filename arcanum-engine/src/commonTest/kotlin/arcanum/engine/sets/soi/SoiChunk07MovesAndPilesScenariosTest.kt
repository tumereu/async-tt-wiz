package arcanum.engine.sets.soi

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.fin.choosePlayer
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.soi.Soi.dirge
import arcanum.engine.sets.soi.Soi.drudge
import arcanum.engine.sets.soi.Soi.fenHeron
import arcanum.engine.sets.soi.Soi.hauler
import arcanum.engine.sets.soi.Soi.lantern
import arcanum.engine.sets.soi.Soi.sentry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull

/**
 * Shadows over Innistrad chunk 07 in play: discards compared across players, what one of several opponents has you do, piles, cards exiled or found that
 * come and go together, and Wolves becoming targets.
 */
class SoiChunk07MovesAndPilesScenariosTest {
    private val procession = Cards.invent("Dread Procession", "{3}{B}", "Enchantment",
        "At the beginning of your upkeep, each player discards a card. Each opponent who discarded a card that shares a card type with the card you discarded loses 3 life. " +
            "(Players reveal the discarded cards simultaneously.)")
    private val beyond = Cards.invent("Reach Past Beyond", "{5}{B}{B}", "Sorcery",
        "Discard your hand. Search your library for three cards, put them into your hand, then shuffle.")
    private val rite = Cards.invent("Unforgotten Rite", "{1}{W}", "Sorcery",
        "Put target card from a graveyard on your choice of the top or bottom of its owner's library. Create a 1/1 white Spirit creature token with flying.")
    private val scraps = Cards.invent("Scraps of the Riddle", "{2}{U}", "Sorcery",
        "Reveal the top five cards of your library. Put up to two instant and/or sorcery cards from among them into your hand and the rest into your graveyard.")
    private val prodder = Cards.invent("Guilt Prodder", "{2}{R}", "Creature — Devil", """
        Menace
        At the beginning of your upkeep, reveal the top card of your library. Any opponent may have you put that card into your graveyard. If a player does, this creature deals damage to that player equal to that card's mana value. Otherwise, put that card into your hand.
    """, "3/2")
    private val intermission = Cards.invent("Eerie Intermission", "{2}{W}", "Instant",
        "Exile any number of target creatures you control. Return those cards to the battlefield under their owner's control at the beginning of the next end step.")
    private val shoreline = Cards.invent("Swallow the Shoreline", "{3}{U}", "Instant",
        "Return to their owners' hands all creatures with toughness less than or equal to the number of Islands you control.")
    private val epiphany = Cards.invent("Epiphany by the Drownpool", "{X}{U}", "Instant",
        "Reveal the top X plus one cards of your library and separate them into two piles. An opponent chooses one of those piles. Put that pile into your hand " +
            "and the other into your graveyard.")
    private val over = Cards.invent("Once Ever Over", "{4}{B}{B}", "Sorcery",
        "Return up to two target creature cards from your graveyard to the battlefield. Each of those creatures is a black Zombie in addition to its other " +
            "colors and types. Put Once Ever Over on the bottom of its owner's library.")
    private val orsa = Cards.invent("Orsa, the Forerunner", "{2}{R}{W}", "Legendary Planeswalker — Nahiri", """
        [+2]: You may discard a card. If you do, draw a card.
        [−2]: Exile target enchantment, tapped artifact, or tapped creature.
        [−8]: Search your library for an artifact or creature card, put it onto the battlefield, then shuffle. It gains haste. Return it to your hand at the beginning of the next end step.
    """, loyalty = "4")
    private val partisan = Cards.invent("Duskfur Partisan", "{2}{G}", "Creature — Wolf Warrior", """
        Trample
        Whenever a Wolf or Werewolf you control becomes the target of an instant or sorcery spell, create a 2/2 green Wolf creature token.
    """, "2/2")
    private val jig = Cards.invent("Jig of the Devils", "{3}{R}", "Instant",
        """Create two 1/1 red Devil creature tokens. They have "When this token dies, it deals 1 damage to any target."""")
    private val moonkin = Cards.invent("Moorgate Moonkin", "{1}{G}", "Creature — Human Werewolf", pt = "2/2")
    private val twinGrowth = Cards.invent("Paired Upsurge", "{G}", "Instant", "Two target creatures each get +1/+1 until end of turn.")
    private val prong = Cards.invent("Prong Launcher", "{1}", "Artifact", "{T}: Target creature gets +1/+0 until end of turn.")
    private val sweep = Cards.invent("Cinder Broom", "{R}", "Sorcery", "Cinder Broom deals 1 damage to each creature.")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.lives(): List<Int> = players.map { it.life }

    // ---- Discards compared (Dread Procession)

    // CR 101.4, 205.2a, 119.3: one shared type is enough (an artifact creature and a creature); a land shares none with it
    @Test
    fun theProcessionComparesEachOpponentsDiscardWithYours() = scenario(players = 3) {
        turn(number = 3, active = carol)
        alice.battlefield(procession)
        alice.hand(sentry)
        alice.library("Swamp")
        bob.hand("Island")
        carol.hand(drudge)
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        assertEquals(listOf(20, 20, 17), lives())
        expect {
            alice.graveyard has sentry
            bob.graveyard has "Island"
            carol.graveyard has drudge
        }
    }

    // Every opponent whose card shares a type loses life, one with an empty hand doesn't, nor do you
    @Test
    fun theProcessionPassesOverAnOpponentWithNothingToDiscard() = scenario(players = 3) {
        turn(number = 3, active = carol)
        alice.battlefield(procession)
        alice.hand(hauler)
        alice.library("Swamp")
        bob.hand(drudge)
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        assertEquals(listOf(20, 17, 20), lives())
    }

    // With no card of yours discarded, no card shares a type with it, though the opponents' share one with each other
    @Test
    fun theProcessionTakesNoLifeWhenYouDiscardNothing() = scenario(players = 3) {
        turn(number = 3, active = carol)
        alice.battlefield(procession)
        alice.library("Swamp")
        bob.hand(drudge)
        carol.hand(hauler)
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        assertEquals(listOf(20, 20, 20), lives())
        expect {
            bob.graveyard has drudge
            carol.graveyard has hauler
        }
    }

    // ---- Searching, revealing, moving

    // CR 701.23d: any three cards, and no fewer than three
    @Test
    fun beyondFindsExactlyThreeCards() = scenario {
        alice.battlefield(*lands("Swamp", 7))
        alice.hand(beyond, lantern, fenHeron)
        alice.library("Island", drudge, hauler, dirge, "Plains")
        alice.casts(beyond)
        resolveAll()
        val asked = decision<Decision.ChooseObjects>()
        assertEquals(3 to 3, asked.min to asked.max)
        assertFails { alice.chooses(drudge, hauler) }
        alice.chooses(drudge, hauler, dirge)
        resolveAll()
        expect {
            alice.hand.names.toSet() shouldBe setOf<String?>(drudge, hauler, dirge)
            alice.graveyard.names.toSet() shouldBe setOf<String?>(lantern, fenHeron, beyond)
            alice.library.size shouldBe 2
        }
    }

    // CR 608.2d, 400.3: the caster chooses, the card goes to its owner's library
    @Test
    fun theRitePutsTheCardWhereItsCasterChooses() = scenario(players = 3) {
        alice.battlefield(*lands("Plains", 4))
        alice.hand(rite, rite)
        bob.graveyard(drudge)
        carol.graveyard(hauler)
        bob.library("Island", "Swamp")
        carol.library("Island", "Swamp")
        alice.casts(rite, target = drudge)
        resolveAll()
        assertEquals(alice.id, decision<Decision.ChooseOption>().player)
        answer(Answer.Option("bottom"))
        resolveAll()
        expect { bob.library.names shouldBe listOf<String?>("Island", "Swamp", drudge) }
        alice.casts(rite, target = hauler)
        resolveAll()
        answer(Answer.Option("top"))
        resolveAll()
        expect {
            carol.library.names shouldBe listOf<String?>(hauler, "Island", "Swamp")
            alice.battlefield.names.count { it == "Spirit Token" } shouldBe 2
        }
    }

    // Only instant and sorcery cards, at most two; the rest, a third such card too, to the graveyard
    @Test
    fun scrapsKeepsUpToTwoSpells() = scenario {
        alice.battlefield(*lands("Island", 3))
        alice.hand(scraps)
        alice.library(dirge, jig, intermission, drudge, "Forest", "Plains")
        alice.casts(scraps)
        resolveAll()
        val asked = decision<Decision.ChooseObjects>()
        assertEquals(listOf<Any?>(0, 2, 3), listOf(asked.min, asked.max, asked.options.size))
        alice.chooses(jig, intermission)
        resolveAll()
        expect {
            alice.hand.names.toSet() shouldBe setOf<String?>(jig, intermission)
            alice.graveyard.names.toSet() shouldBe setOf<String?>(dirge, drudge, "Forest", scraps)
            alice.library.names shouldBe listOf<String?>("Plains")
        }
    }

    // CR 608.2h, 305.6: your Islands only; toughness as it is now, every player's creatures, each to its owner's hand
    @Test
    fun theShorelineTakesTheCreaturesNoTougherThanYourIslands() = scenario(players = 3) {
        alice.battlefield(*lands("Island", 2), "Plains", "Plains", fenHeron)
        alice.hand(shoreline)
        bob.battlefield(drudge, "Island")
        carol.battlefield(hauler)
        alice.casts(shoreline)
        resolveAll()
        expect {
            alice.hand has fenHeron
            bob.hand has drudge
            carol.battlefield has hauler
        }
    }

    // ---- Any opponent may have you (Guilt Prodder)

    // CR 101.4, 118.12: asked in turn order; Bob declines, Carol accepts and takes the damage, the card's mana value 3
    @Test
    fun theProdderHurtsTheOpponentWhoSendsTheCardAway() = scenario(players = 3) {
        turn(number = 3, active = carol)
        alice.battlefield(prodder)
        alice.library(hauler, "Swamp", "Swamp")
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        assertEquals(bob.id, decision<Decision.May>().player)
        may(false)
        assertEquals(carol.id, decision<Decision.May>().player)
        may(true)
        resolveAll()
        assertEquals(listOf(20, 20, 17), lives())
        expect { alice.graveyard has hauler }
    }

    // Once a player does, nobody else is asked
    @Test
    fun theProdderAsksNobodyAfterTheFirstWhoAccepts() = scenario(players = 3) {
        turn(number = 3, active = carol)
        alice.battlefield(prodder)
        alice.library("Forest", "Swamp", "Swamp")
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        may(true)
        resolveAll()
        assertNull(pending)
        // a land's mana value is 0 (CR 202.3a): no damage
        assertEquals(listOf(20, 20, 20), lives())
        expect { alice.graveyard has "Forest" }
    }

    @Test
    fun theProdderGivesYouTheCardNobodySendsAway() = scenario(players = 3) {
        turn(number = 3, active = carol)
        alice.battlefield(prodder)
        alice.library(hauler, "Swamp", "Swamp")
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        may(false)
        may(false)
        resolveAll()
        assertEquals(listOf(20, 20, 20), lives())
        expect {
            alice.hand has hauler
            alice.graveyard.size shouldBe 0
        }
    }

    // ---- Piles (Epiphany by the Drownpool)

    // CR 700.3, 107.3a: X = 2, three cards; Alice separates, the opponent she chooses picks the pile she gets
    @Test
    fun theEpiphanyRevealsOneMoreThanX() = scenario(players = 3) {
        alice.battlefield(*lands("Island", 3))
        alice.hand(epiphany)
        alice.library(drudge, hauler, dirge, "Plains")
        alice.casts(epiphany, x = 2)
        resolveAll()
        choosePlayer(carol)
        assertEquals(alice.id, decision<Decision.ChooseObjects>().player)
        alice.chooses(drudge)
        assertEquals(carol.id, decision<Decision.ChooseOption>().player)
        answer(Answer.Option("first"))
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf<String?>(drudge)
            alice.graveyard.names.toSet() shouldBe setOf<String?>(hauler, dirge, epiphany)
            alice.library.names shouldBe listOf<String?>("Plains")
        }
    }

    // ---- There and back

    // CR 603.7, 400.7, 110.2a: at the next end step all come back untapped, a creature Alice only controlled under its owner's control
    @Test
    fun theIntermissionReturnsEachCreatureToItsOwner() = scenario(players = 3) {
        alice.battlefield(*lands("Plains", 3))
        alice.battlefield(hauler, tapped = true, counters = listOf(CounterKind.PowerToughness(1, 1) to 1))
        alice.hand(intermission)
        carol.battlefield(drudge)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(drudge), duration = Duration.Indefinitely)
        alice.casts(intermission, targets = listOf(hauler, drudge))
        resolveAll()
        expect {
            hauler.zone shouldBe Zone.Exile
            drudge.zone shouldBe Zone.Exile
        }
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            hauler.controller shouldBe alice.id
            hauler.tapped shouldBe false
            hauler.power shouldBe 2
            drudge.controller shouldBe carol.id
        }
    }

    // CR 611.2e, 613.1d-e: black besides white, a Zombie besides a Human; CR 608.2n: the sorcery is at the bottom of the library
    @Test
    fun thoseOnceOverAreBlackZombiesToo() = scenario {
        alice.battlefield(*lands("Swamp", 6))
        alice.hand(over)
        alice.graveyard(hauler, sentry)
        alice.library("Island", "Plains")
        alice.casts(over, targets = listOf(hauler, sentry))
        resolveAll()
        expect {
            hauler.zone shouldBe Zone.Battlefield
            hauler.colors.toSet() shouldBe setOf(Color.White, Color.Black)
            hauler.subtypes.toSet() shouldBe setOf(Subtype("Human"), Subtype("Zombie"))
            sentry.colors shouldBe listOf(Color.Black)
            sentry.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            sentry.subtypes.toSet() shouldBe setOf(Subtype("Construct"), Subtype("Zombie"))
            alice.library.names shouldBe listOf<String?>("Island", "Plains", over)
            alice.graveyard.size shouldBe 0
        }
    }

    // CR 702.10b, 611.2a: the creature found can attack at once; at the end step that permanent goes to the hand
    @Test
    fun orsaLendsACreatureForATurn() = scenario {
        alice.battlefield(orsa, counters = listOf(CounterKind.Loyalty to 9))
        alice.library("Island", hauler, dirge)
        alice.activates(orsa, ability = 2)
        resolveAll()
        assertFails { alice.chooses(dirge) }
        alice.chooses(hauler)
        resolveAll()
        expect {
            orsa.counters(CounterKind.Loyalty) shouldBe 1
            hauler hasKeyword Keyword.Haste.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hauler, defender = "bob")
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            bob.life shouldBe 18
            alice.hand.names shouldBe listOf<String?>(hauler)
        }
    }

    // CR 400.7: once it has left the battlefield it is another object, which stays where it is
    @Test
    fun orsaLeavesACreatureThatDiedInTheGraveyard() = scenario {
        alice.battlefield(orsa, counters = listOf(CounterKind.Loyalty to 9))
        alice.library("Island", hauler)
        alice.activates(orsa, ability = 2)
        resolveAll()
        if (pending != null) alice.chooses(hauler)
        resolveAll()
        move(hauler, Zone.Graveyard)
        advanceTo(TurnStep.End)
        resolveAll()
        expect { alice.graveyard has hauler }
    }

    // ---- Tokens and targets

    // CR 111.4, 603.6c: each of the two tokens has the ability
    @Test
    fun bothDevilsDealDamageAsTheyDie() = scenario {
        alice.battlefield(*lands("Mountain", 5))
        alice.hand(jig, sweep)
        alice.casts(jig)
        resolveAll()
        alice.casts(sweep)
        playOut("bob")
        expect {
            bob.life shouldBe 18
            alice.battlefield.names.count { it == "Devil Token" } shouldBe 0
        }
    }

    // CR 603.2c: one spell, two of your Wolves and Werewolves its targets: twice, before the spell resolves
    @Test
    fun thePartisanHowlsForEachWolfASpellTargets() = scenario {
        alice.battlefield(partisan, moonkin, "Forest")
        alice.hand(twinGrowth)
        alice.casts(twinGrowth, targets = listOf(partisan, moonkin))
        playOut()
        assertEquals(2, wolves())
        expect { partisan.power shouldBe 3 }
    }

    // An opponent's spell too; not an ability, and not a spell whose targets are neither Wolf nor Werewolf or another player's
    @Test
    fun thePartisanAnswersSpellsOfAnyPlayerButNoAbilities() = scenario(players = 3) {
        alice.battlefield(partisan, prong, hauler, "Forest")
        alice.hand(twinGrowth)
        bob.battlefield("Forest", drudge)
        bob.hand(twinGrowth)
        carol.battlefield(moonkin)
        alice.activates(prong, target = partisan)
        playOut()
        assertEquals(0, wolves())
        alice.casts(twinGrowth, targets = listOf(hauler, moonkin))
        playOut()
        assertEquals(0, wolves())
        alice.passes()
        bob.casts(twinGrowth, targets = listOf(partisan, drudge))
        playOut()
        assertEquals(1, wolves())
    }

    private fun Scenario.wolves(): Int = alice.battlefield.names.count { it == "Wolf Token" }
}
