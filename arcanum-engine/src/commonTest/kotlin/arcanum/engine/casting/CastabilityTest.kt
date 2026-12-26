package arcanum.engine.casting

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Combine
import arcanum.api.CostChange
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.Instructions
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.Value
import arcanum.engine.CastScreen
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Castability (owner, report KX8GYS, castability spec): a card is left out only with proof; every mana ability counts and pays
 * (CR 605.3a), by Autotap and by hand, in a cast and during resolution; mana choices interact with the cast's other costs (CR
 * 601.2g before 601.2h); the current state as it stands (no looking for "tap this first").
 */
class CastabilityTest {
    private val spark = Cards.invent("Cast Spark", "{R}", "Sorcery", "Draw a card.")
    private val colorless = Cards.invent("Cast Two Pence", "{2}", "Sorcery", "Draw a card.")
    private val blueOne = Cards.invent("Cast Blue Note", "{U}", "Sorcery", "Draw a card.")
    private val whiteBlue = Cards.invent("Cast Dual Note", "{W}{U}", "Sorcery", "Draw a card.")
    private val blackFour = Cards.invent("Cast Four Black", "{B}{B}{B}{B}", "Sorcery", "Draw a card.")
    private val five = Cards.invent("Cast Five Pence", "{5}", "Sorcery", "Draw a card.")
    private val bear = Cards.invent("Cast Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Cast Ox", "{2}{G}", "Creature — Ox", "", "3/3")

    private val painLand = Cards.invent("Cast Pain Land", null, "Land", "{T}: Add {C}.\n{T}: Add {R}. This land deals 1 damage to you.")
    private val tomb = Cards.invent("Cast Tomb", null, "Land", "{T}: Add {C}{C}. This land deals 2 damage to you.")
    private val counterLand = Cards.invent("Cast Charge Land", null, "Land", "{T}, Remove a charge counter from this land: Add one mana of any color.")
    private val altar = Cards.invent("Cast Altar", "{2}", "Artifact", "Sacrifice a creature: Add {R}.")
    private val signet = Cards.invent("Cast Signet", "{2}", "Artifact", "{1}, {T}: Add {W}{U}.")
    private val prism = Cards.invent("Cast Prism", "{3}", "Artifact", "{T}: Add one mana of any color.")
    private val swampBoost = Cards.invent("Cast Swamp Boost", "{2}", "Enchantment", "Whenever you tap a Swamp for mana, add an additional {B}.")
    private val elf = Cards.invent("Cast Elf", "{G}", "Creature — Elf", "{T}: Add {G}.", "1/1")
    private val lifeStone = Cards.invent("Cast Life Stone", "{2}", "Artifact", "Pay 1 life: Add {C}.")
    private val guide = Cards.invent("Cast Guide", "{1}{R}", "Creature — Ape", "Exile this card from your hand: Add {R}.", "2/2")
    private val ritual = Cards.invent("Cast Ritual", "{B}", "Instant", "Add {B}{B}{B}.")

    // A filter land: the parser has no wording for its three-way mana yet (a parser wording of its own), built directly
    private val filterLand: String = run {
        val base = Cards.definition(Cards.invent("Cast Filter Land Base", null, "Land", "{T}: Add {C}.")).faces.single()
        val own = base.abilities.single() as Ability.Activated
        val ability = own.copy(
            cost = own.cost.copy(parts = listOf(arcanum.api.CostPart.Mana(ManaCost.parse("{W/U}")!!)) + own.cost.parts),
            instructions = Instructions(steps = listOf(Step.Do(Effect.AddMana(ManaProduction(ManaKind.Choose(Value.Fixed(2),
                listOf(ColorRef.Literal(Color.White), ColorRef.Literal(Color.Blue)), combination = true)), Players.You)))),
            text = "{W/U}, {T}: Add {W}{W}, {W}{U}, or {U}{U}.",
        )
        Cards.define("Cast Filter Land", CardDefinition(arcanum.api.Layout.Normal, listOf(base.copy(name = "Cast Filter Land", abilities = listOf(ability)))))
    }

    private fun Scenario.casts(player: ScenarioPlayer) =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().map { nameOf(state.objOrThrow(it.card)) }

    /** Casts [card] and pays with Autotap's suggestion. */
    private fun Scenario.castByAutotap(card: String) {
        perform(Input.Cast(alice.id, card(card)))
        val payment = decision<Decision.ManaPayment>()
        assertTrue(payment.suggestion.isNotEmpty(), "Autotap finds a way: $payment")
        answer(Answer.ManaPayment(payment.suggestion))
        assertTrue(state.pending == null, "the cast finished")
    }

    /** Casts [card] and pays by hand with the sources named, in the order given. */
    private fun Scenario.castByHand(card: String, vararg sources: String) {
        perform(Input.Cast(alice.id, card(card)))
        payByHand(*sources)
    }

    private fun Scenario.payByHand(vararg sources: String, colors: Map<String, Color> = emptyMap()) {
        val payment = decision<Decision.ManaPayment>()
        val uses = sources.map { name ->
            val all = payment.options.filterIsInstance<ManaUse.Ability>().filter { it.source == card(name) }
            assertTrue(all.isNotEmpty(), "$name is offered: ${payment.options}")
            colors[name]?.let { c -> all.first { it.color == c } } ?: all.first()
        }
        answer(Answer.ManaPayment(uses))
    }

    // CR 605.1a, 605.3a: every mana ability counts for whether a card is castable and pays, by Autotap
    @Test fun aPainLandsColouredAbilityCounts() = scenario {
        alice.battlefield(painLand)
        alice.hand(spark)
        assertTrue(spark in casts(alice))
        castByAutotap(spark)
        assertEquals(19, alice.life)
    }

    @Test fun anAncientTombStyleLandCounts() = scenario {
        alice.battlefield(tomb)
        alice.hand(colorless)
        assertTrue(colorless in casts(alice))
        castByAutotap(colorless)
        assertEquals(18, alice.life)
    }

    @Test fun aLandRemovingACounterCounts() = scenario {
        alice.battlefield(counterLand, counters = listOf(CounterKind.Named("charge") to 1))
        alice.hand(spark)
        assertTrue(spark in casts(alice))
        castByAutotap(spark)
        assertEquals(0, state.objOrThrow(card(counterLand)).counters(CounterKind.Named("charge")))
    }

    @Test fun aLandWithoutItsCounterDoesNotCount() = scenario {
        alice.battlefield(counterLand)
        alice.hand(spark)
        assertFalse(spark in casts(alice))
    }

    @Test fun aSacrificeAltarCounts() = scenario {
        alice.battlefield(altar)
        alice.battlefield(bear)
        alice.hand(spark)
        assertTrue(spark in casts(alice))
        castByAutotap(spark)
        assertTrue(state.player(alice.id).graveyard.any { nameOf(state.objOrThrow(it)) == bear })
    }

    @Test fun aSacrificeAltarWithNothingToSacrificeDoesNotCount() = scenario {
        alice.battlefield(altar)
        alice.hand(spark)
        assertFalse(spark in casts(alice))
    }

    private val chargeStone = Cards.invent("Cast Charge Stone", "{2}", "Artifact", "Remove a charge counter from this artifact: Add {C}.")
    private val ten = Cards.invent("Cast Ten Pence", "{10}", "Sorcery", "Draw a card.")

    /** A mana ability counts as often as it can be used, however often that is: ten counters to remove pay {10}, nine don't. */
    // CR 118.3, 605.3a
    @Test fun anAbilityCountsAsOftenAsItCanBeUsed() {
        fun withCounters(count: Int, check: Scenario.() -> Unit) = scenario {
            alice.battlefield(chargeStone, counters = listOf(CounterKind.Named("charge") to count))
            alice.hand(ten)
            check()
        }
        withCounters(10) {
            assertTrue(ten in casts(alice))
            castByAutotap(ten)
            assertEquals(0, state.objOrThrow(card(chargeStone)).counters(CounterKind.Named("charge")))
        }
        withCounters(9) { assertFalse(ten in casts(alice)) }
    }

    private val spawn = Cards.invent("Cast Spawn", "{1}", "Creature — Plant", "{T}: Add {G}.\nSacrifice this creature: Add {C}.", "0/1")
    private val lens = Cards.invent("Cast Lens", "{1}", "Artifact", "{T}: Add {C}.\n{T}, Sacrifice this artifact: Add {C}{C}.")
    private val three = Cards.invent("Cast Three Pence", "{3}", "Sorcery", "Draw a card.")

    /** A creature tapped for mana can then be sacrificed for mana: both count; two abilities that both tap it don't. */
    // CR 601.2g, 602.2b, 605.3a
    @Test fun aSourceTappedForManaCanThenBeSacrificedForMana() {
        scenario {
            alice.battlefield(spawn)
            alice.hand(bear)
            assertTrue(bear in casts(alice))
            castByAutotap(bear)
            assertTrue(state.player(alice.id).graveyard.any { nameOf(state.objOrThrow(it)) == spawn })
        }
        scenario {
            alice.battlefield(lens)
            alice.hand(colorless, three)
            assertTrue(colorless in casts(alice))
            assertFalse(three in casts(alice))
        }
    }

    /** A creature tapped for another permanent's mana can then be sacrificed for its own; one used up for mana can't be tapped for convoke too. */
    // CR 601.2g, 601.2h, 605.3a, 702.51a
    @Test fun aCreatureUsedForAnothersManaPaysNoMoreThanItCan() {
        val two = Cards.invent("Cast Red Two", "{1}{R}", "Sorcery", "Draw a card.")
        val effort = Cards.invent("Cast Joint Effort", "{1}{R}", "Sorcery",
            "Convoke (Your creatures can help cast this spell. Each creature you tap while casting this spell pays for {1} or one mana of that creature's color.)\nDraw a card.")
        scenario {
            alice.battlefield("Leafbeat Drum", spawn)
            alice.hand(two)
            assertTrue(two in casts(alice), "tapped for the drum's red, then sacrificed")
            castByAutotap(two)
        }
        scenario {
            alice.battlefield("Leafbeat Drum", bear)
            alice.hand(effort)
            assertFalse(effort in casts(alice), "the drum tapped the only creature")
        }
        scenario {
            alice.battlefield("Leafbeat Drum", bear, bear)
            alice.hand(effort)
            assertTrue(effort in casts(alice))
            castByAutotap(effort)
        }
        scenario {
            alice.battlefield(altar, bear)
            alice.hand(effort)
            assertFalse(effort in casts(alice), "the only creature is gone once it made the red")
        }
    }

