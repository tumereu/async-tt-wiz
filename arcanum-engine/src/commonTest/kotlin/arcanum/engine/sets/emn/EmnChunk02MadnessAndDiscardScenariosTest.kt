package arcanum.engine.sets.emn

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb.bat
import arcanum.engine.sets.blb.Blb.bear
import arcanum.engine.sets.blb.Blb.giant
import arcanum.engine.sets.blb.Blb.ogre
import arcanum.engine.sets.blb.Blb.otter
import arcanum.engine.sets.blb.Blb.rabbit
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * EMN chunk 02 in play: cards an opponent's spell makes a player discard put on top of the library instead (Nephalia Academy), beside madness and
 * the other replacements of where a discarded card goes (CR 616.1, 616.1f); a madness creature that transforms and makes an opponent sacrifice
 * three creatures (Voldaren Pariah); and two players' creatures kept tapped through their own controller's next untap step (Chilling Grasp). The
 * invented names carry the oracle text of the real cards.
 */
class EmnChunk02MadnessAndDiscardScenariosTest {
    private val college = Cards.invent("Drownyard College", null, "Land", """
        If a spell or ability an opponent controls causes you to discard a card, you may reveal that card and put it on top of your library instead of putting it anywhere else.
        {T}: Add {C}.
    """)
    private val salute = Cards.invent("Distiller's Salute", "{4}{R}", "Sorcery", """
        Distiller's Salute deals 4 damage to target creature.
        Madness {1}{R} (If you discard this card, discard it into exile. When you do, cast it for its madness cost or put it into your graveyard.)
    """)
    private val grip = Cards.invent("Frigid Grip", "{2}{U}", "Instant", """
        Tap up to two target creatures. Those creatures don't untap during their controller's next untap step.
        Madness {3}{U} (If you discard this card, discard it into exile. When you do, cast it for its madness cost or put it into your graveyard.)
    """)
    private val outcast = Cards.inventFaces("Transform",
        face("Outcast of House Varro", "{3}{B}{B}", "Creature — Vampire Horror", """
            Flying
            Sacrifice three other creatures: Transform this creature.
            Madness {B}{B}{B} (If you discard this card, discard it into exile. When you do, cast it for its madness cost or put it into your graveyard.)
        """.trimIndent(), "3/3", null, null),
        face("Unmaker of Lineages", null, "Creature — Eldrazi Vampire", """
            Flying
            When this creature transforms into Unmaker of Lineages, target opponent sacrifices three creatures of their choice.
        """.trimIndent(), "6/5", null, null),
    )

    private val unspool = Cards.invent("Thoughts Unspooled", "{2}{B}", "Sorcery", "Target player discards two cards.")
    private val tithe = Cards.invent("Grasping Tithe", "{1}{B}", "Sorcery", "Each player loses 2 life unless they discard a card.")
    private val veil = Cards.invent("Veil of Nothing", "{1}{W}", "Enchantment", "If a card or token would be put into a graveyard from anywhere, exile it instead.")
    private val mourner = Cards.invent("Gloating Mourner", "{2}{B}", "Creature — Specter", "Whenever an opponent discards a card, that player loses 2 life.", "1/3")
    private val apprentice = Cards.invent("Reckless Apprentice", "{1}{R}", "Creature — Human", "Discard a card: This creature gets +1/+1 until end of turn.", "1/1")
    private val letter = Cards.invent("Keepsake Letter", "{1}{W}", "Creature — Human", "When you discard this card, you gain 3 life.", "1/1")
    private val colossus = Cards.invent("Wildgrowth Colossus", "{2}{G}{G}", "Creature — Beast",
        "If a spell or ability an opponent controls causes you to discard this card, put it onto the battlefield instead of putting it into your graveyard.", "4/4")

    /** Alice's spell makes Bob discard: the game is at his first question. */
    private fun Scenario.aliceUnspoolsBob() {
        alice.hand(unspool)
        alice.castsWithoutCosts(unspool, target = "bob")
        resolve()
    }

    /** Applies the replacement of [name], among several that could apply (CR 616.1). */
    private fun Scenario.appliesFirst(name: String) {
        val open = decision<Decision.ChooseReplacement>()
        answer(Answer.Replacement(open.options.first { it.source == card(name) }.index))
    }

    // ---- "Put it on top of your library instead of putting it anywhere else" (Nephalia Academy)

