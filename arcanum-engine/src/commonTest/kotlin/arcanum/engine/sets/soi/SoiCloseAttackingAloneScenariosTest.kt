package arcanum.engine.sets.soi

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.state.ObjectSnapshot
import arcanum.engine.state.TargetRef
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** "If it was attacking alone" of a creature that has left the battlefield: as it last existed there (CR 506.5, 608.2h, 603.10a). */
class SoiCloseAttackingAloneScenariosTest {
    private val fang = Cards.invent("Soi Close Fang", "{R}", "Creature — Wolf", pt = "2/2")
    private val claw = Cards.invent("Soi Close Claw", "{R}", "Creature — Wolf", pt = "2/2")
    private val idler = Cards.invent("Soi Close Idler", "{G}", "Creature — Elf", pt = "1/1")
    private val kill = Cards.invent("Soi Close Kill", "{B}", "Instant", "Destroy target creature.")
    private val wrath = Cards.invent("Soi Close Wrath", "{W}", "Instant", "Destroy all creatures.")
    private val turncoat = Cards.invent("Soi Close Turncoat", "{U}", "Instant", "Gain control of target creature until end of turn.")

    private val gainOne = Step.Do(Effect.GainLife(Players.You, Value.Fixed(1)))

    /** An instant: "Destroy target creature. If it was attacking alone, you gain 1 life." */
    private val ifAlone = Cards.define("Soi Close If Alone", CardDefinition(Layout.Normal, listOf(FaceDefinition(
        "Soi Close If Alone", ManaCost.parse("{W}"), types = listOf(CardType.Instant), abilities = listOf(Ability.Spell(Instructions(
            targets = listOf(TargetSlot("a", TargetKind.Objects(ObjectFilter.Type(CardType.Creature)), min = Value.Fixed(1), max = Value.Fixed(1))),
            steps = listOf(Step.Do(Effect.Destroy(Objects.Target("a"))),
                Step.If(Condition.ObjectMatches(Objects.Target("a"), ObjectFilter.AttackingAlone), listOf(gainOne))))))))))

    /** A 1/1: "When this creature dies, if it was attacking alone, you gain 1 life." */
    private val martyr = Cards.define("Soi Close Martyr", CardDefinition(Layout.Normal, listOf(FaceDefinition(
        "Soi Close Martyr", ManaCost.parse("{W}"), types = listOf(CardType.Creature), power = PrintedNumber.Fixed(1), toughness = PrintedNumber.Fixed(1),
        abilities = listOf(Ability.Triggered(
            Trigger.On(listOf(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Graveyard))),
            Instructions(steps = listOf(gainOne)), interveningIf = Condition.ObjectMatches(Objects.Self, ObjectFilter.AttackingAlone)))))))

    private fun Scenario.castByBob(spell: String, vararg targets: String) {
        bob.castsWithoutCosts(spell, targets = targets.toList())
        resolve()
    }

    /** Alice's creatures attack: [atBob] Bob and [atCarol] Carol; her Idler stays home. */
    private fun Scenario.attack(atBob: String?, atCarol: String?, vararg hand: String) {
        players.forEach { it.library("Island", "Island", "Island", "Island") }
        val attacking = listOfNotNull(atBob?.let { it to bob }, atCarol?.let { it to carol })
        alice.battlefield(idler, *attacking.map { it.first }.toTypedArray())
        bob.hand(*hand)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, attacking.map { (creature, player) -> Attack(card(creature), TargetRef.Player(player.id)) }))
    }

    /** Bob's life after he destroys [creature] with the spell that asks, after [before]. */
    private fun lifeAfter(creature: String, atBob: String?, atCarol: String?, before: Scenario.() -> Unit = {}): Int {
        var life = 0
        scenario(players = 3) {
            attack(atBob, atCarol, ifAlone, kill, turncoat)
            before()
            castByBob(ifAlone, creature)
            assertEquals(Zone.Graveyard, state.objOrThrow(card(creature)).zone)
            life = bob.life
        }
        return life
    }

    // CR 506.5, 608.2h: the one attacker destroyed was attacking alone, whichever player it attacked
    @Test
    fun aDestroyedLoneAttackerWasAttackingAlone() {
        assertEquals(21, lifeAfter(fang, atBob = fang, atCarol = null))
        assertEquals(21, lifeAfter(claw, atBob = null, atCarol = claw))
    }

    // CR 506.5: with another creature attacking another player it wasn't alone, though that one is afterwards; nor was a creature that didn't
    // attack. Passes before the fix too
    @Test
    fun oneOfTwoAttackersOrAnIdleCreatureWasNot() {
        assertEquals(20, lifeAfter(fang, atBob = fang, atCarol = claw))
        assertEquals(20, lifeAfter(idler, atBob = fang, atCarol = null))
    }

    // CR 506.4, 506.5: alone is what it last was, not what was declared: the other attacker destroyed first leaves it alone
    @Test
    fun leftAloneByTheOtherItWasAttackingAlone() =
        assertEquals(21, lifeAfter(fang, atBob = fang, atCarol = claw) { castByBob(kill, claw) })

    // CR 506.4, 608.2h: removed from combat (another player controls it) before it was destroyed, it wasn't attacking. Passes before the fix too
    @Test
    fun removedFromCombatFirstItWasNotAttacking() =
        assertEquals(20, lifeAfter(fang, atBob = fang, atCarol = null) { castByBob(turncoat, fang) })

    // CR 603.4, 603.10a: "When this creature dies, if it was attacking alone", as it triggers and as it resolves; of two attackers that die
    // together neither was alone
    @Test
    fun aDiesTriggerReadsItAsItLastWas() {
        for ((other, life) in listOf(null to 21, claw to 20)) scenario(players = 3) {
            attack(martyr, other, wrath)
            castByBob(wrath)
            resolveAll()
            expect {
                alice.graveyard has martyr
                alice.life shouldBe life
            }
        }
    }

    // CR 608.2h: a stored game keeps it only when it was so, and a snapshot stored without it (a game saved before it was kept) reads as not
    @Test
    fun aStoredSnapshotNamesItOnlyWhenItWasSo() = scenario(players = 3) {
        val json = Json { encodeDefaults = false }
        attack(fang, claw, kill, kill)
        castByBob(kill, fang)
        castByBob(kill, claw)
        val seen = state.log.mapNotNull { it.change as? arcanum.engine.change.Change.ZoneChange }.flatMap { it.moves }.mapNotNull { it.seen }.filter { it.zone == Zone.Battlefield }
        val (first, second) = seen.map { json.encodeToString(ObjectSnapshot.serializer(), it) }
        assertTrue("attackingAlone" !in first, first)
        assertTrue("\"attackingAlone\":true" in second, second)
        assertEquals(seen, listOf(first, second).map { json.decodeFromString(ObjectSnapshot.serializer(), it) })
        assertEquals(seen[1].copy(attackingAlone = false), json.decodeFromString(ObjectSnapshot.serializer(), second.replace(",\"attackingAlone\":true", "")))
    }
}