    /** Of two lands alike, one used already doesn't hide the other: two pain lands pay {1}{R} with one damage, not two, and {C}{R} at all; nor does one that can do less than the other. */
    // CR 601.2g, 702.51a
    @Test fun aSourceThatIsUsedAlreadyDoesntHideOneLikeIt() {
        val two = Cards.invent("Cast Red Two", "{1}{R}", "Sorcery", "Draw a card.")
        val mixed = Cards.invent("Cast Grey Red", "{C}{R}", "Sorcery", "Draw a card.")
        listOf(two, mixed).forEach { spell ->
            scenario {
                alice.battlefield(painLand, painLand)
                alice.hand(spell)
                assertTrue(spell in casts(alice))
                castByAutotap(spell)
                assertEquals(19, alice.life)
            }
        }
        scenario {
            alice.battlefield(painLand, painLand)
            alice.hand(two)
            perform(Input.Cast(alice.id, card(two)))
            val grey = decision<Decision.ManaPayment>().options.filterIsInstance<ManaUse.Ability>().first { it.source == card(painLand, 0) && it.color == null }
            val filled = CastScreen.fillPayment(state, emptyList(), emptyList(), listOf(grey))
            assertEquals(2, filled.size, "the first one's {C}, picked by hand, and the second one's {R}: $filled")
            answer(Answer.ManaPayment(filled))
            assertEquals(19, alice.life)
        }
        scenario {
            val frog = Cards.invent("Cast Blue Frog", "{U}", "Creature — Frog", "{T}: Add {G}.", "1/1")
            val sprout = Cards.invent("Cast Tin Sprout", "{1}", "Artifact Creature — Construct", "{T}: Add {G}.", "1/1")
            val chorus = Cards.invent("Cast Green Chorus", "{G}{U}", "Sorcery",
                "Convoke (Your creatures can help cast this spell. Each creature you tap while casting this spell pays for {1} or one mana of that creature's color.)\nDraw a card.")
            alice.battlefield(frog, sprout)
            alice.hand(chorus)
            assertTrue(chorus in casts(alice), "the sprout's {G}, and the frog tapped for {U}")
            castByAutotap(chorus)
        }
    }

    private val greyAltar = Cards.invent("Cast Grey Altar", "{2}", "Artifact", "Sacrifice a creature: Add {C}{C}.")
    private val furnace = Cards.invent("Cast Furnace", "{0}", "Artifact",
        "{T}, Sacrifice an artifact: Add an amount of {R} equal to the sacrificed artifact's mana value. Spend this mana only to cast artifact spells or activate abilities of artifacts.")
    private val pebble = Cards.invent("Cast Pebble", "{0}", "Artifact")
    private val anvil = Cards.invent("Cast Anvil", "{5}", "Artifact")
    private val idol = Cards.invent("Cast Idol", "{5}", "Artifact")

    /** With more objects for its cost than are tried one by one, a source is denied by what it can make at most: a drum tapped once, an altar without red. Where that depends on the object, nothing
     * is denied. */
    // CR 118.3, 605.3a
    @Test fun aCostWithManyObjectsToChooseFromDeniesOnlyWithProof() {
        scenario {
            alice.battlefield("Leafbeat Drum", *Array(9) { bear })
            alice.hand(spark, colorless)
            assertTrue(spark in casts(alice))
            assertFalse(colorless in casts(alice), "the drum is tapped once")
        }
        scenario {
            alice.battlefield(greyAltar, *Array(9) { bear })
            alice.hand(spark, five)
            assertFalse(spark in casts(alice), "no red mana")
            assertTrue(five in casts(alice))
        }
        scenario {
            alice.battlefield(furnace, *Array(9) { pebble })
            alice.battlefield(anvil)
            alice.hand(idol)
            assertTrue(idol in casts(alice), "the anvil sacrificed makes five")
        }
    }

    /** What is sacrificed for mana makes its own mana first, whichever is picked first: a forge sacrifices itself last, and a furnace the altar once the altar has been used. What can be used only with
     * the mana its own sacrifice makes isn't used at all. */
    // CR 601.2g, 605.3a
    @Test fun whatIsSacrificedForManaIsUsedFirst() {
        val forge = Cards.invent("Cast Scrap Forge", "{4}", "Artifact", "Sacrifice an artifact: Add {C}{C}.")
        val pickyForge = Cards.invent("Cast Picky Forge", "{4}", "Artifact", "Sacrifice another artifact: Add {C}{C}.")
        val statue = Cards.invent("Cast Statue", "{4}", "Artifact")
        fun Scenario.inGraveyard(name: String) = state.player(alice.id).graveyard.any { nameOf(state.objOrThrow(it)) == name }
        scenario {
            alice.battlefield(forge, pebble)
            alice.hand(statue)
            castByAutotap(statue)
            assertTrue(inGraveyard(forge) && inGraveyard(pebble))
        }
        scenario {
            alice.battlefield(forge, pebble)
            alice.hand(statue)
            perform(Input.Cast(alice.id, card(statue)))
            val options = decision<Decision.ManaPayment>().options.filterIsInstance<ManaUse.Ability>()
            fun sacrificing(name: String) = options.first { it.answers == listOf(Answer.Objects(listOf(card(name)))) }
            answer(Answer.ManaPayment(listOf(sacrificing(forge), sacrificing(pebble))))
            assertTrue(state.pending == null, "by hand, the forge itself picked first")
        }
        scenario {
            alice.battlefield(furnace, greyAltar, bear)
            alice.hand(statue)
            assertTrue(statue in casts(alice), "the bear makes two, then the altar two")
            castByAutotap(statue)
        }
        scenario {
            alice.battlefield(signet, forge)
            alice.hand(whiteBlue)
            assertTrue(whiteBlue in casts(alice))
            castByAutotap(whiteBlue)
            assertTrue(state.objOrThrow(card(signet)).tapped)
            assertTrue(inGraveyard(forge), "the forge itself pays the signet's {1}")
        }
        scenario {
            alice.battlefield(signet, pickyForge)
            alice.hand(whiteBlue)
            assertFalse(whiteBlue in casts(alice), "the signet can't be tapped with the mana its own sacrifice makes")
        }
    }

    private val vault = Cards.invent("Cast Deep Vault", null, "Land", "{2}, {T}: Add {B}{B}.")
    private val duskSignet = Cards.invent("Cast Dusk Signet", "{2}", "Artifact", "{1}, {T}: Add {U}{B}.")

    /** What a mana ability costs itself is paid with the mana the spell doesn't need, whichever land was played or picked first. */
    // CR 601.2g-h, 605.3a
    @Test fun aSignetIsPaidWithTheManaTheSpellDoesNotNeed() {
        val twoWhiteBlue = Cards.invent("Cast Two White Blue", "{W}{W}{U}", "Sorcery", "Draw a card.")
        for ((first, second) in listOf("Plains" to "Island", "Island" to "Plains")) {
            scenario {
                alice.battlefield(first, second, signet)
                alice.hand(twoWhiteBlue)
                assertTrue(twoWhiteBlue in casts(alice))
                castByAutotap(twoWhiteBlue)
            }
            scenario {
                alice.battlefield(first, second, signet)
                alice.hand(twoWhiteBlue)
                castByHand(twoWhiteBlue, signet, first, second)
                assertTrue(state.pending == null, "by hand, $first picked before $second")
            }
        }
    }

    /** Of two sources that cost mana the one goes first after which the other and the spell can still be paid, whichever was picked first. */
    // CR 601.2g-h, 605.3a
    @Test fun sourcesThatCostManaAreUsedInTheOrderThatPays() {
        val threeBlack = Cards.invent("Cast Three Black", "{B}{B}{B}", "Sorcery", "Draw a card.")
        scenario {
            alice.battlefield("Swamp", "Island", vault, duskSignet)
            alice.hand(threeBlack)
            assertTrue(threeBlack in casts(alice), "the Signet's {U} and the {U} or {B} left go into the vault")
            castByAutotap(threeBlack)
        }
        scenario {
            alice.battlefield("Swamp", "Island", vault, duskSignet)
            alice.hand(threeBlack)
            castByHand(threeBlack, "Swamp", "Island", vault, duskSignet)
            assertTrue(state.pending == null, "by hand, the vault picked before the Signet")
        }
    }

    /** Whatever Autotap suggests pays, in whatever order its sources are named: two lands, two sources that cost mana, each cost of three. */
    // CR 601.2g-h, 605.3a
    @Test fun whatAutotapSuggestsPaysThroughSourcesThatCostMana() {
        val colors = listOf("", "{W}", "{U}", "{B}")
        val spells = colors.indices.flatMap { a -> (a..3).flatMap { b -> (b..3).map { c -> listOf(a, b, c) } } }.map { of ->
            val generic = of.count { it == 0 }
            val cost = (if (generic > 0) "{$generic}" else "") + of.joinToString("") { colors[it] }
            Cards.invent("Cast Three $cost", cost, "Sorcery", "Draw a card.")
        }
        val basics = listOf("Plains", "Island", "Swamp")
        var paid = 0
        for (first in basics) for (second in basics - first) for (sources in listOf(listOf(signet, vault), listOf(vault, duskSignet), listOf(filterLand, duskSignet))) scenario {
            alice.battlefield(first, second, *sources.toTypedArray())
            alice.hand(*spells.toTypedArray())
            for (spell in casts(alice)) {
                val asked = Engine.perform(state, Input.Cast(alice.id, card(spell!!)))
                val payment = asked.pending?.decision as? Decision.ManaPayment ?: continue
                val at = state.deepCopy().also { s -> asked.changes.forEach { s.apply(it) } }
                for (uses in listOf(payment.suggestion, payment.suggestion.reversed())) {
                    val refused = try { Engine.perform(at, Input.Answer(payment.id, Answer.ManaPayment(uses))); null } catch (e: IllegalArgumentException) { e.message }
                    assertEquals(null, refused, "$first, $second, $sources: $spell with $uses")
                }
                paid++
            }
        }
        assertTrue(paid > 100, "enough payments to test: $paid")
    }

