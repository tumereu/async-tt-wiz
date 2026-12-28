package arcanum.engine.sets.bfz

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.dgm.payIfAsked
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals

/*
 * BFZ chunk 09: lands that enter tapped, always or without two basic lands, some with an enters trigger or becoming a creature, and permanents
 * that enter with X counters.
 */
class BfzChunk09LandsAndReplacementScenariosTest {
    private val hollow = Cards.invent("Emberfern Hollow", null, "Land — Mountain Forest", """
        ({T}: Add {R} or {G}.)
        This land enters tapped unless you control two or more basic lands.
    """)
    private val overlook = Cards.invent("Jagfire Overlook", null, "Land", """
        This land enters tapped.
        When this land enters, target creature gets +1/+1 and gains first strike until end of turn.
        {T}: Add {R}.
    """)
    private val span = Cards.invent("Palestone Span", null, "Land", """
        This land enters tapped.
        When this land enters, target creature gets +1/+1 and gains vigilance until end of turn.
        {T}: Add {W}.
    """)
    private val cataract = Cards.invent("Slumbermist Cataract", null, "Land", """
        This land enters tapped.
        {T}: Add {G} or {U}.
        {2}{G}{U}: Until end of turn, this land becomes a 3/3 green and blue Elemental creature with hexproof. It's still a land.
    """)
    private val fissure = Cards.invent("Creepsoul Fissure", null, "Land", """
        This land enters tapped.
        {T}: Add {W} or {B}.
        {1}{W}{B}: Until end of turn, this land becomes a 2/3 white and black Elemental creature with lifelink. It's still a land.
    """)
    private val bog = Cards.invent("Gravesilt Bog", null, "Land", """
        This land enters tapped.
        When this land enters, you may put target creature card from your graveyard on top of your library.
        {T}: Add {B}.
    """)
    private val spawnling = Cards.invent("Boundless Spawnling", "{X}", "Creature — Eldrazi", "This creature enters with X +1/+1 counters on it.", "0/0")
    private val meadow = Cards.invent("Containment Meadow", "{X}{X}{W}{W}", "Enchantment", """
        This enchantment enters with X isolation counters on it.
        When this enchantment enters, for each isolation counter on it, exile up to one target nonland permanent an opponent controls until this enchantment leaves the battlefield.
    """)
    private val raise = Cards.invent("Bfz Ninth Raising", "{B}", "Sorcery", "Return target creature card from your graveyard to the battlefield.")
    private val sunder = Cards.invent("Bfz Ninth Sundering", "{W}", "Instant", "Destroy target enchantment.")
    private val isolation = CounterKind.Named("isolation")

    // ---- Two or more basic lands

    // CR 614.1c, 614.12: two basic lands you control, of any type, a tapped one included
    @Test
    fun aTypedLandEntersUntappedWithTwoBasics() = scenario {
        alice.battlefield("Island")
        alice.battlefield("Island", tapped = true)
        alice.hand(hollow)
        alice.plays(hollow)
        expect { hollow.tapped shouldBe false }
    }

    // CR 205.4c: a land with basic land types isn't basic without the supertype, so one like it on the battlefield doesn't count, nor do an
    // opponent's basic lands
    @Test
    fun nonbasicLandsAndOpponentsBasicsDontCount() = scenario(players = 3) {
        alice.battlefield("Forest", hollow, bog)
        bob.battlefield("Forest", "Mountain")
        carol.battlefield("Forest", "Mountain")
        alice.hand(hollow)
        alice.plays(hollow)
        // one of the two entered tapped, the other was there untapped
        expect { listOf(card(hollow, 0).tapped, card(hollow, 1).tapped).sortedBy { it } shouldBe listOf(false, true) }
    }

