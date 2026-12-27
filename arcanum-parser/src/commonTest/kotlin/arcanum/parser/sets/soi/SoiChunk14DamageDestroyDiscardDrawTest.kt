package arcanum.parser.sets.soi

import arcanum.api.Choice
import arcanum.api.CardType
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Shadows over Innistrad chunk 14: damage (CR 120), delayed triggers (CR 603.7), destruction in combat, and drawing and discarding,
 * also as something a player may do (CR 118.12). The test cards are invented (D15).
 */
class SoiChunk14DamageDestroyDiscardDrawTest {
    private val self = ObjectFilter.Is(Objects.Self)
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val blocking = ObjectFilter.HasStatus(Status.Blocking)
    private val skulkText = "Skulk (This creature can't be blocked by creatures with greater power.)"
    private val upkeep: Trigger = stepBegins(TurnStep.Upkeep, PlayerFilter.You)

    // CR 115.6
    @Test
    fun pairedBolts() = card(
        name = "Paired Bolts",
        cost = "{R}",
        type = "Instant",
        text = "Paired Bolts deals 1 damage to each of up to two target creatures.",
    ) parsesTo abilities(
        spell(damage(1, toObjects(target("creatures"))), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
    )

    // CR 113.7a, 608.2h: the sacrificed artifact is the source
    @Test
    fun primedContrivance() = card(
        name = "Primed Contrivance",
        cost = "{1}",
        type = "Artifact",
        text = "{3}, {T}, Sacrifice this artifact: It deals 2 damage to any target.",
    ) parsesTo abilities(
        activated(cost(mana("{3}"), tap, sacrificeSelf), damage(2, toAny), targets = listOf(anyTarget)),
    )

    // CR 113.6m, 707.10, 707.10c
    @Test
    fun wraithflash() = card(
        name = "Wraithflash",
        cost = "{2}{R}",
        type = "Instant",
        text = """
            Wraithflash deals 2 damage to any target.
            {2}{U}, Exile this card from your graveyard: Copy target instant or sorcery spell you control. You may choose new targets for the copy.
        """,
    ) parsesTo abilities(
        spell(damage(2, toAny), targets = listOf(anyTarget)),
        activated(cost(mana("{2}{U}"), CostPart.Exile(CostObjects.Self, from = Zone.Graveyard)),
            doing(Effect.CopySpell(target("spell"), Players.You, newTargets = true)),
            targets = listOf(slot("spell", and(or(instant, sorcery), spellFilter, you)))),
    )

    // CR 118.12: one cost of two parts; audit false alarm: a Step.Pay that isn't mandatory is always the payer's choice
    @Test
    fun wolfOfCinderPass() = card(
        name = "Wolf of Cinder Pass",
        cost = "{3}{R}{R}",
        type = "Creature — Elemental Wolf",
        pt = "5/5",
        text = "Whenever this creature attacks, you may pay {1}{R} and discard a card. If you do, this creature deals damage to target creature or planeswalker equal to the discarded card's mana value.",
    ) parsesTo abilities(
        triggered(attacksSelf,
            Step.Pay(cost(mana("{1}{R}"), CostPart.Discard(CostObjects.Choose(cardFilter, count = n(1)), preBind = "discarded")),
                payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"),
                damage(Value.Of(NumericProperty.ManaValue, Objects.Bound("discarded"), Combine.Single), toObjects(target("permanent")))),
            targets = listOf(slot("permanent", or(creature, planeswalker)))),
    )

    // CR 603.4, 603.7, 113.6: "your graveyard" twice, whoever controls the creature that entered from it; the caster is you in the second
    @Test
    fun stitchedRevenantHeap() = card(
        name = "Stitched Revenant Heap",
        cost = "{1}{U}{B}",
        type = "Creature — Zombie",
        pt = "3/3",
        text = "Whenever a creature enters, if it entered from your graveyard or you cast it from your graveyard, return this card from your graveyard to the battlefield tapped at the beginning of the next end step.",
    ) parsesTo abilities(
        triggered(enters(creature),
            Step.Bind(Objects.EventObject(EventRole.After), "event object"),
            delayed(nextEndStep, move(Objects.Self, Zone.Battlefield, tapped = true, postBind = "returned")),
            interveningIf = Condition.Or(listOf(
                Condition.ObjectMatches(Objects.EventObject(EventRole.After), and(ObjectFilter.OwnedBy(PlayerFilter.You),
                    ObjectFilter.ThisTurn(EventPattern.ZoneChange(ObjectFilter.Any, from = Zone.Graveyard, to = Zone.Battlefield), role = EventRole.After))),
                Condition.CastFrom(Zone.Graveyard, Objects.EventObject(EventRole.After), by = PlayerFilter.You, owner = PlayerFilter.You),
            )),
            functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 603.7a, 511.2
    @Test
    fun driverlessCoach() = card(
        name = "Driverless Coach",
        cost = "{4}",
        type = "Artifact Creature — Construct",
        pt = "5/6",
        text = """
            Trample
            When this creature attacks or blocks, sacrifice it at end of combat.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(Trigger.On(listOf(EventPattern.Attack(self), EventPattern.Block(self, attacker = ObjectFilter.Any))),
            delayed(stepBegins(TurnStep.EndOfCombat, PlayerFilter.Any), sacrificeIt)),
    )

    // CR 701.8a
    @Test
    fun lancingBeam() = card(
        name = "Lancing Beam",
        cost = "{1}{W}",
        type = "Instant",
        text = "Destroy target attacking or blocking creature with power 3 or less.",
    ) parsesTo abilities(
        spell(destroy(target("creature")),
            targets = listOf(slot("creature", and(or(attacking, blocking), creature, power(arcanum.api.Comparison.AtMost, 3))))),
    )

    // CR 701.8a, 119.3
    @Test
    fun argentVerdict() = card(
        name = "Argent Verdict",
        cost = "{3}{W}",
        type = "Instant",
        text = "Destroy target attacking creature. You gain 3 life.",
    ) parsesTo abilities(
        spell(destroy(target("creature")), gainLife(3), targets = listOf(slot("creature", and(attacking, creature)))),
    )

    // CR 701.9a, 608.2c: audit false alarm: the cards named are discarded, all of them (Effect.Discard.objects)
    @Test
    fun discardedExperiment() = card(
        name = "Discarded Experiment",
        cost = "{3}{U}",
        type = "Creature — Zombie Horror",
        pt = "3/3",
        text = """
            $skulkText
            At the beginning of your upkeep, you may discard all the cards in your hand. If you do, draw that many cards.
        """,
    ) parsesTo abilities(
        Keyword.Skulk,
        triggered(upkeep, Step.May(listOf(
            doing(Effect.Discard(Players.You, n(1), ObjectFilter.Any,
                objects = Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.You)))), postBind = "discarded")),
            doing(Effect.Draw(Players.You, Value.Count(Objects.Bound("discarded")))),
        ), player = Players.You)),
    )

    // CR 603.6a, 701.9b
    @Test
    fun pallidRiderOfHollowmere() = card(
        name = "Pallid Rider of Hollowmere",
        cost = "{1}{B}",
        type = "Creature — Spirit",
        pt = "3/3",
        text = """
            $skulkText
            When this creature enters, discard a card.
        """,
    ) parsesTo abilities(
        Keyword.Skulk,
        triggered(entersSelf, discard(1)),
    )

    // CR 603.6c, 701.9b
    @Test
    fun putridHeartGhoul() = card(
        name = "Putrid-Heart Ghoul",
        cost = "{3}{B}",
        type = "Creature — Zombie",
        pt = "2/4",
        text = "When this creature dies, target player discards a card.",
    ) parsesTo abilities(
        triggered(diesSelf, discard(1, Players.Target("player")), targets = listOf(targetPlayer)),
    )

    // CR 603.4, 118.12: audit false alarm: a Step.Pay that isn't mandatory is always the payer's choice
    @Test
    fun wickbearerOfSelmoor() = card(
        name = "Wickbearer of Selmoor",
        cost = "{4}{U}",
        type = "Creature — Zombie Horror",
        pt = "3/5",
        text = "When this creature enters, if you control another Zombie, you may draw a card. If you do, discard a card.",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Pay(steps = listOf(draw(1)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), discard(1)),
            interveningIf = Condition.Exists(and(another, sub("Zombie"), you), atLeast = 1)),
    )

    // CR 602.1a, 702.10c
    @Test
    fun ravingOracle() = card(
        name = "Raving Oracle",
        cost = "{3}{R}",
        type = "Creature — Human Shaman",
        pt = "2/2",
        text = """
            Haste
            {T}, Discard a card: Draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        activated(cost(tap, discardACard), draw(1)),
    )

    // CR 608.2c, 608.2d: the lands aren't targets, and are chosen after the draw
    @Test
    fun scourTheArchives() = card(
        name = "Scour the Archives",
        cost = "{3}{U}{U}",
        type = "Sorcery",
        text = "Draw three cards, untap up to two lands, then discard a card.",
    ) parsesTo abilities(
        spell(
            draw(3),
            Step.Choose(Choice.Objects(land, min = n(0), max = n(2)), bind = "untapped", chooser = Players.You),
            untapIt(Objects.Bound("untapped")),
            discard(1),
        ),
    )

    // CR 608.2c: the same player draws and discards
    @Test
    fun rashScholar() = card(
        name = "Rash Scholar",
        cost = "{2}{U}",
        type = "Creature — Human Wizard",
        pt = "2/1",
        text = "{T}: Target player draws a card, then discards a card.",
    ) parsesTo abilities(
        activated(cost(tap), draw(1, Players.Target("player")), discard(1, Players.Target("player")), targets = listOf(targetPlayer)),
    )
}
