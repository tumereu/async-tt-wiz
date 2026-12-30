package arcanum.engine.sets.reaudit6

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.action.Knowledge
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.mutate.Mutate
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.option
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, batch 42 (push 2026-12-22): cards with a land face played or cast by a resolving effect (CR 305, 701.18b,
 * 712.9, 716.3), new targets for every target a spell has (CR 115.7, 707.10c), and spells whose controller isn't the player who cast them as a
 * player leaves (CR 800.4), played; each scenario fails before its fix unless its comment says otherwise. The cards are invented, with real
 * cards' wordings.
 */
class Reaudit6CrFixes42ScenariosTest {
    private val bear = Cards.invent("Thornback Bear C42", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Gravelhide Ogre C42", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val wolf = Cards.invent("Ashen Wolf C42", "{1}{G}", "Creature — Wolf", "", "2/1")
    private val stag = Cards.invent("Briar Stag C42", "{2}{G}", "Creature — Elk", "", "3/2")

    private fun Scenario.onBattlefield(name: String) = state.objOrThrow(card(name, zone = Zone.Battlefield))
    private fun Scenario.landsPlayed() = state.turn.landsPlayed[alice.id] ?: 0

    /** Resolves the Stack, saying yes to each "you may", each target asked for being the next of [picks]; returns the target questions asked.
     * Stops at a question it can't answer. */
    private fun Scenario.retarget(vararg picks: String): List<Decision.Targets> {
        val queue = ArrayDeque(picks.toList())
        val asked = mutableListOf<Decision.Targets>()
        while (true) {
            val d = pending
            if (d is Decision.Targets) {
                asked += d
                if (queue.isEmpty()) return asked
                answer(Answer.Targets(List(maxOf(1, d.min)) { target(queue.removeFirst()) }))
            } else if (d is Decision.May) {
                answer(Answer.YesNo(true))
            } else if (d == null) {
                if (state.stack.isEmpty()) return asked
                allPass()
            } else {
                playOut()
                if (pending == d) return asked
            }
        }
    }

    // ---- 1. A card with a land face, played or cast by a resolving effect (CR 305.1, 701.18b, 712.9, 716.3)

    private val capital = Cards.inventFaces("Adventure",
        face("Harbor Capital C42", null, "Land — Town", "This land enters tapped.\n{T}: Add {U}.", null, null, null),
        face("Harbor Overture C42", "{4}{U}{U}", "Sorcery — Adventure", "You gain 4 life.", null, null, null))
    private val quarter = Cards.inventFaces("Adventure",
        face("Forge Quarter C42", null, "Land — Town", "{T}: Add {R}.", null, null, null),
        face("Break the Siege C42", "{2}{R}", "Instant — Adventure", "Destroy target artifact.", null, null, null))
    private val ruins = Cards.inventFaces("ModalDoubleFaced",
        face("Skybound Summons C42", "{3}{W}", "Sorcery", "You gain 4 life.", null, null, null),
        face("Skybound Ruin C42", null, "Land", "This land enters tapped.\n{T}: Add {W}.", null, null, null))
    private val ways = Cards.inventFaces("ModalDoubleFaced",
        face("Dawnward Way C42", null, "Land", "{T}: Add {W}.", null, null, null),
        face("Duskward Way C42", null, "Land", "{T}: Add {B}.", null, null, null))
    private val rush = Cards.inventFaces("ModalDoubleFaced",
        face("Cinder Rush C42", "{1}{R}", "Instant", "Cinder Rush C42 deals 3 damage to target creature.", null, null, null),
        face("Cinder Hollow C42", null, "Land", "{T}: Add {R}.", null, null, null))
    private val audition = Cards.invent("Tidal Audition C42", "{2}{U}", "Sorcery",
        "Look at the top five cards of your library. You may cast an instant or sorcery spell from among them without paying its mana cost. Put the rest on the bottom of your library in a random order.")
    private val marid = Cards.invent("Bottled Marid C42", "{3}{U}{U}", "Creature — Djinn", """
        Flying
        {2}{U}{U}: Reveal the top card of your library. You may play that card without paying its mana cost. If you don't, exile it.
    """, "4/4")
    private val usurper = Cards.invent("Grinning Usurper C42", "{1}{B}{B}", "Creature — Phyrexian", """
        {4}{B}{B}{B}, Discard X cards: Exile the top X cards of target opponent's library. You may play lands and cast spells from among cards exiled this way without paying their mana costs.
    """, "3/3")
    private val span = Cards.invent("Overgrown Span C42", null, "Land", """
        Hideaway 4 (When this land enters, look at the top four cards of your library, exile one face down, then put the rest on the bottom in a random order.)
        This land enters tapped.
        {T}: Add {G}.
        {G}, {T}: You may play the exiled card without paying its mana cost if creatures you control have total power 10 or greater.
    """)
    private val titan = Cards.invent("Towering Elder C42", "{8}{G}{G}", "Creature — Elemental", "", "10/10")
    private val shatter = Cards.invent("Splintering Blow C42", "{1}{R}", "Instant", "Destroy target artifact.")

    // CR 716.3a, 601.3e: an instant or sorcery spell from among them may be the Adventure of a card that is normally a land
    @Test
    fun aLandsAdventureIsCastByAResolvingEffect() = scenario {
        alice.hand(audition)
        alice.library(capital, "Island", "Island", "Island", "Island", "Forest")
        alice.castsWithoutCosts(audition)
        playOut(capital)
        expect {
            alice.life shouldBe 24
            alice.exile has capital
        }
        assertEquals(0, landsPlayed())
    }

    // CR 716.3, 305.1: told to play it, the player chooses the land or the Adventure
    @Test
    fun aLandWithAnAdventureMayBePlayedAsTheLand() = scenario {
        alice.battlefield(marid)
        alice.library(capital, "Forest")
        alice.activatesWithoutCosts(marid)
        playOut()
        assertEquals(listOf("Harbor Capital C42", "Harbor Overture C42"), decision<Decision.ChooseOption>().options)
        option("Harbor Capital C42")
        playOut()
        expect {
            alice.battlefield has capital
            capital.tapped shouldBe true
            alice.life shouldBe 20
        }
        assertEquals(1, landsPlayed())
    }

    // CR 716.3, 716.3a
    @Test
    fun aLandWithAnAdventureMayBePlayedAsTheAdventure() = scenario {
        alice.battlefield(marid)
        alice.library(capital, "Forest")
        alice.activatesWithoutCosts(marid)
        playOut()
        option("Harbor Overture C42")
        playOut()
        expect {
            alice.exile has capital
            alice.life shouldBe 24
        }
        assertEquals(0, landsPlayed())
    }

    // CR 305.2b, 608.2d: with no land play left only the Adventure can be played, so nothing is asked
    @Test
    fun withNoLandPlayLeftOnlyTheAdventureCanBePlayed() = scenario {
        alice.battlefield(marid)
        alice.hand("Island")
        alice.library(capital, "Forest")
        alice.plays("Island")
        alice.activatesWithoutCosts(marid)
        playOut()
        expect {
            alice.exile has capital
            alice.life shouldBe 24
        }
        assertEquals(1, landsPlayed())
    }

    // CR 601.2c, 608.2d: the Adventure has no legal target, so only the land can be played (it was before too)
    @Test
    fun anAdventureWithoutATargetLeavesOnlyTheLand() = scenario {
        alice.battlefield(marid)
        alice.library(quarter, "Forest")
        alice.activatesWithoutCosts(marid)
        playOut()
        expect { alice.battlefield has quarter }
        assertEquals(1, landsPlayed())
    }

    /** Alice's Span has hidden [name] (hideaway 4); it is her next turn, and she controls a creature with power 10 and a Forest. */
    private fun Scenario.hides(name: String) {
        alice.battlefield(titan, "Forest")
        alice.hand(span)
        alice.library(name, "Island", "Island", "Island", "Island", "Island", "Island")
        bob.library("Swamp", "Swamp", "Swamp")
        alice.plays(span)
        playOut(name)
        assertTrue(state.objOrThrow(card(name)).faceDown, "$name is hidden")
        advanceTo(TurnStep.PrecombatMain, turn = 3)
    }

    private fun Scenario.playsHidden() {
        alice.activates(span, ability = 1, paying = listOf("Forest"))
        playOut()
    }

    /** Whether every player has been shown [id]. */
    private fun Scenario.shownToAll(id: ObjectId) = applied.any { it is Change.Shown && it.to == null && id in it.ids }

    // cr-22/7: CR 701.18b, 406.3a: the card exiled face down is a land as it's turned face up to be played, and counts as the turn's land
    @Test
    fun aHiddenLandIsPlayed() = scenario {
        hides("Plains")
        playsHidden()
        expect {
            alice.battlefield has "Plains"
            "Plains".types shouldBe listOf(CardType.Land)
        }
        assertEquals(1, landsPlayed())
        assertTrue(!onBattlefield("Plains").faceDown)
    }

    // CR 305.2b, 400.2: with no land play left it isn't played, and the other players don't get to see it (they were shown it before)
    @Test
    fun aHiddenLandThatCantBePlayedStaysHidden() = scenario {
        hides("Plains")
        alice.plays("Island")
        playsHidden()
        expect { alice.exile has "Plains" }
        val plains = card("Plains")
        assertTrue(state.objOrThrow(plains).faceDown)
        assertTrue(!shownToAll(plains) && plains !in Knowledge.visible(state, view(), bob.id), "Bob doesn't see the hidden card")
        assertTrue(plains in Knowledge.visible(state, view(), alice.id), "Alice does (CR 702.75a)")
    }

    // cr-22/7: CR 712.9, 701.18b: a hidden sorcery // land may be played with its land face up, which enters with that face's abilities
    @Test
    fun aHiddenModalCardIsPlayedAsItsLand() = scenario {
        hides(ruins)
        playsHidden()
        assertEquals(listOf("Skybound Summons C42", "Skybound Ruin C42"), decision<Decision.ChooseOption>().options)
        option("Skybound Ruin C42")
        playOut()
        expect {
            alice.life shouldBe 20
            ruins.types shouldBe listOf(CardType.Land)
            ruins.tapped shouldBe true
        }
        assertEquals(1, onBattlefield(ruins).face)
        assertEquals(1, landsPlayed())
    }

    // CR 701.18b, 712.8c: or cast as its sorcery
    @Test
    fun aHiddenModalCardIsCastAsItsSorcery() = scenario {
        hides(ruins)
        playsHidden()
        option("Skybound Summons C42")
        playOut()
        expect {
            alice.life shouldBe 24
            alice.graveyard has ruins
        }
        assertEquals(0, landsPlayed())
    }

    // CR 305.3: on another player's turn no land is played, so only the sorcery is offered (it was before too)
    @Test
    fun onAnotherPlayersTurnOnlyTheSpellFaceIsOffered() = scenario {
        hides(ruins)
        advanceTo(TurnStep.Upkeep, turn = 4)
        while (state.priority.holder != alice.id) passPriority()
        playsHidden()
        expect {
            alice.life shouldBe 24
            alice.graveyard has ruins
        }
    }

    // cr-30/8: CR 712.9: with a land on each face, the player chooses which one it's played with
    @Test
    fun aCardWithTwoLandFacesAsksWhichIsPlayed() = scenario {
        alice.battlefield(marid)
        alice.library(ways, "Forest")
        alice.activatesWithoutCosts(marid)
        playOut()
        option("Duskward Way C42")
        playOut()
        expect { alice.battlefield has ways }
        assertEquals(1, onBattlefield(ways).face)
        assertEquals(1, landsPlayed())
    }

    // cr-30/8: CR 305.1, 712.9, 305.2b: an instant // land exiled from another player's library is played as the land; the other land isn't
    @Test
    fun theLandFaceAmongExiledCardsIsPlayed() = scenario(players = 3) {
        alice.battlefield(usurper)
        carol.library(rush, "Swamp", "Island")
        alice.activatesWithoutCosts(usurper, target = "carol", x = 2)
        playOut(rush, "Swamp")
        option("Cinder Hollow C42")
        playOut()
        expect {
            rush.controller shouldBe alice.id
            alice.battlefield has rush
            carol.exile has "Swamp"
        }
        assertEquals(1, onBattlefield(rush).face)
        assertEquals(1, landsPlayed())
    }

    private val glade = Cards.invent("Misted Glade C42", null, "Land", "This land enters tapped.\n{T}: Add {G}.")
    private val raid = Cards.invent("Glimmer Raid C42", "{U}", "Sorcery",
        "Exile the top two cards of target opponent's library face down. You may look at and play those cards for as long as they remain exiled.")

    // CR 406.3a, 614.12: a land exiled face down is turned face up before it's played with a permission too: it enters tapped as it says
    @Test
    fun aLandExiledFaceDownEntersTappedAsItSays() = scenario {
        alice.hand(raid)
        bob.library(glade, "Swamp", "Swamp")
        alice.castsWithoutCosts(raid, target = "bob")
        playOut()
        alice.plays(glade)
        expect {
            glade.controller shouldBe alice.id
            glade.tapped shouldBe true
        }
    }

    // CR 406.3a: a hidden spell that can't be cast (it has no target) isn't turned face up, so the other players don't get to see it (they were
    // shown it before)
    @Test
    fun aHiddenSpellThatCantBeCastStaysHidden() = scenario {
        hides(shatter)
        playsHidden()
        val spell = card(shatter)
        assertTrue(state.objOrThrow(spell).faceDown)
        assertTrue(!shownToAll(spell) && spell !in Knowledge.visible(state, view(), bob.id), "Bob doesn't see the hidden card")
    }

    // ---- Choosing which of several cards to cast (CR 601.3e, 608.2g)

    private val plunder = Cards.invent("Barrow Plunder C42", "{4}{U}{B}", "Sorcery",
        "Each opponent mills three cards, then you may cast a spell from each opponent's graveyard without paying its mana cost. If a spell cast this way would be put into a graveyard, exile it instead.")
    private val portent = Cards.invent("Portent of Embers C42", "{X}{U}", "Sorcery",
        "Reveal the top X cards of your library. For each card type, you may exile a card of that type from among them. Put the rest into your graveyard. You may cast a spell from among the exiled cards without paying its mana cost if you exiled four or more cards this way. Then put the rest of the exiled cards into your hand.")
    private val tempest = Cards.invent("Invited Tempest C42", "{1}{R}{R}{R}{R}", "Instant",
        "You may cast up to two instant and/or sorcery spells with total mana value 6 or less from your graveyard and/or hand without paying their mana costs. If those spells would be put into your graveyard, exile them instead. Exile Invited Tempest C42.")
    private val gamble = Cards.invent("Reckless Gamble C42", "{1}{R}", "Sorcery", "As an additional cost to cast this spell, discard a card.\nDraw a card.")
    private val salve = Cards.invent("Mending Salve C42", "{W}", "Sorcery", "You gain 3 life.")

    // CR 608.2g, 601.3e, 716.3a: one from each opponent's graveyard, in the order Alice chooses: Carol's sorcery first, then the Adventure of Bob's land,
    // which resolves first (they were cast in turn order, and the land wasn't offered)
    @Test
    fun aSpellFromEachOpponentsGraveyardIsCastInTheCastersOrder() = scenario(players = 3) {
        alice.hand(plunder)
        bob.library(capital, bear, "Swamp", "Swamp")
        carol.library(salve, "Plains", "Plains", "Plains")
        alice.castsWithoutCosts(plunder)
        allPass()
        assertEquals(setOf(card(capital), card(bear), card(salve)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(salve)
        assertEquals(setOf(card(capital), card(bear)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(capital)
        assertEquals(listOf(salve, "Harbor Overture C42"), state.stack.map { view()[it]?.characteristics?.name })
        resolve()
        expect { alice.life shouldBe 24 }
        // CR 616.1e, 716.3d (frf fixes): "exile it instead" and the Adventure's own exile both replace its going to the graveyard: Alice, its
        // controller, chooses
        val where = decision<Decision.ChooseReplacement>()
        assertEquals(alice.id, where.player)
        val adventures = where.options.single { it.text == "Exile it. You may play it later from exile." }
        answer(Answer.Replacement(adventures.index))
        playOut()
        expect {
            alice.life shouldBe 27
            bob.exile has capital
            carol.exile has salve
            bob.graveyard has bear
        }
    }

    private val upheaval = Cards.invent("Stormcall Upheaval C42", "{4}{R}{R}", "Sorcery",
        "Exile the top card of each player's library, then you may cast any number of spells from among those cards without paying their mana costs.")
    private val outburst = Cards.invent("Brimming Outburst C42", "{4}{U}{U}", "Sorcery",
        "You may cast any number of spells from your hand without paying their mana costs.")
    private val invitation = Cards.invent("Ruinous Invitation C42", "{4}{B}", "Sorcery", "Target opponent exiles the top five cards of their library. " +
        "You may cast up to two spells from among the exiled cards without paying their mana costs.")

    // CR 716.3a, 601.3e, 608.2g: any number of spells from among those cards: the Adventure of Alice's own land too (it wasn't offered), in her order
    @Test
    fun anyNumberOfSpellsFromEachLibraryMayIncludeALandsAdventure() = scenario(players = 3) {
        alice.hand(upheaval)
        alice.library(capital, "Island", "Island", "Island", "Island")
        bob.library(salve, "Forest")
        carol.library("Plains", "Plains")
        alice.castsWithoutCosts(upheaval)
        allPass()
        assertEquals(setOf(card(capital), card(salve)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(capital, salve)
        alice.chooses(salve, capital)
        assertEquals(listOf(salve, "Harbor Overture C42"), state.stack.map { view()[it]?.characteristics?.name })
        playOut()
        expect {
            alice.life shouldBe 27
            alice.exile has capital
            bob.graveyard has salve
            carol.exile has "Plains"
        }
    }

    // CR 716.3a, 601.3e: from the hand too; the Forest and the Salve not chosen stay there
    @Test
    fun anyNumberOfSpellsFromTheHandMayIncludeALandsAdventure() = scenario {
        alice.hand(outburst, capital, salve, "Forest")
        alice.castsWithoutCosts(outburst)
        allPass()
        assertEquals(setOf(card(capital), card(salve)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(capital)
        playOut()
        expect {
            alice.life shouldBe 24
            alice.exile has capital
            alice.hand.size shouldBe 2
        }
        assertEquals(0, landsPlayed())
    }

    // CR 716.3a, 601.3e, 608.2g: up to two spells of the opponent's cards, the Adventure of their land one of them
    @Test
    fun upToTwoSpellsMayIncludeALandsAdventure() = scenario(players = 3) {
        alice.hand(invitation)
        bob.library(capital, "Forest", salve, shatter, bear, "Swamp")
        alice.castsWithoutCosts(invitation, target = "bob")
        allPass()
        val d = decision<Decision.ChooseObjects>()
        assertEquals(setOf(card(capital), card(salve), card(shatter), card(bear)), d.options.toSet())
        assertEquals(2, d.max)
        alice.chooses(capital, salve)
        alice.chooses(capital, salve)
        playOut()
        expect {
            alice.life shouldBe 27
            bob.life shouldBe 20
            bob.exile has bear
            bob.exile has shatter
            bob.graveyard has salve
        }
    }

    // CR 601.2c, 601.2e, 608.2c: a card whose spell would have no target can't be cast, so it isn't offered (choosing it used up the one cast): it is one of
    // the others, and of "the rest"
    @Test
    fun aCardWithoutATargetIsNotOffered() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        alice.hand(portent)
        alice.library(bear, "Forest", shatter, salve, "Swamp")
        alice.casts(portent, x = 4)
        allPass()
        alice.chooses(bear, "Forest", shatter, salve)
        val d = decision<Decision.ChooseObjects>()
        assertEquals(setOf(card(bear), card(salve)), d.options.toSet())
        assertEquals(setOf(card("Forest"), card(shatter)), d.others.toSet())
        alice.chooses(salve)
        playOut()
        expect {
            alice.life shouldBe 23
            alice.exile.isEmpty()
            alice.hand.size shouldBe 3
        }
    }

    // CR 601.2e, 734.1: of several chosen together one may turn out not to have a target: it was never cast, so another may be cast instead
    @Test
    fun aSpellThatCantBeCastIsNotOneOfTheTwo() = scenario(players = 3) {
        alice.hand(invitation)
        bob.library(shatter, salve, bear, capital, "Forest", "Swamp")
        alice.castsWithoutCosts(invitation, target = "bob")
        allPass()
        alice.chooses(shatter, salve)
        alice.chooses(shatter, salve)
        val again = decision<Decision.ChooseObjects>()
        assertEquals(setOf(card(bear), card(capital)), again.options.toSet())
        assertEquals(setOf(card(shatter), card("Forest")), again.others.toSet())
        assertEquals(1, again.max)
        alice.chooses(capital)
        playOut()
        expect {
            alice.life shouldBe 27
            bob.exile has shatter
            bob.exile has bear
        }
    }

    private val harrower = Cards.invent("Mindspire Harrower C42", "{3}{B}", "Creature — Horror", """
        When this creature enters, each opponent exiles cards from the top of their library until they exile a nonland card.
        {1}: You may cast a card exiled with this creature without paying its mana cost.
    """, "2/2")

    // CR 305.9, 601.2c: "a card exiled with this creature": neither the lands exiled with it nor a card whose spell would have no target is offered (choosing
    // one was the end of it)
    @Test
    fun ofTheCardsExiledWithItOnlyThoseThatCanBeCastAreOffered() = scenario(players = 3) {
        alice.hand(harrower)
        bob.library("Forest", shatter, "Swamp", "Swamp")
        carol.library("Plains", salve, "Island", "Island")
        alice.castsWithoutCosts(harrower)
        playOut()
        alice.activatesWithoutCosts(harrower)
        allPass()
        val d = decision<Decision.ChooseObjects>()
        assertEquals(listOf(card(salve)), d.options)
        assertEquals(setOf(card("Forest"), card(shatter), card("Plains")), d.others.toSet())
        alice.chooses(salve)
        playOut()
        expect {
            alice.life shouldBe 23
            bob.exile has shatter
            carol.graveyard has salve
        }
    }

    private val ruse = Cards.invent("Homeward Ruse C42", "{U}{U}", "Instant", "As an additional cost to cast this spell, return a permanent you control to its owner's hand.\nDraw a card.")

    // CR 608.2g, 601.2h: any number of spells from the hand, cast one after the other: a creature returned to it for the first one's cost may be the
    // next, beside the card not chosen the first time
    @Test
    fun aCreatureReturnedForACostMayBeCastToo() = scenario {
        alice.hand(outburst, ruse, salve)
        alice.battlefield(bear)
        alice.library("Island", "Island")
        alice.castsWithoutCosts(outburst)
        allPass()
        val there = card(bear) as ObjectId.Card
        assertEquals(setOf(card(ruse), card(salve)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(ruse)
        assertEquals(setOf(card(salve), there.next()), decision<Decision.ChooseObjects>().options.toSet())
        answer(Answer.Objects(listOf(there.next())))
        assertNull(pending)
        assertEquals(listOf(ruse, bear), state.stack.map { view()[it]?.characteristics?.name })
        playOut()
        expect {
            alice.battlefield has bear
            alice.hand has salve
        }
    }

    // CR 305.9: a land returned so can't be cast, so the caster isn't asked again (they weren't before either)
    @Test
    fun aLandReturnedForACostAsksNothingMore() = scenario {
        alice.hand(outburst, ruse, salve)
        alice.battlefield("Island")
        alice.library("Island", "Island")
        alice.castsWithoutCosts(outburst)
        allPass()
        alice.chooses(ruse)
        assertNull(pending)
        assertEquals(listOf(ruse), state.stack.map { view()[it]?.characteristics?.name })
    }

    // CR 608.2g, 601.2h: the second is cast from the graveyard as it is then: with the card discarded for the first one's cost in it
    @Test
    fun aCardDiscardedForTheFirstSpellMayBeTheSecond() = scenario {
        alice.hand(tempest, gamble, salve)
        alice.library("Island", "Island")
        alice.castsWithoutCosts(tempest)
        allPass()
        val inHand = card(salve) as ObjectId.Card
        alice.chooses(gamble)
        // the Salve as the new object it is in the graveyard (CR 400.7), made in the same step as this question
        val second = decision<Decision.ChooseObjects>()
        assertEquals(listOf<ObjectId>(inHand.next()), second.options)
        answer(Answer.Objects(second.options))
        playOut()
        expect {
            alice.life shouldBe 23
            alice.hand.size shouldBe 1
            alice.exile.size shouldBe 3
        }
    }

    // ---- 2. Chosen modes with a target of the same kind (CR 700.2d, 707.10c, 115.7d)

    private val threefold = Cards.invent("Threefold Ruin C42", "{3}{R}{R}", "Sorcery", """
        Choose three. You may choose the same mode more than once.
        • Destroy target artifact.
        • Destroy target creature.
        • Target player discards a card.
    """)
    private val tidings = Cards.invent("Twin Tidings C42", "{1}{B}", "Sorcery", """
        Choose two —
        • Target player loses 2 life.
        • Target player loses 3 life.
        • Destroy target artifact.
    """)
    private val echo = Cards.invent("Lattice Echo C42", "{1}{U}", "Instant",
        "Copy target instant or sorcery spell you control. You may choose new targets for the copy.")
    private val divert = Cards.invent("Turned Aside C42", "{1}{U}", "Instant", "You may choose new targets for target spell.")
    private val twist = Cards.invent("Sudden Twist C42", "{3}{R}", "Instant", "Change the target of target spell or ability with a single target.")
    private val mite = Cards.invent("Curseweb Mite C42", "{2}", "Creature — Horror", "{U}: Change a target of target spell or ability to this creature.", "0/4")
    private val relics = List(6) { Cards.invent("Relic ${"ABCDEF"[it]} C42", "{1}", "Artifact") }

    // CR 700.2d, 707.10c: each of the three modes has a target of its own, and the copy may have another for each
    @Test
    fun aCopyMayChooseANewTargetForEachRepeatedMode() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(threefold, echo)
        bob.battlefield(*relics.toTypedArray())
        alice.casts(threefold, modes = listOf(0, 0, 0), targets = relics.take(3))
        alice.castsWithoutCosts(echo, target = threefold)
        val asked = retarget(*relics.drop(3).toTypedArray())
        assertEquals(3, asked.size)
        expect { bob.graveyard.size shouldBe 6 }
    }

    // CR 700.2d, 707.10c: two modes that both say "target player" (three players)
    @Test
    fun aCopyMayChooseANewPlayerForEachMode() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(tidings, echo)
        alice.casts(tidings, modes = listOf(0, 1), targets = listOf("bob", "bob"))
        alice.castsWithoutCosts(echo, target = tidings)
        retarget("carol", "carol")
        assertEquals(listOf(20, 15, 15), listOf(alice.life, bob.life, carol.life))
    }

    // CR 700.2d, 115.7d: as may the spell itself
    @Test
    fun newTargetsForASpellIncludeEachModes() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(tidings)
        bob.hand(divert)
        alice.casts(tidings, modes = listOf(0, 1), targets = listOf("bob", "bob"))
        while (state.priority.holder != bob.id) passPriority()
        bob.castsWithoutCosts(divert, target = tidings)
        retarget("carol", "alice")
        assertEquals(listOf(17, 20, 18), listOf(alice.life, bob.life, carol.life))
    }

    // CR 700.2d, 115.7b: one target of the spell changes, whichever mode's it is
    @Test
    fun aTargetOfARepeatedModeIsChangedToThisCreature() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(threefold)
        bob.battlefield(mite, bear)
        carol.battlefield(ogre, wolf)
        alice.casts(threefold, modes = listOf(1, 1, 1), targets = listOf(ogre, wolf, bear))
        while (state.priority.holder != bob.id) passPriority()
        bob.activatesWithoutCosts(mite, target = threefold)
        val asked = retarget(bear)
        assertEquals(Decision.Targets.CHANGED_TARGET, asked.single().slot)
        assertEquals(3, asked.single().options.size)
        expect {
            bob.battlefield has bear
            bob.graveyard has mite
            carol.battlefield.isEmpty()
        }
    }

    // ---- 3. A target for each player (CR 601.2c, 707.10c, 115.7)

    private val purge = Cards.invent("Sweeping Purge C42", "{3}{W}", "Sorcery", "For each opponent, destroy up to one target creature that player controls.")
    private val feast = Cards.invent("Mountain Feast C42", "{3}{W}", "Enchantment",
        "When this enchantment enters, for each opponent, exile up to one target nonland permanent that player controls until this enchantment leaves the battlefield.")
    private val prism = Cards.invent("Mirror Prism C42", "{2}", "Artifact",
        "{1}, {T}: Copy target activated or triggered ability you control. You may choose new targets for the copy.")

    // CR 707.10c, 601.2c
    @Test
    fun aCopyMayChooseAnotherCreatureOfTheOpponent() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(purge, echo)
        bob.battlefield(bear, ogre)
        alice.casts(purge, targets = listOf(bear))
        alice.castsWithoutCosts(echo, target = purge)
        assertEquals(1, retarget(ogre).size)
        expect { bob.battlefield.isEmpty() }
    }

    // CR 707.10c, 601.2c: a target for each opponent, each among that player's creatures
    @Test
    fun aCopyMayChooseAnotherCreatureOfEachOpponent() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", stag)
        alice.hand(purge, echo)
        bob.battlefield(bear, ogre)
        carol.battlefield(wolf, titan)
        alice.casts(purge, targets = listOf(bear, wolf))
        alice.castsWithoutCosts(echo, target = purge)
        val theirs = listOf(setOf(target(bear), target(ogre)), setOf(target(wolf), target(titan)))
        assertEquals(theirs, retarget(ogre, titan).map { it.options.toSet() })
        expect {
            bob.battlefield.isEmpty()
            carol.battlefield.isEmpty()
            alice.battlefield has stag
        }
    }

    /** Alice's Prism copies the trigger on the Stack. */
    private fun Scenario.copiesTheTrigger() {
        val trigger = state.stack.single()
        val copy = view()[card(prism)]!!.characteristics!!.abilities.single()
        perform(Input.Activate(alice.id, card(prism), copy.origin))
        answer(Answer.Targets(listOf(TargetRef.Object(trigger))))
    }

    // CR 707.10c, 603.3d: as may a copied trigger
    @Test
    fun aCopiedTriggerMayChooseAnotherPermanentOfEachOpponent() = scenario(players = 3) {
        alice.battlefield(prism, "Island")
        alice.hand(feast)
        bob.battlefield(bear, ogre)
        carol.battlefield(wolf, titan)
        alice.castsWithoutCosts(feast)
        resolve()
        repeat(2) { answer(Answer.Targets(listOf(target(if (it == 0) bear else wolf)))) }
        copiesTheTrigger()
        retarget(ogre, titan)
        expect {
            bob.battlefield.isEmpty()
            carol.battlefield.isEmpty()
        }
    }

    // CR 115.7a: "change the target" gives the target chosen for Bob another creature of his, not Alice's or Carol's
    @Test
    fun aTargetChosenForAPlayerChangesToAnotherOfTheirs() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", stag)
        alice.hand(purge)
        bob.battlefield(bear, ogre)
        carol.battlefield(wolf)
        bob.hand(twist)
        alice.casts(purge, targets = listOf(bear))
        answer(Answer.Targets(emptyList())) // none of Carol's
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        while (state.priority.holder != bob.id) passPriority()
        bob.castsWithoutCosts(twist, target = purge)
        assertEquals(listOf(listOf(target(ogre))), retarget(ogre).map { it.options })
        expect {
            bob.battlefield has bear
            bob.graveyard has ogre
            carol.battlefield has wolf
        }
    }

    // CR 115.7d: any of them may stay as it is
    @Test
    fun newTargetsForEachPlayerMayKeepSome() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(purge)
        bob.battlefield(bear, ogre)
        carol.battlefield(wolf, titan)
        carol.hand(divert)
        alice.casts(purge, targets = listOf(bear, wolf))
        while (state.priority.holder != carol.id) passPriority()
        carol.castsWithoutCosts(divert, target = purge)
        retarget(bear, titan)
        expect {
            bob.graveyard has bear
            bob.battlefield has ogre
            carol.battlefield has wolf
            carol.graveyard has titan
        }
    }

    private val verse = Cards.invent("Mirrored Verse C42", "{U}{U}", "Instant", "Copy target instant or sorcery spell. You may choose new targets for the copy.")

    // CR 707.10c, 601.2c: copied by Bob, "each opponent" is each of his: the target chosen for him may become a creature of Alice's, who has none
    @Test
    fun aCopyAnotherPlayerMakesTargetsTheirOpponents() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", stag)
        alice.hand(purge)
        bob.battlefield(bear)
        bob.hand(verse)
        carol.battlefield(wolf, titan)
        alice.casts(purge, targets = listOf(bear, wolf))
        while (state.priority.holder != bob.id) passPriority()
        bob.castsWithoutCosts(verse, target = purge)
        val offered = listOf(setOf(target(bear), target(stag)), setOf(target(wolf), target(titan)))
        assertEquals(offered, retarget(stag, titan).map { it.options.toSet() })
        expect {
            alice.graveyard has stag
            bob.battlefield.isEmpty()
            carol.battlefield.isEmpty()
        }
    }

    // CR 112.2, 115.7d, 601.2c: Carol, who gained control of the spell, has a new target for each of her opponents
    @Test
    fun aSpellsNewControllerTargetsTheirOpponents() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", stag)
        alice.hand(purge)
        bob.battlefield(bear, ogre)
        carol.battlefield(wolf)
        carol.hand(usurp)
        alice.casts(purge, targets = listOf(bear, wolf))
        while (state.priority.holder != carol.id) passPriority()
        carol.castsWithoutCosts(usurp, target = purge)
        random(Answer.CoinFlip(true))
        val offered = listOf(setOf(target(bear), target(ogre)), setOf(target(wolf), target(stag)))
        assertEquals(offered, retarget(ogre, stag).map { it.options.toSet() })
        expect {
            alice.graveyard has stag
            bob.battlefield has bear
            bob.graveyard has ogre
            carol.battlefield has wolf
        }
    }

