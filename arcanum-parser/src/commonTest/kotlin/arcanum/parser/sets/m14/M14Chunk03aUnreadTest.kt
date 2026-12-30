package arcanum.parser.sets.m14

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2014 chunk 03, the first six cards that didn't read. */
class M14Chunk03aUnreadTest {
    private fun entersWith(amount: Value) = static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
        modify = listOf(Modification.EntersWithCounters(p1p1, amount))))

    // CR 608.2d: untargeted, the creatures chosen and the counters divided as it resolves, one or more each; CR 603.10a, 608.2h: the counters it had
    // as it last existed on the battlefield; CR 107.3m: the X it was cast with
    @Test
    fun vastwoodHydra() {
        val itsCounters = Value.Of(NumericProperty.Counters(p1p1), Objects.EventObject(EventRole.Before), Combine.Single)
        card(
            name = "Thornroot Hydra",
            cost = "{X}{G}{G}",
            type = "Creature — Hydra",
            pt = "0/0",
            text = """
                This creature enters with X +1/+1 counters on it.
                When this creature dies, you may distribute a number of +1/+1 counters equal to the number of +1/+1 counters on this creature among any number of creatures you control.
            """,
        ) parsesTo abilities(
            entersWith(Value.CastX(Objects.Self)),
            triggered(diesSelf, Step.May(listOf(
                Step.Choose(Choice.Objects(and(creatureYouControl, inZone(Zone.Battlefield)), Value.Min(listOf(n(1), itsCounters)), itsCounters),
                    bind = "chosen", chooser = Players.You),
                doing(Effect.PutCounters(Objects.Bound("chosen"), p1p1, itsCounters, distributed = true)),
            ), Players.You)),
        )
    }

    // CR 614.1c: counted as it enters; CR 119.3: every life gain of its controller this turn, life lost not subtracted
    @Test
    fun voraciousWurm() = card(
        name = "Feastfattened Wurm",
        cost = "{1}{G}",
        type = "Creature — Wurm",
        pt = "2/2",
        text = "This creature enters with X +1/+1 counters on it, where X is the amount of life you've gained this turn.",
    ) parsesTo abilities(
        entersWith(Value.EventsThisTurn(EventPattern.GainLife(PlayerFilter.You), Measure.Amount)),
    )

    // CR 609.7a: the source chosen as the spell resolves, not a target; CR 615.1a, 615.3: every damage of it this turn, to anyone
    @Test
    fun payNoHeed() = card(
        name = "Gesture of Disregard",
        cost = "{W}",
        type = "Instant",
        text = "Prevent all damage a source of your choice would deal this turn.",
    ) parsesTo abilities(
        spell(
            Step.Choose(
                Choice.Objects(or(inZone(Zone.Battlefield), and(inZone(Zone.Stack), ObjectFilter.Category(ObjectCategory.Spell)), inZone(Zone.Command)),
                    min = n(1), max = n(1), orReferredTo = true),
                bind = "source", chooser = Players.You),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Is(Objects.Bound("source")), RecipientFilter()))),
                affects = null, duration = Duration.EndOfTurn)),
        ),
    )

    // CR 608.2c: the later sentence replaces the first change, for the same creature and the same duration, checked as it resolves
    @Test
    fun festeringNewt() = card(
        name = "Pustulent Eft",
        cost = "{B}",
        type = "Creature — Salamander",
        pt = "1/1",
        text = "When this creature dies, target creature an opponent controls gets -1/-1 until end of turn. " +
            "That creature gets -4/-4 instead if you control a creature named Fenbrew Hag.",
    ) parsesTo abilities(
        triggered(diesSelf,
            ifThen(Condition.Exists(and(creature, ObjectFilter.Named("Fenbrew Hag"), you), atLeast = 1),
                pump(target("creature"), -4, -4),
                otherwise = listOf(pump(target("creature"), -1, -1))),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 608.2d: plus or minus chosen as the ability resolves; CR 107.3c: X defined by the text; CR 114.4: the emblem's ability works in the command zone
    @Test
    fun lilianaOfTheDarkRealms() {
        val swamps = count(and(sub("Swamp"), you))
        fun gets(x: Value) = untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(x, x))
        card(
            name = "Ysmira of the Mire",
            cost = "{2}{B}{B}",
            type = "Legendary Planeswalker — Liliana",
            loyalty = "3",
            text = """
                [+1]: Search your library for a Swamp card, reveal it, put it into your hand, then shuffle.
                [−3]: Target creature gets +X/+X or -X/-X until end of turn, where X is the number of Swamps you control.
                [−6]: You get an emblem with "Swamps you control have '{T}: Add {B}{B}{B}{B}.'"
            """,
        ) parsesTo abilities(
            loyalty(1, search(sub("Swamp"), reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle),
            loyalty(-3,
                Step.Choose(Choice.Option(listOf("+X/+X", "-X/-X")), bind = "pt", chooser = Players.You),
                ifThen(Condition.Chose("pt", "+X/+X"), gets(swamps), otherwise = listOf(gets(Value.Times(swamps, -1)))),
                targets = listOf(slot("creature", creature))),
            loyalty(-6, doing(Effect.CreateEmblem(listOf(
                static(has(activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{B}{B}{B}{B}")!!)), Players.You)))),
                    affects = Objects.Each(and(sub("Swamp"), you)))), Players.You))),
        )
    }

    // CR 603.4: the intervening if, about this creature, and so is "it"; CR 613.1f: layer 6; CR 611.2a: no duration, no end
    @Test
    fun guardianOfTheAges() = card(
        name = "Sentinel of Forgotten Ages",
        cost = "{7}",
        type = "Artifact Creature — Golem",
        pt = "7/7",
        text = """
            Defender (This creature can't attack.)
            When a creature attacks you or a planeswalker you control, if this creature has defender, it loses defender and gains trample.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        triggered(on(EventPattern.Attack(creature, target = RecipientFilter(objects = and(ObjectFilter.Type(CardType.Planeswalker), you), players = PlayerFilter.You))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.LoseAbilities(Keyword.Defender.kind), Mechanic.GainAbilities(listOf(Keyword.Trample))),
                Affected.Objects(Objects.Self), Duration.Indefinitely)),
            interveningIf = Condition.ObjectMatches(Objects.Self, kw(Keyword.Defender.kind))),
    )
}
