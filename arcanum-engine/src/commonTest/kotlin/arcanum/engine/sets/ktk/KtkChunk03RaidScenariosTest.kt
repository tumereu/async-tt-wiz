package arcanum.engine.sets.ktk

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** KTK chunk 03: raid played, with and without an attack earlier in the turn. */
class KtkChunk03RaidScenariosTest {
    private val outrider = Cards.invent("Dustplain Outrider", "{1}{R}", "Creature — Human", "", "2/2")
    private val urchin = Cards.invent("Dustplain Urchin", "{W}", "Creature — Human", "", "1/1")
    private val behemoth = Cards.invent("Dustplain Behemoth", "{2}{G}", "Creature — Beast", "", "4/4")
    private val dart = Cards.invent("Dustplain Dart", "{R}", "Instant", "Dustplain Dart deals 1 damage to any target.")
    private val sanctuary = Cards.invent("Dustplain Sanctuary", "{2}{W}", "Enchantment", "Prevent all damage that would be dealt to you.")

    private val howl = Cards.invent("Horde Howl", "{2}{R}", "Sorcery",
        "When you next cast an instant or sorcery spell this turn, copy that spell. You may choose new targets for the copy.\n" +
            "Raid — If you attacked this turn, when you next cast an instant or sorcery spell this turn, copy that spell an additional time. You may choose new targets for the copy.")
    private val quarrels = Cards.invent("Hail of Quarrels", "{3}{R}{R}", "Sorcery",
        "Hail of Quarrels deals 4 damage to any target.\n" +
            "Raid — If you attacked this turn, instead Hail of Quarrels deals 5 damage to that permanent or player and the damage can't be prevented.")
    private val tuskbrute = Cards.invent("Boastful Tuskbrute", "{3}{B}", "Creature — Orc Warrior",
        "Raid — When this creature enters, you lose 4 life unless you attacked this turn.", "4/5")
    private val challenger = Cards.invent("Gorespattered Challenger", "{B}", "Creature — Human Warrior",
        "This creature can't block.\n" +
            "Raid — {1}{B}: Return this card from your graveyard to the battlefield. Activate only if you attacked this turn.", "2/1")
    private val skullseeker = Cards.invent("Steppe Skullseeker", "{1}{B}", "Creature — Human Warrior",
        "This creature enters tapped.\nRaid — When this creature enters, if you attacked this turn, target opponent discards a card.", "2/1")
    private val warcaller = Cards.invent("Steppe Warcaller", "{3}{R}", "Creature — Orc Shaman",
        "Raid — When this creature enters, if you attacked this turn, add {R}{W}{B}.", "3/3")
    private val clanmate = Cards.invent("Punctual Clanmate", "{3}{W}", "Creature — Human Warrior",
        "Raid — When this creature enters, if you attacked this turn, return target creature card with mana value 2 or less from your graveyard to the battlefield.", "3/2")
    private val hopeful = Cards.invent("Roll-Call Hopeful", "{1}{R}", "Creature — Human Warrior",
        "Raid — This creature enters with a +1/+1 counter on it if you attacked this turn.\n" +
            "This creature can't be blocked by creatures with power 1 or less.", "2/1")
    private val companion = Cards.invent("Windborne Companion", "{3}{W}{W}", "Creature — Bird",
        "Flying\nRaid — When this creature enters, if you attacked this turn, create a 3/4 white Bird creature token with flying.\n" +
            "Whenever this creature attacks, you gain 1 life for each attacking creature.", "3/4")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }

    /** Alice attacks Bob with [attackers] (nobody blocks) and moves on to her second main phase. */
    private fun Scenario.attackWith(vararg attackers: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(*attackers, defender = "bob")
        resolveAll()
        advanceTo(TurnStep.PostcombatMain)
    }

    /** Whether Alice may activate an ability of [name] now. */
    private fun Scenario.offers(name: String): Boolean =
        Engine.options(state, alice.id).filterIsInstance<Input.Activate>().any { it.source == card(name) }

    // CR 603.7b, 707.10c: after an attack two delayed triggers, so the next instant is copied twice; the one after it isn't copied
    @Test
    fun howlCopiesTheNextSpellTwiceAfterAnAttack() {
        for (attacked in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(outrider, *lands("Mountain", 5))
            alice.hand(howl, dart, dart)
            if (attacked) attackWith(outrider)
            val bobs = if (attacked) 18 else 20
            alice.casts(howl)
            resolveAll()
            alice.casts(dart, target = "bob")
            playOut("carol", "carol")
            expect {
                bob.life shouldBe bobs - 1
                carol.life shouldBe if (attacked) 18 else 19
            }
            alice.casts(dart, target = "bob")
            playOut("carol", "carol")
            expect {
                bob.life shouldBe bobs - 2
                carol.life shouldBe if (attacked) 18 else 19
            }
        }
    }

    // CR 608.2c: whether she attacked is asked as the sorcery resolves; an attack after it adds no second copy
    @Test
    fun howlBeforeTheAttackCopiesOnce() = scenario(players = 3) {
        alice.battlefield(outrider, *lands("Mountain", 4))
        alice.hand(howl, dart)
        alice.casts(howl)
        resolveAll()
        attackWith(outrider)
        alice.casts(dart, target = "bob")
        playOut("carol", "carol")
        expect {
            bob.life shouldBe 17
            carol.life shouldBe 19
        }
    }

    // CR 615.12: the 5 damage after an attack can't be prevented, the 4 without one can
    @Test
    fun quarrelsPiercePreventionAfterAnAttack() {
        for (attacked in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(outrider, *lands("Mountain", 10))
            alice.hand(quarrels, quarrels)
            carol.battlefield(sanctuary)
            if (attacked) attackWith(outrider)
            alice.casts(quarrels, target = "carol")
            resolveAll()
            expect { carol.life shouldBe if (attacked) 15 else 20 }
            alice.casts(quarrels, target = "bob")
            resolveAll()
            expect { bob.life shouldBe if (attacked) 13 else 16 }
        }
    }

    // CR 603.6a, 608.2c: "unless you attacked this turn" is no intervening "if": it is asked as the trigger resolves
    @Test
    fun tuskbruteCostsFourLifeWithoutAnAttack() {
        for (attacked in listOf(true, false)) scenario {
            alice.battlefield(outrider, *lands("Swamp", 4))
            alice.hand(tuskbrute)
            if (attacked) attackWith(outrider)
            alice.casts(tuskbrute)
            resolve()
            expect { stack.size shouldBe 1 }
            resolveAll()
            expect {
                alice.life shouldBe if (attacked) 20 else 16
                bob.life shouldBe if (attacked) 18 else 20
            }
        }
    }

    // CR 602.5b, 113.6m (the audit's doubt): only from the graveyard, and only once she attacked this turn
    @Test
    fun challengerReturnsFromTheGraveyardAfterAnAttack() = scenario {
        alice.battlefield(outrider, *lands("Swamp", 4))
        alice.graveyard(challenger)
        assertEquals(false, offers(challenger))
        attackWith(outrider)
        assertTrue(offers(challenger))
        alice.activates(challenger)
        resolveAll()
        expect {
            challenger.zone shouldBe Zone.Battlefield
            challenger.tapped shouldBe false
        }
        assertEquals(false, offers(challenger))
    }

    // CR 508.1, 602.5b: an opponent's attack isn't "you attacked"; CR 509.1b: it can't block
    @Test
    fun challengerCantBlockAndIgnoresAnOpponentsAttack() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(challenger, urchin, *lands("Swamp", 2))
        bob.battlefield(outrider)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(outrider)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { alice.blocks(challenger to outrider) }
    }

    @Test
    fun challengerStaysDeadOnAnOpponentsAttack() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(*lands("Swamp", 2))
        alice.graveyard(challenger)
        bob.battlefield(outrider)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(outrider)
        bob.passes()
        assertEquals(alice.id, state.priority.holder)
        assertEquals(false, offers(challenger))
    }

    // CR 614.1c, 603.4, 701.9a: it enters tapped either way; only after an attack does the chosen opponent discard
    @Test
    fun skullseekerEntersTappedAndMakesTheTargetDiscard() {
        for (attacked in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(outrider, *lands("Swamp", 2))
            alice.hand(skullseeker)
            bob.hand("Island")
            carol.hand("Forest")
            if (attacked) attackWith(outrider)
            alice.casts(skullseeker)
            resolveAll()
            assertEquals(attacked, pending != null)
            targetsIfAsked("carol")
            resolveAll()
            expect {
                skullseeker.tapped shouldBe true
                bob.hand.size shouldBe 1
                carol.hand.size shouldBe if (attacked) 0 else 1
            }
        }
    }

    // CR 605.1b, 603.3: triggered by entering, it is no mana ability: it uses the Stack, then adds one mana of each colour
    @Test
    fun warcallerAddsThreeColours() {
        for (attacked in listOf(true, false)) scenario {
            alice.battlefield(outrider, *lands("Mountain", 4))
            alice.hand(warcaller)
            if (attacked) attackWith(outrider)
            alice.casts(warcaller)
            resolve()
            expect {
                stack.size shouldBe if (attacked) 1 else 0
                alice.pool.size shouldBe 0
            }
            resolveAll()
            expect {
                alice.pool.mapNotNull { it.color }.toSet() shouldBe if (attacked) setOf(Color.Red, Color.White, Color.Black) else emptySet()
                alice.pool.size shouldBe if (attacked) 3 else 0
            }
        }
    }

    // CR 603.4, 202.3: a creature card with mana value 2 or less only
    @Test
    fun clanmateReturnsACheapCreature() {
        for (attacked in listOf(true, false)) scenario {
            alice.battlefield(outrider, *lands("Plains", 4))
            alice.hand(clanmate)
            alice.graveyard(urchin, behemoth, dart)
            if (attacked) attackWith(outrider)
            alice.casts(clanmate)
            resolveAll()
            targetsIfAsked(urchin)
            resolveAll()
            expect {
                urchin.zone shouldBe if (attacked) Zone.Battlefield else Zone.Graveyard
                behemoth.zone shouldBe Zone.Graveyard
            }
        }
    }

    // CR 614.1c: the counter comes with it as it enters, only after an attack
    @Test
    fun hopefulEntersBiggerAfterAnAttack() {
        for (attacked in listOf(true, false)) scenario {
            alice.battlefield(outrider, *lands("Mountain", 2))
            alice.hand(hopeful)
            if (attacked) attackWith(outrider)
            alice.casts(hopeful)
            resolveAll()
            expect {
                hopeful.counters(CounterKind.PowerToughness(1, 1)) shouldBe if (attacked) 1 else 0
                hopeful.power shouldBe if (attacked) 3 else 2
            }
        }
    }

    // CR 509.1b: a creature with power 1 can't block it, one with power 2 can
    @Test
    fun hopefulSlipsPastPowerOne() = scenario {
        alice.battlefield(hopeful)
        bob.battlefield(urchin, outrider)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hopeful)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(urchin to hopeful) }
        bob.blocks(outrider to hopeful)
    }

    // CR 603.4, 111.4; then CR 608.2h: 1 life for each creature attacking as the trigger resolves, whichever player each attacks
    @Test
    fun companionBringsASecondBird() = scenario {
        alice.battlefield(outrider, *lands("Plains", 5))
        alice.hand(companion)
        attackWith(outrider)
        alice.casts(companion)
        resolveAll()
        expect {
            "Bird Token".power shouldBe 3
            "Bird Token".toughness shouldBe 4
            "Bird Token" hasKeyword Keyword.Flying.kind
        }
    }

    @Test
    fun companionAloneWithoutAnAttackThenGainsLifeForEachAttacker() = scenario {
        alice.battlefield(companion, outrider, urchin, *lands("Plains", 5))
        alice.hand(companion)
        alice.casts(companion)
        resolveAll()
        assertEquals(0, tokens("Bird Token").size)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(companion, outrider)
        resolveAll()
        expect { alice.life shouldBe 22 }
    }
}
