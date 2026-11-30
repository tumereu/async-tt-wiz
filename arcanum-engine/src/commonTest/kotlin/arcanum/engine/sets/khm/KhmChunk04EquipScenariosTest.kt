package arcanum.engine.sets.khm

import arcanum.api.CardType
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * KHM chunk 04: Equipment. What the engine hadn't played: creatures "that are enchanted or equipped" given a keyword, an attachment moved at
 * every player's combat, a Rune put onto the battlefield attached to an Equipment from three zones, an Equipment that comes with a token it
 * attaches to (optional payment), a granted ability whose cost unattaches the Equipment, a bonus only for a legendary equipped creature, excess
 * noncombat damage dealt again to another target, a count of Dwarves, Equipment and Vehicles, and a granted "hexproof while untapped".
 */
class KhmChunk04EquipScenariosTest {
    private val bear = Cards.invent("Khm04 Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Khm04 Plain Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val legend = Cards.invent("Khm04 Plain Legend", "{1}{R}", "Legendary Creature — Human", "", "2/2")
    private val dwarf = Cards.invent("Khm04 Plain Dwarf", "{1}{R}", "Creature — Dwarf", "", "1/1")
    private val cart = Cards.invent("Khm04 Plain Cart", "{2}", "Artifact — Vehicle", "Crew 1", "2/2")
    private val blade = Cards.invent("Khm04 Plain Blade", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+1.\nEquip {1}")
    private val otherBlade = Cards.invent("Khm04 Other Blade", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+1.\nEquip {1}")
    private val aura = Cards.invent("Khm04 Plain Aura", "{1}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +0/+1.")
    private val jolt = Cards.invent("Khm04 Plain Jolt", "{0}", "Instant", "Khm04 Plain Jolt deals 5 damage to target creature.")
    private val wingRune = Cards.invent("Khm04 Rune of Flight", "{1}{U}", "Enchantment — Aura Rune", """
        Enchant permanent
        As long as enchanted permanent is a creature, it has flying.
        As long as enchanted permanent is an Equipment, it has "Equipped creature has flying."
    """)
    private val hallbar = Cards.invent("Hallbar, God of Battle", "{2}{W}{W}", "Legendary Creature — God", """
        Creatures you control that are enchanted or equipped have double strike.
        At the beginning of each combat, you may attach target Aura or Equipment attached to a creature you control to target creature you control.
    """, "4/4")
    private val diadem = Cards.invent("Runed Diadem", "{3}", "Artifact — Equipment", """
        When this Equipment enters, you may search your library, hand, and/or graveyard for a Rune card and put it onto the battlefield attached to this Equipment. If you search your library this way, shuffle.
        Equipped creature gets +1/+1.
        Equip {2}
    """)
    private val hammer = Cards.invent("Dwarven Mallet", "{2}{R}", "Artifact — Equipment", """
        When this Equipment enters, you may pay {2}. If you do, create a 2/1 red Dwarf Berserker creature token, then attach this Equipment to it.
        Equipped creature gets +3/+0 and has trample.
        Equip {3}
    """)
    private val torgrim = Cards.invent("Torgrim, God of Fury", "{2}{R}{R}", "Legendary Creature — God", """
        Trample
        Whenever a creature or planeswalker an opponent controls is dealt excess noncombat damage, Torgrim deals damage equal to the excess to any target other than that permanent.
    """, "5/4")
    private val torgrimsHammer = Cards.invent("Torgrim's Hammer", "{1}{R}", "Legendary Artifact — Equipment", """
        Equipped creature has "{1}{R}, {T}, Unattach Torgrim's Hammer: It deals 3 damage to any target. Return Torgrim's Hammer to its owner's hand."
        Equipped creature gets +3/+0 as long as it's legendary.
        Equip {1}{R}
    """)
    private val axe = Cards.invent("Bristled Axe", "{2}{R}", "Artifact — Equipment", """
        Equipped creature gets +1/+1 for each Dwarf, Equipment, and/or Vehicle you control.
        Equip {2}
    """)
    private val amulet = Cards.invent("Giant's Locket", "{U}", "Artifact — Equipment", """
        Equipped creature gets +0/+1 and has "This creature has hexproof as long as it's untapped."
        Equip {2}
    """)
    private val wings = Cards.invent("Crow Wings", "{2}", "Artifact — Equipment", """
        Equipped creature gets +1/+0, has flying, and is a Bird in addition to its other types.
        Equip {2}
    """)
    private val helm = Cards.invent("Tormentor's Visor", "{R}", "Artifact — Equipment", """
        Equipped creature gets +1/+1.
        Whenever equipped creature becomes blocked, it deals 1 damage to defending player.
        Equip {1}
    """)

    // CR 702.4, 301.5, 303.4: an Equipment or an Aura attached gives the creature double strike; the others don't have it
    @Test
    fun hallbarGivesDoubleStrikeToEnchantedAndEquippedCreaturesOnly() = scenario {
        alice.battlefield(hallbar, bear, ogre, legend, blade, aura)
        attach(blade, bear)
        attach(aura, ogre)
        expect {
            bear hasKeyword Keyword.DoubleStrike.kind
            ogre hasKeyword Keyword.DoubleStrike.kind
            legend lacksKeyword Keyword.DoubleStrike.kind
        }
    }

    // CR 603.2, 701.3b: at the beginning of the combat of any player, even Bob's, Alice may move her Equipment to another creature of hers
    @Test
    fun hallbarMovesTheEquipmentAtOpponentsCombat() = scenario {
        turn(number = 2, active = bob, step = TurnStep.PrecombatMain)
        alice.battlefield(hallbar, bear, ogre, blade)
        attach(blade, bear)
        expect { bear.power shouldBe 3 }
        advanceTo(TurnStep.BeginningOfCombat)
        playOut(blade, ogre, may = true)
        expect {
            bear.power shouldBe 2
            ogre.power shouldBe 4
            ogre hasKeyword Keyword.DoubleStrike.kind
        }
    }

    // CR 701.3b: "may": declining leaves it; CR 115.1, 109.5: only an attachment on a creature Alice controls, in a game of three
    @Test
    fun hallbarCantTakeAnOpponentsEquipment() = scenario(players = 3) {
        alice.battlefield(hallbar, ogre)
        bob.battlefield(bear, otherBlade)
        attach(otherBlade, bear)
        advanceTo(TurnStep.BeginningOfCombat)
        playOut(otherBlade, ogre, may = true)
        expect {
            bear.power shouldBe 3
            ogre.power shouldBe 3
        }
    }

    // CR 701.23b, 701.24, 303.4: the Rune enters attached to the Equipment; found in the library, so the library is shuffled
    @Test
    fun runedDiademFindsARuneInTheLibrary() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", bear)
        alice.hand(diadem)
        alice.library("Island", wingRune, "Forest")
        alice.casts(diadem)
        playOut(wingRune, options = listOf("library"))
        alice.activates(diadem, target = bear)
        playOut()
        expect {
            wingRune.zone shouldBe Zone.Battlefield
            bear hasKeyword Keyword.Flying.kind
            bear.power shouldBe 3
        }
    }

    // CR 701.23: from the hand or the graveyard no shuffle (Bob's library is not touched either); the Rune is put onto the battlefield, not cast
    @Test
    fun runedDiademFindsARuneInTheHandOrGraveyard() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", bear)
        alice.hand(diadem)
        alice.graveyard(wingRune)
        alice.casts(diadem)
        playOut(wingRune, options = listOf("graveyard"))
        expect { wingRune.zone shouldBe Zone.Battlefield }
        alice.activates(diadem, target = bear)
        playOut()
        expect { bear hasKeyword Keyword.Flying.kind }
    }

    // CR 608.2d: "may": nothing is searched for when declined
    @Test
    fun runedDiademMayFindNothing() = scenario {
        alice.battlefield("Plains", "Plains", "Plains")
        alice.hand(diadem)
        alice.library(wingRune)
        alice.casts(diadem)
        playOut(may = false)
        expect {
            wingRune.zone shouldBe Zone.Library
            diadem.zone shouldBe Zone.Battlefield
        }
    }

    // CR 608.2c, 701.3a: pay {2} as it resolves: the 2/1 token comes and the Equipment attaches to it (+3/+0 and trample)
    @Test
    fun dwarvenMalletPaysForADwarfAndAttachesToIt() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(hammer)
        alice.casts(hammer)
        playOut(may = true)
        expect {
            alice.battlefield has "Dwarf Berserker Token"
            "Dwarf Berserker Token".power shouldBe 5
            "Dwarf Berserker Token".toughness shouldBe 1
            "Dwarf Berserker Token" hasKeyword Keyword.Trample.kind
        }
    }

