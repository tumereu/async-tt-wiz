package arcanum.engine.sets.akh

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.change.Changes
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** AKH chunk 13, played: destroying, discarding, drawing, ending the turn, granted abilities and life. */
class AkhChunk13DestroyDrawAndLifeScenariosTest {
    private val brick = CounterKind.Named("brick")

    private val sweep = Cards.invent("Rubblefist Sweep", "{X}{R}", "Sorcery", "Destroy X target artifacts.")
    private val gorger = Cards.invent("Rust Gorger", "{2}{G}", "Creature — Beast", """
        When this creature enters, you may destroy target artifact.
        Artifacts your opponents control enter tapped.
    """, "2/2")
    private val longhorn = Cards.invent("Frenzied Longhorn", "{1}{R}", "Creature — Minotaur Warrior", "When this creature enters, discard a card.", "4/3")
    private val morrow = Cards.invent("Draw on the Morrow", "{X}{U}{U}", "Instant", "Draw X cards, then discard a card.")
    private val acolyte = Cards.invent("Truthseeking Acolyte", "{1}{U}", "Creature — Human Wizard",
        "{T}: Draw a card, then discard a card. Activate only if you've cast a noncreature spell this turn.", "1/3")
    private val learning = Cards.invent("Ordeal of Learning", "{3}{U}", "Enchantment", """
        When this enchantment enters, draw three cards, then discard a card.
        When a Cartouche you control enters, return this enchantment to its owner's hand.
    """)
    private val finale = Cards.invent("Ruinous Finale", "{2}{R}", "Instant", """
        End the turn. (Exile all spells and abilities from the stack, including this card. The player whose turn it is discards down to their maximum hand size. Damage wears off, and "this turn" and "until end of turn" effects end.)
        At the beginning of your next end step, you lose the game.
    """)
    private val charioteer = Cards.invent("Jackal Charioteer", "{1}{R}{G}", "Creature — Jackal Warrior", """
        Trample
        Other creatures you control have trample.
    """, "3/3")
    private val horak = Cards.invent("Horak, the Honored", "{1}{B}{R}", "Legendary Creature — Minotaur Warrior", """
        First strike
        Other Minotaurs you control have first strike.
        As long as you have one or fewer cards in hand, Minotaurs you control get +2/+0.
        Whenever Horak deals combat damage to a player, each player discards a card.
    """, "2/2")
    private val senet = Cards.invent("Senet, Voice of Defiance", "{3}{R}{G}", "Legendary Creature — Human Warrior", """
        Flash
        Double strike, vigilance, haste
        Other creatures you control have haste.
        {W}, {T}: Untap another target creature.
    """, "3/4")
    private val portal = Cards.invent("Portal to the Hereafter", "{3}", "Artifact", """
        Whenever a nontoken creature you control dies, you gain 1 life. Then you may draw a card. If you do, discard a card.
        {2}, {T}, Sacrifice this artifact: Search your graveyard, hand, and/or library for a card named Hierophant-Queen's Boon and put it onto the battlefield. If you search your library this way, shuffle. Activate only if there are six or more creature cards in your graveyard.
    """)
    private val shrine = Cards.invent("Sunken River Shrine", "{3}", "Artifact", """
        {1}, {T}: You gain 1 life. Put a brick counter on this artifact.
        {T}: You gain 2 life. Activate only if there are three or more brick counters on this artifact.
    """)
    private val naga = Cards.invent("Withered Naga", "{2}{B}", "Creature — Zombie Snake",
        "{3}{B}: Target opponent loses 2 life and you gain 2 life. Activate only if you control a Liliana planeswalker.", "3/2")
    private val mummy = Cards.invent("Ragged Mummy", "{1}{B}", "Creature — Zombie Jackal", "When this creature dies, each opponent loses 2 life.", "1/2")
    private val seat = Cards.invent("Seat of the God-Queen", "{2}", "Legendary Artifact",
        "At the beginning of your end step, each opponent loses life equal to the number of tapped creatures you control.")
    private val servitor = Cards.invent("Errant Servitor", "{W}{B}", "Creature — Zombie",
        "Whenever another Zombie you control enters, each opponent loses 1 life and you gain 1 life.", "2/2")

