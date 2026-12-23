package arcanum.engine.sets.grn

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Duration
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.input.CastWay
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.chooseNone
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals

/** GRN chunk 12, played: X life and X cards by the creatures you control, then a pump of them only; each player gaining life (3
 * players); a planeswalker's optional sacrifice of another permanent (taken and declined) and its emblem making a damaged player
 * lose (3 players); damage by the instants and sorceries you own in exile and your graveyard, and an emblem's cast trigger; an
 * other-creatures anthem over stolen creatures and each player regaining control of the creatures they own (3 players); an exile
 * from a graveyard on entering and a return on surveil for 3 life, paid or declined; counters before a -4/-4 to every creature; a
 * graveyard return paid by discarding a creature card; multicolored cards returned and the spell exiled. The cards are invented,
 * with the real cards' oracle text. */
class GrnChunk12LifeLookPtMoveScenariosTest {
    private val fellowship = Cards.invent("Guildhall Fellowship", "{4}{G}{W}", "Sorcery",
        "You gain X life and draw X cards, where X is the number of creatures you control. Creatures you control get +1/+1 until end of turn.")
    private val truceKeeper = Cards.invent("Centaur Truce-Keeper", "{1}{G}{W}", "Creature — Centaur Cleric",
        "When this creature enters, each player gains 4 life.", "3/3")
    private val vezhra = Cards.invent("Vezhra, Undercity Sovereign", "{2}{B}{G}", "Legendary Planeswalker — Vraska", """
        [+2]: You may sacrifice another permanent. If you do, you gain 1 life and draw a card.
        [−3]: Destroy target nonland permanent with mana value 3 or less.
        [−9]: You get an emblem with "Whenever a creature you control deals combat damage to a player, that player loses the game."
    """, loyalty = "4")
    private val ralzek = Cards.invent("Ralzek, Storm Viceroy", "{3}{U}{R}", "Legendary Planeswalker — Ral", """
        [+1]: Look at the top two cards of your library. Put one of them into your hand and the other into your graveyard.
        [−3]: Ralzek deals damage to target creature equal to the total number of instant and sorcery cards you own in exile and in your graveyard.
        [−8]: You get an emblem with "Whenever you cast an instant or sorcery spell, this emblem deals 4 damage to any target and you draw two cards."
    """, loyalty = "5")
    private val trevani = Cards.invent("Trevani Concordant", "{3}{G}{W}", "Legendary Creature — Dryad", """
        Other creatures you control get +1/+1.
        When Trevani enters, create two 1/1 white Soldier creature tokens with lifelink.
        At the beginning of your end step, each player gains control of all creatures they own.
    """, "1/4")
    private val infiltrator = Cards.invent("Crimson Infiltrator", "{1}{B}{B}", "Creature — Vampire Assassin", """
        Lifelink
        When this creature enters, you may exile target card from a graveyard.
        Whenever you surveil, if this card is in your graveyard, you may pay 3 life. If you do, return this card to your hand.
    """, "3/1")
    private val undoing = Cards.inventFaces("Split",
        face("Exhumation", "{B/G}{B/G}", "Sorcery", "Return up to two target creature cards from your graveyard to your hand.", null, null, null),
        face("Undoing", "{4}{B}{G}", "Sorcery",
            "You may put two +1/+1 counters on a creature you control. Then all creatures get -4/-4 until end of turn.", null, null, null))
    private val hivecloud = Cards.invent("Kraul Hivecloud", "{4}{B}", "Creature — Insect Warrior", """
        Flying
        {2}{B}, Discard a creature card: Return this card from your graveyard to your hand.
    """, "4/1")
    private val recall = Cards.invent("Vibrant Recall", "{4}{G}", "Sorcery",
        "Return up to three target multicolored cards from your graveyard to your hand. Exile Vibrant Recall.")

    private val bear = Cards.invent("Grn Twelve Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Grn Twelve Ox", "{1}{W}", "Creature — Ox", "", "2/4")
    private val ogre = Cards.invent("Grn Twelve Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val hybrid = Cards.invent("Grn Twelve Gold Elf", "{G}{W}", "Creature — Elf", "", "2/2")
    private val idol = Cards.invent("Grn Twelve Idol", "{2}", "Artifact", "")
    private val spark = Cards.invent("Grn Twelve Spark", "{R}", "Instant", "Grn Twelve Spark deals 1 damage to any target.")
    private val notion = Cards.invent("Grn Twelve Notion", "{U}", "Sorcery", "Draw a card.")
    private val glimpse = Cards.invent("Grn Twelve Glimpse", "{U}", "Instant", "Surveil 1. (Look at the top card of your library. You may put it into your graveyard.)")

    // CR 107.3a, 608.2h: X is the two creatures alice controls (not bob's); CR 611.2c: only her creatures get +1/+1
    @Test
    fun fellowshipGainsAndDrawsByCreaturesAndPumpsThem() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Plains", "Plains", bear, ox)
        alice.library("Island", "Island", "Island")
        alice.hand(fellowship)
        bob.battlefield(ogre)
        alice.casts(fellowship)
        resolveAll()
        expect {
            alice.life shouldBe 22
            alice.hand.size shouldBe 2
            bear.power shouldBe 3
            ox.toughness shouldBe 5
            ogre.power shouldBe 3
        }
    }

