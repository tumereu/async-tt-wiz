package arcanum.parser.sets.akh

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.atOnce
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import kotlin.test.Test

/** AKH chunk 03: aftermath split cards (CR 709, 702.127a). The second half of each is cast only from a graveyard, then exiled. */
class AkhChunk03AftermathTest {
    private val aftermathReminder = "Aftermath (Cast this spell only from your graveyard. Then exile it.)"
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val playerOrPlaneswalker = TargetSlot("player or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Any), min = Value.Fixed(1),
        max = Value.Fixed(1))
    private val x = Value.Announced("X")
    private val eachPlayer = Players.Each(PlayerFilter.Any)
    private fun creatureSlot(filter: ObjectFilter = creature) = slot("creature", filter)

    // CR 615.12 (unpreventable), 614.1a and 611.2c (a replacement for the turn: every source you control then, the spell itself too),
    // 702.127a, 709.3
    @Test
    fun mockeryMaiming() = cardFaces(
        Layout.Split,
        card(name = "Mockery", cost = "{2}{R}", type = "Sorcery",
            text = "Damage can't be prevented this turn. If a source you control would deal damage this turn, it deals double that damage instead.") to abilities(
            spell(
                doing(Effect.ApplyMechanics(listOf(Mechanic.DamageCantBePrevented(EventPattern.Damage(ObjectFilter.Any, RecipientFilter()))), null, Duration.EndOfTurn)),
                doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(EventPattern.Damage(you, RecipientFilter()), modify = listOf(Modification.MultiplyAmount(2)))),
                    null, Duration.EndOfTurn)),
            ),
        ),
        card(name = "Maiming", cost = "{2}{R}", type = "Sorcery", text = """
            $aftermathReminder
            Maiming deals 2 damage to target creature and 2 damage to target player or planeswalker.
        """) to abilities(
            Keyword.Aftermath,
            spell(atOnce(damage(2, toObjects(target("creature"))), damage(2, Recipients(target = "player or planeswalker"))),
                targets = listOf(creatureSlot(), playerOrPlaneswalker)),
        ),
    )

    // CR 101.4 (each opponent chooses in turn order), 613.1b (control for good), 702.127a
    @Test
    fun squalorSplendor() = cardFaces(
        Layout.Split,
        card(name = "Squalor", cost = "{2}{B}{B}", type = "Sorcery", text = "All creatures get -2/-2 until end of turn.") to abilities(
            spell(pump(Objects.Each(creature), -2, -2)),
        ),
        card(name = "Splendor", cost = "{5}{U}{U}", type = "Sorcery", text = """
            $aftermathReminder
            Each opponent chooses a creature they control. You gain control of those creatures.
        """) to abilities(
            Keyword.Aftermath,
            spell(
                Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), "player", together = true, steps = listOf(
                    Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("player")))), n(1), n(1)), bind = "chosen",
                        chooser = Players.Bound("player")))),
                doing(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(Objects.Bound("chosen")), Duration.Indefinitely)),
            ),
        ),
    )

    // CR 118.12a (counter unless its controller pays), 115.6 (zero to three targets), 502.3 (each land through its own controller's next
    // untap step), 702.127a
    @Test
    fun lessenWreckage() = cardFaces(
        Layout.Split,
        card(name = "Lessen", cost = "{2}{U}", type = "Instant", text = "Counter target spell unless its controller pays {3}.") to abilities(
            spell(Step.Pay(manaCost("{3}"), payer = Players.ControllerOf(target("spell")), bind = "paid"),
                Step.If(Condition.Not(Condition.Did("paid")), then = listOf(doing(Effect.Counter(target("spell"))))),
                targets = listOf(slot("spell", spellFilter))),
        ),
        card(name = "Wreckage", cost = "{2}{R}", type = "Sorcery", text = """
            $aftermathReminder
            Up to three target lands don't untap during their controller's next untap step.
        """) to abilities(
            Keyword.Aftermath,
            spell(doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("lands")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("lands"))))),
                targets = listOf(slot("lands", land, min = 0, max = 3))),
        ),
    )

    // CR 401.4 (a position in its owner's library), 701.24a (shuffle), 702.127a: the half resolving from the stack isn't shuffled in
    @Test
    fun pledgeMemoir() = cardFaces(
        Layout.Split,
        card(name = "Pledge", cost = "{3}{U}", type = "Instant",
            text = "Put target spell or nonland permanent into its owner's library second from the top.") to abilities(
            spell(move(target("permanent"), Zone.Library, position = 1), targets = listOf(slot("permanent", or(spellFilter, and(nonland, permanentFilter))))),
        ),
        card(name = "Memoir", cost = "{4}{U}{U}", type = "Sorcery", text = """
            $aftermathReminder
            Each player shuffles their hand and graveyard into their library, then draws seven cards.
        """) to abilities(
            Keyword.Aftermath,
            spell(
                Step.Do(Effect.Move(Objects.Each(ObjectFilter.Or(listOf(ObjectFilter.InZone(Zone.Hand), ObjectFilter.InZone(Zone.Graveyard)))),
                    to = Destination(Zone.Library))),
                Step.Do(Effect.Shuffle(eachPlayer)),
                draw(7, eachPlayer),
            ),
        ),
    )

    // CR 107.3a (X announced as the half is cast from the graveyard), 119.3, 702.127a
    @Test
    fun slashTatters() = cardFaces(
        Layout.Split,
        card(name = "Slash", cost = "{1}{R}", type = "Sorcery", text = "Slash deals 4 damage to target creature.") to abilities(
            spell(damage(4, toObjects(target("creature"))), targets = listOf(creatureSlot())),
        ),
        card(name = "Tatters", cost = "{X}{B}{B}", type = "Sorcery", text = """
            $aftermathReminder
            Each opponent loses X life.
        """) to abilities(
            Keyword.Aftermath,
            spell(Step.Do(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), x)), announced = listOf("X")),
        ),
    )

    // CR 509.1c (a blocking requirement), 611.2c (a rule of the game: creatures that arrive later that turn must block it too), 702.127a
    @Test
    fun fatedEntice() = cardFaces(
        Layout.Split,
        card(name = "Fated", cost = "{1}{B}", type = "Instant", text = "Target creature gets +1/+0 and gains indestructible until end of turn.") to abilities(
            spell(pump(target("creature"), 1, 0, has(Keyword.Indestructible)), targets = listOf(creatureSlot())),
        ),
        card(name = "Entice", cost = "{3}{G}", type = "Sorcery", text = """
            $aftermathReminder
            All creatures able to block target creature this turn do so.
        """) to abilities(
            Keyword.Aftermath,
            spell(untilEndOfTurn(Objects.Each(creature), Mechanic.MustBlock(ObjectFilter.Is(target("creature")))), targets = listOf(creatureSlot())),
        ),
    )

    // CR 701.8a, 404.1 (cards in your graveyard by their printed power), 702.127a
    @Test
    fun twilightDaybreak() = cardFaces(
        Layout.Split,
        card(name = "Twilight", cost = "{2}{W}{W}", type = "Sorcery", text = "Destroy all creatures with power 3 or greater.") to abilities(
            spell(destroy(Objects.Each(and(creature, power(Comparison.AtLeast, 3))))),
        ),
        card(name = "Daybreak", cost = "{3}{W}{W}", type = "Sorcery", text = """
            $aftermathReminder
            Return all creature cards with power 2 or less from your graveyard to your hand.
        """) to abilities(
            Keyword.Aftermath,
            spell(move(Objects.Each(inYourGraveyard(creature, power(Comparison.AtMost, 2))), Zone.Hand)),
        ),
    )

    // CR 400.7 (the spell returned to its owner's hand is a new object), 201.4 (any card name; a split card's is one half's, 201.4b), 702.127a
    @Test
    fun stumbleObey() = cardFaces(
        Layout.Split,
        card(name = "Stumble", cost = "{1}{U}", type = "Instant", text = "Return target spell to its owner's hand.") to abilities(
            spell(move(target("spell"), Zone.Hand), targets = listOf(slot("spell", spellFilter))),
        ),
        card(name = "Obey", cost = "{W}", type = "Sorcery", text = """
            $aftermathReminder
            Choose a card name. Until your next turn, your opponents can't cast spells with the chosen name.
        """) to abilities(
            Keyword.Aftermath,
            spell(Step.Choose(Choice.CardName(ObjectFilter.Any), bind = "name", chooser = Players.You),
                doing(Effect.ApplyMechanics(listOf(Mechanic.CantCast(ObjectFilter.ChosenName("name"))), Affected.Players(Players.Each(PlayerFilter.Opponent)),
                    Duration.UntilYourNextTurn))),
        ),
    )

    // CR 107.3a, 120.2 (damage to each creature at once), 702.9 (flying), 702.127a
    @Test
    fun skywardGroundward() = cardFaces(
        Layout.Split,
        card(name = "Skyward", cost = "{X}{G}", type = "Instant", text = "Skyward deals X damage to each creature with flying.") to abilities(
            spell(damage(x, toObjects(Objects.Each(and(creature, kw(Keyword.Flying))))), announced = listOf("X")),
        ),
        card(name = "Groundward", cost = "{X}{R}{R}", type = "Sorcery", text = """
            $aftermathReminder
            Groundward deals X damage to each creature without flying.
        """) to abilities(
            Keyword.Aftermath,
            spell(damage(x, toObjects(Objects.Each(and(creature, not(kw(Keyword.Flying)))))), announced = listOf("X")),
        ),
    )

    // CR 111.1 (a token), 608.2h (the creatures counted as it resolves), 702.127a
    @Test
    fun mawGorge() = cardFaces(
        Layout.Split,
        card(name = "Maw", cost = "{2}{G}", type = "Sorcery", text = "Create a 3/3 green Hippo creature token.") to abilities(
            spell(create(creatureToken("Hippo", listOf(Color.Green), 3, 3))),
        ),
        card(name = "Gorge", cost = "{3}{G}", type = "Sorcery", text = """
            $aftermathReminder
            Draw a card for each creature you control with power 3 or greater.
        """) to abilities(
            Keyword.Aftermath,
            spell(Step.Do(Effect.Draw(Players.You, count(and(creatureYouControl, power(Comparison.AtLeast, 3)))))),
        ),
    )

    // CR 701.8a, 406.2 (exile), 111.1, 702.127a
    @Test
    fun banishRecur() = cardFaces(
        Layout.Split,
        card(name = "Banish", cost = "{1}{B}{B}", type = "Sorcery", text = "Destroy target creature or planeswalker.") to abilities(
            spell(destroy(target("permanent")), targets = listOf(slot("permanent", or(creature, planeswalker)))),
        ),
        card(name = "Recur", cost = "{3}{B}", type = "Sorcery", text = """
            $aftermathReminder
            Exile target card from a graveyard. Create a 2/2 black Zombie creature token.
        """) to abilities(
            Keyword.Aftermath,
            spell(move(target("card"), Zone.Exile, postBind = "exiled"), create(creatureToken("Zombie", listOf(Color.Black), 2, 2)),
                targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard))))),
        ),
    )

    // CR 608.2h: X is the target creature's power as Forward resolves, not the spell's (audit: "its power" was read as this spell's);
    // 702.4b (double strike), 702.127a
    @Test
    fun forwardTriumph() = cardFaces(
        Layout.Split,
        card(name = "Forward", cost = "{2}{R}", type = "Instant", text = "Target creature gets +X/+0 until end of turn, where X is its power.") to abilities(
            spell(untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(power(target("creature")), n(0))), targets = listOf(creatureSlot())),
        ),
        card(name = "Triumph", cost = "{2}{W}", type = "Sorcery", text = """
            $aftermathReminder
            Target creature gains double strike until end of turn.
        """) to abilities(
            Keyword.Aftermath,
            spell(gains(target("creature"), Keyword.DoubleStrike), targets = listOf(creatureSlot())),
        ),
    )

    // CR 701.26b (untap), 702.15b (lifelink), 701.14a (fight), 702.127a
    @Test
    fun braceScuffle() = cardFaces(
        Layout.Split,
        card(name = "Brace", cost = "{1}{W}", type = "Instant", text = "Untap target creature. It gets +2/+2 and gains lifelink until end of turn.") to abilities(
            spell(untapIt(target("creature")), pump(target("creature"), 2, 2, has(Keyword.Lifelink)), targets = listOf(creatureSlot())),
        ),
        card(name = "Scuffle", cost = "{3}{G}", type = "Sorcery", text = """
            $aftermathReminder
            Target creature you control fights target creature an opponent controls.
        """) to abilities(
            Keyword.Aftermath,
            spell(doing(Effect.Fight(target("creature"), target("second creature"))),
                targets = listOf(creatureSlot(creatureYouControl), slot("second creature", creatureOpponentControls))),
        ),
    )

    // CR 701.23a (search), 701.24a, 702.127a: an instant half cast from the graveyard any time you could cast an instant
    @Test
    fun bloomIntellect() = cardFaces(
        Layout.Split,
        card(name = "Bloom", cost = "{2}{G}", type = "Sorcery",
            text = "Search your library for a basic land card, put it onto the battlefield tapped, then shuffle.") to abilities(
            spell(search(basicLand()), move(Objects.Bound("found"), Zone.Battlefield, tapped = true), shuffle),
        ),
        card(name = "Intellect", cost = "{4}{U}{U}", type = "Instant", text = """
            $aftermathReminder
            Draw two cards.
        """) to abilities(
            Keyword.Aftermath,
            spell(draw(2)),
        ),
    )

    // CR 111.1, 702.20a (vigilance), 601.2b and 601.2h (the additional cost paid as the half is cast from the graveyard), 702.127a
    @Test
    fun beginConclude() = cardFaces(
        Layout.Split,
        card(name = "Begin", cost = "{2}{W}", type = "Instant", text = "Create two 1/1 white Warrior creature tokens with vigilance.") to abilities(
            spell(create(creatureToken("Warrior", listOf(Color.White), 1, 1, listOf(Keyword.Vigilance)), n(2))),
        ),
        card(name = "Conclude", cost = "{2}{B}", type = "Sorcery", text = """
            $aftermathReminder
            As an additional cost to cast this spell, sacrifice a creature.
            Destroy target creature.
        """) to abilities(
            Keyword.Aftermath,
            Ability.Static(listOf(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature)))), affects = Affected.Objects(Objects.Self)),
            spell(destroy(target("creature")), targets = listOf(creatureSlot())),
        ),
    )
}
