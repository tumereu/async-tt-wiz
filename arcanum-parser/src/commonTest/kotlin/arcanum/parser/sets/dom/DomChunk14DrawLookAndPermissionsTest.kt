package arcanum.parser.sets.dom

import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Dominaria chunk 14: drawing (CR 121.1), exchanging a life total with power (CR 701.12a), extra turns (CR 500.7), looking at the
 * top cards of a library (CR 701.20), looking at the top card any time (CR 401.5) and casting from the library (CR 601.3).
 */
class DomChunk14DrawLookAndPermissionsTest {
    /** "historic": artifacts, legendaries and Sagas (CR 700.6). */
    private val historic = or(artifact, legendary, sub("Saga"))
    private val eachPlayer: Players = Players.Each(PlayerFilter.Any)
    private val seen = Objects.Bound("seen")
    private val chosen = Objects.Bound("chosen")
    private val topFive = Objects.LibraryCards(Players.You, n(5), fromTop = true)

    /** Look at the top five, reveal up to one historic card and put it into your hand, the rest on the bottom in a random order. */
    private val lookAtFiveForAHistoric = listOf(
        doing(Effect.LookAt(topFive, Players.You, bind = "seen")),
        Step.Choose(Choice.Objects(historic, n(0), n(1), from = seen), bind = "chosen", chooser = Players.You),
        doing(Effect.Reveal(chosen)),
        move(chosen, Zone.Hand),
        doing(Effect.Move(Objects.Except(seen, chosen), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
    )

    // CR 508.1m, 509.1i: one trigger for attacking or blocking; CR 121.1, 101.4: each player draws, in APNAP order
    @Test
    fun howlingGolem() = card(
        name = "Wailing Brassjaw",
        cost = "{3}",
        type = "Artifact Creature — Golem",
        pt = "2/3",
        text = "Whenever this creature attacks or blocks, each player draws a card.",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.Attack(ObjectFilter.Is(Objects.Self)),
            EventPattern.Block(blocker = ObjectFilter.Is(Objects.Self), attacker = ObjectFilter.Any))), draw(1, eachPlayer)),
    )

    // CR 700.6 (historic), 603.2 (cast trigger), 121.1
    @Test
    fun jhoiraWeatherlightCaptain() = card(
        name = "Ysolde, Skyship Captain",
        cost = "{2}{U}{R}",
        type = "Legendary Creature — Human Artificer",
        pt = "3/3",
        text = "Whenever you cast a historic spell, draw a card. (Artifacts, legendaries, and Sagas are historic.)",
    ) parsesTo abilities(
        triggered(youCast(historic), draw(1)),
    )

    // CR 602.2, 701.21a: the sacrificed artifact is part of the cost
    @Test
    fun sageOfLatNam() = card(
        name = "Scholar of Tolarin",
        cost = "{1}{U}",
        type = "Creature — Human Artificer",
        pt = "1/2",
        text = "{T}, Sacrifice an artifact: Draw a card.",
    ) parsesTo abilities(
        activated(cost(tap, sacrificeA(artifact)), draw(1)),
    )

    // CR 606.3 (loyalty abilities), 603.7 (a delayed trigger at the next end step), 401.4 (third from the top: two cards above it),
    // 114.1 (emblem); audit (unsure) false alarm: library positions count from 0, so third from the top is 2 (fourth is 3)
    @Test
    fun teferiHeroOfDominaria() = card(
        name = "Tovarin, Hero of Ages",
        cost = "{3}{W}{U}",
        type = "Legendary Planeswalker — Teferi",
        loyalty = "4",
        text = """
            [+1]: Draw a card. At the beginning of the next end step, untap up to two lands.
            [−3]: Put target nonland permanent into its owner's library third from the top.
            [−8]: You get an emblem with "Whenever you draw a card, exile target permanent an opponent controls."
        """,
    ) parsesTo abilities(
        loyalty(1, draw(1), doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any), Instructions(steps = listOf(
            Step.Choose(Choice.Objects(land, n(0), n(2)), bind = "untapped", chooser = Players.You),
            untapIt(Objects.Bound("untapped"))))))),
        loyalty(-3, move(target("permanent"), Zone.Library, position = 2), targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
        loyalty(-8, doing(Effect.CreateEmblem(listOf(triggered(on(EventPattern.Draw(PlayerFilter.You)), move(target("permanent"), Zone.Exile),
            targets = listOf(slot("permanent", and(permanentFilter, opponents))))), Players.You))),
    )

    // CR 602.2, 701.21a: any creature you control, this one included
    @Test
    fun thallidSoothsayer() = card(
        name = "Sporecall Seer",
        cost = "{3}{B}",
        type = "Creature — Fungus",
        pt = "2/3",
        text = "{2}, Sacrifice a creature: Draw a card.",
    ) parsesTo abilities(
        activated(cost(mana("{2}"), sacrificeA(creature)), draw(1)),
    )

    // CR 700.6 (historic), 608.2c: "unless you exile" offers the exile instead of the discard
    @Test
    fun urzasTome() = card(
        name = "Tome of the Lost Artificer",
        cost = "{2}",
        type = "Artifact — Book",
        text = "{3}, {T}: Draw a card. Then discard a card unless you exile a historic card from your graveyard. (Artifacts, legendaries, and Sagas are historic.)",
    ) parsesTo abilities(
        activated(cost(mana("{3}"), tap), draw(1),
            Step.Pay(cost(CostPart.Exile(CostObjects.Choose(historic, count = n(1)), from = Zone.Graveyard)), payer = Players.You, bind = "paid"),
            Step.If(Condition.Not(Condition.Did("paid")), then = listOf(discard(1)))),
    )

    // CR 701.12a, 119.5: the life total becomes the power and the power becomes the old life total; CR 702.15 (lifelink);
    // CR 201.5: the short name is this object
    @Test
    fun evraHalcyonWitness() = card(
        name = "Velra, Tranquil Witness",
        cost = "{4}{W}{W}",
        type = "Legendary Creature — Avatar",
        pt = "4/4",
        text = """
            Lifelink
            {4}: Exchange your life total with Velra's power.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        activated(manaCost("{4}"), doing(Effect.ExchangeLifeWithStat(Players.You, Objects.Self, NumericProperty.Power))),
    )

    // CR 205.4d (legendary sorcery), 500.7 (an extra turn after this one), 115.4 (up to one target), 608.2c (exile this spell last)
    @Test
    fun karnsTemporalSundering() = card(
        name = "Tovarin's Time Rending",
        cost = "{4}{U}{U}",
        type = "Legendary Sorcery",
        text = """
            (You may cast a legendary sorcery only if you control a legendary creature or planeswalker.)
            Target player takes an extra turn after this one. Return up to one target nonland permanent to its owner's hand. Exile Tovarin's Time Rending.
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.ExtraTurn(Players.Target("player"))),
            move(target("permanent"), Zone.Hand),
            move(Objects.Self, Zone.Exile),
            targets = listOf(targetPlayer, slot("permanent", and(nonland, permanentFilter), min = 0)),
        ),
    )

    // CR 701.20 (look/reveal), 700.6 (historic), 401.4 (the rest on the bottom in a random order)
    @Test
    fun boardTheWeatherlight() = card(
        name = "Board the Skyship",
        cost = "{1}{W}",
        type = "Sorcery",
        text = "Look at the top five cards of your library. You may reveal a historic card from among them and put it into your hand. Put the rest on the bottom of your library in a random order. (Artifacts, legendaries, and Sagas are historic.)",
    ) parsesTo abilities(
        spell(*lookAtFiveForAHistoric.toTypedArray()),
    )

    // CR 205.4d, 107.3 (X), 202.3 (mana value), 110.4b (permanent cards: a land card is one, so "land and/or legendary" before
    // "permanent cards" takes the same cards as "land cards or legendary permanent cards"), 701.20; the mana value limit is on every card
    @Test
    fun kamahlsDruidicVow() = card(
        name = "Kelvar's Druidic Oath",
        cost = "{X}{G}{G}",
        type = "Legendary Sorcery",
        text = """
            (You may cast a legendary sorcery only if you control a legendary creature or planeswalker.)
            Look at the top X cards of your library. You may put any number of land and/or legendary permanent cards with mana value X or less from among them onto the battlefield. Put the rest into your graveyard.
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, Value.Announced(name = "X"), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(and(or(land, legendary), permanentCard, ObjectFilter.ManaValue(Comparison.AtMost, Value.Announced(name = "X"))),
                n(0), null, from = seen), bind = "chosen", chooser = Players.You),
            move(chosen, Zone.Battlefield),
            move(Objects.Except(seen, chosen), Zone.Graveyard),
            announced = listOf("X"),
        ),
    )

    // CR 702.9 (flying), 510.3a (combat damage trigger), 701.20, 700.6, 401.4; CR 702.122 (crew)
    @Test
    fun weatherlight() = card(
        name = "Stormwake Skyship",
        cost = "{4}",
        type = "Legendary Artifact — Vehicle",
        pt = "4/5",
        text = """
            Flying
            Whenever Stormwake Skyship deals combat damage to a player, look at the top five cards of your library. You may reveal a historic card from among them and put it into your hand. Put the rest on the bottom of your library in a random order. (Artifacts, legendaries, and Sagas are historic.)
            Crew 3
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(combatDamageToAPlayer, *lookAtFiveForAHistoric.toTypedArray()),
        Keyword.Crew(3),
    )

    // CR 401.5 (looking at the top card any time), 601.3 + 601.3e (instant and sorcery spells from the top: the kind of the spell cast);
    // CR 406.3 (exiled face up)
    @Test
    fun precognitionField() = card(
        name = "Foresight Lattice",
        cost = "{3}{U}",
        type = "Enchantment",
        text = """
            You may look at the top card of your library any time.
            You may cast instant and sorcery spells from the top of your library.
            {3}: Exile the top card of your library.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.MayLookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true))),
        arcanum.api.Ability.Static(listOf(Mechanic.MayPlay(Zone.Library, PlayKind.Cast, topOnly = true, holder = PlayerFilter.You,
            resultingSpell = or(instant, sorcery))),
            affects = Affected.Objects(Objects.Each(and(inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You))))),
        activated(manaCost("{3}"), move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Zone.Exile, postBind = "exiled")),
    )
}
