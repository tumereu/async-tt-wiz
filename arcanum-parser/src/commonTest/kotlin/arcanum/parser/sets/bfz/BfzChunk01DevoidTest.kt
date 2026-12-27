package arcanum.parser.sets.bfz

import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.DamageTo
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/*
 * BFZ chunk 01: the first part of the devoid cards (CR 702.114): the Eldrazi Processors, which put cards opponents own from exile into their
 * graveyards as a cost (CR 118.12, 404.1, 406.4), ingest (CR 702.115) and Eldrazi Scion tokens (CR 111.4).
 */
class BfzChunk01DevoidTest {
    private val creatureSlot = slot("creature", creature)
    private val targetSpell = slot("spell", spellFilter)

    /** "If [what] would die this turn, exile it instead." (CR 614.1a, 700.4) */
    private fun exiledInstead(what: ObjectFilter): Step = Step.Do(Effect.ApplyMechanics(listOf(Mechanic.Replacement(
        EventPattern.ZoneChange(what, from = Zone.Battlefield, to = Zone.Graveyard),
        modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))), null, Duration.EndOfTurn))

    // CR 602.1a, 404.1: the cost is any card any opponent owns in exile, put into its owner's graveyard
    @Test
    fun crypticCruiser() = card(
        name = "Husk Trawler",
        cost = "{3}{U}",
        type = "Creature — Eldrazi Processor",
        pt = "3/3",
        text = """
            Devoid (This card has no color.)
            {2}{U}, Put a card an opponent owns from exile into that player's graveyard: Tap target creature.
        """,
    ) parsesTo abilities(
        devoid,
        activated(cost(mana("{2}{U}"), process()), tapIt(target("creature")), targets = listOf(creatureSlot)),
    )

    // CR 702.115a, 701.13a: each opponent's top card, all exiled at once
    @Test
    fun fathomFeeder() = card(
        name = "Larder of Minds",
        cost = "{U}{B}",
        type = "Creature — Eldrazi Drone",
        pt = "1/1",
        text = """
            Devoid (This card has no color.)
            Deathtouch
            Ingest (Whenever this creature deals combat damage to a player, that player exiles the top card of their library.)
            {3}{U}{B}: Draw a card. Each opponent exiles the top card of their library.
        """,
    ) parsesTo abilities(
        devoid,
        Keyword.Deathtouch,
        Keyword.Ingest,
        activated(cost(mana("{3}{U}{B}")), draw(1),
            move(Objects.LibraryCards(Players.Each(PlayerFilter.Opponent), n(1), fromTop = true), Zone.Exile, postBind = "exiled")),
    )

    // CR 115.1, 701.13a: two targets, exiled at once
    @Test
    fun gripOfDesolation() = card(
        name = "Grasp of the Barrens",
        cost = "{4}{B}{B}",
        type = "Instant",
        text = """
            Devoid (This card has no color.)
            Exile target creature and target land.
        """,
    ) parsesTo abilities(
        devoid,
        spell(move(Objects.Union(listOf(target("creature"), target("land"))), Zone.Exile), targets = listOf(creatureSlot, slot("land", land))),
    )

    // CR 118.12: the discard happens only when a card was put into a graveyard
    @Test
    fun mindRaker() = card(
        name = "Thought Rasper",
        cost = "{3}{B}",
        type = "Creature — Eldrazi Processor",
        pt = "3/3",
        text = """
            Devoid (This card has no color.)
            When this creature enters, you may put a card an opponent owns from exile into that player's graveyard. If you do, each opponent discards a card.
        """,
    ) parsesTo abilities(
        devoid,
        triggered(entersSelf, *mayProcess(discard(1, Players.Each(PlayerFilter.Opponent)))),
    )

    // CR 603.3d (the target is chosen as the trigger is put on the Stack), 118.12
    @Test
    fun murkStrider() = card(
        name = "Mire Wader",
        cost = "{3}{U}",
        type = "Creature — Eldrazi Processor",
        pt = "3/2",
        text = """
            Devoid (This card has no color.)
            When this creature enters, you may put a card an opponent owns from exile into that player's graveyard. If you do, return target creature to its owner's hand.
        """,
    ) parsesTo abilities(
        devoid,
        triggered(entersSelf, *mayProcess(move(target("creature"), Zone.Hand)), targets = listOf(creatureSlot)),
    )

    // CR 602.1a, 121.1, 701.9a
    @Test
    fun oracleOfDust() = card(
        name = "Seer of Motes",
        cost = "{4}{U}",
        type = "Creature — Eldrazi Processor",
        pt = "3/5",
        text = """
            Devoid (This card has no color.)
            {2}, Put a card an opponent owns from exile into that player's graveyard: Draw a card, then discard a card.
        """,
    ) parsesTo abilities(
        devoid,
        activated(cost(mana("{2}"), process()), draw(1), discard(1)),
    )

    // CR 118.8 (an additional cost)
    @Test
    fun processorAssault() = card(
        name = "Rendering Assault",
        cost = "{1}{R}",
        type = "Sorcery",
        text = """
            Devoid (This card has no color.)
            As an additional cost to cast this spell, put a card an opponent owns from exile into that player's graveyard.
            Rendering Assault deals 5 damage to target creature.
        """,
    ) parsesTo abilities(
        devoid,
        static(Mechanic.AdditionalCost(cost = cost(process()))),
        spell(damage(5, Recipients(objects = target("creature"))), targets = listOf(creatureSlot)),
    )

    private fun another(name: String, vararg before: String) = slot(name, creature).copy(distinctFrom = before.toList())

    // CR 115.3 (three different creatures), 608.2f (dealt at once), 120.1 (only those actually dealt damage are exiled)
    @Test
    fun serpentineSpike() = card(
        name = "Writhing Barbs",
        cost = "{5}{R}{R}",
        type = "Sorcery",
        text = """
            Devoid (This card has no color.)
            Writhing Barbs deals 2 damage to target creature, 3 damage to another target creature, and 4 damage to a third target creature. If a creature dealt damage this way would die this turn, exile it instead.
        """,
    ) parsesTo abilities(
        devoid,
        spell(
            Step.Do(Effect.DealDamage(Recipients(objects = target("creature")), n(2), Objects.Self, postBind = "damaged", also = listOf(
                DamageTo(Recipients(objects = target("second creature")), n(3)),
                DamageTo(Recipients(objects = target("third creature")), n(4))))),
            exiledInstead(and(ObjectFilter.Is(Objects.Bound("damaged")), creature)),
            targets = listOf(creatureSlot, another("second creature", "creature"), another("third creature", "creature", "second creature")),
        ),
    )

    // CR 115.3, 115.4: the same construct with any targets
    @Test
    fun threeAnyTargets() = card(
        name = "Cone of Embers",
        cost = "{3}{R}{R}",
        type = "Sorcery",
        text = "Cone of Embers deals 1 damage to any target, 2 damage to another target, and 3 damage to a third target.",
    ) parsesTo abilities(
        spell(
            Step.Do(Effect.DealDamage(toAny, n(1), Objects.Self, also = listOf(
                DamageTo(Recipients(target = "second any"), n(2)), DamageTo(Recipients(target = "third any"), n(3))))),
            targets = listOf(anyTarget, anyTarget.copy(name = "second any", distinctFrom = listOf("any")),
                anyTarget.copy(name = "third any", distinctFrom = listOf("any", "second any"))),
        ),
    )

    // CR 701.20a, 202.3, 701.13a: one of the cards revealed, chosen by you
    @Test
    fun transgressTheMind() = card(
        name = "Pluck the Notion",
        cost = "{1}{B}",
        type = "Sorcery",
        text = """
            Devoid (This card has no color.)
            Target player reveals their hand. You choose a card from it with mana value 3 or greater and exile that card.
        """,
    ) parsesTo abilities(
        devoid,
        spell(
            Step.Do(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player"))))), bind = "revealed")),
            Step.Choose(Choice.Objects(and(cardFilter, manaValue(Comparison.AtLeast, 3)), n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
            targets = listOf(targetPlayer),
        ),
    )

    // CR 118.12: two cards, each any opponent's; with fewer in exile it can't be done
    @Test
    fun ulamogsNullifier() = card(
        name = "Envoy of Denial",
        cost = "{2}{U}{B}",
        type = "Creature — Eldrazi Processor",
        pt = "2/3",
        text = """
            Devoid (This card has no color.)
            Flash
            Flying
            When this creature enters, you may put two cards your opponents own from exile into their owners' graveyards. If you do, counter target spell.
        """,
    ) parsesTo abilities(
        devoid,
        Keyword.Flash,
        Keyword.Flying,
        triggered(entersSelf, *mayProcess(Step.Do(Effect.Counter(target("spell"))), count = 2), targets = listOf(targetSpell)),
    )

    // CR 603.3d, 118.12
    @Test
    fun ulamogsReclaimer() = card(
        name = "Husk Restorer",
        cost = "{4}{U}",
        type = "Creature — Eldrazi Processor",
        pt = "2/5",
        text = """
            Devoid (This card has no color.)
            When this creature enters, you may put a card an opponent owns from exile into that player's graveyard. If you do, return target instant or sorcery card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        devoid,
        triggered(entersSelf, *mayProcess(move(target("card"), Zone.Hand)), targets = listOf(slot("card", inYourGraveyard(or(instant, sorcery))))),
    )

    // CR 701.14a (fight), 614.1a: only the opponent's creature, named by the words of its target
    @Test
    fun unnaturalAggression() = card(
        name = "Warped Belligerence",
        cost = "{2}{G}",
        type = "Instant",
        text = """
            Devoid (This card has no color.)
            Target creature you control fights target creature an opponent controls. If the creature an opponent controls would die this turn, exile it instead.
        """,
    ) parsesTo abilities(
        devoid,
        spell(
            Step.Do(Effect.Fight(target("creature"), target("second creature"))),
            exiledInstead(ObjectFilter.Is(target("second creature"))),
            targets = listOf(slot("creature", creatureYouControl), slot("second creature", creatureOpponentControls)),
        ),
    )

    // CR 602.1a, 111.4
    @Test
    fun voidAttendant() = card(
        name = "Sallow Tender",
        cost = "{2}{G}",
        type = "Creature — Eldrazi Processor",
        pt = "2/3",
        text = """
            Devoid (This card has no color.)
            {1}{G}, Put a card an opponent owns from exile into that player's graveyard: Create a 1/1 colorless Eldrazi Scion creature token. It has "Sacrifice this token: Add {C}."
        """,
    ) parsesTo abilities(
        devoid,
        activated(cost(mana("{1}{G}"), process()), create(eldraziScion)),
    )

    // CR 603.3d, 118.12
    @Test
    fun wastelandStrangler() = card(
        name = "Gnawing Extractor",
        cost = "{2}{B}",
        type = "Creature — Eldrazi Processor",
        pt = "3/2",
        text = """
            Devoid (This card has no color.)
            When this creature enters, you may put a card an opponent owns from exile into that player's graveyard. If you do, target creature gets -3/-3 until end of turn.
        """,
    ) parsesTo abilities(
        devoid,
        triggered(entersSelf, *mayProcess(pump(target("creature"), -3, -3)), targets = listOf(creatureSlot)),
    )

    // CR 502.3, 611.2: each creature through its own controller's next untap step
    @Test
    fun adverseConditions() = card(
        name = "Bleak Conditions",
        cost = "{3}{U}",
        type = "Instant",
        text = """
            Devoid (This card has no color.)
            Tap up to two target creatures. Those creatures don't untap during their controller's next untap step. Create a 1/1 colorless Eldrazi Scion creature token. It has "Sacrifice this token: Add {C}."
        """,
    ) parsesTo abilities(
        devoid,
        spell(
            tapIt(target("creatures")),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creatures")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creatures"))))),
            create(eldraziScion),
            targets = listOf(slot("creatures", creature, min = 0, max = 2)),
        ),
    )

    // CR 608.2h (the sacrificed creature's power as it last existed), 105.2c (colorless), 115.4
    @Test
    fun barrageTyrant() = card(
        name = "Salvo Despot",
        cost = "{4}{R}",
        type = "Creature — Eldrazi",
        pt = "5/3",
        text = """
            Devoid (This card has no color.)
            {2}{R}, Sacrifice another colorless creature: This creature deals damage equal to the sacrificed creature's power to any target.
        """,
    ) parsesTo abilities(
        devoid,
        activated(cost(mana("{2}{R}"), sacrificeA(and(another, colorless, creature), preBind = "sacrificed")),
            damage(power(Objects.Bound("sacrificed")), toAny), targets = listOf(anyTarget)),
    )

    // CR 702.115a, 509.1b
    @Test
    fun benthicInfiltrator() = card(
        name = "Abyssal Creeper",
        cost = "{2}{U}",
        type = "Creature — Eldrazi Drone",
        pt = "1/4",
        text = """
            Devoid (This card has no color.)
            Ingest (Whenever this creature deals combat damage to a player, that player exiles the top card of their library.)
            This creature can't be blocked.
        """,
    ) parsesTo abilities(
        devoid,
        Keyword.Ingest,
        static(Mechanic.CantBeBlocked),
    )

    // CR 700.4, 603.10a, 111.4
    @Test
    fun blisterpod() = card(
        name = "Sporepod Drone",
        cost = "{G}",
        type = "Creature — Eldrazi Drone",
        pt = "1/1",
        text = """
            Devoid (This card has no color.)
            When this creature dies, create a 1/1 colorless Eldrazi Scion creature token. It has "Sacrifice this token: Add {C}."
        """,
    ) parsesTo abilities(
        devoid,
        triggered(diesSelf, create(eldraziScion)),
    )

    // CR 603.6a, 602.1a, 613.4c
    @Test
    fun broodButcher() = card(
        name = "Brood Render",
        cost = "{3}{B}{G}",
        type = "Creature — Eldrazi Drone",
        pt = "3/3",
        text = """
            Devoid (This card has no color.)
            When this creature enters, create a 1/1 colorless Eldrazi Scion creature token. It has "Sacrifice this token: Add {C}."
            {B}{G}, Sacrifice a creature: Target creature gets -2/-2 until end of turn.
        """,
    ) parsesTo abilities(
        devoid,
        triggered(entersSelf, create(eldraziScion)),
        activated(cost(mana("{B}{G}"), sacrificeA(creature)), pump(target("creature"), -2, -2), targets = listOf(creatureSlot)),
    )
}
