package arcanum.engine.sets.znr

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.option
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ecl.paySuggested
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The ZNR effect cards of chunk 07 (first half), played: the invented names carry the oracle text of Confounding Conundrum, Master of
 * Winds, Nighthawk Scavenger, Angel of Destiny, Leyline Tyrant, Turntimber Symbiosis and Agadeem's Awakening.
 */
class ZnrChunk07aEffectsScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private val quandary = Cards.invent("Baffling Quandary", "{1}{U}", "Enchantment", """
        When this enchantment enters, draw a card.
        Whenever a land an opponent controls enters, if that player had another land enter the battlefield under their control this turn, they return a land they control to its owner's hand.
    """)
    private val groundbreaker = Cards.invent("Quandary Groundbreaker", "{0}", "Sorcery", "You may put a land card from your hand onto the battlefield.")
    private val gales = Cards.invent("Lord of Gales", "{2}{U}{U}", "Creature — Sphinx Wizard", """
        Flying
        When this creature enters, draw two cards, then discard a card.
        Whenever you cast an instant, sorcery, or Wizard spell, you may have this creature's base power and toughness become 4/1 or 1/4 until end of turn.
    """, "1/4")
    private val whisper = Cards.invent("Gale Apprentice", "{U}", "Instant", "Draw a card.")
    private val gleaner = Cards.invent("Duskwing Gleaner", "{1}{B}{B}", "Creature — Vampire Rogue", """
        Flying, deathtouch, lifelink
        Duskwing Gleaner's power is equal to 1 plus the number of card types among cards in your opponents' graveyards.
    """, "1+*/3")
    private val seraph = Cards.invent("Seraph of Fortune", "{3}{W}{W}", "Creature — Angel Cleric", """
        Flying, double strike
        Whenever a creature you control deals combat damage to a player, you and that player each gain that much life.
        At the beginning of your end step, if you have at least 15 life more than your starting life total, each player this creature attacked this turn loses the game.
    """, "2/6")
    private val despot = Cards.invent("Ley Current Despot", "{2}{R}{R}", "Creature — Dragon", """
        Flying
        You don't lose unspent red mana as steps and phases end.
        When this creature dies, you may pay any amount of {R}. When you do, it deals that much damage to any target.
    """, "4/4")
    private val bane = Cards.invent("Despot's Bane", "{B}", "Instant", "Destroy target creature.")
    private val kinship = Cards.inventFaces("ModalDoubleFaced",
        face("Rootcoil Kinship", "{4}{G}{G}{G}", "Sorcery",
            "Look at the top seven cards of your library. You may put a creature card from among them onto the battlefield. If that card has mana value 3 or less, it enters with three additional +1/+1 counters on it. Put the rest on the bottom of your library in a random order.",
            null, null, null),
        face("Rootcoil, Coiling Grove", null, "Land", """
            As this land enters, you may pay 3 life. If you don't, it enters tapped.
            {T}: Add {G}.
        """, null, null, null),
    )
    private val sprout = Cards.invent("Rootcoil Sprout", "{1}{G}", "Creature — Plant", "", "1/1")
    private val elder = Cards.invent("Rootcoil Elder", "{3}{G}", "Creature — Treefolk", "", "4/4")
    private val rising = Cards.inventFaces("ModalDoubleFaced",
        face("Varkesh's Rising", "{X}{B}{B}{B}", "Sorcery",
            "Return from your graveyard to the battlefield any number of target creature cards that each have a different mana value X or less.",
            null, null, null),
        face("Varkesh, the Deep Vault", null, "Land", """
            As this land enters, you may pay 3 life. If you don't, it enters tapped.
            {T}: Add {B}.
        """, null, null, null),
    )
    private val thrall = Cards.invent("Varkesh Thrall", "{B}", "Creature — Zombie", "", "1/1")
    private val ghoul = Cards.invent("Varkesh Ghoul", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val brute = Cards.invent("Varkesh Brute", "{2}{B}", "Creature — Zombie", "", "3/3")

    // CR 603.4: bob's first land doesn't trigger it (no other land entered under his control this turn); his second does, and he (not carol,
    // CR 603.2) returns a land he controls of his choice
    @Test
    fun quandaryBouncesALandOfThePlayerWhoseSecondLandEntered() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(quandary, "Island")
        bob.battlefield("Swamp")
        carol.battlefield("Mountain")
        bob.hand("Forest", "Plains", groundbreaker)
        bob.plays("Forest")
        assertTrue(state.stack.isEmpty(), "the first land triggers nothing")
        bob.casts(groundbreaker)
        resolveAll()
        bob.chooses("Plains")
        resolveAll()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(bob.id, choice.player)
        assertEquals(3, choice.options.size, "bob's Swamp, Forest and Plains: ${choice.options}")
        bob.chooses("Forest")
        resolveAll()
        expect {
            bob.hand has "Forest"
            bob.battlefield has "Plains"
            bob.battlefield has "Swamp"
            carol.battlefield has "Mountain"
            alice.battlefield has "Island"
        }
    }

    // CR 608.2d (the choice of 4/1 or 1/4 is made as it resolves), 613.4b (base power and toughness, layer 7b)
    @Test
    fun galesBecomesFourOneWhenAnInstantIsCast() = scenario {
        alice.battlefield(gales, "Island")
        alice.library("Island", "Island")
        alice.hand(whisper)
        alice.casts(whisper)
        resolveAll()
        may(true)
        option("4/1")
        resolveAll()
        expect {
            gales.power shouldBe 4
            gales.toughness shouldBe 1
            alice.hand.size shouldBe 1
        }
    }

    // CR 604.3, 205.2a: with three players both opponents' graveyards count (land, instant, creature: three types), alice's own enchantment doesn't
    @Test
    fun gleanerCountsCardTypesInEveryOpponentsGraveyard() = scenario(players = 3) {
        alice.battlefield(gleaner)
        alice.graveyard(quandary)
        bob.graveyard("Forest", whisper)
        carol.graveyard(whisper, elder)
        expect {
            gleaner.power shouldBe 4
            gleaner.toughness shouldBe 3
        }
    }

    // CR 510.2, 603.2c (one trigger for each combat damage step, double strike), 104.3e, 603.4: alice at 35 (15 more than her starting 20) at her
    // end step: bob, whom the Seraph attacked, loses; carol, never attacked, doesn't
    @Test
    fun seraphMakesThePlayerItAttackedLose() = scenario(players = 3) {
        players.forEach { it.library("Island", "Island", "Island") }
        alice.life = 35
        alice.battlefield(seraph)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(seraph, defender = "bob")
        advanceTo(TurnStep.EndOfCombat)
        resolveAll()
        expect {
            bob.life shouldBe 20
            alice.life shouldBe 39
            carol.life shouldBe 20
        }
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            state.player(bob.id).lost shouldBe true
            state.player(carol.id).lost shouldBe false
            state.player(alice.id).lost shouldBe false
        }
    }

    // CR 603.4: below 15 more than the starting life total nobody loses
    @Test
    fun seraphMakesNobodyLoseBelowFifteenMore() = scenario {
        alice.library("Island", "Island", "Island")
        bob.library("Island", "Island", "Island")
        alice.life = 30
        alice.battlefield(seraph)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(seraph, defender = "bob")
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            alice.life shouldBe 34
            state.player(bob.id).lost shouldBe false
        }
    }

    // CR 107.1b (any amount: three Mountains, the Island can't pay {R}), 603.12 (the reflexive trigger), 603.10a (it deals the damage as it last
    // existed)
    @Test
    fun despotDealsTheRedPaidAsItDies() = scenario {
        alice.battlefield(despot, "Mountain", "Mountain", "Mountain", "Island", "Swamp")
        alice.hand(bane)
        alice.casts(bane, target = despot, paying = listOf("Swamp"))
        resolveAll()
        val number = decision<Decision.ChooseNumber>()
        assertEquals(0, number.min)
        assertEquals(3, number.max)
        answer(Answer.Number(3))
        paySuggested()
        playOut("bob")
        expect {
            alice.graveyard has despot
            bob.life shouldBe 17
        }
    }

    // CR 614.1c: a creature card with mana value 3 or less enters with three more +1/+1 counters
    @Test
    fun kinshipPutsASmallCreatureWithThreeCounters() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.library("Forest", "Forest", sprout, "Forest", "Forest", "Forest", "Forest", "Island")
        alice.hand(kinship)
        alice.casts("Rootcoil Kinship")
        playOut("Rootcoil Sprout")
        expect {
            alice.battlefield has sprout
            sprout.counters(p1p1) shouldBe 3
            sprout.power shouldBe 4
            alice.library.size shouldBe 7
        }
    }

    // CR 614.1c: mana value 4: no counters
    @Test
    fun kinshipPutsABigCreatureWithoutCounters() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.library(elder, "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(kinship)
        alice.casts("Rootcoil Kinship")
        playOut("Rootcoil Elder")
        expect {
            alice.battlefield has elder
            elder.counters(p1p1) shouldBe 0
        }
    }

    // CR 601.2c: X = 2: two cards of the same mana value can't both be targets
    @Test
    fun risingRefusesTwoTargetsOfTheSameManaValue() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(ghoul, sprout, brute)
        alice.hand(rising)
        assertTrue(runCatching { alice.casts("Varkesh's Rising", targets = listOf(ghoul, sprout), x = 2) }.isFailure)
    }

    // CR 601.2c: X = 2: a mana value 3 card isn't a legal target
    @Test
    fun risingRefusesATargetAboveX() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(thrall, ghoul, brute)
        alice.hand(rising)
        assertTrue(runCatching { alice.casts("Varkesh's Rising", targets = listOf(thrall, brute), x = 2) }.isFailure)
    }

    // CR 601.2c, 608.2b: X = 2: the mana value 1 and 2 cards return, the mana value 3 one stays
    @Test
    fun risingReturnsEachTarget() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(thrall, ghoul, brute)
        alice.hand(rising)
        alice.casts("Varkesh's Rising", targets = listOf(thrall, ghoul), x = 2)
        resolveAll()
        expect {
            thrall.zone shouldBe Zone.Battlefield
            ghoul.zone shouldBe Zone.Battlefield
            brute.zone shouldBe Zone.Graveyard
        }
    }
}
