package arcanum.parser.sets.ogw

import arcanum.api.ActivationRules
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Timing
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/*
 * OGW chunk 03: the second half of the devoid cards (CR 702.114): abilities that cost {C} (CR 107.4c), once each turn (CR 602.5b), and cards
 * that look for colourless spells and creatures (CR 105.2c).
 */
class OgwChunk03DevoidTest {
    private val opponent = Players.Target("opponent")
    /** "Activate only once each turn." (CR 602.5b) */
    private val onceEachTurn = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You, perTurn = 1)
    /** "Target opponent exiles [count] cards from their hand": they choose them (CR 701.13a). */
    private fun opponentExilesFromHand(count: Int): Array<Step> = arrayOf(
        Step.Choose(Choice.Objects(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(opponent))), n(count), n(count)), bind = "chosen", chooser = opponent),
        move(Objects.Bound("chosen"), Zone.Exile))

    // CR 107.4c, 613.4c
    @Test
    fun havocSower() = card(
        name = "Mayhem Planter",
        cost = "{3}{B}",
        type = "Creature — Eldrazi Drone",
        pt = "3/3",
        text = """
            Devoid (This card has no color.)
            {1}{C}: This creature gets +2/+1 until end of turn. ({C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        devoid,
        activated(manaCost("{1}{C}"), pump(Objects.Self, 2, 1)),
    )

    // CR 113.6m (it works only in the graveyard it exiles the card from), 118.12, 202.3
    @Test
    fun kozileksReturn() = card(
        name = "Butcher's Homecoming",
        cost = "{2}{R}",
        type = "Instant",
        text = """
            Devoid (This card has no color.)
            Butcher's Homecoming deals 2 damage to each creature.
            Whenever you cast an Eldrazi creature spell with mana value 7 or greater, you may exile this card from your graveyard. If you do, this card deals 5 damage to each creature.
        """,
    ) parsesTo abilities(
        devoid,
        spell(damage(2, toObjects(Objects.Each(creature)))),
        triggered(youCast(and(sub("Eldrazi"), creature, manaValue(Comparison.AtLeast, 7))),
            Step.Pay(cost(CostPart.Exile(CostObjects.Self, from = Zone.Graveyard)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), damage(5, toObjects(Objects.Each(creature)))),
            functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 107.4c, 702.111b
    @Test
    fun kozileksShrieker() = card(
        name = "Wailing Butcherspawn",
        cost = "{2}{B}",
        type = "Creature — Eldrazi Drone",
        pt = "3/2",
        text = """
            Devoid (This card has no color.)
            {C}: This creature gets +1/+0 and gains menace until end of turn. (It can't be blocked except by two or more creatures. {C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        devoid,
        activated(manaCost("{C}"), pump(Objects.Self, 1, 0, has(Keyword.Menace))),
    )

    // CR 119.4, 602.5b, 605.1a
    @Test
    fun kozileksTranslator() = card(
        name = "Butcher's Interpreter",
        cost = "{4}{B}",
        type = "Creature — Eldrazi Drone",
        pt = "3/5",
        text = """
            Devoid (This card has no color.)
            Pay 1 life: Add {C}. Activate only once each turn. ({C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        devoid,
        activated(cost(CostPart.PayLife(n(1))), addMana("{C}"), rules = onceEachTurn),
    )

    // CR 107.4c, 613.4c
    @Test
    fun mawOfKozilek() = card(
        name = "Maw of the Butcher",
        cost = "{3}{R}",
        type = "Creature — Eldrazi Drone",
        pt = "2/5",
        text = """
            Devoid (This card has no color.)
            {C}: This creature gets +2/-2 until end of turn. ({C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        devoid,
        activated(manaCost("{C}"), pump(Objects.Self, 2, -2)),
    )

    // CR 509.1b, 602.5d, 701.13a (the opponent chooses the card)
    @Test
    fun mindmelter() = card(
        name = "Thoughtmelter",
        cost = "{1}{U}{B}",
        type = "Creature — Eldrazi Drone",
        pt = "2/2",
        text = """
            Devoid (This card has no color.)
            This creature can't be blocked.
            {3}{C}: Target opponent exiles a card from their hand. Activate only as a sorcery. ({C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        devoid,
        static(Mechanic.CantBeBlocked),
        activated(manaCost("{3}{C}"), *opponentExilesFromHand(1), targets = listOf(targetOpponent), rules = asSorcery),
    )

    // CR 701.13a
    @Test
    fun oblivionStrike() = card(
        name = "Nullity Strike",
        cost = "{3}{B}",
        type = "Sorcery",
        text = """
            Devoid (This card has no color.)
            Exile target creature.
        """,
    ) parsesTo abilities(
        devoid,
        spell(move(target("creature"), Zone.Exile), targets = listOf(slot("creature", creature))),
    )

    // CR 107.4c, 121.1
    @Test
    fun prophetOfDistortion() = card(
        name = "Seer of Warping",
        cost = "{U}",
        type = "Creature — Eldrazi Drone",
        pt = "1/2",
        text = """
            Devoid (This card has no color.)
            {3}{C}: Draw a card. ({C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        devoid,
        activated(manaCost("{3}{C}"), draw(1)),
    )

    // CR 115.4
    @Test
    fun realityHemorrhage() = card(
        name = "Actuality Rupture",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            Devoid (This card has no color.)
            Actuality Rupture deals 2 damage to any target.
        """,
    ) parsesTo abilities(
        devoid,
        spell(damage(2, toAny), targets = listOf(anyTarget)),
    )

    // CR 503.1a, 608.2c: no intervening "if": it always triggers and looks as it resolves
    @Test
    fun reaverDrone() = card(
        name = "Plunderer Drone",
        cost = "{B}",
        type = "Creature — Eldrazi Drone",
        pt = "2/1",
        text = """
            Devoid (This card has no color.)
            At the beginning of your upkeep, you lose 1 life unless you control another colorless creature.
        """,
    ) parsesTo abilities(
        devoid,
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            ifThen(Condition.Not(Condition.Exists(and(another, colorless, creature, you), atLeast = 1)), loseLife(1))),
    )

    // CR 603.6a, 111.4
    @Test
    fun scionSummoner() = card(
        name = "Offspring Summoner",
        cost = "{2}{G}",
        type = "Creature — Eldrazi Drone",
        pt = "2/2",
        text = """
            Devoid (This card has no color.)
            When this creature enters, create a 1/1 colorless Eldrazi Scion creature token. It has "Sacrifice this token: Add {C}." ({C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        devoid,
        triggered(entersSelf, create(eldraziScion)),
    )

    // CR 700.4, 111.4
    @Test
    fun sifterOfSkulls() = card(
        name = "Sorter of Skulls",
        cost = "{3}{B}",
        type = "Creature — Eldrazi",
        pt = "4/3",
        text = """
            Devoid (This card has no color.)
            Whenever another nontoken creature you control dies, create a 1/1 colorless Eldrazi Scion creature token. It has "Sacrifice this token: Add {C}." ({C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        devoid,
        triggered(dies(and(another, not(token), creature, you)), create(eldraziScion)),
    )

    // CR 105.2c, 603.2
    @Test
    fun skyScourer() = card(
        name = "Cloud Scourer",
        cost = "{1}{B}",
        type = "Creature — Eldrazi Drone",
        pt = "1/2",
        text = """
            Devoid (This card has no color.)
            Flying
            Whenever you cast a colorless spell, this creature gets +1/+0 until end of turn.
        """,
    ) parsesTo abilities(
        devoid,
        Keyword.Flying,
        triggered(youCast(and(colorless, spellFilter)), pump(Objects.Self, 1, 0)),
    )

    // CR 107.4c, 702.2b
    @Test
    fun slaughterDrone() = card(
        name = "Carnage Drone",
        cost = "{1}{B}",
        type = "Creature — Eldrazi Drone",
        pt = "2/2",
        text = """
            Devoid (This card has no color.)
            {C}: This creature gains deathtouch until end of turn. (Any amount of damage it deals to a creature is enough to destroy it. {C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        devoid,
        activated(manaCost("{C}"), gains(Objects.Self, Keyword.Deathtouch)),
    )

    // CR 509.1b, 608.2c
    @Test
    fun slipThroughSpace() = card(
        name = "Slide Through the Void",
        cost = "{U}",
        type = "Sorcery",
        text = """
            Devoid (This card has no color.)
            Target creature can't be blocked this turn.
            Draw a card.
        """,
    ) parsesTo abilities(
        devoid,
        spell(untilEndOfTurn(target("creature"), Mechanic.CantBeBlocked), draw(1), targets = listOf(slot("creature", creature))),
    )

    // CR 107.4c, 602.5b
    @Test
    fun stalkingDrone() = card(
        name = "Prowling Drone",
        cost = "{1}{G}",
        type = "Creature — Eldrazi Drone",
        pt = "2/2",
        text = """
            Devoid (This card has no color.)
            {C}: This creature gets +1/+2 until end of turn. Activate only once each turn. ({C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        devoid,
        activated(manaCost("{C}"), pump(Objects.Self, 1, 2), rules = onceEachTurn),
    )

    // CR 608.2c ("it" is the target), 701.19a
    @Test
    fun unnaturalEndurance() = card(
        name = "Unearthly Stamina",
        cost = "{B}",
        type = "Instant",
        text = """
            Devoid (This card has no color.)
            Target creature gets +2/+0 until end of turn. Regenerate it.
        """,
    ) parsesTo abilities(
        devoid,
        spell(pump(target("creature"), 2, 0), doing(Effect.Action(KeywordAction.Regenerate(target("creature")))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 702.8a, 702.11b, 115.1
    @Test
    fun voidGrafter() = card(
        name = "Hollow Grafter",
        cost = "{1}{G}{U}",
        type = "Creature — Eldrazi Drone",
        pt = "2/4",
        text = """
            Devoid (This card has no color.)
            Flash (You may cast this spell any time you could cast an instant.)
            When this creature enters, another target creature you control gains hexproof until end of turn.
        """,
    ) parsesTo abilities(
        devoid,
        Keyword.Flash,
        triggered(entersSelf, gains(target("creature"), Keyword.Hexproof), targets = listOf(slot("creature", and(another, creatureYouControl)))),
    )

    // CR 701.6a, 614.6
    @Test
    fun voidShatter() = card(
        name = "Hollow Shatter",
        cost = "{1}{U}{U}",
        type = "Instant",
        text = """
            Devoid (This card has no color.)
            Counter target spell. If that spell is countered this way, exile it instead of putting it into its owner's graveyard.
        """,
    ) parsesTo abilities(
        devoid,
        spell(doing(Effect.Counter(target("spell"))),
            targets = listOf(slot("spell", spellFilter)),
            replacements = listOf(Mechanic.Replacement(
                event = EventPattern.ZoneChange(ObjectFilter.Is(target("spell")), from = Zone.Stack, to = Zone.Graveyard),
                modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile)))))),
    )

    // CR 701.13a, 119.3
    @Test
    fun witnessTheEnd() = card(
        name = "Behold the Finish",
        cost = "{3}{B}",
        type = "Sorcery",
        text = """
            Devoid (This card has no color.)
            Target opponent exiles two cards from their hand and loses 2 life.
        """,
    ) parsesTo abilities(
        devoid,
        spell(*opponentExilesFromHand(2), loseLife(2, opponent), targets = listOf(targetOpponent)),
    )

    // CR 601.2i, 603.3, 113.6m (the ability works in the graveyard it returns the card from)
    @Test
    fun worldBreaker() = card(
        name = "Continent Breaker",
        cost = "{6}{G}",
        type = "Creature — Eldrazi",
        pt = "5/7",
        text = """
            Devoid (This card has no color.)
            When you cast this spell, exile target artifact, enchantment, or land.
            Reach
            {2}{C}, Sacrifice a land: Return this card from your graveyard to your hand. ({C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        devoid,
        triggered(youCastThis, move(target("permanent"), Zone.Exile), targets = listOf(slot("permanent", or(artifact, enchantment, land)))),
        Keyword.Reach,
        activated(cost(mana("{2}{C}"), sacrificeA(land)), move(Objects.Self, Zone.Hand), functionsIn = listOf(Zone.Graveyard)),
    )
}
