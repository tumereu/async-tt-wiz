package arcanum.parser.sets.war

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.DefinitionChecks
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Layout
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * WAR fixes, round 2: "that player" in a spell, which has no triggering event (Public Execution, Typhoon and Treacherous Terrain read it
 * as an event's player, who doesn't exist there), and "sacrifice it if … When you do" (Blood Spatter Analysis) triggering without a
 * sacrifice. The cards are invented, with the real cards' oracle text and the names replaced.
 */
class WarFixes2Test {

    // CR 608.2c, 608.2h: "that player" is the opponent who controlled the destroyed creature (its controller as it last existed), not an
    // event's player (a spell has none, CR 603.2); CR 611.2c: the creatures it affects are locked in as it resolves
    @Test
    fun gallowsVerdict() = card(
        name = "Wfx Gallows Verdict",
        cost = "{5}{B}",
        type = "Instant",
        text = "Destroy target creature an opponent controls. Each other creature that player controls gets -2/-0 until end of turn.",
    ) parsesTo abilities(
        spell(
            destroy(target("creature")),
            untilEndOfTurn(Objects.Each(and(not(ObjectFilter.Is(target("creature"))), creature,
                ObjectFilter.ControlledBy(PlayerFilter.Is(Players.ControllerOf(target("creature")))))), pt(-2, 0)),
            targets = listOf(slot("creature", creatureOpponentControls)),
        ),
    )

    // CR 608.2c: "that player" is each opponent in turn; CR 608.2e: all of the damage is dealt at once, each opponent's by the Islands they
    // control
    @Test
    fun tidewrathGale() = card(
        name = "Wfx Tidewrath Gale",
        cost = "{2}{G}",
        type = "Sorcery",
        text = "Wfx Tidewrath Gale deals damage to each opponent equal to the number of Islands that player controls.",
    ) parsesTo abilities(
        spell(
            Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), "player", listOf(
                damage(count(and(sub("Island"), ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("player"))))),
                    Recipients(players = Players.Bound("player")))), together = true),
        ),
    )

    // CR 603.2, 608.2c: with no player named before it, "that player" in a spell names nobody: the text stays unread, not guessed
    @Test
    fun idleVerdict() = card(
        name = "Wfx Idle Verdict",
        cost = "{5}{B}",
        type = "Instant",
        text = "Destroy target creature. Each other creature that player controls gets -2/-0 until end of turn.",
    ) parsesTo abilities(Ability.Unparsed("Destroy target creature. Each other creature that player controls gets -2/-0 until end of turn."))

    // CR 603.2, 608.2c: the check finds an event's player in a spell or activated ability, not inside a trigger it creates (that trigger's
    // event has a player), nor in a triggered ability
    @Test
    fun anEventPlayerWithoutAnEventIsFound() {
        val loses = Step.Do(Effect.LoseLife(Players.EventPlayer, n(1)))
        val spellReading = Ability.Spell(Instructions(steps = listOf(loses)))
        assertTrue(DefinitionChecks.readsEventPlayerWithoutEvent(spellReading))
        assertTrue(DefinitionChecks.readsEventPlayerWithoutEvent(activated(cost(tap), loses)))
        assertFalse(DefinitionChecks.readsEventPlayerWithoutEvent(triggered(on(EventPattern.Draw(PlayerFilter.Opponent)), loses)))
        val delayed = Step.Do(Effect.CreateDelayedTrigger(Trigger.On(EventPattern.Draw(PlayerFilter.Opponent)), Instructions(steps = listOf(loses))))
        assertFalse(DefinitionChecks.readsEventPlayerWithoutEvent(Ability.Spell(Instructions(steps = listOf(delayed)))))
        assertEquals(1, DefinitionChecks.problems(CardDefinition(Layout.Normal, listOf(FaceDefinition("Wfx Idle Verdict", abilities = listOf(spellReading))))).size)
    }

    // CR 603.12, 701.21a: "When you do" needs the sacrifice done: you sacrifice only what you control, so once another player controls it (or
    // it has left the battlefield) nothing is sacrificed and nothing triggers (the sacrifice binds what it sacrificed, the trigger checks it)
    @Test
    fun spatterStudy() = card(
        name = "Wfx Spatter Study",
        cost = "{B}{R}",
        type = "Enchantment",
        text = """
            When this enchantment enters, it deals 3 damage to target creature an opponent controls.
            Whenever one or more creatures die, mill a card and put a bloodstain counter on this enchantment. Then sacrifice it if it has five or more bloodstain counters on it. When you do, return target creature card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, damage(3, toObjects(target("creature"))), targets = listOf(slot("creature", creatureOpponentControls))),
        Ability.Triggered(Trigger.On(EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard), oneOrMore = true), Instructions(steps = listOf(
            mill(1),
            counters(Objects.Self, 1, CounterKind.Named("bloodstain")),
            ifThen(Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(CounterKind.Named("bloodstain"), atLeast = 5)),
                doing(Effect.Sacrifice(Objects.Self, postBind = "sacrificed", by = Players.You)),
                ifThen(Condition.NonEmpty("sacrificed"),
                    reflexive(move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(creature)))))),
        ))),
    )
}
