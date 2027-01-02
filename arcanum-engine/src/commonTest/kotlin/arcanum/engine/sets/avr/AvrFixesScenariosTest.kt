package arcanum.engine.sets.avr

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.RandomKind
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull

/**
 * Avacyn Restored fixes in play: prevention shields among other prevention effects in the order the affected player chooses (CR 616.1e), an Aura with
 * nothing to enchant in a library or another hidden zone (CR 303.4g, 608.2d) and random destruction beside an indestructible permanent (CR 702.12b).
 */
class AvrFixesScenariosTest {
    // ---- 1. Prevention shields and other prevention effects (CR 616.1e, 615.7)

    private val halver = Cards.invent("Dawnward Halver", "{5}{W}", "Creature — Angel",
        "If a source would deal damage to you or a permanent you control, prevent half that damage, rounded up.", "5/5")
    private val wards = Cards.invent("Hearth Wards AF", "{2}{W}", "Enchantment", "If a source would deal damage to you, prevent 1 of that damage.")
    private val ward = Cards.invent("Momentary Ward AF", "{W}", "Instant", "Prevent the next 3 damage that would be dealt to you this turn.")
    private val veil = Cards.invent("Slight Veil AF", "{W}", "Instant", "Prevent the next 1 damage that would be dealt to target creature this turn.")
    private val ember = Cards.invent("Measured Ember AF", "{X}{R}", "Instant", "Measured Ember AF deals X damage to any target.")
    private val brute = Cards.invent("Fixes Brute AF", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val boar = Cards.invent("Fixes Boar AF", "{2}{G}", "Creature — Boar", "", "3/3")

    private fun Scenario.play(player: ScenarioPlayer, spell: String, target: String? = null, x: Int? = null) {
        player.castsWithoutCosts(spell, target = target, x = x)
        resolveAll()
    }

    /** [player] is asked which effect applies first to damage: the shield, or the other one. */
    private fun Scenario.first(player: ScenarioPlayer, shield: Boolean) {
        val asked = decision<Decision.ChooseReplacement>()
        assertEquals(player.id, asked.player)
        assertEquals(2, asked.options.size)
        answer(Answer.Replacement(asked.options.single { (it.text?.startsWith("Prevent the next") == true) == shield }.index))
    }

    private fun embered(damage: Int, permanent: String, shieldFirst: Boolean?, life: Int) = scenario {
        alice.battlefield(permanent)
        alice.hand(ward)
        bob.hand(ember)
        play(alice, ward)
        play(bob, ember, target = "alice", x = damage)
        shieldFirst?.let { first(alice, it) }
        assertNull(pending)
        expect { alice.life shouldBe life }
    }

    // CR 616.1e, f: half of 7, rounded up, leaves 3, which the shield prevents
    @Test
    fun halfThenTheShield() = embered(7, halver, shieldFirst = false, life = 20)

    // CR 616.1e, f: the shield first leaves 4, half of it 2
    @Test
    fun theShieldThenHalf() = embered(7, halver, shieldFirst = true, life = 18)

    // CR 616.1e: 5 less 1 and 3 is 1 in either order, so nothing is asked
    @Test
    fun aShieldAndAFixedAmountArentAsked() = embered(5, wards, shieldFirst = null, life = 19)

    // CR 616.1e, 615.7: none of 3 damage is left either way, so nothing is asked, and no more of the shield is used than needed: 1 of it is left for the
    // next damage (3 with the Wards' own 1)
    @Test
    fun noMoreOfAShieldIsUsedThanNeeded() = scenario {
        alice.battlefield(wards)
        alice.hand(ward)
        bob.hand(ember, ember)
        play(alice, ward)
        play(bob, ember, target = "alice", x = 3)
        assertNull(pending)
        expect { alice.life shouldBe 20 }
        play(bob, ember, target = "alice", x = 3)
        assertNull(pending)
        expect { alice.life shouldBe 19 }
    }

    // CR 616.1, 616.1e: the controller of the permanent chooses, whoever's the effects are (3 players): 3 damage, half prevented, then the shield's 1; or the
    // shield's 1, then half of 2
    @Test
    fun thePermanentsControllerOrdersThem() = listOf(true to 1, false to 0).forEach { (shieldFirst, damage) ->
        scenario(players = 3) {
            carol.battlefield(halver, boar)
            alice.hand(veil)
            bob.hand(ember)
            play(alice, veil, target = boar)
            play(bob, ember, target = boar, x = 3)
            first(carol, shieldFirst)
            assertNull(pending)
            assertEquals(damage, state.objOrThrow(card(boar)).damage)
        }
    }

    // ---- 2. An Aura with nothing to enchant (CR 303.4g, 608.2d)

    private val mantle = Cards.invent("Clinging Mantle AF", "{1}{G}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
    private val homebound = Cards.invent("Homebound Mantle AF", "{1}{G}", "Enchantment — Aura", "Enchant creature you control\nEnchanted creature gets +1/+1.")
    private val offering = Cards.invent("Undercroft Offering AF", "{1}{G}", "Sorcery",
        "Reveal the top card of your library. If it's a permanent card, you may put it onto the battlefield. Otherwise, you may put it on the bottom of your library.")
    private val glance = Cards.invent("Undercroft Glance AF", "{1}{G}", "Sorcery",
        "Look at the top card of your library. If it's a permanent card, you may put it onto the battlefield.")

    private fun mayPut(name: String, player: Players, reveal: Boolean): String = Cards.define(name, CardDefinition(Layout.Normal, listOf(FaceDefinition(
        name, ManaCost.parse("{G}"), types = listOf(CardType.Sorcery),
        abilities = listOf(Ability.Spell(Instructions(steps = listOfNotNull(
            Step.Do(Effect.Reveal(Objects.LibraryCards(player, Value.Fixed(1), fromTop = true))).takeIf { reveal },
            Step.May(listOf(Step.Do(Effect.Move(Objects.LibraryCards(player, Value.Fixed(1), fromTop = true), Destination(Zone.Battlefield)))), player),
        )))),
    ))))

    /** "You may put the top card of your library onto the battlefield." */
    private val blind = mayPut("Blind Offering AF", Players.You, reveal = false)

    /** "Your opponent reveals the top card of their library. They may put it onto the battlefield." */
    private val theirs = mayPut("Foreign Offering AF", Players.Each(PlayerFilter.Opponent), reveal = true)

    // CR 303.4g, 608.2d: the Aura revealed would stay in the library, so Alice can't choose to put it there; not put there, it may go to the bottom
    @Test
    fun anAuraRevealedWithNothingToEnchantIsntAskedAbout() = scenario(players = 3) {
        alice.hand(offering)
        alice.library(mantle, "Island")
        play(alice, offering)
        may(true)
        assertNull(pending)
        expect { alice.library.names shouldBe listOf("Island", mantle) }
    }

    // CR 303.4f: with a creature to enchant, it is asked about and enters attached to it
    @Test
    fun anAuraRevealedWithACreatureThereIsAskedAbout() = scenario(players = 3) {
        carol.battlefield(boar)
        alice.hand(offering)
        alice.library(mantle, "Island")
        play(alice, offering)
        may(true)
        if (pending is Decision.ChooseObjects) alice.chooses(boar)
        assertNull(pending)
        expect { alice.battlefield has mantle }
        assertEquals(TargetRef.Object(card(boar)), state.objOrThrow(card(mantle)).attachedTo)
    }

    // CR 303.4g, 608.2d, I-D18: the same for one only Alice looks at; with "Skip when I have no choice" off she is asked, and only "no" is accepted
    @Test
    fun anAuraLookedAtWithNothingToEnchantCantBePut() = listOf(true, false).forEach { skips ->
        scenario {
            alice.skipWhenNoChoice = skips
            alice.hand(glance)
            alice.library(mantle, "Island")
            play(alice, glance)
            if (!skips) {
                assertFalse(decision<Decision.May>().payable)
                assertFailsWith<IllegalArgumentException> { answer(Answer.YesNo(true)) }
                may(false)
            }
            assertNull(pending)
            expect { alice.library.names shouldBe listOf(mantle, "Island") }
        }
    }

    // CR 401.2, 608.2d: a card nobody has seen is asked about: that it isn't would tell what it is
    @Test
    fun anUnseenCardIsAskedAbout() = scenario {
        alice.hand(blind)
        alice.library(mantle, "Island")
        play(alice, blind)
        may(true)
        assertNull(pending)
        expect { alice.library.names shouldBe listOf(mantle, "Island") }
    }

    // CR 303.4f, 303.4g: it would enter under Bob's control, who controls no creature to enchant, though Alice, whose spell it is, does
    @Test
    fun whatItCouldEnchantIsSeenFromWhoWouldPutIt() = scenario {
        alice.battlefield(boar)
        alice.hand(theirs)
        bob.library(homebound, "Island")
        play(alice, theirs)
        assertNull(pending)
        expect { bob.library.names shouldBe listOf(homebound, "Island") }
    }

    // ---- 3. Destroyed at random (CR 608.2d, 701.8a, 702.12b)

    private val aim = CounterKind.Named("aim")
    private val splinters = Cards.invent("Barrage of Splinters AF", "{4}{R}{R}", "Enchantment",
        "At the beginning of your end step, if two or more permanents you don't control have an aim counter on them, destroy one of those permanents at random.")
    private val obelisk = Cards.invent("Unbroken Obelisk AF", "{3}", "Artifact", "Indestructible")
    private val verdict = Cards.invent("Blind Verdict AF", "{2}{W}", "Instant", "Choose a creature at random that attacked this turn. Destroy that creature.")
    private val colossus = Cards.invent("Unbroken Colossus AF", "{5}", "Artifact Creature — Golem", "Indestructible", "3/3")

    // CR 608.2d, 702.12b: a permanent that can't be destroyed isn't among those one is picked from (3 players)
    @Test
    fun anIndestructiblePermanentIsntPickedToBeDestroyed() = scenario(players = 3) {
        alice.battlefield(splinters)
        bob.battlefield(obelisk, counters = listOf(aim to 1))
        carol.battlefield(brute, boar, counters = listOf(aim to 1))
        var among = emptyList<String?>()
        random({ kind ->
            among = (kind as RandomKind.Objects).among.map { view()[it]?.characteristics?.name }
            Answer.RandomObjects(listOf(card(boar)))
        })
        advanceTo(TurnStep.End)
        resolveAll()
        assertEquals(setOf<String?>(brute, boar), among.toSet())
        expect {
            carol.graveyard has boar
            carol.battlefield has brute
            bob.battlefield has obelisk
        }
    }

    // CR 608.2d, 603.4, 702.12b: an indestructible one counts for "if two or more …"; the only other one is destroyed, with nothing to pick
    @Test
    fun theOnlyOneThatCanBeDestroyedIs() = scenario {
        alice.battlefield(splinters)
        bob.battlefield(obelisk, boar, counters = listOf(aim to 1))
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            bob.graveyard has boar
            bob.battlefield has obelisk
        }
    }

    // CR 608.2c, 702.12b: a creature chosen at random by an instruction of its own, destroyed by the next, may be an indestructible one: nothing is then destroyed
    @Test
    fun anIndestructibleCreatureMayBeChosenAtRandom() = scenario {
        alice.battlefield(colossus, brute)
        alice.hand(verdict)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(colossus, brute)
        advanceTo(TurnStep.PostcombatMain)
        random(Answer.RandomObjects(listOf(card(colossus))))
        play(alice, verdict)
        expect {
            alice.battlefield has colossus
            alice.battlefield has brute
        }
    }
}
