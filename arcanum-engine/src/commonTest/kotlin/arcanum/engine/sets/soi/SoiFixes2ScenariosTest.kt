package arcanum.engine.sets.soi

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Block
import arcanum.engine.input.Input
import arcanum.engine.query.Lki
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.state.ObjectSnapshot
import arcanum.engine.state.TargetRef
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** "If it was blocking / blocked / unblocked" of a creature that has left the battlefield: as it last existed there (CR 608.2h, 113.7a, 603.10a). */
class SoiFixes2ScenariosTest {
    private val fang = Cards.invent("Soi Fix Fang", "{R}", "Creature — Wolf", pt = "2/2")
    private val claw = Cards.invent("Soi Fix Claw", "{R}", "Creature — Wolf", pt = "2/2")
    private val shield = Cards.invent("Soi Fix Shield", "{W}", "Creature — Human", pt = "1/4")
    private val wall = Cards.invent("Soi Fix Wall", "{W}", "Creature — Human", pt = "1/4")
    private val fenBystander = Cards.invent("Soi Fix Bystander", "{G}", "Creature — Elf", pt = "1/1")
    private val kill = Cards.invent("Soi Fix Kill", "{B}", "Instant", "Destroy target creature.")
    private val turncoat = Cards.invent("Soi Fix Turncoat", "{U}", "Instant", "Gain control of target creature until end of turn.")

    /** Instants of Bob's that destroy a creature and give him 1 life if it was what they say. */
    private val ifBlocking = Cards.invent("Soi Fix If Blocking", "{W}", "Instant", "Destroy target creature. If it was blocking, you gain 1 life.")
    private val ifBlocked = Cards.invent("Soi Fix If Blocked", "{W}", "Instant", "Destroy target creature. If it was blocked, you gain 1 life.")
    private val ifUnblocked = Cards.invent("Soi Fix If Unblocked", "{W}", "Instant", "Destroy target creature. If it was unblocked, you gain 1 life.")
    private val questions = listOf(ifBlocking, ifBlocked, ifUnblocked)

    private fun Scenario.castByBob(spell: String, vararg targets: String) {
        bob.castsWithoutCosts(spell, targets = targets.toList())
        resolve()
    }

