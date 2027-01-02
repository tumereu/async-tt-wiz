package arcanum.parser.sets.avr

import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Avacyn Restored chunk 12: looking, losing life, casting from exile, power and toughness, prevention, counters, revealing, tapping and untapping. Invented
 * names, with the oracle text of Lone Revenant, Essence Harvest, Soulcage Fiend, Misthollow Griffin, Angel of Jubilation, Builder's Blessing, Homicidal
 * Seclusion, Wildwood Geist, Gloom Surgeon, Druids' Repository, Havengul Vampire, Appetite for Brains, Corpse Traders, Stolen Goods, Crippling Chill, Holy
 * Justiciar and Captain of the Mists. Cards whose whole text another set's parser test has: Favorable Winds (`XlnChunk12PtMoveCountersSearchTapTest`, Kindly
 * Updrafts), Cathars' Crusade and Demonic Taskmaster (`InrChunk16MoveSearchTapTest`, Wardens' Campaign and Fiendish Overseer), Cavern of Souls
 * (`LciChunk09ConditionsAndManaTest`, Grotto of Kinship) and Somberwald Sage (`InrChunk13UndyingAdditionalCostCostChangeTest`, Woodland Seer).
 */
class AvrChunk12LookToUntapTest {
    private val charge = CounterKind.Named("charge")

