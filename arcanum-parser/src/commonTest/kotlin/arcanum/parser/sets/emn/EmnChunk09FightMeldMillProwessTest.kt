package arcanum.parser.sets.emn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Eldritch Moon chunk 09: fight (CR 701.14), meld (CR 701.42, 713), mill (CR 701.17), prowess (CR 702.108) and a few restrictions. */
class EmnChunk09FightMeldMillProwessTest {
    private val instantOrSorcery = or(instant, sorcery)
    private val prowessText = "Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)"
    private val zombie = creatureToken("Zombie", listOf(Color.Black), 2, 2)

    // CR 603.4: "if no spells were cast last turn" and "if a player cast two or more spells last turn"
    private val noSpellsLastTurn = Condition.Not(Condition.HappenedLastTurn(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.Any), atLeast = 1, measure = Measure.Events))
    private val aPlayerCastTwoLastTurn = Condition.PlayerExists(PlayerFilter.Where(
        Condition.HappenedLastTurn(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.Is(Players.Tested)), atLeast = 2, measure = Measure.Events)), atLeast = 1)
    private val eachUpkeep = stepBegins(TurnStep.Upkeep, PlayerFilter.Any)

    private fun partner(name: String) = and(creature, ObjectFilter.Named(name), you, ObjectFilter.OwnedBy(PlayerFilter.You))
    /** "you both own and control" this permanent and [partner]. */
    private fun ownsBoth(partner: ObjectFilter) = Condition.And(listOf(
        Condition.ObjectMatches(Objects.Self, and(inZone(Zone.Battlefield), you, ObjectFilter.OwnedBy(PlayerFilter.You))), Condition.Exists(partner, atLeast = 1)))
    /** "exile them, then meld them into [into]" (CR 713.1a). */
    private fun meldSteps(partner: ObjectFilter, into: String) = arrayOf(
        Step.Choose(Choice.Objects(partner, n(1), n(1)), bind = "partner", chooser = Players.You),
        move(Objects.Union(listOf(Objects.Self, Objects.Bound("partner"))), Zone.Exile, postBind = "exiled"),
        doing(Effect.Action(KeywordAction.Meld(Objects.Bound("exiled"), into))))

    private fun transformsInto(name: String) = EventPattern.Transform(and(ObjectFilter.Is(Objects.Self), ObjectFilter.Named(name)))

    // ---- Fight

    // CR 701.27f ("transforms into"), 701.14a: "it" is this creature, which may fight a target chosen as the trigger is put on the Stack
    @Test
    fun aldricOfTheHollowmoor() = cardFaces(Layout.Transform,
        card(
            name = "Aldric of the Hollowmoor",
            cost = "{3}{R}{G}",
            type = "Legendary Creature — Human Werewolf",
            pt = "4/4",
            text = """
                Whenever this creature enters or transforms into Aldric of the Hollowmoor, target creature gets +4/+4 until end of turn.
                At the beginning of each upkeep, if no spells were cast last turn, transform Aldric of the Hollowmoor.
            """,
        ) to abilities(
            triggered(Trigger.On(listOf(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), transformsInto("Aldric of the Hollowmoor"))),
                pump(target("creature"), 4, 4), targets = listOf(slot("creature", creature))),
            triggered(eachUpkeep, transformSelf, interveningIf = noSpellsLastTurn),
        ),
        card(
            name = "Aldric, Unrivaled Alpha",
            cost = null,
            type = "Legendary Creature — Werewolf",
            colorIndicator = "RG",
            pt = "6/6",
            text = """
                Whenever this creature transforms into Aldric, Unrivaled Alpha, you may have it fight target non-Werewolf creature you don't control.
                At the beginning of each upkeep, if a player cast two or more spells last turn, transform Aldric.
            """,
        ) to abilities(
            triggered(on(transformsInto("Aldric, Unrivaled Alpha")),
                Step.May(listOf(doing(Effect.Fight(Objects.EventObject(EventRole.Object), target("creature")))), player = Players.You),
                targets = listOf(slot("creature", and(not(sub("Werewolf")), creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))))),
            triggered(eachUpkeep, transformSelf, interveningIf = aPlayerCastTwoLastTurn),
        ),
    )

    // ---- Meld

    // CR 603.4, 701.42a, 713.1a; CR 101.2 (the combined face's restriction)
    @Test
    fun seraphineTheRivenBlade() {
        val brunelle = partner("Brunelle, the Waning Light")
        cardFaces(Layout.Meld("Brunelle, the Waning Light"),
            card(
                name = "Seraphine, the Riven Blade",
                cost = "{2}{W}{W}",
                type = "Legendary Creature — Angel Horror",
                pt = "4/3",
                text = """
                    Flying, first strike, lifelink
                    At the beginning of your end step, if you both own and control Seraphine and a creature named Brunelle, the Waning Light, exile them, then meld them into Serabris, Voice of Terrors.
                """,
            ) to abilities(
                Keyword.Flying,
                Keyword.FirstStrike,
                Keyword.Lifelink,
                triggered(yourEndStep, *meldSteps(brunelle, "Serabris, Voice of Terrors"), interveningIf = ownsBoth(brunelle)),
            ),
            card(
                name = "Serabris, Voice of Terrors",
                cost = null,
                type = "Legendary Creature — Eldrazi Angel",
                pt = "9/10",
                text = """
                    Flying, first strike, vigilance, lifelink
                    Your opponents can't cast spells with mana value 3 or less.
                """,
            ) to abilities(
                Keyword.Flying,
                Keyword.FirstStrike,
                Keyword.Vigilance,
                Keyword.Lifelink,
                playerStatic(Mechanic.CantCast(and(spellFilter, manaValue(Comparison.AtMost, 3))), players = Players.Each(PlayerFilter.Opponent)),
            ),
        )
    }

    // CR 603.4, 701.42a, 713.1a: at the beginning of combat on your turn
    @Test
    fun cairnRats() {
        val scavengers = partner("Twilight Scavengers")
        cardFaces(Layout.Meld("Twilight Scavengers"),
            card(
                name = "Cairn Rats",
                cost = "{1}{B}",
                type = "Creature — Rat",
                pt = "2/1",
                text = "At the beginning of combat on your turn, if you both own and control this creature and a creature named Twilight Scavengers, exile them, then meld them into Chattering Throng.",
            ) to abilities(
                triggered(beginningOfCombatOnYourTurn, *meldSteps(scavengers, "Chattering Throng"), interveningIf = ownsBoth(scavengers)),
            ),
            card(
                name = "Chattering Throng",
                cost = null,
                type = "Creature — Eldrazi Horror",
                pt = "5/6",
                text = """
                    Haste
                    Menace (This creature can't be blocked except by two or more creatures.)
                    When this creature enters, other creatures you control get +1/+0 and gain menace until end of turn.
                """,
            ) to abilities(
                Keyword.Haste,
                Keyword.Menace,
                triggered(entersSelf, pump(Objects.Each(and(another, creature, you)), 1, 0, has(Keyword.Menace))),
            ),
        )
    }

    // CR 608.2c, 701.42a: an activated ability checks "if you both own and control" only as it resolves
    @Test
    fun hollowmereBattlements() {
        val garrison = partner("Hollowmere Garrison")
        cardFaces(Layout.Meld("Hollowmere Garrison"),
            card(
                name = "Hollowmere Battlements",
                cost = null,
                type = "Land",
                text = """
                    {T}: Add {C}.
                    {R}, {T}: Target creature gains haste until end of turn.
                    {3}{R}{R}, {T}: If you both own and control this land and a creature named Hollowmere Garrison, exile them, then meld them into Hollowmere, the Twisting Township.
                """,
            ) to abilities(
                addOne("{C}"),
                activated(cost(mana("{R}"), tap), gains(target("creature"), Keyword.Haste), targets = listOf(slot("creature", creature))),
                activated(cost(mana("{3}{R}{R}"), tap), ifThen(ownsBoth(garrison), *meldSteps(garrison, "Hollowmere, the Twisting Township"))),
            ),
            card(
                name = "Hollowmere, the Twisting Township",
                cost = null,
                type = "Legendary Creature — Eldrazi Ooze",
                pt = "7/4",
                text = """
                    Trample, haste
                    Whenever Hollowmere attacks, create two 3/2 colorless Eldrazi Horror creature tokens that are tapped and attacking.
                """,
            ) to abilities(
                Keyword.Trample,
                Keyword.Haste,
                triggered(attacksSelf, doing(Effect.CreateToken(eldraziHorror, n(2), Players.You, tapped = true, attacking = AttackTarget.Chosen))),
            ),
        )
    }

    // ---- Mill

    // CR 701.17a; CR 601.2a, 305.1: a permission to cast from the graveyard, once during each of your turns
    @Test
    fun gretchenAndGerolt() = card(
        name = "Gretchen and Gerolt",
        cost = "{2}{U}{B}",
        type = "Legendary Creature — Human Wizard",
        pt = "4/4",
        text = """
            When Gretchen and Gerolt enters, mill four cards.
            Once during each of your turns, you may cast a Zombie creature spell from your graveyard.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, mill(4)),
        static(Mechanic.MayPlay(Zone.Graveyard, how = PlayKind.Cast, perTurn = 1, holder = PlayerFilter.You, resultingSpell = and(sub("Zombie"), creature)),
            affects = Objects.Each(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You))), condition = Condition.YourTurn),
    )

    // CR 701.17a, 608.2c (the graveyard after the mill); CR 508.1d
    @Test
    fun weatheredAngler() = cardFaces(Layout.Transform,
        card(
            name = "Weathered Angler",
            cost = "{2}{U}",
            type = "Creature — Human",
            pt = "2/3",
            text = "{T}: Mill two cards. Then if there is a colorless creature card in your graveyard, transform this creature. (To mill two cards, put the top two cards of your library into your graveyard.)",
        ) to abilities(
            activated(cost(tap), mill(2), ifThen(Condition.Exists(inYourGraveyard(ObjectFilter.Colorless, creature), atLeast = 1), transformSelf)),
        ),
        card(
            name = "Ghastly Anglerfish",
            cost = null,
            type = "Creature — Eldrazi Fish",
            pt = "4/5",
            text = "{6}: Creatures your opponents control attack this turn if able.",
        ) to abilities(
            activated(manaCost("{6}"), untilEndOfTurn(Objects.Each(creatureOpponentControls), Mechanic.MustAttack())),
        ),
    )

    // CR 606.4; CR 115.6 (up to one target), 611.2b (until your next turn); CR 608.2d (chosen after the mill); CR 114.1 (emblem), 107.3
    @Test
    fun morwennaTheFinalHope() = card(
        name = "Morwenna, the Final Hope",
        cost = "{1}{B}{B}",
        type = "Legendary Planeswalker — Liliana",
        loyalty = "3",
        text = """
            [+1]: Up to one target creature gets -2/-1 until your next turn.
            [−2]: Mill two cards, then you may return a creature card from your graveyard to your hand.
            [−7]: You get an emblem with "At the beginning of your end step, create X 2/2 black Zombie creature tokens, where X is two plus the number of Zombies you control."
        """,
    ) parsesTo abilities(
        loyalty(1, doing(Effect.ApplyMechanics(listOf(pt(-2, -1)), Affected.Objects(target("creature")), Duration.UntilYourNextTurn)),
            targets = listOf(slot("creature", creature, min = 0))),
        loyalty(-2, mill(2),
            Step.Choose(Choice.Objects(inYourGraveyard(creature), n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand)),
        loyalty(-7, doing(Effect.CreateEmblem(listOf(
            triggered(yourEndStep, create(zombie, Value.Sum(listOf(n(2), count(and(sub("Zombie"), you))))))), Players.You))),
    )

    // ---- Prowess

    // CR 601.2f; CR 702.108a; CR 701.9: the whole hand is discarded, however many cards it has
    @Test
    fun pandemoniumReveler() = card(
        name = "Pandemonium Reveler",
        cost = "{6}{R}{R}",
        type = "Creature — Devil Horror",
        pt = "3/4",
        text = """
            This spell costs {1} less to cast for each instant and sorcery card in your graveyard.
            $prowessText
            When this creature enters, discard your hand, then draw three cards.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{1}")!!, count(inYourGraveyard(instantOrSorcery))))),
        Keyword.Prowess,
        triggered(entersSelf,
            doing(Effect.Discard(Players.You, n(1), ObjectFilter.Any, objects = Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))))),
            draw(3)),
    )

    // CR 106.6; CR 603.4 (instants and sorceries counted together); CR 601.2f
    @Test
    fun inquisitiveHomunculus() = cardFaces(Layout.Transform,
        card(
            name = "Inquisitive Homunculus",
            cost = "{1}{U}",
            type = "Creature — Homunculus",
            pt = "1/1",
            text = """
                {T}: Add {C}. Spend this mana only to cast an instant or sorcery spell.
                At the beginning of your upkeep, if there are three or more instant and/or sorcery cards in your graveyard, transform this creature.
            """,
        ) to abilities(
            activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{C}")!!), restriction = and(spellFilter, instantOrSorcery)), Players.You))),
            triggered(yourUpkeep, transformSelf, interveningIf = Condition.Exists(inYourGraveyard(instantOrSorcery), atLeast = 3)),
        ),
        card(
            name = "Ravenous Reader",
            cost = null,
            type = "Creature — Eldrazi Homunculus",
            pt = "3/4",
            text = """
                $prowessText
                Instant and sorcery spells you cast cost {1} less to cast.
            """,
        ) to abilities(
            Keyword.Prowess,
            static(Mechanic.CostChange(and(instantOrSorcery, spellFilter, you), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
        ),
    )

    // CR 702.108a, 602.1
    @Test
    fun inventiveSkaab() = card(
        name = "Inventive Skaab",
        cost = "{2}{U}",
        type = "Creature — Zombie Horror",
        pt = "2/3",
        text = """
            $prowessText
            {U}: This creature gets +1/-1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Prowess,
        activated(manaCost("{U}"), pump(Objects.Self, 1, -1)),
    )

    // CR 601.2i, 502.3
    @Test
    fun wispOfHoarfrost() = card(
        name = "Wisp of Hoarfrost",
        cost = "{2}{U}{U}",
        type = "Creature — Spirit",
        pt = "3/3",
        text = """
            Flying
            $prowessText
            Whenever you cast an instant or sorcery spell, tap target creature an opponent controls. That creature doesn't untap during its controller's next untap step.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Prowess,
        triggered(youCast(instantOrSorcery), tapIt(target("creature")), doesntUntapNext(target("creature")),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // ---- Mana, additional costs, restrictions

    // CR 608.2c, 608.2f: every player draws before any player discards
    @Test
    fun vultureReachAsylum() = card(
        name = "Vulture Reach Asylum",
        cost = null,
        type = "Legendary Land",
        text = """
            {T}: Add {C}.
            {2}, {T}: Each player draws a card, then discards a card.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(mana("{2}"), tap), draw(1, Players.Each(PlayerFilter.Any)), discard(1, Players.Each(PlayerFilter.Any))),
    )

    // CR 601.2b, 608.2h: the sacrificed creature's mana value as it last existed; CR 701.23a
    @Test
    fun uncannyEvolution() = card(
        name = "Uncanny Evolution",
        cost = "{1}{G}{G}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Search your library for a creature card with mana value X or less, where X is 2 plus the sacrificed creature's mana value. Put that card onto the battlefield, then shuffle. Exile Uncanny Evolution.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature, preBind = "sacrificed")))),
        spell(
            search(and(creature, ObjectFilter.ManaValue(Comparison.AtMost,
                Value.Sum(listOf(n(2), Value.Of(NumericProperty.ManaValue, Objects.Bound("sacrificed"), Combine.Single)))))),
            move(Objects.Bound("found"), Zone.Battlefield),
            shuffle,
            move(Objects.Self, Zone.Exile)),
    )

    // CR 509.1b
    @Test
    fun raggedHaunter() = card(
        name = "Ragged Haunter",
        cost = "{1}{U}",
        type = "Creature — Spirit",
        pt = "2/1",
        text = """
            Flying
            This creature can block only creatures with flying.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CanBlockOnly(and(creature, kw(Keyword.Flying)))),
    )

    // CR 508.1c, 509.1b: any one player with an empty hand is enough
    @Test
    fun wolfishPrototype() = card(
        name = "Wolfish Prototype",
        cost = "{2}",
        type = "Artifact Creature — Wolf Construct",
        pt = "5/5",
        text = "This creature can't attack or block unless a player has no cards in hand.",
    ) parsesTo abilities(
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), condition = Condition.Not(Condition.PlayerExists(
            PlayerFilter.Where(Condition.Compare(Value.HandSize(Players.Tested), Comparison.Equal, n(0))), atLeast = 1))),
    )
}
