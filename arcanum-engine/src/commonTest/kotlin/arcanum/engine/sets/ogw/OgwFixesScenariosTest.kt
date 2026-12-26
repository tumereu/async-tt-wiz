package arcanum.engine.sets.ogw

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.isManaAbility
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.Input
import arcanum.engine.review.Review1
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dft.resolveAll
import arcanum.engine.state.GameState
import arcanum.engine.state.PlayerId
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/*
 * The choice of a TYPE of mana (CR 106.1b): "one mana of any type that land produced" (CR 106.12a) and "any type that a land … could produce"
 * (CR 106.7) offer colorless when it is one of those types, in a payment and tapped by hand; a choice of a color never does (CR 105.4).
 */
class OgwFixesScenariosTest {
    private val echoing = Cards.invent("Echoing Wilderness", "{3}{G}", "Enchantment",
        "Whenever you tap a land for mana, add one mana of any type that land produced.")
    private val season = Cards.invent("Shared Season of Plenty", "{2}{G}", "Enchantment",
        "Whenever a player taps a land for mana, that player adds one mana of any type that land produced.")
    private val canopy = Cards.invent("Motleybloom Canopy", "{1}{G}", "Enchantment — Aura",
        "Enchant land\nWhenever enchanted land is tapped for mana, its controller adds an additional one mana of any color.")
    private val salvager = Cards.invent("Salvager of Acres", "{B}{G}", "Enchantment", "Sacrifice a land: Add one mana of any type the sacrificed land could produce.")
    private val mimic = Cards.invent("Seedling Mimic", "{1}{G}", "Creature — Plant Shapeshifter", "{T}: Add one mana of any type that a land you control could produce. " +
        "If this creature has a +1/+1 counter on it, add three mana of that type instead.", "0/2")

    private val barren = OgwPlain.barren
    private val reef = Cards.invent("Shoalwaste Reef", null, "Land", "{T}: Add {C}{G}.")
    private val mirror = Cards.invent("Mirrorfen Shallows", null, "Land", "{T}: Add one mana of any type that a land you control could produce.")
    private val terrace = Cards.invent("Threefold Terrace", null, "Land", "{T}: Add {C}.\n{T}: Add {G} or {W}.")
    private val confluence = Cards.invent("Confluent Terrace", null, "Land", "{T}: Add two mana in any combination of {G} and/or {W}.")
    private val rockpool = Cards.invent("Rockpool of Hues", null, "Land", "{T}: Add one mana of any color.")

    private val gain = "You gain 1 life."
    private val husks2 = Cards.invent("Litany of Two Husks", "{C}{C}", "Instant", gain)
    private val husks3 = Cards.invent("Litany of Three Husks", "{C}{C}{C}", "Instant", gain)
    private val husks2Leaf = Cards.invent("Litany of Husks and Leaf", "{C}{C}{G}", "Instant", gain)
    private val huskLeaves = Cards.invent("Litany of Husk and Leaves", "{C}{G}{G}", "Instant", gain)
    private val tide = Cards.invent("Litany of Rising Tides", "{C}{C}{G}{U}", "Instant", gain)
    private val litanies = listOf(husks2, husks3, husks2Leaf, huskLeaves,
        Cards.invent("Litany of Husk and Leaf", "{C}{G}", "Instant", gain),
        Cards.invent("Litany of Two Leaves", "{G}{G}", "Instant", gain),
        Cards.invent("Litany of Three Leaves", "{G}{G}{G}", "Instant", gain),
        Cards.invent("Litany of Leaf and Feather", "{G}{W}", "Instant", gain),
        Cards.invent("Litany of Two Feathers", "{W}{W}", "Instant", gain),
        Cards.invent("Litany of Leaf and Feathers", "{G}{W}{W}", "Instant", gain),
        Cards.invent("Litany of All Three", "{C}{G}{W}", "Instant", gain),
        Cards.invent("Litany of Husks and Leaves", "{C}{C}{G}{G}", "Instant", gain),
        Cards.invent("Litany of Many Husks", "{C}{C}{C}{G}", "Instant", gain),
    )

    private val colorless = Answer.Colorless
    private val green = Answer.ColorChoice(Color.Green)

    /** The open choice offers colorless beside [colors], and nothing else is accepted. */
    private fun Scenario.offersColorlessBeside(vararg colors: Color): Decision.ChooseColor {
        val choice = decision<Decision.ChooseColor>()
        assertEquals(colors.toSet(), choice.among.toSet())
        assertTrue(choice.colorless)
        assertEquals(colors.map { Answer.ColorChoice(it) }.toSet() + colorless,
            Engine.options(state, choice.player).filterIsInstance<Input.Answer>().map { it.answer }.toSet())
        (Color.all - colors.toSet()).forEach { other -> assertFailsWith<IllegalArgumentException> { answer(Answer.ColorChoice(other)) } }
        return choice
    }

