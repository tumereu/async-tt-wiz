package arcanum.engine.sets.hou

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Hour of Devastation chunk 10 in play: blocking only beside another Zombie, copying spells, costs that count every player's permanents or make
 * Sphinxes cheaper, piles split by a chosen opponent, a creature card raised as a hasty Zombie, spells that reward hitting one planeswalker type,
 * drawing for each -1/-1 countered creature that dies, and returning a land instead of discarding. 3 players where they touch opponents. */
class HouChunk10CostsCopiesDamageAndGodsScenariosTest {
    private val cleaver = Cards.invent("Hou10 Marrow Cleaver", "{2}{B}", "Creature — Zombie Minotaur",
        "This creature can't block unless you control another Zombie.", "3/3")
    private val intellect = Cards.invent("Hou10 Mirrored Intellect", "{6}{U}", "Enchantment",
        "Whenever you cast an instant or sorcery spell, you may copy that spell. You may choose new targets for the copy.")
    private val unveiling = Cards.invent("Hou10 Hour of Unveiling", "{3}{W}{W}{W}", "Sorcery", """
        This spell costs {3} less to cast if there are ten or more nonland permanents on the battlefield.
        Destroy all nonland permanents.
    """)
    private val sovereign = Cards.invent("Hou10 Umbrel", "{4}{U}{U}", "Legendary Creature — Sphinx", """
        Flying
        Sphinx spells you cast cost {2} less to cast.
        Whenever Hou10 Umbrel or another Sphinx you control enters, reveal the top four cards of your library. An opponent separates those cards into two piles. Put one pile into your hand and the other into your graveyard.
    """, "4/4")
    private val will = Cards.invent("Hou10 Paramount Will", "{2}{U}", "Instant", """
        Choose one —
        • Counter target spell unless its controller pays {3}.
        • Look at the top four cards of your library. Put one of them into your hand and the rest on the bottom of your library in any order.
    """)
    private val boon = Cards.invent("Hou10 Boon of the God-King", "{7}", "Artifact",
        "At the beginning of combat on your turn, you may exile a creature card from your graveyard. If you do, create a token that's a copy of that card, except it's a 4/4 black Zombie. It gains haste until end of turn.")
    private val swarm = Cards.invent("Hou10 Swarm Deity", "{4}{U}{R}", "Legendary Creature — God", """
        Flying
        Whenever you draw a card, create a 1/1 blue and red Insect creature token with flying and haste.
        {2}{U}{R}: Draw a card, then discard a card.
        When Hou10 Swarm Deity dies, return it to its owner's hand at the beginning of the next end step.
    """, "4/4")
    private val scour = Cards.invent("Hou10 Scour Away", "{1}{R}", "Instant", """
        Choose one —
        • Hou10 Scour Away deals 3 damage to target creature.
        • Destroy target artifact.
    """)
    private val firebrandFall = Cards.invent("Hou10 Fall of the Firebrand", "{R}", "Instant",
        "Hou10 Fall of the Firebrand deals 5 damage to target red creature or red planeswalker. If that permanent is a Chandra planeswalker, you may discard a card. If you do, draw a card.")
    private val gorger = Cards.invent("Hou10 Rift Gorger", "{5}{R}{R}", "Creature — Hellion",
        "When this creature enters, it deals 3 damage to each other creature.", "6/6")
    private val devotee = Cards.invent("Hou10 Devotee", "{3}{R}", "Creature — Minotaur Archer",
        "{4}{R}: This creature deals 2 damage to target opponent or planeswalker.", "4/3")
    private val worldwakerFall = Cards.invent("Hou10 Fall of the Worldwaker", "{2}{G}", "Sorcery",
        "Destroy target Forest, green enchantment, or green planeswalker. If that permanent was a Nissa planeswalker, draw a card.")
    private val gnat = Cards.invent("Hou10 Bleak Gnat", "{1}{B}", "Creature — Insect Horror", """
        Flying
        Whenever you cast a Bolas planeswalker spell, you may sacrifice this creature. If you do, destroy target creature.
    """, "2/1")
    private val stinger = Cards.invent("Hou10 Stinger Deity", "{3}{B}{R}", "Legendary Creature — God", """
        Whenever a creature with a -1/-1 counter on it dies, draw a card.
        {1}{B}{R}: Put a -1/-1 counter on another target creature.
        When Hou10 Stinger Deity dies, return it to its owner's hand at the beginning of the next end step.
    """, "6/5")
    private val lesson = Cards.invent("Hou10 Woeful Lesson", "{2}{U}", "Instant",
        "Draw two cards. Then discard a card unless you return a land you control to its owner's hand.")

