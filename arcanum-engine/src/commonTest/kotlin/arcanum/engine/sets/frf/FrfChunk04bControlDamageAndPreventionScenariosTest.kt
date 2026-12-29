package arcanum.engine.sets.frf

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** FRF chunk 04b: two creatures dealing damage by toughness to each other, all creatures of a power taken for a turn, hands discarded and drawn less one, a
 * creature that gives itself away, a card that puts itself from exile onto the battlefield, damage by a card revealed at random, and prevented damage
 * dealt to a creature. */
class FrfChunk04bControlDamageAndPreventionScenariosTest {
    private val trial = Cards.invent("Toughness Trial", "{1}{B}{G}", "Instant",
        "Choose target creature you control and target creature an opponent controls. Each of those creatures deals damage equal to its toughness to the other.")
    private val riot = Cards.invent("Rule of the Riot", "{4}{R}{R}", "Sorcery",
        "Choose one —\n" +
            "• Gain control of all creatures with power 4 or greater until end of turn. Untap those creatures. They gain haste until end of turn.\n" +
            "• Gain control of all creatures with power 3 or less until end of turn. Untap those creatures. They gain haste until end of turn.")
    private val bargain = Cards.invent("Penumbral Bargain", "{2}{B}", "Sorcery",
        "Each player discards all the cards in their hand, then draws that many cards minus one.")
    private val turncoat = Cards.invent("Meek Turncoat", "{1}{R}", "Creature — Human Rogue",
        "{T}: Draw two cards. Target opponent gains control of this creature. Activate only during your turn.", "2/1")
    private val harm = Cards.invent("Harm Redirected", "{5}{W}", "Instant",
        "Prevent all damage that would be dealt to you and permanents you control this turn by sources you don't control. If damage is prevented this way, " +
            "you may have Harm Redirected deal that much damage to target creature.")
    private val tideshaper = Cards.invent("Tideshaper Exile", "{4}{U}", "Creature — Elemental",
        "Flying\nWhenever this creature attacks, tap all creatures defending player controls.\n" +
            "{3}{B/G}{B/G}: Put this card from exile onto the battlefield tapped. Activate only as a sorcery.", "3/5")
    private val fire = Cards.invent("Overfriendly Fire", "{3}{R}", "Instant",
        "Target creature's controller reveals a card at random from their hand. Overfriendly Fire deals damage to that creature and that player equal to the revealed card's mana value.")

    private val fell = Cards.invent("Frf04b Fell", "{0}", "Instant", "Destroy target creature.")
    private val jolt = Cards.invent("Frf04b Jolt", "{0}", "Instant", "Frf04b Jolt deals 3 damage to any target.")
    private val certainty = Cards.invent("Frf04b Certainty", "{0}", "Instant", "Damage can't be prevented this turn.")
    private val theft = Cards.invent("Frf04b Theft", "{0}", "Instant",
        "Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn.")
    private val banner = Cards.invent("Frf04b Banner", "{0}", "Enchantment", "Creatures you control get +1/+1.")
    private val goat = Cards.invent("Frf04b Goat", "{0}", "Creature — Goat", "", "1/1")
    private val latecomer = Cards.invent("Frf04b Latecomer", "{0}", "Creature — Ogre", "Flash", "4/4")
    private val cleric = Cards.invent("Frf04b Cleric", "{0}", "Creature — Cleric", "Lifelink", "1/4")
    private val asp = Cards.invent("Frf04b Asp", "{0}", "Creature — Snake", "Deathtouch", "0/1")
    private val lancer = Cards.invent("Frf04b Lancer", "{0}", "Creature — Knight", "Double strike", "2/2")

    private val harmQuestion = "If damage is prevented this way, you may have Harm Redirected deal that much damage to target creature."

