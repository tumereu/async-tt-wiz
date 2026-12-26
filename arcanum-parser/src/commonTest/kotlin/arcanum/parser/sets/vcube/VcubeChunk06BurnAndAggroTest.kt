package arcanum.parser.sets.vcube

import arcanum.api.AbilityLabel
import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Doubled
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TokenSpec
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** VCUBE chunk 06: burn, kicker and aggro. */
class VcubeChunk06BurnAndAggroTest {
    private val x: Value = Value.Announced("X")
    private val timesKicked: Value = Value.TimesPaid(Keyword.Kicker.Kind, Objects.Self)

    // CR 709.3 (split card: each half its own spell), 108.3 (its owner's hand)
    @Test
    fun smittenSmuggled() = cardFaces(
        Layout.Split,
        card(
            name = "Smitten",
            cost = "{R}",
            type = "Instant",
            text = "Smitten deals 2 damage to target creature.",
        ) to abilities(
            spell(damage(2, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
        ),
        card(
            name = "Smuggled",
            cost = "{2}{R}",
            type = "Instant",
            text = "Return target creature you don't control to its owner's hand.",
        ) to abilities(
            spell(move(target("creature"), Zone.Hand), targets = listOf(slot("creature", and(creature, notYours)))),
        ),
    )

    // CR 118.9 (alternative cost, on any turn), 601.2d (divided as it is cast)
    @Test
    fun mindscorch() = card(
        name = "Mindscorch",
        cost = "{4}{R}{R}",
        type = "Instant",
        text = """
            You may exile a red card from your hand rather than pay this spell's mana cost.
            Mindscorch deals 4 damage divided as you choose among any number of target creatures.
        """,
    ) parsesTo abilities(
        static(Mechanic.AlternativeCost(cost = cost(CostPart.Exile(CostObjects.Choose(ObjectFilter.OfColor(Color.Red), count = n(1)), from = Zone.Hand)))),
        spell(damage(Value.DividedShare, toObjects(target("creatures"))),
            targets = listOf(slot("creatures", creature, min = 0, max = null).copy(divided = n(4)))),
    )

    // CR 118.8 (additional cost), 601.2b (X announced), 601.2d
    @Test
    fun blazingCompact() = card(
        name = "Blazing Compact",
        cost = "{1}{B}{R}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, pay X life.
            Blazing Compact deals X damage divided as you choose among any number of target creatures.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(CostPart.PayLife(x)))),
        spell(damage(Value.DividedShare, toObjects(target("creatures"))),
            targets = listOf(slot("creatures", creature, min = 0, max = null).copy(divided = x)), announced = listOf("X")),
    )

    // CR 601.2a (cast from exile, foretold or not), 608.2c ("instead": one damage event or the other), 702.143a
    @Test
    fun delayedEmberBlast() = card(
        name = "Delayed Ember Blast",
        cost = "{1}{R}{R}",
        type = "Instant",
        text = """
            Delayed Ember Blast deals 2 damage to each opponent and each creature they control. If this spell was cast from exile, it deals 5 damage to each opponent and each creature they control instead.
            Foretell {4}{R}{R} (During your turn, you may pay {2} and exile this card from your hand face down. Cast it on a later turn for its foretell cost.)
        """,
    ) parsesTo abilities(
        spell(ifThen(Condition.CastFrom(Zone.Exile, of = Objects.Self), damage(5, opponentsAndTheirCreatures),
            otherwise = listOf(damage(2, opponentsAndTheirCreatures)))),
        Keyword.Foretell(manaCost("{4}{R}{R}")),
    )

    private val opponentsAndTheirCreatures = Recipients(objects = Objects.Each(and(creature, opponents)), players = Players.Each(PlayerFilter.Opponent))

