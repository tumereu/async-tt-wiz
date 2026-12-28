package arcanum.parser.sets.ktk

import arcanum.api.Affected
import arcanum.api.AttackTarget
import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** KTK chunk 05: extra turns skipped and given, damage from a chosen source prevented and dealt back, face-down creatures looked at, a creature
 * returned at random for a while, and one that returns attacking on the next turn. */
class KtkChunk05TurnsShieldsFaceDownTest {
    private val faceDown = ObjectFilter.HasStatus(Status.FaceDown)

    // CR 614.10, 500.7: every extra turn of every player is skipped; CR 614.1a, 614.6: exiled in place of the graveyard, then the extra turn
    @Test
    fun keelOfUnspentHours() = card(
        name = "Keel of Unspent Hours",
        cost = "{5}",
        type = "Legendary Artifact",
        text = """
            If a player would begin an extra turn, that player skips that turn instead.
            If Keel of Unspent Hours would be put into a graveyard from the battlefield, instead exile it and take an extra turn after this one.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.SkipExtraTurns, players = Players.Each(PlayerFilter.Any)),
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Graveyard),
            instead = Instructions(steps = listOf(move(Objects.Self, Zone.Exile), doing(Effect.ExtraTurn(Players.You)))))),
    )

    // CR 609.7a: the source is chosen as the spell resolves, not a target; CR 615.8: once; CR 615.5: the damage back is part of the prevention, not
    // a trigger, and as much as was prevented (CR 615.12: none of damage that can't be)
    @Test
    fun turningPalmRebuke() = card(
        name = "Turning Palm Rebuke",
        cost = "{R}{W}",
        type = "Instant",
        text = "The next time a source of your choice would deal damage to you this turn, prevent that damage. If damage is prevented this way, " +
            "Turning Palm Rebuke deals that much damage to that source's controller.",
    ) parsesTo abilities(
        spell(
            Step.Choose(
                Choice.Objects(or(inZone(Zone.Battlefield), and(inZone(Zone.Stack), ObjectFilter.Category(ObjectCategory.Spell)), inZone(Zone.Command)),
                    min = n(1), max = n(1), orReferredTo = true),
                bind = "source", chooser = Players.You),
            doing(Effect.ApplyMechanics(
                listOf(Mechanic.Prevention(
                    EventPattern.Damage(ObjectFilter.Is(Objects.Bound("source")), RecipientFilter(players = PlayerFilter.You)),
                    additional = Instructions(steps = listOf(
                        damage(Value.Bound("prevented"), Recipients(players = Players.ControllerOf(Objects.Bound("source")))))),
                    bind = "prevented")),
                affects = null, duration = Duration.EndOfTurn, uses = 1)),
        ),
    )

    // CR 401.5 (the top card), 708.5 (a face-down permanent of another player is looked at only where an effect allows it)
    @Test
    fun lensOfCandor() = card(
        name = "Lens of Candor",
        cost = "{1}",
        type = "Artifact",
        text = "You may look at the top card of your library and at face-down creatures you don't control any time.",
    ) parsesTo abilities(
        playerStatic(Mechanic.MayLookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true)),
            Mechanic.MayLookAt(Objects.Each(and(faceDown, creature, notYours)))),
    )

    // CR 701.20e: only the ability's controller sees it
    @Test
    fun hazeWhisperer() = card(
        name = "Haze Whisperer",
        cost = "{1}{G}",
        type = "Creature — Human Shaman",
        pt = "2/2",
        text = "{1}{U}: Look at target face-down creature.",
    ) parsesTo abilities(
        activated(manaCost("{1}{U}"), doing(Effect.LookAt(target("creature"), Players.You)), targets = listOf(slot("creature", and(faceDown, creature)))),
    )

    // CR 701.20c: at random, not chosen; CR 603.7: "your next end step" is only yours; CR 614.1a: wherever else it would go from the battlefield
    @Test
    fun zeraiLichRegent() {
        val returned = Objects.Bound("returned")
        card(
            name = "Zerai Lich Regent",
            cost = "{3}{B}{G}{U}",
            type = "Creature — Zombie Wizard",
            pt = "4/4",
            text = "At the beginning of your upkeep, you may pay {2}{B}. If you do, return a creature card at random from your graveyard to the battlefield. " +
                "It gains flying, trample, and haste. Exile that card at the beginning of your next end step. " +
                "If it would leave the battlefield, exile it instead of putting it anywhere else.",
        ) parsesTo abilities(
            triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
                Step.Pay(manaCost("{2}{B}"), payer = Players.You, bind = "paid"),
                ifThen(Condition.Did("paid"),
                    Step.Bind(Objects.Random(Objects.Each(inYourGraveyard(creature)), n(1)), "chosen"),
                    move(Objects.Bound("chosen"), Zone.Battlefield, postBind = "returned"),
                    doing(Effect.ApplyMechanics(listOf(has(Keyword.Flying, Keyword.Trample, Keyword.Haste)), Affected.Objects(returned), Duration.Indefinitely)),
                    delayed(yourEndStep, move(returned, Zone.Exile, postBind = "exiled")),
                    doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(
                        EventPattern.ZoneChange(ObjectFilter.Is(returned), from = Zone.Battlefield, notTo = Zone.Exile),
                        modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))), affects = null, duration = Duration.Indefinitely)))),
        )
    }

    // CR 400.7: the exiled card returns; CR 603.7b, 614.10a: in your next turn or not at all; CR 508.4: attacking what you choose
    @Test
    fun amblingShoreback() = card(
        name = "Ambling Shoreback",
        cost = "{3}{G}{G}",
        type = "Creature — Turtle",
        pt = "5/9",
        text = """
            Islandwalk (This creature can't be blocked as long as defending player controls an Island.)
            Whenever this creature attacks, exile it. Return it to the battlefield under your control tapped and attacking at the beginning of the declare attackers step on your next turn.
        """,
    ) parsesTo abilities(
        Keyword.Landwalk(sub("Island"), "Islandwalk"),
        triggered(attacksSelf,
            move(Objects.Self, Zone.Exile, postBind = "exiled"),
            doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.DeclareAttackers, PlayerFilter.You), Instructions(steps = listOf(
                doing(Effect.Move(Objects.Bound("exiled"), Destination(Zone.Battlefield, tapped = true, controller = Players.You, attacking = AttackTarget.Chosen),
                    postBind = "returned")))),
                duration = Duration.UntilEndOfYourNextTurn, laterTurn = true))),
    )
}
