package arcanum.parser.sets.emn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Eldritch Moon chunk 12: counters turned into tokens, mana of two colors, permanents that enter tapped, a card from outside the game, sacrifices,
 * optional searches, triggers that tap a creature, and two piles.
 */
class EmnChunk12CountersSearchTapPilesTest {
    private val zombie: TokenSpec = creatureToken("Zombie", listOf(Color.Black), 2, 2)

    // CR 604.3a isn't met (a bonus, not "power is equal to"), so 613.4c: +1/+1 for each, counted anew all the time
    @Test
    fun bonefieldVanguard() = card(
        name = "Bonefield Vanguard",
        cost = "{2}{B}",
        type = "Creature — Zombie",
        pt = "1/1",
        text = "This creature gets +1/+1 for each creature card in your graveyard.",
    ) parsesTo abilities(
        static(Mechanic.ModifyPowerToughness(count(inYourGraveyard(creature)), count(inYourGraveyard(creature)))),
    )

    // CR 614.1c (enters with counters), 122.1; any player's spell; CR 118.12: "remove …. If you do" is a cost paid as the ability resolves, one it
    // must pay if it can
    @Test
    fun gallowsgraveThrong() = card(
        name = "Gallowsgrave Throng",
        cost = "{4}{B}{B}",
        type = "Creature — Zombie",
        pt = "0/0",
        text = """
            This creature enters with five +1/+1 counters on it.
            Whenever a player casts a spell, remove a +1/+1 counter from this creature. If you do, create a 2/2 black Zombie creature token.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(p1p1, n(5))))),
        triggered(on(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.Any)),
            Step.Pay(cost(CostPart.RemoveCounters(p1p1, n(1), CostObjects.Self)), payer = Players.You, mandatory = true, bind = "paid"),
            ifThen(Condition.Did("paid"), create(zombie))),
    )

    // CR 614.1d, 110.5b; CR 605.1a: a mana ability although it costs mana itself, a color chosen for each of the two mana (106.1b); CR 603.6c: "put
    // into a graveyard from the battlefield", its own cost's sacrifice included
    @Test
    fun cloudedPrismFlask() = card(
        name = "Clouded Prism Flask",
        cost = "{1}",
        type = "Artifact",
        text = """
            This artifact enters tapped.
            {2}, {T}, Sacrifice this artifact: Add two mana in any combination of colors.
            When this artifact is put into a graveyard from the battlefield, draw a card.
        """,
    ) parsesTo abilities(
        entersTapped,
        activated(cost(mana("{2}"), tap, sacrificeSelf),
            doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(2), combination = true)), Players.You))),
        triggered(diesSelf, draw(1)),
    )

    // CR 614.1d, 614.12: "nonbasic" describes only the lands (205.4a), "your opponents control" both the creatures and the lands
    @Test
    fun marenApostateWarden() = card(
        name = "Maren, Apostate Warden",
        cost = "{2}{W}",
        type = "Legendary Creature — Human Soldier",
        pt = "3/2",
        text = """
            First strike
            Creatures and nonbasic lands your opponents control enter tapped.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        static(Mechanic.Replacement(EventPattern.ZoneChange(and(or(creature, and(not(ObjectFilter.Super(Supertype.Basic)), land)), opponents), to = Zone.Battlefield),
            modify = listOf(Modification.EntersTapped))),
    )

