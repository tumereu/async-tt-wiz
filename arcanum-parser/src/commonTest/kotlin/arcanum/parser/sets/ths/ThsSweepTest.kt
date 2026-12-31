package arcanum.parser.sets.ths

import arcanum.api.Ability
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TokenSpec
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.OracleParser
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test
import kotlin.test.assertEquals

/** THS sweep: siblings of the bugs the set's chunks found in the parser. */
class ThsSweepTest {
    private val each = Objects.Bound("each")
    private val itsController = Players.ControllerOf(each)

    private fun sorcery(name: String, text: String, vararg steps: Step, targets: List<arcanum.api.TargetSlot> = emptyList()) =
        card(name = name, cost = "{1}{R}", type = "Sorcery", text = text) parsesTo abilities(spell(*steps, targets = targets))
    private fun forEach(objects: Objects, vararg steps: Step, together: Boolean = true) =
        Step.ForEach(Each.Objects(objects), bind = "each", steps = steps.toList(), together = together)

    // ---- "For each <object> ..., that <object>'s controller ...": the same player as "its controller" (chunk 05)

    // CR 108.4a, 608.2h: by who last controlled the artifact, not by the exiled card's owner
    @Test
    fun thatArtifactsControllerAfterAnExile() = sorcery("Levy on the Forges", "Exile all artifacts. For each artifact exiled this way, that artifact's controller creates a Treasure token.",
        Step.Do(Effect.Move(Objects.Each(artifact), Destination(Zone.Exile), preBind = "permanent", arrivedOnly = true)),
        forEach(Objects.Bound("permanent"), Step.Do(Effect.CreateToken(TokenSpec.Predefined("Treasure"), n(1), itsController))))

    // CR 608.2c
    @Test
    fun thatCreaturesOwnerAfterADestruction() = sorcery("Tithe of the Quiet Fields", "Destroy all creatures. For each creature destroyed this way, that creature's owner gains 2 life.",
        Step.Do(Effect.Destroy(Objects.Each(creature), preBind = "destroyed")),
        forEach(Objects.Bound("destroyed"), gainLife(2, Players.OwnerOf(each))))

    // CR 608.2c
    @Test
    fun thatArtifactsControllerOnTheBattlefield() = sorcery("Audit of the Forges", "For each artifact, that artifact's controller loses 1 life.",
        forEach(Objects.Each(artifact), loseLife(1, itsController)))

    // CR 608.2c: in an activated and a triggered ability
    @Test
    fun itsControllerInOtherAbilities() {
        val steps = arrayOf(Step.Do(Effect.Destroy(Objects.Each(artifact), preBind = "destroyed")), forEach(Objects.Bound("destroyed"), draw(1, itsController)))
        val text = "all artifacts. For each artifact destroyed this way, its controller draws a card."
        card(name = "Rust-Handed Shrine", cost = "{3}", type = "Enchantment", text = "{T}: Destroy $text") parsesTo
            abilities(activated(arcanum.api.Cost(listOf(arcanum.api.CostPart.TapSelf)), *steps))
        card(name = "Rust-Handed Idol", cost = "{3}", type = "Enchantment", text = "When this enchantment enters, destroy $text") parsesTo
            abilities(triggered(entersSelf, *steps))
    }

    // ---- "Tap each <noun>. It ...": each of them, never this object (chunk 06c's "and it doesn't untap")

