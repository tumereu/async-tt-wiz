package arcanum.engine.sets.avr

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.sets.ths.fightOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Avacyn Restored chunk 07 in play: the invented names carry the oracle text of Ghostform, Goldnight Commander, Leap of Faith, Riot Ringleader,
 * Sheltering Word, Undead Executioner, Wild Defiance and Zealous Conscripts.
 */
class AvrChunk07ApplyScenariosTest {
    private val mistbody = Cards.invent("Mistbody", "{1}{U}", "Sorcery", "Up to two target creatures can't be blocked this turn.")
    private val captain = Cards.invent("Dawnhost Captain", "{3}{W}", "Creature — Human Cleric Soldier",
        "Whenever another creature you control enters, creatures you control get +1/+1 until end of turn.", "2/2")
    private val bound = Cards.invent("Bound of Trust", "{2}{W}", "Instant",
        "Target creature gains flying until end of turn. Prevent all damage that would be dealt to that creature this turn.")
    private val firebrand = Cards.invent("Mob Firebrand", "{2}{R}", "Creature — Human Warrior",
        "Whenever this creature attacks, Human creatures you control get +1/+0 until end of turn.", "2/2")
    private val harboring = Cards.invent("Word of Harboring", "{1}{G}", "Instant",
        "Target creature you control gains hexproof until end of turn. You gain life equal to that creature's toughness. " +
            "(A creature with hexproof can't be the target of spells or abilities your opponents control.)")
    private val headsman = Cards.invent("Shambling Headsman", "{3}{B}", "Creature — Zombie",
        "When this creature dies, you may have target creature get -2/-2 until end of turn.", "2/2")
    private val resistance = Cards.invent("Feral Resistance", "{2}{G}", "Enchantment",
        "Whenever a creature you control becomes the target of an instant or sorcery spell, that creature gets +3/+3 until end of turn.")
    private val levies = Cards.invent("Fanatical Levies", "{4}{R}", "Creature — Human Warrior",
        "Haste\nWhen this creature enters, gain control of target permanent until end of turn. Untap that permanent. It gains haste until end of turn.", "3/3")

