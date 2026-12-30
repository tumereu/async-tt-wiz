package arcanum.engine.sets.reaudit

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Doubled
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.KeywordAction
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.PlayerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 59 (from an independent review), played: players who mill, or pay a cost, at the same time (CR 101.4, 608.2e, 608.2f), players
 * targeted acting in turn order (CR 101.4, 121.2c), what a permanent could produce (CR 106.7), mana whose amount depends on the colour chosen (CR 106.3,
 * 601.2g, 605.3b), a mana ability's instructions followed in order (CR 608.2c) and doubled mana replaced as any other (CR 106.12b). The cards are invented,
 * with real cards' oracle wording; a few whose wording the parser doesn't read are written in the model, their text beside them.
 */
class ReauditCr59ScenariosTest {
    private val bear = Cards.invent("Ridge Bear C59", "{1}{G}", "Creature — Bear", "", "2/2")

    private fun written(name: String, cost: String, type: CardType, ability: Ability) =
        Cards.define(name, CardDefinition(Layout.Normal, listOf(FaceDefinition(name, ManaCost.parse(cost), types = listOf(type), abilities = listOf(ability)))))
    private fun Scenario.libraries(count: Int = 8) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun Scenario.castable(name: String) = arcanum.engine.Engine.options(state, alice.id, prefs).any { it is Input.Cast && it.card == card(name) }

    // ---- 1. Players who mill at the same time (CR 101.4, 608.2f, 603.2c)

    private val choir = Cards.invent("Grave Choir C59", "{2}{B}", "Enchantment", "Whenever one or more creature cards are put into graveyards from anywhere, draw a card.")

    @Test
    fun playersMillAtTheSameTime() {
        val tide = Cards.invent("Silt Tide C59", "{1}{U}", "Sorcery", "Each opponent mills two cards.")
        val flood = Cards.invent("Silt Flood C59", "{1}{U}", "Sorcery", "Each player mills two cards.")
        for (spell in listOf(tide, flood)) scenario(players = 3) {
            libraries()
            alice.battlefield(choir)
            alice.library(bear, "Island", "Island", "Island")
            bob.library(bear, "Island", "Island")
            carol.library("Island", bear, "Island")
            alice.hand(spell)
            alice.castsWithoutCosts(spell)
            playOut()
            expect {
                bob.graveyard has bear
                carol.graveyard has bear
            }
            assertEquals(2, state.cardsIn(Zone.Graveyard, bob.id).size)
            assertEquals(2, state.cardsIn(Zone.Graveyard, carol.id).size)
            assertEquals(1, state.cardsIn(Zone.Hand, alice.id).size)
        }
    }

    // ---- 2. Players who pay a cost at the same time (CR 101.4, 608.2e, 603.10a)

    private val tithe = Cards.invent("Bitter Tithe C59", "{1}{B}", "Sorcery", "Each opponent may sacrifice a creature of their choice.")
    private val ringer = Cards.invent("Mourning Ringer C59", "{1}{B}", "Creature — Zombie", "Whenever this creature or another creature dies, you gain 1 life.", "1/1")
    private val wake = Cards.invent("Long Wake C59", "{1}{W}", "Enchantment", "Whenever one or more creatures die, you gain 1 life.")

    @Test
    fun whatSeveralPlayersSacrificeDiesTogether() = scenario(players = 3) {
        libraries()
        alice.battlefield(wake)
        bob.battlefield(ringer)
        carol.battlefield(bear)
        alice.hand(tithe)
        alice.castsWithoutCosts(tithe)
        playOut(ringer, bear)
        expect {
            bob.graveyard has ringer
            carol.graveyard has bear
            bob.life shouldBe 22
            alice.life shouldBe 21
        }
    }

    // CR 101.4: each decides and chooses in turn order
    @Test
    fun thoseWhoMayPayDecideInTurnOrder() = scenario(players = 3) {
        libraries()
        bob.battlefield(ringer)
        carol.battlefield(bear)
        alice.hand(tithe)
        alice.castsWithoutCosts(tithe)
        allPass()
        val asked = mutableListOf<PlayerId>()
        while (pending != null) {
            val d = pending!!
            asked += d.player
            answer(if (d is Decision.ChooseObjects) Answer.Objects(d.options) else Answer.YesNo(true))
        }
        assertEquals(listOf(bob.id, carol.id), asked.distinct())
        expect { bob.graveyard has ringer }
    }

    /** "For each creature your opponents control, destroy that creature unless its controller sacrifices a land." */
    private val levy = written("Stone Levy C59", "{2}{R}", CardType.Sorcery, Ability.Spell(Instructions(steps = listOf(Step.ForEach(
        Each.Objects(Objects.Each(ObjectFilter.And(listOf(ObjectFilter.Type(CardType.Creature), ObjectFilter.ControlledBy(PlayerFilter.Opponent))))), "creature", listOf(
            Step.Pay(Cost(listOf(CostPart.Sacrifice(CostObjects.Choose(ObjectFilter.Type(CardType.Land), count = Value.Fixed(1))))), bind = "paid",
                payer = Players.ControllerOf(Objects.Bound("creature"))),
            Step.If(Condition.Not(Condition.Did("paid")), then = listOf(Step.Do(Effect.Destroy(Objects.Bound("creature")))))), together = true)))))

