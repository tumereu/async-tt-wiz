package arcanum.parser.sets.war

import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * WAR chunk 13: reveals, sacrifices, searches, tapping and untapping, and a planeswalker that is a creature on its controller's
 * turn. The cards are invented, with the real cards' oracle text and the names replaced.
 */
class WarChunk13SacrificeSearchTapUntapTest {

    private fun sacrificeOneOf(filter: ObjectFilter, player: Players): List<Step> = listOf(
        Step.Choose(Choice.Objects(and(filter, ObjectFilter.ControlledBy(PlayerFilter.Is(player))), n(1), n(1)), bind = "sacrificed", chooser = player),
        doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
    )

    // ---- Reveal

    /** Ten choices from the revealed cards, one for each colour pair (CR 105.1), each exactly those two colours (CR 105.2). */
    private fun colorPairSteps(): List<Step> {
        val colors = listOf(Color.White, Color.Blue, Color.Black, Color.Red, Color.Green)
        val names = listOf("white", "blue", "black", "red", "green")
        val revealed = Objects.Bound("revealed")
        val pairs = colors.indices.flatMap { a -> (a + 1 until colors.size).map { b -> a to b } }
        val binds = pairs.map { (a, b) -> "chosen ${names[a]} ${names[b]}" }
        val chosen = Objects.Union(binds.map { Objects.Bound(it) })
        return listOf(doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(10), fromTop = true), bind = "revealed"))) +
            pairs.zip(binds).map { (pair, bind) ->
                val exactly = and(*colors.indices.map { i ->
                    if (i == pair.first || i == pair.second) ObjectFilter.OfColor(colors[i]) else not(ObjectFilter.OfColor(colors[i]))
                }.toTypedArray())
                Step.Choose(Choice.Objects(exactly, n(1), n(1), from = revealed), bind = bind, chooser = Players.You)
            } + listOf(
                move(chosen, Zone.Hand),
                doing(Effect.Move(Objects.Except(revealed, chosen), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
            )
    }

    // CR 701.20a: reveal the top ten; CR 105.1, 105.2: one card for each of the ten colour pairs, exactly those two colours;
    // CR 608.2c: "the chosen cards" are the ten choices, "the rest" the revealed cards not chosen; CR 401.4: bottom in a random order
    @Test
    fun prismaticAvatarReborn() = card(
        name = "Prismatic Avatar Reborn",
        cost = "{W}{U}{B}{R}{G}",
        type = "Legendary Creature — Dragon Avatar",
        pt = "6/6",
        text = """
            Flying
            When Prismatic Avatar Reborn enters, reveal the top ten cards of your library. For each color pair, choose a card that's exactly those colors from among them. Put the chosen cards into your hand and the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, *colorPairSteps().toTypedArray()),
    )

    // ---- Sacrifice

    // CR 700.2: one mode; CR 701.21a: the target player chooses which of their own permanents of that type to sacrifice
    @Test
    fun warlordsRampage() = card(
        name = "Warlord's Rampage",
        cost = "{B}{R}",
        type = "Sorcery",
        text = """
            Choose one —
            • Target player sacrifices an artifact of their choice.
            • Target player sacrifices a creature of their choice.
            • Target player sacrifices a planeswalker of their choice.
        """,
    ) parsesTo abilities(
        modal(
            mode(*sacrificeOneOf(artifact, Players.Target("player")).toTypedArray(), targets = listOf(targetPlayer)),
            mode(*sacrificeOneOf(creature, Players.Target("player")).toTypedArray(), targets = listOf(targetPlayer)),
            mode(*sacrificeOneOf(planeswalker, Players.Target("player")).toTypedArray(), targets = listOf(targetPlayer)),
        ),
    )

    // CR 701.21a: you sacrifice only permanents you control, any number of them other than this one, then draw as many as were
    // sacrificed (CR 608.2c); CR 603.6c, 603.10a: the leaves trigger from the battlefield to the graveyard or exile; CR 401.4
    @Test
    fun godEternalMorkhet() = card(
        name = "God-Eternal Morkhet",
        cost = "{3}{B}{B}",
        type = "Legendary Creature — Zombie God",
        pt = "5/6",
        text = """
            Menace
            When God-Eternal Morkhet enters, sacrifice any number of other permanents, then draw that many cards.
            When God-Eternal Morkhet dies or is put into exile from the battlefield, you may put her into her owner's library third from the top.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        triggered(entersSelf,
            Step.Choose(Choice.Objects(and(another, permanentFilter, you), n(0), null), bind = "chosen", chooser = Players.You),
            doing(Effect.Sacrifice(Objects.Bound("chosen"), postBind = "sacrificed")),
            doing(Effect.Draw(Players.You, Value.Count(Objects.Bound("sacrificed"))))),
        triggered(Trigger.On(listOf(
            EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Graveyard),
            EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Exile))),
            Step.May(listOf(move(Objects.EventObject(EventRole.After), Zone.Library, position = 2)), player = Players.You)),
    )

    // CR 701.21a, 101.4: each opponent chooses their own creature, in turn order; CR 205.3j: a Liliana is a planeswalker type;
    // CR 608.2c: the discard only while you control one as it resolves
    @Test
    fun vessasTriumph() = card(
        name = "Vessa's Triumph",
        cost = "{1}{B}",
        type = "Instant",
        text = "Each opponent sacrifices a creature of their choice. If you control a Liliana planeswalker, each opponent also discards a card.",
    ) parsesTo abilities(
        spell(
            Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), "opponent", together = true,
                steps = sacrificeOneOf(creature, Players.Bound("opponent"))),
            ifThen(Condition.Exists(and(sub("Liliana"), planeswalker, you), atLeast = 1), discard(1, Players.Each(PlayerFilter.Opponent))),
        ),
    )

    // ---- Search

    // CR 701.23a: up to two planeswalker cards, revealed (CR 701.20a), into the hand, then shuffle (CR 701.24a)
    @Test
    fun kindleTheSignal() = card(
        name = "Kindle the Signal",
        cost = "{4}{W}",
        type = "Instant",
        text = "Search your library for up to two planeswalker cards, reveal them, put them into your hand, then shuffle.",
    ) parsesTo abilities(
        spell(search(planeswalker, max = 2, reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle),
    )

    // ---- Tap

    // CR 701.26a: every creature of every opponent is tapped; CR 611.2c: lifelink only for the creatures you control as it resolves
    @Test
    fun pactOfDiscipline() = card(
        name = "Pact of Discipline",
        cost = "{4}{W}",
        type = "Sorcery",
        text = "Tap all creatures your opponents control. Creatures you control gain lifelink until end of turn.",
    ) parsesTo abilities(
        spell(tapIt(Objects.Each(creatureOpponentControls)), gains(Objects.Each(creatureYouControl), Keyword.Lifelink)),
    )

    // CR 202.3: a target with mana value 2 or greater; CR 602.1: {1} and {T}
    @Test
    fun runeLawWarden() = card(
        name = "Rune-Law Warden",
        cost = "{W}",
        type = "Creature — Human Soldier",
        pt = "1/2",
        text = "{1}, {T}: Tap target creature with mana value 2 or greater.",
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap), tapIt(target("creature")), targets = listOf(slot("creature", and(creature, manaValue(Comparison.AtLeast, 2))))),
    )

    // CR 701.26a; CR 608.2c: destroyed only if the target is an artifact as it resolves; the draw either way
    @Test
    fun fellTheIdol() = card(
        name = "Fell the Idol",
        cost = "{2}{W}",
        type = "Instant",
        text = """
            Tap target permanent. If it's an artifact, destroy it.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(
            tapIt(target("permanent")),
            ifThen(Condition.ObjectMatches(target("permanent"), artifact), destroy(target("permanent"))),
            draw(1),
            targets = listOf(slot("permanent", permanentFilter)),
        ),
    )

    // ---- Types

    // CR 205.1b: a 4/4 Human Soldier creature on your turn that's still a planeswalker (its own types kept), CR 611.3a; CR 615.1:
    // damage to it prevented on your turn; CR 606.3: loyalty abilities; CR 115.3: "other" target, up to one
    @Test
    fun varrinDawnblade() = card(
        name = "Varrin Dawnblade",
        cost = "{1}{W}{W}",
        type = "Legendary Planeswalker — Gideon",
        loyalty = "4",
        text = """
            During your turn, Varrin Dawnblade is a 4/4 Human Soldier creature with indestructible that's still a planeswalker.
            Prevent all damage that would be dealt to Varrin Dawnblade during your turn.
            [+1]: Up to one other target creature you control gains your choice of vigilance, lifelink, or indestructible until end of turn.
            [−6]: Exile target nonland permanent.
        """,
    ) parsesTo abilities(
        static(
            Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Human")), SubtypeRef.Literal(Subtype("Soldier")))),
            Mechanic.SetPowerToughness(n(4), n(4)),
            has(Keyword.Indestructible),
            condition = Condition.YourTurn,
        ),
        static(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = ObjectFilter.Is(Objects.Self)))), condition = Condition.YourTurn),
        loyalty(1,
            Step.Choose(Choice.Option(listOf("vigilance", "lifelink", "indestructible")), bind = "keyword", chooser = Players.You),
            ifThen(Condition.Chose("keyword", "vigilance"), gains(target("creature"), Keyword.Vigilance), otherwise = listOf(
                ifThen(Condition.Chose("keyword", "lifelink"), gains(target("creature"), Keyword.Lifelink), otherwise = listOf(
                    gains(target("creature"), Keyword.Indestructible))))),
            targets = listOf(slot("creature", and(another, creature, you), min = 0)),
        ),
        loyalty(-6, move(target("permanent"), Zone.Exile), targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
    )

    // ---- Untap

    // CR 701.26b: every creature you control untaps; CR 611.2c: +2/+2 only for those with flying as it resolves
    @Test
    fun rallyOfFeathers() = card(
        name = "Rally of Feathers",
        cost = "{1}{W}",
        type = "Instant",
        text = "Untap all creatures you control. Creatures you control with flying get +2/+2 until end of turn.",
    ) parsesTo abilities(
        spell(untapIt(Objects.Each(creatureYouControl)), pump(Objects.Each(and(creature, you, kw(Keyword.Flying.kind))), 2, 2)),
    )

    // CR 701.26b, 613.4c: untap, then +1/+4 and reach until end of turn
    @Test
    fun steadyDraw() = card(
        name = "Steady Draw",
        cost = "{1}{G}",
        type = "Instant",
        text = "Untap target creature. It gets +1/+4 and gains reach until end of turn.",
    ) parsesTo abilities(
        spell(untapIt(target("creature")), pump(target("creature"), 1, 4, has(Keyword.Reach)), targets = listOf(slot("creature", creature))),
    )
}
