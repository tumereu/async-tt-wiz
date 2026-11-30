package arcanum.parser.sets.stx

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

class StxChunk12MechanicsTest {
    private fun addMana(kind: ManaKind) = Step.Do(Effect.AddMana(ManaProduction(kind), Players.You))
    private fun additionalCost(vararg parts: CostPart) = static(Mechanic.AdditionalCost(cost = cost(*parts)))
    private fun lessCost(mana: String, filter: ObjectFilter = ObjectFilter.Is(Objects.Self)) =
        Mechanic.CostChange(filter, CostChange.Less(ManaCost.parse(mana)!!, n(1)))
    private val anyColor = anyOneColor(1)
    private val tapColorless = tapForColorless
    private val tapAnyColor = activated(cost(tap), addMana(anyColor))
    private val instantOrSorceryCast = EventPattern.Cast(instantOrSorcery, PlayerFilter.You)

    // CR 509.1b (can't be blocked), 602.5d, 605.1a (a mana ability), 602.2 (the two abilities each cost {T})
    @Test
    fun accessTunnel() = card(
        name = "Passage Culvert", cost = null, type = "Land",
        text = """
            {T}: Add {C}.
            {3}, {T}: Target creature with power 3 or less can't be blocked this turn.
        """,
    ) parsesTo abilities(
        tapColorless,
        activated(cost(mana("{3}"), tap), Step.Do(Effect.ApplyMechanics(listOf(Mechanic.CantBeBlocked), Affected.Objects(target("creature")), Duration.EndOfTurn)),
            targets = listOf(slot("creature", and(creature, power(Comparison.AtMost, 3))))),
    )

    // CR 106.1b (one color for all of it), 605.1a; X is the life gained so far this turn (CR 119.3, 608.2h)
    @Test
    fun accomplishedAlchemist() = card(
        name = "Adept Distiller", cost = "{3}{G}", type = "Creature — Elf Druid", pt = "2/5",
        text = """
            {T}: Add one mana of any color.
            {T}: Add X mana of any one color, where X is the amount of life you gained this turn.
        """,
    ) parsesTo abilities(
        tapAnyColor,
        activated(cost(tap), addMana(ManaKind.Choose(amount = Value.EventsThisTurn(EventPattern.GainLife(PlayerFilter.You), Measure.Amount)))),
    )

    // CR 605.1a (still a mana ability), 602.5d (sorcery timing), 118.12 (returning itself as a cost)
    @Test
    fun grinningIgnus() = card(
        name = "Smirking Cinder", cost = "{2}{R}", type = "Creature — Elemental", pt = "2/2",
        text = "{R}, Return this creature to its owner's hand: Add {C}{C}{R}. Activate only as a sorcery.",
    ) parsesTo abilities(
        activated(cost(mana("{R}"), CostPart.ReturnToHand(CostObjects.Self)), addMana(ManaKind.Fixed(ManaCost.parse("{C}{C}{R}")!!)), rules = asSorcery),
    )

    // CR 602.5d (timing), 602.5b (a restriction on activation), 122.1a (+1/+1 counter)
    @Test
    fun hallOfOracles() = card(
        name = "Chamber of Seers", cost = null, type = "Land",
        text = """
            {T}: Add {C}.
            {1}, {T}: Add one mana of any color.
            {T}: Put a +1/+1 counter on target creature. Activate only as a sorcery and only if you've cast an instant or sorcery spell this turn.
        """,
    ) parsesTo abilities(
        tapColorless,
        activated(cost(mana("{1}"), tap), addMana(anyColor)),
        activated(cost(tap), counters(target("creature"), 1), targets = listOf(slot("creature", creature)),
            rules = asSorcery.copy(condition = Condition.HappenedThisTurn(instantOrSorceryCast, atLeast = 1, measure = Measure.Events))),
    )

