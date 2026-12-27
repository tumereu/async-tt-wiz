package arcanum.parser.sets.akh

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.CopyException
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.ObjectMark
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Trigger
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * AKH chunk 04: embalm (CR 702.128a): "[Cost], Exile this card from your graveyard: Create a token that's a copy of this card, except
 * it's white, it has no mana cost, and it's a Zombie in addition to its other types. Activate only as a sorcery." The reminder text is
 * read as the keyword alone. Beside it: abilities about creature tokens, targeting triggers, and a clone that keeps embalm's exceptions
 * when it is an embalmed token (CR 702.128b).
 */
class AkhChunk04EmbalmTest {
    private fun embalm(cost: String) = Keyword.Embalm(manaCost(cost))
    private val creatureTokenYouControl = and(creature, token, you)

    // CR 603.2, 603.2e: becoming the target of any spell or ability, the first such event each turn only; CR 701.6a: that spell or
    // ability (the event's source) is countered
    @Test
    fun runewardSphinx() = card(
        name = "Runeward Sphinx",
        cost = "{3}{U}{U}",
        type = "Creature — Sphinx",
        pt = "5/3",
        text = """
            Flying
            Whenever this creature becomes the target of a spell or ability for the first time each turn, counter that spell or ability.
            Embalm {5}{U}{U} ({5}{U}{U}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a white Zombie Sphinx with no mana cost. Embalm only as a sorcery.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(Trigger.On(listOf(EventPattern.BecomesTarget(ObjectFilter.Is(Objects.Self), by = ObjectFilter.Any)), nthThisTurn = 1),
            doing(Effect.Counter(Objects.EventObject(EventRole.Source)))),
        embalm("{5}{U}{U}"),
    )

    // CR 614.1c (enters as a copy), 707.9b (its exceptions); 702.128b: no mana cost, white and a Zombie only when it is an embalmed token
    @Test
    fun vizierOfBorrowedFaces() = card(
        name = "Vizier of Borrowed Faces",
        cost = "{2}{U}{U}",
        type = "Creature — Shapeshifter Cleric",
        pt = "0/0",
        text = """
            You may have this creature enter as a copy of any creature on the battlefield, except if this creature was embalmed, the token has no mana cost, it's white, and it's a Zombie in addition to its other types.
            Embalm {3}{U}{U}
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersAsCopy(of = creature, optional = true, except = listOf(CopyException.IfMarked(ObjectMark.Embalmed, listOf(
                CopyException.ManaCostOf(null),
                CopyException.Colors(listOf(ColorRef.Literal(Color.White))),
                CopyException.Types(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Zombie")))),
            ))))))),
            affects = Affected.Objects(Objects.Self)),
        embalm("{3}{U}{U}"),
    )

    // CR 603.5 (you may), 610.3 (until this creature leaves the battlefield), 115.1 (a nonland permanent of any opponent)
    @Test
    fun angelOfEdicts() = card(
        name = "Angel of Edicts",
        cost = "{3}{W}{W}",
        type = "Creature — Angel",
        pt = "3/4",
        text = """
            Flying
            When this creature enters, you may exile target nonland permanent an opponent controls until this creature leaves the battlefield.
            Embalm {5}{W} ({5}{W}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a white Zombie Angel with no mana cost. Embalm only as a sorcery.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf,
            Step.May(listOf(doing(Effect.Move(target("permanent"), Destination(Zone.Exile), untilLeaves = Objects.Self))), player = Players.You),
            targets = listOf(slot("permanent", and(nonland, permanentFilter, opponents)))),
        embalm("{5}{W}"),
    )

    // CR 603.6a, 111.1: a creature token entering under your control (this card's embalmed token too)
    @Test
    fun unguentPriest() = card(
        name = "Unguent Priest",
        cost = "{1}{W}",
        type = "Creature — Human Cleric",
        pt = "1/3",
        text = """
            Whenever a creature token you control enters, you gain 1 life.
            Embalm {3}{W} ({3}{W}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a white Zombie Human Cleric with no mana cost. Embalm only as a sorcery.)
        """,
    ) parsesTo abilities(
        triggered(enters(creatureTokenYouControl), gainLife(1)),
        embalm("{3}{W}"),
    )

    // CR 702.128a
    @Test
    fun avenPostulant() = card(
        name = "Aven Postulant",
        cost = "{3}{U}",
        type = "Creature — Bird Warrior",
        pt = "3/2",
        text = """
            Flying
            Embalm {6}{U} ({6}{U}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a white Zombie Bird Warrior with no mana cost. Embalm only as a sorcery.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        embalm("{6}{U}"),
    )

    // CR 613.1f (abilities granted in layer 6), 111.1
    @Test
    fun avenGustHerald() = card(
        name = "Aven Gust Herald",
        cost = "{2}{W}{U}",
        type = "Creature — Bird Warrior",
        pt = "2/3",
        text = """
            Flying, vigilance
            Creature tokens you control have flying and vigilance.
            Embalm {4}{W}{U} ({4}{W}{U}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a white Zombie Bird Warrior with no mana cost. Embalm only as a sorcery.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Vigilance,
        static(has(Keyword.Flying, Keyword.Vigilance), affects = Objects.Each(creatureTokenYouControl)),
        embalm("{4}{W}{U}"),
    )

    // CR 603.12 (when you do), 608.2h: the sacrificed creature's power as it last existed
    @Test
    fun heartRenderManticore() = card(
        name = "Heart-Render Manticore",
        cost = "{2}{R}{R}",
        type = "Creature — Manticore",
        pt = "4/3",
        text = """
            When this creature enters, you may sacrifice another creature. When you do, this creature deals damage equal to that creature's power to any target.
            Embalm {5}{R} ({5}{R}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a white Zombie Manticore with no mana cost. Embalm only as a sorcery.)
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Pay(cost(sacrificeA(and(another, creature), preBind = "sacrificed")), payer = Players.You, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(reflexive(damage(power(Objects.Bound("sacrificed")), toAny), targets = listOf(anyTarget))))),
        embalm("{5}{R}"),
    )

    // CR 702.128a
    @Test
    fun reveredHydra() = card(
        name = "Revered Hydra",
        cost = "{5}{G}",
        type = "Creature — Snake Hydra",
        pt = "6/6",
        text = """
            Trample
            Embalm {3}{G} ({3}{G}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a white Zombie Snake Hydra with no mana cost. Embalm only as a sorcery.)
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        embalm("{3}{G}"),
    )

    // CR 603.2 (becomes the target of a spell), 701.21a
    @Test
    fun labyrinthSentinel() = card(
        name = "Labyrinth Sentinel",
        cost = "{1}{U}",
        type = "Creature — Illusion Warrior",
        pt = "2/3",
        text = """
            When this creature becomes the target of a spell, sacrifice it.
            Embalm {3}{U} ({3}{U}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a white Zombie Illusion Warrior with no mana cost. Embalm only as a sorcery.)
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.BecomesTarget(ObjectFilter.Is(Objects.Self), by = spellFilter)), doing(Effect.Sacrifice(Objects.Self, by = Players.You))),
        embalm("{3}{U}"),
    )

    // CR 702.15a, 702.128a
    @Test
    fun hallowedCat() = card(
        name = "Hallowed Cat",
        cost = "{W}",
        type = "Creature — Cat",
        pt = "1/1",
        text = """
            Lifelink
            Embalm {W} ({W}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a white Zombie Cat with no mana cost. Embalm only as a sorcery.)
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        embalm("{W}"),
    )

    // CR 702.128a: embalm alone
    @Test
    fun rahFieldSkirmisher() = card(
        name = "Rah-Field Skirmisher",
        cost = "{1}{U}",
        type = "Creature — Snake Warrior",
        pt = "2/1",
        text = """
            Embalm {3}{U} ({3}{U}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a white Zombie Snake Warrior with no mana cost. Embalm only as a sorcery.)
        """,
    ) parsesTo abilities(
        embalm("{3}{U}"),
    )

    // CR 507.1 (beginning of combat), 115.1 (a creature token you control), 509.1b (can't be blocked this turn)
    @Test
    fun temmokVizierOfKheperet() = card(
        name = "Temmok, Vizier of Kheperet",
        cost = "{W}{U}",
        type = "Legendary Creature — Human Cleric",
        pt = "2/2",
        text = """
            At the beginning of combat on your turn, target creature token you control gets +1/+1 until end of turn and can't be blocked this turn.
            Embalm {3}{W}{U} ({3}{W}{U}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a white Zombie Human Cleric with no mana cost. Embalm only as a sorcery.)
        """,
    ) parsesTo abilities(
        triggered(beginningOfCombatOnYourTurn, pump(target("token"), 1, 1, Mechanic.CantBeBlocked), targets = listOf(slot("token", creatureTokenYouControl))),
        embalm("{3}{W}{U}"),
    )

    // CR 509.1a: one additional creature blocked
    @Test
    fun truebrandDuelist() = card(
        name = "Truebrand Duelist",
        cost = "{1}{W}",
        type = "Creature — Human Warrior",
        pt = "2/2",
        text = """
            This creature can block an additional creature each combat.
            Embalm {2}{W} ({2}{W}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a white Zombie Human Warrior with no mana cost. Embalm only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(Mechanic.CanBlockAdditional(1)),
        embalm("{2}{W}"),
    )

    // CR 702.20a, 702.128a
    @Test
    fun unbendingInitiate() = card(
        name = "Unbending Initiate",
        cost = "{2}{W}",
        type = "Creature — Human Warrior",
        pt = "3/2",
        text = """
            Vigilance
            Embalm {4}{W} ({4}{W}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a white Zombie Human Warrior with no mana cost. Embalm only as a sorcery.)
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        embalm("{4}{W}"),
    )
}
