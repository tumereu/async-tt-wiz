package arcanum.parser.sets.kld

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** KLD sweep: wordings beside the rules the set widened, read as themselves or kept unread. */
class KldSweepTest {
    private fun read(text: String, type: String = "Creature — Human"): Ability =
        OracleParser.parse(OracleCard("Kld Sweep Reader", "{1}", type, text, "1/1".takeIf { "Creature" in type })).abilities.single()
            .let { if (it is Ability.Static) it.copy(text = null) else it }
    private fun steps(text: String, type: String = "Creature — Human"): List<Step> = when (val a = read(text, type)) {
        is Ability.Triggered -> a.instructions.steps
        is Ability.Spell -> a.instructions.steps
        is Ability.Activated -> a.instructions.steps
        else -> error("$text read as $a")
    }
    private fun unread(text: String, type: String = "Creature — Human") {
        val read = OracleParser.parse(OracleCard("Kld Sweep Reader", "{1}", type, text, "1/1".takeIf { "Creature" in type })).abilities
        assertTrue(read.any { it is Ability.Unparsed }, "$text read as $read")
    }

    // CR 208.1: "the greatest … or tied for the greatest" of any noun is one of yours at least as great as all, never a comparison of two groups
    @Test
    fun theGreatestIsOneOfYours() {
        fun condition(noun: ObjectFilter, number: (Value) -> ObjectFilter, property: NumericProperty) = Condition.Exists(
            and(noun, you, number(Value.Of(property, Objects.Each(noun), Combine.Greatest))), atLeast = 1)
        val upkeep = "At the beginning of your upkeep, if you control the"
        assertEquals(condition(creature, { ObjectFilter.Toughness(Comparison.AtLeast, it) }, NumericProperty.Toughness),
            (read("$upkeep creature with the greatest toughness or tied for the greatest toughness, draw a card.") as Ability.Triggered).interveningIf)
        assertEquals(condition(enchantment, { ObjectFilter.ManaValue(Comparison.AtLeast, it) }, NumericProperty.ManaValue),
            (read("$upkeep enchantment with the greatest mana value or tied for the greatest mana value, draw a card.") as Ability.Triggered).interveningIf)
        unread("$upkeep creature with the greatest power or tied for the greatest toughness, draw a card.")
    }

    // CR 110.1, 112.1: a spell you control is on the Stack, not a permanent
    @Test
    fun aSpellPutIntoAGraveyardIsNoPermanent() {
        val fromBattlefield = { a: Ability -> ((a as? Ability.Triggered)?.trigger as? arcanum.api.Trigger.On)?.events.orEmpty()
            .any { (it as? EventPattern.ZoneChange)?.from == Zone.Battlefield } }
        listOf("a spell you control", "an instant spell you control", "a creature spell an opponent controls").forEach { subject ->
            val a = OracleParser.parse(OracleCard("Kld Sweep Reader", "{1}", "Artifact", "Whenever $subject is put into a graveyard, you gain 1 life.")).abilities.single()
            assertTrue(!fromBattlefield(a), "$subject: $a")
        }
        assertTrue(fromBattlefield(read("Whenever a creature an opponent controls is put into a graveyard, you gain 1 life.")))
    }

    // CR 603.10a: a trigger of this creature leaving, wherever it goes, reads the number it last had
    @Test
    fun leavingReadsTheLastNumber() = assertEquals(
        listOf<Step>(doing(Effect.LoseLife(Players.Target("player"), toughness(Objects.EventObject(EventRole.Before))))),
        steps("When this creature leaves the battlefield, target player loses life equal to this creature's toughness."))

    // CR 702.122b, 702.171c: crewing alone; "during your main phase" is a condition of it; another creature's crewing isn't this one's
    @Test
    fun crewingAloneAndItsCondition() {
        val crews = on(EventPattern.Tap(isSelf, forCost = Keyword.Crew.Kind))
        val plain = read("Whenever this creature crews a Vehicle, this creature gets +1/+1 until end of turn.") as Ability.Triggered
        assertEquals(crews, plain.trigger)
        assertEquals(listOf(pump(Objects.Self, 1, 1)), plain.instructions.steps)
        val main = read("Whenever this creature crews a Vehicle during your main phase, that Vehicle gains flying until end of turn.") as Ability.Triggered
        assertEquals(crews, main.trigger)
        assertTrue(main.triggersOnlyIf != null || main.interveningIf != null)
        assertEquals(listOf(gains(Objects.EventObject(EventRole.Source), Keyword.Flying)), main.instructions.steps)
    }

    // CR 613.4c: each one of the group while it is one itself, "other" leaving this one out
    @Test
    fun eachOtherWhileItIsOne() = assertEquals<Ability>(
        static(pt(1, 1), affects = Objects.Each(and(another, vehicle, you, creature))),
        read("Each other Vehicle you control gets +1/+1 as long as it's a creature.", "Artifact — Vehicle"))

    // CR 608.2d: a group of any controller; a single object or a target isn't read as one
    @Test
    fun youMayHaveAGroupGet() {
        assertEquals(listOf<Step>(Step.May(listOf(pump(Objects.Each(creatureOpponentControls), -1, -1)), Players.You)),
            steps("When this creature enters, you may have creatures your opponents control get -1/-1 until end of turn."))
        val target = OracleParser.parse(OracleCard("Kld Sweep Reader", "{1}", "Creature — Human",
            "When this creature enters, you may have target creature get +2/+2 until end of turn.", "1/1")).abilities.single()
        assertTrue(target is Ability.Unparsed || (target as Ability.Triggered).instructions.targets.size == 1, "$target")
    }

    // CR 305.2, 505.6b: you, each on their own turns
    @Test
    fun landPlaysOfEachPlayer() {
        assertEquals<Ability>(playerStatic(Mechanic.ExtraLandPlays(2)), read("You may play two additional lands on each of your turns.", "Enchantment"))
        assertEquals<Ability>(playerStatic(Mechanic.ExtraLandPlays(null), players = Players.Each(PlayerFilter.Any)),
            read("Each player may play any number of lands on each of their turns.", "Enchantment"))
    }

    // CR 402.2: your maximum hand size from a number of the board, read again whenever it matters
    @Test
    fun maximumHandSizeOfAnotherNumber() = assertEquals<Ability>(
        playerStatic(Mechanic.MaximumHandSize(count(creatureYouControl))),
        read("Your maximum hand size is equal to the number of creatures you control.", "Enchantment"))

    // CR 611.3a: what the ability locked is the same object that shrank, and nothing of this one
    @Test
    fun aLockUntilEndOfTurn() = assertEquals(
        listOf<Step>(doing(Effect.ApplyMechanics(listOf(pt(-2, 0), Mechanic.CantBeActivated(manaAbilities = true)), Affected.Objects(target("creature")),
            arcanum.api.Duration.EndOfTurn))),
        steps("When this creature enters, until end of turn, target creature gets -2/-0 and its activated abilities can't be activated."))
}
