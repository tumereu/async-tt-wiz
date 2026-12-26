package arcanum.parser.sets.afr

import arcanum.api.Ability
import arcanum.api.AbilityKind
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CountersToPut
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.ManaCost
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TokenSpec
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * AFR chunk 08: restricted mana for Class levels and creature types, spell cost changes, beholding as an optional additional cost,
 * phasing, becoming a copy for good, a token entering with counters, divided damage among X targets, and attack/block requirements.
 * The test cards are invented: new names, the real cards' exact oracle text with the new names.
 */
class AfrChunk08CostsCopiesAndDamageTest {
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    /** "each other attacking creature": other than the target (CR 109.5) */
    private val otherAttackers = count(and(not(ObjectFilter.Is(target("creature"))), attacking, creature))
    private val instantOrSorcerySpell = and(or(instant, sorcery), spellFilter)
    private fun level(cost: String, level: Int, vararg abilities: Ability) = Keyword.ClassLevel(manaCost(cost), level, abilities.toList())
    private val instantOrSorcery = or(instant, sorcery)
    /** "the number of instant and sorcery spells you've cast this turn" (each cast counted, CR 601.2i) */
    private val instantsAndSorceriesCastThisTurn = Value.EventsThisTurn(EventPattern.Cast(instantOrSorcery, PlayerFilter.You), Measure.Events)

    // CR 717.2a: a level's ability is an activated ability of the Class; CR 106.6: restricted mana; CR 120.1: a spell can deal damage
    @Test
    fun spellweaverClass() = card(
        name = "Spellweaver Class",
        cost = "{U}{R}",
        type = "Enchantment — Class",
        text = """
            (Gain the next level as a sorcery to add its ability.)
            When this Class enters, draw two cards, then discard two cards.
            {U}{R}: Level 2
            Creatures you control have "{T}: Add {U} or {R}. Spend this mana only to cast an instant or sorcery spell or to gain a Class level."
            {3}{U}{R}: Level 3
            Whenever you cast an instant or sorcery spell, that spell deals damage to each opponent equal to the number of instant and sorcery spells you've cast this turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, draw(2), discard(2)),
        level("{U}{R}", 2, static(has(activated(cost(tap), doing(Effect.AddMana(arcanum.api.ManaProduction(
            arcanum.api.ManaKind.Choose(n(1), listOf(arcanum.api.ColorRef.Literal(arcanum.api.Color.Blue), arcanum.api.ColorRef.Literal(arcanum.api.Color.Red))),
            restriction = ObjectFilter.Or(listOf(instantOrSorcerySpell, ObjectFilter.AbilityOf(kind = AbilityKind.Activated, keyword = Keyword.ClassLevel.Kind)))),
            Players.You)))), affects = Objects.Each(creatureYouControl))),
        level("{3}{U}{R}", 3, triggered(youCast(instantOrSorcery),
            damage(instantsAndSorceriesCastThisTurn, eachOpponent, source = Objects.EventObject(EventRole.Object)))),
    )

    // CR 702.26: phasing; CR 115.1: "any number of" targets, none at all included
    @Test
    fun wardenOfBelief() = card(
        name = "Warden of Belief",
        cost = "{1}{W}{W}",
        type = "Creature — Spirit Knight",
        pt = "3/2",
        text = """
            Flash
            Vigilance
            When this creature enters, any number of other target creatures you control phase out. (Treat them and anything attached to them as though they don't exist until their controller's next turn.)
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Vigilance,
        triggered(entersSelf, doing(Effect.PhaseOut(target("creatures"))),
            targets = listOf(slot("creatures", and(another, creature, you), min = 0, max = null))),
    )

