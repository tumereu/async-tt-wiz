package arcanum.engine.sets.reaudit

import arcanum.api.Ability
import arcanum.api.ActivationRules
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Cost
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Timing
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 75 (from an independent review), played: what replaces several players' losses asked in turn order (CR 101.4), "Activate only if you …" read for
 * the player activating (CR 109.5) and with the color the granting object chose (CR 607.2d), mana for other players than the one who activates (CR 106.4), what a "could
 * produce" land makes once replaced (CR 106.7), counters crossing a number at once (CR 122.7) and damage to several opponents at once (CR 603.2c). The cards are invented,
 * with real cards' oracle wording.
 */
class ReauditCr75ScenariosTest {
    private val bear = Cards.invent("Brook Bear C75", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ember = Cards.invent("Ember Cub C75", "{1}{R}", "Creature — Bear", "", "2/2")
    private val giant = Cards.invent("Stone Giant C75", "{4}{G}", "Creature — Giant", "", "5/5")
    private val ogre = Cards.invent("Stone Ogre C75", "{3}{G}", "Creature — Ogre", "", "4/4")

    private fun written(name: String, type: CardType, ability: Ability) =
        Cards.define(name, CardDefinition(Layout.Normal, listOf(FaceDefinition(name, ManaCost.parse("{2}"), types = listOf(type), abilities = listOf(ability)))))
    private fun Scenario.libraries(count: Int = 8) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun Scenario.life(player: ScenarioPlayer) = state.player(player.id).life
    private fun colors(player: ScenarioPlayer) = player.pool.map { it.color }
    private fun Scenario.mayActivate(player: ScenarioPlayer, name: String) =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }

    // ---- 1. Players who would lose at the same time choose in turn order (CR 101.4, 616.1)

    private val lantern = Cards.invent("Last Lantern C75", "{1}{W}", "Creature — Spirit", "If you would lose the game, instead exile this creature and your life total becomes 5.", "1/1")
    private val vow = Cards.invent("Ashen Vow C75", "{1}{W}", "Creature — Spirit", "If you would lose the game, instead exile this creature and your life total becomes 10.", "1/1")

    @Test
    fun theActivePlayerChoosesFirstWhatReplacesTheirLoss() = scenario(players = 3) {
        turn(5, active = bob)
        libraries()
        players.forEach { it.battlefield(lantern, vow); it.life = 0 }
        settle()
        val asked = mutableListOf<PlayerId>()
        while (pending is Decision.ChooseReplacement) {
            asked += decision<Decision.ChooseReplacement>().player
            answer(Answer.Replacement(0))
        }
        assertEquals(listOf(bob.id, carol.id, alice.id), asked)
        assertTrue(players.none { state.player(it.id).lost })
    }

    // ---- 2. "Activate only … you": the player activating (CR 109.5, 602.5b)

    private val well = Cards.invent("Common Well C75", "{2}", "Artifact", "{2}: Draw a card. Any player may activate this ability. Activate only during your turn.")
    private val spring = Cards.invent("Shared Spring C75", "{2}", "Artifact", "{T}: Add {G}. Any player may activate this ability. Activate only if you control a Giant.")

    @Test
    fun onlyDuringYourTurnIsTheActivatingPlayersTurn() = scenario(players = 3) {
        turn(5, active = bob)
        libraries()
        alice.battlefield(well)
        players.forEach { it.battlefield("Island", "Island") }
        assertFalse(mayActivate(alice, well))
        assertFalse(mayActivate(carol, well))
        bob.activates(well)
        playOut()
        assertEquals(1, state.player(bob.id).hand.size)
    }

    @Test
    fun aManaAbilitysConditionReadsThePlayerActivatingIt() = scenario(players = 3) {
        alice.battlefield(spring)
        bob.battlefield(giant)
        assertFalse(mayActivate(alice, spring))
        alice.passes()
        bob.activates(spring)
        assertEquals(listOf<Color?>(Color.Green), colors(bob))
    }

    // ---- 3. Mana other players add (CR 106.4, 106.3)

