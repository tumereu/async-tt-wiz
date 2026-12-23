package arcanum.parser.sets.war

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.CostChange
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Timing
import arcanum.api.Trigger
import arcanum.api.Recipients
import arcanum.api.Zone
import arcanum.api.ActivationRules
import arcanum.api.PlayerFilter
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** War of the Spark chunk 09: Auras (abilities lost, a return when the enchanted permanent dies or is exiled, a granted mana ability), scry
 * after damage, a counter, a pump and an exile, planeswalkers with cast-or-copy and mana triggers, flash for a turn, a land creature whose
 * cost drops per legendary permanent, and additional sacrifice costs. */
class WarChunk09EnchantScryManaCostsTest {
    private val creatureOrPlaneswalker = or(creature, planeswalker)
    private val instantOrSorcerySpell = and(or(instant, sorcery), spellFilter)
    private val forest = sub("Forest")

    // CR 613.1f, 613.4b: abilities lost in layer 6, base power and toughness 1/1 in layer 7b
    @Test
    fun kasminasTransmutation() = card(
        name = "Spellbinder's Unweaving",
        cost = "{1}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature loses all abilities and has base power and toughness 1/1.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(Mechanic.LoseAbilities(), Mechanic.SetPowerToughness(n(1), n(1)), affects = enchanted),
    )

    // CR 303.4a (enchant), 603.10a (looks back at the enchanted permanent leaving), 400.7 ("that card" is the card in the graveyard or exile)
    @Test
    fun kayasGhostform() = card(
        name = "Wraithbound Veil",
        cost = "{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature or planeswalker you control
            When enchanted permanent dies or is put into exile, return that card to the battlefield under your control.
        """,
    ) parsesTo abilities(
        enchant(and(creatureOrPlaneswalker, you)),
        triggered(Trigger.On(listOf(
            EventPattern.ZoneChange(ObjectFilter.Is(enchanted), from = Zone.Battlefield, to = Zone.Graveyard),
            EventPattern.ZoneChange(ObjectFilter.Is(enchanted), from = Zone.Battlefield, to = Zone.Exile),
        )), move(Objects.EventObject(EventRole.After), Zone.Battlefield, controller = Players.You)),
    )

    // CR 106.1b: "two mana of any one color" is one colour chosen for both (no combination); CR 613.1f: the land gains the mana ability
    @Test
    fun newHorizons() = card(
        name = "Fresh Frontiers",
        cost = "{2}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant land
            When this Aura enters, put a +1/+1 counter on target creature you control.
            Enchanted land has "{T}: Add two mana of any one color."
        """,
    ) parsesTo abilities(
        enchant(land),
        triggered(entersSelf, counters(target("creature")), targets = listOf(slot("creature", creatureYouControl))),
        static(has(activated(cost(tap), add(ManaKind.Choose(amount = n(2), combination = false)))), affects = enchanted),
    )

    // CR 120.3, 701.22a: damage, then scry 1
    @Test
    fun jayasGreeting() = card(
        name = "Pyre Salute",
        cost = "{1}{R}",
        type = "Instant",
        text = "Pyre Salute deals 3 damage to target creature. Scry 1.",
    ) parsesTo abilities(
        spell(damage(3, toObjects(target("creature"))), scry(1), targets = listOf(slot("creature", creature))),
    )

