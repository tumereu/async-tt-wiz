package arcanum.parser.sets.bng

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.CopyException
import arcanum.api.CounterKind
import arcanum.api.CountersToPut
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TokenSpec
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Born of the Gods chunk 01: inspired, an ability word (CR 207.2c) for "Whenever this creature becomes untapped" (CR 603.2e). */
class BngChunk01InspiredTest {
    /** "it": the creature the trigger event is about, which became untapped. */
    private val it = Objects.EventObject(EventRole.Object)
    private val revealTop = doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed"))
    private val intimidateReminder = "can't be blocked except by artifact creatures and/or creatures that share a color with it.)"

    /** "Inspired — Whenever this creature becomes untapped, you may pay [mana]. If you do, create [printed]." and nothing else. */
    private fun tokenMaker(name: String, cost: String, type: String, pt: String, mana: String, printed: String, token: TokenSpec, count: Int = 1) = card(
        name = name,
        cost = cost,
        type = type,
        pt = pt,
        text = "Inspired — Whenever this creature becomes untapped, you may pay $mana. If you do, create $printed.",
    ) parsesTo abilities(inspired(*mayPay(mana, create(token, n(count)))))

    // CR 611.2e (an enchantment as it enters), 205.1b (its other types kept), 122.6 (it enters with the counter), 608.2d
    @Test
    fun riddleSphinxOfOmens() = card(
        name = "Riddle Sphinx of Omens",
        cost = "{4}{U}{U}",
        type = "Creature — Sphinx",
        pt = "4/5",
        text = """
            Flying
            Inspired — Whenever this creature becomes untapped, reveal the top card of your library. If it's an artifact, creature, or land card, you may put it onto the battlefield with a manifestation counter on it. That permanent is an enchantment in addition to its other types.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        inspired(
            revealTop,
            ifThen(Condition.ObjectMatches(Objects.Bound("revealed"), or(artifact, creature, land)),
                Step.Pay(steps = listOf(doing(Effect.Move(Objects.Bound("revealed"), Destination(Zone.Battlefield,
                    counters = listOf(CountersToPut(CounterKind.Named("manifestation"), n(1))),
                    entersAs = listOf(Mechanic.SetTypes(add = listOf(CardType.Enchantment))))))), payer = Players.You, bind = "put")),
        ),
    )

    // CR 118.12 (the payment is optional), 111.4
    @Test
    fun heronCongregant() = tokenMaker("Heron Congregant", "{3}{U}", "Creature — Human Cleric", "2/4", "{2}{U}",
        "a 2/2 blue Bird enchantment creature token with flying", enchantmentCreatureToken("Bird", Color.Blue, 2, 2, Keyword.Flying))

    // CR 118.12, 111.4; the reminder text is that of intimidate, CR 702.13b
    @Test
    fun wailingCrone() = card(
        name = "Wailing Crone",
        cost = "{3}{B}",
        type = "Creature — Zombie",
        pt = "2/1",
        text = """
            Intimidate (This creature $intimidateReminder
            Inspired — Whenever this creature becomes untapped, you may pay {2}{B}. If you do, create a 2/2 black Zombie enchantment creature token.
        """,
    ) parsesTo abilities(
        Keyword.Intimidate,
        inspired(*mayPay("{2}{B}", create(enchantmentCreatureToken("Zombie", Color.Black, 2, 2)))),
    )

    // CR 118.12, 111.4
    @Test
    fun bannerCaptainOfTheShrine() = tokenMaker("Banner Captain of the Shrine", "{1}{W}", "Creature — Human Soldier", "1/1", "{2}{W}",
        "two 1/1 white Soldier enchantment creature tokens", enchantmentCreatureToken("Soldier", Color.White, 1, 1), count = 2)

    // CR 118.12, 111.4
    @Test
    fun thunderhoofMarauders() = tokenMaker("Thunderhoof Marauders", "{5}{G}", "Creature — Centaur Warrior", "5/5", "{2}{G}",
        "a 3/3 green Centaur enchantment creature token", enchantmentCreatureToken("Centaur", Color.Green, 3, 3))

    // CR 118.12, 111.4
    @Test
    fun emberforgeSatyr() = card(
        name = "Emberforge Satyr",
        cost = "{2}{R}",
        type = "Creature — Satyr Shaman",
        pt = "2/1",
        text = """
            Haste
            Inspired — Whenever this creature becomes untapped, you may pay {2}{R}. If you do, create a 3/1 red Elemental enchantment creature token with haste.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        inspired(*mayPay("{2}{R}", create(enchantmentCreatureToken("Elemental", Color.Red, 3, 1, Keyword.Haste)))),
    )

    // CR 603.3d (the target is chosen before the payment), 118.12, 707.2, 707.9b, 603.7c; "another" than this creature, whoever controls it
    @Test
    fun mirrorhornConjurer() = card(
        name = "Mirrorhorn Conjurer",
        cost = "{3}{R}",
        type = "Creature — Minotaur Shaman",
        pt = "3/4",
        text = "Inspired — Whenever this creature becomes untapped, you may pay {1}{R}. If you do, create a token that's a copy of another target creature, except it's an enchantment in addition to its other types. It gains haste. Exile it at the beginning of the next end step.",
    ) parsesTo abilities(
        inspired(
            *mayPay("{1}{R}",
                doing(Effect.CreateToken(TokenSpec.CopyOf(target("creature"), listOf(CopyException.Types(add = listOf(CardType.Enchantment)))), n(1),
                    Players.You, bind = "token")),
                doing(Effect.ApplyMechanics(listOf(has(Keyword.Haste)), Affected.Objects(Objects.Bound("token")), Duration.Indefinitely)),
                delayed(nextEndStep, move(Objects.Bound("token"), Zone.Exile, postBind = "exiled"))),
            targets = listOf(slot("creature", and(another, creature))),
        ),
    )

    // CR 613.4c
    @Test
    fun brinepoolLullmage() = card(
        name = "Brinepool Lullmage",
        cost = "{1}{U}",
        type = "Creature — Merfolk Wizard",
        pt = "2/1",
        text = "Inspired — Whenever this creature becomes untapped, target creature an opponent controls gets -3/-0 until end of turn.",
    ) parsesTo abilities(
        inspired(pump(target("creature"), -3, 0), targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 613.4c
    @Test
    fun ridgeCleaver() = card(
        name = "Ridge Cleaver",
        cost = "{2}{R}",
        type = "Creature — Minotaur Warrior",
        pt = "2/3",
        text = "Inspired — Whenever this creature becomes untapped, it gets +2/+0 until end of turn.",
    ) parsesTo abilities(inspired(pump(it, 2, 0)))

    // CR 119.3
    @Test
    fun sunpathGuide() = card(
        name = "Sunpath Guide",
        cost = "{1}{W}",
        type = "Creature — Cat Monk",
        pt = "2/2",
        text = "Inspired — Whenever this creature becomes untapped, you gain 2 life.",
    ) parsesTo abilities(inspired(gainLife(2)))

    // CR 202.3, 119.3
    @Test
    fun agonyDiviner() = card(
        name = "Agony Diviner",
        cost = "{1}{B}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = "Inspired — Whenever this creature becomes untapped, reveal the top card of your library and put that card into your hand. You lose life equal to that card's mana value.",
    ) parsesTo abilities(
        inspired(
            revealTop,
            move(Objects.Bound("revealed"), Zone.Hand),
            doing(Effect.LoseLife(Players.You, Value.Of(NumericProperty.ManaValue, Objects.Bound("revealed"), Combine.Single))),
        ),
    )

    // CR 122.1a
    @Test
    fun thunderhoofStomper() = card(
        name = "Thunderhoof Stomper",
        cost = "{3}{G}",
        type = "Creature — Centaur Warrior",
        pt = "3/3",
        text = "Inspired — Whenever this creature becomes untapped, put a +1/+1 counter on it.",
    ) parsesTo abilities(inspired(counters(it)))

    // CR 119.3 (the life all opponents lost, together), 701.19a
    @Test
    fun thrallOfTheBleakKing() = card(
        name = "Thrall of the Bleak King",
        cost = "{2}{B}",
        type = "Creature — Zombie",
        pt = "1/3",
        text = """
            Inspired — Whenever this creature becomes untapped, each opponent loses 1 life. You gain life equal to the life lost this way.
            {2}{B}: Regenerate this creature.
        """,
    ) parsesTo abilities(
        inspired(
            doing(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), n(1), bind = "lost")),
            doing(Effect.GainLife(Players.You, Value.Bound("lost"))),
        ),
        activated(cost(mana("{2}{B}")), regenerate(Objects.Self)),
    )

    // CR 701.9a, 701.17a, 608.2c (all discard, then all mill)
    @Test
    fun hushedChoirSiren() = card(
        name = "Hushed Choir Siren",
        cost = "{1}{U}{B}",
        type = "Creature — Zombie Siren",
        pt = "2/1",
        text = """
            Flying
            Inspired — Whenever this creature becomes untapped, each opponent discards a card, then each opponent mills a card.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        inspired(discard(1, Players.Each(PlayerFilter.Opponent)), mill(1, Players.Each(PlayerFilter.Opponent))),
    )

    // CR 121.1
    @Test
    fun riddleAcolyte() = card(
        name = "Riddle Acolyte",
        cost = "{3}{U}{U}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = """
            Flying
            Inspired — Whenever this creature becomes untapped, draw a card.
        """,
    ) parsesTo abilities(Keyword.Flying, inspired(draw(1)))

    // CR 702.13b (the reminder text)
    @Test
    fun warhornChanter() = card(
        name = "Warhorn Chanter",
        cost = "{3}{B}{B}",
        type = "Creature — Minotaur Shaman",
        pt = "3/3",
        text = "Inspired — Whenever this creature becomes untapped, target creature you control gains intimidate until end of turn. (A creature with intimidate $intimidateReminder",
    ) parsesTo abilities(
        inspired(gains(target("creature"), Keyword.Intimidate), targets = listOf(slot("creature", creatureYouControl))),
    )
}