    private fun mana(name: String, vararg steps: Step, cost: List<CostPart> = listOf(CostPart.TapSelf)) =
        written(name, CardType.Artifact, Ability.Activated(Cost(cost), Instructions(steps = steps.toList()), ActivationRules(Timing.Any, PlayerFilter.You)))
    private fun fixed(mana: String) = ManaProduction(ManaKind.Fixed(ManaCost.parse(mana)!!))
    private val everyone = Players.Each(PlayerFilter.Any)
    /** "{T}: Each player adds {B}{R}{G}." */
    private val idol = mana("Scorched Idol C75", Step.Do(Effect.AddMana(fixed("{B}{R}{G}"), everyone)))
    /** "{T}: Choose a player. That player adds {G}{G}{G}." */
    private val gift = mana("Verdant Gift C75", Step.Choose(Choice.Player(PlayerFilter.Any), "player", Players.You), Step.Do(Effect.AddMana(fixed("{G}{G}{G}"), Players.Bound("player"))))
    /** "{T}: Each player adds one mana of any color." */
    private val chime = mana("Prism Chime C75", Step.Do(Effect.AddMana(ManaProduction(ManaKind.Choose(Value.Fixed(1))), everyone)))
    /** "{T}: Each opponent adds {R}." */
    private val toll = mana("Ember Toll C75", Step.Do(Effect.AddMana(fixed("{R}"), Players.Each(PlayerFilter.Opponent))))
    private val trio = listOf<Color?>(Color.Black, Color.Red, Color.Green)
    private val surge = Cards.invent("Wellspring Surge C75", "{4}{G}", "Enchantment", "If you tap a permanent for mana, it produces twice as much of that mana instead.")
    private val feast = Cards.invent("Mixed Feast C75", "{B}{R}{G}", "Sorcery", "You gain 1 life.")
    private val spark = Cards.invent("Small Spark C75", "{R}", "Sorcery", "You gain 1 life.")

    @Test
    fun eachPlayerAddsTheMana() = scenario(players = 3) {
        alice.battlefield(idol)
        alice.activates(idol)
        players.forEach { assertEquals(trio, colors(it)) }
    }

    @Test
    fun theManaEachPlayerAddsIsDoubled() = scenario(players = 3) {
        alice.battlefield(idol, surge)
        alice.activates(idol)
        players.forEach { assertEquals(6, it.pool.size) }
    }

    @Test
    fun whatTheActivatingPlayerAddsPaysForASpell() = scenario(players = 3) {
        alice.battlefield(idol)
        alice.hand(feast)
        alice.casts(feast)
        playOut()
        assertEquals(21, life(alice))
        assertEquals(emptyList(), colors(alice))
    }

    @Test
    fun theChosenPlayerAddsTheMana() = scenario(players = 3) {
        alice.battlefield(gift)
        alice.activates(gift)
        answer(Answer.Player(bob.id))
        assertEquals(List<Color?>(3) { Color.Green }, colors(bob))
        assertEquals(emptyList(), colors(alice))
    }

    @Test
    fun eachPlayerChoosesTheColorOfTheirMana() = scenario(players = 3) {
        alice.battlefield(chime)
        alice.activates(chime)
        val asked = mutableListOf<PlayerId>()
        for (color in listOf(Color.White, Color.Blue, Color.Red)) {
            asked += decision<Decision.ChooseColor>().player
            answer(Answer.ColorChoice(color))
        }
        assertEquals(players.map { it.id }, asked)
        assertEquals(listOf(listOf<Color?>(Color.White), listOf(Color.Blue), listOf(Color.Red)), players.map { colors(it) })
    }

    @Test
    fun whatOpponentsAddPaysNothing() = scenario(players = 3) {
        alice.battlefield(toll)
        alice.hand(spark)
        assertFalse(Engine.options(state, alice.id).any { it is Input.Cast })
        alice.activates(toll)
        assertEquals(listOf(0, 1, 1), players.map { it.pool.size })
    }

    // ---- 4. What "any type that a land could produce" becomes on its own permanent (CR 106.7, 106.12b)

    private val envoy = Cards.invent("Envoy Spring C75", null, "Land", "{T}: Add one mana of any type that a land an opponent controls could produce.")
    private val sphere = Cards.invent("Quieting Sphere C75", "{2}", "Artifact", "If a land is tapped for two or more mana, it produces {C} instead of any other type and amount.")
    private val rift = Cards.invent("Hollow Rift C75", "{1}{R}", "Sorcery", "Destroy target land that could produce {C}.")
    private val druid = Cards.invent("Brood Druid C75", "{1}{G}", "Creature — Elf Druid", "{T}: Add one mana of any type that a land you control could produce.", "0/2")

    @Test
    fun whatALandReadsOfOthersIsReplacedAsItIsTapped() = scenario(players = 3) {
        alice.battlefield(envoy, surge, sphere, druid)
        bob.battlefield("Forest")
        carol.battlefield("Forest")
        // the Druid makes two {C}: the only type Envoy Spring could produce, doubled
        alice.activates(druid)
        assertEquals(listOf<Color?>(null, null), colors(alice))
    }

