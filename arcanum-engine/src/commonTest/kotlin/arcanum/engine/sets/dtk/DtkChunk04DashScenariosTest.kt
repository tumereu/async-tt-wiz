package arcanum.engine.sets.dtk

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.alternativeOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** DTK chunk 04: dash with the abilities its creatures have, and an ability that lowers dash costs. */
class DtkChunk04DashScenariosTest {
    private val dashText = "(You may cast this spell for its dash cost. If you do, it gains haste, and it's returned from the battlefield to its owner's hand at the beginning of the next end step.)"
    private val warcaller = Cards.invent("Orcish Warcaller", "{3}{R}", "Creature — Orc Berserker", """
        Dash costs you pay cost {2} less (as long as this creature is on the battlefield).
        Dash {2}{R} $dashText
    """.trimIndent(), "3/3")
    private val pebble = Cards.invent("Catalyst Pebble", "{2}", "Artifact", """
        Flashback costs you pay cost {2} less.
        Flashback costs your opponents pay cost {2} more.
    """.trimIndent())
    private val ambusher = Cards.invent("Ambusher of the Pass", "{2}{B}", "Creature — Orc Shaman", """
        Whenever this creature or another creature you control enters, that creature gets +2/+2 until end of turn.
        Dash {3}{B} $dashText
    """.trimIndent(), "2/2")
    private val frontrunner = Cards.invent("Steppe Frontrunner", "{2}{R}", "Creature — Human Berserker", """
        Trample
        Steppe Frontrunner's power is equal to the number of creatures you control.
        Dash {2}{R} $dashText
    """.trimIndent(), "*/3")
    private val brawler = Cards.invent("Shrieking Brawler", "{2}{R}", "Creature — Orc Berserker", "Dash {1}{R} $dashText", "2/3")
    private val berserker = Cards.invent("Stormheart Berserker", "{R}", "Creature — Human Berserker", """
        {R}: This creature gets +1/+0 until end of turn.
        Dash {R} $dashText
    """.trimIndent(), "1/1")
    private val gang = Cards.invent("Merciless Gang", "{2}{B}", "Creature — Orc Berserker", """
        At the beginning of your upkeep, you lose 2 life.
        Dash {2}{B}{B} $dashText
    """.trimIndent(), "5/3")
    private val imp = Cards.invent("Heedless Imp", "{2}{B}", "Creature — Imp", """
        Flying
        This creature can't block.
        Dash {1}{B} $dashText
    """.trimIndent(), "2/2")
    private val warbrute = Cards.invent("Hurtling Warbrute", "{4}{R}", "Creature — Ogre Berserker", """
        This creature attacks each combat if able.
        Dash {3}{R} $dashText
    """.trimIndent(), "5/4")
    private val vurgo = Cards.invent("Vurgo Gongbreaker", "{R}", "Legendary Creature — Orc Warrior", """
        Vurgo can't block creatures with power 2 or greater.
        Dash {1}{R} $dashText
    """.trimIndent(), "2/2")

