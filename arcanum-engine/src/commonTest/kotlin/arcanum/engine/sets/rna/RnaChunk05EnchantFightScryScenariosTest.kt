package arcanum.engine.sets.rna

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.modes
import arcanum.engine.sets.blb.option
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ecl.paySuggested
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** RNA chunk 05, played: an Aura that stops the enchanted creature's mana abilities too; a land destroyed for having an activated
 * ability that isn't a mana ability, a land with only mana abilities not offered; each of two opponents deciding for themselves whether
 * to pay for the card they drew; cards exiled by an enchantment castable only once an opponent (a third player) lost life this turn; and
 * a planeswalker's mana giving the creature spell it's spent on riot.
 * The other cards are mechanically the same as tested ones (Auras granting and removing keywords, fight spells, destroy-and-scry spells,
 * an opening-hand reveal setting up a scry at the first upkeep, a "you may sacrifice another creature. If you do" trigger). */
class RnaChunk05EnchantFightScryScenariosTest {
    private val binding = Cards.invent("Lawkeeper's Binding", "{1}{W}{U}", "Enchantment — Aura", """
        Flash
        Enchant creature
        Enchanted creature can't attack or block, and its activated abilities can't be activated.
    """)
    private val mystic = Cards.invent("Sinew Mystic", "{G}", "Creature — Elf Druid", "{T}: Add {G}.", "1/1")
    private val wurm = Cards.invent("Rampager Wurm", "{3}{R}{G}{G}", "Creature — Wurm", """
        Riot (This creature enters with your choice of a +1/+1 counter or haste.)
        When this creature enters, choose up to one —
        • This creature fights target creature you don't control.
        • Destroy target land with an activated ability that isn't a mana ability.
    """, "4/5")
    private val ruins = Cards.invent("Vaultkey Ruins", null, "Land", """
        {T}: Add {C}.
        {2}, {T}: Draw a card.
    """)
    private val overlook = Cards.invent("Augur's Overlook", null, "Land", "{1}, {T}: Scry 1.")
    private val tithe = Cards.invent("Stifling Tithe", "{3}{W}", "Enchantment",
        """Whenever an opponent draws a card, that player may pay {2}. If the player doesn't, you create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")""")
    private val playhouse = Cards.invent("Playhouse of Horrors", "{1}{B}{R}", "Enchantment", """
        At the beginning of your upkeep, exile the top card of your library.
        During your turn, if an opponent lost life this turn, you may play lands and cast spells from among cards exiled with this enchantment.
        {3}{R}: This enchantment deals 1 damage to target opponent or planeswalker.
    """)
    private val goblin = Cards.invent("Ashcloud Goblin", "{1}{R}", "Creature — Goblin", "", "2/1")
    private val domri = Cards.invent("Domri, Riot Caller", "{2}{R}{G}", "Legendary Planeswalker — Domri", """
        [+1]: Add {R} or {G}. If that mana is spent on a creature spell, it gains riot. (It enters with your choice of a +1/+1 counter or haste.)
        [−3]: Look at the top four cards of your library. You may reveal up to two creature cards from among them and put them into your hand. Put the rest on the bottom of your library in a random order.
        [−8]: You get an emblem with "At the beginning of each end step, create a 4/4 red and green Beast creature token with trample."
    """, loyalty = "5")
    private val imp = Cards.invent("Riotous Imp", "{R}", "Creature — Imp", "", "1/1")

    private fun Scenario.castable(name: String) = Engine.options(state, alice.id).filterIsInstance<Input.Cast>().any { it.card == card(name) }

    // Audit (unsure) on manaAbilities = true, a false alarm: "its activated abilities can't be activated" stops its mana abilities too
    // (CR 602.5, 605.1a); CR 702.8a: the Aura cast with flash in an opponent's turn
    @Test
    fun lawkeepersBindingStopsTheEnchantedCreaturesManaAbilitiesToo() = scenario {
        alice.battlefield("Plains", "Island", "Island")
        alice.hand(binding)
        bob.battlefield(mystic)
        turn(number = 2, active = bob, priority = alice)
        alice.casts(binding, target = mystic)
        resolveAll()
        expect { binding.zone shouldBe Zone.Battlefield }
        assertFails { bob.activates(mystic) }
        expect { mystic.tapped shouldBe false }
    }