    /** Mana for some things only doesn't pay what a mana ability costs unless it may be spent on that, on the battlefield or in the pool already. */
    // CR 106.6, 601.2g, 605.3a
    @Test fun manaForSomeThingsOnlyPaysASignetWhereItMay() {
        val den = Cards.invent("Cast Beast Den", null, "Land", "{T}: Add one mana of any color. Spend this mana only to cast creature spells.")
        val workbench = Cards.invent("Cast Workbench", null, "Land", "{T}: Add {C}. Spend this mana only to cast artifact spells or activate abilities of artifacts.")
        val drake = Cards.invent("Cast Dual Drake", "{W}{U}", "Creature — Drake", "", "2/2")
        scenario {
            alice.battlefield(den, signet)
            alice.hand(drake)
            assertFalse(drake in casts(alice), "the den's mana is for the creature spell, not for the Signet's {1}")
        }
        scenario {
            alice.battlefield(workbench, signet)
            alice.hand(drake)
            assertTrue(drake in casts(alice))
            castByAutotap(drake)
        }
        scenario {
            alice.battlefield(workbench, signet)
            alice.hand(drake)
            alice.activates(workbench)
            assertTrue(drake in casts(alice), "with the workbench's {C} in the pool already")
            castByAutotap(drake)
        }
    }

    private val cinderLand = Cards.invent("Cast Cinder Land", null, "Land", "{T}: Add two mana of any one color. Spend this mana only to cast spells with mana value 4 or greater.")
    private val blast = Cards.invent("Cast X Blast", "{X}{R}", "Sorcery", "You gain X life.")
    private val monk = Cards.invent("Cast Tide Monk", "{1}{U}", "Creature — Merfolk Monk", "{T}: Add {U}. Spend this mana only to cast an instant or sorcery spell or a kicked spell.", "1/3")
    private val newt = Cards.invent("Cast Kicked Newt", "{U}", "Creature — Salamander",
        "Kicker {1} (You may pay an additional {1} as you cast this spell.)\nWhen this creature enters, if it was kicked, draw a card.", "1/1")

    /** Mana that may be spent on some spells only counts for a card that can be made one of them: with a big enough X, or kicked. */
    // CR 106.6, 202.3e, 601.2h, 702.33d
    @Test fun manaForSomeSpellsOnlyCountsWhereACardCanBeOneOfThem() {
        scenario {
            alice.battlefield(cinderLand, "Forest", "Forest")
            alice.hand(blast)
            assertTrue(blast in casts(alice), "X = 3 can be paid")
            perform(Input.Cast(alice.id, card(blast)))
            answer(Answer.Number(3))
            answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
            assertTrue(state.pending == null, "the cast finished")
        }
        scenario {
            alice.battlefield(cinderLand, "Forest")
            alice.hand(blast)
            assertFalse(blast in casts(alice), "no red mana below X = 3, and too little for it")
        }
        scenario {
            alice.battlefield(monk, monk)
            alice.hand(newt)
            assertTrue(newt in casts(alice), "kicked it can be paid")
            perform(Input.Cast(alice.id, card(newt)))
            answer(Answer.YesNo(true))
            answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
            assertTrue(state.pending == null, "the cast finished")
        }
        scenario {
            alice.battlefield(monk)
            alice.hand(newt)
            assertFalse(newt in casts(alice), "too little mana for the kicker")
        }
    }

    // A chain counts by what it nets: a Plains into a Signet
    @Test fun aSignetPaidByAnotherLandCounts() = scenario {
        alice.battlefield("Plains")
        alice.battlefield(signet)
        alice.hand(whiteBlue)
        assertTrue(whiteBlue in casts(alice))
        castByAutotap(whiteBlue)
        assertTrue(state.objOrThrow(card(signet)).tapped)
        assertTrue(state.objOrThrow(card("Plains")).tapped)
    }

    // CR 605.3a: a Signet alone has nothing to pay its {1} with
    @Test fun aSignetAloneDoesNotCount() = scenario {
        alice.battlefield(signet)
        alice.hand(blueOne)
        assertFalse(blueOne in casts(alice))
    }

    // CR 605.3a: picked by hand in either order, the Plains runs first
    @Test fun aSignetChainIsPaidByHandWhicheverWayItIsPicked() = scenario {
        alice.battlefield("Plains")
        alice.battlefield(signet)
        alice.hand(whiteBlue)
        castByHand(whiteBlue, signet, "Plains")
        assertTrue(state.pending == null, "the cast finished")
        assertEquals(emptyList(), state.player(alice.id).manaPool)
    }

    // A Signet fed by a Signet: mana made by a chain's link pays the next one
    @Test fun aChainOfTwoSignetsCounts() = scenario {
        alice.battlefield("Plains")
        alice.battlefield(signet)
        alice.battlefield(signet)
        alice.hand(whiteBlue)
        val other = Cards.invent("Cast Three Mixed", "{W}{U}{U}", "Sorcery", "Draw a card.")
        alice.hand(other)
        assertTrue(other in casts(alice))
        castByAutotap(other)
    }

    // CR 106.1: {W/U}, {T}: Add {W}{W}, {W}{U}, or {U}{U}: an Island fed through it
    @Test fun aFilterLandCounts() = scenario {
        alice.battlefield("Island")
        alice.battlefield(filterLand)
        val twoWhite = Cards.invent("Cast Two White", "{W}{W}", "Sorcery", "Draw a card.")
        alice.hand(twoWhite)
        assertTrue(twoWhite in casts(alice))
        castByAutotap(twoWhite)
        assertEquals(emptyList(), state.player(alice.id).manaPool)
    }

    @Test fun aFilterLandFedTheWrongColourDoesNotCount() = scenario {
        alice.battlefield("Forest")
        alice.battlefield(filterLand)
        val twoWhite = Cards.invent("Cast Two White", "{W}{W}", "Sorcery", "Draw a card.")
        alice.hand(twoWhite)
        assertFalse(twoWhite in casts(alice))
    }

    @Test fun aColourChoiceCounts() = scenario {
        alice.battlefield(prism)
        alice.hand(blueOne)
        assertTrue(blueOne in casts(alice))
        perform(Input.Cast(alice.id, card(blueOne)))
        payByHand(prism, colors = mapOf(prism to Color.Blue))
        assertTrue(state.pending == null, "the cast finished")
    }