    // ---- Tapped by hand

    // CR 106.1b, 106.12a: colorless is a type of mana: a land that made {C}{G} lets its player add {C} as well as {G}, no type it didn't make
    @Test
    fun tappingByHandAsksForColorlessTooWhereTheLandMadeIt() {
        for ((said, added) in listOf(colorless to null, green to Color.Green)) scenario {
            alice.battlefield(echoing, reef)
            alice.activates(reef)
            val choice = offersColorlessBeside(Color.Green)
            assertEquals(alice.id, choice.player)
            Review1.sameAfterJson(state, Input.Answer(choice.id, said))
            answer(said)
            assertEquals(null, pending)
            assertEquals(listOf(null, Color.Green, added), alice.pool.map { it.color })
        }
    }

    // CR 106.12a, 605.4a: "that player adds one mana of any type that land produced": the player who tapped the land chooses, on any turn
    @Test
    fun thePlayerWhoTappedTheLandChoosesTheType() = scenario(players = 3) {
        alice.battlefield(season)
        bob.battlefield(reef)
        carol.battlefield("Forest")
        alice.passes()
        bob.activates(reef)
        assertEquals(bob.id, offersColorlessBeside(Color.Green).player)
        bob.answers(colorless)
        assertEquals(listOf(null, Color.Green, null), bob.pool.map { it.color })
        bob.passes()
        carol.activates("Forest")
        assertEquals(null, pending, "it made only {G}: nothing to choose")
        assertEquals(listOf<Color?>(Color.Green, Color.Green), carol.pool.map { it.color })
        assertEquals(0, alice.pool.size)
    }

    // CR 106.1b, 106.7: "any type that a land you control could produce": colorless too; with one type nothing is asked
    @Test
    fun aMirroringLandMayMakeColorless() {
        scenario {
            alice.battlefield(mirror, barren, "Forest")
            bob.battlefield("Island")
            alice.activates(mirror)
            offersColorlessBeside(Color.Green)
            answer(colorless)
            assertEquals(listOf<Color?>(null), alice.pool.map { it.color })
        }
        scenario {
            alice.battlefield(mirror, barren)
            alice.activates(mirror)
            assertEquals(null, pending, "its lands make only {C}: nothing to choose")
            assertEquals(listOf<Color?>(null), alice.pool.map { it.color })
        }
    }

    // CR 106.1b, 608.2c: "three mana of that type instead": all of them colorless
    @Test
    fun severalManaOfThatTypeAreAllColorless() = scenario {
        alice.battlefield(barren, "Forest")
        alice.battlefield(mimic, counters = listOf(CounterKind.PowerToughness(1, 1) to 1))
        alice.activates(mimic)
        offersColorlessBeside(Color.Green)
        answer(colorless)
        assertEquals(listOf<Color?>(null, null, null), alice.pool.map { it.color })
    }

    // CR 106.7, 608.2h: the types the sacrificed land could produce, read as it last existed
    @Test
    fun aSacrificedLandsColorlessMayBeChosen() = scenario {
        alice.battlefield(salvager, reef)
        alice.activates(salvager, choosing = listOf(reef))
        offersColorlessBeside(Color.Green)
        answer(colorless)
        assertEquals(listOf<Color?>(null), alice.pool.map { it.color })
        expect { alice.graveyard has reef }
    }

    // ---- In a payment

