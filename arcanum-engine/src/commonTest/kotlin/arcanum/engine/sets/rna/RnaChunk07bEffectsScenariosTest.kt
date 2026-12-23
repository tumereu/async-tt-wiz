package arcanum.engine.sets.rna

import arcanum.api.CounterKind
import arcanum.api.Mechanic
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** RNA chunk 07b, played: a target opponent's next untap step skipped (theirs only, used up by it, two such effects skipping two and a "doesn't
 * untap during its controller's next untap step" waiting for one that happens); damage that can't reduce your life total below 1 until end of
 * turn; an attack tax on attacks against you until your next turn; damage to each other creature the target's controller controls only with a
 * creature of power 4 or greater; a cast trigger only during your main phases; blood counters for the life you pay.
 * Immolation Shaman is mechanically the same as tested cards (an opponent's activation of an ability of some permanents that isn't a mana
 * ability damaging that player, and a pump with a keyword). */
class RnaChunk07bEffectsScenariosTest {
    private val blood = CounterKind.Named("blood")
    private val dovin = Cards.invent("Rna07b Dovar, Warden of Statute", "{4}{W}{U}", "Legendary Planeswalker — Dovin", """
        [+1]: You gain 2 life and draw a card.
        [−1]: Tap target creature. It doesn't untap during its controller's next untap step.
        [−9]: Tap all permanents target opponent controls. That player skips their next untap step.
    """, loyalty = "5")
    private val lull = Cards.invent("Rna07b Lull of Ages", "{1}{U}", "Instant", "Target player skips their next untap step.")
    private val frost = Cards.invent("Rna07b Binding Frost", "{U}", "Instant", "Tap target creature. It doesn't untap during its controller's next untap step.")
    private val bear = Cards.invent("Rna07b Ridge Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Rna07b Ridge Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val cub = Cards.invent("Rna07b Moss Cub", "{1}{G}", "Creature — Bear", "", "2/2")
    private val angel = Cards.invent("Rna07b Seraph of Second Breath", "{3}{W}{W}", "Creature — Angel", """
        Flash
        Flying
        When this creature enters, until end of turn, damage that would reduce your life total to less than 1 reduces it to 1 instead.
        {4}{W}{W}, Exile this card from your graveyard: Your life total becomes 10.
    """, "5/4")
    private val bolt = Cards.invent("Rna07b Searing Bolt", "{R}", "Instant", "Rna07b Searing Bolt deals 5 damage to any target.")
    private val spirit = Cards.invent("Rna07b Toll-Gate Spirit", "{1}{W}{W}", "Creature — Spirit Cleric",
        "When this creature enters, until your next turn, creatures can't attack you or planeswalkers you control unless their controller pays {2} " +
            "for each of those creatures.", "3/3")
    private val recruit = Cards.invent("Rna07b Late Recruit", "{1}{R}", "Creature — Human Warrior", "", "2/1")
    private val flames = Cards.invent("Rna07b Fury of the Ash-Boar", "{5}{R}", "Instant",
        "Rna07b Fury of the Ash-Boar deals 4 damage to target creature an opponent controls. Then Rna07b Fury of the Ash-Boar deals 2 damage to each " +
            "other creature that player controls if you control a creature with power 4 or greater.")
    private val brute = Cards.invent("Rna07b Ash-Boar Brute", "{3}{R}", "Creature — Boar", "", "4/4")
    private val acuity = Cards.invent("Rna07b Warden's Insight", "{1}{W}{U}", "Enchantment", """
        When this enchantment enters, you gain 2 life and draw a card.
        Whenever you cast an instant spell during your main phase, you may return this enchantment to its owner's hand.
    """)
    private val study = Cards.invent("Rna07b Quick Study", "{U}", "Instant", "You gain 1 life.")
    private val font = Cards.invent("Rna07b Wellspring of Torment", "{B}", "Enchantment", """
        Whenever you pay life, put that many blood counters on this enchantment.
        {1}{B}, Remove four blood counters from this enchantment: Destroy target creature.
    """)
    private val idol = Cards.invent("Rna07b Blood-Price Idol", "{2}", "Artifact", "{1}, Pay 3 life: Draw a card.")
    private val totem = Cards.invent("Rna07b Blood-Price Totem", "{2}", "Artifact", "{1}, Pay 3 life: Draw a card.")
    private val leech = Cards.invent("Rna07b Life Leech", "{B}", "Instant", "Target player loses 2 life.")

    private fun Scenario.tappedOf(player: ScenarioPlayer): Int =
        state.battlefield.count { state.obj(it)?.tapped == true && state.obj(it)?.controller == player.id }

    // CR 701.26a: the −9 taps all of Bob's permanents and none of Carol's; CR 614.10, 614.10a: Bob skips his next untap step (his permanents stay
    // tapped into his upkeep), Carol untaps in her turn, and Bob untaps again in his turn after that: the skip was used up by the one it skipped
    @Test
    fun ultimateSkipsTheTargetOpponentsNextUntapStepOnce() = scenario(players = 3) {
        alice.battlefield(dovin, counters = listOf(CounterKind.Loyalty to 9))
        alice.library("Plains", "Plains")
        bob.battlefield(bear, "Forest")
        bob.library("Island", "Island")
        carol.battlefield(ogre)
        carol.battlefield("Mountain", tapped = true)
        carol.library("Swamp", "Swamp")
        alice.activates(dovin, ability = 2, target = "bob")
        resolveAll()
        expect {
            bear.tapped shouldBe true
            "Forest".tapped shouldBe true
            ogre.tapped shouldBe false
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            bear.tapped shouldBe true
            "Forest".tapped shouldBe true
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { "Mountain".tapped shouldBe false }
        advanceTo(TurnStep.Upkeep, turn = 5)
        expect {
            bear.tapped shouldBe false
            "Forest".tapped shouldBe false
        }
        assertTrue(state.effects.values.none { e -> e.mechanics.any { it is Mechanic.SkipStep } }, "The skip is used up")
    }

    // CR 614.10a: two effects that each skip Bob's next untap step skip his next two; a creature that doesn't untap during its controller's next
    // untap step waits for the first one that isn't skipped (CR 502.3), and untaps in the one after
    @Test
    fun twoSkipsSkipTwoUntapStepsAndADoesntUntapWaitsForOneThatHappens() = scenario {
        alice.battlefield(dovin, counters = listOf(CounterKind.Loyalty to 9))
        alice.battlefield("Island", "Island", "Island")
        alice.hand(lull, frost)
        alice.library("Plains", "Plains", "Plains", "Plains")
        bob.battlefield(bear, ogre, "Forest")
        bob.library("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.activates(dovin, ability = 2, target = "bob")
        resolveAll()
        alice.casts(lull, target = "bob")
        resolveAll()
        alice.casts(frost, target = bear)
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect {
            ogre.tapped shouldBe true
            "Forest".tapped shouldBe true
        }
        advanceTo(TurnStep.Upkeep, turn = 6)
        expect {
            ogre.tapped shouldBe false
            "Forest".tapped shouldBe false
            bear.tapped shouldBe true
        }
        advanceTo(TurnStep.Upkeep, turn = 8)
        expect { bear.tapped shouldBe false }
    }

    // CR 702.8a: flashed in during Bob's turn; CR 614.1a, 120.3a: until end of turn damage can't reduce Alice's life total below 1, from one source
    // or the next; Carol's life total isn't hers (3 players: Carol loses); CR 611.2a, 514.2: the effect ends with the turn, so damage then kills
    @Test
    fun damageCantReduceYourLifeBelowOneUntilEndOfTurn() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(angel)
        alice.library("Island", "Island")
        alice.life = 3
        bob.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        bob.hand(bolt, bolt, bolt, bolt)
        carol.life = 3
        turn(number = 2, active = bob, priority = alice)
        alice.casts(angel)
        resolveAll()
        expect { alice.battlefield has angel }
        bob.casts(bolt, target = "alice")
        resolveAll()
        expect { alice.life shouldBe 1 }
        bob.casts(bolt, target = "alice")
        resolveAll()
        expect { alice.life shouldBe 1 }
        bob.casts(bolt, target = "carol")
        resolveAll()
        expect { state.player(carol.id).lost shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 3)
        alice.passes()
        bob.casts(bolt, target = "alice")
        resolveAll()
        expect { state.player(alice.id).lost shouldBe true }
    }

    // CR 508.1d, 508.1h: until Alice's next turn, each creature attacking her costs its controller {2}, a creature Bob got after the effect began
    // too (a rule of the game, CR 611.2c); attacking Carol costs nothing (3 players): {4} for two attackers, one Mountain left
    @Test
    fun spiritTaxesEachCreatureAttackingYou() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains")
        alice.hand(spirit)
        bob.battlefield(bear, ogre, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        bob.hand(recruit)
        bob.library("Island", "Island")
        alice.casts(spirit)
        resolveAll()
        expect { alice.battlefield has spirit }
        move(recruit, Zone.Battlefield)
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        perform(Input.DeclareAttackers(bob.id, listOf(Attack(card(bear), TargetRef.Player(alice.id)), Attack(card(recruit), TargetRef.Player(alice.id)),
            Attack(card(ogre), TargetRef.Player(carol.id)))))
        assertEquals(4, decision<Decision.ManaPayment>().cost.symbols.sumOf { (it as arcanum.api.ManaSymbol.Generic).amount },
            "{2} for each of the two attacking Alice")
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        assertNull(pending)
        assertEquals(3, state.combat!!.attackers.size)
        assertEquals(3 + 4, tappedOf(bob), "the three attackers and four Mountains for {4}")
    }

    // CR 611.2b: the tax ends as Alice's next turn begins: in Bob's turn after it, attacking her costs nothing
    @Test
    fun spiritsTaxEndsAsYourNextTurnBegins() = scenario {
        alice.battlefield("Plains", "Plains", "Plains")
        alice.hand(spirit)
        alice.library("Island", "Island")
        bob.battlefield(bear, "Mountain", "Mountain")
        bob.library("Swamp", "Swamp", "Swamp")
        alice.casts(spirit)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers, turn = 4)
        bob.attacks(bear, defender = "alice")
        assertNull(pending, "nothing to pay")
        assertEquals(1, tappedOf(bob), "only the attacker")
    }

    // CR 120.3, 608.2h: 4 damage to Bob's creature, then 2 to each other creature Bob controls (that player: the target's controller), none to
    // Carol's (3 players) or to Alice's own; CR 704.5g: both of Bob's die
    @Test
    fun flamesDealsTwoToEachOtherCreatureOfThatPlayer() = scenario(players = 3) {
        alice.battlefield(brute, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(flames)
        bob.battlefield(ogre, bear)
        carol.battlefield(cub)
        alice.casts(flames, target = ogre)
        resolveAll()
        expect {
            bob.graveyard has ogre
            bob.graveyard has bear
            carol.battlefield has cub
            alice.battlefield has brute
        }
    }

    // CR 608.2c: without a creature of power 4 or greater as it resolves, only the target is dealt damage
    @Test
    fun flamesWithoutABigCreatureDamagesOnlyTheTarget() = scenario {
        alice.battlefield(cub, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(flames)
        bob.battlefield(ogre, bear)
        alice.casts(flames, target = ogre)
        resolveAll()
        expect {
            bob.graveyard has ogre
            bob.battlefield has bear
        }
    }

    // CR 601.2i, 603.2, 505.1: an instant cast in Alice's precombat main phase triggers it and she returns it to her hand (CR 400.7)
    @Test
    fun acuityReturnsForAnInstantInYourMainPhase() = scenario {
        alice.battlefield(acuity, "Island")
        alice.hand(study)
        alice.casts(study)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            alice.hand has acuity
            alice.life shouldBe 21
        }
    }

    // CR 603.2: no trigger for an instant cast at the beginning of combat or in Bob's main phase (not Alice's), one in her postcombat main phase
    @Test
    fun acuityTriggersOnlyDuringYourMainPhases() = scenario {
        alice.battlefield(acuity, "Island", "Island", "Island")
        alice.hand(study, study, study)
        alice.library("Plains", "Plains")
        bob.library("Swamp", "Swamp")
        advanceTo(TurnStep.BeginningOfCombat)
        alice.casts(study)
        expect { stack.size shouldBe 1 }
        resolveAll()
        advanceTo(TurnStep.PostcombatMain)
        alice.casts(study)
        expect { stack.size shouldBe 2 }
        resolveAll()
        may(false)
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.passes()
        alice.casts(study)
        expect { stack.size shouldBe 1 }
        resolveAll()
        expect {
            alice.battlefield has acuity
            alice.life shouldBe 23
        }
    }

    // CR 119.4, 603.2: paying 3 life for a cost puts 3 blood counters on it, twice; Bob paying life doesn't (3 players: only "you"), nor does Alice
    // losing life she didn't pay (CR 119.3); CR 602.2, 118.3: four removed to destroy a creature, two left
    @Test
    fun fontGetsBloodCountersForTheLifeYouPay() = scenario(players = 3) {
        alice.battlefield(font, idol, "Swamp", "Swamp", "Swamp", "Swamp")
        alice.library("Plains", "Plains")
        bob.battlefield(totem, ogre, "Swamp", "Swamp")
        bob.hand(leech)
        bob.library("Island", "Island")
        alice.activates(idol)
        resolveAll()
        expect {
            font.counters(blood) shouldBe 3
            alice.life shouldBe 17
        }
        alice.passes()
        bob.activates(totem)
        resolveAll()
        alice.passes()
        bob.casts(leech, target = "alice")
        resolveAll()
        expect {
            bob.life shouldBe 17
            alice.life shouldBe 15
            font.counters(blood) shouldBe 3
        }
        alice.activates(idol)
        resolveAll()
        expect { font.counters(blood) shouldBe 6 }
        alice.activates(font, target = ogre)
        resolveAll()
        expect {
            bob.graveyard has ogre
            font.counters(blood) shouldBe 2
        }
    }
}
