package arcanum.parser.sets.mh1

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** MH1 chunk 14: move, put counters, reflexive trigger, replacement and reveal. Invented names, the real oracle text. */
class Mh1Chunk14MoveCountersReflexiveReplacementRevealTest {

    private val yourEndStep = stepBegins(TurnStep.End, PlayerFilter.You)
    private val untilNextEndStep = Trigger.On(EventPattern.StepBegins(TurnStep.End, PlayerFilter.Any))
    private val chosenSub = ObjectFilter.Sub(SubtypeRef.Remembered("type"))
    private val creatureInYourGraveyard = inYourGraveyard(creature)
    private val asEnterChooseType = static(Mechanic.Replacement(
        EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
        modify = listOf(Modification.AsEnters(listOf(Step.Choose(Choice.CreatureType, bind = "type", remember = true, chooser = Players.You))))))

    // CR 603.4 (intervening if), 406.3, 400.7 (a new object returns), 603.7 (delayed trigger), 205.4 (snow)
    @Test
    fun blizzardStrix() = card(name = "Mh1c14 Blizzard Strix", cost = "{4}{U}", type = "Snow Creature — Bird", pt = "3/2",
        text = """
            Flash
            Flying
            When this creature enters, if you control another snow permanent, exile target permanent other than this creature. Return that card to the battlefield under its owner's control at the beginning of the next end step.
        """,
    ) parsesTo abilities(
        Keyword.Flash, Keyword.Flying,
        triggered(entersSelf,
            move(target("permanent"), Zone.Exile, postBind = "exiled"),
            doing(Effect.CreateDelayedTrigger(untilNextEndStep, Instructions(steps = listOf(
                move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled"))))))),
            targets = listOf(slot("permanent", and(permanentFilter, another))),
            interveningIf = Condition.Exists(and(another, ObjectFilter.Super(Supertype.Snow), permanentFilter, you), atLeast = 1)),
    )

    // CR 603.4 (works only from the graveyard), 118.12 ("you may pay", "if you do"), 603.3d (target chosen as it triggers)
    @Test
    fun genesis() = card(name = "Mh1c14 Genesis", cost = "{4}{G}", type = "Creature — Incarnation", pt = "4/4",
        text = "At the beginning of your upkeep, if this creature is in your graveyard, you may pay {2}{G}. If you do, return target creature card from your graveyard to your hand.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            Step.Pay(cost = manaCost("{2}{G}"), mandatory = false, bind = "paid", payer = Players.You),
            ifThen(Condition.Did("paid"), move(target("card"), Zone.Hand)),
            targets = listOf(slot("card", creatureInYourGraveyard)),
            interveningIf = Condition.ObjectMatches(Objects.Self, ObjectFilter.InZone(Zone.Graveyard)),
            functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 701.16-ish "put onto the battlefield" (400.7: a new object), 603.7 (delayed sacrifice), 608.2d ("you may")
    @Test
    fun planeboundAccomplice() = card(name = "Mh1c14 Planebound Accomplice", cost = "{2}{R}", type = "Creature — Human Wizard", pt = "1/3",
        text = "{R}: You may put a planeswalker card from your hand onto the battlefield. Sacrifice it at the beginning of the next end step.",
    ) parsesTo abilities(
        activated(manaCost("{R}"),
            Step.Choose(Choice.Objects(and(ObjectFilter.Type(CardType.Planeswalker), inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(1)),
                bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield, postBind = "returned"),
            doing(Effect.CreateDelayedTrigger(untilNextEndStep, Instructions(steps = listOf(
                doing(Effect.Sacrifice(Objects.Bound("returned"), by = Players.You))))))),
    )

    // CR 700.2 (modes), 115.3 (a target slot for each mode), 205.3m (share a creature type)
    @Test
    fun returnFromExtinction() = card(name = "Mh1c14 Return from Extinction", cost = "{1}{B}", type = "Sorcery",
        text = """
            Choose one —
            • Return target creature card from your graveyard to your hand.
            • Return two target creature cards that share a creature type from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        modal(
            mode(move(target("card"), Zone.Hand), targets = listOf(slot("card", creatureInYourGraveyard))),
            mode(move(target("creature cards"), Zone.Hand),
                targets = listOf(TargetSlot("creature cards", TargetKind.Objects(creatureInYourGraveyard), min = n(2), max = n(2), sharing = SharedQuality.CreatureType))),
        ),
    )

    // CR 700.2d (one or both), 406.3, 400.7 (a new object returns), 108.3 (owner)
    @Test
    fun settleBeyondReality() = card(name = "Mh1c14 Settle Beyond Reality", cost = "{4}{W}", type = "Sorcery",
        text = """
            Choose one or both —
            • Exile target creature you don't control.
            • Exile target creature you control, then return it to the battlefield under its owner's control.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(move(target("creature"), Zone.Exile), targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))))),
            mode(move(target("creature"), Zone.Exile, postBind = "exiled"),
                move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled"))),
                targets = listOf(slot("creature", creatureYouControl))),
            min = 1, max = 2))),
    )

    // CR 603.6c (leaves the battlefield), 702.74a (evoke), 400.7
    @Test
    fun vesperlark() = card(name = "Mh1c14 Vesperlark", cost = "{2}{W}", type = "Creature — Elemental", pt = "2/1",
        text = """
            Flying
            When this creature leaves the battlefield, return target creature card with power 1 or less from your graveyard to the battlefield.
            Evoke {1}{W} (You may cast this spell for its evoke cost. If you do, it's sacrificed when it enters.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield)),
            move(target("card"), Zone.Battlefield),
            targets = listOf(slot("card", inYourGraveyard(creature, power(Comparison.AtMost, 1))))),
        Keyword.Evoke(manaCost("{1}{W}")),
    )

    // CR 606 (loyalty), 114 (emblem), 702.81 (retrace), 120.1
    @Test
    fun wrennAndSix() = card(name = "Mh1c14 Wrenn and Six", cost = "{R}{G}", type = "Legendary Planeswalker — Wrenn", loyalty = "3",
        text = """
            [+1]: Return up to one target land card from your graveyard to your hand.
            [−1]: Mh1c14 Wrenn and Six deals 1 damage to any target.
            [−7]: You get an emblem with "Instant and sorcery cards in your graveyard have retrace." (You may cast instant and sorcery cards from your graveyard by discarding a land card in addition to paying their other costs.)
        """,
    ) parsesTo abilities(
        loyalty(1, move(target("cards"), Zone.Hand), targets = listOf(slot("cards", inYourGraveyard(land), min = 0))),
        loyalty(-1, damage(1, toAny), targets = listOf(anyTarget)),
        loyalty(-7, doing(Effect.CreateEmblem(listOf(
            static(has(Keyword.Retrace), affects = Objects.Each(and(or(instant, sorcery), inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You))))),
            Players.You))),
    )

    // CR 700.4 (dies), 603.10a (a creature that dies sees itself die), 122.1
    @Test
    fun cordialVampire() = card(name = "Mh1c14 Cordial Vampire", cost = "{B}{B}", type = "Creature — Vampire", pt = "1/1",
        text = "Whenever this creature or another creature dies, put a +1/+1 counter on each Vampire you control.",
    ) parsesTo abilities(
        triggered(on(EventPattern.ZoneChange(or(isSelf, and(another, creature)), from = Zone.Battlefield, to = Zone.Graveyard)),
            counters(Objects.Each(and(sub("Vampire"), you)))),
    )

    // CR 603.2 (exile from the battlefield), 122.1, 400.7 (the card returns as a new object), 603.3d
    @Test
    fun soulherder() = card(name = "Mh1c14 Soulherder", cost = "{1}{W}{U}", type = "Creature — Spirit", pt = "1/1",
        text = """
            Whenever a creature is exiled from the battlefield, put a +1/+1 counter on this creature.
            At the beginning of your end step, you may exile another target creature you control, then return that card to the battlefield under its owner's control.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Exile)), counters(Objects.Self)),
        triggered(yourEndStep,
            Step.May(listOf(
                move(target("creature"), Zone.Exile, postBind = "exiled"),
                move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled")))), player = Players.You),
            targets = listOf(slot("creature", and(another, creature, you)))),
    )

    // CR 603.12 (reflexive trigger), 118.12 ("you may sacrifice"), 701.9 (discard), 701.20 (reveal), 201.3 (name)
    @Test
    fun cabalTherapist() = card(name = "Mh1c14 Cabal Therapist", cost = "{B}", type = "Creature — Horror", pt = "1/1",
        text = """
            Menace
            At the beginning of your first main phase, you may sacrifice a creature. When you do, choose a nonland card name, then target player reveals their hand and discards all cards with that name.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        triggered(stepBegins(TurnStep.PrecombatMain, PlayerFilter.You),
            Step.Pay(cost = cost(sacrificeA(creature)), mandatory = false, bind = "paid", payer = Players.You),
            ifThen(Condition.Did("paid"),
                reflexive(
                    Step.Choose(Choice.CardName(filter = nonland), bind = "name", chooser = Players.You),
                    doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player"))))), bind = "revealed")),
                    doing(Effect.Discard(players = Players.Target("player"), objects = Objects.Where(Objects.Bound("revealed"), ObjectFilter.ChosenName("name")),
                        count = n(1), filter = ObjectFilter.Any)),
                    targets = listOf(targetPlayer)))),
    )

    // CR 614.12 (as it enters), 205.3m, 613.4c (+1/+1), 602.2, 702.12 (indestructible), 611.2a
    @Test
    fun etchingsOfTheChosen() = card(name = "Mh1c14 Etchings of the Chosen", cost = "{1}{W}{B}", type = "Enchantment",
        text = """
            As this enchantment enters, choose a creature type.
            Creatures you control of the chosen type get +1/+1.
            {1}, Sacrifice a creature of the chosen type: Target creature you control gains indestructible until end of turn. (Damage and effects that say "destroy" don't destroy it.)
        """,
    ) parsesTo abilities(
        asEnterChooseType,
        static(pt(1, 1), affects = Objects.Each(and(creature, you, chosenSub))),
        activated(cost(mana("{1}"), sacrificeA(and(creature, chosenSub))),
            gains(target("creature"), Keyword.Indestructible), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 614.12, 205.3m, 613.4c (-1/-1), 702.2 (deathtouch)
    @Test
    fun plagueEngineer() = card(name = "Mh1c14 Plague Engineer", cost = "{2}{B}", type = "Creature — Phyrexian Carrier", pt = "2/2",
        text = """
            Deathtouch
            As this creature enters, choose a creature type.
            Creatures of the chosen type your opponents control get -1/-1.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        asEnterChooseType,
        static(pt(-1, -1), affects = Objects.Each(and(creature, chosenSub, opponents))),
    )

    // CR 702.75 (hideaway), 614.1c / 614.12 (enters tapped), 603.6c, 607.2e (the linked exiled card), 108.3 (its owner)
    @Test
    fun watcherForTomorrow() = card(name = "Mh1c14 Watcher for Tomorrow", cost = "{1}{U}", type = "Creature — Human Wizard", pt = "2/1",
        text = """
            Hideaway 4 (When this creature enters, look at the top four cards of your library, exile one face down, then put the rest on the bottom in a random order.)
            This creature enters tapped.
            When this creature leaves the battlefield, put the exiled card into its owner's hand.
        """,
    ) parsesTo abilities(
        Keyword.Hideaway(4),
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.EntersTapped))),
        triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield)),
            doing(Effect.Move(Objects.LinkedTo(Keyword.Hideaway.Kind), to = Destination(Zone.Hand)))),
    )