    // CR 400.11b: a card from outside the game; 608.2d: a choice between two places as it resolves, none being allowed ("may"); only a card from
    // outside the game needs revealing (701.20a), the one in exile is face up already (406.3)
    @Test
    fun lureFromTheSightlessVoid() = card(
        name = "Lure from the Sightless Void",
        cost = "{2}{U}",
        type = "Sorcery",
        text = "You may reveal an Eldrazi card you own from outside the game or choose a face-up Eldrazi card you own in exile. Put that card into your hand.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Objects(sub("Eldrazi"), n(0), n(1), from = Objects.Each(or(
                and(inZone(Zone.Outside), ObjectFilter.OwnedBy(PlayerFilter.You)),
                and(inZone(Zone.Exile), not(ObjectFilter.HasStatus(Status.FaceDown)), ObjectFilter.OwnedBy(PlayerFilter.You))))),
                bind = "chosen", chooser = Players.You),
            ifThen(Condition.ObjectMatches(Objects.Bound("chosen"), inZone(Zone.Outside)), doing(Effect.Reveal(Objects.Bound("chosen")))),
            move(Objects.Bound("chosen"), Zone.Hand),
        ),
    )

    // CR 603.2: not optional, any spell of an opponent; CR 608.2c: two instructions with no "if you do", neither waits for the other; the
    // countered spell is the one that triggered it, not a target
    @Test
    fun tidalMoonlock() = card(
        name = "Tidal Moonlock",
        cost = "{2}{U}",
        type = "Enchantment",
        text = "When an opponent casts a spell, sacrifice this enchantment and counter that spell.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.Opponent)),
            sacrificeIt,
            doing(Effect.Counter(Objects.EventObject(EventRole.Object)))),
    )

    // CR 101.4, 701.21a: the opponents choose in turn order and sacrifice together; CR 603.4: the "if" is checked as the end step begins and again
    // on resolution, about a planeswalker that entered under your control, whether or not you still control it
    @Test
    fun oathOfCorvessa() = card(
        name = "Oath of Corvessa",
        cost = "{2}{B}",
        type = "Legendary Enchantment",
        text = """
            When Oath of Corvessa enters, each opponent sacrifices a creature of their choice.
            At the beginning of each end step, if a planeswalker entered the battlefield under your control this turn, create a 2/2 black Zombie creature token.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), bind = "opponent", together = true,
            steps = sacrificesOfTheirChoice(Players.Bound("opponent"), 1, creature).toList())),
        triggered(stepBegins(TurnStep.End, PlayerFilter.Any), create(zombie),
            interveningIf = Condition.HappenedThisTurn(EventPattern.ZoneChange(and(ObjectFilter.Type(CardType.Planeswalker), you), to = Zone.Battlefield),
                atLeast = 1, measure = Measure.Events)),
    )

    // CR 700.4, 603.10a; CR 701.23a: the "may" covers the whole search, so declining shuffles nothing
    @Test
    fun rootboundHermit() = card(
        name = "Rootbound Hermit",
        cost = "{1}{G}",
        type = "Creature — Human Druid",
        pt = "0/3",
        text = "When this creature dies, you may search your library for a basic land card, put it onto the battlefield tapped, then shuffle.",
    ) parsesTo abilities(
        triggered(diesSelf, Step.May(listOf(search(basicLand()), move(Objects.Bound("found"), Zone.Battlefield, tapped = true), shuffle), player = Players.You)),
    )

    // CR 205.4a: any card with the supertype legendary, whatever its card types; CR 701.23a, 701.20a: found, then revealed
    @Test
    fun marensOutriders() = card(
        name = "Maren's Outriders",
        cost = "{3}{W}{W}",
        type = "Creature — Human Knight",
        pt = "4/4",
        text = """
            First strike
            When this creature enters, you may search your library for a legendary card, reveal it, put it into your hand, then shuffle.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        triggered(entersSelf, Step.May(listOf(search(legendary, reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle), player = Players.You)),
    )

    // CR 508.5: the player the creature attacks, or the one who controls the planeswalker or protects the battle it attacks
    @Test
    fun cellarExorcist() = card(
        name = "Cellar Exorcist",
        cost = "{3}{W}",
        type = "Creature — Human Soldier",
        pt = "3/2",
        text = "Whenever this creature attacks, tap target creature defending player controls.",
    ) parsesTo abilities(
        triggered(attacksSelf, tapIt(target("creature")),
            targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.DefendingPlayerOf(Objects.Self))))))),
    )

    // CR 603.2: "another Spirit you control", but the creature itself whatever its types are
    @Test
    fun mistbellCrier() = card(
        name = "Mistbell Crier",
        cost = "{2}{U}",
        type = "Creature — Spirit",
        pt = "2/1",
        text = """
            Flash
            Flying
            Whenever this creature or another Spirit you control enters, tap target creature an opponent controls.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Flying,
        triggered(enters(or(ObjectFilter.Is(Objects.Self), and(another, sub("Spirit"), you))), tapIt(target("creature")),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 700.3a, 700.3d: the opponent puts each card in one of the two piles, either of which may be empty; you choose which pile you get
    @Test
    fun twofoldFortune() = card(
        name = "Twofold Fortune",
        cost = "{3}{U}",
        type = "Instant",
        text = "Target opponent looks at the top four cards of your library and separates them into a face-down pile and a face-up pile. Put one pile into your hand and the other into your graveyard.",
    ) parsesTo abilities(
        spell(
            doing(Effect.SeparatePiles(Objects.LibraryCards(Players.You, n(4), fromTop = true), separator = Players.Target("opponent"), chooser = Players.You,
                chosenBind = "chosen", otherBind = "other", faceDownPile = true)),
            move(Objects.Bound("chosen"), Zone.Hand),
            move(Objects.Bound("other"), Zone.Graveyard),
            targets = listOf(targetOpponent),
        ),
    )
}
