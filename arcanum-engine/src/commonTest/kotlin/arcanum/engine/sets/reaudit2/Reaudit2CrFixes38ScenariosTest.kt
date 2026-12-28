package arcanum.engine.sets.reaudit2

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Door
import arcanum.api.FaceDefinition
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.ObjectMark
import arcanum.api.Objects
import arcanum.api.SharedQuality
import arcanum.api.Subtype
import arcanum.api.Supertype
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.casting.Snapshot
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.ObjectId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 38, played: objects with no name aren't "with different names" (CR 201.2b), the legend rule looks at each
 * name a permanent has (CR 201.2a, 704.5j, 709.5), and only an existing creature type can be chosen as one (CR 205.3e). The cards are invented, with real
 * cards' wordings.
 */
class Reaudit2CrFixes38ScenariosTest {
    private val lurker = Cards.invent("Burrowed Lurker C38", "{3}{G}", "Creature — Beast",
        "Morph {G} (You may cast this card face down as a 2/2 creature for {3}. Turn it face up any time for its morph cost.)", "4/4")
    private val twinning = Cards.invent("Twinning Rite C38", "{2}{U}", "Sorcery", "Create a token that's a copy of target creature.")
    private val hoard = Cards.invent("Quick Hoard C38", "{R}", "Sorcery", "Create two Treasure tokens.")
    private val banner = Cards.invent("Banner of Many C38", "{3}{G}{W}", "Sorcery",
        "Choose any number of artifact tokens and/or creature tokens you control with different names. For each of them, create a token that's a copy of it.")
    private val beacon = Cards.invent("Kindred Beacon C38", "{3}", "Artifact",
        "As this artifact enters, choose a creature type.\nCreatures you control of the chosen type get +1/+1.")
    private val elf = Cards.invent("Glade Elf C38", "{G}", "Creature — Elf", "", "1/1")
    private val room = Cards.inventFaces("Split",
        face("Lantern Hall C38", "{1}{W}", "Enchantment — Room", "", null, null, null),
        face("Mirror Vault C38", "{3}{W}", "Enchantment — Room", "", null, null, null))
    /** "All nonland permanents are legendary." (by hand: the test is about the legend rule, not the wording) */
    private val crown = Cards.define("Sole Crown C38", CardDefinition(Layout.Normal, listOf(FaceDefinition("Sole Crown C38", types = listOf(CardType.Enchantment),
        abilities = listOf(Ability.Static(listOf(Mechanic.SetTypes(addSupertypes = listOf(Supertype.Legendary))), affects = Affected.Objects(Objects.Each(ObjectFilter.And(listOf(
            ObjectFilter.InZone(Zone.Battlefield), ObjectFilter.Category(ObjectCategory.Permanent), ObjectFilter.Not(ObjectFilter.Type(CardType.Land))))))))))))

    // ---- 2. "With different names" (CR 201.2b)

    // CR 201.2b, 707.2: a token copy of a face-down creature has no name, so it isn't one of some tokens with different names, not even alone
    @Test
    fun namelessTokensArentTokensWithDifferentNames() = scenario(players = 3) {
        bob.battlefield(lurker, faceDown = true)
        alice.hand(twinning, twinning, hoard, banner)
        repeat(2) { alice.castsWithoutCosts(twinning, target = lurker); playOut() }
        alice.castsWithoutCosts(hoard)
        playOut()
        val tokens = state.battlefield.filter { state.objOrThrow(it).token }
        val (treasures, nameless) = tokens.partition { view()[it]?.name == "Treasure Token" }
        assertEquals(2 to 2, treasures.size to nameless.size)
        alice.castsWithoutCosts(banner)
        allPass()
        assertEquals(treasures.toSet(), decision<Decision.ChooseObjects>().options.toSet())
        assertFailsWith<IllegalArgumentException> { answer(Answer.Objects(listOf(nameless.first()))) }
        assertFailsWith<IllegalArgumentException> { answer(Answer.Objects(treasures)) }
        answer(Answer.Objects(treasures.take(1)))
        playOut()
        val after = state.battlefield.filter { state.objOrThrow(it).token }
        assertEquals(3 to 2, after.count { view()[it]?.name == "Treasure Token" } to after.count { view()[it]?.name == null })
    }

    // ---- 3. The legend rule and permanents with two names (CR 201.2a, 704.5j)

    /** Puts a Room with [open] unlocked onto the battlefield under this player's control. */
    private fun ScenarioPlayer.room(scenario: Scenario, vararg open: Door): ObjectId {
        val id = scenario.put(this, listOf(room), Zone.Battlefield).single()
        scenario.state._objects[id] = scenario.state.objOrThrow(id).copy(marks = open.map { ObjectMark.Unlocked(it) })
        return id
    }