    /** "Target opponent reveals their hand." */
    private val opponentRevealsHand = doing(Effect.Reveal(
        Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), bind = "revealed"))

    /** "You choose <a card> from it." */
    private fun youChoose(filter: ObjectFilter): Step =
        Step.Choose(Choice.Objects(filter, n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You)

    // CR 702.11b, 603.4 (the "if" is checked as it triggers and as it resolves), 401.4
    @Test
    fun loneRevenant() = card(
        name = "Solitary Specter",
        cost = "{3}{U}{U}",
        type = "Creature — Spirit",
        pt = "4/4",
        text = """
            Hexproof (This creature can't be the target of spells or abilities your opponents control.)
            Whenever this creature deals combat damage to a player, if you control no other creatures, look at the top four cards of your library. Put one of them into your hand and the rest on the bottom of your library in any order.
        """,
    ) parsesTo abilities(
        Keyword.Hexproof,
        triggered(combatDamageToAPlayer,
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(4), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(ObjectFilter.Any, min = n(1), max = n(1), from = Objects.Bound("seen")), bind = "kept", chooser = Players.You),
            move(Objects.Bound("kept"), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("kept")), Destination(Zone.Library, libraryPosition = -1))),
            interveningIf = Condition.Not(Condition.Exists(and(another, creature, you), atLeast = 1))),
    )

    // CR 107.3i, 608.2h: one X, determined once, before the life is lost
    @Test
    fun essenceHarvest() = card(
        name = "Vigor Reaping",
        cost = "{2}{B}",
        type = "Sorcery",
        text = "Target player loses X life and you gain X life, where X is the greatest power among creatures you control.",
    ) parsesTo abilities(
        spell(
            Step.BindValue(Value.Of(NumericProperty.Power, Objects.Each(creatureYouControl), Combine.Greatest), "X"),
            doing(Effect.LoseLife(Players.Target("player"), Value.Bound("X"))),
            doing(Effect.GainLife(Players.You, Value.Bound("X"))),
            targets = listOf(targetPlayer),
        ),
    )

    // CR 700.4, 119.3: its controller too
    @Test
    fun soulcageFiend() = card(
        name = "Cinderbound Fiend",
        cost = "{1}{B}{B}",
        type = "Creature — Demon",
        pt = "3/2",
        text = "When this creature dies, each player loses 3 life.",
    ) parsesTo abilities(
        triggered(diesSelf, loseLife(3, Players.Each(PlayerFilter.Any))),
    )

    // CR 113.6f (it works in exile); played in EmnChunk11DrawLifeLookScenariosTest (Undying Affliction)
    @Test
    fun misthollowGriffin() = card(
        name = "Griffin of the Fog Hollow",
        cost = "{2}{U}{U}",
        type = "Creature — Griffin",
        pt = "3/3",
        text = """
            Flying
            You may cast this card from exile.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, holder = PlayerFilter.You)),
    )

    // CR 613.4c (a colorless creature is nonblack, 105.2c), 118.3 and 601.2h (costs any player can't pay)
    @Test
    fun angelOfJubilation() = card(
        name = "Seraph of Festival",
        cost = "{1}{W}{W}{W}",
        type = "Creature — Angel",
        pt = "3/3",
        text = """
            Flying
            Other nonblack creatures you control get +1/+1.
            Players can't pay life or sacrifice creatures to cast spells or activate abilities.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(pt(1, 1), affects = Objects.Each(and(another, not(ObjectFilter.OfColor(ColorRef.Literal(Color.Black))), creature, you))),
        playerStatic(Mechanic.CantPayLifeToCastOrActivate(), Mechanic.CantSacrificeToCastOrActivate(creature), players = Players.Each(PlayerFilter.Any)),
    )

    // CR 613.4c, 110.5b
    @Test
    fun buildersBlessing() = card(
        name = "Builders' Litany",
        cost = "{3}{W}",
        type = "Enchantment",
        text = "Untapped creatures you control get +0/+2.",
    ) parsesTo abilities(
        static(pt(0, 2), affects = Objects.Each(and(not(tapped), creature, you))),
    )

    // CR 611.3a, 613.1f, 613.4c; played in DtkChunk08aConditionsAndCostsScenariosTest (Lonely Prowling)
    @Test
    fun homicidalSeclusion() = card(
        name = "Murderous Isolation",
        cost = "{4}{B}",
        type = "Enchantment",
        text = "As long as you control exactly one creature, that creature gets +3/+1 and has lifelink.",
    ) parsesTo abilities(
        static(pt(3, 1), has(Keyword.Lifelink), affects = Objects.Each(creatureYouControl),
            condition = Condition.Compare(count(creatureYouControl), Comparison.Equal, n(1))),
    )

    // CR 611.3a, 613.4c; played in SncChunk11ReplacementScenariosTest
    @Test
    fun wildwoodGeist() = card(
        name = "Overgrown Geist",
        cost = "{4}{G}",
        type = "Creature — Spirit",
        pt = "3/3",
        text = "During your turn, this creature gets +2/+2.",
    ) parsesTo abilities(
        static(pt(2, 2), condition = Condition.YourTurn),
    )

    // CR 615.1a, 615.5 ("that many": the damage), 406.3 (face up)
    @Test
    fun gloomSurgeon() = card(
        name = "Fog Chirurgeon",
        cost = "{1}{B}",
        type = "Creature — Spirit",
        pt = "2/1",
        text = "If combat damage would be dealt to this creature, prevent that damage and exile that many cards from the top of your library.",
    ) parsesTo abilities(
        static(Mechanic.Prevention(
            EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self)), combat = true),
            additional = Instructions(steps = listOf(
                move(Objects.LibraryCards(Players.You, Value.EventAmount, fromTop = true), Zone.Exile, postBind = "exiled"))))),
    )

    // CR 508.3a (once for each creature that attacks), 605.1a (a mana ability)
    @Test
    fun druidsRepository() = card(
        name = "Grovewardens' Cache",
        cost = "{1}{G}{G}",
        type = "Enchantment",
        text = """
            Whenever a creature you control attacks, put a charge counter on this enchantment.
            Remove a charge counter from this enchantment: Add one mana of any color.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Attack(creatureYouControl)), counters(Objects.Self, kind = charge)),
        activated(cost(CostPart.RemoveCounters(charge, n(1), from = CostObjects.Self)),
            doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.You))),
    )

    // CR 510.3a, 700.4: any player's creature that dies
    @Test
    fun havengulVampire() = card(
        name = "Ridgecastle Vampire",
        cost = "{3}{R}",
        type = "Creature — Vampire",
        pt = "2/2",
        text = """
            Whenever this creature deals combat damage to a player, put a +1/+1 counter on it.
            Whenever another creature dies, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        triggered(combatDamageToAPlayer, counters(Objects.Self)),
        triggered(dies(and(another, creature)), counters(Objects.Self)),
    )

    // CR 701.20a, 202.3, 701.13a; played in BfzChunk01DevoidScenariosTest (Pluck the Notion)
    @Test
    fun appetiteForBrains() = card(
        name = "Craving for Memories",
        cost = "{B}",
        type = "Sorcery",
        text = "Target opponent reveals their hand. You choose a card from it with mana value 4 or greater and exile that card.",
    ) parsesTo abilities(
        spell(opponentRevealsHand, youChoose(and(cardFilter, manaValue(Comparison.AtLeast, 4))), move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
            targets = listOf(targetOpponent)),
    )

    // CR 701.21a, 701.20a, 701.9b (any card, a land too), 602.5d
    @Test
    fun corpseTraders() = card(
        name = "Cadaver Hawkers",
        cost = "{3}{B}",
        type = "Creature — Human Rogue",
        pt = "3/3",
        text = "{2}{B}, Sacrifice a creature: Target opponent reveals their hand. You choose a card from it. That player discards that card. Activate only as a sorcery.",
    ) parsesTo abilities(
        activated(cost(mana("{2}{B}"), sacrificeA(creature)),
            opponentRevealsHand,
            youChoose(cardFilter),
            doing(Effect.Discard(Players.Target("opponent"), n(1), ObjectFilter.Any, objects = Objects.Bound("chosen"))),
            targets = listOf(targetOpponent), rules = asSorcery),
    )

    // CR 701.13a, 611.2a, 118.9; played in HouChunk05EternalizeScenariosTest (Vorthax, God-Tyrant)
    @Test
    fun stolenGoods() = card(
        name = "Filched Wares",
        cost = "{3}{U}",
        type = "Sorcery",
        text = "Target opponent exiles cards from the top of their library until they exile a nonland card. Until end of turn, you may cast that card without paying its mana cost.",
    ) parsesTo abilities(
        spell(
            doing(Effect.RevealUntil(nonland, Players.Target("opponent"), n(1), reveal = false, into = Zone.Exile, foundBind = "found")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, withoutPaying = true, holder = PlayerFilter.You)),
                Affected.Objects(Objects.Bound("found")), Duration.EndOfTurn)),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 701.26a, 502.3; played in VowChunk12RestrictionsScenariosTest
    @Test
    fun cripplingChill() = card(
        name = "Paralyzing Frost",
        cost = "{2}{U}",
        type = "Instant",
        text = """
            Tap target creature. It doesn't untap during its controller's next untap step.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(tapIt(target("creature")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creature"))))),
            draw(1),
            targets = listOf(slot("creature", creature))),
    )

    // CR 608.2c: whether it is a Zombie is asked as the ability resolves
    @Test
    fun holyJusticiar() = card(
        name = "Vesper Justiciar",
        cost = "{3}{W}",
        type = "Creature — Human Cleric",
        pt = "2/1",
        text = "{2}{W}, {T}: Tap target creature. If that creature is a Zombie, exile it.",
    ) parsesTo abilities(
        activated(cost(mana("{2}{W}"), tap),
            tapIt(target("creature")),
            ifThen(Condition.ObjectMatches(target("creature"), sub("Zombie")), move(target("creature"), Zone.Exile, postBind = "exiled")),
            targets = listOf(slot("creature", creature))),
    )

    // CR 603.6a, 608.2d (tap or untap is chosen as it resolves)
    @Test
    fun captainOfTheMists() = card(
        name = "Skipper of the Fog",
        cost = "{2}{U}",
        type = "Creature — Human Wizard",
        pt = "2/3",
        text = """
            Whenever another Human you control enters, untap this creature.
            {1}{U}, {T}: You may tap or untap target permanent.
        """,
    ) parsesTo abilities(
        triggered(enters(and(another, sub("Human"), you)), untapIt(Objects.Self)),
        activated(cost(mana("{1}{U}"), tap),
            Step.May(listOf(
                Step.Choose(Choice.Option(listOf("tap", "untap")), bind = "tapOrUntap", chooser = Players.You),
                ifThen(Condition.Chose("tapOrUntap", "tap"), tapIt(target("permanent")), otherwise = listOf(untapIt(target("permanent")))),
            ), Players.You),
            targets = listOf(slot("permanent", permanentFilter))),
    )
}
