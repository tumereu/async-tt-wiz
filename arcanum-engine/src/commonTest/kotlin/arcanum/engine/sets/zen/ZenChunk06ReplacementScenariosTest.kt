package arcanum.engine.sets.zen

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The ZEN lands that enter tapped and do more than gain life or add mana, played: invented names with the real cards' oracle text. */
class ZenChunk06ReplacementScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private val karnuth = Cards.invent("Karnuth, the Burning Spire", null, "Land", """
        This land enters tapped.
        Whenever a Mountain you control enters, if you control at least five other Mountains, you may have this land deal 3 damage to any target.
        {T}: Add {R}.
    """)
    private val ossavar = Cards.invent("Ossavar, the Cloud Ruin", null, "Land", """
        This land enters tapped.
        At the beginning of your upkeep, if you control seven or more Plains, you may return target creature card from your graveyard to the battlefield.
        {T}: Add {W}.
    """)
    private val vaelOrrin = Cards.invent("Vael-Orrin, the Greenmantle", null, "Land", """
        This land enters tapped.
        {T}: Add {G}.
        {T}: Put a +1/+1 counter on each green creature that entered this turn.
    """)
    private val crypt = Cards.invent("Crypt of Ossugrim", null, "Land", """
        This land enters tapped.
        {T}: Add {B}.
        {2}, {T}: Add {B} for each black creature card in your graveyard.
    """)

    private val foothold = Cards.invent("Ashen Foothold", null, "Land — Mountain", "")
    private val steppe = Cards.invent("Cloudfold Steppe", null, "Land — Plains", "")
    private val razing = Cards.invent("Spirefall Razing", "{W}", "Instant", "Destroy target land.")
    private val survey = Cards.invent("Twinfold Survey", "{G}", "Sorcery",
        "Search your library for up to two basic land cards, put them onto the battlefield tapped, then shuffle.")
    private val sowing = Cards.invent("Greenmantle Sowing", "{G}", "Sorcery", "Each player creates a 1/1 green Saproling creature token.")
    private val thrall = Cards.invent("Ossuary Thrall", "{B}", "Creature — Zombie", "", "1/1")
    private val lament = Cards.invent("Ossuary Lament", "{B}", "Sorcery", "You lose 1 life.")

    private fun some(land: String, count: Int): Array<String> = Array(count) { land }

    private fun Scenario.nothingHappens() {
        assertNull(pending)
        assertTrue(state.stack.isEmpty())
    }

    // ---- "if you control at least five other Mountains"

    // CR 614.1c; CR 603.2: the land itself is no Mountain
    @Test
    fun karnuthEntersTappedAndIsNoMountain() = scenario {
        alice.battlefield(*some("Mountain", 6))
        alice.hand(karnuth)
        alice.plays(karnuth)
        nothingHappens()
        expect { karnuth.tapped shouldBe true }
    }

    // CR 603.4, 109.5: five of yours besides the one that entered, whatever the others control
    @Test
    fun karnuthCountsYourOtherMountains() = listOf(4, 5).forEach { others ->
        scenario(players = 3) {
            alice.battlefield(karnuth, *some("Mountain", others))
            bob.battlefield(*some("Mountain", 3))
            alice.hand("Mountain")
            alice.plays("Mountain")
            if (others < 5) nothingHappens()
            else {
                targets("carol")
                resolveAll()
                may(true)
                resolveAll()
            }
            expect {
                bob.life shouldBe 20
                carol.life shouldBe if (others < 5) 20 else 17
            }
            if (others == 5) expect { log mentions "Karnuth, the Burning Spire dealt 3 damage" }
        }
    }

    // CR 603.4: checked again as it resolves; "other" than the Mountain that entered, even after that one is gone
    @Test
    fun aMountainDestroyedInResponse() = listOf(true, false).forEach { theNewOne ->
        scenario {
            alice.battlefield(karnuth, *some("Mountain", if (theNewOne) 5 else 4))
            if (!theNewOne) alice.battlefield(foothold)
            alice.hand(if (theNewOne) foothold else "Mountain")
            bob.battlefield("Plains")
            bob.hand(razing)
            alice.plays(if (theNewOne) foothold else "Mountain")
            targets("bob")
            alice.passes()
            bob.casts(razing, target = foothold)
            resolve()
            expect { foothold.zone shouldBe Zone.Graveyard }
            resolveAll()
            if (theNewOne) {
                may(true)
                resolveAll()
            }
            nothingHappens()
            expect { bob.life shouldBe if (theNewOne) 17 else 20 }
        }
    }

    // CR 603.2c, 603.4: two that enter together each see the other, so four Mountains before them are enough
    @Test
    fun twoMountainsEnteringTogetherCountEachOther() = listOf(3 to 20, 4 to 14).forEach { (before, life) ->
        scenario {
            alice.battlefield(karnuth, *some("Mountain", before))
            alice.library(*some("Mountain", 3))
            alice.hand(survey)
            alice.castsWithoutCosts(survey)
            playOut("Mountain", "Mountain", "bob")
            nothingHappens()
            expect {
                alice.battlefield.size shouldBe before + 3
                bob.life shouldBe life
            }
        }
    }

    // ---- "if you control seven or more Plains"

    /** Alice's next upkeep, with [plains] of hers on the battlefield, one of them the [steppe]. */
    private fun upkeepWithPlains(plains: Int, block: Scenario.() -> Unit) = scenario {
        alice.battlefield(ossavar, steppe, *some("Plains", plains - 1))
        alice.graveyard(Plain.bear, Plain.ogre, Plain.shock)
        alice.library(*some("Island", 3))
        bob.battlefield("Plains")
        bob.graveyard(Plain.giant)
        bob.hand(razing)
        bob.library(*some("Island", 3))
        advanceTo(TurnStep.Upkeep, turn = 3)
        block()
    }

    // CR 603.4, 205.3i: Ossavar is no Plains, a nonbasic Plains is one, an opponent's isn't yours
    @Test
    fun ossavarNeedsSevenPlains() = upkeepWithPlains(6) { nothingHappens() }

    // CR 603.5: declined as it resolves, the card stays where it is
    @Test
    fun ossavarReturnsACreatureCardOfYours() = listOf(true, false).forEach { yes ->
        upkeepWithPlains(7) {
            assertEquals(setOf(target(Plain.bear), target(Plain.ogre)), decision<Decision.Targets>().options.toSet())
            targets(Plain.ogre)
            resolveAll()
            may(yes)
            resolveAll()
            expect {
                Plain.ogre.zone shouldBe if (yes) Zone.Battlefield else Zone.Graveyard
                Plain.bear.zone shouldBe Zone.Graveyard
            }
        }
    }

    // CR 603.4: six Plains as it resolves: nothing is returned or asked
    @Test
    fun aPlainsDestroyedInResponseStopsOssavar() = upkeepWithPlains(7) {
        targets(Plain.ogre)
        alice.passes()
        bob.casts(razing, target = steppe)
        resolveAll()
        nothingHappens()
        expect {
            steppe.zone shouldBe Zone.Graveyard
            Plain.ogre.zone shouldBe Zone.Graveyard
        }
    }

    // ---- "each green creature that entered this turn"

    // CR 608.2h, 111.1: of every player, tokens too; not one of another colour, nor one here since before this turn
    @Test
    fun greenmantleCountersOnEachPlayersNewGreenCreatures() = scenario(players = 3) {
        alice.battlefield(vaelOrrin, Plain.elf)
        alice.hand(Plain.bear, Plain.ogre, sowing)
        for (spell in listOf(Plain.bear, Plain.ogre, sowing)) {
            alice.castsWithoutCosts(spell)
            resolveAll()
        }
        alice.activates(vaelOrrin, ability = 1)
        resolveAll()
        expect {
            Plain.bear.counters(p1p1) shouldBe 1
            Plain.ogre.counters(p1p1) shouldBe 0
            Plain.elf.counters(p1p1) shouldBe 0
        }
        assertEquals(listOf(1, 1, 1), tokens("Saproling Token").map { state.obj(it)!!.counters(p1p1) })
    }

    // ---- "Add {B} for each black creature card in your graveyard"

    // CR 605.3b (no Stack), 106.1b: not a green creature card, a black sorcery card or an opponent's card
    @Test
    fun cryptCountsYourBlackCreatureCards() = scenario {
        alice.battlefield(crypt, "Swamp", "Swamp")
        alice.graveyard(thrall, thrall, thrall, Plain.bear, lament)
        bob.graveyard(thrall)
        alice.activates(crypt, ability = 1)
        nothingHappens()
        assertEquals(List(3) { Color.Black }, alice.pool.map { it.color })
    }
}
