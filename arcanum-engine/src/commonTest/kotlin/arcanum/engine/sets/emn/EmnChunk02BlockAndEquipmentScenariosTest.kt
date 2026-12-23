package arcanum.engine.sets.emn

import arcanum.api.Mechanic
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb.bear
import arcanum.engine.sets.blb.Blb.ogre
import arcanum.engine.sets.blb.Blb.otter
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * EMN chunk 02 in play: a requirement that a creature of one kind block (Slayer's Cleaver) and requirements to block in general (CR 509.1c), each
 * counted on its own and offered with every way to obey them; and Equipment that asks what the creature it is on dealt combat damage to
 * (Thirsting Axe). The invented names carry the oracle text of the real cards.
 */
class EmnChunk02BlockAndEquipmentScenariosTest {
    private val falchion = Cards.invent("Horror Hunter's Falchion", "{3}", "Artifact — Equipment", """
        Equipped creature gets +3/+1 and must be blocked by an Eldrazi if able.
        Equip {4} ({4}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val hatchet = Cards.invent("Parched Hatchet", "{3}", "Artifact — Equipment", """
        Equipped creature gets +4/+0.
        At the beginning of your end step, if equipped creature didn't deal combat damage to a creature this turn, sacrifice it.
        Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val spawn = Cards.invent("Gibbering Spawn", "{3}", "Creature — Eldrazi", "", "2/2")
    private val scavenger = Cards.invent("Fen Scavenger", "{3}", "Creature — Eldrazi", "", "2/2")
    private val watchman = Cards.invent("Village Watchman", "{W}", "Creature — Human", "", "1/1")
    private val hound = Cards.invent("Baying Hound", "{1}{R}", "Creature — Dog", "This creature must be blocked if able.", "2/2")
    private val brute = Cards.invent("Taunting Brute", "{2}{R}", "Creature — Ogre", "This creature must be blocked if able.", "3/3")
    private val prowler = Cards.invent("Prowling Dread", "{2}{B}", "Creature — Horror", """
        Menace (This creature can't be blocked except by two or more creatures.)
        This creature must be blocked if able.
    """, "3/3")
    private val sentry = Cards.invent("Gatehouse Sentry", "{3}{W}", "Creature — Human Soldier", "This creature can block an additional creature each combat.", "1/5")
    private val brawl = Cards.invent("Tavern Brawl", "{R}", "Sorcery", "Target creature you control fights target creature you don't control.")
    private val sunder = Cards.invent("Sunder the Blade", "{R}", "Instant", "Destroy target artifact.")

    /** The blocks [player] is offered: each declaration as its "blocker > attacker" pairs. */
    private fun Scenario.offered(player: ScenarioPlayer): List<Set<String>> =
        Engine.options(state, player.id).filterIsInstance<Input.DeclareBlockers>().map { d ->
            d.blocks.map { "${nameOf(state.objOrThrow(it.blocker))} > ${nameOf(state.objOrThrow(it.attacker))}" }.toSet()
        }

    /** Alice attacks Bob with [attackers]; the game waits for his blockers. */
    private fun Scenario.attackBob(vararg attackers: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(*attackers, defender = "bob")
        allPass()
    }

    /** [player]'s declaration breaks a requirement; the refusal says [words]. */
    private fun Scenario.refused(player: ScenarioPlayer, vararg blocks: Pair<String, String>, words: String = "if able") {
        val refusal = assertFailsWith<IllegalArgumentException> { player.blocks(*blocks) }
        assertTrue(words in refusal.message.orEmpty(), "The refusal should say \"$words\": ${refusal.message}")
    }

    // ---- Requirements to block (CR 509.1c)

    // CR 509.1c, 613.4c: an Eldrazi that can block it must; another creature may block it too, but not instead
    @Test
    fun anEldraziMustBlockTheFalchionsBearer() = scenario(players = 3) {
        alice.battlefield(falchion, bear)
        attach(falchion, bear)
        bob.battlefield(spawn, watchman)
        carol.battlefield(scavenger)
        attackBob(bear)
        assertEquals(listOf(setOf("$spawn > $bear"), setOf("$spawn > $bear", "$watchman > $bear")), offered(bob))
        refused(bob, watchman to bear, words = "must be blocked by an Eldrazi if able")
        refused(bob)
        expect { bear.power shouldBe 5; bear.toughness shouldBe 3 }
        bob.blocks(spawn to bear)
        allPass()
        expect {
            bob.graveyard has spawn
            alice.battlefield has bear
            bob.life shouldBe 20
        }
    }

    // CR 509.1c: any one Eldrazi obeys it, so each may block something else while the other blocks the bearer
    @Test
    fun whichEldraziBlocksIsTheDefendersChoice() = scenario(players = 3) {
        alice.battlefield(falchion, bear, ogre)
        attach(falchion, bear)
        bob.battlefield(spawn, scavenger)
        attackBob(bear, ogre)
        assertEquals(setOf(
            setOf("$spawn > $bear"),
            setOf("$spawn > $bear", "$scavenger > $bear"),
            setOf("$spawn > $bear", "$scavenger > $ogre"),
            setOf("$scavenger > $bear", "$spawn > $ogre"),
        ), offered(bob).toSet())
        refused(bob, spawn to ogre)
        bob.blocks(spawn to ogre, scavenger to bear)
    }

    // CR 509.1a, 509.1c: its Eldrazi is tapped, so nothing has to block
    @Test
    fun aTappedEldraziLeavesTheChoiceOpen() = scenario {
        alice.battlefield(falchion, bear)
        attach(falchion, bear)
        bob.battlefield(spawn, tapped = true)
        bob.battlefield(watchman)
        attackBob(bear)
        assertEquals(listOf(emptySet(), setOf("$watchman > $bear")), offered(bob))
        bob.blocks()
    }

    // CR 509.1c, 802.4b: each defending player answers for the creatures attacking them
    @Test
    fun eachDefenderObeysTheRequirementsOfTheirOwnAttackers() = scenario(players = 3) {
        alice.battlefield(falchion, bear, hound)
        attach(falchion, bear)
        bob.battlefield(watchman)
        carol.battlefield(spawn)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(bear), TargetRef.Player(bob.id)), Attack(card(hound), TargetRef.Player(carol.id)))))
        allPass()
        assertEquals(listOf(emptySet(), setOf("$watchman > $bear")), offered(bob))
        bob.blocks()
        assertEquals(listOf(setOf("$spawn > $hound")), offered(carol))
        refused(carol)
        carol.blocks(spawn to hound)
    }

    // CR 509.1c: each attacker that must be blocked is a requirement of its own, so two blockers can't both stop one of them
    @Test
    fun twoAttackersThatMustBeBlockedAreBothBlocked() = scenario {
        alice.battlefield(hound, brute)
        bob.battlefield(watchman, otter)
        attackBob(hound, brute)
        refused(bob, watchman to hound, otter to hound)
        refused(bob, watchman to hound)
        assertEquals(setOf(setOf("$watchman > $hound", "$otter > $brute"), setOf("$watchman > $brute", "$otter > $hound")), offered(bob).toSet())
        assertEquals(2, offered(bob).size)
        bob.blocks(watchman to brute, otter to hound)
    }

    // CR 509.1c: a declaration that leaves out a creature with nothing to obey may still use it for any other attacker
    @Test
    fun theOtherBlockersAreFree() = scenario {
        alice.battlefield(hound, ogre)
        bob.battlefield(watchman, otter)
        attackBob(hound, ogre)
        assertEquals(setOf(
            setOf("$watchman > $hound"),
            setOf("$watchman > $hound", "$otter > $hound"),
            setOf("$watchman > $hound", "$otter > $ogre"),
            setOf("$watchman > $ogre", "$otter > $hound"),
        ), offered(bob).toSet())
        bob.blocks(watchman to ogre, otter to hound)
    }

    // CR 509.1c: every requirement counts, also two on one attacker: blocking it obeys more than blocking the other
    @Test
    fun twoRequirementsOnOneAttackerOutweighOneOnAnother() = scenario {
        alice.battlefield(hound, brute)
        effect(alice, Mechanic.MustBeBlocked, on = listOf(brute))
        bob.battlefield(watchman)
        attackBob(hound, brute)
        assertEquals(listOf(setOf("$watchman > $brute")), offered(bob))
        refused(bob, watchman to hound)
        bob.blocks(watchman to brute)
    }

    // CR 509.1a, 509.1c: one creature that can block two attackers obeys the requirements of both
    @Test
    fun aBlockerOfSeveralBlocksAllItMust() = scenario {
        alice.battlefield(hound, brute)
        bob.battlefield(sentry)
        attackBob(hound, brute)
        assertEquals(listOf(setOf("$sentry > $hound", "$sentry > $brute")), offered(bob))
        refused(bob, sentry to brute)
        bob.blocks(sentry to hound, sentry to brute)
    }

    // CR 509.1c, 702.111b: with three blockers two stop the one with menace and one the other; whichever does which
    @Test
    fun menaceTakesTwoOfTheBlockersItMustHave() = scenario {
        alice.battlefield(prowler, hound)
        bob.battlefield(watchman, otter, spawn)
        attackBob(prowler, hound)
        val each = listOf(watchman, otter, spawn).map { alone -> (listOf(watchman, otter, spawn) - alone).map { "$it > $prowler" }.toSet() + "$alone > $hound" }
        assertEquals(each.toSet(), offered(bob).toSet())
        assertEquals(3, offered(bob).size)
        refused(bob, watchman to hound, otter to hound, spawn to hound)
        refused(bob, watchman to hound)
        bob.blocks(watchman to hound, otter to prowler, spawn to prowler)
    }

    // CR 509.1c, 702.111b: with two blockers either attacker can be the one blocked: both ways obey one requirement
    @Test
    fun menaceOrTheOtherWithTwoBlockers() = scenario {
        alice.battlefield(prowler, hound)
        bob.battlefield(watchman, otter)
        attackBob(prowler, hound)
        assertEquals(setOf(setOf("$watchman > $prowler", "$otter > $prowler"), setOf("$watchman > $hound"), setOf("$otter > $hound")), offered(bob).toSet())
        refused(bob)
        bob.blocks(otter to hound)
    }

    // CR 702.111b, 509.1c: a single creature can't block it, so it needn't
    @Test
    fun oneBlockerNeedNotBlockMenace() = scenario {
        alice.battlefield(prowler)
        bob.battlefield(watchman)
        attackBob(prowler)
        assertEquals(listOf(emptySet()), offered(bob))
        bob.blocks()
    }

    // ---- What the equipped creature dealt combat damage to (CR 603.4, 120.2a)

    // CR 603.10a, 608.2h: the blocker its combat damage killed was a creature: nothing is sacrificed
    @Test
    fun aKilledBlockerSatisfiesTheHatchet() = scenario(players = 3) {
        alice.battlefield(hatchet, ogre)
        attach(hatchet, ogre)
        bob.battlefield(watchman)
        attackBob(ogre)
        bob.blocks(watchman to ogre)
        advanceTo(TurnStep.End)
        expect {
            bob.graveyard has watchman
            stack.isEmpty()
            alice.battlefield has ogre
        }
    }

    // CR 603.4: combat damage to a player isn't damage to a creature; only the creature goes
    @Test
    fun damageToAPlayerDoesNotSatisfyTheHatchet() = scenario(players = 3) {
        alice.battlefield(hatchet, ogre)
        attach(hatchet, ogre)
        attackBob(ogre)
        advanceTo(TurnStep.End)
        expect {
            bob.life shouldBe 13
            stack.names shouldBe listOf("ability of $hatchet")
        }
        resolveAll()
        expect {
            alice.graveyard has ogre
            alice.battlefield has hatchet
        }
    }

    // CR 120.2b, 701.14d: the damage of a fight isn't combat damage
    @Test
    fun aFightDoesNotSatisfyTheHatchet() = scenario(players = 3) {
        alice.battlefield(hatchet, ogre)
        attach(hatchet, ogre)
        carol.battlefield(watchman)
        alice.hand(brawl)
        alice.castsWithoutCosts(brawl, targets = listOf(ogre, watchman))
        resolve()
        expect { carol.graveyard has watchman }
        advanceTo(TurnStep.End)
        resolveAll()
        expect { alice.graveyard has ogre }
    }

    // CR 603.4, 301.5f: it asks about the creature it is on as the end step begins, whichever it was on as the damage was dealt
    @Test
    fun theHatchetLooksAtTheCreatureItIsOnNow() = scenario(players = 3) {
        alice.battlefield(hatchet, ogre, bear, "Plains", "Plains")
        attach(hatchet, ogre)
        bob.battlefield(watchman)
        attackBob(ogre)
        bob.blocks(watchman to ogre)
        advanceTo(TurnStep.PostcombatMain)
        alice.activates(hatchet, target = bear)
        resolveAll()
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            alice.graveyard has bear
            alice.battlefield has ogre
        }
    }

    // CR 603.4, 301.5f: and the damage the creature dealt before it was equipped counts
    @Test
    fun damageDealtBeforeTheHatchetCameCounts() = scenario(players = 3) {
        alice.battlefield(hatchet, ogre, "Plains", "Plains")
        bob.battlefield(watchman)
        attackBob(ogre)
        bob.blocks(watchman to ogre)
        advanceTo(TurnStep.PostcombatMain)
        alice.activates(hatchet, target = ogre)
        resolveAll()
        advanceTo(TurnStep.End)
        expect {
            stack.isEmpty()
            alice.battlefield has ogre
        }
    }

    // CR 603.4: on no creature the condition isn't true, so it doesn't trigger
    @Test
    fun anIdleHatchetAsksForNothing() = scenario {
        alice.battlefield(hatchet, ogre)
        advanceTo(TurnStep.End)
        expect {
            stack.isEmpty()
            alice.battlefield has ogre
        }
    }

    // CR 608.2h: the Hatchet left in response: the creature it was last on is the equipped creature
    @Test
    fun theHatchetDestroyedInResponseStillTakesItsBearer() = scenario(players = 3) {
        alice.battlefield(hatchet, ogre)
        attach(hatchet, ogre)
        bob.hand(sunder)
        advanceTo(TurnStep.End)
        bob.castsWithoutCosts(sunder, target = hatchet)
        resolveAll()
        expect {
            alice.graveyard has hatchet
            alice.graveyard has ogre
        }
    }

    // CR 701.21a: only a creature's controller can sacrifice it: one another player controls stays
    @Test
    fun anotherPlayersCreatureIsNotSacrificed() = scenario(players = 3) {
        alice.battlefield(hatchet)
        carol.battlefield(ogre)
        attach(hatchet, ogre)
        advanceTo(TurnStep.End)
        expect { stack.names shouldBe listOf("ability of $hatchet") }
        resolveAll()
        expect { carol.battlefield has ogre }
    }
}
