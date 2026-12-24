package arcanum.engine.sets.rix

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.unblocked
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The RIX Auras, Equipment, fight and raid cards in play: the invented names carry the oracle text of Curious Obsession, See Red, Tilonalli's
 * Crown, Dead Man's Chest, Journey to Eternity, Captain's Hook, Cherished Hatchling, Golden Guardian and Protean Raider. The chunk's other
 * cards play as wordings other sets already play and are parser tests only.
 */
class RixChunk02EnchantEquipFightRaidScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val squire = Cards.invent("Gilded Squire", "{1}{W}", "Creature — Human Soldier", "", "2/2")
    private val ram = Cards.invent("Golden Ram", "{2}{W}", "Creature — Goat", "", "3/3")
    private val jackal = Cards.invent("Sunlit Jackal", "{B}", "Creature — Jackal", "", "1/1")
    private val lion = Cards.invent("Rustmane Lion", "{4}{W}", "Creature — Cat", "", "5/5")
    private val raptor = Cards.invent("Cinderhide Raptor", "{2}{R}", "Creature — Dinosaur", "", "4/3")
    private val spitebolt = Cards.invent("Spitebolt", "{R}", "Instant", "Spitebolt deals 2 damage to target creature.")
    private val writ = Cards.invent("Coffin Writ", "{1}{B}", "Instant", "Destroy target creature.")
    private val rustWrit = Cards.invent("Rust Writ", "{1}{R}", "Instant", "Destroy target artifact.")

    private val fascination = Cards.invent("Prying Fascination", "{U}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +1/+1 and has "Whenever this creature deals combat damage to a player, you may draw a card."
        At the beginning of your end step, if you didn't attack with a creature this turn, sacrifice this Aura.
    """)
    private val crimson = Cards.invent("Seeing Crimson", "{1}{R}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +2/+1 and has first strike.
        At the beginning of your end step, if you didn't attack with a creature this turn, sacrifice this Aura.
    """)
    private val diadem = Cards.invent("Sunforger's Diadem", "{1}{R}", "Enchantment — Aura", """
        Enchant creature
        When this Aura enters, it deals 1 damage to enchanted creature.
        Enchanted creature gets +3/+0 and has trample.
    """)
    private val coffer = Cards.invent("Drowned Man's Coffer", "{1}{B}", "Enchantment — Aura", """
        Enchant creature an opponent controls
        When enchanted creature dies, exile cards equal to its power from the top of its owner's library. You may cast spells from among those cards for as long as they remain exiled, and mana of any type can be spent to cast them.
    """)
    private val pilgrimage = Cards.inventFaces("Transform",
        face("Pilgrimage Past Death", "{1}{B}{G}", "Legendary Enchantment — Aura", """
            Enchant creature you control
            When enchanted creature dies, return it to the battlefield under your control, then return this card to the battlefield transformed under your control.
        """.trimIndent(), null, null, null),
        face("Vault of the Undying", null, "Legendary Land", """
            (Transforms from Pilgrimage Past Death.)
            {T}: Add one mana of any color.
            {3}{B}{G}, {T}: Return target creature card from your graveyard to the battlefield.
        """.trimIndent(), null, null, null))
    private val gaff = Cards.invent("Corsair's Gaff", "{3}", "Artifact — Equipment", """
        Equipped creature gets +2/+0, has menace, and is a Pirate in addition to its other creature types.
        Whenever this Equipment becomes unattached from a permanent, destroy that permanent.
        Equip {1}
    """)
    private val broodling = Cards.invent("Beloved Broodling", "{1}{G}", "Creature — Dinosaur",
        "When this creature dies, you may cast Dinosaur spells this turn as though they had flash, and whenever you cast a Dinosaur spell this turn, " +
            "it gains \"When this creature enters, you may have it fight another target creature.\"", "2/1")
    private val sentinel = Cards.inventFaces("Transform",
        face("Gilt Sentinel", "{4}", "Artifact Creature — Golem", """
            Defender
            {2}: This creature fights another target creature you control. When this creature dies this turn, return it to the battlefield transformed under your control.
        """.trimIndent(), "4/4", null, null),
        face("Giltforge Bastion", null, "Land", """
            (Transforms from Gilt Sentinel.)
            {T}: Add two mana of any one color.
            {4}, {T}: Create a 4/4 colorless Golem artifact creature token.
        """.trimIndent(), null, null, null))
    private val reaver = Cards.invent("Mimic Reaver", "{1}{U}{R}", "Creature — Shapeshifter Pirate",
        "Raid — If you attacked this turn, you may have this creature enter as a copy of any creature on the battlefield.", "2/2")

    private fun Scenario.face(name: String): Int? = state.obj(card(name))?.face

    // ---- Prying Fascination, Seeing Crimson (Curious Obsession, See Red)

    /** The enchanted creature's controller may draw when it deals combat damage to a player; having attacked, Alice keeps the Aura. */
    // CR 510.3a, 603.2, 608.2d; 603.4, 508.1: she attacked this turn, so the end step trigger doesn't trigger
    @Test
    fun fascinationDrawsAndStaysAfterAnAttack() = scenario {
        alice.battlefield(squire, fascination)
        attach(fascination, squire)
        alice.library("Island", "Island")
        hits(squire)
        expect {
            bob.life shouldBe 17
            alice.hand has "Island"
        }
        advanceTo(TurnStep.End)
        resolveAll()
        expect { alice.battlefield has fascination }
    }

    /** Without an attack this turn, the Aura is sacrificed at its controller's end step; the creature stays, without the bonus. */
    // CR 603.4, 508.1, 701.21a; 613.4c, 702.7b
    @Test
    fun crimsonIsSacrificedWithoutAnAttack() = scenario {
        alice.battlefield(squire, crimson)
        attach(crimson, squire)
        expect {
            squire.power shouldBe 4
            squire.toughness shouldBe 3
            squire hasKeyword Keyword.FirstStrike.kind
        }
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            alice.graveyard has crimson
            squire.power shouldBe 2
        }
    }

    // ---- Sunforger's Diadem (Tilonalli's Crown)

    /** The Aura deals the 1 damage: a 2/2 survives it as a 5/2 with trample. */
    // CR 603.6a, 120.3e; 613.4c, 702.19b
    @Test
    fun diademDamagesItsOwnCreature() = scenario {
        alice.battlefield("Mountain", "Mountain", squire)
        alice.hand(diadem)
        alice.casts(diadem, target = squire)
        resolveAll()
        resolveAll()
        expect {
            squire.view.obj?.damage shouldBe 1
            squire.power shouldBe 5
            squire.toughness shouldBe 2
            squire hasKeyword Keyword.Trample.kind
        }
    }

    /** On a 1/1 the damage is lethal, and the Aura, attached to nothing, goes to its owner's graveyard. */
    // CR 704.5g, 704.5m
    @Test
    fun diademKillsAOneToughnessCreature() = scenario {
        alice.battlefield("Mountain", "Mountain")
        bob.battlefield(jackal)
        alice.hand(diadem)
        alice.casts(diadem, target = jackal)
        resolveAll()
        resolveAll()
        expect {
            bob.graveyard has jackal
            alice.graveyard has diadem
        }
    }

    // ---- Drowned Man's Coffer (Dead Man's Chest)

    /** Bob's creature dies with a +1/+1 counter: four cards of its owner's library are exiled, and Alice casts the instant among them with a
     * Swamp; a land among them can't be played this way. */
    // CR 603.10a, 608.2h (power as it last existed), 108.3, 401.5; 601.2a, 601.2h (mana of any type), 305.1 (a land isn't cast)
    @Test
    fun cofferExilesByThePowerAndCastsWithAnyMana() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", coffer)
        bob.battlefield(ram, counters = listOf(p1p1 to 1))
        attach(coffer, ram)
        carol.battlefield(squire)
        bob.library(spitebolt, "Forest", jackal, "Mountain", "Plains")
        carol.library("Island")
        alice.hand(writ)
        alice.casts(writ, target = ram)
        resolveAll()
        resolveAll()
        expect {
            bob.graveyard has ram
            bob.exile has spitebolt
            bob.exile has "Forest"
            bob.exile has jackal
            bob.exile has "Mountain"
            bob.library.size shouldBe 1
            carol.library.size shouldBe 1
        }
        val casts = Engine.options(state, alice.id).filterIsInstance<Input.Cast>()
        assertFalse(casts.any { it.card == card("Forest") }, "a land can't be cast")
        alice.casts(spitebolt, target = squire, way = permitted(spitebolt))
        playOut()
        expect {
            carol.graveyard has squire
            bob.graveyard has spitebolt
        }
    }

    // ---- Pilgrimage Past Death // Vault of the Undying (Journey to Eternity)

    /** The creature comes back, then the Aura, gone to the graveyard as the creature died, comes back as the land, which returns a creature
     * card. */
    // CR 603.10a, 400.7f, 704.5m, 712.14a, 110.2; back: 605.1a, 115.1
    @Test
    fun pilgrimageReturnsTheCreatureThenItselfTransformed() = scenario {
        alice.battlefield("Swamp", "Swamp", "Forest", "Plains", "Plains", "Plains", "Plains", squire, pilgrimage)
        attach(pilgrimage, squire)
        alice.graveyard(jackal)
        alice.hand(writ)
        alice.casts(writ, target = squire, paying = listOf("Swamp", "Plains"))
        resolveAll()
        resolveAll()
        assertEquals(1, face(pilgrimage))
        expect {
            alice.battlefield has squire
            alice.battlefield has pilgrimage
            pilgrimage.types shouldBe listOf(CardType.Land)
        }
        alice.activates(pilgrimage, ability = 1, target = jackal)
        playOut()
        expect {
            alice.battlefield has jackal
            pilgrimage.tapped shouldBe true
        }
    }

    // ---- Corsair's Gaff (Captain's Hook)

    /** Moved to another creature, it destroys the one it left. */
    // CR 613.4c, 702.111a, 205.1b (a Pirate besides its other creature types); 701.3d, 702.6a, 603.2, 701.8a
    @Test
    fun gaffDestroysTheCreatureItLeaves() = scenario {
        alice.battlefield("Plains", gaff, squire, jackal)
        attach(gaff, squire)
        expect {
            squire.power shouldBe 4
            squire hasKeyword Keyword.Menace.kind
            squire.subtypes shouldBe listOf(Subtype("Human"), Subtype("Soldier"), Subtype("Pirate"))
        }
        alice.activates(gaff, target = jackal)
        playOut()
        expect {
            alice.graveyard has squire
            jackal.power shouldBe 3
        }
    }

    /** Leaving the battlefield, it becomes unattached too: the creature it equipped is destroyed. */
    // CR 701.3d, 603.10c (it looks back in time)
    @Test
    fun gaffDestroysItsCreatureWhenItLeaves() = scenario {
        alice.battlefield("Mountain", "Mountain", gaff, squire)
        attach(gaff, squire)
        alice.hand(rustWrit)
        alice.casts(rustWrit, target = gaff)
        resolveAll()
        resolveAll()
        expect {
            alice.graveyard has gaff
            alice.graveyard has squire
        }
    }

    // ---- Beloved Broodling (Cherished Hatchling)

    /** After it dies, Alice casts a Dinosaur in combat; it gains the fight trigger as it is cast and fights Bob's creature as it enters. A
     * creature spell of another type still waits for her main phase. */
    // CR 702.8a, 611.2a; 603.7b, 603.7c; 400.7a (the spell's ability stays with the permanent it becomes), 603.6a, 701.14a, 608.2d
    @Test
    fun broodlingFlashesInADinosaurThatFights() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", broodling)
        alice.hand(spitebolt, raptor, jackal)
        bob.battlefield(squire)
        alice.casts(spitebolt, target = broodling)
        resolveAll()
        resolveAll()
        expect { alice.graveyard has broodling }
        advanceTo(TurnStep.BeginningOfCombat)
        val casts = Engine.options(state, alice.id).filterIsInstance<Input.Cast>().map { it.card }
        assertTrue(card(raptor) in casts, "the Dinosaur can be cast as though it had flash")
        assertFalse(card(jackal) in casts, "another creature can't")
        alice.casts(raptor)
        playOut(squire)
        expect {
            alice.battlefield has raptor
            bob.graveyard has squire
            raptor.view.obj?.damage shouldBe 2
        }
    }

    // ---- Gilt Sentinel // Giltforge Bastion (Golden Guardian)

    /** It fights only a creature of Alice's, dies to the fight and comes back as the land, which makes a Golem. */
    // CR 115.1, 115.3, 701.14a; 603.7a, 603.7c, 712.14a, 110.2; back: 111.1, 605.1a
    @Test
    fun sentinelFightsDiesAndReturnsAsTheLand() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains", sentinel, lion)
        bob.battlefield(ram)
        alice.activates(sentinel)
        val offered = decision<Decision.Targets>().options
        assertTrue(target(lion) in offered)
        assertFalse(target(ram) in offered, "not a creature Alice doesn't control")
        assertFalse(target(sentinel) in offered, "not this creature")
        answer(Answer.Targets(listOf(target(lion))))
        playOut()
        assertEquals(1, face(sentinel))
        expect {
            alice.battlefield has sentinel
            sentinel.types shouldBe listOf(CardType.Land)
            lion.view.obj?.damage shouldBe 4
        }
        alice.activates(sentinel, ability = 1)
        playOut()
        expect {
            alice.battlefield has "Golem Token"
            "Golem Token".power shouldBe 4
            "Golem Token".types shouldBe listOf(CardType.Artifact, CardType.Creature)
        }
    }

    // ---- Mimic Reaver (Protean Raider)

    /** Having attacked, Alice may have it enter as a copy of Bob's creature. */
    // CR 207.2c, 614.1c, 614.12, 707.9, 508.1
    @Test
    fun reaverCopiesAfterAnAttack() = scenario {
        alice.battlefield("Island", "Island", "Mountain", squire)
        bob.battlefield(ram)
        alice.hand(reaver)
        unblocked(squire)
        advanceTo(TurnStep.PostcombatMain)
        alice.casts(reaver)
        playOut(ram)
        expect {
            card(reaver).view.name shouldBe ram
            card(reaver).power shouldBe 3
        }
    }

    /** Without an attack, it enters as itself. */
    // CR 614.12
    @Test
    fun reaverEntersAsItselfWithoutAnAttack() = scenario {
        alice.battlefield("Island", "Island", "Mountain")
        bob.battlefield(ram)
        alice.hand(reaver)
        alice.casts(reaver)
        playOut(ram)
        expect {
            card(reaver).view.name shouldBe reaver
            reaver.power shouldBe 2
        }
    }
}
