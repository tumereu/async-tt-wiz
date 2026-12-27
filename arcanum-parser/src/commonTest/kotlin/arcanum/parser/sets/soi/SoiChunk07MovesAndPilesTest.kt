package arcanum.parser.sets.soi

import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Shadows over Innistrad chunk 07: cards discarded, searched for, revealed, split into piles and moved together, what an opponent may have you do, tokens
 * with a quoted ability, and Wolves becoming targets.
 */
class SoiChunk07MovesAndPilesTest {
    private val yourUpkeep = stepBegins(TurnStep.Upkeep, PlayerFilter.You)
    private val eachOfYourOpponents: Players = Players.Each(PlayerFilter.Opponent)
    private fun bound(name: String): Objects = Objects.Bound(name)
    private fun revealTop(count: Value, bind: String): Step = doing(Effect.Reveal(Objects.LibraryCards(Players.You, count, fromTop = true), bind = bind))
    /** Back onto the battlefield under its owner's control (CR 110.2a). */
    private fun returnToOwners(objects: Objects, tapped: Boolean = false): Step =
        move(objects, Zone.Battlefield, tapped = tapped, controller = Players.OwnerOf(objects))
    /** A Devil token with that ability of its own (CR 111.4). */
    private val devil = creatureToken("Devil", listOf(Color.Red), 1, 1, abilities = listOf(triggered(diesSelf, damage(1, toAny), targets = listOf(anyTarget))))

