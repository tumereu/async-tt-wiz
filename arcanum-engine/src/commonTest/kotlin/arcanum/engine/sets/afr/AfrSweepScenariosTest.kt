package arcanum.engine.sets.afr

import arcanum.api.CardDefinition
import arcanum.api.Color
import arcanum.api.Layout
import arcanum.api.PredefinedTokens
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.fin.resolveAll
import arcanum.engine.sets.fin.targets
import arcanum.engine.sets.fin.yes
import kotlin.test.Test
import kotlin.test.assertEquals

/** AFR sweep: siblings of the set's engine and parser fixes, played with invented cards (each passes now and stays as a regression test). */
class AfrSweepScenariosTest {
    private val offerer = Cards.invent("Ridgeback Offerer", "{2}{B}", "Creature — Boar",
        "Whenever this creature attacks, you may sacrifice another creature. When you do, target creature gets -X/-X until end of turn, where X is the sacrificed creature's power.",
        "3/3")
    private val mourner = Cards.invent("Coin-Sworn Mourner", "{2}{R}", "Creature — Goblin",
        "Whenever another creature you control dies, if mana from a Treasure was spent to cast it, create a Treasure token.", "2/2")
    private val chorus = Cards.invent("Rallying Chorus", "{1}{G}", "Instant", "Target creature gets +1/+1 until end of turn for each other creature you control.")
    private val mantle = Cards.invent("Mantle of the Flock", "{1}{G}", "Enchantment — Aura",
        "Enchant creature\nEnchanted creature gets +1/+1 for each other creature you control.")
    private val augur = Cards.invent("Seedbank Augur", "{2}{G}", "Creature — Elf Druid",
        "When this creature enters, reveal the top card of your library. If it's a land card, you may put it onto the battlefield tapped. Otherwise, put that card into your hand.",
        "2/2")
    private val tithe = Cards.invent("Pyre Tithe", "{3}{U}", "Sorcery",
        "Reveal the top card of your library. If it's an instant or sorcery card, you may cast it without paying its mana cost. Otherwise, put that card into your hand.")
    private val restorer = Cards.invent("Burrowfield Restorer", "{3}{W}", "Creature — Human Cleric",
        "Landfall — Whenever a land you control enters, return target creature card with mana value 2 or less from your graveyard to the battlefield. You gain life equal to that creature's toughness.",
        "2/3")
    private val treasure = Cards.define("AfrSweep Treasure Proxy", CardDefinition(Layout.Normal, listOf(PredefinedTokens.face("Treasure")!!.copy(name = "AfrSweep Treasure Proxy"))))
    private val goblin = Cards.invent("AfrSweep Ember Goblin", "{R}", "Creature — Goblin", "", "1/1")
    private val slay = Cards.invent("AfrSweep Slay", "{B}", "Instant", "Destroy target creature.")
    private val ogre = Cards.invent("AfrSweep Hill Ogre", "{3}{R}", "Creature — Ogre", "", "3/2")
    private val bear = Cards.invent("AfrSweep Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val wall = Cards.invent("AfrSweep Wall", "{1}{W}", "Creature — Wall", "", "0/4")
    private val troll = Cards.invent("AfrSweep Troll", "{2}{G}", "Creature — Troll", "", "3/3")
    private val insight = Cards.invent("AfrSweep Insight", "{U}", "Instant", "Draw a card.")
    private val tusker = Cards.invent("Pyrecall Tusker", "{X}{R}", "Creature — Boar",
        "When this creature enters, you may sacrifice another creature. When you do, this creature deals X damage to any target.", "2/2")
    private val cogEngine = Cards.invent("Resonant Cog Engine", "{3}", "Artifact",
        "If a triggered ability of a permanent you control triggers, that ability triggers an additional time.")
    private val seer = Cards.invent("Isle-Bound Seer", "{2}{U}", "Creature — Human Wizard", "When you control no Islands, sacrifice this creature. You gain 2 life.", "1/1")

    private fun arcanum.engine.scenario.Scenario.treasures(): Int = alice.battlefield.names.count { it == "Treasure Token" }

    // CR 603.12, 608.2h: X of "where X is the sacrificed creature's power" is the 3-power Ogre as it last existed: Bob's 3/3 Troll dies
    @Test
    fun offererGivesMinusXOfTheSacrificedCreature() = scenario {
        alice.battlefield(offerer, ogre)
        bob.battlefield(troll)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(offerer)
        resolveAll()
        yes()
        if (pending is Decision.ChooseObjects) alice.chooses(ogre)
        resolveAll()
        targets(troll)
        expect { ogre.zone shouldBe Zone.Graveyard; troll.zone shouldBe Zone.Graveyard }
    }

    // CR 603.10a, 608.2h, 106.3: the Goblin cast with Treasure mana dies: its last known information says Treasure mana was spent, a
    // Treasure is made
    @Test
    fun mournerSeesTreasureManaOfTheCreatureThatDied() = scenario {
        alice.battlefield(mourner, treasure, "Swamp")
        alice.hand(goblin, slay)
        alice.activates(treasure, color = Color.Red)
        alice.casts(goblin)
        resolveAll()
        alice.casts(slay, target = goblin)
        resolveAll()
        expect { goblin.zone shouldBe Zone.Graveyard }
        assertEquals(1, treasures())
    }

    // CR 603.4: cast with a land's mana, no Treasure
    @Test
    fun mournerIgnoresACreatureCastWithoutTreasureMana() = scenario {
        alice.battlefield(mourner, "Mountain", "Swamp")
        alice.hand(goblin, slay)
        alice.casts(goblin)
        resolveAll()
        alice.casts(slay, target = goblin)
        resolveAll()
        expect { goblin.zone shouldBe Zone.Graveyard }
        assertEquals(0, treasures())
    }

    // CR 109.5, 608.2h: the Bear gets +1/+1 for each creature other than itself (the Wall and the Troll), three players
    @Test
    fun chorusCountsCreaturesOtherThanItsTarget() = scenario(players = 3) {
        alice.battlefield(bear, wall, troll, "Forest", "Forest")
        carol.battlefield(ogre)
        alice.hand(chorus)
        alice.casts(chorus, target = bear)
        resolveAll()
        expect { bear.power shouldBe 4; bear.toughness shouldBe 4 }
    }

    // CR 109.5, 613.4c: the enchanted Bear isn't one of the "other" creatures: +2/+2 for the Wall and the Troll
    @Test
    fun mantleCountsCreaturesOtherThanTheEnchantedOne() = scenario {
        alice.battlefield(bear, wall, troll, "Forest", "Forest")
        alice.hand(mantle)
        alice.casts(mantle, target = bear)
        resolveAll()
        expect { bear.power shouldBe 4; bear.toughness shouldBe 4 }
    }

    // CR 608.2c (rulings register, Treasure Chest): a declined land goes to the hand like a nonland card
    @Test
    fun augurPutsADeclinedLandIntoTheHand() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(augur)
        alice.library("Plains", "Island")
        alice.casts(augur)
        resolveAll()
        yes(false)
        expect { alice.hand.names shouldBe listOf("Plains") }
    }