    // CR 603.6a, 119.1: every player gains 4, alice and both opponents
    @Test
    fun truceKeeperGivesEachPlayerLife() = scenario(players = 3) {
        alice.battlefield("Forest", "Plains", "Plains")
        alice.hand(truceKeeper)
        alice.casts(truceKeeper)
        resolveAll()
        expect {
            alice.life shouldBe 24
            bob.life shouldBe 24
            carol.life shouldBe 24
        }
    }

    // CR 606.4, 701.21a: "another permanent" never offers Vezhra itself; the sacrifice is paid, so 1 life and a card (CR 608.2c)
    @Test
    fun vezhraSacrificesAnotherPermanentForLifeAndACard() = scenario {
        alice.battlefield(vezhra, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield("Forest", bear)
        alice.library("Island")
        alice.activates(vezhra, ability = 0)
        resolveAll()
        if (pending is Decision.May) answer(Answer.YesNo(true))
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(setOf(card("Forest"), card(bear)), choice.options.toSet())
        alice.chooses("Forest")
        playOut()
        expect {
            alice.graveyard has "Forest"
            alice.life shouldBe 21
            alice.hand has "Island"
            vezhra.counters(CounterKind.Loyalty) shouldBe 6
        }
    }

    // CR 608.2c: declining the sacrifice gives neither life nor a card; the loyalty cost is still paid (CR 606.4)
    @Test
    fun vezhraDeclinedSacrificeGivesNothing() = scenario {
        alice.battlefield(vezhra, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield("Forest")
        alice.library("Island")
        alice.activates(vezhra, ability = 0)
        resolveAll()
        playOut(may = false)
        chooseNone()
        playOut(may = false)
        expect {
            alice.battlefield has "Forest"
            alice.life shouldBe 20
            alice.hand.size shouldBe 0
            vezhra.counters(CounterKind.Loyalty) shouldBe 6
        }
    }

    // CR 114.4 (an emblem's ability), 104.3a + 800.4a (with 3 players the damaged player loses and the game goes on)
    @Test
    fun vezhraEmblemMakesTheDamagedPlayerLose() = scenario(players = 3) {
        alice.battlefield(vezhra, counters = listOf(CounterKind.Loyalty to 9))
        alice.battlefield(bear)
        alice.activates(vezhra, ability = 2)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, defender = "bob")
        resolveAll()
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            state.player(bob.id).lost shouldBe true
            state.player(carol.id).lost shouldBe false
            state.player(alice.id).lost shouldBe false
        }
    }

    // CR 406.1, 404.1: the instants and sorceries alice owns in exile (one) and her graveyard (two) count, her creature card and
    // bob's sorcery don't: 3 damage
    @Test
    fun ralzekDealsDamageByInstantsAndSorceriesInExileAndGraveyard() = scenario {
        alice.battlefield(ralzek, counters = listOf(CounterKind.Loyalty to 5))
        alice.graveyard(spark, notion, bear)
        alice.exile(glimpse)
        bob.graveyard(fellowship)
        bob.battlefield(ox)
        alice.activates(ralzek, ability = 1, target = ox)
        resolveAll()
        expect {
            ox.view.obj?.damage shouldBe 3
            bob.battlefield has ox
            ralzek.counters(CounterKind.Loyalty) shouldBe 2
        }
    }

    // CR 114.4, 603.2: the emblem triggers on alice's instant: 4 damage to bob and two cards, besides the instant's own damage
    @Test
    fun ralzekEmblemDamagesAndDrawsOnEachInstant() = scenario {
        alice.battlefield(ralzek, counters = listOf(CounterKind.Loyalty to 8))
        alice.battlefield("Mountain")
        alice.hand(spark)
        alice.library("Island", "Island")
        alice.activates(ralzek, ability = 2)
        resolveAll()
        alice.casts(spark, target = "bob")
        playOut("bob")
        expect {
            bob.life shouldBe 15
            alice.hand.size shouldBe 2
            alice.battlefield lacks ralzek
        }
    }

