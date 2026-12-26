package arcanum.engine.sets.rna

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Duration
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.option
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.fin.targetStackItem
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** RNA chunk 13, played: a creature spell that can't be countered targeted by a counterspell (its other target still gets the counter), a
 * spell cast with no mana spent countered for each opponent only (3 players), a land tapped for mana adding one more while noncreature
 * spells can't be cast, an all-colours creature with hexproof from monocolored, an enters trigger countering a spell, a hybrid spell making
 * a Human and that trigger countered, end-step counters on every Ooze you control, Illusion tokens keeping a blocked attacker tapped and
 * lending hexproof, combat damage by toughness with a defender attacking, a planeswalker's turn-long combat damage trigger, damage to a
 * destroyed creature's last controller (3 players, a borrowed creature) and a flier sweep hitting only opponents' fliers. Sphinx of New
 * Prahv (RVR chunk 12's tax), Bedevil and Deface (plain destroy targets) and Replicate (FDN's token copy) are mechanically tested cards;
 * their parser tests are in RnaChunk13CountersCastingDestroyTest. */
class RnaChunk13CountersCastingDestroyScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val rhythm = Cards.invent("Rna13 Cadence of the Untamed", "{1}{R}{G}", "Enchantment", """
        Creature spells you control can't be countered.
        Nontoken creatures you control have riot. (They enter with your choice of a +1/+1 counter or haste.)
    """)
    private val seizure = Cards.invent("Rna13 Essence Seizure", "{U}{U}", "Instant",
        "Counter target creature spell. Put a +1/+1 counter on up to one target creature you control.")
    private val lavinia = Cards.invent("Rna13 Severine, Azorius Dissident", "{W}{U}", "Legendary Creature — Human Soldier", """
        Each opponent can't cast noncreature spells with mana value greater than the number of lands that player controls.
        Whenever an opponent casts a spell, if no mana was spent to cast it, counter that spell.
    """, "2/2")
    private val freeWhisper = Cards.invent("Rna13 Free Whisper", "{0}", "Instant", "Draw a card.")
    private val quietWhisper = Cards.invent("Rna13 Quiet Whisper", "{0}", "Instant", "Draw a card.")
    private val paidWhisper = Cards.invent("Rna13 Paid Whisper", "{U}", "Instant", "Draw a card.")
    private val nikya = Cards.invent("Rna13 Ruvaka of the Elder Paths", "{3}{R}{G}", "Legendary Creature — Centaur Druid", """
        You can't cast noncreature spells.
        Whenever you tap a land for mana, add one mana of any type that land produced.
    """, "5/5")
    private val sphinx = Cards.invent("Rna13 Sphinx of the Accord", "{7}", "Artifact Creature — Sphinx", """
        Rna13 Sphinx of the Accord is all colors.
        Flying
        Hexproof from monocolored (This creature can't be the target of monocolored spells or abilities your opponents control.)
    """, "5/5")
    private val emberJab = Cards.invent("Rna13 Ember Jab", "{R}", "Instant", "Rna13 Ember Jab deals 1 damage to any target.")
    private val cinderJab = Cards.invent("Rna13 Cinder Jab", "{R}", "Instant", "Rna13 Cinder Jab deals 1 damage to any target.")
    private val twinJab = Cards.invent("Rna13 Twin Jab", "{R}{W}", "Instant", "Rna13 Twin Jab deals 1 damage to any target.")
    private val frilled = Cards.invent("Rna13 Frilled Oracle", "{G}{G}{U}{U}", "Creature — Elf Lizard Wizard", """
        Flash
        When this creature enters, you may counter target spell.
    """, "3/2")
    private val disavow = Cards.inventFaces("Split",
        arcanum.engine.cards.face("Rna13 Disavow", "{G/U}{G/U}", "Instant",
            "Counter target activated or triggered ability. (Mana abilities can't be targeted.)", null, null, null),
        arcanum.engine.cards.face("Rna13 Duplicate", "{1}{G}{U}", "Sorcery", "Create a token that's a copy of target creature you control.", null, null, null))
    private val ooze = Cards.invent("Rna13 Vatborn Ooze", "{3}{G}{G}", "Creature — Ooze", """
        When this creature enters, create a 2/2 green Ooze creature token.
        At the beginning of your end step, put a +1/+1 counter on each Ooze you control.
        {1}{G}{G}{G}: Create a 2/2 green Ooze creature token.
    """, "2/2")
    private val mireOoze = Cards.invent("Rna13 Mire Ooze", "{1}{G}", "Creature — Ooze", "", "2/2")
    private val duelist = Cards.invent("Rna13 Glass Duelist", "{1}{R}", "Creature — Human Warrior", "", "3/1")
    private val moth = Cards.invent("Rna13 Marsh Moth", "{B}", "Creature — Insect", "Flying", "1/1")
    private val hero = Cards.invent("Rna13 Champion of Precinct Two", "{1}{W}", "Creature — Human Warrior",
        "Whenever you cast a multicolored spell, create a 1/1 white Human creature token.", "2/2")
    private val hybridSprite = Cards.invent("Rna13 Hedge Sprite", "{G/U}", "Creature — Faerie", "", "1/1")
    private val bear = Cards.invent("Rna13 Thicket Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val brute = Cards.invent("Rna13 Ridge Brute", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val raider = Cards.invent("Rna13 Ridge Raider", "{1}{R}", "Creature — Goblin", "", "2/2")
    private val benthid = Cards.invent("Rna13 Beguiling Benthid", "{3}{U}{U}", "Creature — Octopus", """
        When this creature enters, create two 0/2 blue Illusion creature tokens with "Whenever this token blocks a creature, that creature doesn't untap during its controller's next untap step."
        This creature has hexproof as long as you control an Illusion.
    """, "4/5")
    private val highAlert = Cards.invent("Rna13 Raised Vigil", "{1}{W}{U}", "Enchantment", """
        Each creature you control assigns combat damage equal to its toughness rather than its power.
        Creatures you control can attack as though they didn't have defender.
        {2}{W}{U}: Untap target creature.
    """)
    private val wall = Cards.invent("Rna13 Prahv Bulwark", "{1}{W}", "Creature — Wall", "Defender", "0/4")
    private val dovin = Cards.invent("Rna13 Dovrin, High Adjudicator", "{1}{W}{U}", "Legendary Planeswalker — Dovin", """
        [+1]: Until end of turn, whenever a creature you control deals combat damage to a player, put a loyalty counter on Rna13 Dovrin, High Adjudicator.
        [−1]: Create a 1/1 colorless Thopter artifact creature token with flying. You gain 1 life.
        [−7]: Look at the top ten cards of your library. Put three of them into your hand and the rest on the bottom of your library in a random order.
    """, loyalty = "3")
    private val consign = Cards.invent("Rna13 Consign to the Abyss", "{5}{B}", "Sorcery",
        "Destroy target creature. Rna13 Consign to the Abyss deals 2 damage to that creature's controller.")
    private val volley = Cards.invent("Rna13 Sagittars' Barrage", "{2}{G}", "Instant",
        "Destroy target creature with flying. Rna13 Sagittars' Barrage deals 1 damage to each creature with flying your opponents control.")
    private val kite = Cards.invent("Rna13 Dusk Kite", "{1}{U}", "Creature — Bird", "Flying", "1/1")
    private val roc = Cards.invent("Rna13 Cliff Roc", "{3}{W}", "Creature — Bird", "Flying", "2/3")
    private val gull = Cards.invent("Rna13 Harbor Gull", "{U}", "Creature — Bird", "Flying", "1/1")

    // ---- Can't be countered, can't cast, colours

    /** Bob's counterspell targets Alice's creature spell (a legal target) and resolves: the creature isn't countered, but Bob's own creature
     * still gets its +1/+1 counter; the creature then enters with riot. */
    // CR 101.3: a spell that can't be countered can still be targeted; the rest of the counterspell happens (CR 608.2b); CR 702.136a
    @Test
    fun creatureSpellThatCantBeCounteredStillLetsTheCounterspellPutItsCounter() = scenario {
        alice.battlefield(rhythm, "Forest", "Forest")
        alice.hand(bear)
        bob.battlefield(raider, "Island", "Island")
        bob.hand(seizure)
        alice.casts(bear)
        alice.passes()
        bob.casts(seizure, targets = listOf(bear, raider))
        allPass()
        expect {
            raider.counters(p1p1) shouldBe 1
            bob.graveyard has seizure
            stack has bear
        }
        allPass()
        option("+1/+1")
        expect {
            alice.battlefield has bear
            bear.power shouldBe 3
        }
    }

    /** Bob's spell with no mana spent is countered; Carol's paid one resolves; Alice's own free spell isn't touched. */
    // CR 603.4 (intervening if), 601.2h: no mana spent; CR 102.2: only opponents' spells
    @Test
    fun spellsCastWithNoManaSpentAreCounteredForOpponentsOnly() = scenario(players = 3) {
        alice.battlefield(lavinia)
        alice.hand(quietWhisper)
        alice.library("Plains", "Plains")
        bob.hand(freeWhisper)
        bob.library("Swamp", "Swamp")
        carol.battlefield("Island")
        carol.hand(paidWhisper)
        carol.library("Mountain", "Mountain")
        turn(number = 2, active = bob)
        bob.casts(freeWhisper)
        resolveAll()
        expect {
            bob.graveyard has freeWhisper
            bob.hand.size shouldBe 0
        }
        bob.passes()
        carol.casts(paidWhisper)
        resolveAll()
        expect { carol.hand.size shouldBe 1 }
        bob.passes()
        carol.passes()
        alice.casts(quietWhisper)
        resolveAll()
        expect { alice.hand.size shouldBe 1 }
    }

    /** One Forest tapped for mana gives two green mana; an instant can't be cast, a creature can. */
    // CR 605.1b, 106.12: a triggered mana ability adding one mana of a type the land produced; CR 101.2: can't cast noncreature spells
    @Test
    fun aLandTappedForManaAddsOneMoreAndNoncreatureSpellsCantBeCast() = scenario {
        alice.battlefield(nikya, "Forest")
        alice.hand(bear, paidWhisper)
        alice.activates("Forest")
        expect { alice.pool.size shouldBe 2 }
        alice.casts(bear)
        resolveAll()
        expect { alice.battlefield has bear }
        assertFailsWith<IllegalArgumentException> { alice.casts(paidWhisper) }
    }

    /** All five colours; Alice's own red spell and Bob's red-and-white spell can target it, Bob's red spell can't. */
    // CR 105.2, 604.3 (all colors); CR 702.11d: hexproof from monocolored, against opponents only
    @Test
    fun allColorsAndHexproofFromMonocolored() = scenario {
        alice.battlefield(sphinx, "Mountain")
        alice.hand(cinderJab)
        bob.battlefield("Mountain", "Plains", "Mountain")
        bob.hand(twinJab, emberJab)
        expect { sphinx.colors.toSet() shouldBe Color.all.toSet() }
        alice.casts(cinderJab, target = sphinx)
        resolveAll()
        alice.passes()
        bob.casts(twinJab, target = sphinx)
        resolveAll()
        expect { sphinx.view.obj?.damage shouldBe 2 }
        alice.passes()
        assertFailsWith<Throwable> { bob.casts(emberJab, target = sphinx) }
    }

    // ---- Counter

    /** Bob flashes it in while Alice's creature spell is on the Stack and counters it. */
    // CR 702.8a (flash); CR 603.3d, 701.6a: the trigger targets a spell on the Stack, countering is optional (CR 603.5)
    @Test
    fun entersTriggerCountersASpell() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(bear)
        bob.battlefield("Forest", "Forest", "Island", "Island")
        bob.hand(frilled)
        alice.casts(bear)
        alice.passes()
        bob.casts(frilled)
        playOut(bear, may = true)
        expect {
            alice.graveyard has bear
            bob.battlefield has frilled
        }
    }

    /** A hybrid green-blue spell is multicolored and makes a Human; a mono-white one doesn't; Bob counters the second Human trigger, and the
     * spell that caused it still resolves. */
    // CR 105.2, 202.2: a hybrid card is each of its colours; CR 603.2; CR 701.6b: countering a triggered ability
    @Test
    fun hybridSpellMakesAHumanAndTheTriggerCanBeCountered() = scenario {
        alice.battlefield(hero, "Forest", "Plains", "Island", "Plains")
        alice.hand(hybridSprite, wall)
        alice.casts(wall, paying = listOf("Plains", "Plains#1"))
        resolveAll()
        expect { tokens("Human Token").size shouldBe 0 }
        alice.casts(hybridSprite, paying = listOf("Forest"))
        resolveAll()
        expect { tokens("Human Token").size shouldBe 1 }
    }

    /** Alice casts a hybrid spell; Bob counters Hero's trigger with the split card's instant half: no Human, the spell still resolves. */
    // CR 701.6b, 709.3: one half of a split card cast; CR 608.2b: the countered trigger does nothing, the spell under it is untouched
    @Test
    fun countersTheMulticoloredSpellTrigger() = scenario {
        alice.battlefield(hero, "Island")
        alice.hand(hybridSprite)
        bob.battlefield("Forest", "Island")
        bob.hand(disavow)
        alice.casts(hybridSprite)
        alice.passes()
        bob.casts(disavow)
        targetStackItem()
        resolveAll()
        expect {
            tokens("Human Token").size shouldBe 0
            alice.battlefield has hybridSprite
            bob.graveyard has disavow
        }
    }

    // ---- Create token

    /** The enters Ooze, one made by the ability and the creature itself each get a counter at Alice's end step; Bob's Ooze doesn't. */
    // CR 111.1, 603.2, 513.1a: at the beginning of your end step, each Ooze you control (tokens included)
    @Test
    fun endStepCountersOnEachOozeYouControl() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.hand(ooze)
        bob.battlefield(mireOoze)
        alice.castsWithoutCosts(ooze)
        resolveAll()
        alice.activates(ooze)
        resolveAll()
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            assertEquals(2, tokens("Ooze Token").size)
            tokens("Ooze Token").forEach { CardRef(it, "Ooze Token").power shouldBe 3 }
            card(ooze).power shouldBe 3
            mireOoze.power shouldBe 2
        }
    }

    /** The token blocks Bob's attacker, which stays tapped through Bob's next untap step while his unblocked one untaps; the Benthid can't be
     * targeted by Bob while Alice controls an Illusion. */
    // CR 509.3c (blocks a creature), 502.3: doesn't untap during its controller's next untap step; CR 702.11b, 604.1 (hexproof as long as)
    @Test
    fun illusionKeepsTheBlockedAttackerTappedAndTheBenthidHasHexproof() = scenario {
        alice.hand(benthid)
        alice.library("Island", "Island")
        bob.battlefield(brute, raider, "Mountain")
        bob.hand(emberJab)
        bob.library("Mountain", "Mountain", "Mountain")
        alice.castsWithoutCosts(benthid)
        resolveAll()
        expect {
            assertEquals(2, tokens("Illusion Token").size)
        }
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        bob.attacks(brute, raider)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks("Illusion Token" to brute)
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        expect {
            brute.tapped shouldBe true
            raider.tapped shouldBe false
        }
        assertFailsWith<Throwable> { bob.casts(emberJab, target = benthid) }
    }

    // ---- Damage by toughness, delayed trigger

    /** A 0/4 defender attacks and deals 4; a 3/1 deals 1, its toughness. */
    // CR 510.1a: combat damage equal to toughness rather than power; CR 702.3b: can attack as though it didn't have defender
    @Test
    fun defenderAttacksAndDealsDamageByToughness() = scenario {
        alice.battlefield(highAlert, wall, duelist)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(wall, duelist)
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 15 }
    }

    /** After +1, two creatures dealing combat damage to Bob and Carol add a loyalty counter each; the blocked one adds none. */
    // CR 603.7a, 603.7c: a delayed trigger lasting the turn triggers once per creature (CR 603.2c, 510.2); CR 603.7d: its source is Dovin
    @Test
    fun plusOneAddsALoyaltyCounterForEachCreatureDealingCombatDamageToAPlayer() = scenario(players = 3) {
        alice.battlefield(dovin, counters = listOf(CounterKind.Loyalty to 3))
        alice.battlefield(bear, brute, raider)
        carol.battlefield(wall)
        alice.activates(dovin, ability = 0)
        resolveAll()
        expect { dovin.counters(CounterKind.Loyalty) shouldBe 4 }
        advanceTo(TurnStep.DeclareAttackers)
        perform(arcanum.engine.input.Input.DeclareAttackers(alice.id, listOf(
            arcanum.engine.input.Attack(card(bear), arcanum.engine.state.TargetRef.Player(bob.id)),
            arcanum.engine.input.Attack(card(brute), arcanum.engine.state.TargetRef.Player(carol.id)),
            arcanum.engine.input.Attack(card(raider), arcanum.engine.state.TargetRef.Player(carol.id)))))
        advanceTo(TurnStep.DeclareBlockers)
        carol.blocks(wall to raider)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 17
            dovin.counters(CounterKind.Loyalty) shouldBe 6
        }
    }

    // ---- Destroy

    /** Carol controls Bob's creature: it goes to Bob's graveyard and Carol, its last controller, is dealt 2. */
    // CR 608.2h: "that creature's controller" as it last existed on the battlefield; CR 400.3: to its owner's graveyard
    @Test
    fun damageGoesToTheDestroyedCreaturesLastController() = scenario(players = 3) {
        alice.hand(consign)
        bob.battlefield(brute)
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(brute), duration = Duration.Indefinitely)
        alice.castsWithoutCosts(consign, target = brute)
        resolveAll()
        expect {
            bob.graveyard has brute
            carol.life shouldBe 18
            bob.life shouldBe 20
        }
    }

    /** Alice destroys her own flier; Bob's and Carol's fliers are dealt 1 (the 1/1 dies, the 2/3 survives), Alice's other flier isn't. */
    // CR 701.8a; CR 120.3, 704.5g: 1 damage to each flier your opponents control
    @Test
    fun fliersOfOpponentsOnlyAreDealtDamage() = scenario(players = 3) {
        alice.battlefield(kite, gull)
        alice.hand(volley)
        bob.battlefield(roc)
        carol.battlefield(moth)
        alice.castsWithoutCosts(volley, target = gull)
        resolveAll()
        expect {
            alice.graveyard has gull
            alice.battlefield has kite
            carol.graveyard has moth
            roc.view.obj?.damage shouldBe 1
        }
    }
}