    // CR 118.3: one land doesn't pay twice, though both are sacrificed at the same time
    @Test
    fun onePermanentPaysOneOfTheCostsPaidTogether() = scenario(players = 3) {
        libraries()
        bob.battlefield(bear, ringer, "Plains")
        carol.battlefield(bear, "Swamp")
        alice.hand(levy)
        alice.castsWithoutCosts(levy)
        playOut("Plains", "Swamp")
        assertEquals(1, state.battlefield.count { state.objOrThrow(it).owner == bob.id })
        assertEquals(2, state.cardsIn(Zone.Graveyard, bob.id).size)
        expect {
            bob.graveyard has "Plains"
            carol.graveyard has "Swamp"
            carol.battlefield has bear
        }
    }

    // ---- 3. Players targeted act in turn order (CR 101.4, 121.2c)

    private val archive = Cards.invent("Shared Archive C59", "{2}", "Artifact", "{2}, {T}: Two target players each draw a card.")
    private val crawler = Cards.invent("Loam Crawler C59", "{1}{G}", "Creature — Insect", "Dredge 1", "1/1")

    @Test
    fun targetedPlayersDrawInTurnOrder() = scenario(players = 3) {
        libraries()
        alice.battlefield(archive)
        alice.graveyard(crawler)
        bob.graveyard(crawler)
        alice.activatesWithoutCosts(archive, targets = listOf("bob", "alice"))
        allPass()
        assertEquals(alice.id, pending?.player)
        answer(Answer.YesNo(false))
        assertEquals(bob.id, pending?.player)
    }

    // ---- 4–6. What a permanent could produce (CR 106.7)

    private val shoal = Cards.invent("Mirror Shoal C59", null, "Land", "{T}: Add one mana of any type that a land you control could produce.")
    private val warren = Cards.invent("Spirit Warren C59", null, "Land", "{T}: Add {C}. If you control a Spirit, add {C}{C} instead.")
    private val spirit = Cards.invent("Pale Wisp C59", "{W}", "Creature — Spirit", "", "1/1")
    private val quake = Cards.invent("Hollow Quake C59", "{1}{R}", "Sorcery", "Destroy target land that could produce {C}.")

    @Test
    fun manaAddedInsteadCouldBeProduced() {
        for (there in listOf(true, false)) scenario {
            if (there) alice.battlefield(spirit)
            alice.battlefield(shoal, warren)
            alice.activates(shoal)
            assertEquals(listOf<Color?>(null), alice.pool.map { it.color })
        }
    }

    @Test
    fun aLandThatCouldProduceColorlessUnderACondition() = scenario {
        alice.battlefield("Mountain", "Mountain")
        bob.battlefield(warren, "Island")
        alice.hand(quake)
        alice.casts(quake)
        assertEquals(listOf(target(warren)), decision<Decision.Targets>().options)
    }

    private val hamlet = Cards.invent("Oakhamlet C59", null, "Land", """
        As this land enters, choose a creature type.
        {T}: Add {C}.
        {2}, {T}: Choose a color. Add an amount of mana of that color equal to the number of creatures you control of the chosen type.
    """)
    private val shrine = Cards.invent("Shrine of the Vow C59", null, "Land", """
        {T}: Add {C}.
        {2}, {T}: Choose a color. Add an amount of mana of that color equal to your devotion to that color.
    """)
    private val grove = Cards.invent("Grove Warden C59", "{1}{G}{G}", "Creature — Elf", "", "2/2")

    private fun Scenario.offered(): Set<Color?> {
        alice.activates(shoal)
        return decision<Decision.ChooseColor>().let { it.among.toSet() + if (it.colorless) setOf(null) else emptySet() }
    }

    @Test
    fun everyColorThatMayBeChosenCouldBeProduced() = scenario {
        libraries()
        alice.hand(hamlet)
        alice.battlefield(shoal, bear)
        alice.plays(hamlet)
        answer(Answer.SubtypeChoice(arcanum.api.Subtype("Bear")))
        assertEquals(Color.all.toSet() + null, offered())
    }

    @Test
    fun colorsThatMakeLessCouldBeProducedToo() = scenario {
        alice.battlefield(shoal, shrine, grove, spirit)
        assertEquals(setOf(Color.Green, Color.White, null), offered())
    }

    private val growth = Cards.invent("Tinted Growth C59", "{G}", "Enchantment — Aura", """
        Enchant land
        As this Aura enters, choose a color.
        Enchanted land has "{T}: Add one mana of the chosen color."
    """)