    private val attackedThisTurn = and(creature, ObjectFilter.ThisTurn(arcanum.api.EventPattern.Attack(ObjectFilter.Any)))
    private fun held(objects: Objects) = Step.Do(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), arcanum.api.Affected.Objects(objects),
        Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(objects))))
    private fun tapped(group: ObjectFilter, vararg then: Step) =
        arrayOf(Step.Bind(Objects.Each(group), "those"), tapIt(Objects.Bound("those")), forEach(Objects.Bound("those"), *then))

    // CR 608.2c, 502.3
    @Test
    fun eachTappedCreatureDoesntUntap() {
        sorcery("Weariness of the March", "Tap each creature that attacked this turn. It doesn't untap during its controller's next untap step.", *tapped(attackedThisTurn, held(each)))
        sorcery("Weariness of the Host", "Tap each creature that attacked this turn and it doesn't untap during its controller's next untap step.", *tapped(attackedThisTurn, held(each)))
    }

    // CR 608.2c: in an activated ability "it" isn't the permanent that has it
    @Test
    fun eachUntappedCreatureGainsHaste() {
        card(name = "Drummer of the Dawn Host", cost = "{1}{R}", type = "Creature — Satyr", pt = "2/2",
            text = "{T}: Untap each other creature you control. It gains haste until end of turn.") parsesTo
            abilities(activated(arcanum.api.Cost(listOf(arcanum.api.CostPart.TapSelf)),
                Step.Bind(Objects.Each(and(another, creatureYouControl)), "those"), untapIt(Objects.Bound("those")),
                forEach(Objects.Bound("those"), gains(each, arcanum.api.Keyword.Haste), together = false)))
    }

    // ---- the sentences after a delayed trigger's (chunk 06a)

    /** The phrase of each slot of the abilities [text] reads as. */
    private fun phrases(type: String, text: String, pt: String? = null): List<String?> =
        OracleParser.parse(card(name = "Rite of the Sweep", cost = "{1}{R}", type = type, text = text, pt = pt)).abilities.flatMap { ability ->
            val (said, instructions) = when (ability) {
                is Ability.Spell -> ability.text to ability.instructions
                is Ability.Activated -> ability.text to ability.instructions
                is Ability.Triggered -> ability.text to ability.instructions
                is Ability.Unparsed -> error("unread: ${ability.text}")
                else -> null to null
            }
            instructions?.targets.orEmpty().map { it.span?.of(said!!) }
        }

    private val dies = "Target creature gets +1/+0 until end of turn. When that creature dies this turn, draw a card. Target opponent loses 1 life."

    // CR 601.2c, 603.7a: the target of a later sentence is the spell's or ability's own, chosen as it is cast, activated or put on the Stack
    @Test
    fun aTargetAfterWhenThatCreatureDies() {
        assertEquals(listOf<String?>("Target creature", "Target opponent"), phrases("Instant", dies))
        assertEquals(listOf<String?>("Target creature", "Target opponent"), phrases("Creature — Satyr", "{T}: $dies", "1/1"))
        assertEquals(listOf<String?>("target creature", "Target opponent"),
            phrases("Creature — Satyr", "Whenever this creature attacks, ${dies.replaceFirstChar { it.lowercase() }}", "1/1"))
    }

    // CR 603.7a: "If you do" goes on with the delayed trigger, and its own target isn't the spell's
    @Test
    fun whatBelongsToTheDelayedTriggerStaysWithIt() {
        assertEquals(listOf<String?>("Target creature", "target land"), phrases("Instant",
            "Target creature gets +2/+0 until end of turn. When that creature dies this turn, you may draw a card. If you do, discard a card. Destroy target land."))
        assertEquals(listOf<String?>("Target creature", "target land"), phrases("Instant",
            "Target creature gets +1/+0 until end of turn. When that creature dies this turn, destroy target artifact. Destroy target land."))
    }

    // CR 601.2c, 603.7b
    @Test
    fun aTargetAfterAWheneverSentence() {
        assertEquals(listOf<String?>("target creature an opponent controls", "Target creature you control"), phrases("Instant",
            "Choose target creature an opponent controls. Whenever that creature deals damage this turn, you gain 3 life. Target creature you control gets +1/+1 until end of turn."))
        assertEquals(listOf<String?>("Target creature"), phrases("Instant", "Whenever you cast a spell this turn, draw a card. Target creature gains haste until end of turn."))
    }

    // CR 603.11: two triggers printed in one line each have the place of their own target
    @Test
    fun linkedTriggersOfOneLine() = assertEquals(listOf<String?>("target opponent", "target creature"), phrases("Enchantment",
        "Reveal the first card you draw on each of your turns. Whenever you reveal a creature card this way, target opponent loses 2 life. " +
            "Whenever you reveal a land card this way, untap target creature."))

    // ---- "that <noun>'s controller" after a target named by a subtype only (chunk 09)

    private fun burns(name: String, verb: String, subtype: String, said: String, does: (Objects) -> Step) = sorcery(name,
        "${verb.replace("*", "target $subtype")}. $name deals 2 damage to that $said's controller.",
        does(target(subtype)), damage(2, arcanum.api.Recipients(players = Players.ControllerOf(target(subtype)))), targets = listOf(slot(subtype, sub(subtype))))

    // CR 608.2c: the target itself, whether or not it was destroyed (CR 702.12b)
    @Test
    fun theControllerOfATargetNamedByItsSubtype() {
        burns("Toppling Blast", "Destroy *", "Wall", "Wall") { destroy(it) }
        burns("Toppling Quake", "Destroy *", "Wall", "creature") { destroy(it) }
        burns("Shattering Blast", "Destroy *", "Equipment", "Equipment") { destroy(it) }
        burns("Unweaving Blast", "Destroy *", "Aura", "Aura") { destroy(it) }
        burns("Gate-Breaking Blast", "Destroy *", "Gate", "land") { destroy(it) }
    }

    // CR 608.2c, 608.2h: moved instead of destroyed: who last controlled it
    @Test
    fun theControllerOfAMovedTarget() {
        burns("Banishing Blast", "Exile *", "Mountain", "land") { move(it, Zone.Exile) }
        burns("Scouring Blast", "Exile *", "Goblin", "creature") { move(it, Zone.Exile) }
        burns("Receding Blast", "Return * to its owner's hand", "Mountain", "land") { move(it, Zone.Hand) }
        burns("Burying Blast", "Put * on top of its owner's library", "Mountain", "land") { move(it, Zone.Library, position = 0) }
        burns("Wearying Blast", "Tap *", "Mountain", "land") { tapIt(it) }
    }
}
