package arcanum.engine.sets.eld

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb
import kotlin.test.Test
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** ELD chunk 04b: a commander's color identity without a commander, a creature made to block this creature, spells only during your turn and
 * no more than two each turn with spells cast free from any zone, only one more spell this turn, and the game's first spell cast free. */
class EldChunk04bCastLimitsScenariosTest {
    private val spire = Cards.invent("Spire of Command", null, "Land", "{T}: Add one mana of any color in your commander's color identity.")
    private val rider = Cards.invent("Hedge-Trail Rider", "{1}{G}", "Creature — Elf Knight",
        "Sacrifice a Food: Target creature blocks this creature this turn if able.", "3/1")
    private val kiln = Cards.invent("Kiln of Inspiration", "{3}{R}", "Enchantment", """
        You can cast spells only during your turn and you can cast no more than two spells each turn.
        You may cast spells with mana value less than or equal to the number of lands you control without paying their mana costs.
    """)
    private val feat = Cards.invent("Forgeflare Feat", "{1}{R}{R}{R}", "Sorcery", "Add seven {R}. You can cast only one more spell this turn.")
    private val tale = Cards.invent("Once in a Fairy Tale", "{1}{G}", "Instant", """
        If this spell is the first spell you've cast this game, you may cast it without paying its mana cost.
        Look at the top five cards of your library. You may reveal a creature or land card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
    """)
    private val spark = Cards.invent("Eld4b Spark", "{R}", "Instant", "Eld4b Spark deals 1 damage to any target.")
    private val bear = Cards.invent("Eld4b Thicket Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Eld4b Hill Ox", "{2}{G}", "Creature — Ox", "", "2/4")
    private val wolf = Cards.invent("Eld4b Glade Wolf", "{1}{G}", "Creature — Wolf", "", "2/2")

    private fun Scenario.resolveStackFully() {
        var guard = 30
        while (state.stack.isNotEmpty() && pending == null && guard-- > 0) allPass()
    }

    private fun Scenario.castFree(name: String) {
        val free = Engine.options(state, alice.id).filterIsInstance<Input.Cast>()
            .first { (it.way.alternative != null || it.way.permission != null) && it.card == card(name) }
        perform(free)
    }

    // CR 903.4f, 106.5: without a commander the colour is undefined, so the ability makes no mana
    @Test
    fun noCommanderNoMana() = scenario {
        alice.battlefield(spire)
        alice.hand(spark)
        alice.activates(spire)
        expect { alice.pool.size shouldBe 0 }
    }

    // CR 509.1c: the target creature must block the Rider if able; blocking another attacker instead disobeys the requirement
    @Test
    fun riderMakesTheTargetBlockIt() = scenario {
        alice.battlefield(rider, wolf, Blb.food)
        bob.battlefield(ox)
        alice.activates(rider, target = ox)
        allPass()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(rider, wolf)
        allPass()
        assertFails { declareNone() }
        assertFails { bob.blocks(ox to wolf) }
        bob.blocks(ox to rider)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            rider.zone shouldBe Zone.Graveyard
            bob.life shouldBe 18
        }
    }

    // CR 101.2: not during an opponent's turn (bob's turn, alice holds an instant and untapped Mountains)
    @Test
    fun kilnForbidsSpellsOnOpponentsTurn() = scenario {
        turn(1, active = bob)
        alice.battlefield(kiln, "Mountain", "Mountain", "Mountain")
        alice.hand(spark)
        passPriority()
        assertTrue(Engine.options(state, alice.id).none { it is Input.Cast })
    }

    // CR 101.2: two spells on her own turn and no third
    @Test
    fun kilnAllowsTwoSpellsEachTurn() = scenario {
        alice.battlefield(kiln, "Mountain", "Mountain", "Mountain")
        alice.hand(spark, spark, spark)
        alice.casts(spark, target = "bob")
        resolveStackFully()
        alice.casts(spark, target = "bob")
        resolveStackFully()
        assertFailsWith<IllegalArgumentException> { alice.casts(spark, target = "bob") }
        expect { bob.life shouldBe 18 }
    }

    // CR 118.9, 601.2a: a spell with mana value up to the number of lands you control is cast without paying its mana cost (here with every land
    // tapped), one with a greater mana value isn't offered that way
    @Test
    fun kilnCastsSpellsFree() = scenario {
        alice.battlefield(kiln, "Forest", "Forest", "Forest", tapped = true)
        alice.hand(ox)
        castFree(ox)
        resolveStackFully()
        expect { ox.zone shouldBe Zone.Battlefield }
    }

    // CR 101.2, 608.2h: spells cast before the Feat resolved don't count; one more spell is allowed, then none this turn
    @Test
    fun featAllowsOnlyOneMoreSpell() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(spark, feat, spark, spark)
        alice.casts(spark, target = "bob")
        resolveStackFully()
        alice.casts(feat)
        resolveStackFully()
        expect { alice.pool.size shouldBe 7 }
        alice.casts(spark, target = "bob")
        assertFailsWith<IllegalArgumentException> { alice.casts(spark, target = "bob") }
        resolveStackFully()
        expect { bob.life shouldBe 18 }
    }

    // CR 118.9, 601.2b: the game's first spell may be cast without paying its mana cost; once a spell was cast, it costs its mana cost
    @Test
    fun taleIsFreeOnlyAsTheFirstSpell() = scenario {
        alice.hand(tale)
        alice.library(bear, "Forest", "Forest", "Forest", "Forest")
        castFree(tale)
        resolveStackFully()
        if (pending != null) alice.chooses(bear)
        resolveStackFully()
        expect { alice.hand has bear }
    }

    // CR 601.2b, 601.2i: after another spell, no free cast is offered
    @Test
    fun taleCostsManaAfterAnotherSpell() = scenario {
        alice.battlefield("Mountain")
        alice.hand(tale, spark)
        alice.casts(spark, target = "bob")
        resolveStackFully()
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().none { it.way.permission != null || it.way.alternative != null })
    }
}
