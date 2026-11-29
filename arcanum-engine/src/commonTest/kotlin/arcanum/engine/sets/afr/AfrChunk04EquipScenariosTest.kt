package arcanum.engine.sets.afr

import arcanum.api.CardType
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * AFR chunk 04: Equipment that becomes a creature and stops being an Equipment, a bonus to the equipped creature or another one chosen
 * as it resolves, an equip cost in life and one cheaper per other Equipment, an unblockability judged by the equipped creature's power,
 * attaching to a token made by a die result, and a granted trigger that sacrifices the Equipment to copy the creature. Invented cards
 * with the real cards' oracle text (Vecna renamed Ossirak).
 */
class AfrChunk04EquipScenariosTest {
    private val bear = Cards.invent("Afr04 Hill Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Afr04 Burly Ox", "{2}{G}", "Creature — Ox", "", "4/4")
    private val wall = Cards.invent("Afr04 Hedge Wall", "{1}{G}", "Creature — Wall", "Defender", "0/5")
    private val ossirak = Cards.invent("Ossirak", "{2}{B}", "Legendary Creature — Zombie Wizard", "", "1/1")
    private val jolt = Cards.invent("Afr04 Quick Jolt", "{R}", "Instant", "Afr04 Quick Jolt deals 4 damage to any target.")
    private val cudgel = Cards.invent("Afr04 Plain Cudgel", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {1}")
    private val buckler = Cards.invent("Afr04 Plain Buckler", "{1}", "Artifact — Equipment", "Equipped creature gets +0/+1.\nEquip {1}")

    private val saber = Cards.invent("Afr04 Waltzing Saber", "{1}{W}", "Artifact — Equipment", """
        Equipped creature gets +2/+1.
        When equipped creature dies, you may have this Equipment become a 2/1 Construct artifact creature with flying and ward {1}. If you do, it isn't an Equipment.
        Equip {1}
    """.trimIndent())
    private val grasp = Cards.invent("Afr04 Grasp of the Lich", "{3}", "Legendary Artifact — Equipment", """
        At the beginning of combat on your turn, equipped creature or a creature you control named Ossirak gets +X/+X until end of turn, where X is the number of cards in your hand.
        Equip—Pay 1 life for each card in your hand.
        Equip {2}
    """.trimIndent())
    private val hauberk = Cards.invent("Afr04 Scale Hauberk", "{2}{W}", "Artifact — Equipment", """
        Equipped creature gets +3/+3 and has ward {1}. (Whenever equipped creature becomes the target of a spell or ability an opponent controls, counter it unless that player pays {1}.)
        Equip {3}. This ability costs {1} less to activate for each other Equipment you control. ({3}: Attach to target creature you control. Equip only as a sorcery.)
    """.trimIndent())
    private val picks = Cards.invent("Afr04 Burglar's Picks", "{1}{B}", "Artifact — Equipment", """
        Equipped creature can't be blocked as long as its power is 3 or less.
        Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
    """.trimIndent())
    private val spikeflail = Cards.invent("Afr04 Goblin Spikeflail", "{1}{R}", "Artifact — Equipment", """
        Equipped creature gets +1/+0 and has trample.
        Equip {1}{R}
        When this Equipment enters, roll a d20.
        1—9 | Create a 1/1 red Goblin creature token.
        10—20 | Create a 1/1 red Goblin creature token, then attach this Equipment to it.
    """.trimIndent())
    private val amulet = Cards.invent("Afr04 Mimic's Amulet", "{U}", "Artifact — Equipment", """
        Invoke Duplicity — Equipped creature gets +1/+1 and has "Whenever this creature deals combat damage to a player, you may sacrifice Afr04 Mimic's Amulet. If you do, create a token that's a copy of this creature."
        Equip {2}
    """.trimIndent())

    private fun arcanum.engine.scenario.Scenario.attachedTo(equipment: String): TargetRef? = state.objOrThrow(card(equipment)).attachedTo

    // CR 603.10a (looks back at what was equipped), 608.2d (the choice on resolution); CR 205.1b: a "Construct artifact creature" keeps
    // its other subtypes, so "it isn't an Equipment" removes that one (CR 205.1a); CR 301.5c: then it can't equip a creature
    @Test
    fun saberBecomesAConstructThatCanNoLongerEquip() = scenario {
        alice.battlefield(saber, bear, ox, "Mountain", "Plains")
        attach(saber, bear)
        alice.hand(jolt)
        alice.casts(jolt, target = bear, paying = listOf("Mountain"))
        while (pending == null && state.stack.isNotEmpty()) allPass()
        assertEquals(alice.id, decision<Decision.May>().player)
        alice.answers(Answer.YesNo(true))
        while (state.stack.isNotEmpty() && pending == null) allPass()
        expect {
            bear.zone shouldBe Zone.Graveyard
            saber.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            saber.subtypes shouldBe listOf(Subtype("Construct"))
            saber.power shouldBe 2
            saber.toughness shouldBe 1
            saber hasKeyword Keyword.Flying.kind
        }
        // its equip ability is still there, but it can't attach the creature it became to another (CR 301.5c, 701.3b)
        alice.activates(saber, target = ox, paying = listOf("Plains"))
        allPass()
        assertNull(attachedTo(saber))
        expect { ox.power shouldBe 4 }
    }

    // CR 603.3, 608.2d: declined, it stays an Equipment
    @Test
    fun saberStaysAnEquipmentWhenDeclined() = scenario {
        alice.battlefield(saber, bear, "Mountain")
        attach(saber, bear)
        alice.hand(jolt)
        alice.casts(jolt, target = bear)
        while (pending == null && state.stack.isNotEmpty()) allPass()
        alice.answers(Answer.YesNo(false))
        allPass()
        expect {
            saber.types shouldBe listOf(CardType.Artifact)
            saber.subtypes shouldBe listOf(Subtype("Equipment"))
        }
    }

    // CR 601.2f, 602.2b: the life paid is the number of cards in hand as the equip ability is activated
    @Test
    fun graspEquipsForLifePerCardInHand() = scenario {
        alice.battlefield(grasp, bear)
        alice.hand("Island", "Island", "Swamp")
        alice.activates(grasp, ability = 0, target = bear)
        allPass()
        expect { alice.life shouldBe 17 }
        assertEquals(TargetRef.Object(card(bear)), attachedTo(grasp))
    }

    // CR 608.2d: alone, the equipped creature gets +X/+X; X is the cards in hand as it resolves (CR 608.2h)
    @Test
    fun graspPumpsTheEquippedCreature() = scenario {
        alice.battlefield(grasp, bear)
        attach(grasp, bear)
        alice.hand("Island", "Island")
        advanceTo(TurnStep.BeginningOfCombat)
        while (state.stack.isNotEmpty() && pending == null) allPass()
        expect { bear.power shouldBe 4; bear.toughness shouldBe 4 }
    }

    // CR 608.2d: with Ossirak too, its controller chooses which one creature gets the bonus; it doesn't target
    @Test
    fun graspLetsYouChooseOssirakInstead() = scenario {
        alice.battlefield(grasp, bear, ossirak)
        attach(grasp, bear)
        alice.hand("Island", "Island", "Island")
        advanceTo(TurnStep.BeginningOfCombat)
        while (state.stack.isNotEmpty() && pending == null) allPass()
        alice.chooses(ossirak)
        while (state.stack.isNotEmpty() && pending == null) allPass()
        expect {
            ossirak.power shouldBe 4
            bear.power shouldBe 2
        }
    }

    // CR 601.2f: {3} less {1} for each of the two other Equipment you control
    @Test
    fun hauberkEquipsCheaperPerOtherEquipment() = scenario {
        alice.battlefield(hauberk, cudgel, buckler, bear, "Plains")
        alice.activates(hauberk, target = bear, paying = listOf("Plains"))
        allPass()
        expect { bear.power shouldBe 5; bear.toughness shouldBe 5 }
    }

    // CR 509.1b: judged by the equipped creature's power as blockers are declared, not the Equipment's
    @Test
    fun picksMakeASmallCreatureUnblockable() = scenario {
        alice.battlefield(picks, bear)
        attach(picks, bear)
        bob.battlefield(wall)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        allPass()
        assertFailsWith<IllegalArgumentException> { bob.blocks(wall to bear) }
    }

    // CR 509.1b: power 4 is more than 3, so it can be blocked
    @Test
    fun picksDontHelpAPowerfulCreature() = scenario {
        alice.battlefield(picks, ox)
        attach(picks, ox)
        bob.battlefield(wall)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ox)
        allPass()
        bob.blocks(wall to ox)
        allPass()
        allPass()
        expect { bob.life shouldBe 20 }
    }