    // CR 605.1a: only a land with an activated ability that isn't a mana ability is a legal target, one with mana abilities beside it too,
    // any player's (a basic land's abilities are all mana abilities, CR 305.6); CR 700.2, 702.136a
    @Test
    fun rampagerWurmDestroysOnlyALandWithANonManaActivatedAbility() = scenario {
        alice.battlefield("Mountain", "Forest", "Forest", "Forest", "Forest", "Forest", overlook)
        alice.hand(wurm)
        bob.battlefield(ruins, "Swamp")
        alice.casts(wurm, paying = listOf("Mountain", "Forest", "Forest#1", "Forest#2", "Forest#3", "Forest#4"))
        allPass()
        option("haste")
        modes(1)
        assertEquals(setOf(target(ruins), target(overlook)), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(target(ruins))))
        resolveAll()
        expect {
            ruins.zone shouldBe Zone.Graveyard
            bob.battlefield has "Swamp"
            wurm hasKeyword Keyword.Haste
        }
    }

    // CR 603.2: once for each card an opponent draws; CR 118.12, 608.2c: the player who drew decides; you create a Treasure only for the
    // one who doesn't pay
    @Test
    fun stiflingTitheAsksEachOpponentWhoDrew() = scenario(players = 3) {
        alice.battlefield(tithe)
        bob.battlefield("Plains", "Plains")
        bob.library("Island", "Island")
        carol.battlefield("Mountain", "Mountain")
        carol.library("Island", "Island")
        advanceTo(TurnStep.Draw, turn = 2)
        resolveAll()
        assertEquals(bob.id, decision<Decision.May>().player)
        answer(Answer.YesNo(false))
        resolveAll()
        expect { alice.battlefield.names.count { it == "Treasure Token" } shouldBe 1 }
        advanceTo(TurnStep.Draw, turn = 3)
        resolveAll()
        assertEquals(carol.id, decision<Decision.May>().player)
        answer(Answer.YesNo(true))
        paySuggested()
        resolveAll()
        expect {
            alice.battlefield.names.count { it == "Treasure Token" } shouldBe 1
            card("Mountain", 0).tapped shouldBe true
            card("Mountain", 1).tapped shouldBe true
        }
    }

    // CR 607.2a: the card its upkeep ability exiled; CR 611.3a: castable during your turn only once an opponent lost life this turn,
    // here the third player (CR 119.3)
    @Test
    fun playhouseOfHorrorsCastsAnExiledCardOnceAnOpponentLostLife() = scenario(players = 3) {
        alice.battlefield(playhouse, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.library(goblin, "Island")
        bob.library("Island")
        carol.library("Island")
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        expect { goblin.zone shouldBe Zone.Exile }
        advanceTo(TurnStep.PrecombatMain)
        assertFalse(castable(goblin))
        alice.activates(playhouse, target = "carol")
        resolveAll()
        assertTrue(castable(goblin))
        alice.casts(goblin)
        resolveAll()
        expect {
            carol.life shouldBe 19
            goblin.zone shouldBe Zone.Battlefield
        }
    }

    // CR 106.6a, 400.7a: the creature spell the mana is spent on gains riot, and the permanent it becomes keeps it; its entering then
    // asks riot's choice (CR 614.12, 702.136a); CR 606.4: a loyalty ability, not a mana ability (CR 605.1a)
    @Test
    fun domrisManaGivesTheCreatureSpellRiot() = scenario {
        alice.battlefield(domri, counters = listOf(CounterKind.Loyalty to 5))
        alice.hand(imp)
        alice.activates(domri, ability = 0)
        resolveAll()
        assertEquals(listOf(Color.Red, Color.Green), decision<Decision.ChooseColor>().among)
        answer(Answer.ColorChoice(Color.Red))
        alice.casts(imp)
        allPass()
        while (pending is Decision.ChooseReplacement) answer(Answer.Replacement(0))
        option("+1/+1")
        expect {
            domri.counters(CounterKind.Loyalty) shouldBe 6
            imp.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
            imp.power shouldBe 2
        }
    }
}