    // CR 702.142a (boast), 608.2h (the sacrificed permanent's mana value as it last existed), 115.4 (any target)
    @Test
    fun slagheartBombers() = card(
        name = "Slagheart Bombers",
        cost = "{2}{R}",
        type = "Creature — Goblin Pirate",
        pt = "2/2",
        text = """
            Menace, haste
            Boast — Sacrifice another creature or artifact: This creature deals damage equal to 2 plus the sacrificed permanent's mana value to any target. (Activate only if this creature attacked this turn and only once each turn.)
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        Keyword.Haste,
        activated(cost(sacrificeA(and(another, or(creature, artifact)), preBind = "sacrificed")),
            damage(Value.Sum(listOf(n(2), Value.Of(NumericProperty.ManaValue, Objects.Bound("sacrificed"), Combine.Single))), toAny),
            targets = listOf(anyTarget)).copy(label = AbilityLabel.Boast),
    )

    // CR 702.109a (dash), 702.165a-b (backup grants the abilities printed below it: double strike, not dash)
    @Test
    fun emberfistVanguard() = card(
        name = "Emberfist Vanguard",
        cost = "{2}{R}",
        type = "Creature — Human Warrior",
        pt = "2/1",
        text = """
            Dash {3}{R} (You may cast this spell for its dash cost. If you do, it gains haste, and it's returned from the battlefield to its owner's hand at the beginning of the next end step.)
            Backup 1 (When this creature enters, put a +1/+1 counter on target creature. If that's another creature, it gains the following ability until end of turn.)
            Double strike
        """,
    ) parsesTo abilities(
        Keyword.Dash(manaCost("{3}{R}")),
        Keyword.Backup(1),
        Keyword.DoubleStrike,
    )

    // CR 603.2 (one ability, two trigger events), 510.2 (combat damage)
    @Test
    fun sableRavenousScion() = card(
        name = "Sable, Ravenous Scion",
        cost = "{1}{R}",
        type = "Legendary Creature — Vampire Warrior",
        pt = "1/1",
        text = """
            Trample
            When Sable enters and whenever it deals combat damage to a player, create a Blood token. (It's an artifact with "{1}, {T}, Discard a card, Sacrifice this token: Draw a card.")
            Whenever you discard a card, put a +1/+1 counter on Sable.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(
            Trigger.On(listOf(
                EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
                EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(players = PlayerFilter.Any), combat = true),
            )),
            create(TokenSpec.Predefined("Blood")),
        ),
        triggered(on(EventPattern.Discard(ObjectFilter.Any, PlayerFilter.You)), counters(Objects.Self)),
    )

    // CR 701.9a (every card in the hand, whatever the count says), 701.16a (investigate), 611.3a (checked continuously)
    @Test
    fun gleefulInspector() = card(
        name = "Gleeful Inspector",
        cost = "{1}{B/R}{B/R}",
        type = "Creature — Devil Detective",
        pt = "3/3",
        text = """
            When this creature enters, discard your hand, then investigate four times. (To investigate, create a Clue token. It's an artifact with "{2}, Sacrifice this token: Draw a card.")
            As long as you have one or fewer cards in hand, this creature gets +2/+2 and has menace.
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            doing(Effect.Discard(Players.You, n(1), ObjectFilter.Any, objects = Objects.Each(yourHand))),
            doing(Effect.Action(KeywordAction.Investigate(n(4))))),
        static(pt(2, 2), has(Keyword.Menace), condition = Condition.Not(Condition.Exists(yourHand, atLeast = 2))),
    )

    private val yourHand = and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))

    // CR 608.2c ("instead"), 701.10e (doubling counters), the count of this ability's resolutions includes this one
    @Test
    fun brambleclawKitten() = card(
        name = "Brambleclaw Kitten",
        cost = "{1}{G}",
        type = "Creature — Cat",
        pt = "2/2",
        text = """
            Trample
            Landfall — Whenever a land you control enters, put a +1/+1 counter on target creature you control. If this is the second time this ability has resolved this turn, double the number of +1/+1 counters on that creature instead.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(landfall,
            ifThen(Condition.Compare(Value.AbilityUsesThisTurn(resolved = true), Comparison.Equal, n(2)),
                doing(Effect.Action(KeywordAction.Double(Doubled.Counters(target("creature"), p1p1)))),
                otherwise = listOf(counters(target("creature")))),
            targets = listOf(slot("creature", creatureYouControl)), abilityWord = "Landfall"),
    )

    // CR 702.85a (cascade), 702.138a (escape: cards from the caster's own graveyard)
    @Test
    fun thornbladeChallenger() = card(
        name = "Thornblade Challenger",
        cost = "{3}{R}{G}",
        type = "Creature — Elf Berserker",
        pt = "4/3",
        text = """
            Cascade
            Haste
            Escape—{3}{R}{G}, Exile three other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
        """,
    ) parsesTo abilities(
        Keyword.Cascade,
        Keyword.Haste,
        Keyword.Escape(cost(mana("{3}{R}{G}"), CostPart.Exile(CostObjects.Choose(and(another, cardFilter), count = n(3)), from = Zone.Graveyard))),
    )

    // CR 702.33c-d (multikicker, times kicked), 601.2c (the maximum number of targets), 608.2h (his power as it resolves)
    @Test
    fun rhazgorTheVaulter() = card(
        name = "Rhazgor the Vaulter",
        cost = "{1}{R}",
        type = "Legendary Creature — Human Villain",
        pt = "2/2",
        text = """
            Multikicker {2} (You may pay an additional {2} any number of times as you cast this spell.)
            Rhazgor enters with a +1/+1 counter on him for each time he was kicked.
            When Rhazgor enters, he deals damage equal to his power to each of up to X targets, where X is the number of times he was kicked.
        """,
    ) parsesTo abilities(
        Keyword.Multikicker(manaCost("{2}")),
        entersWith(p1p1, timesKicked),
        triggered(entersSelf, damage(power(Objects.Self), toAny), targets = listOf(anyTarget.copy(min = n(0), max = timesKicked))),
    )

    // CR 205.1a (the new creature types replace the old ones), 613.4b (base power and toughness), 611.2a (no duration: it lasts)
    @Test
    fun sparkOfDestiny() = card(
        name = "Spark of Destiny",
        cost = "{R/W}",
        type = "Creature — Kithkin",
        pt = "1/1",
        text = """
            {R/W}: This creature becomes a Kithkin Spirit with base power and toughness 2/2.
            {R/W}{R/W}{R/W}: If this creature is a Spirit, it becomes a Kithkin Spirit Warrior with base power and toughness 4/4.
            {R/W}{R/W}{R/W}{R/W}{R/W}{R/W}: If this creature is a Warrior, it becomes a Kithkin Spirit Warrior Avatar with base power and toughness 8/8, flying, and first strike.
        """,
    ) parsesTo abilities(
        activated(manaCost("{R/W}"), becomes(2, listOf("Kithkin", "Spirit"))),
        activated(manaCost("{R/W}{R/W}{R/W}"), ifThen(Condition.ObjectMatches(Objects.Self, sub("Spirit")),
            becomes(4, listOf("Kithkin", "Spirit", "Warrior")))),
        activated(manaCost("{R/W}{R/W}{R/W}{R/W}{R/W}{R/W}"), ifThen(Condition.ObjectMatches(Objects.Self, sub("Warrior")),
            becomes(8, listOf("Kithkin", "Spirit", "Warrior", "Avatar"), has(Keyword.Flying, Keyword.FirstStrike)))),
    )

    private fun becomes(size: Int, subtypes: List<String>, vararg also: Mechanic): Step = doing(Effect.ApplyMechanics(
        listOf(Mechanic.SetTypes(addSubtypes = subtypes.map { SubtypeRef.Literal(Subtype(it)) }, replaceSubtypes = true),
            Mechanic.SetPowerToughness(n(size), n(size))) + also,
        Affected.Objects(Objects.Self), Duration.Indefinitely))
}
