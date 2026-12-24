package arcanum.parser.sets.emn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Eldritch Moon chunk 05: transforming double-faced cards (CR 701.27, 712), most of them by paying mana. */
class EmnChunk05TransformTest {
    private val wizard = sub("Wizard")
    private val wizardToken = creatureToken("Human Wizard", listOf(Color.Blue), 1, 1)
    /** "Creatures with power less than this creature's power can't block it." (CR 509.1b) */
    private val smallerCantBlock = static(Mechanic.CantBeBlockedBy(and(creature, ObjectFilter.Power(Comparison.Less, power(Objects.Self)))))

    /** "add … at the beginning of your next main phase this turn": a delayed trigger that triggers once (it doesn't repeat), if this turn has
     * another main phase (CR 505.1, 603.7b). */
    private fun nextMainPhaseThisTurn(mana: String) = doing(Effect.CreateDelayedTrigger(
        Trigger.On(listOf(EventPattern.StepBegins(TurnStep.PrecombatMain, PlayerFilter.You), EventPattern.StepBegins(TurnStep.PostcombatMain, PlayerFilter.You))),
        Instructions(steps = listOf(doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse(mana)!!)), Players.You)))),
        duration = Duration.EndOfTurn, repeats = false))

    // CR 603.7b, 505.1
    @Test
    fun stormcoilConduit() = cardFaces(Layout.Transform,
        card(
            name = "Stormcoil Conduit",
            cost = "{2}{R}",
            type = "Creature — Werewolf Horror",
            pt = "2/3",
            text = """
                Whenever this creature attacks, add {R} at the beginning of your next main phase this turn.
                {3}{R}{R}: Transform this creature.
            """,
        ) to abilities(
            triggered(attacksSelf, nextMainPhaseThisTurn("{R}")),
            activated(manaCost("{3}{R}{R}"), transformSelf),
        ),
        card(
            name = "Voidcoil Conduit",
            cost = null,
            type = "Creature — Eldrazi Werewolf",
            pt = "5/4",
            text = "Whenever this creature attacks, add {C}{C} at the beginning of your next main phase this turn.",
        ) to abilities(
            triggered(attacksSelf, nextMainPhaseThisTurn("{C}{C}")),
        ),
    )

    // CR 603.4 (each player, you included), 605.1a (a mana ability that also makes each player lose life)
    @Test
    fun tidewrackFragment() = cardFaces(Layout.Transform,
        card(
            name = "Tidewrack Fragment",
            cost = "{3}",
            type = "Artifact",
            text = """
                This artifact enters tapped.
                {T}: Add one mana of any color. Each player loses 1 life.
                At the beginning of your upkeep, if each player has 10 or less life, transform this artifact.
            """,
        ) to abilities(
            entersTapped,
            activated(cost(tap), doing(Effect.AddMana(ManaProduction(anyOneColor(1)), Players.You)), loseLife(1, Players.Each(PlayerFilter.Any))),
            triggered(yourUpkeep, transformSelf,
                interveningIf = Condition.Not(Condition.PlayerExists(PlayerFilter.Life(Comparison.Greater, n(10)), atLeast = 1))),
        ),
        card(
            name = "Radiance of the Drowned Moon",
            cost = null,
            type = "Creature — Eldrazi Reflection",
            pt = "1/4",
            text = """
                Flying, deathtouch
                Whenever this creature attacks, each opponent loses 3 life.
            """,
        ) to abilities(
            Keyword.Flying,
            Keyword.Deathtouch,
            triggered(attacksSelf, loseLife(3, Players.Each(PlayerFilter.Opponent))),
        ),
    )

    // CR 608.2c: the Wizards are counted after the token is made; the back face's bonus is for each Wizard, tokens or not
    @Test
    fun docentOfCarapaces() = cardFaces(Layout.Transform,
        card(
            name = "Docent of Carapaces",
            cost = "{3}{U}{U}",
            type = "Creature — Insect Horror",
            pt = "5/4",
            text = """
                Flying
                Whenever you cast an instant or sorcery spell, create a 1/1 blue Human Wizard creature token. Then if you control three or more Wizards, transform this creature.
            """,
        ) to abilities(
            Keyword.Flying,
            triggered(youCast(or(instant, sorcery)), create(wizardToken), ifThen(Condition.Exists(and(wizard, you), atLeast = 3), transformSelf)),
        ),
        card(
            name = "Closing Iteration",
            cost = null,
            type = "Creature — Eldrazi Insect",
            pt = "6/5",
            text = """
                Flying
                Wizards you control get +2/+1 and have flying.
                Whenever you cast an instant or sorcery spell, create a 1/1 blue Human Wizard creature token.
            """,
        ) to abilities(
            Keyword.Flying,
            static(pt(2, 1), has(Keyword.Flying), affects = Objects.Each(and(wizard, you))),
            triggered(youCast(or(instant, sorcery)), create(wizardToken)),
        ),
    )

    // CR 509.1b
    @Test
    fun fogbrakeProwler() = cardFaces(Layout.Transform,
        card(
            name = "Fogbrake Prowler",
            cost = "{G}",
            type = "Creature — Werewolf Horror",
            pt = "2/1",
            text = "{4}{G}: Transform this creature.",
        ) to abilities(
            activated(manaCost("{4}{G}"), transformSelf),
        ),
        card(
            name = "Sinewed Stalker",
            cost = null,
            type = "Creature — Eldrazi Werewolf",
            pt = "4/4",
            text = "This creature can't be blocked by more than one creature.",
        ) to abilities(
            static(Mechanic.MaximumBlockers(1)),
        ),
    )

    // CR 603.2b, 513.1 ("the end step": of every player's turn), 603.4 (the life gained this turn added up)
    @Test
    fun solitaryOutrider() = cardFaces(Layout.Transform,
        card(
            name = "Solitary Outrider",
            cost = "{1}{W}",
            type = "Creature — Human Knight",
            pt = "1/1",
            text = """
                First strike, lifelink
                At the beginning of the end step, if you gained 3 or more life this turn, transform this creature.
            """,
        ) to abilities(
            Keyword.FirstStrike,
            Keyword.Lifelink,
            triggered(stepBegins(TurnStep.End, PlayerFilter.Any), transformSelf,
                interveningIf = Condition.HappenedThisTurn(EventPattern.GainLife(PlayerFilter.You), atLeast = 3, measure = Measure.Amount)),
        ),
        card(
            name = "Those Who Ride as One",
            cost = null,
            type = "Creature — Eldrazi Horror",
            pt = "4/4",
            text = "First strike, trample, lifelink",
        ) to abilities(Keyword.FirstStrike, Keyword.Trample, Keyword.Lifelink),
    )

    // CR 509.1b, 510.2
    @Test
    fun keeningHowler() = cardFaces(Layout.Transform,
        card(
            name = "Keening Howler",
            cost = "{2}{G}",
            type = "Creature — Werewolf Horror",
            pt = "3/1",
            text = """
                Creatures with power less than this creature's power can't block it.
                {5}{G}: Transform this creature.
            """,
        ) to abilities(
            smallerCantBlock,
            activated(manaCost("{5}{G}"), transformSelf),
        ),
        card(
            name = "Keening Chorus",
            cost = null,
            type = "Creature — Eldrazi Werewolf",
            pt = "3/5",
            text = """
                Creatures with power less than this creature's power can't block it.
                Whenever this creature deals combat damage to a player, create a 3/2 colorless Eldrazi Horror creature token.
            """,
        ) to abilities(
            smallerCantBlock,
            triggered(combatDamageToAPlayer, create(eldraziHorror)),
        ),
    )

    // CR 115.1d (none, one or two targets), 120.3e
    @Test
    fun cinderpeltWerewolf() = cardFaces(Layout.Transform,
        card(
            name = "Cinderpelt Werewolf",
            cost = "{2}{R}{R}",
            type = "Creature — Werewolf Horror",
            pt = "3/2",
            text = """
                When this creature enters, it deals 1 damage to each of up to two target creatures.
                {4}{R}{R}: Transform this creature.
            """,
        ) to abilities(
            triggered(entersSelf, damage(1, toObjects(target("creatures"))), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
            activated(manaCost("{4}{R}{R}"), transformSelf),
        ),
        card(
            name = "Cinderburst Dreadwolf",
            cost = null,
            type = "Creature — Eldrazi Werewolf",
            pt = "6/4",
            text = "Whenever this creature attacks, it deals 2 damage to any target.",
        ) to abilities(
            triggered(attacksSelf, damage(2, toAny), targets = listOf(anyTarget)),
        ),
    )

    // CR 509.1a, 509.1c
    @Test
    fun briarclawWerewolf() = cardFaces(Layout.Transform,
        card(
            name = "Briarclaw Werewolf",
            cost = "{2}{G}{G}",
            type = "Creature — Werewolf Horror",
            pt = "2/4",
            text = """
                This creature can block an additional creature each combat.
                {6}{G}: Transform this creature.
            """,
        ) to abilities(
            static(Mechanic.CanBlockAdditional(1)),
            activated(manaCost("{6}{G}"), transformSelf),
        ),
        card(
            name = "Strangling Entangler",
            cost = null,
            type = "Creature — Eldrazi Werewolf",
            pt = "4/6",
            text = """
                Vigilance
                This creature must be blocked if able.
                This creature can block an additional creature each combat.
            """,
        ) to abilities(
            Keyword.Vigilance,
            static(Mechanic.MustBeBlocked),
            static(Mechanic.CanBlockAdditional(1)),
        ),
    )

    // CR 605.1a, 702.3b
    @Test
    fun chainedThornwolf() = cardFaces(Layout.Transform,
        card(
            name = "Chained Thornwolf",
            cost = "{1}{G}",
            type = "Creature — Werewolf Horror",
            pt = "1/2",
            text = """
                Defender
                {T}: Add {G}.
                {5}{G}{G}: Transform this creature.
            """,
        ) to abilities(
            Keyword.Defender,
            addOne("{G}"),
            activated(manaCost("{5}{G}{G}"), transformSelf),
        ),
        card(
            name = "Thornwood Abomination",
            cost = null,
            type = "Creature — Eldrazi Werewolf",
            pt = "4/6",
            text = "{T}: Add {C}{C}.",
        ) to abilities(addOne("{C}{C}")),
    )

    // CR 611.2a, 613.4c
    @Test
    fun packShunnedOutcast() = cardFaces(Layout.Transform,
        card(
            name = "Pack-Shunned Outcast",
            cost = "{4}{R}",
            type = "Creature — Werewolf Horror",
            pt = "4/4",
            text = """
                Trample
                {R}: This creature gets +1/-1 until end of turn.
                {5}{R}{R}: Transform this creature.
            """,
        ) to abilities(
            Keyword.Trample,
            activated(manaCost("{R}"), pump(Objects.Self, 1, -1)),
            activated(manaCost("{5}{R}{R}"), transformSelf),
        ),
        card(
            name = "Throngpack Kindred",
            cost = null,
            type = "Creature — Eldrazi Werewolf",
            pt = "5/7",
            text = """
                Trample
                {1}: This creature gets +1/+0 until end of turn.
            """,
        ) to abilities(
            Keyword.Trample,
            activated(manaCost("{1}"), pump(Objects.Self, 1, 0)),
        ),
    )

    // CR 115.1d, 611.2c: the creatures you control as it resolves gain trample, with no target chosen too
    @Test
    fun swellingMoon() = card(
        name = "Swelling Moon",
        cost = "{1}{G}",
        type = "Instant",
        text = "Transform up to one target Werewolf you control. Creatures you control gain trample until end of turn.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Transform(target("Werewolf"))),
            gains(Objects.Each(creatureYouControl), Keyword.Trample),
            targets = listOf(slot("Werewolf", and(sub("Werewolf"), you), min = 0)),
        ),
    )
}
