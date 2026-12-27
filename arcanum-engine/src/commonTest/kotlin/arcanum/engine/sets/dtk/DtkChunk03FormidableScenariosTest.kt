package arcanum.engine.sets.dtk

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** DTK chunk 03: formidable: abilities that need creatures you control with total power 8 or greater to activate, or as an attack trigger triggers and resolves. */
class DtkChunk03FormidableScenariosTest {
    private val hulk = Cards.invent("Caldera Hulk", "{2}{R}", "Creature — Elemental", """
        {R}, {T}, Sacrifice this creature: It deals 4 damage to target creature.
        Formidable — {2}{R}: This creature has base power 8 until end of turn. Activate only if creatures you control have total power 8 or greater.
    """.trimIndent(), "0/6")
    private val seer = Cards.invent("Seer of Lost Paths", "{2}{G}", "Creature — Human Shaman", """
        {T}: Add two mana in any combination of colors. Spend this mana only to cast creature spells.
        Formidable — {9}{G}{G}, {T}: Each player's life total becomes the number of creatures they control. Activate only if creatures you control have total power 8 or greater.
    """.trimIndent(), "2/3")
    private val render = Cards.invent("Ridge Render", "{1}{G}", "Creature — Human Warrior",
        "Formidable — {4}{G}: This creature gets +4/+4 until end of turn. Activate only if creatures you control have total power 8 or greater.", "2/2")
    private val ring = Cards.invent("Ring of Greybeards", "{2}{G}{G}", "Creature — Human Shaman", """
        Vigilance
        Formidable — {T}: Add {C}{C}{C}. Activate only if creatures you control have total power 8 or greater.
    """.trimIndent(), "2/4")
    private val sentinel = Cards.invent("Mossgate Sentinel", "{1}{G}", "Creature — Elemental", """
        Defender
        Formidable — {G}: This creature can attack this turn as though it didn't have defender. Activate only if creatures you control have total power 8 or greater.
    """.trimIndent(), "3/3")
    private val wapiti = Cards.invent("Thundering Wapiti", "{3}{G}{G}", "Creature — Elk",
        "Formidable — Whenever this creature attacks, if creatures you control have total power 8 or greater, creatures you control gain trample until end of turn.", "5/5")