    // CR 613.1b, 613.4c: alice's anthem pumps bob's stolen bear (and her tokens), not her own ox carol controls; at her end step each
    // player regains control of the creatures they own (CR 108.3), bob's idol, an artifact, staying with alice
    @Test
    fun trevaniPumpsWhatAliceControlsAndReturnsCreaturesToOwners() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Forest", "Plains", "Plains", ox)
        alice.hand(trevani)
        bob.battlefield(bear, idol)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(bear, idol), duration = Duration.Indefinitely)
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(ox), duration = Duration.Indefinitely)
        alice.casts(trevani)
        resolveAll()
        playOut()
        expect {
            bear.power shouldBe 3
            ox.power shouldBe 2
            card("Soldier Token", 0).power shouldBe 2
            card("Soldier Token", 1).power shouldBe 2
            card("Soldier Token", 0) hasKeyword Keyword.Lifelink.kind
        }
        advanceTo(TurnStep.End)
        playOut()
        expect {
            bear.controller shouldBe bob.id
            bear.power shouldBe 2
            ox.controller shouldBe alice.id
            ox.power shouldBe 3
            idol.controller shouldBe alice.id
        }
    }

    // CR 603.5: the enters trigger exiles bob's graveyard card; CR 113.6m, 603.4, 701.25a: in the graveyard it returns on alice's
    // surveil once 3 life is paid
    @Test
    fun infiltratorExilesAGraveyardCardAndReturnsOnSurveilForLife() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Island")
        alice.hand(infiltrator, glimpse)
        alice.library("Plains", "Plains")
        bob.graveyard(bear)
        alice.casts(infiltrator, paying = listOf("Swamp", "Swamp#1", "Swamp#2"))
        resolveAll()
        playOut(bear)
        expect { bob.exile has bear }
        move(infiltrator, arcanum.api.Zone.Graveyard)
        alice.casts(glimpse)
        resolveAll()
        chooseNone()
        playOut()
        expect {
            alice.hand has infiltrator
            alice.life shouldBe 17
        }
    }

    // CR 119.4, 608.2c (audit false alarm): the 3 life is optional; declined, the card stays in the graveyard and no life is paid
    @Test
    fun infiltratorStaysWhenThePaymentIsDeclined() = scenario {
        alice.battlefield("Island")
        alice.graveyard(infiltrator)
        alice.hand(glimpse)
        alice.library("Plains", "Plains")
        alice.casts(glimpse)
        resolveAll()
        chooseNone()
        playOut(may = false)
        expect {
            alice.graveyard has infiltrator
            alice.life shouldBe 20
        }
    }

    // CR 608.2d, 608.2c: the two counters go on the chosen ogre first (5/5), then every creature gets -4/-4 (CR 613.4c): the ogre lives
    // as 1/1, alice's unchosen bear and bob's ox die (CR 704.5f)
    @Test
    fun undoingCountersThenMinusFourForEveryCreature() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Forest", "Forest", ogre, bear)
        alice.hand(undoing)
        bob.battlefield(ox)
        alice.casts(undoing, way = CastWay(face = 1))
        resolveAll()
        playOut(ogre)
        expect {
            ogre.counters(CounterKind.PowerToughness(1, 1)) shouldBe 2
            ogre.power shouldBe 1
            ogre.toughness shouldBe 1
            alice.graveyard has bear
            bob.graveyard has ox
        }
    }

    // CR 602.2, 113.6m: from the graveyard, paid with {2}{B} and a discarded creature card (the land isn't one)
    @Test
    fun hivecloudReturnsByDiscardingACreatureCard() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.graveyard(hivecloud)
        alice.hand(ogre, "Forest")
        alice.activates(hivecloud, choosing = listOf(ogre))
        resolveAll()
        expect {
            alice.hand has hivecloud
            alice.graveyard has ogre
            alice.hand has "Forest"
        }
    }

    // CR 105.4, 115.1: only the multicolored card is offered as a target, not the monocolored bear; CR 608.2n: the spell is exiled,
    // not put into the graveyard
    @Test
    fun recallReturnsMulticoloredCardsAndExilesItself() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.graveyard(hybrid, bear)
        alice.hand(recall)
        alice.casts(recall)
        assertEquals(listOf(target(hybrid)), decision<Decision.Targets>().options)
        answer(Answer.Targets(listOf(target(hybrid))))
        playOut()
        expect {
            alice.hand has hybrid
            alice.graveyard has bear
            alice.exile has recall
            alice.graveyard lacks recall
        }
    }
}
