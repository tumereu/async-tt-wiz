package arcanum.engine.sets.m14

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.aliceUpkeep
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Magic 2014 chunk 03 (second part) in play: the invented names carry the oracle text of Dismiss into Dream, Mutavault, Elixir of Immortality,
 * Savage Summoning, Shadowborn Demon and Chandra's Phoenix.
 */
class M14Chunk03bUnreadScenariosTest {
    private val lure = Cards.invent("Lure of the Waking Dream", "{6}{U}", "Enchantment",
        "Each creature your opponents control is an Illusion in addition to its other types and has \"When this creature becomes the target of a spell or ability, sacrifice it.\"")
    private val vault = Cards.invent("Shifterwell Vault", null, "Land", """
        {T}: Add {C}.
        {1}: This land becomes a 2/2 creature with all creature types until end of turn. It's still a land.
    """)
    private val draught = Cards.invent("Draught of Lasting Years", "{1}", "Artifact",
        "{2}, {T}: You gain 5 life. Shuffle this artifact and your graveyard into their owner's library.")
    private val beckoning = Cards.invent("Wild Beckoning", "{G}", "Instant", """
        This spell can't be countered.
        The next creature spell you cast this turn can be cast as though it had flash. That spell can't be countered. That creature enters with an additional +1/+1 counter on it.
    """)
    private val fiend = Cards.invent("Gravebound Fiend", "{3}{B}{B}", "Creature — Demon", """
        Flying
        When this creature enters, destroy target non-Demon creature.
        At the beginning of your upkeep, if there are fewer than six creature cards in your graveyard, sacrifice a creature.
    """, "5/6")
    private val phoenix = Cards.invent("Emberheart Phoenix", "{1}{R}{R}", "Creature — Phoenix", """
        Flying
        Haste (This creature can attack and {T} as soon as it comes under your control.)
        Whenever an opponent is dealt damage by a red instant or sorcery spell you control or by a red planeswalker you control, return this card from your graveyard to your hand.
    """, "2/2")

    // what they are played with
    private val elk = Cards.invent("Ghostlight Elk", "{G}", "Creature — Elk", "", "2/2")
    private val heron = Cards.invent("Pondside Heron", "{G}", "Creature — Bird", "", "1/1")
    private val swell = Cards.invent("Bolstering Draught", "{G}", "Instant", "Target creature gets +2/+2 until end of turn.")
    private val chief = Cards.invent("Goblin Drumchief", "{1}{R}", "Creature — Goblin", "Other Goblins you control get +1/+1.", "2/2")
    private val scatter = Cards.invent("Scatter the Relic", "{R}", "Instant", "Destroy target artifact.")
    private val retrieve = Cards.invent("Retrieve the Relic", "{U}", "Instant", "Return target artifact to its owner's hand.")
    private val refute = Cards.invent("Sudden Refutation", "{U}", "Instant", "Counter target spell.")
    private val peek = Cards.invent("Peek at Tomorrow", "{U}", "Instant", "Draw a card.")
    private val coal = Cards.invent("Coalspark Lash", "{R}", "Instant", "Coalspark Lash deals 2 damage to any target.")
    private val sapphire = Cards.invent("Sapphire Lash", "{U}", "Instant", "Sapphire Lash deals 2 damage to any target.")
    private val adept = Cards.invent("Ember Lash Adept", "{R}", "Creature — Human Wizard", "{0}: This creature deals 1 damage to any target.", "1/1")
    private val tempest = Cards.invent("Ashfall Tempest", "{R}", "Sorcery", "Ashfall Tempest deals 3 damage to each creature and each opponent.")
    private val torra = Cards.invent("Torra, Cinder Savant", "{2}{R}", "Legendary Planeswalker — Chandra",
        "[−1]: Torra, Cinder Savant deals 2 damage to any target.", loyalty = "1")

    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private fun Scenario.shuffles(player: ScenarioPlayer) = applied.count { it is Change.Shuffle && it.player == player.id }

