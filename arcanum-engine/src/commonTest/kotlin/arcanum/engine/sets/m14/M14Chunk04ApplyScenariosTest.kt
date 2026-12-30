package arcanum.engine.sets.m14

import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.castable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/**
 * Magic 2014 chunk 04 in play: the invented names carry the oracle text of Brave the Elements, Briarpack Alpha, Capashen Knight, Charging
 * Griffin, Enlarge, Ranger's Guile, Silence, Stonehorn Chanter, Wall of Frost and Water Servant. The chunk's other cards play as wordings
 * other sets already play and are parser tests only.
 */
class M14Chunk04ApplyScenariosTest {
    private val heifer = Cards.invent("Milky Heifer", "{1}{W}", "Creature — Ox", "", "2/2")
    private val mossHeifer = Cards.invent("Mirebrook Heifer", "{1}{G}", "Creature — Ox", "", "2/2")
    private val paleOx = Cards.invent("Milkwhite Ox", "{2}{W}", "Creature — Ox", "", "3/3")
    private val rebuke = Cards.invent("Ember Rebuke", "{R}", "Instant", "Ember Rebuke deals 2 damage to target creature.")
    private val fell = Cards.invent("Fell the Meek", "{1}{B}", "Instant", "Destroy target creature.")
    private val glimpse = Cards.invent("Passing Glimpse M14", "{G}", "Instant", "Draw a card.")
    private val yoke = Cards.invent("Yoke of the Herd", "{2}{U}", "Sorcery", "Gain control of target creature.")

    private val aegis = Cards.invent("Aegis of Pale Kin", "{W}", "Instant",
        "Choose a color. White creatures you control gain protection from the chosen color until end of turn.")
    private val alpha = Cards.invent("Bramblepelt Alpha", "{3}{G}", "Creature — Wolf", """
        Flash (You may cast this spell any time you could cast an instant.)
        When this creature enters, target creature gets +2/+2 until end of turn.
    """, "3/3")
    private val squire = Cards.invent("Keenblade Squire", "{1}{W}", "Creature — Human Knight", """
        First strike (This creature deals combat damage before creatures without first strike.)
        {1}{W}: This creature gets +1/+0 until end of turn.
    """, "1/1")
    private val griffin = Cards.invent("Onrushing Griffin", "{3}{W}", "Creature — Griffin", """
        Flying (This creature can't be blocked except by creatures with flying or reach.)
        Whenever this creature attacks, it gets +1/+1 until end of turn.
    """, "2/2")
    private val surge = Cards.invent("Colossal Surge", "{3}{G}{G}", "Sorcery",
        "Target creature gets +7/+7 and gains trample until end of turn. It must be blocked this turn if able. (A creature with trample can deal excess combat damage to the player or planeswalker it's attacking.)")
    private val trick = Cards.invent("Trailkeeper's Trick", "{G}", "Instant",
        "Target creature you control gets +1/+1 and gains hexproof until end of turn. (It can't be the target of spells or abilities your opponents control.)")
    private val hush = Cards.invent("Enforced Hush", "{W}", "Instant", "Your opponents can't cast spells this turn.")
    private val cantor = Cards.invent("Grayhorn Cantor", "{5}{W}", "Creature — Rhino Cleric",
        "{5}{W}: This creature gains vigilance and lifelink until end of turn. (Attacking doesn't cause it to tap. Damage dealt by it also causes you to gain that much life.)", "4/4")
    private val wall = Cards.invent("Rimebound Wall", "{1}{U}{U}", "Creature — Wall", """
        Defender
        Whenever this creature blocks a creature, that creature doesn't untap during its controller's next untap step.
    """, "0/7")
    private val attendant = Cards.invent("Tidal Attendant", "{2}{U}{U}", "Creature — Elemental", """
        {U}: This creature gets +1/-1 until end of turn.
        {U}: This creature gets -1/+1 until end of turn.
    """, "3/4")