    // CR 605.4a: the payment says the type for what it adds; one that doesn't say it is asked, and a type that doesn't pay is refused
    @Test
    fun aPaymentThatDoesntSayTheTypeIsAsked() = scenario {
        alice.battlefield(echoing, reef)
        alice.hand(husks2Leaf)
        perform(Input.Cast(alice.id, card(husks2Leaf)))
        val payment = Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion)
        val said = payment.uses.single() as ManaUse.Ability
        assertEquals(listOf<Color?>(null), said.triggered)
        assertEquals<Answer>(payment, Json.decodeFromString(Answer.serializer(), Json.encodeToString(Answer.serializer(), payment)))
        answer(Answer.ManaPayment(listOf(said.copy(triggered = emptyList()))))
        val choice = decision<Decision.ChooseColor>()
        assertEquals(listOf(Color.Green), choice.among)
        assertTrue(choice.colorless)
        // {C}{G}{G} doesn't pay {C}{C}{G}
        assertEquals(listOf<Answer>(colorless), Engine.options(state, alice.id).filterIsInstance<Input.Answer>().map { it.answer })
        assertFailsWith<IllegalArgumentException> { answer(green) }
        Review1.sameAfterJson(state, Input.Answer(choice.id, colorless))
        answer(colorless)
        assertEquals(null, pending)
        expect { stack.names shouldBe listOf(husks2Leaf) }
        assertEquals(0, alice.pool.size)
    }

    // CR 106.12a, 605.3a: another player's payment on Alice's turn, with her enchantment
    @Test
    fun anotherPlayerPaysWithTheTypeTheyChoose() = scenario(players = 3) {
        alice.battlefield(season)
        bob.battlefield(reef)
        bob.hand(husks2Leaf, huskLeaves, husks3)
        alice.passes()
        assertEquals(listOf<String?>(husks2Leaf, huskLeaves), castable(bob))
        bob.casts(husks2Leaf)
        assertEquals(null, pending)
        expect { stack.names shouldBe listOf(husks2Leaf) }
        resolveAll()
        expect { bob.life shouldBe 21 }
    }

    // CR 105.4, 605.4a: beside a trigger that adds a mana of any color, each gets its own, whichever resolves first
    @Test
    fun aTypeAndAColorAreChosenForTheirOwnTriggers() {
        for (first in listOf(echoing, canopy)) scenario {
            alice.battlefield(reef, first)
            alice.battlefield(if (first == echoing) canopy else echoing)
            attach(canopy, reef)
            alice.hand(tide)
            assertEquals(listOf<String?>(tide), castable())
            alice.casts(tide)
            assertEquals(null, pending)
            expect { stack.names shouldBe listOf(tide) }
            assertEquals(0, alice.pool.size)
        }
    }

    // CR 605.3a: mana abilities used while paying make what they make when used before it: on each board the same spells can be cast either way, and
    // the payment suggested for each is accepted with nothing more to ask
    @Test
    fun aPaymentReachesWhatTappingByHandDoes() {
        val boards = listOf(
            listOf(echoing, reef), listOf(echoing, echoing, reef), listOf(echoing, reef, "Forest"), listOf(season, reef, barren),
            listOf(echoing, terrace), listOf(echoing, confluence), listOf(echoing, rockpool), listOf(echoing, terrace, barren),
            listOf(mirror, barren), listOf(mirror, reef), listOf(mirror, barren, "Forest"), listOf(mirror, terrace),
            listOf(echoing, mirror, reef), listOf(echoing, mirror, barren, "Plains"),
        )
        for (board in boards) {
            fun on(test: Scenario.() -> Unit) = scenario {
                alice.battlefield(*board.toTypedArray())
                alice.hand(*litanies.toTypedArray())
                test()
            }
            var spells = emptyList<String>()
            on {
                spells = tappedOut(state, alice.id).flatMap { s -> Engine.options(s, alice.id).filterIsInstance<Input.Cast>().mapNotNull { nameOf(s.objOrThrow(it.card)) } }
                    .distinct().sorted()
                assertEquals(spells, castable().filterNotNull().sorted(), "$board")
            }
            for (spell in spells) on {
                alice.casts(spell)
                assertEquals(null, pending, "$board: $spell")
                expect { stack.names shouldBe listOf(spell) }
            }
        }
    }

    /** The states [player] reaches from [state] by using mana abilities by hand, answering what they ask in every way, until there are none left to use. */
    private fun tappedOut(state: GameState, player: PlayerId): List<GameState> {
        val view = Engine.view(state)
        val inputs = Engine.options(state, player).filter { input -> input is Input.Answer || input is Input.Activate &&
            view[input.source]?.characteristics?.abilities.orEmpty().any { it.origin == input.ability && it.ability.isManaAbility() } }
        if (inputs.isEmpty()) return listOf(state)
        return inputs.flatMap { input ->
            val next = state.deepCopy()
            Engine.perform(state, input).changes.forEach { next.apply(it) }
            tappedOut(next, player)
        }
    }

    // ---- A choice of a color

    // CR 105.4, 106.1b: "one mana of any color" is of one of the five colors: colorless is neither offered nor accepted, also where the land made {C}
    @Test
    fun aChoiceOfAColorNeverOffersColorless() {
        scenario {
            alice.battlefield(barren, canopy)
            attach(canopy, barren)
            alice.hand(husks2)
            assertEquals(emptyList<String?>(), castable())
            alice.activates(barren)
            offersOnlyColors()
            answer(Answer.ColorChoice(Color.Blue))
            assertEquals(listOf(null, Color.Blue), alice.pool.map { it.color })
        }
        scenario {
            alice.battlefield(rockpool, barren)
            alice.hand(husks2)
            assertEquals(emptyList<String?>(), castable())
            alice.activates(rockpool)
            offersOnlyColors()
        }
    }

    private fun Scenario.offersOnlyColors() {
        val choice = decision<Decision.ChooseColor>()
        assertEquals(Color.all, choice.among)
        assertEquals(false, choice.colorless)
        assertTrue(Engine.options(state, choice.player).none { it is Input.Answer && it.answer == colorless })
        assertFailsWith<IllegalArgumentException> { answer(colorless) }
        // Stored as before the choice of a type could offer colorless
        assertTrue("colorless" !in Json.encodeToString(Decision.serializer(), choice))
    }
}
