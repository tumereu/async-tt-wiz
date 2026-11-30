package arcanum.parser.sets.khm

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Supertype
import arcanum.api.TokenSpec
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** KHM chunk 06: Crew, fight and mill cards. Invented names, the real cards' oracle text. */
class KhmChunk06CrewFightMillTest {
    private val creatureYouDontControl = and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))
    private val eachPlayer = Players.Each(PlayerFilter.Any)
    private val yourUpkeep = stepBegins(TurnStep.Upkeep, PlayerFilter.You)
    private fun addMana(text: String, keptUntil: Duration? = null) =
        doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse(text)!!), keptUntil = keptUntil), Players.You))
    private fun atLeastOne(objects: Objects) = Condition.Compare(Value.Count(objects), Comparison.AtLeast, n(1))

    // CR 106.4: the mana stays until end of turn; CR 702.122a: crew
    @Test
    fun toweringHarrowWain() = card(
        name = "Towering Harrow Wain",
        cost = "{2}",
        type = "Artifact — Vehicle",
        pt = "6/3",
        text = """
            Whenever this Vehicle attacks, add {W}{W}{W} and you gain 3 life. Until end of turn, you don't lose this mana as steps and phases end.
            Crew 6 (Tap any number of creatures you control with total power 6 or more: This Vehicle becomes an artifact creature until end of turn.)
        """,
    ) parsesTo abilities(
        triggered(attacksSelf, addMana("{W}{W}{W}", keptUntil = Duration.EndOfTurn), gainLife(3)),
        Keyword.Crew(6),
    )

    // CR 111.1: two tokens; CR 707.2: a token copy of a target token
    @Test
    fun hrefnasChariot() = card(
        name = "Hrefna's Chariot",
        cost = "{3}{G}",
        type = "Legendary Artifact — Vehicle",
        pt = "4/4",
        text = """
            When Hrefna's Chariot enters, create two 2/2 green Cat creature tokens.
            Whenever Hrefna's Chariot attacks, create a token that's a copy of target token you control.
            Crew 4
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(creatureToken("Cat", listOf(arcanum.api.Color.Green), 2, 2), n(2))),
        triggered(attacksSelf, create(TokenSpec.CopyOf(target("token"))), targets = listOf(slot("token", and(token, you)))),
        Keyword.Crew(4),
    )

    // CR 702.20a: vigilance; CR 702.122a: crew 1
    @Test
    fun mourningSkiff() = card(
        name = "Mourning Skiff",
        cost = "{2}",
        type = "Artifact — Vehicle",
        pt = "3/3",
        text = """
            Vigilance
            Crew 1 (Tap any number of creatures you control with total power 1 or more: This Vehicle becomes an artifact creature until end of turn.)
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        Keyword.Crew(1),
    )

    // CR 113.6m: the graveyard ability works there; CR 118.3: two Treasures sacrificed
    @Test
    fun goldPlatedSiegeCart() = card(
        name = "Gold-Plated Siege Cart",
        cost = "{1}{R}{R}",
        type = "Artifact — Vehicle",
        pt = "5/1",
        text = """
            Trample
            Crew 2 (Tap any number of creatures you control with total power 2 or more: This Vehicle becomes an artifact creature until end of turn.)
            Sacrifice two Treasures: Return this card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        Keyword.Crew(2),
        activated(cost(CostPart.Sacrifice(CostObjects.Choose(sub("Treasure"), count = n(2)))), move(Objects.Self, Zone.Hand))
            .copy(functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 401.5: looking at the top card; CR 305.4: put onto the battlefield, not played
    @Test
    fun reaverLongship() = card(
        name = "Reaver Longship",
        cost = "{3}",
        type = "Artifact — Vehicle",
        pt = "4/4",
        text = """
            Whenever this Vehicle attacks, look at the top card of your library. If it's a land card, you may put it onto the battlefield tapped.
            Crew 3 (Tap any number of creatures you control with total power 3 or more: This Vehicle becomes an artifact creature until end of turn.)
        """,
    ) parsesTo abilities(
        triggered(attacksSelf,
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true), players = Players.You, bind = "seen")),
            Step.If(Condition.ObjectMatches(Objects.Bound("seen"), land), then = listOf(
                Step.May(listOf(move(Objects.Bound("seen"), Zone.Battlefield, tapped = true)), Players.You)))),
        Keyword.Crew(3),
    )

    // CR 701.14a: fight; CR 608.2c: the snow count is checked as it resolves
    @Test
    fun snowdriftScuffle() = card(
        name = "Snowdrift Scuffle",
        cost = "{G}",
        type = "Snow Sorcery",
        text = "Choose target creature you control and target creature you don't control. If you control three or more snow permanents, the creature you control gets +1/+0 and gains indestructible until end of turn. Then those creatures fight each other. (Each deals damage equal to its power to the other.)",
    ) parsesTo abilities(
        spell(
            Step.If(Condition.Exists(and(ObjectFilter.Super(Supertype.Snow), permanentFilter, you), atLeast = 3), then = listOf(
                untilEndOfTurn(target("creature"), pt(1, 0), has(Keyword.Indestructible)))),
            doing(Effect.Fight(target("creature"), target("other creature"))),
            targets = listOf(slot("creature", creatureYouControl), slot("other creature", creatureYouDontControl)),
        ),
    )

    // CR 714.2b: chapter abilities; CR 701.14a: fight with an optional second target (CR 115.1)
    @Test
    fun bjarkiFellsTheOgre() = card(
        name = "Bjarki Fells the Ogre",
        cost = "{R}{G}",
        type = "Enchantment — Saga",
        text = """
            (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
            I — Target creature you control fights up to one target creature you don't control.
            II — Add {R}. Put two +1/+1 counters on up to one target creature you control.
            III — You gain life equal to the greatest power among creatures you control.
        """,
    ) parsesTo abilities(
        chapter(1, doing(Effect.Fight(target("creature"), target("second creature"))),
            targets = listOf(slot("creature", creatureYouControl), slot("second creature", creatureYouDontControl, min = 0))),
        chapter(2, addMana("{R}"), counters(target("creature"), 2), targets = listOf(slot("creature", creatureYouControl, min = 0))),
        chapter(3, doing(Effect.GainLife(Players.You, Value.Of(NumericProperty.Power, Objects.Each(creatureYouControl), Combine.Greatest)))),
    )

    // CR 701.14a: "that creature" is the first target; CR 702.143a: foretell
    @Test
    fun clashForTheWildwood() = card(
        name = "Clash for the Wildwood",
        cost = "{3}{G}",
        type = "Sorcery",
        text = """
            Put a +1/+1 counter on target creature you control. Then that creature fights up to one target creature you don't control. (Each deals damage equal to its power to the other.)
            Foretell {G} (During your turn, you may pay {2} and exile this card from your hand face down. Cast it on a later turn for its foretell cost.)
        """,
    ) parsesTo abilities(
        spell(counters(target("creature")), doing(Effect.Fight(target("creature"), target("second creature"))),
            targets = listOf(slot("creature", creatureYouControl), slot("second creature", creatureYouDontControl, min = 0))),
        foretell("{G}"),
    )

    // CR 609.3: as many cards as you can are exiled; "If you can't" = fewer than two; CR 712.8: a modal double-faced card
    @Test
    fun vethraGodOfEndings() = cardFaces(Layout.ModalDoubleFaced,
        card(
            name = "Vethra, God of Endings",
            cost = "{2}{B}",
            type = "Legendary Creature — God",
            pt = "6/6",
            text = """
                Deathtouch
                At the beginning of your upkeep, exile two cards from your graveyard. If you can't, sacrifice Vethra and draw a card.
            """,
        ) to abilities(
            Keyword.Deathtouch,
            triggered(yourUpkeep,
                Step.Choose(Choice.Objects(ObjectFilter.And(yourGraveyard), n(2), n(2)), bind = "chosen", chooser = Players.You),
                move(Objects.Bound("chosen"), Zone.Exile),
                Step.If(Condition.Compare(Value.Count(Objects.Bound("chosen")), Comparison.Less, n(2)), then = listOf(
                    doing(Effect.Sacrifice(Objects.Self, by = Players.You)), draw(1)))),
        ),
        card(
            name = "Seat of Endings",
            cost = "{B}",
            type = "Legendary Artifact",
            text = """
                At the beginning of your upkeep, mill a card.
                {2}{B}, {T}, Exile a creature card from your graveyard: Draw a card.
            """,
        ) to abilities(
            triggered(yourUpkeep, mill(1)),
            activated(cost(mana("{2}{B}"), tap, CostPart.Exile(CostObjects.Choose(creature, count = n(1)), from = Zone.Graveyard)), draw(1)),
        ),
    )

    // CR 701.17a: mill; an untargeted "you may put" is a choice of zero or one (CR 608.2d); CR 603.7b: the delayed trigger lasts the turn
    @Test
    fun halvarGathersTheElves() = card(
        name = "Halvar Gathers the Elves",
        cost = "{2}{B}{G}",
        type = "Enchantment — Saga",
        text = """
            (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
            I — Mill three cards. You may put an Elf or Tyvar card from your graveyard onto the battlefield.
            II — Put a +1/+1 counter on each Elf you control.
            III — Whenever an Elf you control attacks this turn, target creature an opponent controls gets -1/-1 until end of turn.
        """,
    ) parsesTo abilities(
        chapter(1, mill(3),
            Step.Choose(Choice.Objects(ObjectFilter.And(listOf(or(sub("Elf"), sub("Tyvar"))) + yourGraveyard), n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield)),
        chapter(2, counters(Objects.Each(and(sub("Elf"), you)))),
        chapter(3, doing(Effect.CreateDelayedTrigger(on(EventPattern.Attack(and(sub("Elf"), you))),
            Instructions(targets = listOf(slot("creature", creatureOpponentControls)), steps = listOf(pump(target("creature"), -1, -1))),
            duration = Duration.EndOfTurn, repeats = true))),
    )

    // CR 701.17a: each player mills; one card of each graveyard, kept as exiled with this Saga (CR 607.2a); CR 609.4b: any colour, not {C}
    @Test
    fun kingOrrinsTreachery() = card(
        name = "King Orrin's Treachery",
        cost = "{1}{U}{B}",
        type = "Enchantment — Saga",
        text = """
            (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
            I — Each player mills four cards. Then you may exile a creature or planeswalker card from each graveyard.
            II, III — Until end of turn, you may cast spells from among cards exiled with this Saga, and you may spend mana as though it were mana of any color to cast those spells.
        """,
    ) parsesTo abilities(
        chapter(1, mill(4, eachPlayer),
            Step.ForEach(Each.Players(eachPlayer), "player", listOf(
                Step.Choose(Choice.Objects(and(or(creature, ObjectFilter.Type(arcanum.api.CardType.Planeswalker)), inZone(Zone.Graveyard),
                    ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Bound("player")))), n(0), n(1)), bind = "chosen", chooser = Players.You),
                doing(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Exile), postBind = "exiled")),
                doing(Effect.Remember("exiled", Objects.Bound("exiled")))), together = true)),
        chapters(listOf(2, 3), doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, holder = PlayerFilter.You, manaAsAnyColorOnly = true)),
            Affected.Objects(Objects.Remembered("exiled")), Duration.EndOfTurn))),
    )

    // CR 701.17c: "if at least one Angel card is milled this way": any milled card of that kind
    @Test
    fun deserterReaper() = card(
        name = "Deserter Reaper",
        cost = "{2}{B}",
        type = "Creature — Angel Berserker",
        pt = "2/3",
        text = """
            Flying
            When this creature enters, mill four cards. If at least one Angel card is milled this way, you gain 4 life. (To mill a card, put the top card of your library into your graveyard.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, mill(4, postBind = "milled"),
            Step.If(atLeastOne(Objects.Where(Objects.Bound("milled"), sub("Angel"))), then = listOf(gainLife(4)))),
    )

    // CR 609.3: three cards of each graveyard, as many as it has; CR 400.3, 701.24a: each owner shuffles them into their library
    @Test
    fun theTurningSeasons() = card(
        name = "The Turning Seasons",
        cost = "{G}{U}",
        type = "Enchantment — Saga",
        text = """
            (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
            I — Mill three cards.
            II — Return up to two target snow permanent cards from your graveyard to your hand.
            III — Choose three cards in each graveyard. Their owners shuffle those cards into their libraries.
        """,
    ) parsesTo abilities(
        chapter(1, mill(3)),
        chapter(2, move(target("cards"), Zone.Hand),
            targets = listOf(slot("cards", inYourGraveyard(ObjectFilter.Super(Supertype.Snow), permanentCard), min = 0, max = 2))),
        chapter(3, Step.ForEach(Each.Players(eachPlayer), "player", listOf(
            Step.Choose(Choice.Objects(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Bound("player")))), n(3), n(3)),
                bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Library),
            doing(Effect.Shuffle(Players.Bound("player")))), together = true)),
    )

    // CR 702.15a: lifelink; CR 701.17a: each player mills three
    @Test
    fun serpentsDevotee() = card(
        name = "Serpent's Devotee",
        cost = "{2}{B}",
        type = "Creature — Elf Cleric",
        pt = "3/1",
        text = """
            Lifelink (Damage dealt by this creature also causes you to gain that much life.)
            When this creature dies, each player mills three cards. (They each put the top three cards of their library into their graveyard.)
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        triggered(diesSelf, mill(3, eachPlayer)),
    )

    // CR 614.1c: enters tapped; an untargeted "return a creature card" is chosen as it resolves (CR 608.2d)
    @Test
    fun harborOfSkjold() = card(
        name = "Harbor of Skjold",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {U}.
            {3}{U}{B}{B}, {T}, Sacrifice this land: Mill four cards, then return a creature card from your graveyard to the battlefield tapped. (To mill a card, put the top card of your library into your graveyard.)
        """,
    ) parsesTo abilities(
        entersTapped,
        activated(cost(tap), addMana("{U}")),
        activated(cost(mana("{3}{U}{B}{B}"), tap, sacrificeSelf), mill(4),
            Step.Choose(Choice.Objects(inYourGraveyard(creature), n(1), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield, tapped = true)),
    )

    // CR 609.3: "If you can't" = no such card was returned
    @Test
    fun taprootInsight() = card(
        name = "Taproot Insight",
        cost = "{1}{G}",
        type = "Sorcery",
        text = "Mill three cards, then return a land card or Elf card from your graveyard to your hand. If you can't, draw a card. (To mill a card, put the top card of your library into your graveyard.)",
    ) parsesTo abilities(
        spell(mill(3),
            Step.Choose(Choice.Objects(inYourGraveyard(or(land, sub("Elf"))), n(1), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand),
            Step.If(Condition.Not(Condition.NonEmpty("chosen")), then = listOf(draw(1)))),
    )
}
