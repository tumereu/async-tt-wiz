package arcanum.engine.sets.reaudit3

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.review.no
import arcanum.engine.review.yes
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.view.ObjectView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Comprehensive Rules review fixes, lane 3 batch 18 (push 2026-12-22): bloodthirst (CR 702.54), replicate (702.56), devour (702.82), unleash
 * (702.98), cipher (702.99) and evolve (702.100), played; each scenario fails before its fix unless its comment says otherwise. The cards are
 * invented, with real cards' wordings.
 */
class Reaudit3CrFixes18ScenariosTest {
    private val raider = Cards.invent("Gorehide Raider C18", "{2}{R}", "Creature — Ogre Warrior",
        "Bloodthirst 2 (If an opponent was dealt damage this turn, this creature enters with two +1/+1 counters on it.)", "2/2")
    private val mimic = Cards.invent("Mirror Mimic C18", "{3}{U}", "Creature — Shapeshifter",
        "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val twin = Cards.invent("Twin Spark C18", "{2}{R}", "Instant", "Create a token that's a copy of target creature you control.")
    private val twinned = Cards.invent("Echoed Spell C18", "{U}", "Instant", "Copy target creature spell you control.")
    private val summons = Cards.invent("Grave Summons C18", "{2}{B}", "Sorcery",
        "Put target creature card from a graveyard onto the battlefield under your control.")
    private val jab = Cards.invent("Spark Jab C18", "{R}", "Instant", "Spark Jab C18 deals 1 damage to target player.")
    private val stripped = Cards.invent("Stripped Bare C18", "{1}{U}", "Enchantment", "Creatures lose all abilities.")
    private val saproling = Cards.invent("Mossy Runt C18", "{G}", "Creature — Saproling", "", "1/1")
    private val brute = Cards.invent("Hillside Brute C18", "{2}{G}", "Creature — Ogre", "", "3/3")

    private fun Scenario.tokens(): List<ObjectView> = state.battlefield.map { state.objOrThrow(it) }.filter { it.isToken }.map { view()[it.id]!! }
    private fun Scenario.token(): ObjectView = tokens().single()
    private fun Scenario.jabs(target: String) { alice.castsWithoutCosts(jab, target = target); resolve() }
    private fun Scenario.may(player: ScenarioPlayer): Decision.May {
        val may = pending as? Decision.May ?: fail("${player.id} is asked: $pending")
        assertEquals(player.id, may.player)
        return may
    }

    // ---- 1. Copies of a creature with bloodthirst (CR 702.54a, 707.5)

    // CR 702.54a, 707.5, 614.12: entering as a copy of a creature with bloodthirst, an opponent (Carol) having been dealt damage: two counters
    @Test
    fun enteringAsACopyOfABloodthirstCreature() = scenario(players = 3) {
        alice.battlefield(raider)
        alice.hand(jab, mimic)
        jabs("carol")
        alice.castsWithoutCosts(mimic)
        playOut(raider)
        assertEquals(listOf(2, 4), state.battlefield.map { view()[it]!!.power }.sortedBy { it })
    }

    // CR 702.54a: only its controller dealt damage: no counters (as before the fix)
    @Test
    fun aCopyHasNoCountersWithoutDamageToAnOpponent() = scenario(players = 3) {
        alice.battlefield(raider)
        alice.hand(jab, mimic, twin)
        jabs("alice")
        alice.castsWithoutCosts(mimic)
        playOut(raider)
        alice.castsWithoutCosts(twin, target = raider)
        playOut()
        assertEquals(listOf(2, 2, 2), state.battlefield.map { view()[it]!!.power })
    }

    // CR 702.54a, 614.12: a token created as a copy
    @Test
    fun aTokenCopyOfABloodthirstCreature() = scenario {
        alice.battlefield(raider)
        alice.hand(jab, twin)
        jabs("bob")
        alice.castsWithoutCosts(twin, target = raider)
        playOut()
        assertEquals(4, token().power)
    }

    // CR 608.3f, 702.54a: the token a copy of a creature spell with bloodthirst becomes
    @Test
    fun aCopiedBloodthirstSpell() = scenario {
        alice.hand(jab, raider, twinned)
        jabs("bob")
        alice.castsWithoutCosts(raider)
        alice.castsWithoutCosts(twinned, target = raider)
        playOut()
        assertEquals(4, token().power)
    }

    // CR 614.12, 614.1c: the condition of a written "enters with" ability is a copy's too
    @Test
    fun aTokenCopyJudgesAWrittenCondition() = listOf(true, false).forEach { attacked ->
        scenario {
            val whelp = Cards.invent("Raiding Whelp C18", "{1}{R}", "Creature — Goblin Warrior",
                "Raid — This creature enters with a +1/+1 counter on it if you attacked this turn.", "1/1")
            alice.battlefield(whelp, brute)
            alice.hand(twin)
            if (attacked) {
                advanceTo(TurnStep.DeclareAttackers)
                alice.attacks(brute)
                advanceTo(TurnStep.PostcombatMain)
            }
            alice.castsWithoutCosts(twin, target = whelp)
            playOut()
            assertEquals(if (attacked) 2 else 1, token().power)
        }
    }

    // CR 702.54a, 614.12: a copy that will have no abilities on the battlefield has no bloodthirst (as before the fix)
    @Test
    fun aTokenCopyLosingItsAbilitiesHasNoBloodthirst() = scenario {
        alice.battlefield(raider)
        bob.battlefield(stripped)
        alice.hand(jab, twin)
        jabs("bob")
        alice.castsWithoutCosts(twin, target = raider)
        playOut()
        assertEquals(2, token().power)
    }

    // ---- 2. Bloodthirst under another player's control (CR 614.12, 110.2)

    // CR 702.54a, 614.12, 109.5: Bob's card put onto the battlefield under Alice's control: "an opponent" is one of Alice's
    @Test
    fun bloodthirstIsJudgedForThePlayerItEntersUnder() {
        listOf("bob" to 4, "alice" to 2).forEach { (damaged, power) ->
            scenario {
                bob.graveyard(raider)
                alice.hand(jab, summons)
                jabs(damaged)
                alice.castsWithoutCosts(summons, target = raider)
                playOut()
                assertEquals(alice.id, view()[card(raider)]!!.controller)
                expect { raider.power shouldBe power }
            }
        }
    }

    // CR 614.12, 109.5: a written condition too ("you control two or more other lands")
    @Test
    fun aLandsOwnConditionIsJudgedForThePlayerItEntersUnder() {
        listOf(2 to false, 0 to true).forEach { (lands, tapped) ->
            scenario {
                val quay = Cards.invent("Quiet Quay C18", null, "Land", "This land enters tapped unless you control two or more other lands.\n{T}: Add {U}.")
                val claim = Cards.invent("Shoreline Claim C18", "{2}{G}", "Sorcery",
                    "Put target land card from an opponent's graveyard onto the battlefield under your control.")
                bob.graveyard(quay)
                bob.battlefield(*Array(2 - lands) { "Island" })
                alice.battlefield(*Array(lands) { "Island" })
                alice.hand(claim)
                alice.castsWithoutCosts(claim, target = quay)
                playOut()
                expect { quay.tapped shouldBe tapped }
            }
        }
    }

    // CR 614.12, 707.6, already worked (CR fixes 03): the player a Clone enters under chooses what it copies
    @Test
    fun aReanimatedClonesControllerChooses() = scenario {
        bob.graveyard(mimic)
        bob.battlefield(brute)
        alice.hand(summons)
        alice.castsWithoutCosts(summons, target = mimic)
        resolve()
        assertEquals(alice.id, pending?.player)
        playOut(brute)
        assertEquals(listOf(3, 3), state.battlefield.map { view()[it]!!.power })
    }

    // ---- 3. Under "Creatures lose all abilities" (CR 614.12)

    // CR 614.12, 702.54a, already worked (CR fixes 10): no bloodthirst, no counters
    @Test
    fun aCreatureLosingAllAbilitiesHasNoBloodthirst() = scenario {
        bob.battlefield(stripped)
        alice.hand(jab, raider)
        jabs("bob")
        alice.castsWithoutCosts(raider)
        playOut()
        expect { raider.power shouldBe 2 }
    }

    // ---- 4. Two instances of replicate (CR 702.56b)

    private val djinn = Cards.invent("Echo Djinn C18", "{3}{U}", "Creature — Djinn", "Each instant and sorcery spell you cast has replicate {1}.", "2/3")
    private val volley = Cards.invent("Arc Volley C18", "{R}", "Instant",
        "Replicate {1}{R} (When you cast this spell, copy it for each time you paid its replicate cost. You may choose new targets for the copies.)\n" +
            "Arc Volley C18 deals 1 damage to any target.")

    /** Casts [volley] at Bob, paying its own replicate [own] times and the Djinn's [given] times. */
    private fun Scenario.volleys(own: Int, given: Int) {
        alice.battlefield(djinn, *Array(9) { "Mountain" })
        alice.hand(volley)
        alice.casts(volley, target = "bob")
        listOf(own, given).forEach { times ->
            assertTrue(pending is Decision.ChooseNumber, "each replicate cost is asked for: $pending")
            answer(Answer.Number(times))
        }
        playOut("bob")
    }

    // CR 702.56b: each instance triggers for the payments made for it only
    @Test
    fun eachReplicateCopiesForItsOwnPayments() {
        listOf(Triple(2, 0, 3), Triple(1, 1, 3), Triple(0, 2, 3), Triple(0, 0, 1)).forEach { (own, given, damage) ->
            scenario {
                volleys(own, given)
                assertEquals(20 - damage, state.player(bob.id).life, "own $own, given $given")
            }
        }
    }

    // ---- 5–7. Devour (CR 702.82a)

    private val drake = Cards.invent("Gorge Drake C18", "{3}{B}{R}", "Creature — Dragon",
        "Flying\nDevour 2 (As this creature enters, you may sacrifice any number of creatures. It enters with twice that many +1/+1 counters on it.)", "3/3")

    // CR 702.82a, 614.12, already worked (CR fixes 03): the player it enters under devours, with creatures they control
    @Test
    fun devourAsksThePlayerItEntersUnder() = scenario(players = 3) {
        bob.graveyard(drake)
        bob.battlefield(brute)
        alice.battlefield(saproling)
        alice.hand(summons)
        alice.castsWithoutCosts(summons, target = drake)
        resolve()
        val choice = pending as? Decision.ChooseObjects ?: fail("Alice is asked: $pending")
        assertEquals(alice.id, choice.player)
        assertEquals(listOf(card(saproling)), choice.options)
        playOut(saproling)
        expect {
            drake.power shouldBe 5
            bob.battlefield has brute
        }
    }

    // CR 702.82a, 111.2, 614.12, already worked (CR fixes 03): a token created with devour
    @Test
    fun aTokenWithDevourDevours() = scenario {
        val matron = Cards.invent("Brood Matron C18", "{4}{R}{G}", "Creature — Dragon",
            "At the beginning of each upkeep, create a 1/1 red and green Dragon creature token with flying and devour 2.", "4/4")
        alice.battlefield(matron, saproling, saproling)
        advanceTo(TurnStep.Upkeep, turn = 2)
        playOut(saproling, saproling)
        assertEquals(5, token().power)
    }

    // CR 702.82a, 616.1c, f, already worked (CR fixes 03): entering as a copy of a creature with devour
    @Test
    fun aCopyOfADevourCreatureDevours() = scenario {
        alice.battlefield(drake, saproling, saproling)
        alice.hand(mimic)
        alice.castsWithoutCosts(mimic)
        resolve()
        alice.chooses(drake)
        alice.chooses(saproling, saproling)
        assertEquals(listOf(3, 7), state.battlefield.map { view()[it]!!.power }.sortedBy { it })
    }

    // ---- 8, 9. Unleash (CR 702.98a)

    private val reveler = Cards.invent("Snarling Reveler C18", "{1}{R}", "Creature — Devil",
        "Unleash (You may have this creature enter with a +1/+1 counter on it. It can't block as long as it has a +1/+1 counter on it.)", "2/1")

    // CR 702.98a, 614.12: a token copy's controller chooses
    @Test
    fun aTokenCopyOfAnUnleashCreature() = listOf(true, false).forEach { unleashed ->
        scenario {
            alice.battlefield(reveler)
            alice.hand(twin)
            alice.castsWithoutCosts(twin, target = reveler)
            resolve()
            // the question names the ability, not a stand-in
            assertTrue("Unleash" in may(alice).text, may(alice).text)
            if (unleashed) yes() else no()
            assertEquals(null, pending)
            assertEquals(if (unleashed) 3 else 2, token().power)
        }
    }

    // CR 608.3f, 702.98a: the token a copy of an unleash creature spell becomes
    @Test
    fun aCopiedUnleashSpell() = scenario {
        alice.hand(reveler, twinned)
        alice.castsWithoutCosts(reveler)
        alice.castsWithoutCosts(twinned, target = reveler)
        resolve()
        resolve()
        may(alice)
        yes()
        assertEquals(3, token().power)
    }

    // CR 702.98a, 707.5, already asked (CR fixes 03), but as "a replacement effect"
    @Test
    fun enteringAsACopyOfAnUnleashCreature() = scenario {
        bob.battlefield(reveler)
        alice.hand(mimic)
        alice.castsWithoutCosts(mimic)
        resolve()
        if (pending is Decision.May) yes()
        alice.chooses(reveler)
        assertTrue("Unleash" in may(alice).text, may(alice).text)
        yes()
        assertEquals(listOf(2, 3), state.battlefield.map { view()[it]!!.power }.sortedBy { it })
    }

    // CR 702.98a, 614.12, 110.2, already worked (CR fixes 03): the player it enters under decides, not its owner
    @Test
    fun unleashAsksThePlayerItEntersUnder() = scenario {
        bob.graveyard(reveler)
        alice.hand(summons)
        alice.castsWithoutCosts(summons, target = reveler)
        resolve()
        may(alice)
        yes()
        expect { reveler.power shouldBe 3 }
    }

    // ---- 10, 11. Cipher (CR 702.99a)

    private val incision = Cards.invent("Shadow Incision C18", "{4}{B}", "Sorcery",
        "Target opponent loses 3 life.\nCipher (Then you may exile this spell card encoded on a creature you control. Whenever that creature deals " +
            "combat damage to a player, its controller may cast a copy of the encoded card without paying its mana cost.)")
    private val heist = Cards.invent("Whisper Heist C18", "{3}{U}", "Sorcery",
        "Target opponent mills four cards.\nFlashback {U} (You may cast this card from your graveyard for its flashback cost. Then exile it.)\n" +
            "Cipher (Then you may exile this spell card encoded on a creature you control. Whenever that creature deals combat damage to a player, " +
            "its controller may cast a copy of the encoded card without paying its mana cost.)")

    // CR 702.99a, 707.12: the copy cast is no card: nothing is offered as it resolves, and the card stays encoded
    @Test
    fun aCopyOfACipherCardIsNotEncoded() = scenario {
        alice.battlefield(brute)
        alice.hand(incision)
        alice.castsWithoutCosts(incision, target = "bob")
        resolve()
        yes()
        if (pending is Decision.ChooseObjects) alice.chooses(brute)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(brute)
        advanceTo(TurnStep.CombatDamage)
        resolve()
        yes()
        if (pending is Decision.Targets) answer(Answer.Targets(listOf(target("bob"))))
        assertEquals(1, state.stack.size)
        resolve()
        assertEquals(null, pending)
        expect {
            bob.life shouldBe 11
            alice.exile.names shouldBe listOf(incision)
        }
    }

    // CR 702.99a, 702.34a, 608.2c: cast with flashback, it may still be exiled encoded: its creature copies it
    @Test
    fun aCipherCardCastWithFlashbackIsEncoded() = scenario {
        alice.battlefield(brute, "Island")
        alice.graveyard(heist)
        bob.library(*Array(10) { "Island" })
        alice.casts(heist, target = "bob")
        resolve()
        assertTrue("Cipher" in may(alice).text, may(alice).text)
        yes()
        if (pending is Decision.ChooseObjects) alice.chooses(brute)
        expect { alice.exile.names shouldBe listOf(heist) }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(brute)
        advanceTo(TurnStep.CombatDamage)
        resolve()
        yes()
        if (pending is Decision.Targets) answer(Answer.Targets(listOf(target("bob"))))
        resolveStack()
        expect { bob.graveyard.size shouldBe 8 }
    }

    // CR 702.34a: declined, flashback exiles it
    @Test
    fun aCipherCardCastWithFlashbackDeclined() = scenario {
        alice.battlefield(brute, "Island")
        alice.graveyard(heist)
        alice.casts(heist, target = "bob")
        resolve()
        no()
        assertEquals(null, pending)
        expect { alice.exile.names shouldBe listOf(heist) }
    }

    // CR 702.99a, 608.2c: given flashback, it may be encoded too
    @Test
    fun aCipherCardGivenFlashbackIsEncoded() = scenario {
        val recall = Cards.invent("Archive Recall C18", "{U}", "Instant",
            "Target instant or sorcery card in your graveyard gains flashback until end of turn. The flashback cost is equal to its mana cost.")
        alice.battlefield(brute, *Array(5) { "Swamp" })
        alice.graveyard(incision)
        alice.hand(recall)
        alice.castsWithoutCosts(recall, target = incision)
        resolve()
        alice.casts(incision, target = "bob")
        resolve()
        may(alice)
        yes()
        if (pending is Decision.ChooseObjects) alice.chooses(brute)
        assertEquals(null, pending)
        expect { alice.exile.names shouldBe listOf(incision) }
    }

    // CR 702.99a, 608.2c, n: a spell that would be exiled instead of going to the graveyard: encoding is the spell's own instruction, followed
    // first, so no order of replacements is asked
    @Test
    fun encodingComesBeforeExilingItInstead() = scenario {
        val keeper = Cards.invent("Archive Keeper C18", "{2}{U}", "Creature — Human Wizard",
            "Once during each of your turns, you may cast an instant or sorcery spell from your graveyard. If a spell cast this way would be put into your " +
                "graveyard, exile it instead.", "3/4")
        alice.battlefield(keeper, *Array(5) { "Swamp" })
        alice.graveyard(incision)
        alice.casts(incision, target = "bob")
        resolve()
        assertTrue("Cipher" in may(alice).text, may(alice).text)
        yes()
        if (pending is Decision.ChooseObjects) alice.chooses(keeper)
        assertEquals(null, pending)
        expect { alice.exile.names shouldBe listOf(incision) }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(keeper)
        advanceTo(TurnStep.CombatDamage)
        resolve()
        may(alice)
    }

    // ---- 12. Evolve on a noncreature permanent (CR 702.100c)

    private val skiff = Cards.invent("Rustfin Skiff C18", "{2}{G}{U}", "Artifact — Vehicle",
        "Evolve (Whenever a creature you control enters, if that creature has greater power or toughness than this creature, put a +1/+1 counter on " +
            "this creature.)\nCrew 2 (Tap any number of creatures you control with total power 2 or more: This Vehicle becomes an artifact creature until end of turn.)", "1/1")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // CR 702.100c, 208.3: an uncrewed Vehicle doesn't evolve; crewed, it does
    @Test
    fun aNoncreaturePermanentDoesNotEvolve() = listOf(false, true).forEach { crewed ->
        scenario {
            val second = Cards.invent("Second Brute C18", "{3}{G}", "Creature — Ogre", "", "4/4")
            alice.battlefield(skiff, brute)
            alice.hand(second)
            if (crewed) { alice.activates(skiff, choosing = listOf(brute)); resolve() }
            alice.castsWithoutCosts(second)
            resolve()
            assertEquals(if (crewed) 1 else 0, state.stack.size)
            playOut()
            expect { skiff.counters(p1p1) shouldBe if (crewed) 1 else 0 }
        }
    }

    // CR 702.100a, 603.10a: the creature that entered counts as it last existed (as before the fix)
    @Test
    fun evolveReadsACreatureThatLeft() = scenario {
        val newt = Cards.invent("Tidepool Newt C18", "{G}", "Creature — Salamander", "Evolve", "1/1")
        val end = Cards.invent("Swift End C18", "{B}", "Instant", "Destroy target creature.")
        alice.battlefield(newt)
        alice.hand(brute, end)
        alice.castsWithoutCosts(brute)
        resolve()
        alice.castsWithoutCosts(end, target = brute)
        playOut()
        expect {
            brute.zone shouldBe Zone.Graveyard
            newt.counters(p1p1) shouldBe 1
        }
    }
}
