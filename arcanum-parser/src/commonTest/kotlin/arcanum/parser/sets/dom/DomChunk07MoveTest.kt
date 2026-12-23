package arcanum.parser.sets.dom

import arcanum.api.Ability
import arcanum.api.AttackTarget
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.parser.OracleParser
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Dominaria chunk 07: move. Returns from a graveyard to hand or the battlefield (CR 400.7), historic cards and permanents (CR 700.6), a
 * shuffle-back with up to three targets (CR 115.6, 701.24), a self-mill trigger (CR 603.6), a legendary sorcery (CR 205.4e), a delayed copy
 * trigger from a Saga chapter (CR 603.7, 707.10) and a sacrifice cost of two creatures (CR 602.2b).
 */
class DomChunk07MoveTest {
    private val sagaReminder = "(As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)"
    private val historic = or(artifact, legendary, sub("Saga"))

    // CR 700.6 (historic), 603.2; CR 115.1 (a target card in your graveyard)
    @Test
    fun daringArchaeologist() = card(
        name = "Bold Relic-Digger",
        cost = "{3}{W}",
        type = "Creature — Human Artificer",
        pt = "3/3",
        text = """
            When this creature enters, you may return target artifact card from your graveyard to your hand.
            Whenever you cast a historic spell, put a +1/+1 counter on this creature. (Artifacts, legendaries, and Sagas are historic.)
        """,
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(move(target("card"), Zone.Hand)), player = Players.You), targets = listOf(slot("card", inYourGraveyard(artifact)))),
        triggered(youCast(historic), counters(Objects.Self)),
    )

    // CR 115.6 (up to three targets), 701.24 (shuffle); CR 603.6, 400.7: a library-to-graveyard trigger of the card itself
    @Test
    fun gaeasBlessing() = card(
        name = "Mother Grove's Grace",
        cost = "{1}{G}",
        type = "Sorcery",
        text = """
            Target player shuffles up to three target cards from their graveyard into their library.
            Draw a card.
            When this card is put into your graveyard from your library, shuffle your graveyard into your library.
        """,
    ) parsesTo abilities(
        spell(move(target("cards"), Zone.Library), doing(Effect.Shuffle(Players.Target("player"))), draw(1),
            targets = listOf(targetPlayer, slot("cards", and(cardFilter, inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player")))),
                min = 0, max = 3))),
        triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Library, to = Zone.Graveyard)),
            move(Objects.Each(ObjectFilter.And(yourGraveyard)), Zone.Library), shuffle),
    )

    // CR 700.6 (a historic permanent), 115.1; "another" excludes this creature (CR 109.1)
    @Test
    fun guardiansOfKoilos() = card(
        name = "Wardens of the Vault-Cradle",
        cost = "{5}",
        type = "Artifact Creature — Construct",
        pt = "4/4",
        text = "When this creature enters, you may return another target historic permanent you control to its owner's hand. (Artifacts, legendaries, and Sagas are historic.)",
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(move(target("permanent"), Zone.Hand)), player = Players.You),
            targets = listOf(slot("permanent", and(another, historic, permanentFilter, you)))),
    )

    // CR 700.6, 603.2; CR 113.6m: a graveyard ability; CR 608.2c: "If you do" reads the payment
    @Test
    fun lingeringPhantom() = card(
        name = "Restless Barrow Shade",
        cost = "{5}{B}",
        type = "Creature — Spirit",
        pt = "5/4",
        text = "Whenever you cast a historic spell, you may pay {B}. If you do, return this card from your graveyard to your hand. (Artifacts, legendaries, and Sagas are historic.)",
    ) parsesTo abilities(
        Ability.Triggered(youCast(historic), Instructions(steps = listOf(Step.Pay(cost(mana("{B}")), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), move(Objects.Self, Zone.Hand)))), functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 110.4a: a permanent card (of a permanent type) in your graveyard
    @Test
    fun naturesSpiral() = card(
        name = "Verdant Recursion Coil",
        cost = "{1}{G}",
        type = "Sorcery",
        text = "Return target permanent card from your graveyard to your hand.",
    ) parsesTo abilities(
        spell(move(target("card"), Zone.Hand), targets = listOf(slot("card", and(permanentCard, inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You))))),
    )

    // CR 205.4e (legendary sorcery: its reminder text only), 110.4a, 400.7
    @Test
    fun primevalsGloriousRebirth() = card(
        name = "Elder Dragons' Grand Return",
        cost = "{5}{W}{B}",
        type = "Legendary Sorcery",
        text = """
            (You may cast a legendary sorcery only if you control a legendary creature or planeswalker.)
            Return all legendary permanent cards from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        spell(move(Objects.Each(and(legendary, permanentCard, inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You))), Zone.Battlefield)),
    )

    // CR 115.1, 400.7 (to its owner's hand)
    @Test
    fun rescue() = card(
        name = "Timely Extraction",
        cost = "{U}",
        type = "Instant",
        text = "Return target permanent you control to its owner's hand.",
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Hand), targets = listOf(slot("permanent", and(permanentFilter, you)))),
    )

    // CR 406.1 (exile); CR 608.2d: "a planeswalker you control" is chosen as the spell resolves, not targeted; CR 122.1
    @Test
    fun settleTheScore() = card(
        name = "Close the Ledger",
        cost = "{2}{B}{B}",
        type = "Sorcery",
        text = "Exile target creature. Put two loyalty counters on a planeswalker you control.",
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Exile),
            Step.Choose(Choice.Objects(and(ObjectFilter.Type(CardType.Planeswalker), you), n(1), n(1)), bind = "chosen", chooser = Players.You),
            counters(Objects.Bound("chosen"), 2, CounterKind.Loyalty),
            targets = listOf(slot("creature", creature))),
    )

    // CR 608.2c: the condition is checked as the spell resolves
    @Test
    fun temporalMachinations() = card(
        name = "Chrono-Gear Scheme",
        cost = "{2}{U}",
        type = "Sorcery",
        text = "Return target creature to its owner's hand. If you control an artifact, draw a card.",
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Hand), ifThen(Condition.Exists(and(artifact, you), atLeast = 1), draw(1)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 715.2b (chapter abilities); CR 603.7b: a delayed trigger lasting until end of turn triggers every time; CR 707.10, 707.10c
    @Test
    fun theMirariConjecture() = card(
        name = "The Mirror-Orb Theorem",
        cost = "{4}{U}",
        type = "Enchantment — Saga",
        text = """
            $sagaReminder
            I — Return target instant card from your graveyard to your hand.
            II — Return target sorcery card from your graveyard to your hand.
            III — Until end of turn, whenever you cast an instant or sorcery spell, copy it. You may choose new targets for the copy.
        """,
    ) parsesTo abilities(
        chapter(1, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(instant)))),
        chapter(2, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(sorcery)))),
        chapter(3, doing(Effect.CreateDelayedTrigger(
            trigger = Trigger.On(EventPattern.Cast(spell = or(instant, sorcery), by = PlayerFilter.You)),
            instructions = Instructions(steps = listOf(doing(Effect.CopySpell(Objects.EventObject(role = EventRole.Object), Players.You, newTargets = true)))),
            duration = Duration.EndOfTurn,
            repeats = true,
        ))),
    )

    // CR 700.6, 110.4a: a historic permanent card from your hand; CR 608.2d: "you may" choose one or none
    @Test
    fun thranTemporalGateway() = card(
        name = "Ancient Phase Portal",
        cost = "{4}",
        type = "Legendary Artifact",
        text = "{4}, {T}: You may put a historic permanent card from your hand onto the battlefield. (Artifacts, legendaries, and Sagas are historic.)",
    ) parsesTo abilities(
        activated(cost(mana("{4}"), tap), Step.Choose(Choice.Objects(and(historic, permanentCard, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(1)),
            bind = "chosen", chooser = Players.You), move(Objects.Bound("chosen"), Zone.Battlefield)),
    )

    // CR 602.1, 701.21 (sacrifice as a cost), 115.1
    @Test
    fun tragicPoet() = card(
        name = "Mournful Versifier",
        cost = "{W}",
        type = "Creature — Human",
        pt = "1/1",
        text = "{T}, Sacrifice this creature: Return target enchantment card from your graveyard to your hand.",
    ) parsesTo abilities(
        activated(cost(tap, sacrificeSelf), move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(enchantment)))),
    )

    // CR 508.4 (put onto the battlefield attacking), 113.6m (a graveyard trigger), 603.2: "attack with three or more creatures"
    @Test
    fun warcryPhoenix() = card(
        name = "Battlecry Firebird",
        cost = "{3}{R}",
        type = "Creature — Phoenix",
        pt = "2/2",
        text = """
            Flying, haste
            Whenever you attack with three or more creatures, you may pay {2}{R}. If you do, return this card from your graveyard to the battlefield tapped and attacking.
        """,
    ) parsesTo abilities(
        Keyword.Flying, Keyword.Haste,
        triggered(Trigger.On(listOf(EventPattern.Attack(creatureYouControl)), oneOrMore = true, atLeast = 3),
            Step.Pay(manaCost("{2}{R}"), payer = Players.You, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(doing(Effect.Move(Objects.Self, Destination(Zone.Battlefield, tapped = true,
                attacking = AttackTarget.Chosen))))),
            functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 602.2b, 701.21: sacrificing two creatures as a cost (this one may be one of them); CR 400.7
    @Test
    fun whisperBloodLiturgist() = card(
        name = "Murmur, Crimson Celebrant",
        cost = "{3}{B}",
        type = "Legendary Creature — Human Cleric",
        pt = "2/2",
        text = "{T}, Sacrifice two creatures: Return target creature card from your graveyard to the battlefield.",
    ) parsesTo abilities(
        activated(cost(tap, CostPart.Sacrifice(CostObjects.Choose(creature, count = n(2)))), move(target("card"), Zone.Battlefield),
            targets = listOf(slot("card", inYourGraveyard(creature)))),
    )

    // Audit (unsure, false alarm): a cost part choosing objects spans the objects' phrase ("two creatures"), like "a creature" in
    // "Sacrifice a creature" (CostSpans); only a part naming no chosen objects ("Sacrifice this land") spans its verb too
    @Test
    fun whisperBloodLiturgistCostSpans() {
        val text = "{T}, Sacrifice two creatures: Return target creature card from your graveyard to the battlefield."
        val ability = OracleParser.parse(card(name = "Murmur, Crimson Celebrant", cost = "{3}{B}", type = "Legendary Creature — Human Cleric", pt = "2/2",
            text = text)).abilities.single() as Ability.Activated
        assertEquals(listOf("{T}", "two creatures"), ability.cost.spans.map { it.of(text)!! })
    }
}
