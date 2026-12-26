package arcanum.parser.sets.akh

import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AKH chunk 07: -1/-1 counters put and removed, cards cycled or discarded, searches. Invented names, the real cards' oracle text. */
class AkhChunk07CountersAndDiscardsTest {
    private val drake = creatureToken("Drake", listOf(Color.Blue), 2, 2, abilities = listOf(Keyword.Flying))
    private val flood = CounterKind.Named("flood")

    /** The -1/-1 counters on [objects] (CR 122.1). */
    private fun minusCountersOn(objects: Objects): Value = Value.Of(NumericProperty.Counters(m1m1), objects, Combine.Single)

    // CR 603.10a, 608.2h: the dies trigger counts the -1/-1 counters this creature had as it last existed on the battlefield; CR 603.3d: the
    // target is chosen as the trigger is put on the Stack, the counters put only if you choose to (CR 608.2d)
    @Test
    fun spiritstingScorpion() = card(
        name = "Spiritsting Scorpion",
        cost = "{3}{B}",
        type = "Creature — Scorpion Demon",
        pt = "4/5",
        text = """
            When this creature enters, put two -1/-1 counters on target creature you control.
            When this creature dies, you may put a -1/-1 counter on target creature for each -1/-1 counter on this creature.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, counters(target("creature"), 2, m1m1), targets = listOf(slot("creature", creatureYouControl))),
        triggered(diesSelf, Step.May(listOf(counters(target("creature"), minusCountersOn(Objects.Self), m1m1)), Players.You),
            targets = listOf(slot("creature", creature))),
    )

    // CR 505.1a: the first main phase is the precombat one; CR 609.3: removing all flood counters removes none when it has none; with none
    // removed a flood counter and a card, else {C}{G}{U} (CR 106.4, 608.2c)
    @Test
    fun bountyOfTheFloodplain() = card(
        name = "Bounty of the Floodplain",
        cost = "{2}{G}{U}",
        type = "Enchantment",
        text = "At the beginning of your first main phase, remove all flood counters from this enchantment. If no counters were removed this way, put a flood counter on this enchantment and draw a card. Otherwise, add {C}{G}{U}.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.PrecombatMain, PlayerFilter.You),
            Step.Do(Effect.RemoveCounters(Objects.Self, flood, Value.Of(NumericProperty.Counters(flood), Objects.Self, Combine.Single), bind = "removed")),
            Step.If(Condition.Compare(Value.Bound("removed"), Comparison.Equal, n(0)),
                then = listOf(counters(Objects.Self, 1, flood), draw(1)),
                otherwise = listOf(add(ManaKind.Fixed(ManaCost.parse("{C}{G}{U}")!!))))),
    )

    // CR 122.6: "you put one or more -1/-1 counters on this creature" (its own enters trigger too); CR 115.1: another target creature you control
    @Test
    fun stubbornGreatmaw() = card(
        name = "Stubborn Greatmaw",
        cost = "{2}{G}",
        type = "Creature — Hippo",
        pt = "4/5",
        text = """
            When this creature enters, put two -1/-1 counters on target creature you control.
            Whenever you put one or more -1/-1 counters on this creature, remove a -1/-1 counter from another target creature you control.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, counters(target("creature"), 2, m1m1), targets = listOf(slot("creature", creatureYouControl))),
        triggered(Trigger.On(listOf(EventPattern.CountersPut(ObjectFilter.Is(Objects.Self), m1m1, causedBy = you)), oneOrMore = true),
            Step.Do(Effect.RemoveCounters(target("creature"), m1m1, n(1))), targets = listOf(slot("creature", and(another, creature, you)))),
    )

    // CR 702.11a; CR 608.2c: "it" is the target the first sentence named, all its -1/-1 counters removed
    @Test
    fun hapatrasSigil() = card(
        name = "Hapatra's Sigil",
        cost = "{G}",
        type = "Instant",
        text = "Target creature you control gains hexproof until end of turn. Remove all -1/-1 counters from it. (A creature with hexproof can't be the target of spells or abilities your opponents control.)",
    ) parsesTo abilities(
        spell(gains(target("creature"), Keyword.Hexproof), Step.Do(Effect.RemoveCounters(target("creature"), m1m1, minusCountersOn(target("creature")), bind = "removed")),
            targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 702.29a: a cycled card is discarded; CR 400.7: the cards your discards put into your graveyard this turn, as the objects they became there
    @Test
    fun echoOfTheTomb() = card(
        name = "Echo of the Tomb",
        cost = "{1}{B}",
        type = "Instant",
        text = "Return to your hand all cards in your graveyard that you cycled or discarded this turn.",
    ) parsesTo abilities(
        spell(move(Objects.Each(and(cardFilter, *yourGraveyard.toTypedArray(),
            ObjectFilter.ThisTurn(EventPattern.Discard(ObjectFilter.Any, PlayerFilter.You), role = EventRole.After))), Zone.Hand)),
    )

    // CR 201.4a: an artifact card name; CR 701.23a, 701.23b: any number of cards with it (none is a number, min 0), from three zones; that
    // player shuffles
    @Test
    fun disinherit() = card(
        name = "Disinherit",
        cost = "{2}{B}",
        type = "Sorcery",
        text = "Choose an artifact card name. Search target opponent's graveyard, hand, and library for any number of cards with the chosen name and exile them. Then that player shuffles.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.CardName(artifact), bind = "name", chooser = Players.You),
            Step.Do(Effect.Search(Players.Target("opponent"), ObjectFilter.ChosenName("name"),
                max = Value.Count(Objects.Each(and(ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))),
                    ObjectFilter.Or(listOf(ObjectFilter.InZone(Zone.Graveyard), ObjectFilter.InZone(Zone.Hand), ObjectFilter.InZone(Zone.Library)))))),
                zones = listOf(Zone.Graveyard, Zone.Hand, Zone.Library), bind = "found", searcher = Players.You, min = n(0))),
            move(Objects.Bound("found"), Zone.Exile),
            Step.Do(Effect.Shuffle(Players.Target("opponent"))),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 107.3c: X is the number of tapped creatures you control as the spell resolves; CR 701.23b: up to X basic lands (fewer may be
    // found), onto the battlefield tapped
    @Test
    fun reapingSeason() = card(
        name = "Reaping Season",
        cost = "{2}{G}",
        type = "Sorcery",
        text = "Search your library for up to X basic land cards, where X is the number of tapped creatures you control, put those cards onto the battlefield tapped, then shuffle.",
    ) parsesTo abilities(
        spell(
            Step.Do(Effect.Search(Players.You, basicLand(), max = count(and(tapped, creature, you)), zones = listOf(Zone.Library), bind = "found", searcher = Players.You)),
            move(Objects.Bound("found"), Zone.Battlefield, tapped = true),
            shuffle,
        ),
    )

    // CR 602.1, 605.1a: abilities of artifacts, creatures and lands on the battlefield that aren't mana abilities (the intervening if can't change
    // once the ability is activated, CR 603.4); "that player" is the opponent who activated it
    @Test
    fun sternTutor() = card(
        name = "Stern Tutor",
        cost = "{1}{R}",
        type = "Creature — Human Cleric",
        pt = "2/2",
        text = "Whenever an opponent activates an ability of an artifact, creature, or land on the battlefield, if it isn't a mana ability, this creature deals 2 damage to that player.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Activate(and(or(artifact, creature, land), permanentFilter), PlayerFilter.Opponent)),
            damage(2, Recipients(players = Players.EventPlayer))),
    )

    // CR 702.29a, 702.29d: "cycle or discard a card" is the discard alone, once for a card cycled; CR 118.12, 608.2c: "you may pay {1}. If you do"
    @Test
    fun drakecallSanctum() = card(
        name = "Drakecall Sanctum",
        cost = "{2}{U}",
        type = "Enchantment",
        text = "Whenever you cycle or discard a card, you may pay {1}. If you do, create a 2/2 blue Drake creature token with flying.",
    ) parsesTo abilities(
        triggered(youCycleOrDiscardACard, *mayPayIfYouDo("{1}", create(drake))),
    )

    // CR 702.29d; CR 119.3: each opponent loses 2 life, you gain 2 life
    @Test
    fun creedOfTheFaithful() = card(
        name = "Creed of the Faithful",
        cost = "{2}{B}",
        type = "Enchantment",
        text = "Whenever you cycle or discard a card, you may pay {1}. If you do, each opponent loses 2 life and you gain 2 life.",
    ) parsesTo abilities(
        triggered(youCycleOrDiscardACard, *mayPayIfYouDo("{1}", loseLife(2, Players.Each(PlayerFilter.Opponent)), gainLife(2))),
    )

    // CR 702.29d, 611.2a
    @Test
    fun emberbladeNovice() = card(
        name = "Emberblade Novice",
        cost = "{R}",
        type = "Creature — Jackal Warrior",
        pt = "1/2",
        text = """
            Menace
            Whenever you cycle or discard a card, this creature gets +1/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        triggered(youCycleOrDiscardACard, pump(Objects.Self, 1, 0)),
    )

    // CR 702.29d, 611.2a
    @Test
    fun seawallSentinels() = card(
        name = "Seawall Sentinels",
        cost = "{2}{U}",
        type = "Creature — Human Cleric",
        pt = "2/3",
        text = "Whenever you cycle or discard a card, this creature gets +1/+1 until end of turn.",
    ) parsesTo abilities(
        triggered(youCycleOrDiscardACard, pump(Objects.Self, 1, 1)),
    )

    // CR 702.29d, 702.12b: indestructible until end of turn
    @Test
    fun mercilessVizier() = card(
        name = "Merciless Vizier",
        cost = "{3}{B}",
        type = "Creature — Minotaur Cleric",
        pt = "4/2",
        text = "Whenever you cycle or discard a card, this creature gains indestructible until end of turn. (Damage and effects that say \"destroy\" don't destroy it. If its toughness is 0 or less, it still dies.)",
    ) parsesTo abilities(
        triggered(youCycleOrDiscardACard, gains(Objects.Self, Keyword.Indestructible)),
    )

    // CR 702.29d; CR 603.3d: the target is chosen as the trigger is put on the Stack, the counter put only if {1} was paid (CR 608.2c)
    @Test
    fun remorselessArcher() = card(
        name = "Remorseless Archer",
        cost = "{B}",
        type = "Creature — Human Archer",
        pt = "1/2",
        text = "Whenever you cycle or discard a card, you may pay {1}. If you do, put a -1/-1 counter on target creature.",
    ) parsesTo abilities(
        triggered(youCycleOrDiscardACard, *mayPayIfYouDo("{1}", counters(target("creature"), 1, m1m1)), targets = listOf(slot("creature", creature))),
    )

    // CR 702.29d, 611.2a
    @Test
    fun duskstormVizier() = card(
        name = "Duskstorm Vizier",
        cost = "{U}{B}",
        type = "Creature — Human Cleric",
        pt = "1/3",
        text = """
            Flying
            Whenever you cycle or discard a card, this creature gets +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(youCycleOrDiscardACard, pump(Objects.Self, 1, 1)),
    )

    // CR 702.29d, 702.9a: target creature gains flying until end of turn
    @Test
    fun apexSeeker() = card(
        name = "Apex Seeker",
        cost = "{3}{U}",
        type = "Creature — Bird Wizard",
        pt = "2/2",
        text = """
            Flying
            Whenever you cycle or discard a card, target creature gains flying until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(youCycleOrDiscardACard, gains(target("creature"), Keyword.Flying), targets = listOf(slot("creature", creature))),
    )
}