    // CR 305.6: the land has the mana abilities of both its basic land types, with no such ability in its text
    @Test
    fun aTypedLandAddsTheManaOfBothItsTypes() = scenario {
        alice.battlefield(hollow, Plain.bear)
        alice.hand(Plain.shock, Plain.growth, Plain.study, Plain.heal, Plain.doom)
        assertEquals(setOf<String?>(Plain.shock, Plain.growth), castable().toSet())
        alice.casts(Plain.growth, target = Plain.bear)
        resolveAll()
        expect {
            hollow.tapped shouldBe true
            Plain.bear.power shouldBe 3
        }
    }

    // ---- X counters

    // CR 107.3m, 614.1c: X as it was cast
    @Test
    fun theSpawnlingEntersWithXCounters() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(spawnling)
        alice.casts(spawnling, x = 3)
        resolveAll()
        expect {
            spawnling.counters(Plain.p1p1) shouldBe 3
            spawnling.power shouldBe 3
            spawnling.toughness shouldBe 3
        }
    }

    // CR 107.3m: not cast, X is 0; CR 704.5f: a 0/0 dies
    @Test
    fun theSpawnlingReturnedFromTheGraveyardDies() = scenario {
        alice.battlefield("Swamp")
        alice.graveyard(spawnling)
        alice.hand(raise)
        alice.casts(raise, target = spawnling)
        resolveAll()
        expect {
            alice.graveyard has spawnling
            alice.battlefield lacks spawnling
        }
    }

    // CR 601.2c, 603.3d: up to two targets, nonland permanents of any opponents; CR 610.3, 610.3c: both return under their owners' control as soon
    // as the enchantment leaves
    @Test
    fun theMeadowExilesOnePermanentForEachCounterUntilItLeaves() = scenario(players = 3) {
        alice.battlefield(*Array(7) { "Plains" })
        alice.battlefield(Plain.elf)
        bob.battlefield(Plain.bear, "Forest")
        carol.battlefield(Plain.idol, Plain.ogre)
        alice.hand(meadow, sunder)
        alice.casts(meadow, x = 2)
        allPass()
        val asked = decision<Decision.Targets>()
        assertEquals(0, asked.min)
        assertEquals(2, asked.max)
        assertEquals(setOf(target(Plain.bear), target(Plain.idol), target(Plain.ogre)), asked.options.toSet())
        targets(Plain.bear, Plain.idol)
        resolveAll()
        expect {
            meadow.counters(isolation) shouldBe 2
            bob.exile has Plain.bear
            carol.exile has Plain.idol
            carol.battlefield has Plain.ogre
        }
        alice.casts(sunder, target = meadow)
        resolveAll()
        expect {
            alice.graveyard has meadow
            bob.battlefield has Plain.bear
            carol.battlefield has Plain.idol
            Plain.bear.controller shouldBe bob.id
            Plain.idol.controller shouldBe carol.id
        }
    }

    // CR 610.3b: the enchantment left before its ability resolved: nothing is exiled
    @Test
    fun theMeadowGoneBeforeItsTriggerResolvesExilesNothing() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        bob.battlefield(Plain.bear, "Plains")
        alice.hand(meadow)
        bob.hand(sunder)
        alice.casts(meadow, x = 1)
        allPass()
        targets(Plain.bear)
        alice.passes()
        bob.casts(sunder, target = meadow)
        resolveAll()
        expect {
            alice.graveyard has meadow
            bob.battlefield has Plain.bear
            bob.exile lacks Plain.bear
        }
    }

    // ---- Lands with an enters trigger

    // CR 603.6a, 702.7b: the 3/3 with first strike kills the 3/3 blocker before it deals damage; CR 514.2: only this turn
    @Test
    fun theOverlookGivesFirstStrike() = scenario {
        alice.battlefield(Plain.bear)
        bob.battlefield(Plain.ogre)
        alice.hand(overlook)
        alice.plays(overlook)
        targets(Plain.bear)
        resolveAll()
        expect {
            overlook.tapped shouldBe true
            Plain.bear.power shouldBe 3
            Plain.bear.toughness shouldBe 3
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.ogre to Plain.bear)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.graveyard has Plain.ogre
            alice.battlefield has Plain.bear
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            Plain.bear.power shouldBe 2
            Plain.bear lacksKeyword Keyword.FirstStrike.kind
        }
    }

    // CR 702.20b: attacking doesn't tap it
    @Test
    fun theSpanGivesVigilance() = scenario {
        alice.battlefield(Plain.bear)
        alice.hand(span)
        alice.plays(span)
        resolveAll()
        hits(Plain.bear)
        expect {
            span.tapped shouldBe true
            Plain.bear.tapped shouldBe false
            bob.life shouldBe 17
        }
    }

    // CR 115.1d: a creature card in your own graveyard only; it becomes the top card
    @Test
    fun theBogPutsACreatureCardOnTop() = scenario {
        alice.graveyard(Plain.bear, Plain.shock)
        bob.graveyard(Plain.ogre)
        alice.library("Plains", "Island")
        alice.hand(bog)
        // the only legal target: chosen without asking
        alice.plays(bog)
        playOut(may = true)
        expect {
            bog.tapped shouldBe true
            alice.library.names shouldBe listOf<String?>(Plain.bear, "Plains", "Island")
            alice.graveyard lacks Plain.bear
        }
    }

    // CR 603.5: whether to do it is chosen as the ability resolves
    @Test
    fun theBogsTriggerMayBeDeclined() = scenario {
        alice.graveyard(Plain.bear)
        alice.library("Plains")
        alice.hand(bog)
        alice.plays(bog)
        playOut(may = false)
        expect {
            alice.graveyard has Plain.bear
            alice.library.names shouldBe listOf<String?>("Plains")
        }
    }

    // ---- Lands that become creatures

    // CR 205.1b, 613.4b: a 3/3 green and blue Elemental and still a land; CR 702.11b: an opponent can't target it, its controller can
    @Test
    fun theCataractHasHexproofWhileItIsACreature() = scenario {
        alice.battlefield(cataract, fissure, "Forest", "Island", "Swamp", "Swamp", "Plains", "Swamp", "Swamp", "Forest")
        alice.hand(Plain.growth)
        bob.battlefield("Swamp")
        bob.hand(Plain.doom)
        alice.activates(cataract, ability = 1, paying = listOf("Forest", "Island", "Swamp", "Swamp#1"))
        resolveAll()
        alice.activates(fissure, ability = 1, paying = listOf("Plains", "Swamp#2", "Swamp#3"))
        resolveAll()
        expect {
            cataract.types.toSet() shouldBe setOf(CardType.Land, CardType.Creature)
            cataract.subtypes shouldBe listOf(Subtype("Elemental"))
            cataract.colors.toSet() shouldBe setOf(Color.Green, Color.Blue)
            cataract.power shouldBe 3
            cataract.toughness shouldBe 3
        }
        alice.casts(Plain.growth, target = cataract)
        resolveAll()
        expect { cataract.power shouldBe 4 }
        alice.passes()
        bob.casts(Plain.doom)
        assertEquals(listOf(target(fissure)), decision<Decision.Targets>().options)
        targets(fissure)
        payIfAsked()
        resolveAll()
        expect { alice.graveyard has fissure }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            cataract.types shouldBe listOf(CardType.Land)
            cataract lacksKeyword Keyword.Hexproof.kind
        }
    }

    // CR 702.15b, 120.3f
    @Test
    fun theFissureGainsLifeWithItsDamage() = scenario {
        alice.battlefield(fissure, "Plains", "Swamp", "Swamp")
        alice.activates(fissure, ability = 1, paying = listOf("Plains", "Swamp", "Swamp#1"))
        resolveAll()
        expect {
            fissure.colors.toSet() shouldBe setOf(Color.White, Color.Black)
            fissure.power shouldBe 2
            fissure.toughness shouldBe 3
        }
        hits(fissure)
        expect {
            bob.life shouldBe 18
            alice.life shouldBe 22
        }
    }
}