    // ---- Lure of the Waking Dream (Dismiss into Dream)

    // CR 205.1b, 611.3a, 613.1d: every opponent's creatures keep their types, one that enters later too; your own are left alone
    @Test
    fun opponentsCreaturesAreIllusionsToo() = scenario(players = 3) {
        alice.battlefield(lure, chief)
        bob.battlefield(elk)
        carol.hand(heron)
        carol.castsWithoutCosts(heron)
        resolveAll()
        expect {
            elk.subtypes.toSet() shouldBe setOf(Subtype("Elk"), Subtype("Illusion"))
            heron.subtypes.toSet() shouldBe setOf(Subtype("Bird"), Subtype("Illusion"))
            chief.subtypes shouldBe listOf(Subtype("Goblin"))
        }
    }

    // CR 603.2e, 603.3: anyone's spell sets it off, its controller's own too, and it is sacrificed before that spell resolves; the trigger is the
    // creature's own, so it doesn't need the enchantment any longer (CR 113.7a)
    @Test
    fun aTargetedIllusionIsSacrificedFirst() {
        for (caster in 0..2) scenario(players = 3) {
            alice.battlefield(lure, chief)
            bob.battlefield(elk)
            carol.battlefield(heron)
            val who = listOf(alice, bob, carol)[caster]
            who.hand(swell)
            who.castsWithoutCosts(swell, target = elk)
            if (caster == 0) move(lure, Zone.Exile)
            resolve()
            expect {
                bob.graveyard has elk
                stack has swell
                carol.battlefield has heron
            }
        }
    }

    // your own creature hasn't got the ability
    @Test
    fun yourOwnCreatureCanBeTargeted() = scenario {
        alice.battlefield(lure, elk)
        alice.hand(swell)
        alice.castsWithoutCosts(swell, target = elk)
        resolveAll()
        expect { elk.power shouldBe 4 }
    }

    // ---- Shifterwell Vault (Mutavault)

    // CR 205.1b, 205.3m, 613.4b-c: a land and a colorless 2/2 creature of every type without changeling, so a Goblin lord helps it; until end of turn
    @Test
    fun vaultIsEveryCreatureTypeForATurn() = scenario {
        repeat(3) { alice.library(elk); bob.library(elk) }
        alice.battlefield("Forest", vault, chief)
        alice.activates(vault, ability = 1, paying = listOf("Forest"))
        resolveAll()
        expect {
            vault.types.toSet() shouldBe setOf(CardType.Land, CardType.Creature)
            assertTrue(listOf("Goblin", "Elf", "Phoenix").all { vault.view.characteristics!!.hasSubtype(Subtype(it)) })
            assertTrue(vault.colors.isEmpty())
            vault lacksKeyword Keyword.Changeling.kind
            vault.power shouldBe 3
            vault.toughness shouldBe 3
        }
        advanceTo(TurnStep.Upkeep, turn = state.turn.number + 1)
        expect {
            vault.types shouldBe listOf(CardType.Land)
            assertFalse(vault.view.characteristics!!.hasSubtype(Subtype("Goblin")))
        }
    }

    // CR 302.6: one that came under your control this turn can't use {T} once it is a creature
    @Test
    fun aNewVaultIsSummoningSickOnceAnimated() = scenario {
        alice.battlefield("Forest")
        alice.battlefield(vault, sick = true)
        alice.activates(vault, ability = 1, paying = listOf("Forest"))
        resolveAll()
        assertFailsWith<IllegalArgumentException> { alice.activates(vault, ability = 0) }
    }

    // ---- Draught of Lasting Years (Elixir of Immortality)

