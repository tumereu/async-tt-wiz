package arcanum.parser.sets.grn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** GRN fixes: a copy of a spell that targets only this creature for another creature you control that the spell could target, and
 * targets of a creature type chosen as the spell is cast. The test cards are invented, with the real cards' oracle text. */
class GrnFixesTest {
    private val thatSpell = Objects.EventObject(EventRole.Object)

    // CR 115.9c: a spell that targets only this creature; CR 603.4: the intervening "if" counts the other creatures you control that spell
    // could target (CR 707.10d: a legal target for each of its targets); one of them is chosen as it resolves (CR 608.2d), and every target
    // of the copy is that creature (CR 707.10e)
    @Test
    fun beamsplitterMage() {
        val couldTarget = and(another, creature, you, ObjectFilter.CouldBeTargetedBy(thatSpell))
        card(
            name = "Beamfork Savant",
            cost = "{U}{R}",
            type = "Creature — Vedalken Wizard",
            pt = "2/2",
            text = "Whenever you cast an instant or sorcery spell that targets only this creature, if you control one or more other creatures that spell could target, choose one of those creatures. Copy that spell. The copy targets the chosen creature.",
        ) parsesTo abilities(
            triggered(youCast(and(or(instant, sorcery), spellFilter, ObjectFilter.SingleTarget(ObjectFilter.Is(Objects.Self), distinct = true))),
                Step.Choose(Choice.Objects(couldTarget, n(1), n(1)), bind = "chosen", chooser = Players.You),
                doing(Effect.CopySpell(thatSpell, controller = Players.You, newTargets = false, forEachCouldTarget = Objects.Bound("chosen"))),
                interveningIf = Condition.Exists(couldTarget, atLeast = 1)),
        )
    }

    // CR 601.2b, 601.2c: X is announced, then the creature type chosen, then exactly X targets of that type (CR 115.1); CR 608.2b: a target no
    // longer of that type as it resolves is illegal; CR 400.3: each to its owner's hand
    @Test
    fun selectiveSnare() = card(
        name = "Choosy Net",
        cost = "{X}{U}",
        type = "Sorcery",
        text = "Return X target creatures of the creature type of your choice to their owner's hand.",
    ) parsesTo abilities(
        Ability.Spell(Instructions(
            targets = listOf(TargetSlot("creatures", TargetKind.Objects(and(creature, ObjectFilter.Sub(SubtypeRef.Chosen("type")))),
                min = Value.Announced("X"), max = Value.Announced("X"))),
            steps = listOf(move(target("creatures"), Zone.Hand)),
            announced = listOf("X"),
            announcedChoices = listOf(AnnouncedChoice(Choice.CreatureType, "type")))),
    )

    // CR 601.2c: the same wording with up to three targets from your graveyard (Aphetto Dredging's): the type is chosen as the spell is cast,
    // before the targets, not as it resolves (read before as a type chosen on resolution while the targets read the source's memory)
    @Test
    fun aphettoDredging() = card(
        name = "Kinfolk Dredge",
        cost = "{3}{B}",
        type = "Sorcery",
        text = "Return up to three target creature cards of the creature type of your choice from your graveyard to your hand.",
    ) parsesTo abilities(
        Ability.Spell(Instructions(
            targets = listOf(slot("cards", and(inYourGraveyard(creature), ObjectFilter.Sub(SubtypeRef.Chosen("type"))), min = 0, max = 3)),
            steps = listOf(move(target("cards"), Zone.Hand)),
            announcedChoices = listOf(AnnouncedChoice(Choice.CreatureType, "type")))),
    )
}
