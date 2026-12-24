package arcanum.parser.sets.mid

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import kotlin.test.Test

/** MID chunk 04: Disturb (CR 702.146) on transforming double-faced cards. Invented names, the real cards' oracle text. */
class MidChunk04DisturbTest {
    private val disturbLine = "(You may cast this card from your graveyard transformed for its disturb cost.)"

    // CR 702.146b, 614.1a: a disturb back face's "If [this] would be put into a graveyard from anywhere, exile it instead."
    private val exileInstead = Ability.Static(
        listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Graveyard),
            modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))),
        Affected.Objects(Objects.Self),
        functionsIn = listOf(Zone.Battlefield, Zone.Hand, Zone.Library, Zone.Exile, Zone.Stack, Zone.Command),
    )

    private val creatureYouDontControl = and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))

    /** "Counter target spell unless its controller pays [cost]" (CR 118.12a). */
    private fun unlessPays(cost: String): Array<Step> = arrayOf(
        Step.Pay(Cost.mana(ManaCost.parse(cost)!!), payer = Players.ControllerOf(target("spell")), bind = "paid"),
        Step.If(Condition.Not(Condition.Did("paid")), then = listOf(doing(Effect.Counter(target("spell"))))),
    )

    private fun exileText(name: String) = "If $name would be put into a graveyard from anywhere, exile it instead."

    /** A creature front face (text lines, then the disturb line) and its spirit back face (text lines, then the exile line). */
    private fun disturbCard(frontName: String, cost: String, frontType: String, frontPt: String, frontText: String,
                            frontAbilities: List<Ability>, disturb: String,
                            backName: String, backType: String, backPt: String, color: String, backText: String,
                            backAbilities: List<Ability>) = cardFaces(Layout.Transform,
        card(
            name = frontName, cost = cost, type = frontType, pt = frontPt,
            text = frontText + (if (frontText.isEmpty()) "" else "\n") + "Disturb $disturb $disturbLine",
        ) to abilities(*frontAbilities.toTypedArray(), Keyword.Disturb(manaCost(disturb))),
        card(
            name = backName, cost = null, type = backType, pt = backPt, colorIndicator = color,
            text = backText + (if (backText.isEmpty()) "" else "\n") + exileText(backName),
        ) to abilities(*backAbilities.toTypedArray(), exileInstead),
    )

    // CR 702.146a, 712: Dennick: lifelink; no card in a graveyard can be targeted by anyone (CR 115.1, 400.7); investigate once a turn
    @Test
    fun dennickPiousApprentice() = disturbCard(
        "Dorian, Humble Squire", "{W}{U}", "Legendary Creature — Human Soldier", "2/3",
        """
            Lifelink
            Cards in graveyards can't be the targets of spells or abilities.
        """.trimIndent(),
        listOf(Keyword.Lifelink,
            static(Mechanic.CantBeTargeted(by = ObjectFilter.Any), affects = Objects.Each(and(cardFilter, inZone(Zone.Graveyard))))),
        "{2}{W}{U}",
        "Dorian, Restless Squire", "Legendary Creature — Spirit Soldier", "3/2", "WU",
        """
            Flying
            Whenever one or more creature cards are put into graveyards from anywhere, investigate. This ability triggers only once each turn.
        """.trimIndent(),
        listOf(Keyword.Flying,
            triggered(Trigger.On(EventPattern.ZoneChange(and(creature, cardFilter), to = Zone.Graveyard), oneOrMore = true),
                doing(Effect.Action(KeywordAction.Investigate(count = Value.Fixed(1)))), perTurn = 1)),
    )

    // CR 702.146a, 712
    @Test
    fun baithookAngler() = disturbCard(
        "Hookline Fisher", "{1}{U}", "Creature — Human Peasant", "2/1", "", emptyList(), "{1}{U}",
        "Hookline Drifter", "Creature — Spirit", "1/2", "U", "Flying", listOf(Keyword.Flying),
    )

    @Test
    fun belovedBeggar() = disturbCard(
        "Cherished Pauper", "{1}{W}", "Creature — Human Peasant", "0/4", "", emptyList(), "{4}{W}{W}",
        "Gracious Soul", "Creature — Spirit", "4/4", "W", "Flying, vigilance", listOf(Keyword.Flying, Keyword.Vigilance),
    )

    // CR 702.21 (ward), 613.1f: the back face gives every creature you control ward {1}
    @Test
    fun chaplainOfAlms() = disturbCard(
        "Chaplain of Gifts", "{W}", "Creature — Human Cleric", "1/1",
        """
            First strike
            Ward {1} (Whenever this creature becomes the target of a spell or ability an opponent controls, counter it unless that player pays {1}.)
        """.trimIndent(),
        listOf(Keyword.FirstStrike, Keyword.Ward(cost(mana("{1}")))), "{3}{W}",
        "Chapel Guardian", "Creature — Spirit Cleric", "2/1", "W",
        """
            Flying, first strike
            Each creature you control has ward {1}. (Whenever it becomes the target of a spell or ability an opponent controls, counter it unless that player pays {1}.)
        """.trimIndent(),
        listOf(Keyword.Flying, Keyword.FirstStrike,
            static(has(Keyword.Ward(cost(mana("{1}")))), affects = Objects.Each(and(creature, you)))),
    )

    // CR 120.1 (dealt damage this turn), 701.8a (destroy)
    @Test
    fun covertCutpurse() = disturbCard(
        "Secret Pickpocket", "{2}{B}", "Creature — Human Rogue", "2/1",
        "When this creature enters, destroy target creature you don't control that was dealt damage this turn.",
        listOf(triggered(entersSelf, destroy(target("creature")), targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)),
            ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Any, RecipientFilter()), role = EventRole.Object)))))),
        "{4}{B}",
        "Secret Phantom", "Creature — Spirit Rogue", "2/2", "B", "Flying, deathtouch", listOf(Keyword.Flying, Keyword.Deathtouch),
    )

    // CR 701.17a (mill), 701.24 (shuffle), 603.6c/700.4 (dies)
    @Test
    fun covetousCastaway() = disturbCard(
        "Grasping Outcast", "{1}{U}", "Creature — Human", "1/3",
        "When this creature dies, mill three cards. (Put the top three cards of your library into your graveyard.)",
        listOf(triggered(diesSelf, mill(3))), "{3}{U}{U}",
        "Spectral Chastiser", "Creature — Spirit", "3/4", "U",
        """
            Flying
            When this creature enters, you may shuffle up to three target cards from your graveyard into your library.
        """.trimIndent(),
        listOf(Keyword.Flying,
            triggered(entersSelf,
                Step.May(listOf(
                    doing(Effect.Move(Objects.Target("cards"), Destination(Zone.Library))),
                    doing(Effect.Shuffle(Players.You)),
                ), player = Players.You),
                targets = listOf(slot("cards", and(cardFilter, inYourGraveyard()), min = 0, max = 3)))),
    )

    // CR 702.146a, 601.2 (a spell cast from the graveyard), 701.17a (mill)
    @Test
    fun devotedGrafkeeper() = disturbCard(
        "Faithful Gravetender", "{W}{U}", "Creature — Human Peasant", "2/1",
        """
            When this creature enters, mill two cards.
            Whenever you cast a spell from your graveyard, tap target creature you don't control.
        """.trimIndent(),
        listOf(triggered(entersSelf, mill(2)),
            triggered(Trigger.On(EventPattern.Cast(ObjectFilter.OwnedBy(PlayerFilter.You), by = PlayerFilter.You, from = Zone.Graveyard)),
                Step.Do(Effect.Tap(target("creature"))), targets = listOf(slot("creature", creatureYouDontControl)))),
        "{1}{W}{U}",
        "Departed Gravekeeper", "Creature — Spirit", "3/1", "WU",
        """
            Flying
            This creature can block only creatures with flying.
        """.trimIndent(),
        listOf(Keyword.Flying, static(Mechanic.CanBlockOnly(and(creature, ObjectFilter.HasKeyword(Keyword.Flying)))),),
    )

    @Test
    fun galedrifter() = disturbCard(
        "Skydrifter", "{3}{U}", "Creature — Hippogriff", "3/2", "Flying", listOf(Keyword.Flying), "{4}{U}",
        "Windrifter", "Creature — Hippogriff Spirit", "2/2", "U", "Flying", listOf(Keyword.Flying),
    )

    // CR 702.146a, 603.2 (another creature entering), 603.10a (leaving the battlefield looks back), 119.1
    @Test
    fun lunarchVeteran() = disturbCard(
        "Sunward Veteran", "{W}", "Creature — Human Cleric", "1/1",
        "Whenever another creature you control enters, you gain 1 life.",
        listOf(triggered(enters(and(another, creature, you)), gainLife(1))), "{1}{W}",
        "Radiant Phantom", "Creature — Spirit Cleric", "1/1", "W",
        """
            Flying
            Whenever another creature you control leaves the battlefield, you gain 1 life.
        """.trimIndent(),
        listOf(Keyword.Flying,
            triggered(on(EventPattern.ZoneChange(and(another, creature, you), from = Zone.Battlefield)), gainLife(1))),
    )

    // CR 701.6 (counter unless its controller pays), 101.2/701.5 (can't be countered)
    @Test
    fun malevolentHermit() = disturbCard(
        "Spiteful Recluse", "{1}{U}", "Creature — Human Wizard", "2/1",
        "{U}, Sacrifice this creature: Counter target noncreature spell unless its controller pays {3}.",
        listOf(activated(cost(mana("{U}"), sacrificeSelf), *unlessPays("{3}"),
            targets = listOf(slot("spell", and(ObjectFilter.Not(creature), spellFilter))))), "{2}{U}",
        "Gracious Geist", "Creature — Spirit Wizard", "2/2", "U",
        """
            Flying
            Noncreature spells you control can't be countered.
        """.trimIndent(),
        listOf(Keyword.Flying,
            static(Mechanic.CantBeCountered, affects = Objects.Each(and(ObjectFilter.Not(creature), spellFilter, you)))),
    )

    @Test
    fun mourningPatrol() = disturbCard(
        "Dawn Patrol", "{2}{W}", "Creature — Human Soldier", "2/3", "Vigilance", listOf(Keyword.Vigilance), "{3}{W}",
        "Dusk Apparition", "Creature — Spirit Soldier", "2/1", "W", "Flying, vigilance", listOf(Keyword.Flying, Keyword.Vigilance),
    )

    // CR 702.146a, 701.9 (discard): loot on entering, and on attacking
    @Test
    fun overwhelmedArchivist() = disturbCard(
        "Swamped Librarian", "{2}{U}", "Creature — Human Wizard", "3/2",
        "When this creature enters, draw a card, then discard a card.",
        listOf(triggered(entersSelf, draw(1), discard(1))), "{3}{U}",
        "Library Shade", "Creature — Spirit Wizard", "2/1", "U",
        """
            Flying
            Whenever this creature attacks, draw a card, then discard a card.
        """.trimIndent(),
        listOf(Keyword.Flying, triggered(attacksSelf, draw(1), discard(1))),
    )
}