    // ---- What a new target reads of the spell or ability (CR 707.10, 707.10c)

    private val allegiance = Cards.invent("Weighed Allegiance C42", "{X}{U}{U}", "Sorcery", "Gain control of target creature with mana value X or less.")
    private val raider = Cards.invent("Gearbane Raider C42", "{1}{R}", "Creature — Goblin",
        "Whenever this creature deals combat damage to a player, you may destroy target artifact that player controls.", "2/2")

    // CR 707.10, 107.3: a copy has the spell's X, so its new target is one with that mana value or less
    @Test
    fun aCopysNewTargetIsJudgedWithTheSpellsX() = scenario {
        alice.hand(allegiance, echo)
        bob.battlefield(bear, ogre, titan)
        alice.castsWithoutCosts(allegiance, target = bear, x = 3)
        alice.castsWithoutCosts(echo, target = allegiance)
        assertEquals(listOf(setOf(target(bear), target(ogre))), retarget(ogre).map { it.options.toSet() })
        expect {
            bear.controller shouldBe alice.id
            ogre.controller shouldBe alice.id
            titan.controller shouldBe bob.id
        }
    }

    // CR 707.10, 707.10c: a copied trigger's "that player" is the original's, Bob, so its new target is an artifact of his
    @Test
    fun aCopiedTriggersNewTargetIsThatPlayers() = scenario(players = 3) {
        alice.battlefield(raider, prism, "Island")
        bob.battlefield(relics[0], relics[1])
        carol.battlefield(relics[2])
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(raider)
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) bob.blocks()
        advanceTo(TurnStep.CombatDamage)
        answer(Answer.Targets(listOf(target(relics[0]))))
        copiesTheTrigger()
        assertEquals(listOf(setOf(target(relics[0]), target(relics[1]))), retarget(relics[1]).map { it.options.toSet() })
        expect {
            bob.graveyard.size shouldBe 2
            carol.battlefield has relics[2]
        }
    }

    // ---- 6. The target of an Aura spell and of a mutating creature spell (CR 115.1b, 303.4a, 702.140a, 115.7)

    private val chains = Cards.invent("Weight of Chains C42", "{1}{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature can't attack or block.")
    private val cub = Cards.invent("Dire Cub C42", "{3}{G}", "Creature — Beast", "Mutate {G}\nTrample", "4/4")

    /** Bob's Aura on the Stack, targeting Alice's Bear; Alice has priority. */
    private fun Scenario.bobEnchantsTheBear(answering: String) {
        alice.battlefield(bear)
        alice.hand(answering)
        bob.battlefield(ogre)
        carol.battlefield(wolf)
        bob.hand(chains)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(chains, target = bear)
        while (state.priority.holder != alice.id) passPriority()
    }

    // CR 115.1b, 303.4a, 115.7a
    @Test
    fun theTargetOfAnAuraSpellIsChanged() = scenario(players = 3) {
        bobEnchantsTheBear(answering = twist)
        alice.castsWithoutCosts(twist, target = chains)
        assertEquals(listOf(setOf(target(ogre), target(wolf))), retarget(ogre).map { it.options.toSet() })
        assertEquals(target(ogre), onBattlefield(chains).attachedTo)
    }

    // CR 115.1b, 303.4a, 115.7d
    @Test
    fun newTargetsMayBeChosenForAnAuraSpell() = scenario(players = 3) {
        bobEnchantsTheBear(answering = divert)
        alice.castsWithoutCosts(divert, target = chains)
        retarget(wolf)
        assertEquals(target(wolf), onBattlefield(chains).attachedTo)
    }

    // CR 115.1b, 303.4a, 115.7b
    @Test
    fun theTargetOfAnAuraSpellIsChangedToThisCreature() = scenario(players = 3) {
        alice.battlefield(mite)
        bobEnchantsTheBear(answering = "Island")
        alice.activatesWithoutCosts(mite, target = chains)
        retarget()
        assertEquals(target(mite), onBattlefield(chains).attachedTo)
    }

    private val echoist = Cards.invent("Nimble Echoist C42", "{G}{U}", "Creature — Faerie Rogue",
        "Whenever a player casts a spell that targets only a single creature other than Nimble Echoist C42, you may copy that spell. The copy targets Nimble Echoist C42.", "2/1")

    // CR 115.1b, 303.4a, 707.10d: an Aura spell could target another creature too, so it's copied for that one
    @Test
    fun anAuraSpellIsCopiedForThisCreature() = scenario(players = 3) {
        alice.battlefield(echoist)
        bob.battlefield(ogre)
        carol.battlefield(wolf)
        bob.hand(chains)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(chains, target = wolf)
        playOut()
        val auras = state.battlefield.map { state.objOrThrow(it) }.filter { nameOf(it) == chains }
        assertEquals(setOf(target(wolf), target(echoist)), auras.map { it.attachedTo }.toSet())
        assertEquals(alice.id, auras.single { it.token }.owner)
    }

    // CR 702.140a, 115.7a: a mutating creature spell's target becomes another non-Human creature its owner owns
    @Test
    fun theTargetOfAMutatingSpellIsChanged() = scenario(players = 3) {
        alice.battlefield(stag)
        alice.hand(twist)
        bob.battlefield("Forest", bear, wolf)
        bob.hand(cub)
        turn(number = 2, active = bob)
        bob.casts(cub, way = alternativeOf(cub, Keyword.Mutate.Kind), target = bear)
        while (state.priority.holder != alice.id) passPriority()
        alice.castsWithoutCosts(twist, target = cub)
        assertEquals(listOf(listOf(target(wolf))), retarget(wolf).map { it.options })
        option(Mutate.ON_TOP)
        playOut()
        val merged = onBattlefield(cub)
        assertEquals(card(wolf, zone = Zone.Battlefield), merged.id)
        expect {
            bear.power shouldBe 2
            cub.power shouldBe 4
        }
    }

    // ---- 7. A spell another player has gained control of, as the player who cast it leaves the game (CR 800.4a, 800.4g)

    private val usurp = Cards.invent("Coin of Usurpation C42", "{U}{U}{R}", "Instant",
        "Choose target spell, then flip a coin. If you win the flip, gain control of that spell and you may choose new targets for it. If you lose the flip, counter that spell.")
    private val tithe = Cards.invent("Bleak Tithe C42", "{1}{B}", "Sorcery", "Each opponent loses 2 life and you gain 2 life.")
    private val grazer = Cards.invent("Mossback Grazer C42", "{2}{G}", "Creature — Beast", "When this creature enters, you gain 3 life.", "3/3")
    private val knight = Cards.invent("Prismatic Knight C42", "{3}", "Artifact Creature — Knight", "As this creature enters, choose a color.\nThis creature has protection from the chosen color.", "2/2")
    private val devourer = Cards.invent("Spellfed Devourer C42", "{U/R}", "Creature — Elemental",
        "Exile an instant or sorcery spell you control: Put two +1/+1 counters on this creature. (That spell won't resolve.)", "1/2")
    private val piles = Cards.invent("Parted Truths C42", "{3}{U}", "Instant",
        "Reveal the top five cards of your library. An opponent separates those cards into two piles. Put one pile into your hand and the other into your graveyard.")

    /** Bob has cast Alice's card [spell], and Carol has gained control of it; it's Bob's turn, and he has priority. */
    private fun Scenario.carolTakesBobsSpell(spell: String) {
        alice.exile(spell)
        carol.hand(usurp)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(spell)
        while (state.priority.holder != carol.id) passPriority()
        carol.castsWithoutCosts(usurp, target = spell)
        random(Answer.CoinFlip(true))
        resolve()
        assertEquals(carol.id, view()[state.stack.single()]?.controller)
    }

    // CR 800.4a: Carol controls the spell, so it isn't exiled as Bob leaves; it resolves for her
    @Test
    fun aSpellAnotherPlayerControlsStaysAsItsCasterLeaves() = scenario(players = 3) {
        carolTakesBobsSpell(tithe)
        perform(Input.Concede(bob.id))
        playOut()
        assertEquals(listOf(18, 22), listOf(alice.life, carol.life))
        expect { alice.graveyard has tithe }
    }

    // CR 800.4g: the choice Bob was making is made by another opponent of Carol, who controls the spell: Alice, not Carol herself
    @Test
    fun theLeaversChoiceGoesToAnotherOpponentOfTheSpellsController() = scenario(players = 3) {
        carol.library("Plains", "Island", "Swamp", "Mountain", "Forest", "Plains")
        carolTakesBobsSpell(piles)
        allPass()
        answer(Answer.Player(bob.id))
        assertEquals(bob.id, pending?.player)
        perform(Input.Concede(bob.id))
        assertEquals(alice.id, pending?.player)
    }

    // CR 608.3a, 110.2b, 800.4a: a creature spell of Alice's enters under Carol's control though Bob, who cast it, has left
    @Test
    fun aPermanentSpellAnotherPlayerControlsEntersAsItsCasterHasLeft() = scenario(players = 3) {
        carolTakesBobsSpell(grazer)
        perform(Input.Concede(bob.id))
        playOut()
        expect {
            grazer.zone shouldBe Zone.Battlefield
            grazer.controller shouldBe carol.id
            carol.life shouldBe 23
        }
    }

    // CR 800.4c, 110.2b: the effect giving Carol control ends as she leaves too, and Bob, its controller by default, has left: it's exiled
    @Test
    fun itIsExiledOnceTheControlEffectEnds() = scenario(players = 4) {
        carolTakesBobsSpell(grazer)
        perform(Input.Concede(bob.id))
        playOut()
        expect { grazer.controller shouldBe carol.id }
        perform(Input.Concede(carol.id))
        expect { alice.exile has grazer }
    }

    // CR 608.3a, 614.12: it enters under the control of the spell's controller, who makes the choices for its entering
    @Test
    fun aStolenSpellsChoiceAsItEntersIsItsControllers() = scenario(players = 3) {
        carolTakesBobsSpell(knight)
        allPass()
        assertEquals(carol.id, decision<Decision.ChooseColor>().player)
    }

    private val tinker = Cards.invent("Copperhand Tinker C42", "{1}{U}", "Creature — Human Artificer", "{3}, {T}: Copy target artifact spell you control.", "1/2")

    // CR 608.3a, 608.3f, 614.12: so are they for a copy of a spell, which enters as a token
    @Test
    fun aStolenCopysChoiceAsItEntersIsItsControllers() = scenario(players = 3) {
        bob.battlefield(tinker)
        bob.hand(knight)
        carol.battlefield("Island", "Island", "Mountain")
        carol.hand(usurp)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(knight)
        bob.activatesWithoutCosts(tinker, target = knight)
        resolve()
        val copy = state.stack.last()
        assertTrue(copy is ObjectId.StackItem, "The copy is on the Stack")
        while (state.priority.holder != carol.id) passPriority()
        random(Answer.CoinFlip(true))
        perform(Input.Cast(carol.id, card(usurp)))
        answer(Answer.Targets(listOf(TargetRef.Object(copy))))
        playOut()
        assertEquals(carol.id, decision<Decision.ChooseColor>().player)
        answer(Answer.ColorChoice(Color.Blue))
        val token = state.battlefield.single { state.objOrThrow(it).token }
        assertEquals(carol.id, view()[token]?.controller)
        assertEquals(bob.id, state.objOrThrow(token).owner)
    }

    // CR 112.2, 118.3: "a spell you control" as a cost is one its controller now can pay with, not the player who cast it
    @Test
    fun aStolenSpellPaysItsControllersCost() = scenario(players = 3) {
        carol.battlefield(devourer)
        carolTakesBobsSpell(tithe)
        while (state.priority.holder != carol.id) passPriority()
        carol.activates(devourer, choosing = listOf(tithe))
        expect { alice.exile has tithe }
        playOut()
        expect { devourer.power shouldBe 3 }
    }

    // CR 800.4a: what the player who left still controls is exiled: a spell of Alice's nobody took from Bob (it was before too)
    @Test
    fun aSpellTheLeaverControlsIsExiled() = scenario(players = 3) {
        alice.exile(tithe)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(tithe)
        perform(Input.Concede(bob.id))
        assertEquals(emptyList<ObjectId>(), state.stack.toList())
        expect { alice.exile has tithe }
    }
}
