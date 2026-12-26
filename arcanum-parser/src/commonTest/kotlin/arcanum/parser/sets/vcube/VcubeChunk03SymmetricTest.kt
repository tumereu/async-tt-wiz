package arcanum.parser.sets.vcube

import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CopyException
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** VCUBE chunk 03: copies and symmetric effects. */
class VcubeChunk03SymmetricTest {
    private val everyone = Players.Each(PlayerFilter.Any)
    private val player = Players.Bound("player")
    private val green = ObjectFilter.OfColor(ColorRef.Literal(Color.Green))
    private fun controlledBy(player: Players) = ObjectFilter.ControlledBy(PlayerFilter.Is(player))
    private fun handOf(player: Players) = and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(player)))
    private fun entersAsCopy(of: ObjectFilter, vararg except: CopyException) = static(Mechanic.Replacement(
        EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
        modify = listOf(Modification.EntersAsCopy(of, except.toList(), optional = true))))

    /** Every player keeps as many of theirs as the player with the fewest has, then the rest go at once (CR 101.4). */
    private fun keepsAsTheFewest(theirs: ObjectFilter, count: Value, question: String, rest: (Objects) -> Effect): Step {
        val fewest = Value.LeastFor(everyone, count)
        return Step.ForEach(Each.Players(everyone), "player", together = true, steps = listOf(
            Step.Choose(Choice.Objects(theirs, fewest, fewest), bind = "kept", chooser = player, text = question),
            Step.Do(rest(Objects.Except(Objects.Each(theirs), Objects.Bound("kept"))))))
    }

    private fun sacrificesDownToTheFewest(noun: ObjectFilter, question: String) = keepsAsTheFewest(and(noun, controlledBy(player)),
        Value.Count(Objects.Each(and(noun, controlledBy(Players.Tested)))), question) { Effect.Sacrifice(it) }

    // CR 614.1c, 707.9a, 707.9b: the added type and the added ability are part of what is copied
    @Test
    fun glimmerOfAnother() = card(
        name = "Glimmer of Another",
        cost = "{1}{U}",
        type = "Creature — Illusion",
        pt = "0/0",
        text = """
            You may have this creature enter as a copy of any creature on the battlefield, except it's an Illusion in addition to its other types and it has "When this creature becomes the target of a spell or ability, sacrifice it."
        """,
    ) parsesTo abilities(
        entersAsCopy(creature, CopyException.Types(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Illusion")))), CopyException.AddAbilities(listOf(
            triggered(on(EventPattern.BecomesTarget(ObjectFilter.Is(Objects.Self), by = ObjectFilter.Any)), sacrificeIt)))),
    )

    // CR 707.9b: artifact is added to the copied types, none of which is lost
    @Test
    fun cogSkinnedMimic() = card(
        name = "Cog-Skinned Mimic",
        cost = "{3}{U/P}",
        type = "Artifact Creature — Phyrexian Shapeshifter",
        pt = "0/0",
        text = """
            ({U/P} can be paid with either {U} or 2 life.)
            You may have this creature enter as a copy of any artifact or creature on the battlefield, except it's an artifact in addition to its other types.
        """,
    ) parsesTo abilities(
        entersAsCopy(or(artifact, creature), CopyException.Types(add = listOf(CardType.Artifact))),
    )

    // CR 101.4, 101.4a: each player in turn order chooses a card or none, then all of them enter at once
    @Test
    fun unveilTheHoard() = card(
        name = "Unveil the Hoard",
        cost = "{2}{U}",
        type = "Sorcery",
        text = "Each player may put an artifact, creature, enchantment, or land card from their hand onto the battlefield.",
    ) parsesTo abilities(
        spell(Step.ForEach(Each.Players(everyone), "player", together = true, steps = listOf(
            Step.Choose(Choice.Objects(and(or(artifact, creature, enchantment, land), handOf(player)), n(0), n(1)), bind = "chosen", chooser = player),
            move(Objects.Bound("chosen"), Zone.Battlefield),
        ))),
    )

    // CR 118.12a, 118.7: the mana cost of the creature put onto the battlefield, reduced
    @Test
    fun blinkIntoBeing() = card(
        name = "Blink Into Being",
        cost = "{1}{U}",
        type = "Instant",
        text = "You may put a creature card from your hand onto the battlefield. If you do, sacrifice it unless you pay its mana cost reduced by {2}.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Objects(and(creature, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield, postBind = "put"),
            ifThen(Condition.NonEmpty("put"),
                Step.Pay(cost(CostPart.ManaCostOf(Objects.Bound("put"), less = ManaCost.parse("{2}"))), payer = Players.You, bind = "paid"),
                ifThen(Condition.Not(Condition.Did("paid")), Step.Do(Effect.Sacrifice(Objects.Bound("put"), by = Players.You)))),
        ),
    )

    // CR 601.2b, 601.2h, 701.23a
    @Test
    fun verdantSuccessionRite() = card(
        name = "Verdant Succession Rite",
        cost = "{2}{G}{G}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, sacrifice a green creature.
            Search your library for a green creature card, put it onto the battlefield, then shuffle.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(and(green, creature))))),
        spell(search(and(green, creature)), move(Objects.Bound("found"), Zone.Battlefield), shuffle),
    )

    // CR 603.3d, 601.2c: the player whose upkeep it is chooses the target and decides; 608.2b: nothing is done to the target
    @Test
    fun covenantOfTheThicket() = card(
        name = "Covenant of the Thicket",
        cost = "{1}{G}",
        type = "Enchantment",
        text = """
            At the beginning of each player's upkeep, that player chooses target player who controls more creatures than they do and is their opponent. The first player may reveal cards from the top of their library until they reveal a creature card. If the first player does, that player puts that card onto the battlefield and all other cards revealed this way into their graveyard.
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Any),
            ifThen(Condition.TargetsLegal(listOf("player")), Step.May(player = Players.EventPlayer, steps = listOf(
                Step.Do(Effect.RevealUntil(creature, Players.EventPlayer, n(1), reveal = true, foundBind = "found", restBind = "rest")),
                Step.Simultaneously(listOf(
                    Step.Do(Effect.Move(Objects.Bound("found"), Destination(Zone.Battlefield, controller = Players.EventPlayer))),
                    move(Objects.Bound("rest"), Zone.Graveyard)))))),
            targets = listOf(TargetSlot("player", TargetKind.Players(PlayerFilter.And(listOf(
                PlayerFilter.Not(PlayerFilter.Is(Players.EventPlayer)),
                PlayerFilter.Where(Condition.Compare(Value.Count(Objects.Each(and(creature, controlledBy(Players.Tested)))), Comparison.Greater,
                    Value.Count(Objects.Each(and(creature, controlledBy(Players.EventPlayer))))))))),
                n(1), n(1), chosenBy = PlayerFilter.Is(Players.EventPlayer)))),
    )

    // CR 702.32a, 607.2a, 110.2a: every card it exiled returns at once under its owner's control
    @Test
    fun rippleOfStolenHours() = card(
        name = "Ripple of Stolen Hours",
        cost = "{2}{W}{W}",
        type = "Enchantment",
        text = """
            Fading 5 (This enchantment enters with five fade counters on it. At the beginning of your upkeep, remove a fade counter from it. If you can't, sacrifice it.)
            Remove a fade counter from this enchantment: Exile target creature.
            When this enchantment leaves the battlefield, each player returns to the battlefield all cards they own exiled with it.
        """,
    ) parsesTo abilities(
        Keyword.Fading(5),
        activated(cost(CostPart.RemoveCounters(CounterKind.Named("fade"), n(1), arcanum.api.CostObjects.Self)),
            move(target("creature"), Zone.Exile, postBind = "exiled"), Step.Do(Effect.Remember("exiled", Objects.Bound("exiled"))),
            targets = listOf(slot("creature", creature))),
        triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield)),
            move(Objects.Remembered("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Remembered("exiled")))),
    )

    // CR 608.2c, 101.4, 101.4a: lands, then cards in hand, then creatures, each counted as its own step starts
    @Test
    fun evenTheScales() = card(
        name = "Even the Scales",
        cost = "{1}{W}",
        type = "Sorcery",
        text = "Each player chooses a number of lands they control equal to the number of lands controlled by the player who controls the fewest, then sacrifices the rest. Players discard cards and sacrifice creatures the same way.",
    ) parsesTo abilities(
        spell(
            sacrificesDownToTheFewest(land, "Choose the lands you keep."),
            keepsAsTheFewest(handOf(player), Value.HandSize(Players.Tested), "Choose the cards in your hand you keep.") {
                Effect.Discard(player, n(1), ObjectFilter.Any, objects = it)
            },
            sacrificesDownToTheFewest(creature, "Choose the creatures you keep."),
        ),
    )

    // The first sentence alone, of other permanents
    @Test
    fun levelTheWorkshops() = card(
        name = "Level the Workshops",
        cost = "{2}{W}",
        type = "Sorcery",
        text = "Each player chooses a number of artifacts they control equal to the number of artifacts controlled by the player who controls the fewest, then sacrifices the rest.",
    ) parsesTo abilities(spell(sacrificesDownToTheFewest(artifact, "Choose the artifacts you keep.")))
}
