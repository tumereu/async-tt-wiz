package arcanum.engine.sets.reaudit6

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.option
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 6 batch 21 (push 2026-12-22): what enters, what can be attached and what becomes unattached (CR 301.5,
 * 303.4, 306.5b, 701.3), played; each scenario fails before its fix unless its comment says otherwise. The cards are invented, with real
 * cards' wordings.
 */
class Reaudit6CrFixes21ScenariosTest {
    private val library = arrayOf("Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
    private val bear = Cards.invent("Thornback Bear C21", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Gravelhide Ogre C21", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val vanish = Cards.invent("Fading Stride C21", "{U}", "Instant", "Target creature phases out.")
    private val shatter = Cards.invent("Splintering Blow C21", "{1}{R}", "Instant", "Destroy target artifact.")
    private val slay = Cards.invent("Final Verdict C21", "{1}{B}", "Instant", "Destroy target creature.")

    private fun Scenario.onBattlefield(name: String) = state.objOrThrow(card(name, zone = Zone.Battlefield))
    private fun Scenario.handSize() = state.player(alice.id).hand.size

    // ---- 2. The form chosen as it enters is a copiable value: a later copy effect replaces it (CR 208.2b, 707.2)

    private val shifter = Cards.invent("Unsteady Mimic C21", "{3}{U}", "Creature — Shapeshifter",
        "As this creature enters, it becomes your choice of a 3/3 creature with flying, a 2/5 creature with vigilance, or a 0/12 creature with defender.", "*/*")
    private val mirror = Cards.invent("Mirrored Pulse C21", "{2}{U}", "Instant", "Each other creature becomes a copy of target nonlegendary creature until end of turn.")

    // CR 208.2b, 707.2 (fixed before, CR fixes 10)
    @Test
    fun aCopyEffectReplacesTheChosenForm() = scenario {
        alice.hand(shifter, mirror)
        bob.battlefield(bear)
        alice.castsWithoutCosts(shifter)
        resolve()
        option("a 3/3")
        alice.castsWithoutCosts(mirror, target = bear)
        playOut()
        expect {
            shifter.power shouldBe 2
            shifter.toughness shouldBe 2
            shifter lacksKeyword Keyword.Flying
        }
    }

    // ---- 4. A planeswalker with printed loyalty X (CR 209.1, 306.5b, 107.3m)

    private val sage = Cards.invent("Mistcaller Sage C21", "{X}{G}{U}", "Legendary Planeswalker — Sage", "[+1]: Draw a card.", loyalty = "X")
    private val hermit = Cards.invent("Mistbound Hermit C21", "{X}{G}", "Planeswalker — Hermit", "[+1]: Draw a card.", loyalty = "X")
    private val echo = Cards.invent("Lattice Echo C21", "{1}{U}", "Instant", "Copy target permanent spell you control.")
    private val recall = Cards.invent("Walker's Return C21", "{3}{B}", "Sorcery", "Return target permanent card from your graveyard to the battlefield.")

    // CR 306.5b, 107.3m
    @Test
    fun aPlaneswalkerWithLoyaltyXEntersWithTheSpellsX() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Island", "Island", "Island")
        alice.hand(sage)
        alice.casts(sage, x = 4)
        playOut()
        assertEquals(4, onBattlefield(sage).counters(CounterKind.Loyalty))
    }

    // CR 707.2, 707.10, 608.3f: the copy has the spell's X, and so does the token it becomes
    @Test
    fun aCopiedPlaneswalkerSpellsTokenHasItsX() = scenario {
        alice.hand(hermit, echo)
        alice.castsWithoutCosts(hermit, x = 3)
        alice.castsWithoutCosts(echo, target = hermit)
        playOut()
        val walkers = state.battlefield.map { state.objOrThrow(it) }.filter { nameOf(it) == hermit }
        assertEquals(setOf(true, false), walkers.map { it.token }.toSet())
        assertEquals(listOf(3, 3), walkers.map { it.counters(CounterKind.Loyalty) })
    }

    // CR 107.3m, 704.5i: not cast, its X is 0: it enters with no loyalty and goes back (it did before too)
    @Test
    fun returnedFromTheGraveyardItsXIsZero() = scenario {
        alice.graveyard(sage)
        alice.hand(recall)
        alice.castsWithoutCosts(recall, target = sage)
        playOut()
        expect { alice.graveyard has sage }
    }

    // ---- 5, 10. What can't be attached to something doesn't move (CR 301.5c, 701.3b)

    private val harness = Cards.invent("Fortunate Harness C21", "{1}", "Artifact — Equipment", """
        Whenever this Equipment becomes attached to a creature, draw a card.
        Whenever this Equipment becomes unattached from a permanent, you lose 1 life.
        Equip {1}
    """)
    private val quicken = Cards.invent("Waking Steel C21", "{1}{U}", "Enchantment — Aura",
        "Enchant artifact\nEnchanted artifact is a creature with base power and toughness 4/4 in addition to its other types.")
    private val pull = Cards.invent("Magnetic Tug C21", "{U}", "Instant", "Attach target Equipment to target creature.")

    // CR 301.5c: an Equipment that's also a creature can't equip: neither its equip ability nor another effect moves it
    @Test
    fun anAnimatedEquipmentDoesntMove() = scenario(players = 3) {
        alice.library(*library)
        alice.battlefield(harness, quicken, bear)
        attach(quicken, harness)
        carol.battlefield(ogre)
        alice.hand(pull)
        alice.activatesWithoutCosts(harness, target = bear)
        playOut()
        alice.castsWithoutCosts(pull, targets = listOf(harness, ogre))
        val before = onBattlefield(harness).timestamp
        val hand = handSize()
        playOut()
        assertEquals(hand, handSize())
        assertEquals(0, handSize())
        assertEquals(before, onBattlefield(harness).timestamp)
        assertNull(onBattlefield(harness).attachedTo)
        expect { alice.life shouldBe 20 }
    }

    // CR 301.5b, c: while it's no creature it moves, and one that becomes a creature while attached becomes unattached (704.5p; it did
    // before too)
    @Test
    fun anEquipmentThatBecomesACreatureFallsOff() = scenario {
        alice.library(*library)
        alice.battlefield(harness, bear)
        alice.hand(quicken)
        alice.activatesWithoutCosts(harness, target = bear)
        playOut()
        assertEquals(1 + 1, handSize())
        assertEquals<TargetRef?>(TargetRef.Object(card(bear)), onBattlefield(harness).attachedTo)
        alice.castsWithoutCosts(quicken, target = harness)
        playOut()
        assertNull(onBattlefield(harness).attachedTo)
        expect { alice.life shouldBe 19 }
    }

    private val claw = Cards.invent("Clinging Claw C21", "{2}", "Artifact Creature — Equipment Beast", """
        Equipped creature gets +1/+1.
        Reconfigure {1}
    """, "1/1")

    // CR 301.5c, 702.151b: one with reconfigure can, by any effect, and stops being a creature (it could before too)
    @Test
    fun anEquipmentCreatureWithReconfigureIsAttached() = scenario {
        alice.battlefield(claw, bear)
        alice.hand(pull)
        alice.castsWithoutCosts(pull, targets = listOf(claw, bear))
        playOut()
        assertEquals<TargetRef?>(TargetRef.Object(card(bear)), onBattlefield(claw).attachedTo)
        expect { bear.power shouldBe 3 }
    }

    // ---- 6. A phased-out permanent isn't there for an Aura to enchant (CR 303.4f, g, 702.26b)

    private val blessing = Cards.invent("Warden's Blessing C21", "{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
    private val rite = Cards.invent("Gravelight Rite C21", "{2}{W}", "Sorcery", "Return target enchantment card from your graveyard to the battlefield.")

    // CR 303.4g, 702.26b (fixed before, CR fixes 11)
    @Test
    fun anAuraWithOnlyAPhasedOutCreatureStaysInTheGraveyard() = scenario(players = 3) {
        alice.graveyard(blessing)
        alice.hand(rite, vanish)
        bob.battlefield(bear)
        alice.castsWithoutCosts(vanish, target = bear)
        playOut()
        alice.castsWithoutCosts(rite, target = blessing)
        playOut()
        expect { alice.graveyard has blessing }
    }

    // CR 303.4f, 702.26b: with two others, only those are offered (fixed before, CR fixes 11)
    @Test
    fun aPhasedOutCreatureIsntOfferedToTheAura() = scenario(players = 3) {
        val fox = Cards.invent("Bramblerun Fox C21", "{G}", "Creature — Fox", "", "1/1")
        alice.graveyard(blessing)
        alice.hand(rite, vanish)
        bob.battlefield(bear)
        carol.battlefield(ogre, fox)
        alice.castsWithoutCosts(vanish, target = bear)
        playOut()
        alice.castsWithoutCosts(rite, target = blessing)
        while (pending == null && state.stack.isNotEmpty()) allPass()
        assertEquals(setOf(card(ogre), card(fox)), decision<Decision.ChooseObjects>().options.toSet())
    }

    // ---- 7. Time Lord is one creature type (CR 205.3b, 205.3m)

    private val doctor = Cards.invent("The Drifting Doctor C21", "{2}{U}", "Legendary Creature — Time Lord Doctor",
        "{T}: You gain X life, where X is the number of creature types among creatures you control.", "2/3")

    // CR 205.3m
    @Test
    fun aTimeLordDoctorHasTwoCreatureTypes() = scenario {
        alice.battlefield(doctor)
        alice.activatesWithoutCosts(doctor)
        playOut()
        expect { alice.life shouldBe 22 }
    }

    // ---- 8. Leaving the battlefield, an attachment becomes unattached (CR 701.3d, 603.10c)

    private val graft = Cards.invent("Tanner's Graft C21", "{1}", "Artifact — Equipment", """
        Equipped creature gets +3/+3.
        Whenever this Equipment becomes unattached from a permanent, sacrifice that permanent.
        Equip {2}
    """)
    private val mourner = Cards.invent("Ribbon Mourner C21", "{1}{W}", "Creature — Human Cleric", "Whenever an Aura becomes unattached from a creature, you gain 1 life.", "1/3")
    private val warden = Cards.invent("Ribbon Warden C21", "{1}{W}", "Creature — Human Cleric", "Whenever an Aura becomes unattached from a permanent, you gain 1 life.", "1/3")
    private val sweep = Cards.invent("Broken Seals C21", "{1}{W}", "Instant", "Destroy target enchantment.")
    private val curse = Cards.invent("Lingering Curse C21", "{1}{B}", "Enchantment — Aura Curse", "Enchant player\nAt the beginning of enchanted player's upkeep, that player loses 1 life.")

    // CR 701.3d: the Equipment itself is destroyed
    @Test
    fun aDestroyedEquipmentBecomesUnattached() = scenario {
        alice.battlefield(graft, bear)
        attach(graft, bear)
        bob.hand(shatter)
        bob.castsWithoutCosts(shatter, target = graft)
        playOut()
        expect {
            alice.graveyard has graft
            alice.graveyard has bear
        }
    }

    // CR 701.3d: the enchanted creature dies: its Aura becomes unattached, once
    @Test
    fun anAuraOnACreatureThatDiesBecomesUnattachedOnce() = scenario(players = 3) {
        alice.battlefield(blessing)
        bob.battlefield(bear)
        carol.battlefield(mourner)
        attach(blessing, bear)
        alice.hand(slay)
        alice.castsWithoutCosts(slay, target = bear)
        playOut()
        expect {
            alice.graveyard has blessing
            carol.life shouldBe 21
        }
    }

    // CR 701.3d: the Aura is destroyed
    @Test
    fun aDestroyedAuraBecomesUnattached() = scenario {
        alice.battlefield(blessing, bear, mourner)
        attach(blessing, bear)
        bob.hand(sweep)
        bob.castsWithoutCosts(sweep, target = blessing)
        playOut()
        expect { alice.life shouldBe 21 }
    }

    // CR 701.3d, 800.4a: its owner leaves the game, and the Aura with them
    @Test
    fun anAuraWhoseOwnerLeavesTheGameBecomesUnattached() = scenario(players = 3) {
        alice.battlefield(bear, mourner)
        bob.battlefield(blessing)
        attach(blessing, bear)
        perform(Input.Concede(bob.id))
        playOut()
        expect { alice.life shouldBe 21 }
    }

    // CR 701.3d: a Curse whose player left became unattached from that player, not from a creature or permanent (nothing
    // triggered before either)
    @Test
    fun aCurseWhosePlayerLeavesWasOnNoPermanent() = scenario(players = 3) {
        alice.battlefield(curse, mourner, warden)
        attach(curse, "bob")
        perform(Input.Concede(bob.id))
        playOut()
        expect {
            alice.graveyard has curse
            alice.life shouldBe 20
        }
    }

    // ---- 11. A phased-out permanent can't be beheld as a spell resolves (CR 701.4a, 702.26b)

    private val scout = Cards.invent("Thicket Runner C21", "{G}", "Creature — Elf Scout", "", "1/1")
    private val call = Cards.invent("Wildwood Summons C21", "{1}{G}", "Sorcery", "You may behold an Elf. If you do, you gain 2 life.")

    // CR 701.4a, 702.26b (fixed before, CR fixes 11)
    @Test
    fun aPhasedOutElfIsntBeheld() = scenario {
        alice.battlefield(scout)
        alice.hand(vanish, call, call)
        alice.castsWithoutCosts(call)
        playOut(scout)
        expect { alice.life shouldBe 22 }
        alice.castsWithoutCosts(vanish, target = scout)
        playOut()
        assertTrue(state.objOrThrow(card(scout)).phasedOut)
        alice.castsWithoutCosts(call)
        playOut(scout)
        expect { alice.life shouldBe 22 }
    }
}
