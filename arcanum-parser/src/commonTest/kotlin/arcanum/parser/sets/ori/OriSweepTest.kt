package arcanum.parser.sets.ori

import arcanum.api.Ability
import arcanum.api.Instructions
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.TargetKind
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** ORI sweep: wordings beside the rules the set's fixes changed, read as themselves. */
class OriSweepTest {
    private val mastery = "Spell mastery — If there are two or more instant and/or sorcery cards in your graveyard,"

    private fun abilities(text: String, type: String = "Sorcery"): List<Ability> =
        OracleParser.parse(OracleCard("Ori Sweep Reader", "{1}", type, text, "1/1".takeIf { "Creature" in type })).abilities
    private fun instructions(text: String, type: String = "Sorcery"): Instructions = when (val a = abilities(text, type).first()) {
        is Ability.Spell -> a.instructions
        is Ability.Activated -> a.instructions
        is Ability.Triggered -> a.instructions
        else -> error("$text read as $a")
    }
    private fun json(filter: ObjectFilter) = Json.encodeToString(ObjectFilter.serializer(), filter)
    private val notThis = json(ObjectFilter.Not(ObjectFilter.Is(Objects.Self)))

    /** [text]'s "other" is other than [than], never other than the object it is printed on. */
    private fun otherThan(than: Objects, text: String, type: String = "Sorcery") {
        val read = instructions(text, type)
        val model = Json.encodeToString(Instructions.serializer(), read)
        assertFalse(notThis in model, "$text: other than this object in $model")
        assertTrue(json(ObjectFilter.Not(ObjectFilter.Is(than))) in model, "$text: not other than $than in $model")
    }

    // CR 608.2c: whatever is done to each other creature, counted or asked about, in the same paragraph or a later one
    @Test
    fun otherIsOtherThanTheTargetWhateverIsDone() = listOf(
        "Destroy target creature. Target player loses 2 life. Each other creature gets -1/-1 until end of turn.",
        "Target creature gets +2/+2 until end of turn.\nTarget player draws a card.\nEach other creature gets -1/-1 until end of turn.",
        "Goad target creature.\n$mastery goad each other creature you don't control.",
        "Target creature explores. Each other creature you control explores.",
        "Put a +1/+1 counter on target creature.\n$mastery double the number of +1/+1 counters on each other creature you control.",
        "Double the power of target creature until end of turn.\n$mastery double the power of each other creature you control until end of turn.",
        "Destroy target creature. You gain 1 life for each other creature you control.",
        "Destroy target creature.\n$mastery you gain 1 life for each other creature on the battlefield.",
        "Destroy target creature.\n$mastery for each other creature you control, create a 1/1 white Soldier creature token.",
        "Target creature gets +2/+2 until end of turn. Draw a card if you control another creature.",
        "Destroy target creature. If you control another creature, draw a card.",
        "Target creature gets +1/+1 until end of turn.\nEach other creature loses all abilities until end of turn.",
    ).forEach { otherThan(target("creature"), it) }

    // CR 608.2c, 700.2: a mode's own target
    @Test
    fun otherInAModeIsOtherThanTheModesTarget() = otherThan(target("creature"),
        "Choose one —\n• Target creature gets +2/+2 until end of turn. Each other creature gets -1/-1 until end of turn.\n• Draw a card.")

    // CR 608.2c, 115.3: other than both targets
    @Test
    fun otherAfterTwoTargetsIsOtherThanBoth() = otherThan(Objects.Union(listOf(target("creature"), target("second creature"))),
        "Target creature you control fights target creature you don't control. Each other creature gets -1/-1 until end of turn.")

    // CR 115.3, 601.2c: "another target" of a later paragraph is another than the earlier one's
    @Test
    fun anotherTargetOfALaterParagraphIsAnotherThanTheFirst() {
        val read = instructions("Destroy target creature.\n$mastery destroy another target creature.")
        assertEquals(listOf(slot("creature", creature), slot("second creature", creature).copy(distinctFrom = listOf("creature"))), read.targets.map { it.copy(span = null) })
        assertEquals(TargetKind.Objects(creature), read.targets.last().what)
    }

    // CR 608.2c: an ability of a permanent that is no creature, as a spell
    @Test
    fun otherCreaturesOfANoncreatureAreOtherThanTheTarget() {
        otherThan(target("creature"), "[+1]: Target creature gets +2/+2 until end of turn. Each other creature gets -1/-1 until end of turn.", "Legendary Planeswalker — Vess")
        otherThan(target("creature"), "When this enchantment enters, destroy target creature. Each other creature gets -1/-1 until end of turn.", "Enchantment")
        otherThan(target("creature"), "{T}: Tap target creature. Put a +1/+1 counter on each other creature.", "Artifact")
        otherThan(target("creature"), "I — Target creature gets +2/+2 until end of turn. Each other creature gets -1/-1 until end of turn.\nII — Draw a card.", "Enchantment — Saga")
    }

    // CR 109.5: what is really other than this object stays so: a creature's own ability, another spell, a granted ability's "another"
    @Test
    fun otherThanThisStaysSo() {
        listOf(
            "When this creature enters, target creature gets +2/+2 until end of turn. Each other creature gets -1/-1 until end of turn." to "Creature — Elf",
            "Destroy target creature. If you've cast another spell this turn, draw a card." to "Sorcery",
            "Target creature gains \"{T}: This creature fights another target creature\" until end of turn." to "Sorcery",
        ).forEach { (text, type) ->
            assertTrue(notThis in Json.encodeToString(Instructions.serializer(), instructions(text, type)), text)
        }
    }

    // CR 109.5, 509.1b: a predicate for any subject; what isn't a kind of creature isn't guessed
    @Test
    fun canBlockOnlyReadsItsSubjectAndKind() {
        assertEquals(listOf(static(arcanum.api.Mechanic.CanBlockOnly(and(creature, power(arcanum.api.Comparison.AtMost, 2))), has(arcanum.api.Keyword.Reach))),
            abilities("This creature can block only creatures with power 2 or less and has reach.", "Creature — Elf").map { (it as Ability.Static).copy(text = null) })
        listOf("This creature can block only an additional creature each combat.", "Each creature can block only creatures with flying and creatures with reach.").forEach {
            assertTrue(abilities(it, "Creature — Elf").single() is Ability.Unparsed, it)
        }
    }

    // CR 109.5: "doesn't control" denies the whole list; two kinds joined by "and" aren't guessed
    @Test
    fun eachOpponentWhoDoesntControlEitherKind() {
        val model = Json.encodeToString(Instructions.serializer(), instructions("Each opponent who doesn't control an Elf or a Goblin loses 2 life."))
        assertTrue(""""type":"not","condition":{"type":"exists","filter":{"type":"and","all":[${json(or(sub("Elf"), sub("Goblin")))}""" in model, model)
        assertTrue(abilities("Each opponent who controls a creature and an artifact loses 2 life.").single() is Ability.Unparsed)
    }
}
