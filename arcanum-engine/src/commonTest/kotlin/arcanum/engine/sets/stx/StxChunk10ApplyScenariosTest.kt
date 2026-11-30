package arcanum.engine.sets.stx

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * STX chunk 10: an optional life payment for flying (CR 118.12), a trigger on each attacker whose power equals its toughness
 * (CR 603.2, 208.1), a modal double-faced sorcery that destroys all but one chosen creature or planeswalker (CR 701.8, 608.2d), and
 * a "choose two" sorcery with a sacrifice by a targeted opponent (CR 700.2d, 701.21). Invented cards with the real cards' oracle text.
 */
class StxChunk10ApplyScenariosTest {
    private val poet = Cards.invent("Haughty Rhymer", "{1}{B}", "Creature — Human Warlock",
        "Whenever this creature attacks, you may pay 2 life. If you do, it gains flying until end of turn.", "2/1")
    private val symmetrist = Cards.invent("Balanced Geometer", "{2}{G}{G}", "Creature — Rhino Druid", """
        Reach
        Whenever a creature you control with power equal to its toughness attacks, it gains trample until end of turn.
    """, "4/4")
    private val square = Cards.invent("Square Scholar", "{1}{G}", "Creature — Human", "", "2/2")
    private val lopsided = Cards.invent("Lopsided Scholar", "{1}{G}", "Creature — Human", "", "3/1")
    private val weaver = Cards.inventFaces("ModalDoubleFaced",
        face("Devoted Weaver", "{2}{W}", "Creature — Human Cleric", "Exile this creature: Creatures you control gain indestructible until end of turn.", "2/3", null, null),
        face("Vain Reckoning", "{5}{B}{B}{B}", "Sorcery", "Choose a creature or planeswalker, then destroy all other creatures and planeswalkers.", null, null, null))
    private val command = Cards.invent("Quill and Ink Directive", "{2}{W}{B}", "Sorcery", """
        Choose two —
        • Target creature gets +3/+3 and gains flying until end of turn.
        • Return target creature card with mana value 2 or less from your graveyard to the battlefield.
        • Target player draws a card and loses 1 life.
        • Target opponent sacrifices a creature of their choice.
    """)
    private val spirit = Cards.invent("Cairn Spirit", "{1}{W}", "Creature — Spirit Bird", """
        Flying
        {4}, Exile a card from your graveyard: Target creature gains flying until end of turn.
    """, "1/2")
    private val walker = Cards.invent("Quadrangle Seer", "{3}{U}", "Planeswalker — Campus", "", null, "4")
    private val ox = Cards.invent("Lecture Hall Ox", "{1}{G}", "Creature — Ox", "", "2/2")
    private val brute = Cards.invent("Quad Brute", "{3}{R}", "Creature — Ogre", "", "4/3")
    private val ogre = Cards.invent("Cloister Ogre Chief", "{3}{R}", "Creature — Ogre", "", "4/3")
    private val cub = Cards.invent("Dorm Cub", "{1}", "Creature — Bear", "", "1/1")

    // CR 118.12, 603.4: paying 2 life gives flying
    @Test
    fun payingTwoLifeGivesFlying() = scenario {
        alice.battlefield(poet)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(poet)
        playOut(may = true)
        expect {
            alice.life shouldBe 18
            poet hasKeyword Keyword.Flying.kind
        }
    }

    // CR 118.12: declining the payment leaves life and abilities as they were
    @Test
    fun notPayingLeavesItGroundedAndLifeUntouched() = scenario {
        alice.battlefield(poet)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(poet)
        playOut(may = false)
        expect {
            alice.life shouldBe 20
            poet lacksKeyword Keyword.Flying.kind
        }
    }

    // CR 603.2, 208.1: only the attackers with power equal to toughness gain trample, the 4/4 and the 2/2 but not the 3/1; opponents' creatures never
    @Test
    fun onlyAttackersWithPowerEqualToToughnessGainTrample() = scenario {
        alice.battlefield(symmetrist, square, lopsided)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(symmetrist, square, lopsided)
        playOut()
        expect {
            symmetrist hasKeyword Keyword.Trample.kind
            square hasKeyword Keyword.Trample.kind
            lopsided lacksKeyword Keyword.Trample.kind
        }
    }

