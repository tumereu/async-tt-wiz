package arcanum.parser.sets.dom

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostChange
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Dominaria chunk 05: returns chosen by each player and from what was put into a graveyard this turn (CR 101.4, 608.2d), a search for a plain
 * number of cards (CR 701.23d), abilities an opponent controls that can't target (CR 115.1, 113.8), "if that spell was kicked" in a cast trigger
 * (CR 603.4, 702.33d), a player's life total set to half their starting life (CR 119.5, 103.4), the choice an activated ability reads after its
 * cost sacrificed the source (CR 607.2d), Equipment destroyed at end of combat (CR 603.7c), and life gained because of a spell (CR 119.9, 702.15b).
 */
class DomChunk05ReturnsAndTriggersTest {
    private val sagaReminder = "(As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)"
    private val kickedSpell = Condition.Paid(Keyword.Kicker.Kind, times = 1, of = Objects.EventObject(EventRole.Object))
    private fun colored(color: Color) = ObjectFilter.OfColor(ColorRef.Literal(color))

    // CR 101.4, 608.2d: each player chooses two land cards from their own graveyard (all of them when fewer, CR 609.3), in turn order, then all
    // of them return at once (CR 608.2f), each under the control of the player who returned it
    @Test
    fun theRuinOfAldermoor() = card(
        name = "The Ruin of Aldermoor",
        cost = "{5}{W}",
        type = "Enchantment — Saga",
        text = """
            $sagaReminder
            I — Destroy all lands.
            II, III — Each player returns two land cards from their graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        chapter(1, destroy(Objects.Each(land))),
        chapters(listOf(2, 3), Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), "player", together = true, steps = listOf(
            Step.Choose(Choice.Objects(and(land, inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Bound("player")))), n(2), n(2)),
                bind = "chosen", chooser = Players.Bound("player")),
            move(Objects.Bound("chosen"), Zone.Battlefield)))),
    )

    // CR 400.7: each creature card that is in your graveyard as the new object it became there this turn, whatever zone it came from
    @Test
    fun vessaTheAshenHerald() = card(
        name = "Vessa, the Ashen Herald",
        cost = "{3}{B}{R}",
        type = "Legendary Creature — Human Warrior",
        pt = "3/3",
        text = """
            Flash
            When Vessa enters, return to your hand all creature cards in your graveyard that were put there from anywhere this turn.
            Other creatures you control have haste.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf, move(Objects.Each(ObjectFilter.And(listOf(creature) + yourGraveyard +
            ObjectFilter.ThisTurn(EventPattern.ZoneChange(ObjectFilter.Any, to = Zone.Graveyard), role = EventRole.After))), Zone.Hand)),
        static(has(Keyword.Haste), affects = Objects.Each(and(another, creature, you))),
    )

    // CR 701.23d: searched for a number of cards alone, two are found when the library has two; CR 701.23e: not revealed; then one of them
    // into the hand and the other into the graveyard, as you choose
    @Test
    fun grimApportioning() = card(
        name = "Grim Apportioning",
        cost = "{3}{B}{B}",
        type = "Sorcery",
        text = "Search your library for two cards. Put one into your hand and the other into your graveyard. Then shuffle.",
    ) parsesTo abilities(
        spell(
            search(ObjectFilter.Any, max = 2),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("found")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand),
            move(Objects.Except(Objects.Bound("found"), Objects.Bound("chosen")), Zone.Graveyard),
            shuffle,
        ),
    )

    // CR 115.1, 113.8: no ability an opponent controls can target it (activated or triggered), whatever its source; spells can
    @Test
    fun tamsinOrrasHeir() = card(
        name = "Tamsin, Orra's Heir",
        cost = "{G}{W}",
        type = "Legendary Creature — Human Warrior",
        pt = "0/0",
        text = """
            Tamsin can't be the target of abilities your opponents control.
            Tamsin gets +1/+1 for each creature you control.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeTargeted(by = and(ObjectFilter.Category(ObjectCategory.StackAbility), opponents))),
        static(Mechanic.ModifyPowerToughness(count(creatureYouControl), count(creatureYouControl))),
    )

    // CR 603.4, 702.33d: an intervening if about the spell that was cast, not about this creature
    @Test
    fun cinderstoneRaider() = card(
        name = "Cinderstone Raider",
        cost = "{1}{R}",
        type = "Creature — Goblin Warrior",
        pt = "2/2",
        text = "Whenever you cast a spell, if that spell was kicked, this creature gets +1/+1 and gains menace until end of turn. (It can't be blocked except by two or more creatures.)",
    ) parsesTo abilities(
        triggered(youCast(ObjectFilter.Any), pump(Objects.Self, 1, 1, has(Keyword.Menace)), interveningIf = kickedSpell),
    )

    // CR 603.4, 702.33d; CR 608.2c: the counter first, then damage counting every +1/+1 counter on it, the new one included
    @Test
    fun orielTheKindlebow() = card(
        name = "Oriel, the Kindlebow",
        cost = "{1}{R}{G}",
        type = "Legendary Creature — Elf Archer",
        pt = "3/3",
        text = """
            Trample
            Whenever you cast a spell, if that spell was kicked, put a +1/+1 counter on Oriel, then Oriel deals damage equal to the number of +1/+1 counters on it to each opponent.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(youCast(ObjectFilter.Any), counters(Objects.Self),
            damage(Value.Of(NumericProperty.Counters(p1p1), Objects.Self, Combine.Single), eachOpponent), interveningIf = kickedSpell),
    )

    // CR 119.5: the player gains or loses the difference; CR 103.4: half their starting life total; CR 115.1: up to one target player
    @Test
    fun moraghHungerEmbodied() = card(
        name = "Moragh, Hunger Embodied",
        cost = "{6}{B}{B}",
        type = "Legendary Creature — Avatar",
        pt = "7/6",
        text = """
            As an additional cost to cast this spell, you may sacrifice any number of creatures. This spell costs {2} less to cast for each creature sacrificed this way.
            When Moragh enters, up to one target player's life total becomes half their starting life total, rounded down.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(
            Mechanic.AdditionalCost(cost = Cost(listOf(CostPart.Sacrifice(CostObjects.Choose(creature, count = null), preBind = "sacrificed")))),
            Mechanic.CostChange(what = ObjectFilter.Is(Objects.Self), change = CostChange.Less(ManaCost.parse("{2}")!!, times = Value.Count(Objects.Bound("sacrificed"))))),
            affects = Affected.Objects(Objects.Self)),
        triggered(entersSelf, doing(Effect.SetLife(Players.Target("player"), Value.Half(Value.StartingLife(Players.Target("player")), roundUp = false))),
            targets = listOf(TargetSlot("player", TargetKind.Players(PlayerFilter.Any), min = n(0), max = n(1)))),
    )

    // CR 607.2d: the creature chosen as it entered, read by the ability after its cost sacrificed this creature (its last known information,
    // CR 113.7a); not a target (CR 115.1)
    @Test
    fun steadfastRetainer() = card(
        name = "Steadfast Retainer",
        cost = "{W}",
        type = "Creature — Human Knight",
        pt = "2/1",
        text = """
            As this creature enters, choose another creature you control.
            Sacrifice this creature: The chosen creature gains indestructible until end of turn.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.AsEnters(listOf(Step.Choose(Choice.Objects(and(another, creature, you), n(1), n(1)), bind = "chosen",
                chooser = Players.You, remember = true)))))), affects = Affected.Objects(Objects.Self)),
        activated(cost(sacrificeSelf), gains(Objects.Remembered("chosen"), Keyword.Indestructible)),
    )

    // CR 509.3c, 509.3d: once for each equipped creature it blocks or that blocks it (a creature with an Equipment attached, CR 301.5a); CR 603.7c:
    // that creature named as the block trigger resolves; the Equipment attached to it as the delayed trigger resolves (as it last existed if it
    // has left the battlefield, CR 608.2h)
    @Test
    fun rustgorgeSlime() = card(
        name = "Rustgorge Slime",
        cost = "{1}{G}",
        type = "Creature — Ooze",
        pt = "2/2",
        text = "Whenever this creature blocks or becomes blocked by an equipped creature, destroy all Equipment attached to that creature at end of combat.",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(
            EventPattern.Block(ObjectFilter.Is(Objects.Self), and(creature, ObjectFilter.Attached(attachments = equipment)), perAttacker = true),
            EventPattern.BecomesBlocked(ObjectFilter.Is(Objects.Self), and(creature, ObjectFilter.Attached(attachments = equipment)), perBlocker = true))),
            Step.Bind(Objects.EventObject(EventRole.OtherCombatant), "event other-combatant"),
            Step.Bind(Objects.EventObject(EventRole.Object), "event object"),
            doing(Effect.CreateDelayedTrigger(Trigger.On(EventPattern.StepBegins(TurnStep.EndOfCombat, PlayerFilter.Any)), Instructions(steps = listOf(
                destroy(Objects.AttachmentsOf(Objects.Bound("event other-combatant"), equipment))))))),
    )

    // CR 702.15b: lifelink for the red ones (CR 105.2); CR 119.9, 603.2: each gain of life a white instant or sorcery spell causes, by its
    // effect or by damage it deals with lifelink; CR 115.4: "target creature or player" is no planeswalker or battle
    @Test
    fun emberhymnAndDawncaller() = card(
        name = "Emberhymn and Dawncaller",
        cost = "{4}{R}{W}",
        type = "Legendary Creature — Minotaur Cleric",
        pt = "4/6",
        text = """
            Red instant and sorcery spells you control have lifelink.
            Whenever a white instant or sorcery spell causes you to gain life, Emberhymn and Dawncaller deals 3 damage to target creature or player.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Lifelink), affects = Objects.Each(and(or(and(colored(Color.Red), instant, spellFilter), and(colored(Color.Red), sorcery, spellFilter)), you))),
        triggered(on(EventPattern.GainLife(PlayerFilter.You, causedBy = or(and(colored(Color.White), instant, spellFilter), and(colored(Color.White), sorcery, spellFilter)))),
            damage(3, Recipients(target = "creature or player")),
            targets = listOf(TargetSlot("creature or player", TargetKind.Either(creature, PlayerFilter.Any), min = n(1), max = n(1)))),
    )
}
