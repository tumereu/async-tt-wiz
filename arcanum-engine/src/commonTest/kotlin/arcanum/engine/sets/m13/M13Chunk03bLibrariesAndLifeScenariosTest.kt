package arcanum.engine.sets.m13

import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.ObjectId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Magic 2013 chunk 03, second part, in play: the invented names carry the oracle text of Elderscale Wurm, Void Stalker, Shimian Specter, Diabolic Revelation,
 * Gem of Becoming and Mwonvuli Beast Tracker. Elixir of Immortality is played in M14Chunk03bUnreadScenariosTest (Draught of Lasting Years).
 */
class M13Chunk03bLibrariesAndLifeScenariosTest {
    private val wurm = Cards.invent("Wardscale Wurm", "{4}{G}{G}{G}", "Creature — Wurm", """
        Trample
        When this creature enters, if your life total is less than 7, your life total becomes 7.
        As long as you have 7 or more life, damage that would reduce your life total to less than 7 reduces it to 7 instead.
    """, "7/7")
    private val lurker = Cards.invent("Hollowtide Lurker", "{1}{U}", "Creature — Elemental",
        "{2}{U}, {T}: Put this creature and target creature on top of their owners' libraries, then those players shuffle their libraries.", "2/1")
    private val specter = Cards.invent("Mournveil Specter", "{2}{B}{B}", "Creature — Specter", """
        Flying
        Whenever this creature deals combat damage to a player, that player reveals their hand. You choose a nonland card from it. Search that player's graveyard, hand, and library for all cards with the same name as that card and exile them. Then that player shuffles.
    """, "2/2")
    private val disclosure = Cards.invent("Umbral Disclosure", "{X}{3}{B}{B}", "Sorcery",
        "Search your library for up to X cards, put those cards into your hand, then shuffle.")
    private val prism = Cards.invent("Prism of Three Shores", "{3}", "Artifact",
        "{3}, {T}, Sacrifice this artifact: Search your library for an Island card, a Swamp card, and a Mountain card. Reveal those cards, put them into your hand, then shuffle.")
    private val tracker = Cards.invent("Fernhollow Tracker", "{1}{G}{G}", "Creature — Human Scout",
        "When this creature enters, search your library for a creature card with deathtouch, hexproof, reach, or trample and reveal it. Shuffle and put that card on top.", "2/1")

    private val strike = Cards.invent("Cinderfall Strike", "{3}{R}", "Instant", "Cinderfall Strike deals 5 damage to any target.")
    private val whisper = Cards.invent("Sapping Whisper", "{B}", "Instant", "Target player loses 2 life.")
    private val salve = Cards.invent("Hearthlit Salve", "{W}", "Instant", "You gain 5 life.")
    private val strand = Cards.invent("Mirefen Strand", null, "Land — Island Swamp", "({T}: Add {U} or {B}.)")
    private val watcher = Cards.invent("Archive Watcher M13", "{2}{U}", "Creature — Owl", "Whenever an opponent searches their library, put a +1/+1 counter on this creature.", "1/1")
    private val boar = Cards.invent("Nettleguard Boar", "{2}{G}", "Creature — Boar", "Hexproof from black", "3/2")
    private val elk = Cards.invent("Thicketstride Elk", "{2}{G}", "Creature — Elk", "Trample", "3/2")
    private val packmother = Cards.invent("Packmother of the Ferns", "{3}{G}", "Creature — Wolf", "Other creatures you control have trample.", "3/3")