    private val cub = Cards.invent("Dtk04 Steppe Cub", "{1}{G}", "Creature — Bear", "", "2/2")
    private val pup = Cards.invent("Dtk04 Steppe Pup", "{G}", "Creature — Dog", "", "1/1")
    private val growth = Cards.invent("Dtk04 Sudden Growth", "{G}", "Instant", "Target creature gets +1/+1 until end of turn.")
    private val insight = Cards.invent("Dtk04 Second Thought", "{U}", "Sorcery", "Draw a card.\nFlashback {2}{U}")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }

    private fun Scenario.dash(name: String) = alternativeOf(name, Keyword.Dash.Kind)

    /** The ways [player] can pay for casting [name], as the engine offers them. */
    private fun Scenario.waysToCast(name: String, player: ScenarioPlayer = alice): List<CastWay> =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().filter { it.card == card(name) }.map { it.way }.distinct()

    /** Each player's library, so nobody loses drawing. */
    private fun Scenario.stock() = players.forEach { it.library(*lands("Island", 4)) }

    // CR 118.9d, 601.2f, 118.7: only the generic mana of the dash cost falls; the spell cast for its mana cost isn't cheaper
    @Test
    fun dashCostsLessButNotTheManaCost() = scenario {
        alice.battlefield(warcaller, "Mountain", "Mountain")
        alice.hand(brawler)
        assertEquals(listOf(dash(brawler)), waysToCast(brawler))
        alice.casts(brawler, way = dash(brawler), paying = listOf("Mountain#0"))
        resolveAll()
        expect {
            brawler.zone shouldBe Zone.Battlefield
            brawler hasKeyword Keyword.Haste.kind
            card("Mountain", 1).tapped shouldBe false
        }
    }

    // CR 113.6, 601.2f: it lowers dash costs only from the battlefield, so not its own while it is cast
    @Test
    fun itDoesntLowerItsOwnDashCost() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(warcaller)
        assertEquals(emptyList(), waysToCast(warcaller))
    }

    // CR 601.2f: each one's reduction applies: {3}{R} costs {R} with two of them, and the red mana is still paid
    @Test
    fun twoOfThemReduceTwice() = scenario {
        alice.battlefield(warcaller, warcaller, "Swamp", "Mountain")
        alice.hand(warbrute)
        alice.casts(warbrute, way = dash(warbrute))
        resolveAll()
        expect {
            warbrute.zone shouldBe Zone.Battlefield
            "Mountain".tapped shouldBe true
            "Swamp".tapped shouldBe false
        }
    }

    // CR 109.5, 601.2f: dash costs its controller pays, not another player's
    @Test
    fun anotherPlayersDashCostsAsMuch() = scenario(players = 3) {
        alice.battlefield(warcaller)
        bob.battlefield("Mountain")
        bob.hand(brawler)
        turn(number = 2, active = bob)
        assertEquals(emptyList(), waysToCast(brawler, bob))
    }

    // CR 118.9d, 601.2f: a flashback cost lowered for its controller
    @Test
    fun flashbackCostsLessForYou() = scenario(players = 3) {
        stock()
        alice.battlefield(pebble, "Island")
        alice.graveyard(insight)
        alice.casts(insight, way = waysToCast(insight).single())
        resolveAll()
        expect {
            alice.hand has "Island"
            alice.exile has insight
        }
    }

    // CR 118.9d, 601.2f: and raised for an opponent: {2}{U} costs {4}{U}
    @Test
    fun flashbackCostsMoreForAnOpponent() {
        for ((islands, offered) in listOf(4 to 0, 5 to 1)) scenario(players = 3) {
            alice.battlefield(pebble)
            carol.battlefield(*lands("Island", islands))
            carol.graveyard(insight)
            turn(number = 3, active = carol)
            assertEquals(offered, waysToCast(insight, carol).size)
        }
    }

    // CR 603.6a, 702.109a: dashed, it makes itself bigger, attacks at once and is back in hand; an opponent's creature gets nothing
    @Test
    fun dashedCreatureMakesItselfBigger() = scenario(players = 3) {
        stock()
        alice.battlefield(*lands("Swamp", 4))
        bob.battlefield(cub)
        alice.hand(ambusher)
        alice.casts(ambusher, way = dash(ambusher))
        resolveAll()
        expect {
            ambusher.power shouldBe 4
            ambusher.toughness shouldBe 4
            cub.power shouldBe 2
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ambusher, defender = "carol")
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) declareNone()
        advanceTo(TurnStep.CombatDamage)
        expect { carol.life shouldBe 16 }
        advanceTo(TurnStep.End)
        resolveAll()
        allPass()
        expect { alice.hand has ambusher }
    }

    // CR 603.6a: another creature you control entering is the one that gets bigger, also as another player's stays as it is
    @Test
    fun anotherCreatureEnteringGetsBigger() = scenario(players = 3) {
        alice.battlefield(ambusher, "Forest", "Forest")
        alice.hand(cub)
        alice.casts(cub)
        resolveAll()
        expect {
            cub.power shouldBe 4
            cub.toughness shouldBe 4
            ambusher.power shouldBe 2
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { cub.power shouldBe 2 }
    }

    // CR 604.3: the power counts its controller's creatures as they come and go, in the hand too (itself not among them there)
    @Test
    fun powerFollowsYourCreatures() = scenario(players = 3) {
        alice.battlefield(*lands("Mountain", 3), "Forest", cub)
        bob.battlefield(pup, warcaller)
        alice.hand(frontrunner, pup)
        expect { frontrunner.power shouldBe 1 }
        alice.casts(frontrunner, way = dash(frontrunner), paying = lands("Mountain", 3).toList())
        resolveAll()
        expect {
            frontrunner.power shouldBe 2
            frontrunner.toughness shouldBe 3
        }
        alice.casts(pup)
        resolveAll()
        expect { frontrunner.power shouldBe 3 }
    }

    // CR 702.109a, 602.1: hasty, it attacks, is made bigger before blocks, and leaves at the end step
    @Test
    fun dashedAttacksPumpedAndLeaves() = scenario {
        stock()
        alice.battlefield(*lands("Mountain", 3))
        alice.hand(berserker)
        alice.casts(berserker, way = dash(berserker))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(berserker)
        alice.activates(berserker)
        resolveAll()
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) declareNone()
        advanceTo(TurnStep.CombatDamage)
        expect { bob.life shouldBe 18 }
        advanceTo(TurnStep.PostcombatMain)
        advanceTo(TurnStep.End)
        resolveAll()
        allPass()
        expect { alice.hand has berserker }
    }

    // CR 503.1a: only at its controller's upkeep; dashed it has left before that
    @Test
    fun upkeepLossOnlyIfItStays() {
        for (dashed in listOf(false, true)) scenario(players = 3) {
            stock()
            alice.battlefield(*lands("Swamp", 4))
            alice.hand(gang)
            if (dashed) alice.casts(gang, way = dash(gang)) else alice.casts(gang)
            resolveAll()
            advanceTo(TurnStep.Draw, turn = 2)
            expect { alice.life shouldBe 20 }
            advanceTo(TurnStep.Draw, turn = 4)
            expect {
                alice.life shouldBe if (dashed) 20 else 18
                bob.life shouldBe 20
            }
        }
    }

    // CR 508.1d, 702.109a: dashed it is able to attack, so it must; cast for its mana cost it isn't able to this turn (CR 302.6)
    @Test
    fun dashedWarbruteMustAttack() {
        for (dashed in listOf(true, false)) scenario {
            stock()
            alice.battlefield(*lands("Mountain", 5))
            alice.hand(warbrute)
            if (dashed) alice.casts(warbrute, way = dash(warbrute)) else alice.casts(warbrute)
            resolveAll()
            advanceTo(TurnStep.DeclareAttackers)
            if (dashed) {
                assertFailsWith<Throwable> { alice.attacks() }
                alice.attacks(warbrute)
            } else {
                assertFailsWith<Throwable> { alice.attacks(warbrute) }
            }
        }
    }

    // CR 509.1b: it can't be declared as a blocker, whatever attacks
    @Test
    fun impCantBlock() = scenario {
        alice.battlefield(pup)
        bob.battlefield(imp)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(pup)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<Throwable> { bob.blocks(imp to pup) }
    }

    // CR 509.1b: the attacker's power counts as blockers are declared: it may block power 1, not that creature grown to 2
    @Test
    fun vurgoBlocksOnlyWeakCreatures() {
        for (grown in listOf(false, true)) scenario {
            alice.battlefield(pup, "Forest")
            alice.hand(growth)
            bob.battlefield(vurgo)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(pup)
            if (grown) {
                alice.casts(growth, target = pup)
                resolveAll()
            }
            advanceTo(TurnStep.DeclareBlockers)
            if (grown) assertFailsWith<Throwable> { bob.blocks(vurgo to pup) } else bob.blocks(vurgo to pup)
        }
    }
}