    // CR 614.1a, 401.4, 701.20a, 701.9c: each card is asked about by name; revealed to all, they go on top in their owner's order, still discarded
    @Test
    fun cardsAnOpponentMakesYouDiscardGoOnTop() = scenario(players = 3) {
        alice.battlefield(mourner)
        bob.battlefield(college)
        bob.hand(bear, ogre)
        bob.library(giant)
        aliceUnspoolsBob()
        val asked = List(2) {
            val question = decision<Decision.May>()
            assertEquals(bob.id, question.player)
            may(true)
            question.text
        }
        assertTrue(listOf(bear, ogre).all { name -> asked.count { "Apply to $name:" in it } == 1 }, "Each card is named: $asked")
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        bob.chooses(ogre, bear)
        expect {
            bob.library.names.take(3) shouldBe listOf(ogre, bear, giant)
            bob.graveyard.isEmpty()
        }
        val revealed = applied.mapNotNull { (it as? Change.Happened)?.event as? GameEvent.Revealed }.single()
        assertEquals(bob.id, revealed.player)
        assertEquals(setOf<String?>(bear, ogre), revealed.ids.map { nameOf(state.objOrThrow(it)) }.toSet())
        playOut()
        expect { bob.life shouldBe 16 }
    }

    // CR 614.1a: "you may": each card on its own; one declined goes to the graveyard
    @Test
    fun eachCardIsAChoiceOfItsOwn() = scenario(players = 3) {
        bob.battlefield(college)
        bob.hand(bear, ogre)
        bob.library(giant)
        aliceUnspoolsBob()
        repeat(2) { may(bear in decision<Decision.May>().text) }
        expect {
            bob.library.names.take(2) shouldBe listOf(bear, giant)
            bob.graveyard.names shouldBe listOf(ogre)
        }
    }

    // CR 118.12a and the official ruling (Eldritch Moon release notes, 2016-07-08): a discard chosen for an opponent's spell is one it causes; other
    // players' cards go where they always do
    @Test
    fun aDiscardYouChooseForAnOpponentsSpellCounts() = scenario(players = 3) {
        alice.hand(tithe)
        bob.battlefield(college)
        bob.hand(bear)
        bob.library(giant)
        carol.hand(ogre)
        alice.castsWithoutCosts(tithe)
        resolve()
        playOut(bear, ogre)
        expect {
            bob.library.names.take(2) shouldBe listOf(bear, giant)
            carol.graveyard has ogre
            listOf(alice.life, bob.life, carol.life) shouldBe listOf(18, 20, 20)
        }
    }

    // CR 701.9a: a cost you pay isn't a spell or ability an opponent controls
    @Test
    fun yourOwnCostDoesNotAsk() = scenario(players = 3) {
        alice.battlefield(college, apprentice)
        alice.hand(bear)
        alice.library(giant)
        alice.activates(apprentice, choosing = listOf(bear))
        playOut()
        expect {
            alice.graveyard has bear
            alice.library.names.first() shouldBe giant
        }
    }

    // CR 614.5, 616.1f: once a card is on its way to the top a second College has nothing to change, so it isn't asked about
    @Test
    fun aSecondCollegeDoesNotAskAgain() = scenario(players = 3) {
        bob.battlefield(college, college)
        bob.hand(bear)
        bob.library(giant)
        aliceUnspoolsBob()
        may(true)
        expect { bob.library.names.take(2) shouldBe listOf(bear, giant) }
        assertEquals(null, pending)
    }

    // CR 113.6k, 701.9c: revealed, the discarded card keeps its characteristics: its own "when you discard this card" triggers from the library
    @Test
    fun aDiscardedCardsOwnTriggerStillTriggers() = scenario(players = 3) {
        bob.battlefield(college)
        bob.hand(letter)
        bob.library(giant)
        aliceUnspoolsBob()
        may(true)
        expect { bob.library.names.first() shouldBe letter }
        playOut()
        expect { bob.life shouldBe 23 }
    }

    // ---- Madness and other places a discarded card may go (CR 616.1, 616.1f, 702.35a)

    // CR 616.1 and the official ruling: the player chooses between exile and the top of the library; on top it can't be cast for its madness cost
    @Test
    fun aMadnessCardPutOnTopIsNotCast() = scenario(players = 3) {
        bob.battlefield(college, "Mountain", "Mountain")
        bob.hand(salute)
        bob.library(giant)
        aliceUnspoolsBob()
        appliesFirst(college)
        may(true)
        expect {
            bob.library.names.first() shouldBe salute
            bob.exile.isEmpty()
            stack.isEmpty()
        }
        assertEquals(null, pending)
    }

    // CR 616.1f, 603.11: "instead of putting it anywhere else" applies after madness too; the card wasn't exiled, so nothing triggers
    @Test
    fun madnessFirstAndThenTheCollege() = scenario(players = 3) {
        bob.battlefield(college, "Mountain", "Mountain")
        bob.hand(salute)
        bob.library(giant)
        aliceUnspoolsBob()
        appliesFirst(salute)
        may(true)
        expect {
            bob.library.names.first() shouldBe salute
            bob.exile.isEmpty()
            stack.isEmpty()
        }
    }