    // CR 205.1b: "Shapeshifter artifact creature" keeps the Treasure's artifact type and subtype; layers 4 and 7b
    @Test
    fun cofferMimic() = card(
        name = "Coffer Mimic",
        cost = "{2}",
        type = "Artifact — Treasure",
        text = """
            {T}, Sacrifice this artifact: Add one mana of any color.
            {2}: This artifact becomes a Shapeshifter artifact creature with base power and toughness 3/3 until end of turn.
        """,
    ) parsesTo abilities(
        activated(cost(tap, sacrificeSelf), doing(Effect.AddMana(arcanum.api.ManaProduction(arcanum.api.ManaKind.Choose(n(1))), Players.You))),
        activated(manaCost("{2}"), untilEndOfTurn(Objects.Self,
            Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Shapeshifter"))),
                replaceSubtypes = true),
            Mechanic.SetPowerToughness(n(3), n(3)))),
    )

    // CR 508.1d, 509.1c: a requirement to attack, and to block
    @Test
    fun pigIronGolem() = card(
        name = "Pig Iron Golem",
        cost = "{4}",
        type = "Artifact Creature — Golem",
        pt = "5/3",
        text = """
            Vigilance
            This creature attacks or blocks each combat if able.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        static(Mechanic.MustAttack(), Mechanic.MustBlock(ObjectFilter.Any)),
    )

    // CR 601.2f: a coloured reduction for each instant and sorcery spell cast this turn; CR 707.12: copy a card and cast the copy;
    // CR 601.2b, 118.8: an additional cost of a graveyard cast
    @Test
    fun vaultskullLich() = card(
        name = "Vaultskull Lich",
        cost = "{U}{U}{U}{U}",
        type = "Creature — Skeleton Wizard",
        pt = "4/3",
        text = """
            This spell costs {U} less to cast for each instant and sorcery spell you've cast this turn.
            Whenever this creature attacks, exile up to one target instant or sorcery card from your graveyard. Copy it. You may cast the copy.
            You may cast this card from your graveyard by exiling four instant and/or sorcery cards from your graveyard in addition to paying its other costs.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), arcanum.api.CostChange.Less(ManaCost.parse("{U}")!!, instantsAndSorceriesCastThisTurn))),
        triggered(attacksSelf,
            move(target("card"), Zone.Exile, postBind = "exiled"),
            doing(Effect.CopyCard(Objects.Bound("exiled"), Players.You, bind = "copies")),
            Step.ForEach(arcanum.api.Each.Objects(Objects.Bound("copies")), "copy", listOf(
                Step.May(listOf(doing(Effect.Cast(Objects.Bound("copy"), arcanum.api.PlayKind.Cast, caster = Players.You))), Players.You))),
            targets = listOf(slot("card", inYourGraveyard(instantOrSorcery), min = 0))),
        static(Mechanic.MayPlay(Zone.Graveyard, arcanum.api.PlayKind.Cast, holder = PlayerFilter.You, additionalCost = cost(
            arcanum.api.CostPart.Exile(arcanum.api.CostObjects.Choose(instantOrSorcery, count = n(4)), from = Zone.Graveyard)))),
    )

    // CR 701.4a: revealing a Dragon card or choosing a Dragon you control is beholding; CR 601.2b: an optional additional cost; CR 608.2c
    @Test
    fun wyrmflameBurst() = card(
        name = "Wyrmflame Burst",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, you may reveal a Dragon card from your hand or choose a Dragon you control.
            Wyrmflame Burst deals 3 damage to target creature or planeswalker. If you revealed a Dragon card or chose a Dragon as you cast this spell, Wyrmflame Burst deals damage equal to the power of that card or creature instead.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(arcanum.api.CostPart.Action(KeywordAction.Behold(sub("Dragon"), n(1)), bind = "beheld")), optional = true)),
        spell(ifThen(Condition.Paid(null, times = 1, of = Objects.Self),
            damage(power(Objects.Bound("beheld")), toObjects(target("permanent"))),
            otherwise = listOf(damage(3, toObjects(target("permanent"))))),
            targets = listOf(slot("permanent", or(creature, planeswalker)))),
    )

    // CR 601.3: cast only if a creature died this turn (CR 700.4)
    @Test
    fun bleakRoamer() = card(
        name = "Bleak Roamer",
        cost = "{1}{B}",
        type = "Creature — Goblin Warlock",
        pt = "5/3",
        text = """
            Flash
            Tragic Backstory — Cast this spell only if a creature died this turn.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        static(Mechanic.CastRestriction(condition = Condition.HappenedThisTurn(EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard),
            atLeast = 1, measure = Measure.Events))).copy(abilityWord = "Tragic Backstory"),
    )

    // CR 106.6: mana spendable only on Dragon spells and abilities of Dragons; CR 701.20a: reveal from among them
    @Test
    fun sphereOfWyrmkin() = card(
        name = "Sphere of Wyrmkin",
        cost = "{1}{R}",
        type = "Artifact",
        text = """
            {1}, {T}: Add two mana in any combination of colors. Spend this mana only to cast Dragon spells or activate abilities of Dragons.
            {R}, {T}, Sacrifice this artifact: Look at the top seven cards of your library. You may reveal a Dragon card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap), doing(Effect.AddMana(arcanum.api.ManaProduction(arcanum.api.ManaKind.Choose(n(2), combination = true),
            restriction = or(and(spellFilter, sub("Dragon")), ObjectFilter.AbilityOf(kind = AbilityKind.Activated, source = and(sub("Dragon"), permanentFilter)))), Players.You))),
        activated(cost(mana("{R}"), tap, sacrificeSelf),
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(7), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(arcanum.api.Choice.Objects(sub("Dragon"), n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), arcanum.api.Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
    )

    // CR 601.2f: an increase only during your turn; CR 717.2a; CR 702.4b: double strike
    @Test
    fun crusaderClass() = card(
        name = "Crusader Class",
        cost = "{W}",
        type = "Enchantment — Class",
        text = """
            (Gain the next level as a sorcery to add its ability.)
            Spells your opponents cast during your turn cost {1} more to cast.
            {2}{W}: Level 2
            Creatures you control get +1/+1.
            {4}{W}: Level 3
            Whenever you attack, until end of turn, target attacking creature gets +1/+1 for each other attacking creature and gains double strike.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(spellFilter, opponents), arcanum.api.CostChange.More(ManaCost.parse("{1}")!!, n(1))), condition = Condition.YourTurn),
        level("{2}{W}", 2, static(pt(1, 1), affects = Objects.Each(creatureYouControl))),
        level("{4}{W}", 3, triggered(youAttack, untilEndOfTurn(target("creature"),
            Mechanic.ModifyPowerToughness(otherAttackers, otherAttackers), has(Keyword.DoubleStrike)),
            targets = listOf(slot("creature", and(attacking, creature))))),
    )

    // CR 603.4: "if you cast it" is an intervening if; CR 701.23: a search for cards with different names, none named like this card
    @Test
    fun vexmora() = card(
        name = "Vexmora",
        cost = "{2}{W}{U}{B}{R}{G}",
        type = "Legendary Creature — Dragon God",
        pt = "7/7",
        text = """
            Flying
            When Vexmora enters, if you cast it, search your library for up to five Dragon cards not named Vexmora that each have different names, reveal them, put them into your hand, then shuffle.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, doing(Effect.Search(Players.You, and(sub("Dragon"), not(ObjectFilter.Named("Vexmora"))), max = n(5), reveal = true,
            zones = listOf(Zone.Library), differentNames = true, bind = "found", searcher = Players.You)),
            move(Objects.Bound("found"), Zone.Hand), shuffle, interveningIf = Condition.CastFrom(null, Objects.Self, by = PlayerFilter.You)),
    )

    // CR 707.2: a copy for good (no duration, CR 611.2a); CR 115.3: two different targets
    @Test
    fun totalTransmutation() = card(
        name = "Total Transmutation",
        cost = "{4}{U}{U}",
        type = "Instant",
        text = "Target artifact or creature becomes a copy of another target artifact or creature.",
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(listOf(Mechanic.CopyOf(target("second permanent"))), Affected.Objects(target("permanent")), Duration.Indefinitely)),
            targets = listOf(slot("permanent", or(artifact, creature)),
                TargetSlot("second permanent", TargetKind.Objects(or(artifact, creature)), distinctFrom = listOf("permanent"), min = n(1), max = n(1)))),
    )

    // CR 603.10a: the counters it had as it last existed; CR 603.7: a delayed trigger; CR 122.6, 614.1c: the token enters with counters;
    // CR 107.1a: rounded down
    @Test
    fun amberJelly() = card(
        name = "Amber Jelly",
        cost = "{X}{G}",
        type = "Creature — Ooze",
        pt = "0/0",
        text = """
            Trample
            This creature enters with X +1/+1 counters on it.
            Split — When this creature dies, if it had two or more +1/+1 counters on it, create a token that's a copy of it at the beginning of the next end step. The token enters with half that many +1/+1 counters on it, rounded down.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(arcanum.api.Modification.EntersWithCounters(p1p1, Value.CastX(of = Objects.Self))))),
        triggered(diesSelf,
            Step.Bind(Objects.EventObject(EventRole.Before), "sacrificed as it last existed"),
            Step.Bind(Objects.EventObject(EventRole.After), "sacrificed"),
            doing(Effect.CreateDelayedTrigger(stepBegins(arcanum.api.TurnStep.End, PlayerFilter.Any), arcanum.api.Instructions(steps = listOf(
                doing(Effect.CreateToken(TokenSpec.CopyOf(Objects.Bound("sacrificed")), n(1), Players.You, counters = listOf(CountersToPut(p1p1,
                    Value.Half(Value.Of(NumericProperty.Counters(p1p1), Objects.Bound("sacrificed as it last existed"), Combine.Single), roundUp = false))))))))),
            interveningIf = Condition.ObjectMatches(Objects.EventObject(EventRole.Before), ObjectFilter.HasCounter(p1p1, atLeast = 2))).copy(abilityWord = "Split"),
    )

    // CR 111.4: a named token; CR 702.6a: equip; CR 508.5: defending player
    @Test
    fun rimefangFrostDespot() = card(
        name = "Rimefang, Frost Despot",
        cost = "{2}{W}{W}",
        type = "Legendary Creature — Dragon",
        pt = "4/3",
        text = """
            Flying, vigilance
            When Rimefang, Frost Despot dies, create Rimefang, Frost Fang, a legendary white Equipment artifact token with "Equipped creature gets +2/+0," "Whenever equipped creature attacks, tap target creature defending player controls," and equip {2}.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Vigilance,
        triggered(diesSelf, doing(Effect.CreateToken(TokenSpec.Defined(arcanum.api.FaceDefinition(name = "Rimefang, Frost Fang",
            colorIndicator = listOf(arcanum.api.Color.White), supertypes = listOf(arcanum.api.Supertype.Legendary), types = listOf(CardType.Artifact),
            subtypes = listOf(Subtype("Equipment")), abilities = listOf(
                static(pt(2, 0), affects = Objects.AttachedTo(Objects.Self)),
                triggered(on(EventPattern.Attack(ObjectFilter.Is(Objects.AttachedTo(Objects.Self)))), tapIt(target("creature")),
                    targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.DefendingPlayerOf(Objects.AttachedTo(Objects.Self)))))))),
                Keyword.Equip(manaCost("{2}"))))), n(1), Players.You))),
    )

    // CR 509.1h: the creatures blocking it; a target among them
    @Test
    fun goblinSpeartosser() = card(
        name = "Goblin Speartosser",
        cost = "{R}",
        type = "Creature — Goblin Warrior",
        pt = "1/1",
        text = """
            Haste
            Whenever this creature becomes blocked, it deals 1 damage to target creature blocking it.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(on(EventPattern.BecomesBlocked(ObjectFilter.Is(Objects.Self), ObjectFilter.Any)), damage(1, toObjects(target("creature"))),
            targets = listOf(slot("creature", and(creature, ObjectFilter.Blocking(Objects.Self))))),
    )

    // CR 601.2d: X targets, each dealt at least 1 of the 8 damage
    @Test
    fun cometHailstorm() = card(
        name = "Comet Hailstorm",
        cost = "{X}{R}{R}{R}",
        type = "Sorcery",
        text = "Comet Hailstorm deals 8 damage divided as you choose among X target creatures and/or planeswalkers.",
    ) parsesTo abilities(
        spell(damage(Value.DividedShare, toObjects(target("planeswalkers"))),
            targets = listOf(TargetSlot("planeswalkers", TargetKind.Objects(or(creature, planeswalker)), min = Value.Announced(name = "X"),
                max = Value.Announced(name = "X"), divided = n(8))), announced = listOf("X")),
    )
}