    // CR 605.1b: triggered mana abilities: a Swamp makes {B}{B}
    @Test fun triggeredManaCounts() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.battlefield(swampBoost)
        alice.hand(blackFour)
        assertTrue(blackFour in casts(alice))
        castByAutotap(blackFour)
        assertEquals(emptyList(), state.player(alice.id).manaPool)
    }

    // CR 113.6: a mana ability of a card in the hand
    @Test fun aManaAbilityInTheHandCounts() = scenario {
        alice.hand(guide, spark)
        assertTrue(spark in casts(alice))
        castByAutotap(spark)
        assertTrue(state.exile.any { nameOf(state.objOrThrow(it)) == guide })
    }

    // CR 118.3, 119.4 limit only paid life; CR 605.3a, 605.3b, 704.3, 704.5a: damage from a mana ability is an effect: the cast finishes,
    // then the player loses
    @Test fun lethalDamageFromAManaAbilityCountsAndTheCastFinishes() = scenario {
        alice.life = 1
        alice.battlefield(painLand)
        alice.hand(spark)
        assertTrue(spark in casts(alice))
        castByAutotap(spark)
        assertEquals(0, state.player(alice.id).life)
        assertTrue(state.stack.isNotEmpty(), "the cast is on the Stack")
    }

    // CR 119.4: paid life you don't have doesn't count
    @Test fun paidLifeYouDoNotHaveDoesNotCount() = scenario {
        alice.life = 0
        alice.battlefield(lifeStone)
        alice.hand(colorless)
        assertFalse(colorless in casts(alice))
    }

    @Test fun paidLifeYouHaveCounts() = scenario {
        alice.life = 2
        alice.battlefield(lifeStone)
        alice.hand(colorless)
        assertTrue(colorless in casts(alice))
        castByAutotap(colorless)
        assertEquals(0, alice.life)
    }

    // CR 605.3a: rituals aren't mana abilities: they can't be used during a cast, and the card glows once they resolve
    @Test fun aRitualDoesNotCount() = scenario {
        alice.battlefield("Swamp")
        alice.hand(ritual, blackFour)
        assertFalse(blackFour in casts(alice))
        assertTrue(ritual in casts(alice))
    }

    // Castability §1.2: floated mana counts and is spent first; the check doesn't look for "tap this first"
    @Test fun floatedManaCountsAndIsSpentFirst() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(spark)
        perform(Input.Activate(alice.id, card("Mountain", 0), Engine.view(state)[card("Mountain", 0)]!!.characteristics!!.abilities.first().origin))
        assertEquals(1, state.player(alice.id).manaPool.size)
        perform(Input.Cast(alice.id, card(spark)))
        val payment = decision<Decision.ManaPayment>()
        assertEquals(listOf<ManaUse>(ManaUse.Pool(0)), payment.suggestion)
        answer(Answer.ManaPayment(payment.suggestion))
        assertFalse(state.objOrThrow(card("Mountain", 1)).tapped, "the other land stays")
    }

    // Autotap's order (owner, §4): sources with no side effects first, damage only when needed
    @Test fun autotapPrefersDamageFreeSources() = scenario {
        alice.battlefield(painLand)
        alice.battlefield("Mountain")
        alice.hand(spark)
        castByAutotap(spark)
        assertFalse(state.objOrThrow(card(painLand)).tapped)
        assertEquals(20, alice.life)
    }

    @Test fun autotapUsesThePainLandWhenNeeded() = scenario {
        alice.battlefield(painLand)
        alice.battlefield("Forest")
        val two = Cards.invent("Cast Red Two", "{1}{R}", "Sorcery", "Draw a card.")
        alice.hand(two)
        castByAutotap(two)
        assertEquals(19, alice.life)
    }

    // Owner, §4: a lethal source last: only when it is the only way
    @Test fun autotapAvoidsALethalSourceWhileAnotherWayExists() = scenario {
        alice.life = 1
        alice.battlefield(painLand)
        alice.battlefield(bear)
        alice.battlefield(altar)
        alice.hand(spark)
        castByAutotap(spark)
        assertEquals(1, alice.life)
        assertFalse(state.objOrThrow(card(painLand)).tapped)
    }

    // ---- Triggered mana of a colour chosen as it resolves (CR 605.1b, 605.3b, 605.4a)

    private val fertile = Cards.invent("Cast Fertile", "{0}", "Enchantment — Aura", "Enchant land\nWhenever enchanted land is tapped for mana, its controller adds an additional one mana of any color.")
    private val blueGreen = Cards.invent("Cast Blue Green", "{U}{G}", "Sorcery", "Draw a card.")
    private val whiteGreen = Cards.invent("Cast White Green", "{W}{G}", "Sorcery", "Draw a card.")
    private val redBlue = Cards.invent("Cast Red Blue", "{R}{U}", "Sorcery", "Draw a card.")

    // CR 605.1b, 106.1: one Forest with an any-colour bonus pays {U}{G} and {W}{G}, by Autotap, in a cast
    @Test fun aBonusOfAnyColourCountsAndPays() = scenario {
        alice.battlefield("Forest", fertile)
        attach(fertile, "Forest")
        alice.hand(blueGreen, whiteGreen, redBlue)
        assertTrue(blueGreen in casts(alice))
        assertTrue(whiteGreen in casts(alice))
        assertFalse(redBlue in casts(alice), "the Forest makes {G}, the bonus one colour: {R}{U} has no way")
        castByAutotap(blueGreen)
        assertEquals(emptyList(), state.player(alice.id).manaPool, "both spent")
        assertEquals(1, state.stack.size, "the bonus never went on the Stack (CR 605.3b)")
    }

    // CR 605.1b, 605.3b, 605.4a: by hand: the colour is carried in the payment's use
    @Test fun aBonusOfAnyColourPaysByHand() = scenario {
        alice.battlefield("Forest", fertile)
        attach(fertile, "Forest")
        alice.hand(blueGreen)
        perform(Input.Cast(alice.id, card(blueGreen)))
        val payment = decision<Decision.ManaPayment>()
        answer(Answer.ManaPayment(listOf(payment.options.filterIsInstance<ManaUse.Ability>().first { it.source == card("Forest") && Color.Blue in it.triggered })))
        assertTrue(state.pending == null, "the cast finished")
    }

    // CR 605.4a: a mana ability activated on its own asks the colour as its trigger resolves, at once, not on the Stack
    @Test fun aBonusOfAnyColourAsksItsColourAtOnceOutsideAPayment() = scenario {
        alice.battlefield("Forest", fertile)
        attach(fertile, "Forest")
        val forest = Engine.options(state, alice.id).filterIsInstance<Input.Activate>().first { it.source == card("Forest") }
        perform(forest)
        answer(Answer.ColorChoice(Color.Blue))
        assertEquals(listOf(Color.Green, Color.Blue), state.player(alice.id).manaPool.map { it.color })
        assertTrue(state.stack.isEmpty(), "CR 605.3b: no Stack")
    }

    // CR 605.4a: a bonus of one chosen colour asks nothing and counts as that colour
    @Test fun aBonusOfTheChosenColourCounts() = scenario {
        val bloom = Cards.invent("Cast Bloom", "{0}", "Enchantment — Aura", "Enchant land\nAs this Aura enters, choose a color.\nWhenever enchanted land is tapped for mana, its controller adds an additional one mana of the chosen color.")
        alice.battlefield("Forest")
        alice.hand(bloom, blueGreen, whiteGreen)
        perform(Input.Cast(alice.id, card(bloom)))
        answer(Answer.Targets(listOf(target("Forest"))))
        allPass()
        if (pending is Decision.ChooseColor) answer(Answer.ColorChoice(Color.Blue))
        assertTrue(blueGreen in casts(alice))
        assertFalse(whiteGreen in casts(alice), "the bonus is blue")
        castByAutotap(blueGreen)
    }

    // ---- Damage that may not come doesn't deny (CR 615, 616; deny only with proof)

    private val shieldAll = Cards.invent("Cast Shield", "{0}", "Enchantment", "Prevent all damage that would be dealt to you.")

    // CR 615, 119.4: all damage to you prevented: a pain land's damage doesn't stand in the way of paid life
    @Test fun preventedDamageDoesNotDenyPaidLife() = scenario {
        alice.life = 2
        alice.battlefield(shieldAll)
        alice.battlefield(painLand)
        alice.hand(payTwo)
        assertTrue(payTwo in casts(alice))
    }

    // CR 615.7: a shield made by an effect on the player counts too, as it stands on the state as an effect
    @Test fun aPreventionShieldFromAnEffectDoesNotDenyEither() = scenario {
        val fog = Cards.invent("Cast Little Fog", "{0}", "Instant", "Prevent the next 3 damage that would be dealt to you this turn.")
        alice.life = 2
        alice.battlefield(painLand)
        alice.hand(fog, payTwo)
        assertFalse(payTwo in casts(alice), "without the shield, proof")
        perform(Input.Cast(alice.id, card(fog)))
        allPass()
        assertTrue(payTwo in casts(alice), "with it, no proof")
    }

    // ---- The cast's other costs (CR 601.2g before 601.2h)

    private val sacLand = Cards.invent("Cast Land Eater", "{G}", "Sorcery", "As an additional cost to cast this spell, sacrifice a land.\nDraw a card.")
    private val tapCreature = Cards.invent("Cast Tap Pact", "{G}", "Sorcery", "As an additional cost to cast this spell, tap an untapped creature you control.\nDraw a card.")
    private val payTwo = Cards.invent("Cast Blood Pact", "{R}", "Sorcery", "As an additional cost to cast this spell, pay 2 life.\nDraw a card.")
    private val sacCreature = Cards.invent("Cast Offering", "{R}", "Sorcery", "As an additional cost to cast this spell, sacrifice a creature.\nDraw a card.")

    // CR 601.2g before 601.2h: one Forest pays "{G}, sacrifice a land"
    @Test fun aLandTappedForManaIsThenSacrificedAsTheCost() = scenario {
        alice.battlefield("Forest")
        alice.hand(sacLand)
        assertTrue(sacLand in casts(alice))
        perform(Input.Cast(alice.id, card(sacLand)))
        // Its one option is taken
        val payment = decision<Decision.ManaPayment>()
        assertTrue(payment.suggestion.isNotEmpty())
        answer(Answer.ManaPayment(payment.suggestion))
        assertTrue(state.player(alice.id).graveyard.any { nameOf(state.objOrThrow(it)) == "Forest" })
    }

    // CR 601.2h: a creature needed for "tap an untapped creature" can't also tap for mana
    @Test fun aCreatureTappedForTheCostCannotAlsoTapForMana() = scenario {
        alice.battlefield(elf)
        alice.hand(tapCreature)
        assertFalse(tapCreature in casts(alice), "the Elf is the only creature and the only mana")
    }

    @Test fun anotherCreatureCanBeTappedForTheCostAndAutotapAvoidsIt() = scenario {
        alice.battlefield(elf)
        alice.battlefield(bear)
        alice.hand(tapCreature)
        assertTrue(tapCreature in casts(alice))
        perform(Input.Cast(alice.id, card(tapCreature)))
        answer(Answer.Objects(listOf(card(bear))))
        val payment = decision<Decision.ManaPayment>()
        assertEquals(listOf(card(elf)), payment.suggestion.map { (it as ManaUse.Ability).source })
        assertTrue(payment.options.none { (it as? ManaUse.Ability)?.source == card(bear) })
        answer(Answer.ManaPayment(payment.suggestion))
    }

    // CR 601.2g, 601.2h: a pain land's damage comes before a paid-life cost: at 2 life it can't be combined with "pay 2 life"
    @Test fun aPainLandCannotBeCombinedWithPaidLifeItLeavesTooLittleFor() = scenario {
        alice.life = 2
        alice.battlefield(painLand)
        alice.hand(payTwo)
        assertFalse(payTwo in casts(alice))
    }

    @Test fun aPainLandCanBeCombinedWithPaidLifeWithEnough() = scenario {
        alice.life = 3
        alice.battlefield(painLand)
        alice.hand(payTwo)
        assertTrue(payTwo in casts(alice))
        castByAutotap(payTwo)
        assertEquals(0, alice.life)
    }

    // CR 601.2g, 601.2h: a creature sacrificed for mana can't also be sacrificed for the cost
    @Test fun aCreatureSacrificedForManaCannotAlsoBeSacrificedForTheCost() = scenario {
        alice.battlefield(altar)
        alice.battlefield(bear)
        alice.hand(sacCreature)
        assertFalse(sacCreature in casts(alice))
    }

    @Test fun twoCreaturesPayTheAltarAndTheCost() = scenario {
        alice.battlefield(altar)
        alice.battlefield(bear)
        alice.battlefield(ox)
        alice.hand(sacCreature)
        assertTrue(sacCreature in casts(alice))
        perform(Input.Cast(alice.id, card(sacCreature)))
        answer(Answer.Objects(listOf(card(bear))))
        val payment = decision<Decision.ManaPayment>()
        answer(Answer.ManaPayment(payment.suggestion))
        assertEquals(2, state.player(alice.id).graveyard.size)
    }

    // CR 601.2g before 601.2h: a mana ability can't sacrifice the creature the cost will tap: Autotap takes the other, the payment is accepted
    @Test fun aCreatureTheCostTapsIsNotSacrificedForMana() = scenario {
        val pact = Cards.invent("Cast One Tap", "{1}", "Sorcery", "As an additional cost to cast this spell, tap an untapped creature you control.\nDraw a card.")
        alice.battlefield(altar)
        alice.battlefield(bear)
        alice.battlefield(ox)
        alice.hand(pact)
        perform(Input.Cast(alice.id, card(pact)))
        answer(Answer.Objects(listOf(card(bear))))
        val payment = decision<Decision.ManaPayment>()
        assertTrue(payment.options.filterIsInstance<ManaUse.Ability>().none { use -> use.answers.any { it == Answer.Objects(listOf(card(bear))) } }, "the Bear isn't offered")
        answer(Answer.ManaPayment(payment.suggestion))
        assertTrue(state.pending == null, "the suggestion pays")
        assertTrue(state.objOrThrow(card(bear)).tapped)
        assertTrue(state.player(alice.id).graveyard.any { nameOf(state.objOrThrow(it)) == ox }, "the Ox went")
    }

    // CR 601.2g before 601.2h: the only creature can't both tap for the cost and go for the mana: proof, so not listed
    @Test fun theOnlyCreatureCannotBothTapAndBeSacrificed() = scenario {
        val pact = Cards.invent("Cast One Tap", "{1}", "Sorcery", "As an additional cost to cast this spell, tap an untapped creature you control.\nDraw a card.")
        alice.battlefield(altar)
        alice.battlefield(bear)
        alice.hand(pact)
        assertFalse(pact in casts(alice))
    }

    // CR 601.2c, 601.2h (spec §3): a cost's choice of objects is narrowed by the payment: the Elf, the only mana, can't be tapped for the cost
    @Test fun aCostsChoiceOfObjectsIsNarrowedByThePayment() = scenario {
        alice.battlefield(elf)
        alice.battlefield(bear)
        alice.hand(tapCreature)
        assertTrue(tapCreature in casts(alice))
        perform(Input.Cast(alice.id, card(tapCreature)))
        val selection = CastScreen.selection(state, emptyList())
        assertEquals(listOf(TargetRef.Object(card(bear))), selection.candidates, "only the Bear leaves mana")
        assertEquals(listOf(TargetRef.Object(card(elf))), selection.unpayable, "the Elf could be tapped, were the mana there")
        assertFalse(CastScreen.selection(state, listOf(TargetRef.Object(card(elf)))).done, "Done only on what can be paid")
        assertTrue(CastScreen.selection(state, listOf(TargetRef.Object(card(bear)))).done)
        assertFalse(CastScreen.finishableWith(state, Answer.Objects(listOf(card(elf)))))
    }

    // Deny only with proof (CR 205.3m, 701.4a): creature types are looked at through a sample of those in the game: the ninth, the only one with two
    // creatures to behold, is past it: a sample that fails isn't proof
    @Test fun aSampleOfCreatureTypesThatFailsIsNotProof() = scenario {
        val base = Cards.definition(Cards.invent("Cast Beholding Base", "{0}", "Sorcery", "Draw a card.")).faces.single()
        val ofType = arcanum.api.ObjectFilter.And(listOf(arcanum.api.ObjectFilter.Type(arcanum.api.CardType.Creature), arcanum.api.ObjectFilter.Sub(arcanum.api.SubtypeRef.Chosen("type"))))
        val cost = arcanum.api.Cost(listOf(arcanum.api.CostPart.Choose(arcanum.api.Choice.CreatureType, bind = "type"),
            arcanum.api.CostPart.Action(arcanum.api.KeywordAction.Behold(ofType, Value.Fixed(2)), bind = "beheld")))
        val additional = Ability.Static(listOf(Mechanic.AdditionalCost(cost = cost)), arcanum.api.Affected.Objects(Objects.Self))
        val beholding = Cards.define("Cast Beholding", CardDefinition(arcanum.api.Layout.Normal, listOf(base.copy(name = "Cast Beholding", abilities = base.abilities + additional))))
        listOf("Ape", "Bat", "Cat", "Dog", "Elk", "Fox", "Goat", "Hawk").forEach { alice.battlefield(Cards.invent("Cast Lone $it", "{0}", "Creature — $it", "", "1/1")) }
        val zombie = Cards.invent("Cast Zombie", "{0}", "Creature — Zombie", "", "1/1")
        alice.battlefield(zombie, zombie)
        alice.hand(beholding)
        assertTrue(beholding in casts(alice))
    }

    // Deny only with proof: the ways to pay an ability's own mana are tried up to a limit: a search that reached it says so
    @Test fun aLimitOnTheWaysToPayOwnManaIsNotProof() = scenario {
        val kinds = listOf(Color.White, Color.Blue, Color.Black, Color.Red, Color.Green, null)
        val payers = kinds.flatMap { c -> List(3) { arcanum.engine.mana.Mana.Payer(setOf(c), false, ManaUse.Life(-1)) } }
        var stopped = false
        arcanum.engine.mana.Mana.assignments(arcanum.engine.mana.Mana.needs(ManaCost.parse("{3}")!!), payers, stopped = { stopped = true })
        assertTrue(stopped)
    }

    /** "Creature spells with mana value 6 or greater cost {2} less" (or [filter] of the spell). */
    private fun drover(name: String, filter: arcanum.api.ObjectFilter = arcanum.api.ObjectFilter.ManaValue(arcanum.api.Comparison.AtLeast, Value.Fixed(6))): String {
        val face = Cards.definition(Cards.invent("$name Base", "{0}", "Enchantment", "Creature spells you cast cost {2} less to cast.")).faces.single()
        val static = face.abilities.single() as Ability.Static
        val m = static.mechanics.single() as Mechanic.CostChange
        return Cards.define(name, CardDefinition(arcanum.api.Layout.Normal, listOf(face.copy(name = name,
            abilities = listOf(static.copy(mechanics = listOf(m.copy(what = arcanum.api.ObjectFilter.And(listOf(m.what, filter))))))))))
    }

    // CR 202.3e, 601.2f: a reducer starts to apply as X grows: X = 0 costs {4}, X = 2 has mana value 6 and costs {2}: three Forests pay it, and the card
    // isn't left out for what X = 0 costs
    @Test fun aReducerThatStartsToApplyWithXIsLookedThrough() = scenario {
        val giant = Cards.invent("Cast X Giant", "{X}{4}", "Creature — Giant", "", "4/4")
        val reducer = drover("Cast Drover")
        alice.battlefield(reducer, reducer)
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(giant)
        assertTrue(giant in casts(alice))
        perform(Input.Cast(alice.id, card(giant)))
        assertFalse(CastScreen.finishableWith(state, Answer.Number(0)), "{4}")
        assertFalse(CastScreen.finishableWith(state, Answer.Number(1)), "{5}: mana value 5")
        assertTrue(CastScreen.finishableWith(state, Answer.Number(2)), "mana value 6: {2}")
        assertEquals(Answer.Number(2), Engine.options(state, alice.id).filterIsInstance<Input.Answer>().first().answer, "the least that works")
    }

    // Deny only with proof, CR 601.2f: a reducer whose filter has a term not known to be fixed before the choices may come to apply: the look goes on to the
    // leaf, and only there is it refused. One no choice can make apply doesn't: these are for creature spells, which a sorcery isn't, kicked or not
    @Test fun aReducerWithAnUnknownTermIsNotSkippedByTheBound() = scenario {
        val spell = Cards.invent("Cast Unknown Term Bear", "{3}", "Creature — Bear", "Kicker {1}", "2/2")
        val sorcery = Cards.invent("Cast Unknown Term Spell", "{3}", "Sorcery", "Kicker {1}\nExile target creature.")
        val reducer = drover("Cast Paid Drover", arcanum.api.ObjectFilter.WasPaid(arcanum.api.Keyword.Kicker.Kind, 1))
        val many = drover("Cast Fixed Drover", arcanum.api.ObjectFilter.Type(arcanum.api.CardType.Artifact))
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.battlefield(reducer, many)
        bob.battlefield(bear)
        alice.hand(spell, sorcery)
        fun mostFall(name: String): String {
            perform(Input.Cast(alice.id, card(name)))
            val plan = Plan(state, state.pending!!.continuation as arcanum.engine.decision.Continuation.Announcing)
            return plan.mostFall.toString().also { perform(Input.Cancel(alice.id)) }
        }
        assertEquals("{2}", mostFall(spell), "the unknown term counts, the fixed one that doesn't match doesn't")
        assertEquals(ManaCost(emptyList()).toString(), mostFall(sorcery), "no creature spell")
    }

    // STK-024: five sources of any colour pay {W}{U}{B}{R}{G} by the engine's search, whatever a first look at the combinations found
    @Test fun fiveAnyColourSourcesPayFiveColours() = scenario {
        val five = Cards.invent("Cast Five Colours", "{W}{U}{B}{R}{G}", "Sorcery", "Draw a card.")
        val prismA = Cards.invent("Cast Prism A", "{0}", "Artifact", "{T}: Add one mana of any color.")
        val prismB = Cards.invent("Cast Prism B", "{0}", "Artifact", "{T}: Add one mana of any color.")
        val prismC = Cards.invent("Cast Prism C", "{0}", "Artifact", "{T}: Add one mana of any color.")
        val prismD = Cards.invent("Cast Prism D", "{0}", "Artifact", "{T}: Add one mana of any color.")
        val prismE = Cards.invent("Cast Prism E", "{0}", "Artifact", "{T}: Add one mana of any color.")
        alice.battlefield(prismA, prismB, prismC, prismD, prismE)
        alice.hand(five)
        perform(Input.Cast(alice.id, card(five)))
        val payment = decision<Decision.ManaPayment>()
        val one = listOf(prismA, prismB, prismC, prismD, prismE).map { p -> payment.options.first { it.isOf(card(p)) } }
        val filled = CastScreen.fillPayment(state, one, emptyList())
        assertEquals(5, filled.size)
        answer(Answer.ManaPayment(filled))
        assertTrue(state.pending == null)
    }

    // ---- During resolution (CR 605.3a, 608.2g): "counter unless you pay"

    private val tax = Cards.invent("Cast Mana Tax", "{1}{U}", "Instant", "Counter target spell unless its controller pays {1}.")

    @Test fun aPaymentDuringResolutionTakesEveryManaKind() = scenario {
        alice.battlefield(painLand)
        alice.battlefield("Island", "Island")
        alice.battlefield(tomb)
        alice.hand(spark)
        bob.battlefield("Island", "Island")
        bob.hand(tax)
        perform(Input.Cast(alice.id, card(spark)))
        answer(Answer.ManaPayment(listOf(decision<Decision.ManaPayment>().options.filterIsInstance<ManaUse.Ability>().first { it.source == card(painLand) && it.color == Color.Red })))
        passPriority()
        perform(Input.Cast(bob.id, card(tax)))
        answer(Answer.Targets(listOf(TargetRef.Object(state.stack.first()))))
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        allPass()
        // "Unless pays": yes, and the Ancient Tomb style land pays with damage
        val may = decision<Decision.May>()
        assertTrue(may.payable)
        answer(Answer.YesNo(true))
        val payment = decision<Decision.ManaPayment>()
        val tombUse = payment.options.filterIsInstance<ManaUse.Ability>().first { it.source == card(tomb) }
        answer(Answer.ManaPayment(listOf(tombUse)))
        assertEquals(17, alice.life)
        assertEquals(1, state.player(alice.id).manaPool.size, "mana left over goes to the pool")
    }

    /** Alice's Spark on the Stack, Bob's "unless pays {1}" resolving, Alice said yes: the payment is open. */
    private fun Scenario.taxedPayment(): Decision.ManaPayment {
        alice.hand(spark)
        alice.battlefield("Mountain")
        bob.battlefield("Island", "Island")
        bob.hand(tax)
        perform(Input.Cast(alice.id, card(spark)))
        answer(Answer.ManaPayment(listOf(decision<Decision.ManaPayment>().options.filterIsInstance<ManaUse.Ability>().first { it.source == card("Mountain") })))
        passPriority()
        perform(Input.Cast(bob.id, card(tax)))
        answer(Answer.Targets(listOf(TargetRef.Object(state.stack.first()))))
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        allPass()
        val may = decision<Decision.May>()
        assertTrue(may.payable, "the tax can be paid: $may")
        answer(Answer.YesNo(true))
        return decision<Decision.ManaPayment>()
    }

    private fun ManaUse.isOf(id: arcanum.engine.state.ObjectId) = (this as? ManaUse.Ability)?.source == id

    private val scrapImp = Cards.invent("Cast Scrap Imp", "{1}{B}", "Creature — Imp", "Discard a card: Add {B}.", "1/1")
    private val keepsake = Cards.invent("Cast Bitter Keepsake", "{2}{U}", "Sorcery",
        "Draw a card.\nWhen a spell or ability an opponent controls causes you to discard this card, that player loses 5 life.")

    // CR 605.3a, 118.12, 603.2: the mana ability Alice activates to pay what Bob's spell asks is her own doing: his spell doesn't cause the discard it costs
    @Test fun whatAManaAbilityCostsIsntCausedByWhatResolves() = scenario {
        alice.battlefield(scrapImp)
        alice.hand(keepsake)
        val payment = taxedPayment()
        answer(Answer.ManaPayment(listOf(payment.options.first { it.isOf(card(scrapImp)) })))
        assertEquals(1, state.stack.size, "her Spark alone: nothing triggered")
        expect {
            alice.graveyard has keepsake
            bob.life shouldBe 20
        }
    }

    // CR 605.3a: every payment works this way (each kind by Autotap and by hand, while a spell resolves)
    @Test fun aLandRemovingACounterPaysDuringResolution() = scenario {
        alice.battlefield(counterLand, counters = listOf(CounterKind.Named("charge") to 1))
        val payment = taxedPayment()
        assertTrue(payment.suggestion.any { it.isOf(card(counterLand)) })
        answer(Answer.ManaPayment(payment.suggestion))
        assertEquals(0, state.objOrThrow(card(counterLand)).counters(CounterKind.Named("charge")))
    }

    @Test fun anAltarPaysDuringResolution() = scenario {
        alice.battlefield(altar)
        alice.battlefield(bear)
        val payment = taxedPayment()
        answer(Answer.ManaPayment(listOf(payment.options.first { it.isOf(card(altar)) })))
        assertTrue(state.player(alice.id).graveyard.any { nameOf(state.objOrThrow(it)) == bear })
    }

    @Test fun aSignetChainPaysDuringResolutionWhicheverWayItIsPicked() = scenario {
        alice.battlefield("Plains")
        alice.battlefield(signet)
        val payment = taxedPayment()
        answer(Answer.ManaPayment(listOf(payment.options.first { it.isOf(card(signet)) }, payment.options.first { it.isOf(card("Plains")) })))
        assertEquals(1, state.player(alice.id).manaPool.size, "one of the Signet's two left over")
    }

    @Test fun aFilterLandPaysDuringResolution() = scenario {
        alice.battlefield("Island")
        alice.battlefield(filterLand)
        val payment = taxedPayment()
        answer(Answer.ManaPayment(listOf(payment.options.first { it.isOf(card(filterLand)) }, payment.options.first { it.isOf(card("Island")) })))
        assertEquals(1, state.player(alice.id).manaPool.size)
    }

    @Test fun aColourChoicePaysDuringResolution() = scenario {
        alice.battlefield(prism)
        val payment = taxedPayment()
        assertTrue(payment.suggestion.any { it.isOf(card(prism)) })
        answer(Answer.ManaPayment(payment.suggestion))
    }

    @Test fun triggeredManaPaysDuringResolution() = scenario {
        alice.battlefield("Swamp")
        alice.battlefield(swampBoost)
        val payment = taxedPayment()
        answer(Answer.ManaPayment(payment.suggestion))
        assertEquals(1, state.player(alice.id).manaPool.size, "the additional {B} left over")
    }

    @Test fun lethalDamagePaysDuringResolution() = scenario {
        alice.life = 1
        alice.battlefield(tomb)
        val payment = taxedPayment()
        answer(Answer.ManaPayment(payment.suggestion))
        assertTrue(state.player(alice.id).life <= 0, "it pays; the game ends once priority would next come (CR 704.3)")
    }

    // ---- Selections (§3): candidates legal given what is picked; a cost falling with more targets

    private val fallsPerTarget: String = spellWith("Cast Many Targets", "{5}",
        CostChange.Less(ManaCost.parse("{1}")!!, Value.Count(Objects.Target("creatures"))))

    /** "Destroy any number of target creatures" that costs [change]; [apart]: "controlled by different players". */
    private fun spellWith(name: String, cost: String, change: CostChange, apart: Boolean = false): String {
        val base = Cards.definition(Cards.invent("$name Base", cost, "Sorcery", "Draw a card.")).faces.single()
        val slot = arcanum.api.TargetSlot("creatures", arcanum.api.TargetKind.Objects(arcanum.api.ObjectFilter.Type(arcanum.api.CardType.Creature)), Value.Fixed(0), null,
            distinct = SharedQuality.Controller.takeIf { apart })
        val fixed = Ability.Spell(Instructions(targets = listOf(slot), steps = listOf(Step.Do(Effect.Destroy(Objects.Target("creatures"))))), text = "Destroy any number of target creatures.")
        val cheaper = Ability.Static(listOf(Mechanic.CostChange(arcanum.api.ObjectFilter.Is(Objects.Self), change)), arcanum.api.Affected.Objects(Objects.Self), text = "cost")
        return Cards.define(name, CardDefinition(arcanum.api.Layout.Normal, listOf(base.copy(name = name, abilities = listOf(cheaper, fixed)))))
    }

    private fun Scenario.targetNames(refs: List<TargetRef>) = refs.map { nameOf(state.objOrThrow((it as TargetRef.Object).id)).toString() }.sorted()

    private fun Scenario.selectable(vararg picked: String) =
        CastScreen.selection(state, picked.map { TargetRef.Object(card(it)) })

    // CR 601.2f: {5}, {1} less per target, 3 lands: one target {4} doesn't pay, two {3} do
    @Test fun aCostFallingWithMoreTargetsIsCastableAndOnlyAPairFinishes() = scenario {
        alice.battlefield("Plains", "Plains", "Plains")
        alice.hand(fallsPerTarget)
        bob.battlefield(bear)
        bob.battlefield(ox)
        assertTrue(fallsPerTarget in casts(alice))
        perform(Input.Cast(alice.id, card(fallsPerTarget)))
        val first = selectable()
        assertEquals(listOf(bear, ox).sorted(), targetNames(first.candidates), "each works as part of a pair")
        assertFalse(first.done)
        val one = selectable(bear)
        assertFalse(one.done, "one target costs {4}")
        assertTrue(ox in targetNames(one.candidates))
        assertTrue(selectable(bear, ox).done, "two targets cost {3}")
        answer(Answer.Targets(listOf(target(bear), target(ox))))
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        assertTrue(state.pending == null)
    }

    // Owner's example: {B}{B} for each creature type on the selected cards, 6 Swamps (a value over the targets, each read)
    private val threeTypes = Cards.invent("Cast Triple Beast", "{2}", "Creature — Elf Bear Ox", "", "1/1")
    private val fourTypes = Cards.invent("Cast Quad Beast", "{2}", "Creature — Elf Bear Ox Human", "", "1/1")
    private val twoA = Cards.invent("Cast Two A", "{2}", "Creature — Elf Bear", "", "1/1")
    private val twoB = Cards.invent("Cast Two B", "{2}", "Creature — Ox Human", "", "1/1")
    private val twoSame = Cards.invent("Cast Two Same", "{2}", "Creature — Elf Bear", "", "1/1")
    private val oneA = Cards.invent("Cast One A", "{2}", "Creature — Goat", "", "1/1")
    private val oneB = Cards.invent("Cast One B", "{2}", "Creature — Rat", "", "1/1")

    /** Reading one: every type of every selected card counts (a type on two cards twice). */
    private val perCard: String = spellWith("Cast Type Toll Per Card", "{0}",
        CostChange.More(ManaCost.parse("{B}{B}")!!, Value.Of(NumericProperty.CreatureTypes, Objects.Target("creatures"), Combine.Total)))

    /** Reading two: each creature type among the selected cards counts once. */
    private val distinctTypes: String = spellWith("Cast Type Toll Distinct", "{0}",
        CostChange.More(ManaCost.parse("{B}{B}")!!, Value.CountDistinct(Objects.Target("creatures"), SharedQuality.CreatureType)))

    @Test fun theOwnersExampleNarrowsTheCandidatesAsTheyArePicked() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(perCard)
        bob.battlefield(fourTypes)
        bob.battlefield(twoA)
        bob.battlefield(twoB)
        bob.battlefield(oneA)
        bob.battlefield(oneB)
        assertTrue(perCard in casts(alice))
        perform(Input.Cast(alice.id, card(perCard)))
        val start = selectable()
        assertFalse(fourTypes in targetNames(start.candidates), "4 types cost {B}{B}x4: 8 mana")
        assertEquals(listOf(fourTypes), targetNames(start.unpayable), "a legal target that costs too much")
        assertTrue(twoA in targetNames(start.candidates))
        val withTwo = selectable(twoA)
        assertTrue(withTwo.done)
        assertFalse(twoB in targetNames(withTwo.candidates), "two more types: 8 mana")
        assertTrue(oneA in targetNames(withTwo.candidates))
        assertTrue(selectable(twoA, oneA).done)
        // Unselecting opens them again
        assertTrue(twoB in targetNames(selectable().candidates))
    }

    // CR 601.2c, 601.2f (push review 2026-12-24), with three players: a legal target left out only for what it would cost is told apart: with
    // two Mountains the spell can exile Bob's tapped creature, Carol's untapped one costs {2} more
    @Test fun aLegalTargetThatCostsTooMuchIsToldApart() = scenario(players = 3) {
        val spell = Cards.invent("Cast Cheap On Tapped", "{3}{R}", "Sorcery",
            "This spell costs {2} less to cast if it targets a tapped creature.\nExile target creature.")
        alice.battlefield("Mountain", "Mountain")
        alice.hand(spell)
        bob.battlefield(bear, tapped = true)
        carol.battlefield(ox)
        perform(Input.Cast(alice.id, card(spell)))
        val selection = selectable()
        assertEquals(listOf(bear), targetNames(selection.candidates))
        assertEquals(listOf(ox), targetNames(selection.unpayable))
    }

    // CR 601.2c, 601.2f: a creature the targets picked so far rule out isn't legal at all, so its cost isn't what leaves it out; one that
    // is legal beside them, only too dear, is told apart
    @Test fun aTargetTheOthersRuleOutIsNotOneThatCostsTooMuch() = scenario(players = 3) {
        val toll = spellWith("Cast Type Toll Apart", "{0}",
            CostChange.More(ManaCost.parse("{B}{B}")!!, Value.Of(NumericProperty.CreatureTypes, Objects.Target("creatures"), Combine.Total)), apart = true)
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(toll)
        bob.battlefield(oneA)
        bob.battlefield(bear)
        carol.battlefield(oneB)
        carol.battlefield(twoA)
        perform(Input.Cast(alice.id, card(toll)))
        val withGoat = selectable(oneA)
        assertEquals(listOf(oneA, oneB).sorted(), targetNames(withGoat.candidates))
        assertEquals(listOf(twoA), targetNames(withGoat.unpayable), "three types cost 6 mana; the Bear is Bob's too, no legal target beside his Goat")
    }

    // The other reading: two creatures sharing their types count their types once, per-card twice
    @Test fun twoCreaturesSharingTheirTypesDependOnHowTheCardCountsThem() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(perCard, distinctTypes)
        bob.battlefield(twoA)
        bob.battlefield(twoSame)
        perform(Input.Cast(alice.id, card(perCard)))
        assertFalse(twoSame in targetNames(selectable(twoA).candidates), "counted per card: 8 mana")
        assertFalse(selectable(twoA, twoSame).done)
        perform(Input.Cancel(alice.id))
        perform(Input.Cast(alice.id, card(distinctTypes)))
        assertTrue(twoSame in targetNames(selectable(twoA).candidates), "the same two types: 4 mana")
        assertTrue(selectable(twoA, twoSame).done)
    }

    // ---- What a card shows (§2)

    private val banish = Cards.invent("Cast Banishing", "{4}{W}", "Sorcery",
        "This spell costs {2} less to cast if it targets a tapped creature.\nExile target creature.")
    private val plain = Cards.invent("Cast Plain Banish", "{2}{W}", "Sorcery", "Exile target creature.")

    @Test fun aSpellWithSeveralCostsSaysTheSmallestAndThatThereAreMore() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(banish)
        bob.battlefield(bear)
        bob.battlefield(ox, tapped = true)
        perform(Input.Cast(alice.id, card(banish)))
        val costs = CastScreen.castCosts(state)
        assertEquals("{2}{W}", costs.least.toString(), "the tapped one's, though the untapped is listed first")
        assertTrue(costs.several)
        assertTrue(costs.castable)
        assertEquals(3, costs.suggestion.size, "Autotap's sources for the minimum only")
    }

    @Test fun aSpellWithOneCostSaysJustThat() = scenario {
        alice.battlefield("Plains", "Plains", "Plains")
        alice.hand(plain)
        bob.battlefield(bear)
        perform(Input.Cast(alice.id, card(plain)))
        val costs = CastScreen.castCosts(state)
        assertEquals("{2}{W}", costs.least.toString())
        assertFalse(costs.several)
    }

    // ---- Partial override (§4)

    @Test fun apickedSourceStaysAndAutotapFillsTheRest() = scenario {
        alice.battlefield("Plains", "Plains", "Mountain")
        val two = Cards.invent("Cast Any Two", "{2}", "Sorcery", "Draw a card.")
        alice.hand(two)
        perform(Input.Cast(alice.id, card(two)))
        val payment = decision<Decision.ManaPayment>()
        val mountain = payment.options.first { (it as? ManaUse.Ability)?.source == card("Mountain") }
        val filled = CastScreen.fillPayment(state, listOf(mountain), emptyList())
        assertEquals(2, filled.size)
        assertTrue(mountain in filled)
    }

    // CR 106.1, 601.2g: a source pinned exactly pays with the colour chosen for it; the rest is filled around that colour, and
    // nothing is found when the rest can't be paid with it
    @Test fun aSourcePinnedExactlyKeepsItsColour() = scenario {
        val dual = Cards.invent("Cast Glacier Ford", null, "Land", "{T}: Add {W} or {U}.")
        alice.battlefield(dual)
        alice.battlefield("Plains", "Island")
        val both = Cards.invent("Cast White Blue", "{W}{U}", "Sorcery", "Draw a card.")
        alice.hand(both)
        perform(Input.Cast(alice.id, card(both)))
        val payment = decision<Decision.ManaPayment>()
        fun ford(color: Color) = payment.options.filterIsInstance<ManaUse.Ability>().first { it.source == card(dual) && it.color == color }
        val island = payment.options.first { (it as? ManaUse.Ability)?.source == card("Island") }
        val plains = payment.options.first { (it as? ManaUse.Ability)?.source == card("Plains") }
        val blue = CastScreen.fillPayment(state, emptyList(), emptyList(), exact = listOf(ford(Color.Blue)))
        assertEquals(setOf(ford(Color.Blue), plains), blue.toSet())
        val white = CastScreen.fillPayment(state, emptyList(), emptyList(), exact = listOf(ford(Color.White)))
        assertEquals(setOf(ford(Color.White), island), white.toSet())
        assertTrue(CastScreen.fillPayment(state, emptyList(), listOf(island), exact = listOf(ford(Color.White))).isEmpty(),
            "white from the ford leaves {U} unpaid without the Island")
        // Pinned by its source only, the colour is free: the payment is found with the Island taken out
        assertEquals(setOf(ford(Color.Blue), plains), CastScreen.fillPayment(state, listOf(ford(Color.White)), listOf(island)).toSet())
    }

    @Test fun aSourceTakenOutIsNotUsedAgain() = scenario {
        alice.battlefield("Plains", "Plains", "Mountain")
        val two = Cards.invent("Cast Any Two", "{2}", "Sorcery", "Draw a card.")
        alice.hand(two)
        perform(Input.Cast(alice.id, card(two)))
        val payment = decision<Decision.ManaPayment>()
        val plains = payment.options.filterIsInstance<ManaUse.Ability>().first { it.source == card("Plains", 0) }
        val filled = CastScreen.fillPayment(state, emptyList(), listOf(plains))
        assertEquals(2, filled.size)
        assertFalse(plains in filled)
        val mountain = payment.options.first { (it as? ManaUse.Ability)?.source == card("Mountain") }
        assertTrue(CastScreen.fillPayment(state, emptyList(), listOf(plains, mountain)).isEmpty(), "the rest can't be filled")
    }

    // A way exists but only by hand: an announced amount isn't searched, and doesn't deny
    @Test fun aSourceTheSearchCannotReadNeverDenies() = scenario {
        val xStone = Cards.invent("Cast X Stone", "{2}", "Artifact", "{X}, {T}: Add X mana of any one color.")
        alice.battlefield("Plains")
        alice.battlefield(xStone)
        alice.hand(blueOne)
        assertTrue(blueOne in casts(alice), "the Plains through the stone makes a blue")
        perform(Input.Cast(alice.id, card(blueOne)))
        val payment = decision<Decision.ManaPayment>()
        assertTrue(payment.suggestion.isEmpty(), "Autotap doesn't find it")
        val stone = payment.options.filterIsInstance<ManaUse.Ability>().first { it.source == card(xStone) && it.color == Color.Blue && it.answers.first() == Answer.Number(1) }
        val plains = payment.options.filterIsInstance<ManaUse.Ability>().first { it.source == card("Plains") }
        answer(Answer.ManaPayment(listOf(stone, plains)))
        assertNotNull(state.stack.firstOrNull(), "paid by hand")
    }

    private fun note(name: String, cost: String) = Cards.invent(name, cost, "Sorcery", "Draw a card.")

    /** An ability that costs mana itself and can be used again is used as often as it takes, and no card is offered that it can't pay. */
    // CR 601.2g, 605.3a
    @Test fun anAbilityThatCostsManaIsUsedAsOftenAsItTakes() {
        val filter = Cards.invent("Cast Any Filter", "{2}", "Artifact", "{G}: Add one mana of any color.")
        val twoWhite = note("Cast Two White", "{W}{W}")
        scenario {
            alice.battlefield("Forest", "Forest", filter)
            alice.hand(whiteBlue)
            assertTrue(whiteBlue in casts(alice))
            castByAutotap(whiteBlue)
        }
        scenario {
            alice.battlefield("Forest", "Island", filter)
            alice.hand(whiteBlue, twoWhite)
            assertTrue(whiteBlue in casts(alice))
            assertFalse(twoWhite in casts(alice), "only the Forest pays the filter")
        }
    }

    /** The same of one that costs more mana than it makes: the payment is found however much else there is to pay with, and what there isn't enough for isn't offered. */
    // CR 601.2g, 605.3a
    @Test fun anAbilityThatCostsMoreThanItMakesIsUsedAsOftenAsItTakes() {
        val filter = Cards.invent("Cast Dear Filter", "{2}", "Artifact", "{2}: Add one mana of any color.")
        val oneBlack = note("Cast One Black", "{1}{B}")
        val twoBlack = note("Cast Two Black", "{B}{B}")
        for (forests in 3..6) for (spell in listOf(oneBlack, twoBlack)) scenario {
            alice.battlefield(*Array(forests) { "Forest" }, filter)
            alice.hand(spell)
            // {1}{B} takes three mana, {B}{B} four
            val enough = spell == oneBlack || forests >= 4
            assertEquals(enough, spell in casts(alice), "$spell with $forests Forests")
            if (enough) castByAutotap(spell)
        }
    }

    /** One picked by hand that can be used again is, where the rest of the payment takes it. */
    // CR 605.3a
    @Test fun aSourcePickedByHandIsUsedAgainWhereTheRestTakesIt() = scenario {
        val filter = Cards.invent("Cast Any Filter", "{2}", "Artifact", "{G}: Add one mana of any color.")
        alice.battlefield("Forest", "Forest", filter)
        alice.hand(whiteBlue)
        perform(Input.Cast(alice.id, card(whiteBlue)))
        val white = decision<Decision.ManaPayment>().options.filterIsInstance<ManaUse.Ability>().first { it.source == card(filter) && it.color == Color.White }
        val filled = CastScreen.fillPayment(state, listOf(white), emptyList())
        assertEquals(2, filled.count { it.isOf(card(filter)) }, "for {W} and for {U}: $filled")
        assertEquals(4, filled.size)
        answer(Answer.ManaPayment(filled))
        assertTrue(state.pending == null)
    }

    /** Two sources that make the same mana aren't the same to a payment when something else can be done with only one of them. */
    // CR 601.2g, 605.3a
    @Test fun sourcesThatDifferInWhatElseTheyPayAreBothTried() {
        val greenBlue = note("Cast Green Blue", "{1}{G}{U}")
        val spire = Cards.invent("Cast Grim Spire", null, "Land", "{T}: Add {C}.\n{T}, Sacrifice a creature: Add one mana of any color.")
        val hollow = Cards.invent("Cast Drum Hollow", null, "Land", "{T}: Add {C}.\n{T}, Tap an untapped creature you control: Add one mana of any color.")
        val fourGreen = note("Cast Four And Green", "{4}{G}")
        val spent = Cards.invent("Cast Idol Tapped Out", "{2}", "Artifact", "{T}: Add {G}.\n{T}, Sacrifice this artifact: Add {C}{C}.")
        val broken = Cards.invent("Cast Idol Broken Up", "{2}", "Artifact", "{T}: Add {G}.\nSacrifice this artifact: Add {C}{C}.")
        val blueRed = note("Cast Blue Red", "{U}{R}")
        val vault = Cards.invent("Cast Slag Vault", null, "Artifact Land", "{T}: Add {R}.")
        val tinker = Cards.invent("Cast Coil Tinker", "{1}{U}", "Creature — Human Artificer", "Tap an untapped artifact you control: Add {U}.", "1/1")
        for ((spell, sources) in listOf(greenBlue to listOf(spire, hollow, elf), fourGreen to listOf(spent, broken), blueRed to listOf(vault, "Mountain", tinker))) {
            for (order in listOf(sources, sources.reversed())) scenario {
                alice.battlefield(*order.toTypedArray())
                alice.hand(spell)
                assertTrue(spell in casts(alice), "$spell with $order")
                castByAutotap(spell)
            }
        }
    }

    /** Much mana "in any combination of colors" pays with all of it, however many ways its colours could be. */
    // CR 106.1a, 605.3b
    @Test fun muchManaInAnyCombinationPaysWithAllOfIt() = scenario {
        val geode = Cards.invent("Cast Grand Geode", "{4}", "Artifact", "{T}: Add seven mana in any combination of colors.")
        val sixPence = note("Cast Six Pence", "{6}")
        val eightPence = note("Cast Eight Pence", "{8}")
        alice.battlefield(geode)
        alice.hand(sixPence, eightPence)
        assertTrue(sixPence in casts(alice))
        assertFalse(eightPence in casts(alice), "seven mana is too little")
        castByAutotap(sixPence)
        assertEquals(1, alice.pool.size, "the seventh stays in the pool")
    }

    /** "Any type" that a land could produce is colourless too, where that is what is needed; a tap by hand asks which type, colourless
     * among them (rna fixes: it took the one colour there is without asking, though colourless is a type it could make too). */
    // CR 106.7, 106.1b
    @Test fun anyTypeALandCouldProduceIsColourlessToo() {
        val echo = Cards.invent("Cast Echo Hollow", null, "Land", "{T}: Add one mana of any type that a land you control could produce.")
        val waste = Cards.invent("Cast Bare Waste", null, "Land", "{T}: Add {C}.")
        val threePence = note("Cast Three Pence", "{3}")
        val deepGreen = note("Cast Deep Green", "{C}{C}{G}")
        val twoGreen = note("Cast Two Green", "{G}{G}")
        for (lands in listOf(listOf(waste, "Forest"), listOf("Forest", waste))) {
            for (spell in listOf(threePence, deepGreen, twoGreen)) scenario {
                alice.battlefield(*lands.toTypedArray(), echo)
                alice.hand(spell)
                assertTrue(spell in casts(alice), "$spell with $lands")
                castByAutotap(spell)
            }
            for ((said, made) in listOf(Answer.Colorless to null, Answer.ColorChoice(Color.Green) to Color.Green)) scenario {
                alice.battlefield(*lands.toTypedArray(), echo)
                alice.activates(echo)
                val asked = decision<Decision.ChooseColor>()
                assertEquals(listOf(Color.Green), asked.among, "$lands")
                assertTrue(asked.colorless, "$lands")
                answer(said)
                assertEquals(listOf<Color?>(made), alice.pool.map { it.color }, "$lands")
            }
        }
    }

    /** The same of an ability that costs or asks more: the type is the sacrificed land's. */
    // CR 106.7, 605.3b, 608.2h
    @Test fun anyTypeTheSacrificedLandCouldProduceIsColourlessToo() {
        val bounty = Cards.invent("Cast Spent Bounty", "{B}{G}", "Enchantment", "Sacrifice a land: Add one mana of any type the sacrificed land could produce.")
        val shoal = Cards.invent("Cast Stinging Shoal", null, "Land", "{T}: Add {C}.\n{T}: Add {W} or {U}. This land deals 1 damage to you.")
        val greyNote = note("Cast Grey Note", "{C}")
        for ((land, spells) in listOf(painLand to listOf(greyNote, spark), shoal to listOf(greyNote, blueOne))) for (spell in spells) scenario {
            alice.battlefield(bounty)
            alice.battlefield(land, tapped = true)
            alice.hand(spell)
            assertTrue(spell in casts(alice), "$spell with $land")
            castByAutotap(spell)
            assertEquals(20, alice.life)
        }
    }

    /** Abilities that cost energy pay it from the same counters. */
    // CR 107.14, 118.3
    @Test fun energyIsPaidOnlyOnce() {
        val flats = Cards.invent("Cast Coil Flats", null, "Land", "{T}: Add {C}.\n{T}, Pay {E}: Add one mana of any color.")
        scenario {
            alice.battlefield(flats, flats)
            alice.counters(CounterKind.Energy, 1)
            alice.hand(whiteBlue, spark)
            assertFalse(whiteBlue in casts(alice), "one {E} for two colours")
            assertTrue(spark in casts(alice))
        }
        scenario {
            alice.battlefield(flats, flats)
            alice.counters(CounterKind.Energy, 2)
            alice.hand(whiteBlue)
            assertTrue(whiteBlue in casts(alice))
            castByAutotap(whiteBlue)
        }
    }

    /** Life gained along with the mana is no reason to leave a source to the player: Autotap uses it, and a card it can't pay isn't offered. */
    // CR 605.1a, 119.4
    @Test fun aSourceThatMakesAPlayerGainLifePays() {
        val grove = Cards.invent("Cast Kindly Grove", null, "Land", "{T}: Add {R} or {G}. Each opponent gains 1 life.")
        val stone = Cards.invent("Cast Soothing Stone", "{3}", "Artifact", "{T}: Add {C}. You gain 1 life.")
        scenario(players = 3) {
            alice.battlefield(grove)
            alice.hand(spark, blueOne)
            assertTrue(spark in casts(alice))
            assertFalse(blueOne in casts(alice), "it makes no {U}")
            castByAutotap(spark)
            assertEquals(listOf(20, 21, 21), players.map { it.life })
        }
        scenario {
            alice.battlefield(stone, stone)
            alice.hand(colorless, spark)
            assertTrue(colorless in casts(alice))
            assertFalse(spark in casts(alice))
            castByAutotap(colorless)
            assertEquals(22, alice.life)
        }
        // CR 107.4f: the life may pay {U/P}, none of the generic mana
        val dimNote = note("Cast Dim Note", "{2}{U/P}")
        val dimmerNote = note("Cast Dimmer Note", "{3}{U/P}")
        scenario {
            alice.battlefield(stone, stone)
            alice.hand(dimNote, dimmerNote)
            assertTrue(dimNote in casts(alice))
            assertFalse(dimmerNote in casts(alice), "two mana, and three needed besides the life")
            castByAutotap(dimNote)
            assertEquals(20, alice.life, "2 gained, 2 paid")
        }
    }

    /** A creature tapped for its mana leaves another to be tapped for the waterbend cost, whichever of them came first; one creature doesn't do both. */
    // CR 601.2g, 601.2h, 701.67b
    @Test fun aCreatureTappedForManaLeavesAnotherForTheWaterbendCost() {
        val adept = Cards.invent("Cast Brook Adept", "{1}{U}", "Creature — Human Druid", "{T}: Add {U}.", "1/1")
        val swell = Cards.invent("Cast Rising Swell", "{U}{U}", "Sorcery", "As an additional cost to cast this spell, waterbend {1}.\nDraw a card.")
        val tide = Cards.invent("Cast Rising Tide", "{U}{U}", "Sorcery", "As an additional cost to cast this spell, waterbend {X}.\nDraw X cards.")
        for (creatures in listOf(listOf(adept, bear), listOf(bear, adept))) {
            scenario {
                alice.battlefield(*creatures.toTypedArray(), "Island")
                alice.hand(swell)
                assertTrue(swell in casts(alice), "$creatures")
                castByAutotap(swell)
            }
            scenario {
                alice.battlefield(*creatures.toTypedArray(), "Island")
                alice.hand(tide)
                perform(Input.Cast(alice.id, card(tide)))
                assertTrue(CastScreen.finishableWith(state, Answer.Number(1)), "$creatures")
                assertFalse(CastScreen.finishableWith(state, Answer.Number(2)), "nothing is left for the second")
            }
        }
        scenario {
            alice.battlefield(adept, "Island")
            alice.hand(swell)
            assertFalse(swell in casts(alice))
        }
    }

    /** A mode is chosen before X is: one whose target X says isn't ruled out by what X isn't yet, and X then needs a target there. */
    // CR 601.2b, 601.2c, 700.2a
    @Test fun aModeWhoseTargetReadsXIsChosenBeforeX() = scenario {
        val verdict = Cards.invent("Cast Late Verdict", "{X}{B}", "Instant", "Choose one —\n• Exile target creature with mana value X or less.\n• Draw a card.")
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(verdict)
        bob.battlefield(bear)
        perform(Input.Cast(alice.id, card(verdict)))
        assertEquals(listOf(true, true), decision<Decision.Modes>().options.map { it.available })
        answer(Answer.Modes(listOf(0)))
        assertFalse(CastScreen.finishableWith(state, Answer.Number(1)), "the only creature has mana value 2")
        assertEquals(arcanum.engine.AnnouncedRefusal.Targets, CastScreen.announcedRefusal(state, 1))
        assertEquals(null, CastScreen.announcedRefusal(state, 2))
        answer(Answer.Number(2))
        answer(Answer.Targets(listOf(target(bear))))
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        assertTrue(state.pending == null)
    }
}
