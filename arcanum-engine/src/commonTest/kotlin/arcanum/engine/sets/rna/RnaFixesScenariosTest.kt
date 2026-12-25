package arcanum.engine.sets.rna

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.option
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** RNA fix step: the rules gaps the set's chunks found, played. */
class RnaFixesScenariosTest {
    private val druid = Cards.invent("Rnafix Brood Druid", "{1}{G}", "Creature — Elf Druid",
        "{T}: Add one mana of any type that a land you control could produce.", "0/2")
    private val flats = Cards.invent("Rnafix Ashen Flats", null, "Land", "{T}: Add {C}.")
    private val grove = Cards.invent("Rnafix Twin Grove", null, "Land", "{T}: Add {G}{G}.")
    private val echo = Cards.invent("Rnafix Echoed Bounty", "{1}", "Instant", "Add one mana of any type that a land you control could produce.")
    private val sphere = Cards.invent("Rnafix Hushing Orb", "{2}", "Artifact",
        "If a land is tapped for two or more mana, it produces {C} instead of any other type and amount.")
    private val quake = Cards.invent("Rnafix Hollow Rift", "{1}{R}", "Sorcery", "Destroy target land that could produce {C}.")

    // CR 106.7: a type of mana includes colorless: with a land that makes {C} beside a Forest, colourless is offered beside green
    @Test
    fun anyTypeYourLandsCouldProduceOffersColorless() = scenario {
        alice.battlefield(druid, "Forest", flats)
        alice.activates(druid)
        val d = decision<Decision.ChooseColor>()
        assertEquals(listOf(Color.Green), d.among)
        assertTrue(d.colorless)
        answer(Answer.Colorless)
        assertEquals(listOf<Color?>(null), alice.pool.map { it.color })
    }

    // CR 106.7: the colour may still be chosen beside colourless
    @Test
    fun anyTypeYourLandsCouldProduceStillMakesTheColor() = scenario {
        alice.battlefield(druid, "Forest", flats)
        alice.activates(druid)
        answer(Answer.ColorChoice(Color.Green))
        assertEquals(listOf<Color?>(Color.Green), alice.pool.map { it.color })
    }

    // CR 106.7: no land that makes {C}: colourless isn't one of the types
    @Test
    fun noColorlessWithoutALandThatMakesIt() = scenario {
        alice.battlefield(druid, "Forest", "Island")
        alice.activates(druid)
        assertFalse(decision<Decision.ChooseColor>().colorless)
    }

    // CR 106.7: not a mana ability (a spell's): only the types the lands could produce (the Plains tapped to pay included: costs are
    // ignored), not every colour
    @Test
    fun aSpellsAnyTypeOffersOnlyWhatTheLandsCouldProduce() = scenario {
        alice.battlefield("Forest", "Island", "Plains")
        alice.hand(echo)
        alice.casts(echo, paying = listOf("Plains"))
        resolveAll()
        val d = decision<Decision.ChooseColor>()
        assertEquals(setOf(Color.Green, Color.Blue, Color.White), d.among.toSet())
        assertFalse(d.colorless)
        answer(Answer.ColorChoice(Color.Blue))
        assertEquals(listOf<Color?>(Color.Blue), alice.pool.map { it.color })
    }

    // CR 106.7: a spell's "any type" offers colourless too where a land could produce it
    @Test
    fun aSpellsAnyTypeOffersColorless() = scenario {
        alice.battlefield("Forest", flats, "Plains")
        alice.hand(echo)
        alice.casts(echo, paying = listOf("Plains"))
        resolveAll()
        assertTrue(decision<Decision.ChooseColor>().colorless)
        answer(Answer.Colorless)
        assertEquals(listOf<Color?>(null), alice.pool.map { it.color })
    }

    // CR 106.7, 106.12, 614.1a: what a land could produce takes replacement effects into account: a land that taps for {G}{G} under
    // "produces {C} instead" could produce {C}; a Forest (one mana) still couldn't
    @Test
    fun couldProduceColorlessCountsAReplacement() = scenario {
        alice.battlefield("Mountain", "Mountain", sphere)
        alice.hand(quake)
        bob.battlefield(grove, "Forest")
        alice.casts(quake)
        assertEquals(listOf(target(grove)), decision<Decision.Targets>().options)
    }

    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val rioter = Cards.invent("Rnafix Brawl Rioter", "{1}{R}", "Creature — Goblin",
        "Riot (This creature enters with your choice of a +1/+1 counter or haste.)", "2/2")
    private val mirror = Cards.invent("Rnafix Copying Glass", "{2}{U}", "Sorcery", "Create a token that's a copy of target creature you control.")
    private val herald = Cards.invent("Rnafix Hued Herald", "{2}", "Artifact Creature — Golem", """
        As this creature enters, choose a color.
        This creature has protection from the chosen color.
    """, "2/2")
    private val tapland = Cards.invent("Rnafix Sullen Mire", null, "Land", """
        This land enters tapped.
        {T}: Add {B}.
    """)
    private val moon = Cards.invent("Rnafix Crimson Moon", "{2}{R}", "Enchantment", "Nonbasic lands are Mountains.")
    private val humbling = Cards.invent("Rnafix Humbling Hush", "{2}{W}{W}", "Enchantment", "Creatures lose all abilities.")
    private val bear = Cards.invent("Rnafix Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")

