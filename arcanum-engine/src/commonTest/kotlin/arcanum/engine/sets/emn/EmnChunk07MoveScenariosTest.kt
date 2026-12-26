package arcanum.engine.sets.emn

import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb.bear
import arcanum.engine.sets.blb.Blb.boar
import arcanum.engine.sets.blb.Blb.heal
import arcanum.engine.sets.blb.Blb.idol
import arcanum.engine.sets.blb.Blb.mouse
import arcanum.engine.sets.blb.Blb.ogre
import arcanum.engine.sets.blb.Blb.ponder
import arcanum.engine.sets.blb.Blb.rabbitCall
import arcanum.engine.sets.blb.Blb.shock
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * EMN chunk 07 in play: cards returned from the graveyard as a spell is cast or a creature enters, then melded; a delayed return with a counter;
 * each opponent's first spell of the turn; and spells exiled or returned from the Stack.
 */
class EmnChunk07MoveScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private val briseida = face("Briseida, Voice of the Deep", null, "Legendary Creature — Eldrazi Angel", """
        Flying, first strike, vigilance, lifelink
        Your opponents can't cast spells with mana value 3 or less.
    """.trimIndent(), "9/10", null, null)
    private val brunhild = Cards.inventFaces("Meld:Gerda, the Riven Edge",
        face("Brunhild of the Waning Light", "{5}{W}{W}", "Legendary Creature — Angel Horror", """
            When you cast this spell, you may return target Angel or Human creature card from your graveyard to the battlefield.
            Flying, vigilance
            (Melds with Gerda, the Riven Edge.)
        """.trimIndent(), "5/7", null, null), briseida)
    private val gerda = Cards.inventFaces("Meld:Brunhild of the Waning Light",
        face("Gerda, the Riven Edge", "{2}{W}{W}", "Legendary Creature — Angel Horror", """
            Flying, first strike, lifelink
            At the beginning of your end step, if you both own and control Gerda and a creature named Brunhild of the Waning Light, exile them, then meld them into Briseida, Voice of the Deep.
        """.trimIndent(), "4/3", null, null), briseida)
    private val throng = face("Skittering Throng", null, "Creature — Eldrazi Horror", """
        Haste
        Menace (This creature can't be blocked except by two or more creatures.)
        When this creature enters, other creatures you control get +1/+0 and gain menace until end of turn.
    """.trimIndent(), "5/6", null, null)
    private val gleaners = Cards.inventFaces("Meld:Vault Mice",
        face("Gleaners at Midnight", "{4}{B}", "Creature — Human Rogue", """
            When this creature enters, you may return target creature card with mana value 3 or less from your graveyard to your hand.
            (Melds with Vault Mice.)
        """.trimIndent(), "3/3", null, null), throng)
    private val vaultMice = Cards.inventFaces("Meld:Gleaners at Midnight",
        face("Vault Mice", "{1}{B}", "Creature — Rat",
            "At the beginning of combat on your turn, if you both own and control this creature and a creature named Gleaners at Midnight, exile them, then meld them into Skittering Throng.",
            "2/1", null, null), throng)
    private val villager = Cards.invent("Penitent Villager", "{W}", "Creature — Human", "", "1/1")
    private val cherub = Cards.invent("Waning Cherub", "{1}{W}", "Creature — Angel", "Flying", "1/1")
    private val hostsVerdict = Cards.invent("Verdict of the Host", "{2}{W}", "Kindred Sorcery — Angel", "You gain 4 life.")

    private val roadBack = Cards.invent("Winding Road Back", "{1}{W}", "Instant",
        "Exile target creature. At the beginning of the next end step, return that card to the battlefield under its owner's control with a +1/+1 counter on it.")
    private val husk = Cards.invent("Fallow Husk", "{1}", "Artifact Creature — Construct", "", "0/0")
    private val expanse = Cards.invent("Dreamer's Expanse", "{5}{U}{U}", "Enchantment",
        "Whenever an opponent casts their first spell each turn, that player exiles the top card of their library. If it's a nonland card, you may cast it without paying its mana cost.")
    private val tatters = Cards.invent("Tatters of Reason", "{2}{R}", "Sorcery",
        "Return up to one target instant card and up to one target sorcery card from your graveyard to your hand, then discard a card. Exile Tatters of Reason.")
    private val sweeping = Cards.invent("Lichgate Sweeping", "{W}", "Instant", "Exile target card from a graveyard.")

    private val swallower = Cards.invent("Spell Swallower", "{1}{W}{U}", "Creature — Spirit", """
        Flash
        Flying
        When this creature enters, exile target spell with mana value 4 or less.
        When this creature leaves the battlefield, the exiled card's owner may cast that card without paying its mana cost.
    """, "2/3")
    private val altar = Cards.invent("Driftbone Altar", "{1}", "Artifact", "Sacrifice a creature: You gain 1 life.")
    private val flurry = Cards.invent("Cinder Flurry", "{X}{R}", "Instant", "Cinder Flurry deals X damage to any target.")

    private val restoration = Cards.invent("Verdant Restoration", "{3}{G}", "Sorcery", "Return all land cards from your graveyard to the battlefield tapped.")
    private val pool = Cards.invent("Gloamwater Pool", null, "Land", """
        As this land enters, you may pay 2 life. If you don't, it enters tapped.
        {T}: Add {U}.
    """)
    private val rootmarch = Cards.inventFaces("ModalDoubleFaced",
        face("Rootmarch Guide", "{2}{G}", "Creature — Elf Scout", "", "2/2", null, null),
        face("Rootmarch Trail", null, "Land", "{T}: Add {G}.", null, null, null))
    private val chorister = Cards.invent("Loam Chorister", "{G}", "Creature — Elf Druid", "Whenever a land you control enters, you gain 1 life.", "1/1")
    private val procession = Cards.invent("Harvest Procession", "{1}{G}", "Enchantment", "Whenever one or more lands you control enter, you gain 10 life.")

    private val unmake = Cards.invent("Unmake the Moment", "{1}{U}", "Instant", "Return target spell or creature to its owner's hand.")
    private val surety = Cards.invent("Surety of Stone", "{1}{R}", "Instant", """
        This spell can't be countered.
        Surety of Stone deals 3 damage to any target.
    """)
    private val spite = Cards.invent("Rekindled Spite", "{1}{R}", "Instant", """
        Rekindled Spite deals 2 damage to any target.
        Flashback {R} (You may cast this card from your graveyard for its flashback cost. Then exile it.)
    """)
    private val whisper = Cards.invent("Twinned Whisper", "{U}", "Instant", "Copy target instant or sorcery spell.")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }

    /** Exactly the ones [among] these the open target decision offers; fails when it offers any other. */
    private fun Scenario.offeredTargets(vararg among: String): Set<String> {
        val options = decision<Decision.Targets>().options
        val named = among.filter { target(it) in options }.toSet()
        assertEquals(named.size, options.size, "Other targets offered as well: $options")
        return named
    }

    private fun Scenario.faceName(name: String): String? = view()[card(name)]?.characteristics?.name

    private fun Scenario.canCast(player: ScenarioPlayer, name: String): Boolean =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().any { it.card == card(name) }

    // ---- Meld halves

    // CR 601.2i, 603.3 (the ability resolves before the spell), 713.5a (in the graveyard only the front face), 701.42a: the returned half melds with
    // the spell's permanent in the same turn's end step
    @Test
    fun brunhildReturnsGerdaAndTheyMeldThatTurn() = scenario(players = 3) {
        alice.battlefield(*lands("Plains", 7))
        alice.hand(brunhild)
        alice.graveyard(gerda, villager, bear, hostsVerdict)
        bob.graveyard(cherub)
        alice.casts(brunhild)
        assertEquals(setOf(gerda, villager), offeredTargets(gerda, villager, bear, hostsVerdict, cherub))
        targets(gerda)
        allPass()
        may(true)
        expect {
            alice.battlefield.size shouldBe 8
            stack.size shouldBe 1
        }
        assertEquals("Gerda, the Riven Edge", faceName(gerda))
        resolveAll()
        expect { alice.battlefield.size shouldBe 9 }
        advanceTo(TurnStep.End)
        resolveAll()
        assertEquals("Briseida, Voice of the Deep", faceName(gerda))
        expect {
            alice.battlefield.size shouldBe 8
            "Briseida, Voice of the Deep".power shouldBe 9
        }
    }

    // CR 202.3 (mana value 3 or less in your graveyard), 603.5 ("may" is chosen on resolution)
    @Test
    fun theGleanersMayLeaveTheCreatureCard() = scenario {
        alice.battlefield(*lands("Swamp", 5))
        alice.hand(gleaners)
        alice.graveyard(bear, ogre, boar, shock)
        bob.graveyard(mouse)
        alice.casts(gleaners)
        allPass()
        assertEquals(setOf(bear, ogre), offeredTargets(bear, ogre, boar, shock, mouse))
        targets(ogre)
        allPass()
        may(false)
        expect {
            alice.graveyard has ogre
            alice.hand.size shouldBe 0
        }
    }

    // CR 701.42a, 713.6, 603.6a (melding is entering), 702.10b (haste), 702.111b: it can attack at once, and the others need two blockers each
    @Test
    fun theThrongGivesTheOthersMenaceInTheCombatItIsMelded() = scenario {
        alice.battlefield(gleaners, vaultMice, mouse)
        bob.battlefield(bear, ogre)
        advanceTo(TurnStep.BeginningOfCombat)
        resolveAll()
        assertEquals("Skittering Throng", faceName(vaultMice))
        expect {
            alice.battlefield.size shouldBe 2
            "Skittering Throng".power shouldBe 5
            mouse.power shouldBe 2
            mouse.toughness shouldBe 1
            mouse hasKeyword Keyword.Menace.kind
            bear.power shouldBe 2
            bear lacksKeyword Keyword.Menace.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks("Skittering Throng", mouse)
        allPass()
        assertFailsWith<IllegalArgumentException> { bob.blocks(bear to mouse) }
        bob.blocks(bear to mouse, ogre to mouse)
        allPass()
        if (pending is Decision.Divide) divideAsSuggested()
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 15 }
    }

    // ---- The delayed return

    // CR 603.7a, 400.3, 110.2: under its owner's control though Alice controlled it; 122.6, 704.5f: it enters with the counter, so a 0/0 lives
    @Test
    fun theyComeBackToTheirOwnersWithACounter() = scenario(players = 3) {
        alice.battlefield(*lands("Plains", 4))
        alice.battlefield(husk, counters = listOf(p1p1 to 3))
        alice.hand(roadBack, roadBack)
        bob.battlefield(ogre)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(ogre), duration = Duration.Indefinitely)
        alice.casts(roadBack, target = ogre)
        resolveAll()
        alice.casts(roadBack, target = husk)
        resolveAll()
        expect {
            bob.exile has ogre
            alice.exile has husk
        }
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            bob.battlefield has ogre
            ogre.counters(p1p1) shouldBe 1
            ogre.power shouldBe 4
            alice.battlefield has husk
            husk.counters(p1p1) shouldBe 1
            husk.toughness shouldBe 1
        }
    }

    // CR 513.2: exiled during the end step, it waits for the next turn's
    @Test
    fun exiledInTheEndStepItReturnsInTheNextTurns() = scenario {
        alice.battlefield("Plains", "Plains", bear)
        alice.hand(roadBack)
        bob.library("Island", "Island")
        advanceTo(TurnStep.End)
        alice.casts(roadBack, target = bear)
        resolveAll()
        expect { alice.exile has bear }
        advanceTo(TurnStep.PostcombatMain, turn = 2)
        expect { alice.exile has bear }
        advanceTo(TurnStep.End, turn = 2)
        resolveAll()
        expect {
            alice.battlefield has bear
            bear.counters(p1p1) shouldBe 1
        }
    }

    // CR 111.7, 111.8: an exiled token doesn't come back
    @Test
    fun anExiledTokenStaysGone() = scenario {
        alice.battlefield(*lands("Plains", 3))
        alice.hand(rabbitCall, roadBack)
        alice.casts(rabbitCall)
        resolveAll()
        assertEquals(1, tokens("Rabbit Token").size)
        alice.casts(roadBack, target = "Rabbit Token")
        resolveAll()
        advanceTo(TurnStep.End)
        resolveAll()
        assertEquals(0, tokens("Rabbit Token").size)
    }

    // ---- Each opponent's first spell of the turn

    // CR 603.2: each opponent's own first spell triggers it, their second and your own don't; 608.2g: a creature is cast as the ability resolves,
    // on another player's turn, for no mana (118.9); a land card stays in exile
    @Test
    fun everyOpponentsFirstSpellFeedsTheExpanse() = scenario(players = 3) {
        alice.battlefield(expanse)
        bob.battlefield("Plains", "Plains")
        bob.hand(heal, heal)
        bob.library(boar, "Island")
        carol.battlefield("Plains")
        carol.hand(heal)
        carol.library("Forest", "Swamp")
        turn(number = 2, active = bob)
        bob.casts(heal)
        expect { stack.size shouldBe 2 }
        allPass()
        assertEquals(alice.id, decision<Decision.May>().player)
        may(true)
        expect {
            // the Boar above Bob's spell; Alice's own first spell triggers nothing
            stack.size shouldBe 2
            bob.life shouldBe 20
        }
        resolveAll()
        expect {
            alice.battlefield has boar
            bob.life shouldBe 22
        }
        bob.casts(heal)
        expect { stack.size shouldBe 1 }
        resolveAll()
        bob.passes()
        carol.casts(heal)
        expect { stack.size shouldBe 2 }
        resolveAll()
        assertNull(pending)
        expect {
            carol.exile has "Forest"
            carol.library.size shouldBe 1
            bob.library.size shouldBe 1
            carol.life shouldBe 22
        }
    }

    // CR 603.2: a first spell cast before the Expanse was there was the first; the next turn has its own; not cast as the ability resolves, the card
    // stays exiled (608.2g)
    @Test
    fun aFirstSpellBeforeTheExpanseCounts() = scenario(players = 3) {
        alice.battlefield(*lands("Island", 7))
        alice.battlefield("Mountain")
        alice.hand(expanse)
        bob.battlefield(*lands("Plains", 3))
        bob.hand(heal, heal, heal)
        bob.library(shock, "Swamp", "Swamp")
        carol.battlefield("Plains")
        carol.hand(heal)
        carol.library("Forest", "Swamp")
        alice.passes()
        bob.casts(heal)
        resolveAll()
        alice.casts(expanse, paying = lands("Island", 7).toList())
        resolveAll()
        alice.passes()
        bob.casts(heal)
        expect { stack.size shouldBe 1 }
        resolveAll()
        alice.passes()
        bob.passes()
        carol.casts(heal)
        expect { stack.size shouldBe 2 }
        resolveAll()
        expect { carol.exile has "Forest" }
        advanceTo(TurnStep.Upkeep, turn = 2)
        bob.casts(heal)
        allPass()
        may(false)
        resolveAll()
        expect {
            bob.exile has shock
            bob.life shouldBe 26
        }
        bob.passes()
        carol.passes()
        assertTrue(!canCast(alice, shock), "The chance to cast it passed with the ability")
    }

    // ---- Tatters of Reason

    // CR 608.2c: the discard comes after the return, so a returned card may be discarded; the spell exiles itself
    @Test
    fun tattersReturnsOneOfEachThenDiscards() = scenario {
        alice.battlefield(*lands("Mountain", 3))
        alice.hand(tatters, idol)
        alice.graveyard(shock, ponder, bear)
        bob.graveyard(heal)
        alice.casts(tatters, targets = listOf(shock, ponder))
        resolveAll()
        assertEquals(3, decision<Decision.ChooseObjects>().options.size)
        alice.chooses(shock)
        resolveAll()
        expect {
            alice.hand has ponder
            alice.hand has idol
            alice.graveyard has shock
            alice.graveyard has bear
            alice.exile has tatters
        }
    }

    // CR 115.6: with no targets chosen it still resolves: a card is discarded and it is exiled
    @Test
    fun tattersWithoutTargetsStillDiscards() = scenario {
        alice.battlefield(*lands("Mountain", 3))
        alice.hand(tatters, idol, mouse)
        alice.casts(tatters)
        playOut(idol)
        expect {
            alice.hand has mouse
            alice.graveyard has idol
            alice.exile has tatters
        }
    }

    // CR 608.2b: its only target gone, it doesn't resolve: nothing is discarded and it goes to the graveyard
    @Test
    fun tattersWithoutItsOnlyTargetDoesNothing() = scenario {
        alice.battlefield(*lands("Mountain", 3))
        alice.hand(tatters, idol)
        alice.graveyard(ponder)
        bob.battlefield("Plains")
        bob.hand(sweeping)
        alice.casts(tatters)
        while (pending is Decision.Targets) {
            if (target(ponder) in decision<Decision.Targets>().options) targets(ponder) else targets()
        }
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        alice.passes()
        bob.casts(sweeping, target = ponder)
        resolveAll()
        expect {
            alice.exile has ponder
            alice.hand has idol
            alice.graveyard has tatters
        }
    }

    // ---- Spell Swallower

    // CR 607.2a, 603.10a: it left before its first ability resolved, so when it left there was no exiled card; the spell exiled afterwards stays there
    @Test
    fun aSwallowerGoneTooSoonKeepsTheSpellForGood() = scenario {
        alice.battlefield("Plains", "Island", "Island", altar)
        alice.hand(swallower)
        bob.battlefield("Mountain")
        bob.hand(shock)
        turn(number = 2, active = bob)
        bob.casts(shock, target = "alice")
        bob.passes()
        alice.casts(swallower)
        allPass()
        targetsIfAsked(shock)
        bob.passes()
        alice.activates(altar, choosing = listOf(swallower))
        resolveAll()
        assertNull(pending)
        expect {
            alice.life shouldBe 21
            bob.exile has shock
            alice.graveyard has swallower
        }
        assertTrue(!canCast(bob, shock))
    }

    // CR 607.2a: each Swallower's second ability refers only to the card its own first ability exiled
    @Test
    fun eachSwallowerGivesBackItsOwnSpell() = scenario {
        alice.battlefield("Plains", "Plains", *lands("Island", 4), altar)
        alice.hand(swallower, swallower)
        bob.battlefield("Plains", "Mountain")
        bob.hand(heal, shock)
        turn(number = 2, active = bob)
        bob.casts(heal)
        bob.passes()
        alice.casts(swallower)
        allPass()
        targetsIfAsked(heal)
        resolveAll()
        val first = card(swallower, zone = Zone.Battlefield)
        bob.casts(shock, target = "alice")
        bob.passes()
        alice.casts(swallower)
        allPass()
        targetsIfAsked(shock)
        resolveAll()
        expect {
            bob.exile has heal
            bob.exile has shock
        }
        bob.passes()
        alice.activates(altar)
        answer(Answer.Objects(listOf(first)))
        resolveAll()
        assertEquals(bob.id, decision<Decision.May>().player)
        may(true)
        resolveAll()
        expect {
            bob.life shouldBe 22
            alice.life shouldBe 21
            bob.graveyard has heal
            bob.exile has shock
        }
    }

    // CR 108.3: the owner of the exiled card casts it, though Alice had cast it as a spell of hers
    @Test
    fun theOwnerCastsASpellAnotherPlayerCast() = scenario(players = 3) {
        alice.battlefield(expanse)
        bob.battlefield(*lands("Plains", 2), "Island", "Island", altar)
        bob.hand(heal, swallower)
        bob.library(boar, "Island")
        turn(number = 2, active = bob)
        bob.casts(heal, paying = listOf("Plains"))
        allPass()
        may(true)
        bob.casts(swallower)
        allPass()
        assertEquals(setOf(heal, boar), offeredTargets(heal, boar))
        targets(boar)
        resolveAll()
        expect { bob.exile has boar }
        bob.activates(altar, choosing = listOf(swallower))
        resolveAll()
        assertEquals(bob.id, decision<Decision.May>().player)
        may(true)
        resolveAll()
        expect { bob.battlefield has boar }
    }

    // CR 202.3e: on the Stack X is what was chosen: with X = 3 the spell's mana value is 4, with X = 4 it is 5 and can't be exiled;
    // 107.3b: cast again without paying its mana cost, X is 0
    @Test
    fun aSwallowedXSpellComesBackWithXZero() = scenario {
        alice.battlefield("Plains", "Island", "Island", altar)
        alice.hand(swallower)
        bob.battlefield(*lands("Mountain", 5))
        bob.hand(flurry)
        turn(number = 2, active = bob)
        bob.casts(flurry, x = 3, target = "alice")
        bob.passes()
        alice.casts(swallower)
        allPass()
        targetsIfAsked(flurry)
        resolveAll()
        expect { bob.exile has flurry }
        bob.passes()
        alice.activates(altar, choosing = listOf(swallower))
        resolveAll()
        may(true)
        targetsIfAsked("alice")
        resolveAll()
        expect {
            alice.life shouldBe 21
            bob.graveyard has flurry
        }
    }

    // CR 202.3e, 603.3d: no legal target, so the ability leaves the Stack
    @Test
    fun aBiggerXSpellIsNotSwallowed() = scenario {
        alice.battlefield("Plains", "Island", "Island")
        alice.hand(swallower)
        bob.battlefield(*lands("Mountain", 5))
        bob.hand(flurry)
        turn(number = 2, active = bob)
        bob.casts(flurry, x = 4, target = "alice")
        bob.passes()
        alice.casts(swallower)
        allPass()
        assertNull(pending)
        resolveAll()
        expect {
            alice.life shouldBe 16
            bob.graveyard has flurry
        }
    }

    // ---- Verdant Restoration

    // CR 712.6a: in the graveyard Rootmarch Guide is no land card; 110.5b: tapped even with the 2 life paid;
    // 603.2c: each land entered, and they entered at once
    @Test
    fun allYourLandCardsReturnTappedAtOnce() = scenario {
        alice.battlefield(*lands("Forest", 4), chorister, procession)
        alice.hand(restoration)
        alice.graveyard("Swamp", "Mountain", pool, rootmarch, bear)
        bob.graveyard("Island")
        alice.casts(restoration)
        allPass()
        answer(Answer.YesNo(true))
        resolveAll()
        expect {
            "Swamp".tapped shouldBe true
            "Mountain".tapped shouldBe true
            pool.tapped shouldBe true
            alice.battlefield.size shouldBe 9
            alice.graveyard.size shouldBe 3
            bob.graveyard has "Island"
            alice.life shouldBe 31
        }
    }

    // ---- Unmake the Moment

    // CR 701.6a: returning a spell isn't countering it, so one that can't be countered is returned too; 400.3: to its owner's hand
    @Test
    fun anUncounterableSpellIsReturned() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(unmake)
        bob.battlefield("Mountain", "Mountain")
        bob.hand(surety)
        turn(number = 2, active = bob)
        bob.casts(surety, target = "alice")
        bob.passes()
        alice.casts(unmake, target = surety)
        resolveAll()
        expect {
            bob.hand has surety
            alice.life shouldBe 20
        }
    }

    // CR 400.3: a creature Alice controls but Bob owns goes to Bob's hand
    @Test
    fun aBorrowedCreatureGoesToItsOwner() = scenario(players = 3) {
        alice.battlefield("Island", "Island")
        alice.hand(unmake)
        bob.battlefield(ogre)
        carol.battlefield(idol)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(ogre), duration = Duration.Indefinitely)
        alice.casts(unmake)
        targetsIfAsked(ogre)
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        expect {
            bob.hand has ogre
            alice.graveyard has unmake
        }
    }

    // CR 702.34a: a spell cast with flashback is exiled instead of going to its owner's hand
    @Test
    fun aFlashedBackSpellIsExiledInstead() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(unmake)
        bob.battlefield("Mountain")
        bob.graveyard(spite)
        turn(number = 2, active = bob)
        bob.casts(spite, target = "alice")
        bob.passes()
        alice.casts(unmake, target = spite)
        resolveAll()
        expect {
            bob.exile has spite
            bob.hand.size shouldBe 0
            alice.life shouldBe 20
        }
    }

    // CR 707.10a, 704.5e: a returned copy ceases to exist; the original resolves
    @Test
    fun aReturnedCopyCeasesToExist() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(unmake)
        bob.battlefield("Mountain", "Island")
        bob.hand(shock, whisper)
        turn(number = 2, active = bob)
        bob.casts(shock, target = "alice")
        bob.casts(whisper, target = shock)
        allPass()
        val copy = state.stack.last()
        bob.passes()
        alice.casts(unmake)
        answer(Answer.Targets(listOf(TargetRef.Object(copy))))
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        expect {
            alice.life shouldBe 18
            bob.hand.size shouldBe 0
            bob.graveyard has shock
        }
    }

    // CR 707.10a, 704.5e: an exiled copy of a spell ceases to exist, so nobody may cast it when the Swallower leaves
    @Test
    fun aSwallowedCopyIsGone() = scenario {
        alice.battlefield("Plains", "Island", "Island", altar)
        alice.hand(swallower)
        bob.battlefield("Mountain", "Island")
        bob.hand(shock, whisper)
        turn(number = 2, active = bob)
        bob.casts(shock, target = "alice")
        bob.casts(whisper, target = shock)
        allPass()
        val copy = state.stack.last()
        bob.passes()
        alice.casts(swallower)
        allPass()
        answer(Answer.Targets(listOf(TargetRef.Object(copy))))
        resolveAll()
        expect {
            alice.life shouldBe 18
            bob.exile.size shouldBe 0
        }
        bob.passes()
        alice.activates(altar, choosing = listOf(swallower))
        resolveAll()
        assertNull(pending)
        expect { alice.life shouldBe 19 }
    }

    // CR 707.10a: a copy of a spell that exiles itself as it resolves does all it says once and is gone
    @Test
    fun aCopyThatExilesItselfResolvesOnce() = scenario {
        val mending = Cards.invent("Fraying Mending", "{W}", "Instant", "You gain 3 life. Exile Fraying Mending.")
        alice.battlefield("Plains", "Island")
        alice.hand(mending, whisper)
        alice.casts(mending)
        alice.casts(whisper, target = mending)
        resolveAll()
        expect {
            alice.life shouldBe 26
            alice.exile has mending
            alice.exile.size shouldBe 1
        }
    }
}
