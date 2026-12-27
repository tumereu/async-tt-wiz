package arcanum.parser.sets.mh1

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** MH1 chunk 05a: overload (an exile whose creatures' controllers search for basic lands, a discard, a type-setting, a pump; CR 702.96),
 * splice onto instant or sorcery (CR 702.47), "if it exploited that creature" (CR 702.110b) and a self type-setting with keywords.
 * Invented names, the real oracle text. */
class Mh1Chunk05aOverloadSpliceTest {
    private val overloadReminder = "(You may cast this spell for its overload cost. If you do, change \"target\" in its text to \"each.\")"
    private fun spliceLine(cost: String) = "Splice onto instant or sorcery $cost (As you cast an instant or sorcery spell, you may reveal this card " +
        "from your hand and pay its splice cost. If you do, add this card's effects to that spell.)"
    private val notYours = ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You))
    private val instantOrSorcery = or(instant, sorcery)

    /** The exile, then each player who controlled an exiled creature (as it last existed, CR 608.2h) searches for one basic land per such
     * creature; the players search in turn order and put the cards onto the battlefield at once (CR 101.4, 701.23). */
    private fun exileThenSearch(exiled: Objects): List<Step> {
        fun theirs(player: Players) = Objects.Where(Objects.Bound("exiled"), and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(player))))
        val who = PlayerFilter.Where(Condition.Compare(Value.Count(theirs(Players.Tested)), Comparison.AtLeast, n(1)))
        val player = Players.Bound("player")
        return listOf(
            Step.Do(Effect.Move(exiled, Destination(Zone.Exile), preBind = "exiled", arrivedOnly = true)),
            Step.ForEach(Each.Players(Players.Each(who)), "player", listOf(
                Step.Do(Effect.Search(player, basicLand(), max = Value.Count(theirs(player)), zones = listOf(Zone.Library), bind = "found", searcher = player)),
                Step.Do(Effect.Move(Objects.Bound("found"), Destination(Zone.Battlefield, tapped = true, controller = player))),
                Step.Do(Effect.Shuffle(player))), together = true),
        )
    }

    // CR 702.96b (overloaded: each creature you don't control), 608.2h, 101.4, 701.23
    @Test
    fun windsOfAbandon() = card(
        name = "Gales of Forsaking",
        cost = "{1}{W}",
        type = "Sorcery",
        text = """
            Exile target creature you don't control. For each creature exiled this way, its controller searches their library for a basic land card. Those players put those cards onto the battlefield tapped, then shuffle.
            Overload {4}{W}{W} $overloadReminder
        """,
    ) parsesTo abilities(
        spell(*exileThenSearch(target("creature")).toTypedArray(), targets = listOf(slot("creature", and(creature, notYours)))),
        Keyword.Overload(manaCost("{4}{W}{W}"), Instructions(steps = exileThenSearch(Objects.Each(and(creature, notYours))))),
    )

    // CR 702.96b: overloaded, each player discards, the caster too
    @Test
    fun mindRake() = card(
        name = "Thought Harrow",
        cost = "{2}{B}",
        type = "Sorcery",
        text = """
            Target player discards two cards.
            Overload {1}{B} $overloadReminder
        """,
    ) parsesTo abilities(
        spell(discard(2, Players.Target("player")), targets = listOf(targetPlayer)),
        Keyword.Overload(manaCost("{1}{B}"), Instructions(steps = listOf(discard(2, Players.Each(PlayerFilter.Any))))),
    )

    // CR 205.1b (its creature types replaced), 105.3 (green only), 613.4b (base power and toughness), 702.96b
    @Test
    fun scaleUp() = card(
        name = "Wurmform Surge",
        cost = "{G}",
        type = "Sorcery",
        text = """
            Until end of turn, target creature you control becomes a green Wurm with base power and toughness 6/4.
            Overload {4}{G}{G} $overloadReminder
        """,
    ) parsesTo abilities(
        spell(wurm(target("creature")), targets = listOf(slot("creature", creatureYouControl))),
        Keyword.Overload(manaCost("{4}{G}{G}"), Instructions(steps = listOf(wurm(Objects.Each(creatureYouControl))))),
    )

    private fun wurm(objects: Objects) = untilEndOfTurn(objects, Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Wurm"))), replaceSubtypes = true),
        Mechanic.SetColors(listOf(ColorRef.Literal(Color.Green))), Mechanic.SetPowerToughness(n(6), n(4)))

    // CR 613.4c, 702.96b
    @Test
    fun stirringAddress() = card(
        name = "Stirring Harangue",
        cost = "{1}{W}",
        type = "Instant",
        text = """
            Target creature you control gets +2/+2 until end of turn.
            Overload {5}{W} $overloadReminder
        """,
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 2), targets = listOf(slot("creature", creatureYouControl))),
        Keyword.Overload(manaCost("{5}{W}"), Instructions(steps = listOf(pump(Objects.Each(creatureYouControl), 2, 2)))),
    )

    // CR 702.47a: a spell kind as the splice quality
    @Test
    fun everdream() = card(
        name = "Dreamlinger",
        cost = "{1}{U}",
        type = "Instant",
        text = """
            Draw a card.
            ${spliceLine("{2}{U}")}
        """,
    ) parsesTo abilities(
        spell(draw(1)),
        Keyword.Splice(onto = instantOrSorcery, cost = manaCost("{2}{U}")),
    )

    // CR 702.47a, 111.4 (the token's name is its subtypes)
    @Test
    fun splicersSkill() = card(
        name = "Golemwright's Craft",
        cost = "{2}{W}",
        type = "Sorcery",
        text = """
            Create a 3/3 colorless Phyrexian Golem artifact creature token.
            ${spliceLine("{3}{W}")}
        """,
    ) parsesTo abilities(
        spell(create(creatureToken("Phyrexian Golem", emptyList(), 3, 3, types = listOf(CardType.Artifact, CardType.Creature)))),
        Keyword.Splice(onto = instantOrSorcery, cost = manaCost("{3}{W}")),
    )

    // CR 702.110b (this creature's exploit ability sacrificed the creature that died), 603.10a (that creature as it last existed), 608.2c
    @Test
    fun silumgarScavenger() = card(
        name = "Carrion Drakeling",
        cost = "{4}{B}",
        type = "Creature — Zombie Bird",
        pt = "2/3",
        text = """
            Flying
            Exploit (When this creature enters, you may sacrifice a creature.)
            Whenever another creature you control dies, put a +1/+1 counter on this creature. It gains haste until end of turn if it exploited that creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Exploit,
        triggered(on(EventPattern.ZoneChange(and(another, creature, you), from = Zone.Battlefield, to = Zone.Graveyard)),
            counters(Objects.Self),
            ifThen(Condition.HappenedThisTurn(EventPattern.Exploits(ObjectFilter.Is(Objects.Self), ObjectFilter.Is(Objects.EventObject(EventRole.Before))),
                atLeast = 1, measure = Measure.Events), gains(Objects.Self, Keyword.Haste))),
    )

    // CR 205.1b (its creature types replaced), 613.4b, 613.1f (the keywords it has with it)
    @Test
    fun bogardanDragonheart() = card(
        name = "Emberheart Adept",
        cost = "{2}{R}",
        type = "Creature — Human Shaman",
        pt = "2/2",
        text = "Sacrifice another creature: Until end of turn, this creature becomes a Dragon with base power and toughness 4/4, flying, and haste.",
    ) parsesTo abilities(
        activated(cost(sacrificeA(and(another, creature))), untilEndOfTurn(Objects.Self,
            Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Dragon"))), replaceSubtypes = true),
            Mechanic.SetPowerToughness(n(4), n(4)), has(Keyword.Flying, Keyword.Haste))),
    )
}