    private fun Scenario.there(vararg ids: ObjectId) = ids.map { it in state.battlefield }

    // CR 201.2a, 709.5: a Room with one door unlocked has the same name as one with both unlocked; another player's isn't counted
    @Test
    fun aRoomWithOneDoorUnlockedSharesItsNameWithAFullyUnlockedOne() = scenario(players = 3) {
        alice.battlefield(crown)
        val left = alice.room(this, Door.Left)
        val both = alice.room(this, Door.Left, Door.Right)
        val bobs = bob.room(this, Door.Left)
        settle()
        val d = decision<Decision.LegendRule>()
        assertEquals(alice.id to "Lantern Hall C38", d.player to d.name)
        assertEquals(setOf(left, both), d.among.toSet())
        answer(Answer.Keep(both))
        assertFalse(pending is Decision.LegendRule)
        assertEquals(listOf(false, true, true), there(left, both, bobs))
    }

    // CR 201.2a: the left half's name and the right half's are different names, and a Room with both doors locked has none
    @Test
    fun differentDoorsAndLockedRoomsDontShareAName() = scenario(players = 3) {
        alice.battlefield(crown)
        val rooms = arrayOf(alice.room(this, Door.Left), alice.room(this, Door.Right), alice.room(this), alice.room(this))
        settle()
        assertFalse(pending is Decision.LegendRule)
        assertEquals(List(4) { true }, there(*rooms))
    }

    // CR 201.2a, 704.5j: a fully unlocked Room has the same name as each of two that share none with each other: one choice for each name, so those two can
    // both stay
    @Test
    fun aFullyUnlockedRoomIsInAGroupForEachOfItsNames() = scenario(players = 3) {
        alice.battlefield(crown)
        val left = alice.room(this, Door.Left)
        val right = alice.room(this, Door.Right)
        val both = alice.room(this, Door.Left, Door.Right)
        settle()
        val first = decision<Decision.LegendRule>()
        assertEquals("Lantern Hall C38" to setOf(left, both), first.name to first.among.toSet())
        answer(Answer.Keep(left))
        val second = decision<Decision.LegendRule>()
        assertEquals("Mirror Vault C38" to setOf(right, both), second.name to second.among.toSet())
        answer(Answer.Keep(right))
        assertEquals(listOf(true, true, false), there(left, right, both))
    }

    // CR 704.5j: two fully unlocked ones share both names, which is one choice
    @Test
    fun twoFullyUnlockedRoomsAreOneChoice() = scenario(players = 3) {
        alice.battlefield(crown)
        val one = alice.room(this, Door.Left, Door.Right)
        val other = alice.room(this, Door.Left, Door.Right)
        settle()
        assertEquals("Lantern Hall C38 // Mirror Vault C38", decision<Decision.LegendRule>().name)
        answer(Answer.Keep(one))
        assertFalse(pending is Decision.LegendRule)
        assertEquals(listOf(true, false), there(one, other))
    }

    // CR 201.2a: "with the same name" and "with different names" look at each name too
    @Test
    fun oneNameInCommonIsTheSameName() = scenario {
        val left = alice.room(this, Door.Left)
        val right = alice.room(this, Door.Right)
        val both = alice.room(this, Door.Left, Door.Right)
        val locked = List(2) { alice.room(this) }
        val e = Snapshot(state).evaluator(alice.id)
        fun same(a: ObjectId, b: ObjectId) = e.shares(SharedQuality.Name, a, b)
        assertEquals(listOf(true, true, false, false), listOf(same(left, both), same(both, right), same(left, right), same(locked[0], locked[1])))
    }

    // ---- 5. Only an existing creature type is chosen as one (CR 205.3e)

    @Test
    fun onlyAnExistingCreatureTypeIsChosen() = scenario(players = 3) {
        alice.battlefield(elf)
        alice.hand(beacon)
        alice.castsWithoutCosts(beacon)
        allPass()
        listOf("Forest", "Aura", "Equipment", "Jace", "Blorple", "elf").forEach { type ->
            assertFailsWith<IllegalArgumentException>(type) { answer(Answer.SubtypeChoice(Subtype(type))) }
            assertTrue(pending is Decision.ChooseSubtype)
        }
        answer(Answer.SubtypeChoice(Subtype("Elf")))
        playOut()
        assertEquals(2, view()[card(elf)]?.power)
    }
}
