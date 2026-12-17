package arcanum.engine.sets.mh1

import arcanum.api.CardType
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** MH1 chunk 14, played: a type chosen as a spell resolves (card types), modes with shared creature types, a chosen creature type for
 * a buff and a sacrifice cost, the same for opponents over 3 players, hideaway and the leaves-the-battlefield trigger, piles over
 * 3 players, and a sacrificed creature naming a card to discard from a hand (3 players). */
class Mh1Chunk14MoveCountersReflexiveReplacementRevealScenariosTest {
    private val winding = Cards.invent("Mh1c14 Winding Way", "{1}{G}", "Sorcery",
        "Choose creature or land. Reveal the top four cards of your library. Put all cards of the chosen type revealed this way into your hand and the rest into your graveyard.")
    private val extinction = Cards.invent("Mh1c14 Return from Extinction", "{1}{B}", "Sorcery", """
        Choose one —
        • Return target creature card from your graveyard to your hand.
        • Return two target creature cards that share a creature type from your graveyard to your hand.
    """.trimIndent())
    private val etchings = Cards.invent("Mh1c14 Etchings of the Chosen", "{1}{W}{B}", "Enchantment", """
        As this enchantment enters, choose a creature type.
        Creatures you control of the chosen type get +1/+1.
        {1}, Sacrifice a creature of the chosen type: Target creature you control gains indestructible until end of turn. (Damage and effects that say "destroy" don't destroy it.)
    """.trimIndent())
    private val engineer = Cards.invent("Mh1c14 Plague Engineer", "{2}{B}", "Creature — Phyrexian Carrier", """
        Deathtouch
        As this creature enters, choose a creature type.
        Creatures of the chosen type your opponents control get -1/-1.
    """.trimIndent(), "2/2")
    private val watcher = Cards.invent("Mh1c14 Watcher for Tomorrow", "{1}{U}", "Creature — Human Wizard", """
        Hideaway 4 (When this creature enters, look at the top four cards of your library, exile one face down, then put the rest on the bottom in a random order.)
        This creature enters tapped.
        When this creature leaves the battlefield, put the exiled card into its owner's hand.
    """.trimIndent(), "2/1")
    private val fiction = Cards.invent("Mh1c14 Fact or Fiction", "{3}{U}", "Instant",
        "Reveal the top five cards of your library. An opponent separates those cards into two piles. Put one pile into your hand and the other into your graveyard.")
    private val therapist = Cards.invent("Mh1c14 Cabal Therapist", "{B}", "Creature — Horror", """
        Menace
        At the beginning of your first main phase, you may sacrifice a creature. When you do, choose a nonland card name, then target player reveals their hand and discards all cards with that name.
    """.trimIndent(), "1/1")
    private val doom = Cards.invent("Mh1c14 Doom", "{B}", "Instant", "Destroy target creature.")
    private val bolt = Cards.invent("Mh1c14 Spark", "{R}", "Instant", "You gain 1 life.")
    private val goblin = Cards.invent("Mh1c14 Goblin", "{R}", "Creature — Goblin", "", "2/2")
    private val elf = Cards.invent("Mh1c14 Elf", "{G}", "Creature — Elf", "", "1/1")
    private val elf2 = Cards.invent("Mh1c14 Elf Twin", "{G}", "Creature — Elf", "", "1/1")
    private val ox = Cards.invent("Mh1c14 Ox", "{1}{G}", "Creature — Ox", "", "2/2")
    private val zap = Cards.invent("Mh1c14 Zap", "{R}", "Instant", "Mh1c14 Zap deals 1 damage to any target.")

