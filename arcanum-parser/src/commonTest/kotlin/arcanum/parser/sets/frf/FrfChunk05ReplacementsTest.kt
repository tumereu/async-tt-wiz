package arcanum.parser.sets.frf

import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** FRF chunk 05: the ten lands that enter tapped and gain 1 life, the Sieges of Khans or Dragons, and a creature that enters with counters and moves them. */
class FrfChunk05ReplacementsTest {
    // CR 614.1d (enters tapped), 603.6a, 106.1
    @Test
    fun landsThatEnterTappedAndGainOneLife() {
        listOf(
            Triple("Emberfall Caverns", "B", "R"),
            Triple("Petalwind Sands", "G", "W"),
            Triple("Murkmire Backwater", "U", "B"),
            Triple("Vinechoke Hollow", "B", "G"),
            Triple("Cragwild Highlands", "R", "G"),
            Triple("Ashen Barrens", "W", "B"),
            Triple("Swiftcurrent Cliffs", "U", "R"),
            Triple("Briarwater Falls", "G", "U"),
            Triple("Hushwater Cove", "W", "U"),
            Triple("Windcarved Crag", "R", "W"),
        ).forEach { (name, first, second) ->
            card(
                name = name,
                cost = null,
                type = "Land",
                text = """
                    This land enters tapped.
                    When this land enters, you gain 1 life.
                    {T}: Add {$first} or {$second}.
                """,
            ) parsesTo abilities(
                entersTapped,
                triggered(entersSelf, gainLife(1)),
                addEither(first, second),
            )
        }
    }

    // ---- The Sieges: CR 614.12a (chosen before it enters), 607.2m (only the chosen option's ability exists)

    private val asEntersChooseKhansOrDragons = static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
        modify = listOf(Modification.AsEnters(listOf(
            Step.Choose(Choice.Option(listOf("Khans", "Dragons")), bind = "option", chooser = Players.You, remember = true))))))
    private val khans = Condition.RememberedOption("option", "Khans")
    private val dragons = Condition.RememberedOption("option", "Dragons")

    // CR 603.2b, 102.3: each opponent's combat in turn, a creature of the player whose turn it is
    @Test
    fun bastionSiege() = card(
        name = "Bastion Siege",
        cost = "{2}{W}{W}",
        type = "Enchantment",
        text = """
            As this enchantment enters, choose Khans or Dragons.
            • Khans — At the beginning of combat on your turn, put two +1/+1 counters on target creature you control.
            • Dragons — At the beginning of combat on each opponent's turn, tap target creature that player controls.
        """,
    ) parsesTo abilities(
        asEntersChooseKhansOrDragons,
        triggered(beginningOfCombatOnYourTurn, counters(target("creature"), 2),
            targets = listOf(slot("creature", creatureYouControl)), triggersOnlyIf = khans),
        triggered(stepBegins(TurnStep.BeginningOfCombat, PlayerFilter.Opponent), tapIt(target("creature")),
            targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.EventPlayer))))), triggersOnlyIf = dragons),
    )

    // CR 504.1, 603.2b (after the turn's draw), 601.2f, 611.3a (a static ability that is there only for Dragons)
    @Test
    fun cloisterSiege() = card(
        name = "Cloister Siege",
        cost = "{2}{U}",
        type = "Enchantment",
        text = """
            As this enchantment enters, choose Khans or Dragons.
            • Khans — At the beginning of your draw step, draw an additional card, then discard a card.
            • Dragons — Spells your opponents cast that target you or a permanent you control cost {2} more to cast.
        """,
    ) parsesTo abilities(
        asEntersChooseKhansOrDragons,
        triggered(stepBegins(TurnStep.Draw, PlayerFilter.You), draw(1), discard(1), triggersOnlyIf = khans),
        static(
            Mechanic.CostChange(
                and(spellFilter, opponents, ObjectFilter.Targets(objects = Objects.Each(and(permanentFilter, you)), players = Players.You)),
                CostChange.More(ManaCost.parse("{2}")!!, n(1)),
            ),
            condition = dragons,
        ),
    )

    // CR 611.2a, 305.1 (a land too); 603.6c, 603.10a (it leaves in any way, not only by dying)
    @Test
    fun garrisonSiege() = card(
        name = "Garrison Siege",
        cost = "{3}{R}",
        type = "Enchantment",
        text = """
            As this enchantment enters, choose Khans or Dragons.
            • Khans — At the beginning of your upkeep, exile the top card of your library. Until end of turn, you may play that card.
            • Dragons — Whenever a creature you control leaves the battlefield, this enchantment deals 1 damage to any target.
        """,
    ) parsesTo abilities(
        asEntersChooseKhansOrDragons,
        triggered(
            stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Zone.Exile, postBind = "exiled"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You)),
                Affected.Objects(Objects.Bound("exiled")), Duration.EndOfTurn)),
            triggersOnlyIf = khans,
        ),
        triggered(on(EventPattern.ZoneChange(creatureYouControl, from = Zone.Battlefield)), damage(1, toAny),
            targets = listOf(anyTarget), triggersOnlyIf = dragons),
    )

    // CR 603.2b, 119.3: you gain 2 life once, however many opponents lose life
    @Test
    fun mausoleumSiege() = card(
        name = "Mausoleum Siege",
        cost = "{3}{B}{B}",
        type = "Enchantment",
        text = """
            As this enchantment enters, choose Khans or Dragons.
            • Khans — At the beginning of your upkeep, return target creature card from your graveyard to your hand.
            • Dragons — At the beginning of your upkeep, each opponent loses 2 life and you gain 2 life.
        """,
    ) parsesTo abilities(
        asEntersChooseKhansOrDragons,
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), move(target("card"), Zone.Hand),
            targets = listOf(slot("card", inYourGraveyard(creature))), triggersOnlyIf = khans),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), loseLife(2, Players.Each(PlayerFilter.Opponent)), gainLife(2), triggersOnlyIf = dragons),
    )

    // ---- Counters

    // CR 614.1c; 122.5 (moving a counter), 601.2c: "a second target creature" is another creature than the first
    @Test
    fun durkhanTheUnyielding() = card(
        name = "Durkhan the Unyielding",
        cost = "{3}{W}",
        type = "Legendary Creature — Human Warrior",
        pt = "0/0",
        text = """
            Vigilance
            Durkhan enters with four +1/+1 counters on it.
            {1}{B/G}{B/G}: Move a +1/+1 counter from target creature onto a second target creature.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(p1p1, n(4))))),
        activated(manaCost("{1}{B/G}{B/G}"), doing(Effect.MoveCounters(target("creature"), target("second creature"), p1p1, n(1))),
            targets = listOf(slot("creature", creature), slot("second creature", creature).copy(distinctFrom = listOf("creature")))),
    )
}
