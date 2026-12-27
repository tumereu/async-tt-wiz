package arcanum.parser.sets.znr

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

class ZnrChunk07bEffectsTest {
    private val partyReminder = "(Your party consists of up to one each of Cleric, Rogue, Warrior, and Wizard.)"
    private val party: Value = Value.PartySize(Players.You)
    private val kickedSpell: ObjectFilter = ObjectFilter.WasPaid(Keyword.Kicker.Kind, times = 1)
    private val alsoPartyTypes: Ability = static(Mechanic.SetTypes(addSubtypes = listOf("Cleric", "Rogue", "Warrior", "Wizard").map { SubtypeRef.Literal(Subtype(it)) }),
        characteristicDefining = true)
    private fun bound(name: String): Objects = Objects.Bound(name)
    private fun choose(filter: ObjectFilter, min: Value, max: Value, bind: String, chooser: Players = Players.You, from: Objects? = null): Step =
        Step.Choose(Choice.Objects(filter, min, max, from = from), bind = bind, chooser = chooser)
    private fun choose(filter: ObjectFilter, min: Int, max: Int, bind: String, chooser: Players = Players.You, from: Objects? = null): Step =
        choose(filter, n(min), n(max), bind, chooser, from)
    private fun addMana(kind: ManaKind): Step = doing(Effect.AddMana(ManaProduction(kind), Players.You))

    // CR 700.8 (party), 701.20a (the opponent chooses which cards they reveal), 701.9a (discard), 115.1 (target opponent)
    @Test
    fun acquisitionsExpert() = card(
        name = "Covert Procurer",
        cost = "{1}{B}",
        type = "Creature — Human Rogue",
        pt = "1/2",
        text = "When this creature enters, target opponent reveals a number of cards from their hand equal to the number of creatures in your party. You choose one of those cards. That player discards that card. $partyReminder",
    ) parsesTo abilities(
        triggered(entersSelf,
            choose(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent")))), party, party, "revealed",
                chooser = Players.Target("opponent")),
            doing(Effect.Reveal(bound("revealed"))),
            choose(ObjectFilter.Any, 1, 1, "chosen", from = bound("revealed")),
            doing(Effect.Discard(Players.Target("opponent"), n(1), ObjectFilter.Any, objects = bound("chosen"))),
            targets = listOf(targetOpponent)),
    )