    // CR 205.2a, 608.2d: the chosen card type decides which revealed cards go to the hand (creature), the rest to the graveyard
    @Test
    fun windingWayTakesTheChosenCardTypeNotASubtype() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(winding)
        alice.library(elf, "Island", bolt, ox, "Swamp")
        alice.casts(winding)
        resolveAll()
        alice.answers(Answer.CardTypeChoice(CardType.Creature))
        resolveAll()
        expect {
            alice.hand.names.toSet() shouldBe setOf(elf, ox)
            alice.graveyard.names.toSet() shouldBe setOf("Island", bolt, winding)
            alice.library.names shouldBe listOf("Swamp")
        }
    }

    // CR 205.2a: choosing land puts only the land cards into the hand
    @Test
    fun windingWayWithLand() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(winding)
        alice.library(elf, "Island", bolt, "Swamp", ox)
        alice.casts(winding)
        resolveAll()
        alice.answers(Answer.CardTypeChoice(CardType.Land))
        resolveAll()
        expect {
            alice.hand.names.toSet() shouldBe setOf("Island", "Swamp")
            alice.graveyard.names.toSet() shouldBe setOf(elf, bolt, winding)
            alice.library.names shouldBe listOf(ox)
        }
    }

    // CR 700.2, 601.2c, 205.3m: mode 2 needs two creature cards that share a type
    @Test
    fun returnFromExtinctionTakesTwoThatShareAType() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(extinction)
        alice.graveyard(elf, elf2, ox)
        alice.casts(extinction, modes = listOf(1), targets = listOf(elf, elf2))
        resolveAll()
        expect {
            alice.hand has elf
            alice.hand has elf2
            alice.graveyard has ox
        }
    }

    // CR 601.2c: two creature cards of different types can't both be targeted
    @Test
    fun returnFromExtinctionRefusesTwoThatShareNoType() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(extinction)
        alice.graveyard(elf, ox)
        assertFailsWith<IllegalArgumentException> { alice.casts(extinction, modes = listOf(1), targets = listOf(elf, ox)) }
    }

    @Test
    fun returnFromExtinctionTakesOneCreatureCard() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(extinction)
        alice.graveyard(ox, elf)
        alice.casts(extinction, modes = listOf(0), targets = listOf(ox))
        resolveAll()
        expect {
            alice.hand has ox
            alice.graveyard has elf
        }
    }

    // CR 614.12, 613.4c, 602.2, 702.12: only the chosen type gets +1/+1; sacrificing one of the type makes another creature indestructible
    @Test
    fun etchingsBuffsAndProtectsTheChosenType() = scenario {
        alice.battlefield("Plains", "Swamp", "Plains", "Swamp", "Plains", elf, elf2, ox)
        alice.hand(etchings)
        alice.casts(etchings)
        resolveAll()
        alice.answers(Answer.SubtypeChoice(Subtype("Elf")))
        resolveAll()
        expect {
            elf.power shouldBe 2
            elf2.power shouldBe 2
            ox.power shouldBe 2
        }
        alice.activates(etchings, choosing = listOf(elf2), target = ox)
        resolveAll()
        expect {
            elf2.zone shouldBe arcanum.api.Zone.Graveyard
            ox.power shouldBe 2
            ox hasKeyword arcanum.api.Keyword.Indestructible
        }
    }

    // CR 614.12, 613.4c: over 3 players the -1/-1 reaches each opponent's creatures of the type, not Alice's own
    @Test
    fun plagueEngineerShrinksEveryOpponentsCreaturesOfTheType() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", goblin)
        bob.battlefield(goblin, elf)
        carol.battlefield(goblin)
        alice.hand(engineer)
        alice.casts(engineer)
        resolveAll()
        alice.answers(Answer.SubtypeChoice(Subtype("Goblin")))
        resolveAll()
        expect {
            alice.battlefield.names.count { it == goblin } shouldBe 1
            engineer.power shouldBe 2
        }
        val sizes = listOf(alice, bob, carol).map { p -> p.battlefield.names.filter { it == goblin }.size }
        assertTrue(sizes == listOf(1, 1, 1), "$sizes")
    }

    // CR 702.75a, 614.1c, 603.6c, 607.2e: hideaway hides a card, the creature enters tapped and, leaving, gives the card to its owner's hand
    @Test
    fun watcherHidesACardAndGivesItBackWhenItLeaves() = scenario {
        alice.battlefield("Island", "Island", "Swamp")
        alice.hand(watcher, doom)
        alice.library(bolt, ox, elf, "Island", "Swamp")
        alice.casts(watcher)
        resolveAll()
        alice.chooses(ox)
        resolveAll()
        expect {
            watcher.tapped shouldBe true
            ox.zone shouldBe arcanum.api.Zone.Exile
            alice.library.names.takeLast(3).toSet() shouldBe setOf(bolt, elf, "Island")
        }
        alice.casts(doom, targets = listOf(watcher))
        resolveAll()
        expect {
            alice.hand has ox
        }
    }

    // CR 701.20a, 800.4 (the controller picks the opponent): Carol separates five cards, Alice takes one pile, the other goes to the graveyard
    @Test
    fun factOrFictionOverThreePlayers() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(fiction)
        alice.library(elf, ox, bolt, "Island", "Swamp", "Forest")
        alice.casts(fiction)
        resolveAll()
        val who = pending as Decision.ChoosePlayer
        assertTrue(who.player == alice.id, "Alice chooses the opponent: $who")
        answer(Answer.Player(carol.id))
        resolveAll()
        val split = pending as Decision.ChooseObjects
        assertTrue(split.player == carol.id, "Carol separates the piles: $split")
        assertTrue(split.options.size == 5, "five cards revealed: ${split.options}")
        carol.chooses(elf, ox)
        alice.answers(Answer.Option("first"))
        resolveAll()
        expect {
            alice.hand.size shouldBe 2
            alice.graveyard.size shouldBe 4
            alice.library.names shouldBe listOf("Forest")
        }
    }

    // CR 603.12, 701.21, 201.3, 701.20: sacrificing a creature, then Bob reveals his hand and discards every card with the chosen name
    @Test
    fun cabalTherapistDiscardsEveryCardWithTheName() = scenario(players = 3) {
        turn(number = 1, active = alice, step = TurnStep.Upkeep)
        alice.battlefield(therapist, elf)
        bob.hand(zap, zap, bolt)
        carol.hand(zap)
        advanceTo(TurnStep.PrecombatMain)
        resolveAll()
        if (pending is Decision.May) alice.answers(Answer.YesNo(true))
        resolveAll()
        alice.chooses(elf)
        resolveAll()
        alice.answers(Answer.Targets(listOf(target("bob"))))
        resolveAll()
        answer(Answer.CardName(zap))
        resolveAll()
        expect {
            elf.zone shouldBe arcanum.api.Zone.Graveyard
            bob.hand.names shouldBe listOf(bolt)
            bob.graveyard.names.count { it == zap } shouldBe 2
            carol.hand has zap
        }
    }
}