    // CR 205.2a, 608.2h, 608.2f: the card each opponent discarded against the one you did; those who shared a type lose the life together
    @Test
    fun dreadProcession() = card(
        name = "Dread Procession",
        cost = "{3}{B}",
        type = "Enchantment",
        text = "At the beginning of your upkeep, each player discards a card. Each opponent who discarded a card that shares a card type with the card you " +
            "discarded loses 3 life. (Players reveal the discarded cards simultaneously.)",
    ) parsesTo abilities(
        triggered(yourUpkeep,
            doing(Effect.Discard(Players.Each(PlayerFilter.Any), n(1), ObjectFilter.Any, postBind = "discarded")),
            Step.ForEach(Each.Players(eachOfYourOpponents), "opponent", together = true, steps = listOf(
                ifThen(Condition.ObjectMatches(Objects.Where(bound("discarded"), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Bound("opponent")))),
                    ObjectFilter.Shares(SharedQuality.CardType, Objects.Where(bound("discarded"), ObjectFilter.OwnedBy(PlayerFilter.You)))),
                    loseLife(3, Players.Bound("opponent")))))),
    )

    // CR 701.23d: cards of no stated quality must be found, as many as there are; nothing is revealed
    @Test
    fun reachPastBeyond() = card(
        name = "Reach Past Beyond",
        cost = "{5}{B}{B}",
        type = "Sorcery",
        text = "Discard your hand. Search your library for three cards, put them into your hand, then shuffle.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Discard(Players.You, n(1), ObjectFilter.Any, objects = Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))))),
            search(cardFilter, max = 3),
            move(bound("found"), Zone.Hand),
            shuffle),
    )

    // CR 608.2d: you choose as it resolves; CR 400.3: the library is its owner's
    @Test
    fun unforgottenRite() = card(
        name = "Unforgotten Rite",
        cost = "{1}{W}",
        type = "Sorcery",
        text = "Put target card from a graveyard on your choice of the top or bottom of its owner's library. Create a 1/1 white Spirit creature token with flying.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Option(listOf("top", "bottom")), bind = "position", chooser = Players.You),
            ifThen(Condition.Chose("position", "top"), move(target("card"), Zone.Library, position = 0),
                otherwise = listOf(move(target("card"), Zone.Library, position = -1))),
            create(creatureToken("Spirit", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Flying))),
            targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard))))),
    )

    // Up to two of the cards revealed, in any combination of the two types
    @Test
    fun scrapsOfTheRiddle() = card(
        name = "Scraps of the Riddle",
        cost = "{2}{U}",
        type = "Sorcery",
        text = "Reveal the top five cards of your library. Put up to two instant and/or sorcery cards from among them into your hand and the rest into your graveyard.",
    ) parsesTo abilities(
        spell(
            revealTop(n(5), "seen"),
            Step.Choose(Choice.Objects(or(instant, sorcery), n(0), n(2), from = bound("seen")), bind = "kept", chooser = Players.You),
            move(bound("kept"), Zone.Hand),
            move(Objects.Except(bound("seen"), bound("kept")), Zone.Graveyard)),
    )

    // CR 101.4: each opponent is asked in turn order until one does; the damage is dealt to that one, by this creature
    @Test
    fun guiltProdder() = card(
        name = "Guilt Prodder",
        cost = "{2}{R}",
        type = "Creature — Devil",
        pt = "3/2",
        text = """
            Menace
            At the beginning of your upkeep, reveal the top card of your library. Any opponent may have you put that card into your graveyard. If a player does, this creature deals damage to that player equal to that card's mana value. Otherwise, put that card into your hand.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        triggered(yourUpkeep,
            revealTop(n(1), "revealed"),
            Step.Pay(steps = listOf(move(bound("revealed"), Zone.Graveyard)), payer = eachOfYourOpponents, bind = "had you", payerBind = "payer"),
            ifThen(Condition.Did("had you"),
                damage(Value.Of(NumericProperty.ManaValue, bound("revealed"), Combine.Single), Recipients(players = Players.Bound("payer"))),
                otherwise = listOf(move(bound("revealed"), Zone.Hand)))),
    )

    // CR 603.7: a delayed trigger returns the cards exiled (new objects, CR 400.7), each to its owner, untapped
    @Test
    fun eerieIntermission() = card(
        name = "Eerie Intermission",
        cost = "{2}{W}",
        type = "Instant",
        text = "Exile any number of target creatures you control. Return those cards to the battlefield under their owner's control at the beginning of the next end step.",
    ) parsesTo abilities(
        spell(
            move(target("creatures"), Zone.Exile, postBind = "exiled"),
            delayed(nextEndStep, returnToOwners(bound("exiled"))),
            targets = listOf(slot("creatures", creatureYouControl, min = 0, max = null))),
    )

    // Every player's creatures; the Islands are counted as it resolves (CR 608.2h), any land with that type
    @Test
    fun swallowTheShoreline() = card(
        name = "Swallow the Shoreline",
        cost = "{3}{U}",
        type = "Instant",
        text = "Return to their owners' hands all creatures with toughness less than or equal to the number of Islands you control.",
    ) parsesTo abilities(
        spell(move(Objects.Each(and(creature, ObjectFilter.Toughness(Comparison.AtMost, count(and(sub("Island"), you))))), Zone.Hand)),
    )

    // CR 700.3: you separate, the opponent you choose as it resolves chooses a pile; CR 107.3a: X as announced
    @Test
    fun epiphanyByTheDrownpool() = card(
        name = "Epiphany by the Drownpool",
        cost = "{X}{U}",
        type = "Instant",
        text = "Reveal the top X plus one cards of your library and separate them into two piles. An opponent chooses one of those piles. Put that pile into your hand " +
            "and the other into your graveyard.",
    ) parsesTo abilities(
        spell(
            revealTop(Value.Sum(listOf(Value.Announced("X"), n(1))), "revealed"),
            Step.Choose(Choice.Player(PlayerFilter.Opponent), bind = "opponent", chooser = Players.You),
            doing(Effect.SeparatePiles(bound("revealed"), separator = Players.You, chooser = Players.Bound("opponent"), chosenBind = "chosen pile", otherBind = "other pile")),
            move(bound("chosen pile"), Zone.Hand),
            move(bound("other pile"), Zone.Graveyard),
            announced = listOf("X")),
    )

    // CR 111.4: the quoted ability is part of each token
    @Test
    fun jigOfTheDevils() = card(
        name = "Jig of the Devils",
        cost = "{3}{R}",
        type = "Instant",
        text = """Create two 1/1 red Devil creature tokens. They have "When this token dies, it deals 1 damage to any target."""",
    ) parsesTo abilities(
        spell(create(devil, n(2))),
    )

    @Test
    fun devilsFairground() = card(
        name = "Devils' Fairground",
        cost = "{4}{R}{R}",
        type = "Sorcery",
        text = """Create four 1/1 red Devil creature tokens. They have "When this token dies, it deals 1 damage to any target."""",
    ) parsesTo abilities(
        spell(create(devil, n(4))),
    )

    // CR 611.2e: what they are as they enter; CR 608.2n: the spell puts itself into the library, not the graveyard
    @Test
    fun onceEverOver() = card(
        name = "Once Ever Over",
        cost = "{4}{B}{B}",
        type = "Sorcery",
        text = "Return up to two target creature cards from your graveyard to the battlefield. Each of those creatures is a black Zombie in addition to its other " +
            "colors and types. Put Once Ever Over on the bottom of its owner's library.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Move(target("card"), Destination(Zone.Battlefield, entersAs = listOf(Mechanic.SetColors(listOf(ColorRef.Literal(Color.Black)), add = true),
                Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Zombie")))))))),
            move(Objects.Self, Zone.Library, position = -1),
            targets = listOf(slot("card", inYourGraveyard(creature), min = 0, max = 2))),
    )

    // CR 611.2a, 400.7: "it" is the permanent the found card became: haste for as long as it stays, and only that object returns to the hand
    @Test
    fun orsaTheForerunner() = card(
        name = "Orsa, the Forerunner",
        cost = "{2}{R}{W}",
        type = "Legendary Planeswalker — Nahiri",
        loyalty = "4",
        text = """
            [+2]: You may discard a card. If you do, draw a card.
            [−2]: Exile target enchantment, tapped artifact, or tapped creature.
            [−8]: Search your library for an artifact or creature card, put it onto the battlefield, then shuffle. It gains haste. Return it to your hand at the beginning of the next end step.
        """,
    ) parsesTo abilities(
        loyalty(2, Step.Pay(cost(discardACard), payer = Players.You, bind = "paid"), ifThen(Condition.Did("paid"), draw(1))),
        loyalty(-2, move(target("permanent"), Zone.Exile), targets = listOf(slot("permanent", or(enchantment, and(tapped, artifact), and(tapped, creature))))),
        loyalty(-8,
            search(or(artifact, creature)),
            move(bound("found"), Zone.Battlefield, postBind = "put found"),
            shuffle,
            doing(Effect.ApplyMechanics(listOf(has(Keyword.Haste)), Affected.Objects(bound("put found")), Duration.Indefinitely)),
            delayed(nextEndStep, move(arcanum.api.Objects.Where(bound("put found"), arcanum.api.ObjectFilter.InZone(Zone.Battlefield)), Zone.Hand)) /* CR 603.7c: the permanent, there */),
    )

    // CR 115.10, 603.2c: each such Wolf or Werewolf the spell targets, this one too, whoever casts it
    @Test
    fun duskfurPartisan() = card(
        name = "Duskfur Partisan",
        cost = "{2}{G}",
        type = "Creature — Wolf Warrior",
        pt = "2/2",
        text = """
            Trample
            Whenever a Wolf or Werewolf you control becomes the target of an instant or sorcery spell, create a 2/2 green Wolf creature token.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(on(EventPattern.BecomesTarget(and(or(sub("Wolf"), sub("Werewolf")), you), by = and(or(instant, sorcery), spellFilter))),
            create(creatureToken("Wolf", listOf(Color.Green), 2, 2))),
    )
}
