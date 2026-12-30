package arcanum.engine.sets.reaudit2

import arcanum.api.CounterKind
import arcanum.api.Door
import arcanum.api.Keyword
import arcanum.api.ObjectMark
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.action.Knowledge
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.change.Change
import arcanum.engine.change.Meaning
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 40, played: lifelink's gain in its damage event (CR 120.4d), protection from a player and copies of
 * spells (CR 702.16k), an artifact that is Equipment and Fortification (CR 301.5, 301.6), who sacrifices an evoked permanent (CR 702.74a) and looks at a
 * hideaway card (CR 702.75a), backup on a copy (CR 702.165c), and objects with different names (CR 201.2b). The cards are invented, with real cards'
 * wordings.
 */
class Reaudit2CrFixes40ScenariosTest {
    private val bear = Cards.invent("Bramble Bear C40", "{1}{G}", "Creature — Bear", "", "2/2")
    private val brute = Cards.invent("Mossback Brute C40", "{3}{G}", "Creature — Beast", "", "5/5")

    private fun Scenario.passTo(player: ScenarioPlayer) { while (state.priority.holder != player.id) passPriority() }

    // ---- 1. Lifelink's gain is part of the damage event (CR 120.3f, 120.4c, d, 702.15b)

    private val lancer = Cards.invent("Dawnlit Lancer C40", "{1}{W}", "Creature — Human Soldier", "Lifelink", "3/3")
    private val seraph = Cards.inventFaces("Transform",
        face("Steadfast Seraph C40", "{2}{W}{W}{W}", "Creature — Angel",
            "If your life total would be reduced to 0 or less, instead transform this creature and your life total becomes 3. Then if this creature didn't transform this way, you lose the game.",
            "3/3", null, null),
        face("Steadfast Warden C40", null, "Creature — Angel", "Flying", "3/3", null, "W"))
    private val vigil = Cards.invent("Stalwart Vigil C40", "{3}{W}", "Enchantment",
        "If you control a creature, damage that would reduce your life total to less than 1 reduces it to 1 instead.")
    private val chorus = Cards.invent("Doubling Chorus C40", "{4}{W}", "Enchantment", "If you would gain life, you gain twice that much life instead.")

    /** Bob attacks with a 5/5 and a 2/2; Alice, at [life] with [permanents], blocks the 2/2 with a 3/3 with lifelink. Her life total afterwards. */
    private fun blockedWithLifelink(life: Int, vararg permanents: String, check: Scenario.() -> Unit = {}): Int {
        var after = 0
        scenario(players = 3) {
            alice.battlefield(lancer, *permanents)
            alice.life = life
            bob.battlefield(brute, bear)
            turn(number = 2, active = bob)
            advanceTo(TurnStep.DeclareAttackers)
            bob.attacks(brute, bear, defender = "alice")
            advanceTo(TurnStep.DeclareBlockers)
            alice.blocks(lancer to bear)
            advanceTo(TurnStep.CombatDamage)
            playOut()
            check()
            after = alice.life
        }
        return after
    }

    // CR 120.4d: 3 - 5 + 3 = 1, so the life total is never reduced to 0 or less
    @Test
    fun lifelinkInTheSameEventKeepsTheTotalAboveZero() {
        assertEquals(1, blockedWithLifelink(3, seraph) { assertEquals(0, state.objOrThrow(card(seraph)).face) })
        // the gain as its own replacements leave it: 3 - 5 + 6
        assertEquals(4, blockedWithLifelink(3, seraph, chorus) { assertEquals(0, state.objOrThrow(card(seraph)).face) })
    }

    // CR 614.1a, 120.4d: 1 - 5 + 3 is less than 1, so the loss is replaced (the life total becomes 3); the lifelink gain is still made
    @Test
    fun aReplacedLossLeavesTheLifelinkGain() {
        assertEquals(6, blockedWithLifelink(1, seraph) { assertEquals(1, state.objOrThrow(card(seraph)).face) })
    }

    // CR 120.4d (the Worship example): judged by what the whole event leaves; when that is less than 1, it is 1
    @Test
    fun damageThatWouldLeaveLessThanOneLeavesOneWithTheLifelinkCounted() {
        assertEquals(1, blockedWithLifelink(3, vigil))
        assertEquals(1, blockedWithLifelink(1, vigil))
        assertEquals(2, blockedWithLifelink(4, vigil))
    }