    // CR 706.3a, 701.3a: on 10—20 the Equipment is attached to the Goblin it made
    @Test
    fun spikeflailEquipsTheGoblinOnAHighRoll() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(spikeflail)
        random(Answer.DieRolls(listOf(15)))
        alice.casts(spikeflail)
        while ((state.stack.isNotEmpty()) && pending == null) allPass()
        val goblin = state.battlefield.single { state.obj(it)?.token == true }
        assertEquals(TargetRef.Object(goblin), attachedTo(spikeflail))
        assertEquals(2, view()[goblin]?.characteristics?.power)
    }

    // CR 706.3a: on 1—9 the Goblin is made, the Equipment stays unattached
    @Test
    fun spikeflailOnlyMakesAGoblinOnALowRoll() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(spikeflail)
        random(Answer.DieRolls(listOf(9)))
        alice.casts(spikeflail)
        while ((state.stack.isNotEmpty()) && pending == null) allPass()
        assertEquals(1, state.battlefield.count { state.obj(it)?.token == true })
        assertNull(attachedTo(spikeflail))
    }

    // CR 510.3a, 701.21a: the creature's trigger sacrifices the Equipment; CR 707.2: the token copies the creature, not its Equipment bonus
    @Test
    fun amuletSacrificedForACopyOfTheCreature() = scenario {
        alice.battlefield(amulet, bear)
        attach(amulet, bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        while (pending !is Decision.May) allPass()
        alice.answers(Answer.YesNo(true))
        while (state.stack.isNotEmpty() && pending == null) allPass()
        val tokens = state.battlefield.filter { state.obj(it)?.token == true }
        assertEquals(1, tokens.size)
        assertEquals(2, view()[tokens.single()]?.characteristics?.power)
        expect {
            amulet.zone shouldBe Zone.Graveyard
            bob.life shouldBe 17
        }
    }
}