    // CR 602.2 (both abilities have {T} in their costs), 701.21 (sacrifice itself)
    @Test
    fun letterOfAcceptance() = card(
        name = "Missive of Welcome", cost = "{3}", type = "Artifact",
        text = """
            {T}: Add one mana of any color.
            {2}, {T}, Sacrifice this artifact: Draw a card.
        """,
    ) parsesTo abilities(
        tapAnyColor,
        activated(cost(mana("{2}"), tap, sacrificeSelf), draw(1)),
    )

    // CR 118.8, 601.2b, 601.2f: a sacrifice or a mana payment, chosen as the spell is cast
    @Test
    fun bayouGroff() = card(
        name = "Marsh Gnarlhound", cost = "{1}{G}", type = "Creature — Plant Dog", pt = "5/4",
        text = "As an additional cost to cast this spell, sacrifice a creature or pay {3}.",
    ) parsesTo abilities(
        additionalCost(CostPart.OneOf(listOf(cost(sacrificeA(creature)), cost(mana("{3}"))))),
    )

    // CR 118.8, 601.2b: exile from the caster's own graveyard (remembered as "exiled"), X = its mana value; CR 614.6 (dies -> exile), 608.2n
    @Test
    fun draconicIntervention() = card(
        name = "Wyrm Reckoning", cost = "{2}{R}{R}", type = "Sorcery",
        text = """
            As an additional cost to cast this spell, exile an instant or sorcery card from your graveyard.
            Wyrm Reckoning deals X damage to each non-Dragon creature, where X is the exiled card's mana value. If a creature dealt damage this way would die this turn, exile it instead.
            Exile Wyrm Reckoning.
        """,
    ) parsesTo abilities(
        additionalCost(CostPart.Exile(CostObjects.Choose(instantOrSorcery, count = n(1)), from = Zone.Graveyard, postBind = "exiled")),
        spell(
            damage(Value.Of(NumericProperty.ManaValue, Objects.Bound("exiled"), Combine.Single), toObjects(Objects.Each(and(not(sub("Dragon")), creature)))),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.Replacement(
                EventPattern.ZoneChange(
                    and(ObjectFilter.Is(Objects.Each(and(not(sub("Dragon")), creature))), creature,
                        ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter()), role = EventRole.Object)),
                    from = Zone.Battlefield, to = Zone.Graveyard),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))), null, Duration.EndOfTurn)),
            move(Objects.Self, Zone.Exile)),
    )

    // CR 118.8, 701.13 (exile), 601.2b
    @Test
    fun necroticFumes() = card(
        name = "Gravemist Ritual", cost = "{1}{B}{B}", type = "Sorcery — Lesson",
        text = """
            As an additional cost to cast this spell, exile a creature you control.
            Exile target creature or planeswalker.
        """,
    ) parsesTo abilities(
        additionalCost(CostPart.Exile(CostObjects.Choose(creatureYouControl, count = n(1)), from = Zone.Battlefield)),
        spell(move(target("permanent"), Zone.Exile), targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker))))),
    )

    // CR 701.21a (a player sacrifices only their own permanents), 608.2h (the sacrificed creature's power as it last existed)
    @Test
    fun tendThePests() = card(
        name = "Mind the Vermin", cost = "{B}{G}", type = "Instant",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Create X 1/1 black and green Pest creature tokens with "When this token dies, you gain 1 life," where X is the sacrificed creature's power.
        """,
    ) parsesTo abilities(
        additionalCost(sacrificeA(creature, preBind = "sacrificed")),
        spell(create(pest, power(Objects.Bound("sacrificed")))),
    )

    // CR 101.2 / 701.6a: "can't be countered", including a counter by ward (CR 702.21a)
    @Test
    fun heatedDebate() = card(
        name = "Blazing Quarrel", cost = "{2}{R}", type = "Instant",
        text = """
            This spell can't be countered. (This includes by the ward ability.)
            Blazing Quarrel deals 4 damage to target creature or planeswalker.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        spell(damage(4, toObjects(target("permanent"))),
            targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker))))),
    )

    // CR 601.2 (casting without paying), 702.4 (double strike), 614.1a (instead of the graveyard)
    @Test
    fun efreetFlamepainter() = card(
        name = "Djinn Inkcaster", cost = "{3}{R}", type = "Creature — Efreet Shaman", pt = "1/4",
        text = """
            Double strike
            Whenever this creature deals combat damage to a player, you may cast target instant or sorcery card from your graveyard without paying its mana cost. If that spell would be put into your graveyard, exile it instead.
        """,
    ) parsesTo abilities(
        Keyword.DoubleStrike,
        triggered(combatDamageToAPlayer,
            Step.May(listOf(doing(Effect.Cast(target("card"), PlayKind.Cast, withoutPaying = true, bind = "spell", caster = Players.You))), Players.You),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Bound("spell")), from = Zone.Stack, to = Zone.Graveyard),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))), null, Duration.Indefinitely)),
            targets = listOf(slot("card", inYourGraveyard(instantOrSorcery)))),
    )

    // CR 707.10 (copy a spell, new targets), 118.12
    @Test
    fun roothaMercurialArtist() = card(
        name = "Quillen, Prismatic Doodler", cost = "{1}{U}{R}", type = "Legendary Creature — Orc Shaman", pt = "1/4",
        text = "{2}, Return Quillen to its owner's hand: Copy target instant or sorcery spell you control. You may choose new targets for the copy.",
    ) parsesTo abilities(
        activated(cost(mana("{2}"), CostPart.ReturnToHand(CostObjects.Self)),
            doing(Effect.CopySpell(target("spell"), Players.You, newTargets = true)),
            targets = listOf(slot("spell", and(instantOrSorcery, spellFilter, you)))),
    )

    // CR 601.2f (a cost reduction that depends on the chosen target), 401.4 (the position in the library: second from the top)
    @Test
    fun buryInBooks() = card(
        name = "Shelve Away", cost = "{4}{U}", type = "Instant",
        text = """
            This spell costs {2} less to cast if it targets an attacking creature.
            Put target creature into its owner's library second from the top.
        """,
    ) parsesTo abilities(
        static(lessCost("{2}"), condition = Condition.ObjectMatches(target("creature"), attacking)),
        spell(move(target("creature"), Zone.Library, position = 1), targets = listOf(slot("creature", creature))),
    )

    // CR 601.2f, 111.1 (token), 613.1b (control), 702.10 (haste)
    @Test
    fun mascotInterception() = card(
        name = "Prankster Snatch", cost = "{3}{R}", type = "Sorcery",
        text = """
            This spell costs {3} less to cast if it targets a creature token.
            Gain control of target creature until end of turn. Untap that creature. It gets +2/+0 and gains haste until end of turn.
        """,
    ) parsesTo abilities(
        static(lessCost("{3}"), condition = Condition.ObjectMatches(target("creature"), and(creature, token))),
        spell(
            untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)),
            untapIt(target("creature")),
            untilEndOfTurn(target("creature"), pt(2, 0), has(Keyword.Haste)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 601.2f, 119.3 (life gained), 608.2h
    @Test
    fun mortalitySpear() = card(
        name = "Lance of Mending", cost = "{2}{B}{G}", type = "Instant",
        text = """
            This spell costs {2} less to cast if you gained life this turn.
            Destroy target nonland permanent.
        """,
    ) parsesTo abilities(
        static(lessCost("{2}"), condition = Condition.HappenedThisTurn(EventPattern.GainLife(PlayerFilter.You), atLeast = 1, measure = Measure.Events)),
        spell(destroy(target("permanent")), targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
    )

    // CR 601.2f, 118.7 (cost reductions on spells cast by you, by type and mana value)
    @Test
    fun spectacleMage() = card(
        name = "Lens Conjurer", cost = "{1}{U}{R}", type = "Creature — Bird Shaman", pt = "2/2",
        text = """
            Flying
            Instant and sorcery spells you cast with mana value 5 or greater cost {1} less to cast.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(lessCost("{1}", and(instantOrSorcery, spellFilter, you, manaValue(Comparison.AtLeast, 5)))),
    )
}
