package arcanum.engine.sets.soi

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.soi.Soi.damp
import arcanum.engine.sets.soi.Soi.delirious
import arcanum.engine.sets.soi.Soi.dirge
import arcanum.engine.sets.soi.Soi.drudge
import arcanum.engine.sets.soi.Soi.fenHeron
import arcanum.engine.sets.soi.Soi.hauler
import arcanum.engine.sets.soi.Soi.lantern
import arcanum.engine.sets.soi.Soi.mire
import arcanum.engine.sets.soi.Soi.peatHeron
import arcanum.engine.sets.soi.Soi.renna
import arcanum.engine.sets.soi.Soi.sentry
import arcanum.engine.sets.soi.Soi.threeTypes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Shadows over Innistrad chunk 01 (delirium) in play: the condition's timing, the searches for namesakes, triggers of each opponent's upkeep. */
class SoiChunk01DeliriumScenariosTest {
    private val scalpelDecree = Cards.invent("Scalpel Decree", "{U}", "Instant", """
        Counter target sorcery spell.
        Delirium — If there are four or more card types among cards in your graveyard, search the graveyard, hand, and library of that spell's controller for any number of cards with the same name as that spell, exile those cards, then that player shuffles.
    """)
    private val plunderTheSkull = Cards.invent("Plunder the Skull", "{2}{B}", "Sorcery", """
        Target opponent reveals their hand. You choose a nonland card from it and exile that card.
        Delirium — If there are four or more card types among cards in your graveyard, search that player's graveyard, hand, and library for any number of cards with the same name as the exiled card, exile those cards, then that player shuffles.
    """)
    private val saltTheFurrows = Cards.invent("Salt the Furrows", "{3}{R}", "Sorcery",
        "Exile target nonbasic land. Search its controller's graveyard, hand, and library for any number of cards with the same name as that land and exile them. Then that player shuffles.")
    private val towardTheAbattoir = Cards.invent("Toward the Abattoir", "{2}{B}", "Instant", """
        Target player sacrifices a creature or planeswalker of their choice.
        Delirium — If there are four or more card types among cards in your graveyard, instead that player sacrifices a creature and a planeswalker of their choice.
    """)
    private val reckoningSeraph = Cards.invent("Reckoning Seraph", "{6}{W}{W}", "Creature — Angel", """
        Flying
        Delirium — Whenever this creature deals damage, if there are four or more card types among cards in your graveyard, exile target creature an opponent controls.
    """, "6/6")
    private val fallowMists = Cards.inventFaces("Transform",
        face("Fallow Mists", "{2}{G}", "Enchantment", """
            {B}: Mill a card.
            Delirium — At the beginning of your end step, if there are four or more card types among cards in your graveyard, transform this enchantment.
        """, null, null, null),
        face("Elder of the Fallow", null, "Creature — Treefolk", "Trample, hexproof", "4/4", null, "G"))
    private val judgeTheWicked = Cards.invent("Judge the Wicked", "{4}{W}{W}", "Sorcery", """
        Exile all creatures.
        Delirium — Create a 4/4 white Angel creature token with flying if there are four or more card types among cards in your graveyard.
    """)
    private val chitteringHellkin = Cards.invent("Chittering Hellkin", "{1}{R}", "Creature — Devil", """
        When this creature enters, it deals 1 damage to each opponent.
        Delirium — At the beginning of each opponent's upkeep, if there are four or more card types among cards in your graveyard, this creature deals 1 damage to that player.
    """, "2/1")
    private val unstoppableSlime = Cards.invent("Unstoppable Slime", "{2}{G}", "Creature — Ooze",
        "Delirium — Whenever this creature attacks, if there are four or more card types among cards in your graveyard, create a 3/3 green Ooze creature token that's tapped and attacking.", "3/3")
    private val courteousTraveler = Cards.inventFaces("Transform",
        face("Courteous Traveler", "{2}{B}", "Creature — Human",
            "Delirium — {2}{B}: Transform this creature. Activate only if there are four or more card types among cards in your graveyard.", "2/3", null, null),
        face("Fiend-Ridden Crone", null, "Creature — Human Shaman",
            "When this creature transforms into Fiend-Ridden Crone, you may destroy target creature.", "4/3", null, "B"))
    private val franticCopyist = Cards.invent("Frantic Copyist", "{1}{U}", "Creature — Human Wizard", """
        When this creature enters, each opponent mills three cards.
        Delirium — At the beginning of each opponent's upkeep, if there are four or more card types among cards in your graveyard, that player mills three cards.
    """, "0/3")
    private val dirgeUnbroken = Cards.invent("Dirge Unbroken", "{B}", "Sorcery", """
        This spell can't be countered.
        Each player loses 1 life.
    """)