    private fun Scenario.libraries(vararg players: ScenarioPlayer) = players.forEach { it.library(*Array(8) { "Island" }) }
    private fun Scenario.damageOn(name: String): Int = state.objOrThrow(card(name)).damage
    /** Casts [spell] and lets everything resolve up to a question. */
    private fun Scenario.play(player: ScenarioPlayer, spell: String, target: String? = null) {
        while (state.priority.holder != player.id) passPriority()
        player.casts(spell, target = target)
        resolveAll()
    }
    private fun Scenario.exileActivations(player: ScenarioPlayer): Int =
        Engine.options(state, player.id).filterIsInstance<Input.Activate>().count { state.obj(it.source)?.zone == Zone.Exile }

    // ---- Toughness Trial

    // CR 608.2f, 120.1, 702.15b: toughness, not power, both at once; each is the source of its own damage, so the lifelink creature's 4 gain its
    // controller 4 life
    @Test
    fun trialDealsDamageByToughnessBothWays() = scenario {
        alice.battlefield(cleric)
        bob.battlefield(Plain.ogre)
        alice.hand(trial)
        alice.castsWithoutCosts(trial, targets = listOf(cleric, Plain.ogre))
        resolve()
        expect {
            alice.battlefield has cleric
            bob.graveyard has Plain.ogre
            alice.life shouldBe 24
            bob.life shouldBe 20
        }
        assertEquals(3, damageOn(cleric))
    }

    // CR 702.2b, 704.5h: 1 damage from the deathtouch creature destroys the giant, which deals its damage at the same time
    @Test
    fun trialWithADeathtouchCreatureKillsBoth() = scenario {
        alice.battlefield(asp)
        bob.battlefield(Plain.giant)
        alice.hand(trial)
        alice.castsWithoutCosts(trial, targets = listOf(asp, Plain.giant))
        resolve()
        expect {
            alice.graveyard has asp
            bob.graveyard has Plain.giant
        }
    }

    // CR 608.2b: with either creature gone the other neither deals nor is dealt damage
    @Test
    fun trialDoesNothingWithOneCreatureGone() = scenario {
        alice.battlefield(cleric, "Swamp", "Forest", "Forest")
        bob.battlefield(Plain.giant)
        alice.hand(trial, fell)
        alice.casts(trial, targets = listOf(cleric, Plain.giant))
        alice.casts(fell, target = cleric)
        resolveAll()
        expect {
            alice.graveyard has trial
            alice.life shouldBe 20
        }
        assertEquals(0, damageOn(Plain.giant))
    }

    @Test
    fun trialLeavesYourCreatureAloneWhenTheirsIsGone() = scenario {
        alice.battlefield(cleric, "Swamp", "Forest", "Forest")
        bob.battlefield(Plain.giant)
        alice.hand(trial, fell)
        alice.casts(trial, targets = listOf(cleric, Plain.giant))
        alice.casts(fell, target = Plain.giant)
        resolveAll()
        expect {
            alice.graveyard has trial
            alice.life shouldBe 20
        }
        assertEquals(0, damageOn(cleric))
    }

    // CR 115.1a, 102.3: with three players the second creature may be any opponent's, never your own
    @Test
    fun trialTakesACreatureOfAnyOpponentButNotYourOwn() {
        scenario(players = 3) {
            alice.battlefield(cleric, Plain.turtle, "Swamp", "Forest", "Forest")
            bob.battlefield(Plain.bear)
            carol.battlefield(Plain.ogre)
            alice.hand(trial)
            alice.casts(trial, targets = listOf(cleric, Plain.ogre))
            resolveAll()
            expect {
                carol.graveyard has Plain.ogre
                bob.battlefield has Plain.bear
            }
        }
        scenario(players = 3) {
            alice.battlefield(cleric, Plain.turtle, "Swamp", "Forest", "Forest")
            bob.battlefield(Plain.bear)
            alice.hand(trial)
            assertFails { alice.casts(trial, targets = listOf(cleric, Plain.turtle)) }
        }
    }

    // ---- Rule of the Riot

