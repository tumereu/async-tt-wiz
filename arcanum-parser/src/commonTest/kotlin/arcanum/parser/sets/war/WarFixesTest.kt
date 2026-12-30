package arcanum.parser.sets.war

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CostChange
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * WAR fixes: the card the set's chunks left unread. God-Eternal Kefnet's "You may reveal the first card you draw each turn as you draw
 * it" with the triggered ability linked to it. The cards are invented, with the real cards' oracle text and the names replaced.
 */
class WarFixesTest {

    // CR 701.20a, 121.1: a static ability on you: the first card you draw each turn may be revealed as it is drawn; CR 603.11, 607.2h: the
    // triggered ability printed after it in the same paragraph is linked to it and sees only its reveals ("this way"); CR 707.12: the copy is
    // made where the card is and cast as the ability resolves, at a total cost {2} less (CR 601.2f); CR 603.6c, 603.10a: the last ability
    @Test
    fun godEternalTehuti() = card(
        name = "God-Eternal Tehuti",
        cost = "{2}{U}{U}",
        type = "Legendary Creature — Zombie God",
        pt = "4/5",
        text = """
            Flying
            You may reveal the first card you draw each turn as you draw it. Whenever you reveal an instant or sorcery card this way, copy that card and you may cast the copy. That copy costs {2} less to cast.
            When God-Eternal Tehuti dies or is put into exile from the battlefield, you may put it into its owner's library third from the top.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Ability.Static(listOf(Mechanic.RevealFirstDraw()), affects = Affected.Players(Players.You)),
        triggered(Trigger.On(EventPattern.Reveal(or(instant, ObjectFilter.Type(arcanum.api.CardType.Sorcery)), PlayerFilter.You, thisWay = true)),
            doing(Effect.CopyCard(Objects.EventObject(EventRole.Object), owner = Players.You, bind = "copy")),
            Step.May(listOf(doing(Effect.Cast(Objects.Bound("copy"), PlayKind.Cast, caster = Players.You,
                costChange = CostChange.Less(ManaCost.parse("{2}")!!, n(1))))), player = Players.You)),
        triggered(Trigger.On(listOf(
            EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Graveyard),
            EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Exile))),
            Step.May(listOf(move(Objects.EventObject(EventRole.After), Zone.Library, position = 2)), player = Players.You)),
    )
}