    @Test
    fun aLandThatCouldProduceColorlessOnlyByReplacementIsATarget() = scenario(players = 3) {
        alice.battlefield(envoy, surge)
        bob.battlefield(sphere, "Forest")
        carol.battlefield("Mountain", "Mountain")
        carol.hand(rift)
        turn(6, active = carol)
        carol.casts(rift)
        assertEquals(listOf(target(envoy)), decision<Decision.Targets>().options)
    }

    @Test
    fun landsReadingEachOtherProduceNothingToReplace() = scenario {
        alice.battlefield(envoy, surge, sphere, druid)
        bob.battlefield(envoy)
        alice.activates(druid)
        assertEquals(emptyList(), colors(alice))
    }

    // ---- 6. A granted "Activate only if … of the chosen color" (CR 113.1a, 607.1a, 607.2d)

    private val sigil = Cards.invent("Sigil of Kinship C75", "{1}{G}", "Enchantment — Aura", """
        Enchant creature
        As this Aura enters, choose a color.
        Enchanted creature has "{T}: Draw a card. Activate only if you control another creature of the chosen color."
    """)

    @Test
    fun aGrantedConditionReadsTheColorItsGranterChose() {
        for (color in listOf(Color.Red, Color.Blue)) scenario(players = 3) {
            libraries()
            alice.battlefield(bear, ember)
            bob.battlefield(giant)
            alice.hand(sigil)
            alice.castsWithoutCosts(sigil, target = bear)
            resolve()
            answer(Answer.ColorChoice(color))
            assertEquals(color == Color.Red, mayActivate(alice, bear))
        }
    }

    // ---- 7. "Targets only a single permanent or player": a player who left is ignored (CR 115.9b, 115.9c, 608.2b)

    private val tidings = Cards.invent("Hollow Tidings C75", "{2}{B}", "Sorcery", "Target player discards two cards.")
    private val kiss = Cards.invent("Borrowed Words C75", "{2}{U}{U}", "Instant", "Gain control of target spell that targets only a single permanent or player. Draw a card.")

    @Test
    fun aTargetedPlayerWhoLeftDoesntCount() {
        for (leaves in listOf(true, false)) scenario(players = 3) {
            libraries()
            turn(6, active = carol)
            carol.hand(tidings)
            alice.hand(kiss)
            carol.castsWithoutCosts(tidings, target = "bob")
            alice.castsWithoutCosts(kiss, target = tidings)
            if (leaves) perform(Input.Concede(bob.id))
            resolve()
            assertEquals(if (leaves) 0 else 1, state.player(alice.id).hand.size, "left: $leaves")
        }
    }

    // ---- 8. "When the third plan counter is put on this enchantment" (CR 122.7)

    private val uprising = Cards.invent("Uprising of Gears C75", "{3}{B}", "Enchantment — Plan", """
        Whenever a creature you control enters, put a plan counter on this enchantment.
        When the third plan counter is put on this enchantment, sacrifice it, draw a card, and put a +1/+1 counter on each creature you control.
    """)
    private val doubling = Cards.invent("Growing Season C75", "{4}{G}", "Enchantment",
        "If you would put one or more counters on a permanent or player, put twice that many of each of those kinds of counters on that permanent or player instead.")

    @Test
    fun countersCrossingTheNumberTogetherTriggerOnce() = scenario(players = 3) {
        libraries()
        alice.battlefield(uprising, counters = listOf(CounterKind.Named("plan") to 2))
        alice.battlefield(doubling)
        alice.hand(bear)
        alice.castsWithoutCosts(bear)
        playOut()
        assertEquals(1, state.player(alice.id).hand.size)
        // one +1/+1 counter, doubled
        assertEquals(2, state.objOrThrow(card(bear)).counters(CounterKind.PowerToughness(1, 1)))
    }

    // ---- 10. "Whenever an opponent is dealt combat damage by one or more creatures you control": each of them (CR 603.2c)

    private val matron = Cards.invent("Velka, Web Matron C75", "{3}{B}{B}", "Legendary Planeswalker — Lolth", """
        [−8]: You get an emblem with "Whenever an opponent is dealt combat damage by one or more creatures you control, if that player lost less than 8 life this turn, they lose life equal to the difference."
    """)

    @Test
    fun eachOpponentDealtCombatDamageLosesTheirOwnDifference() = scenario(players = 3) {
        alice.battlefield(matron, counters = listOf(CounterKind.Loyalty to 8))
        alice.battlefield(giant, ogre, bear)
        alice.activates(matron)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(giant to bob, bear to bob, ogre to carol).map { (attacker, player) -> Attack(card(attacker), TargetRef.Player(player.id)) }))
        advanceTo(TurnStep.CombatDamage)
        assertEquals(2, decision<Decision.OrderTriggers>().triggers.size)
        playOut()
        assertEquals(listOf(20, 12, 12), players.map { life(it) })
    }
}