    /** [player] casts one of the several cards named [name] in their hand, for the suggested payment. */
    private fun Scenario.castsOneOf(player: ScenarioPlayer, name: String) {
        perform(Input.Cast(player.id, card(name, index = 0, owner = player, zone = Zone.Hand)))
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
    }

    /** Finds every card the open search offers, [count] of them. */
    private fun Scenario.findsAll(count: Int) {
        val search = decision<Decision.ChooseObjects>()
        assertEquals(count, search.options.size)
        answer(Answer.Objects(search.options))
    }

    // CR 608.2h, 701.23a, 201.2a: that spell's controller's zones only (not Carol's), the countered card already in the graveyard among them
    @Test
    fun scalpelDecreeExilesTheNamesakesOfTheSpellsController() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield("Island")
        alice.hand(scalpelDecree)
        alice.graveyard(*delirious)
        bob.battlefield("Swamp")
        bob.hand(dirge, dirge, lantern)
        bob.graveyard(dirge)
        bob.library(dirge, "Forest", "Forest")
        carol.hand(dirge)
        carol.graveyard(dirge)
        castsOneOf(bob, dirge)
        bob.passes()
        carol.passes()
        alice.casts(scalpelDecree, target = dirge)
        allPass()
        findsAll(4)
        resolveAll()
        expect {
            bob.exile.names.count { it == dirge } shouldBe 4
            bob.hand.names shouldBe listOf(lantern)
            bob.library.names shouldBe listOf("Forest", "Forest")
            carol.hand has dirge
            carol.graveyard has dirge
            bob.life shouldBe 20
        }
    }

    @Test
    fun scalpelDecreeWithoutDeliriumOnlyCounters() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield("Island")
        alice.hand(scalpelDecree)
        alice.graveyard(*threeTypes)
        bob.battlefield("Swamp")
        bob.hand(dirge, dirge)
        castsOneOf(bob, dirge)
        bob.passes()
        alice.casts(scalpelDecree, target = dirge)
        allPass()
        assertNull(pending)
        expect {
            bob.graveyard has dirge
            bob.hand has dirge
            bob.life shouldBe 20
        }
    }

    // CR 608.2c: the types are counted after the spell is countered: a sorcery of your own is the fourth type in your graveyard by then
    @Test
    fun scalpelDecreeCountsTheSpellItCountered() = scenario {
        alice.battlefield("Island", "Swamp")
        alice.hand(scalpelDecree, dirge, dirge)
        alice.graveyard(*threeTypes)
        alice.library(dirge, "Forest")
        castsOneOf(alice, dirge)
        alice.casts(scalpelDecree, target = dirge)
        allPass()
        findsAll(3)
        resolveAll()
        expect {
            alice.exile.names.count { it == dirge } shouldBe 3
            alice.hand.size shouldBe 0
        }
    }

    // CR 101.2, 608.2c: a spell that can't be countered is a legal target; the rest of the instructions still happen, the spell itself stays
    @Test
    fun scalpelDecreeSearchesThoughTheSpellCantBeCountered() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield("Island")
        alice.hand(scalpelDecree)
        alice.graveyard(*delirious)
        bob.battlefield("Swamp")
        bob.hand(dirgeUnbroken, dirgeUnbroken)
        bob.library(dirgeUnbroken, "Forest")
        castsOneOf(bob, dirgeUnbroken)
        bob.passes()
        alice.casts(scalpelDecree, target = dirgeUnbroken)
        allPass()
        findsAll(2)
        resolveAll()
        expect {
            bob.exile.names.count { it == dirgeUnbroken } shouldBe 2
            bob.graveyard has dirgeUnbroken
            alice.life shouldBe 19
            bob.life shouldBe 19
        }
    }

    // CR 701.23b: any number of them: one may be left where it is, also in the graveyard
    @Test
    fun plunderExilesTheChosenCardAndTheNamesakesYouTake() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(plunderTheSkull)
        alice.graveyard(*delirious)
        bob.hand(drudge, drudge, lantern)
        bob.graveyard(drudge)
        bob.library(drudge, "Forest")
        alice.casts(plunderTheSkull, target = "bob")
        allPass()
        alice.chooses(drudge)
        val search = decision<Decision.ChooseObjects>()
        assertEquals(3, search.options.size)
        answer(Answer.Objects(search.options.filter { state.obj(it)?.zone != Zone.Graveyard }))
        resolveAll()
        expect {
            bob.exile.names shouldBe listOf(drudge, drudge, drudge)
            bob.graveyard has drudge
            bob.hand.names shouldBe listOf(lantern)
            bob.library.names shouldBe listOf("Forest")
        }
    }

    // CR 609.3, 701.23c: with no card exiled there is no name to look for: the search finds nothing, and the library is shuffled all the same
    @Test
    fun plunderFindsNothingWhenNoCardWasExiled() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(plunderTheSkull)
        alice.graveyard(*delirious)
        bob.hand("Forest")
        bob.graveyard(drudge)
        bob.library(drudge, drudge)
        alice.casts(plunderTheSkull, target = "bob")
        resolveAll()
        assertNull(pending)
        assertTrue(applied.any { it is Change.Shuffle && it.player == bob.id }, "Bob's library is shuffled")
        expect {
            bob.exile.size shouldBe 0
            bob.hand has "Forest"
            bob.graveyard has drudge
            bob.library.size shouldBe 2
        }
    }

    @Test
    fun plunderWithoutDeliriumExilesOnlyTheChosenCard() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(plunderTheSkull)
        alice.graveyard(*threeTypes)
        bob.hand(drudge, drudge)
        alice.casts(plunderTheSkull, target = "bob")
        allPass()
        alice.chooses(drudge)
        assertNull(pending)
        expect {
            bob.exile.names shouldBe listOf(drudge)
            bob.hand.names shouldBe listOf(drudge)
        }
    }

    // CR 608.2h: the land's name and controller as it last existed on the battlefield; only that player's zones
    @Test
    fun furrowsExilesTheNamesakesOfTheLandItExiled() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(saltTheFurrows)
        alice.graveyard(mire)
        bob.battlefield(mire)
        bob.hand(mire, drudge)
        bob.graveyard(mire)
        bob.library(mire, "Forest")
        alice.casts(saltTheFurrows, target = mire)
        allPass()
        findsAll(3)
        resolveAll()
        assertTrue(applied.any { it is Change.Shuffle && it.player == bob.id }, "Bob's library is shuffled")
        expect {
            bob.exile.names.count { it == mire } shouldBe 4
            bob.hand.names shouldBe listOf(drudge)
            bob.library.names shouldBe listOf("Forest")
            alice.graveyard has mire
        }
    }

    // CR 701.21a: one creature and one planeswalker, two permanents, never two creatures
    @Test
    fun abattoirWithDeliriumTakesACreatureAndAPlaneswalker() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(towardTheAbattoir)
        alice.graveyard(*delirious)
        bob.battlefield(drudge, sentry)
        bob.battlefield(renna, counters = listOf(CounterKind.Loyalty to 3))
        alice.casts(towardTheAbattoir, target = "bob")
        allPass()
        assertFailsWith<IllegalArgumentException> { bob.chooses(drudge, sentry) }
        bob.chooses(drudge, renna)
        resolveAll()
        expect {
            bob.graveyard has drudge
            bob.graveyard has renna
            bob.battlefield.names shouldBe listOf(sentry)
        }
    }

    // CR 609.3: as much as possible: only creatures, so one creature
    @Test
    fun abattoirWithDeliriumTakesOneCreatureWhenThereIsNoPlaneswalker() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(towardTheAbattoir)
        alice.graveyard(*delirious)
        bob.battlefield(drudge, sentry)
        alice.casts(towardTheAbattoir, target = "bob")
        allPass()
        bob.chooses(sentry)
        resolveAll()
        expect {
            bob.graveyard.names shouldBe listOf(sentry)
            bob.battlefield.names shouldBe listOf(drudge)
        }
    }

    @Test
    fun abattoirWithoutDeliriumTakesOnlyOne() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(towardTheAbattoir)
        alice.graveyard(*threeTypes)
        bob.battlefield(drudge)
        bob.battlefield(renna, counters = listOf(CounterKind.Loyalty to 3))
        alice.casts(towardTheAbattoir, target = "bob")
        allPass()
        bob.chooses(drudge)
        resolveAll()
        expect {
            bob.graveyard.names shouldBe listOf(drudge)
            bob.battlefield.names shouldBe listOf(renna)
        }
    }

    // CR 603.2c: damage to two blockers at one time is one occurrence: one trigger, one creature exiled
    @Test
    fun seraphDamagingTwoBlockersExilesOneCreature() = scenario {
        alice.battlefield(reckoningSeraph)
        alice.graveyard(*delirious)
        bob.battlefield(fenHeron, peatHeron, drudge, sentry)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(reckoningSeraph)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(fenHeron to reckoningSeraph, peatHeron to reckoningSeraph)
        var guard = 10
        while (pending !is Decision.Divide && guard-- > 0) allPass()
        divideAsSuggested()
        targets(drudge)
        resolveAll()
        assertNull(pending)
        expect {
            bob.exile.names shouldBe listOf(drudge)
            bob.battlefield.names shouldBe listOf(sentry)
            bob.graveyard.names.toSet() shouldBe setOf<String?>(fenHeron, peatHeron)
        }
    }

    // CR 603.4, 205.2: the artifact creature it mills brings two types at once; at your end step it is the 4/4
    @Test
    fun fallowMistsTransformsOnceItMilledEnough() = scenario {
        alice.battlefield(fallowMists, "Swamp")
        alice.graveyard("Swamp", dirge)
        alice.library(sentry, "Forest", "Forest")
        alice.activates(fallowMists)
        resolveAll()
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            val elder = card(fallowMists)
            assertEquals("Elder of the Fallow", elder.view.characteristics!!.name)
            elder.power shouldBe 4
            elder.colors shouldBe listOf(Color.Green)
            elder hasKeyword Keyword.Hexproof.kind
        }
    }

    // CR 608.2n: the sorcery is still on the Stack as it counts, not the fourth type in your graveyard
    @Test
    fun judgeTheWickedDoesNotCountItself() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains", drudge)
        alice.hand(judgeTheWicked)
        alice.graveyard(*threeTypes)
        bob.battlefield(sentry)
        alice.casts(judgeTheWicked)
        resolveAll()
        expect {
            alice.exile.names shouldBe listOf(drudge)
            bob.exile.names shouldBe listOf(sentry)
            alice.battlefield lacks "Angel Token"
        }
    }

    // CR 608.2c: the Angel comes after the exiling
    @Test
    fun judgeTheWickedLeavesAnAngelWithDelirium() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains", drudge)
        alice.hand(judgeTheWicked)
        alice.graveyard(*delirious)
        bob.battlefield(sentry)
        alice.casts(judgeTheWicked)
        resolveAll()
        expect {
            alice.exile.names shouldBe listOf(drudge)
            bob.exile.names shouldBe listOf(sentry)
            "Angel Token".power shouldBe 4
            "Angel Token" hasKeyword Keyword.Flying.kind
        }
    }

    // CR 503.1a, 603.4: each opponent on entering, then the one opponent whose upkeep it is; never you
    @Test
    fun hellkinBurnsTheOpponentWhoseUpkeepItIs() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(chitteringHellkin)
        alice.graveyard(*delirious)
        for (player in listOf(alice, bob, carol)) player.library("Forest", "Forest", "Forest")
        alice.casts(chitteringHellkin)
        resolveAll()
        expect { listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 19, 19) }
        advanceTo(TurnStep.Upkeep, turn = 2)
        resolveAll()
        expect { listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 18, 19) }
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        expect { listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 18, 18) }
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        expect { listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 18, 18) }
    }

    @Test
    fun copyistMillsTheOpponentWhoseUpkeepItIs() = scenario(players = 3) {
        alice.battlefield("Island", "Island")
        alice.hand(franticCopyist)
        alice.graveyard(*delirious)
        for (player in listOf(bob, carol)) player.library(*Array(9) { "Forest" })
        alice.casts(franticCopyist)
        resolveAll()
        expect { listOf(bob.graveyard.size, carol.graveyard.size) shouldBe listOf(3, 3) }
        advanceTo(TurnStep.Upkeep, turn = 2)
        resolveAll()
        expect { listOf(bob.graveyard.size, carol.graveyard.size) shouldBe listOf(6, 3) }
    }

    // CR 508.4: the token enters attacking the player its controller chooses, here not the one the Slime attacks
    @Test
    fun slimesTokenAttacksAnotherPlayer() = scenario(players = 3) {
        alice.battlefield(unstoppableSlime)
        alice.graveyard(*delirious)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(unstoppableSlime, defender = "bob")
        resolveAll()
        targets("carol")
        resolveAll()
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 17
            carol.life shouldBe 17
        }
    }

    // CR 602.5b, 701.27: refused with three types; with four it transforms, and the face it becomes triggers
    @Test
    fun travelerTransformsOnlyWithDeliriumAndMayDestroyACreature() = scenario {
        alice.battlefield(courteousTraveler, "Swamp", "Swamp", "Swamp")
        alice.graveyard(*threeTypes)
        alice.hand(damp)
        bob.battlefield(drudge)
        assertFailsWith<IllegalArgumentException> { alice.activates(courteousTraveler) }
        move(damp, Zone.Graveyard)
        alice.activates(courteousTraveler)
        resolveAll()
        targets(drudge)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            assertEquals("Fiend-Ridden Crone", card(courteousTraveler).view.characteristics!!.name)
            bob.graveyard has drudge
        }
    }
}