    // CR 607.2d: the ability the Swamp was given reads the Aura's choice
    @Test
    fun aGrantedAbilityOfTheChosenColorCouldProduceIt() = scenario {
        alice.battlefield(shoal, "Swamp")
        alice.hand(growth)
        alice.castsWithoutCosts(growth, target = "Swamp")
        allPass()
        answer(Answer.ColorChoice(Color.Blue))
        assertEquals(setOf<Color?>(Color.Black, Color.Blue), offered())
    }

    // ---- 7. An amount that depends on the colour chosen, paid with (CR 106.3, 601.2g, 605.3b)

    private val lotus = Cards.invent("Vow Lotus C59", "{3}", "Artifact", "{T}: Choose a color. Add an amount of mana of that color equal to your devotion to that color.")
    private val mercy = Cards.invent("Small Mercy C59", "{W}", "Instant", "You gain 3 life.")
    private val surge = Cards.invent("Wild Surge C59", "{G}{G}", "Instant", "You gain 5 life.")
    private val omen = Cards.invent("Night Omen C59", "{B}", "Instant", "You gain 7 life.")

    @Test
    fun aColorThatMakesLessPaysASpell() = scenario {
        alice.battlefield(lotus, grove, spirit)
        alice.hand(mercy, surge, omen)
        assertTrue(castable(mercy))
        assertTrue(castable(surge))
        assertFalse(castable(omen))
        alice.casts(mercy)
        playOut()
        expect { alice.life shouldBe 23 }
        assertTrue(alice.pool.isEmpty())
    }

    @Test
    fun theColorThatMakesTheMostStillPays() = scenario {
        alice.battlefield(lotus, grove, spirit)
        alice.hand(surge)
        alice.casts(surge)
        playOut()
        expect { alice.life shouldBe 25 }
    }

    // ---- 8. A mana ability's instructions are followed in the order written (CR 608.2c, 605.3b)

    private val charge = CounterKind.Named("charge")
    private val dynamo = Cards.invent("Waking Dynamo C59", "{3}", "Artifact",
        "{T}: Put a charge counter on this artifact. Add X mana of any one color, where X is the number of charge counters on this artifact.")
    private val spark = Cards.invent("Brief Spark C59", "{R}", "Instant", "You gain 2 life.")

    @Test
    fun manaIsCountedAfterTheInstructionsBeforeIt() = scenario {
        alice.battlefield(dynamo)
        alice.activates(dynamo)
        answer(Answer.ColorChoice(Color.Red))
        expect { card(dynamo).counters(charge) shouldBe 1 }
        assertEquals(listOf<Color?>(Color.Red), alice.pool.map { it.color })
    }

    @Test
    fun theCounterJustPutCountsToo() = scenario {
        alice.battlefield(dynamo, counters = listOf(charge to 2))
        alice.activates(dynamo)
        assertEquals(alice.id, decision<Decision.ChooseColor>().player)
        answer(Answer.ColorChoice(Color.Blue))
        assertEquals(List<Color?>(3) { Color.Blue }, alice.pool.map { it.color })
    }

    // CR 601.2g: activated while a spell is cast, its colour is asked as the mana is made
    @Test
    fun suchAnAbilityPaysASpell() = scenario {
        alice.battlefield(dynamo)
        alice.hand(spark)
        assertTrue(castable(spark))
        alice.casts(spark, paying = listOf(dynamo))
        answer(Answer.ColorChoice(Color.Red))
        playOut()
        expect { alice.life shouldBe 22 }
    }

    // ---- 10. Doubled mana is mana the ability produces (CR 106.12b, 701.10f)

    private val verdant = Cards.invent("Verdant Surge C59", "{4}{G}", "Enchantment", "If you tap a permanent for mana, it produces three times as much of that mana instead.")
    /** "{3}, {T}: Double the amount of each type of unspent mana you have." */
    private val prism = written("Folding Prism C59", "{2}", CardType.Artifact, Ability.Activated(Cost(listOf(CostPart.Mana(ManaCost.parse("{3}")!!), CostPart.TapSelf)),
        Instructions(steps = listOf(Step.Do(Effect.Action(KeywordAction.Double(Doubled.Mana(Players.You)))))), arcanum.api.ActivationRules(arcanum.api.Timing.Any, PlayerFilter.You)))

    @Test
    fun whatDoublingAddsIsReplacedToo() {
        for (tripled in listOf(true, false)) scenario {
            alice.battlefield(prism, "Forest", "Island", "Swamp", "Mountain", "Plains")
            if (tripled) alice.battlefield(verdant)
            listOf("Forest", "Island", "Swamp", "Mountain", "Plains").take(if (tripled) 2 else 5).forEach { alice.activates(it) }
            alice.activates(prism)
            playOut()
            // 6 mana, 3 of it spent, the 3 left and three times as many; or 5, 3 spent, 2 and as many
            assertEquals(if (tripled) 12 else 4, alice.pool.size)
        }
    }
}