    /** Only the white creatures you control as it resolves: not your green one, not Bob's white one, not a white one entering later. */
    // CR 611.2c, 702.16b
    @Test
    fun aegisProtectsTheWhiteCreaturesYouControlThen() = scenario {
        alice.battlefield("Plains", heifer, mossHeifer)
        alice.hand(aegis, squire)
        bob.battlefield("Mountain", paleOx)
        bob.hand(rebuke)
        alice.casts(aegis)
        allPass()
        answer(Answer.ColorChoice(Color.Red))
        move(squire, Zone.Battlefield)
        expect {
            heifer hasKeyword Keyword.Protection
            mossHeifer lacksKeyword Keyword.Protection
            paleOx lacksKeyword Keyword.Protection
            squire lacksKeyword Keyword.Protection
        }
        alice.passes()
        bob.casts(rebuke)
        assertEquals(setOf(target(mossHeifer), target(paleOx), target(squire)), decision<Decision.Targets>().options.toSet())
    }

    /** Cast once blocks are declared, it saves the blocked 2/2, which kills the 3/3 blocking it. */
    // CR 702.8a, 603.6a, 611.2a
    @Test
    fun alphaAmbushesDuringCombat() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", heifer)
        alice.hand(alpha)
        bob.battlefield(paleOx)
        bob.library("Island", "Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(heifer)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(paleOx to heifer)
        alice.casts(alpha)
        playOut(heifer)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.graveyard has paleOx
            heifer.power shouldBe 4
            heifer.toughness shouldBe 4
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { heifer.power shouldBe 2 }
    }