    // CR 701.20a (reveal), 700.? piles: an opponent separates, you choose one pile (CR 701.? separate into piles)
    @Test
    fun factOrFiction() = card(name = "Mh1c14 Fact or Fiction", cost = "{3}{U}", type = "Instant",
        text = "Reveal the top five cards of your library. An opponent separates those cards into two piles. Put one pile into your hand and the other into your graveyard.",
    ) parsesTo abilities(
        spell(doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(5), fromTop = true), bind = "seen")),
            Step.Choose(Choice.Player(PlayerFilter.Opponent), bind = "opponent", chooser = Players.You),
            doing(Effect.SeparatePiles(Objects.Bound("seen"), separator = Players.Bound("opponent"), chooser = Players.You,
                chosenBind = "chosen pile", otherBind = "other pile")),
            move(Objects.Bound("chosen pile"), Zone.Hand),
            move(Objects.Bound("other pile"), Zone.Graveyard)),
    )

    // CR 205.2a (a card type), 701.20a (reveal): "Choose creature or land" names the type; "of the chosen type" tests card types, not subtypes
    @Test
    fun windingWay() = card(name = "Mh1c14 Winding Way", cost = "{1}{G}", type = "Sorcery",
        text = "Choose creature or land. Reveal the top four cards of your library. Put all cards of the chosen type revealed this way into your hand and the rest into your graveyard.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.CardType(listOf(CardType.Creature, CardType.Land)), bind = "type", chooser = Players.You),
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(4), fromTop = true), bind = "seen")),
            move(Objects.Where(Objects.Bound("seen"), and(cardFilter, ObjectFilter.Type(CardTypeRef.Chosen("type")))), Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), Objects.Where(Objects.Bound("seen"), and(cardFilter, ObjectFilter.Type(CardTypeRef.Chosen("type"))))), Zone.Graveyard)),
    )
}