    private val boon = Cards.invent("Hierophant-Queen's Boon", "{7}", "Artifact", "")
    private val ox = Cards.invent("Akh13 Ox", "{1}{W}", "Creature — Ox", "", "3/3")
    private val boar = Cards.invent("Akh13 Boar", "{1}{G}", "Creature — Boar", "", "5/2")
    private val bull = Cards.invent("Akh13 Bull", "{1}{R}", "Creature — Minotaur", "", "3/3")
    private val rock = Cards.invent("Akh13 Rock", "{1}", "Artifact", "")
    private val urn = Cards.invent("Akh13 Urn", "{1}", "Artifact", "")
    private val cheer = Cards.invent("Akh13 Cheer", "{W}", "Instant", "You gain 1 life.")
    private val toast = Cards.invent("Akh13 Toast", "{W}", "Instant", "You gain 2 life.")
    private val slay = Cards.invent("Akh13 Slay", "{B}", "Instant", "Destroy target creature.")
    private val refresh = Cards.invent("Akh13 Refresh", "{U}", "Instant", "Untap target creature.")
    private val hoard = Cards.invent("Akh13 Hoard", "{R}", "Sorcery", "Create a Treasure token.")
    private val raise = Cards.invent("Akh13 Raise", "{B}", "Sorcery", "Create two 2/2 black Zombie creature tokens.")
    private val cartouche = Cards.invent("Akh13 Cartouche", "{U}", "Enchantment — Aura Cartouche", """
        Enchant creature you control
        Enchanted creature gets +1/+1.
    """)
    private val lilianaWalker = Cards.invent("Akh13 Liliana", "{2}{B}", "Legendary Planeswalker — Liliana", "[+1]: You gain 1 life.", loyalty = "3")
    private val ajaniWalker = Cards.invent("Akh13 Ajani", "{2}{W}", "Legendary Planeswalker — Ajani", "[+1]: You gain 1 life.", loyalty = "3")
    private val loyalty = listOf(CounterKind.Loyalty to 3)

