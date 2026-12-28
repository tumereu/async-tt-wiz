package arcanum.parser.sets.ori

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.none
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic Origins chunk 13: cards whose model the audit doubted; each was a false alarm, played in the scenarios. */
class OriChunk13AuditTest {
    // CR 305.6: the mana ability is intrinsic to the land type; the reminder text reads as nothing
    @Test
    fun tidewashedIsle() = card(name = "Tidewashed Isle", cost = null, type = "Basic Land — Island", text = "({T}: Add {U}.)") parsesTo none

    // CR 305.6
    @Test
    fun sunkenMire() = card(name = "Sunken Mire", cost = null, type = "Basic Land — Swamp", text = "({T}: Add {B}.)") parsesTo none

    // CR 105.4, 106.1: a colour choice without a list is of all five colours
    @Test
    fun fallenStarShard() = card(
        name = "Fallen Star Shard",
        cost = "{5}",
        type = "Artifact",
        text = """
            When this artifact enters, it deals 2 damage to any target.
            {T}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, damage(2, toAny), targets = listOf(anyTarget)),
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(anyOneColor(1)), Players.You))),
    )

    // CR 106.6, 603.7a, 707.10c: newTargets offers its controller the choice, who may leave the targets as they are
    @Test
    fun emberglassSpectacles() = card(
        name = "Emberglass Spectacles",
        cost = "{5}",
        type = "Legendary Artifact",
        text = "{T}: Add {R}. When that mana is spent to cast a red instant or sorcery spell, copy that spell and you may choose new targets for the copy.",
    ) parsesTo abilities(
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{R}")!!), whenSpent = Instructions(steps = listOf(
            ifThen(Condition.ObjectMatches(Objects.EventObject(EventRole.Object), or(redSpell(instant), redSpell(sorcery))),
                doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), Players.You, newTargets = true)))))), Players.You))),
    )

    private fun redSpell(type: ObjectFilter) = and(ObjectFilter.OfColor(ColorRef.Literal(Color.Red)), type, spellFilter)
}
