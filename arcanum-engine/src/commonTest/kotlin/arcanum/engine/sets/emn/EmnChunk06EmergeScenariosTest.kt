package arcanum.engine.sets.emn

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb.bear
import arcanum.engine.sets.blb.Blb.boar
import arcanum.engine.sets.blb.Blb.charm
import arcanum.engine.sets.blb.Blb.giant
import arcanum.engine.sets.blb.Blb.idol
import arcanum.engine.sets.blb.Blb.mouse
import arcanum.engine.sets.blb.Blb.ogre
import arcanum.engine.sets.blb.Blb.ponder
import arcanum.engine.sets.blb.Blb.pump
import arcanum.engine.sets.blb.Blb.rabbitCall
import arcanum.engine.sets.blb.Blb.shock
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.fin.backFaceUp
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * EMN chunk 06 in play: emerge (CR 702.119) with exactly the lands its reduced cost needs, and the abilities that trigger as the spell is cast,
 * which resolve before the spell does (CR 601.2i, 603.3).
 */
class EmnChunk06EmergeScenariosTest {
    private fun emerge(cost: String) =
        "Emerge $cost (You may cast this spell by sacrificing a creature and paying the emerge cost reduced by that creature's mana value.)"

    private val maw = Cards.invent("Gulping Maw", "{8}", "Creature — Eldrazi Leech", """
        ${emerge("{6}{B}")}
        When you cast this spell, target opponent loses 3 life and you gain 3 life.
    """, "6/4")
    private val herald = Cards.invent("Herald of the Sundered Fields", "{10}", "Creature — Eldrazi Boar", """
        ${emerge("{6}{G}{G}{G}")}
        When you cast this spell, creatures you control get +2/+2 and gain trample until end of turn.
        Trample, haste
    """, "7/7")
    private val mindthief = Cards.invent("Skinbound Mindthief", "{8}", "Creature — Eldrazi Insect", """
        ${emerge("{5}{B}{B}")}
        When you cast this spell, target opponent reveals their hand. You choose from it a nonland card with mana value 3 or less and a card with mana value 4 or greater. That player discards those cards.
    """, "5/5")
    private val behemoth = Cards.invent("Fenwater Behemoth", "{9}", "Creature — Eldrazi Crab", """
        Flash (You may cast this spell any time you could cast an instant.)
        ${emerge("{7}{U}")}
        This creature has hexproof as long as it entered this turn.
    """, "5/7")
    private val fiend = Cards.invent("Depthless Fiend", "{8}", "Creature — Eldrazi Octopus", """
        Flash
        ${emerge("{5}{U}{U}")}
        When you cast this spell, tap up to four target permanents.
    """, "5/6")
    private val brood = Cards.invent("She of the Crawling Brood", "{8}", "Creature — Eldrazi Insect", """
        ${emerge("{6}{G}")}
        When you cast this spell, create two 1/1 green Insect creature tokens.
    """, "4/4")
    private val lurker = Cards.invent("Mirelash Lurker", "{8}", "Creature — Eldrazi Horror", """
        ${emerge("{5}{G}{U}")}
        When you cast this spell, you may put target nonland permanent on top of its owner's library.
    """, "5/4")
    private val travesty = Cards.invent("Travesty of Growth", "{9}", "Creature — Eldrazi Beast", """
        ${emerge("{7}{G}")}
        When you cast this spell, you may destroy target artifact or enchantment.
    """, "6/5")
    private val scuttler = Cards.invent("Riddling Scuttler", "{8}", "Creature — Eldrazi Crab", """
        ${emerge("{6}{U}")}
        When you cast this spell, you may return target instant or sorcery card from your graveyard to your hand.
    """, "4/5")
    private val gryff = Cards.invent("Sodden Gryff", "{7}", "Creature — Eldrazi Hippogriff", """
        ${emerge("{5}{U}")}
        When you cast this spell, draw a card.
        Flying
    """, "3/4")