    private fun Scenario.shuffles() = players.map { p -> applied.count { it is Change.Shuffle && it.player == p.id } }
    private fun Scenario.revealedNames() = applied.filterIsInstance<Change.Happened>().map { it.event }.filterIsInstance<GameEvent.Revealed>()
        .flatMap { it.ids }.map { id -> nameOf(state.objects.values.first { it.card == (id as ObjectId.Card).card }) }.toSet()
    /** The names of the cards the open choice offers. */
    private fun Scenario.offered() = decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }

    // ---- Wardscale Wurm (Elderscale Wurm)

    // CR 119.5: the difference is gained; CR 614.1a, 120.3a: then 5 damage takes none of it, and only yours is kept
    @Test
    fun wurmBringsYouToSevenAndKeepsYouThere() = scenario(players = 3) {
        alice.life = 3
        bob.life = 7
        alice.hand(wurm)
        alice.castsWithoutCosts(wurm)
        resolveAll()
        expect { alice.life shouldBe 7 }
        carol.hand(strike, strike)
        carol.castsWithoutCosts(strike, target = "alice")
        resolveAll()
        carol.castsWithoutCosts(strike, target = "bob")
        resolveAll()
        expect {
            alice.life shouldBe 7
            bob.life shouldBe 2
        }
    }

    // CR 603.4: at 7 life the ability doesn't trigger
    @Test
    fun wurmDoesntTriggerAtSeven() = scenario {
        alice.life = 7
        alice.hand(wurm)
        alice.castsWithoutCosts(wurm)
        allPass()
        assertTrue(state.stack.isEmpty())
        expect {
            alice.battlefield has wurm
            alice.life shouldBe 7
        }
    }

    // CR 603.4: checked again as it resolves: at 8 life by then, it does nothing (the life total doesn't become 7)
    @Test
    fun wurmsTriggerDoesNothingOnceYouHaveSeven() = scenario {
        alice.life = 3
        alice.hand(salve)
        alice.hand(wurm)
        alice.castsWithoutCosts(wurm)
        allPass()
        assertEquals(1, state.stack.size)
        alice.castsWithoutCosts(salve)
        resolveAll()
        expect { alice.life shouldBe 8 }
    }

    // CR 510.2, 120.3a: combat damage of two attackers is one event: 9 damage at 10 life leaves 7
    @Test
    fun wurmStopsTwoAttackersAtOnce() = scenario {
        alice.battlefield(wurm)
        alice.life = 10
        bob.battlefield(Plain.giant, Plain.dragon)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(Plain.giant, Plain.dragon, defender = "alice")
        advanceTo(TurnStep.EndOfCombat)
        expect { alice.life shouldBe 7 }
    }

    // CR 119.3, 614.1a: losing life isn't damage; and below 7 the ability is off, so damage counts in full
    @Test
    fun wurmDoesntStopLossOfLifeNorHelpBelowSeven() = scenario {
        alice.battlefield(wurm)
        alice.life = 7
        bob.hand(whisper, Plain.shock)
        bob.castsWithoutCosts(whisper, target = "alice")
        resolveAll()
        expect { alice.life shouldBe 5 }
        bob.castsWithoutCosts(Plain.shock, target = "alice")
        resolveAll()
        expect { alice.life shouldBe 3 }
    }

    // ---- Hollowtide Lurker (Void Stalker)

    // CR 400.3: to the libraries of their owners, whoever controls them; only those two players shuffle, and nothing is asked
    @Test
    fun lurkerTakesABorrowedCreatureToItsOwnersLibrary() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", lurker)
        carol.battlefield(Plain.bear)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(Plain.bear), duration = Duration.Indefinitely)
        players.forEach { it.library("Forest", "Forest") }
        alice.activates(lurker, target = Plain.bear)
        resolveAll()
        assertNull(pending)
        expect {
            alice.library has lurker
            carol.library has Plain.bear
            players.map { it.library.size } shouldBe listOf(3, 2, 3)
        }
        assertEquals(listOf(1, 0, 1), shuffles())
    }

    // CR 701.24a: one owner of both shuffles once; the order before the shuffle isn't asked
    @Test
    fun lurkerWithYourOwnCreature() = scenario {
        alice.battlefield("Island", "Island", "Island", lurker, Plain.bear)
        alice.library("Forest")
        alice.activates(lurker, target = Plain.bear)
        resolveAll()
        assertNull(pending)
        expect { alice.library.names.toSet() shouldBe setOf<String?>(lurker, Plain.bear, "Forest") }
        assertEquals(listOf(1, 0), shuffles())
    }

    // CR 113.7a, 400.7: destroyed in response, it stays in the graveyard; the target goes all the same, and "those players" are both owners (CR 608.2h)
    @Test
    fun lurkerGoneBeforeItsAbilityResolves() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", lurker)
        alice.library("Forest")
        bob.hand(Plain.doom)
        carol.battlefield(Plain.bear)
        alice.activates(lurker, target = Plain.bear)
        bob.castsWithoutCosts(Plain.doom, target = lurker)
        resolveAll()
        expect {
            alice.graveyard has lurker
            alice.library.names shouldBe listOf("Forest")
            carol.library has Plain.bear
        }
        assertEquals(listOf(1, 0, 1), shuffles())
    }

    // CR 608.2b: its only target gone, the ability does nothing
    @Test
    fun lurkerStaysWhenItsTargetIsGone() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", lurker)
        bob.hand(Plain.doom)
        carol.battlefield(Plain.bear)
        alice.activates(lurker, target = Plain.bear)
        bob.castsWithoutCosts(Plain.doom, target = Plain.bear)
        resolveAll()
        expect {
            alice.battlefield has lurker
            carol.graveyard has Plain.bear
        }
        assertEquals(listOf(0, 0, 0), shuffles())
    }

    // ---- Mournveil Specter (Shimian Specter)

    /** Alice's Specter deals combat damage to Carol; its ability is on the Stack. */
    private fun Scenario.specterHitsCarol() {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(specter, defender = "carol")
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
    }

    // CR 608.2c, 201.2a: the cards named like the chosen card, in the damaged player's zones only; not those named like the Specter. CR 701.23b: the
    // one in the graveyard must be among those found
    @Test
    fun specterExilesTheChosenCardsNamesakes() = scenario(players = 3) {
        alice.battlefield(specter)
        bob.hand(Plain.bear)
        bob.graveyard(Plain.bear)
        carol.hand(Plain.bear, Plain.elf, "Forest")
        carol.graveyard(Plain.bear, specter)
        carol.library(Plain.bear, Plain.elf, specter)
        specterHitsCarol()
        assertEquals(alice.id, decision<Decision.ChooseObjects>().player)
        assertEquals(setOf<String?>(Plain.bear, Plain.elf), offered().toSet())
        alice.chooses(Plain.bear)
        resolveAll()
        assertEquals(List<String?>(3) { Plain.bear }, offered())
        assertEquals(setOf(Zone.Graveyard, Zone.Hand, Zone.Library), decision<Decision.ChooseObjects>().options.map { state.objOrThrow(it).zone }.toSet())
        assertFailsWith<IllegalArgumentException> { alice.chooses() }
        alice.chooses(Plain.bear, Plain.bear, Plain.bear)
        resolveAll()
        assertNull(pending)
        expect {
            carol.life shouldBe 18
            carol.exile.names shouldBe List<String?>(3) { Plain.bear }
            carol.graveyard.names shouldBe listOf(specter)
            carol.hand.names.toSet() shouldBe setOf<String?>(Plain.elf, "Forest")
            carol.library.names.toSet() shouldBe setOf<String?>(Plain.elf, specter)
            bob.hand has Plain.bear
            bob.graveyard has Plain.bear
        }
        assertEquals(listOf(0, 0, 1), shuffles())
    }

    // CR 609.3, 701.23c: with only lands in the hand no card is chosen, so there is no name to look for (not the Specter's own either): nothing is found,
    // and the library is searched and shuffled all the same
    @Test
    fun specterFindsNothingWithoutANonlandCard() = scenario(players = 3) {
        alice.battlefield(specter)
        carol.hand("Forest", "Swamp")
        carol.graveyard(specter, "Forest")
        carol.library(specter, "Forest")
        specterHitsCarol()
        assertNull(pending)
        expect {
            carol.exile.isEmpty()
            carol.hand.size shouldBe 2
            carol.graveyard.size shouldBe 2
            carol.library.size shouldBe 2
        }
        assertEquals(listOf(0, 0, 1), shuffles())
    }

    // ---- Umbral Disclosure (Diabolic Revelation)

    // CR 701.23d, 107.1c: up to three, so two will do; CR 701.23e: they aren't revealed
    @Test
    fun disclosureFindsFewerThanX() = scenario {
        alice.hand(disclosure)
        alice.library("Island", Plain.bear, Plain.idol, "Forest", Plain.shock)
        alice.castsWithoutCosts(disclosure, x = 3)
        resolveAll()
        val asked = decision<Decision.ChooseObjects>()
        assertEquals(0 to 3, asked.min to asked.max)
        assertEquals(5, asked.options.size)
        alice.chooses(Plain.bear, Plain.idol)
        resolveAll()
        expect {
            alice.hand.names.toSet() shouldBe setOf<String?>(Plain.bear, Plain.idol)
            alice.library.size shouldBe 3
        }
        assertEquals(emptySet(), revealedNames())
        assertEquals(listOf(1, 0), shuffles())
    }

    // CR 609.3: an X beyond the library's size takes the whole library; CR 107.3b: X = 0 asks nothing, and the library is shuffled all the same
    @Test
    fun disclosureWithALargeAndAZeroX() = scenario {
        alice.hand(disclosure, disclosure)
        alice.library("Island", Plain.bear)
        alice.castsWithoutCosts(disclosure, x = 0)
        resolveAll()
        assertNull(pending)
        expect { alice.library.size shouldBe 2 }
        assertEquals(listOf(1, 0), shuffles())
        alice.castsWithoutCosts(disclosure, x = 5)
        resolveAll()
        alice.chooses("Island", Plain.bear)
        resolveAll()
        expect {
            alice.library.isEmpty()
            alice.hand.names.toSet() shouldBe setOf<String?>("Island", Plain.bear)
        }
    }

    // ---- Prism of Three Shores (Gem of Becoming)

    // CR 701.23h: one search for the three, so each opponent's watcher triggers once; CR 701.20a: revealed
    @Test
    fun prismFindsOneOfEach() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Forest", prism)
        bob.battlefield(watcher)
        carol.battlefield(watcher)
        alice.library("Forest", "Island", "Swamp", "Mountain", "Plains")
        alice.activates(prism)
        playOut("Island", "Swamp", "Mountain")
        expect {
            alice.hand.names.toSet() shouldBe setOf<String?>("Island", "Swamp", "Mountain")
            alice.library.names.toSet() shouldBe setOf<String?>("Forest", "Plains")
            alice.graveyard has prism
            card(watcher, 0).counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
            card(watcher, 1).counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
        }
        assertEquals(setOf<String?>("Island", "Swamp", "Mountain"), revealedNames())
        assertEquals(listOf(1, 0, 0), shuffles())
    }

    // CR 205.3i: a nonbasic Island is an Island card; CR 701.23h: found as the Island, it isn't the Swamp too; CR 701.23b: the Swamp may be left
    @Test
    fun prismFindsADualLandOnceAndMayLeaveOne() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", prism)
        alice.library(strand, "Swamp", "Mountain", "Plains")
        alice.activates(prism)
        resolveAll()
        assertEquals(listOf<String?>(strand), offered())
        alice.chooses(strand)
        resolveAll()
        assertEquals(listOf<String?>("Swamp"), offered())
        alice.chooses()
        resolveAll()
        assertEquals(listOf<String?>("Mountain"), offered())
        alice.chooses("Mountain")
        resolveAll()
        expect {
            alice.hand.names.toSet() shouldBe setOf<String?>(strand, "Mountain")
            alice.library.names.toSet() shouldBe setOf<String?>("Swamp", "Plains")
        }
    }

    // ---- Fernhollow Tracker (Mwonvuli Beast Tracker)

    // CR 702.11e: "hexproof from black" is hexproof; a creature that gives others trample has none; CR 701.24b: the found card is on top after the shuffle
    @Test
    fun trackerFindsACreatureWithOneOfTheAbilities() = scenario {
        alice.hand(tracker)
        alice.library(Plain.bear, "Forest", elk, packmother, Plain.shock, boar)
        alice.castsWithoutCosts(tracker)
        resolveAll()
        assertEquals(setOf<String?>(elk, boar), offered().toSet())
        alice.chooses(boar)
        resolveAll()
        expect {
            alice.library.names.first() shouldBe boar
            alice.library.size shouldBe 6
        }
        assertEquals(setOf<String?>(boar), revealedNames())
        assertEquals(listOf(1, 0), shuffles())
    }

    // CR 701.23b: it may be left unfound; the library is shuffled all the same
    @Test
    fun trackerMayFindNothing() = scenario {
        alice.hand(tracker)
        alice.library(Plain.bear, elk, "Forest")
        alice.castsWithoutCosts(tracker)
        resolveAll()
        alice.chooses()
        resolveAll()
        expect { alice.library.names.toSet() shouldBe setOf<String?>(Plain.bear, elk, "Forest") }
        assertEquals(emptySet(), revealedNames())
        assertEquals(listOf(1, 0), shuffles())
    }
}