    private val fell = Cards.invent("Avr07 Fell", "{0}", "Instant", "Destroy target creature.")
    private val jolt = Cards.invent("Avr07 Jolt", "{0}", "Instant", "Avr07 Jolt deals 3 damage to any target.")
    private val blink = Cards.invent("Avr07 Blink", "{0}", "Instant", "Exile target creature, then return it to the battlefield under its owner's control.")
    private val swell = Cards.invent("Avr07 Swell", "{0}", "Instant", "Target creature gets +3/+3 until end of turn.")
    private val muster = Cards.invent("Avr07 Muster", "{0}", "Sorcery", "Create two 1/1 white Soldier creature tokens.")
    private val villager = Cards.invent("Avr07 Villager", "{0}", "Creature — Human", "Flash", "1/1")
    private val lift = Cards.invent("Avr07 Lift", "{0}", "Instant", "Up to three target creatures each get +1/+1 until end of turn.")
    private val twist = Cards.invent("Avr07 Twist", "{0}", "Instant", "Target creature gets +1/+0 until end of turn. Target creature gets +0/+1 until end of turn.")
    private val echo = Cards.invent("Avr07 Echo", "{0}", "Instant", "Copy target instant or sorcery spell.")
    private val mantle = Cards.invent("Avr07 Mantle", "{0}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
    private val whetstone = Cards.invent("Avr07 Whetstone", "{0}", "Artifact", "{0}: Target creature gets +1/+0 until end of turn.")
    private val thinker = Cards.invent("Avr07 Thinker", "{3}", "Legendary Planeswalker — Jace",
        "[+1]: You gain 1 life.\n[−2]: Avr07 Thinker deals 2 damage to any target.", loyalty = "4")

    private fun Scenario.fillLibraries() = players.forEach { it.library(*Array(6) { "Island" }) }

    // ---- Mistbody

    // CR 509.1b, 608.2b: one of the two targets is gone, the other still can't be blocked; a third creature can be
    @Test
    fun twoCreaturesCantBeBlockedOneOfThemGone() = scenario {
        alice.battlefield("Island", "Island", Plain.bear, Plain.ogre, Plain.elf)
        alice.hand(mistbody)
        bob.battlefield(Plain.giant)
        bob.hand(fell)
        alice.casts(mistbody, targets = listOf(Plain.bear, Plain.ogre))
        alice.passes()
        bob.casts(fell, target = Plain.ogre)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear, Plain.elf)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(Plain.giant to Plain.bear) }
        bob.blocks(Plain.giant to Plain.elf)
        fightOut()
        expect {
            bob.life shouldBe 18
            alice.graveyard has Plain.elf
        }
    }

    // CR 115.6: no target at all; 514.2: a creature that couldn't be blocked can be in a later turn
    @Test
    fun mistbodyMayHaveNoTargetsAndEndsWithTheTurn() {
        scenario {
            alice.battlefield("Island", "Island", Plain.bear)
            alice.hand(mistbody)
            alice.casts(mistbody)
            playOut()
            expect { alice.graveyard has mistbody }
        }
        scenario {
            fillLibraries()
            alice.battlefield("Island", "Island", Plain.bear)
            alice.hand(mistbody)
            bob.battlefield(Plain.giant)
            alice.casts(mistbody, target = Plain.bear)
            resolveAll()
            advanceTo(TurnStep.DeclareAttackers, turn = 3)
            alice.attacks(Plain.bear)
            advanceTo(TurnStep.DeclareBlockers)
            bob.blocks(Plain.giant to Plain.bear)
            fightOut()
            expect { alice.graveyard has Plain.bear }
        }
    }

    // ---- Dawnhost Captain

    // CR 603.2c: two creatures entering together are two triggers; 611.2c: a creature that enters after they resolved has only the bonus of its own; an
    // opponent's creature neither triggers it nor gets one
    @Test
    fun theCaptainsBonusIsForTheCreaturesThereAsItResolves() = scenario {
        alice.battlefield(captain, Plain.elf)
        alice.hand(muster, villager)
        bob.hand(villager)
        alice.casts(muster)
        resolveAll()
        expect {
            captain.power shouldBe 4
            captain.toughness shouldBe 4
            Plain.elf.power shouldBe 3
            card("Soldier Token", 0).power shouldBe 3
            card("Soldier Token", 1).toughness shouldBe 3
        }
        alice.passes()
        bob.casts(villager)
        resolveAll()
        expect { captain.power shouldBe 4 }
        alice.casts(villager)
        resolveAll()
        val alices = card(villager, owner = alice)
        val bobs = card(villager, owner = bob)
        assertEquals(2, view()[alices]!!.characteristics!!.power)
        assertEquals(1, view()[bobs]!!.characteristics!!.power)
        expect {
            captain.power shouldBe 5
            card("Soldier Token", 0).power shouldBe 4
        }
    }

    // ---- Bound of Trust

    // CR 702.9b, 615.1a: the creature blocks a flier, and neither combat damage nor a spell's is dealt to it; the damage it deals isn't prevented
    @Test
    fun theLeapingCreatureBlocksAFlierUnharmed() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", Plain.bear, Plain.elf)
        alice.hand(bound)
        bob.battlefield(Plain.dragon)
        bob.hand(jolt, jolt)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(Plain.dragon)
        bob.passes()
        alice.casts(bound, target = Plain.bear)
        resolveAll()
        bob.casts(jolt, target = Plain.bear)
        resolveAll()
        bob.casts(jolt, target = Plain.elf)
        resolveAll()
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(Plain.bear to Plain.dragon)
        fightOut()
        assertEquals(0, state.objOrThrow(card(Plain.bear)).damage)
        assertEquals(2, state.objOrThrow(card(Plain.dragon)).damage)
        expect {
            alice.battlefield has Plain.bear
            alice.graveyard has Plain.elf
            alice.life shouldBe 20
        }
    }

    // CR 400.7: a creature that left and came back is another one, without flying and not shielded
    @Test
    fun theShieldDoesntFollowABlinkedCreature() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", Plain.bear)
        alice.hand(bound, blink)
        bob.hand(jolt)
        alice.casts(bound, target = Plain.bear)
        resolveAll()
        expect { Plain.bear hasKeyword Keyword.Flying.kind }
        alice.casts(blink, target = Plain.bear)
        resolveAll()
        expect { Plain.bear lacksKeyword Keyword.Flying.kind }
        alice.passes()
        bob.casts(jolt, target = Plain.bear)
        resolveAll()
        expect { alice.graveyard has Plain.bear }
    }

    // ---- Mob Firebrand

    // CR 508.3a, 611.2c: every Human creature you control as it resolves, the attacker itself and one that stays home; no other creature, no opponent's
    // Human and no Human that enters later
    @Test
    fun theFirebrandStirsTheHumans() = scenario {
        alice.battlefield(firebrand, captain, Plain.bear)
        alice.hand(villager)
        bob.battlefield(villager)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(firebrand)
        resolveAll()
        expect {
            firebrand.power shouldBe 3
            firebrand.toughness shouldBe 2
            captain.power shouldBe 3
            Plain.bear.power shouldBe 2
            villager.power shouldBe 1
        }
        alice.casts(villager)
        resolveAll()
        val late = card(villager, owner = alice)
        // the Captain's own +1/+1 only
        assertEquals(2, view()[late]!!.characteristics!!.power)
        expect { captain.power shouldBe 4 }
    }

    // ---- Word of Harboring

    // CR 608.2h: the toughness as it resolves, raised in response; 702.11b: then no opponent can target the creature
    @Test
    fun theWordGainsTheToughnessAsItResolves() = scenario {
        alice.battlefield("Forest", "Forest", Plain.bear)
        alice.hand(harboring, swell)
        bob.hand(fell)
        alice.casts(harboring, target = Plain.bear)
        alice.casts(swell, target = Plain.bear)
        resolveAll()
        expect {
            alice.life shouldBe 25
            Plain.bear hasKeyword Keyword.Hexproof.kind
        }
        alice.passes()
        assertFailsWith<IllegalArgumentException> { bob.casts(fell, target = Plain.bear) }
    }

    // CR 608.2b: its only target gone, the spell does nothing: no life
    @Test
    fun theWordGainsNothingForACreatureThatIsGone() = scenario {
        alice.battlefield("Forest", "Forest", Plain.bear)
        alice.hand(harboring)
        bob.hand(fell)
        alice.casts(harboring, target = Plain.bear)
        alice.passes()
        bob.casts(fell, target = Plain.bear)
        resolveAll()
        expect {
            alice.life shouldBe 20
            alice.graveyard has harboring
        }
    }

    // ---- Shambling Headsman

    // CR 603.3d, 603.5: a target is chosen in any case, whether it shrinks as the ability resolves
    @Test
    fun theHeadsmansControllerDecidesAsItResolves() {
        listOf(true, false).forEach { yes ->
            scenario(players = 3) {
                alice.battlefield(headsman, Plain.elf)
                bob.battlefield(Plain.ogre)
                carol.battlefield(Plain.bear)
                alice.hand(fell)
                alice.casts(fell, target = headsman)
                resolveAll()
                val d = decision<Decision.Targets>()
                assertEquals(alice.id, d.player)
                assertEquals(3, d.options.size)
                assertEquals(1, d.min)
                playOut(Plain.bear, may = yes)
                expect {
                    if (yes) carol.graveyard has Plain.bear else Plain.bear.toughness shouldBe 2
                    alice.battlefield has Plain.elf
                    bob.battlefield has Plain.ogre
                }
            }
        }
    }

    // ---- Feral Resistance

    // CR 603.3b: the trigger is put on the Stack above an opponent's spell and resolves first: the creature survives it
    @Test
    fun anOpponentsSpellTriggersItToo() = scenario {
        alice.battlefield(resistance, Plain.bear)
        bob.hand(jolt)
        turn(number = 2, active = bob)
        bob.casts(jolt, target = Plain.bear)
        resolveAll()
        assertEquals(3, state.objOrThrow(card(Plain.bear)).damage)
        expect {
            Plain.bear.power shouldBe 5
            Plain.bear.toughness shouldBe 5
        }
    }

    // CR 603.2c: a spell with several targets triggers it once for each of your creatures, not for another player's; 115.3: once for a creature that is
    // the target of both instances of "target"
    @Test
    fun eachCreatureTargetedGetsTheBonusOnce() = scenario {
        alice.battlefield(resistance, Plain.bear, Plain.elf, Plain.turtle)
        alice.hand(lift, twist)
        bob.battlefield(Plain.ogre)
        alice.casts(lift, targets = listOf(Plain.bear, Plain.elf, Plain.ogre))
        resolveAll()
        expect {
            Plain.bear.power shouldBe 6
            Plain.elf.power shouldBe 5
            Plain.ogre.power shouldBe 4
        }
        alice.casts(twist, targets = listOf(Plain.turtle, Plain.turtle))
        resolveAll()
        expect {
            Plain.turtle.power shouldBe 5
            Plain.turtle.toughness shouldBe 8
        }
    }

    // CR 707.10: a copy of the spell is a spell with the same target, so the creature becomes the target again
    @Test
    fun aCopyOfTheSpellTriggersItAgain() = scenario {
        alice.battlefield(resistance, Plain.bear)
        alice.hand(swell, echo)
        alice.casts(swell, target = Plain.bear)
        alice.casts(echo, target = swell)
        resolveAll()
        expect { Plain.bear.power shouldBe 2 + 3 + 3 + 3 + 3 }
    }

    // CR 115.1b-c: the target of an Aura spell or of an ability isn't the target of an instant or sorcery spell
    @Test
    fun anAuraSpellOrAnAbilityDoesntTriggerIt() = scenario {
        alice.battlefield(resistance, Plain.bear, whetstone)
        alice.hand(mantle)
        alice.casts(mantle, target = Plain.bear)
        resolveAll()
        alice.activates(whetstone, target = Plain.bear)
        resolveAll()
        expect {
            Plain.bear.power shouldBe 4
            Plain.bear.toughness shouldBe 3
        }
    }

    // ---- Fanatical Levies

    // CR 613.1b, 701.26b, 514.2: another player's tapped land is untapped and pays for a spell of its new controller, and goes back as the turn ends
    @Test
    fun theLeviesBorrowALand() = scenario(players = 3) {
        fillLibraries()
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(levies, Plain.elf)
        carol.battlefield("Forest", tapped = true)
        bob.battlefield(Plain.ogre)
        alice.casts(levies)
        playOut("Forest")
        expect {
            "Forest".controller shouldBe alice.id
            "Forest".tapped shouldBe false
        }
        alice.casts(Plain.elf)
        resolveAll()
        expect {
            alice.battlefield has Plain.elf
            "Forest".tapped shouldBe true
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { "Forest".controller shouldBe carol.id }
    }

    // CR 606.3: the borrowed planeswalker's loyalty ability is its controller's to activate; its owner has it back in the next turn with the loyalty left
    @Test
    fun theLeviesBorrowAPlaneswalker() = scenario {
        fillLibraries()
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(levies)
        bob.battlefield(thinker, counters = listOf(CounterKind.Loyalty to 4))
        alice.casts(levies)
        playOut(thinker)
        expect { thinker.controller shouldBe alice.id }
        alice.activates(thinker, ability = 1, target = "bob")
        resolveAll()
        expect {
            bob.life shouldBe 18
            thinker.counters(CounterKind.Loyalty) shouldBe 2
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect { thinker.controller shouldBe bob.id }
        bob.activates(thinker, ability = 0)
        resolveAll()
        assertNull(pending)
        expect {
            bob.life shouldBe 19
            thinker.counters(CounterKind.Loyalty) shouldBe 3
        }
        assertTrue(state.stack.isEmpty())
    }
}