    private val refusal = Cards.invent("Fenwater Refusal", "{U}", "Instant", "Counter target spell.")
    private val toll = Cards.invent("Fenwater Toll", "{2}", "Artifact", "Spells your opponents cast cost {1} more to cast.")
    private val orchardist = Cards.inventFaces("Transform",
        face("Pale Orchardist", "{3}{G}", "Creature — Human", "{1}: Transform this creature.", "2/2", null, null),
        face("Orchard Abomination", null, "Creature — Eldrazi", "", "4/4", null, null))

    /** Alice casts [name] for its emerge cost, sacrificing [sacrificed]; the triggered ability waits for its targets or is on the Stack. */
    private fun Scenario.emerges(name: String, sacrificed: String) =
        alice.casts(name, way = alternativeOf(name, Keyword.Emerge.Kind), choosing = listOf(sacrificed))

    private fun Scenario.canCast(name: String): Boolean =
        Engine.options(state, alice.id).filterIsInstance<Input.Cast>().any { it.card == card(name) }

    /** Exactly the ones [among] these the open target decision offers; fails when it offers any other. */
    private fun Scenario.offeredTargets(vararg among: String): Set<String> {
        val options = decision<Decision.Targets>().options
        val named = among.filter { target(it) in options }.toSet()
        assertEquals(named.size, options.size, "Other targets offered as well: $options")
        return named
    }