    /** Whether [player] may activate an ability of [name] now. */
    private fun Scenario.canActivate(player: ScenarioPlayer, name: String): Boolean =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }

    private fun Scenario.libraries(players: List<ScenarioPlayer>) = players.forEach { it.library(*Array(6) { "Island" }) }

    // ---- Destroying artifacts

    // CR 107.3a, 601.2c: X = 2 takes exactly two targets, all artifacts, whoever controls them; the third stays
    @Test
    fun sweepDestroysXArtifacts() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", rock)
        bob.battlefield(urn, shrine, ox)
        alice.hand(sweep)
        alice.casts(sweep, x = 2, targets = listOf(urn, rock))
        playOut()
        expect {
            bob.graveyard has urn
            alice.graveyard has rock
            shrine.zone shouldBe Zone.Battlefield
            ox.zone shouldBe Zone.Battlefield
        }
    }

    // CR 614.1d, 614.12, 109.5: an opponent's artifact enters tapped, a token too; their other permanents and Alice's artifacts don't
    @Test
    fun gorgerTapsOnlyOpponentsArtifacts() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(gorger)
        bob.battlefield("Mountain", "Mountain", "Plains", "Plains")
        bob.hand(rock, hoard, ox)
        bob.casts(hoard, paying = listOf("Mountain"))
        playOut()
        expect { "Treasure Token".tapped shouldBe true }
        bob.casts(rock, paying = listOf("Mountain#1"))
        playOut()
        bob.casts(ox, paying = listOf("Plains", "Plains"))
        playOut()
        expect {
            rock.tapped shouldBe true
            ox.tapped shouldBe false
        }
    }

    // CR 608.2d, 109.5: the only artifact is Alice's own: she may leave it; her next one enters untapped
    @Test
    fun gorgerMayLeaveTheArtifactAndDoesNotTapItsControllers() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Plains", rock)
        alice.hand(gorger, urn)
        alice.casts(gorger, paying = listOf("Forest", "Forest", "Forest"))
        playOut(may = false)
        alice.casts(urn)
        playOut()
        expect {
            gorger.zone shouldBe Zone.Battlefield
            rock.zone shouldBe Zone.Battlefield
            urn.zone shouldBe Zone.Battlefield
            urn.tapped shouldBe false
        }
    }

    // CR 603.6a, 701.8a
    @Test
    fun gorgerDestroysAnArtifact() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", rock)
        bob.battlefield(urn, ox)
        alice.hand(gorger)
        alice.casts(gorger)
        allPass()
        assertEquals(setOf(target(rock), target(urn)), decision<Decision.Targets>().options.toSet())
        targets(urn)
        playOut()
        expect {
            bob.graveyard has urn
            rock.zone shouldBe Zone.Battlefield
        }
    }

    // ---- Drawing and discarding

    // CR 701.9a, 609.3: its controller chooses; with an empty hand nothing is discarded and it stays
    @Test
    fun longhornDiscardsACard() {
        scenario {
            alice.battlefield("Mountain", "Mountain")
            alice.hand(longhorn, ox, boar)
            bob.hand(cheer)
            alice.casts(longhorn)
            playOut(boar)
            expect {
                alice.graveyard has boar
                alice.hand has ox
                bob.hand has cheer
            }
        }
        scenario {
            alice.battlefield("Mountain", "Mountain")
            alice.hand(longhorn)
            alice.casts(longhorn)
            playOut()
            expect {
                longhorn.zone shouldBe Zone.Battlefield
                alice.graveyard.size shouldBe 0
            }
        }
    }

    // CR 107.3a, 608.2c: X cards first, then one discarded, one of those just drawn included; X = 0 only discards
    @Test
    fun morrowDrawsXThenDiscards() {
        scenario {
            alice.battlefield(*Array(5) { "Island" })
            alice.hand(morrow, ox)
            alice.library("Forest", "Swamp", "Plains", "Mountain")
            alice.casts(morrow, x = 3)
            allPass()
            assertEquals(4, decision<Decision.ChooseObjects>().options.size)
            alice.chooses(ox)
            expect {
                alice.hand.size shouldBe 3
                alice.library.names shouldBe listOf("Mountain")
                alice.graveyard has ox
                alice.graveyard has morrow
            }
        }
        scenario {
            alice.battlefield("Island", "Island")
            alice.hand(morrow, ox)
            alice.library("Forest")
            alice.casts(morrow, x = 0)
            playOut()
            expect {
                alice.graveyard has ox
                alice.library.size shouldBe 1
            }
        }
    }

    // CR 602.5b: neither an opponent's noncreature spell nor Alice's creature spell allows it; her own instant does, already as it is cast
    @Test
    fun acolyteNeedsYourOwnNoncreatureSpell() = scenario {
        alice.battlefield(acolyte, "Plains", "Plains", "Plains")
        alice.hand(ox, cheer, boar)
        alice.library("Forest", "Swamp")
        bob.battlefield("Plains")
        bob.hand(toast)
        alice.casts(ox)
        playOut()
        alice.passes()
        bob.casts(toast)
        playOut()
        assertFalse(canActivate(alice, acolyte))
        alice.casts(cheer)
        assertTrue(canActivate(alice, acolyte))
        alice.activates(acolyte)
        playOut(boar)
        expect {
            alice.hand has "Forest"
            alice.graveyard has boar
            acolyte.tapped shouldBe true
        }
    }

    // CR 603.6a, 109.5, 400.3: three cards, one discarded; Alice's Cartouche returns it
    @Test
    fun learningReturnsWithYourCartouche() = scenario {
        alice.battlefield(*Array(5) { "Island" })
        alice.battlefield(ox)
        alice.hand(learning, cartouche, boar)
        alice.library("Forest", "Swamp", "Plains", "Mountain")
        alice.casts(learning)
        playOut(boar)
        expect {
            alice.hand.size shouldBe 4
            alice.library.size shouldBe 1
            alice.graveyard has boar
        }
        alice.casts(cartouche, target = ox)
        playOut()
        expect {
            alice.hand has learning
            ox.power shouldBe 4
        }
    }

    // ---- Ending the turn

    // CR 725.1b, 725.1d, 514.1, 603.7b: on Bob's turn his spell is exiled with the Finale and he discards to seven; Alice loses at the
    // beginning of her own next end step, not at Bob's or Carol's; the others play on
    @Test
    fun finaleEndsAnOpponentsTurnAndLosesOnYourNext() = scenario(players = 3) {
        turn(number = 2, active = bob)
        libraries(listOf(alice, bob, carol))
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(finale)
        bob.battlefield("Plains", "Plains")
        bob.hand(ox, *Array(8) { "Forest" })
        bob.casts(ox)
        bob.passes()
        carol.passes()
        alice.casts(finale)
        allPass()
        assertEquals(1, decision<Decision.ChooseObjects>().min)
        bob.answers(Answer.Objects(decision<Decision.ChooseObjects>().options.take(1)))
        expect {
            alice.exile has finale
            bob.exile has ox
            bob.hand.size shouldBe 7
        }
        advanceTo(TurnStep.PostcombatMain, turn = 4)
        assertEquals(alice.id, state.turn.active)
        assertFalse(state.player(alice.id).lost)
        advanceTo(TurnStep.End, turn = 4)
        playOut()
        assertTrue(state.player(alice.id).lost)
        assertFalse(state.player(bob.id).lost)
        assertFalse(state.player(carol.id).lost)
    }

    // CR 725.1e, 603.7b: cast on Alice's own turn, in the main phase or in the end step itself, that turn's end step is skipped or already
    // begun: she loses at the end step of her turn after
    @Test
    fun finaleOnYourOwnTurnWaitsForTheTurnAfter() {
        for (step in listOf(TurnStep.PrecombatMain, TurnStep.End)) scenario {
            libraries(listOf(alice, bob))
            alice.battlefield("Mountain", "Mountain", "Mountain")
            alice.hand(finale)
            if (step == TurnStep.End) advanceTo(TurnStep.End)
            alice.casts(finale)
            playOut()
            assertFalse(state.player(alice.id).lost)
            advanceTo(TurnStep.PostcombatMain, turn = 3)
            assertFalse(state.player(alice.id).lost)
            advanceTo(TurnStep.End, turn = 3)
            playOut()
            assertTrue(state.player(alice.id).lost)
        }
    }

    // ---- Granted abilities

    // CR 613.1f, 702.19b: Alice's other creatures have it, not Bob's, and only while it is on the battlefield
    @Test
    fun charioteerGrantsTrample() = scenario {
        alice.battlefield(charioteer, boar, "Swamp")
        bob.battlefield(ox)
        alice.hand(slay)
        expect {
            boar hasKeyword Keyword.Trample.kind
            ox lacksKeyword Keyword.Trample.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(boar)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ox to boar)
        while (pending == null) passPriority()
        divideAsSuggested()
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 18 }
        alice.casts(slay, target = charioteer)
        playOut()
        expect { boar lacksKeyword Keyword.Trample.kind }
    }

    // CR 613.4c, 611.3a: the bonus covers itself too, follows Alice's hand alone, and touches neither toughness nor an opponent's Minotaur
    @Test
    fun horakCountsItsControllersHand() = scenario {
        alice.battlefield(horak, bull, ox, "Plains")
        alice.hand(cheer, boar)
        bob.battlefield(longhorn)
        expect {
            horak.power shouldBe 2
            bull.power shouldBe 3
            bull hasKeyword Keyword.FirstStrike.kind
            ox lacksKeyword Keyword.FirstStrike.kind
            longhorn lacksKeyword Keyword.FirstStrike.kind
        }
        alice.casts(cheer)
        expect {
            horak.power shouldBe 4
            horak.toughness shouldBe 2
            bull.power shouldBe 5
            ox.power shouldBe 3
            longhorn.power shouldBe 4
        }
    }

    // CR 510.2, 101.4, 701.9a: every player discards, the one not hit and Alice too; her hand of one then turns the bonus on
    @Test
    fun horakMakesEachPlayerDiscard() = scenario(players = 3) {
        alice.battlefield(horak)
        alice.hand(ox, boar)
        bob.hand(rock)
        carol.hand(urn, bull)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(horak, defender = "bob")
        advanceTo(TurnStep.CombatDamage)
        playOut(boar, bull)
        expect {
            bob.life shouldBe 18
            alice.hand.names shouldBe listOf(ox)
            bob.hand.size shouldBe 0
            bob.graveyard has rock
            carol.hand.names shouldBe listOf(urn)
            horak.power shouldBe 4
        }
    }

    // CR 702.10b, 702.10c, 115.3: with haste a creature that came this turn attacks, and Senet uses {T} at once, on another creature only
    @Test
    fun senetGivesHasteAndUntapsAnotherCreature() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Forest", "Forest", "Plains")
        alice.battlefield(boar, sick = true)
        bob.battlefield(ox, tapped = true)
        alice.hand(senet)
        alice.casts(senet, paying = listOf("Mountain", "Mountain", "Mountain", "Forest", "Forest"))
        playOut()
        expect {
            boar hasKeyword Keyword.Haste.kind
            ox lacksKeyword Keyword.Haste.kind
        }
        hits(boar)
        expect {
            bob.life shouldBe 15
            boar.tapped shouldBe true
        }
        perform(Input.Activate(alice.id, card(senet), Engine.options(state, alice.id).filterIsInstance<Input.Activate>().first { it.source == card(senet) }.ability))
        assertEquals(setOf(target(boar), target(ox)), decision<Decision.Targets>().options.toSet())
        targets(boar)
        playOut()
        expect {
            boar.tapped shouldBe false
            senet.tapped shouldBe true
        }
    }

    // CR 702.8a, 702.4b, 702.20b: cast on Bob's turn; on Alice's next she hits twice and stays untapped
    @Test
    fun senetHasFlashAndDoubleStrike() = scenario {
        turn(number = 2, active = bob)
        libraries(listOf(alice, bob))
        alice.battlefield("Mountain", "Mountain", "Mountain", "Forest", "Forest")
        alice.hand(senet)
        bob.passes()
        alice.casts(senet)
        playOut()
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        alice.attacks(senet)
        advanceTo(TurnStep.PostcombatMain, turn = 3)
        expect {
            bob.life shouldBe 14
            senet.tapped shouldBe false
        }
    }

    // ---- Life

    // CR 700.4, 111.1, 118.12: a nontoken creature of Alice's only; without the draw nothing is discarded, the life is gained anyway
    @Test
    fun portalLootsForYourNontokenCreatures() = scenario {
        alice.battlefield(portal, bull, longhorn, "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(raise, slay, slay, slay, boar)
        alice.library("Forest", "Plains")
        bob.battlefield(ox)
        alice.casts(raise)
        playOut()
        alice.casts(slay, target = ox)
        playOut()
        expect {
            alice.life shouldBe 20
            alice.library.size shouldBe 2
        }
        alice.casts(slay, target = bull)
        playOut(boar)
        expect {
            alice.life shouldBe 21
            alice.library.size shouldBe 1
            alice.graveyard has boar
            alice.hand has "Forest"
        }
        alice.casts(slay, target = longhorn)
        playOut(may = false)
        expect {
            alice.life shouldBe 22
            alice.library.size shouldBe 1
            alice.hand.size shouldBe 1
        }
    }

    // CR 603.10a, 111.1: a Zombie token dying does nothing
    @Test
    fun portalIgnoresTokens() = scenario {
        alice.battlefield(portal, "Swamp", "Swamp")
        alice.hand(raise, slay)
        alice.library("Forest")
        alice.casts(raise)
        playOut()
        alice.casts(slay)
        answer(Answer.Targets(decision<Decision.Targets>().options.take(1)))
        playOut()
        expect {
            alice.life shouldBe 20
            alice.library.size shouldBe 1
            alice.graveyard has slay
        }
    }

    // CR 602.5b: creature cards in Alice's own graveyard, six of them; an artifact there or Bob's creatures don't count
    @Test
    fun portalNeedsSixCreatureCardsInYourGraveyard() {
        scenario {
            alice.battlefield(portal, "Swamp", "Swamp")
            alice.graveyard(ox, ox, ox, boar, boar, rock)
            bob.graveyard(ox, ox)
            assertFalse(canActivate(alice, portal))
        }
        scenario {
            alice.battlefield(portal, "Swamp", "Swamp")
            alice.graveyard(ox, ox, ox, boar, boar, bull)
            assertTrue(canActivate(alice, portal))
        }
    }

    // CR 701.23, 201.2, 602.2b: put onto the battlefield from the graveyard or from the library, the Portal sacrificed as a cost
    @Test
    fun portalPutsTheNamedCardOntoTheBattlefield() {
        scenario {
            alice.battlefield(portal, "Swamp", "Swamp")
            alice.graveyard(ox, ox, ox, boar, boar, bull, boon)
            alice.library("Forest", "Plains")
            alice.activates(portal)
            playOut(boon, options = listOf("graveyard"))
            expect {
                boon.zone shouldBe Zone.Battlefield
                boon.tapped shouldBe false
                alice.graveyard has portal
                alice.library.names shouldBe listOf("Forest", "Plains")
            }
        }
        scenario {
            alice.battlefield(portal, "Swamp", "Swamp")
            alice.graveyard(ox, ox, ox, boar, boar, bull)
            alice.library("Forest", boon, "Plains")
            alice.activates(portal)
            playOut(boon, options = listOf("library"))
            expect {
                boon.zone shouldBe Zone.Battlefield
                alice.library.size shouldBe 2
            }
        }
    }

    // CR 602.5b, 122.1: with two counters the second ability isn't allowed; the third counter opens it
    @Test
    fun shrineOpensAtThreeBrickCounters() {
        scenario {
            alice.battlefield(shrine, counters = listOf(brick to 2))
            assertFailsWith<IllegalArgumentException> { alice.activates(shrine, ability = 1) }
        }
        scenario {
            alice.battlefield(shrine, counters = listOf(brick to 2))
            alice.battlefield("Island")
            alice.activates(shrine)
            playOut()
            expect {
                alice.life shouldBe 21
                shrine.counters(brick) shouldBe 3
                shrine.tapped shouldBe true
            }
            change(Changes.tap(state, card(shrine), tapped = false)!!)
            alice.activates(shrine, ability = 1)
            playOut()
            expect {
                alice.life shouldBe 23
                shrine.counters(brick) shouldBe 3
            }
        }
    }

    // CR 602.5b, 205.3j: a Liliana Alice controls; Bob's or an Ajani don't do
    @Test
    fun nagaNeedsYourLiliana() {
        scenario(players = 3) {
            alice.battlefield(naga, "Swamp", "Swamp", "Swamp", "Swamp")
            alice.battlefield(ajaniWalker, counters = loyalty)
            bob.battlefield(lilianaWalker, counters = loyalty)
            assertFalse(canActivate(alice, naga))
        }
        scenario(players = 3) {
            alice.battlefield(naga, "Swamp", "Swamp", "Swamp", "Swamp")
            alice.battlefield(lilianaWalker, counters = loyalty)
            assertTrue(canActivate(alice, naga))
            alice.activates(naga, target = "carol")
            playOut()
            expect {
                alice.life shouldBe 22
                bob.life shouldBe 20
                carol.life shouldBe 18
            }
        }
    }

    // CR 603.6c, 603.10a, 102.2: each opponent of its controller, whoever killed it
    @Test
    fun mummyCostsEachOpponentTwo() = scenario(players = 3) {
        alice.battlefield("Swamp")
        alice.hand(slay)
        bob.battlefield(mummy)
        alice.casts(slay, target = mummy)
        playOut()
        expect {
            alice.life shouldBe 18
            bob.life shouldBe 20
            carol.life shouldBe 18
        }
    }

    // CR 513.1, 608.2h: Alice's tapped creatures, counted as it resolves: one of two is untapped in response; Bob's tapped one never counts
    @Test
    fun seatCountsTappedCreaturesAsItResolves() = scenario(players = 3) {
        alice.battlefield(seat, longhorn, "Island")
        alice.battlefield(boar, bull, tapped = true)
        alice.battlefield(rock, tapped = true)
        alice.hand(refresh)
        bob.battlefield(ox, tapped = true)
        advanceTo(TurnStep.End)
        expect { stack.size shouldBe 1 }
        alice.casts(refresh, target = boar)
        playOut()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 19
            carol.life shouldBe 19
        }
    }

    // CR 603.2c, 603.6a: once for each Zombie, tokens too; neither itself, a creature that is no Zombie nor an opponent's Zombie
    @Test
    fun servitorDrainsForEachOtherZombie() = scenario(players = 3) {
        alice.battlefield("Plains", "Swamp", "Swamp", "Plains", "Plains")
        alice.hand(servitor, raise, ox)
        alice.casts(servitor, paying = listOf("Plains", "Swamp"))
        playOut()
        expect { alice.life shouldBe 20 }
        alice.casts(raise)
        playOut()
        alice.casts(ox)
        playOut()
        expect {
            ox.zone shouldBe Zone.Battlefield
            alice.life shouldBe 22
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    // CR 109.5: an opponent's Zombie
    @Test
    fun servitorIgnoresAnOpponentsZombie() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(servitor)
        bob.battlefield("Swamp")
        bob.hand(raise)
        bob.casts(raise)
        playOut()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 20
        }
    }
}
