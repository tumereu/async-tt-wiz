package arcanum.parser.sets.zen

import arcanum.api.Ability
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TargetSlot
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** The ZEN lands that enter tapped (CR 614.1c), with invented names and the real cards' oracle text. */
class ZenChunk06ReplacementTest {
    /** "This land enters tapped. When this land enters, … {T}: Add …" */
    private fun tappedLand(name: String, onEntering: String, mana: String, vararg steps: Step, targets: List<TargetSlot> = emptyList(), adds: Ability) = card(
        name = name, cost = null, type = "Land",
        text = """
            This land enters tapped.
            When this land enters, $onEntering
            {T}: Add $mana.
        """,
    ) parsesTo abilities(entersTapped, triggered(entersSelf, *steps, targets = targets), adds)

    /** A land of two colours that gains 1 life (CR 119.3) */
    private fun haven(name: String, a: String, b: String) =
        tappedLand(name, "you gain 1 life.", "{$a} or {$b}", gainLife(1), adds = addEither(a, b))

    @Test
    fun ashmarshHaven() = haven("Ashmarsh Haven", "B", "R")

    @Test
    fun mossfellHaven() = haven("Mossfell Haven", "G", "W")

    @Test
    fun gloamtideHaven() = haven("Gloamtide Haven", "U", "B")

    @Test
    fun emberwoodHaven() = haven("Emberwood Haven", "R", "G")

    @Test
    fun skyveilHaven() = haven("Skyveil Haven", "W", "U")

    // CR 119.3
    @Test
    fun waymeetOfKaldra() = tappedLand("Waymeet of Kaldra", "you gain 2 life.", "{W}", gainLife(2), adds = addOne("{W}"))

    // CR 119.3, 115.1d: any player
    @Test
    fun pikemawMire() = tappedLand("Pikemaw Mire", "target player loses 1 life.", "{B}",
        loseLife(1, Players.Target("player")), targets = listOf(targetPlayer), adds = addOne("{B}"))

    // CR 611.2a, 702.9a
    @Test
    fun updraftBluff() = tappedLand("Updraft Bluff", "target creature gains flying until end of turn.", "{U}",
        gains(target("creature"), Keyword.Flying), targets = listOf(slot("creature", creature)), adds = addOne("{U}"))

    // CR 611.2a, 613.4c
    @Test
    fun lurchingSummit() = tappedLand("Lurching Summit", "target creature gets +2/+0 until end of turn.", "{R}",
        pump(target("creature"), 2, 0), targets = listOf(slot("creature", creature)), adds = addOne("{R}"))

    // CR 611.2a, 613.4c
    @Test
    fun elderboughGrove() = tappedLand("Elderbough Grove", "target creature gets +1/+1 until end of turn.", "{G}",
        pump(target("creature"), 1, 1), targets = listOf(slot("creature", creature)), adds = addOne("{G}"))

    // CR 605.1a (a mana ability with a mana cost), 106.1b: {B} once for each card counted
    @Test
    fun cryptOfOssugrim() = card(
        name = "Crypt of Ossugrim", cost = null, type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {B}.
            {2}, {T}: Add {B} for each black creature card in your graveyard.
        """,
    ) parsesTo abilities(
        entersTapped,
        addOne("{B}"),
        activated(cost(mana("{2}"), tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{B}")!!,
            times = count(inYourGraveyard(ObjectFilter.OfColor(ColorRef.Literal(Color.Black)), creature)))), Players.You))),
    )

    // CR 603.4 (an intervening "if"), 205.3i (any land with the Plains type), 603.5 (a "may" with a target)
    @Test
    fun ossavarTheCloudRuin() = card(
        name = "Ossavar, the Cloud Ruin", cost = null, type = "Land",
        text = """
            This land enters tapped.
            At the beginning of your upkeep, if you control seven or more Plains, you may return target creature card from your graveyard to the battlefield.
            {T}: Add {W}.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(yourUpkeep, Step.May(listOf(move(target("card"), Zone.Battlefield)), player = Players.You),
            targets = listOf(slot("card", inYourGraveyard(creature))), interveningIf = Condition.Exists(and(sub("Plains"), you), atLeast = 7)),
        addOne("{W}"),
    )

    // CR 122.1: green creatures of every player, whoever put them onto the battlefield this turn
    @Test
    fun vaelOrrinTheGreenmantle() = card(
        name = "Vael-Orrin, the Greenmantle", cost = null, type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {G}.
            {T}: Put a +1/+1 counter on each green creature that entered this turn.
        """,
    ) parsesTo abilities(
        entersTapped,
        addOne("{G}"),
        activated(cost(tap), counters(Objects.Each(and(ObjectFilter.OfColor(ColorRef.Literal(Color.Green)), creature,
            ObjectFilter.ThisTurn(EventPattern.ZoneChange(ObjectFilter.Any, to = Zone.Battlefield)))))),
    )

    // CR 603.4: five Mountains besides the one that entered; the land deals the damage (CR 120.7), not the Mountain
    @Test
    fun karnuthTheBurningSpire() = card(
        name = "Karnuth, the Burning Spire", cost = null, type = "Land",
        text = """
            This land enters tapped.
            Whenever a Mountain you control enters, if you control at least five other Mountains, you may have this land deal 3 damage to any target.
            {T}: Add {R}.
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(enters(and(sub("Mountain"), you)), Step.May(listOf(damage(3, toAny)), player = Players.You), targets = listOf(anyTarget),
            interveningIf = Condition.Exists(and(not(ObjectFilter.Is(Objects.EventObject(EventRole.After))), sub("Mountain"), you), atLeast = 5)),
        addOne("{R}"),
    )
}
