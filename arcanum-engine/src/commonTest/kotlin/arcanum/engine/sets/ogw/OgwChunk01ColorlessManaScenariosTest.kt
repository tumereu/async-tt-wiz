package arcanum.engine.sets.ogw

import arcanum.api.Subtype
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb
import arcanum.engine.sets.dft.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals

/*
 * OGW chunk 01: mana to spend "only to cast a colorless spell, activate an ability of a colorless permanent, or pay a cost that contains {C}"
 * (CR 106.6, 107.4c, 601.2f–h, 602.2b, 118.12), and restricted mana in payments whose mana abilities have mana costs of their own: each
 * activation is its own payment (CR 601.2g, 605.3a), so mana that can't pay the spell may pay it, and the other way round.
 */
class OgwChunk01ColorlessManaScenariosTest {
    private val barren = OgwPlain.barren
    private val gardener = Cards.invent("Gardener Drone", "{2}{U}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        {T}: Add {C}. Spend this mana only to cast a colorless spell, activate an ability of a colorless permanent, or pay a cost that contains {C}.
    """, "2/3")
    private val dazzling = Cards.invent("Dazzling Drone", "{1}{U}", "Creature — Eldrazi Drone", """
        Devoid (This card has no color.)
        {C}, {T}: Tap target creature.
    """, "1/3")
    private val herald = Cards.invent("Herald of the Hush", "{1}{B}", "Creature — Eldrazi", """
        Devoid (This card has no color.)
        When you cast this spell, you may pay {1}{C}. If you do, target opponent sacrifices a creature.
        Flying
        This creature can't block.
    """, "2/1")
    private val obstruction = Cards.invent("Obscure Obstruction", "{2}{U}", "Instant", """
        Devoid (This card has no color.)
        Counter target spell unless its controller pays {1}. You create a 1/1 colorless Eldrazi Scion creature token. It has "Sacrifice this token: Add {C}."
    """)
    private val engine = Cards.invent("Wastemarch Engine", "{2}", "Artifact", "{1}: You gain 1 life.")
    private val adept = Cards.invent("Wastemarch Adept", "{1}{U}", "Creature — Human Wizard", "{1}: You gain 1 life.\n{1}{C}: You gain 3 life.", "1/1")
    private val missive = Cards.invent("Wastemarch Missive", "{1}{U}", "Sorcery", """
        Kicker {C} (You may pay an additional {C} as you cast this spell.)
        You gain 1 life. If this spell was kicked, draw a card.
    """)
    private val halfCub = Cards.invent("Wastemarch Cub", "{C/W}", "Creature — Cat", "", "1/1")

    /** Lands whose mana has other limits: only creature spells, only costs that contain {X} (CR 106.6). */
    private val lair = Cards.invent("Wastemarch Lair", null, "Land", "{T}: Add {C}. Spend this mana only to cast creature spells.")
    private val flats = Cards.invent("Wastemarch Flats", null, "Land", "{T}: Add {C}{C}. Spend this mana only on costs that contain {X}.")
    private val shaman = Cards.invent("Wastemarch Shaman", "{1}{G}", "Creature — Elf Shaman", """
        Kicker {X} (You may pay an additional {X} as you cast this spell.)
        When this creature enters, if it was kicked, create X 1/1 green Saproling creature tokens.
    """, "2/2")
    private val sphere = Cards.invent("Wastemarch Sphere", "{2}", "Artifact",
        "If a land is tapped for two or more mana, it produces {C} instead of any other type and amount.")

    /** A mana ability with a mana cost of its own, and white-blue spells to pay through it. */
    private val signet = Cards.invent("Wastemarch Signet", "{2}", "Artifact", "{1}, {T}: Add {W}{U}.")
    private val kite = Cards.invent("Wastemarch Kite", "{W}{U}", "Creature — Bird", "Flying", "2/1")
    private val scribe = Cards.invent("Wastemarch Scribe", "{W}{U}{U}", "Creature — Human Wizard", "", "3/3")
    private val wall = Cards.invent("Wastemarch Wall", "{1}{W}{U}", "Creature — Wall", "Defender", "0/6")
    private val trinket = Cards.invent("Wastemarch Trinket", "{1}", "Artifact", "{T}, Sacrifice this artifact: Add {C}.")
    /** Mana limited by a choice each one makes for itself (CR 106.6, 607.2d). */
    private val totem = Cards.invent("Wastemarch Totem", "{0}", "Artifact", """
        As this artifact enters, choose a creature type.
        {T}: Add one mana of any color. Spend this mana only to cast a creature spell of the chosen type.
    """)
    private val forager = Cards.invent("Wastemarch Forager", "{G}", "Creature — Elf", "", "1/1")
    private val ursid = Cards.invent("Wastemarch Ursid", "{G}", "Creature — Bear", "", "1/2")
    private val quell = Cards.invent("Wastemarch Quell", "{U}", "Instant", "Counter target spell unless its controller pays {3}.")

    // ---- The three things the Drone's mana is for

    // CR 106.6, 702.114a: a devoid spell is colourless, a blue one isn't
    @Test
    fun castsColorlessSpells() = scenario {
        alice.battlefield(gardener, "Island")
        alice.hand(Plain.turtle, dazzling)
        assertEquals(listOf<String?>(dazzling), castable())
        alice.casts(dazzling)
        resolveAll()
        expect {
            dazzling.zone shouldBe Zone.Battlefield
            gardener.tapped shouldBe true
        }
    }

    // CR 106.6, 109.2, 602.2b: abilities of colourless permanents whatever they cost; a blue creature's {1} ability isn't one
    @Test
    fun activatesAbilitiesOfColorlessPermanents() = scenario {
        alice.battlefield(gardener, engine, adept)
        assertEquals(listOf<String?>(engine), activatable().filter { it != gardener })
        alice.activates(engine)
        resolveAll()
        expect {
            alice.life shouldBe 21
            gardener.tapped shouldBe true
        }
    }

    // CR 106.6, 601.2f: any part of a cost with {C} in it, its generic mana too, though the creature is blue
    @Test
    fun paysAnyPartOfACostThatContainsColorless() = scenario {
        alice.battlefield(gardener, gardener, adept)
        alice.activates(adept, ability = 1)
        resolveAll()
        expect {
            alice.life shouldBe 23
            card(gardener, 0).tapped shouldBe true
            card(gardener, 1).tapped shouldBe true
        }
    }

    // CR 118.12, 107.4c: also a cost paid as a trigger resolves, though that casts and activates nothing
    @Test
    fun paysACostThatContainsColorlessAsATriggerResolves() = scenario {
        alice.battlefield("Swamp", "Swamp", gardener, gardener)
        alice.hand(herald)
        bob.battlefield(Plain.bear)
        alice.casts(herald, target = "bob", paying = listOf("Swamp", "Swamp#1"))
        playOut(Plain.bear)
        expect {
            bob.graveyard.names shouldBe listOf(Plain.bear)
            herald.zone shouldBe Zone.Battlefield
        }
    }

    // CR 118.12a, 106.6: {1} contains no {C}, and paying it as a spell resolves casts nothing, though the spell to save is colourless
    @Test
    fun cantPayATaxForAColorlessSpell() = scenario {
        alice.battlefield(gardener, "Island", "Island")
        alice.hand(dazzling)
        bob.battlefield("Island", "Island", "Island")
        bob.hand(obstruction)
        alice.casts(dazzling, paying = listOf("Island", "Island#1"))
        alice.passes()
        bob.casts(obstruction, target = dazzling)
        playOut()
        expect {
            alice.graveyard.names shouldBe listOf(dazzling)
            gardener.tapped shouldBe false
        }
        assertEquals(listOf(bob.id), tokens(OgwPlain.SCION).map { view()[it]!!.controller })
    }

    // CR 702.33a, 601.2b, 601.2f: only kicked does the blue spell's total cost contain {C}, and then the Drones' mana pays its generic mana too:
    // the spell is castable, that way alone
    @Test
    fun paysASpellKickedWithColorlessMana() = scenario {
        alice.battlefield(gardener, gardener, "Island")
        alice.hand(missive)
        alice.library(Plain.bear, Plain.ogre)
        assertEquals(listOf<String?>(missive), castable())
        alice.casts(missive, kicked = 1)
        resolveAll()
        expect {
            alice.life shouldBe 21
            alice.hand.names shouldBe listOf(Plain.bear)
        }
    }

    // CR 107.4e, 202.2d: {C/W} is a white hybrid symbol, not {C}: the Drone's mana can't pay it for that white spell
    @Test
    fun aHybridSymbolIsNotTheColorlessOne() {
        scenario {
            alice.battlefield(gardener)
            alice.hand(halfCub)
            assertEquals(emptyList(), castable())
        }
        scenario {
            alice.battlefield(barren)
            alice.hand(halfCub)
            assertEquals(listOf<String?>(halfCub), castable())
        }
    }

    // ---- "Only on costs that contain {X}"

    // CR 702.33a, 601.2b, 106.6: the same for a kicker of {X}: castable only kicked
    @Test
    fun xOnlyManaCastsASpellKickedWithX() = scenario {
        alice.battlefield(flats, "Forest")
        alice.hand(shaman)
        assertEquals(listOf<String?>(shaman), castable())
        alice.casts(shaman, kicked = 1, x = 1)
        resolveAll()
        expect { shaman.zone shouldBe Zone.Battlefield }
        assertEquals(1, tokens("Saproling Token").size)
    }

    // CR 106.6, 106.12: mana produced instead of a land's own keeps what limits its spending
    @Test
    fun xOnlyManaStaysSoWhenAnotherTypeIsProducedInstead() = scenario {
        alice.battlefield(sphere, flats)
        alice.hand(Blb.food)
        assertEquals(emptyList(), castable())
        alice.activates(flats)
        assertEquals(listOf(true), alice.pool.map { it.onlyCostsWithX })
        assertEquals(emptyList(), castable())
    }

    // CR 106.6: two artifacts alike but for the creature type each had chosen: the mana of either casts what it may
    @Test
    fun eachSourcesOwnChosenTypeCounts() = scenario {
        alice.hand(totem, totem, forager, ursid)
        listOf("Elf", "Bear").forEach { type ->
            alice.casts(totem)
            resolveAll()
            alice.answers(Answer.SubtypeChoice(Subtype(type)))
        }
        assertEquals(setOf<String?>(forager, ursid), castable().toSet())
        listOf(ursid, forager).forEach { creature ->
            alice.casts(creature)
            resolveAll()
            expect { creature.zone shouldBe Zone.Battlefield }
        }
    }

    // ---- Mana abilities with a mana cost of their own (CR 601.2g, 602.2b, 605.3a): each activation is paid by itself

    // CR 106.6: mana for creature spells can't activate the Signet that would make the creature's mana
    @Test
    fun manaForCreatureSpellsDoesntActivateAManaAbility() {
        scenario {
            alice.battlefield(lair, signet)
            alice.hand(kite)
            assertEquals(emptyList(), castable())
        }
        // with a land that can, that one is tapped
        scenario {
            alice.battlefield(lair, signet, "Plains")
            alice.hand(kite)
            alice.casts(kite)
            resolveAll()
            expect {
                kite.zone shouldBe Zone.Battlefield
                lair.tapped shouldBe false
                "Plains".tapped shouldBe true
            }
        }
    }

    // CR 106.6, 109.2: the Signet is a colourless permanent: the Drone's mana, in the pool already, activates it for a white-blue spell
    @Test
    fun manaInThePoolThatCantPayTheSpellActivatesAManaAbility() = scenario {
        alice.battlefield(gardener, signet)
        alice.hand(kite)
        assertEquals(listOf<String?>(kite), castable())
        alice.activates(gardener)
        assertEquals(1, alice.pool.size)
        assertEquals(listOf<String?>(kite), castable())
        alice.casts(kite)
        resolveAll()
        expect {
            kite.zone shouldBe Zone.Battlefield
            alice.pool shouldBe emptyList()
        }
    }

    // CR 106.6: of two colourless mana, the Drone's pays the Signet's {1} and the land's the spell's, whichever order the player taps them in
    @Test
    fun limitedManaIsSpentWhereItMay() = listOf(listOf(barren, gardener, signet), listOf(signet, gardener, barren)).forEach { order ->
        scenario {
            alice.battlefield(*order.toTypedArray())
            alice.hand(wall)
            assertEquals(listOf<String?>(wall), castable())
            alice.casts(wall, paying = order)
            assertEquals(null, pending)
            resolveAll()
            expect { wall.zone shouldBe Zone.Battlefield }
        }
        scenario {
            alice.battlefield(*order.toTypedArray())
            alice.hand(wall)
            alice.casts(wall)
            assertEquals(null, pending)
            resolveAll()
            expect { wall.zone shouldBe Zone.Battlefield }
        }
    }

    // CR 601.2g–h: Island and Plains with the Signet pay {W}{U}{U} when the Plains activates it: what the Signet itself adds counts for what is left
    @Test
    fun anOwnCostSpendsWhatTheSpellDoesntNeed() = scenario {
        alice.battlefield("Island", "Plains", signet)
        alice.hand(scribe)
        assertEquals(listOf<String?>(scribe), castable())
        alice.casts(scribe)
        assertEquals(null, pending)
        resolveAll()
        expect { scribe.zone shouldBe Zone.Battlefield }
    }

    // CR 601.2g: mana abilities in any order: the sacrificed trinket's mana activates the Signet, the Island's is kept for the spell
    @Test
    fun anOwnCostWaitsForTheManaThatCanPayIt() = scenario {
        alice.battlefield("Island", signet, trinket)
        alice.hand(scribe)
        assertEquals(listOf<String?>(scribe), castable())
        alice.casts(scribe)
        assertEquals(null, pending)
        resolveAll()
        expect {
            scribe.zone shouldBe Zone.Battlefield
            alice.graveyard.names shouldBe listOf(trinket)
        }
    }

    // CR 118.12a, 605.3a, 106.6: the same for a cost paid as something resolves: the Drone's mana can't pay the {3}, but it activates the
    // Signet that does; mana for creature spells does neither
    @Test
    fun limitedManaActivatesAManaAbilityForATax() = listOf(gardener, lair).forEach { source ->
        scenario {
            alice.battlefield("Island", "Island", barren, source, signet)
            alice.hand(Plain.turtle)
            bob.battlefield("Island")
            bob.hand(quell)
            alice.casts(Plain.turtle, paying = listOf("Island", "Island#1"))
            alice.passes()
            bob.casts(quell, target = Plain.turtle)
            playOut()
            expect { Plain.turtle.zone shouldBe (if (source == gardener) Zone.Battlefield else Zone.Graveyard) }
        }
    }
}
