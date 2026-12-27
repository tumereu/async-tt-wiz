package arcanum.parser.sets.bfz

import arcanum.api.CardType
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/*
 * BFZ chunk 03: awaken (CR 702.113), an alternative cost that adds counters on a target land; the spell's own text beside it.
 */
class BfzChunk03AwakenTest {
    private val creatureSlot = slot("creature", creature)

    // CR 615.1a, 609.7b: whatever the target opponent controls as the damage would be dealt
    @Test
    fun encirclingChasm() = card(
        name = "Encircling Chasm",
        cost = "{2}{W}",
        type = "Instant",
        text = """
            Prevent all combat damage that would be dealt this turn by creatures target opponent controls.
            ${awakenText(2, "two", "{4}{W}")}
        """,
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(
            and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent")))), RecipientFilter(), combat = true))), null, Duration.EndOfTurn)),
            targets = listOf(targetOpponent)),
        awaken(2, "{4}{W}"),
    )

    @Test
    fun seethingLoam() = card(
        name = "Seething Loam",
        cost = "{1}{R}",
        type = "Sorcery",
        text = """
            Seething Loam deals 1 damage to each creature your opponents control.
            ${awakenText(4, "four", "{6}{R}")}
        """,
    ) parsesTo abilities(
        spell(damage(1, toObjects(Objects.Each(creatureOpponentControls)))),
        awaken(4, "{6}{R}"),
    )

    @Test
    fun graspOfTheUndertow() = card(
        name = "Grasp of the Undertow",
        cost = "{U}",
        type = "Sorcery",
        text = """
            Return target creature to its owner's hand.
            ${awakenText(3, "three", "{4}{U}")}
        """,
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Hand), targets = listOf(creatureSlot)),
        awaken(3, "{4}{U}"),
    )

    @Test
    fun shorelineRevelation() = card(
        name = "Shoreline Revelation",
        cost = "{3}{U}",
        type = "Sorcery",
        text = """
            Draw two cards.
            ${awakenText(4, "four", "{5}{U}")}
        """,
    ) parsesTo abilities(
        spell(draw(2)),
        awaken(4, "{5}{U}"),
    )

    // CR 122.1: any permanent, not only a creature
    @Test
    fun mossboundSinews() = card(
        name = "Mossbound Sinews",
        cost = "{1}{G}",
        type = "Sorcery",
        text = """
            Put two +1/+1 counters on target permanent.
            ${awakenText(4, "four", "{6}{G}")}
        """,
    ) parsesTo abilities(
        spell(counters(target("permanent"), 2), targets = listOf(slot("permanent", permanentFilter))),
        awaken(4, "{6}{G}"),
    )

    @Test
    fun fenlordsSpite() = card(
        name = "Fenlord's Spite",
        cost = "{3}{B}",
        type = "Sorcery",
        text = """
            Target opponent discards two cards.
            ${awakenText(3, "three", "{5}{B}")}
        """,
    ) parsesTo abilities(
        spell(discard(2, Players.Target("opponent")), targets = listOf(targetOpponent)),
        awaken(3, "{5}{B}"),
    )

    // CR 603.7c: a delayed trigger for each attacking creature, any player's, for the rest of the turn
    @Test
    fun riseOfAshenmoor() = card(
        name = "Rise of Ashenmoor",
        cost = "{1}{W}",
        type = "Sorcery",
        text = """
            Whenever a creature attacks this turn, it gains lifelink until end of turn.
            ${awakenText(4, "four", "{4}{W}")}
        """,
    ) parsesTo abilities(
        spell(doing(Effect.CreateDelayedTrigger(on(EventPattern.Attack(creature)),
            Instructions(steps = listOf(gains(Objects.EventObject(EventRole.Object), Keyword.Lifelink))), Duration.EndOfTurn, repeats = true))),
        awaken(4, "{4}{W}"),
    )

    // CR 500.7
    @Test
    fun sunderTheTideglass() = card(
        name = "Sunder the Tideglass",
        cost = "{4}{U}{U}",
        type = "Sorcery",
        text = """
            Take an extra turn after this one. Exile Sunder the Tideglass.
            ${awakenText(6, "six", "{6}{U}{U}{U}")}
        """,
    ) parsesTo abilities(
        spell(doing(Effect.ExtraTurn(Players.You)), move(Objects.Self, Zone.Exile)),
        awaken(6, "{6}{U}{U}{U}"),
    )

    @Test
    fun skyfallReckoning() = card(
        name = "Skyfall Reckoning",
        cost = "{3}{W}{W}",
        type = "Sorcery",
        text = """
            Destroy all nonland creatures.
            ${awakenText(4, "four", "{5}{W}{W}{W}")}
        """,
    ) parsesTo abilities(
        spell(destroy(Objects.Each(and(nonland, creature)))),
        awaken(4, "{5}{W}{W}{W}"),
    )

    @Test
    fun creepingFenreek() = card(
        name = "Creeping Fenreek",
        cost = "{3}{B}",
        type = "Sorcery",
        text = """
            All creatures get -2/-2 until end of turn.
            ${awakenText(3, "three", "{5}{B}{B}")}
        """,
    ) parsesTo abilities(
        spell(pump(Objects.Each(creature), -2, -2)),
        awaken(3, "{5}{B}{B}"),
    )

    @Test
    fun geyserToss() = card(
        name = "Geyser Toss",
        cost = "{1}{W}{U}",
        type = "Sorcery",
        text = """
            Put target creature on top of its owner's library.
            ${awakenText(4, "four", "{4}{W}{U}")}
        """,
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Library, position = 0), targets = listOf(creatureSlot)),
        awaken(4, "{4}{W}{U}"),
    )

    @Test
    fun blightpathVerdict() = card(
        name = "Blightpath Verdict",
        cost = "{1}{B}{B}",
        type = "Sorcery",
        text = """
            Destroy target creature or planeswalker.
            ${awakenText(4, "four", "{5}{B}{B}")}
        """,
    ) parsesTo abilities(
        spell(destroy(target("permanent")), targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker))))),
        awaken(4, "{5}{B}{B}"),
    )

    // CR 502.3
    @Test
    fun onrushOfFrost() = card(
        name = "Onrush of Frost",
        cost = "{U}",
        type = "Sorcery",
        text = """
            Tap target creature. It doesn't untap during its controller's next untap step.
            ${awakenText(3, "three", "{4}{U}")}
        """,
    ) parsesTo abilities(
        spell(tapIt(target("creature")), doesntUntapNext(target("creature")), targets = listOf(creatureSlot)),
        awaken(3, "{4}{U}"),
    )

    // CR 701.6a
    @Test
    fun castToTheGales() = card(
        name = "Cast to the Gales",
        cost = "{1}{U}{U}",
        type = "Instant",
        text = """
            Counter target spell.
            ${awakenText(3, "three", "{4}{U}{U}")}
        """,
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))), targets = listOf(slot("spell", spellFilter))),
        awaken(3, "{4}{U}{U}"),
    )

    @Test
    fun suddenPrecipice() = card(
        name = "Sudden Precipice",
        cost = "{2}{W}",
        type = "Sorcery",
        text = """
            Destroy target tapped creature.
            ${awakenText(3, "three", "{5}{W}")}
        """,
    ) parsesTo abilities(
        spell(destroy(target("creature")), targets = listOf(slot("creature", and(tapped, creature)))),
        awaken(3, "{5}{W}"),
    )
}
