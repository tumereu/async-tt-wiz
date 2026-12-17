package arcanum.parser.sets.mh1

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** MH1 chunk 06a: damage counted from this object's counters, X damage to everything paid with black mana only, discard on combat damage, an
 * optional discard of any number of land cards counted later, a choice of two pumps, an emblem keeping its owner at 1 life against damage, tokens
 * per nonland card discarded, and a graveyard trigger needing this card to be the only creature card there. Invented names, the real oracle text. */
class Mh1Chunk06aDamageDiscardChoicesTest {

    private val verse = CounterKind.Named("verse")
    private val playerOrPlaneswalker = TargetSlot("player or planeswalker", TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Any),
        min = Value.Fixed(1), max = Value.Fixed(1))

    // CR 603.2 (a cast trigger), 122.1 (the counter put first), 608.2h (the counters on it as the damage is dealt), 115.4 (player or planeswalker)
    @Test
    fun ariaOfFlame() = card(
        name = "Cantata of Cinders",
        cost = "{2}{R}",
        type = "Enchantment",
        text = """
            When this enchantment enters, each opponent gains 10 life.
            Whenever you cast an instant or sorcery spell, put a verse counter on this enchantment, then it deals damage equal to the number of verse counters on it to target player or planeswalker.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, gainLife(10, Players.Each(PlayerFilter.Opponent))),
        triggered(youCast(or(instant, sorcery)),
            counters(Objects.Self, kind = verse),
            damage(Value.Of(NumericProperty.Counters(verse), Objects.Self, Combine.Single), Recipients(target = "player or planeswalker")),
            targets = listOf(playerOrPlaneswalker)),
    )

    // CR 107.3a (X announced as it is activated), 107.3 + 601.2h (only black mana pays for X), 120.2 (one damage event to every creature and player)
    @Test
    fun cryptRats() = card(
        name = "Barrow Vermin",
        cost = "{2}{B}",
        type = "Creature — Rat",
        pt = "1/1",
        text = "{X}: This creature deals X damage to each creature and each player. Spend only black mana on X.",
    ) parsesTo abilities(
        Ability.Activated(cost(CostPart.Mana(ManaCost.parse("{X}")!!, xColors = listOf(Color.Black))), Instructions(
            steps = listOf(damage(Value.Announced(name = "X"), Recipients(objects = Objects.Each(creature), players = Players.Each(PlayerFilter.Any)))),
            announced = listOf("X")), anyTime),
    )

    // CR 510.2 (combat damage to a player), 701.9a (that player discards two cards of their choice), 603.2 (the end step of every turn)
    @Test
    fun lightningSkelemental() = card(
        name = "Stormbone Revenant",
        cost = "{B}{R}{R}",
        type = "Creature — Elemental Skeleton",
        pt = "6/1",
        text = """
            Trample, haste
            Whenever this creature deals combat damage to a player, that player discards two cards.
            At the beginning of the end step, sacrifice this creature.
        """,
    ) parsesTo abilities(
        Keyword.Trample, Keyword.Haste,
        triggered(combatDamageToAPlayer, discard(2, Players.EventPlayer)),
        triggered(stepBegins(TurnStep.End, PlayerFilter.Any), Step.Do(Effect.Sacrifice(Objects.Self, by = Players.You))),
    )

    // CR 701.9a (you choose the land cards, none allowed), 608.2c ("that many" is the number discarded), 122.1
    @Test
    fun nantukoCultivator() = card(
        name = "Loam-Sowing Mantis",
        cost = "{3}{G}",
        type = "Creature — Insect Druid",
        pt = "2/2",
        text = "When this creature enters, you may discard any number of land cards. Put that many +1/+1 counters on this creature and draw that many cards.",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Choose(Choice.Objects(and(land, ObjectFilter.InZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), null), bind = "chosen",
                chooser = Players.You),
            Step.Do(Effect.Discard(Players.You, n(1), ObjectFilter.Any, objects = Objects.Bound("chosen"), postBind = "discarded")),
            counters(Objects.Self, Value.Count(Objects.Bound("discarded"))),
            Step.Do(Effect.Draw(Players.You, Value.Count(Objects.Bound("discarded"))))),
    )

    // CR 702.110a (menace), 702.2 (deathtouch), 702.93a (undying), 608.2d (which pump is chosen as the ability resolves), 613.4c
    @Test
    fun endling() = card(
        name = "Vestige Shifter",
        cost = "{2}{B}{B}",
        type = "Creature — Zombie Shapeshifter",
        pt = "3/3",
        text = """
            {B}: This creature gains menace until end of turn.
            {B}: This creature gains deathtouch until end of turn.
            {B}: This creature gains undying until end of turn. (When this creature dies, if it had no +1/+1 counters on it, return it to the battlefield under its owner's control with a +1/+1 counter on it.)
            {1}: This creature gets +1/-1 or -1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{B}")), gains(Objects.Self, Keyword.Menace)),
        activated(cost(mana("{B}")), gains(Objects.Self, Keyword.Deathtouch)),
        activated(cost(mana("{B}")), gains(Objects.Self, Keyword.Undying)),
        activated(cost(mana("{1}")),
            Step.Choose(Choice.Option(listOf("+1/-1", "-1/+1")), bind = "pt", chooser = Players.You),
            ifThen(Condition.Chose("pt", "+1/-1"), pump(Objects.Self, 1, -1), otherwise = listOf(pump(Objects.Self, -1, 1)))),
    )

    // CR 606.4 (loyalty abilities), 114.1 (the emblem), 120.3a + 614.1a (damage still dealt, the life lost made smaller), 613.4c
    @Test
    fun serraTheBenevolent() = card(
        name = "Alira the Merciful",
        cost = "{2}{W}{W}",
        type = "Legendary Planeswalker — Serra",
        loyalty = "4",
        text = """
            [+2]: Creatures you control with flying get +1/+1 until end of turn.
            [−3]: Create a 4/4 white Angel creature token with flying and vigilance.
            [−6]: You get an emblem with "If you control a creature, damage that would reduce your life total to less than 1 reduces it to 1 instead."
        """,
    ) parsesTo abilities(
        loyalty(2, pump(Objects.Each(and(creature, you, kw(Keyword.Flying.kind))), 1, 1)),
        loyalty(-3, create(creatureToken("Angel", listOf(Color.White), 4, 4, listOf(Keyword.Flying, Keyword.Vigilance)))),
        loyalty(-6, Step.Do(Effect.CreateEmblem(listOf(
            static(Mechanic.Replacement(EventPattern.LifeTotalReduced(PlayerFilter.You, toAtMost = 0, byDamage = true),
                modify = listOf(Modification.ReduceLifeTo(1))),
                condition = Condition.Exists(creatureYouControl, atLeast = 1)),
        ), players = Players.You))),
    )

    // CR 701.9a (the discarded cards), 608.2c (one token per nonland card among them), 113.6m (an ability that works from the graveyard)
    @Test
    fun seasonedPyromancer() = card(
        name = "Veteran Flamecaller",
        cost = "{1}{R}{R}",
        type = "Creature — Human Shaman",
        pt = "2/2",
        text = """
            When this creature enters, discard two cards, then draw two cards. For each nonland card discarded this way, create a 1/1 red Elemental creature token.
            {3}{R}{R}, Exile this card from your graveyard: Create two 1/1 red Elemental creature tokens.
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Do(Effect.Discard(Players.You, n(2), ObjectFilter.Any, postBind = "discarded")),
            draw(2),
            create(elemental, Value.Count(Objects.Where(Objects.Bound("discarded"), nonland)))),
        activated(cost(mana("{3}{R}{R}"), CostPart.Exile(CostObjects.Self, from = Zone.Graveyard)), create(elemental, n(2))),
    )

    // CR 603.4 (an intervening if, checked as it triggers and as it resolves), 113.6b (works from the graveyard), 400.7
    @Test
    fun netherSpirit() = card(
        name = "Hollowgrave Wisp",
        cost = "{1}{B}{B}",
        type = "Creature — Spirit",
        pt = "2/2",
        text = "At the beginning of your upkeep, if this card is the only creature card in your graveyard, you may return this card to the battlefield.",
    ) parsesTo abilities(
        Ability.Triggered(
            trigger = Trigger.On(EventPattern.StepBegins(TurnStep.Upkeep, PlayerFilter.You)),
            interveningIf = Condition.And(listOf(
                Condition.ObjectMatches(Objects.Self, inYourGraveyard(creature)),
                Condition.Not(Condition.Exists(and(another, inYourGraveyard(creature)), atLeast = 1)))),
            functionsIn = listOf(Zone.Graveyard),
            instructions = Instructions(steps = listOf(Step.May(listOf(move(Objects.Self, Zone.Battlefield, postBind = "returned")), player = Players.You))),
        ),
    )

    private val elemental = creatureToken("Elemental", listOf(Color.Red), 1, 1)
}