    private val giant = Cards.invent("Dtk03 Steppe Giant", "{6}{G}", "Creature — Giant", "", "8/8")
    private val ogre = Cards.invent("Dtk03 Steppe Ogre", "{4}{R}", "Creature — Ogre", "", "6/6")
    private val boar = Cards.invent("Dtk03 Steppe Boar", "{2}{G}", "Creature — Boar", "", "3/3")
    private val cub = Cards.invent("Dtk03 Steppe Cub", "{1}{G}", "Creature — Bear", "", "2/2")
    private val sapped = Cards.invent("Dtk03 Sapped Strength", "{U}", "Instant", "Target creature gets -4/-0 until end of turn.")
    private val growth = Cards.invent("Dtk03 Sudden Growth", "{G}", "Instant", "Target creature gets +1/+1 until end of turn.")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }

    // CR 613.4b, 613.4c: the base power is set below the +1/+1 given before; the toughness isn't set. 602.5b: the total is checked only as it's activated
    @Test
    fun hulkGetsBasePowerEight() = scenario {
        alice.battlefield(*lands("Mountain", 3), "Forest", "Island")
        alice.battlefield(hulk, giant)
        alice.hand(growth, sapped)
        alice.casts(growth, target = hulk, paying = listOf("Forest"))
        resolveAll()
        alice.activates(hulk, ability = 1, paying = listOf("Mountain", "Mountain", "Mountain"))
        alice.casts(sapped, target = giant, paying = listOf("Island"))
        resolveAll()
        expect {
            giant.power shouldBe 4
            hulk.power shouldBe 9
            hulk.toughness shouldBe 7
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { hulk.power shouldBe 0 }
    }

    // CR 602.5b, 109.5: only your creatures' power counts, seven isn't enough, and another player's creatures don't help
    @Test
    fun renderNeedsTotalPowerEightOfItsControllers() = scenario(players = 3) {
        alice.battlefield(*lands("Forest", 6))
        alice.battlefield(render, boar, cub)
        bob.battlefield(giant)
        alice.hand(growth)
        assertFailsWith<Throwable> { alice.activates(render) }
        alice.casts(growth, target = cub)
        resolveAll()
        alice.activates(render)
        resolveAll()
        expect {
            render.power shouldBe 6
            render.toughness shouldBe 6
        }
    }

    // CR 107.1b: a negative power is counted as it is in the total: 2 + 8 - 2 = 8 is enough, -2 + 8 - 2 = 4 isn't (counted as 0 it would be 8)
    @Test
    fun negativePowerLowersTheTotal() = scenario {
        alice.battlefield(*lands("Forest", 10), "Island", "Island")
        alice.battlefield(render, giant, cub)
        alice.hand(sapped, sapped)
        alice.casts(sapped, target = cub, paying = listOf("Island"))
        resolveAll()
        alice.activates(render)
        alice.casts(sapped, target = render, paying = listOf("Island#1"))
        allPass()
        expect { render.power shouldBe -2 }
        assertFailsWith<Throwable> { alice.activates(render) }
    }

    // CR 119.5, 608.2f, 704.5a: each player's own creatures are counted, some gain life and some lose it; a player with none goes to 0 and loses
    @Test
    fun seerSetsEachPlayersLife() = scenario(players = 3) {
        alice.battlefield(*lands("Forest", 11))
        alice.battlefield(seer, ogre, cub)
        carol.battlefield(boar, giant)
        carol.life = 1
        alice.activates(seer, ability = 1)
        resolveAll()
        expect {
            alice.life shouldBe 3
            carol.life shouldBe 2
            state.player(bob.id).lost shouldBe true
            state.player(alice.id).lost shouldBe false
            state.player(carol.id).lost shouldBe false
        }
    }

    // CR 605.1a, 605.3a: a mana ability, usable only while the total is 8 or greater
    @Test
    fun ringAddsManaOnlyWithTotalPowerEight() = scenario {
        alice.battlefield("Forest", ring, ogre)
        alice.activates(ring)
        expect { alice.pool.size shouldBe 3 }
    }

    @Test
    fun ringAddsNothingBelowEight() = scenario {
        alice.battlefield("Forest", ring, boar, cub)
        assertFailsWith<Throwable> { alice.activates(ring) }
        expect { alice.pool.size shouldBe 0 }
    }

    // CR 702.3b, 602.5b: a defender attacks once the ability resolved, though the total has fallen since
    @Test
    fun sentinelAttacksDespiteDefender() = scenario {
        alice.battlefield("Forest", "Island", sentinel, ogre)
        alice.hand(sapped)
        alice.activates(sentinel, paying = listOf("Forest"))
        resolveAll()
        alice.casts(sapped, target = ogre, paying = listOf("Island"))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(sentinel)
        resolveAll()
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 17 }
    }

    @Test
    fun sentinelStaysHomeWithoutTheAbility() = scenario {
        alice.battlefield("Forest", sentinel, ogre)
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<Throwable> { alice.attacks(sentinel) }
    }

    // CR 508.3a, 611.2c: every creature you control as the trigger resolves, attacking or not
    @Test
    fun wapitiGivesTrample() = scenario {
        alice.battlefield(wapiti, boar)
        bob.battlefield(cub)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(wapiti)
        resolveAll()
        expect {
            wapiti hasKeyword Keyword.Trample.kind
            boar hasKeyword Keyword.Trample.kind
            cub lacksKeyword Keyword.Trample.kind
        }
    }

    // CR 603.4: the total is checked again as the trigger resolves; below 8 it does nothing
    @Test
    fun wapitiChecksTheTotalAgain() = scenario {
        alice.battlefield(wapiti, boar)
        bob.battlefield("Island")
        bob.hand(sapped)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(wapiti)
        expect { state.stack.size shouldBe 1 }
        alice.passes()
        bob.casts(sapped, target = boar)
        resolveAll()
        expect {
            wapiti lacksKeyword Keyword.Trample.kind
            boar lacksKeyword Keyword.Trample.kind
        }
    }

    // CR 603.4: with the total below 8 as it attacks it doesn't trigger at all
    @Test
    fun wapitiDoesNotTriggerBelowEight() = scenario {
        alice.battlefield(wapiti, cub)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(wapiti)
        expect { state.stack.size shouldBe 0 }
    }
}
