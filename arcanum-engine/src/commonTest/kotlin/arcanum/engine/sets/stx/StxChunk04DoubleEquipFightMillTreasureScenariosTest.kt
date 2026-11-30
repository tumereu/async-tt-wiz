package arcanum.engine.sets.stx

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dft.hits
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * STX chunk 04: doubling a power X times (CR 701.10b), base power and toughness set on attack (CR 613.4b), an equip ability only for tokens
 * (CR 702.6c), a cost reduction for another instant or sorcery spell (CR 601.2f), milling by life gained, four targets from one graveyard,
 * cards counted after an exile, divided damage, and Treasure. Invented cards with the real cards' oracle text.
 */
class StxChunk04DoubleEquipFightMillTreasureScenariosTest {
    private val growth = Cards.invent("Compounding Bloom", "{X}{X}{G}{G}", "Sorcery", "Until end of turn, double target creature's power X times.")
    private val wyrm = Cards.invent("Ozrevan, Fractal Wyrm", "{3}{G}{U}", "Legendary Creature — Elder Dragon", """
        Flying, trample
        When Ozrevan, Fractal Wyrm enters, double the number of +1/+1 counters on target creature you control.
        Whenever Ozrevan, Fractal Wyrm attacks, you may have the base power and toughness of other creatures you control become equal to Ozrevan, Fractal Wyrm's power and toughness until end of turn.
    """, "4/4")
    private val amplimancer = Cards.invent("Brash Swellcaster", "{1}{G}", "Creature — Elf Druid", "{4}{G}: Double this creature's power and toughness until end of turn.", "2/2")
    private val pennant = Cards.invent("Rally Streamer", "{1}", "Artifact — Equipment", """
        Equipped creature gets +1/+1 and has vigilance and trample.
        Equip creature token {1}
        Equip {3}
    """)
    private val boots = Cards.invent("Gustwalker Sandals", "{1}", "Artifact — Equipment", """
        Equipped creature has flying.
        Whenever equipped creature deals combat damage to a player, draw a card, then discard a card.
        Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val duel = Cards.invent("Arcane Bout", "{2}{G}", "Sorcery", """
        This spell costs {2} less to cast if you've cast another instant or sorcery spell this turn.
        Target creature you control gets +1/+2 until end of turn. Then it fights target creature you don't control. (Each deals damage equal to its power to the other.)
    """)
    private val kettle = Cards.invent("Blighted Kettle", "{2}{B}", "Artifact", """
        {T}, Discard a card: Create a 1/1 black and green Pest creature token with "When this token dies, you gain 1 life."
        {1}, {T}: Each opponent mills cards equal to the amount of life you gained this turn.
        {4}, {T}: Exile four target cards from a single graveyard. Draw a card.
    """)
    private val dig = Cards.invent("Ruinsite Dig", "{R}{W}", "Enchantment", """
        At the beginning of your end step, mill a card. If a land card was milled this way, you gain 1 life. Otherwise, this enchantment deals 1 damage to each opponent. (To mill a card, put the top card of your library into your graveyard.)
        {5}, Exile a creature card from your graveyard: Create a tapped 3/2 red and white Spirit creature token.
    """)
    private val capstone = Cards.invent("Capstone of Learning", "{X}{U}{R}", "Sorcery",
        "Exile the top X cards of your library. For each land card exiled this way, create a Treasure token. For each blue card exiled this way, draw a card. For each red card exiled this way, Capstone of Learning deals 1 damage to each opponent.")
    private val magnum = Cards.invent("Molten Magnum", "{6}{U}{R}", "Instant", """
        Molten Magnum deals 4 damage divided as you choose among any number of targets. Tap two target permanents. Create a 4/4 blue and red Elemental creature token. Draw two cards.
        {U/R}{U/R}, Discard this card: Create a Treasure token.
    """)
    private val command = Cards.invent("Chromaflare Command", "{1}{U}{R}", "Instant", """
        Choose two —
        • Chromaflare Command deals 2 damage to any target.
        • Target player draws two cards, then discards two cards.
        • Target player creates a Treasure token.
        • Destroy target artifact.
    """)
    private val insight = Cards.invent("Abrupt Insight", "{1}{R}", "Instant", """
        Target creature gets +2/+0 and gains first strike until end of turn.
        Create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
    """)
    private val bear = Cards.invent("Quadrangle Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Quadrangle Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val cantrip = Cards.invent("Quadrangle Trick", "{G}", "Instant", "You gain 1 life.")
    private val tonic = Cards.invent("Quadrangle Tonic", "{W}", "Instant", "You gain 3 life.")
    private val recruit = Cards.invent("Quadrangle Muster", "{W}", "Sorcery", "Create a 1/1 white Soldier creature token.")
    private val blueCard = Cards.invent("Quadrangle Azure Note", "{U}", "Sorcery", "Draw a card.")
    private val redCard = Cards.invent("Quadrangle Crimson Note", "{R}", "Sorcery", "You gain 1 life.")
    private val trinket = Cards.invent("Quadrangle Trinket", "{1}", "Artifact", "")

    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // CR 701.10b, 107.3: X = 2 doubles the 2/2's power twice, 2 → 4 → 8; its toughness stays
    @Test
    fun exponentialGrowthDoublesXTimes() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", bear)
        alice.hand(growth)
        alice.casts(growth, target = bear, x = 2)
        playOut()
        expect {
            bear.power shouldBe 8
            bear.toughness shouldBe 2
        }
    }

    // CR 701.10c: a negative power doubled X times keeps doubling down (-1 → -2 → -4)
    @Test
    fun exponentialGrowthOnANegativePower() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", bear)
        alice.hand(growth)
        effect(alice, arcanum.api.Mechanic.ModifyPowerToughness(arcanum.api.Value.Fixed(-3), arcanum.api.Value.Fixed(0)), on = listOf(bear))
        alice.casts(growth, target = bear, x = 2)
        playOut()
        expect { bear.power shouldBe -4 }
    }

    // CR 613.4b, 613.4c: on attack the other creatures' base power and toughness become the wyrm's 4/4; a +1/+1 counter still applies after it
    // (layer 7c), and an opponent's creature isn't affected
    @Test
    fun wyrmSetsTheOthersBasePowerAndToughness() = scenario(players = 3) {
        alice.battlefield(wyrm, bear)
        alice.battlefield(amplimancer, counters = listOf(p1p1 to 1))
        bob.battlefield(ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(wyrm, defender = "bob")
        resolveAll()
        may(true)
        resolveAll()
        expect {
            bear.power shouldBe 4
            bear.toughness shouldBe 4
            amplimancer.power shouldBe 5
            amplimancer.toughness shouldBe 5
            ogre.power shouldBe 3
            wyrm.power shouldBe 4
        }
    }

    // CR 603.5: declining leaves them as they were
    @Test
    fun wyrmMayDecline() = scenario {
        alice.battlefield(wyrm, bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(wyrm)
        resolveAll()
        may(false)
        resolveAll()
        expect { bear.power shouldBe 2 }
    }

    // CR 701.10b: the activated ability makes the 2/2 a 4/4 until end of turn
    @Test
    fun amplimancerDoublesPowerAndToughness() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", amplimancer)
        alice.activates(amplimancer)
        playOut()
        expect {
            amplimancer.power shouldBe 4
            amplimancer.toughness shouldBe 4
        }
    }

    // CR 702.6c: "Equip creature token" may target only a creature token; the plain equip ability any creature you control (CR 702.6d)
    @Test
    fun pennantsCheapEquipTargetsOnlyTokens() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", pennant, bear)
        alice.hand(recruit)
        alice.casts(recruit)
        playOut()
        alice.activates(pennant, ability = 0)
        val tokenOnly = decision<Decision.Targets>()
        assertEquals(listOf(target("Soldier Token")), tokenOnly.options, "only the token")
        answer(Answer.Targets(tokenOnly.options))
        playOut()
        expect {
            "Soldier Token".power shouldBe 2
            "Soldier Token" hasKeyword Keyword.Vigilance.kind
            "Soldier Token" hasKeyword Keyword.Trample.kind
        }
    }

    // CR 702.6d: the {3} equip ability may target a nontoken creature
    @Test
    fun pennantsOtherEquipTargetsAnyCreature() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", pennant, bear)
        alice.activates(pennant, ability = 1)
        answer(Answer.Targets(listOf(target(bear))))
        playOut()
        expect { bear.power shouldBe 3 }
    }

    // CR 301.5, 702.6a: the equipped creature flies, and its combat damage to a player makes the Equipment's controller draw, then discard
    @Test
    fun bootsLootOnCombatDamage() = scenario {
        alice.battlefield(boots, bear)
        attach(boots, bear)
        alice.hand("Island")
        alice.library("Plains", "Swamp")
        bob.library("Forest")
        expect { bear hasKeyword Keyword.Flying.kind }
        hits(bear)
        alice.chooses("Island")
        resolveAll()
        expect {
            bob.life shouldBe 18
            alice.graveyard has "Island"
            alice.hand.names shouldBe listOf("Plains")
        }
    }

    // CR 601.2f: after another instant was cast this turn the duel costs {G}; CR 701.14a: the 3/4 fights the 3/3, which dies
    @Test
    fun duelCostsLessAfterAnotherInstantAndFights() = scenario {
        alice.battlefield("Forest", "Forest", bear)
        alice.hand(cantrip, duel)
        bob.battlefield(ogre)
        alice.casts(cantrip)
        playOut()
        alice.casts(duel, targets = listOf(bear, ogre))
        playOut()
        expect {
            bob.graveyard has ogre
            alice.battlefield has bear
            card(bear).view.obj?.damage shouldBe 3
            alice.graveyard has duel
        }
    }

    // CR 601.2f: with no other instant or sorcery cast this turn it costs {2}{G}, which one Forest can't pay
    @Test
    fun duelCostsFullWithoutAnotherSpell() = scenario {
        alice.battlefield("Forest", bear)
        alice.hand(duel)
        bob.battlefield(ogre)
        alice.casts(duel, targets = listOf(bear, ogre))
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty(), "{2}{G} can't be paid with one Forest")
    }

    // CR 701.17a, 119.9: each opponent mills cards equal to the 3 life Alice gained this turn
    @Test
    fun kettleMillsEachOpponentByLifeGained() = scenario(players = 3) {
        alice.battlefield("Plains", "Swamp", kettle)
        alice.hand(tonic)
        bob.library("Island", "Island", "Island", "Island")
        carol.library("Forest", "Forest", "Forest", "Forest")
        alice.casts(tonic, paying = listOf("Plains"))
        playOut()
        alice.activates(kettle, ability = 1)
        playOut()
        expect {
            bob.graveyard.size shouldBe 3
            carol.graveyard.size shouldBe 3
            alice.graveyard.size shouldBe 1
        }
    }

    // CR 115.1, 115.3: the four targets must all be in one graveyard (Bob has only three, Carol four); then Alice draws
    @Test
    fun kettleExilesFourFromOneGraveyard() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", kettle)
        alice.library("Plains")
        bob.graveyard("Island", "Island", "Island")
        carol.graveyard("Forest", "Forest", "Forest", "Forest")
        alice.activates(kettle, ability = 2)
        val slot = decision<Decision.Targets>()
        assertEquals(4, slot.min)
        val carols = slot.options.filter { state.obj((it as arcanum.engine.state.TargetRef.Object).id)?.owner == carol.id }
        answer(Answer.Targets(carols))
        playOut()
        expect {
            carol.graveyard.size shouldBe 0
            bob.graveyard.size shouldBe 3
            alice.hand has "Plains"
        }
    }

    // CR 701.17c: a land milled this way gains 1 life; otherwise each opponent is dealt 1 damage
    @Test
    fun digMillsALandAndGainsLife() = scenario(players = 3) {
        alice.battlefield(dig)
        alice.library("Mountain", "Mountain")
        advanceTo(TurnStep.End)
        playOut()
        expect {
            alice.life shouldBe 21
            bob.life shouldBe 20
            alice.graveyard has "Mountain"
        }
    }

    // CR 701.17c: a nonland card milled deals 1 damage to each opponent
    @Test
    fun digMillsANonlandAndDealsDamage() = scenario(players = 3) {
        alice.battlefield(dig)
        alice.library(bear, "Mountain")
        advanceTo(TurnStep.End)
        playOut()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 19
            carol.life shouldBe 19
        }
    }

    // CR 601.2h, 602.2b: the exile cost takes a creature card from the payer's own graveyard only; an opponent's creature card can't pay it (the
    // audit's worry is unfounded), Alice's own can
    @Test
    fun digExilesOnlyFromItsControllersGraveyard() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Mountain", "Mountain", dig)
        bob.graveyard(bear)
        assertFailsWith<IllegalArgumentException>("Bob's creature card can't pay the cost") { alice.activates(dig, ability = 0) }
    }

    // CR 601.2h: Alice's own creature card pays it; the Spirit enters tapped
    @Test
    fun digMakesATappedSpirit() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Mountain", "Mountain", dig)
        alice.graveyard(ogre)
        alice.activates(dig, ability = 0)
        playOut()
        expect {
            alice.exile has ogre
            card("Spirit Token").tapped shouldBe true
            "Spirit Token".power shouldBe 3
        }
    }

    // CR 608.2c: with X = 3 the land makes a Treasure, the blue card a draw, the red card 1 damage to each opponent
    @Test
    fun capstoneCountsWhatItExiled() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Mountain", "Mountain", "Mountain")
        alice.hand(capstone)
        alice.library("Forest", blueCard, redCard, "Plains")
        alice.casts(capstone, x = 3)
        playOut()
        expect {
            alice.battlefield.names.count { it == "Treasure Token" } shouldBe 1
            alice.hand has "Plains"
            bob.life shouldBe 19
            carol.life shouldBe 19
            alice.exile.size shouldBe 3
        }
    }

    // CR 601.2d: 4 damage divided 3 to Bob's ogre and 1 to Carol; two target permanents tapped; a 4/4 Elemental and two cards
    @Test
    fun magnumDividesDamageAndTapsTwo() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(magnum)
        alice.library("Plains", "Plains")
        bob.battlefield(ogre, trinket)
        carol.battlefield(bear)
        perform(arcanum.engine.input.Input.Cast(alice.id, card(magnum)))
        answer(Answer.Targets(listOf(target(ogre), target("carol"))))
        answer(Answer.Targets(listOf(target(trinket), target(bear))))
        answer(Answer.Division(listOf(Share(target(ogre), 3), Share(target("carol"), 1))))
        playOut()
        expect {
            bob.graveyard has ogre
            carol.life shouldBe 19
            trinket.tapped shouldBe true
            bear.tapped shouldBe true
            alice.battlefield has "Elemental Token"
            alice.hand.size shouldBe 2
        }
    }

    // CR 602.1, 113.6: from the hand, {U/R}{U/R} and discarding it makes a Treasure
    @Test
    fun magnumDiscardsForATreasure() = scenario {
        alice.battlefield("Island", "Mountain")
        alice.hand(magnum)
        alice.activates(magnum)
        playOut()
        expect {
            alice.graveyard has magnum
            alice.battlefield has "Treasure Token"
        }
    }

    // CR 700.2, 111.2: the targeted player (Bob) creates the Treasure; the artifact is destroyed
    @Test
    fun commandGivesATreasureAndDestroysAnArtifact() = scenario(players = 3) {
        alice.battlefield("Island", "Mountain", "Mountain")
        alice.hand(command)
        carol.battlefield(trinket)
        alice.casts(command, targets = listOf("bob", trinket), modes = listOf(2, 3))
        playOut()
        expect {
            bob.battlefield has "Treasure Token"
            alice.battlefield lacks "Treasure Token"
            carol.graveyard has trinket
        }
    }

    // CR 702.7b, 111.10a: the creature gets +2/+0 and first strike; Alice gets a Treasure
    @Test
    fun insightPumpsAndMakesATreasure() = scenario {
        alice.battlefield("Mountain", "Mountain", bear)
        alice.hand(insight)
        alice.casts(insight, target = bear)
        playOut()
        expect {
            bear.power shouldBe 4
            bear hasKeyword Keyword.FirstStrike.kind
            alice.battlefield has "Treasure Token"
        }
    }
}
