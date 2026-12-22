package arcanum.parser.sets.thb

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** Chunk 09b: an artifact keeping a creature tapped while it stays tapped itself, a creature that stays tapped while you control a
 * Reflection, creatures rewarding the first spell cast on each opponent's turn, and a creature drawing for the Auras that were on a creature
 * that died. The invented names carry the oracle text of the real cards. */
class ThbChunk09bEffectsTest {
    private val firstSpellOnAnOpponentsTurn = Trigger.On(listOf(EventPattern.Cast(spellFilter, PlayerFilter.You)), nthThisTurn = 1)
    // reaudit2: "during each opponent's turn": the active player is an opponent, not merely "not your turn" (CR 800.4j: a turn going on after
    // its player left the game has no active player; CR 102.3: a teammate is no opponent)
    private val onAnOpponentsTurn = Condition.PlayerMatches(Players.Active, PlayerFilter.Opponent)

    // CR 502.3 + 701.26a (the untap step's choice); CR 611.2b (a "for as long as" effect: it ends once this artifact untaps or leaves, and
    // does nothing if this is already untapped as it resolves); CR 107.3a (X announced as the ability is activated)
    @Test
    fun spellbindingHarp() = card(
        name = "Spellbinding Harp",
        cost = "{3}",
        type = "Artifact",
        text = """
            You may choose not to untap this artifact during your untap step.
            {X}, {T}: Tap target creature with power X or less. It doesn't untap during its controller's untap step for as long as this artifact remains tapped.
        """,
    ) parsesTo abilities(
        static(Mechanic.MayChooseNotToUntap),
        Ability.Activated(cost(mana("{X}"), tap), Instructions(
            targets = listOf(slot("creature", and(creature, ObjectFilter.Power(Comparison.AtMost, Value.Announced("X"))))),
            steps = listOf(
                tapIt(target("creature")),
                doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
                    Duration.AsLongAs(Condition.ObjectMatches(Objects.Self, tapped)))),
            ),
            announced = listOf("X"),
        ), anyTime),
    )

    // CR 614.1c (enters tapped); CR 502.3 (the static is checked as the untap step untaps: while you control a Reflection it stays tapped)
    @Test
    fun eraliosSpellbound() = card(
        name = "Eralios, Spellbound",
        cost = "{2}{U}",
        type = "Legendary Creature — Human",
        pt = "2/3",
        text = """
            Eralios enters tapped.
            Eralios doesn't untap during your untap step if you control a Reflection.
            When Eralios enters, create a 3/2 blue Reflection creature token.
        """,
    ) parsesTo abilities(
        entersTapped,
        static(Mechanic.DoesntUntap, condition = Condition.Exists(and(sub("Reflection"), you), atLeast = 1)),
        triggered(entersSelf, create(creatureToken("Reflection", listOf(Color.Blue), 3, 2))),
    )

    // CR 603.2 (the first spell you cast that turn), CR 102.2 (any turn that isn't yours is an opponent's)
    @Test
    fun pitShowman() = card(
        name = "Pit Showman",
        cost = "{3}{R}",
        type = "Creature — Human Shaman",
        pt = "3/3",
        text = "Whenever you cast your first spell during each opponent's turn, put a +1/+1 counter on this creature.",
    ) parsesTo abilities(
        Ability.Triggered(firstSpellOnAnOpponentsTurn, Instructions(steps = listOf(counters(Objects.Self))), triggersOnlyIf = onAnOpponentsTurn),
    )

    // CR 603.2, 102.2; CR 115.4 (any target)
    @Test
    fun nightprowlManticore() = card(
        name = "Nightprowl Manticore",
        cost = "{2}{R}",
        type = "Enchantment Creature — Manticore",
        pt = "4/2",
        text = "Whenever you cast your first spell during each opponent's turn, this creature deals 1 damage to any target.",
    ) parsesTo abilities(
        Ability.Triggered(firstSpellOnAnOpponentsTurn, Instructions(targets = listOf(anyTarget), steps = listOf(damage(1, toAny))),
            triggersOnlyIf = onAnOpponentsTurn),
    )

    // CR 603.2, 102.2; CR 701.26a (tap or untap: chosen as it resolves)
    @Test
    fun barbedScorpionfish() = card(
        name = "Barbed Scorpionfish",
        cost = "{1}{U}",
        type = "Enchantment Creature — Fish",
        pt = "2/1",
        text = "Whenever you cast your first spell during each opponent's turn, you may tap or untap target nonland permanent.",
    ) parsesTo abilities(
        Ability.Triggered(firstSpellOnAnOpponentsTurn, Instructions(
            targets = listOf(slot("permanent", and(nonland, permanentFilter))),
            steps = listOf(Step.May(listOf(
                Step.Choose(Choice.Option(listOf("tap", "untap")), bind = "tapOrUntap", chooser = Players.You),
                Step.If(Condition.Chose("tapOrUntap", "tap"), then = listOf(tapIt(target("permanent"))), otherwise = listOf(untapIt(target("permanent")))),
            ), Players.You)),
        ), triggersOnlyIf = onAnOpponentsTurn),
    )

    // CR 603.2, 102.2
    @Test
    fun surfcrestHippocamp() = card(
        name = "Surfcrest Hippocamp",
        cost = "{2}{U}",
        type = "Enchantment Creature — Horse Fish",
        pt = "2/2",
        text = "Whenever you cast your first spell during each opponent's turn, draw a card.",
    ) parsesTo abilities(
        Ability.Triggered(firstSpellOnAnOpponentsTurn, Instructions(steps = listOf(draw(1))), triggersOnlyIf = onAnOpponentsTurn),
    )

    // CR 303.4 ("an enchanted creature": any creature with an Aura attached); CR 603.10a (a dies trigger looks back: the creature as it
    // last existed, with what was attached to it then); CR 608.2h (the Auras, gone to the graveyard by then, CR 704.5m, as they last
    // existed: only those you controlled count)
    @Test
    fun spitefulEidolon() = card(
        name = "Spiteful Eidolon",
        cost = "{B}",
        type = "Enchantment Creature — Spirit",
        pt = "1/2",
        text = """
            Lifelink
            Whenever an enchanted creature dies, draw a card for each Aura you controlled that was attached to it.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        triggered(on(EventPattern.ZoneChange(and(creature, ObjectFilter.Attached(attachments = sub("Aura"))), from = Zone.Battlefield, to = Zone.Graveyard)),
            doing(Effect.Draw(Players.You, Value.Count(Objects.AttachmentsOf(Objects.EventObject(EventRole.Before), and(sub("Aura"), you)))))),
    )
}