    private val bear = Cards.invent("Hou10 Reed Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Hou10 Shale Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val giant = Cards.invent("Hou10 Mesa Giant", "{4}{G}", "Creature — Giant", "", "5/5")
    private val shambler = Cards.invent("Hou10 Dust Shambler", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val sphinx = Cards.invent("Hou10 Lesser Sphinx", "{2}{U}", "Creature — Sphinx", "", "2/2")
    private val healer = Cards.invent("Hou10 Oasis Healer", "{W}", "Creature — Human Cleric", "When this creature enters, you gain 3 life.", "1/1")
    private val trinket = Cards.invent("Hou10 Trinket", "{1}", "Artifact")
    private val charm = Cards.invent("Hou10 Verdant Charm", "{G}", "Enchantment")
    private val rune = Cards.invent("Hou10 Sapphire Rune", "{U}", "Enchantment")
    private val scorch = Cards.invent("Hou10 Scorch", "{R}", "Instant", "Hou10 Scorch deals 1 damage to any target.")
    private val verdict = Cards.invent("Hou10 Last Verdict", "{1}{B}", "Instant", "Destroy target creature.")
    private val insight = Cards.invent("Hou10 Insight", "{U}", "Sorcery", "Draw two cards.")
    private val chandra = Cards.invent("Hou10 Chandra, Dune Flame", "{2}{R}", "Legendary Planeswalker — Chandra", "[+1]: You gain 1 life.", loyalty = "3")
    private val nissa = Cards.invent("Hou10 Nissa, Oasis Keeper", "{2}{G}", "Legendary Planeswalker — Nissa", "[+1]: You gain 1 life.", loyalty = "3")
    private val garruk = Cards.invent("Hou10 Garruk, Dune Hunter", "{2}{G}", "Legendary Planeswalker — Garruk", "[+1]: You gain 1 life.", loyalty = "3")
    private val bolas = Cards.invent("Hou10 Nicol Bolas, Dune Tyrant", "{2}{B}", "Legendary Planeswalker — Bolas", "[+1]: You gain 1 life.", loyalty = "3")

    private val m1m1 = CounterKind.PowerToughness(-1, -1)
    private fun loyal(n: Int) = listOf(CounterKind.Loyalty to n)

    /** Whether [player] could cast [name] now, its cost included. */
    private fun Scenario.canCast(player: ScenarioPlayer, name: String): Boolean =
        Engine.options(state, player.id).any { it is Input.Cast && it.card == card(name) }

    private fun Scenario.targetOptions() = decision<Decision.Targets>().options.toSet()

    // ---- Restriction

    // CR 509.1b: Alice's Zombie doesn't let Bob's Cleaver block
    @Test
    fun cleaverAloneCantBlock() = scenario {
        alice.battlefield(shambler)
        bob.battlefield(cleaver)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(shambler)
        playOut()
        assertFailsWith<Throwable> { bob.blocks(cleaver to shambler) }
    }

    // CR 509.1b, 611.3a
    @Test
    fun cleaverBlocksBesideAnotherZombie() = scenario {
        alice.battlefield(bear)
        bob.battlefield(cleaver, shambler)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        allPass()
        bob.blocks(cleaver to bear)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            alice.graveyard has bear
            bob.battlefield has cleaver
        }
    }

    // ---- Copy

    // CR 707.10c: the copy may be given a new target, another opponent; the copy resolves first and isn't cast, so nothing copies it (CR 707.10)
    @Test
    fun intellectCopiesASpellWithANewTarget() = scenario(players = 3) {
        alice.battlefield(intellect, "Mountain")
        alice.hand(scorch)
        alice.casts(scorch, target = "bob")
        resolveAll()
        may(true)
        // the second "may": new targets for the copy
        may(true)
        targets("carol")
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 19
            carol.life shouldBe 19
            alice.graveyard.size shouldBe 1
        }
    }