    /** Alice's Fang attacks Bob and is blocked by both his creatures, her Claw attacks Carol and isn't blocked. */
    private fun Scenario.battle(vararg hand: String, blocks: Boolean = true) {
        players.forEach { it.library("Island", "Island", "Island", "Island") }
        alice.battlefield(fang, claw)
        bob.battlefield(shield, wall)
        bob.hand(*hand)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(fang), TargetRef.Player(bob.id)), Attack(card(claw), TargetRef.Player(carol.id)))))
        if (!blocks) return
        advanceTo(TurnStep.DeclareBlockers)
        perform(Input.DeclareBlockers(bob.id, listOf(Block(card(shield), card(fang)), Block(card(wall), card(fang)))))
        if (state.combat?.blocksDecided != true) perform(Input.DeclareBlockers(carol.id, emptyList()))
    }

    /** For each creature asked about: which of [questions] it answers yes to, destroyed by the spell that asks, after [before]. */
    private fun answersOf(creature: String, blocks: Boolean = true, before: Scenario.() -> Unit = {}): List<String> = questions.filter { question ->
        var gained = false
        scenario(players = 3) {
            battle(question, kill, kill, turncoat, blocks = blocks)
            before()
            castByBob(question, creature)
            assertEquals(Zone.Graveyard, state.objOrThrow(card(creature)).zone)
            gained = bob.life == 21
        }
        gained
    }

    // CR 608.2h, 509.1g-h: each creature destroyed is asked about as it last existed: a blocker (one of two), a blocked attacker, and an unblocked
    // attacker of the player who had nothing to block with
    @Test
    fun aDestroyedCreatureIsReadAsItLastWasInCombat() {
        assertEquals(listOf(ifBlocking), answersOf(shield))
        assertEquals(listOf(ifBlocking), answersOf(wall))
        assertEquals(listOf(ifBlocked), answersOf(fang))
        assertEquals(listOf(ifUnblocked), answersOf(claw))
    }

    // CR 509.1h: before blockers are declared an attacker is neither blocked nor unblocked. Passes before the fix too
    @Test
    fun beforeBlocksItWasNeither() {
        assertEquals(emptyList(), answersOf(fang, blocks = false))
        assertEquals(emptyList(), answersOf(claw, blocks = false))
        assertEquals(emptyList(), answersOf(shield, blocks = false))
    }

    // CR 509.1g-h: an attacker stays blocked with every creature blocking it gone, and a creature stays blocking with what it blocked gone
    @Test
    fun itStaysBlockedAndBlockingWhenTheOthersAreGone() {
        assertEquals(listOf(ifBlocked), answersOf(fang) { castByBob(kill, shield); castByBob(kill, wall) })
        assertEquals(listOf(ifBlocking), answersOf(shield) { castByBob(kill, fang) })
    }

    // CR 506.4, 608.2h: removed from combat (another player controls it) before it was destroyed, it was none of them. Passes before the fix too
    @Test
    fun removedFromCombatFirstItWasNone() {
        assertEquals(emptyList(), answersOf(fang) { castByBob(turncoat, fang) })
        assertEquals(emptyList(), answersOf(claw) { castByBob(turncoat, claw) })
    }

    private val altar = Cards.invent("Soi Fix Altar", "{1}", "Artifact",
        "Sacrifice a creature: You gain 1 life. If the sacrificed creature was blocking, you gain 2 life.")

    // CR 608.2h, 602.2b: sacrificed to pay the cost, it left before the ability was even on the Stack
    @Test
    fun aSacrificedBlockerWasBlocking() {
        for ((creature, life) in listOf(shield to 23, fenBystander to 21)) scenario(players = 3) {
            bob.battlefield(altar, fenBystander)
            battle()
            alice.passes()
            bob.activates(altar, choosing = listOf(creature))
            resolve()
            expect {
                bob.graveyard has creature
                bob.life shouldBe life
            }
        }
    }


    private fun gain(amount: Int) = Step.Do(Effect.GainLife(Players.You, Value.Fixed(amount)))
    private fun dies(objects: ObjectFilter) = Trigger.On(listOf(EventPattern.ZoneChange(objects, from = Zone.Battlefield, to = Zone.Graveyard)))

    /** A 1/1: "When this creature dies, if [condition], you gain 1 life." */
    private fun martyr(name: String, condition: Condition) = Cards.define(name, CardDefinition(Layout.Normal, listOf(FaceDefinition(
        name, ManaCost.parse("{W}"), types = listOf(CardType.Creature), power = PrintedNumber.Fixed(1), toughness = PrintedNumber.Fixed(1),
        abilities = listOf(Ability.Triggered(dies(ObjectFilter.Is(Objects.Self)), Instructions(steps = listOf(gain(1))), interveningIf = condition))))))

    private fun self(status: Status) = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasStatus(status))
    private val wasBlocking = martyr("Soi Fix Blocking Martyr", self(Status.Blocking))
    private val wasntBlocking = martyr("Soi Fix Idle Martyr", Condition.Not(self(Status.Blocking)))
    private val wasBlocked = martyr("Soi Fix Blocked Martyr", self(Status.Blocked))
    private val wasUnblocked = martyr("Soi Fix Unblocked Martyr", self(Status.Unblocked))

    // CR 603.4, 603.10a, 608.2h: "When this creature dies, if it was(n't) blocking", as it triggers and again as it resolves
    @Test
    fun aBlockerThatDiesInCombatDamageWasBlocking() = scenario(players = 3) {
        alice.battlefield(fang, claw)
        bob.battlefield(wasBlocking, wasntBlocking)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(fang, claw, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(wasBlocking to fang, wasntBlocking to claw)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            bob.graveyard has wasBlocking
            bob.graveyard has wasntBlocking
            bob.life shouldBe 21
        }
    }

    // CR 603.4, 608.2h: the same for attackers, blocked by several creatures or by none
    @Test
    fun anAttackerThatDiesWasBlockedOrUnblocked() {
        for (blocked in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(wasBlocked, wasUnblocked)
            carol.battlefield(shield, wall)
            bob.hand(kill, kill)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(wasBlocked, wasUnblocked, defender = "carol")
            advanceTo(TurnStep.DeclareBlockers)
            val held = if (blocked) wasBlocked else wasUnblocked
            carol.blocks(shield to held, wall to held)
            castByBob(kill, wasBlocked)
            castByBob(kill, wasUnblocked)
            resolveAll()
            expect { alice.life shouldBe if (blocked) 22 else 20 }
        }
    }

    private fun slot(name: String) = TargetSlot(name, TargetKind.Objects(ObjectFilter.Type(CardType.Creature)), min = Value.Fixed(1), max = Value.Fixed(1))

    /** An instant with two targets, "a" and "b": "Tap b. Destroy a. If [condition], you gain 1 life." */
    private fun asking(name: String, condition: Condition) = Cards.define(name, CardDefinition(Layout.Normal, listOf(FaceDefinition(
        name, ManaCost.parse("{W}"), types = listOf(CardType.Instant), abilities = listOf(Ability.Spell(Instructions(targets = listOf(slot("a"), slot("b")),
            steps = listOf(Step.Do(Effect.Tap(Objects.Target("b"))), Step.Do(Effect.Destroy(Objects.Target("a"))), Step.If(condition, listOf(gain(1)))))))))))

    private fun a(filter: ObjectFilter) = Condition.ObjectMatches(Objects.Target("a"), filter)
    private val asksBlocking = asking("Soi Fix Asks Blocking", a(ObjectFilter.HasStatus(Status.Blocking)))
    private val asksBlockingB = asking("Soi Fix Asks Blocking That", a(ObjectFilter.Blocking(Objects.Target("b"))))
    private val asksBlockedByB = asking("Soi Fix Asks Blocked By That", a(ObjectFilter.BlockedBy(Objects.Target("b"))))

    /** Bob's life after his [spell] targeting [a] and [b], [a] destroyed in response or by the spell. */
    private fun lifeAfter(spell: String, a: String, b: String, inResponse: Boolean = false): Int {
        var life = 0
        scenario(players = 3) {
            battle(spell, kill)
            bob.castsWithoutCosts(spell, targets = listOf(a, b))
            if (inResponse) castByBob(kill, a)
            resolve()
            assertEquals(Zone.Graveyard, state.objOrThrow(card(a)).zone)
            life = bob.life
        }
        return life
    }

    // CR 608.2b: a target that left before the spell resolved is an illegal one: nothing is determined about it, so nothing that needs it happens
    @Test
    fun nothingIsDeterminedAboutAnIllegalTarget() {
        assertEquals(21, lifeAfter(asksBlocking, shield, claw))
        assertEquals(20, lifeAfter(asksBlocking, shield, claw, inResponse = true))
    }

    // CR 608.2h, 509.1g-h: and so is which creature it was blocking or blocked by
    @Test
    fun whatItWasBlockingAndBlockedByIsReadAsItLastWas() {
        assertEquals(21, lifeAfter(asksBlockingB, shield, fang))
        assertEquals(20, lifeAfter(asksBlockingB, shield, claw))
        assertEquals(21, lifeAfter(asksBlockedByB, fang, wall))
        assertEquals(20, lifeAfter(asksBlockedByB, claw, wall))
    }

    private val muster = Cards.invent("Soi Fix Muster", "{1}{W}", "Sorcery", "Create two 1/1 white Soldier creature tokens.")
    private val wrath = Cards.invent("Soi Fix Wrath", "{W}", "Instant", "Destroy all creatures.")
    private val dirge = Cards.invent("Soi Fix Dirge", "{B}", "Enchantment", "Whenever a creature you control dies, you gain life equal to its power.")
    /** "Whenever a creature you control dies, if it was blocked, you gain 1 life", the condition checked only as it resolves. */
    private val vigil = Cards.define("Soi Fix Vigil", CardDefinition(Layout.Normal, listOf(FaceDefinition(
        "Soi Fix Vigil", ManaCost.parse("{B}"), types = listOf(CardType.Enchantment), abilities = listOf(Ability.Triggered(
            dies(ObjectFilter.And(listOf(ObjectFilter.Type(CardType.Creature), ObjectFilter.ControlledBy(PlayerFilter.You)))),
            Instructions(steps = listOf(Step.If(Condition.ObjectMatches(Objects.EventObject(EventRole.Object), ObjectFilter.HasStatus(Status.Blocked)),
                listOf(gain(1)))))))))))

    // CR 603.3b, P5: a blocked and an unblocked token that die together are ordered only for a text that reads whether they were blocked. The first
    // passes before the fix too
    @Test
    fun tokensOfWhichOneWasBlockedAreOrderedOnlyWhenThatIsRead() {
        for ((enchantment, life) in listOf(dirge to 22, vigil to 21)) scenario {
            players.forEach { it.library("Island", "Island", "Island", "Island", "Island", "Island") }
            alice.battlefield(enchantment)
            bob.battlefield(shield)
            alice.hand(muster, wrath)
            alice.castsWithoutCosts(muster)
            resolve()
            val tokens = state.battlefield.filter { state.objOrThrow(it).token }
            advanceTo(TurnStep.DeclareAttackers, turn = 3)
            perform(Input.DeclareAttackers(alice.id, tokens.map { Attack(it, TargetRef.Player(bob.id)) }))
            advanceTo(TurnStep.DeclareBlockers)
            perform(Input.DeclareBlockers(bob.id, listOf(Block(card(shield), tokens[0]))))
            alice.castsWithoutCosts(wrath)
            resolve()
            if (enchantment == dirge) assertNull(pending) else assertTrue(pending is Decision.OrderTriggers, "$pending")
            resolveAll()
            expect { alice.life shouldBe life }
        }
    }

    // CR 608.2h: what a stored game keeps of a creature that left: its part in the blocks only when it had one, so that a snapshot stored without
    // them (a game saved before they were kept) reads as none
    @Test
    fun aStoredSnapshotNamesItsPartInTheBlocksOnlyWhenItHadOne() = scenario(players = 3) {
        val json = Json { encodeDefaults = false }
        battle(kill, kill)
        castByBob(kill, shield)
        castByBob(kill, claw)
        val blocker = state.log.mapNotNull { it.change as? arcanum.engine.change.Change.ZoneChange }.flatMap { it.moves }.mapNotNull { it.seen }.filter { it.zone == Zone.Battlefield }
        val (first, second) = blocker.map { json.encodeToString(ObjectSnapshot.serializer(), it) }
        assertTrue("\"blocking\":true" in first && "blocked" !in first, first)
        assertTrue("\"unblocked\":true" in second && "blocking" !in second && "\"blocked\"" !in second, second)
        assertEquals(blocker, listOf(first, second).map { json.decodeFromString(ObjectSnapshot.serializer(), it) })
        val older = json.decodeFromString(ObjectSnapshot.serializer(), first.replace(",\"blocking\":true", ""))
        assertEquals(blocker.first().copy(blocking = false), older)
        assertEquals(true, Lki.find(state, blocker.first().id)?.blocking)
    }
}
