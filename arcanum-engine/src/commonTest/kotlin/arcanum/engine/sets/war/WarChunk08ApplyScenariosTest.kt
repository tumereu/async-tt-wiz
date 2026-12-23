package arcanum.engine.sets.war

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

/** War of the Spark chunk 08 in play: a creature borrowed, untapped and given haste while the 2 damage goes to another target, a pump whose
 * target is gone drawing nothing, a creature surviving -5/-5 and exiled when it dies later that turn, an attack bonus by the greatest power
 * among your creatures, and a granted combat damage trigger destroying only the defending player's artifact or enchantment. */
class WarChunk08ApplyScenariosTest {
    private val pact = Cards.invent("Pact of Fervor", "{4}{R}{R}", "Sorcery",
        "Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn. Pact of Fervor deals 2 damage to any other target.")
    private val prod = Cards.invent("Brave Prod", "{W}", "Instant", """
        Target creature gets +1/+0 until end of turn.
        Draw a card.
    """.trimIndent())
    private val malice = Cards.invent("Fiendlord's Malice", "{2}{B}", "Instant",
        "Target creature gets -5/-5 until end of turn. If that creature would die this turn, exile it instead.")
    private val brawlers = Cards.invent("Rubblestreet Brawlers", "{1}{R}{G}", "Creature — Human Berserker", """
        Haste
        Whenever this creature attacks, it gets +X/+0 until end of turn, where X is the greatest power among creatures you control.
    """.trimIndent(), "0/4")
    private val breach = Cards.invent("Breach the Keep", "{4}{G}", "Sorcery",
        "Until end of turn, creatures you control get +2/+2 and gain \"Whenever this creature deals combat damage to a player or planeswalker, " +
            "destroy target artifact or enchantment defending player controls.\"")

    private val bear = Cards.invent("War08 Moss Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("War08 Hill Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val giant = Cards.invent("War08 Ridge Giant", "{4}{G}{G}", "Creature — Giant", "", "6/6")
    private val wurm = Cards.invent("War08 Moor Wurm", "{4}{G}", "Creature — Wurm", "", "5/5")
    private val blow = Cards.invent("War08 Final Blow", "{B}", "Instant", "Destroy target creature.")
    private val jolt = Cards.invent("War08 Spark Jolt", "{R}", "Instant", "War08 Spark Jolt deals 2 damage to target creature.")
    private val bobIdol = Cards.invent("War08 Stone Idol", "{2}", "Artifact", "")
    private val carolIdol = Cards.invent("War08 Brass Idol", "{2}", "Artifact", "")
    private val carolCharm = Cards.invent("War08 Ward Charm", "{1}{W}", "Enchantment", "")

    // CR 115.3: "any other target" can't be the creature chosen first, but any other creature or player; CR 613.1b, 302.6, 702.10a: the
    // borrowed creature, tapped by its owner, is untapped and attacks its owner at once; 3 players
    @Test
    fun pactBorrowsACreatureAndDamagesAnotherTarget() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(pact)
        bob.battlefield(bear, tapped = true, sick = true)
        carol.battlefield(ogre)
        alice.casts(pact)
        val first = pending as? Decision.Targets ?: fail("No target asked: $pending")
        assertEquals("creature", first.slot)
        targets(bear)
        val second = pending as? Decision.Targets ?: fail("No second target asked: $pending")
        assertEquals(false, target(bear) in second.options, "the borrowed creature offered for the damage")
        assertEquals(true, target(ogre) in second.options && target("carol") in second.options && target("alice") in second.options)
        targets("carol")
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        expect {
            bear.controller shouldBe alice.id
            bear.tapped shouldBe false
            bear hasKeyword Keyword.Haste.kind
            carol.life shouldBe 18
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, defender = "bob")
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 18 }
    }

    // CR 608.2b: with its only target gone, the spell doesn't resolve and its controller draws nothing
    @Test
    fun braveProdDrawsNothingWhenItsTargetIsGone() = scenario {
        alice.battlefield(bear)
        alice.library("Plains")
        alice.hand(prod)
        bob.hand(blow)
        alice.castsWithoutCosts(prod, target = bear)
        alice.passes()
        bob.castsWithoutCosts(blow, target = bear)
        resolveAll()
        expect {
            alice.graveyard has bear
            alice.hand.size shouldBe 0
            alice.library.size shouldBe 1
        }
    }

    // CR 611.2a, 608.2c: the pump, then the draw
    @Test
    fun braveProdPumpsAndDraws() = scenario {
        alice.battlefield(bear)
        alice.library("Plains")
        alice.hand(prod)
        alice.castsWithoutCosts(prod, target = bear)
        resolveAll()
        expect {
            bear.power shouldBe 3
            bear.toughness shouldBe 2
            alice.hand has "Plains"
        }
    }

    // CR 614.1a, 700.4: the replacement lasts the turn: a 6/6 survives as a 1/1 and is exiled when 2 damage kills it later that turn
    @Test
    fun maliceExilesASurvivorThatDiesLaterThatTurn() = scenario {
        bob.battlefield(giant)
        alice.hand(malice, jolt)
        alice.castsWithoutCosts(malice, target = giant)
        resolveAll()
        expect {
            giant.power shouldBe 1
            giant.toughness shouldBe 1
            bob.battlefield has giant
        }
        alice.castsWithoutCosts(jolt, target = giant)
        resolveAll()
        expect {
            bob.exile has giant
            bob.graveyard lacks giant
        }
    }

    // CR 608.2h: X is the greatest power among the attacker's controller's creatures as the trigger resolves (3), an opponent's 5/5 not counted
    @Test
    fun brawlersGetTheGreatestPowerAmongYourCreatures() = scenario {
        alice.battlefield(brawlers, ogre)
        bob.battlefield(wurm)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(brawlers)
        resolveAll()
        expect {
            brawlers.power shouldBe 3
            brawlers.toughness shouldBe 4
        }
    }

    // CR 611.2c, 613.1f: the attacker gets the ability; CR 508.5, 510.3a: its target is an artifact or enchantment of the player it attacked,
    // not of the other opponent; 3 players
    @Test
    fun breachDestroysOnlyTheDefendingPlayersArtifactOrEnchantment() = scenario(players = 3) {
        alice.battlefield(bear)
        alice.hand(breach)
        bob.battlefield(bobIdol)
        carol.battlefield(carolIdol, carolCharm)
        alice.castsWithoutCosts(breach)
        resolveAll()
        expect { bear.power shouldBe 4 }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, defender = "carol")
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) carol.blocks()
        advanceTo(TurnStep.CombatDamage)
        val offered = (pending as? Decision.Targets)?.options ?: fail("No target asked: $pending")
        assertEquals(setOf(target(carolIdol), target(carolCharm)), offered.toSet())
        targets(carolCharm)
        resolveAll()
        expect {
            carol.life shouldBe 16
            carol.graveyard has carolCharm
            carol.battlefield has carolIdol
            bob.battlefield has bobIdol
        }
    }
}