    // CR 608.2d, 701.8, 3+ players: the chosen creature survives; every other creature and planeswalker of all three players is destroyed, lands stay
    @Test
    fun deadlyVanityDestroysAllButTheChosenOne() = scenario(players = 3) {
        alice.battlefield(*Array(8) { "Swamp" }, ox)
        alice.battlefield(walker, counters = listOf(CounterKind.Loyalty to 4))
        bob.battlefield(brute, "Forest")
        carol.battlefield(cub)
        alice.hand(weaver)
        alice.casts(weaver, way = CastWay(face = 1))
        playOut(brute)
        expect {
            bob.battlefield has brute
            bob.battlefield has "Forest"
            alice.graveyard has ox
            alice.graveyard has walker
            carol.graveyard has cub
            alice.battlefield has "Swamp"
        }
    }

    // CR 608.2d: the caster may choose their own planeswalker; their creature and the others' die
    @Test
    fun deadlyVanityMayKeepAPlaneswalker() = scenario {
        alice.battlefield(*Array(8) { "Swamp" }, ox)
        alice.battlefield(walker, counters = listOf(CounterKind.Loyalty to 4))
        bob.battlefield(brute)
        alice.hand(weaver)
        alice.casts(weaver, way = CastWay(face = 1))
        playOut(walker)
        expect {
            alice.battlefield has walker
            alice.graveyard has ox
            bob.graveyard has brute
        }
    }

    // CR 702.12, 118.3: exiling the Weaver gives the other creatures indestructible against a sweeper (front face)
    @Test
    fun weaverExilesItselfToProtectCreatures() = scenario {
        alice.battlefield(weaver, ox)
        alice.activates(weaver, ability = 0)
        playOut()
        expect {
            alice.battlefield has ox
            ox hasKeyword Keyword.Indestructible.kind
        }
    }

    // CR 700.2d, 701.21, 3+ players: the first and fourth modes; Alice targets Carol, who chooses what to sacrifice
    @Test
    fun commandPumpsAndMakesChosenOpponentSacrifice() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Swamp", "Swamp", ox)
        bob.battlefield(brute)
        carol.battlefield(cub, ogre)
        alice.hand(command)
        alice.casts(command)
        answer(Answer.Modes(listOf(0, 3)))
        answer(Answer.Targets(listOf(target(ox))))
        answer(Answer.Targets(listOf(target(carol.id.value))))
        playOut(cub)
        expect {
            ox.power shouldBe 5
            ox hasKeyword Keyword.Flying.kind
            carol.graveyard has cub
            bob.battlefield has brute
        }
    }

    // CR 700.2d, 121.1, 120.3: the draw-and-lose mode on Bob, and the return mode puts a mana value 2 card from the graveyard onto the battlefield
    @Test
    fun commandReturnsASmallCreatureAndMakesAPlayerDraw() = scenario {
        alice.battlefield("Plains", "Plains", "Swamp", "Swamp")
        alice.graveyard(ox, brute)
        bob.library("Island", "Island")
        alice.hand(command)
        alice.casts(command)
        answer(Answer.Modes(listOf(1, 2)))
        val d = decision<Decision.Targets>()
        assertTrue(target(ox) in d.options && target(brute) !in d.options, "mana value 2 or less only: ${d.options}")
        answer(Answer.Targets(listOf(target(ox))))
        answer(Answer.Targets(listOf(target(bob.id.value))))
        playOut()
        expect {
            alice.battlefield has ox
            alice.graveyard has brute
            bob.hand has "Island"
            bob.life shouldBe 19
        }
    }

    // CR 118.3, 404.1: "from your graveyard": only Alice's own card can be exiled for the cost, never Bob's
    @Test
    fun stoneriseExilesOnlyACardFromYourOwnGraveyard() = scenario {
        alice.battlefield(spirit, "Plains", "Plains", "Plains", "Plains", ox)
        alice.graveyard(cub)
        bob.graveyard(brute)
        alice.activates(spirit, ability = 0, target = ox)
        playOut()
        expect {
            alice.graveyard.size shouldBe 0
            bob.graveyard has brute
            ox hasKeyword Keyword.Flying.kind
        }
    }
}