    // CR 611.2c: the creatures are those with power 4 or greater as it begins, yours too: Bob's Ogre is 3/3 once his Banner no longer counts for it, and
    // is untapped and has haste all the same; one that comes later isn't taken; CR 514.2, 613.1b: each goes back to its own controller
    @Test
    fun riotTakesEveryBigCreatureAndGivesEachBack() = scenario(players = 3) {
        alice.battlefield(Plain.dragon, tapped = true)
        bob.battlefield(Plain.ogre, tapped = true)
        bob.battlefield(banner)
        carol.battlefield(Plain.giant, tapped = true)
        carol.battlefield(Plain.bear, tapped = true)
        alice.hand(riot)
        carol.hand(latecomer)
        libraries(alice, bob, carol)
        alice.castsWithoutCosts(riot, modes = listOf(0))
        resolve()
        expect {
            Plain.ogre.controller shouldBe alice.id
            Plain.ogre.power shouldBe 3
            Plain.giant.controller shouldBe alice.id
            Plain.bear.controller shouldBe carol.id
            Plain.bear.tapped shouldBe true
            Plain.bear lacksKeyword Keyword.Haste
            listOf(Plain.dragon, Plain.ogre, Plain.giant).forEach {
                it.tapped shouldBe false
                it hasKeyword Keyword.Haste
            }
        }
        play(carol, latecomer)
        expect { latecomer.controller shouldBe carol.id }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            Plain.dragon.controller shouldBe alice.id
            Plain.ogre.controller shouldBe bob.id
            Plain.giant.controller shouldBe carol.id
            Plain.giant lacksKeyword Keyword.Haste
        }
    }

    // CR 700.2a (the mode is chosen on casting), 702.10b: the small ones, which may attack their owner at once
    @Test
    fun riotTakesTheSmallCreaturesToAttackWith() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        bob.battlefield(Plain.bear, tapped = true)
        bob.battlefield(Plain.dragon, tapped = true)
        alice.hand(riot)
        alice.casts(riot, modes = listOf(1))
        resolveAll()
        expect {
            Plain.bear.controller shouldBe alice.id
            Plain.dragon.controller shouldBe bob.id
            Plain.dragon.tapped shouldBe true
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 18 }
    }

    // ---- Penumbral Bargain

    // CR 608.2e, 107.1b: each draws for what they discarded themselves, less one: four, one and no cards become three, none and none
    @Test
    fun bargainCountsEachPlayersOwnDiscards() = scenario(players = 3) {
        libraries(alice, bob, carol)
        alice.hand(bargain, Plain.study, Plain.heal, Plain.bear, "Forest")
        bob.hand(Plain.ogre)
        alice.castsWithoutCosts(bargain)
        resolve()
        expect {
            alice.hand.size shouldBe 3
            bob.hand.size shouldBe 0
            carol.hand.size shouldBe 0
            alice.graveyard.size shouldBe 5
            bob.graveyard has Plain.ogre
            bob.library.size shouldBe 8
            carol.library.size shouldBe 8
        }
    }

    // ---- Meek Turncoat

    // CR 611.2a, 602.5b, 302.6: Carol keeps it for good; she can't use it on Bob's turn, and on hers it has untapped and goes on to Alice
    @Test
    fun turncoatGoesFromPlayerToPlayer() = scenario(players = 3) {
        libraries(alice, bob, carol)
        alice.battlefield(turncoat)
        alice.activates(turncoat, target = "carol")
        resolveAll()
        expect {
            alice.hand.size shouldBe 2
            carol.hand.size shouldBe 0
            turncoat.controller shouldBe carol.id
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        assertFalse(turncoat in activatable(bob))
        bob.passes()
        assertFalse(turncoat in activatable(carol), "not on another player's turn")
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertTrue(turncoat in activatable(carol))
        carol.activates(turncoat, target = "alice")
        resolveAll()
        expect {
            carol.hand.size shouldBe 3
            turncoat.controller shouldBe alice.id
        }
    }

    // CR 113.7a, 608.2c: destroyed in response, its ability still draws the cards; nothing changes hands
    @Test
    fun turncoatDestroyedInResponseStillDraws() = scenario {
        libraries(alice, bob)
        alice.battlefield(turncoat)
        alice.hand(fell)
        alice.activates(turncoat, target = "bob")
        alice.casts(fell, target = turncoat)
        resolveAll()
        expect {
            alice.hand.size shouldBe 2
            alice.graveyard has turncoat
            bob.battlefield lacks turncoat
        }
    }

    // CR 613.7b, 514.2: the later effect wins: Bob, who has it only until end of turn, gives it to Carol, and she keeps it after the turn
    @Test
    fun turncoatGivenAwayByAThiefStaysGiven() = scenario(players = 3) {
        libraries(alice, bob, carol)
        alice.battlefield(turncoat)
        bob.hand(theft)
        turn(2, active = bob)
        play(bob, theft, target = turncoat)
        bob.activates(turncoat, target = "carol")
        resolveAll()
        expect {
            turncoat.controller shouldBe carol.id
            bob.hand.size shouldBe 2
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { turncoat.controller shouldBe carol.id }
    }

    // ---- Tideshaper Exile

    // CR 508.5: only the creatures of the player it attacks
    @Test
    fun tideshaperTapsTheDefendingPlayersCreatures() = scenario(players = 3) {
        alice.battlefield(tideshaper, Plain.elf)
        bob.battlefield(Plain.bear, Plain.ogre)
        carol.battlefield(Plain.giant)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(tideshaper, defender = "bob")
        resolveAll()
        expect {
            Plain.bear.tapped shouldBe true
            Plain.ogre.tapped shouldBe true
            Plain.giant.tapped shouldBe false
            Plain.elf.tapped shouldBe false
        }
    }

    // CR 113.6m, 110.2a
    @Test
    fun tideshaperReturnsFromExileTapped() = scenario {
        alice.battlefield("Forest", "Forest", "Swamp", "Swamp", "Island")
        alice.exile(tideshaper)
        alice.activates(tideshaper)
        playOut()
        expect {
            alice.battlefield has tideshaper
            tideshaper.tapped shouldBe true
            tideshaper.controller shouldBe alice.id
            alice.exile.size shouldBe 0
        }
    }

    // CR 113.6m: not from the hand, the graveyard or the battlefield; CR 602.2: not by an opponent; CR 602.5d: not on Bob's turn
    @Test
    fun tideshaperReturnsOnlyFromExileOnItsOwnersTurn() {
        val lands = arrayOf("Forest", "Forest", "Swamp", "Swamp", "Island")
        scenario {
            alice.battlefield(*lands)
            alice.battlefield(tideshaper)
            alice.graveyard(tideshaper)
            alice.hand(tideshaper)
            assertFalse(tideshaper in activatable(alice))
        }
        scenario {
            alice.battlefield(*lands)
            bob.battlefield(*lands)
            bob.exile(tideshaper)
            assertEquals(0, exileActivations(alice), "an opponent's card")
            alice.passes()
            assertEquals(0, exileActivations(bob), "only as a sorcery")
        }
        scenario {
            bob.battlefield(*lands)
            bob.exile(tideshaper)
            turn(2, active = bob)
            assertEquals(1, exileActivations(bob))
        }
    }

    // CR 406.3a: exiled face down it has no abilities
    @Test
    fun tideshaperExiledFaceDownStaysThere() = scenario {
        alice.battlefield("Forest", "Forest", "Swamp", "Swamp", "Island")
        put(alice, listOf(tideshaper), Zone.Exile, faceDown = true)
        assertEquals(0, exileActivations(alice))
    }

    // CR 400.7: gone from exile in response, it is another object
    @Test
    fun tideshaperThatLeftExileInResponseStaysWhereItIs() = scenario {
        alice.battlefield("Forest", "Forest", "Swamp", "Swamp", "Island")
        alice.exile(tideshaper)
        alice.activates(tideshaper)
        move(tideshaper, Zone.Graveyard)
        resolveAll()
        expect {
            alice.graveyard has tideshaper
            alice.battlefield lacks tideshaper
        }
    }

    // ---- Overfriendly Fire

    // CR 608.2h, 608.2f, 701.20b: Carol reveals the card and keeps it; she and her creature are dealt its mana value
    @Test
    fun fireBurnsTheCreatureAndItsController() = scenario(players = 3) {
        carol.battlefield(Plain.giant)
        carol.hand(Plain.dragon)
        bob.hand(Plain.bear)
        alice.hand(fire)
        alice.castsWithoutCosts(fire, target = Plain.giant)
        resolve()
        expect {
            carol.life shouldBe 16
            bob.life shouldBe 20
            alice.life shouldBe 20
            carol.hand has Plain.dragon
            log mentions "Revealed(player=${carol.id}"
        }
        assertEquals(4, damageOn(Plain.giant))
    }

    // CR 120.8, 202.3a: no damage for a land card, nor with no card to reveal
    @Test
    fun fireDealsNothingForALandOrAnEmptyHand() {
        listOf(true, false).forEach { land ->
            scenario {
                bob.battlefield(Plain.elf)
                if (land) bob.hand("Forest")
                alice.hand(fire)
                alice.castsWithoutCosts(fire, target = Plain.elf)
                resolve()
                expect {
                    bob.life shouldBe 20
                    bob.battlefield has Plain.elf
                    alice.graveyard has fire
                }
                assertEquals(0, damageOn(Plain.elf))
            }
        }
    }

    // CR 608.2h: the creature's controller as the spell resolves: Carol, who took it in response, reveals and is dealt the damage
    @Test
    fun fireFollowsTheCreatureToItsNewController() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        bob.battlefield(Plain.giant)
        bob.hand(Plain.dragon)
        carol.hand(theft, Plain.study)
        alice.hand(fire)
        alice.casts(fire, target = Plain.giant)
        play(carol, theft, target = Plain.giant)
        resolveAll()
        expect {
            Plain.giant.controller shouldBe carol.id
            bob.life shouldBe 20
            carol.life shouldBe 19
        }
        assertEquals(1, damageOn(Plain.giant))
    }

    // ---- Harm Redirected

    // CR 615.5, 510.2, 615.13: three attackers of Bob's hit Alice, her planeswalker and Carol at once: one question, for all that was prevented for Alice; the
    // damage back without the Stack; damage to Carol is dealt
    @Test
    fun harmPreventsACombatAndDealsItAllBack() = scenario(players = 3) {
        libraries(alice, bob, carol)
        alice.battlefield(Plain.walker, counters = listOf(CounterKind.Loyalty to 4))
        alice.hand(harm)
        bob.battlefield(Plain.ogre, Plain.bear, Plain.elf, Plain.giant)
        turn(2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(bob.id, listOf(
            Attack(card(Plain.ogre), TargetRef.Player(alice.id)),
            Attack(card(Plain.bear), TargetRef.Object(card(Plain.walker))),
            Attack(card(Plain.elf), TargetRef.Player(carol.id)))))
        alice.castsWithoutCosts(harm, target = Plain.giant)
        resolve()
        while (pending == null && state.turn.step != TurnStep.EndOfCombat) if (state.priority.holder == null) declareNone() else passPriority()
        val question = decision<Decision.May>()
        assertEquals(alice.id, question.player)
        assertEquals(harmQuestion, question.text)
        answer(Answer.YesNo(true))
        assertNull(pending, "asked once")
        assertTrue(state.stack.isEmpty(), "no trigger")
        expect {
            alice.life shouldBe 20
            carol.life shouldBe 19
            Plain.walker.counters(CounterKind.Loyalty) shouldBe 4
            bob.graveyard has Plain.giant
            bob.battlefield has Plain.ogre
        }
    }

    // CR 510.4: first-strike and regular combat damage are two events, so it is asked twice; saying no leaves the damage prevented
    @Test
    fun harmAsksForEachDamageEvent() = scenario {
        libraries(alice, bob)
        alice.hand(harm)
        bob.battlefield(lancer, Plain.giant)
        turn(2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(lancer)
        alice.castsWithoutCosts(harm, target = Plain.giant)
        resolve()
        val answers = mutableListOf(false, true)
        var guard = 60
        while (state.turn.step != TurnStep.EndOfCombat && guard-- > 0) {
            if (pending is Decision.May) {
                assertEquals(0, damageOn(Plain.giant))
                answer(Answer.YesNo(answers.removeAt(0)))
            } else if (state.priority.holder == null) declareNone() else passPriority()
        }
        assertTrue(answers.isEmpty(), "asked twice")
        expect { alice.life shouldBe 20 }
        assertEquals(2, damageOn(Plain.giant))
    }

    // CR 615.1, 609.7: later damage the same turn too, to you and to your permanents, each time for the same target; the damage it deals to your own creature
    // and damage of your other spells isn't prevented (they are sources you control); CR 514.2: only this turn
    @Test
    fun harmCoversTheTurnButNotYourOwnSources() = scenario {
        libraries(alice, bob)
        alice.battlefield(Plain.giant, Plain.wall)
        alice.hand(harm, jolt)
        bob.hand(jolt, jolt, jolt)
        alice.castsWithoutCosts(harm, target = Plain.giant)
        resolve()
        play(bob, jolt, target = "alice")
        assertEquals(harmQuestion, decision<Decision.May>().text)
        answer(Answer.YesNo(true))
        expect { alice.life shouldBe 20 }
        assertEquals(3, damageOn(Plain.giant))
        play(bob, jolt, target = Plain.wall)
        answer(Answer.YesNo(false))
        assertEquals(0, damageOn(Plain.wall))
        assertEquals(3, damageOn(Plain.giant))
        play(alice, jolt, target = "alice")
        assertNull(pending)
        expect { alice.life shouldBe 17 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        play(bob, jolt, target = "alice")
        assertNull(pending)
        expect { alice.life shouldBe 14 }
    }

    // CR 615.1, 611.2c: it covers a permanent you get later too
    @Test
    fun harmCoversAPermanentThatCameLater() = scenario {
        alice.hand(harm, goat)
        bob.battlefield(Plain.giant)
        bob.hand(jolt)
        alice.castsWithoutCosts(harm, target = Plain.giant)
        resolve()
        play(alice, goat)
        play(bob, jolt, target = goat)
        answer(Answer.YesNo(true))
        expect { alice.battlefield has goat }
        assertEquals(3, damageOn(Plain.giant))
    }

    // CR 608.2h, 400.7: with the target gone by the time damage is prevented there is nothing to deal it to: prevented, and nothing asked
    @Test
    fun harmAsksNothingOnceTheTargetIsGone() = scenario {
        alice.hand(harm, fell)
        bob.battlefield(Plain.giant)
        bob.hand(jolt)
        alice.castsWithoutCosts(harm, target = Plain.giant)
        resolve()
        play(alice, fell, target = Plain.giant)
        play(bob, jolt, target = "alice")
        assertNull(pending)
        expect { alice.life shouldBe 20 }
    }

    // CR 608.2b: with its only target illegal as it would resolve, the spell does nothing: no damage is prevented
    @Test
    fun harmWithoutItsTargetPreventsNothing() = scenario {
        alice.hand(harm, fell)
        bob.battlefield(Plain.giant)
        bob.hand(jolt)
        alice.castsWithoutCosts(harm, target = Plain.giant)
        alice.casts(fell, target = Plain.giant)
        resolveAll()
        play(bob, jolt, target = "alice")
        assertNull(pending)
        expect { alice.life shouldBe 17 }
    }

    // CR 615.12: damage that can't be prevented is dealt, and none was prevented to deal back
    @Test
    fun harmDoesNothingAboutUnpreventableDamage() = scenario {
        alice.hand(harm)
        bob.battlefield(Plain.giant)
        bob.hand(certainty, jolt)
        alice.castsWithoutCosts(harm, target = Plain.giant)
        resolve()
        play(bob, certainty)
        play(bob, jolt, target = "alice")
        assertNull(pending)
        expect { alice.life shouldBe 17 }
        assertEquals(0, damageOn(Plain.giant))
    }
}
