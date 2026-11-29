package arcanum.parser.sets.afr

import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * AFR chunk 05: die rolls with results tables (CR 706.3): flavor words, a roll's own modifier (CR 706.2), "those tokens" of an earlier
 * row, a die ability that works in the graveyard and copies of an exiled card (CR 707.12). The test cards are invented: new names, the
 * real cards' exact oracle text with the new names.
 */
class AfrChunk05RollsTest {
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private fun exileTop(count: Int) =
        Step.Do(Effect.Move(Objects.LibraryCards(Players.You, n(count), fromTop = true), Destination(Zone.Exile), postBind = "exiled"))
    private val mayPlayExiled = Step.Do(Effect.ApplyMechanics(
        listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You)), Affected.Objects(Objects.Bound("exiled")), Duration.EndOfTurn))
    private fun eachSacrifices(who: PlayerFilter, count: Int, bind: String = if (who == PlayerFilter.Any) "player" else "opponent") =
        Step.ForEach(arcanum.api.Each.Players(Players.Each(who)), bind = bind, together = true,
        steps = listOf(
            Step.Choose(Choice.Objects(and(permanentFilter, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound(bind)))), min = n(count), max = n(count)),
                bind = "sacrificed", chooser = Players.Bound(bind)),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed")))))
    private val discardHand = doing(Effect.Discard(Players.You, objects = Objects.Each(and(ObjectFilter.InZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))),
        count = n(1), filter = ObjectFilter.Any))
    private val returnRandomFromGraveyard = arrayOf(
        Step.Bind(Objects.Random(Objects.Each(and(cardFilter, ObjectFilter.InZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You))), n(1)), "chosen"),
        move(Objects.Bound("chosen"), Zone.Hand))
    private fun lookAtTop(count: Int) = doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(count), fromTop = true), bind = "seen", players = Players.You))
    private fun copies(of: Objects) = doing(Effect.CopyCard(of, owner = Players.You, bind = "copies"))
    private fun castEachCopy(free: Boolean = false, cost: Cost? = null) = Step.ForEach(arcanum.api.Each.Objects(Objects.Bound("copies")), bind = "copy",
        steps = listOf(Step.May(listOf(doing(Effect.Cast(Objects.Bound("copy"), PlayKind.Cast, withoutPaying = free, cost = cost, caster = Players.You))),
            player = Players.You)))

    // CR 207.2d: Search the Room is a flavor word; CR 706.3a: 1—9 draws, 10—20 looks at three and keeps one (CR 401.4)
    @Test
    fun curiousArchivist() = card(
        name = "Curious Archivist",
        cost = "{1}{U}",
        type = "Creature — Elf Wizard",
        pt = "2/1",
        text = """
            Search the Room — {5}{U}: Roll a d20.
            1—9 | Draw a card.
            10—20 | Look at the top three cards of your library. Put one of them into your hand and the rest on the bottom of your library in any order.
        """,
    ) parsesTo abilities(
        activated(manaCost("{5}{U}"), roll,
            results(1, 9, draw(1)),
            results(10, 20,
                lookAtTop(3),
                Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("seen")), bind = "kept", chooser = Players.You),
                move(Objects.Bound("kept"), Zone.Hand),
                move(Objects.Except(Objects.Bound("seen"), Objects.Bound("kept")), Zone.Library, position = -1)),
            abilityWord = "Search the Room"),
    )

    // CR 508.1m (attack trigger), 706.3a; the exiled cards may be played this turn (CR 601.2, 305.1)
    @Test
    fun surgeConduit() = card(
        name = "Surge Conduit",
        cost = "{2}{R}{R}",
        type = "Creature — Human Shaman",
        pt = "4/3",
        text = """
            Wild Magic Surge — Whenever this creature attacks, roll a d20.
            1—9 | Exile the top card of your library. You may play it this turn.
            10—19 | Exile the top two cards of your library. You may play them this turn.
            20 | Exile the top three cards of your library. You may play them this turn.
        """,
    ) parsesTo abilities(
        triggered(attacksSelf, roll,
            results(1, 9, exileTop(1), mayPlayExiled),
            results(10, 19, exileTop(2), mayPlayExiled),
            result(20, exileTop(3), mayPlayExiled),
            abilityWord = "Wild Magic Surge"),
    )

    // CR 706.3a; CR 701.21a: each player (or each opponent) sacrifices permanents of their choice
    @Test
    fun quarryCultColossus() = card(
        name = "Quarry-Cult Colossus",
        cost = "{4}{R}{R}",
        type = "Creature — Elemental",
        pt = "6/6",
        text = """
            Siege Monster — When this creature enters, roll a d20.
            1—9 | Each player sacrifices a permanent of their choice.
            10—19 | Each opponent sacrifices a permanent of their choice.
            20 | Each opponent sacrifices two permanents of their choice.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, roll,
            results(1, 9, eachSacrifices(PlayerFilter.Any, 1)),
            results(10, 19, eachSacrifices(PlayerFilter.Opponent, 1)),
            result(20, eachSacrifices(PlayerFilter.Opponent, 2)),
            abilityWord = "Siege Monster"),
    )

    // CR 706.3b: the damage, the roll and its table are one spell's instructions; CR 102.2: "each player" includes you
    @Test
    fun vessasFireburst() = card(
        name = "Vessa's Fireburst",
        cost = "{3}{R}{R}",
        type = "Instant",
        text = """
            Vessa's Fireburst deals 5 damage to target creature or planeswalker. Roll a d20.
            1—9 | Vessa's Fireburst deals 2 damage to each player.
            10—20 | Vessa's Fireburst deals 2 damage to each opponent.
        """,
    ) parsesTo abilities(
        spell(damage(5, toObjects(target("permanent"))), roll,
            results(1, 9, damage(2, Recipients(players = Players.Each(PlayerFilter.Any)))),
            results(10, 20, damage(2, eachOpponent)),
            targets = listOf(slot("permanent", or(creature, planeswalker)))),
    )

    // CR 706.3a; "it" in a row is this creature (CR 603.2, the trigger's source); CR 702.2, 702.7
    @Test
    fun quickstepCutpurse() = card(
        name = "Quickstep Cutpurse",
        cost = "{1}{B}",
        type = "Creature — Halfling Rogue",
        pt = "2/1",
        text = """
            Sneak Attack — Whenever this creature attacks, roll a d20.
            1—9 | This creature gains deathtouch until end of turn.
            10—19 | It gets +1/+0 and gains deathtouch until end of turn.
            20 | It gets +3/+0 and gains first strike and deathtouch until end of turn.
        """,
    ) parsesTo abilities(
        triggered(attacksSelf, roll,
            results(1, 9, gains(Objects.Self, Keyword.Deathtouch)),
            results(10, 19, pump(Objects.Self, 1, 0, has(Keyword.Deathtouch))),
            result(20, pump(Objects.Self, 3, 0, has(Keyword.FirstStrike, Keyword.Deathtouch))),
            abilityWord = "Sneak Attack"),
    )

    // CR 113.6b: "Activate only if this card is in your graveyard" states the zone it works in; CR 706.3a
    @Test
    fun bogrotTroll() = card(
        name = "Bogrot Troll",
        cost = "{3}{G}{G}",
        type = "Creature — Troll",
        pt = "6/2",
        text = """
            {3}{G}: Roll a d20. Activate only if this card is in your graveyard.
            1—9 | Put this card on top of your library.
            10—19 | Return this card to your hand.
            20 | Return this card to the battlefield tapped.
        """,
    ) parsesTo abilities(
        activated(manaCost("{3}{G}"), roll,
            results(1, 9, move(Objects.Self, Zone.Library, position = 0)),
            results(10, 19, move(Objects.Self, Zone.Hand)),
            result(20, move(Objects.Self, Zone.Battlefield, tapped = true, postBind = "returned")),
            rules = anyTime.copy(condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.InZone(Zone.Graveyard))),
            functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 706.3a: "those tokens" are the 1/1 red Goblin creature tokens the first row names (CR 111.1)
    @Test
    fun teemingGoblins() = card(
        name = "Teeming Goblins",
        cost = "{4}{R}",
        type = "Creature — Goblin",
        pt = "4/3",
        text = """
            When this creature enters, roll a d20.
            1—9 | Create a 1/1 red Goblin creature token.
            10—19 | Create two of those tokens.
            20 | Create three of those tokens.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, roll,
            results(1, 9, create(goblin)),
            results(10, 19, create(goblin, n(2))),
            result(20, create(goblin, n(3)))),
    )
    private val goblin = creatureToken("Goblin", listOf(Color.Red), 1, 1)

    // CR 702.20 (vigilance); CR 706.3a
    @Test
    fun groveHerdkeeper() = card(
        name = "Grove Herdkeeper",
        cost = "{2}{G}",
        type = "Creature — Human Druid",
        pt = "2/3",
        text = """
            Vigilance
            Whenever this creature attacks, roll a d20.
            1—9 | You gain 1 life.
            10—19 | You gain 2 life.
            20 | You gain 5 life.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        triggered(attacksSelf, roll,
            results(1, 9, gainLife(1)),
            results(10, 19, gainLife(2)),
            result(20, gainLife(5))),
    )

    // CR 706.2: the roll's modifier subtracts the hand size from the natural result; CR 706.3a: the rows use the result; CR 110.2: the
    // creature is yours; CR 603.7c: a delayed trigger about it, once; CR 104.3e: its owner loses the game
    @Test
    fun theBoxOfManyFates() = card(
        name = "The Box of Many Fates",
        cost = "{5}",
        type = "Legendary Artifact",
        text = """
            {2}, {T}: Roll a d20 and subtract the number of cards in your hand. If the result is 0 or less, discard your hand.
            1—9 | Return a card at random from your graveyard to your hand.
            10—19 | Draw two cards.
            20 | Put a creature card from any graveyard onto the battlefield under your control. When that creature dies, its owner loses the game.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{2}"), tap),
            doing(Effect.RollDie(20, 1, Players.You, bind = "roll", modifier = Value.Times(cardsInYourHand, -1))),
            ifThen(rolled(Comparison.AtMost, 0), discardHand),
            results(1, 9, *returnRandomFromGraveyard),
            results(10, 19, draw(2)),
            result(20,
                Step.Choose(Choice.Objects(and(creature, ObjectFilter.InZone(Zone.Graveyard)), min = n(1), max = n(1)), bind = "chosen", chooser = Players.You),
                move(Objects.Bound("chosen"), Zone.Battlefield, controller = Players.You, postBind = "put chosen"),
                doing(Effect.CreateDelayedTrigger(Trigger.On(diesThePut), Instructions(steps = listOf(
                    doing(Effect.LoseGame(Players.OwnerOf(Objects.EventObject(arcanum.api.EventRole.Before)))))))))),
    )
    private val cardsInYourHand = Value.Count(Objects.Each(and(ObjectFilter.InZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))))
    private val diesThePut = EventPattern.ZoneChange(ObjectFilter.Is(Objects.Bound("put chosen")), from = Zone.Battlefield, to = Zone.Graveyard)

    // CR 607.2a: the exile remembers its cards ("exiled with this artifact"); CR 707.12: copies of the exiled card, cast paying its cost,
    // for {1} instead (CR 118.9), or each card exiled with it free
    @Test
    fun hollowmagesTome() = card(
        name = "Hollowmage's Tome",
        cost = "{5}{U}{U}",
        type = "Artifact — Book",
        text = """
            {T}: Exile target instant or sorcery card from a graveyard. Roll a d20. Activate only as a sorcery.
            1—9 | Copy that card. You may cast the copy.
            10—19 | Copy that card. You may cast the copy by paying {1} rather than paying its mana cost.
            20 | Copy each card exiled with this artifact. You may cast any number of the copies without paying their mana costs.
        """,
    ) parsesTo abilities(
        activated(cost(tap),
            move(target("card"), Zone.Exile, postBind = "exiled"),
            doing(Effect.Remember("exiled", Objects.Bound("exiled"))),
            roll,
            results(1, 9, copies(Objects.Bound("exiled")), castEachCopy()),
            results(10, 19, copies(Objects.Bound("exiled")), castEachCopy(cost = manaCost("{1}"))),
            result(20, copies(Objects.Remembered("exiled")), castEachCopy(free = true)),
            targets = listOf(slot("card", and(or(instant, sorcery), ObjectFilter.InZone(Zone.Graveyard)))),
            rules = asSorcery),
    )
}