    // CR 608.2c: an accepted land is put onto the battlefield tapped, not into the hand
    @Test
    fun augurPutsAnAcceptedLandOntoTheBattlefieldTapped() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(augur)
        alice.library("Plains", "Island")
        alice.casts(augur)
        resolveAll()
        yes()
        expect { alice.hand.names shouldBe emptyList(); alice.battlefield.names.count { it == "Plains" } shouldBe 1 }
    }

    // CR 608.2c, 608.2g: a declined instant goes to the hand; cast, it resolves (draws the Island) and goes to the graveyard
    @Test
    fun titheDeclinedInstantGoesToTheHand() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(tithe)
        alice.library(insight, "Island")
        alice.casts(tithe)
        resolveAll()
        yes(false)
        expect { alice.hand.names shouldBe listOf("AfrSweep Insight") }
    }

    @Test
    fun titheCastsAnAcceptedInstant() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(tithe)
        alice.library(insight, "Island")
        alice.casts(tithe)
        resolveAll()
        yes()
        resolveAll()
        expect { insight.zone shouldBe Zone.Graveyard; alice.hand.names shouldBe listOf("Island") }
    }

    // CR 608.2c, 400.7: "that creature" is the Bear the landfall trigger returned (toughness 2), not the land
    @Test
    fun restorerGainsTheReturnedCreaturesToughness() = scenario {
        alice.battlefield(restorer)
        alice.graveyard(bear)
        alice.hand("Plains")
        alice.plays("Plains")
        resolveAll()
        targets(bear)
        expect { bear.zone shouldBe Zone.Battlefield; alice.life shouldBe 22 }
    }

    // CR 603.2d, 603.8: sibling of the dungeon-room fix (afr chunk 10): a state trigger has no trigger event either, and "triggers an
    // additional time" applies to it: two instances, 4 life (the second sacrifice finds nothing)
    @Test
    fun stateTriggerTriggersAnAdditionalTime() = scenario {
        alice.battlefield(cogEngine, seer)
        advanceTo(TurnStep.BeginningOfCombat)
        resolveAll()
        expect { seer.zone shouldBe Zone.Graveyard; alice.life shouldBe 24 }
    }

    // CR 603.8: without the Engine, one instance
    @Test
    fun stateTriggerTriggersOnceAlone() = scenario {
        alice.battlefield(seer)
        advanceTo(TurnStep.BeginningOfCombat)
        resolveAll()
        expect { seer.zone shouldBe Zone.Graveyard; alice.life shouldBe 22 }
    }

    // CR 107.3m, 603.12: sibling of the modal enters trigger's X fix (afr chunk 02): X in a reflexive trigger of an enters trigger is the
    // X the creature was cast with (3), three players
    @Test
    fun tuskerReflexiveTriggerUsesTheCastX() = scenario(players = 3) {
        alice.battlefield(bear, "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(tusker)
        alice.casts(tusker, x = 3)
        resolveAll()
        yes()
        if (pending is Decision.ChooseObjects) alice.chooses(bear)
        resolveAll()
        targets("carol")
        expect { bear.zone shouldBe Zone.Graveyard; carol.life shouldBe 17; bob.life shouldBe 20 }
    }
}
