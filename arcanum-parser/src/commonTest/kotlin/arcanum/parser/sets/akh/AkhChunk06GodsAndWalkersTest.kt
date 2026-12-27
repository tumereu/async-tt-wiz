package arcanum.parser.sets.akh

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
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

/**
 * AKH chunk 06: prowess, a God that can't attack or block unless a creature died, planeswalkers (Nissa's lands that become creatures, the
 * Gideons' prevention, untap-and-pump and emblem), a damage-to-counters replacement, a search of only the top cards, cycling for {0}, a free
 * spell by mana value, a spell that wins the second time it's cast, and prevention by sources with a chosen name.
 */
class AkhChunk06GodsAndWalkersTest {
    private val loyaltyOnSelf = Value.Of(NumericProperty.Counters(CounterKind.Loyalty), Objects.Self, Combine.Single)
    private fun elementals(power: Int, subtypes: List<String>, vararg keywords: Ability) = listOf(
        Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = subtypes.map { SubtypeRef.Literal(Subtype(it)) }),
        Mechanic.SetPowerToughness(n(power), n(power)), has(*keywords))
    /** "Until end of turn, Gideon becomes a [power]/[power] Human Soldier creature with indestructible that's still a planeswalker. Prevent all
     * damage that would be dealt to him this turn." (CR 205.1b, 611.2a-b, 615.1) */
    private fun gideonBecomes(power: Int) = loyalty(0,
        doing(Effect.ApplyMechanics(elementals(power, listOf("Human", "Soldier"), Keyword.Indestructible), Affected.Objects(Objects.Self), Duration.EndOfTurn)),
        doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self))))),
            null, Duration.EndOfTurn)))

    // CR 702.108a (prowess); CR 614.1a, 120.3: noncombat damage a source of its controller's would deal to an opponent's creature is replaced by
    // that many -1/-1 counters (CR 122.1), put on by the replacement's controller
    @Test
    fun soulScarMage() = card(
        name = "Scarwick Hexmage", cost = "{R}", type = "Creature — Human Wizard", pt = "1/2",
        text = """
            Prowess
            If a source you control would deal noncombat damage to a creature an opponent controls, put that many -1/-1 counters on that creature instead.
        """,
    ) parsesTo abilities(
        Keyword.Prowess,
        static(Mechanic.Replacement(EventPattern.Damage(you, RecipientFilter(objects = creatureOpponentControls), combat = false),
            instead = Instructions(steps = listOf(counters(Objects.EventObject(EventRole.Object), Value.EventAmount, m1m1))))),
    )

    // CR 702.108a: prowess with its reminder text
    @Test
    fun nimbleBladeKhenra() = card(
        name = "Quickfang Duelist", cost = "{1}{R}", type = "Creature — Jackal Warrior", pt = "1/3",
        text = "Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)",
    ) parsesTo abilities(Keyword.Prowess)

    // CR 201.5, 201.5c: "Nissa" is this planeswalker, so the number is its own loyalty, not every Nissa's; the mana value qualifies the creature card
    // only (a land card of any mana value may be put); CR 115.6 (up to two targets), 608.2c ("they": those targets), 205.1b (still lands),
    // 613.1d, 613.4b, 613.1f
    @Test
    fun nissaStewardOfElements() = card(
        name = "Nissa, Keeper of Tides", cost = "{X}{G}{U}", type = "Legendary Planeswalker — Nissa", loyalty = "X",
        text = """
            [+2]: Scry 2.
            [0]: Look at the top card of your library. If it's a land card or a creature card with mana value less than or equal to the number of loyalty counters on Nissa, you may put that card onto the battlefield.
            [−6]: Untap up to two target lands you control. They become 5/5 Elemental creatures with flying and haste until end of turn. They're still lands.
        """,
    ) parsesTo abilities(
        loyalty(2, scry(2)),
        loyalty(0,
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true), Players.You, bind = "seen")),
            ifThen(Condition.ObjectMatches(Objects.Bound("seen"), or(land, and(creature, ObjectFilter.ManaValue(Comparison.AtMost, loyaltyOnSelf)))),
                Step.May(listOf(move(Objects.Bound("seen"), Zone.Battlefield)), player = Players.You))),
        loyalty(-6,
            untapIt(target("lands")),
            doing(Effect.ApplyMechanics(elementals(5, listOf("Elemental"), Keyword.Flying, Keyword.Haste), Affected.Objects(target("lands")), Duration.EndOfTurn)),
            targets = listOf(slot("lands", and(land, you), min = 0, max = 2))),
    )

    // CR 702.111a (menace), 702.12b (indestructible); CR 508.1c, 509.1b: it can't attack or block unless one of its controller's creatures went
    // from the battlefield to a graveyard this turn (CR 700.4); CR 602.2b, 701.22a (scry)
    @Test
    fun bontuTheGlorified() = card(
        name = "Bontu the Insatiable", cost = "{2}{B}", type = "Legendary Creature — God", pt = "4/6",
        text = """
            Menace, indestructible
            Bontu can't attack or block unless a creature died under your control this turn.
            {1}{B}, Sacrifice another creature: Scry 1. Each opponent loses 1 life and you gain 1 life.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        Keyword.Indestructible,
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), condition = Condition.Not(Condition.HappenedThisTurn(
            EventPattern.ZoneChange(and(creature, you), from = Zone.Battlefield, to = Zone.Graveyard), atLeast = 1, measure = Measure.Events))),
        activated(cost(mana("{1}{B}"), sacrificeA(and(another, creature))), scry(1), loseLife(1, Players.Each(PlayerFilter.Opponent)), gainLife(1)),
    )

    // CR 608.2b: whether the target attacked or blocked this turn (CR 508.1, 509.1) is checked as the trigger resolves; CR 603.7a, 610.3: the
    // exiled card returns under its owner's control at the next end step
    @Test
    fun vizierOfDeferment() = card(
        name = "Warden of Delays", cost = "{2}{W}", type = "Creature — Human Cleric", pt = "2/2",
        text = """
            Flash
            When this creature enters, you may exile target creature if it attacked or blocked this turn. Return that card to the battlefield under its owner's control at the beginning of the next end step.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf,
            Step.May(listOf(ifThen(Condition.ObjectMatches(target("creature"), or(ObjectFilter.ThisTurn(EventPattern.Attack(ObjectFilter.Any)),
                ObjectFilter.ThisTurn(EventPattern.Block(ObjectFilter.Any, ObjectFilter.Any), role = EventRole.Object))),
                move(target("creature"), Zone.Exile, postBind = "exiled"))), player = Players.You),
            doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any), Instructions(steps = listOf(
                move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled"))))))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 601.2i, 201.2: "another spell named …": this spell counts as cast, so two such spells this game, from anywhere; CR 104.2b (you win);
    // CR 401.7: "seventh from the top" (six cards above it, the bottom with fewer)
    @Test
    fun approachOfTheSecondSun() = card(
        name = "Dawn of the Final Sun", cost = "{6}{W}", type = "Sorcery",
        text = "If this spell was cast from your hand and you've cast another spell named Dawn of the Final Sun this game, you win the game. Otherwise, put Dawn of the Final Sun into its owner's library seventh from the top and you gain 7 life.",
    ) parsesTo abilities(
        spell(ifThen(Condition.And(listOf(Condition.CastFrom(Zone.Hand, Objects.Self),
            Condition.Compare(Value.SpellsCastThisGame(Players.You, named = "Dawn of the Final Sun"), Comparison.AtLeast, n(2)))),
            doing(Effect.WinGame(Players.You)),
            otherwise = listOf(move(Objects.Self, Zone.Library, position = 6), gainLife(7)))),
    )

    // CR 122.1 (counters), 115.1; CR 118.12: removing a counter it may not have; "If you do": only if one was removed; "it" is this creature
    @Test
    fun exemplarOfStrength() = card(
        name = "Paragon of Burdens", cost = "{1}{G}", type = "Creature — Human Warrior", pt = "4/4",
        text = """
            When this creature enters, put three -1/-1 counters on target creature you control.
            Whenever this creature attacks, remove a -1/-1 counter from it. If you do, you gain 1 life.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, counters(target("creature"), 3, m1m1), targets = listOf(slot("creature", creatureYouControl))),
        triggered(attacksSelf,
            Step.Pay(cost(CostPart.RemoveCounters(m1m1, n(1), CostObjects.Self)), payer = Players.You, mandatory = true, bind = "paid"),
            ifThen(Condition.Did("paid"), gainLife(1))),
    )

    // CR 702.29a, 702.29e: a cycling cost, typecycling's too, paid as {0} instead (CR 118.9; the card is still discarded) while its controller
    // has seven or more cards in hand
    @Test
    fun newPerspectives() = card(
        name = "Widened Horizons", cost = "{5}{U}", type = "Enchantment",
        text = """
            When this enchantment enters, draw three cards.
            As long as you have seven or more cards in hand, you may pay {0} rather than pay cycling costs.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, draw(3)),
        playerStatic(Mechanic.AbilityAlternativeCost(ObjectFilter.AbilityOf(keyword = Keyword.Cycling.Kind), manaCost("{0}")),
            condition = Condition.Compare(Value.HandSize(Players.You), Comparison.AtLeast, n(7))),
    )

    // CR 701.23f, 614.1a: an opponent's search of any library looks at only its top four cards
    @Test
    fun avenMindcensor() = card(
        name = "Aven Seekwarden", cost = "{2}{W}", type = "Creature — Bird Wizard", pt = "2/1",
        text = """
            Flash
            Flying
            If an opponent would search a library, that player searches the top four cards of that library instead.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Flying,
        static(Mechanic.Replacement(EventPattern.Search(PlayerFilter.Opponent), modify = listOf(Modification.SearchTopCards(4)))),
    )

    // CR 615.1, 611.2b: the damage the target permanent would deal, until its controller's next turn; CR 114.2-3: an emblem with two static
    // abilities, each with the condition (CR 104.3b, 104.2b)
    @Test
    fun gideonOfTheTrials() = card(
        name = "Gideon of the Proving", cost = "{1}{W}{W}", type = "Legendary Planeswalker — Gideon", loyalty = "3",
        text = """
            [+1]: Until your next turn, prevent all damage target permanent would deal.
            [0]: Until end of turn, Gideon becomes a 4/4 Human Soldier creature with indestructible that's still a planeswalker. Prevent all damage that would be dealt to him this turn.
            [0]: You get an emblem with "As long as you control a Gideon planeswalker, you can't lose the game and your opponents can't win the game."
        """,
    ) parsesTo abilities(
        loyalty(1, doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Is(target("permanent")), RecipientFilter()))),
            null, Duration.UntilYourNextTurn)), targets = listOf(slot("permanent", permanentFilter))),
        gideonBecomes(4),
        loyalty(0, doing(Effect.CreateEmblem(listOf(
            playerStatic(Mechanic.CantLoseGame, condition = gideonYouControl),
            playerStatic(Mechanic.CantWinGame, players = Players.Each(PlayerFilter.Opponent), condition = gideonYouControl)), Players.You))),
    )
    private val gideonYouControl = Condition.Exists(and(sub("Gideon"), planeswalker, you), atLeast = 1)

    // CR 601.2c (exactly X targets, CR 107.3a), 509.1b; CR 113.1a, 611.2c: each of them gains the quoted ability until end of turn
    @Test
    fun openIntoWonder() = card(
        name = "Unfold into Marvel", cost = "{X}{U}{U}", type = "Sorcery",
        text = "X target creatures can't be blocked this turn. Until end of turn, those creatures gain \"Whenever this creature deals combat damage to a player, draw a card.\"",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(target("creature"), Mechanic.CantBeBlocked),
            untilEndOfTurn(target("creature"), has(Ability.Triggered(combatDamageToAPlayer, Instructions(steps = listOf(draw(1)))))),
            targets = listOf(TargetSlot("creature", TargetKind.Objects(creature), min = Value.Announced("X"), max = Value.Announced("X"))),
            announced = listOf("X")),
    )

    // CR 101.4: each opponent chooses two cards in their graveyard in turn order, then the rest are exiled at once (one with fewer keeps all)
    @Test
    fun watchersOfTheDead() = card(
        name = "Keepers of the Silent", cost = "{2}", type = "Artifact Creature — Cat", pt = "2/2",
        text = "Exile this creature: Each opponent chooses two cards in their graveyard and exiles the rest.",
    ) parsesTo abilities(
        activated(cost(CostPart.Exile(CostObjects.Self, from = Zone.Battlefield)),
            Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), "player", together = true, steps = listOf(
                Step.Choose(Choice.Objects(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Bound("player")))), n(2), n(2)),
                    bind = "chosen", chooser = Players.Bound("player")))),
            move(Objects.Each(and(not(ObjectFilter.Is(Objects.Bound("chosen"))), inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Opponent))), Zone.Exile)),
    )

    // CR 608.2c, 611.2c: "those creatures" are the ones the untap named, as it resolves; CR 613.4c
    @Test
    fun gideonMartialParagon() = card(
        name = "Gideon, Drillmaster", cost = "{4}{W}", type = "Legendary Planeswalker — Gideon", loyalty = "5",
        text = """
            [+2]: Untap all creatures you control. Those creatures get +1/+1 until end of turn.
            [0]: Until end of turn, Gideon becomes a 5/5 Human Soldier creature with indestructible that's still a planeswalker. Prevent all damage that would be dealt to him this turn.
            [−10]: Creatures you control get +2/+2 until end of turn. Tap all creatures your opponents control.
        """,
    ) parsesTo abilities(
        loyalty(2, untapIt(Objects.Each(creatureYouControl)), pump(Objects.Each(creatureYouControl), 1, 1)),
        gideonBecomes(5),
        loyalty(-10, pump(Objects.Each(creatureYouControl), 2, 2), tapIt(Objects.Each(creatureOpponentControls))),
    )

    // CR 118.9, 601.2b, 601.2f: an alternative cost once each turn for a spell of its controller's with mana value up to its time counters
    @Test
    fun asForetold() = card(
        name = "As Prophesied", cost = "{2}{U}", type = "Enchantment",
        text = """
            At the beginning of your upkeep, put a time counter on this enchantment.
            Once each turn, you may pay {0} rather than pay the mana cost for a spell you cast with mana value X or less, where X is the number of time counters on this enchantment.
        """,
    ) parsesTo abilities(
        triggered(yourUpkeep, counters(Objects.Self, 1, CounterKind.Time)),
        static(Mechanic.AlternativeCost(cost = manaCost("{0}"), perTurn = 1), affects = Objects.Each(and(
            ObjectFilter.ManaValue(Comparison.AtMost, Value.Of(NumericProperty.Counters(CounterKind.Time), Objects.Self, Combine.Single)), ObjectFilter.WasCast()))),
    )

    // CR 614.12, 607.2d (the name chosen as it entered), 101.2; CR 615.1: damage to its controller and their permanents from any source with
    // that name
    @Test
    fun gideonsIntervention() = card(
        name = "Gideon's Interdiction", cost = "{2}{W}{W}", type = "Enchantment",
        text = """
            As this enchantment enters, choose a card name.
            Your opponents can't cast spells with the chosen name.
            Prevent all damage that would be dealt to you and permanents you control by sources with the chosen name.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.AsEnters(listOf(
            Step.Choose(Choice.CardName(ObjectFilter.Any), bind = "name", chooser = Players.You, remember = true)))))),
        playerStatic(Mechanic.CantCast(ObjectFilter.RememberedName("name")), players = Players.Each(PlayerFilter.Opponent)),
        static(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.RememberedName("name"),
            RecipientFilter(objects = and(permanentFilter, you), players = PlayerFilter.You)))),
    )
}