    // CR 510.4, 702.7b: with 2 power as the first combat damage step begins, it kills the 2/2 before that deals damage
    @Test
    fun squirePumpedBeforeDamageKillsFirst() = scenario {
        alice.battlefield("Plains", "Plains", squire)
        bob.battlefield(heifer)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(squire)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(heifer to squire)
        alice.activates(squire)
        allPass()
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.graveyard has heifer
            squire.zone shouldBe Zone.Battlefield
        }
    }

    // CR 510.4, 702.7b: pumped after its first-strike damage, it deals no more, and the 2/2 kills it in the second step
    @Test
    fun squirePumpedAfterItsDamageDealsNoMore() = scenario {
        alice.battlefield("Plains", "Plains", squire)
        bob.battlefield(heifer)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(squire)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(heifer to squire)
        advanceTo(TurnStep.CombatDamage)
        alice.activates(squire)
        allPass()
        expect { squire.power shouldBe 2 }
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.graveyard has squire
            heifer.zone shouldBe Zone.Battlefield
        }
    }

    // CR 508.3a, 611.2a
    @Test
    fun griffinGrowsAsItAttacks() = scenario {
        alice.battlefield(griffin)
        bob.library("Island", "Island")
        hits(griffin)
        expect {
            bob.life shouldBe 17
            griffin.toughness shouldBe 3
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { griffin.power shouldBe 2 }
    }

    /** Bob has to block the 9/9 with his 3/3, and the other 6 damage reaches him. */
    // CR 509.1c, 702.19b
    @Test
    fun surgeForcesABlockAndTramplesOver() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", heifer)
        alice.hand(surge)
        bob.battlefield(paleOx)
        alice.casts(surge, target = heifer)
        allPass()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(heifer)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks() }
        bob.blocks(paleOx to heifer)
        allPass()
        divideAsSuggested()
        expect {
            bob.graveyard has paleOx
            bob.life shouldBe 14
        }
    }

    /** In response to Bob's removal the creature gets hexproof, so that spell does nothing; Alice may still target it. */
    // CR 702.11b, 608.2b
    @Test
    fun trickMakesTheOpponentsSpellLoseItsTarget() = scenario {
        alice.battlefield("Forest", "Forest", heifer)
        alice.hand(trick, trick)
        bob.battlefield("Swamp", "Swamp")
        bob.hand(fell)
        alice.passes()
        bob.casts(fell, target = heifer)
        bob.passes()
        alice.casts(trick, target = heifer)
        playOut()
        expect {
            bob.graveyard has fell
            heifer.zone shouldBe Zone.Battlefield
            heifer.power shouldBe 3
        }
        alice.casts(trick, target = heifer)
        playOut()
        expect { heifer.power shouldBe 4 }
    }

    /** Every opponent, whoever's turn it is; the caster still may, lands are still played, and the next turn it's over. */
    // CR 601.3, 101.2, 102.3, 514.2 (a land is played, not cast: CR 305.1)
    @Test
    fun hushStopsEveryOpponentsSpellsThisTurn() = scenario(players = 3) {
        alice.battlefield("Plains", "Forest")
        alice.hand(hush, glimpse)
        bob.battlefield("Forest", "Forest")
        bob.hand(glimpse, mossHeifer, "Forest")
        carol.battlefield("Forest")
        carol.hand(glimpse)
        carol.library("Island", "Island")
        turn(number = 2, active = bob, priority = alice)
        alice.casts(hush, paying = listOf("Plains"))
        allPass()
        assertEquals(emptyList(), castable(bob))
        bob.plays("Forest")
        bob.passes()
        assertEquals(emptyList(), castable(carol))
        carol.passes()
        assertEquals(listOf<String?>(glimpse), castable(alice))
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertEquals(listOf<String?>(glimpse), castable(carol))
    }

    // CR 702.20b, 702.15b
    @Test
    fun cantorAttacksUntappedAndGainsLife() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains", cantor)
        alice.activates(cantor)
        allPass()
        hits(cantor)
        expect {
            cantor.tapped shouldBe false
            alice.life shouldBe 24
            bob.life shouldBe 16
        }
    }

    /** Only the blocked attacker stays tapped, only in its controller's next untap step, however many other players' turns come first. */
    // CR 509.3b, 502.3
    @Test
    fun wallKeepsTheBlockedAttackerTapped() = scenario(players = 3) {
        alice.battlefield(paleOx, heifer)
        bob.battlefield(wall)
        listOf(alice, bob, carol).forEach { it.library("Island", "Island", "Island", "Island") }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(paleOx, heifer)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(wall to paleOx)
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect {
            paleOx.tapped shouldBe true
            heifer.tapped shouldBe false
        }
        advanceTo(TurnStep.Upkeep, turn = 7)
        expect { paleOx.tapped shouldBe false }
    }

    /** Stolen meanwhile, the creature stays tapped through its new controller's next untap step. */
    // CR 502.3 (its controller as that step comes: the rulings register's reading, set AFR)
    @Test
    fun wallFollowsTheCreatureToItsNewController() = scenario(players = 3) {
        alice.battlefield(paleOx)
        bob.battlefield(wall, "Island", "Island", "Island")
        bob.hand(yoke)
        listOf(alice, bob, carol).forEach { it.library("Island", "Island", "Island", "Island") }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(paleOx)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(wall to paleOx)
        playOut()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.casts(yoke, target = paleOx)
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 5)
        expect {
            paleOx.controller shouldBe bob.id
            paleOx.tapped shouldBe true
        }
        advanceTo(TurnStep.Upkeep, turn = 8)
        expect { paleOx.tapped shouldBe false }
    }

    // CR 613.4c: the changes add up, until end of turn
    @Test
    fun attendantShiftsBothWays() = scenario {
        alice.battlefield("Island", "Island", "Island", attendant)
        bob.library("Island", "Island")
        repeat(2) { alice.activates(attendant, ability = 0); allPass() }
        expect {
            attendant.power shouldBe 5
            attendant.toughness shouldBe 2
        }
        alice.activates(attendant, ability = 1)
        allPass()
        expect {
            attendant.power shouldBe 4
            attendant.toughness shouldBe 3
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            attendant.power shouldBe 3
            attendant.toughness shouldBe 4
        }
    }

    // CR 704.5f
    @Test
    fun attendantDiesAtZeroToughness() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", attendant)
        repeat(4) { alice.activates(attendant, ability = 0); allPass() }
        expect { alice.graveyard has attendant }
    }
}
