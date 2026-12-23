package arcanum.parser.sets.rna

import arcanum.api.Ability
import arcanum.api.AbilityKind
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.Modes
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** RNA chunk 05: Auras (CR 303.4), fight (CR 701.14), scry (CR 701.22) and the chunk's unread wordings: a keyword lost beside one gained,
 * a land with a non-mana activated ability, an opening-hand reveal, "If the player doesn't", "During your turn, if …" and mana that gives
 * the creature spell it's spent on riot. */
class RnaChunk05EnchantFightScryTest {
    private val notYours = ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You))
    private val yourUpkeep = stepBegins(TurnStep.Upkeep, PlayerFilter.You)
    private val opponentLostLifeThisTurn = Condition.HappenedThisTurn(EventPattern.LoseLife(PlayerFilter.Opponent), atLeast = 1, measure = Measure.Events)

    // CR 702.3b (defender), 613.1f: the Aura grants defender and removes flying, both in the ability layer
    @Test
    fun groundingTether() = card(
        name = "Grounding Tether", cost = "{W}", type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature has defender and loses flying.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(has(Keyword.Defender), Mechanic.LoseAbilities(Keyword.Flying), affects = enchanted),
    )

    // Audit (unsure) on manaAbilities = true: a false alarm, true is what stops mana abilities too (CR 602.5, 605.1a: "its activated
    // abilities" are all of them); CR 702.8a (flash), 508.1c / 509.1b (can't attack or block)
    @Test
    fun lawkeepersBinding() = card(
        name = "Lawkeeper's Binding", cost = "{1}{W}{U}", type = "Enchantment — Aura",
        text = """
            Flash
            Enchant creature
            Enchanted creature can't attack or block, and its activated abilities can't be activated.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchant(creature),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), Mechanic.CantBeActivated(manaAbilities = true), affects = enchanted),
    )

    // CR 702.8a, 613.4c
    @Test
    fun oozebind() = card(
        name = "Oozebind", cost = "{1}{U}", type = "Enchantment — Aura",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            Enchant creature
            Enchanted creature gets -4/-0.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchant(creature),
        static(pt(-4, 0), affects = enchanted),
    )

    // CR 700.2 (choose up to one: none at all too), 701.14a (fight); CR 605.1a: the land needs an activated ability that isn't a mana
    // ability, one ability both
    @Test
    fun rampagerWurm() = card(
        name = "Rampager Wurm", cost = "{3}{R}{G}{G}", type = "Creature — Wurm", pt = "4/5",
        text = """
            Riot (This creature enters with your choice of a +1/+1 counter or haste.)
            When this creature enters, choose up to one —
            • This creature fights target creature you don't control.
            • Destroy target land with an activated ability that isn't a mana ability.
        """,
    ) parsesTo abilities(
        Keyword.Riot,
        Ability.Triggered(entersSelf, Instructions(modes = Modes(listOf(
            mode(doing(Effect.Fight(Objects.Self, target("creature"))), targets = listOf(slot("creature", and(creature, notYours)))),
            mode(destroy(target("land")), targets = listOf(slot("land", and(land, ObjectFilter.HasAbilityKind(AbilityKind.Activated, except = AbilityKind.Mana))))),
        ), min = 0, max = 1, chooser = Players.You))),
    )

    // CR 613.4c (the pump), 701.14a: "it" fights with the bonus
    @Test
    fun brutalSmash() = card(
        name = "Brutal Smash", cost = "{1}{R}{G}", type = "Sorcery",
        text = "Target creature you control gets +2/+2 until end of turn. It fights target creature you don't control. (Each deals damage equal to its power to the other.)",
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 2, 2),
            doing(Effect.Fight(target("creature"), target("second creature"))),
            targets = listOf(slot("creature", creatureYouControl), slot("second creature", and(creature, notYours))),
        ),
    )

    // CR 601.2f: the reduction looks at the spell's target you control; CR 701.14a
    @Test
    fun colossalBrawl() = card(
        name = "Colossal Brawl", cost = "{1}{G}", type = "Instant",
        text = """
            This spell costs {1} less to cast if it targets a creature you control with a +1/+1 counter on it.
            Target creature you control fights target creature you don't control. (Each deals damage equal to its power to the other.)
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{1}")!!, n(1))),
            condition = Condition.ObjectMatches(target("creature"), and(creature, you, withP1p1Counter))),
        spell(
            doing(Effect.Fight(target("creature"), target("second creature"))),
            targets = listOf(slot("creature", creatureYouControl), slot("second creature", and(creature, notYours))),
        ),
    )

    // CR 103.6b (an opening-hand action), 603.7: "your first upkeep" is a delayed trigger at your next upkeep; CR 701.22a
    @Test
    fun sphinxOfForethought() = card(
        name = "Sphinx of Forethought", cost = "{2}{U}{U}", type = "Creature — Sphinx", pt = "4/4",
        text = """
            You may reveal this card from your opening hand. If you do, scry 3 at the beginning of your first upkeep.
            Flying
            At the beginning of your upkeep, scry 1.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.OpeningHandReveal(Instructions(steps = listOf(doing(Effect.CreateDelayedTrigger(
            Trigger.On(EventPattern.StepBegins(TurnStep.Upkeep, PlayerFilter.You)), Instructions(steps = listOf(scry(3))))))))),
            affects = Affected.Objects(Objects.Self), functionsIn = listOf(Zone.Hand)),
        Keyword.Flying,
        triggered(yourUpkeep, scry(1)),
    )

    // CR 701.8a, 701.22a
    @Test
    fun exposeToSunlight() = card(
        name = "Expose to Sunlight", cost = "{2}{W}", type = "Instant",
        text = "Destroy target artifact or enchantment. Scry 1.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")), scry(1), targets = listOf(slot("permanent", or(artifact, enchantment)))),
    )

    // CR 701.22a; CR 701.12a: this enchantment and the target exchange controllers; CR 307.5 (as a sorcery)
    @Test
    fun watchersEverywhere() = card(
        name = "Watchers Everywhere", cost = "{2}{U}", type = "Enchantment",
        text = """
            At the beginning of your upkeep, scry 1.
            {5}{U}: Exchange control of this enchantment and target nonland permanent. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        triggered(yourUpkeep, scry(1)),
        activated(cost(mana("{5}{U}")), doing(Effect.ExchangeControl(Objects.Self, target("permanent"))),
            targets = listOf(slot("permanent", and(nonland, permanentFilter))), rules = asSorcery),
    )

    // CR 701.8a, 701.22a
    @Test
    fun takeThePoint() = card(
        name = "Take the Point", cost = "{3}{B}{R}", type = "Instant",
        text = "Destroy target creature. Scry 1.",
    ) parsesTo abilities(
        spell(destroy(target("creature")), scry(1), targets = listOf(slot("creature", creature))),
    )

    // CR 701.8a, 701.22a
    @Test
    fun rubbleAugury() = card(
        name = "Rubble Augury", cost = "{3}{R}", type = "Sorcery",
        text = "Destroy target land. Scry 2.",
    ) parsesTo abilities(
        spell(destroy(target("land")), scry(2), targets = listOf(slot("land", land))),
    )

    // CR 118.12, 608.2c: an optional sacrifice of another creature; the counters and the scry only if it was sacrificed
    @Test
    fun sewerScavenger() = card(
        name = "Sewer Scavenger", cost = "{3}{B}", type = "Creature — Ogre Warrior", pt = "3/3",
        text = "When this creature enters, you may sacrifice another creature. If you do, put two +1/+1 counters on this creature, then scry 2.",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Pay(cost(sacrificeA(and(another, creature))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), counters(Objects.Self, 2), scry(2))),
    )

    // CR 603.2: once for each card an opponent draws; CR 118.12, 608.2c: that player decides whether to pay, and only if they don't do
    // you create the Treasure (CR 111.10a)
    @Test
    fun stiflingTithe() = card(
        name = "Stifling Tithe", cost = "{3}{W}", type = "Enchantment",
        text = """Whenever an opponent draws a card, that player may pay {2}. If the player doesn't, you create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")""",
    ) parsesTo abilities(
        triggered(on(EventPattern.Draw(PlayerFilter.Opponent)),
            Step.Pay(cost(mana("{2}")), payer = Players.EventPlayer, bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), createTreasure())),
    )

    // CR 607.2a: the cards its upkeep ability exiled are the ones "exiled with this enchantment"; CR 611.3a: the permission applies while
    // it is your turn and an opponent lost life this turn (CR 119.3); CR 115.4 (an opponent or a planeswalker)
    @Test
    fun playhouseOfHorrors() = card(
        name = "Playhouse of Horrors", cost = "{1}{B}{R}", type = "Enchantment",
        text = """
            At the beginning of your upkeep, exile the top card of your library.
            During your turn, if an opponent lost life this turn, you may play lands and cast spells from among cards exiled with this enchantment.
            {3}{R}: This enchantment deals 1 damage to target opponent or planeswalker.
        """,
    ) parsesTo abilities(
        triggered(yourUpkeep,
            move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Zone.Exile, postBind = "exiled"),
            doing(Effect.Remember("exiled", Objects.Bound("exiled")))),
        Ability.Static(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You)), affects = Affected.Objects(Objects.Remembered("exiled")),
            condition = Condition.And(listOf(Condition.YourTurn, opponentLostLifeThisTurn))),
        activated(cost(mana("{3}{R}")), damage(1, Recipients(target = "opponent or planeswalker")),
            targets = listOf(TargetSlot("opponent or planeswalker", TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Opponent),
                min = n(1), max = n(1)))),
    )

    // CR 606.4 (loyalty abilities); CR 106.6a, 400.7a: the mana gives riot to the creature spell it's spent on, kept by the permanent it
    // becomes, whose entering riot then changes (CR 614.12, 702.136a); CR 701.20a (reveal), 114.1 (an emblem)
    @Test
    fun domriRiotCaller() = card(
        name = "Domri, Riot Caller", cost = "{2}{R}{G}", type = "Legendary Planeswalker — Domri", loyalty = "5",
        text = """
            [+1]: Add {R} or {G}. If that mana is spent on a creature spell, it gains riot. (It enters with your choice of a +1/+1 counter or haste.)
            [−3]: Look at the top four cards of your library. You may reveal up to two creature cards from among them and put them into your hand. Put the rest on the bottom of your library in a random order.
            [−8]: You get an emblem with "At the beginning of each end step, create a 4/4 red and green Beast creature token with trample."
        """,
    ) parsesTo abilities(
        loyalty(1, doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1), colors = listOf(ColorRef.Literal(Color.Red), ColorRef.Literal(Color.Green))),
            spellGets = listOf(has(Keyword.Riot)), spellGetsIf = and(creature, spellFilter)), Players.You))),
        loyalty(-3,
            doing(Effect.LookAt(Objects.LibraryCards(of = Players.You, count = n(4), fromTop = true), players = Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(creature, min = n(0), max = n(2), from = Objects.Bound("seen")), bind = "revealed", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("revealed"))),
            doing(Effect.Move(Objects.Bound("revealed"), to = Destination(Zone.Hand))),
            doing(Effect.Move(Objects.Except(base = Objects.Bound("seen"), minus = Objects.Bound("revealed")),
                to = Destination(zone = Zone.Library, libraryPosition = -1, randomOrder = true)))),
        loyalty(-8, doing(Effect.CreateEmblem(listOf(
            triggered(stepBegins(TurnStep.End, PlayerFilter.Any), create(creatureToken("Beast", listOf(Color.Red, Color.Green), 4, 4, abilities = listOf(Keyword.Trample))))),
            Players.You))),
    )
}