    // CR 702.35a: the College declined, madness exiles the card and it is cast for its madness cost
    @Test
    fun madnessWhenTheCollegeIsDeclined() = scenario(players = 3) {
        alice.battlefield(ogre)
        bob.battlefield(college, "Mountain", "Mountain")
        bob.hand(salute)
        bob.library(giant)
        aliceUnspoolsBob()
        appliesFirst(salute)
        may(false)
        expect {
            bob.exile has salute
            stack.names shouldBe listOf("ability of $salute")
        }
        playOut(ogre)
        expect {
            alice.graveyard has ogre
            bob.graveyard has salute
        }
    }

    // CR 616.1f, 702.35a: exiled by the Veil it isn't put into the graveyard any more, so madness no longer applies and it isn't "exiled this way"
    @Test
    fun anotherExileFirstLeavesMadnessNothing() = scenario(players = 3) {
        alice.battlefield(veil)
        bob.battlefield("Mountain", "Mountain")
        bob.hand(salute)
        aliceUnspoolsBob()
        appliesFirst(veil)
        expect {
            bob.exile has salute
            stack.isEmpty()
        }
        assertEquals(null, pending)
    }

    // CR 616.1, 702.35a: applied first, madness works beside an effect that exiles what would go to a graveyard
    @Test
    fun madnessFirstBesideAnotherExile() = scenario(players = 3) {
        alice.battlefield(veil)
        bob.battlefield("Mountain", "Mountain")
        bob.hand(salute)
        aliceUnspoolsBob()
        appliesFirst(salute)
        expect {
            bob.exile has salute
            stack.names shouldBe listOf("ability of $salute")
        }
    }

    // CR 616.1f: "instead of putting it into your graveyard" no longer applies to a card the Veil already exiles
    @Test
    fun anExiledColossusStaysExiled() = scenario(players = 3) {
        alice.battlefield(veil)
        bob.hand(colossus)
        aliceUnspoolsBob()
        appliesFirst(veil)
        expect {
            bob.exile has colossus
            bob.battlefield lacks colossus
        }
    }

    // CR 616.1f: applied first, it puts the card onto the battlefield, and the Veil has nothing to replace
    @Test
    fun theColossusFirstEntersTheBattlefield() = scenario(players = 3) {
        alice.battlefield(veil)
        bob.hand(colossus)
        aliceUnspoolsBob()
        appliesFirst(colossus)
        expect {
            bob.battlefield has colossus
            bob.exile lacks colossus
        }
    }

    // ---- The rest of the chunk

    // CR 702.35a, 701.27a, 701.21a: discarded, cast for its madness cost with its front face up, transformed; the targeted opponent chooses the three
    @Test
    fun theOutcastCastForMadnessUnmakesATargetedOpponentsCreatures() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", apprentice, bear, otter)
        alice.hand(outcast)
        bob.battlefield(rabbit, bat, ogre, giant)
        carol.battlefield(bear, ogre)
        alice.activates(apprentice, choosing = listOf(outcast))
        playOut()
        expect {
            alice.battlefield has outcast
            outcast.power shouldBe 3
        }
        alice.activates(outcast, choosing = listOf(apprentice, bear, otter))
        playOut("bob")
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        bob.chooses(rabbit, bat, ogre)
        expect {
            outcast.power shouldBe 6
            bob.battlefield.names shouldBe listOf(giant)
            carol.battlefield.size shouldBe 2
            alice.battlefield lacks apprentice
        }
    }

    // CR 609.3, 701.21a: a player with fewer than three sacrifices them all
    @Test
    fun withFewerThanThreeTheySacrificeThemAll() = scenario(players = 3) {
        alice.battlefield(outcast, apprentice, bear, otter)
        bob.battlefield(giant)
        carol.battlefield(rabbit, bat)
        alice.activates(outcast, choosing = listOf(apprentice, bear, otter))
        playOut("carol")
        expect {
            carol.battlefield.isEmpty()
            bob.battlefield has giant
        }
    }

    // CR 502.3, 611.2: "their controller's next untap step" is each creature's own controller's, not the first of the two to come
    @Test
    fun eachCreatureStaysTappedThroughItsOwnControllersUntapStep() = scenario(players = 3) {
        alice.hand(grip)
        bob.battlefield(ogre)
        carol.battlefield(giant)
        listOf(alice, bob, carol).forEach { it.library("Mountain", "Mountain", "Mountain") }
        alice.castsWithoutCosts(grip, targets = listOf(ogre, giant))
        resolve()
        expect { listOf(ogre.tapped, giant.tapped) shouldBe listOf(true, true) }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { ogre.tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { giant.tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 5)
        expect { listOf(ogre.tapped, giant.tapped) shouldBe listOf(false, true) }
        advanceTo(TurnStep.Upkeep, turn = 6)
        expect { giant.tapped shouldBe false }
    }
}
