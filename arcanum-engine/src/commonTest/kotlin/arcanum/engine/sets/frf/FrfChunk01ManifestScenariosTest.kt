package arcanum.engine.sets.frf

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.ObjectMark
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.RandomKind
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** FRF chunk 01: what happens to a card just manifested (counters, an enchantment that becomes an Aura on it), piles shuffled and manifested. */
class FrfChunk01ManifestScenariosTest {
    private val cry = Cards.invent("Cry of the Deep Wilds", "{X}{G}{G}", "Sorcery",
        "Manifest the top card of your library, then put X +1/+1 counters on it.")
    private val shroud = Cards.invent("Shroud of Hushed Skies", "{1}{U}{U}", "Enchantment",
        "When this enchantment enters, it becomes an Aura with enchant creature. Manifest the top card of your library and attach this enchantment to it.\n" +
            "Enchanted creature has flying and hexproof.")
    private val fold = Cards.invent("Fold the Waking World", "{1}{U}", "Instant",
        "Exile target creature. Its controller manifests the top card of their library.")
    private val inscribe = Cards.invent("Inscribe a Stranger", "{2}{U}", "Sorcery",
        "Look at the top two cards of your library. Manifest one of those cards, then put the other on the top or bottom of your library.")
    private val press = Cards.invent("Press the Nameless Dead", "{5}{B}{B}", "Sorcery",
        "Exile all creature cards from target player's graveyard in a face-down pile, shuffle that pile, then manifest those cards.")
    private val disciple = Cards.invent("Twinmask Disciple", "{2}{U}", "Creature — Human Monk",
        "This creature can't be blocked as long as you control no other creatures.\n" +
            "When this creature deals combat damage to a player, exile it and the top card of your library in a face-down pile, shuffle that pile, " +
            "then manifest those cards.", "2/3")
    private val crusher = Cards.invent("Dunehorn Crusher", "{5}{G}{G}", "Creature — Beast",
        "Whenever this creature deals combat damage to one or more blocking creatures, manifest the top card of your library.", "6/6")
    private val doctrine = Cards.invent("Doctrine of Hidden Faces", "{1}{W}", "Enchantment",
        "Whenever a permanent you control is turned face up, you gain 1 life for each creature you control.\n" +
            "{3}{W}: Manifest the top card of your library.")
    private val priest = Cards.invent("Kherun Blood Priest", "{B}", "Creature — Human Cleric",
        "{1}{B}, {T}, Sacrifice another creature: Manifest the top card of your library.", "0/2")
    private val colossus = Cards.invent("Hollowgrove Colossus", "{3}{G}{G}", "Creature — Elemental",
        "At the beginning of your end step, manifest the top card of your library.\n" +
            "Sacrifice this creature: Until end of turn, face-up nontoken creatures you control gain \"When this creature dies, manifest the top card of your library.\"", "4/4")
    private val twin = Cards.invent("Borrowed Likeness Rite", "{0}", "Sorcery", "Create a token that's a copy of target creature.")
    private val shatter = Cards.invent("Hushbreak", "{W}", "Instant", "Destroy target enchantment.")
    /** A card that would be exiled goes to its owner's graveyard instead (CR 614.1a). */
    private val noExile = Cards.define("Warden of Open Graves", CardDefinition(Layout.Normal, listOf(FaceDefinition("Warden of Open Graves",
        types = listOf(CardType.Enchantment), abilities = listOf(Ability.Static(listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Any, to = Zone.Exile),
            modify = listOf(Modification.ChangeDestination(Destination(Zone.Graveyard))))), affects = Affected.Objects(Objects.Self)))))))

    private fun Scenario.faceDown(): List<ObjectId> = state.battlefield.filter { state.objOrThrow(it).faceDown }
    private fun Scenario.manifested(name: String): Boolean = state.objOrThrow(card(name)).let { it.faceDown && ObjectMark.Manifested in it.marks }
    private fun Scenario.names(ids: List<ObjectId>): List<String?> = ids.map { nameOf(state.objOrThrow(it)) }
    private fun Scenario.host(aura: String): TargetRef? = state.objOrThrow(card(aura)).attachedTo

    /** The next shuffle leaves the objects in the reverse of the order they had. */
    private fun Scenario.shuffleReverses() = random({ kind: RandomKind -> Answer.RandomObjects((kind as RandomKind.Objects).among.reversed()) })

    // CR 608.2c, 107.3a: X counters on the manifested 2/2, which it keeps when it is turned face up for its mana cost (CR 701.40b, 708.8)
    @Test
    fun countersGoOnTheManifestedCreatureAndStay() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.library(Plain.elf, "Island")
        alice.hand(cry)
        alice.casts(cry, x = 3)
        allPass()
        assertTrue(manifested(Plain.elf))
        expect {
            card(Plain.elf).power shouldBe 5
            alice.graveyard has cry
            alice.library.size shouldBe 1
        }
        alice.takesSpecialAction(Plain.elf, "manifested")
        playOut()
        expect {
            card(Plain.elf).power shouldBe 4
            card(Plain.elf).counters(Plain.p1p1) shouldBe 3
        }
    }

    // CR 107.3a: with X = 0 it still manifests a 2/2; CR 609.3: with an empty library there is nothing to manifest nor to put counters on
    @Test
    fun noCountersAndNoLibrary() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.library(Plain.ogre)
        alice.hand(cry, cry)
        alice.casts(cry, x = 0)
        allPass()
        expect {
            card(Plain.ogre).power shouldBe 2
            card(Plain.ogre).counters(Plain.p1p1) shouldBe 0
        }
        alice.casts(cry, x = 1)
        allPass()
        assertEquals(1, faceDown().size)
        expect { alice.graveyard.size shouldBe 2 }
    }

    // CR 303.4: no Aura until its trigger resolves, so it is cast without a target and stays meanwhile; then it is attached to the manifested
    // creature (CR 701.3a), stays on it as it's turned face up (CR 708.8), and goes to the graveyard once it is gone (CR 704.5m)
    @Test
    fun theEnchantmentBecomesAnAuraOnTheManifestedCreature() = scenario {
        alice.battlefield("Island", "Island", "Island", "Forest", "Forest")
        bob.battlefield("Swamp")
        alice.library(Plain.bear, "Island")
        alice.hand(shroud)
        alice.casts(shroud, paying = listOf("Island", "Island#1", "Island#2"))
        resolve()
        expect {
            card(shroud).zone shouldBe Zone.Battlefield
            card(shroud).subtypes shouldBe emptyList()
        }
        resolve()
        assertTrue(manifested(Plain.bear))
        assertEquals<TargetRef?>(TargetRef.Object(card(Plain.bear)), host(shroud))
        expect {
            card(shroud).subtypes shouldBe listOf(Subtype("Aura"))
            card(shroud).types shouldBe listOf(CardType.Enchantment)
            card(Plain.bear) hasKeyword Keyword.Flying.kind
            card(Plain.bear) hasKeyword Keyword.Hexproof.kind
        }
        alice.takesSpecialAction(Plain.bear, "manifested")
        playOut()
        assertFalse(state.objOrThrow(card(Plain.bear)).faceDown)
        assertEquals<TargetRef?>(TargetRef.Object(card(Plain.bear)), host(shroud))
        expect { Plain.bear hasKeyword Keyword.Flying.kind }
    }

    // CR 704.5m: once the creature it was put on is destroyed, the Aura goes to its owner's graveyard, where it is no Aura any more (CR 400.7)
    @Test
    fun theAuraFollowsItsCreatureToTheGraveyard() = scenario {
        alice.battlefield("Island", "Island", "Island", "Swamp")
        alice.library(Plain.bear, "Island")
        alice.hand(shroud, Plain.doom)
        alice.casts(shroud, paying = listOf("Island", "Island#1", "Island#2"))
        playOut()
        alice.casts(Plain.doom, target = Plain.bear)
        playOut()
        expect {
            alice.graveyard has Plain.bear
            alice.graveyard has shroud
            card(shroud).subtypes shouldBe emptyList()
        }
    }

    // CR 704.5m: with an empty library it is an Aura attached to nothing
    @Test
    fun withNothingToManifestTheAuraIsLost() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(shroud)
        alice.casts(shroud)
        playOut()
        assertTrue(faceDown().isEmpty())
        expect { alice.graveyard has shroud }
    }

    // CR 608.2c, 400.7: destroyed in response, its trigger still manifests; the card in the graveyard is a new object the trigger doesn't change
    @Test
    fun destroyedInResponseTheTopCardIsStillManifested() = scenario {
        alice.battlefield("Island", "Island", "Island", "Plains")
        alice.library(Plain.bear, "Island")
        alice.hand(shroud, shatter)
        alice.casts(shroud, paying = listOf("Island", "Island#1", "Island#2"))
        resolve()
        alice.casts(shatter, target = shroud)
        playOut()
        assertTrue(manifested(Plain.bear))
        expect {
            card(shroud).zone shouldBe Zone.Graveyard
            card(shroud).subtypes shouldBe emptyList()
            card(Plain.bear) lacksKeyword Keyword.Flying.kind
        }
    }

    // CR 608.2h, 701.40a, 110.2a: the controller the creature had manifests their own top card and controls it; its owner only gets the card exiled
    @Test
    fun theExiledCreaturesControllerManifests() = scenario(players = 3) {
        alice.battlefield("Island", "Island")
        carol.battlefield(Plain.giant)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(Plain.giant), duration = Duration.Indefinitely)
        players.forEach { it.library(if (it.id == bob.id) Plain.ogre else "Forest", "Island") }
        alice.hand(fold)
        alice.casts(fold, target = Plain.giant)
        playOut()
        assertEquals(listOf<String?>(Plain.ogre), names(faceDown()))
        expect {
            carol.exile has Plain.giant
            card(Plain.ogre).controller shouldBe bob.id
            card(Plain.ogre).power shouldBe 2
            alice.library.size shouldBe 2
            bob.library.size shouldBe 1
            carol.library.size shouldBe 2
        }
    }

    // CR 608.2d: which of the two is manifested, then where the other goes, are chosen as it resolves
    @Test
    fun theOtherCardGoesOnTheTopOrTheBottom() {
        for ((where, left) in listOf("top" to listOf<String?>("Swamp", "Plains"), "bottom" to listOf<String?>("Plains", "Swamp"))) scenario {
            alice.battlefield("Island", "Island", "Island")
            alice.library("Swamp", Plain.ogre, "Plains")
            alice.hand(inscribe)
            alice.casts(inscribe)
            allPass()
            alice.chooses(Plain.ogre)
            assertTrue(manifested(Plain.ogre))
            assertEquals(alice.id, decision<Decision.ChooseOption>().player)
            answer(Answer.Option(where))
            playOut()
            assertNull(pending)
            expect { alice.library.names shouldBe left }
        }
    }

    // CR 609.3: the only card of the library is manifested; there is no other, so nothing is asked about it
    @Test
    fun withOneCardThereIsNoOther() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.library(Plain.ogre)
        alice.hand(inscribe)
        alice.casts(inscribe)
        playOut(Plain.ogre)
        assertNull(pending)
        assertTrue(manifested(Plain.ogre))
        expect { alice.library.size shouldBe 0 }
    }

    // CR 701.24a: the creature cards of the target player only, in a random order; CR 110.2a: under your control; CR 400.3, 708.9: one that dies
    // goes to its owner's graveyard
    @Test
    fun aGraveyardsCreaturesAreShuffledAndManifestedUnderYourControl() = scenario(players = 3) {
        alice.battlefield(*Array(8) { "Swamp" })
        bob.graveyard(Plain.bear, "Forest", Plain.ogre, Plain.giant)
        carol.graveyard(Plain.elf)
        alice.hand(press, Plain.doom)
        shuffleReverses()
        alice.casts(press, target = "bob")
        playOut()
        assertEquals(listOf<String?>(Plain.giant, Plain.ogre, Plain.bear), names(faceDown()))
        assertTrue(listOf(Plain.bear, Plain.ogre, Plain.giant).all { manifested(it) })
        expect {
            card(Plain.giant).controller shouldBe alice.id
            card(Plain.giant).power shouldBe 2
            bob.graveyard.names shouldBe listOf<String?>("Forest")
            carol.graveyard has Plain.elf
            bob.exile.size shouldBe 0
        }
        alice.casts(Plain.doom, target = Plain.giant)
        playOut()
        expect { bob.graveyard has Plain.giant }
    }

    // CR 614.6: cards a replacement effect keeps out of exile are in no pile, so none of them is manifested
    @Test
    fun cardsKeptOutOfExileArentManifested() = scenario {
        alice.battlefield(*Array(7) { "Swamp" })
        alice.battlefield(noExile)
        bob.graveyard(Plain.bear, Plain.ogre)
        alice.hand(press)
        alice.casts(press, target = "bob")
        playOut()
        assertTrue(faceDown().isEmpty())
        expect { bob.graveyard.size shouldBe 2 }
    }

    // CR 701.24a, 701.40a: it and the top card come back face down as 2/2 creatures, in the shuffled order
    @Test
    fun theDiscipleAndTheTopCardAreManifested() {
        for (reversed in listOf(false, true)) scenario {
            alice.battlefield(disciple)
            alice.library(Plain.giant, "Island")
            bob.library("Island", "Island")
            if (reversed) shuffleReverses() else random({ kind: RandomKind -> Answer.RandomObjects((kind as RandomKind.Objects).among) })
            hits(disciple)
            val order = listOf<String?>(disciple, Plain.giant)
            assertEquals(if (reversed) order.reversed() else order, names(faceDown()))
            expect {
                bob.life shouldBe 18
                card(disciple).power shouldBe 2
                card(disciple).toughness shouldBe 2
                alice.exile.size shouldBe 0
                alice.library.size shouldBe 1
            }
        }
    }

    // CR 109.5: "your library" is that of the player who controls it; CR 110.2a: that player controls both, though another owns one
    @Test
    fun aStolenDiscipleTakesItsControllersTopCard() = scenario(players = 3) {
        carol.battlefield(disciple)
        effect(alice, Mechanic.ControlledBy(Players.You), Mechanic.GainAbilities(listOf(Keyword.Haste)), on = listOf(disciple), duration = Duration.Indefinitely)
        players.forEach { it.library(if (it.id == alice.id) Plain.giant else "Forest", "Island") }
        hits(disciple)
        assertEquals(setOf<String?>(disciple, Plain.giant), names(faceDown()).toSet())
        expect {
            card(disciple).controller shouldBe alice.id
            card(Plain.giant).controller shouldBe alice.id
            carol.library.size shouldBe 2
        }
    }

    // CR 400.7: once it has died it is a new object the trigger doesn't find: only the top card is exiled and manifested
    @Test
    fun killedInResponseOnlyTheTopCardIsManifested() = scenario {
        alice.battlefield(disciple, "Swamp")
        alice.library(Plain.giant, "Island")
        alice.hand(Plain.doom)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(disciple)
        advanceTo(TurnStep.CombatDamage)
        alice.casts(Plain.doom, target = disciple)
        playOut()
        assertEquals(listOf<String?>(Plain.giant), names(faceDown()))
        expect { alice.graveyard has disciple }
    }

    // CR 111.8: a token exiled can't come back; the top card is manifested; CR 609.3: with an empty library the creature alone is
    @Test
    fun aTokenDoesntComeBackAndAnEmptyLibraryGivesNoCard() {
        scenario {
            alice.battlefield(disciple)
            alice.library(Plain.giant, "Island", "Island", "Island")
            players.last().library("Island", "Island", "Island")
            alice.hand(twin)
            alice.casts(twin, target = disciple)
            playOut()
            val token = state.battlefield.single { state.objOrThrow(it).token }
            advanceTo(TurnStep.PrecombatMain, turn = 3)
            val top = state.zone(Zone.Library, alice.id).first()
            advanceTo(TurnStep.DeclareAttackers)
            perform(Input.DeclareAttackers(alice.id, listOf(Attack(token, TargetRef.Player(bob.id)))))
            advanceTo(TurnStep.CombatDamage)
            playOut()
            assertEquals(1, faceDown().size)
            assertFalse(top in state.zone(Zone.Library, alice.id))
            assertTrue(state.battlefield.none { state.objOrThrow(it).token })
        }
        scenario {
            alice.battlefield(disciple)
            hits(disciple)
            assertEquals(listOf<String?>(disciple), names(faceDown()))
        }
    }

    // CR 603.2c: damage to two blockers is one trigger
    @Test
    fun damageToTwoBlockersManifestsOnce() = scenario {
        alice.battlefield(crusher)
        alice.library(Plain.giant, "Island")
        bob.battlefield(Plain.bear, Plain.ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(crusher)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.bear to crusher, Plain.ogre to crusher)
        while (pending !is Decision.Divide) passPriority()
        divideAsSuggested()
        playOut()
        assertEquals(listOf<String?>(Plain.giant), names(faceDown()))
    }

    // CR 708.8, 608.2h: a manifested creature turned face up is a permanent turned face up; the creatures are counted as the trigger resolves
    @Test
    fun turningAManifestedCreatureUpGainsLifeForEachCreature() = scenario {
        alice.battlefield(doctrine, Plain.bear, "Plains", "Plains", "Plains", "Plains", "Forest")
        bob.battlefield(Plain.ogre)
        alice.library(Plain.elf, "Island")
        alice.activates(doctrine, paying = listOf("Plains", "Plains#1", "Plains#2", "Plains#3"))
        playOut()
        assertTrue(manifested(Plain.elf))
        alice.takesSpecialAction(Plain.elf, "manifested")
        playOut()
        expect { alice.life shouldBe 22 }
    }

    // CR 701.21a: another creature you control is sacrificed; an opponent's can't be
    @Test
    fun thePriestSacrificesOnlyYourCreatures() {
        scenario {
            alice.battlefield(priest, Plain.bear, "Swamp", "Swamp")
            bob.battlefield(Plain.ogre)
            alice.library(Plain.giant, "Island")
            alice.activates(priest)
            playOut(Plain.ogre, Plain.bear)
            assertEquals(listOf<String?>(Plain.giant), names(faceDown()))
            expect {
                alice.graveyard has Plain.bear
                bob.battlefield has Plain.ogre
            }
        }
        scenario {
            alice.battlefield(priest, "Swamp", "Swamp")
            bob.battlefield(Plain.ogre)
            assertFails { alice.activates(priest) }
        }
    }

    // CR 611.2c, 111.1: only creatures face up and nontoken as it resolves gain the ability, a face-down one doesn't; CR 603.10a: it triggers as the
    // creature dies
    @Test
    fun faceUpNontokenCreaturesManifestAsTheyDie() = scenario {
        alice.battlefield(colossus, Plain.bear, "Swamp", "Swamp")
        alice.battlefield(Plain.ogre, faceDown = true)
        alice.library(Plain.giant, Plain.elf, "Island")
        alice.hand(Plain.doom, Plain.doom)
        alice.activates(colossus)
        playOut()
        alice.casts(Plain.doom, target = Plain.ogre)
        playOut()
        expect { alice.library.size shouldBe 3 }
        alice.casts(Plain.doom, target = Plain.bear)
        playOut()
        assertEquals(listOf<String?>(Plain.giant), names(faceDown()))
        expect { alice.library.size shouldBe 2 }
    }
}
