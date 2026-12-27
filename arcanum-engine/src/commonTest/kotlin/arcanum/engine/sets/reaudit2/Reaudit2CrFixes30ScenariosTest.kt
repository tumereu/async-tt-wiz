package arcanum.engine.sets.reaudit2

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.afr.AfrDungeons
import arcanum.engine.sets.afr.settleVenture
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.parser.OracleCard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 30, played: a calculated amount below 0 counts as 0 but for doubling and tripling (CR 107.1b,
 * 701.10c), mana of an undefined type isn't made (CR 106.5), a dungeon card comes into the game only by venturing (CR 309.2d), and a battle
 * can't be attached to anything (CR 310.10, 704.5p). The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes30ScenariosTest {
    private val brute = Cards.invent("Swellhide Brute C30", "{2}{G}{G}", "Creature — Beast",
        "{2}{G}{G}: This creature gets +X/+X until end of turn, where X is this creature's power.", "4/4")
    private val sapling = Cards.invent("Slow Sapling C30", "{1}{G}", "Creature — Plant", "", "3/3")
    private val wither = Cards.invent("Wither the Arm C30", "{B}", "Instant", "Target creature gets -6/-0 until end of turn.")
    private val waste = Cards.invent("Waste the Arm C30", "{B}", "Instant", "Target creature gets -6/-2 until end of turn.")

    private fun Scenario.libraries() = players.forEach { it.library(*Array(6) { "Island" }) }
    private fun Scenario.cast(name: String, target: String? = null) {
        alice.castsWithoutCosts(name, target = target)
        playOut()
    }

    // ---- 6. A negative X (CR 107.1b)

    // CR 107.1b, the Chameleon Colossus example: it stays -2/4
    @Test
    fun aNegativePowerAddsNothing() {
        listOf(wither to 4, waste to 2).forEach { (spell, toughness) ->
            scenario {
                alice.battlefield(brute)
                alice.battlefield(*Array(4) { "Forest" })
                alice.hand(spell)
                cast(spell, brute)
                alice.activates(brute)
                playOut()
                expect {
                    brute.power shouldBe -2
                    brute.toughness shouldBe toughness
                }
            }
        }
    }

    private val drainer = Cards.invent("Sapdraw Leech C30", "{2}{B}", "Creature — Leech",
        "{B}: Target creature gets -X/-X until end of turn, where X is this creature's power.", "2/2")

    // the other way round: "-X/-X" with a negative X isn't a bonus
    @Test
    fun aNegativePowerTakesNothingAway() = scenario {
        alice.battlefield(drainer, "Swamp")
        bob.battlefield(sapling)
        alice.hand(wither)
        cast(wither, drainer)
        alice.activates(drainer, target = sapling)
        playOut()
        expect {
            sapling.power shouldBe 3
            sapling.toughness shouldBe 3
        }
    }

    private val shade = Cards.invent("Lifebound Shade C30", "{B}", "Creature — Avatar", "This creature gets -X/-X, where X is your life total.", "13/13")

    // a static ability's X too
    @Test
    fun aNegativeLifeTotalIsNoBonus() = scenario {
        alice.battlefield(shade)
        alice.life = -3
        expect {
            shade.power shouldBe 13
            shade.toughness shouldBe 13
        }
    }

    private val archer = Cards.invent("Trick-Shot Archer C30", "{3}{R}", "Creature — Human Archer",
        "If a source you control would deal noncombat damage to an opponent or a permanent an opponent controls, instead it deals that much damage plus X, where X is Trick-Shot Archer C30's power.", "2/4")
    private val spark = Cards.invent("Quick Spark C30", "{R}", "Instant", "Quick Spark C30 deals 3 damage to any target.")

    // "that much damage plus X" with a negative X is that much damage
    @Test
    fun aNegativePowerDoesntLowerDamage() = scenario(players = 3) {
        alice.battlefield(archer)
        alice.hand(spark, wither, spark)
        cast(spark, "carol")
        cast(wither, archer)
        cast(spark, "bob")
        expect {
            carol.life shouldBe 15
            bob.life shouldBe 17
        }
    }

    private val surge = Cards.invent("Doubling Surge C30", "{G}", "Sorcery", "Double target creature's power and toughness until end of turn.")
    private val growth = Cards.invent("Tripling Surge C30", "{G}", "Sorcery", "Triple target creature's power and toughness until end of turn.")
    private val burst = Cards.invent("Burst of Fury C30", "{G}", "Sorcery", "Double the power of target creature until end of turn.")
    private val howl = Cards.invent("Howl of the Pack C30", "{G}", "Sorcery", "Double the power and toughness of each creature you control until end of turn.")

    // CR 107.1b, 701.10c: doubling or tripling a power below 0 makes it that much lower
    @Test
    fun doublingANegativePowerLowersIt() {
        listOf(Triple(surge, -4, 8), Triple(growth, -6, 12), Triple(burst, -4, 4)).forEach { (spell, power, toughness) ->
            scenario {
                alice.battlefield(brute)
                alice.hand(wither, spell)
                cast(wither, brute)
                cast(spell, brute)
                expect {
                    brute.power shouldBe power
                    brute.toughness shouldBe toughness
                }
            }
        }
        scenario {
            alice.battlefield(brute, sapling)
            alice.hand(wither, howl)
            cast(wither, brute)
            cast(howl)
            expect {
                brute.power shouldBe -4
                brute.toughness shouldBe 8
                sapling.power shouldBe 6
            }
        }
    }

    // ---- 7. A negative count (CR 107.1b)

    private val lookout = Cards.invent("Lookout Drake C30", "{U}", "Creature — Drake", "When this creature enters, scry X, where X is its power.", "2/3")
    private val delver = Cards.invent("Cellar Delver C30", "{U}", "Creature — Rogue", "When this creature enters, surveil X, where X is its power.", "2/3")

    @Test
    fun scryingOrSurveillingANegativeNumberDoesNothing() {
        listOf(lookout, delver).forEach { creature ->
            scenario {
                libraries()
                alice.hand(creature)
                bob.hand(wither)
                alice.castsWithoutCosts(creature)
                allPass()
                assertEquals(1, state.stack.size, "its trigger waits")
                bob.castsWithoutCosts(wither, target = creature)
                playOut()
                assertNull(pending)
                assertTrue(state.stack.isEmpty())
                expect {
                    creature.power shouldBe -4
                    alice.graveyard lacks "Island"
                }
            }
        }
    }

    private val outing = Cards.invent("Wide Wandering C30", "{3}{G}", "Sorcery",
        "Search your library for up to X basic land cards, where X is the greatest power among creatures you control. Put those cards onto the battlefield tapped, then shuffle.")
    private val bargain = Cards.invent("Hollow Bargain C30", "{B}", "Creature — Imp",
        "When this creature enters, you may sacrifice another creature. If you do, draw X cards, then put up to X land cards from your hand onto the battlefield tapped, where X is the sacrificed creature's power.", "1/1")

    @Test
    fun upToANegativeNumberIsNone() {
        scenario {
            libraries()
            alice.battlefield(sapling)
            alice.hand(wither, outing)
            cast(wither, sapling)
            cast(outing)
            assertNull(pending)
            assertTrue(state.stack.isEmpty())
            assertEquals(6, state.player(alice.id).library.size)
        }
        scenario {
            libraries()
            alice.battlefield(sapling)
            alice.hand(wither, bargain, "Forest")
            cast(wither, sapling)
            alice.castsWithoutCosts(bargain)
            playOut(sapling)
            assertNull(pending)
            assertTrue(state.stack.isEmpty())
            expect {
                alice.graveyard has sapling
                alice.hand has "Forest"
            }
        }
    }

    // ---- 2. Mana of an undefined type (CR 106.5)

    private val hearth = Cards.invent("Hearth of Many Hues C30", "{W}{U}{B}{R}{G}", "Legendary Creature — Elemental", """
        At the beginning of your first main phase, look at the top card of your library. You may reveal that card if it has three or more colored mana symbols in its mana cost. If you do, add three mana in any combination of its colors and put it into your hand. If you don't reveal it, put it into your hand.
    """.trimIndent(), "4/4")
    private val hollow = Cards.invent("Hollow Tide C30", "{U}{U}{B}", "Creature — Eldrazi", "Devoid (This card has no color.)", "3/3")

    @Test
    fun aColorlessCardsColorsMakeNoMana() = scenario {
        alice.battlefield(hearth)
        alice.library(hollow, "Island", "Island")
        bob.library("Island", "Island")
        turn(step = TurnStep.Upkeep)
        advanceTo(TurnStep.PrecombatMain)
        resolveAll()
        alice.answers(Answer.YesNo(true))
        assertNull(pending, "no color to choose")
        resolveAll()
        expect {
            alice.hand has hollow
            alice.pool.size shouldBe 0
        }
    }

    // ---- 11. A dungeon card from outside the game (CR 309.2d)

    private val longing = Cards.invent("Boon of Longing C30", "{3}{U}", "Sorcery", "You may reveal a noncreature card you own from outside the game and put it into your hand.")

    @Test
    fun aDungeonStaysOutsideButForVenturing() = scenario(players = 3) {
        libraries()
        alice.outside(AfrDungeons.stair)
        alice.hand(longing, AfrDungeons.map)
        alice.castsWithoutCosts(longing)
        // picked if it is offered, it doesn't come into the game
        playOut(AfrDungeons.stair)
        assertNull(pending)
        assertEquals(listOf(card(AfrDungeons.stair)), state.player(alice.id).outside)
        expect { alice.hand lacks AfrDungeons.stair }
        alice.castsWithoutCosts(AfrDungeons.map)
        settleVenture(AfrDungeons.stair)
        assertTrue(card(AfrDungeons.stair) in state.command, "a venture brings it in")
    }

    // ---- 12. Battles aren't attached (CR 310.10, 704.5p)

    private val rack = Cards.inventFaces("Normal", OracleCard("Siege of the Iron Rack C30", "{2}{R}", "Artifact Battle — Equipment Siege", "Equipped creature gets +3/+0.\nEquip {1}", defense = "5"))
    private val veil = Cards.inventFaces("Normal", OracleCard("Siege of the Pale Veil C30", "{2}{W}", "Enchantment Battle — Aura Siege", "Enchant creature\nEnchanted creature gets +3/+0.", defense = "5"))
    private val recall = Cards.invent("Recall the Banner C30", "{W}", "Sorcery", "Return target card from your graveyard to the battlefield.")
    private val fiveDefense = listOf(CounterKind.Defense to 5)

    @Test
    fun aBattleThatIsAnEquipmentIsntAttached() = scenario(players = 3) {
        alice.battlefield(rack, counters = fiveDefense)
        alice.battlefield(sapling, "Mountain")
        settle()
        (pending as? Decision.ChoosePlayer)?.let { answer(Answer.Player(bob.id)) }
        alice.activates(rack, target = sapling)
        playOut()
        assertNull(state.objOrThrow(card(rack)).attachedTo)
        expect { sapling.power shouldBe 3 }
    }

    // CR 704.5p: a battle attached somehow becomes unattached and stays; one that's an Aura then is an Aura attached to nothing (CR 704.5m)
    @Test
    fun anAttachedBattleBecomesUnattached() {
        listOf(rack to true, veil to false).forEach { (battle, stays) ->
            scenario {
                alice.battlefield(battle, counters = fiveDefense)
                alice.battlefield(sapling)
                attach(battle, sapling)
                settle()
                expect {
                    sapling.power shouldBe 3
                    if (stays) battle.zone shouldBe arcanum.api.Zone.Battlefield else alice.graveyard has battle
                }
            }
        }
    }

    // CR 303.4g: there is nothing an Aura that's a battle can enchant, so it stays where it is
    @Test
    fun aBattleAuraReturnedByAnEffectDoesntEnter() = scenario {
        alice.battlefield(sapling)
        alice.graveyard(veil)
        alice.hand(recall)
        cast(recall, veil)
        expect {
            alice.graveyard has veil
            sapling.power shouldBe 3
        }
    }
}
