package arcanum.parser.sets.stx

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

class StxChunk11MoveTest {
    private fun cardsIn(zone: Zone) = Objects.Each(and(inZone(zone), ObjectFilter.OwnedBy(PlayerFilter.You)))
    private val ownGraveyardCard = and(permanentCard, inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You))

    // CR 400.3 (a permanent returns to its owner's hand), 608.2b
    @Test
    fun aetherHelix() = card(
        name = "Twin Recall Spiral", cost = "{3}{G}{U}", type = "Sorcery",
        text = "Return target permanent to its owner's hand. Return target permanent card from your graveyard to your hand.",
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Hand), move(target("card"), Zone.Hand),
            targets = listOf(slot("permanent", permanentFilter), slot("card", ownGraveyardCard))),
    )

    // CR 401.4 (put on top of the library), up to one target
    @Test
    fun biblioplexAssistant() = card(
        name = "Stacks Gargoyle", cost = "{4}", type = "Artifact Creature — Gargoyle", pt = "2/1",
        text = """
            Flying
            When this creature enters, put up to one target instant or sorcery card from your graveyard on top of your library.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, move(target("card"), Zone.Library, position = 0),
            targets = listOf(slot("card", inYourGraveyard(or(instant, sorcery)), min = 0))),
    )

    // CR 701.13 (exile), 302.6 / 506.3 (tapped status)
    @Test
    fun expel() = card(
        name = "Cast Aside", cost = "{2}{W}", type = "Instant",
        text = "Exile target tapped creature.",
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Exile), targets = listOf(slot("creature", and(tapped, creature)))),
    )

    // CR 400.3, 701.13: exchange hand and graveyard, then exile the spell itself (CR 608.2n)
    @Test
    fun harnessInfinity() = card(
        name = "Swap of Fates", cost = "{1}{B}{B}{B}{G}{G}{G}", type = "Instant",
        text = """
            Exchange your hand and graveyard.
            Exile Swap of Fates.
        """,
    ) parsesTo abilities(
        // cr 65, CR 701.12d: both zones' cards move at once
        spell(Step.Simultaneously(listOf(move(cardsIn(Zone.Hand), Zone.Graveyard), move(cardsIn(Zone.Graveyard), Zone.Hand))),
            move(Objects.Self, Zone.Exile)),
    )

    // CR 608.2h (the controller as it last existed before the exile)
    @Test
    fun introductionToAnnihilation() = card(
        name = "Lecture of Erasure", cost = "{5}", type = "Sorcery — Lesson",
        text = "Exile target nonland permanent. Its controller draws a card.",
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Exile), Step.Do(Effect.Draw(Players.ControllerOf(target("permanent")), n(1))),
            targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
    )

    // CR 603.2, 400.3: return a creature card with mana value 3 or less
    @Test
    fun pillardropRescuer() = card(
        name = "Cairn Rescuer", cost = "{4}{W}", type = "Creature — Spirit Cleric", pt = "2/2",
        text = """
            Flying
            When this creature enters, return target creature card with mana value 3 or less from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(creature, manaValue(Comparison.AtMost, 3))))),
    )

    // CR 602.5d / 117.7: tap and sacrifice cost, sorcery timing
    @Test
    fun pillardropWarden() = card(
        name = "Cairn Warden", cost = "{3}{R}", type = "Creature — Spirit Dwarf", pt = "1/5",
        text = """
            Reach
            {2}, {T}, Sacrifice this creature: Return target instant or sorcery card from your graveyard to your hand. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        activated(cost(mana("{2}"), tap, CostPart.Sacrifice(CostObjects.Self)), move(target("card"), Zone.Hand),
            targets = listOf(slot("card", inYourGraveyard(or(instant, sorcery)))), rules = asSorcery),
    )

    // CR 700.2d (choose two), 701.20 (shuffle into library), 701.5 (counter a spell)
    @Test
    fun quandrixCommand() = card(
        name = "Verdant Tide Edict", cost = "{1}{G}{U}", type = "Instant",
        text = """
            Choose two —
            • Return target creature or planeswalker to its owner's hand.
            • Counter target artifact or enchantment spell.
            • Put two +1/+1 counters on target creature.
            • Target player shuffles up to three target cards from their graveyard into their library.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = Modes(listOf(
            Mode(Instructions(targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker)))), steps = listOf(move(target("permanent"), Zone.Hand)))),
            Mode(Instructions(targets = listOf(slot("spell", and(or(artifact, enchantment), spellFilter))), steps = listOf(doing(Effect.Counter(objects = target("spell")))))),
            Mode(Instructions(targets = listOf(slot("creature", creature)), steps = listOf(counters(target("creature"), 2)))),
            Mode(Instructions(
                targets = listOf(TargetSlot("player", TargetKind.Players(PlayerFilter.Any), min = n(1), max = n(1)), slot("cards", and(cardFilter, inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player")))), min = 0, max = 3)),
                steps = listOf(move(target("cards"), Zone.Library), doing(Effect.Shuffle(Players.Target("player")))))),
        ), min = 2, max = 2, chooser = Players.You))),
    )

    // CR 400.3, 115.1: up to one target of each card type
    @Test
    fun reconstructHistory() = card(
        name = "Rebuilt Chronicle", cost = "{2}{R}{W}", type = "Sorcery",
        text = """
            Return up to one target artifact card, up to one target enchantment card, up to one target instant card, up to one target sorcery card, and up to one target planeswalker card from your graveyard to your hand.
            Exile Rebuilt Chronicle.
        """,
    ) parsesTo abilities(
        spell(
            move(Objects.Union(listOf(target("artifact card"), target("enchantment card"), target("instant card"), target("sorcery card"), target("planeswalker card"))), Zone.Hand),
            move(Objects.Self, Zone.Exile),
            targets = listOf("artifact" to artifact, "enchantment" to enchantment, "instant" to instant, "sorcery" to sorcery,
                "planeswalker" to ObjectFilter.Type(CardType.Planeswalker)).map { (name, filter) -> slot("$name card", inYourGraveyard(filter), min = 0) }),
    )

    // CR 608.2h: its controller as it last existed
    @Test
    fun reduceToMemory() = card(
        name = "Recitation of Ashes", cost = "{1}{W}{W}", type = "Sorcery — Lesson",
        text = "Exile target nonland permanent. Its controller creates a 3/2 red and white Spirit creature token.",
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Exile),
            Step.Do(Effect.CreateToken(creatureToken("Spirit", listOf(Color.Red, Color.White), 3, 2), n(1), Players.ControllerOf(target("permanent")))),
            targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
    )

    // CR 608.2h
    @Test
    fun resculpt() = card(
        name = "Reshape Matter", cost = "{1}{U}", type = "Instant",
        text = "Exile target artifact or creature. Its controller creates a 4/4 blue and red Elemental creature token.",
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Exile),
            Step.Do(Effect.CreateToken(creatureToken("Elemental", listOf(Color.Blue, Color.Red), 4, 4), n(1), Players.ControllerOf(target("permanent")))),
            targets = listOf(slot("permanent", or(artifact, creature)))),
    )

    // CR 603.2: a Spirit, instant or sorcery card
    @Test
    fun returnedPastcaller() = card(
        name = "Echo Pastcaller", cost = "{3}{R}{R/W}{W}", type = "Creature — Spirit Cleric", pt = "4/2",
        text = """
            Flying
            When this creature enters, return target Spirit, instant, or sorcery card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(or(sub("Spirit"), instant, sorcery))))),
    )

    // CR 105.2a: monocolored
    @Test
    fun vanishingVerse() = card(
        name = "Fading Stanza", cost = "{W}{B}", type = "Instant",
        text = "Exile target monocolored permanent.",
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Exile), targets = listOf(slot("permanent", and(ObjectFilter.Monocolored, permanentFilter)))),
    )

    // CR 305.1 (put a land onto the battlefield, not played), 107.1b / 614: draw two instead
    @Test
    fun zimone() = card(
        name = "Zim-Quad Prodigy", cost = "{G}{U}", type = "Legendary Creature — Human Wizard", pt = "1/2",
        text = """
            {1}, {T}: You may put a land card from your hand onto the battlefield tapped.
            {4}, {T}: Draw a card. If you control eight or more lands, draw two cards instead.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap), Step.Choose(Choice.Objects(and(land, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield, tapped = true)),
        activated(cost(mana("{4}"), tap), ifThen(Condition.Exists(and(land, you), 8), draw(2), otherwise = listOf(draw(1)))),
    )
}