    // CR 400.11a (outside the game: a card you own), 201.2 (a card with that name), 701.20a (reveal)
    @Test
    fun legionAngel() = card(
        name = "Cohort Seraph",
        cost = "{2}{W}{W}",
        type = "Creature — Angel Warrior",
        pt = "4/3",
        text = """
            Flying
            When this creature enters, you may reveal a card you own named Cohort Seraph from outside the game and put it into your hand.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf,
            choose(ObjectFilter.Named("Cohort Seraph"), 0, 1, "chosen", from = Objects.Each(and(inZone(Zone.Outside), ObjectFilter.OwnedBy(PlayerFilter.You)))),
            doing(Effect.Reveal(bound("chosen"))),
            move(bound("chosen"), Zone.Hand)),
    )

    // CR 701.21a (sacrifice X lands you control, all if fewer, CR 609.3), 305.2 (additional land plays, X as it resolves, CR 608.2h),
    // 614.1c, 611.2a (lands enter tapped until end of turn)
    @Test
    fun nahirisLithoforming() = card(
        name = "Stoneshaper's Remaking",
        cost = "{X}{R}{R}",
        type = "Sorcery",
        text = "Sacrifice X lands. For each land sacrificed this way, draw a card. You may play X additional lands this turn. Lands you control enter tapped this turn.",
    ) parsesTo abilities(
        spell(
            choose(and(land, you), Value.Announced("X"), Value.Announced("X"), "sacrificed"),
            // CR 608.2h: a land as it last existed on the battlefield
            doing(Effect.Sacrifice(bound("sacrificed"), preBind = "sacrificed")),
            doing(Effect.Draw(Players.You, Value.Count(Objects.Where(bound("sacrificed"), land)))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.ExtraLandPlays(0, amount = Value.Announced("X"))), Affected.Players(Players.You), Duration.EndOfTurn)),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(EventPattern.ZoneChange(and(land, you), to = Zone.Battlefield),
                modify = listOf(Modification.EntersTapped))), null, Duration.EndOfTurn)),
            announced = listOf("X")),
    )

    // CR 701.23a (one card of each kind; one may not be found, CR 701.23b), 701.20a (revealed), 119.4, 601.2h, 602.2b (no life paid and no
    // nonland permanent sacrificed toward a cost; mana abilities too, CR 605.1a)
    @Test
    fun yasharnImplacableEarth() = card(
        name = "Ghorvash, Rooted Earth",
        cost = "{2}{G}{W}",
        type = "Legendary Creature — Elemental Boar",
        pt = "4/4",
        text = """
            When Ghorvash enters, search your library for a basic Forest card and a basic Plains card, reveal those cards, put them into your hand, then shuffle.
            Players can't pay life or sacrifice nonland permanents to cast spells or activate abilities.
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            search(and(ObjectFilter.Super(Supertype.Basic), sub("Forest")), reveal = true),
            search(and(ObjectFilter.Super(Supertype.Basic), sub("Plains")), reveal = true, bind = "found2"),
            move(Objects.Union(listOf(bound("found"), bound("found2"))), Zone.Hand),
            shuffle),
        Ability.Static(listOf(Mechanic.CantPayLifeToCastOrActivate(), Mechanic.CantSacrificeToCastOrActivate(and(nonland, permanentFilter))),
            affects = Affected.Players(Players.Each(PlayerFilter.Any))),
    )

    // CR 604.3, 205.3 (its creature types in every zone), 700.8a (party), 106.1a (one mana of any color)
    @Test
    fun stoneworkPackbeast() = card(
        name = "Carved Pack Mule",
        cost = "{2}",
        type = "Artifact Creature — Beast",
        pt = "2/1",
        text = """
            Carved Pack Mule is also a Cleric, Rogue, Warrior, and Wizard.
            {2}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        alsoPartyTypes,
        activated(manaCost("{2}"), addMana(ManaKind.Choose(n(1)))),
    )

    // CR 508.3e (cr 43: once for each player attacked with equipped creatures), 701.3d (unattach), 701.26a (tap), 702.12b (indestructible), 611.2a
    @Test
    fun akiriFearlessVoyager() = card(
        name = "Talira, Unbroken Rover",
        cost = "{1}{R}{W}",
        type = "Legendary Creature — Kor Warrior",
        pt = "3/3",
        text = """
            Whenever you attack a player with one or more equipped creatures, draw a card.
            {W}: You may unattach an Equipment from a creature you control. If you do, tap that creature and it gains indestructible until end of turn.
        """,
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.Attack(and(ObjectFilter.Attached(attachments = equipment), creature, you), target = RecipientFilter(players = PlayerFilter.Any))),
            oneOrMore = true, batchPerPlayer = true), draw(1)),
        activated(manaCost("{W}"),
            choose(and(equipment, ObjectFilter.Attached(to = Objects.Each(creatureYouControl))), 0, 1, "unattached"),
            Step.Bind(Objects.AttachedTo(bound("unattached")), "creature"),
            doing(Effect.Unattach(bound("unattached"))),
            ifThen(Condition.NonEmpty("unattached"), tapIt(bound("creature")), gains(bound("creature"), Keyword.Indestructible))),
    )

    // CR 604.3, 205.3 (also every party type), 601.2f (costs {1} less for each creature in your party, CR 700.8)
    @Test
    fun veteranAdventurer() = card(
        name = "Seasoned Trailblazer",
        cost = "{5}{G}",
        type = "Creature — Human",
        pt = "5/5",
        text = """
            Seasoned Trailblazer is also a Cleric, Rogue, Warrior, and Wizard.
            This spell costs {1} less to cast for each creature in your party.
            Vigilance
        """,
    ) parsesTo abilities(
        alsoPartyTypes,
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{1}")!!, party))),
        Keyword.Vigilance,
    )

    // CR 702.33d (a kicked spell), 601.2i (cast), 701.20 (look), 702.33a (a card with a kicker ability), 401.4 (the rest on the bottom in a
    // random order)
    @Test
    fun coralhelmChronicler() = card(
        name = "Reefcrest Annalist",
        cost = "{2}{U}",
        type = "Creature — Merfolk Wizard",
        pt = "2/2",
        text = """
            Whenever you cast a kicked spell, draw a card, then discard a card.
            When this creature enters, look at the top five cards of your library. You may reveal a card with a kicker ability from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        triggered(youCast(kickedSpell), draw(1), discard(1)),
        triggered(entersSelf,
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(5), fromTop = true), Players.You, bind = "seen")),
            choose(and(cardFilter, kw(Keyword.Kicker.Kind)), 0, 1, "chosen", from = bound("seen")),
            doing(Effect.Reveal(bound("chosen"))),
            move(bound("chosen"), Zone.Hand),
            doing(Effect.Move(Objects.Except(bound("seen"), bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
    )

    // CR 106.1a, 605.1a (a mana ability of one of two colors), 702.33d (a kicked spell), 601.2i
    @Test
    fun lullmagesFamiliar() = card(
        name = "Tidesinger's Companion",
        cost = "{1}{G}{U}",
        type = "Creature — Beast",
        pt = "2/4",
        text = """
            {T}: Add {G} or {U}.
            Whenever you cast a kicked spell, you gain 2 life.
        """,
    ) parsesTo abilities(
        activated(cost(tap), addMana(ManaKind.Choose(n(1), colors = listOf(ColorRef.Literal(Color.Green), ColorRef.Literal(Color.Blue))))),
        triggered(youCast(kickedSpell), gainLife(2)),
    )

    // CR 702.33d (a kicked spell), 613.4b (base power and toughness, layer 7b), 611.2a
    @Test
    fun risenRiptide() = card(
        name = "Surging Undertow",
        cost = "{2}{U}",
        type = "Creature — Elemental",
        pt = "0/5",
        text = "Whenever you cast a kicked spell, this creature has base power and toughness 5/5 until end of turn.",
    ) parsesTo abilities(
        triggered(youCast(kickedSpell), untilEndOfTurn(Objects.Self, Mechanic.SetPowerToughness(n(5), n(5)))),
    )

    // CR 508.1 (it attacks with at least one other attacking Warrior), 122.1 (+1/+1 counter)
    @Test
    fun pairedTactician() = card(
        name = "Twinned Strategist",
        cost = "{2}{W}",
        type = "Creature — Human Warrior",
        pt = "3/2",
        text = "Whenever this creature and at least one other Warrior attack, put a +1/+1 counter on this creature.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Attack(ObjectFilter.Is(Objects.Self), withOthers = 1, others = sub("Warrior"))), counters(Objects.Self)),
    )

    // CR 105.2c (colorless), 613.4c (layer 7c), 106.12 (tapping a permanent for mana; a triggered mana ability, CR 605.1b), 601.2i (cast)
    @Test
    fun forsakenMonument() = card(
        name = "Abandoned Obelisk",
        cost = "{5}",
        type = "Legendary Artifact",
        text = """
            Colorless creatures you control get +2/+2.
            Whenever you tap a permanent for {C}, add an additional {C}.
            Whenever you cast a colorless spell, you gain 2 life.
        """,
    ) parsesTo abilities(
        static(pt(2, 2), affects = Objects.Each(and(ObjectFilter.Colorless, creature, you))),
        triggered(on(EventPattern.Tap(and(permanentFilter, you), forMana = true, producing = ManaCost.parse("{C}")!!)),
            addMana(ManaKind.Fixed(ManaCost.parse("{C}")!!))),
        triggered(youCast(and(ObjectFilter.Colorless, spellFilter)), gainLife(2)),
    )
}
