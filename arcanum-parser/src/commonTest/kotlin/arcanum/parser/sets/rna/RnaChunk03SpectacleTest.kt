package arcanum.parser.sets.rna

import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** RNA chunk 03: spectacle (CR 702.137) and the other abilities of the chunk's spectacle cards. */
class RnaChunk03SpectacleTest {
    private val reminder = "(You may cast this spell for its spectacle cost rather than its mana cost if an opponent lost life this turn.)"
    private fun spectacle(cost: String) = Keyword.Spectacle(manaCost(cost))

    /** "its spectacle cost was paid": the spell this permanent was cast as was cast for its spectacle cost. */
    private val spectaclePaid = Condition.Paid(Keyword.Spectacle.Kind, times = 1, of = Objects.Self)
    private val yourHand = Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))

    // CR 702.137a, 601.2b (the alternative cost the spell was cast for); CR 603.4 (intervening if); CR 701.9a: each opponent discards
    @Test
    fun gantryDemon() = card(
        name = "Gantry Demon", cost = "{2}{B}{R}", type = "Creature — Demon", pt = "4/2",
        text = """
            Spectacle {3}{B}{R} $reminder
            When this creature enters, if its spectacle cost was paid, each opponent discards a card.
        """,
    ) parsesTo abilities(
        spectacle("{3}{B}{R}"),
        triggered(entersSelf, discard(1, Players.Each(PlayerFilter.Opponent)), interveningIf = spectaclePaid),
    )

    // CR 702.137a; CR 608.2c: "instead" replaces the loot with the bigger one when the spectacle cost was paid; CR 701.9a, 121.1
    @Test
    fun rixMaadiCarouser() = card(
        name = "Rix Maadi Carouser", cost = "{1}{R}", type = "Creature — Human Shaman", pt = "2/2",
        text = """
            Spectacle {2}{B}{R} $reminder
            When this creature enters, discard a card, then draw a card. If this creature's spectacle cost was paid, instead discard your hand, then draw three cards.
        """,
    ) parsesTo abilities(
        spectacle("{2}{B}{R}"),
        triggered(entersSelf, ifThen(spectaclePaid,
            Step.Do(Effect.Discard(Players.You, n(1), ObjectFilter.Any, objects = yourHand)),
            draw(3),
            otherwise = listOf(discard(1), draw(1)),
        )),
    )

    // CR 702.137a; CR 120.3 (this creature damages its controller), 121.1
    @Test
    fun bladeTosser() = card(
        name = "Blade Tosser", cost = "{4}{B}", type = "Creature — Human Rogue", pt = "3/2",
        text = """
            Spectacle {2}{B} $reminder
            When this creature enters, it deals 1 damage to you and you draw a card.
        """,
    ) parsesTo abilities(
        spectacle("{2}{B}"),
        triggered(entersSelf, damage(1, Recipients(players = Players.You)), draw(1)),
    )

    // CR 702.137a; CR 115.6 ("up to two" targets), 400.7
    @Test
    fun grimRevels() = card(
        name = "Grim Revels", cost = "{3}{B}", type = "Sorcery",
        text = """
            Spectacle {1}{B} $reminder
            Return up to two target creature cards from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        spectacle("{1}{B}"),
        spell(move(target("cards"), Zone.Hand), targets = listOf(slot("cards", inYourGraveyard(creature), min = 0, max = 2))),
    )

    // CR 702.137a; CR 701.20a (the target player reveals), 701.9a: you choose a nonland card and that player discards it
    @Test
    fun augerBit() = card(
        name = "Auger Bit", cost = "{2}{B}", type = "Sorcery",
        text = """
            Spectacle {B} $reminder
            Target player reveals their hand. You choose a nonland card from it. That player discards that card.
        """,
    ) parsesTo abilities(
        spectacle("{B}"),
        spell(
            doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player"))))), bind = "revealed")),
            Step.Choose(Choice.Objects(nonland, n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
            doing(Effect.Discard(Players.Target("player"), n(1), ObjectFilter.Any, objects = Objects.Bound("chosen"))),
            targets = listOf(targetPlayer),
        ),
    )

    // CR 702.137a; CR 602.1 (activated abilities), 702.2b (deathtouch), 613.4c (+2/-2 until end of turn)
    @Test
    fun tumblingCutpurse() = card(
        name = "Tumbling Cutpurse", cost = "{1}{B}{R}", type = "Creature — Human Rogue", pt = "2/3",
        text = """
            Spectacle {B}{R} $reminder
            {B}: This creature gains deathtouch until end of turn.
            {R}: This creature gets +2/-2 until end of turn.
        """,
    ) parsesTo abilities(
        spectacle("{B}{R}"),
        activated(cost(mana("{B}")), gains(Objects.Self, Keyword.Deathtouch)),
        activated(cost(mana("{R}")), pump(Objects.Self, 2, -2)),
    )

    // CR 702.137a; CR 611.2a: the exiled cards may be played until the end of your next turn
    @Test
    fun lightUpTheArena() = card(
        name = "Light Up the Arena", cost = "{2}{R}", type = "Sorcery",
        text = """
            Spectacle {R} $reminder
            Exile the top two cards of your library. Until the end of your next turn, you may play those cards.
        """,
    ) parsesTo abilities(
        spectacle("{R}"),
        spell(
            doing(Effect.Move(Objects.LibraryCards(of = Players.You, count = n(2), fromTop = true), Destination(zone = Zone.Exile), postBind = "exiled")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(from = Zone.Exile, how = PlayKind.Play, holder = PlayerFilter.You)),
                Affected.Objects(Objects.Bound("exiled")), Duration.UntilEndOfYourNextTurn)),
        ),
    )

    // CR 702.137a; CR 120.3 (3 damage to any target)
    @Test
    fun skewerThePundits() = card(
        name = "Skewer the Pundits", cost = "{2}{R}", type = "Sorcery",
        text = """
            Spectacle {R} $reminder
            Skewer the Pundits deals 3 damage to any target.
        """,
    ) parsesTo abilities(spectacle("{R}"), spell(damage(3, toAny), targets = listOf(anyTarget)))

    // CR 702.137a, 702.9a, 702.19a; CR 608.2c: the life total is checked after the damage, as the trigger resolves (not an intervening if)
    @Test
    fun spawnOfTumult() = card(
        name = "Spawn of Tumult", cost = "{2}{B}{B}", type = "Creature — Demon", pt = "4/4",
        text = """
            Spectacle {1}{B}{B} $reminder
            Flying, trample
            At the beginning of your upkeep, this creature deals 1 damage to each player. Then if you have 10 or less life, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        spectacle("{1}{B}{B}"),
        Keyword.Flying,
        Keyword.Trample,
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            damage(1, Recipients(players = Players.Each(PlayerFilter.Any))),
            ifThen(Condition.Compare(Value.LifeOf(Players.You), Comparison.AtMost, n(10)), counters(Objects.Self)),
        ),
    )

    // CR 702.137a: spectacle is the card's only ability
    @Test
    fun spikewheelTumbler() = card(
        name = "Spikewheel Tumbler", cost = "{3}{R}", type = "Creature — Human Rogue", pt = "5/2",
        text = "Spectacle {2}{R} $reminder",
    ) parsesTo abilities(spectacle("{2}{R}"))
}
