package arcanum.engine.sets.reaudit7

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Layout
import arcanum.api.ManaPaymentWay
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.mutate.Mutate
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.fin.backFaceUp
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.view.AbilityOrigin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 7 batch 23 (push 2026-12-22): searching (CR 701.23), a shuffle while surveilling (701.24g),
 * transforming and transformed permanents (701.27) and one object paying twice (701.26a). Each scenario fails before its fix unless its
 * comment says otherwise. The cards are invented, with real cards' wordings.
 */
class Reaudit7CrFixes23ScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val watcher = Cards.invent("Archive Watcher C23", "{2}{U}", "Creature — Owl",
        "Whenever an opponent searches their library, put a +1/+1 counter on this creature and draw a card.", "1/1")
    private val twoLands = Cards.invent("Grove Survey C23", "{2}", "Sorcery",
        "Search your library for a basic Forest card and a basic Plains card, reveal those cards, put them into your hand, then shuffle.")
    private val threeColors = Cards.invent("Threefold Burial C23", "{2}", "Sorcery",
        "Search your library for a black card, a green card, and a blue card. Put those cards into your graveyard, then shuffle.")
    private val twice = Cards.invent("Second Look C23", "{2}", "Sorcery", """
        Search your library for a basic land card, reveal it, put it into your hand, then shuffle.
        Search your library for a basic land card, reveal it, put it into your hand, then shuffle.
    """)
    private val claim = Cards.invent("Rival's Claim C23", "{3}{U}{U}", "Sorcery",
        "Search target opponent's library for a creature card and put that card onto the battlefield under your control. Then that player shuffles.")
    private val bear = Cards.invent("Bramble Bear C23", "{1}{G}", "Creature — Bear", "", "2/2")
    private val gravewing = Cards.invent("Gravewing Bat C23", "{B}", "Creature — Bat", "", "1/1")
    private val minnow = Cards.invent("Tidepool Minnow C23", "{U}", "Creature — Fish", "", "1/1")

    private fun Scenario.libraries() = players.forEach { it.library("Island", "Island", "Island", "Island", "Island", "Island") }
    private fun Scenario.faceOf(name: String) = state.objOrThrow(card(name)).face

    // ---- 1. Several searches of a library before it is shuffled are one search (CR 701.23h)

    // CR 701.23h: a Forest and a Plains card found in one search: every opponent's watcher triggers once, the searcher's own not at all
    @Test
    fun aSearchForTwoCardsIsOneSearch() = scenario(players = 3) {
        libraries()
        alice.battlefield(watcher)
        carol.battlefield(watcher)
        bob.library("Forest", "Plains", "Island")
        bob.hand(twoLands)
        bob.castsWithoutCosts(twoLands)
        playOut("Forest", "Plains")
        expect {
            bob.hand has "Forest"
            bob.hand has "Plains"
            card(watcher, 0).counters(p1p1) shouldBe 1
            card(watcher, 1).counters(p1p1) shouldBe 1
            alice.hand.size shouldBe 1
            carol.hand.size shouldBe 1
        }
    }

    // CR 701.23h: three cards of three descriptions are still one search
    @Test
    fun aSearchForThreeColorsIsOneSearch() = scenario {
        libraries()
        alice.battlefield(watcher)
        bob.library(gravewing, bear, minnow, "Island")
        bob.hand(threeColors)
        bob.castsWithoutCosts(threeColors)
        playOut(gravewing, bear, minnow)
        expect {
            bob.graveyard has gravewing
            bob.graveyard has bear
            bob.graveyard has minnow
            watcher.counters(p1p1) shouldBe 1
            alice.hand.size shouldBe 1
        }
    }

    // CR 701.23h: only until the library is shuffled: a search after that is another one (not a failure before the fix)
    @Test
    fun aSearchAfterTheShuffleIsAnotherSearch() = scenario {
        libraries()
        alice.battlefield(watcher)
        bob.library("Forest", "Plains", "Swamp")
        bob.hand(twice)
        bob.castsWithoutCosts(twice)
        playOut("Forest", "Plains")
        expect {
            bob.hand.size shouldBe 2
            watcher.counters(p1p1) shouldBe 2
        }
    }

    // ---- 2. "searches their library": their own (CR 701.23a)

    // CR 701.23a: Bob searches Alice's library, then Carol's: neither is his own, so no watcher of Alice's triggers; his own does
    @Test
    fun searchingAnotherPlayersLibraryIsntSearchingYourOwn() = scenario(players = 3) {
        libraries()
        alice.battlefield(watcher)
        alice.library(bear, "Island")
        carol.library(minnow, "Island")
        bob.library("Forest", "Plains", "Island")
        bob.hand(claim, claim, twoLands)
        bob.castsWithoutCosts(claim, target = "alice")
        playOut(bear)
        bob.castsWithoutCosts(claim, target = "carol")
        playOut(minnow)
        expect {
            bob.battlefield has bear
            bob.battlefield has minnow
            watcher.counters(p1p1) shouldBe 0
            alice.hand.size shouldBe 0
        }
        bob.castsWithoutCosts(twoLands)
        playOut("Forest", "Plains")
        expect { watcher.counters(p1p1) shouldBe 1 }
    }

    // ---- 3. A matching card in a public zone must be found (CR 701.23b)

    private val recall = Cards.invent("Reclaimer's Call C23", "{2}", "Sorcery",
        "Search your library and/or graveyard for a creature card and put it onto the battlefield. If you search your library this way, shuffle.")

    // CR 701.23b: only the graveyard searched: one of its two creature cards must be found
    @Test
    fun aGraveyardSearchCantFailToFind() = scenario {
        libraries()
        alice.graveyard(bear, minnow)
        alice.hand(recall)
        alice.castsWithoutCosts(recall)
        resolveAll()
        answer(Answer.Option("graveyard"))
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(1, choice.min)
        assertFailsWith<IllegalArgumentException> { alice.chooses() }
        alice.chooses(bear)
        resolveAll()
        expect { alice.battlefield has bear; alice.graveyard has minnow }
    }

    // CR 701.23b: only the library searched: finding nothing is allowed (not a failure before the fix)
    @Test
    fun aLibrarySearchForAQualityMayFindNothing() = scenario {
        alice.library("Island", bear, "Island")
        alice.hand(recall)
        alice.castsWithoutCosts(recall)
        resolveAll()
        answer(Answer.Option("library"))
        assertEquals(0, decision<Decision.ChooseObjects>().min)
        alice.chooses()
        resolveAll()
        expect { alice.battlefield.size shouldBe 0 }
    }

    // CR 701.23b, the rule's own example (Splinter): "all cards": the one in the graveyard must be among those found, those in the library needn't
    @Test
    fun allCardsOfANameIncludeThoseInTheGraveyard() = scenario(players = 3) {
        val zones = listOf(Zone.Graveyard, Zone.Hand, Zone.Library)
        /** "Search target opponent's graveyard, hand, and library for all creature cards and exile them. Then that player shuffles." */
        val splinter = Cards.define("Splintering Verdict C23", CardDefinition(Layout.Normal, listOf(FaceDefinition(
            name = "Splintering Verdict C23", manaCost = null, types = listOf(CardType.Sorcery),
            abilities = listOf(Ability.Spell(Instructions(
                targets = listOf(arcanum.api.TargetSlot("opponent", arcanum.api.TargetKind.Players(arcanum.api.PlayerFilter.Opponent), Value.Fixed(1), Value.Fixed(1))),
                steps = listOf(
                    Step.Do(Effect.Search(Players.Target("opponent"), ObjectFilter.Type(CardType.Creature), max = Value.Fixed(3), zones = zones, bind = "found",
                        searcher = Players.You)),
                    Step.Do(Effect.Move(Objects.Bound("found"), Destination(Zone.Exile))),
                    Step.Do(Effect.Shuffle(Players.Target("opponent")))))))))))
        carol.graveyard(minnow)
        carol.library(bear, bear, "Island")
        alice.hand(splinter)
        alice.castsWithoutCosts(splinter, target = "carol")
        resolveAll()
        assertEquals(1, decision<Decision.ChooseObjects>().min)
        assertFailsWith<IllegalArgumentException> { alice.chooses(bear, bear) }
        alice.chooses(minnow, bear)
        resolveAll()
        expect { carol.exile has minnow; carol.exile has bear; carol.library has bear }
    }

    // CR 701.23b: "any number of cards": none is a number, in the graveyard too (not a failure before the fix)
    @Test
    fun anyNumberMayBeNoneInAGraveyard() = scenario {
        val purge = Cards.invent("Kindled Purge C23", "{2}{R}", "Sorcery",
            "Search your graveyard and library for any number of red instant and/or sorcery cards, exile them, then shuffle.")
        val spark = Cards.invent("Stray Spark C23", "{R}", "Instant", "Draw a card.")
        libraries()
        alice.graveyard(spark)
        alice.hand(purge)
        alice.castsWithoutCosts(purge)
        resolveAll()
        assertEquals(0, decision<Decision.ChooseObjects>().min)
        alice.chooses()
        resolveAll()
        expect { alice.graveyard has spark }
    }

    // CR 701.23a, b: "graveyard, hand and/or library" zones are chosen, and of the two named cards in the graveyard one is enough
    @Test
    fun namedCardsInChosenZones() = scenario {
        val lens = Cards.invent("Quarry Lens C23", "{1}", "Artifact", "")
        val cap = Cards.invent("Quarry Cap C23", "{2}", "Artifact", "")
        val clerk = Cards.invent("Evidence Clerk C23", "{4}{U}{U}", "Creature — Sphinx Detective",
            "When this creature enters, you may search your graveyard, hand and/or library for a card named Quarry Lens C23 and/or a card named Quarry Cap C23 " +
                "and put them onto the battlefield. If you search your library this way, shuffle.", "4/3")
        alice.graveyard(lens, cap)
        alice.library("Plains", "Island", "Swamp", "Forest")
        val before = state.player(alice.id).library
        alice.hand(clerk)
        alice.castsWithoutCosts(clerk)
        resolveAll()
        answer(Answer.YesNo(true))
        answer(Answer.Option("graveyard"))
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(1 to 2, choice.min to choice.max)
        alice.chooses(lens)
        resolveAll()
        assertEquals(before, state.player(alice.id).library)
        expect { alice.battlefield has lens; alice.graveyard has cap }
    }

    // ---- 4. "up to three cards" is the player's number (CR 701.23d)

    // CR 701.23d, 107.1c: up to three: one is enough; "a card" must be found
    @Test
    fun upToThreeCardsMayBeOne() = scenario {
        val study = Cards.invent("Frantic Study C23", "{3}{R}{R}", "Sorcery",
            "Search your library for up to three cards, put them into your hand, shuffle, then discard three cards at random.")
        val tutor = Cards.invent("Whispered Answer C23", "{1}{B}", "Sorcery", "Search your library for a card, put that card into your hand, then shuffle.")
        alice.library(bear, minnow, "Island", "Forest", "Swamp")
        alice.hand(tutor, study)
        alice.castsWithoutCosts(tutor)
        resolveAll()
        assertEquals(1, decision<Decision.ChooseObjects>().min)
        alice.chooses(minnow)
        resolveAll()
        alice.castsWithoutCosts(study)
        resolveAll()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(0 to 3, choice.min to choice.max)
        alice.chooses(bear)
        resolveAll()
        expect {
            // the found card and the one tutored are both discarded, there being no third
            alice.library.size shouldBe 3
            alice.graveyard has bear
            alice.graveyard has minnow
        }
    }

    // ---- 5. A shuffle at the same time leaves the cards put on top there (CR 701.24g)

    private val titan = Cards.invent("Deepvault Titan C23", "{7}", "Creature — Giant",
        "If Deepvault Titan C23 would be put into a graveyard from anywhere, reveal Deepvault Titan C23 and shuffle it into its owner's library instead.", "8/8")

    // CR 701.24g, 701.25a: the Titan is shuffled into the library as the other two go on top in the chosen order
    @Test
    fun surveilledCardsStayOnTopThroughAShuffle() = scenario(seed = 5) {
        val survey = Cards.invent("Deep Survey C23", "{U}", "Sorcery", "Surveil 3.")
        alice.library(titan, minnow, bear, "Island", "Forest", "Swamp", "Plains", "Mountain", "Island", "Forest", "Swamp", "Plains")
        alice.hand(survey)
        alice.castsWithoutCosts(survey)
        resolveAll()
        alice.chooses(titan)
        alice.chooses(bear, minnow)
        resolveAll()
        expect {
            alice.library.names.take(2) shouldBe listOf(bear, minnow)
            alice.library has titan
            alice.library.size shouldBe 12
            alice.graveyard lacks titan
        }
    }

    // CR 701.24g: the same when the instruction itself puts some on top and the rest into the graveyard
    @Test
    fun cardsPutBackOnTopStayThereThroughAShuffle() = scenario(seed = 5) {
        val probe = Cards.invent("Shelfside Probe C23", "{U}", "Sorcery",
            "Look at the top four cards of your library, then put up to two of them back on top of your library in any order and the rest into your graveyard.")
        alice.library(titan, minnow, bear, "Mountain", "Forest", "Swamp", "Plains", "Swamp", "Island", "Forest", "Swamp", "Plains")
        alice.hand(probe)
        alice.castsWithoutCosts(probe)
        resolveAll()
        alice.chooses(minnow, bear)
        alice.chooses(bear, minnow)
        resolveAll()
        expect {
            alice.library.names.take(2) shouldBe listOf(bear, minnow)
            alice.library has titan
            alice.library.size shouldBe 11
            alice.graveyard has "Mountain"
        }
    }

    // ---- 6. Players searching at once put their cards onto the battlefield at once (CR 701.23i, 101.4)

    // CR 701.23i, 608.2f: Bob's and Carol's lands enter together: one trigger; they decide in turn order before either searches
    @Test
    fun controllersOfDestroyedLandsSearchTogether() = scenario(players = 3) {
        val reform = Cards.invent("Land Reform C23", "{3}{R}", "Creature — Insect",
            "When this creature enters, for each player, destroy up to one nonbasic land that player controls. For each land destroyed this way, " +
                "its controller may search their library for a basic land card, put it onto the battlefield tapped, then shuffle.", "4/4")
        val toll = Cards.invent("Border Toll C23", "{1}{W}", "Enchantment", "Whenever one or more lands enter, you gain 2 life.")
        val crossing = Cards.invent("Guarded Crossing C23", null, "Land", "{T}: Add {C}.")
        val gate = Cards.invent("Weathered Gate C23", null, "Land", "{T}: Add {C}.")
        libraries()
        alice.battlefield(toll)
        bob.battlefield(crossing)
        carol.battlefield(gate)
        bob.library("Forest", bear)
        carol.library("Plains", bear)
        alice.hand(reform)
        alice.castsWithoutCosts(reform)
        resolveAll()
        while (pending is Decision.ChooseObjects) decision<Decision.ChooseObjects>().let { answer(Answer.Objects(it.options.take(1))) }
        assertEquals(bob.id, decision<Decision.May>().player)
        answer(Answer.YesNo(true))
        assertEquals(carol.id, decision<Decision.May>().player)
        answer(Answer.YesNo(true))
        playOut("Forest", "Plains")
        expect {
            bob.battlefield has "Forest"
            carol.battlefield has "Plains"
            "Forest".tapped shouldBe true
            alice.life shouldBe 22
        }
    }

    // CR 701.23h: a search for a green card and a Bear card is for two cards: a green Bear is found once
    @Test
    fun oneCardIsntFoundTwiceInASearch() = scenario {
        libraries()
        val both = Cards.invent("Twin Survey C23", "{2}", "Sorcery",
            "Search your library for a green card and a Bear card, reveal those cards, put them into your hand, then shuffle.")
        bob.library(bear, "Island", "Island")
        bob.hand(both)
        bob.castsWithoutCosts(both)
        resolveAll()
        bob.chooses(bear)
        assertTrue(pending !is Decision.ChooseObjects, "The Bear is found already: $pending")
        resolveAll()
        expect { bob.hand.names shouldBe listOf(bear) }
    }

    // ---- 8, 10. A transformed permanent (CR 701.27h)

    private val appraiser = Cards.invent("Ironvat Appraiser C23", "{1}{B}", "Creature — Phyrexian",
        "This creature gets +1/+0 for each transformed permanent you control.", "0/3")
    private val doctor = Cards.inventFaces("ModalDoubleFaced",
        face("Vell Arden C23", "{U}", "Legendary Creature — Human Scientist Hero", "{2}: Transform this creature. Activate only as a sorcery.", "1/1", null, null),
        face("Vell, Wrath Unbound C23", "{4}{G}", "Legendary Creature — Mutant Berserker Hero", "Trample", "8/8", null, null))
    private val pathway = Cards.inventFaces("ModalDoubleFaced",
        face("Mosslit Pathway C23", null, "Land", "{T}: Add {G}.", null, null, null),
        face("Ashlit Pathway C23", null, "Land", "{T}: Add {R}.", null, null, null))
    private val stalker = Cards.inventFaces("Transform",
        face("Duskhollow Stalker C23", "{1}{G}", "Creature — Human Werewolf", "", "2/2", null, null),
        face("Duskhollow Ravager C23", null, "Creature — Werewolf", "", "4/4", null, "G"))

    // CR 701.27h, 712.1: a modal double-faced card with its back face up is a transformed permanent, transformed in place or played so
    @Test
    fun aModalDoubleFacedPermanentWithItsBackFaceUpIsTransformed() = scenario {
        libraries()
        alice.battlefield(appraiser, doctor, "Island", "Island")
        alice.hand(pathway)
        expect { appraiser.power shouldBe 0 }
        alice.activates(doctor)
        resolveAll()
        assertEquals(1, faceOf(doctor))
        expect { appraiser.power shouldBe 1 }
        alice.plays(pathway, face = 1)
        expect { appraiser.power shouldBe 2 }
    }

    // CR 701.27h: played with its front face up it isn't one (not a failure before the fix)
    @Test
    fun aModalDoubleFacedLandWithItsFrontFaceUpIsnt() = scenario {
        alice.battlefield(appraiser)
        alice.hand(pathway)
        alice.plays(pathway, face = 0)
        expect { appraiser.power shouldBe 0 }
    }

    private val firstMutate = CastWay(alternative = AbilityOrigin.Expansion(AbilityOrigin.Printed(0, 0), 0))

    // CR 701.27h, 731.2i: merged on top of or under the Ravager: a merged permanent is never a transformed permanent
    private fun mergedOnto(where: String) = scenario {
        val mutant = Cards.invent("Gloomfang Mutant C23", "{2}{B}", "Creature — Nightmare Beast", "Mutate {1}{B}", "3/3")
        libraries()
        alice.battlefield(appraiser, stalker, "Swamp", "Swamp")
        backFaceUp(stalker)
        alice.hand(mutant)
        expect { appraiser.power shouldBe 1 }
        alice.casts(mutant, way = firstMutate, target = stalker)
        allPass()
        assertIs<Decision.ChooseOption>(pending)
        answer(Answer.Option(where))
        resolveAll()
        assertEquals(2, state.battlefield.count { id -> view()[id]?.characteristics?.isType(CardType.Creature) == true })
        expect { appraiser.power shouldBe 0 }
    }

    // CR 701.27h, 731.2i
    @Test
    fun aMergedPermanentWithTheMutantOnTopIsntTransformed() = mergedOnto(Mutate.ON_TOP)

    // CR 701.27h, 731.2i
    @Test
    fun aMergedPermanentWithTheMutantUnderIsntTransformed() = mergedOnto(Mutate.UNDER)

    // ---- 9. Nothing transforms into a sorcery (CR 701.27e)

    // CR 701.27e: a Siege whose back face is a sorcery stays the battle, with its counters and timestamp
    @Test
    fun aSiegeDoesntTransformIntoASorcery() = scenario {
        val siege = Cards.inventFaces("Transform",
            arcanum.parser.OracleCard("Invasion of Ashgrove C23", "{2}{R}{G}", "Battle — Siege", "", defense = "4"),
            arcanum.parser.OracleCard("Ashgrove Awakening C23", null, "Sorcery", "Draw two cards."))
        val hex = Cards.invent("Moonbend Hex C23", "{1}{U}", "Instant", "Transform target permanent.")
        libraries()
        alice.battlefield(siege, counters = listOf(CounterKind.Defense to 4))
        alice.battlefield(stalker)
        alice.hand(hex, hex)
        val before = state.objOrThrow(card(siege))
        alice.castsWithoutCosts(hex, target = siege)
        playOut()
        val after = state.objOrThrow(card(siege))
        assertEquals(0 to before.timestamp, after.face to after.timestamp)
        assertEquals(4, after.counters(CounterKind.Defense))
        // a permanent with a permanent face on its back does
        alice.castsWithoutCosts(hex, target = stalker)
        playOut()
        assertEquals(1, faceOf(stalker))
    }

    // ---- 12. One permanent pays once (CR 701.26a, 702.51a)

    // CR 702.51a, 701.26a: the same creature given twice for convoke pays one mana: the payment is refused and nothing changes
    @Test
    fun aCreatureConvokesOnce() = scenario {
        val summons = Cards.invent("Choir Summons C23", "{3}{W}", "Sorcery", "Convoke\nCreate two 1/1 white Soldier creature tokens.")
        alice.battlefield("Plains", "Plains", bear, minnow)
        alice.hand(summons)
        perform(Input.Cast(alice.id, card(summons)))
        val payment = decision<Decision.ManaPayment>()
        val lands = payment.options.filterIsInstance<ManaUse.Ability>().distinctBy { it.source }
        assertEquals(2, lands.size)
        val creature = card(bear)
        val untouched = state
        assertFailsWith<IllegalArgumentException> {
            answer(Answer.ManaPayment(lands + ManaUse.Special(ManaPaymentWay.TapCreatures, listOf(creature)) + ManaUse.Special(ManaPaymentWay.TapCreatures, listOf(creature))))
        }
        assertFailsWith<IllegalArgumentException> { answer(Answer.ManaPayment(lands + ManaUse.Special(ManaPaymentWay.TapCreatures, listOf(creature, creature)))) }
        assertEquals(untouched, state)
        answer(Answer.ManaPayment(lands + ManaUse.Special(ManaPaymentWay.TapCreatures, listOf(creature, card(minnow)))))
        resolveAll()
        expect { bear.tapped shouldBe true; minnow.tapped shouldBe true; alice.battlefield.size shouldBe 6 }
    }
}