    // CR 118.12: not paying: no token, the Equipment stays unattached
    @Test
    fun dwarvenMalletNotPaidMakesNoToken() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(hammer)
        alice.casts(hammer)
        playOut(may = false)
        expect {
            hammer.zone shouldBe Zone.Battlefield
            alice.battlefield lacks "Dwarf Berserker Token"
        }
    }

    // CR 120.4a, 603.2c: Bob's creature takes 5, 3 over lethal; Torgrim deals 3 to another target (Bob), not to the creature itself
    @Test
    fun torgrimDealsTheExcessToAnotherTarget() = scenario {
        alice.battlefield(torgrim)
        alice.hand(jolt)
        bob.battlefield(bear)
        alice.casts(jolt, target = bear)
        allPass()
        val offered = decision<Decision.Targets>().options
        assertTrue(target(bear) !in offered, "the damaged creature isn't a legal target")
        playOut("bob")
        expect {
            bear.zone shouldBe Zone.Graveyard
            bob.life shouldBe 17
        }
    }

    // CR 120.4a: no excess means no trigger; a creature Alice herself controls doesn't trigger it either ("an opponent controls")
    @Test
    fun torgrimIgnoresOwnCreaturesAndNoExcess() = scenario(players = 3) {
        alice.battlefield(torgrim, bear)
        alice.hand(jolt)
        alice.casts(jolt, target = bear)
        playOut("bob")
        expect {
            bear.zone shouldBe Zone.Graveyard
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // CR 613.4c: +3/+0 only while the equipped creature is legendary
    @Test
    fun torgrimsHammerBonusOnlyForALegendaryCreature() = scenario {
        alice.battlefield(legend, bear, torgrimsHammer, "Mountain", "Mountain")
        attach(torgrimsHammer, legend)
        expect { legend.power shouldBe 5 }
        attach(torgrimsHammer, bear)
        expect {
            bear.power shouldBe 2
            legend.power shouldBe 2
        }
    }

    // CR 701.3d, 113.10, 602.2: the creature's granted ability pays by unattaching the Hammer, deals 3, and returns the Hammer to its owner's hand
    @Test
    fun torgrimsHammerUnattachesDealsDamageAndReturns() = scenario {
        alice.battlefield(bear, torgrimsHammer, "Mountain", "Mountain")
        attach(torgrimsHammer, bear)
        bob.battlefield(ogre)
        alice.activates(bear, target = ogre)
        playOut()
        expect {
            ogre.zone shouldBe Zone.Graveyard
            bear.tapped shouldBe true
            torgrimsHammer.zone shouldBe Zone.Hand
        }
    }

    // CR 701.3d: the cost can't be paid once it isn't attached
    @Test
    fun torgrimsHammerGrantsNothingWhenUnattached() = scenario {
        alice.battlefield(bear, torgrimsHammer, "Mountain", "Mountain")
        assertFailsWith<Throwable> { alice.activates(bear, target = "bob") }
    }

    // CR 613.4c: one for each Dwarf, Equipment and Vehicle Alice controls: the Dwarf, the Cart and the two Equipment, the Axe itself included
    // (Bob's Dwarf isn't counted)
    @Test
    fun bristledAxeCountsDwarvesEquipmentAndVehicles() = scenario {
        alice.battlefield(bear, axe, dwarf, cart, blade)
        bob.battlefield("Khm04 Plain Dwarf")
        attach(axe, bear)
        expect {
            bear.power shouldBe 6
            bear.toughness shouldBe 6
        }
    }

    // CR 702.11b, 611.3: the granted static: hexproof while untapped
    @Test
    fun giantsLocketHexproofWhileUntapped() = scenario {
        alice.battlefield(bear, amulet)
        attach(amulet, bear)
        expect {
            bear hasKeyword Keyword.Hexproof.kind
            bear.toughness shouldBe 3
        }
    }

    // CR 611.3: tapped, the creature has no hexproof (the condition is checked continuously)
    @Test
    fun giantsLocketNoHexproofWhileTapped() = scenario {
        alice.battlefield(amulet)
        alice.battlefield(bear, tapped = true)
        attach(amulet, bear)
        expect { bear lacksKeyword Keyword.Hexproof.kind }
    }

    // CR 205.1b, 613.1d: "in addition to its other types": a Bird Bear with flying and +1/+0
    @Test
    fun crowWingsAddsBirdAndKeepsBear() = scenario {
        alice.battlefield(bear, wings)
        attach(wings, bear)
        expect {
            bear hasKeyword Keyword.Flying.kind
            bear.power shouldBe 3
            bear.subtypes.contains(Subtype("Bird")) shouldBe true
            bear.subtypes.contains(Subtype("Bear")) shouldBe true
            bear.types.contains(CardType.Creature) shouldBe true
        }
    }

    // CR 509.3c, 120.3: becoming blocked: the equipped creature deals 1 damage to the defending player
    @Test
    fun tormentorsVisorPingsDefendingPlayerWhenBlocked() = scenario {
        alice.battlefield(bear, helm)
        attach(helm, bear)
        bob.battlefield(ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        allPass()
        bob.blocks(ogre to bear)
        playOut()
        expect { bob.life shouldBe 19 }
    }
}
