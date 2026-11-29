package arcanum.parser.sets.mid

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** MID chunk 07: day/night without daybound ("If it's neither day nor night, it becomes day as this creature enters", "Whenever day becomes
 * night or night becomes day", CR 732), and "If it's a Human, instead". Invented names, the real cards' oracle text. */
class MidChunk07DayNightTest {
    private val neitherDayNorNight = Condition.And(listOf(Condition.Not(Condition.IsDay), Condition.Not(Condition.IsNight)))

    /** CR 614.12, 732.1: as it enters, if the game has neither designation, it becomes day (not "night becomes day", CR 732.1a) */
    private val becomesDayAsEnters = Ability.Static(listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
        modify = listOf(Modification.AsEnters(listOf(ifThen(neitherDayNorNight, doing(Effect.BecomeDayOrNight(night = false)))))))),
        affects = Affected.Objects(Objects.Self))

    /** CR 732.1a: either change */
    private val dayNightChanges = on(EventPattern.DayNightChanges(toNight = null))

    // CR 702.111 (menace), 614.12, 732.1, 732.1a, 120.3
    @Test
    fun brimstoneVandal() = card(
        name = "Cinderhorn Wrecker",
        cost = "{2}{R}",
        type = "Creature — Devil",
        text = """
            Menace (This creature can't be blocked except by two or more creatures.)
            If it's neither day nor night, it becomes day as this creature enters.
            Whenever day becomes night or night becomes day, this creature deals 1 damage to each opponent.
        """,
        pt = "2/3",
    ) parsesTo abilities(
        Keyword.Menace,
        becomesDayAsEnters,
        triggered(dayNightChanges, damage(1, eachOpponent)),
    )

    // CR 614.12, 732.1a, 701.20 (look at), 608.2c (one of them)
    @Test
    fun celestusSanctifier() = card(
        name = "Dawnward Acolyte",
        cost = "{2}{W}",
        type = "Creature — Human Cleric",
        text = """
            If it's neither day nor night, it becomes day as this creature enters.
            Whenever day becomes night or night becomes day, look at the top two cards of your library. Put one of them into your graveyard.
        """,
        pt = "3/2",
    ) parsesTo abilities(
        becomesDayAsEnters,
        triggered(dayNightChanges,
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(2), fromTop = true), Players.You, bind = "looked")),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("looked")), bind = "chosen", chooser = Players.You),
            doing(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Graveyard)))),
    )

    // CR 614.12, 732.1a, 701.26 (tap or untap), 115.1
    @Test
    fun componentCollector() = card(
        name = "Cogwhirl Gatherer",
        cost = "{2}{U}",
        type = "Creature — Homunculus",
        text = """
            If it's neither day nor night, it becomes day as this creature enters.
            Whenever day becomes night or night becomes day, you may tap or untap target nonland permanent.
        """,
        pt = "1/4",
    ) parsesTo abilities(
        becomesDayAsEnters,
        triggered(dayNightChanges,
            Step.May(listOf(Step.Choose(Choice.Option(listOf("tap", "untap")), bind = "tapOrUntap", chooser = Players.You),
                Step.If(Condition.Chose("tapOrUntap", "tap"), then = listOf(tapIt(target("permanent"))), otherwise = listOf(untapIt(target("permanent"))))),
                Players.You),
            targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
    )

    // CR 614.12, 732.1a, 121.1
    @Test
    fun firmamentSage() = card(
        name = "Skyvault Scholar",
        cost = "{3}{U}",
        type = "Creature — Human Wizard",
        text = """
            If it's neither day nor night, it becomes day as this creature enters.
            Whenever day becomes night or night becomes day, draw a card.
        """,
        pt = "2/3",
    ) parsesTo abilities(
        becomesDayAsEnters,
        triggered(dayNightChanges, draw(1)),
    )

    // CR 608.2h (the target's type as the spell resolves), 611.2a; "instead": the +2/+2 only when it isn't a Human
    @Test
    fun flareOfFaith() = card(
        name = "Kindled Devotion",
        cost = "{1}{W}",
        type = "Instant",
        text = "Target creature gets +2/+2 until end of turn. If it's a Human, instead it gets +3/+3 and gains indestructible until end of turn.",
    ) parsesTo abilities(
        spell(
            ifThen(Condition.ObjectMatches(target("creature"), sub("Human")),
                pump(target("creature"), 3, 3, has(Keyword.Indestructible)),
                otherwise = listOf(pump(target("creature"), 2, 2))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 614.12, 732.1a, 701.9 (discard up to two), 608.2c (that many: the cards discarded)
    @Test
    fun obsessiveAstronomer() = card(
        name = "Stargazing Fanatic",
        cost = "{1}{R}",
        type = "Creature — Human Wizard",
        text = """
            If it's neither day nor night, it becomes day as this creature enters.
            Whenever day becomes night or night becomes day, discard up to two cards, then draw that many cards.
        """,
        pt = "2/2",
    ) parsesTo abilities(
        becomesDayAsEnters,
        triggered(dayNightChanges,
            Step.Choose(Choice.Objects(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(2)), bind = "chosen", chooser = Players.You),
            doing(Effect.Discard(Players.You, n(2), ObjectFilter.Any, objects = Objects.Bound("chosen"))),
            doing(Effect.Draw(Players.You, Value.Count(Objects.Bound("chosen"))))),
    )

    // CR 702.19 (trample), 702.10 (haste), 614.12, 732.1a, 122.1
    @Test
    fun sunriseCavalier() = card(
        name = "Daybreak Lancer",
        cost = "{1}{R}{W}",
        type = "Creature — Human Knight",
        text = """
            Trample, haste
            If it's neither day nor night, it becomes day as this creature enters.
            Whenever day becomes night or night becomes day, put a +1/+1 counter on target creature you control.
        """,
        pt = "3/3",
    ) parsesTo abilities(
        Keyword.Trample,
        Keyword.Haste,
        becomesDayAsEnters,
        triggered(dayNightChanges, counters(target("creature")), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 702.9 (flying), 614.12, 732.1a; CR 113.6m: the return works only from the graveyard; CR 400.7 (the new object)
    @Test
    fun sunstreakPhoenix() = card(
        name = "Duskflare Firebird",
        cost = "{2}{R}{R}",
        type = "Creature — Phoenix",
        text = """
            Flying
            If it's neither day nor night, it becomes day as this creature enters.
            Whenever day becomes night or night becomes day, you may pay {1}{R}. If you do, return this card from your graveyard to the battlefield tapped.
        """,
        pt = "4/2",
    ) parsesTo abilities(
        Keyword.Flying,
        becomesDayAsEnters,
        triggered(dayNightChanges,
            Step.Pay(manaCost("{1}{R}"), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), move(Objects.Self, Zone.Battlefield, tapped = true, postBind = "returned")),
            functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 614.12, 106.1 (any color), 732.1 (night becomes day, else day becomes night; from neither it becomes night), 602.5d, 732.1a, 121.1
    @Test
    fun theCelestus() = card(
        name = "The Orrery of Hours",
        cost = "{3}",
        type = "Legendary Artifact",
        text = """
            If it's neither day nor night, it becomes day as The Orrery of Hours enters.
            {T}: Add one mana of any color.
            {3}, {T}: If it's night, it becomes day. Otherwise, it becomes night. Activate only as a sorcery.
            Whenever day becomes night or night becomes day, you gain 1 life. You may draw a card. If you do, discard a card.
        """,
    ) parsesTo abilities(
        becomesDayAsEnters,
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(anyOneColor(1)), Players.You))),
        activated(cost(mana("{3}"), tap),
            ifThen(Condition.IsNight, doing(Effect.BecomeDayOrNight(night = false)), otherwise = listOf(doing(Effect.BecomeDayOrNight(night = true)))),
            rules = asSorcery),
        triggered(dayNightChanges,
            gainLife(1),
            Step.Pay(steps = listOf(draw(1)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), discard(1))),
    )

    // CR 614.12, 601.2f (cost reduction by its power as the spell is cast), 732.1a, 122.1
    @Test
    fun vadrikAstralArchmage() = card(
        name = "Ozrel, Starbound Archmage",
        cost = "{1}{U}{R}",
        type = "Legendary Creature — Human Wizard",
        text = """
            If it's neither day nor night, it becomes day as Ozrel enters.
            Instant and sorcery spells you cast cost {X} less to cast, where X is Ozrel's power.
            Whenever day becomes night or night becomes day, put a +1/+1 counter on Ozrel.
        """,
        pt = "1/2",
    ) parsesTo abilities(
        becomesDayAsEnters,
        static(Mechanic.CostChange(and(or(instant, sorcery), spellFilter, you), CostChange.Less(ManaCost.parse("{1}")!!, power(Objects.Self)))),
        triggered(dayNightChanges, counters(Objects.Self)),
    )
}