    // CR 400.3, 701.24: it and your whole graveyard, nobody else's, and one shuffle
    @Test
    fun draughtShufflesItselfAndYourGraveyardAway() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", draught)
        alice.graveyard(elk, peek)
        bob.graveyard(heron)
        alice.activates(draught)
        resolveAll()
        expect {
            alice.life shouldBe 25
            alice.library.names.toSet() shouldBe setOf(draught, elk, peek)
            alice.graveyard.isEmpty()
            bob.graveyard has heron
        }
        assertEquals(1, shuffles(alice))
        assertEquals(0, shuffles(bob))
    }

    // CR 113.7a: destroyed in response, it goes along as a card of your graveyard; CR 400.7, 701.24c-d: back in your hand it stays there, and your
    // library is shuffled even though nothing goes into it
    @Test
    fun draughtGoneBeforeItResolves() {
        for (answer in listOf(scatter, retrieve)) scenario {
            alice.battlefield("Forest", "Forest", draught)
            bob.hand(answer)
            alice.activates(draught)
            bob.castsWithoutCosts(answer, target = draught)
            resolveAll()
            expect {
                alice.life shouldBe 25
                if (answer == scatter) alice.library has draught else alice.hand has draught
                bob.graveyard has answer
            }
            assertEquals(1, shuffles(alice))
        }
    }

    // CR 400.3, 701.24c: another player's goes to its owner's library, your graveyard to yours, and both are shuffled
    @Test
    fun aBorrowedDraughtGoesToItsOwner() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest")
        bob.battlefield(draught)
        alice.graveyard(elk)
        bob.graveyard(heron)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(draught), duration = Duration.Indefinitely)
        alice.activates(draught)
        resolveAll()
        expect {
            alice.life shouldBe 25
            alice.library.names shouldBe listOf(elk)
            bob.library.names shouldBe listOf(draught)
            bob.graveyard has heron
        }
        assertEquals(listOf(1, 1, 0), listOf(alice, bob, carol).map { shuffles(it) })
    }

    // ---- Wild Beckoning (Savage Summoning)

    // CR 611.2f, 601.3b, 101.2, 614.1c: on another player's turn; an instant between doesn't use it up; the creature spell can't be countered and
    // the creature has the counter; the creature spell after it gets nothing
    @Test
    fun theNextCreatureSpellIsUncounterableAndBigger() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Forest", "Island")
        alice.hand(beckoning, peek, elk, heron)
        alice.library("Forest", "Forest")
        carol.hand(refute, refute)
        turn(number = 2, active = bob, priority = alice)
        assertFailsWith<IllegalArgumentException> { alice.casts(elk) }
        alice.casts(beckoning, paying = listOf("Forest#1"))
        carol.castsWithoutCosts(refute, target = beckoning)
        resolveAll()
        bob.passes()
        carol.passes()
        alice.casts(peek, paying = listOf("Island"))
        resolveAll()
        bob.passes()
        carol.passes()
        alice.casts(elk, paying = listOf("Forest#2"))
        carol.castsWithoutCosts(refute, target = elk)
        resolveAll()
        expect {
            alice.battlefield has elk
            elk.counters(p1p1) shouldBe 1
            elk.power shouldBe 3
        }
        bob.passes()
        carol.passes()
        assertFailsWith<IllegalArgumentException> { alice.casts(heron) }
    }

    // CR 611.2f: a creature spell cast in your main phase is the next one just the same, the second one isn't; two of them both apply to it
    @Test
    fun usedUpInYourMainPhase() {
        for (times in 1..2) scenario {
            alice.battlefield("Forest", "Forest", "Forest", "Forest")
            alice.hand(*Array(times) { beckoning }, elk, heron)
            repeat(times) { alice.casts(beckoning); resolveAll() }
            for (creature in listOf(elk, heron)) { alice.casts(creature); resolveAll() }
            expect {
                elk.counters(p1p1) shouldBe times
                heron.counters(p1p1) shouldBe 0
            }
        }
    }

    // CR 514.2: unused, it ends with the turn
    @Test
    fun unusedItIsGoneNextTurn() = scenario {
        repeat(3) { alice.library("Forest"); bob.library("Forest") }
        alice.battlefield("Forest", "Forest")
        alice.hand(beckoning, elk)
        alice.casts(beckoning)
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = state.turn.number + 1)
        bob.passes()
        assertFailsWith<IllegalArgumentException> { alice.casts(elk) }
    }

    // ---- Gravebound Fiend (Shadowborn Demon)

    // CR 603.4, 404.1: five creature cards in your graveyard aren't six, whatever else lies there or in Bob's; the Fiend may be the one
    @Test
    fun fiendWantsACreatureBelowSix() = scenario {
        alice.graveyard(*Array(5) { elk }, coal)
        bob.graveyard(elk, elk)
        alice.battlefield(fiend, heron)
        aliceUpkeep("Forest")
        resolve()
        assertEquals(setOf(card(fiend), card(heron)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(heron)
        resolveAll()
        expect {
            alice.graveyard has heron
            alice.battlefield has fiend
        }
    }

    // CR 603.4: six: it doesn't trigger
    @Test
    fun fiendIsContentWithSix() = scenario {
        alice.graveyard(*Array(6) { elk })
        alice.battlefield(fiend, heron)
        aliceUpkeep("Forest")
        expect { stack.isEmpty() }
    }

    // CR 603.4: checked again as it resolves: a creature dying in response is the sixth
    @Test
    fun aSixthCardInResponseSparesTheOthers() = scenario {
        alice.graveyard(*Array(5) { elk })
        alice.battlefield(fiend, heron)
        bob.hand(coal)
        aliceUpkeep("Forest")
        expect { stack.size shouldBe 1 }
        bob.castsWithoutCosts(coal, target = heron)
        resolveAll()
        assertNull(pending)
        expect {
            alice.graveyard has heron
            alice.battlefield has fiend
        }
    }

    // ---- Emberheart Phoenix (Chandra's Phoenix)

    // CR 603.2, 113.6m, 105.2: only damage to an opponent by a red instant or sorcery spell of yours
    @Test
    fun phoenixComesBackForYourRedSpellsOnly() {
        fun after(back: Boolean, play: Scenario.() -> Unit) = scenario(players = 3) {
            alice.graveyard(phoenix)
            alice.battlefield(adept)
            alice.hand(coal, sapphire)
            bob.hand(coal)
            play()
            resolveAll()
            expect { if (back) alice.hand has phoenix else alice.graveyard has phoenix }
        }
        after(true) { alice.castsWithoutCosts(coal, target = "carol") }
        after(false) { alice.castsWithoutCosts(coal, target = "alice") }
        after(false) { alice.castsWithoutCosts(coal, target = adept) }
        after(false) { alice.castsWithoutCosts(sapphire, target = "bob") }
        after(false) { alice.activates(adept, target = "bob") }
        after(false) { bob.castsWithoutCosts(coal, target = "carol") }
    }

    // CR 120.7, 608.2h: the red planeswalker is the source, also when the last loyalty counter paid for it and it is gone
    @Test
    fun phoenixComesBackForARedPlaneswalker() {
        for (loyalty in listOf(1, 3)) scenario(players = 3) {
            alice.graveyard(phoenix)
            alice.battlefield(torra, counters = listOf(CounterKind.Loyalty to loyalty))
            alice.activates(torra, target = "carol")
            resolveAll()
            expect {
                carol.life shouldBe 18
                if (loyalty == 1) alice.graveyard has torra else alice.battlefield has torra
                alice.hand has phoenix
            }
        }
    }

    // CR 603.2, 603.10: on the battlefield as the damage is dealt, it doesn't trigger, though it dies of the same damage; one already in the
    // graveyard triggers for each opponent, and comes back once
    @Test
    fun phoenixKilledByTheSameSweepStaysDead() {
        for (inPlay in listOf(true, false)) scenario(players = 3) {
            if (inPlay) alice.battlefield(phoenix) else alice.graveyard(phoenix)
            alice.hand(tempest)
            alice.castsWithoutCosts(tempest)
            playOut()
            expect {
                bob.life shouldBe 17
                carol.life shouldBe 17
                if (inPlay) alice.graveyard has phoenix else alice.hand has phoenix
            }
        }
    }
}