    // CR 702.119a: {6}{B} less the Giant's mana value 5; 603.3: one opponent of two; 113.7a: the ability resolves though the spell is countered
    @Test
    fun theMawDrainsOneOpponentEvenWhenCountered() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", giant)
        alice.hand(maw)
        bob.battlefield("Island")
        bob.hand(refusal)
        emerges(maw, giant)
        expect { alice.graveyard has giant }
        assertEquals(setOf("bob", "carol"), offeredTargets("alice", "bob", "carol"))
        targets("carol")
        passPriority()
        bob.casts(refusal, target = maw)
        allPass()
        expect {
            alice.graveyard has maw
            stack.size shouldBe 1
            alice.life shouldBe 20
        }
        allPass()
        expect {
            alice.life shouldBe 23
            bob.life shouldBe 20
            carol.life shouldBe 17
        }
    }

    // CR 611.2c: the creatures controlled as the ability resolves: neither the sacrificed one nor the Herald, still on the Stack; 514.2
    @Test
    fun theHeraldDoesntPumpItself() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", boar, bear)
        alice.library("Forest", "Forest")
        alice.hand(herald)
        bob.battlefield(ogre)
        bob.library("Forest", "Forest")
        emerges(herald, boar)
        allPass()
        expect {
            stack.names shouldBe listOf(herald)
            bear.power shouldBe 4
            bear hasKeyword Keyword.Trample.kind
        }
        resolveAll()
        expect {
            herald.power shouldBe 7
            herald.toughness shouldBe 7
            ogre.power shouldBe 3
            ogre lacksKeyword Keyword.Trample.kind
        }
        // CR 702.10b: haste
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(herald, bear)
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 9 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            bear.power shouldBe 2
            bear lacksKeyword Keyword.Trample.kind
        }
    }

    // CR 118.7a: a mana value of 8 reduces only the generic part of {5}{B}{B}; 609.3: without a cheap card only the expensive one is discarded
    @Test
    fun theMindthiefTakesTheOneCardThereIs() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", maw)
        alice.hand(mindthief)
        bob.hand(giant, "Forest")
        carol.hand(giant, bear)
        emerges(mindthief, maw)
        targets("bob")
        allPass()
        (pending as? Decision.ChooseObjects)?.let { d ->
            assertEquals(listOf(card(giant, owner = bob)), d.options)
            answer(Answer.Objects(d.options))
        }
        expect {
            bob.graveyard.names shouldBe listOf(giant)
            bob.hand.names shouldBe listOf("Forest")
            carol.hand.size shouldBe 2
            stack.names shouldBe listOf(mindthief)
        }
    }

    // CR 118.7a: the coloured part must still be paid
    @Test
    fun aGreatManaValueDoesntPayTheColoredPart() = scenario {
        alice.battlefield("Swamp", "Plains", maw)
        alice.hand(mindthief)
        assertEquals(false, canCast(mindthief))
    }

    // CR 702.8a: emerged with flash on Bob's turn; 702.11b: only opponents can't target it; 611.3a: not on the next turn
    @Test
    fun theBehemothHasHexproofTheTurnItEntered() = scenario {
        turn(active = bob)
        alice.battlefield("Island", "Island", "Island", "Forest", giant)
        alice.library("Island", "Island")
        alice.hand(behemoth, pump)
        bob.battlefield("Mountain", "Mountain")
        bob.library("Island", "Island")
        bob.hand(shock, shock)
        passPriority()
        alice.casts(behemoth, way = alternativeOf(behemoth, Keyword.Emerge.Kind), choosing = listOf(giant), paying = listOf("Island", "Island", "Island"))
        resolveAll()
        expect { behemoth hasKeyword Keyword.Hexproof }
        bob.casts(shock)
        assertEquals(setOf("alice", "bob"), offeredTargets("alice", "bob", behemoth))
        targets("alice")
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        passPriority()
        alice.casts(pump, target = behemoth)
        resolveAll()
        expect {
            alice.life shouldBe 18
            behemoth.power shouldBe 6
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect { behemoth lacksKeyword Keyword.Hexproof }
        passPriority()
        bob.casts(shock, target = behemoth)
        resolveAll()
        expect { behemoth.view.obj?.damage shouldBe 2 }
    }

    // CR 601.2i, 603.3: in Bob's upkeep the ability taps his lands before the Fiend resolves; the sacrificed creature is gone (CR 601.2h)
    @Test
    fun theFiendTapsUpToFourPermanentsOfAnyPlayers() = scenario(players = 3) {
        turn(active = bob, step = TurnStep.Upkeep)
        alice.battlefield("Island", "Island", "Island", "Island", ogre)
        alice.hand(fiend)
        bob.battlefield("Swamp", "Mountain", bear)
        carol.battlefield(boar, mouse)
        passPriority()
        passPriority()
        emerges(fiend, ogre)
        assertEquals(4, decision<Decision.Targets>().max)
        // The four Islands and the other players' five permanents
        assertEquals(9, decision<Decision.Targets>().options.size)
        targets("Swamp", "Mountain", bear, boar)
        allPass()
        expect {
            stack.names shouldBe listOf(fiend)
            "Swamp".tapped shouldBe true
            "Mountain".tapped shouldBe true
            bear.tapped shouldBe true
            boar.tapped shouldBe true
            mouse.tapped shouldBe false
        }
    }

    // CR 115.6: no targets at all
    @Test
    fun theFiendMayTapNothing() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", ogre)
        alice.hand(fiend)
        bob.battlefield(bear)
        emerges(fiend, ogre)
        targets()
        resolveAll()
        expect {
            alice.battlefield has fiend
            bear.tapped shouldBe false
        }
    }

    // CR 202.3a: a token without a mana cost has mana value 0, so the whole {6}{G} is paid; the Insects come before the spell resolves
    @Test
    fun aTokenReducesTheEmergeCostByNothing() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(rabbitCall, brood)
        alice.castsWithoutCosts(rabbitCall)
        resolveAll()
        val rabbit = "Rabbit Token"
        assertEquals(1, tokens(rabbit).size)
        emerges(brood, rabbit)
        allPass()
        assertEquals(0, tokens(rabbit).size)
        assertEquals(2, tokens("Insect Token").size)
        expect {
            stack.names shouldBe listOf(brood)
            "Forest".tapped shouldBe true
        }
    }

    // CR 202.3a: six Forests aren't enough with the token
    @Test
    fun aTokenAndSixForestsArentEnough() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(rabbitCall, brood)
        alice.castsWithoutCosts(rabbitCall)
        resolveAll()
        assertEquals(false, canCast(brood))
    }

    // CR 400.3: on top of its owner's library, whoever cast the spell; 603.5: chosen as the ability resolves
    @Test
    fun theLurkerPutsAPermanentOnItsOwnersLibrary() = scenario(players = 3) {
        alice.battlefield("Forest", "Island", "Swamp", boar)
        alice.library("Plains")
        alice.hand(lurker)
        bob.battlefield(bear)
        bob.library("Plains")
        carol.battlefield("Mountain", idol)
        carol.library("Plains")
        emerges(lurker, boar)
        // Nonland, on the battlefield: not the Lurker on the Stack, the sacrificed Boar or a land
        assertEquals(setOf(bear, idol), offeredTargets(bear, idol, boar, lurker, "Mountain"))
        targets(idol)
        allPass()
        may(true)
        expect {
            carol.library.names shouldBe listOf(idol, "Plains")
            alice.library.size shouldBe 1
            bob.library.size shouldBe 1
            stack.names shouldBe listOf(lurker)
        }
    }

    // CR 603.5
    @Test
    fun theLurkerMayLeaveIt() = scenario {
        alice.battlefield("Forest", "Island", "Swamp", boar)
        alice.hand(lurker)
        bob.battlefield(bear, idol)
        emerges(lurker, boar)
        targets(idol)
        allPass()
        may(false)
        resolveAll()
        expect {
            bob.battlefield has idol
            alice.battlefield has lurker
        }
    }

    // CR 202.3b: a back face has its front face's mana value, 4, so {3}{G} is left of {7}{G}
    @Test
    fun aTransformedCreatureReducesByItsFrontFacesManaValue() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", orchardist)
        backFaceUp(orchardist)
        alice.hand(travesty)
        bob.battlefield(idol, charm, bear)
        expect { orchardist.power shouldBe 4 }
        emerges(travesty, orchardist)
        assertEquals(setOf(idol, charm), offeredTargets(idol, charm, bear))
        targets(charm)
        allPass()
        may(true)
        expect {
            bob.graveyard has charm
            bob.battlefield has idol
            stack.names shouldBe listOf(travesty)
        }
    }

    // CR 603.3d: without a legal target the ability is removed from the Stack, and the spell resolves
    @Test
    fun theTravestyWithoutATarget() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", giant)
        alice.hand(travesty)
        bob.battlefield(bear)
        emerges(travesty, giant)
        assertNull(pending)
        expect { stack.names shouldBe listOf(travesty) }
        resolveAll()
        expect { alice.battlefield has travesty }
    }

    // CR 603.2: it triggers cast for its mana cost too; 117.3b: the instant is back in hand while the Scuttler is still on the Stack
    @Test
    fun theScuttlersInstantCanBeCastBeforeItResolves() = scenario {
        alice.battlefield(*Array(8) { "Island" }, "Mountain")
        alice.graveyard(shock, ponder, bear)
        alice.hand(scuttler)
        bob.graveyard(pump)
        alice.casts(scuttler, paying = List(8) { "Island" })
        assertEquals(setOf(target(shock), target(ponder)), decision<Decision.Targets>().options.toSet())
        targets(shock)
        allPass()
        may(true)
        alice.casts(shock, target = "bob")
        expect { stack.names.toSet() shouldBe setOf(shock, scuttler) }
        resolveAll()
        expect {
            bob.life shouldBe 18
            alice.graveyard has ponder
            alice.battlefield has scuttler
        }
    }

    // CR 601.2f: the increase comes before the reduction: {5}{U} and {1} more, less 8, is {U}
    @Test
    fun aTollIsReducedByTheSacrificeToo() = scenario {
        alice.battlefield("Island", maw)
        alice.library("Forest", "Plains")
        alice.hand(gryff)
        bob.battlefield(toll)
        emerges(gryff, maw)
        allPass()
        expect {
            alice.hand.names shouldBe listOf("Forest")
            stack.names shouldBe listOf(gryff)
        }
        resolveAll()
        expect { alice.battlefield has gryff }
    }
}