    // CR 701.6a, 614.1a: the countered spell goes to exile instead of its owner's graveyard; CR 701.22a
    @Test
    fun noEscape() = card(
        name = "Sealed Exit",
        cost = "{2}{U}",
        type = "Instant",
        text = """
            Counter target creature or planeswalker spell. If that spell is countered this way, exile it instead of putting it into its owner's graveyard.
            Scry 1.
        """,
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))), scry(1), targets = listOf(slot("spell", and(creatureOrPlaneswalker, spellFilter))),
            replacements = listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(target("spell")), from = Zone.Stack, to = Zone.Graveyard),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile)))))),
    )

    // CR 610.3: exiled until this leaves; CR 603.3b: the two enters triggers are put on the stack in the order its controller chooses
    @Test
    fun prisonRealm() = card(
        name = "Warden's Oubliette",
        cost = "{2}{W}",
        type = "Enchantment",
        text = """
            When this enchantment enters, exile target creature or planeswalker an opponent controls until this enchantment leaves the battlefield.
            When this enchantment enters, scry 1.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, Step.Do(Effect.Move(target("permanent"), Destination(Zone.Exile), untilLeaves = Objects.Self)),
            targets = listOf(slot("permanent", and(creatureOrPlaneswalker, opponents)))),
        triggered(entersSelf, scry(1)),
    )

    // CR 707.10 (a copy isn't cast, so "cast or copy" names both events); CR 603.7b: "when you next cast" is a delayed trigger used once
    // during this turn (no repeats); CR 707.10c: new targets for the copy
    @Test
    fun ralStormConduit() = card(
        name = "Voss, Tempest Channel",
        cost = "{2}{U}{R}",
        type = "Legendary Planeswalker — Ral",
        loyalty = "4",
        text = """
            Whenever you cast or copy an instant or sorcery spell, Voss deals 1 damage to target opponent or planeswalker.
            [+2]: Scry 1.
            [−2]: When you next cast an instant or sorcery spell this turn, copy that spell. You may choose new targets for the copy.
        """,
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.Cast(instantOrSorcerySpell, PlayerFilter.You), EventPattern.Copy(instantOrSorcerySpell, PlayerFilter.You))),
            damage(1, Recipients(target = "opponent or planeswalker")),
            targets = listOf(TargetSlot("opponent or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Opponent), min = n(1), max = n(1)))),
        loyalty(2, scry(1)),
        loyalty(-2, doing(Effect.CreateDelayedTrigger(youCast(instantOrSorcerySpell), Instructions(steps = listOf(
            doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), Players.You, newTargets = true)))),
            duration = Duration.EndOfTurn, repeats = false))),
    )

    // CR 613.4c, 702.10a; CR 701.22a
    @Test
    fun samutsSprint() = card(
        name = "Racer's Dash",
        cost = "{R}",
        type = "Instant",
        text = "Target creature gets +2/+1 and gains haste until end of turn. Scry 1.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 1, has(Keyword.Haste)), scry(1), targets = listOf(slot("creature", creature))),
    )

    // CR 613.1f: haste for each creature you control while it is on the battlefield; CR 606.3: a loyalty ability
    @Test
    fun samutTyrantSmasher() = card(
        name = "Kheru, Tyrant Breaker",
        cost = "{2}{R/G}{R/G}",
        type = "Legendary Planeswalker — Samut",
        loyalty = "5",
        text = """
            Creatures you control have haste.
            [−1]: Target creature gets +2/+1 and gains haste until end of turn. Scry 1.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Haste), affects = Objects.Each(creatureYouControl)),
        loyalty(-1, pump(target("creature"), 2, 1, has(Keyword.Haste)), scry(1), targets = listOf(slot("creature", creature))),
    )

    // CR 601.2c, 603.2: a spell you cast with this creature among its targets; then scry 1 (CR 701.22a)
    @Test
    fun tenthDistrictLegionnaire() = card(
        name = "Ninth Ward Sentinel",
        cost = "{R}{W}",
        type = "Creature — Human Soldier",
        pt = "2/2",
        text = """
            Haste
            Whenever you cast a spell that targets this creature, put a +1/+1 counter on this creature, then scry 1.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(youCast(ObjectFilter.Targets(Objects.Self)), counters(Objects.Self), scry(1)),
    )

    // CR 702.8a: the player may cast spells any time they could cast an instant for the rest of the turn, after the land is gone
    @Test
    fun emergenceZone() = card(
        name = "Quickening Grounds",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {1}, {T}, Sacrifice this land: You may cast spells this turn as though they had flash.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(mana("{1}"), tap, sacrificeSelf),
            doing(Effect.ApplyMechanics(listOf(Mechanic.CastAsThoughFlash(spellFilter)), Affected.Players(Players.You), Duration.EndOfTurn))),
    )

    // CR 205.1b ("still a land"), 613.1d, 613.4b; CR 601.2f: {1} less per legendary creature and per legendary planeswalker ("legendary"
    // modifies both, CR 205.4e reads "a legendary creature or a legendary planeswalker" the same way)
    @Test
    fun mobilizedDistrict() = card(
        name = "Rallied Quarter",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {4}: This land becomes a 3/3 Citizen creature with vigilance until end of turn. It's still a land. This ability costs {1} less to activate for each legendary creature and planeswalker you control.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(manaCost("{4}"),
            untilEndOfTurn(Objects.Self, Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Citizen")))),
                Mechanic.SetPowerToughness(n(3), n(3)), has(Keyword.Vigilance)),
            rules = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You,
                costChange = CostChange.Less(ManaCost.parse("{1}")!!, count(and(creatureOrPlaneswalker, legendary, you))))),
    )

    // CR 605.1b: a triggered mana ability adding {G} when you tap a Forest for mana; CR 122.1, 205.1b (still a land, no duration: for good);
    // CR 114.1 (emblem), 701.23a (any number of Forest cards)
    @Test
    fun nissaWhoShakesTheWorld() = card(
        name = "Ysolde, Who Wakes the Wilds",
        cost = "{3}{G}{G}",
        type = "Legendary Planeswalker — Nissa",
        loyalty = "5",
        text = """
            Whenever you tap a Forest for mana, add an additional {G}.
            [+1]: Put three +1/+1 counters on up to one target noncreature land you control. Untap it. It becomes a 0/0 Elemental creature with vigilance and haste that's still a land.
            [−8]: You get an emblem with "Lands you control have indestructible." Search your library for any number of Forest cards, put them onto the battlefield tapped, then shuffle.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Tap(and(forest, you), forMana = true)),
            doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{G}")!!)), Players.You))),
        loyalty(1,
            counters(target("land"), 3),
            untapIt(target("land")),
            doing(Effect.ApplyMechanics(listOf(
                Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Elemental")))),
                Mechanic.SetPowerToughness(n(0), n(0)), has(Keyword.Vigilance, Keyword.Haste)), Affected.Objects(target("land")), Duration.Indefinitely)),
            targets = listOf(slot("land", and(not(creature), land, you), min = 0))),
        loyalty(-8,
            doing(Effect.CreateEmblem(listOf(static(has(Keyword.Indestructible), affects = Objects.Each(and(land, you)))), Players.You)),
            doing(Effect.Search(Players.You, forest, max = count(and(forest, inZone(Zone.Library), yours)), zones = listOf(Zone.Library),
                bind = "found", searcher = Players.You)),
            move(Objects.Bound("found"), Zone.Battlefield, tapped = true),
            shuffle),
    )

    // CR 601.2b, 601.2h: the sacrifice of a creature or planeswalker is paid as the spell is cast; CR 115.4 (any target)
    @Test
    fun heartfire() = card(
        name = "Emberheart Offering",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, sacrifice a creature or planeswalker.
            Emberheart Offering deals 4 damage to any target.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(CostPart.Sacrifice(CostObjects.Choose(creatureOrPlaneswalker, n(1)))))),
        spell(damage(4, toAny), targets = listOf(anyTarget)),
    )

    // CR 601.2b, 601.2f: a sacrifice or {3}{B} more, chosen as the spell is cast; CR 701.8a
    @Test
    fun sparkHarvest() = card(
        name = "Spark Reaping",
        cost = "{B}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, sacrifice a creature or pay {3}{B}.
            Destroy target creature or planeswalker.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(CostPart.OneOf(listOf(cost(sacrificeA(creature)), manaCost("{3}{B}")))))),
        spell(destroy(target("permanent")), targets = listOf(slot("permanent", creatureOrPlaneswalker))),
    )
}