    private fun Scenario.riots(vararg choices: String) {
        for (choice in choices) {
            while (pending is Decision.ChooseReplacement) answer(Answer.Replacement(0))
            option(choice)
        }
    }

    // CR 707.2, 614.12, 702.136a: a token copy of a riot creature has riot as it enters: its controller chooses haste or a counter
    @Test
    fun aTokenCopyOfARiotCreatureGetsRiotsChoice() = scenario {
        alice.battlefield(rioter, "Island", "Island", "Island")
        alice.hand(mirror)
        alice.casts(mirror, target = rioter)
        resolveAll()
        riots("+1/+1")
        val token = tokens(rioter).single()
        assertEquals(1, view()[token]?.obj?.counters(p1p1))
    }

    // CR 707.2, 614.12: a token copy of an "As this creature enters, choose a color" creature makes that choice as it enters
    @Test
    fun aTokenCopyMakesItsAsEntersChoice() = scenario {
        alice.battlefield(herald, "Island", "Island", "Island")
        alice.hand(mirror)
        alice.casts(mirror, target = herald)
        resolveAll()
        decision<Decision.ChooseColor>()
        answer(Answer.ColorChoice(Color.Red))
        assertEquals(1, tokens(herald).size)
    }

    // CR 614.12, 305.7: a nonbasic land that is a Mountain on the battlefield has lost "This land enters tapped": it enters untapped
    @Test
    fun aLandsOwnEntersTappedDoesntApplyWhenItWouldLoseIt() = scenario {
        alice.battlefield(moon)
        alice.hand(tapland)
        alice.plays(tapland)
        expect { tapland.tapped shouldBe false }
    }

    // CR 614.12, 613.1f: a riot creature entering while creatures lose all abilities doesn't have riot there: no choice, no counter
    @Test
    fun riotDoesntApplyWhenTheCreatureWouldLoseIt() = scenario {
        alice.battlefield(humbling, "Mountain", "Mountain")
        alice.hand(rioter)
        alice.casts(rioter)
        allPass()
        assertFalse(pending is Decision.ChooseOption, "no riot choice: $pending")
        expect {
            rioter.counters(p1p1) shouldBe 0
            rioter.zone shouldBe arcanum.api.Zone.Battlefield
        }
    }

    private val outlet = Cards.invent("Rnafix Restless Pit", "{1}", "Artifact", "Discard a card: You gain 1 life.")
    private val scrounger = Cards.invent("Rnafix Crypt Scrounger", "{4}{B}", "Creature — Zombie", """
        Madness {B} (If you discard this card, discard it into exile. When you do, cast it for its madness cost or put it into your graveyard.)
        When this creature enters, if its madness cost was paid, draw a card.
    """, "3/3")

    // CR 702.35a-b, 601.2b, 603.4: a creature cast for its madness cost knows it as it enters: its controller draws
    @Test
    fun aCreatureCastForItsMadnessCostKnowsItAsItEnters() = scenario {
        alice.battlefield(outlet, "Swamp")
        alice.hand(scrounger)
        alice.library("Forest", "Forest")
        alice.activates(outlet, choosing = listOf(scrounger))
        playOut()
        expect {
            alice.battlefield has scrounger
            alice.hand.size shouldBe 1
        }
    }

    // CR 702.35a, 603.4: cast from the hand for its mana cost, it draws nothing
    @Test
    fun aCreatureCastForItsManaCostDrawsNothing() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(scrounger)
        alice.library("Forest", "Forest")
        alice.casts(scrounger)
        playOut()
        expect {
            alice.battlefield has scrounger
            alice.hand.size shouldBe 0
        }
    }

    private val mentor = Cards.invent("Rnafix Hall Mentor", "{2}{W}", "Enchantment",
        "Creatures you control have \"When this creature enters, if you cast it during your main phase, draw a card.\"")
    private val squire = Cards.invent("Rnafix Hall Squire", "{W}", "Creature — Human Soldier", "Flash", "1/1")

    // CR 601.2i, 400.7d: a granted "if you cast it during your main phase" is asked of the spell the creature was: cast in Alice's main phase,
    // it draws (CR 613.1f: the creature has the ability as it enters, CR 603.4 checks it)
    @Test
    fun aGrantedAsCastConditionIsAnsweredAsTheSpellIsCast() = scenario(players = 3) {
        alice.battlefield(mentor, "Plains")
        alice.hand(squire)
        alice.library("Plains", "Plains")
        alice.casts(squire)
        resolveAll()
        expect {
            alice.battlefield has squire
            alice.hand.size shouldBe 1
        }
    }

    // CR 505.1: flashed in during Bob's main phase it wasn't cast in Alice's main phase: no card
    @Test
    fun aGrantedAsCastConditionCastOutsideYourMainPhaseDoesNothing() = scenario(players = 3) {
        alice.battlefield(mentor, "Plains")
        alice.hand(squire)
        alice.library("Plains", "Plains")
        turn(number = 2, active = bob, step = arcanum.api.TurnStep.PrecombatMain, priority = alice)
        alice.casts(squire)
        resolveAll()
        expect {
            alice.battlefield has squire
            alice.hand.size shouldBe 0
        }
    }
}
