package arcanum.engine.sets.mh1

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test

/** MH1 chunk 03, played: an Aura that grants first strike and lifelink only beside another Aura, an Aura that makes a 0/1 Coward of any
 * creature (colours kept), an Aura that returns from the graveyard attached to the Ninja that entered, an entwined four-mode spell with three
 * players (the sacrificed creatures exiled with the graveyards), an entwined -6/-0 then switch, a sword destroying a planeswalker and an artifact
 * and Equipment that makes a creature every creature type. */
class Mh1Chunk03EnchantEntwineEquipScenariosTest {
    private val visage = Cards.invent("Visage of Grace", "{2}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +2/+2.
        As long as another Aura is attached to enchanted creature, it has first strike and lifelink.
    """.trimIndent())
    private val brand = Cards.invent("Reproving Brand", "{1}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature loses all abilities and is a Coward creature with base power and toughness 0/1. (It keeps all supertypes but loses all other types and creature types.)
    """.trimIndent())
    private val veil = Cards.invent("Veil of Drifting Smoke", "{1}{U}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +1/+1 and has flying.
        When a Ninja you control enters, you may return this card from your graveyard to the battlefield attached to that creature.
    """.trimIndent())
    private val ruse = Cards.invent("Wraithbinder's Ruse", "{1}{W}{B}", "Instant", """
        Choose two —
        • Each opponent sacrifices a creature of their choice.
        • Exile all opponents' graveyards.
        • Create a 1/1 white and black Spirit creature token with flying.
        • You gain 4 life.
        Entwine {3} (Choose all if you pay the entwine cost.)
    """.trimIndent())
    private val mirror = Cards.invent("Warped Mirror Image", "{1}{U}", "Instant", """
        Choose one —
        • Target creature gets -6/-0 until end of turn.
        • Switch target creature's power and toughness until end of turn.
        Entwine {B} (Choose both if you pay the entwine cost.)
    """.trimIndent())
    private val blade = Cards.invent("Blade of Bone and Iron", "{3}", "Artifact — Equipment", """
        Equipped creature gets +2/+2 and has protection from black and from red.
        Whenever equipped creature deals combat damage to a player, destroy up to one target planeswalker and up to one target artifact.
        Equip {2}
    """.trimIndent())
    private val hatchet = Cards.invent("Shapeless Hatchet", "{2}", "Artifact — Equipment", """
        Equipped creature gets +3/+0 and is every creature type.
        Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
    """.trimIndent())

    private val bear = Cards.invent("Mh1c3 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val wardAura = Cards.invent("Mh1c3 Ward Aura", "{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+0.")
    private val drake = Cards.invent("Mh1c3 Clockwork Drake", "{3}{U}", "Artifact Creature — Drake", "Flying", "3/3")
    private val ninja = Cards.invent("Mh1c3 Ninja", "{1}{U}", "Creature — Human Ninja", "", "1/1")
    private val rat = Cards.invent("Mh1c3 Rat", "{B}", "Creature — Rat", "", "1/1")
    private val goblin = Cards.invent("Mh1c3 Goblin", "{R}", "Creature — Goblin", "", "1/1")
    private val brute = Cards.invent("Mh1c3 Brute", "{3}{R}", "Creature — Ogre", "", "4/2")
    private val walker = Cards.invent("Mh1c3 Walker", "{2}{B}", "Legendary Planeswalker — Liliana", "[+1]: You gain 1 life.", loyalty = "3")
    private val trinket = Cards.invent("Mh1c3 Trinket", "{1}", "Artifact", "")

    // CR 303.4, 613.1f, 613.4c: a second Aura on the creature turns on first strike and lifelink
    @Test
    fun anotherAuraGivesFirstStrikeAndLifelink() = scenario {
        alice.battlefield(bear, visage, wardAura)
        attach(visage, bear)
        attach(wardAura, bear)
        expect {
            bear.power shouldBe 5
            bear.toughness shouldBe 4
            bear hasKeyword Keyword.FirstStrike.kind
            bear hasKeyword Keyword.Lifelink.kind
        }
    }

    // CR 303.4: this Aura alone is not "another Aura"
    @Test
    fun aloneItGivesOnlyTheBonus() = scenario {
        alice.battlefield(bear, visage)
        attach(visage, bear)
        expect {
            bear.power shouldBe 4
            bear lacksKeyword Keyword.FirstStrike.kind
            bear lacksKeyword Keyword.Lifelink.kind
        }
    }

    // CR 613.1d, 205.1a: a Coward creature only (the artifact type and Drake go), 613.1f: no flying, 613.4b: 0/1, 105.3: still blue
    @Test
    fun theEnchantedCreatureBecomesAZeroOneCoward() = scenario {
        bob.battlefield(drake)
        alice.battlefield(brand)
        attach(brand, drake)
        expect {
            drake.power shouldBe 0
            drake.toughness shouldBe 1
            drake.types shouldBe listOf(CardType.Creature)
            drake.subtypes shouldBe listOf(Subtype("Coward"))
            drake.colors shouldBe listOf(Color.Blue)
            drake lacksKeyword Keyword.Flying.kind
        }
    }

    // CR 113.6m, 303.4f: the Aura returns from the graveyard attached to the Ninja that entered (put there, not cast)
    @Test
    fun returnsAttachedToTheNinjaThatEntered() = scenario {
        alice.battlefield("Island", "Island")
        alice.graveyard(veil)
        alice.hand(ninja)
        alice.casts(ninja)
        playOut()
        expect {
            veil.zone shouldBe Zone.Battlefield
            ninja.power shouldBe 2
            ninja.toughness shouldBe 2
            ninja hasKeyword Keyword.Flying.kind
        }
    }

    // CR 603.2: a creature that isn't a Ninja doesn't trigger it
    @Test
    fun aNonNinjaDoesNotBringItBack() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.graveyard(veil)
        alice.hand(bear)
        alice.casts(bear)
        playOut()
        expect { veil.zone shouldBe Zone.Graveyard }
    }

    // CR 702.42a-b: entwined, all four modes in the order written; 3 players: each opponent sacrifices, then both opponents' graveyards
    // (the sacrificed creatures included) are exiled, the caster's stays (CR 404.1)
    @Test
    fun entwinedAllFourModesWithThreePlayers() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Swamp", "Swamp", "Swamp")
        alice.graveyard(bear)
        alice.hand(ruse)
        bob.battlefield(rat)
        carol.battlefield(goblin)
        carol.graveyard(brute)
        alice.casts(ruse, modes = listOf(0, 1, 2, 3), kicked = 1)
        playOut()
        expect {
            rat.zone shouldBe Zone.Exile
            goblin.zone shouldBe Zone.Exile
            brute.zone shouldBe Zone.Exile
            bear.zone shouldBe Zone.Graveyard
            alice.battlefield has "Spirit Token"
            alice.life shouldBe 24
        }
    }

    // CR 702.42a-b: entwined, -6/-0 (layer 7c) and the switch (layer 7d, CR 613.4d): 4/2 becomes -2/2, switched to 2/-2, and dies (CR 704.5f)
    @Test
    fun entwinedMinusSixThenSwitchKills() = scenario {
        alice.battlefield("Island", "Island", "Swamp")
        alice.hand(mirror)
        bob.battlefield(brute)
        alice.casts(mirror, modes = listOf(0, 1), targets = listOf(brute, brute), kicked = 1)
        playOut()
        expect { brute.zone shouldBe Zone.Graveyard }
    }

    // CR 613.4d: the switch alone turns 4/2 into 2/4
    @Test
    fun switchAlone() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(mirror)
        bob.battlefield(brute)
        alice.casts(mirror, modes = listOf(1), target = brute, kicked = 0)
        playOut()
        expect {
            brute.power shouldBe 2
            brute.toughness shouldBe 4
        }
    }

    // CR 510.2, 603.2, 115.1d, 701.8a: combat damage to a player destroys up to one target planeswalker and up to one target artifact
    @Test
    fun swordDestroysAPlaneswalkerAndAnArtifact() = scenario {
        alice.battlefield(bear, blade)
        attach(blade, bear)
        bob.battlefield(walker, counters = listOf(CounterKind.Loyalty to 3))
        bob.battlefield(trinket)
        hits(bear, picks = listOf(walker, trinket))
        expect {
            bob.life shouldBe 16
            walker.zone shouldBe Zone.Graveyard
            trinket.zone shouldBe Zone.Graveyard
        }
    }

    // CR 205.3m, 613.1d: equipped, a Bear is every creature type and gets +3/+0
    @Test
    fun equippedCreatureIsEveryCreatureType() = scenario {
        alice.battlefield(bear, hatchet)
        attach(hatchet, bear)
        expect {
            bear.power shouldBe 5
            bear.view.characteristics?.allCreatureTypes shouldBe true
        }
    }
}
