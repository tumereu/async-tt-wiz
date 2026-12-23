package arcanum.parser.sets.m19

import arcanum.api.Affected
import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Chunk 11 of M19: exchanging control, an extra turn, granted abilities, life gain and looking at the top of the library. */
class M19Chunk11ControlTurnsAbilitiesLifeLookTest {
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private fun colored(color: Color) = ObjectFilter.OfColor(ColorRef.Literal(color))
    private fun youControlA(planeswalkerType: String) = Condition.Exists(and(sub(planeswalkerType), planeswalker, you), atLeast = 1)
    private val lifeGainedThisTurn = Value.EventsThisTurn(EventPattern.GainLife(PlayerFilter.You), Measure.Amount)

    /** "Look at the top [count] cards of your library. You may reveal [filter] from among them and put it into your hand. Put the rest on the
     * bottom of your library in a random order." */
    private fun lookFor(count: Int, filter: ObjectFilter) = arrayOf(
        doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(count), fromTop = true), Players.You, bind = "seen")),
        Step.Choose(Choice.Objects(filter, n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
        doing(Effect.Reveal(Objects.Bound("chosen"))),
        move(Objects.Bound("chosen"), Zone.Hand),
        doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
    )

    // CR 701.12a (exchange control), 115.3 (two different targets)
    @Test
    fun turnaboutRuse() = card(
        name = "Turnabout Ruse", cost = "{4}{U}", type = "Sorcery",
        text = "Exchange control of two target creatures.",
    ) parsesTo abilities(
        spell(
            doing(Effect.ExchangeControl(target("creature"), target("other creature"))),
            targets = listOf(slot("creature", creature), slot("other creature", creature).copy(distinctFrom = listOf("creature"))),
        ),
    )

    // CR 500.7 (an extra turn), 614.1a and 113.6b (the replacement works from every zone it could leave for a graveyard: the stack, hand,
    // library, battlefield, exile), 701.24 (shuffled into its owner's library)
    @Test
    fun spiralOfHours() = card(
        name = "Spiral of Hours", cost = "{5}{U}{U}", type = "Instant",
        text = """
            Take an extra turn after this one.
            If Spiral of Hours would be put into a graveyard from anywhere, reveal Spiral of Hours and shuffle it into its owner's library instead.
        """,
    ) parsesTo abilities(
        spell(doing(Effect.ExtraTurn(Players.You))),
        Ability.Static(
            listOf(Mechanic.Replacement(
                EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Graveyard),
                instead = Instructions(steps = listOf(
                    doing(Effect.Reveal(Objects.Self)),
                    move(Objects.Self, Zone.Library),
                    doing(Effect.Shuffle(Players.OwnerOf(Objects.Self))),
                )),
            )),
            affects = Affected.Objects(Objects.Self),
            functionsIn = listOf(Zone.Battlefield, Zone.Hand, Zone.Library, Zone.Exile, Zone.Stack, Zone.Command),
        ),
    )

    // CR 702.19 (trample), 613.1f (a static ability granting it to every other creature you control)
    @Test
    fun overbearingMastodon() = card(
        name = "Overbearing Mastodon", cost = "{3}{G}{G}{G}", type = "Creature — Elephant", pt = "8/8",
        text = """
            Trample (This creature can deal excess combat damage to the player or planeswalker it's attacking.)
            Other creatures you control have trample.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        static(has(Keyword.Trample), affects = Objects.Each(and(another, creature, you))),
    )

    // CR 611.3a, 205.3j (Liliana is a planeswalker type), 702.2 (deathtouch)
    @Test
    fun raisedGorgonThrall() = card(
        name = "Raised Gorgon Thrall", cost = "{1}{B}{B}", type = "Creature — Zombie Gorgon", pt = "3/3",
        text = "This creature has deathtouch as long as you control a Liliana planeswalker. (Any amount of damage this deals to a creature is enough to destroy it.)",
    ) parsesTo abilities(
        static(has(Keyword.Deathtouch), condition = youControlA("Liliana")),
    )

    // CR 611.3a: flying as long as you control a Dragon
    @Test
    fun kargishWyrmrider() = card(
        name = "Kargish Wyrmrider", cost = "{1}{R}", type = "Creature — Human Warrior", pt = "2/2",
        text = "As long as you control a Dragon, this creature has flying.",
    ) parsesTo abilities(
        static(has(Keyword.Flying), condition = Condition.Exists(and(sub("Dragon"), you), 1)),
    )

    // CR 611.3a, 702.11 (hexproof only while it hasn't dealt damage yet), 201.5 (the legend's short name is this object)
    @Test
    fun vallariaMorsTheWrecker() = card(
        name = "Vallaria-Mors, the Wrecker", cost = "{3}{R}{G}{W}", type = "Legendary Creature — Elder Dragon", pt = "6/6",
        text = """
            Flying, vigilance, trample
            Vallaria-Mors has hexproof as long as it hasn't dealt damage yet.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Vigilance,
        Keyword.Trample,
        static(has(Keyword.Hexproof), condition = Condition.Not(Condition.ObjectMatches(Objects.Self, ObjectFilter.HasDealtDamage))),
    )

    // CR 702.20 (vigilance), 613.1f (granted to every other creature you control)
    @Test
    fun skyholdGuardian() = card(
        name = "Skyhold Guardian", cost = "{4}{W}{W}", type = "Creature — Angel", pt = "5/5",
        text = """
            Flying (This creature can't be blocked except by creatures with flying or reach.)
            Vigilance (Attacking doesn't cause this creature to tap.)
            Other creatures you control have vigilance.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Vigilance,
        static(has(Keyword.Vigilance), affects = Objects.Each(and(another, creature, you))),
    )

    // CR 611.3a, 205.3j (Tezzeret is a planeswalker type), 702.111 (menace)
    @Test
    fun etherforgedStrider() = card(
        name = "Etherforged Strider", cost = "{3}", type = "Artifact Creature — Golem", pt = "3/1",
        text = "As long as you control a Tezzeret planeswalker, this creature has menace. (It can't be blocked except by two or more creatures.)",
    ) parsesTo abilities(
        static(has(Keyword.Menace), condition = youControlA("Tezzeret")),
    )

    // CR 606.4 (loyalty abilities), 119.1 (one life for each creature you control), 613.4c, 122.1a (X counters, X your life total as it
    // resolves, CR 608.2h)
    @Test
    fun ajaniGentleAdvisor() = card(
        name = "Ajani, Gentle Advisor", cost = "{3}{W}{W}", type = "Legendary Planeswalker — Ajani", loyalty = "5",
        text = """
            [+2]: You gain 1 life for each creature you control.
            [−3]: Creatures you control get +2/+2 until end of turn.
            [−9]: Put X +1/+1 counters on target creature, where X is your life total.
        """,
    ) parsesTo abilities(
        loyalty(2, doing(Effect.GainLife(Players.You, count(creatureYouControl)))),
        loyalty(-3, pump(Objects.Each(creatureYouControl), 2, 2)),
        loyalty(-9, counters(target("creature"), Value.LifeOf(Players.You)), targets = listOf(slot("creature", creature))),
    )

    // CR 603.6a, 119.1 (counted as it resolves, this creature included, CR 608.2h)
    @Test
    fun dwarvenChaplain() = card(
        name = "Dwarven Chaplain", cost = "{3}{W}", type = "Creature — Dwarf Cleric", pt = "2/4",
        text = "When this creature enters, you gain 1 life for each creature you control.",
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.GainLife(Players.You, count(creatureYouControl)))),
    )

    // CR 503.1a (an upkeep trigger), 119.1, 602.2 (a mana and sacrifice cost)
    @Test
    fun wellspringOfMending() = card(
        name = "Wellspring of Mending", cost = "{1}", type = "Artifact",
        text = """
            At the beginning of your upkeep, you gain 1 life.
            {3}, Sacrifice this artifact: Draw a card.
        """,
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), gainLife(1)),
        activated(cost(mana("{3}"), sacrificeSelf), draw(1)),
    )

    // CR 119.1, 608.2c (the gain comes first, so X counts it), 613.4c (-X/-X fixed as it resolves, CR 608.2h)
    @Test
    fun nightterrorsCraving() = card(
        name = "Nightterror's Craving", cost = "{B}", type = "Instant",
        text = "You gain 1 life. Target creature gets -X/-X until end of turn, where X is the amount of life you gained this turn.",
    ) parsesTo abilities(
        spell(
            gainLife(1),
            untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(Value.Times(lifeGainedThisTurn, -1), Value.Times(lifeGainedThisTurn, -1))),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 113.3a, 608.2c: an instant's lines are one spell ability, followed in order (gain, then draw)
    @Test
    fun reinvigorate() = card(
        name = "Reinvigorate", cost = "{1}{W}", type = "Instant",
        text = """
            You gain 3 life.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(gainLife(3), draw(1)),
    )

    // CR 701.20a (look, then reveal), 608.2c ("it" is the looked-at card), 205.2a (a land card)
    @Test
    fun dryadLoamfinder() = card(
        name = "Dryad Loamfinder", cost = "{1}{G}", type = "Creature — Dryad", pt = "1/3",
        text = "{T}: Look at the top card of your library. If it's a land card, you may reveal it and put it into your hand.",
    ) parsesTo abilities(
        activated(
            cost(tap),
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true), Players.You, bind = "seen")),
            ifThen(
                Condition.ObjectMatches(Objects.Bound("seen"), land),
                Step.May(listOf(doing(Effect.Reveal(Objects.Bound("seen"))), move(Objects.Bound("seen"), Zone.Hand)), Players.You),
            ),
        ),
    )

    // CR 701.20a, 401.4 (the rest on the bottom in a random order), 208.1 (power 2 or less)
    @Test
    fun militiaHorncaller() = card(
        name = "Militia Horncaller", cost = "{2}{W}", type = "Creature — Human Soldier", pt = "2/3",
        text = """
            Vigilance (Attacking doesn't cause this creature to tap.)
            When this creature enters, look at the top four cards of your library. You may reveal a creature card with power 2 or less from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        triggered(entersSelf, *lookFor(4, and(creature, power(Comparison.AtMost, 2)))),
    )

    // CR 701.20a, 401.4, 105.2 (a green card)
    @Test
    fun skallanHound() = card(
        name = "Skallan Hound", cost = "{3}{G}{G}", type = "Creature — Wolf Spirit", pt = "3/3",
        text = "When this creature enters, look at the top five cards of your library. You may reveal a green card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.",
    ) parsesTo abilities(
        triggered(entersSelf, *lookFor(5, colored(Color.Green))),
    )

    // CR 701.20a, 401.4 (a blue or artifact card); 611.2c (audit false alarm: "can't be blocked" changes no characteristics, so it applies to
    // every creature you control as the turn goes on, ones entering later included, and the filter stays "you control")
    @Test
    fun etheriumGatesmasher() = card(
        name = "Etherium Gatesmasher", cost = "{4}", type = "Artifact",
        text = """
            When this artifact enters, look at the top five cards of your library. You may reveal a blue or artifact card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
            {5}{U}, {T}, Sacrifice this artifact: Creatures you control can't be blocked this turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, *lookFor(5, or(colored(Color.Blue), artifact))),
        activated(cost(mana("{5}{U}"), tap, sacrificeSelf), untilEndOfTurn(Objects.Each(creatureYouControl), Mechanic.CantBeBlocked)),
    )

    // CR 606.4, 701.20a, 114.1 (an emblem with a static ability), 115.1 (a target of three alternatives, the last one with flying)
    @Test
    fun vivienRowe() = card(
        name = "Vivien Rowe", cost = "{3}{G}{G}", type = "Legendary Planeswalker — Vivien", loyalty = "5",
        text = """
            [+1]: Look at the top four cards of your library. You may reveal a creature or land card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
            [−3]: Destroy target artifact, enchantment, or creature with flying.
            [−8]: You get an emblem with "Creatures you control get +2/+2 and have vigilance, trample, and indestructible."
        """,
    ) parsesTo abilities(
        loyalty(1, *lookFor(4, or(creature, land))),
        loyalty(-3, destroy(target("permanent")), targets = listOf(slot("permanent", or(artifact, enchantment, and(creature, kw(Keyword.Flying.kind)))))),
        loyalty(
            -8,
            doing(Effect.CreateEmblem(
                listOf(static(pt(2, 2), has(Keyword.Vigilance, Keyword.Trample, Keyword.Indestructible), affects = Objects.Each(and(creature, you)))),
                Players.You,
            )),
        ),
    )
}
