package arcanum.engine.sets.thb

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.spm.loreChapter
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals

/** Chunk 9a of THB: a creature putting the cards it exiled onto the battlefield when it dies, Auras returned from the graveyard onto creatures
 * for a turn, an opponent sacrificing after combat damage, a counterspell for every opponent's spell and ability, and a Saga tapping one
 * opponent's nonland permanents through their next untap step. */
class ThbChunk09aEffectsScenariosTest {
    private val sentry = Cards.invent("Thb Gravewarden Sentry", "{3}{B}{B}", "Creature — Skeleton Soldier", """
        Whenever this creature attacks, exile target creature card from your graveyard.
        When this creature dies, put all cards exiled with it onto the battlefield.
    """.trimIndent(), "4/5")
    private val herald = Cards.invent("Thb Tempest Auraspeaker", "{2}{R}", "Creature — Human Shaman", """
        Haste
        When this creature enters, return any number of Aura cards from your graveyard to the battlefield attached to creatures you control. Exile those Auras at the beginning of your next end step. If those Auras would leave the battlefield, exile them instead of putting them anywhere else.
    """.trimIndent(), "3/2")
    private val demon = Cards.invent("Thb Demon of Abhorrence", "{5}{B}{B}", "Creature — Demon", """
        Flying, trample
        Whenever this creature deals combat damage to a player, that player sacrifices a creature of their choice.
    """.trimIndent(), "7/7")
    private val denial = Cards.invent("Thb Cyclone Refusal", "{2}{U}", "Instant",
        "For each spell and ability your opponents control, counter it unless its controller pays {4}.")
    private val kiora = Cards.invent("Thb Nerissa Humbles the Deep", "{5}{U}{U}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
        I — Create an 8/8 blue Kraken creature token with hexproof.
        II — Tap all nonland permanents target opponent controls. They don't untap during their controller's next untap step.
        III — Gain control of target permanent an opponent controls. Untap it.
    """.trimIndent())

    private val bear = Cards.invent("Thb Chunk09a Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Thb Chunk09a Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val brute = Cards.invent("Thb Chunk09a Brute", "{4}{G}", "Creature — Beast", "", "5/5")
    private val relic = Cards.invent("Thb Chunk09a Relic", "{1}", "Artifact", "")
    private val pumper = Cards.invent("Thb Chunk09a Pumper", "{1}{R}", "Creature — Goblin", "{1}: This creature gets +1/+0 until end of turn.", "1/1")
    private val might = Cards.invent("Thb Chunk09a Might", "{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +2/+0.
    """.trimIndent())
    private val ward = Cards.invent("Thb Chunk09a Ward", "{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +0/+2.
    """.trimIndent())
    private val fertile = Cards.invent("Thb Chunk09a Fertile Ground", "{G}", "Enchantment — Aura", "Enchant land")
    private val disenchant = Cards.invent("Thb Chunk09a Disenchant", "{W}", "Instant", "Destroy target enchantment.")
    private val shock = Cards.invent("Thb Chunk09a Shock", "{R}", "Instant", "Thb Chunk09a Shock deals 2 damage to target player.")

    // CR 607.2a, 603.10a, 110.2a: the Bear the attack trigger exiled comes back under Alice's control when the Sentry dies blocked by the Brute
    @Test
    fun sentryPutsWhatItExiledOntoTheBattlefieldWhenItDies() = scenario {
        alice.battlefield(sentry)
        alice.graveyard(bear)
        bob.battlefield(brute)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(sentry)
        playOut(bear)
        expect { alice.exile has bear }
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(brute to sentry)
        advanceTo(TurnStep.CombatDamage)
        playOut()
        expect {
            alice.graveyard has sentry
            alice.battlefield has bear
        }
    }

    // CR 303.4f, 303.4d: the two creature Auras enter attached to the Bear; the Aura with enchant land has no creature to enchant and stays in the
    // graveyard. CR 614.1a: the destroyed one goes to exile instead of the graveyard; CR 603.7: the other is exiled at Alice's end step
    @Test
    fun heraldReturnsAurasForATurn() = scenario {
        alice.battlefield(bear, "Mountain", "Mountain", "Mountain", "Plains")
        alice.graveyard(might, ward, fertile)
        alice.hand(herald, disenchant)
        alice.library("Plains", "Plains")
        bob.library("Plains", "Plains")
        alice.casts(herald)
        allPass()
        while (pending !is Decision.ChooseObjects) allPass()
        assertEquals(setOf(card(might), card(ward), card(fertile)), decision<Decision.ChooseObjects>().options.toSet())
        playOut(might, ward, fertile, bear)
        expect {
            bear.power shouldBe 4
            bear.toughness shouldBe 4
            alice.graveyard has fertile
        }
        alice.casts(disenchant, target = ward)
        allPass()
        expect {
            alice.exile has ward
            bear.toughness shouldBe 2
        }
        advanceTo(TurnStep.End)
        playOut()
        expect {
            alice.exile has might
            bear.power shouldBe 2
        }
    }

    // CR 608.2c, 701.21a: Carol, the damaged player, chooses which of her creatures to sacrifice; Bob keeps his
    @Test
    fun demonMakesTheDamagedPlayerSacrifice() = scenario(players = 3) {
        alice.battlefield(demon)
        bob.battlefield(bear)
        carol.battlefield(ogre, brute)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(demon, defender = "carol")
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) carol.blocks()
        advanceTo(TurnStep.CombatDamage)
        while (pending !is Decision.ChooseObjects) allPass()
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
        carol.chooses(ogre)
        expect {
            carol.graveyard has ogre
            carol.battlefield has brute
            bob.battlefield has bear
        }
    }

    // CR 118.12, 701.6a: Bob pays {4} and his Bear resolves; Carol can't pay, so her Shock and her Pumper's ability are countered
    @Test
    fun cycloneRefusalCountersEachUnlessPaid() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(denial)
        bob.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        bob.hand(bear)
        carol.battlefield(pumper, "Mountain", "Mountain")
        carol.hand(shock)
        turn(number = 2, active = bob)
        bob.casts(bear)
        bob.passes()
        carol.casts(shock, target = "alice")
        carol.activates(pumper)
        carol.passes()
        alice.casts(denial)
        playOut()
        expect {
            bob.battlefield has bear
            carol.graveyard has shock
            alice.life shouldBe 20
            pumper.power shouldBe 1
        }
    }

    // CR 701.26a, 502.3: chapter II taps Bob's nonland permanents (not his land, not Carol's creature); they stay tapped through Bob's next untap step
    @Test
    fun sagaTapsTargetOpponentsNonlandPermanentsThroughTheirUntap() = scenario(players = 3) {
        bob.battlefield(bear, relic, "Forest")
        carol.battlefield(ogre)
        loreChapter(kiora, 2)
        while (pending !is Decision.Targets) resolve()
        answer(Answer.Targets(listOf(TargetRef.Player(bob.id))))
        playOut()
        expect {
            bear.tapped shouldBe true
            relic.tapped shouldBe true
            ogre.tapped shouldBe false
        }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        expect {
            bear.tapped shouldBe true
            relic.tapped shouldBe true
        }
    }
}
