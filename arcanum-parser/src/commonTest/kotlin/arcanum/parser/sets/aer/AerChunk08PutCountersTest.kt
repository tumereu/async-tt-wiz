package arcanum.parser.sets.aer

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AER chunk 08: the cards that put +1/+1 counters. The invented names carry the oracle text of the real cards. */
class AerChunk08PutCountersTest {
    private val creatureSlot = slot("creature", creature)

    // CR 603.4 (intervening "if"), 205.3j (Ajani is a planeswalker type)
    @Test
    fun pridewatchRunner() = card(
        name = "Pridewatch Runner",
        cost = "{1}{G}",
        type = "Creature — Elf Soldier",
        text = """
            Trample
            At the beginning of combat on your turn, if you control an Ajani planeswalker, put a +1/+1 counter on this creature.
        """,
        pt = "2/2",
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(beginningOfCombatOnYourTurn, counters(Objects.Self), interveningIf = youControl(and(sub("Ajani"), planeswalker), atLeast = 1)),
    )

    // CR 606.4 (loyalty costs), 115.6 ("up to one"), 701.20a (reveal until), 401.4 (random order), 608.2h (X, your life total)
    @Test
    fun ajaniPrideShepherd() = card(
        name = "Ajani, Pride Shepherd",
        cost = "{4}{G}{W}",
        type = "Legendary Planeswalker — Ajani",
        text = """
            [+2]: Put two +1/+1 counters on up to one target creature.
            [+1]: Reveal cards from the top of your library until you reveal a creature card. Put that card into your hand and the rest on the bottom of your library in a random order.
            [−11]: Put X +1/+1 counters on target creature, where X is your life total. That creature gains trample until end of turn.
        """,
        loyalty = "4",
    ) parsesTo abilities(
        loyalty(2, counters(target("creature"), 2), targets = listOf(slot("creature", creature, min = 0))),
        loyalty(1,
            doing(Effect.RevealUntil(creature, Players.You, n(1), reveal = true, foundBind = "found", restBind = "rest")),
            move(Objects.Bound("found"), Zone.Hand),
            doing(Effect.Move(Objects.Bound("rest"), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
        loyalty(-11, counters(target("creature"), Value.LifeOf(Players.You)), gains(target("creature"), Keyword.Trample),
            targets = listOf(creatureSlot)),
    )

    // CR 701.21a (sacrifice as a cost; nothing says "another"), 602.5d (sorcery timing)
    @Test
    fun backlotScrapper() = card(
        name = "Backlot Scrapper",
        cost = "{2}{B}",
        type = "Creature — Aetherborn Artificer",
        text = "Sacrifice an artifact or creature: Put a +1/+1 counter on this creature. Activate only as a sorcery.",
        pt = "2/2",
    ) parsesTo abilities(
        activated(cost(sacrificeA(or(artifact, creature))), counters(Objects.Self), rules = asSorcery),
    )

    // CR 602.5d (sorcery timing), 603.6c (put into a graveyard from the battlefield, as its own cost too)
    @Test
    fun deviceOfSavagery() = card(
        name = "Device of Savagery",
        cost = "{1}",
        type = "Artifact",
        text = """
            {G}, Sacrifice this artifact: Put a +1/+1 counter on target creature. Activate only as a sorcery.
            When this artifact is put into a graveyard from the battlefield, draw a card.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{G}"), sacrificeSelf), counters(target("creature")), targets = listOf(creatureSlot), rules = asSorcery),
        triggered(diesSelf, draw(1)),
    )

    // CR 118.12, 608.2c: both the counters and the life loss only if an artifact was sacrificed
    @Test
    fun tarnishedInsurgent() = card(
        name = "Tarnished Insurgent",
        cost = "{4}{B}{B}",
        type = "Creature — Aetherborn Artificer",
        text = "When this creature enters, you may sacrifice an artifact. If you do, put two +1/+1 counters on this creature and each opponent loses 2 life.",
        pt = "4/4",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Pay(cost(sacrificeA(artifact)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), counters(Objects.Self, 2), loseLife(2, Players.Each(PlayerFilter.Opponent)))),
    )

    // CR 107.3a (X announced), 205.1b: a "Construct artifact creature" keeps its card types and its subtypes other than creature types
    // (Mechanic.SetTypes.replaceSubtypes replaces only subtypes of the new ones' kind), 611.2a (no duration: indefinitely)
    @Test
    fun foundryQuickening() = card(
        name = "Foundry Quickening",
        cost = "{X}{G}",
        type = "Instant",
        text = "Put X +1/+1 counters on target artifact you control. If it isn't a creature or Vehicle, it becomes a 0/0 Construct artifact creature.",
    ) parsesTo abilities(
        spell(
            counters(target("artifact"), Value.Announced("X")),
            ifThen(Condition.ObjectMatches(target("artifact"), not(or(creature, vehicle))), doing(Effect.ApplyMechanics(listOf(
                Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Construct"))),
                    replaceSubtypes = true),
                Mechanic.SetPowerToughness(n(0), n(0))), Affected.Objects(target("artifact")), Duration.Indefinitely))),
            targets = listOf(slot("artifact", and(artifact, you))),
            announced = listOf("X"),
        ),
    )

    // CR 608.2c: in the order written, so the target you control has a counter by the second instruction
    @Test
    fun artificersBlessing() = card(
        name = "Artificer's Blessing",
        cost = "{3}{G}",
        type = "Instant",
        text = "Put a +1/+1 counter on target creature, then put a +1/+1 counter on each creature you control with a +1/+1 counter on it.",
    ) parsesTo abilities(
        spell(
            counters(target("creature")),
            counters(Objects.Each(and(creature, you, ObjectFilter.HasCounter(p1p1, 1)))),
            targets = listOf(creatureSlot),
        ),
    )

    // CR 603.6a, 601.2f
    @Test
    fun vowOfThePride() = card(
        name = "Vow of the Pride",
        cost = "{G}{W}",
        type = "Legendary Enchantment",
        text = """
            When Vow of the Pride enters, put a +1/+1 counter on each creature you control.
            Planeswalker spells you cast cost {1} less to cast.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, counters(Objects.Each(creatureYouControl))),
        static(Mechanic.CostChange(and(planeswalker, spellFilter, you), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
    )

    // CR 115.6 ("up to two"), 122.1 ("a counter": of any kind), 613.1f, 605.1a (the granted mana ability)
    @Test
    fun nishkaGroveboundRebel() = card(
        name = "Nishka, Grovebound Rebel",
        cost = "{2}{G}",
        type = "Legendary Creature — Elf Druid",
        text = """
            When Nishka enters, put a +1/+1 counter on each of up to two target creatures.
            Each creature you control with a counter on it has "{T}: Add {G}."
        """,
        pt = "2/2",
    ) parsesTo abilities(
        triggered(entersSelf, counters(target("creatures")), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
        static(has(addOne("{G}")), affects = Objects.Each(and(creature, you, ObjectFilter.HasCounter(null, 1)))),
    )

    // CR 700.4 (dies), 701.21a (sacrificing another creature as a cost), 702.12, 611.2a
    @Test
    fun vesenniDeathlessHost() = card(
        name = "Vesenni, Deathless Host",
        cost = "{2}{B}",
        type = "Legendary Creature — Aetherborn Vampire",
        text = """
            Haste
            Whenever a creature an opponent controls dies, put a +1/+1 counter on Vesenni.
            Sacrifice another creature: Vesenni gains indestructible until end of turn.
        """,
        pt = "2/2",
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(dies(creatureOpponentControls), counters(Objects.Self)),
        activated(cost(sacrificeA(and(another, creature))), gains(Objects.Self, Keyword.Indestructible)),
    )
}
