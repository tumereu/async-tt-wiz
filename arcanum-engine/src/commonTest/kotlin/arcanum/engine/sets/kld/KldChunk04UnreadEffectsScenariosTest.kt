package arcanum.engine.sets.kld

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Kaladesh chunk 04 in play: counters moved from each of your permanents, damage to a player or planeswalker and their creatures, an extra draw
 * with a hand size of counters, an opponent's pick of exiled cards, energy for combat damage, land plays for each player, a chosen source's damage
 * prevented all turn, damage for each card revealed, every land among revealed cards, and energy for each permanent of yours put into a graveyard. */
class KldChunk04UnreadEffectsScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val hour = CounterKind.Named("hour")
    private val energy = CounterKind.Energy

    private val gleaner = Cards.invent("Aetherborn Gleaner", "{3}{B}", "Creature — Aetherborn Rogue", """
        Flying, lifelink
        When this creature enters, move any number of +1/+1 counters from other permanents you control onto this creature.
    """.trimIndent(), "2/2")
    private val varra = Cards.invent("Varra, Pyre Savant", "{4}{R}{R}", "Legendary Planeswalker — Chandra", """
        [+2]: Varra deals 2 damage to each opponent.
        [−3]: Varra deals 4 damage to target creature.
        [−10]: Varra deals 6 damage to target player or planeswalker and each creature that player or that planeswalker's controller controls.
    """.trimIndent(), loyalty = "5")
    private val vigil = Cards.invent("Lamplight Vigil", "{2}{B}{B}", "Enchantment", """
        This enchantment enters with seven hour counters on it.
        At the beginning of your draw step, draw an additional card and remove two hour counters from this enchantment.
        Your maximum hand size is equal to the number of hour counters on this enchantment.
        Whenever you discard a card, you lose 1 life.
    """.trimIndent())
    private val wager = Cards.invent("Doubtful Wager", "{3}{G}", "Sorcery",
        "Look at the top ten cards of your library, exile up to two creature cards from among them, then shuffle. Target opponent may choose one of the exiled cards and put it onto the battlefield under their control. Put the rest onto the battlefield under your control.")
    private val prospector = Cards.invent("Skyward Prospector", "{1}{G}{U}", "Creature — Vedalken Scout", """
        Flying, trample
        Whenever this creature deals combat damage to a player, you get that many {E} (energy counters).
    """.trimIndent(), "2/3")
    private val orrery = Cards.invent("Lanternwork Orrery", "{4}", "Artifact", """
        Each player may play an additional land on each of their turns.
        At the beginning of each player's upkeep, if that player has no cards in hand, that player draws three cards.
    """.trimIndent())
    private val watchpost = Cards.invent("Consulate Watchpost", "{3}{W}", "Enchantment", """
        When this enchantment enters, you get {E}{E}{E}{E} (four energy counters).
        Pay {E}{E}: Prevent all damage that would be dealt to you this turn by a source of your choice.
    """.trimIndent())
    private val tinkering = Cards.invent("Reckless Tinkering", "{3}{R}", "Sorcery",
        "Reveal cards from the top of your library until you reveal an artifact card. Put that card onto the battlefield and the rest on the bottom of your library in a random order. Reckless Tinkering deals damage to you equal to the number of cards revealed this way.")
    private val tamsa = Cards.invent("Tamsa, Grove Artisan", "{4}{G}{G}", "Legendary Planeswalker — Nissa", """
        [+3]: You gain 3 life.
        [−4]: Reveal the top two cards of your library. Put all land cards from among them onto the battlefield and the rest into your hand.
        [−12]: Creatures you control get +5/+5 and gain trample until end of turn.
    """.trimIndent(), loyalty = "5")
    private val wonder = Cards.invent("Aetherworks Wonder", "{4}", "Legendary Artifact", """
        Whenever a permanent you control is put into a graveyard, you get {E} (an energy counter).
        {T}, Pay six {E}: Look at the top six cards of your library. You may cast a spell from among them without paying its mana cost. Put the rest on the bottom of your library in a random order.
    """.trimIndent())

    private val mite = Cards.invent("Cinderwright Mite", "{R}", "Creature — Gremlin", "{1}: This creature deals 1 damage to any target.", "1/1")

    // CR 122.5, 608.2d: for each other permanent of Alice's, she chooses how many of its +1/+1 counters to move (one of the Bear's two, the
    // Golem's one); the Elf, without any, asks nothing; Bob's Ogre isn't hers
    @Test
    fun gleanerMovesChosenCountersFromEachOfYourPermanents() = scenario {
        alice.battlefield(Plain.bear, counters = listOf(p1p1 to 2))
        alice.battlefield(Plain.golem, counters = listOf(p1p1 to 1))
        alice.battlefield(Plain.elf, "Swamp", "Swamp", "Swamp", "Swamp")
        bob.battlefield(Plain.ogre, counters = listOf(p1p1 to 3))
        alice.hand(gleaner)
        alice.casts(gleaner)
        resolveAll()
        val asked = mutableListOf<Int?>()
        while (pending is Decision.ChooseNumber) {
            asked += decision<Decision.ChooseNumber>().max
            answer(Answer.Number(1))
        }
        assertEquals(listOf(1, 2), asked.map { it ?: -1 }.sorted())
        resolveAll()
        expect {
            gleaner.counters(p1p1) shouldBe 2
            gleaner.power shouldBe 4
            Plain.bear.counters(p1p1) shouldBe 1
            Plain.golem.counters(p1p1) shouldBe 0
            Plain.ogre.counters(p1p1) shouldBe 3
        }
    }

    // CR 115.4, 120.3c: Bob's planeswalker is the target: it loses 6 loyalty, and each creature its controller controls is dealt 6 damage at
    // once (CR 120.2); Carol's and Alice's creatures and Bob himself aren't
    @Test
    fun varraBurnsAPlaneswalkerAndItsControllersCreatures() = scenario(players = 3) {
        alice.battlefield(varra, counters = listOf(CounterKind.Loyalty to 10))
        alice.battlefield(Plain.elf)
        bob.battlefield(Plain.walker, counters = listOf(CounterKind.Loyalty to 7))
        bob.battlefield(Plain.ogre, Plain.giant)
        carol.battlefield(Plain.bear)
        alice.activates(varra, ability = 2, target = Plain.walker)
        resolveAll()
        expect {
            Plain.walker.counters(CounterKind.Loyalty) shouldBe 1
            Plain.ogre.zone shouldBe Zone.Graveyard
            Plain.giant.zone shouldBe Zone.Graveyard
            Plain.bear.zone shouldBe Zone.Battlefield
            Plain.elf.zone shouldBe Zone.Battlefield
            bob.life shouldBe 20
            carol.life shouldBe 20
            varra.zone shouldBe Zone.Graveyard
        }
    }

    // CR 115.4: a player as the target: Carol and each creature she controls are dealt 6 damage; Bob's creature and planeswalker aren't
    @Test
    fun varraBurnsAPlayerAndTheirCreatures() = scenario(players = 3) {
        alice.battlefield(varra, counters = listOf(CounterKind.Loyalty to 10))
        bob.battlefield(Plain.walker, counters = listOf(CounterKind.Loyalty to 7))
        bob.battlefield(Plain.ogre)
        carol.battlefield(Plain.bear)
        alice.activates(varra, ability = 2, target = "carol")
        resolveAll()
        expect {
            carol.life shouldBe 14
            Plain.bear.zone shouldBe Zone.Graveyard
            Plain.ogre.zone shouldBe Zone.Battlefield
            Plain.walker.counters(CounterKind.Loyalty) shouldBe 7
            bob.life shouldBe 20
        }
    }

    // CR 614.1c, 122.6: it enters with seven hour counters; CR 504.1, 603.2: Alice's draw step draws one, its trigger another and removes two
    // counters (Bob's draw step, not hers, doesn't trigger it); CR 402.2, 514.1: the cleanup step discards her down to the five counters left,
    // and each discard loses her 1 life (CR 514.3a)
    @Test
    fun vigilDrawsAnExtraCardAndSetsTheHandSizeFromItsCounters() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(vigil, Plain.bear, Plain.ogre, Plain.giant, Plain.elf, Plain.turtle, Plain.wall)
        alice.library(Plain.flyer, Plain.dragon, Plain.golem)
        bob.library(Plain.idol)
        alice.casts(vigil)
        resolveAll()
        expect { vigil.counters(hour) shouldBe 7 }
        advanceTo(TurnStep.Draw, turn = 2)
        resolveAll()
        expect {
            bob.hand.size shouldBe 1
            vigil.counters(hour) shouldBe 7
        }
        advanceTo(TurnStep.Draw, turn = 3)
        resolveAll()
        expect {
            alice.hand.size shouldBe 8
            vigil.counters(hour) shouldBe 5
        }
        advanceTo(TurnStep.Cleanup, turn = 3)
        assertEquals(3, decision<Decision.ChooseObjects>().min)
        alice.chooses(Plain.bear, Plain.ogre, Plain.giant)
        resolveAll()
        expect {
            alice.hand.size shouldBe 5
            alice.life shouldBe 17
        }
    }

    // CR 608.2d: Carol, the target opponent, picks one of the two exiled creature cards as it resolves (Bob isn't asked); CR 110.2: the Giant
    // enters under her control, the other under Alice's
    @Test
    fun wagerLetsTheTargetOpponentTakeOneExiledCard() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.hand(wager)
        alice.library(Plain.ogre, Plain.study, Plain.giant, "Forest")
        alice.casts(wager, target = "carol")
        resolveAll()
        alice.chooses(Plain.ogre, Plain.giant)
        resolveAll()
        val pick = decision<Decision.ChooseObjects>()
        assertEquals(carol.id, pick.player)
        assertEquals(0, pick.min)
        carol.chooses(Plain.giant)
        resolveAll()
        expect {
            Plain.giant.controller shouldBe carol.id
            Plain.ogre.controller shouldBe alice.id
            alice.library.size shouldBe 2
        }
    }

    // CR 608.2d: the opponent may choose none: both exiled cards enter under Alice's control
    @Test
    fun wagersOpponentMayTakeNone() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.hand(wager)
        alice.library(Plain.ogre, Plain.giant)
        alice.casts(wager, target = "bob")
        resolveAll()
        alice.chooses(Plain.ogre, Plain.giant)
        resolveAll()
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        bob.chooses()
        resolveAll()
        expect {
            Plain.giant.controller shouldBe alice.id
            Plain.ogre.controller shouldBe alice.id
        }
    }

    // CR 510.2, 603.2: "that many" is the combat damage it dealt, 3 after the pump (CR 107.14)
    @Test
    fun prospectorGetsEnergyForTheDamageDealt() = scenario {
        alice.battlefield(prospector, "Forest")
        alice.hand(Plain.pump)
        turn(3, alice)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(prospector)
        alice.casts(Plain.pump, target = prospector)
        resolveAll()
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            bob.life shouldBe 17
            alice.counters(energy) shouldBe 3
        }
    }

    // CR 305.2: Bob, not the Orrery's controller, may play two lands on his turn, and no third; CR 603.4, 503.1: with no cards in hand at his
    // upkeep, he draws three
    @Test
    fun orreryGivesEachPlayerALandPlayAndRefillsAnEmptyHand() = scenario(players = 3) {
        alice.battlefield(orrery)
        bob.library("Forest", "Forest", "Forest", "Forest", "Forest")
        advanceTo(TurnStep.Upkeep, turn = 2)
        resolveAll()
        expect { bob.hand.size shouldBe 3 }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.plays("Forest")
        bob.plays("Forest")
        assertTrue(Engine.options(state, bob.id).filterIsInstance<Input.PlayLand>().isEmpty())
        expect { bob.battlefield.names.count { it == "Forest" } shouldBe 2 }
    }

    // CR 609.7a: the source is chosen as the ability resolves; CR 615.1a: all its damage to Alice this turn is prevented (both pings), while
    // another source's isn't
    @Test
    fun watchpostPreventsAChosenSourcesDamageAllTurn() = scenario {
        alice.battlefield(watchpost)
        alice.counters(energy, 2)
        bob.battlefield(mite, "Mountain", "Mountain", "Mountain")
        bob.hand(Plain.shock)
        turn(active = bob)
        bob.passes()
        alice.activates(watchpost)
        resolveAll()
        alice.chooses(mite)
        resolveAll()
        bob.activates(mite, target = "alice")
        resolveAll()
        bob.activates(mite, target = "alice")
        resolveAll()
        expect {
            alice.life shouldBe 20
            alice.counters(energy) shouldBe 0
        }
        bob.casts(Plain.shock, target = "alice")
        resolveAll()
        expect { alice.life shouldBe 18 }
    }

    // CR 701.20a: the artifact and the two cards before it are revealed: 3 damage; the cards under it stay
    @Test
    fun tinkeringDealsDamageForEachCardRevealed() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(tinkering)
        alice.library("Mountain", Plain.bear, Plain.idol, Plain.study)
        alice.casts(tinkering)
        resolveAll()
        expect {
            Plain.idol.zone shouldBe Zone.Battlefield
            alice.life shouldBe 17
            alice.library.size shouldBe 3
        }
    }

    // CR 701.20a: without an artifact the whole library is revealed, and each of its cards counts
    @Test
    fun tinkeringWithoutAnArtifactCountsTheWholeLibrary() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(tinkering)
        alice.library("Mountain", Plain.bear)
        alice.casts(tinkering)
        resolveAll()
        expect {
            alice.life shouldBe 18
            alice.library.size shouldBe 2
        }
    }

    // CR 701.20a: every land among the two revealed goes onto the battlefield with no choice asked, the other card into her hand
    @Test
    fun tamsaPutsTheRevealedLandsOntoTheBattlefieldAndTheRestInHand() = scenario {
        alice.battlefield(tamsa, counters = listOf(CounterKind.Loyalty to 5))
        alice.library("Forest", Plain.bear, "Island")
        alice.activates(tamsa, ability = 1)
        resolveAll()
        assertNull(pending)
        expect {
            alice.battlefield has "Forest"
            alice.hand has Plain.bear
            alice.library.size shouldBe 1
        }
    }

    // CR 110.1, 603.10a: Alice's Bear dying gives her {E}; Bob's Ogre and the Doom spells (not permanents) don't; CR 107.14, 601.2a, 608.2g:
    // six {E} pay for a free spell from the six cards looked at, the rest on the bottom
    @Test
    fun wonderGetsEnergyForYourPermanentsAndCastsALookedAtSpell() = scenario {
        alice.battlefield(wonder, Plain.bear, "Swamp", "Swamp")
        alice.counters(energy, 5)
        bob.battlefield(Plain.ogre)
        alice.hand(Plain.doom, Plain.doom)
        alice.library(Plain.study, "Island", "Island", "Island", "Island", "Island", Plain.elf)
        alice.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        expect { alice.counters(energy) shouldBe 6 }
        alice.casts(Plain.doom, target = Plain.ogre)
        resolveAll()
        expect { alice.counters(energy) shouldBe 6 }
        alice.activates(wonder)
        resolveAll()
        alice.chooses(Plain.study)
        resolveAll()
        expect {
            alice.counters(energy) shouldBe 0
            wonder.tapped shouldBe true
            Plain.study.zone shouldBe Zone.Graveyard
            alice.hand has Plain.elf
            alice.library.size shouldBe 5
        }
    }
}
