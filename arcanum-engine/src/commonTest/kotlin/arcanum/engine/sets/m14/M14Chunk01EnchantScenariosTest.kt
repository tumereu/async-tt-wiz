package arcanum.engine.sets.m14

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Magic 2014 chunk 01 in play: the invented names carry the oracle text of Artificer's Hex, Awaken the Ancient, Domestication, Blessing and
 * Illusionary Armor. The chunk's other Auras play as wordings other sets already play and are parser tests only.
 */
class M14Chunk01EnchantScenariosTest {
    private val yearling = Cards.invent("Meek Yearling", "{1}{G}", "Creature — Elk", "", "2/2")
    private val ettin = Cards.invent("Hillside Ettin", "{3}{R}", "Creature — Giant", "", "4/4")
    private val saber = Cards.invent("Practice Saber", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {1}")

    private val transfer = Cards.invent("Grip Transfer", "{U}", "Instant", "Attach target Equipment to target creature.")
    private val unraveling = Cards.invent("Sudden Unraveling", "{W}", "Instant", "Destroy target artifact or enchantment.")
    private val surge = Cards.invent("Fleeting Vigor Surge", "{G}", "Instant", "Target creature gets +3/+0 until end of turn.")
    private val glance = Cards.invent("Withering Glance", "{U}", "Instant", "Target creature gets -2/-0 until end of turn.")
    private val hush = Cards.invent("Mountain Hush", "{U}", "Instant", "Target land becomes an Island until end of turn.")
    private val jab = Cards.invent("Tuning Fork Jab", "{R}", "Instant", "Tuning Fork Jab deals 2 damage to target creature.")

    private val jinx = Cards.invent("Smith's Jinx", "{B}", "Enchantment — Aura", """
        Enchant Equipment
        At the beginning of your upkeep, if enchanted Equipment is attached to a creature, destroy that creature.
    """)
    private val rouse = Cards.invent("Rouse the Slag Titan", "{1}{R}{R}{R}", "Enchantment — Aura", """
        Enchant Mountain
        Enchanted Mountain is a 7/7 red Giant creature with haste. It's still a land.
    """)
    private val taming = Cards.invent("Gentle Taming", "{2}{U}{U}", "Enchantment — Aura", """
        Enchant creature
        You control enchanted creature.
        At the beginning of your end step, if enchanted creature's power is 4 or greater, sacrifice this Aura.
    """)
    private val benediction = Cards.invent("Kindled Benediction", "{W}{W}", "Enchantment — Aura", """
        Enchant creature
        {W}: Enchanted creature gets +1/+1 until end of turn.
    """)
    private val bulwark = Cards.invent("Phantom Bulwark Plate", "{4}{U}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +4/+4.
        When enchanted creature becomes the target of a spell or ability, sacrifice this Aura.
    """)

    // ---- Smith's Jinx (Artificer's Hex)

    /** Only the upkeep of the Aura's controller counts, whoever controls the Equipment and the creature; both attachments stay behind. */
    // CR 303.4e, 301.5d, 503.1a, 603.4, 701.8a, 704.5n
    @Test
    fun jinxDestroysTheEquippedCreatureOnItsControllersUpkeep() = scenario(players = 3) {
        alice.battlefield(jinx)
        bob.battlefield(saber, ettin)
        attach(saber, ettin)
        attach(jinx, saber)
        beginStep(TurnStep.Upkeep, active = bob)
        expect { stack.isEmpty() }
        beginStep(TurnStep.Upkeep, active = carol)
        expect { stack.isEmpty() }
        beginStep(TurnStep.Upkeep, active = alice)
        playOut()
        expect {
            bob.graveyard has ettin
            saber.zone shouldBe Zone.Battlefield
            jinx.zone shouldBe Zone.Battlefield
        }
    }

    // CR 603.4: no creature has the Equipment, so nothing triggers
    @Test
    fun jinxDoesntTriggerForAnUnattachedEquipment() = scenario {
        alice.battlefield(jinx, saber, yearling)
        attach(jinx, saber)
        beginStep(TurnStep.Upkeep, active = alice)
        expect { stack.isEmpty() }
    }

    // CR 603.4, 608.2h: "that creature" is the one the Equipment is attached to as the ability resolves
    @Test
    fun jinxFollowsAnEquipmentMovedInResponse() = scenario(players = 3) {
        alice.battlefield(jinx)
        bob.battlefield(saber, ettin)
        carol.battlefield(yearling)
        bob.hand(transfer)
        attach(saber, ettin)
        attach(jinx, saber)
        beginStep(TurnStep.Upkeep, active = alice)
        bob.castsWithoutCosts(transfer, targets = listOf(saber, yearling))
        playOut()
        expect {
            carol.graveyard has yearling
            ettin.zone shouldBe Zone.Battlefield
        }
    }

    // CR 113.7a, 608.2h: the ability exists without its source and uses what the Aura was last attached to
    @Test
    fun jinxDestroysTheCreatureEvenWhenItIsGone() = scenario {
        alice.battlefield(jinx)
        bob.battlefield(saber, ettin)
        bob.hand(unraveling)
        attach(saber, ettin)
        attach(jinx, saber)
        beginStep(TurnStep.Upkeep, active = alice)
        bob.castsWithoutCosts(unraveling, target = jinx)
        playOut()
        expect {
            alice.graveyard has jinx
            bob.graveyard has ettin
        }
    }

    // CR 608.2h: with the Equipment gone too (the Aura follows it, CR 704.5m), its last known information names the creature
    @Test
    fun jinxDestroysTheCreatureWhoseEquipmentIsGone() = scenario {
        alice.battlefield(jinx)
        bob.battlefield(saber, ettin)
        bob.hand(unraveling)
        attach(saber, ettin)
        attach(jinx, saber)
        beginStep(TurnStep.Upkeep, active = alice)
        bob.castsWithoutCosts(unraveling, target = saber)
        playOut()
        expect {
            alice.graveyard has jinx
            bob.graveyard has saber
            bob.graveyard has ettin
        }
    }

    // ---- Rouse the Slag Titan (Awaken the Ancient)

    // CR 702.5a, 303.4a: any Mountain is a legal target, an opponent's too; an Island isn't
    @Test
    fun rouseTargetsOnlyMountains() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Island")
        bob.battlefield("Mountain", "Forest")
        alice.hand(rouse)
        alice.casts(rouse)
        val options = decision<Decision.Targets>().options
        assertEquals(5, options.size)
        assertFalse(target("Island") in options)
    }

    // CR 205.1b, 613.1d-f, 613.4b, 105.3; 302.6, 702.10b: a land that came this turn attacks
    @Test
    fun rousedMountainAttacksTheTurnItCame() = scenario {
        alice.battlefield("Mountain", sick = true)
        alice.battlefield(rouse)
        attach(rouse, "Mountain")
        expect {
            "Mountain".types.toSet() shouldBe setOf(CardType.Land, CardType.Creature)
            "Mountain".subtypes.toSet() shouldBe setOf(Subtype("Mountain"), Subtype("Giant"))
            "Mountain".colors shouldBe listOf(Color.Red)
            "Mountain".toughness shouldBe 7
            "Mountain" hasKeyword Keyword.Haste.kind
        }
        hits("Mountain")
        expect { bob.life shouldBe 13 }
    }

    // CR 305.6, 702.10c: it keeps its mana ability, and haste lets it tap at once
    @Test
    fun rousedMountainStillTapsForMana() = scenario {
        alice.battlefield("Mountain", sick = true)
        alice.battlefield(rouse)
        attach(rouse, "Mountain")
        alice.activates("Mountain")
        assertEquals(1, alice.pool.size)
        expect { "Mountain".tapped shouldBe true }
    }

    // CR 303.4c, 704.5m: enchanting an Island is illegal, so the Aura goes, and the land is no creature any more
    @Test
    fun rouseFallsOffALandThatIsNoMountain() = scenario {
        alice.battlefield("Mountain", rouse)
        attach(rouse, "Mountain")
        bob.hand(hush)
        bob.castsWithoutCosts(hush, target = "Mountain")
        playOut()
        expect {
            alice.graveyard has rouse
            "Mountain".types shouldBe listOf(CardType.Land)
        }
    }

    // ---- Gentle Taming (Domestication)

    // CR 303.4e ("your end step"), 513.1a, 603.4, 701.21a; 613.1b: Bob has his creature back once the Aura is gone
    @Test
    fun tamingLetsGoOfAStrongCreatureOnItsControllersEndStep() = scenario(players = 3) {
        alice.battlefield(taming)
        bob.battlefield(ettin)
        attach(taming, ettin)
        beginStep(TurnStep.End, active = bob)
        expect { stack.isEmpty() }
        beginStep(TurnStep.End, active = carol)
        expect {
            stack.isEmpty()
            ettin.controller shouldBe alice.id
        }
        beginStep(TurnStep.End, active = alice)
        playOut()
        expect {
            alice.graveyard has taming
            ettin.controller shouldBe bob.id
        }
    }

    // CR 603.4, 513.2: a power that reaches 4 only once the end step has begun triggers nothing this turn
    @Test
    fun tamingKeepsACreatureThatGrowsTooLate() = scenario {
        alice.battlefield(taming)
        bob.battlefield(yearling)
        bob.hand(surge)
        attach(taming, yearling)
        beginStep(TurnStep.End, active = alice)
        expect { stack.isEmpty() }
        bob.castsWithoutCosts(surge, target = yearling)
        playOut()
        expect {
            yearling.power shouldBe 5
            yearling.controller shouldBe alice.id
        }
    }

    // CR 603.4: checked again on resolution; the current power counts (CR 613.4c)
    @Test
    fun tamingStaysWhenTheCreatureShrinksInResponse() = scenario {
        alice.battlefield(taming)
        bob.battlefield(ettin)
        alice.hand(glance)
        attach(taming, ettin)
        beginStep(TurnStep.End, active = alice)
        alice.castsWithoutCosts(glance, target = ettin)
        playOut()
        expect {
            taming.zone shouldBe Zone.Battlefield
            ettin.controller shouldBe alice.id
        }
    }

    // ---- Kindled Benediction (Blessing)

    // CR 303.4e: the Aura's controller activates it, also on another player's creature
    @Test
    fun benedictionIsActivatedByItsController() = scenario {
        alice.battlefield("Plains", "Plains", benediction)
        bob.battlefield(yearling)
        attach(benediction, yearling)
        repeat(2) {
            alice.activates(benediction)
            playOut()
        }
        expect {
            yearling.power shouldBe 4
            yearling.toughness shouldBe 4
        }
    }

    // ---- Phantom Bulwark Plate (Illusionary Armor)

    // CR 603.2e, 115.1a, 603.3: the trigger resolves before the spell, so the damage finds a 2/2 again
    @Test
    fun bulwarkIsGoneBeforeTheSpellResolves() = scenario(players = 3) {
        alice.battlefield(yearling, bulwark)
        attach(bulwark, yearling)
        carol.battlefield("Mountain")
        carol.hand(jab)
        turn(priority = carol)
        expect { yearling.power shouldBe 6 }
        carol.casts(jab, target = yearling)
        playOut()
        expect {
            alice.graveyard has bulwark
            alice.graveyard has yearling
        }
    }

    // CR 113.6, 603.2e: the Aura spell targets the creature before the Aura is on the battlefield, so it doesn't trigger itself
    @Test
    fun bulwarkDoesntSeeItsOwnTargeting() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", yearling)
        alice.hand(bulwark)
        alice.casts(bulwark, target = yearling)
        playOut()
        expect {
            bulwark.zone shouldBe Zone.Battlefield
            yearling.toughness shouldBe 6
        }
    }
}