    // CR 603.5: declined; an opponent's instant doesn't trigger it
    @Test
    fun intellectIsOptionalAndOnlyForYourSpells() = scenario(players = 3) {
        alice.battlefield(intellect, "Mountain")
        alice.hand(scorch)
        bob.battlefield("Mountain")
        bob.hand(scorch)
        alice.casts(scorch, target = "carol")
        resolveAll()
        may(false)
        resolveAll()
        expect { carol.life shouldBe 19 }
        passPriority()
        bob.casts(scorch, target = "carol")
        assertEquals(1, state.stack.size)
        resolveAll()
        expect { carol.life shouldBe 18 }
    }

    // ---- Costs

    // CR 601.2f: ten nonland permanents among all players; lands aren't counted and stay
    @Test
    fun unveilingCostsLessWithTenNonlandPermanents() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", trinket, trinket, bear)
        bob.battlefield(ogre, rune, charm, "Forest")
        carol.battlefield(shambler, shambler, giant)
        carol.battlefield(nissa, counters = loyal(3))
        alice.hand(unveiling)
        assertTrue(canCast(alice, unveiling))
        alice.casts(unveiling)
        resolveAll()
        expect {
            alice.battlefield.names shouldBe listOf("Plains", "Plains", "Plains")
            bob.battlefield.names shouldBe listOf("Forest")
            carol.battlefield.isEmpty()
        }
    }

    // CR 601.2f: nine aren't enough, so three lands don't pay for it
    @Test
    fun unveilingCostsFullWithNine() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", trinket, trinket, bear)
        bob.battlefield(ogre, rune, charm, "Forest")
        carol.battlefield(shambler, shambler, giant)
        alice.hand(unveiling)
        assertFalse(canCast(alice, unveiling))
    }

    // CR 601.2f (another Sphinx for {U}; the {U} stays), 603.6a, 700.3 (an opponent of Alice's choice splits, Alice takes a pile)
    @Test
    fun umbrelMakesASphinxCheaperAndSplitsFourCards() = scenario(players = 3) {
        alice.battlefield(sovereign, "Island")
        alice.hand(sphinx)
        alice.library(bear, ogre, "Forest", "Swamp", "Plains")
        alice.casts(sphinx)
        resolveAll()
        assertEquals(alice.id, decision<Decision.ChoosePlayer>().player)
        answer(Answer.Player(carol.id))
        resolveAll()
        val split = decision<Decision.ChooseObjects>()
        assertEquals(carol.id, split.player)
        assertEquals(4, split.options.size)
        carol.chooses(bear)
        assertEquals(alice.id, decision<Decision.ChooseOption>().player)
        alice.answers(Answer.Option("second"))
        resolveAll()
        expect {
            alice.hand.names.toSet() shouldBe setOf(ogre, "Forest", "Swamp")
            alice.graveyard.names shouldBe listOf(bear)
            alice.library.names shouldBe listOf("Plains")
        }
    }

    // CR 601.2f: Umbrel in hand doesn't make itself cheaper; CR 603.6a: it triggers for itself. An opponent's Sphinx costs its full price
    @Test
    fun umbrelTriggersForItselfAtFullPrice() = scenario {
        alice.battlefield(*Array(5) { "Island" })
        alice.hand(sovereign)
        bob.battlefield("Island")
        assertFalse(canCast(alice, sovereign))
        alice.battlefield("Island")
        alice.library(bear, ogre, "Forest", "Swamp", "Plains")
        assertTrue(canCast(alice, sovereign))
        alice.casts(sovereign)
        resolveAll()
        // CR 700.3a: a pile may hold no cards
        bob.answers(Answer.Objects(emptyList()))
        alice.answers(Answer.Option("second"))
        resolveAll()
        expect {
            alice.hand.size shouldBe 4
            alice.graveyard.isEmpty()
        }
    }

    // ---- Counter or look

    // CR 118.12a: the spell's controller may pay {3}
    @Test
    fun willCountersUnlessThreeIsPaid() {
        for (pays in listOf(true, false)) scenario(players = 3) {
            alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
            alice.hand(scorch)
            carol.battlefield("Island", "Island", "Island")
            carol.hand(will)
            alice.casts(scorch, target = "bob")
            passPriority()
            passPriority()
            carol.casts(will, modes = listOf(0), target = scorch)
            resolveAll()
            assertEquals(alice.id, decision<Decision.May>().player)
            playOut(may = pays)
            expect {
                bob.life shouldBe (if (pays) 19 else 20)
                alice.graveyard has scorch
            }
        }
    }

    // CR 401.4: one of the four to hand, the rest under the untouched fifth card
    @Test
    fun willLooksAtFour() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(will)
        alice.library(bear, ogre, "Forest", "Swamp", "Plains")
        alice.casts(will, modes = listOf(1))
        resolveAll()
        assertEquals(4, decision<Decision.ChooseObjects>().options.size)
        alice.chooses(ogre)
        playOut()
        expect {
            alice.hand.names shouldBe listOf(ogre)
            alice.library.names.first() shouldBe "Plains"
            alice.library.names.toSet() shouldBe setOf("Plains", bear, "Forest", "Swamp")
        }
    }

    // ---- Tokens

    // CR 707.2, 707.9b, 205.1a: a 4/4 black Zombie and no Human or Cleric, with the card's enters ability; hasty, it attacks at once, and the haste
    // ends with the turn (CR 514.2)
    @Test
    fun boonRaisesAHastyZombie() = scenario(players = 3) {
        alice.battlefield(boon)
        alice.graveyard(healer, trinket)
        alice.library("Forest")
        bob.library("Forest")
        advanceTo(TurnStep.BeginningOfCombat)
        resolveAll()
        playOut(healer)
        val raised = CardRef(tokens(healer).single(), "token")
        expect {
            alice.exile has healer
            alice.life shouldBe 23
            raised.power shouldBe 4
            raised.toughness shouldBe 4
            raised.colors shouldBe listOf(Color.Black)
            raised.types shouldBe listOf(CardType.Creature)
            raised.subtypes shouldBe listOf(Subtype("Zombie"))
            raised hasKeyword Keyword.Haste.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(healer, defender = "carol")
        advanceTo(TurnStep.PostcombatMain)
        expect { carol.life shouldBe 16 }
        advanceTo(TurnStep.Upkeep, turn = state.turn.number + 1)
        expect {
            raised lacksKeyword Keyword.Haste.kind
            raised.power shouldBe 4
        }
    }

    // CR 118.12, 603.5: declined, or no creature card to exile: no token
    @Test
    fun boonDoesNothingWithoutACreatureCard() {
        scenario {
            alice.battlefield(boon)
            alice.graveyard(bear)
            advanceTo(TurnStep.BeginningOfCombat)
            playOut(bear, may = false)
            expect {
                alice.graveyard has bear
                alice.battlefield.names shouldBe listOf(boon)
            }
        }
        scenario {
            alice.battlefield(boon)
            alice.graveyard(trinket)
            bob.graveyard(bear)
            advanceTo(TurnStep.BeginningOfCombat)
            playOut(bear)
            expect {
                bob.graveyard has bear
                alice.battlefield.names shouldBe listOf(boon)
            }
        }
    }

    // CR 121.2: two cards drawn one at a time, two Insects; an opponent's draw makes none
    @Test
    fun swarmMakesAnInsectForEachCardDrawn() = scenario {
        alice.battlefield(swarm, "Island", "Island", "Island", "Mountain", "Mountain")
        alice.hand(insight)
        alice.library("Forest", "Swamp", bear, "Plains")
        alice.casts(insight, paying = listOf("Island"))
        resolveAll()
        assertEquals(2, tokens("Insect Token").size)
        alice.activates(swarm)
        resolveAll()
        alice.chooses(bear)
        resolveAll()
        assertEquals(3, tokens("Insect Token").size)
        val insect = CardRef(tokens("Insect Token").first(), "insect")
        expect {
            insect.colors.toSet() shouldBe setOf(Color.Blue, Color.Red)
            insect hasKeyword Keyword.Flying.kind
            insect hasKeyword Keyword.Haste.kind
            alice.graveyard has bear
        }
    }

    // ---- Damage and destroy

    // CR 700.2a: each mode targets its own kind of permanent
    @Test
    fun scourBurnsACreatureOrDestroysAnArtifact() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(scour, scour)
        bob.battlefield(ogre, trinket)
        alice.casts(scour, modes = listOf(0), target = ogre)
        resolveAll()
        expect {
            bob.graveyard has ogre
            bob.battlefield has trinket
        }
        alice.casts(scour, modes = listOf(1), target = trinket)
        resolveAll()
        expect { bob.battlefield.isEmpty() }
    }

    // CR 120.3c, 608.2c: Chandra still is on the battlefield as the spell resolves, so the discard is offered; accepted or not
    @Test
    fun firebrandFallTradesACardWhenItHitsChandra() {
        for (discards in listOf(true, false)) scenario {
            alice.battlefield("Mountain")
            alice.hand(firebrandFall, bear)
            alice.library("Forest")
            bob.battlefield(chandra, counters = loyal(3))
            alice.casts(firebrandFall, target = chandra)
            resolveAll()
            playOut(bear, may = discards)
            expect {
                bob.graveyard has chandra
                alice.hand.names shouldBe listOf(if (discards) "Forest" else bear)
            }
        }
    }

    // CR 115.1: red creatures and planeswalkers only; a red creature brings no discard
    @Test
    fun firebrandFallTargetsRedOnly() = scenario {
        alice.battlefield("Mountain")
        alice.hand(firebrandFall, bear)
        alice.library("Forest")
        bob.battlefield(ogre, giant)
        bob.battlefield(chandra, counters = loyal(3))
        bob.battlefield(nissa, counters = loyal(3))
        alice.casts(firebrandFall)
        assertEquals(setOf(target(ogre), target(chandra)), targetOptions())
        targets(ogre)
        playOut(may = true)
        expect {
            bob.graveyard has ogre
            alice.hand.names shouldBe listOf(bear)
        }
    }

    // CR 120.3e: every other creature, its controller's too, and no planeswalker
    @Test
    fun gorgerBurnsEveryOtherCreature() = scenario(players = 3) {
        alice.battlefield(bear, *Array(7) { "Mountain" })
        alice.hand(gorger)
        bob.battlefield(ogre)
        bob.battlefield(nissa, counters = loyal(3))
        carol.battlefield(giant, shambler)
        alice.casts(gorger)
        resolveAll()
        expect {
            alice.graveyard has bear
            bob.graveyard has ogre
            carol.graveyard has shambler
            carol.battlefield has giant
            alice.battlefield has gorger
            nissa.loyalty shouldBe 3
            bob.life shouldBe 20
        }
    }

    // CR 115.1c: any opponent or any planeswalker, Alice's own included, but neither Alice nor a creature; CR 120.3c
    @Test
    fun devoteeHitsAnOpponentOrAPlaneswalker() = scenario(players = 3) {
        alice.battlefield(devotee, *Array(5) { "Mountain" })
        alice.battlefield(chandra, counters = loyal(3))
        carol.battlefield(nissa, counters = loyal(3))
        carol.battlefield(bear)
        alice.activates(devotee)
        assertEquals(setOf(target("bob"), target("carol"), target(chandra), target(nissa)), targetOptions())
        playOut(nissa)
        expect {
            nissa.loyalty shouldBe 1
            carol.life shouldBe 20
        }
    }

    // CR 115.1, 205.3i: a Forest of any player, a green enchantment or a green planeswalker; not a green creature or a blue enchantment
    @Test
    fun worldwakerFallTargetsAndDrawsForNissa() = scenario(players = 3) {
        alice.battlefield("Swamp", "Forest", "Swamp")
        alice.hand(worldwakerFall)
        alice.library("Plains")
        bob.battlefield(bear, charm, rune, "Island")
        carol.battlefield(nissa, counters = loyal(3))
        carol.battlefield(garruk, counters = loyal(3))
        carol.battlefield(chandra, counters = loyal(3))
        alice.casts(worldwakerFall)
        assertEquals(setOf(target("Forest"), target(charm), target(nissa), target(garruk)), targetOptions())
        playOut(nissa)
        expect {
            carol.graveyard has nissa
            alice.hand.names shouldBe listOf("Plains")
        }
    }

    // CR 608.2c: another green planeswalker is destroyed without a card
    @Test
    fun worldwakerFallDrawsNothingForGarruk() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(worldwakerFall)
        alice.library("Plains")
        bob.battlefield(garruk, counters = loyal(3))
        alice.casts(worldwakerFall, target = garruk)
        resolveAll()
        expect {
            bob.graveyard has garruk
            alice.hand.isEmpty()
        }
    }

    // CR 603.3d, 118.12: the target is chosen first, the sacrifice as it resolves, before the Bolas spell does; declined, nothing is destroyed
    @Test
    fun gnatTradesItselfAsBolasIsCast() {
        for (sacrifices in listOf(true, false)) scenario {
            alice.battlefield(gnat, "Swamp", "Swamp", "Swamp")
            alice.hand(bolas)
            bob.battlefield(giant)
            alice.casts(bolas)
            targets(giant)
            allPass()
            may(sacrifices)
            expect {
                (if (sacrifices) alice.graveyard else alice.battlefield) has gnat
                (if (sacrifices) bob.graveyard else bob.battlefield) has giant
                stack has bolas
            }
            resolveAll()
            expect { alice.battlefield has bolas }
        }
    }

    // CR 603.2: neither another planeswalker spell nor an opponent's Bolas; CR 118.12: a Gnat gone in response can't be sacrificed
    @Test
    fun gnatOnlyAnswersYourBolas() {
        scenario {
            alice.battlefield(gnat, "Mountain", "Mountain", "Mountain")
            alice.hand(chandra)
            bob.battlefield(giant)
            alice.casts(chandra)
            assertEquals(1, state.stack.size)
        }
        scenario {
            alice.battlefield(gnat, "Swamp", "Swamp", "Swamp")
            alice.hand(bolas)
            bob.battlefield(giant, "Mountain")
            bob.hand(scorch)
            alice.casts(bolas)
            targets(giant)
            passPriority()
            bob.casts(scorch, target = gnat)
            playOut()
            expect {
                alice.graveyard has gnat
                bob.battlefield has giant
                alice.battlefield has bolas
            }
        }
    }

    // ---- The Stinger

    // CR 603.10a, 704.5f: Bob's creature dies of the counter and still had it; two countered creatures of different players dying at once draw two,
    // one without a counter none
    @Test
    fun stingerDrawsForEachCounteredCreature() = scenario(players = 3) {
        alice.battlefield(stinger, "Swamp", "Swamp", *Array(8) { "Mountain" })
        alice.hand(gorger)
        alice.library("Forest", "Plains", "Island", "Swamp")
        bob.battlefield(healer, bear)
        bob.battlefield(ogre, counters = listOf(m1m1 to 1))
        carol.battlefield(giant, counters = listOf(m1m1 to 2))
        alice.activates(stinger)
        assertEquals(setOf(target(healer), target(bear), target(ogre), target(giant)), targetOptions())
        playOut(healer)
        expect {
            bob.graveyard has healer
            alice.hand.names shouldBe listOf(gorger, "Forest")
        }
        alice.casts(gorger)
        playOut()
        expect {
            bob.battlefield.isEmpty()
            carol.battlefield.isEmpty()
            alice.hand.names.toSet() shouldBe setOf("Forest", "Plains", "Island")
        }
    }

    // CR 603.10a (it sees its own death with a counter on it), 603.7c, 400.3 (to its owner's hand, its controller draws)
    @Test
    fun stingerSeesItsOwnDeathAndReturns() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(verdict)
        alice.library("Forest", "Plains")
        carol.battlefield(stinger, counters = listOf(m1m1 to 1))
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(stinger), duration = Duration.Indefinitely)
        alice.casts(verdict, target = stinger)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf("Forest")
            carol.graveyard has stinger
        }
        advanceTo(TurnStep.End)
        playOut()
        expect {
            carol.hand has stinger
            carol.graveyard.isEmpty()
        }
    }

    // ---- Draw

    // CR 118.12a: a land tapped for the spell may be the one returned, and nothing is discarded; or a card is discarded, one just drawn included
    @Test
    fun lessonReturnsALandOrDiscards() {
        scenario {
            alice.battlefield("Island", "Island", "Island", bear)
            alice.hand(lesson)
            alice.library("Forest", "Swamp", "Plains")
            alice.casts(lesson)
            resolveAll()
            assertEquals(2, alice.hand.size)
            playOut("Island")
            expect {
                alice.hand.names.toSet() shouldBe setOf("Forest", "Swamp", "Island")
                alice.graveyard.names shouldBe listOf(lesson)
                alice.battlefield.size shouldBe 3
            }
        }
        scenario {
            alice.battlefield("Island", "Island", "Island", bear)
            alice.hand(lesson)
            alice.library("Forest", "Swamp", "Plains")
            alice.casts(lesson)
            resolveAll()
            playOut("Swamp", may = false)
            expect {
                alice.hand.names shouldBe listOf("Forest")
                alice.graveyard.names.toSet() shouldBe setOf(lesson, "Swamp")
                alice.battlefield.size shouldBe 4
            }
        }
    }
}