    // ---- 2. New targets for a copy are judged for the copy (CR 702.16k, 707.10, 707.10c)

    private val shelter = Cards.invent("Shelter of Vows C40", "{2}{W}", "Enchantment", "You have protection from each of your opponents.")
    private val spark = Cards.invent("Spark Jab C40", "{R}", "Instant", "Spark Jab C40 deals 2 damage to any target.")
    private val mirror = Cards.invent("Mirrored Cast C40", "{1}{U}{U}", "Instant", "Copy target instant or sorcery spell. You may choose new targets for the copy.")

    @Test
    fun protectionFromOpponentsLooksAtWhoControlsTheCopy() = scenario(players = 3) {
        alice.battlefield(shelter)
        bob.battlefield(shelter, bear)
        alice.hand(spark)
        bob.hand(mirror)
        alice.castsWithoutCosts(spark, target = "carol")
        passTo(bob)
        bob.castsWithoutCosts(mirror, target = spark)
        allPass()
        answer(Answer.YesNo(true))
        val options = decision<Decision.Targets>().options
        assertFalse(TargetRef.Player(alice.id) in options, "$options")
        assertTrue(TargetRef.Player(bob.id) in options, "$options")
        answer(Answer.Targets(listOf(TargetRef.Player(bob.id))))
        playOut()
        assertEquals(listOf(20, 18, 18), listOf(alice.life, bob.life, carol.life))
    }

    // ---- 4. An artifact that is an Equipment and a Fortification (CR 301.5, 301.6, 701.3b, 704.5n)

    private val plating = Cards.invent("Rampart Harness C40", "{2}", "Artifact — Equipment Fortification", "Equip {1}")
    private val dryad = Cards.invent("Rooted Dryad C40", null, "Land Creature — Dryad", "", "1/1")

    private fun Scenario.host(name: String) = state.objOrThrow(card(name)).attachedTo

    @Test
    fun anEquipmentThatIsAFortificationTooEquipsOnlyALandCreature() = scenario {
        alice.battlefield(plating, bear, dryad)
        alice.activatesWithoutCosts(plating, target = bear)
        playOut()
        assertEquals(null, host(plating))
        assertTrue(applied.none { it is Change.Attached })
        alice.activatesWithoutCosts(plating, target = dryad)
        playOut()
        assertEquals(target(dryad), host(plating))
    }

    @Test
    fun itBecomesUnattachedFromACreatureThatIsNoLand() = scenario {
        alice.battlefield(plating, bear)
        attach(plating, bear)
        settle()
        assertEquals(null, host(plating))
    }

    // ---- 6. The evoked permanent's controller as the trigger resolves sacrifices it (CR 702.74a)

    private val drifter = Cards.invent("Tidewing Drifter C40", "{4}{U}", "Creature — Elemental",
        "Flying\nEvoke {2}{U} (You may cast this spell for its evoke cost. If you do, it's sacrificed when it enters.)", "2/2")
    private val seizure = Cards.invent("Sudden Seizure C40", "{2}{R}", "Instant",
        "Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn.")

