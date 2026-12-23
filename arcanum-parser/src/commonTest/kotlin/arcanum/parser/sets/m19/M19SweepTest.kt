package arcanum.parser.sets.m19

import arcanum.api.AbilityKind
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.Effect
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Core Set 2019 sweep: the siblings of the set's parser fixes. An ability's source named by a card type without "card", "spell" or
 * "source" is a permanent, in every rule that names one (CR 109.2, after chunk 02's "an ability of a creature or land"); "it" after a
 * delayed effect is never what that effect will bind as it resolves (CR 603.7c, after chunk 02's "Exile it at the beginning of the next
 * end step."). The cards are invented, with real cards' oracle wording.
 */
class M19SweepTest {
    // CR 109.2, 602.5: Collector Ouphe's wording; an artifact card's cycling in a hand isn't an ability of an artifact
    @Test
    fun artifactsAbilitiesCantBeActivated() = card(
        name = "Gearbane Sprite", cost = "{1}{G}", type = "Creature — Ouphe", pt = "2/2",
        text = "Activated abilities of artifacts can't be activated.",
    ) parsesTo abilities(
        playerStatic(Mechanic.CantActivate(ObjectFilter.AbilityOf(source = and(or(artifact), permanentFilter))),
            players = Players.Each(PlayerFilter.Any)),
    )

    // CR 109.2, 601.2f: Training Grounds' wording: the abilities of creature permanents you control
    @Test
    fun creaturesAbilitiesCostLess() = card(
        name = "Drillmaster Banner", cost = "{2}", type = "Artifact",
        text = "Activated abilities of creatures you control cost {1} less to activate.",
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.AbilityOf(kind = AbilityKind.Activated, source = and(creature, you, permanentFilter)),
            CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
    )

    // CR 109.2, 602.5: Myrel's wording: the opponents can't activate abilities of those permanents (mana abilities too)
    @Test
    fun opponentsCantCastOrActivateDuringYourTurn() = card(
        name = "Gatewarden Abolisher", cost = "{W}", type = "Creature — Human Cleric", pt = "1/2",
        text = "During your turn, your opponents can't cast spells or activate abilities of artifacts, creatures, or enchantments.",
    ) parsesTo abilities(
        playerStatic(Mechanic.CantCast(ObjectFilter.Any),
            Mechanic.CantActivate(ObjectFilter.AbilityOf(source = and(or(artifact, creature, enchantment), permanentFilter))),
            players = Players.Each(PlayerFilter.Opponent), condition = Condition.YourTurn),
    )

    // CR 603.7c: as Whip of Erebos' "Exile it at the beginning of the next end step." (chunk 02), in an event's trigger: what the delayed
    // exile binds exists only as it resolves, so the next sentence's "it" is still the creature that entered (it read Bound("exiled") before)
    @Test
    fun delayedExileOfTheEventsCreatureKeepsItForTheNextSentence() = card(
        name = "Fleeting Muster", cost = "{2}{R}", type = "Enchantment",
        text = "Whenever a creature you control enters, exile it at the beginning of the next end step. It gains haste until end of turn.",
    ) parsesTo abilities(
        triggered(enters(creatureYouControl),
            Step.Bind(Objects.EventObject(EventRole.After), "event object"),
            Step.Do(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any),
                Instructions(steps = listOf(move(Objects.Bound("event object"), Zone.Exile, postBind = "exiled"))))),
            gains(Objects.EventObject(EventRole.After), Keyword.Haste)),
    )
}