    @Test
    fun aPlayerWhoTookTheEvokedCreatureSacrificesIt() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(drifter)
        carol.hand(seizure)
        alice.casts(drifter, way = alternativeOf(drifter, Keyword.Evoke.Kind))
        allPass()
        assertEquals(1, state.stack.size)
        passTo(carol)
        carol.castsWithoutCosts(seizure, target = drifter)
        allPass()
        assertEquals(carol.id, view()[card(drifter)]!!.controller)
        playOut()
        expect { alice.graveyard has drifter }
        val move = applied.filterIsInstance<Change.ZoneChange>().flatMap { it.moves }.single { it.before.zone == Zone.Battlefield }
        assertTrue(Meaning.Sacrificed in move.meanings)
    }

    // ---- 7. Who may look at a hideaway card (CR 702.75a)

    private val grotto = Cards.invent("Shrouded Grotto C40", null, "Land",
        "Hideaway 4 (When this land enters, look at the top four cards of your library, exile one face down, then put the rest on the bottom in a random order.)\nThis land enters tapped.\n{T}: Add {B}.")
    private val annexation = Cards.invent("Border Annexation C40", "{2}{U}{U}", "Enchantment — Aura", "Enchant permanent\nYou control enchanted permanent.")

    @Test
    fun whoeverControlsTheHideawayLandNowMayLookAtItsCard() = scenario(players = 3) {
        alice.hand(grotto)
        alice.library(brute, "Forest", "Forest", "Forest", "Forest")
        bob.hand(annexation)
        alice.plays(grotto)
        allPass()
        answer(Answer.Objects(listOf(card(brute))))
        playOut()
        fun lookers() = players.filter { card(brute, zone = Zone.Exile) in Knowledge.visible(state, view(), it.id) }
        assertEquals(listOf(alice), lookers())
        bob.castsWithoutCosts(annexation, target = grotto)
        playOut()
        assertEquals(bob.id, view()[card(grotto)]!!.controller)
        // CR 406.3: who was allowed to look at it goes on, though the permission is Bob's now and nobody's once the land has left
        assertEquals(listOf(alice, bob), lookers())
        move(grotto, Zone.Graveyard)
        assertEquals(listOf(alice, bob), lookers())
    }

    // ---- 10. Backup grants nothing a copy effect added (CR 702.165c, 707.9a)

    private val valkyrie = Cards.invent("Vanguard Valkyrie C40", "{2}{W}{W}", "Creature — Angel Warrior", """
        Backup 1 (When this creature enters, put a +1/+1 counter on target creature. If that's another creature, it gains the following abilities until end of turn.)
        Flying
        Lifelink
    """, "3/2")
    private val rite = Cards.invent("Mirrorflame Rite C40", "{1}{R}", "Sorcery", "Create a token that's a copy of target creature you control, except it has haste.")

    @Test
    fun backupOnATokenCopyLeavesOutWhatTheCopyEffectAdded() = scenario {
        alice.battlefield(valkyrie)
        alice.battlefield(bear, sick = true)
        alice.hand(rite)
        alice.castsWithoutCosts(rite, target = valkyrie)
        allPass()
        answer(Answer.Targets(listOf(target(bear))))
        playOut()
        val token = state.battlefield.single { state.objOrThrow(it).token }
        assertTrue(view()[token]!!.characteristics!!.hasKeyword(Keyword.Haste))
        val backed = view()[card(bear)]!!.characteristics!!
        assertEquals(1, state.objOrThrow(card(bear)).counters(CounterKind.PowerToughness(1, 1)))
        assertEquals(listOf(true, true, false), listOf(Keyword.Flying, Keyword.Lifelink, Keyword.Haste).map { backed.hasKeyword(it) })
    }

    // ---- Extra b. "N objects with different names" counts objects (CR 201.2b)

    private val room = Cards.inventFaces("Split",
        face("Gilded Foyer C40", "{1}{W}", "Enchantment — Room", "", null, null, null),
        face("Hidden Cellar C40", "{3}{W}", "Enchantment — Room", "", null, null, null))
    private val archivist = Cards.invent("Curious Archivist C40", "{1}{W}", "Creature — Human Advisor",
        "This creature gets +3/+3 as long as you control two or more enchantments with different names.", "2/2")

    /** Whether Rooms with these doors unlocked, one each, are two or more enchantments with different names. */
    private fun differ(vararg open: List<Door>): Boolean {
        var power: Int? = null
        scenario {
            alice.battlefield(archivist)
            open.forEach { doors ->
                val id = put(alice, listOf(room), Zone.Battlefield).single()
                state._objects[id] = state.objOrThrow(id).copy(marks = doors.map { ObjectMark.Unlocked(it) })
            }
            power = view()[card(archivist)]!!.characteristics!!.power
        }
        return power == 5
    }

    @Test
    fun aFullyUnlockedRoomIsOneEnchantmentWithADifferentName() {
        val left = listOf(Door.Left)
        val right = listOf(Door.Right)
        assertFalse(differ(left + right))
        assertFalse(differ(left, left + right))
        assertFalse(differ(left, left))
        assertTrue(differ(left, right))
        assertTrue(differ(left + right, left, right))
        // one with both doors locked has no name
        assertFalse(differ(left, emptyList()))
    }
}
